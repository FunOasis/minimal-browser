package com.example.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.core.AdBlockerEngine
import com.example.core.CosmeticRules
import com.example.core.HOME_URL
import com.example.core.ReadableArticle
import com.example.core.ReaderMode
import com.example.core.Scoring
import com.example.core.UrlCleaner
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap

data class WebViewCallbacks(
    val onPageStarted: (tabId: Int, url: String) -> Unit,
    val onPageFinished: (tabId: Int, url: String, title: String) -> Unit,
    val onTitleChanged: (tabId: Int, title: String) -> Unit,
    val onProgressChanged: (tabId: Int, progress: Int) -> Unit,
    val onHistoryStateChanged: (tabId: Int, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    val onBlockedRequest: (tabId: Int, blockedUrl: String) -> Unit,
    val onPageError: (tabId: Int, message: String) -> Unit,
    val onDownloadRequested: (url: String, fileName: String, mimeType: String, contentLength: Long) -> Unit,
    val onPasswordFormDetected: (tabId: Int, origin: String) -> Unit,
    val onCredentialSubmitted: (tabId: Int, host: String, username: String, password: String) -> Unit,
    val onReaderAvailability: (tabId: Int, article: ReadableArticle?) -> Unit,
    val onFindResult: (activeMatchOrdinal: Int, numberOfMatches: Int) -> Unit,
    val shouldRemoveParams: () -> List<String>,
    val isDesktopHost: (host: String) -> Boolean,
    val getCosmeticRules: () -> CosmeticRules
)

/**
 * Manages live Android WebView instances for active/non-frozen tabs with:
 * - real-time request ad/tracker blocking via shouldInterceptRequest
 * - cosmetic CSS injection
 * - tracking-parameter stripping
 * - per-tab JS toggle & per-host Desktop UA override
 * - safe password form detection / save prompt bridge
 * - native find-in-page and reader mode extraction
 */
class TabWebViewManager(
    private val context: Context,
    private val adBlocker: AdBlockerEngine,
    private val callbacks: WebViewCallbacks
) {
    private val webViews = ConcurrentHashMap<Int, WebView>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mobileUserAgent = WebSettings.getDefaultUserAgent(context)

    fun getOrCreate(tabId: Int, javaScriptEnabled: Boolean): WebView {
        webViews[tabId]?.let { existing ->
            existing.settings.javaScriptEnabled = javaScriptEnabled
            return existing
        }
        return createWebView(tabId, javaScriptEnabled).also { webViews[tabId] = it }
    }

    fun get(tabId: Int): WebView? = webViews[tabId]

    fun destroyTab(tabId: Int) {
        val wv = webViews.remove(tabId) ?: return
        runCatching {
            wv.stopLoading()
            wv.removeJavascriptInterface(BRIDGE_NAME)
            wv.clearHistory()
            wv.destroy()
        }
    }

    fun destroyAll() {
        val ids = webViews.keys.toList()
        ids.forEach { destroyTab(it) }
    }

    fun clearCache() {
        webViews.values.forEach { it.clearCache(true) }
    }

    fun applyDesktopUa(tabId: Int, url: String) {
        val wv = webViews[tabId] ?: return
        val host = Scoring.prettyHost(url)
        val desktop = host.isNotEmpty() && callbacks.isDesktopHost(host)
        val targetUa = if (desktop) DESKTOP_USER_AGENT else mobileUserAgent
        if (wv.settings.userAgentString != targetUa) {
            wv.settings.userAgentString = targetUa
            wv.settings.useWideViewPort = true
            wv.settings.loadWithOverviewMode = true
        }
    }

    fun loadUrl(tabId: Int, rawUrl: String, javaScriptEnabled: Boolean) {
        if (rawUrl == HOME_URL) return
        val cleaned = UrlCleaner.cleanUrl(rawUrl, callbacks.shouldRemoveParams())
        if (!Scoring.isSafeHttpUrl(cleaned)) return
        val wv = getOrCreate(tabId, javaScriptEnabled)
        applyDesktopUa(tabId, cleaned)
        wv.loadUrl(cleaned)
    }

    fun setJavaScriptEnabled(tabId: Int, enabled: Boolean) {
        webViews[tabId]?.settings?.javaScriptEnabled = enabled
    }

    fun injectCosmetics(tabId: Int, url: String) {
        val wv = webViews[tabId] ?: return
        if (!wv.settings.javaScriptEnabled) return
        val host = Scoring.prettyHost(url)
        if (host.isEmpty() || adBlocker.isHostDisabled(host)) return
        val css = callbacks.getCosmeticRules().cssFor(url)
        if (css.isEmpty()) return
        val jsLiteral = Json.encodeToString(kotlinx.serialization.serializer<String>(), css)
        val script = """
            (function() {
              try {
                var id = 'mb-cosmetic-style';
                var el = document.getElementById(id);
                if (!el) {
                  el = document.createElement('style');
                  el.id = id;
                  (document.head || document.documentElement).appendChild(el);
                }
                el.textContent = $jsLiteral;
              } catch (e) {}
            })();
        """.trimIndent()
        wv.evaluateJavascript(script, null)
    }

    fun extractReaderArticle(tabId: Int, onResult: (ReadableArticle?) -> Unit) {
        val wv = webViews[tabId] ?: run {
            onResult(null)
            return
        }
        wv.evaluateJavascript(ReaderMode.EXTRACTION_JS) { result ->
            onResult(ReaderMode.parseFromWebViewResult(result))
        }
    }

    fun fillCredentials(tabId: Int, username: String, password: String) {
        val wv = webViews[tabId] ?: return
        if (!wv.settings.javaScriptEnabled) return
        val uLit = Json.encodeToString(kotlinx.serialization.serializer<String>(), username)
        val pLit = Json.encodeToString(kotlinx.serialization.serializer<String>(), password)
        val js = """
            (function() {
              try {
                var pw = document.querySelector('input[type="password"]');
                if (!pw) return;
                var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
                var setVal = function(el, val) {
                  if (!el) return;
                  setter.call(el, val);
                  el.dispatchEvent(new Event('input', { bubbles: true }));
                  el.dispatchEvent(new Event('change', { bubbles: true }));
                };
                var form = pw.form || document;
                var user = form.querySelector('input[type="email"], input[autocomplete="username"], input[name*="user" i], input[name*="email" i], input[type="text"]');
                setVal(user, $uLit);
                setVal(pw, $pLit);
              } catch (e) {}
            })();
        """.trimIndent()
        wv.evaluateJavascript(js, null)
    }

    fun findAll(tabId: Int, query: String) {
        val wv = webViews[tabId] ?: return
        if (query.isBlank()) {
            wv.clearMatches()
            callbacks.onFindResult(0, 0)
        } else {
            wv.findAllAsync(query)
        }
    }

    fun findNext(tabId: Int, forward: Boolean) {
        webViews[tabId]?.findNext(forward)
    }

    fun clearFind(tabId: Int) {
        webViews[tabId]?.clearMatches()
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun createWebView(tabId: Int, javaScriptEnabled: Boolean): WebView {
        return WebView(context).apply {
            setBackgroundColor(Color.BLACK)
            settings.apply {
                this.javaScriptEnabled = javaScriptEnabled
                domStorageEnabled = true
                databaseEnabled = false
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                useWideViewPort = true
                loadWithOverviewMode = true
                safeBrowsingEnabled = true
                cacheMode = WebSettings.LOAD_DEFAULT
                mediaPlaybackRequiresUserGesture = true
                setSupportMultipleWindows(false)
            }

            addJavascriptInterface(PasswordBridge(tabId), BRIDGE_NAME)

            setFindListener { activeOrdinal, numberOfMatches, isDoneCounting ->
                if (isDoneCounting) {
                    val displayOrdinal = if (numberOfMatches > 0) activeOrdinal + 1 else 0
                    mainHandler.post { callbacks.onFindResult(displayOrdinal, numberOfMatches) }
                }
            }

            setDownloadListener(DownloadListener { url, _, contentDisposition, mimeType, contentLength ->
                if (Scoring.isSafeHttpUrl(url)) {
                    val guessed = URLUtil.guessFileName(url, contentDisposition, mimeType)
                    val clean = Scoring.sanitizeFilename(guessed)
                    mainHandler.post {
                        callbacks.onDownloadRequested(url, clean, mimeType ?: "application/octet-stream", contentLength)
                    }
                }
            })

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    mainHandler.post { callbacks.onProgressChanged(tabId, newProgress) }
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) {
                        mainHandler.post { callbacks.onTitleChanged(tabId, title) }
                    }
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val reqUrl = request?.url?.toString() ?: return false
                    if (!Scoring.isSafeHttpUrl(reqUrl)) {
                        // Block javascript:, file:, data:, intent: navigations
                        return true
                    }
                    if (request.isForMainFrame) {
                        val cleaned = UrlCleaner.cleanUrl(reqUrl, callbacks.shouldRemoveParams())
                        if (cleaned != reqUrl) {
                            view?.loadUrl(cleaned)
                            return true
                        }
                        applyDesktopUa(tabId, cleaned)
                    }
                    return false
                }

                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val req = request ?: return null
                    if (req.isForMainFrame) return null
                    val reqUrl = req.url?.toString() ?: return null
                    val pageUrl = mainHandlerSafeUrl(view)
                    val pageHost = pageUrl?.let { Scoring.prettyHost(it) }
                    if (adBlocker.isBlocked(reqUrl, pageHost)) {
                        mainHandler.post { callbacks.onBlockedRequest(tabId, reqUrl) }
                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }
                    return null
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    val u = url ?: return
                    mainHandler.post {
                        callbacks.onPageStarted(tabId, u)
                        callbacks.onHistoryStateChanged(tabId, view?.canGoBack() == true, view?.canGoForward() == true)
                    }
                }

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                    val u = url ?: return
                    if (Scoring.isSafeHttpUrl(u)) {
                        injectCosmetics(tabId, u)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    val u = url ?: return
                    val title = view?.title.orEmpty()
                    mainHandler.post {
                        callbacks.onPageFinished(tabId, u, title)
                        callbacks.onHistoryStateChanged(tabId, view?.canGoBack() == true, view?.canGoForward() == true)
                    }
                    if (Scoring.isSafeHttpUrl(u) && view?.settings?.javaScriptEnabled == true) {
                        injectCosmetics(tabId, u)
                        injectPasswordObserver(view)
                        view.evaluateJavascript(ReaderMode.EXTRACTION_JS) { raw ->
                            val article = ReaderMode.parseFromWebViewResult(raw)
                            mainHandler.post { callbacks.onReaderAvailability(tabId, article) }
                        }
                    } else {
                        mainHandler.post { callbacks.onReaderAvailability(tabId, null) }
                    }
                }

                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                    if (request?.isForMainFrame == true) {
                        val desc = error?.description?.toString() ?: "Failed to load page"
                        mainHandler.post { callbacks.onPageError(tabId, desc) }
                    }
                }
            }
        }
    }

    @Volatile private var lastKnownUrls = java.util.concurrent.ConcurrentHashMap<Int, String>()

    fun recordCurrentUrl(tabId: Int, url: String) {
        lastKnownUrls[tabId] = url
    }

    private fun mainHandlerSafeUrl(view: WebView?): String? {
        if (view == null) return null
        val id = webViews.entries.firstOrNull { it.value === view }?.key ?: return null
        return lastKnownUrls[id]
    }

    private fun injectPasswordObserver(view: WebView) {
        view.evaluateJavascript(PASSWORD_OBSERVER_JS, null)
    }

    private inner class PasswordBridge(private val tabId: Int) {
        @JavascriptInterface
        fun onPasswordForm(origin: String) {
            if (!Scoring.isSafeHttpUrl(origin)) return
            mainHandler.post { callbacks.onPasswordFormDetected(tabId, origin) }
        }

        @JavascriptInterface
        fun onLoginSubmit(host: String, username: String, password: String) {
            if (host.isBlank() || username.isBlank() || password.isBlank()) return
            mainHandler.post { callbacks.onCredentialSubmitted(tabId, host, username, password) }
        }
    }

    companion object {
        private const val BRIDGE_NAME = "MinimalVaultBridge"
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private val PASSWORD_OBSERVER_JS = """
            (function() {
              try {
                if (window.__mbVaultHooked) return;
                window.__mbVaultHooked = true;
                var check = function() {
                  var pw = document.querySelector('input[type="password"]');
                  if (pw) {
                    $BRIDGE_NAME.onPasswordForm(location.origin);
                  }
                };
                check();
                document.addEventListener('submit', function(e) {
                  try {
                    var form = e.target;
                    if (!form || !form.querySelector) return;
                    var pw = form.querySelector('input[type="password"]');
                    if (!pw || !pw.value) return;
                    var user = form.querySelector('input[type="email"], input[autocomplete="username"], input[name*="user" i], input[name*="email" i], input[type="text"]');
                    if (!user || !user.value) return;
                    $BRIDGE_NAME.onLoginSubmit(location.hostname, user.value, pw.value);
                  } catch (err) {}
                }, true);
              } catch (e) {}
            })();
        """.trimIndent()
    }
}
