package com.example.core

import kotlinx.serialization.Serializable

const val HOME_URL = "minimal://home"
const val MAX_TABS = 10

enum class ActiveView {
    BROWSER,
    HISTORY,
    BOOKMARKS,
    VAULT,
    DOWNLOADS
}

enum class ToastTone {
    DEFAULT,
    ACCENT,
    DANGER,
    SUCCESS
}

@Serializable
data class HistoryEntry(
    val url: String,
    val title: String,
    val lastVisited: Long,
    val visitCount: Int,
    val faviconUrl: String? = null
)

@Serializable
data class BookmarkEntry(
    val url: String,
    val title: String,
    val createdAt: Long
)

enum class DownloadStatus {
    COMPLETED,
    RUNNING,
    FAILED
}

@Serializable
data class DownloadEntry(
    val id: Long,
    val name: String,
    val url: String,
    val mime: String,
    val size: Long,
    val timestamp: Long,
    val status: DownloadStatus,
    val progress: Int? = null,
    val error: String? = null,
    val localPath: String? = null
)

@Serializable
data class VaultCredential(
    val host: String,
    val username: String,
    val password: String
)

@Serializable
data class BlocklistEntry(
    val url: String,
    val hostCount: Int = 0,
    val byteSize: Long = 0L,
    val lastFetched: Long = 0L,
    val lastAttemptAt: Long = 0L,
    val ok: Boolean = false,
    val error: String? = null,
    val etag: String? = null,
    val lastModified: String? = null
)

@Serializable
data class CosmeticEntry(
    val url: String,
    val ruleCount: Int = 0,
    val byteSize: Long = 0L,
    val lastFetched: Long = 0L,
    val lastAttemptAt: Long = 0L,
    val ok: Boolean = false,
    val error: String? = null,
    val etag: String? = null,
    val lastModified: String? = null
)

@Serializable
data class PrefsState(
    val homepage: String = HOME_URL,
    val javaScriptEnabled: Boolean = true,
    val customBlocklist: String = "",
    val customFilters: String = "",
    val disabledHosts: List<String> = emptyList(),
    val desktopHosts: List<String> = emptyList(),
    val removeParams: List<String> = UrlCleaner.DEFAULT_REMOVE_PARAMS,
    val freezeIdleForegroundMinutes: Int = 10,
    val freezeIdleBackgroundMinutes: Int = 2,
    val vaultNeverSaveHosts: List<String> = emptyList(),
    val blocklistAutoRefreshHours: Int = 24
)

@Serializable
data class SavedSession(
    val urls: List<String>,
    val titles: List<String>,
    val jsFlags: List<Boolean>,
    val activeIndex: Int
)

data class TabState(
    val id: Int,
    val url: String,
    val title: String = "",
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val javaScriptEnabled: Boolean = true,
    val frozen: Boolean = false,
    val lastUsedAt: Long = System.currentTimeMillis(),
    val blockedCount: Int = 0,
    val blockedItems: List<String> = emptyList(),
    val loading: Boolean = false,
    val progress: Int = 0,
    val error: String? = null,
    val hasPasswordForm: Boolean = false,
    val passwordFormOrigin: String? = null,
    val readerAvailable: Boolean = false
)

data class PendingCredentialSave(
    val host: String,
    val username: String,
    val password: String
)

data class ToastMessage(
    val id: Long,
    val text: String,
    val tone: ToastTone = ToastTone.DEFAULT
)

data class FilterStats(
    val hosts: Int = 0,
    val thirdPartyHosts: Int = 0,
    val allowHosts: Int = 0,
    val patterns: Int = 0,
    val exceptions: Int = 0,
    val cosmetics: Int = 0
)

@Serializable
sealed class ReaderBlock {
    @Serializable
    data class Heading(val level: Int, val text: String) : ReaderBlock()

    @Serializable
    data class Paragraph(val text: String) : ReaderBlock()

    @Serializable
    data class Quote(val text: String) : ReaderBlock()

    @Serializable
    data class Code(val text: String) : ReaderBlock()

    @Serializable
    data class ListBlock(val ordered: Boolean, val items: List<String>) : ReaderBlock()

    @Serializable
    data class ImageBlock(val src: String, val alt: String) : ReaderBlock()
}

data class ReadableArticle(
    val title: String,
    val byline: String?,
    val siteName: String,
    val url: String,
    val readingMinutes: Int,
    val wordCount: Int,
    val blocks: List<ReaderBlock>
)

enum class FilterKind {
    BLOCKLIST,
    COSMETIC
}

data class FilterPreset(
    val id: String,
    val name: String,
    val description: String,
    val kind: FilterKind,
    val url: String
)
