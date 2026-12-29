package com.example.data

import android.content.Context
import android.util.Base64
import com.example.core.Scoring
import com.example.core.VaultCredential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class VaultStatus {
    SETUP,
    LOCKED,
    UNLOCKED
}

@Serializable
private data class VaultEnvelopeV2(
    val version: Int = 2,
    val salt: String,
    val iterations: Int,
    val iv: String,
    val ct: String
)

/**
 * Passphrase-protected local password vault using PBKDF2WithHmacSHA256 (210,000 iterations,
 * random 16-byte salt) and AES-256-GCM encryption.
 * The derived SecretKey is held strictly in memory while unlocked and never persisted.
 */
class VaultStore(context: Context) {
    private val vaultFile = File(context.noBackupFilesDir, "mb_secure_vault_v2.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val random = SecureRandom()

    @Volatile private var _status: VaultStatus = VaultStatus.SETUP
    @Volatile private var secretKey: SecretKey? = null
    @Volatile private var saltBytes: ByteArray? = null
    @Volatile private var iterations: Int = PBKDF2_ITERATIONS
    @Volatile private var cache: List<VaultCredential> = emptyList()

    val status: VaultStatus get() = _status
    val isUnlocked: Boolean get() = _status == VaultStatus.UNLOCKED && secretKey != null

    fun init(): VaultStatus {
        val env = readEnvelope()
        _status = if (env != null) VaultStatus.LOCKED else VaultStatus.SETUP
        secretKey = null
        saltBytes = null
        cache = emptyList()
        return _status
    }

    suspend fun setup(passphrase: String): Boolean = withContext(Dispatchers.Default) {
        if (passphrase.length < 8) return@withContext false
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val key = deriveKey(passphrase, salt, PBKDF2_ITERATIONS)
        writeEnvelope(key, salt, PBKDF2_ITERATIONS, emptyList())
        secretKey = key
        saltBytes = salt
        iterations = PBKDF2_ITERATIONS
        cache = emptyList()
        _status = VaultStatus.UNLOCKED
        true
    }

    suspend fun unlock(passphrase: String): Boolean = withContext(Dispatchers.Default) {
        val env = readEnvelope() ?: run {
            _status = VaultStatus.SETUP
            return@withContext false
        }
        if (passphrase.isEmpty()) return@withContext false
        try {
            val salt = Base64.decode(env.salt, Base64.NO_WRAP)
            val key = deriveKey(passphrase, salt, env.iterations)
            val creds = decryptEnvelope(key, env)
            secretKey = key
            saltBytes = salt
            iterations = env.iterations
            cache = creds
            _status = VaultStatus.UNLOCKED
            true
        } catch (_: Exception) {
            false
        }
    }

    fun lock() {
        if (_status == VaultStatus.SETUP) return
        secretKey = null
        saltBytes = null
        cache = emptyList()
        _status = if (readEnvelope() != null) VaultStatus.LOCKED else VaultStatus.SETUP
    }

    fun reset() {
        if (vaultFile.exists()) vaultFile.delete()
        secretKey = null
        saltBytes = null
        cache = emptyList()
        _status = VaultStatus.SETUP
    }

    fun listAll(): List<VaultCredential> {
        if (!isUnlocked) return emptyList()
        return cache.sortedWith(compareBy({ it.host }, { it.username }))
    }

    fun accountsForHost(host: String): List<VaultCredential> {
        if (!isUnlocked) return emptyList()
        val h = Scoring.normalizeHostInput(host)
        if (h.isEmpty()) return emptyList()
        val alt = if (h.startsWith("www.")) h.removePrefix("www.") else "www.$h"
        return cache.filter { it.host == h || it.host == alt }
    }

    suspend fun save(
        host: String,
        username: String,
        password: String,
        previous: VaultCredential? = null
    ) = withContext(Dispatchers.IO) {
        val key = secretKey ?: return@withContext
        val salt = saltBytes ?: return@withContext
        val h = Scoring.normalizeHostInput(host)
        val u = username.trim()
        if (h.isEmpty() || u.isEmpty()) return@withContext

        val filtered = cache.filterNot {
            (it.host == h && it.username == u) ||
                (previous != null && it.host == previous.host && it.username == previous.username)
        }
        val next = listOf(VaultCredential(h, u, password)) + filtered
        writeEnvelope(key, salt, iterations, next)
        cache = next
    }

    suspend fun remove(host: String, username: String) = withContext(Dispatchers.IO) {
        val key = secretKey ?: return@withContext
        val salt = saltBytes ?: return@withContext
        val h = Scoring.normalizeHostInput(host)
        val u = username.trim()
        val next = cache.filterNot { it.host == h && it.username == u }
        writeEnvelope(key, salt, iterations, next)
        cache = next
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        val key = secretKey ?: return@withContext
        val salt = saltBytes ?: return@withContext
        writeEnvelope(key, salt, iterations, emptyList())
        cache = emptyList()
    }

    private fun deriveKey(passphrase: String, salt: ByteArray, iter: Int): SecretKey {
        val chars = passphrase.toCharArray()
        return try {
            val spec = PBEKeySpec(chars, salt, iter, 256)
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val bytes = factory.generateSecret(spec).encoded
            SecretKeySpec(bytes, "AES")
        } finally {
            chars.fill('\u0000')
        }
    }

    private fun readEnvelope(): VaultEnvelopeV2? {
        return try {
            if (!vaultFile.exists()) return null
            val raw = vaultFile.readText()
            val env = json.decodeFromString<VaultEnvelopeV2>(raw)
            if (env.version != 2 || env.iterations < 10_000 || env.salt.isBlank() || env.iv.isBlank() || env.ct.isBlank()) {
                null
            } else {
                env
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeEnvelope(key: SecretKey, salt: ByteArray, iter: Int, creds: List<VaultCredential>) {
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val plaintext = json.encodeToString(creds).toByteArray(Charsets.UTF_8)
        val ciphertext = cipher.doFinal(plaintext)
        val env = VaultEnvelopeV2(
            version = 2,
            salt = Base64.encodeToString(salt, Base64.NO_WRAP),
            iterations = iter,
            iv = Base64.encodeToString(iv, Base64.NO_WRAP),
            ct = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        )
        vaultFile.parentFile?.mkdirs()
        vaultFile.writeText(json.encodeToString(env))
    }

    private fun decryptEnvelope(key: SecretKey, env: VaultEnvelopeV2): List<VaultCredential> {
        val iv = Base64.decode(env.iv, Base64.NO_WRAP)
        val ct = Base64.decode(env.ct, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(ct)
        return json.decodeFromString<List<VaultCredential>>(String(plain, Charsets.UTF_8))
    }

    companion object {
        private const val PBKDF2_ITERATIONS = 210_000
        private const val SALT_BYTES = 16
        private const val IV_BYTES = 12
    }
}
