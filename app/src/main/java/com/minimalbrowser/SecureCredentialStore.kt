package com.minimalbrowser

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypted credential store.
 *
 * Backed directly by Android Keystore (AES-256-GCM) encrypting the entire
 * vault map as a single JSON payload stored in private SharedPreferences.
 * This replaces the deprecated androidx.security:security-crypto
 * (EncryptedSharedPreferences / MasterKey) library while encrypting both
 * keys (hosts, usernames, realms) and values (passwords) at rest with a
 * fresh random 12-byte GCM IV on every write.
 *
 * Key layout inside the encrypted map:
 *   "host|username|user"   -> username
 *   "host|username|pass"   -> password
 *   "host|primary"         -> most-recently-saved username for host
 *   "httpauth|host|realm|user" / "...|pass" -> HTTP Basic/Digest auth,
 *       kept in its own namespace (see below) so it never shows up
 *       alongside page-login credentials in VaultActivity.
 *
 * Hosts are normalised: trimmed, lowercased, "www." stripped. Lookups
 * try both the bare host and the "www." variant so a credential saved
 * on "example.com" is found when visiting "www.example.com" and vice
 * versa.
 *
 * Degraded mode
 * -------------
 * Keystore-backed initialization or decryption can fail after restore to
 * another device or OS Keystore corruption. This class:
 *   1. Exposes [isAvailable] and [degradedReason] so callers (see
 *      VaultActivity, VaultPillController) can tell the user plainly
 *      instead of pretending the vault is just empty.
 *   2. Makes one automatic recovery attempt: deletes the orphaned prefs
 *      file and Keystore key entry, generates a fresh key, and retries.
 */
class SecureCredentialStore private constructor(context: Context) {

    companion object {
        private const val TAG = "SecureCredentialStore"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "minimal_browser_vault_key_v2"
        private const val PREFS_FILE_NAME = "minimal_secure_vault_v2"
        private const val PREFS_PAYLOAD_KEY = "payload"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val GCM_IV_BYTES = 12
        private const val AES_KEY_BITS = 256
        private val AAD_BYTES = PREFS_FILE_NAME.toByteArray(Charsets.UTF_8)

        @Volatile private var inst: SecureCredentialStore? = null
        fun get(context: Context): SecureCredentialStore =
            inst ?: synchronized(this) {
                inst ?: SecureCredentialStore(context.applicationContext).also { inst = it }
            }

        // Pure key-formation / host-normalisation helpers, kept as
        // companion functions so they can be unit tested without a
        // real Android Keystore — see SecureCredentialStoreKeyTest.kt.
        internal fun normalizeHost(host: String): String =
            host.trim().lowercase().removePrefix("www.")

        internal fun key(host: String, user: String, field: String): String =
            "$host|$user|$field"

        internal fun primaryKey(host: String): String = "$host|primary"

        /**
         * Key for an HTTP Basic/Digest auth credential. Namespaced under
         * "httpauth|" so it can never collide with (or be mistaken for)
         * a page-login key for the same host, even if a page's login
         * form username happened to be the literal string "primary" or
         * similar -- and so VaultActivity's listing, which only reads
         * the plain host/user keys, never shows an HTTP-auth credential
         * mixed in with saved page passwords.
         */
        internal fun httpAuthKey(host: String, realm: String, field: String): String =
            "httpauth|" + normalizeHost(host) + "|" + realm + "|" + field
    }

    /** Null until an init failure happens; a short machine-readable tag otherwise. */
    @Volatile var degradedReason: String? = null
        private set

    private val lock = Any()
    private val prefs: SharedPreferences?
    private val secretKey: SecretKey?
    private val cache = LinkedHashMap<String, String>()

    init {
        val (resolvedPrefs, resolvedKey, loadedEntries) = openOrRecover(context)
        prefs = resolvedPrefs
        secretKey = resolvedKey
        cache.putAll(loadedEntries)
    }

    /** False if the encrypted vault could not be initialized (see class doc). */
    val isAvailable: Boolean get() = prefs != null && secretKey != null

    private data class InitState(
        val prefs: SharedPreferences?,
        val key: SecretKey?,
        val entries: Map<String, String>
    )

    private fun openOrRecover(context: Context): InitState {
        tryOpen(context)?.let { return it }

        Log.w(TAG, "Encrypted vault init failed; attempting one-time reset")
        val recovered = try {
            context.deleteSharedPreferences(PREFS_FILE_NAME)
            try {
                val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                if (ks.containsAlias(KEY_ALIAS)) {
                    ks.deleteEntry(KEY_ALIAS)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Keystore cleanup during recovery failed: " + t.message)
            }
            tryOpen(context)
        } catch (t: Throwable) {
            Log.w(TAG, "Vault recovery attempt failed: " + t.message)
            null
        }

        if (recovered == null) {
            degradedReason = "init_failed"
            Log.e(
                TAG,
                "Password vault unavailable: initialization failed twice. Saved " +
                    "passwords will not be offered or stored until this is resolved."
            )
            return InitState(null, null, emptyMap())
        }

        degradedReason = "recovered"
        Log.w(
            TAG,
            "Password vault reset and recovered; any previously saved " +
                "passwords were lost and must be re-saved."
        )
        return recovered
    }

    private fun tryOpen(context: Context): InitState? = try {
        val sp = context.getSharedPreferences(PREFS_FILE_NAME, Context.MODE_PRIVATE)
        val key = getOrCreateKey()
        val encoded = sp.getString(PREFS_PAYLOAD_KEY, null)
        val entries = if (encoded.isNullOrEmpty()) {
            emptyMap()
        } else {
            decryptMap(key, encoded)
        }
        InitState(sp, key, entries)
    } catch (t: Throwable) {
        Log.w(TAG, "tryOpen failed: " + t.javaClass.simpleName + ": " + t.message)
        null
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setKeySize(AES_KEY_BITS)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encryptMap(key: SecretKey, map: Map<String, String>): String {
        val json = JSONObject()
        for ((k, v) in map) {
            json.put(k, v)
        }
        val plaintext = json.toString().toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(AAD_BYTES)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)

        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptMap(key: SecretKey, encoded: String): Map<String, String> {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        require(combined.size > GCM_IV_BYTES) { "Encrypted vault payload is truncated" }
        val iv = combined.copyOfRange(0, GCM_IV_BYTES)
        val ciphertext = combined.copyOfRange(GCM_IV_BYTES, combined.size)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(AAD_BYTES)
        val jsonText = String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        val json = JSONObject(jsonText)

        val out = LinkedHashMap<String, String>(json.length())
        val keys = json.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = json.getString(k)
        }
        return out
    }

    private fun persistLocked() {
        val p = prefs ?: return
        val k = secretKey ?: return
        try {
            if (cache.isEmpty()) {
                p.edit().remove(PREFS_PAYLOAD_KEY).apply()
            } else {
                p.edit().putString(PREFS_PAYLOAD_KEY, encryptMap(k, cache)).apply()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to persist encrypted vault: " + t.message)
        }
    }

    data class Credential(
        val host: String,
        val username: String,
        val password: String
    )

    fun save(host: String, username: String, password: String) {
        if (!isAvailable || host.isBlank() || username.isBlank()) return
        val h = normalizeHost(host)
        val u = username.trim()
        synchronized(lock) {
            cache[key(h, u, "user")] = u
            cache[key(h, u, "pass")] = password
            cache[primaryKey(h)] = u
            persistLocked()
        }
    }

    fun accountsForHost(host: String): List<Credential> {
        if (!isAvailable) return emptyList()
        val h = normalizeHost(host)
        val variants = listOf(h, if (h.startsWith("www.")) h.substring(4) else "www.$h")
        val seen = HashSet<String>()
        val out = ArrayList<Credential>()
        synchronized(lock) {
            for (variant in variants) {
                for ((k, user) in cache) {
                    if (!k.startsWith("$variant|") || !k.endsWith("|user")) continue
                    if (user.isBlank() || !seen.add("$variant|$user")) continue
                    val pass = cache[key(variant, user, "pass")] ?: ""
                    out.add(Credential(variant, user, pass))
                }
            }
        }
        return out
    }

    fun allHosts(): List<String> {
        if (!isAvailable) return emptyList()
        val set = LinkedHashSet<String>()
        synchronized(lock) {
            for (k in cache.keys) {
                if (k.endsWith("|primary")) set.add(k.removeSuffix("|primary"))
            }
        }
        return set.toList().sorted()
    }

    fun remove(host: String, username: String) {
        if (!isAvailable) return
        val h = normalizeHost(host)
        val u = username.trim()
        synchronized(lock) {
            cache.remove(key(h, u, "user"))
            cache.remove(key(h, u, "pass"))
            if (cache[primaryKey(h)] == u) {
                val remainingUser = cache.entries
                    .firstOrNull { (k, v) ->
                        k.startsWith("$h|") && k.endsWith("|user") && v.isNotBlank()
                    }
                    ?.value
                if (remainingUser == null) cache.remove(primaryKey(h))
                else cache[primaryKey(h)] = remainingUser
            }
            persistLocked()
        }
    }

    fun clear() {
        if (!isAvailable) return
        synchronized(lock) {
            cache.clear()
            persistLocked()
        }
    }

    // ---------------------------------------------------------------------
    // HTTP Basic/Digest auth credentials.
    //
    // Replaces android.webkit.WebViewDatabase.setHttpAuthUsernamePassword /
    // getHttpAuthUsernamePassword, which is both deprecated and, unlike
    // this class, not encrypted at rest. Kept under its own "httpauth|"
    // key prefix so it is addressed separately from page-login
    // credentials above and never appears mixed into VaultActivity's
    // "saved passwords" listing, which only reads the plain host/user
    // keys.
    // ---------------------------------------------------------------------

    fun saveHttpAuth(host: String, realm: String, username: String, password: String) {
        if (!isAvailable || host.isBlank()) return
        synchronized(lock) {
            cache[httpAuthKey(host, realm, "user")] = username
            cache[httpAuthKey(host, realm, "pass")] = password
            persistLocked()
        }
    }

    fun httpAuthFor(host: String, realm: String): Credential? {
        if (!isAvailable) return null
        synchronized(lock) {
            val user = cache[httpAuthKey(host, realm, "user")] ?: return null
            val pass = cache[httpAuthKey(host, realm, "pass")] ?: ""
            return Credential(normalizeHost(host), user, pass)
        }
    }
}
