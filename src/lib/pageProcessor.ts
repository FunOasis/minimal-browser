import type { AdBlockerEngine, SerializedRuntimeRules } from './adBlocker';
import type { CosmeticRules } from './cosmeticRules';
import { prettyHost } from './scoring';

export interface ProcessedPage {
  srcDoc: string;
  title: string;
  favicon: string | null;
  blockedCount: number;
  blockedItems: string[];
  hasPasswordForm: boolean;
}

function resolveAbsolute(raw: string | null, base: string): string | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  if (
    !trimmed ||
    trimmed.startsWith('data:') ||
    trimmed.startsWith('blob:') ||
    trimmed.startsWith('javascript:') ||
    trimmed.startsWith('#')
  ) {
    return trimmed;
  }
  try {
    return new URL(trimmed, base).toString();
  } catch {
    return trimmed;
  }
}

function safeJsonForScript(value: unknown): string {
  return JSON.stringify(value)
    .replace(/</g, '\\u003c')
    .replace(/>/g, '\\u003e')
    .replace(/\u2028/g, '\\u2028')
    .replace(/\u2029/g, '\\u2029');
}

function buildBridgeScript(
  finalUrl: string,
  jsEnabled: boolean,
  runtimeRules: SerializedRuntimeRules | null
): string {
  if (!jsEnabled) return '';
  const safeOriginHost = safeJsonForScript(prettyHost(finalUrl));
  const safePageUrl = safeJsonForScript(finalUrl);
  const safeRules = safeJsonForScript(runtimeRules);

  return `
<script>
(function() {
  var PAGE_URL = ${safePageUrl};
  var PAGE_HOST = ${safeOriginHost};
  var BLOCK_RULES = ${safeRules};

  // Runtime request blocker for fetch / XHR / sendBeacon / dynamically added nodes
  if (BLOCK_RULES) {
    var hostSet = new Set(BLOCK_RULES.hosts || []);
    var tpHostSet = new Set(BLOCK_RULES.thirdPartyHosts || []);
    var allowSet = new Set(BLOCK_RULES.allowHosts || []);
    var patterns = BLOCK_RULES.patterns || [];
    var exceptions = BLOCK_RULES.exceptions || [];
    var scopedBlocks = BLOCK_RULES.scopedBlocks || [];
    var scopedAllows = BLOCK_RULES.scopedAllows || [];
    var twoPartTlds = { 'co.uk': 1, 'org.uk': 1, 'ac.uk': 1, 'com.au': 1, 'co.jp': 1, 'com.br': 1, 'co.in': 1, 'net.au': 1 };

    function normHost(h) {
      return (h || '').toLowerCase().replace(/^www\\./, '');
    }
    function matchesSet(host, set) {
      var cur = normHost(host);
      while (cur) {
        if (set.has(cur) || set.has('www.' + cur)) return true;
        var d = cur.indexOf('.');
        if (d < 0) break;
        cur = cur.slice(d + 1);
      }
      return false;
    }
    function sameSite(a, b) {
      a = normHost(a);
      b = normHost(b);
      if (!a || !b) return false;
      if (a === b) return true;
      var pa = a.split('.');
      var pb = b.split('.');
      if (pa.length >= 2 && pb.length >= 2) {
        var ta = pa.slice(-2).join('.');
        var tb = pb.slice(-2).join('.');
        var ka = twoPartTlds[ta] && pa.length >= 3 ? pa.slice(-3).join('.') : ta;
        var kb = twoPartTlds[tb] && pb.length >= 3 ? pb.slice(-3).join('.') : tb;
        return ka === kb;
      }
      return false;
    }
    function matchScoped(list, reqHost) {
      for (var i = 0; i < list.length; i++) {
        var r = list[i];
        var h = normHost(reqHost);
        if (h !== r.host && !h.endsWith('.' + r.host)) continue;
        if (r.thirdPartyOnly && sameSite(h, PAGE_HOST)) continue;
        if (r.firstPartyOnly && !sameSite(h, PAGE_HOST)) continue;
        if (r.excludeDomains && r.excludeDomains.length) {
          var excluded = false;
          for (var j = 0; j < r.excludeDomains.length; j++) {
            var ed = r.excludeDomains[j];
            if (PAGE_HOST === ed || PAGE_HOST.endsWith('.' + ed)) { excluded = true; break; }
          }
          if (excluded) continue;
        }
        return true;
      }
      return false;
    }
    function shouldBlockUrl(raw) {
      if (!raw || typeof raw !== 'string') return false;
      var abs;
      try { abs = new URL(raw, PAGE_URL).toString(); } catch (_) { return false; }
      if (abs.indexOf('http://') !== 0 && abs.indexOf('https://') !== 0) return false;
      var lower = abs.toLowerCase();
      var reqHost = '';
      try { reqHost = new URL(abs).hostname.toLowerCase(); } catch (_) {}
      for (var i = 0; i < exceptions.length; i++) {
        if (lower.indexOf(exceptions[i]) !== -1) return false;
      }
      if (reqHost && matchesSet(reqHost, allowSet)) return false;
      if (reqHost && scopedAllows.length && matchScoped(scopedAllows, reqHost)) return false;
      if (reqHost && matchesSet(reqHost, hostSet)) return abs;
      if (reqHost && matchesSet(reqHost, tpHostSet) && !sameSite(reqHost, PAGE_HOST)) return abs;
      if (reqHost && scopedBlocks.length && matchScoped(scopedBlocks, reqHost)) return abs;
      for (var k = 0; k < patterns.length; k++) {
        if (lower.indexOf(patterns[k]) !== -1) return abs;
      }
      return false;
    }
    function reportBlocked(url) {
      try { parent.postMessage({ type: 'mb:blocked', url: url }, '*'); } catch (_) {}
    }

    if (typeof window.fetch === 'function') {
      var origFetch = window.fetch;
      window.fetch = function(input, init) {
        var u = typeof input === 'string' ? input : (input && input.url ? input.url : '');
        var hit = shouldBlockUrl(u);
        if (hit) {
          reportBlocked(hit);
          return Promise.reject(new TypeError('Blocked by Minimal Browser'));
        }
        return origFetch.apply(this, arguments);
      };
    }

    if (typeof window.XMLHttpRequest === 'function') {
      var origOpen = XMLHttpRequest.prototype.open;
      XMLHttpRequest.prototype.open = function(method, url) {
        var hit = shouldBlockUrl(typeof url === 'string' ? url : String(url || ''));
        if (hit) {
          reportBlocked(hit);
          this.__mbBlocked = true;
          return;
        }
        this.__mbBlocked = false;
        return origOpen.apply(this, arguments);
      };
      var origSend = XMLHttpRequest.prototype.send;
      XMLHttpRequest.prototype.send = function() {
        if (this.__mbBlocked) {
          try { this.abort(); } catch (_) {}
          return;
        }
        return origSend.apply(this, arguments);
      };
    }

    if (navigator && typeof navigator.sendBeacon === 'function') {
      var origBeacon = navigator.sendBeacon.bind(navigator);
      navigator.sendBeacon = function(url, data) {
        var hit = shouldBlockUrl(typeof url === 'string' ? url : String(url || ''));
        if (hit) {
          reportBlocked(hit);
          return true;
        }
        return origBeacon(url, data);
      };
    }

    function scrubNode(node) {
      if (!node || node.nodeType !== 1) return;
      var tag = node.tagName;
      var attr = null;
      if (tag === 'SCRIPT' || tag === 'IFRAME' || tag === 'IMG' || tag === 'EMBED' || tag === 'SOURCE') attr = 'src';
      else if (tag === 'LINK') attr = 'href';
      else if (tag === 'OBJECT') attr = 'data';
      if (attr) {
        var val = node.getAttribute(attr);
        var hit = shouldBlockUrl(val);
        if (hit) {
          reportBlocked(hit);
          node.removeAttribute(attr);
          if (tag !== 'IMG') {
            try { node.remove(); } catch (_) {}
          }
        }
      }
    }

    if (typeof MutationObserver === 'function') {
      var mo = new MutationObserver(function(muts) {
        for (var i = 0; i < muts.length; i++) {
          var added = muts[i].addedNodes;
          for (var j = 0; j < added.length; j++) {
            var n = added[j];
            scrubNode(n);
            if (n && n.querySelectorAll) {
              var sub = n.querySelectorAll('script[src],iframe[src],img[src],link[href],source[src],embed[src],object[data]');
              for (var s = 0; s < sub.length; s++) scrubNode(sub[s]);
            }
          }
        }
      });
      mo.observe(document.documentElement, { childList: true, subtree: true });
    }
  }

  // Intercept anchor clicks so navigation stays inside Minimal Browser
  document.addEventListener('click', function(e) {
    var el = e.target;
    while (el && el.tagName !== 'A') el = el.parentElement;
    if (!el) return;
    var href = el.getAttribute('href');
    if (!href || href.charAt(0) === '#' || /^javascript:/i.test(href)) return;
    if (/^mailto:/i.test(href) || /^tel:/i.test(href)) return;
    e.preventDefault();
    try {
      var abs = new URL(href, PAGE_URL).toString();
      var target = el.getAttribute('target') === '_blank' ? 'new-tab' : 'navigate';
      if (el.hasAttribute('download')) target = 'download';
      parent.postMessage({ type: 'mb:link', action: target, url: abs }, '*');
    } catch (_) {}
  }, true);

  // Intercept GET form submissions (e.g., search boxes)
  document.addEventListener('submit', function(e) {
    var form = e.target;
    if (!form || form.tagName !== 'FORM') return;

    // Vault capture if form contains password input
    var pw = form.querySelector('input[type="password"]');
    if (pw && pw.value) {
      var userInput = form.querySelector('input[type="email"], input[name*="user" i], input[name*="email" i], input[type="text"]');
      var uname = userInput ? (userInput.value || '').trim() : '';
      if (uname) {
        parent.postMessage({
          type: 'mb:vault-capture',
          host: PAGE_HOST,
          username: uname,
          password: pw.value
        }, '*');
      }
    }

    var method = (form.getAttribute('method') || 'get').toLowerCase();
    if (method === 'get') {
      e.preventDefault();
      var action = form.getAttribute('action') || PAGE_URL;
      try {
        var u = new URL(action, PAGE_URL);
        var fd = new FormData(form);
        fd.forEach(function(v, k) {
          if (typeof v === 'string') u.searchParams.set(k, v);
        });
        parent.postMessage({ type: 'mb:link', action: 'navigate', url: u.toString() }, '*');
      } catch (_) {}
    }
  }, true);

  // Detect password fields for Vault Autofill Pill
  function detectPassword() {
    var pw = document.querySelector('input[type="password"]');
    if (pw) {
      parent.postMessage({ type: 'mb:password-detected', host: PAGE_HOST }, '*');
    }
  }
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', detectPassword);
  } else {
    detectPassword();
  }

  // Find-in-page highlighter
  var marks = [];
  var activeIdx = -1;

  function clearMarks() {
    marks.forEach(function(m) {
      var p = m.parentNode;
      if (p) {
        p.replaceChild(document.createTextNode(m.textContent || ''), m);
        p.normalize();
      }
    });
    marks = [];
    activeIdx = -1;
  }

  function highlightAll(query) {
    clearMarks();
    if (!query) {
      parent.postMessage({ type: 'mb:find-result', active: 0, total: 0 }, '*');
      return;
    }
    var lower = query.toLowerCase();
    var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, {
      acceptNode: function(node) {
        if (!node.parentElement) return NodeFilter.FILTER_REJECT;
        var tag = node.parentElement.tagName;
        if (tag === 'SCRIPT' || tag === 'STYLE' || tag === 'NOSCRIPT') return NodeFilter.FILTER_REJECT;
        return node.nodeValue && node.nodeValue.toLowerCase().indexOf(lower) !== -1
          ? NodeFilter.FILTER_ACCEPT : NodeFilter.FILTER_REJECT;
      }
    });
    var nodes = [];
    var n;
    while ((n = walker.nextNode())) nodes.push(n);
    nodes.forEach(function(textNode) {
      var txt = textNode.nodeValue || '';
      var idx = txt.toLowerCase().indexOf(lower);
      if (idx === -1) return;
      var frag = document.createDocumentFragment();
      var pos = 0;
      while (idx !== -1 && marks.length < 300) {
        if (idx > pos) frag.appendChild(document.createTextNode(txt.slice(pos, idx)));
        var mark = document.createElement('mark');
        mark.setAttribute('data-mb-find', '1');
        mark.style.background = 'rgba(255, 224, 102, 0.45)';
        mark.style.color = '#000';
        mark.style.borderRadius = '2px';
        mark.textContent = txt.slice(idx, idx + query.length);
        frag.appendChild(mark);
        marks.push(mark);
        pos = idx + query.length;
        idx = txt.toLowerCase().indexOf(lower, pos);
      }
      if (pos < txt.length) frag.appendChild(document.createTextNode(txt.slice(pos)));
      if (textNode.parentNode) textNode.parentNode.replaceChild(frag, textNode);
    });
    if (marks.length > 0) {
      activeIdx = 0;
      focusMark();
    }
    parent.postMessage({ type: 'mb:find-result', active: marks.length ? activeIdx + 1 : 0, total: marks.length }, '*');
  }

  function focusMark() {
    marks.forEach(function(m, i) {
      m.style.background = i === activeIdx ? '#4D6BFE' : 'rgba(255, 224, 102, 0.45)';
      m.style.color = i === activeIdx ? '#fff' : '#000';
    });
    var cur = marks[activeIdx];
    if (cur && cur.scrollIntoView) {
      cur.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }
  }

  window.addEventListener('message', function(e) {
    var d = e.data;
    if (!d || typeof d.type !== 'string') return;
    if (d.type === 'mb:find') {
      highlightAll(d.query || '');
    } else if (d.type === 'mb:find-next' && marks.length > 0) {
      activeIdx = d.forward
        ? (activeIdx + 1) % marks.length
        : (activeIdx - 1 + marks.length) % marks.length;
      focusMark();
      parent.postMessage({ type: 'mb:find-result', active: activeIdx + 1, total: marks.length }, '*');
    } else if (d.type === 'mb:find-clear') {
      clearMarks();
    } else if (d.type === 'mb:vault-fill') {
      var pw = document.querySelector('input[type="password"]');
      var userInput = document.querySelector('input[type="email"], input[name*="user" i], input[name*="email" i], input[type="text"]');
      if (userInput && d.username) {
        userInput.value = d.username;
        userInput.dispatchEvent(new Event('input', { bubbles: true }));
      }
      if (pw && d.password) {
        pw.value = d.password;
        pw.dispatchEvent(new Event('input', { bubbles: true }));
      }
    }
  });
})();
</script>`;
}

export function processHtmlForTab(params: {
  html: string;
  finalUrl: string;
  jsEnabled: boolean;
  blocker: AdBlockerEngine;
  cosmeticRules: CosmeticRules;
}): ProcessedPage {
  const { html, finalUrl, jsEnabled, blocker, cosmeticRules } = params;
  const pageHost = prettyHost(finalUrl);
  const parser = new DOMParser();
  const doc = parser.parseFromString(html, 'text/html');

  const blockedSet = new Set<string>();
  const blockingDisabled = blocker.isHostDisabled(pageHost);

  const recordBlock = (url: string) => {
    blockedSet.add(url);
  };

  const checkAndBlock = (el: Element, attr: string) => {
    const raw = el.getAttribute(attr);
    const abs = resolveAbsolute(raw, finalUrl);
    if (!abs || (!abs.startsWith('http://') && !abs.startsWith('https://'))) return;
    if (!blockingDisabled && blocker.isBlocked(abs, pageHost)) {
      recordBlock(abs);
      el.remove();
    } else if (raw && abs !== raw) {
      el.setAttribute(attr, abs);
    }
  };

  const filterSrcset = (el: Element) => {
    const raw = el.getAttribute('srcset');
    if (!raw || blockingDisabled) return;
    const candidates = raw.split(',').map((c) => c.trim()).filter(Boolean);
    const kept: string[] = [];
    let removedAny = false;
    for (const cand of candidates) {
      const spaceIdx = cand.search(/\s/);
      const urlPart = spaceIdx >= 0 ? cand.slice(0, spaceIdx) : cand;
      const descriptor = spaceIdx >= 0 ? cand.slice(spaceIdx) : '';
      const abs = resolveAbsolute(urlPart, finalUrl);
      if (abs && (abs.startsWith('http://') || abs.startsWith('https://')) && blocker.isBlocked(abs, pageHost)) {
        recordBlock(abs);
        removedAny = true;
      } else {
        kept.push(abs ? `${abs}${descriptor}` : cand);
      }
    }
    if (removedAny) {
      if (kept.length === 0) el.removeAttribute('srcset');
      else el.setAttribute('srcset', kept.join(', '));
    }
  };

  // Block matching scripts
  doc.querySelectorAll('script[src]').forEach((el) => {
    if (!jsEnabled) {
      el.remove();
      return;
    }
    checkAndBlock(el, 'src');
  });

  if (!jsEnabled) {
    doc.querySelectorAll('script').forEach((el) => el.remove());
  }

  // Block static subresources across HTML elements
  doc.querySelectorAll('iframe[src]').forEach((el) => checkAndBlock(el, 'src'));
  doc.querySelectorAll('img[src]').forEach((el) => checkAndBlock(el, 'src'));
  doc.querySelectorAll('img[srcset]').forEach((el) => filterSrcset(el));
  doc.querySelectorAll('source[src]').forEach((el) => checkAndBlock(el, 'src'));
  doc.querySelectorAll('source[srcset]').forEach((el) => filterSrcset(el));
  doc.querySelectorAll('object[data]').forEach((el) => checkAndBlock(el, 'data'));
  doc.querySelectorAll('embed[src]').forEach((el) => checkAndBlock(el, 'src'));

  const blockedLinkRels = new Set([
    'stylesheet',
    'preload',
    'prefetch',
    'modulepreload',
    'dns-prefetch',
    'preconnect',
  ]);
  doc.querySelectorAll('link[rel][href]').forEach((el) => {
    const rels = (el.getAttribute('rel') || '').toLowerCase().split(/\s+/);
    if (rels.some((r) => blockedLinkRels.has(r))) {
      checkAndBlock(el, 'href');
    }
  });

  // Strip blocked inline background-image: url(...) declarations
  if (!blockingDisabled) {
    doc.querySelectorAll('[style*="url(" i]').forEach((el) => {
      const style = el.getAttribute('style') || '';
      const next = style.replace(/url\(\s*(['"]?)([^'")]+)\1\s*\)/gi, (full, _q, rawUrl) => {
        const abs = resolveAbsolute(rawUrl, finalUrl);
        if (abs && (abs.startsWith('http://') || abs.startsWith('https://')) && blocker.isBlocked(abs, pageHost)) {
          recordBlock(abs);
          return 'none';
        }
        return full;
      });
      if (next !== style) el.setAttribute('style', next);
    });
  }

  // Remove meta refresh & frame-busting CSP meta tags that conflict with srcDoc
  doc.querySelectorAll('meta[http-equiv]').forEach((el) => {
    const eq = (el.getAttribute('http-equiv') || '').toLowerCase();
    if (eq === 'content-security-policy' || eq === 'x-frame-options') el.remove();
  });

  // Extract metadata
  const title = doc.querySelector('title')?.textContent?.trim() || pageHost || finalUrl;
  let favicon: string | null = null;
  const iconEl = doc.querySelector('link[rel*="icon" i][href]');
  if (iconEl) {
    favicon = resolveAbsolute(iconEl.getAttribute('href'), finalUrl);
  } else if (pageHost) {
    try {
      favicon = `${new URL(finalUrl).origin}/favicon.ico`;
    } catch {
      favicon = null;
    }
  }

  const hasPasswordForm = Boolean(doc.querySelector('input[type="password"]'));

  // Rewrite relative base URL
  if (!doc.head) {
    const head = doc.createElement('head');
    doc.documentElement.prepend(head);
  }
  doc.querySelectorAll('base').forEach((b) => b.remove());
  const base = doc.createElement('base');
  base.setAttribute('href', finalUrl);
  doc.head.prepend(base);

  // Inject cosmetic CSS block (one <style> tag per page)
  if (!blockingDisabled) {
    const cosmeticCss = cosmeticRules.cssFor(finalUrl);
    if (cosmeticCss) {
      const style = doc.createElement('style');
      style.setAttribute('data-mb-cosmetic', '1');
      style.textContent = cosmeticCss;
      doc.head.appendChild(style);
    }
  }

  const runtimeRules =
    jsEnabled && !blockingDisabled ? blocker.exportRuntimeRulesForHost(pageHost) : null;
  const serialized = `<!DOCTYPE html>\n${doc.documentElement.outerHTML}`;
  const bridge = buildBridgeScript(finalUrl, jsEnabled, runtimeRules);
  const srcDoc = bridge ? `${serialized}\n${bridge}` : serialized;
  const blockedItems = Array.from(blockedSet);

  return {
    srcDoc,
    title,
    favicon,
    blockedCount: blockedItems.length,
    blockedItems,
    hasPasswordForm,
  };
}

export function buildErrorPageHtml(description: string, url: string): string {
  const esc = (s: string) =>
    s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
  return `<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<style>
  html, body { margin: 0; padding: 0; background: #0A0A0A; }
  body { font-family: "DM Sans", -apple-system, system-ui, sans-serif; color: #FFFFFF; padding: 72px 24px; text-align: center; }
  h1 { font-size: 20px; font-weight: 600; margin: 0 0 8px; }
  p { font-size: 14px; color: #8A8A8A; margin: 0 0 4px; }
  .url { font-size: 12px; color: #5C5C5C; word-break: break-all; margin-top: 20px; font-family: monospace; }
</style>
</head>
<body>
  <h1>Can't open this page</h1>
  <p>${esc(description)}</p>
  <p class="url">${esc(url)}</p>
</body>
</html>`;
}
