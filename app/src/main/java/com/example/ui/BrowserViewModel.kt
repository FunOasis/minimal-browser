package com.example.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.MinimalBrowserApp
import com.example.browser.TabWebViewManager
import com.example.browser.WebViewCallbacks
import com.example.core.ActiveView
import com.example.core.BackupManager
import com.example.core.BackupParseResult
import com.example.core.BlocklistEntry
import com.example.core.BookmarkEntry
import com.example.core.CosmeticEntry
import com.example.core.CosmeticRules
import com.example.core.DownloadEntry
import com.example.core.DownloadStatus
import com.example.core.FilterStats
import com.example.core.HOME_URL
import com.example.core.HistoryEntry
import com.example.core.MAX_TABS
import com.example.core.PendingCredentialSave
import com.example.core.PrefsState
import com.example.core.ReadableArticle
import com.example.core.SavedSession
import com.example.core.Scoring
import com.example.core.TabState
import com.example.core.ToastMessage
import com.example.core.ToastTone
import com.example.core.UrlCleaner
import com.example.core.VaultCredential
import com.example.data.FileDownloader
import com.example.data.VaultStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class BrowserViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MinimalBrowserApp
    private val repository = app.repository
    private val vaultStore = app.vaultStore
    private val adBlocker = app.adBlocker
    private val downloader = FileDownloader(application)

    private val tabIdGen = AtomicInteger(1)
    private val toastIdGen = AtomicLong(1L)
    private val downloadIdGen = AtomicLong(System.currentTimeMillis())

    @Volatile private var cosmeticRules: CosmeticRules = CosmeticRules.EMPTY
    private val readerArticles = HashMap<Int, ReadableArticle>()

    private val _prefs = MutableStateFlow(repository.loadPrefs())
    val prefs: StateFlow<PrefsState> = _prefs.asStateFlow()

    val history: StateFlow<List<HistoryEntry>> = repository.historyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val bookmarks: StateFlow<List<BookmarkEntry>> = repository.bookmarksFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloads: StateFlow<List<DownloadEntry>> = repository.downloadsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val blocklistEntries: StateFlow<List<BlocklistEntry>> = repository.blocklistsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cosmeticEntries: StateFlow<List<CosmeticEntry>> = repository.cosmeticsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _tabs = MutableStateFlow<List<TabState>>(emptyList())
    val tabs: StateFlow<List<TabState>> = _tabs.asStateFlow()

    private val _activeIndex = MutableStateFlow(0)
    val activeIndex: StateFlow<Int> = _activeIndex.asStateFlow()

    private val _activeView = MutableStateFlow(ActiveView.BROWSER)
    val activeView: StateFlow<ActiveView> = _activeView.asStateFlow()

    private val _vaultStatus = MutableStateFlow(vaultStore.init())
    val vaultStatus: StateFlow<VaultStatus> = _vaultStatus.asStateFlow()

    private val _credentials = MutableStateFlow<List<VaultCredential>>(emptyList())
    val credentials: StateFlow<List<VaultCredential>> = _credentials.asStateFlow()

    private val _pendingSave = MutableStateFlow<PendingCredentialSave?>(null)
    val pendingSave: StateFlow<PendingCredentialSave?> = _pendingSave.asStateFlow()

    private val _vaultPillDismissedFor = MutableStateFlow<String?>(null)
    val vaultPillDismissedFor: StateFlow<String?> = _vaultPillDismissedFor.asStateFlow()

    private val _readerActiveTabId = MutableStateFlow<Int?>(null)
    val readerActiveTabId: StateFlow<Int?> = _readerActiveTabId.asStateFlow()

    private val _activeReaderArticle = MutableStateFlow<ReadableArticle?>(null)
    val activeReaderArticle: StateFlow<ReadableArticle?> = _activeReaderArticle.asStateFlow()

    private val _findOpen = MutableStateFlow(false)
    val findOpen: StateFlow<Boolean> = _findOpen.asStateFlow()

    private val _findQuery = MutableStateFlow("")
    val findQuery: StateFlow<String> = _findQuery.asStateFlow()

    private val _findActive = MutableStateFlow(0)
    val findActive: StateFlow<Int> = _findActive.asStateFlow()

    private val _findTotal = MutableStateFlow(0)
    val findTotal: StateFlow<Int> = _findTotal.asStateFlow()

    private val _filterStats = MutableStateFlow(FilterStats())
    val filterStats: StateFlow<FilterStats> = _filterStats.asStateFlow()

    private val _filtersSaving = MutableStateFlow(false)
    val filtersSaving: StateFlow<Boolean> = _filtersSaving.asStateFlow()

    private val _toasts = MutableStateFlow<List<ToastMessage>>(emptyList())
    val toasts: StateFlow<List<ToastMessage>> = _toasts.asStateFlow()

    val webViewManager = TabWebViewManager(
        context = application,
        adBlocker = adBlocker,
        callbacks = WebViewCallbacks(
            onPageStarted = { tabId, url -> handlePageStarted(tabId, url) },
            onPageFinished = { tabId, url, title -> handlePageFinished(tabId, url, title) },
            onTitleChanged = { tabId, title -> updateTab(tabId) { it.copy(title = title) } },
            onProgressChanged = { tabId, progress ->
                updateTab(tabId) { it.copy(progress = progress, loading = progress in 1..99) }
            },
            onHistoryStateChanged = { tabId, canBack, canForward ->
                updateTab(tabId) { it.copy(canGoBack = canBack, canGoForward = canForward) }
            },
            onBlockedRequest = { tabId, blockedUrl -> handleBlockedRequest(tabId, blockedUrl) },
            onPageError = { tabId, msg ->
                updateTab(tabId) { it.copy(loading = false, error = msg) }
            },
            onDownloadRequested = { url, name, mime, len -> startDownload(url, name, mime, len) },
            onPasswordFormDetected = { tabId, origin ->
                updateTab(tabId) { it.copy(hasPasswordForm = true, passwordFormOrigin = origin) }
            },
            onCredentialSubmitted = { _, host, username, password ->
                handleCredentialSubmitted(host, username, password)
            },
            onReaderAvailability = { tabId, article ->
                if (article != null) readerArticles[tabId] = article else readerArticles.remove(tabId)
                updateTab(tabId) { it.copy(readerAvailable = article != null) }
                if (_readerActiveTabId.value == tabId) {
                    _activeReaderArticle.value = article
                }
            },
            onFindResult = { active, total ->
                _findActive.value = active
                _findTotal.value = total
            },
            shouldRemoveParams = { _prefs.value.removeParams },
            isDesktopHost = { host ->
                val list = _prefs.value.desktopHosts
                val parent = Scoring.mobileSubdomainParent(host)
                Scoring.hostInList(host, list) || (parent != null && Scoring.hostInList(parent, list))
            },
            getCosmeticRules = { cosmeticRules }
        )
    )

    init {
        restoreSession()
        viewModelScope.launch {
            rebuildBlockerEngine()
            maybeAutoRefreshLists()
        }
        startIdleFreezeLoop()
    }

    private fun restoreSession() {
        val session = repository.loadSession()
        val initialPrefs = _prefs.value
        if (session != null && session.urls.isNotEmpty()) {
            val restored = session.urls.take(MAX_TABS).mapIndexed { idx, url ->
                TabState(
                    id = tabIdGen.getAndIncrement(),
                    url = url.ifBlank { HOME_URL },
                    title = session.titles.getOrNull(idx).orEmpty(),
                    javaScriptEnabled = session.jsFlags.getOrNull(idx) ?: initialPrefs.javaScriptEnabled,
                    frozen = idx != session.activeIndex.coerceIn(0, session.urls.lastIndex) && url != HOME_URL
                )
            }
            _tabs.value = restored
            _activeIndex.value = session.activeIndex.coerceIn(0, restored.lastIndex)
            val active = restored[_activeIndex.value]
            if (active.url != HOME_URL) {
                webViewManager.recordCurrentUrl(active.id, active.url)
                webViewManager.loadUrl(active.id, active.url, active.javaScriptEnabled)
            }
        } else {
            _tabs.value = listOf(
                TabState(
                    id = tabIdGen.getAndIncrement(),
                    url = HOME_URL,
                    javaScriptEnabled = initialPrefs.javaScriptEnabled
                )
            )
            _activeIndex.value = 0
        }
    }

    private fun persistSession() {
        val current = _tabs.value
        if (current.isEmpty()) return
        repository.saveSession(
            SavedSession(
                urls = current.map { it.url },
                titles = current.map { it.title },
                jsFlags = current.map { it.javaScriptEnabled },
                activeIndex = _activeIndex.value.coerceIn(0, current.lastIndex)
            )
        )
    }

    private fun startIdleFreezeLoop() {
        viewModelScope.launch {
            while (true) {
                delay(30_000L)
                freezeIdleTabs(isBackgrounded = false)
            }
        }
    }

    fun onAppBackgrounded() {
        freezeIdleTabs(isBackgrounded = true)
        lockVault(showNotice = false)
        persistSession()
    }

    private fun freezeIdleTabs(isBackgrounded: Boolean) {
        val now = System.currentTimeMillis()
        val p = _prefs.value
        val activeIdx = _activeIndex.value
        _tabs.update { list ->
            list.mapIndexed { idx, tab ->
                if (tab.frozen || tab.url == HOME_URL) return@mapIndexed tab
                val freeze = Scoring.shouldFreezeTab(
                    isActive = idx == activeIdx,
                    isBackgrounded = isBackgrounded,
                    lastUsedAt = tab.lastUsedAt,
                    now = now,
                    freezeIdleForegroundMinutes = p.freezeIdleForegroundMinutes,
                    freezeIdleBackgroundMinutes = p.freezeIdleBackgroundMinutes
                )
                if (freeze) {
                    webViewManager.destroyTab(tab.id)
                    tab.copy(frozen = true, loading = false)
                } else {
                    tab
                }
            }
        }
    }

    private fun updateTab(tabId: Int, transform: (TabState) -> TabState) {
        _tabs.update { list -> list.map { if (it.id == tabId) transform(it) else it } }
    }

    fun activeTab(): TabState? {
        val list = _tabs.value
        val idx = _activeIndex.value
        return list.getOrNull(idx) ?: list.firstOrNull()
    }

    fun notify(text: String, tone: ToastTone = ToastTone.DEFAULT) {
        val id = toastIdGen.getAndIncrement()
        _toasts.update { prev -> (prev.takeLast(2)) + ToastMessage(id, text, tone) }
        viewModelScope.launch {
            delay(2600L)
            _toasts.update { prev -> prev.filterNot { it.id == id } }
        }
    }

    fun copyToClipboard(text: String, label: String = "URL") {
        val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        notify("Copied to clipboard")
    }

    // Navigation & Tabs
    fun setActiveView(view: ActiveView) {
        _activeView.value = view
    }

    fun navigate(rawInput: String) {
        val tab = activeTab() ?: return
        val normalized = Scoring.normalizeUrlInput(rawInput)
        val target = if (normalized == HOME_URL) HOME_URL else UrlCleaner.cleanUrl(normalized, _prefs.value.removeParams)
        if (_readerActiveTabId.value == tab.id) exitReaderMode()
        closeFind()
        _activeView.value = ActiveView.BROWSER
        _vaultPillDismissedFor.value = null

        updateTab(tab.id) {
            it.copy(
                url = target,
                title = if (target == HOME_URL) "" else it.title,
                frozen = false,
                lastUsedAt = System.currentTimeMillis(),
                blockedCount = 0,
                blockedItems = emptyList(),
                error = null,
                hasPasswordForm = false,
                passwordFormOrigin = null,
                readerAvailable = false,
                loading = target != HOME_URL,
                progress = if (target == HOME_URL) 0 else 10
            )
        }
        webViewManager.recordCurrentUrl(tab.id, target)
        if (target == HOME_URL) {
            webViewManager.destroyTab(tab.id)
        } else {
            webViewManager.loadUrl(tab.id, target, tab.javaScriptEnabled)
        }
        persistSession()
    }

    fun openInNewTab(rawUrl: String) {
        val normalized = Scoring.normalizeUrlInput(rawUrl)
        val target = if (normalized == HOME_URL) HOME_URL else UrlCleaner.cleanUrl(normalized, _prefs.value.removeParams)
        val newTab = TabState(
            id = tabIdGen.getAndIncrement(),
            url = target,
            javaScriptEnabled = _prefs.value.javaScriptEnabled,
            lastUsedAt = System.currentTimeMillis(),
            loading = target != HOME_URL,
            progress = if (target == HOME_URL) 0 else 10
        )
        _tabs.update { current ->
            val trimmed = if (current.size >= MAX_TABS) {
                val evictIdx = current.indices
                    .filter { it != _activeIndex.value }
                    .minByOrNull { current[it].lastUsedAt } ?: 0
                webViewManager.destroyTab(current[evictIdx].id)
                current.filterIndexed { index, _ -> index != evictIdx }
            } else {
                current
            }
            trimmed + newTab
        }
        _activeIndex.value = _tabs.value.lastIndex
        _activeView.value = ActiveView.BROWSER
        closeFind()
        exitReaderMode()
        if (target != HOME_URL) {
            webViewManager.recordCurrentUrl(newTab.id, target)
            webViewManager.loadUrl(newTab.id, target, newTab.javaScriptEnabled)
        }
        persistSession()
    }

    fun selectTab(index: Int) {
        val list = _tabs.value
        if (index !in list.indices) return
        _activeIndex.value = index
        closeFind()
        exitReaderMode()
        val tab = list[index]
        updateTab(tab.id) { it.copy(lastUsedAt = System.currentTimeMillis(), frozen = false) }
        if (tab.frozen && tab.url != HOME_URL) {
            webViewManager.recordCurrentUrl(tab.id, tab.url)
            webViewManager.loadUrl(tab.id, tab.url, tab.javaScriptEnabled)
        }
        persistSession()
    }

    fun closeTab(index: Int) {
        val list = _tabs.value
        if (index !in list.indices) return
        val closing = list[index]
        webViewManager.destroyTab(closing.id)
        readerArticles.remove(closing.id)
        if (_readerActiveTabId.value == closing.id) exitReaderMode()

        if (list.size == 1) {
            val fresh = TabState(
                id = tabIdGen.getAndIncrement(),
                url = HOME_URL,
                javaScriptEnabled = _prefs.value.javaScriptEnabled
            )
            _tabs.value = listOf(fresh)
            _activeIndex.value = 0
        } else {
            val next = list.filterIndexed { i, _ -> i != index }
            _tabs.value = next
            val curActive = _activeIndex.value
            _activeIndex.value = when {
                index < curActive -> curActive - 1
                curActive >= next.size -> next.lastIndex
                else -> curActive
            }
        }
        persistSession()
    }

    fun goHome() = navigate(HOME_URL)

    fun reload() {
        val tab = activeTab() ?: return
        if (tab.url == HOME_URL) return
        updateTab(tab.id) { it.copy(blockedCount = 0, blockedItems = emptyList(), error = null, loading = true, progress = 12) }
        val wv = webViewManager.get(tab.id)
        if (wv != null) {
            webViewManager.applyDesktopUa(tab.id, tab.url)
            wv.reload()
        } else {
            webViewManager.loadUrl(tab.id, tab.url, tab.javaScriptEnabled)
        }
    }

    fun goBack() {
        val tab = activeTab() ?: return
        if (_readerActiveTabId.value == tab.id) {
            exitReaderMode()
            return
        }
        val wv = webViewManager.get(tab.id)
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        }
    }

    fun goForward() {
        val tab = activeTab() ?: return
        val wv = webViewManager.get(tab.id)
        if (wv != null && wv.canGoForward()) {
            wv.goForward()
        }
    }

    fun toggleTabJs() {
        val tab = activeTab() ?: return
        val next = !tab.javaScriptEnabled
        updateTab(tab.id) { it.copy(javaScriptEnabled = next) }
        webViewManager.setJavaScriptEnabled(tab.id, next)
        if (tab.url != HOME_URL) reload()
        persistSession()
        notify(if (next) "JavaScript enabled for this tab" else "JavaScript disabled for this tab")
    }

    private fun handlePageStarted(tabId: Int, url: String) {
        webViewManager.recordCurrentUrl(tabId, url)
        updateTab(tabId) {
            it.copy(
                url = url,
                loading = true,
                progress = 15,
                error = null,
                blockedCount = 0,
                blockedItems = emptyList(),
                hasPasswordForm = false,
                passwordFormOrigin = null,
                readerAvailable = false
            )
        }
    }

    private fun handlePageFinished(tabId: Int, url: String, title: String) {
        webViewManager.recordCurrentUrl(tabId, url)
        updateTab(tabId) {
            it.copy(
                url = url,
                title = title.ifBlank { it.title },
                loading = false,
                progress = 100
            )
        }
        if (Scoring.isSafeHttpUrl(url)) {
            viewModelScope.launch {
                repository.recordHistory(url, title)
            }
        }
        persistSession()
    }

    private fun handleBlockedRequest(tabId: Int, blockedUrl: String) {
        val host = Scoring.prettyHost(blockedUrl).ifBlank { blockedUrl.take(64) }
        updateTab(tabId) {
            val nextItems = if (it.blockedItems.size < 120 && host !in it.blockedItems) {
                it.blockedItems + host
            } else {
                it.blockedItems
            }
            it.copy(blockedCount = it.blockedCount + 1, blockedItems = nextItems)
        }
    }

    // Reader mode
    fun toggleReaderMode() {
        val tab = activeTab() ?: return
        if (_readerActiveTabId.value == tab.id) {
            exitReaderMode()
            return
        }
        val cached = readerArticles[tab.id]
        if (cached != null) {
            _readerActiveTabId.value = tab.id
            _activeReaderArticle.value = cached
            return
        }
        webViewManager.extractReaderArticle(tab.id) { article ->
            if (article != null) {
                readerArticles[tab.id] = article
                _readerActiveTabId.value = tab.id
                _activeReaderArticle.value = article
            } else {
                notify("Reader mode not available for this page")
            }
        }
    }

    fun exitReaderMode() {
        _readerActiveTabId.value = null
        _activeReaderArticle.value = null
    }

    // Find in page
    fun openFind() {
        _findOpen.value = true
    }

    fun updateFindQuery(q: String) {
        _findQuery.value = q
        val tab = activeTab() ?: return
        webViewManager.findAll(tab.id, q)
    }

    fun findNext(forward: Boolean) {
        val tab = activeTab() ?: return
        webViewManager.findNext(tab.id, forward)
    }

    fun closeFind() {
        _findOpen.value = false
        _findQuery.value = ""
        _findActive.value = 0
        _findTotal.value = 0
        activeTab()?.let { webViewManager.clearFind(it.id) }
    }

    // Bookmarks & History
    fun toggleBookmarkCurrent() {
        val tab = activeTab() ?: return
        if (!Scoring.isSafeHttpUrl(tab.url)) return
        viewModelScope.launch {
            val added = repository.toggleBookmark(tab.url, tab.title)
            notify(if (added) "Bookmarked" else "Bookmark removed", if (added) ToastTone.SUCCESS else ToastTone.DEFAULT)
        }
    }

    fun deleteBookmark(url: String) = viewModelScope.launch {
        repository.removeBookmark(url)
        notify("Bookmark removed")
    }

    fun clearAllBookmarks() = viewModelScope.launch {
        repository.clearAllBookmarks()
        notify("Bookmarks cleared")
    }

    fun deleteHistory(url: String) = viewModelScope.launch {
        repository.removeHistory(url)
        notify("Removed from history")
    }

    fun clearHistoryOlderThan(days: Int) = viewModelScope.launch {
        val removed = repository.clearHistoryOlderThan(days)
        notify("Removed $removed older entr${if (removed == 1) "y" else "ies"}")
    }

    fun clearAllHistory() = viewModelScope.launch {
        repository.clearAllHistory()
        notify("History cleared")
    }

    // Downloads
    fun startDownload(url: String, fileName: String, mime: String = "application/octet-stream", expectedSize: Long = 0L) {
        val id = downloadIdGen.getAndIncrement()
        val entry = DownloadEntry(
            id = id,
            name = Scoring.sanitizeFilename(fileName),
            url = url,
            mime = mime,
            size = expectedSize.coerceAtLeast(0L),
            timestamp = System.currentTimeMillis(),
            status = DownloadStatus.RUNNING,
            progress = 0
        )
        notify("Downloading ${entry.name}", ToastTone.ACCENT)
        val job = viewModelScope.launch {
            repository.upsertDownload(entry)
            val result = downloader.download(entry) { progressEntry ->
                launch { repository.upsertDownload(progressEntry) }
            }
            repository.upsertDownload(result)
            if (result.status == DownloadStatus.COMPLETED) {
                notify("Downloaded ${result.name}", ToastTone.SUCCESS)
            } else {
                notify("Download failed: ${result.error ?: "error"}", ToastTone.DANGER)
            }
        }
        downloader.registerJob(id, job)
    }

    fun cancelDownload(id: Long) {
        downloader.cancel(id)
        viewModelScope.launch {
            val cur = downloads.value.firstOrNull { it.id == id }
            if (cur != null) {
                repository.upsertDownload(cur.copy(status = DownloadStatus.FAILED, error = "Cancelled"))
            }
            notify("Download cancelled")
        }
    }

    fun deleteDownload(id: Long) = viewModelScope.launch {
        repository.removeDownload(id)
    }

    fun clearCompletedDownloads() = viewModelScope.launch {
        repository.clearCompletedDownloads()
        notify("Cleared completed downloads")
    }

    // Site settings & prefs
    private fun updatePrefs(transform: (PrefsState) -> PrefsState) {
        val next = transform(_prefs.value)
        _prefs.value = next
        repository.savePrefs(next)
    }

    fun toggleDesktopForCurrent() {
        val tab = activeTab() ?: return
        val host = Scoring.prettyHost(tab.url)
        if (host.isEmpty()) return
        val key = Scoring.mobileSubdomainParent(host) ?: host
        updatePrefs { p ->
            val next = if (Scoring.hostInList(host, p.desktopHosts)) {
                p.desktopHosts.filterNot { it == host || it == key }
            } else {
                (p.desktopHosts + key).distinct().sorted()
            }
            p.copy(desktopHosts = next)
        }
        reload()
        val nowDesktop = Scoring.hostInList(host, _prefs.value.desktopHosts)
        notify(if (nowDesktop) "Desktop site enabled for $key" else "Mobile site restored for $key")
    }

    fun toggleBlockingForCurrent() {
        val tab = activeTab() ?: return
        val host = Scoring.prettyHost(tab.url)
        if (host.isEmpty()) return
        toggleDisabledHost(host)
        reload()
    }

    fun toggleDisabledHost(host: String) {
        val h = Scoring.normalizeHostInput(host)
        if (h.isEmpty()) return
        var nowDisabled = false
        updatePrefs { p ->
            val next = if (h in p.disabledHosts) {
                p.disabledHosts - h
            } else {
                nowDisabled = true
                (p.disabledHosts + h).distinct().sorted()
            }
            p.copy(disabledHosts = next)
        }
        adBlocker.setDisabledHosts(_prefs.value.disabledHosts)
        notify(if (nowDisabled) "Blocking paused on $h" else "Blocking enabled on $h")
    }

    fun allowBlockedHostOnPage(blockedHost: String) {
        val rule = "@@||$blockedHost^"
        updatePrefs { p ->
            val existing = p.customFilters.trim()
            if (existing.lines().any { it.trim().equals(rule, ignoreCase = true) }) {
                p
            } else {
                p.copy(customFilters = if (existing.isEmpty()) rule else "$existing\n$rule")
            }
        }
        adBlocker.setCustomFilters(_prefs.value.customFilters)
        _filterStats.value = adBlocker.stats(cosmeticRules.totalCount)
        reload()
        notify("Allowed $blockedHost", ToastTone.SUCCESS)
    }

    fun removeDesktopHost(host: String) {
        updatePrefs { it.copy(desktopHosts = it.desktopHosts - host) }
    }

    fun removeDisabledHost(host: String) {
        updatePrefs { it.copy(disabledHosts = it.disabledHosts - host) }
        adBlocker.setDisabledHosts(_prefs.value.disabledHosts)
    }

    fun removeNeverSaveHost(host: String) {
        updatePrefs { it.copy(vaultNeverSaveHosts = it.vaultNeverSaveHosts - host) }
    }

    fun resetAllSiteOverrides() {
        updatePrefs { it.copy(disabledHosts = emptyList(), desktopHosts = emptyList(), vaultNeverSaveHosts = emptyList()) }
        adBlocker.setDisabledHosts(emptyList())
        notify("Site overrides reset")
    }

    fun saveFreezeSettings(fgMinutes: Int, bgMinutes: Int) {
        updatePrefs { it.copy(freezeIdleForegroundMinutes = fgMinutes, freezeIdleBackgroundMinutes = bgMinutes) }
        notify("Auto-freeze settings saved", ToastTone.SUCCESS)
    }

    // Ad blocker & warehouse
    private suspend fun rebuildBlockerEngine() {
        val merged = repository.loadMergedBlocklists()
        val p = _prefs.value
        adBlocker.update(
            subscriptionHosts = merged.hosts,
            thirdPartyHosts = merged.thirdPartyHosts,
            allowHosts = merged.allowHosts,
            scopedBlocks = merged.scopedBlocks,
            scopedAllows = merged.scopedAllows,
            customBlocklist = p.customBlocklist,
            customFilters = p.customFilters,
            disabledHosts = p.disabledHosts
        )
        cosmeticRules = repository.loadMergedCosmetics()
        _filterStats.value = adBlocker.stats(cosmeticRules.totalCount)
    }

    private suspend fun maybeAutoRefreshLists() {
        val hours = _prefs.value.blocklistAutoRefreshHours
        if (hours <= 0) return
        val cutoff = System.currentTimeMillis() - hours * 3_600_000L
        val blocks = repository.getBlocklistEntries().filter { it.lastAttemptAt < cutoff }
        val cosmetics = repository.getCosmeticEntries().filter { it.lastAttemptAt < cutoff }
        if (blocks.isEmpty() && cosmetics.isEmpty()) return
        blocks.forEach { repository.fetchAndSaveBlocklist(it.url, it) }
        cosmetics.forEach { repository.fetchAndSaveCosmetic(it.url, it) }
        rebuildBlockerEngine()
    }

    fun saveFilterSettings(
        subscriptionUrls: List<String>,
        cosmeticUrls: List<String>,
        customBlocklist: String,
        customFilters: String,
        autoRefreshHours: Int
    ) {
        viewModelScope.launch {
            _filtersSaving.value = true
            try {
                updatePrefs {
                    it.copy(
                        customBlocklist = customBlocklist,
                        customFilters = customFilters,
                        blocklistAutoRefreshHours = autoRefreshHours
                    )
                }

                val existingBlocks = repository.getBlocklistEntries().associateBy { it.url }
                val targetBlocks = subscriptionUrls.filter { Scoring.isSafeHttpUrl(it) }.distinct()
                existingBlocks.keys.filterNot { it in targetBlocks }.forEach { repository.removeBlocklist(it) }
                targetBlocks.forEach { url ->
                    val prev = existingBlocks[url]
                    if (prev == null || !prev.ok) repository.fetchAndSaveBlocklist(url, prev)
                }

                val existingCos = repository.getCosmeticEntries().associateBy { it.url }
                val targetCos = cosmeticUrls.filter { Scoring.isSafeHttpUrl(it) }.distinct()
                existingCos.keys.filterNot { it in targetCos }.forEach { repository.removeCosmetic(it) }
                targetCos.forEach { url ->
                    val prev = existingCos[url]
                    if (prev == null || !prev.ok) repository.fetchAndSaveCosmetic(url, prev)
                }

                rebuildBlockerEngine()
                notify("Filters updated", ToastTone.SUCCESS)
            } finally {
                _filtersSaving.value = false
            }
        }
    }

    fun refreshAllFilterLists() {
        viewModelScope.launch {
            _filtersSaving.value = true
            try {
                repository.getBlocklistEntries().forEach { repository.fetchAndSaveBlocklist(it.url, it) }
                repository.getCosmeticEntries().forEach { repository.fetchAndSaveCosmetic(it.url, it) }
                rebuildBlockerEngine()
                notify("Filter lists refreshed", ToastTone.SUCCESS)
            } finally {
                _filtersSaving.value = false
            }
        }
    }

    fun removeBlocklist(url: String) = viewModelScope.launch {
        repository.removeBlocklist(url)
        rebuildBlockerEngine()
    }

    fun removeCosmetic(url: String) = viewModelScope.launch {
        repository.removeCosmetic(url)
        rebuildBlockerEngine()
    }

    fun clearCustomFilters() = viewModelScope.launch {
        updatePrefs { it.copy(customBlocklist = "", customFilters = "") }
        rebuildBlockerEngine()
        notify("Custom rules cleared")
    }

    // Password Vault
    suspend fun setupVault(passphrase: String): Boolean {
        val ok = vaultStore.setup(passphrase)
        _vaultStatus.value = vaultStore.status
        if (ok) _credentials.value = vaultStore.listAll()
        return ok
    }

    suspend fun unlockVault(passphrase: String): Boolean {
        val ok = vaultStore.unlock(passphrase)
        _vaultStatus.value = vaultStore.status
        if (ok) _credentials.value = vaultStore.listAll()
        return ok
    }

    fun lockVault(showNotice: Boolean = true) {
        if (vaultStore.status != VaultStatus.UNLOCKED) return
        vaultStore.lock()
        _vaultStatus.value = vaultStore.status
        _credentials.value = emptyList()
        _pendingSave.value = null
        _vaultPillDismissedFor.value = null
        if (showNotice) notify("Vault locked")
    }

    fun resetVault() {
        vaultStore.reset()
        _vaultStatus.value = vaultStore.status
        _credentials.value = emptyList()
        _pendingSave.value = null
    }

    suspend fun saveCredential(host: String, username: String, password: String, previous: VaultCredential? = null) {
        vaultStore.save(host, username, password, previous)
        _credentials.value = vaultStore.listAll()
    }

    suspend fun removeCredential(host: String, username: String) {
        vaultStore.remove(host, username)
        _credentials.value = vaultStore.listAll()
    }

    suspend fun clearAllCredentials() {
        vaultStore.clear()
        _credentials.value = emptyList()
        notify("Saved passwords cleared")
    }

    fun accountsForCurrentTab(): List<VaultCredential> {
        val tab = activeTab() ?: return emptyList()
        val host = Scoring.prettyHost(tab.url)
        if (host.isEmpty() || !vaultStore.isUnlocked) return emptyList()
        return vaultStore.accountsForHost(host)
    }

    fun autofillActiveTab(cred: VaultCredential) {
        val tab = activeTab() ?: return
        webViewManager.fillCredentials(tab.id, cred.username, cred.password)
        _vaultPillDismissedFor.value = tab.url
        notify("Filled ${cred.username}", ToastTone.SUCCESS)
    }

    fun dismissVaultPill() {
        _vaultPillDismissedFor.value = activeTab()?.url
    }

    private fun handleCredentialSubmitted(host: String, username: String, password: String) {
        if (!vaultStore.isUnlocked) return
        val normalized = Scoring.normalizeHostInput(host)
        if (normalized.isEmpty() || Scoring.hostInList(normalized, _prefs.value.vaultNeverSaveHosts)) return
        val existing = vaultStore.accountsForHost(normalized)
            .firstOrNull { it.username == username && it.password == password }
        if (existing != null) return
        _pendingSave.value = PendingCredentialSave(normalized, username, password)
    }

    fun acceptPendingSave() {
        val p = _pendingSave.value ?: return
        _pendingSave.value = null
        viewModelScope.launch {
            saveCredential(p.host, p.username, p.password)
            notify("Password saved for ${p.host}", ToastTone.SUCCESS)
        }
    }

    fun dismissPendingSave() {
        _pendingSave.value = null
    }

    fun neverSaveForPendingHost() {
        val p = _pendingSave.value ?: return
        _pendingSave.value = null
        updatePrefs { it.copy(vaultNeverSaveHosts = (it.vaultNeverSaveHosts + p.host).distinct().sorted()) }
        notify("Won't ask again for ${p.host}")
    }

    // Backup & Clear Data
    fun buildBackupJson(): String = BackupManager.buildJson(
        prefs = _prefs.value,
        bookmarks = bookmarks.value,
        blocklistEntries = blocklistEntries.value,
        cosmeticEntries = cosmeticEntries.value
    )

    fun importBackupJson(rawJson: String) {
        when (val parsed = BackupManager.parseJson(rawJson)) {
            is BackupParseResult.Failure -> notify(parsed.error, ToastTone.DANGER)
            is BackupParseResult.Success -> {
                val data = parsed.payload
                updatePrefs { data.prefs }
                viewModelScope.launch {
                    repository.replaceBookmarks(data.bookmarks)
                    saveFilterSettings(
                        subscriptionUrls = data.subscriptionUrls,
                        cosmeticUrls = data.cosmeticUrls,
                        customBlocklist = data.prefs.customBlocklist,
                        customFilters = data.prefs.customFilters,
                        autoRefreshHours = data.prefs.blocklistAutoRefreshHours
                    )
                    notify("Backup imported", ToastTone.SUCCESS)
                }
            }
        }
    }

    fun clearCache() {
        webViewManager.clearCache()
        notify("Cache cleared")
    }

    fun clearBrowserData() {
        viewModelScope.launch {
            repository.clearAllBrowserData()
            webViewManager.destroyAll()
            CookieManager.getInstance().removeAllCookies(null)
            WebStorage.getInstance().deleteAllData()
            _prefs.value = PrefsState()
            cosmeticRules = CosmeticRules.EMPTY
            adBlocker.update(
                subscriptionHosts = emptyList(),
                customBlocklist = "",
                customFilters = "",
                disabledHosts = emptyList()
            )
            _filterStats.value = FilterStats()
            val fresh = TabState(id = tabIdGen.getAndIncrement(), url = HOME_URL, javaScriptEnabled = true)
            _tabs.value = listOf(fresh)
            _activeIndex.value = 0
            _activeView.value = ActiveView.BROWSER
            notify("All browser data cleared")
        }
    }

    override fun onCleared() {
        super.onCleared()
        persistSession()
        webViewManager.destroyAll()
    }
}
