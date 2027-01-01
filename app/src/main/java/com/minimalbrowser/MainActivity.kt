package com.minimalbrowser

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.minimalbrowser.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URI
import java.net.URLEncoder
import java.util.ArrayList

class MainActivity : AppCompatActivity(), BrowserUiListener {

    private lateinit var binding: ActivityMainBinding
    private lateinit var blocker: AdBlocker
    private lateinit var prefs: Prefs
    private lateinit var tabManager: TabManager
    private lateinit var history: HistoryStore
    private lateinit var bookmarks: BookmarkStore
    private lateinit var vaultStore: SecureCredentialStore
    private lateinit var vaultController: VaultPillController
    private var lastSeenTabId: Long = -1L
    private var exiting: Boolean = false
    private var isBackgrounded: Boolean = false
    private var fullscreenView: View? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null
    private var suggestionPopup: PopupWindow? = null
    private var suggestionList: ListView? = null
    private var suggestionAdapter: ArrayAdapter<String>? = null
    private var currentSuggestions: List<HistoryStore.Entry> = emptyList()
    private var suppressSuggestionRefresh = false
    private val freezeHandler = Handler(Looper.getMainLooper())
    private val freezeTick = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            val frozen = tabManager.freezeIdleTabs(isBackgrounded)
            if (frozen > 0) {
                updateTabBadge()
            }
            freezeHandler.postDelayed(this, FREEZE_CHECK_INTERVAL_MS)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (android.os.Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(
                    arrayOf("android.permission.POST_NOTIFICATIONS"), 9001
                )
            }
        }

        blocker = AdBlocker.get(this)
        prefs   = Prefs.get(this)
        history = HistoryStore.get(this)
        bookmarks = BookmarkStore.get(this)
        vaultStore = SecureCredentialStore.get(this)
        vaultController = VaultPillController(
            activity = this,
            store = vaultStore,
            currentTabWebView = { tabManager.getActiveWebView() },
            popupWebView = { tabManager.activePopupTrap },
            popupOpenerUrl = { tabManager.popupOpenerUrl }
        )
        vaultController.setHost(binding.webViewContainer)

        tabManager = TabManager(
            activity = this,
            container = binding.webViewContainer,
            prefs = prefs,
            blocker = blocker,
            ui = this,
            onProgress = { p ->
                binding.progressBar.progress = p
                binding.progressBar.visibility =
                    if (p in 1..99) View.VISIBLE else View.GONE
                if (p == 100) binding.swipeRefresh.isRefreshing = false
            },
            onFavicon = { icon ->
                if (icon == null) {
                    binding.favicon.setImageDrawable(null)
                    binding.favicon.visibility = View.GONE
                } else {
                    binding.favicon.setImageBitmap(icon)
                    binding.favicon.visibility = View.VISIBLE
                }
            },
            onTabsChanged = { updateTabBadge() },
            onFullscreenShow = { view, callback -> enterFullscreen(view, callback) },
            onFullscreenHide = { exitFullscreen() },
            onLongPressLink = { url -> showLinkOptions(url) },
            onFindResult = { active, total -> updateFindCount(active, total) },
            vaultController = vaultController
        )

        binding.swipeRefresh.setOnRefreshListener { tabManager.reloadActive() }
        binding.swipeRefresh.setOnChildScrollUpCallback { _, _ ->
            tabManager.canActiveScrollUp()
        }

        binding.btnForward.setOnClickListener {
            val wv = tabManager.getActiveWebView()
            if (wv != null && wv.canGoForward()) wv.goForward()
        }
        binding.btnMenu.setOnClickListener { showOverflowMenu(it) }
        binding.tabBadge.setOnClickListener { showTabSwitcher() }
        binding.jsBadge.setOnClickListener { toggleActiveJavaScript() }
        binding.blockCountBadge.setOnClickListener { showBlockedCountDetail() }

        // ---- Find in page --------------------------------------------
        binding.findClose.setOnClickListener { hideFindBar() }

        binding.findPrev.setOnClickListener { findNext(false) }
        binding.findNext.setOnClickListener { findNext(true) }

        binding.findInput.setOnEditorActionListener { _, actionId, event ->
            val isSearch = actionId == EditorInfo.IME_ACTION_SEARCH ||
                actionId == EditorInfo.IME_ACTION_DONE ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER &&
                    event.action == KeyEvent.ACTION_DOWN)
            if (isSearch) {
                findNext(true)
                true
            } else false
        }

        binding.findInput.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                if (binding.findBar.visibility != View.VISIBLE) return
                doFind(s?.toString().orEmpty())
            }
            override fun beforeTextChanged(
                s: CharSequence?, st: Int, c: Int, a: Int
            ) {}
            override fun onTextChanged(
                s: CharSequence?, st: Int, b: Int, c: Int
            ) {}
        })

        binding.addressBar.setOnEditorActionListener { _, actionId, event ->
            val isGo = actionId == EditorInfo.IME_ACTION_GO ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (isGo) { dismissSuggestions(); navigate(); true } else false
        }

        binding.addressBar.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                binding.addressBar.post { binding.addressBar.selectAll() }
            } else {
                dismissSuggestions()
            }
        }

        binding.addressBar.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                if (suppressSuggestionRefresh) return
                if (binding.addressBar.hasFocus()) {
                    maybeShowSuggestions(s?.toString().orEmpty())
                }
            }
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
        })

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.findBar.visibility == View.VISIBLE) {
                    hideFindBar()
                    return
                }
                if (tabManager.isInFullscreen()) {
                    requestExitFullscreen()
                    return
                }
                if (suggestionPopup?.isShowing == true) {
                    dismissSuggestions()
                    return
                }
                val wv = tabManager.getActiveWebView()
                if (wv != null && wv.canGoBack()) {
                    wv.goBack()
                    return
                }
                if (tabManager.count() > 1) {
                    tabManager.closeTab(tabManager.getActiveIndex())
                    return
                }
                showExitConfirm()
            }
        })

        val savedUrls = savedInstanceState?.getStringArrayList(KEY_TAB_URLS)
        val savedActive = savedInstanceState?.getInt(KEY_ACTIVE_TAB, 0) ?: 0
        // Per-tab JavaScript toggle state, so a config-change recreation
        // does not silently reset "JS off" back to the global default.
        // Stored as a boolean[] because Bundle has no Boolean-ArrayList
        // variant; toList() gives back the List<Boolean> that
        // TabManager.restore() expects.
        val savedJs = savedInstanceState?.getBooleanArray(KEY_TAB_JS)?.toList()

        // Two ways an external URL reaches us:
        //   1. ACTION_VIEW from another app's link tap -> intent.data
        //   2. Our own launcher shortcut -> EXTRA_SHORTCUT_URL
        // Earlier builds only read #2, so every external link was
        // silently dropped on cold start.
        val shortcutUrl = intent?.getStringExtra(EXTRA_SHORTCUT_URL)
        val externalUrl = intent?.data?.toString()?.takeIf { isHttpUrl(it) }

        // Consume both so a config-change recreation of this activity
        // does not re-navigate. Android stores intent.data by
        // reference, so mutating it here affects what a later
        // onCreate(savedInstanceState) sees.
        intent?.removeExtra(EXTRA_SHORTCUT_URL)
        intent?.let { it.data = null }

        val disk = if (savedUrls.isNullOrEmpty()) SessionStore.load(this) else null

        // What to do with the tab list on this launch -- restore a
        // saved/on-disk session, or open exactly one tab -- is decided
        // by a pure, independently unit-tested function (LaunchPlan.kt)
        // rather than inline here, so every restore/shortcut/external-
        // URL combination has test coverage. See LaunchPlanTest.kt.
        val plan = resolveLaunchPlan(
            savedUrls = savedUrls,
            savedActive = savedActive,
            savedJs = savedJs,
            diskUrls = disk?.urls,
            diskActive = disk?.activeIndex ?: 0,
            shortcutUrl = shortcutUrl,
            externalUrl = externalUrl
        )
        when (plan) {
            is LaunchPlan.Restore -> {
                tabManager.restore(plan.urls, plan.activeIndex, plan.jsFlags)
                when (val post = plan.postAction) {
                    is PostRestoreAction.LoadShortcut ->
                        tabManager.loadActive(post.url)
                    is PostRestoreAction.OpenExternalTab ->
                        tabManager.create(url = post.url, makeActive = true)
                    PostRestoreAction.None -> {}
                }
            }
            is LaunchPlan.CreateSingle -> {
                if (plan.url != null) tabManager.create(url = plan.url)
                else tabManager.create()
            }
        }

        updateJsBadge()
        updateBlockCountBadge()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        val shortcutUrl = intent.getStringExtra(EXTRA_SHORTCUT_URL)
        intent.removeExtra(EXTRA_SHORTCUT_URL)
        val externalUrl = intent.data?.toString()?.takeIf { isHttpUrl(it) }
        intent.data = null

        when {
            !shortcutUrl.isNullOrBlank() -> {
                // Shortcut contract: load into the active tab.
                tabManager.loadActive(shortcutUrl)
                setAddressBarText(displayUrl(shortcutUrl))
            }
            externalUrl != null -> {
                // External link while the app is already running.
                // New tab, session preserved.
                tabManager.create(url = externalUrl, makeActive = true)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (exiting || isFinishing) return
        // Every tab's Tab.url is refreshed from its live WebView right
        // before it is read below, so a tab that is mid-navigation (or
        // simply has not fired its next progress/title callback yet)
        // cannot leave a stale URL in the snapshot a config change or
        // process death restores from. See TabManager.syncAllTabUrls().
        tabManager.syncAllTabUrls()
        val tabs = tabManager.tabs
        if (tabs.isEmpty()) return
        val urls = ArrayList<String>(tabs.size)
        for (t in tabs) urls.add(t.url)
        outState.putStringArrayList(KEY_TAB_URLS, urls)
        outState.putInt(KEY_ACTIVE_TAB, tabManager.getActiveIndex())
        // Persist the per-tab JS toggle alongside the URLs so the
        // recreated activity restores the exact same state.
        outState.putBooleanArray(
            KEY_TAB_JS,
            tabs.map { it.javaScriptEnabled }.toBooleanArray()
        )
    }

    override fun onStop() {
        super.onStop()
        if (exiting || isFinishing) return
        // Same reasoning as onSaveInstanceState above: this is the
        // on-disk snapshot used to restore after process death, reboot,
        // or swipe-from-recents, so it is just as important that every
        // tab's URL is current, not just the active one.
        tabManager.syncAllTabUrls()
        val tabs = tabManager.tabs
        if (tabs.isEmpty()) return
        val urls = ArrayList<String>(tabs.size)
        val titles = ArrayList<String>(tabs.size)
        for (t in tabs) {
            urls.add(t.url)
            titles.add(t.title)
        }
        SessionStore.save(this, urls, titles, tabManager.getActiveIndex())
    }

    override fun onResume() {
        super.onResume()
        isBackgrounded = false

        if (fullscreenView != null) hideSystemBars()

        tabManager.unfreezeActiveIfFrozen()

        tabManager.getActiveWebView()?.resumeTimers()
        tabManager.resumeActive()

        freezeHandler.removeCallbacks(freezeTick)
        freezeHandler.postDelayed(freezeTick, FREEZE_CHECK_INTERVAL_MS)

        updateJsBadge()
        updateBlockCountBadge()
    }

    override fun onPause() {
        isBackgrounded = true

        val frozen = tabManager.freezeIdleTabs(isBackgrounded = true)
        if (frozen > 0) updateTabBadge()

        freezeHandler.removeCallbacks(freezeTick)

        tabManager.pauseAll()
        tabManager.getActiveWebView()?.pauseTimers()
        try { android.webkit.CookieManager.getInstance().flush() } catch (_: Throwable) {}
        super.onPause()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            tabManager.trimAllCaches()
            // freezeIdleTabs() can destroy WebViews here just as it does
            // from the periodic freezeTick and from onPause() -- both of
            // which already refresh the tab badge afterward. This call
            // was the one path that could silently change how many tabs
            // are actually live without the badge (and the JS/block-count
            // badges updateTabBadge() also refreshes) ever being told.
            val frozen = tabManager.freezeIdleTabs(isBackgrounded = isBackgrounded)
            if (frozen > 0) updateTabBadge()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        DownloadHandler.onPermissionResult(this, requestCode, grantResults)
    }

    override fun onDestroy() {
        fullscreenView?.let { v ->
            (v.parent as? ViewGroup)?.removeView(v)
        }
        fullscreenView = null
        fullscreenCallback = null
        showSystemBars()

        dismissSuggestions()
        freezeHandler.removeCallbacks(freezeTick)
        tabManager.destroyAll()
        super.onDestroy()
    }

    // -------------------------------------------------------------------------
    // Fullscreen
    // -------------------------------------------------------------------------

    private fun enterFullscreen(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (fullscreenView != null) {
            try { callback.onCustomViewHidden() } catch (_: Throwable) {}
            return
        }
        fullscreenView = view
        fullscreenCallback = callback

        binding.topBar.visibility = View.GONE
        binding.progressBar.visibility = View.GONE
        binding.footerText.visibility = View.GONE
        binding.swipeRefresh.visibility = View.GONE
        binding.webViewContainer.visibility = View.GONE

        val root = findViewById<ViewGroup>(android.R.id.content)
        root.addView(
            view,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        hideSystemBars()
    }

    private fun exitFullscreen() {
        val view = fullscreenView ?: return
        fullscreenView = null
        fullscreenCallback = null

        (view.parent as? ViewGroup)?.removeView(view)

        binding.topBar.visibility = View.VISIBLE
        binding.footerText.visibility = View.VISIBLE
        binding.swipeRefresh.visibility = View.VISIBLE
        binding.webViewContainer.visibility = View.VISIBLE

        showSystemBars()
    }

    private fun requestExitFullscreen() {
        val cb = fullscreenCallback ?: return
        try {
            cb.onCustomViewHidden()
        } catch (_: Throwable) {
            exitFullscreen()
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun showSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, true)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())
    }

    // -------------------------------------------------------------------------
    // Long-press link
    // -------------------------------------------------------------------------

    private fun showLinkOptions(url: String) {
        val title = if (url.length > 72) url.substring(0, 72) + "..." else url
        val options = arrayOf(
            getString(R.string.link_option_copy),
            getString(R.string.link_option_new_tab),
            getString(R.string.link_option_background_tab)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> copyLinkToClipboard(url)
                    1 -> tabManager.create(url = url, makeActive = true)
                    2 -> tabManager.create(url = url, makeActive = false)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .styleDangerButtons(this)
    }

    private fun copyLinkToClipboard(url: String) {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("url", url))
            Toast.makeText(this, R.string.link_copied, Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            Toast.makeText(this, "Copy failed", Toast.LENGTH_SHORT).show()
        }
    }

    // -------------------------------------------------------------------------
    // Suggestions
    // -------------------------------------------------------------------------

    private fun maybeShowSuggestions(query: String) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            dismissSuggestions()
            return
        }

        val entries = history.loadAll()
        if (entries.isEmpty()) {
            dismissSuggestions()
            return
        }

        // Score every entry. Lower is better; -1 means "no match".
        val scored = ArrayList<Pair<HistoryStore.Entry, Int>>(entries.size)
        for (e in entries) {
            val s = scoreMatch(e, q)
            if (s >= 0) scored.add(Pair(e, s))
        }
        if (scored.isEmpty()) {
            dismissSuggestions()
            return
        }

        // Prefer prefix-tier matches (scores 0-3). Fall back to loose
        // contains-tier matches (4-6) only when there are no prefix
        // matches at all. This is what stops "com" from surfacing
        // every ".com" site in history: "comicbooks.net" scores 0
        // (non-TLD label prefix), so amazon.com / google.com stay out.
        val prefixThreshold = 3
        val prefix = scored.filter { it.second <= prefixThreshold }
        val pool = if (prefix.isNotEmpty()) prefix else scored

        val ranked = pool.sortedWith(
            compareBy<Pair<HistoryStore.Entry, Int>> { it.second }
                .thenByDescending { it.first.lastVisited }
                .thenByDescending { it.first.visitCount }
        )

        val filtered = ranked.take(MAX_VISIBLE_SUGGESTIONS).map { it.first }
        if (filtered.isEmpty()) {
            dismissSuggestions()
            return
        }

        currentSuggestions = filtered

        val labels = filtered.map { e ->
            if (e.title.isBlank()) e.url else e.title + "\n" + e.url
        }

        if (suggestionPopup == null) {
            buildSuggestionsPopup()
        }
        suggestionAdapter?.clear()
        suggestionAdapter?.addAll(labels)
        suggestionAdapter?.notifyDataSetChanged()

        val popup = suggestionPopup ?: return
        if (popup.isShowing) {
            popup.update(
                binding.urlPill,
                binding.urlPill.width,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        } else {
            popup.width = binding.urlPill.width
            popup.height = ViewGroup.LayoutParams.WRAP_CONTENT
            popup.showAsDropDown(binding.urlPill, 0, 4)
        }
    }

    /**
     * Rank a history entry against the text typed in the URL bar.
     *
     * Returns a score where LOWER is a better match, or -1 for "no match".
     * The TLD of the host (the "com" in "amazon.com") is deliberately
     * excluded from all matching, so typing "com" does not list every
     * .com site — it lists sites whose *name* starts with "com"
     * (comicbooks.net, company.com, ...).
     *
     *   0  a non-TLD host label starts with q     (comicbooks.net -> "com")
     *   1  the whole host starts with q
     *   2  a URL path segment starts with q
     *   3  a title word starts with q
     *   4  a non-TLD host label contains q
     *   5  the URL path contains q
     *   6  the title contains q
     */
    private fun scoreMatch(entry: HistoryStore.Entry, q: String): Int {
        if (q.isEmpty()) return -1
        val url = entry.url.lowercase()
        val title = entry.title.lowercase()

        // If the query already looks like a URL fragment ("example.com",
        // "https://..."), match the URL string directly. Preserves typing
        // whole addresses.
        val looksLikeUrl = q.contains("://") || (q.length >= 4 && q.contains('.'))
        if (looksLikeUrl) {
            val urlNoScheme = url.substringAfter("://", url)
            if (url == q || urlNoScheme == q) return 0
            if (url.startsWith(q) || urlNoScheme.startsWith(q)) return 1
            if (url.contains(q)) return 2
            return -1
        }

        val host = try {
            java.net.URI(url).host?.lowercase()
        } catch (_: Exception) {
            null
        } ?: return -1

        val labels = host.split('.')
        // Drop the TLD (last label) from prefix/contains checks so a
        // query of "com" is not treated as a match on "amazon.com".
        val nonTldLabels = if (labels.size > 1) labels.dropLast(1) else labels

        // 0: any non-TLD host label starts with q
        for (label in nonTldLabels) {
            if (label.isNotEmpty() && label.startsWith(q)) return 0
        }

        // 1: whole host starts with q
        if (host.startsWith(q)) return 1

        // 2: any path/query segment starts with q
        val urlNoScheme = url.substringAfter("://", url)
        val slashIdx = urlNoScheme.indexOf('/')
        if (slashIdx >= 0) {
            val path = urlNoScheme.substring(slashIdx)
            for (seg in path.split('/', '?', '&', '=', '#', ';')) {
                if (seg.isNotEmpty() && seg.startsWith(q)) return 2
            }
        }

        // 3: title starts with q, or any title word starts with q
        if (title.isNotEmpty() && title.startsWith(q)) return 3
        for (word in title.split(' ', '-', '_', '/', '.', ',', '(', ')', '[', ']', ':', '|')) {
            if (word.isNotEmpty() && word.startsWith(q)) return 3
        }

        // 4: any non-TLD host label contains q
        for (label in nonTldLabels) {
            if (label.isNotEmpty() && label.contains(q)) return 4
        }

        // 5: URL path contains q
        if (slashIdx >= 0) {
            val path = urlNoScheme.substring(slashIdx)
            if (path.contains(q)) return 5
        }

        // 6: title contains q
        if (title.contains(q)) return 6

        // No match. In particular a TLD-only occurrence (the ".com"
        // in "amazon.com") is not a match here.
        return -1
    }

    private fun buildSuggestionsPopup() {
        val listView = ListView(this).apply {
            divider = ColorDrawable(Color.parseColor("#1AFFFFFF"))
            dividerHeight = 1
            setBackgroundColor(Color.parseColor("#E60D0D0D"))
            setPadding(0, 4, 0, 4)
        }

        val adapter = object : ArrayAdapter<String>(
            this,
            android.R.layout.simple_list_item_1,
            ArrayList()
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent)
                val tv = v.findViewById<TextView>(android.R.id.text1)
                tv.setTextColor(Color.parseColor("#F5F5F5"))
                tv.textSize = 14f
                tv.setPadding(32, 24, 32, 24)
                tv.maxLines = 2
                tv.ellipsize = TextUtils.TruncateAt.END
                return v
            }
        }

        listView.adapter = adapter
        listView.setOnItemClickListener { _, _, position, _ ->
            val entry = currentSuggestions.getOrNull(position) ?: return@setOnItemClickListener
            suppressSuggestionRefresh = true
            binding.addressBar.setText(displayUrl(entry.url))
            suppressSuggestionRefresh = false
            binding.addressBar.setSelection(binding.addressBar.text?.length ?: 0)
            binding.addressBar.clearFocus()
            dismissSuggestions()
            binding.progressBar.progress = 0
            binding.progressBar.visibility = View.VISIBLE
            tabManager.loadActive(entry.url)
        }

        val popup = PopupWindow(
            listView,
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            isOutsideTouchable = true
            isFocusable = false
            elevation = 12f
            setBackgroundDrawable(ColorDrawable(Color.parseColor("#E60D0D0D")))
            inputMethodMode = PopupWindow.INPUT_METHOD_NEEDED
        }

        suggestionPopup = popup
        suggestionList = listView
        suggestionAdapter = adapter
    }

    private fun dismissSuggestions() {
        suggestionPopup?.dismiss()
    }

    private fun setAddressBarText(text: String) {
        suppressSuggestionRefresh = true
        binding.addressBar.setText(text)
        suppressSuggestionRefresh = false
    }

    // -------------------------------------------------------------------------
    // Menu / tabs / dialogs
    // -------------------------------------------------------------------------

    private fun showOverflowMenu(anchor: View) {
        val themedContext = ContextThemeWrapper(
            this,
            R.style.ThemeOverlay_MinimalBrowser_PopupMenu
        )
        val popup = PopupMenu(themedContext, anchor)
        popup.menuInflater.inflate(R.menu.browser_menu, popup.menu)

        val tabsItem = popup.menu.findItem(R.id.action_tabs)
        tabsItem?.title = getString(R.string.menu_tabs, tabManager.count())

        var isRemoveBookmark = false
        val bmItem = popup.menu.findItem(R.id.action_bookmark_this_page)
        if (bmItem != null) {
            val currentUrl = tabManager.getActiveWebView()?.url
            if (currentUrl.isNullOrBlank() || currentUrl.startsWith("minimal://")) {
                bmItem.isEnabled = false
                bmItem.title = getString(R.string.menu_bookmark_this_page)
            } else if (bookmarks.contains(currentUrl)) {
                bmItem.title = getString(R.string.menu_remove_bookmark)
                isRemoveBookmark = true
            } else {
                bmItem.title = getString(R.string.menu_bookmark_this_page)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            popup.setForceShowIcon(true)
        } else {
            try {
                val field = PopupMenu::class.java.getDeclaredField("mPopup")
                field.isAccessible = true
                val menuPopupHelper = field.get(popup)
                menuPopupHelper?.javaClass
                    ?.getDeclaredMethod("setForceShowIcon", Boolean::class.javaPrimitiveType)
                    ?.invoke(menuPopupHelper, true)
            } catch (_: Throwable) {}
        }

        val iconPrimary = getColor(R.color.icon_primary)
        val iconDisabled = getColor(R.color.icon_disabled)
        for (i in 0 until popup.menu.size()) {
            val mi = popup.menu.getItem(i)
            mi.icon?.mutate()?.setTint(if (mi.isEnabled) iconPrimary else iconDisabled)
        }

        if (isRemoveBookmark) {
            colorMenuItemDanger(this, popup.menu, R.id.action_bookmark_this_page)
        }
        colorMenuItemDanger(this, popup.menu, R.id.action_exit)

        popup.setOnMenuItemClickListener { item -> handleMenu(item) }
        popup.show()
    }

    private fun handleMenu(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_home -> { loadHome(); true }

        R.id.action_reload -> { tabManager.reloadActive(); true }

        R.id.action_new_tab -> {
            tabManager.create()
            true
        }

        R.id.action_tabs -> {
            showTabSwitcher()
            true
        }

        R.id.action_find_in_page -> { showFindBar(); true }

        R.id.action_bookmark_this_page -> { toggleCurrentBookmark(); true }

        R.id.action_history -> {
            startActivity(Intent(this, HistoryActivity::class.java))
            true
        }

        R.id.action_bookmarks -> {
            startActivity(Intent(this, BookmarksActivity::class.java))
            true
        }

        R.id.action_saved_passwords -> {
            startActivity(Intent(this, VaultActivity::class.java))
            true
        }

        R.id.action_downloads -> {
            startActivity(Intent(this, DownloadsActivity::class.java))
            true
        }

        R.id.action_settings -> { showSettingsDialog(); true }

        R.id.action_exit -> {
            exiting = true
            SessionStore.clear(this)
            finishAndRemoveTask()
            true
        }

        else -> false
    }

    private fun showAboutDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_about, null)
        val versionView = view.findViewById<TextView>(R.id.aboutWebViewVersion)
        val copyrightView = view.findViewById<TextView>(R.id.aboutCopyright)

        val webViewVersion = try {
            androidx.webkit.WebViewCompat.getCurrentWebViewPackage(this)
                ?.versionName
                ?: "unknown"
        } catch (_: Throwable) {
            "unknown"
        }
        versionView.text = getString(R.string.about_webview_version, webViewVersion)

        val dialog = MaterialAlertDialogBuilder(this)
            .setView(view)
            .setPositiveButton(android.R.string.ok, null)
            .create()

        copyrightView.setOnClickListener {
            dialog.dismiss()
            tabManager.create(
                url = "https://github.com/FunOasis/minimal-browser/",
                makeActive = true
            )
        }

        dialog.show()
    }

    private data class SettingsEntry(
        val label: String,
        val iconRes: Int,
        val isDanger: Boolean = false,
        val action: () -> Unit
    )

    private fun showSettingsDialog() {
        val host = currentHost()
        val isDesktop = host?.let { prefs.isDesktopHost(it) } ?: false
        val isBlocked = host?.let { prefs.isHostDisabled(it) } ?: false
        val jsEnabled = tabManager.isActiveJsEnabled()

        val entries = ArrayList<SettingsEntry>(12)

        entries.add(
            SettingsEntry(
                label = getString(R.string.menu_toggle_js) +
                    ": " + (if (jsEnabled) "On" else "Off"),
                iconRes = R.drawable.ic_code,
                action = { toggleActiveJavaScript() }
            )
        )

        if (host != null) {
            entries.add(
                SettingsEntry(
                    label = getString(R.string.menu_desktop_site) +
                        ": " + (if (isDesktop) "On" else "Off"),
                    iconRes = R.drawable.ic_desktop,
                    action = { toggleDesktopMode() }
                )
            )

            entries.add(
                SettingsEntry(
                    label = if (isBlocked) getString(R.string.menu_enable_site_blocking)
                    else getString(R.string.menu_disable_site_blocking),
                    iconRes = R.drawable.ic_shield,
                    isDanger = !isBlocked,
                    action = { toggleSiteBlocking() }
                )
            )
        }

        entries.add(
            SettingsEntry(
                label = getString(R.string.menu_custom_filters),
                iconRes = R.drawable.ic_filter_list,
                action = { showCustomFiltersDialog() }
            )
        )

        entries.add(
            SettingsEntry(
                label = getString(R.string.menu_freeze_settings),
                iconRes = R.drawable.ic_snowflake,
                action = { showFreezeSettingsDialog() }
            )
        )

        entries.add(
            SettingsEntry(
                label = getString(R.string.menu_add_shortcut),
                iconRes = R.drawable.ic_add_home,
                action = { addCurrentPageShortcut() }
            )
        )

        entries.add(
            SettingsEntry(
                label = getString(R.string.menu_reset_site_overrides),
                iconRes = R.drawable.ic_reset,
                isDanger = true,
                action = {
                    prefs.disabledHosts = emptySet()
                    prefs.desktopHosts = emptySet()
                    blocker.invalidateCache()
                    Toast.makeText(
                        this,
                        R.string.site_overrides_reset,
                        Toast.LENGTH_SHORT
                    ).show()
                    tabManager.getActiveWebView()?.let { wv ->
                        WebViewConfigurator.applyUserAgent(this, wv, false)
                    }
                }
            )
        )

        entries.add(
            SettingsEntry(
                label = getString(R.string.menu_clear),
                iconRes = R.drawable.ic_broom,
                isDanger = true,
                action = { clearCacheNow() }
            )
        )

        entries.add(
            SettingsEntry(
                label = getString(R.string.menu_clear_webview_data),
                iconRes = R.drawable.ic_delete,
                isDanger = true,
                action = { confirmClearWebViewData() }
            )
        )

        entries.add(
            SettingsEntry(
                label = getString(R.string.menu_about),
                iconRes = R.drawable.ic_info,
                action = { showAboutDialog() }
            )
        )

        val adapter = object : android.widget.ArrayAdapter<SettingsEntry>(
            this, R.layout.item_settings_row, entries
        ) {
            override fun getView(
                position: Int,
                convertView: View?,
                parent: ViewGroup
            ): View {
                val row = convertView ?: layoutInflater.inflate(
                    R.layout.item_settings_row, parent, false
                )
                val entry = entries[position]
                val icon = row.findViewById<android.widget.ImageView>(R.id.settingsIcon)
                val label = row.findViewById<TextView>(R.id.settingsLabel)
                val tint = getColor(
                    if (entry.isDanger) R.color.danger else R.color.icon_primary
                )
                icon.setImageResource(entry.iconRes)
                icon.setColorFilter(tint)
                label.text = entry.label
                label.setTextColor(
                    getColor(if (entry.isDanger) R.color.danger else R.color.text_primary)
                )
                return row
            }
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.menu_settings)
            .setAdapter(adapter) { _, which ->
                entries[which].action.invoke()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .styleDangerButtons(this)
    }

    private fun clearCacheNow() {
        tabManager.tabs.forEach { tab ->
            tab.webView?.clearHistory()
            tab.webView?.clearCache(true)
        }
        Toast.makeText(this, "Cache cleared", Toast.LENGTH_SHORT).show()
    }

    private fun showTabSwitcher() {
        TabSwitcherSheet(
            context = this,
            tabManager = tabManager,
            onVisibilityChanged = { visible ->
                if (visible) {
                    binding.footerText.visibility = View.VISIBLE
                } else {
                    val url = tabManager.getActiveWebView()?.url ?: ""
                    updateFooterFor(url)
                }
            },
            onLastTabCloseRequested = {
                showExitConfirm()
            }
        ).show()
    }

    private fun toggleCurrentBookmark() {
        val wv = tabManager.getActiveWebView() ?: return
        val url = wv.url ?: return
        if (url.isBlank() || url.startsWith("minimal://")) {
            Toast.makeText(this, R.string.bookmarks_nothing_here, Toast.LENGTH_SHORT).show()
            return
        }
        val title = wv.title.orEmpty()
        val nowBookmarked = bookmarks.toggle(url, title)
        Toast.makeText(
            this,
            if (nowBookmarked) R.string.bookmark_added else R.string.bookmark_removed,
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun updateTabBadge() {
        val active = tabManager.getActiveIndex() + 1
        val total = tabManager.count()
        binding.tabBadge.text = active.toString() + "/" + total
        updateJsBadge()
        updateBlockCountBadge()
    }

    private fun updateJsBadge() {
        binding.jsBadge.isSelected = tabManager.isActiveJsEnabled()
    }

    private fun toggleActiveJavaScript() {
        val enabled = tabManager.toggleActiveJavaScript()
        updateJsBadge()
        Toast.makeText(
            this,
            "JavaScript: " + (if (enabled) "ON" else "OFF"),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun updateBlockCountBadge() {
        val count = tabManager.getActiveBlockedCount()
        if (count <= 0) {
            binding.blockCountBadge.visibility = View.GONE
        } else {
            binding.blockCountBadge.visibility = View.VISIBLE
            binding.blockCountBadge.text = count.toString()
        }
    }

    private fun showBlockedCountDetail() {
        val count = tabManager.getActiveBlockedCount()
        Toast.makeText(
            this,
            getString(R.string.blocked_count_toast, count),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun currentHost(): String? {
        val url = tabManager.getActiveWebView()?.url ?: return null
        if (url.startsWith("minimal://")) return null
        return try {
            URI(url).host?.lowercase()?.removePrefix("www.")
        } catch (_: Exception) {
            null
        }
    }

    private fun toggleSiteBlocking() {
        val host = currentHost() ?: return
        val wv = tabManager.getActiveWebView() ?: return
        if (prefs.isHostDisabled(host)) {
            prefs.removeDisabledHostsMatching(host)
            Toast.makeText(
                this,
                getString(R.string.blocking_enabled_toast, host),
                Toast.LENGTH_SHORT
            ).show()
        } else {
            prefs.addDisabledHost(host)
            Toast.makeText(
                this,
                getString(R.string.blocking_disabled_toast, host),
                Toast.LENGTH_SHORT
            ).show()
        }
        blocker.invalidateCache()
        wv.reload()
    }

    private fun toggleDesktopMode() {
        val host = currentHost() ?: return
        val wv = tabManager.getActiveWebView() ?: return
        val currentUrl = wv.url ?: return

        val nowDesktop: Boolean
        val targetHost: String

        if (prefs.isDesktopHost(host)) {
            // Turning OFF. Removes the entry that was matching, which
            // may be the parent domain rather than the m. subdomain.
            prefs.removeDesktopHostMatching(host)
            nowDesktop = false
            targetHost = host
            Toast.makeText(
                this,
                getString(R.string.desktop_off_toast, host),
                Toast.LENGTH_SHORT
            ).show()
        } else {
            // Turning ON. If we are on a mobile subdomain like
            // m.youtube.com, add the parent (youtube.com) instead and
            // navigate to it. The m. subdomain serves mobile HTML
            // regardless of UA -- only the parent domain honours the
            // desktop UA string.
            val parent = mobileSubdomainParent(host)
            if (parent != null) {
                prefs.addDesktopHost(parent)
                targetHost = parent
            } else {
                prefs.addDesktopHost(host)
                targetHost = host
            }
            nowDesktop = true
            Toast.makeText(
                this,
                getString(R.string.desktop_on_toast, targetHost),
                Toast.LENGTH_SHORT
            ).show()
        }

        WebViewConfigurator.applyUserAgent(this, wv, nowDesktop)

        // When we switched to a different host (mobile subdomain ->
        // parent), navigate to that host's root. Otherwise reload the
        // current URL. Either way, send the new UA as a per-load header
        // and force revalidation so we do not serve the cached mobile
        // HTML from the disk cache.
        val targetUrl = if (targetHost != host) {
            "https://" + targetHost + "/"
        } else {
            currentUrl
        }

        val ua = wv.settings.userAgentString ?: ""
        try {
            wv.loadUrl(
                targetUrl,
                mapOf(
                    "User-Agent" to ua,
                    "Cache-Control" to "no-cache"
                )
            )
        } catch (t: Throwable) {
            wv.reload()
        }
    }

    private fun showFreezeSettingsDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_freeze_settings, null)
        val fgSpinner = view.findViewById<android.widget.Spinner>(R.id.fgSpinner)
        val bgSpinner = view.findViewById<android.widget.Spinner>(R.id.bgSpinner)

        val labels = arrayOf("1 min", "2 min", "5 min", "10 min", "30 min", "Never")
        val values = intArrayOf(1, 2, 5, 10, 30, 0)

        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            labels
        )
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        fgSpinner.adapter = adapter
        bgSpinner.adapter = adapter

        val fgIdx = values.indexOf(prefs.freezeIdleForegroundMinutes)
            .let { if (it < 0) 3 else it }   // fall back to "10 min"
        val bgIdx = values.indexOf(prefs.freezeIdleBackgroundMinutes)
            .let { if (it < 0) 1 else it }   // fall back to "2 min"
        fgSpinner.setSelection(fgIdx)
        bgSpinner.setSelection(bgIdx)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.menu_freeze_settings)
            .setView(view)
            .setPositiveButton(R.string.action_save) { _, _ ->
                prefs.freezeIdleForegroundMinutes =
                    values[fgSpinner.selectedItemPosition]
                prefs.freezeIdleBackgroundMinutes =
                    values[bgSpinner.selectedItemPosition]
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .styleDangerButtons(this)
    }

    /**
     * If the host is a mobile subdomain like "m.example.com", return the
     * parent domain "example.com". Otherwise null.
     *
     * Only strips a single leading "m." because that is the convention
     * used by every major site (YouTube, Facebook, Twitter, Reddit).
     * Hosts like "mobile.example.com" are left alone because they are
     * not a universal convention.
     */
    private fun mobileSubdomainParent(host: String): String? {
        if (!host.startsWith("m.")) return null
        val parent = host.substring(2)
        if (!parent.contains('.')) return null
        return parent
    }

    private fun updateFooterFor(url: String) {
        binding.footerText.visibility =
            if (url.startsWith(Prefs.HOME_URL)) View.VISIBLE else View.GONE
    }

    private fun showExitConfirm() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.exit_title)
            .setMessage(R.string.exit_message)
            .setPositiveButton(R.string.exit_confirm) { _, _ ->
                exiting = true
                SessionStore.clear(this)
                finishAndRemoveTask()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .styleDangerButtons(this, positive = true, negative = true)
    }

    private fun confirmClearWebViewData() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.clear_webview_data_title)
            .setMessage(R.string.clear_webview_data_message)
            .setPositiveButton(R.string.clear_webview_data_confirm) { _, _ ->
                clearWebViewDataAndRestart()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .styleDangerButtons(this, positive = true, negative = true)
    }

    private fun clearWebViewDataAndRestart() {
        // 1. Wipe HTTP cache via a throwaway WebView. The current tabs
        //    are about to be destroyed, so caching them is pointless.
        try {
            val throwaway = WebView(this)
            throwaway.clearCache(true)
            throwaway.destroy()
        } catch (_: Throwable) {}

        // 2. Wipe cookies for every domain.
        try {
            val cm = android.webkit.CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
        } catch (_: Throwable) {}

        // 3. Wipe localStorage, IndexedDB, service workers.
        try {
            android.webkit.WebStorage.getInstance().deleteAllData()
        } catch (_: Throwable) {}

        // 4. Wipe session so the next cold start begins with one home
        //    tab. Without this, the previous URL is restored and could
        //    still land on the page whose renderer state is dead.
        SessionStore.clear(this)

        // 5. Set exiting so onStop does not re-save the session.
        exiting = true

        Toast.makeText(
            this,
            R.string.clear_webview_data_done,
            Toast.LENGTH_SHORT
        ).show()

        // 6. Kill the process. Android will spawn a fresh WebView
        //    renderer on next launch, unaffected by whatever corrupted
        //    the previous one.
        finishAndRemoveTask()
    }

    private fun addCurrentPageShortcut() {
        val wv = tabManager.getActiveWebView() ?: return
        val url = wv.url
        if (url.isNullOrBlank() || url.startsWith("minimal://")) {
            Toast.makeText(this, R.string.shortcut_needs_page, Toast.LENGTH_SHORT).show()
            return
        }
        val tab = tabManager.findByWebView(wv)
        val result = ShortcutHelper.requestPin(
            context = this,
            url = url,
            title = (tab?.title ?: wv.title).orEmpty(),
            favicon = tab?.favicon
        )
        val msgRes = when (result) {
            ShortcutHelper.Result.PINNED      -> R.string.shortcut_requested
            ShortcutHelper.Result.UNSUPPORTED -> R.string.shortcut_unsupported
            ShortcutHelper.Result.INVALID     -> R.string.shortcut_needs_page
        }
        Toast.makeText(this, msgRes, Toast.LENGTH_SHORT).show()
    }

    // -------------------------------------------------------------------------
    // Ad blocking dialog
    // -------------------------------------------------------------------------

    private fun showCustomFiltersDialog() {
        val store = BlocklistStore.get(this)
        val cosmeticStore = CosmeticStore.get(this)
        val view = layoutInflater.inflate(R.layout.dialog_custom_filters, null)

        val editSubs            = view.findViewById<EditText>(R.id.editSubscriptions)
        val warehouseContainer  = view.findViewById<LinearLayout>(R.id.warehouseContainer)
        val warehouseEmptyText  = view.findViewById<TextView>(R.id.warehouseEmptyText)
        val editCosmetics       = view.findViewById<EditText>(R.id.editCosmeticSubscriptions)
        val cosmeticContainer   = view.findViewById<LinearLayout>(R.id.cosmeticWarehouseContainer)
        val cosmeticEmptyText   = view.findViewById<TextView>(R.id.cosmeticWarehouseEmptyText)
        val editBlocklist       = view.findViewById<EditText>(R.id.editBlocklist)
        val editPatterns        = view.findViewById<EditText>(R.id.editPatterns)
        val statsView           = view.findViewById<TextView>(R.id.customFilterStats)

        editBlocklist.setText(prefs.customBlocklist)
        editPatterns.setText(prefs.customFilters)

        editSubs.setText(
            store.listAll().map { it.url }.sorted().joinToString("\n")
        )
        editCosmetics.setText(
            cosmeticStore.listAll().map { it.url }.sorted().joinToString("\n")
        )

        fun refreshStats() {
            val s = blocker.stats()
            statsView.text = getString(
                R.string.custom_filters_stats,
                s.hosts,
                s.patterns,
                CosmeticFilter.ruleCount()
            )
        }

        fun refreshBlocklistWarehouse() {
            val entries = store.listAll()
            warehouseContainer.removeAllViews()
            if (entries.isEmpty()) {
                warehouseEmptyText.visibility = View.VISIBLE
            } else {
                warehouseEmptyText.visibility = View.GONE
                for (e in entries) {
                    val row = layoutInflater.inflate(
                        R.layout.item_warehouse_list,
                        warehouseContainer,
                        false
                    )
                    val urlView = row.findViewById<TextView>(R.id.warehouseUrl)
                    val metaView = row.findViewById<TextView>(R.id.warehouseMeta)
                    val removeBtn = row.findViewById<ImageButton>(R.id.removeWarehouseList)

                    urlView.text = e.url

                    val hostLabel = e.hostCount.toString() + " hosts"
                    val sizeLabel = humanSize(e.byteSize)
                    val ageLabel = humanAge(e.lastFetched)
                    val prefix = if (e.ok) "" else "FAILED - "
                    metaView.text = prefix + hostLabel + " - " + sizeLabel + " - " + ageLabel

                    removeBtn.setOnClickListener {
                        store.remove(e.url)
                        blocker.reloadCustomRules()
                        refreshBlocklistWarehouse()
                        refreshStats()
                    }

                    warehouseContainer.addView(row)
                }
            }
            refreshStats()
        }

        fun refreshCosmeticWarehouse() {
            val entries = cosmeticStore.listAll()
            cosmeticContainer.removeAllViews()
            if (entries.isEmpty()) {
                cosmeticEmptyText.visibility = View.VISIBLE
            } else {
                cosmeticEmptyText.visibility = View.GONE
                for (e in entries) {
                    val row = layoutInflater.inflate(
                        R.layout.item_warehouse_list,
                        cosmeticContainer,
                        false
                    )
                    val urlView = row.findViewById<TextView>(R.id.warehouseUrl)
                    val metaView = row.findViewById<TextView>(R.id.warehouseMeta)
                    val removeBtn = row.findViewById<ImageButton>(R.id.removeWarehouseList)

                    urlView.text = e.url

                    val sizeLabel = humanSize(e.byteSize)
                    val ageLabel = humanAge(e.lastFetched)
                    val prefix = if (e.ok) "" else "FAILED - "
                    metaView.text = prefix + sizeLabel + " - " + ageLabel

                    removeBtn.setOnClickListener {
                        cosmeticStore.remove(e.url)
                        reloadCosmeticFilter(cosmeticStore)
                        refreshCosmeticWarehouse()
                        refreshStats()
                    }

                    cosmeticContainer.addView(row)
                }
            }
            refreshStats()
        }

        refreshBlocklistWarehouse()
        refreshCosmeticWarehouse()

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.menu_custom_filters)
            .setView(view)
            .setPositiveButton(R.string.action_save) { _, _ ->
                prefs.customBlocklist = editBlocklist.text.toString()
                prefs.customFilters = editPatterns.text.toString()

                val desiredBlock = editSubs.text.toString()
                    .lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("!") }
                    .toSet()

                val desiredCosmetic = editCosmetics.text.toString()
                    .lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("!") }
                    .toSet()

                lifecycleScope.launch(Dispatchers.IO) {
                    // Blocklist warehouse diff.
                    val existingBlock = store.listAll().map { it.url }.toSet()
                    val blockToAdd = desiredBlock.filter { it !in existingBlock }
                    val blockToRemove = existingBlock.filter { it !in desiredBlock }
                    for (u in blockToRemove) store.remove(u)

                    // Cosmetic warehouse diff.
                    val existingCosmetic = cosmeticStore.listAll().map { it.url }.toSet()
                    val cosmeticToAdd = desiredCosmetic.filter { it !in existingCosmetic }
                    val cosmeticToRemove = existingCosmetic.filter { it !in desiredCosmetic }
                    for (u in cosmeticToRemove) cosmeticStore.remove(u)

                    // Fetch additions.
                    var failCount = 0
                    for (u in blockToAdd) {
                        if (!store.addAndFetch(u).ok) failCount++
                    }
                    for (u in cosmeticToAdd) {
                        if (!cosmeticStore.addAndFetch(u).ok) failCount++
                    }

                    // Reload cosmetic filter from whatever is on disk
                    // now. Clear if the warehouse ended up empty.
                    val raw = cosmeticStore.loadAllRaw()
                    if (raw.isEmpty()) CosmeticFilter.clear()
                    else CosmeticFilter.updateFrom(raw)

                    blocker.reloadCustomRules()

                    val added = blockToAdd.size + cosmeticToAdd.size
                    val removed = blockToRemove.size + cosmeticToRemove.size

                    withContext(Dispatchers.Main) {
                        val msg = when {
                            added == 0 && removed == 0 && failCount == 0 ->
                                getString(R.string.custom_filters_saved)
                            failCount > 0 ->
                                "Saved (" + failCount + " failed)"
                            removed > 0 && added == 0 -> {
                                if (removed == 1) "Removed 1 list"
                                else "Removed " + removed + " lists"
                            }
                            else -> "Saved. Added " + added + ", removed " + removed
                        }
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNeutralButton(R.string.action_clear) { _, _ ->
                prefs.customBlocklist = ""
                prefs.customFilters = ""
                blocker.reloadCustomRules()
                Toast.makeText(this, R.string.custom_filters_cleared, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .styleDangerButtons(this, neutral = true, negative = true)
    }

    private fun reloadCosmeticFilter(store: CosmeticStore) {
        lifecycleScope.launch(Dispatchers.IO) {
            val raw = store.loadAllRaw()
            if (raw.isEmpty()) CosmeticFilter.clear()
            else CosmeticFilter.updateFrom(raw)
        }
    }

    private fun humanSize(bytes: Long): String {
        return when {
            bytes >= 1024L * 1024L -> (bytes / (1024L * 1024L)).toString() + " MB"
            bytes >= 1024L         -> (bytes / 1024L).toString() + " KB"
            else                   -> bytes.toString() + " B"
        }
    }

    private fun humanAge(ms: Long): String {
        if (ms <= 0L) return "never"
        val diff = System.currentTimeMillis() - ms
        if (diff < 0L) return "just now"
        val mins = diff / 60_000L
        if (mins < 1L) return "just now"
        if (mins < 60L) return mins.toString() + "m ago"
        val hours = mins / 60L
        if (hours < 24L) return hours.toString() + "h ago"
        val days = hours / 24L
        return days.toString() + "d ago"
    }

    // -------------------------------------------------------------------------
    // BrowserUiListener
    // -------------------------------------------------------------------------

    override fun onUrlChanged(view: WebView, url: String) {
        if (view !== tabManager.getActiveWebView()) return
        updateFooterFor(url)

        if (url.startsWith(Prefs.HOME_URL)) {
            tabManager.getActive()?.favicon = null
            binding.favicon.setImageDrawable(null)
            binding.favicon.visibility = View.GONE
        }

        val currentTabId = tabManager.getActive()?.id ?: -1L
        val tabChanged = currentTabId != lastSeenTabId
        lastSeenTabId = currentTabId

        if (tabChanged && binding.findBar.visibility == View.VISIBLE) {
            hideFindBar()
        }

        if (binding.addressBar.hasFocus() && !tabChanged) return
        setAddressBarText(displayUrl(url))
        updateBlockCountBadge()
    }

    override fun onNavStateChanged(view: WebView, canGoBack: Boolean, canGoForward: Boolean) {
        if (view !== tabManager.getActiveWebView()) return
        binding.btnForward.isEnabled = canGoForward
    }

    override fun onPageLoadStarted(view: WebView) {
        if (view !== tabManager.getActiveWebView()) return
        binding.progressBar.progress = 0
        binding.progressBar.visibility = View.VISIBLE
        updateBlockCountBadge()
        vaultController.hidePill()

        if (binding.findBar.visibility == View.VISIBLE) {
            binding.findCount.visibility = View.GONE
        }
    }

    override fun onPageLoadFinished(view: WebView) {
        if (view !== tabManager.getActiveWebView()) return

        binding.swipeRefresh.isRefreshing = false

        val url = view.url ?: return

        val title = view.title.orEmpty()

        val tab = tabManager.findByWebView(view)

        val icon = tab?.favicon
        // Capture the timestamp on the UI thread so racing coroutines
        // preserve visit order. `record` sorts consumers by lastVisited,
        // so even if two coroutines race, ordering is correct.

        val now = System.currentTimeMillis()
        lifecycleScope.launch(Dispatchers.IO) {
            history.record(url, title, icon, now)
        }
        updateBlockCountBadge()

        if (binding.findBar.visibility == View.VISIBLE) {
            val q = binding.findInput.text.toString()
            if (q.isNotEmpty()) doFind(q)
        }
    }

    override fun onPageLoadError(view: WebView?, description: String, url: String?) {
        if (view != null && view !== tabManager.getActiveWebView()) return
        binding.progressBar.visibility = View.GONE
        binding.swipeRefresh.isRefreshing = false
        binding.favicon.setImageDrawable(null)
        binding.favicon.visibility = View.GONE
        view?.loadDataWithBaseURL(
            null, errorPageHtml(description, url), "text/html", "utf-8", null
        )
    }

    override fun onRenderProcessGone(view: WebView) {
        Toast.makeText(this, "Renderer crashed - restarting", Toast.LENGTH_SHORT).show()
        tabManager.handleWebViewDestroyed(view)
        recreate()
    }

    override fun onDownloadRequested(view: WebView, url: String) {
        DownloadHandler.handle(
            activity = this,
            webView = view,
            url = url,
            userAgent = view.settings.userAgentString,
            contentDisposition = null,
            mimeType = null,
            contentLength = -1L
        )
    }

    // -------------------------------------------------------------------------
    // Navigation helpers
    // -------------------------------------------------------------------------

    // -------------------------------------------------------------------------
    // Find in page
    // -------------------------------------------------------------------------

    private fun showFindBar() {
        if (binding.findBar.visibility == View.VISIBLE) {
            binding.findInput.requestFocus()
            showKeyboard()
            return
        }

        binding.topBar.visibility = View.GONE
        binding.findBar.visibility = View.VISIBLE

        binding.findInput.setText("")
        binding.findCount.visibility = View.GONE
        binding.findPrev.isEnabled = false
        binding.findNext.isEnabled = false

        binding.findInput.requestFocus()
        // Delay so the view has been laid out before we ask for the IME.
        binding.findInput.postDelayed({ showKeyboard() }, 100L)
    }

    private fun hideFindBar() {
        if (binding.findBar.visibility != View.VISIBLE) return

        binding.findBar.visibility = View.GONE
        binding.topBar.visibility = View.VISIBLE

        binding.findCount.visibility = View.GONE
        binding.findPrev.isEnabled = false
        binding.findNext.isEnabled = false

        binding.findInput.setText("")
        tabManager.getActiveWebView()?.clearMatches()

        hideKeyboard()
        binding.addressBar.clearFocus()
    }

    private fun doFind(query: String) {
        val wv = tabManager.getActiveWebView() ?: return
        if (query.isEmpty()) {
            wv.clearMatches()
            binding.findCount.visibility = View.GONE
            binding.findPrev.isEnabled = false
            binding.findNext.isEnabled = false
            return
        }
        wv.findAllAsync(query)
    }

    private fun findNext(forward: Boolean) {
        val wv = tabManager.getActiveWebView() ?: return
        if (binding.findInput.text.isNullOrEmpty()) return
        wv.findNext(forward)
    }

    private fun updateFindCount(activeMatch: Int, totalMatches: Int) {
        if (binding.findBar.visibility != View.VISIBLE) return

        if (totalMatches == 0) {
            binding.findCount.text = getString(R.string.find_no_matches)
            binding.findCount.setTextColor(getColor(R.color.js_badge_off))
            binding.findPrev.isEnabled = false
            binding.findNext.isEnabled = false
        } else {
            // WebView reports the first match as ordinal 0 after
            // findAllAsync (0-based on the initial pass, 1-based after
            // findNext). Clamp so the counter always reads 1..total.
            val ordinal = activeMatch.coerceIn(1, totalMatches)
            binding.findCount.text =
                getString(R.string.find_count_format, ordinal, totalMatches)
            binding.findCount.setTextColor(getColor(R.color.text_secondary))
            binding.findPrev.isEnabled = true
            binding.findNext.isEnabled = true
        }
        binding.findCount.visibility = View.VISIBLE
    }

    private fun showKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(binding.findInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(binding.findInput.windowToken, 0)
    }

    private fun loadHome() {
        setAddressBarText("")
        tabManager.loadActive(Prefs.HOME_URL)
    }

    private fun displayUrl(url: String): String =
        if (url.startsWith("minimal://")) "" else url

    private fun isHttpUrl(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) ||
        url.startsWith("https://", ignoreCase = true)

    private fun navigate() {
        val input = binding.addressBar.text.toString().trim()
        if (input.isEmpty()) return
        binding.progressBar.progress = 0
        binding.progressBar.visibility = View.VISIBLE
        tabManager.loadActive(normalize(input))
        binding.addressBar.clearFocus()
    }

    private fun normalize(input: String): String = when {
        input.startsWith("http://") || input.startsWith("https://") -> input
        input.contains(" ") || !input.contains(".") ->
            "https://search.brave.com/search?q=" + URLEncoder.encode(input, "UTF-8")
        else -> "https://" + input
    }

    private fun errorPageHtml(description: String, url: String?): String {
        val safeDesc = description.replace("&", "&amp;").replace("<", "&lt;")
        val safeUrl  = (url ?: "").replace("&", "&amp;").replace("<", "&lt;")
        return "<!DOCTYPE html>" +
            "<html><head>" +
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">" +
            "<style>" +
            "html, body { margin: 0; padding: 0; background: #0A0A0A; }" +
            "body { font-family: -apple-system, system-ui, sans-serif; " +
            "color: #FFFFFF; padding: 64px 24px; text-align: center; }" +
            "h1 { font-size: 20px; font-weight: 600; margin: 0 0 8px; }" +
            "p  { font-size: 15px; color: #8A8A8A; margin: 0 0 4px; }" +
            ".url { font-size: 12px; color: #666666; word-break: break-all; " +
            "margin-top: 20px; }" +
            "</style>" +
            "</head><body>" +
            "<h1>Can't open this page</h1>" +
            "<p>" + safeDesc + "</p>" +
            "<p class=\"url\">" + safeUrl + "</p>" +
            "</body></html>"
    }

    companion object {
        const val EXTRA_SHORTCUT_URL = "com.minimalbrowser.EXTRA_SHORTCUT_URL"
        private const val MAX_VISIBLE_SUGGESTIONS = 6
        private const val KEY_TAB_URLS = "mb_tab_urls"
        private const val KEY_ACTIVE_TAB = "mb_active_tab"
        private const val KEY_TAB_JS = "mb_tab_js"

        private const val FREEZE_CHECK_INTERVAL_MS = 60_000L
    }
}
