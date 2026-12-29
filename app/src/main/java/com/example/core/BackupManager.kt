package com.example.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BackupPayload(
    val version: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val prefs: PrefsState = PrefsState(),
    val bookmarks: List<BookmarkEntry> = emptyList(),
    val subscriptionUrls: List<String> = emptyList(),
    val cosmeticUrls: List<String> = emptyList()
)

sealed class BackupParseResult {
    data class Success(val payload: BackupPayload) : BackupParseResult()
    data class Failure(val error: String) : BackupParseResult()
}

/**
 * Builds and validates portable JSON backups of settings, bookmarks, and filter URLs.
 * Password vault credentials are intentionally excluded so plaintext secrets are never exported.
 */
object BackupManager {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun sanitizeStringList(list: List<String>, max: Int = 500): List<String> =
        list.asSequence()
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && it.length <= 253 }
            .distinct()
            .take(max)
            .sorted()
            .toList()

    fun buildJson(
        prefs: PrefsState,
        bookmarks: List<BookmarkEntry>,
        blocklistEntries: List<BlocklistEntry>,
        cosmeticEntries: List<CosmeticEntry>
    ): String {
        val payload = BackupPayload(
            version = 1,
            exportedAt = System.currentTimeMillis(),
            prefs = prefs,
            bookmarks = bookmarks.take(500),
            subscriptionUrls = blocklistEntries.map { it.url }.take(100),
            cosmeticUrls = cosmeticEntries.map { it.url }.take(100)
        )
        return json.encodeToString(payload)
    }

    fun parseJson(rawJson: String): BackupParseResult {
        val parsed = try {
            json.decodeFromString<BackupPayload>(rawJson)
        } catch (_: Exception) {
            return BackupParseResult.Failure("Invalid JSON backup file.")
        }

        if (parsed.version != 1) {
            return BackupParseResult.Failure("Unsupported backup version.")
        }

        val p = parsed.prefs
        val sanitizedPrefs = PrefsState(
            homepage = HOME_URL,
            javaScriptEnabled = p.javaScriptEnabled,
            customBlocklist = p.customBlocklist.take(200_000),
            customFilters = p.customFilters.take(200_000),
            disabledHosts = sanitizeStringList(p.disabledHosts),
            desktopHosts = sanitizeStringList(p.desktopHosts),
            removeParams = if (p.removeParams.isNotEmpty()) {
                sanitizeStringList(p.removeParams, 200)
            } else {
                UrlCleaner.DEFAULT_REMOVE_PARAMS
            },
            freezeIdleForegroundMinutes = p.freezeIdleForegroundMinutes.coerceIn(0, 1440),
            freezeIdleBackgroundMinutes = p.freezeIdleBackgroundMinutes.coerceIn(0, 1440),
            vaultNeverSaveHosts = sanitizeStringList(p.vaultNeverSaveHosts),
            blocklistAutoRefreshHours = p.blocklistAutoRefreshHours.coerceIn(0, 720)
        )

        val seenUrls = HashSet<String>()
        val sanitizedBookmarks = parsed.bookmarks.mapNotNull { b ->
            val u = b.url.trim()
            if (!Scoring.isSafeHttpUrl(u) || !seenUrls.add(u)) return@mapNotNull null
            BookmarkEntry(
                url = u,
                title = b.title.trim().take(240).ifEmpty { u },
                createdAt = if (b.createdAt > 0L) b.createdAt else System.currentTimeMillis()
            )
        }.take(500)

        val subUrls = parsed.subscriptionUrls.filter { Scoring.isSafeHttpUrl(it) }.distinct().take(100)
        val cosUrls = parsed.cosmeticUrls.filter { Scoring.isSafeHttpUrl(it) }.distinct().take(100)

        return BackupParseResult.Success(
            BackupPayload(
                version = 1,
                exportedAt = parsed.exportedAt,
                prefs = sanitizedPrefs,
                bookmarks = sanitizedBookmarks,
                subscriptionUrls = subUrls,
                cosmeticUrls = cosUrls
            )
        )
    }
}
