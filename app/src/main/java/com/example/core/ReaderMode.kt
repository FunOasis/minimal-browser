package com.example.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object ReaderMode {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class RawBlock(
        val type: String,
        val level: Int? = null,
        val text: String? = null,
        val ordered: Boolean? = null,
        val items: List<String>? = null,
        val src: String? = null,
        val alt: String? = null
    )

    @Serializable
    private data class RawArticle(
        val title: String,
        val byline: String? = null,
        val siteName: String = "",
        val url: String = "",
        val readingMinutes: Int = 1,
        val wordCount: Int = 0,
        val blocks: List<RawBlock> = emptyList()
    )

    /**
     * Self-contained DOM extractor executed inside the WebView.
     * Strips nav/ads/scripts/forms and returns structured JSON blocks only (no raw HTML injection).
     */
    const val EXTRACTION_JS: String = """
        (function() {
          try {
            var baseUrl = location.href;
            var norm = function(s) { return (s || '').replace(/\s+/g, ' ').trim(); };
            var resolveUrl = function(raw) {
              if (!raw) return null;
              try {
                var u = new URL(raw.trim(), baseUrl);
                return (u.protocol === 'http:' || u.protocol === 'https:') ? u.toString() : null;
              } catch (e) { return null; }
            };
            var clone = document.documentElement.cloneNode(true);
            var noise = 'script,style,noscript,template,svg,canvas,iframe,form,button,input,select,textarea,nav,footer,aside,[role="navigation"],[role="banner"],[role="contentinfo"],[role="complementary"],[aria-hidden="true"],.advertisement,.ad-container,.ad-slot,.social-share,.share-buttons,.newsletter-signup,.cookie-banner,.comments,#comments';
            var titleMeta =
              (document.querySelector('meta[property="og:title"]') && document.querySelector('meta[property="og:title"]').getAttribute('content')) ||
              (document.querySelector('h1') && document.querySelector('h1').textContent) ||
              document.title || location.hostname;
            var bylineMeta =
              (document.querySelector('meta[name="author"]') && document.querySelector('meta[name="author"]').getAttribute('content')) ||
              (document.querySelector('[rel="author"]') && document.querySelector('[rel="author"]').textContent) ||
              (document.querySelector('.byline, .author') && document.querySelector('.byline, .author').textContent) ||
              null;
            var siteName =
              (document.querySelector('meta[property="og:site_name"]') && document.querySelector('meta[property="og:site_name"]').getAttribute('content')) ||
              location.hostname.replace(/^www\./, '');

            clone.querySelectorAll(noise).forEach(function(el) { el.remove(); });
            var body = clone.querySelector('body') || clone;

            var linkDensity = function(el) {
              var total = norm(el.textContent).length;
              if (total === 0) return 1;
              var linkLen = 0;
              el.querySelectorAll('a').forEach(function(a) { linkLen += norm(a.textContent).length; });
              return linkLen / total;
            };
            var score = function(el) {
              var tag = (el.tagName || '').toLowerCase();
              var sc = 0;
              if (tag === 'article') sc += 35;
              else if (tag === 'main' || el.getAttribute('role') === 'main') sc += 28;
              else if (tag === 'section') sc += 8;
              el.querySelectorAll('p').forEach(function(p) {
                var len = norm(p.textContent).length;
                if (len >= 40) sc += Math.min(20, len / 30);
              });
              sc *= Math.max(0.15, 1 - linkDensity(el) * 0.9);
              return sc;
            };

            var root = clone.querySelector('article, main, [role="main"]') || body;
            var bestScore = score(root);
            clone.querySelectorAll('article, main, [role="main"], section, div').forEach(function(el) {
              if (norm(el.textContent).length < 200) return;
              var sc = score(el);
              if (sc > bestScore) { bestScore = sc; root = el; }
            });

            var blocks = [];
            var seen = {};
            var pushText = function(text, type) {
              var c = norm(text);
              if (c.length < 18 || seen[c]) return;
              seen[c] = true;
              blocks.push({ type: type, text: c });
            };
            var walk = function(node) {
              if (!node || !node.tagName) return;
              var tag = node.tagName.toLowerCase();
              if (tag === 'h1') return;
              if (tag === 'h2' || tag === 'h3' || tag === 'h4') {
                var t = norm(node.textContent);
                if (t.length >= 2 && t.length <= 220 && !seen[t]) {
                  seen[t] = true;
                  blocks.push({ type: 'heading', level: tag === 'h2' ? 2 : 3, text: t });
                }
                return;
              }
              if (tag === 'p') {
                var img = node.querySelector('img[src]');
                if (img) {
                  var src = resolveUrl(img.getAttribute('src'));
                  if (src) blocks.push({ type: 'image', src: src, alt: norm(img.getAttribute('alt')) });
                }
                pushText(node.textContent, 'paragraph');
                return;
              }
              if (tag === 'blockquote') { pushText(node.textContent, 'quote'); return; }
              if (tag === 'pre') {
                var code = (node.textContent || '').replace(/^\n+|\n+$/g, '');
                if (code.trim().length > 0 && code.length < 8000) blocks.push({ type: 'code', text: code });
                return;
              }
              if (tag === 'ul' || tag === 'ol') {
                var items = [];
                Array.from(node.children).forEach(function(li) {
                  if (li.tagName && li.tagName.toLowerCase() === 'li') {
                    var txt = norm(li.textContent);
                    if (txt.length >= 3) items.push(txt);
                  }
                });
                if (items.length > 0) blocks.push({ type: 'list', ordered: tag === 'ol', items: items });
                return;
              }
              if (tag === 'img') {
                var isrc = resolveUrl(node.getAttribute('src'));
                var w = Number(node.getAttribute('width') || 0);
                var h = Number(node.getAttribute('height') || 0);
                if (isrc && (w === 0 || w >= 120) && (h === 0 || h >= 80)) {
                  blocks.push({ type: 'image', src: isrc, alt: norm(node.getAttribute('alt')) });
                }
                return;
              }
              if (tag === 'figure') {
                var fimg = node.querySelector('img[src]');
                if (fimg) {
                  var fsrc = resolveUrl(fimg.getAttribute('src'));
                  var cap = node.querySelector('figcaption');
                  if (fsrc) blocks.push({ type: 'image', src: fsrc, alt: norm(cap ? cap.textContent : fimg.getAttribute('alt')) });
                }
                return;
              }
              Array.from(node.children).forEach(walk);
            };
            walk(root);

            var words = 0;
            blocks.forEach(function(b) {
              if (b.type === 'paragraph' || b.type === 'quote' || b.type === 'heading') {
                words += (b.text || '').split(/\s+/).filter(Boolean).length;
              } else if (b.type === 'list' && b.items) {
                words += b.items.join(' ').split(/\s+/).filter(Boolean).length;
              }
            });
            if (blocks.length === 0 || words < 25) return 'null';
            return JSON.stringify({
              title: norm(titleMeta).slice(0, 240),
              byline: bylineMeta ? norm(bylineMeta).slice(0, 120) : null,
              siteName: norm(siteName),
              url: baseUrl,
              wordCount: words,
              readingMinutes: Math.max(1, Math.round(words / 220)),
              blocks: blocks.slice(0, 250)
            });
          } catch (e) { return 'null'; }
        })();
    """

    /**
     * Parses the JSON string returned by WebView.evaluateJavascript(EXTRACTION_JS).
     */
    fun parseFromWebViewResult(rawJsResult: String?): ReadableArticle? {
        if (rawJsResult.isNullOrBlank() || rawJsResult == "null" || rawJsResult == "\"null\"") {
            return null
        }
        return try {
            // evaluateJavascript double-encodes string return values as JSON strings
            val innerJson = if (rawJsResult.startsWith("\"") && rawJsResult.endsWith("\"")) {
                json.decodeFromString<String>(rawJsResult)
            } else {
                rawJsResult
            }
            if (innerJson == "null" || innerJson.isBlank()) return null
            val raw = json.decodeFromString<RawArticle>(innerJson)
            val blocks = raw.blocks.mapNotNull { b ->
                when (b.type) {
                    "heading" -> b.text?.takeIf { it.isNotBlank() }?.let { ReaderBlock.Heading(b.level ?: 2, it) }
                    "paragraph" -> b.text?.takeIf { it.isNotBlank() }?.let { ReaderBlock.Paragraph(it) }
                    "quote" -> b.text?.takeIf { it.isNotBlank() }?.let { ReaderBlock.Quote(it) }
                    "code" -> b.text?.takeIf { it.isNotBlank() }?.let { ReaderBlock.Code(it) }
                    "list" -> b.items?.takeIf { it.isNotEmpty() }?.let { ReaderBlock.ListBlock(b.ordered == true, it) }
                    "image" -> b.src?.takeIf { Scoring.isSafeHttpUrl(it) }?.let { ReaderBlock.ImageBlock(it, b.alt.orEmpty()) }
                    else -> null
                }
            }
            if (blocks.isEmpty() || raw.wordCount < 25) return null
            ReadableArticle(
                title = raw.title,
                byline = raw.byline?.takeIf { it.isNotBlank() },
                siteName = raw.siteName.ifBlank { Scoring.prettyHost(raw.url) },
                url = raw.url,
                readingMinutes = maxOf(1, raw.readingMinutes),
                wordCount = raw.wordCount,
                blocks = blocks
            )
        } catch (_: Exception) {
            null
        }
    }
}
