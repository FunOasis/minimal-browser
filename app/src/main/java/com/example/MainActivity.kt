package com.example

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ActiveView
import com.example.core.HOME_URL
import com.example.core.Scoring
import com.example.core.ToastTone
import com.example.data.VaultStatus
import com.example.ui.BrowserViewModel
import com.example.ui.components.HomeView
import com.example.ui.components.MbToastHost
import com.example.ui.components.OverflowMenuPopup
import com.example.ui.components.ReaderView
import com.example.ui.components.TabSwitcherSheet
import com.example.ui.components.TopBar
import com.example.ui.modals.AboutModal
import com.example.ui.modals.BlockedRequestsModal
import com.example.ui.modals.CustomFiltersModal
import com.example.ui.modals.FreezeSettingsModal
import com.example.ui.modals.SettingsModal
import com.example.ui.modals.SiteExceptionsModal
import com.example.ui.screens.BookmarksView
import com.example.ui.screens.DownloadsView
import com.example.ui.screens.HistoryView
import com.example.ui.screens.VaultView
import com.example.ui.theme.MbColors
import com.example.ui.theme.MinimalBrowserTheme

class MainActivity : ComponentActivity() {
    private val viewModel: BrowserViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        handleIncomingIntent(intent)

        setContent {
            MinimalBrowserTheme {
                MinimalBrowserRoot(
                    viewModel = viewModel,
                    onExitApp = { finish() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppBackgrounded()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val data = intent.dataString ?: return
            if (Scoring.isSafeHttpUrl(data)) {
                viewModel.openInNewTab(data)
            }
        }
    }
}

@Composable
private fun MinimalBrowserRoot(
    viewModel: BrowserViewModel,
    onExitApp: () -> Unit
) {
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeIndex by viewModel.activeIndex.collectAsStateWithLifecycle()
    val activeView by viewModel.activeView.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val blocklists by viewModel.blocklistEntries.collectAsStateWithLifecycle()
    val cosmetics by viewModel.cosmeticEntries.collectAsStateWithLifecycle()
    val vaultStatus by viewModel.vaultStatus.collectAsStateWithLifecycle()
    val credentials by viewModel.credentials.collectAsStateWithLifecycle()
    val pendingSave by viewModel.pendingSave.collectAsStateWithLifecycle()
    val pillDismissedFor by viewModel.vaultPillDismissedFor.collectAsStateWithLifecycle()
    val readerActiveTabId by viewModel.readerActiveTabId.collectAsStateWithLifecycle()
    val readerArticle by viewModel.activeReaderArticle.collectAsStateWithLifecycle()
    val findOpen by viewModel.findOpen.collectAsStateWithLifecycle()
    val findQuery by viewModel.findQuery.collectAsStateWithLifecycle()
    val findActive by viewModel.findActive.collectAsStateWithLifecycle()
    val findTotal by viewModel.findTotal.collectAsStateWithLifecycle()
    val filterStats by viewModel.filterStats.collectAsStateWithLifecycle()
    val filtersSaving by viewModel.filtersSaving.collectAsStateWithLifecycle()
    val toasts by viewModel.toasts.collectAsStateWithLifecycle()

    val currentTab = tabs.getOrNull(activeIndex) ?: tabs.firstOrNull() ?: return
    val currentHost = Scoring.prettyHost(currentTab.url).takeIf { it.isNotEmpty() }
    val isDesktop = currentHost != null && Scoring.hostInList(currentHost, prefs.desktopHosts)
    val isBlockingDisabled = currentHost != null && Scoring.hostInList(currentHost, prefs.disabledHosts)
    val isBookmarked = bookmarks.any { it.url == currentTab.url }
    val readerActive = readerActiveTabId == currentTab.id && readerArticle != null
    val siteExceptionsCount = prefs.desktopHosts.size + prefs.disabledHosts.size + prefs.vaultNeverSaveHosts.size

    var menuOpen by remember { mutableStateOf(false) }
    var tabSheetOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var filtersOpen by remember { mutableStateOf(false) }
    var freezeOpen by remember { mutableStateOf(false) }
    var exceptionsOpen by remember { mutableStateOf(false) }
    var blockedOpen by remember { mutableStateOf(false) }
    var aboutOpen by remember { mutableStateOf(false) }
    var confirmExitOpen by remember { mutableStateOf(false) }
    var confirmClearDataOpen by remember { mutableStateOf(false) }

    val context = androidx.compose.ui.platform.LocalContext.current
    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val json = viewModel.buildBackupJson()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                viewModel.notify("Backup exported", ToastTone.SUCCESS)
            }.onFailure {
                viewModel.notify("Failed to export backup", ToastTone.DANGER)
            }
        }
    }
    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                    input.bufferedReader().readText()
                }.orEmpty()
                viewModel.importBackupJson(raw)
            }.onFailure {
                viewModel.notify("Failed to read backup file", ToastTone.DANGER)
            }
        }
    }

    // Back gesture inside browser view navigates WebView back first
    if (activeView == ActiveView.BROWSER && currentTab.canGoBack && !readerActive && !findOpen) {
        BackHandler { viewModel.goBack() }
    } else if (activeView == ActiveView.BROWSER && findOpen) {
        BackHandler { viewModel.closeFind() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MbColors.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        when (activeView) {
            ActiveView.BROWSER -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    TopBar(
                        tab = currentTab,
                        activeIndex = activeIndex,
                        totalTabs = tabs.size,
                        history = history,
                        findOpen = findOpen,
                        findQuery = findQuery,
                        findActive = findActive,
                        findTotal = findTotal,
                        readerActive = readerActive,
                        onBack = { viewModel.goBack() },
                        onForward = { viewModel.goForward() },
                        onNavigate = { viewModel.navigate(it) },
                        onOpenTabs = { tabSheetOpen = true },
                        onToggleJs = { viewModel.toggleTabJs() },
                        onShowBlocked = { blockedOpen = true },
                        onToggleMenu = { menuOpen = !menuOpen },
                        onToggleReader = { viewModel.toggleReaderMode() },
                        onFindQueryChange = { viewModel.updateFindQuery(it) },
                        onFindNext = { viewModel.findNext(it) },
                        onFindClose = { viewModel.closeFind() }
                    )

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when {
                            readerActive && readerArticle != null -> {
                                ReaderView(
                                    article = readerArticle!!,
                                    onClose = { viewModel.exitReaderMode() }
                                )
                            }
                            currentTab.url == HOME_URL -> {
                                HomeView(onNavigate = { viewModel.navigate(it) })
                            }
                            else -> {
                                AndroidView(
                                    factory = { ctx ->
                                        FrameLayout(ctx).apply {
                                            layoutParams = ViewGroup.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT
                                            )
                                            setBackgroundColor(android.graphics.Color.BLACK)
                                        }
                                    },
                                    update = { container ->
                                        val wv = viewModel.webViewManager.getOrCreate(
                                            currentTab.id,
                                            currentTab.javaScriptEnabled
                                        )
                                        if (container.childCount != 1 || container.getChildAt(0) !== wv) {
                                            container.removeAllViews()
                                            (wv.parent as? ViewGroup)?.removeView(wv)
                                            container.addView(
                                                wv,
                                                FrameLayout.LayoutParams(
                                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                                    ViewGroup.LayoutParams.MATCH_PARENT
                                                )
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )

                                // Error banner if main frame failed
                                currentTab.error?.let { err ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MbColors.PopupBg,
                                        border = BorderStroke(1.dp, MbColors.DangerBorder),
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .padding(24.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(20.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text("Couldn't load page", color = MbColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                            Text(err, color = MbColors.TextSecondary, fontSize = 12.sp)
                                            Button(
                                                onClick = { viewModel.reload() },
                                                colors = ButtonDefaults.buttonColors(containerColor = MbColors.Accent),
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Text("Reload", color = Color.White)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Autofill pill when password form detected & vault has matching credentials
                        val matchingCreds = remember(currentTab.url, currentTab.hasPasswordForm, vaultStatus, credentials) {
                            if (currentTab.hasPasswordForm && vaultStatus == VaultStatus.UNLOCKED) {
                                viewModel.accountsForCurrentTab()
                            } else emptyList()
                        }
                        if (!readerActive && matchingCreds.isNotEmpty() && pillDismissedFor != currentTab.url) {
                            val first = matchingCreds.first()
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MbColors.PopupBg,
                                border = BorderStroke(1.dp, MbColors.AccentBorder),
                                shadowElevation = 10.dp,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.Key, contentDescription = null, tint = MbColors.Accent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Fill ${first.username}", color = MbColors.TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f, fill = false))
                                    Spacer(Modifier.width(8.dp))
                                    TextButton(onClick = { viewModel.autofillActiveTab(first) }) {
                                        Text("Fill", color = MbColors.Accent, fontWeight = FontWeight.SemiBold)
                                    }
                                    IconButton(onClick = { viewModel.dismissVaultPill() }) {
                                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_close), tint = MbColors.TextSecondary, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }

                        // Save password prompt banner
                        pendingSave?.let { save ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MbColors.PopupBg,
                                border = BorderStroke(1.dp, MbColors.GlassBorder),
                                shadowElevation = 12.dp,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(14.dp)
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text("Save password for ${save.host}?", color = MbColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text(save.username, color = MbColors.TextSecondary, fontSize = 12.sp)
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        TextButton(onClick = { viewModel.neverSaveForPendingHost() }) {
                                            Text("Never", color = MbColors.TextSecondary, fontSize = 12.sp)
                                        }
                                        TextButton(onClick = { viewModel.dismissPendingSave() }) {
                                            Text("Not now", color = MbColors.TextSecondary, fontSize = 12.sp)
                                        }
                                        Button(
                                            onClick = { viewModel.acceptPendingSave() },
                                            colors = ButtonDefaults.buttonColors(containerColor = MbColors.Accent),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("Save", color = Color.White, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            ActiveView.HISTORY -> {
                HistoryView(
                    entries = history,
                    onBack = { viewModel.setActiveView(ActiveView.BROWSER) },
                    onOpen = { viewModel.navigate(it) },
                    onOpenNewTab = { viewModel.openInNewTab(it) },
                    onCopyUrl = { viewModel.copyToClipboard(it) },
                    onDelete = { viewModel.deleteHistory(it) },
                    onClearOlder = { viewModel.clearHistoryOlderThan(it) },
                    onClearAll = { viewModel.clearAllHistory() }
                )
            }

            ActiveView.BOOKMARKS -> {
                BookmarksView(
                    entries = bookmarks,
                    onBack = { viewModel.setActiveView(ActiveView.BROWSER) },
                    onOpen = { viewModel.navigate(it) },
                    onOpenNewTab = { viewModel.openInNewTab(it) },
                    onCopyUrl = { viewModel.copyToClipboard(it) },
                    onDelete = { viewModel.deleteBookmark(it) },
                    onClearAll = { viewModel.clearAllBookmarks() }
                )
            }

            ActiveView.DOWNLOADS -> {
                DownloadsView(
                    entries = downloads,
                    onBack = { viewModel.setActiveView(ActiveView.BROWSER) },
                    onDownloadAgain = { url, name -> viewModel.startDownload(url, name) },
                    onCancel = { viewModel.cancelDownload(it) },
                    onCopyUrl = { viewModel.copyToClipboard(it) },
                    onDelete = { viewModel.deleteDownload(it) },
                    onClearCompleted = { viewModel.clearCompletedDownloads() }
                )
            }

            ActiveView.VAULT -> {
                VaultView(
                    status = vaultStatus,
                    credentials = credentials,
                    neverSaveHosts = prefs.vaultNeverSaveHosts,
                    onBack = { viewModel.setActiveView(ActiveView.BROWSER) },
                    onSetup = { viewModel.setupVault(it) },
                    onUnlock = { viewModel.unlockVault(it) },
                    onLock = { viewModel.lockVault(showNotice = true) },
                    onResetVault = { viewModel.resetVault() },
                    onRemoveNeverSaveHost = { viewModel.removeNeverSaveHost(it) },
                    onSave = { h, u, p, prev -> viewModel.saveCredential(h, u, p, prev) },
                    onRemove = { h, u -> viewModel.removeCredential(h, u) },
                    onClearAll = { viewModel.clearAllCredentials() },
                    onNotify = { msg, tone -> viewModel.notify(msg, tone) }
                )
            }
        }

        // Overflow menu popup
        OverflowMenuPopup(
            expanded = menuOpen,
            tabCount = tabs.size,
            canBookmark = Scoring.isSafeHttpUrl(currentTab.url),
            isBookmarked = isBookmarked,
            readerAvailable = currentTab.readerAvailable,
            readerActive = readerActive,
            onDismiss = { menuOpen = false },
            onHome = { viewModel.goHome() },
            onReload = { viewModel.reload() },
            onNewTab = { viewModel.openInNewTab(HOME_URL) },
            onTabs = { tabSheetOpen = true },
            onFindInPage = { viewModel.openFind() },
            onToggleReader = { viewModel.toggleReaderMode() },
            onToggleBookmark = { viewModel.toggleBookmarkCurrent() },
            onHistory = { viewModel.setActiveView(ActiveView.HISTORY) },
            onBookmarks = { viewModel.setActiveView(ActiveView.BOOKMARKS) },
            onVault = { viewModel.setActiveView(ActiveView.VAULT) },
            onDownloads = { viewModel.setActiveView(ActiveView.DOWNLOADS) },
            onSettings = { settingsOpen = true },
            onExit = { confirmExitOpen = true }
        )

        // Toast notifications
        MbToastHost(
            toasts = toasts,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
        )
    }

    TabSwitcherSheet(
        open = tabSheetOpen,
        tabs = tabs,
        activeIndex = activeIndex,
        onDismiss = { tabSheetOpen = false },
        onSelectTab = { viewModel.selectTab(it) },
        onCloseTab = { viewModel.closeTab(it) },
        onNewTab = { viewModel.openInNewTab(HOME_URL) }
    )

    SettingsModal(
        open = settingsOpen,
        host = currentHost,
        jsEnabled = currentTab.javaScriptEnabled,
        isDesktop = isDesktop,
        isBlockingDisabled = isBlockingDisabled,
        siteExceptionsCount = siteExceptionsCount,
        onDismiss = { settingsOpen = false },
        onToggleJs = { viewModel.toggleTabJs() },
        onToggleDesktop = { viewModel.toggleDesktopForCurrent() },
        onToggleSiteBlocking = { viewModel.toggleBlockingForCurrent() },
        onOpenCustomFilters = { filtersOpen = true },
        onOpenFreezeSettings = { freezeOpen = true },
        onOpenSiteExceptions = { exceptionsOpen = true },
        onExportBackup = { exportBackupLauncher.launch("minimal-browser-backup.json") },
        onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
        onResetSiteOverrides = { viewModel.resetAllSiteOverrides() },
        onClearCache = { viewModel.clearCache() },
        onClearBrowserData = { confirmClearDataOpen = true },
        onOpenAbout = { aboutOpen = true }
    )

    CustomFiltersModal(
        open = filtersOpen,
        blocklistEntries = blocklists,
        cosmeticEntries = cosmetics,
        customBlocklist = prefs.customBlocklist,
        customFilters = prefs.customFilters,
        autoRefreshHours = prefs.blocklistAutoRefreshHours,
        stats = filterStats,
        saving = filtersSaving,
        onDismiss = { filtersOpen = false },
        onSave = { subUrls, cosUrls, customHosts, customPats, refreshHours ->
            viewModel.saveFilterSettings(subUrls, cosUrls, customHosts, customPats, refreshHours)
        },
        onClearCustom = { viewModel.clearCustomFilters() },
        onRemoveBlocklist = { viewModel.removeBlocklist(it) },
        onRemoveCosmetic = { viewModel.removeCosmetic(it) },
        onRefreshAll = { viewModel.refreshAllFilterLists() }
    )

    FreezeSettingsModal(
        open = freezeOpen,
        fgMinutes = prefs.freezeIdleForegroundMinutes,
        bgMinutes = prefs.freezeIdleBackgroundMinutes,
        onDismiss = { freezeOpen = false },
        onSave = { fg, bg -> viewModel.saveFreezeSettings(fg, bg) }
    )

    SiteExceptionsModal(
        open = exceptionsOpen,
        desktopHosts = prefs.desktopHosts,
        disabledHosts = prefs.disabledHosts,
        vaultNeverSaveHosts = prefs.vaultNeverSaveHosts,
        onDismiss = { exceptionsOpen = false },
        onRemoveDesktopHost = { viewModel.removeDesktopHost(it) },
        onRemoveDisabledHost = { viewModel.removeDisabledHost(it) },
        onRemoveNeverSaveHost = { viewModel.removeNeverSaveHost(it) },
        onResetAll = { viewModel.resetAllSiteOverrides() }
    )

    BlockedRequestsModal(
        open = blockedOpen,
        pageHost = currentHost ?: "this page",
        blockedCount = currentTab.blockedCount,
        blockedItems = currentTab.blockedItems,
        onDismiss = { blockedOpen = false },
        onAllowHost = { viewModel.allowBlockedHostOnPage(it) },
        onPauseSite = { viewModel.toggleBlockingForCurrent() }
    )

    AboutModal(
        open = aboutOpen,
        onDismiss = { aboutOpen = false },
        onOpenRepo = { viewModel.navigate("https://github.com/FunOasis/minimal-browser") }
    )

    if (confirmExitOpen) {
        AlertDialog(
            onDismissRequest = { confirmExitOpen = false },
            containerColor = MbColors.PopupBg,
            title = { Text("Exit Minimal Browser?", color = MbColors.TextPrimary) },
            text = { Text("Your open tabs are saved automatically and the vault will lock.", color = MbColors.TextSecondary) },
            dismissButton = {
                TextButton(onClick = { confirmExitOpen = false }) {
                    Text("Cancel", color = MbColors.TextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmExitOpen = false
                    viewModel.onAppBackgrounded()
                    onExitApp()
                }) {
                    Text("Exit", color = MbColors.Danger, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    if (confirmClearDataOpen) {
        AlertDialog(
            onDismissRequest = { confirmClearDataOpen = false },
            containerColor = MbColors.PopupBg,
            title = { Text("Clear all browser data?", color = MbColors.TextPrimary) },
            text = { Text("History, bookmarks, downloads, filter lists, cookies, and settings will be cleared. Your password vault stays encrypted separately.", color = MbColors.TextSecondary) },
            dismissButton = {
                TextButton(onClick = { confirmClearDataOpen = false }) {
                    Text("Cancel", color = MbColors.TextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearDataOpen = false
                    viewModel.clearBrowserData()
                }) {
                    Text("Clear", color = MbColors.Danger, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}
