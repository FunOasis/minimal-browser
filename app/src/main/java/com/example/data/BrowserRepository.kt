package com.example.data

import android.content.Context
import com.example.core.AdBlockParser
import com.example.core.BlocklistEntry
import com.example.core.BookmarkEntry
import com.example.core.CosmeticEntry
import com.example.core.CosmeticRules
import com.example.core.DomainScopedRule
import com.example.core.DownloadEntry
import com.example.core.DownloadStatus
import com.example.core.HistoryEntry
import com.example.core.ParsedSubscriptionList
import com.example.core.PrefsState
import com.example.core.SavedSession
import com.example.core.Scoring
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

data class MergedBlocklists(
    val hosts: Set<String>,
    val thirdPartyHosts: Set<String>,
    val allowHosts: Set<String>,
    val scopedBlocks: List<DomainScopedRule>,
    val scopedAllows: List<DomainScopedRule>
)

class BrowserRepository(context: Context) {
    private val db = AppDatabase.get(context)
    private val prefsStore = BrowserPreferences(context)
    private val blocklistDir = File(context.filesDir, "blocklists").apply { mkdirs() }
    private val cosmeticDir = File(context.filesDir, "cosmetics").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true }

    val historyFlow: Flow<List<HistoryEntry>> =
        db.historyDao().observeAll().map { list -> list.map { it.toModel() } }

    val bookmarksFlow: Flow<List<BookmarkEntry>> =
        db.bookmarkDao().observeAll().map { list -> list.map { it.toModel() } }

    val downloadsFlow: Flow<List<DownloadEntry>> =
        db.downloadDao().observeAll().map { list -> list.map { it.toModel() } }

    val blocklistsFlow: Flow<List<BlocklistEntry>> =
        db.blocklistDao().observeAll().map { list -> list.map { it.toModel() } }

    val cosmeticsFlow: Flow<List<CosmeticEntry>> =
        db.cosmeticDao().observeAll().map { list -> list.map { it.toModel() } }

    fun loadPrefs(): PrefsState = prefsStore.loadPrefs()
    fun savePrefs(state: PrefsState) = prefsStore.savePrefs(state)
    fun loadSession(): SavedSession? = prefsStore.loadSession()
    fun saveSession(session: SavedSession) = prefsStore.saveSession(session)
    fun clearSession() = prefsStore.clearSession()

    // History
    suspend fun recordHistory(url: String, title: String, faviconUrl: String? = null) {
        if (!Scoring.isSafeHttpUrl(url)) return
        val existing = db.historyDao().getByUrl(url)
        val cleanTitle = title.trim().ifEmpty { existing?.title ?: Scoring.prettyHost(url).ifEmpty { url } }
        db.historyDao().upsert(
            HistoryEntity(
                url = url,
                title = cleanTitle,
                lastVisited = System.currentTimeMillis(),
                visitCount = (existing?.visitCount ?: 0) + 1,
                faviconUrl = faviconUrl ?: existing?.faviconUrl
            )
        )
    }

    suspend fun removeHistory(url: String) = db.historyDao().deleteByUrl(url)

    suspend fun clearHistoryOlderThan(days: Int): Int {
        if (days <= 0) return 0
        val cutoff = System.currentTimeMillis() - days * 24L * 60L * 60L * 1000L
        return db.historyDao().deleteOlderThan(cutoff)
    }

    suspend fun clearAllHistory() = db.historyDao().clearAll()

    // Bookmarks
    suspend fun toggleBookmark(url: String, title: String): Boolean {
        if (!Scoring.isSafeHttpUrl(url)) return false
        val existing = db.bookmarkDao().getByUrl(url)
        return if (existing != null) {
            db.bookmarkDao().deleteByUrl(url)
            false
        } else {
            db.bookmarkDao().upsert(
                BookmarkEntity(
                    url = url,
                    title = title.trim().ifEmpty { Scoring.prettyHost(url).ifEmpty { url } },
                    createdAt = System.currentTimeMillis()
                )
            )
            true
        }
    }

    suspend fun replaceBookmarks(entries: List<BookmarkEntry>) {
        db.bookmarkDao().clearAll()
        if (entries.isNotEmpty()) {
            db.bookmarkDao().upsertAll(entries.map { BookmarkEntity(it.url, it.title, it.createdAt) })
        }
    }

    suspend fun removeBookmark(url: String) = db.bookmarkDao().deleteByUrl(url)
    suspend fun clearAllBookmarks() = db.bookmarkDao().clearAll()

    // Downloads
    suspend fun upsertDownload(entry: DownloadEntry) {
        db.downloadDao().upsert(
            DownloadEntity(
                id = entry.id,
                name = entry.name,
                url = entry.url,
                mime = entry.mime,
                size = entry.size,
                timestamp = entry.timestamp,
                status = entry.status.name,
                progress = entry.progress,
                error = entry.error,
                localPath = entry.localPath
            )
        )
    }

    suspend fun removeDownload(id: Long) = db.downloadDao().deleteById(id)
    suspend fun clearCompletedDownloads() = db.downloadDao().clearCompleted()
    suspend fun clearAllDownloads() = db.downloadDao().clearAll()

    // Blocklist warehouse
    private fun keyHash(url: String): String {
        var h = 2166136261u
        for (c in url) {
            h = h xor c.code.toUInt()
            h *= 16777619u
        }
        return h.toString(16)
    }

    private fun blocklistFile(url: String) = File(blocklistDir, "${keyHash(url)}.json")
    private fun cosmeticFile(url: String) = File(cosmeticDir, "${keyHash(url)}.txt")

    suspend fun fetchAndSaveBlocklist(url: String, existing: BlocklistEntry? = null): BlocklistEntry =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            when (val res = ListFetcher.fetchList(url, existing?.etag, existing?.lastModified)) {
                is FetchListResult.NotModified -> {
                    val updated = (existing ?: BlocklistEntry(url = url)).copy(
                        lastAttemptAt = now,
                        ok = true,
                        error = null,
                        etag = res.etag,
                        lastModified = res.lastModified
                    )
                    db.blocklistDao().upsert(updated.toEntity())
                    updated
                }
                is FetchListResult.Ok -> {
                    val parsed = AdBlockParser.parseSubscriptionList(res.body)
                    blocklistFile(url).writeText(json.encodeToString(parsed))
                    val count = parsed.hosts.size + parsed.thirdPartyHosts.size + parsed.scopedBlocks.size
                    val updated = BlocklistEntry(
                        url = url,
                        hostCount = count,
                        byteSize = res.byteSize,
                        lastFetched = now,
                        lastAttemptAt = now,
                        ok = true,
                        error = null,
                        etag = res.etag,
                        lastModified = res.lastModified
                    )
                    db.blocklistDao().upsert(updated.toEntity())
                    updated
                }
                is FetchListResult.Error -> {
                    val updated = (existing ?: BlocklistEntry(url = url)).copy(
                        lastAttemptAt = now,
                        ok = existing?.ok ?: false,
                        error = res.message
                    )
                    db.blocklistDao().upsert(updated.toEntity())
                    updated
                }
            }
        }

    suspend fun fetchAndSaveCosmetic(url: String, existing: CosmeticEntry? = null): CosmeticEntry =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            when (val res = ListFetcher.fetchList(url, existing?.etag, existing?.lastModified)) {
                is FetchListResult.NotModified -> {
                    val updated = (existing ?: CosmeticEntry(url = url)).copy(
                        lastAttemptAt = now,
                        ok = true,
                        error = null,
                        etag = res.etag,
                        lastModified = res.lastModified
                    )
                    db.cosmeticDao().upsert(updated.toEntity())
                    updated
                }
                is FetchListResult.Ok -> {
                    val parsed = CosmeticRules.parse(res.body)
                    cosmeticFile(url).writeText(res.body)
                    val updated = CosmeticEntry(
                        url = url,
                        ruleCount = parsed.totalCount,
                        byteSize = res.byteSize,
                        lastFetched = now,
                        lastAttemptAt = now,
                        ok = true,
                        error = null,
                        etag = res.etag,
                        lastModified = res.lastModified
                    )
                    db.cosmeticDao().upsert(updated.toEntity())
                    updated
                }
                is FetchListResult.Error -> {
                    val updated = (existing ?: CosmeticEntry(url = url)).copy(
                        lastAttemptAt = now,
                        ok = existing?.ok ?: false,
                        error = res.message
                    )
                    db.cosmeticDao().upsert(updated.toEntity())
                    updated
                }
            }
        }

    suspend fun removeBlocklist(url: String) = withContext(Dispatchers.IO) {
        blocklistFile(url).delete()
        db.blocklistDao().deleteByUrl(url)
    }

    suspend fun removeCosmetic(url: String) = withContext(Dispatchers.IO) {
        cosmeticFile(url).delete()
        db.cosmeticDao().deleteByUrl(url)
    }

    suspend fun loadMergedBlocklists(): MergedBlocklists = withContext(Dispatchers.IO) {
        val entries = db.blocklistDao().getAll()
        val hosts = HashSet<String>()
        val thirdParty = HashSet<String>()
        val allows = HashSet<String>()
        val scopedBlocks = ArrayList<DomainScopedRule>()
        val scopedAllows = ArrayList<DomainScopedRule>()

        for (e in entries) {
            if (!e.ok) continue
            val f = blocklistFile(e.url)
            if (!f.exists()) continue
            runCatching {
                val parsed = json.decodeFromString<ParsedSubscriptionList>(f.readText())
                hosts.addAll(parsed.hosts)
                thirdParty.addAll(parsed.thirdPartyHosts)
                allows.addAll(parsed.allowHosts)
                scopedBlocks.addAll(parsed.scopedBlocks)
                scopedAllows.addAll(parsed.scopedAllows)
            }
        }
        MergedBlocklists(hosts, thirdParty, allows, scopedBlocks, scopedAllows)
    }

    suspend fun loadMergedCosmetics(): CosmeticRules = withContext(Dispatchers.IO) {
        val entries = db.cosmeticDao().getAll()
        val sb = StringBuilder()
        for (e in entries) {
            if (!e.ok) continue
            val f = cosmeticFile(e.url)
            if (!f.exists()) continue
            runCatching {
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(f.readText())
            }
        }
        if (sb.isEmpty()) CosmeticRules.EMPTY else CosmeticRules.parse(sb.toString())
    }

    suspend fun getBlocklistEntries(): List<BlocklistEntry> =
        db.blocklistDao().getAll().map { it.toModel() }

    suspend fun getCosmeticEntries(): List<CosmeticEntry> =
        db.cosmeticDao().getAll().map { it.toModel() }

    suspend fun clearAllBrowserData() = withContext(Dispatchers.IO) {
        db.historyDao().clearAll()
        db.bookmarkDao().clearAll()
        db.downloadDao().clearAll()
        db.blocklistDao().clearAll()
        db.cosmeticDao().clearAll()
        blocklistDir.listFiles()?.forEach { it.delete() }
        cosmeticDir.listFiles()?.forEach { it.delete() }
        prefsStore.clearSession()
        prefsStore.savePrefs(PrefsState())
    }

    private fun BlocklistEntry.toEntity() = BlocklistEntity(
        url, hostCount, byteSize, lastFetched, lastAttemptAt, ok, error, etag, lastModified
    )

    private fun CosmeticEntry.toEntity() = CosmeticEntity(
        url, ruleCount, byteSize, lastFetched, lastAttemptAt, ok, error, etag, lastModified
    )
}
