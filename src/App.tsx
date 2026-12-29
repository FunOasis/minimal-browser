import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { ExternalLink, KeyRound, Shield, X } from 'lucide-react';
import { AboutModal } from './components/AboutModal';
import { BookmarksView } from './components/BookmarksView';
import { CustomFiltersModal } from './components/CustomFiltersModal';
import { DownloadsView } from './components/DownloadsView';
import { ErrorBoundary } from './components/ErrorBoundary';
import { FreezeSettingsModal } from './components/FreezeSettingsModal';
import { HistoryView } from './components/HistoryView';
import { HomeView } from './components/HomeView';
import { OverflowMenu } from './components/OverflowMenu';
import { ReaderView } from './components/ReaderView';
import { SettingsModal } from './components/SettingsModal';
import { SiteExceptionsModal } from './components/SiteExceptionsModal';
import { TabSwitcherSheet } from './components/TabSwitcherSheet';
import { TopBar } from './components/TopBar';
import { VaultView } from './components/VaultView';
import { AdBlockerEngine } from './lib/adBlocker';
import { buildBackupPayload, parseBackupPayload } from './lib/backup';
import { CosmeticRules } from './lib/cosmeticRules';
import { parseBlocklistOffThread, parseCosmeticCountOffThread } from './lib/filterParserClient';
import { buildErrorPageHtml, processHtmlForTab } from './lib/pageProcessor';
import { extractReadableArticle, type ReadableArticle } from './lib/readerMode';
import {
  hostInList,
  mobileSubdomainParent,
  normalizeUrlInput,
  prettyHost,
  sanitizeFilename,
  shouldFreezeTab,
} from './lib/scoring';
import {
  clearAllHistory,
  clearHistoryOlderThan,
  clearSession,
  loadBlocklistManifest,
  loadBookmarks,
  loadCosmeticManifest,
  loadDownloads,
  loadHistory,
  loadPrefs,
  loadSession,
  recordHistoryEntry,
  removeHistoryEntry,
  saveBlocklistManifest,
  saveBookmarks,
  saveCosmeticManifest,
  saveDownloads,
  savePrefs,
  saveSession,
  toggleBookmarkEntry,
} from './lib/storage';
import {
  HOME_URL,
  MAX_TABS,
  type ActiveView,
  type BlocklistEntry,
  type BookmarkEntry,
  type CosmeticEntry,
  type DownloadEntry,
  type HistoryEntry,
  type PendingCredentialSave,
  type PrefsState,
  type TabState,
  type ToastMessage,
  type VaultCredential,
} from './lib/types';
import { cleanUrl } from './lib/urlCleaner';
import { vaultStore, type VaultStatus } from './lib/vaultStore';
import {
  deleteWarehouseBlocklist,
  deleteWarehouseCosmetic,
  loadAllWarehouseBlocklistsAsync,
  loadAllWarehouseCosmeticsAsync,
  putWarehouseBlocklistParsed,
  putWarehouseCosmeticRaw,
} from './lib/warehouseDb';

let globalTabId = 1;
let globalToastId = 1;

function createTabObject(url: string, javaScriptEnabled: boolean, title = ''): TabState {
  const id = globalTabId++;
  return {
    id,
    url,
    title,
    favicon: null,
    historyStack: [url],
    historyIndex: 0,
    javaScriptEnabled,
    frozen: false,
    lastUsedAt: Date.now(),
    blockedCount: 0,
    blockedItems: [],
    loading: false,
    progress: 0,
    srcDoc: null,
    error: null,
    hasPasswordForm: false,
    passwordFormOrigin: null,
  };
}

export const App: React.FC = () => {
  const [prefs, setPrefs] = useState<PrefsState>(() => loadPrefs());
  const [history, setHistory] = useState<HistoryEntry[]>(() => loadHistory());
  const [bookmarks, setBookmarks] = useState<BookmarkEntry[]>(() => loadBookmarks());
  const [downloads, setDownloads] = useState<DownloadEntry[]>(() => loadDownloads());
  const [blocklistEntries, setBlocklistEntries] = useState<BlocklistEntry[]>(() => loadBlocklistManifest());
  const [cosmeticEntries, setCosmeticEntries] = useState<CosmeticEntry[]>(() => loadCosmeticManifest());

  const [vaultReady, setVaultReady] = useState(false);
  const [vaultStatus, setVaultStatus] = useState<VaultStatus>('unavailable');
  const [vaultHasLegacy, setVaultHasLegacy] = useState(false);
  const [credentials, setCredentials] = useState<VaultCredential[]>([]);

  const initialSession = useMemo(() => loadSession(), []);
  const [tabs, setTabs] = useState<TabState[]>(() => {
    if (initialSession && initialSession.urls.length > 0) {
      return initialSession.urls.slice(0, MAX_TABS).map((u, idx) =>
        createTabObject(
          u || HOME_URL,
          initialSession.jsFlags?.[idx] ?? loadPrefs().javaScriptEnabled,
          initialSession.titles?.[idx] ?? ''
        )
      );
    }
    return [createTabObject(HOME_URL, loadPrefs().javaScriptEnabled)];
  });
  const [activeIndex, setActiveIndex] = useState(() => {
    if (initialSession && initialSession.urls.length > 0) {
      return Math.max(0, Math.min(initialSession.urls.length - 1, initialSession.activeIndex ?? 0));
    }
    return 0;
  });

  const [activeView, setActiveView] = useState<ActiveView>('browser');
  const [menuOpen, setMenuOpen] = useState(false);
  const [tabSheetOpen, setTabSheetOpen] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [filtersOpen, setFiltersOpen] = useState(false);
  const [filtersSaving, setFiltersSaving] = useState(false);
  const [freezeOpen, setFreezeOpen] = useState(false);
  const [siteExceptionsOpen, setSiteExceptionsOpen] = useState(false);
  const [aboutOpen, setAboutOpen] = useState(false);
  const [blockedModalOpen, setBlockedModalOpen] = useState(false);
  const [confirmExitOpen, setConfirmExitOpen] = useState(false);
  const [confirmClearDataOpen, setConfirmClearDataOpen] = useState(false);

  // Reader Mode
  const [readerTabIds, setReaderTabIds] = useState<Set<number>>(() => new Set());
  const [readerVersion, setReaderVersion] = useState(0);

  // Find in page
  const [findOpen, setFindOpen] = useState(false);
  const [findQuery, setFindQuery] = useState('');
  const [findActive, setFindActive] = useState(0);
  const [findTotal, setFindTotal] = useState(0);

  // Vault autofill pill & save prompt
  const [vaultPillDismissedFor, setVaultPillDismissedFor] = useState<string | null>(null);
  const [pendingSave, setPendingSave] = useState<PendingCredentialSave | null>(null);

  // Toasts
  const [toasts, setToasts] = useState<ToastMessage[]>([]);

  const menuButtonRef = useRef<HTMLButtonElement | null>(null);
  const addressInputRef = useRef<HTMLInputElement | null>(null);
  const backupFileInputRef = useRef<HTMLInputElement | null>(null);
  const iframeRef = useRef<HTMLIFrameElement | null>(null);
  const fetchControllersRef = useRef<Map<number, AbortController>>(new Map());
  const downloadControllersRef = useRef<Map<number, AbortController>>(new Map());
  const readerArticlesRef = useRef<Map<number, ReadableArticle>>(new Map());
  const blockerRef = useRef(new AdBlockerEngine());
  const cosmeticRulesRef = useRef<CosmeticRules>(CosmeticRules.EMPTY);
  const [rulesVersion, setRulesVersion] = useState(0);

  const notify = useCallback((text: string, tone: ToastMessage['tone'] = 'default') => {
    const id = globalToastId++;
    setToasts((prev) => [...prev.slice(-2), { id, text, tone }]);
    setTimeout(() => {
      setToasts((prev) => prev.filter((t) => t.id !== id));
    }, 2600);
  }, []);

  const lockVaultNow = useCallback((showNotice = false) => {
    if (vaultStore.status !== 'unlocked') return;
    vaultStore.lock();
    setVaultStatus(vaultStore.status);
    setCredentials([]);
    setPendingSave(null);
    setVaultPillDismissedFor(null);
    if (showNotice) notify('Vault locked');
  }, [notify]);

  // Initialize passphrase-protected Web Crypto password vault
  useEffect(() => {
    let mounted = true;
    vaultStore.init().then((status) => {
      if (!mounted) return;
      setVaultStatus(status);
      setVaultHasLegacy(vaultStore.hasLegacyData);
      setCredentials(vaultStore.listAll());
      setVaultReady(true);
    });
    return () => {
      mounted = false;
    };
  }, []);

  // Auto-lock unlocked vault after 5 min idle or 2 min hidden
  useEffect(() => {
    if (vaultStatus !== 'unlocked') return;
    const IDLE_MS = 5 * 60_000;
    const HIDDEN_MS = 2 * 60_000;
    let idleTimer: number | undefined;
    let hiddenAt: number | null = null;

    const resetIdle = () => {
      if (idleTimer !== undefined) window.clearTimeout(idleTimer);
      idleTimer = window.setTimeout(() => lockVaultNow(true), IDLE_MS);
    };

    const onVisibility = () => {
      if (document.hidden) {
        hiddenAt = Date.now();
      } else if (hiddenAt !== null) {
        if (Date.now() - hiddenAt >= HIDDEN_MS) {
          lockVaultNow(true);
        }
        hiddenAt = null;
        resetIdle();
      }
    };

    const events: (keyof WindowEventMap)[] = ['mousemove', 'keydown', 'click', 'touchstart'];
    events.forEach((ev) => window.addEventListener(ev, resetIdle, { passive: true }));
    document.addEventListener('visibilitychange', onVisibility);
    resetIdle();

    return () => {
      if (idleTimer !== undefined) window.clearTimeout(idleTimer);
      events.forEach((ev) => window.removeEventListener(ev, resetIdle));
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [vaultStatus, lockVaultNow]);

  // Abort any in-flight requests on unmount
  useEffect(() => {
    const fetchMap = fetchControllersRef.current;
    const dlMap = downloadControllersRef.current;
    return () => {
      fetchMap.forEach((c) => c.abort());
      fetchMap.clear();
      dlMap.forEach((c) => c.abort());
      dlMap.clear();
    };
  }, []);

  // Rebuild AdBlocker & CosmeticRules asynchronously from IndexedDB warehouse
  useEffect(() => {
    let cancelled = false;
    void (async () => {
      const [mergedBlocklists, rawCosmetics] = await Promise.all([
        loadAllWarehouseBlocklistsAsync(blocklistEntries),
        loadAllWarehouseCosmeticsAsync(cosmeticEntries),
      ]);
      if (cancelled) return;
      blockerRef.current.update({
        subscriptionHosts: mergedBlocklists.subscriptionHosts,
        thirdPartyHosts: mergedBlocklists.thirdPartyHosts,
        allowHosts: mergedBlocklists.allowHosts,
        scopedBlocks: mergedBlocklists.scopedBlocks,
        scopedAllows: mergedBlocklists.scopedAllows,
        customBlocklist: prefs.customBlocklist,
        customFilters: prefs.customFilters,
        disabledHosts: prefs.disabledHosts,
      });
      cosmeticRulesRef.current = rawCosmetics ? CosmeticRules.parse(rawCosmetics) : CosmeticRules.EMPTY;
      setRulesVersion((v) => v + 1);
    })();
    return () => {
      cancelled = true;
    };
  }, [blocklistEntries, cosmeticEntries, prefs.customBlocklist, prefs.customFilters, prefs.disabledHosts]);

  // Persist prefs
  useEffect(() => {
    savePrefs(prefs);
  }, [prefs]);

  // Persist session
  useEffect(() => {
    if (tabs.length === 0) return;
    saveSession({
      urls: tabs.map((t) => t.url),
      titles: tabs.map((t) => t.title),
      jsFlags: tabs.map((t) => t.javaScriptEnabled),
      activeIndex,
    });
  }, [tabs, activeIndex]);

  const activeTab = tabs[activeIndex] ?? tabs[0];
  const currentHost = activeTab ? prettyHost(activeTab.url) || null : null;
  const isCurrentBookmarked = Boolean(
    activeTab?.url && !activeTab.url.startsWith('minimal://') && bookmarks.some((b) => b.url === activeTab.url)
  );

  const cancelDownload = useCallback(
    (id: number) => {
      const controller = downloadControllersRef.current.get(id);
      if (controller) {
        controller.abort();
        downloadControllersRef.current.delete(id);
      }
      setDownloads((prev) => {
        const next = prev.map((d) =>
          d.id === id && d.status === 'running'
            ? { ...d, status: 'failed' as const, error: 'Cancelled' }
            : d
        );
        saveDownloads(next);
        return next;
      });
      notify('Download cancelled');
    },
    [notify]
  );

  // Trigger file download through /api/download and log in Downloads store
  const triggerDownload = useCallback(
    async (url: string, suggestedName?: string) => {
      const name = sanitizeFilename(
        suggestedName || url.split(/[?#]/)[0].split('/').pop() || `download_${Date.now()}`
      );
      const id = Date.now();
      const entry: DownloadEntry = {
        id,
        name,
        url,
        mime: 'application/octet-stream',
        size: 0,
        timestamp: id,
        status: 'running',
        progress: 10,
      };
      const controller = new AbortController();
      downloadControllersRef.current.set(id, controller);

      setDownloads((prev) => {
        const next = [entry, ...prev];
        saveDownloads(next);
        return next;
      });
      notify(`Downloading ${name}`);

      try {
        const endpoint = `/api/download?url=${encodeURIComponent(url)}`;
        const resp = await fetch(endpoint, { signal: controller.signal });
        if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
        const blob = await resp.blob();
        if (controller.signal.aborted) return;
        const objectUrl = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = objectUrl;
        a.download = name;
        document.body.appendChild(a);
        a.click();
        a.remove();
        setTimeout(() => URL.revokeObjectURL(objectUrl), 10_000);

        setDownloads((prev) => {
          const next = prev.map((d) =>
            d.id === id
              ? {
                  ...d,
                  size: blob.size,
                  mime: blob.type || 'application/octet-stream',
                  status: 'completed' as const,
                  progress: 100,
                }
              : d
          );
          saveDownloads(next);
          return next;
        });
        notify(`Saved ${name}`, 'success');
      } catch (err) {
        if (controller.signal.aborted || (err instanceof DOMException && err.name === 'AbortError')) {
          return;
        }
        const message = err instanceof Error ? err.message : 'Download failed';
        setDownloads((prev) => {
          const next = prev.map((d) =>
            d.id === id ? { ...d, status: 'failed' as const, error: message } : d
          );
          saveDownloads(next);
          return next;
        });
        notify(`Download failed: ${message}`, 'danger');
      } finally {
        if (downloadControllersRef.current.get(id) === controller) {
          downloadControllersRef.current.delete(id);
        }
      }
    },
    [notify]
  );

  // Core navigation loader for a specific tab
  const fetchIntoTab = useCallback(
    async (
      tabId: number,
      rawUrl: string,
      options?: { pushHistory?: boolean; overrideJs?: boolean; overrideDesktop?: boolean }
    ) => {
      const pushHistory = options?.pushHistory ?? true;
      const trimmed = rawUrl.trim();
      const targetUrl =
        !trimmed || trimmed.startsWith('minimal://')
          ? HOME_URL
          : cleanUrl(trimmed, prefs.removeParams);

      // Cancel any in-flight fetch for this tab before starting a new one
      const previousController = fetchControllersRef.current.get(tabId);
      if (previousController) {
        previousController.abort();
        fetchControllersRef.current.delete(tabId);
      }

      if (targetUrl === HOME_URL) {
        readerArticlesRef.current.delete(tabId);
        setReaderTabIds((prev) => {
          if (!prev.has(tabId)) return prev;
          const next = new Set(prev);
          next.delete(tabId);
          return next;
        });
        setReaderVersion((v) => v + 1);
        setTabs((prev) =>
          prev.map((t) => {
            if (t.id !== tabId) return t;
            const nextStack = pushHistory
              ? [...t.historyStack.slice(0, t.historyIndex + 1), HOME_URL]
              : t.historyStack;
            return {
              ...t,
              url: HOME_URL,
              title: '',
              favicon: null,
              historyStack: nextStack,
              historyIndex: pushHistory ? nextStack.length - 1 : t.historyIndex,
              loading: false,
              progress: 0,
              srcDoc: null,
              error: null,
              blockedCount: 0,
              blockedItems: [],
              frozen: false,
              lastUsedAt: Date.now(),
              hasPasswordForm: false,
              passwordFormOrigin: null,
            };
          })
        );
        return;
      }

      const host = prettyHost(targetUrl);
      const desktop = options?.overrideDesktop ?? (host ? hostInList(host, prefs.desktopHosts) : false);

      setTabs((prev) =>
        prev.map((t) => {
          if (t.id !== tabId) return t;
          const nextStack = pushHistory
            ? [...t.historyStack.slice(0, t.historyIndex + 1), targetUrl]
            : t.historyStack;
          return {
            ...t,
            url: targetUrl,
            historyStack: nextStack,
            historyIndex: pushHistory ? nextStack.length - 1 : t.historyIndex,
            loading: true,
            progress: 28,
            error: null,
            frozen: false,
            lastUsedAt: Date.now(),
            blockedCount: 0,
            blockedItems: [],
            hasPasswordForm: false,
            passwordFormOrigin: null,
          };
        })
      );

      setVaultPillDismissedFor(null);

      const controller = new AbortController();
      fetchControllersRef.current.set(tabId, controller);

      try {
        const res = await fetch('/api/fetch-page', {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            'X-Requested-With': 'MinimalBrowser',
          },
          body: JSON.stringify({ url: targetUrl, desktop }),
          signal: controller.signal,
        });
        const data = (await res.json()) as {
          ok: boolean;
          downloadable?: boolean;
          filename?: string;
          finalUrl?: string;
          html?: string;
          error?: string;
          status?: number;
        };

        if (controller.signal.aborted) return;

        if (data.ok && data.downloadable) {
          setTabs((prev) =>
            prev.map((t) => (t.id === tabId ? { ...t, loading: false, progress: 100 } : t))
          );
          void triggerDownload(data.finalUrl || targetUrl, data.filename);
          return;
        }

        if (!data.ok || typeof data.html !== 'string') {
          const desc = data.error || `HTTP ${data.status ?? 0}`;
          const errDoc = buildErrorPageHtml(desc, targetUrl);
          setTabs((prev) =>
            prev.map((t) =>
              t.id === tabId
                ? {
                    ...t,
                    loading: false,
                    progress: 100,
                    title: 'Can’t open page',
                    favicon: null,
                    error: desc,
                    srcDoc: errDoc,
                  }
                : t
            )
          );
          return;
        }

        const finalUrl = data.finalUrl || targetUrl;
        const readable = extractReadableArticle(data.html, finalUrl);
        if (readable) {
          readerArticlesRef.current.set(tabId, readable);
        } else {
          readerArticlesRef.current.delete(tabId);
        }
        setReaderTabIds((prev) => {
          if (!prev.has(tabId)) return prev;
          const next = new Set(prev);
          next.delete(tabId);
          return next;
        });
        setReaderVersion((v) => v + 1);

        let tabJs = options?.overrideJs ?? prefs.javaScriptEnabled;
        setTabs((prev) => {
          const found = prev.find((t) => t.id === tabId);
          if (found && options?.overrideJs === undefined) {
            tabJs = found.javaScriptEnabled;
          }
          const processed = processHtmlForTab({
            html: data.html!,
            finalUrl,
            jsEnabled: tabJs,
            blocker: blockerRef.current,
            cosmeticRules: cosmeticRulesRef.current,
          });
          setHistory((h) => recordHistoryEntry(h, finalUrl, processed.title, processed.favicon));
          return prev.map((t) =>
            t.id === tabId
              ? {
                  ...t,
                  url: finalUrl,
                  title: processed.title,
                  favicon: processed.favicon,
                  srcDoc: processed.srcDoc,
                  blockedCount: processed.blockedCount,
                  blockedItems: processed.blockedItems,
                  loading: false,
                  progress: 100,
                  error: null,
                  hasPasswordForm: processed.hasPasswordForm,
                  passwordFormOrigin: processed.hasPasswordForm ? prettyHost(finalUrl) : null,
                }
              : t
          );
        });
      } catch (err) {
        if (controller.signal.aborted || (err instanceof DOMException && err.name === 'AbortError')) {
          return;
        }
        const desc = err instanceof Error ? err.message : 'Network error';
        const errDoc = buildErrorPageHtml(desc, targetUrl);
        setTabs((prev) =>
          prev.map((t) =>
            t.id === tabId
              ? {
                  ...t,
                  loading: false,
                  progress: 100,
                  error: desc,
                  srcDoc: errDoc,
                }
              : t
          )
        );
      } finally {
        if (fetchControllersRef.current.get(tabId) === controller) {
          fetchControllersRef.current.delete(tabId);
        }
      }
    },
    [prefs.removeParams, prefs.desktopHosts, prefs.javaScriptEnabled, triggerDownload]
  );

  // Restore remote tabs on initial mount if restored from session
  const restoredOnceRef = useRef(false);
  useEffect(() => {
    if (restoredOnceRef.current) return;
    restoredOnceRef.current = true;
    const t = tabs[activeIndex];
    if (t && !t.url.startsWith('minimal://') && !t.srcDoc) {
      void fetchIntoTab(t.id, t.url, { pushHistory: false });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // Periodic auto-freeze idle tab timer (matches MainActivity.freezeTick)
  useEffect(() => {
    const freezeCheck = (isBackgrounded: boolean) => {
      const now = Date.now();
      setTabs((prev) => {
        let changed = false;
        const next = prev.map((t, idx) => {
          if (t.frozen || t.url.startsWith('minimal://') || !t.srcDoc) return t;
          const should = shouldFreezeTab({
            isActive: idx === activeIndex,
            isBackgrounded,
            lastUsedAt: t.lastUsedAt,
            now,
            freezeIdleForegroundMinutes: prefs.freezeIdleForegroundMinutes,
            freezeIdleBackgroundMinutes: prefs.freezeIdleBackgroundMinutes,
          });
          if (!should) return t;
          changed = true;
          return { ...t, frozen: true, srcDoc: null, hasPasswordForm: false };
        });
        return changed ? next : prev;
      });
    };

    const interval = window.setInterval(() => freezeCheck(false), 60_000);
    const onVisibility = () => {
      if (document.hidden) freezeCheck(true);
    };
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      window.clearInterval(interval);
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [activeIndex, prefs.freezeIdleForegroundMinutes, prefs.freezeIdleBackgroundMinutes]);

  // Listen to postMessage events from the sandboxed iframe
  useEffect(() => {
    const onMessage = (e: MessageEvent) => {
      const data = e.data;
      if (!data || typeof data.type !== 'string' || !activeTab) return;
      if (data.type === 'mb:link' && typeof data.url === 'string') {
        if (data.action === 'download') {
          void triggerDownload(data.url);
        } else if (data.action === 'new-tab') {
          createNewTab(data.url, true);
        } else {
          void fetchIntoTab(activeTab.id, data.url, { pushHistory: true });
        }
      } else if (data.type === 'mb:find-result') {
        setFindActive(Number(data.active) || 0);
        setFindTotal(Number(data.total) || 0);
      } else if (data.type === 'mb:password-detected' && typeof data.host === 'string') {
        setTabs((prev) =>
          prev.map((t) =>
            t.id === activeTab.id
              ? { ...t, hasPasswordForm: true, passwordFormOrigin: data.host }
              : t
          )
        );
      } else if (data.type === 'mb:blocked' && typeof data.url === 'string') {
        const blockedUrl = data.url;
        setTabs((prev) =>
          prev.map((t) => {
            if (t.id !== activeTab.id) return t;
            if (t.blockedItems.includes(blockedUrl)) return t;
            const nextItems =
              t.blockedItems.length < 250 ? [...t.blockedItems, blockedUrl] : t.blockedItems;
            return {
              ...t,
              blockedCount: t.blockedCount + 1,
              blockedItems: nextItems,
            };
          })
        );
      } else if (data.type === 'mb:vault-capture') {
        const host = String(data.host || '').trim().toLowerCase();
        const username = String(data.username || '').trim();
        const password = String(data.password || '');
        if (!host || !username || !password) return;
        if (vaultStatus !== 'unlocked') return;
        if (hostInList(host, prefs.vaultNeverSaveHosts)) return;
        const existing = vaultStore.accountsForHost(host).find((c) => c.username === username);
        if (existing && existing.password === password) return;
        setPendingSave({ host, username, password });
      }
    };
    window.addEventListener('message', onMessage);
    return () => window.removeEventListener('message', onMessage);
  });

  // Tab operations
  const createNewTab = useCallback(
    (url = HOME_URL, makeActive = true) => {
      const normalized = url === HOME_URL ? HOME_URL : normalizeUrlInput(url);
      const inheritJs = activeTab?.javaScriptEnabled ?? prefs.javaScriptEnabled;
      const newTab = createTabObject(normalized, inheritJs);

      setTabs((prev) => {
        let next = [...prev];
        let nextActive = activeIndex;
        if (next.length >= MAX_TABS) {
          let evictIdx = -1;
          let oldest = Infinity;
          next.forEach((t, i) => {
            if (i !== activeIndex && t.lastUsedAt < oldest) {
              oldest = t.lastUsedAt;
              evictIdx = i;
            }
          });
          if (evictIdx >= 0) {
            next.splice(evictIdx, 1);
            if (evictIdx < nextActive) nextActive--;
          }
        }
        next.push(newTab);
        if (makeActive) setActiveIndex(next.length - 1);
        else setActiveIndex(nextActive);
        return next;
      });

      if (makeActive) {
        setActiveView('browser');
        setFindOpen(false);
        if (normalized !== HOME_URL) {
          setTimeout(() => void fetchIntoTab(newTab.id, normalized, { pushHistory: false }), 0);
        }
      }
    },
    [activeTab, activeIndex, prefs.javaScriptEnabled, fetchIntoTab]
  );

  const selectTab = useCallback(
    (idx: number) => {
      const target = tabs[idx];
      if (!target) return;
      setActiveIndex(idx);
      setFindOpen(false);
      setTabs((prev) =>
        prev.map((t, i) => (i === idx ? { ...t, lastUsedAt: Date.now() } : t))
      );
      if (target.frozen || (!target.url.startsWith('minimal://') && !target.srcDoc)) {
        void fetchIntoTab(target.id, target.url, { pushHistory: false });
      }
    },
    [tabs, fetchIntoTab]
  );

  const closeTab = useCallback(
    (idx: number) => {
      if (tabs.length <= 1) {
        setConfirmExitOpen(true);
        return;
      }
      const closing = tabs[idx];
      if (closing) {
        const controller = fetchControllersRef.current.get(closing.id);
        if (controller) {
          controller.abort();
          fetchControllersRef.current.delete(closing.id);
        }
        readerArticlesRef.current.delete(closing.id);
        setReaderTabIds((prev) => {
          if (!prev.has(closing.id)) return prev;
          const next = new Set(prev);
          next.delete(closing.id);
          return next;
        });
      }
      setTabs((prev) => prev.filter((_, i) => i !== idx));
      setActiveIndex((prev) => {
        if (idx === prev) return idx > 0 ? idx - 1 : 0;
        if (idx < prev) return prev - 1;
        return prev;
      });
    },
    [tabs]
  );

  const navigateActive = (rawInput: string) => {
    if (!activeTab) return;
    const url = normalizeUrlInput(rawInput);
    setActiveView('browser');
    void fetchIntoTab(activeTab.id, url, { pushHistory: true });
  };

  const goBack = () => {
    if (!activeTab || activeTab.historyIndex <= 0) return;
    const nextIdx = activeTab.historyIndex - 1;
    const url = activeTab.historyStack[nextIdx];
    setTabs((prev) =>
      prev.map((t) => (t.id === activeTab.id ? { ...t, historyIndex: nextIdx } : t))
    );
    void fetchIntoTab(activeTab.id, url, { pushHistory: false });
  };

  const goForward = () => {
    if (!activeTab || activeTab.historyIndex >= activeTab.historyStack.length - 1) return;
    const nextIdx = activeTab.historyIndex + 1;
    const url = activeTab.historyStack[nextIdx];
    setTabs((prev) =>
      prev.map((t) => (t.id === activeTab.id ? { ...t, historyIndex: nextIdx } : t))
    );
    void fetchIntoTab(activeTab.id, url, { pushHistory: false });
  };

  const reloadActive = () => {
    if (!activeTab) return;
    void fetchIntoTab(activeTab.id, activeTab.url, { pushHistory: false });
  };

  const toggleActiveJs = () => {
    if (!activeTab) return;
    const nextJs = !activeTab.javaScriptEnabled;
    setTabs((prev) =>
      prev.map((t) => (t.id === activeTab.id ? { ...t, javaScriptEnabled: nextJs } : t))
    );
    notify(`JavaScript: ${nextJs ? 'ON' : 'OFF'}`);
    if (!activeTab.url.startsWith('minimal://')) {
      void fetchIntoTab(activeTab.id, activeTab.url, { pushHistory: false, overrideJs: nextJs });
    }
  };

  const toggleDesktopMode = () => {
    if (!activeTab || !currentHost) return;
    const currentlyDesktop = hostInList(currentHost, prefs.desktopHosts);
    let nextDesktopHosts: string[];
    let targetUrl = activeTab.url;
    let targetHost = currentHost;
    if (currentlyDesktop) {
      nextDesktopHosts = prefs.desktopHosts.filter(
        (d) => !(currentHost === d || currentHost.endsWith(`.${d}`))
      );
      notify(`Mobile site for ${currentHost}`);
    } else {
      const parent = mobileSubdomainParent(currentHost);
      targetHost = parent || currentHost;
      if (parent) targetUrl = `https://${parent}/`;
      nextDesktopHosts = Array.from(new Set([...prefs.desktopHosts, targetHost])).sort();
      notify(`Desktop site for ${targetHost}`);
    }
    setPrefs((p) => ({ ...p, desktopHosts: nextDesktopHosts }));
    void fetchIntoTab(activeTab.id, targetUrl, {
      pushHistory: false,
      overrideDesktop: !currentlyDesktop,
    });
  };

  const toggleSiteBlocking = () => {
    if (!activeTab || !currentHost) return;
    const disabled = hostInList(currentHost, prefs.disabledHosts);
    const nextDisabled = disabled
      ? prefs.disabledHosts.filter((d) => !(currentHost === d || currentHost.endsWith(`.${d}`)))
      : Array.from(new Set([...prefs.disabledHosts, currentHost])).sort();
    // Apply synchronously so the immediate reload never races against the async effect
    blockerRef.current.setDisabledHosts(nextDisabled);
    setPrefs((p) => ({ ...p, disabledHosts: nextDisabled }));
    notify(disabled ? `Blocking on for ${currentHost}` : `Blocking off for ${currentHost}`);
    void fetchIntoTab(activeTab.id, activeTab.url, { pushHistory: false });
  };

  const allowBlockedUrl = (url: string) => {
    if (!activeTab) return;
    const rule = `@@${url.trim()}`;
    const existingLines = prefs.customFilters.split(/\r?\n/).map((l) => l.trim());
    const nextFilters = existingLines.includes(rule)
      ? prefs.customFilters
      : [prefs.customFilters.trim(), rule].filter(Boolean).join('\n');
    blockerRef.current.setCustomFilters(nextFilters);
    setPrefs((p) => ({ ...p, customFilters: nextFilters }));
    setBlockedModalOpen(false);
    notify('Added allowlist exception', 'success');
    void fetchIntoTab(activeTab.id, activeTab.url, { pushHistory: false });
  };

  const handleToggleBookmark = () => {
    if (!activeTab || activeTab.url.startsWith('minimal://')) {
      notify('Open a page first');
      return;
    }
    const { entries, added } = toggleBookmarkEntry(bookmarks, activeTab.url, activeTab.title);
    setBookmarks(entries);
    notify(added ? 'Bookmark added' : 'Bookmark removed');
  };

  const copyToClipboard = async (text: string, message = 'Link copied') => {
    try {
      await navigator.clipboard.writeText(text);
      notify(message);
    } catch {
      notify('Copy failed', 'danger');
    }
  };

  // Find in page handlers
  const handleFindQueryChange = (q: string) => {
    setFindQuery(q);
    iframeRef.current?.contentWindow?.postMessage({ type: 'mb:find', query: q }, '*');
  };

  const handleFindNext = (forward: boolean) => {
    iframeRef.current?.contentWindow?.postMessage({ type: 'mb:find-next', forward }, '*');
  };

  const handleFindClose = () => {
    setFindOpen(false);
    setFindQuery('');
    setFindActive(0);
    setFindTotal(0);
    iframeRef.current?.contentWindow?.postMessage({ type: 'mb:find-clear' }, '*');
  };

  // Save filter subscriptions & custom rules (parsed off-thread, persisted in IndexedDB)
  const handleSaveFilters = useCallback(async (data: {
    subscriptionUrls: string[];
    cosmeticUrls: string[];
    customBlocklist: string;
    customFilters: string;
    autoRefreshHours?: number;
  }) => {
    setFiltersSaving(true);
    try {
      setPrefs((p) => ({
        ...p,
        customBlocklist: data.customBlocklist,
        customFilters: data.customFilters,
        ...(typeof data.autoRefreshHours === 'number'
          ? { blocklistAutoRefreshHours: data.autoRefreshHours }
          : {}),
      }));

      // Diff blocklists
      const existingBlockUrls = new Set(blocklistEntries.map((e) => e.url));
      const nextBlocklist: BlocklistEntry[] = blocklistEntries.filter((e) =>
        data.subscriptionUrls.includes(e.url)
      );
      for (const old of blocklistEntries) {
        if (!data.subscriptionUrls.includes(old.url)) void deleteWarehouseBlocklist(old.url);
      }

      let failCount = 0;
      let addedCount = 0;
      for (const url of data.subscriptionUrls) {
        if (existingBlockUrls.has(url)) continue;
        addedCount++;
        const now = Date.now();
        try {
          const resp = await fetch('/api/fetch-list', {
            method: 'POST',
            headers: {
              'Content-Type': 'application/json',
              'X-Requested-With': 'MinimalBrowser',
            },
            body: JSON.stringify({ url, kind: 'blocklist' }),
          });
          const json = await resp.json();
          if (!resp.ok || json.error) throw new Error(json.error || `HTTP ${resp.status}`);
          const parsed = await parseBlocklistOffThread(json.text || '');
          const saved = await putWarehouseBlocklistParsed(url, parsed);
          const ruleCount =
            parsed.hosts.length + parsed.thirdPartyHosts.length + parsed.scopedBlocks.length;
          nextBlocklist.push({
            url,
            hostCount: ruleCount,
            byteSize: json.byteSize || 0,
            lastFetched: now,
            lastAttemptAt: now,
            ok: saved,
            error: saved ? null : 'Storage quota exceeded',
            etag: json.etag || null,
            lastModified: json.lastModified || null,
          });
          if (!saved) failCount++;
        } catch (err) {
          failCount++;
          nextBlocklist.push({
            url,
            hostCount: 0,
            byteSize: 0,
            lastFetched: 0,
            lastAttemptAt: now,
            ok: false,
            error: err instanceof Error ? err.message : 'Fetch failed',
            etag: null,
            lastModified: null,
          });
        }
      }
      saveBlocklistManifest(nextBlocklist);
      setBlocklistEntries(nextBlocklist);

      // Diff cosmetic lists
      const existingCosmeticUrls = new Set(cosmeticEntries.map((e) => e.url));
      const nextCosmetics: CosmeticEntry[] = cosmeticEntries.filter((e) =>
        data.cosmeticUrls.includes(e.url)
      );
      for (const old of cosmeticEntries) {
        if (!data.cosmeticUrls.includes(old.url)) void deleteWarehouseCosmetic(old.url);
      }

      for (const url of data.cosmeticUrls) {
        if (existingCosmeticUrls.has(url)) continue;
        addedCount++;
        const now = Date.now();
        try {
          const resp = await fetch('/api/fetch-list', {
            method: 'POST',
            headers: {
              'Content-Type': 'application/json',
              'X-Requested-With': 'MinimalBrowser',
            },
            body: JSON.stringify({ url, kind: 'cosmetic' }),
          });
          const json = await resp.json();
          if (!resp.ok || json.error) throw new Error(json.error || `HTTP ${resp.status}`);
          const rawText = String(json.text || '');
          const ruleCount = await parseCosmeticCountOffThread(rawText);
          const saved = await putWarehouseCosmeticRaw(url, rawText);
          nextCosmetics.push({
            url,
            ruleCount,
            byteSize: json.byteSize || 0,
            lastFetched: now,
            lastAttemptAt: now,
            ok: saved,
            error: saved ? null : 'Storage quota exceeded',
            etag: json.etag || null,
            lastModified: json.lastModified || null,
          });
          if (!saved) failCount++;
        } catch (err) {
          failCount++;
          nextCosmetics.push({
            url,
            ruleCount: 0,
            byteSize: 0,
            lastFetched: 0,
            lastAttemptAt: now,
            ok: false,
            error: err instanceof Error ? err.message : 'Fetch failed',
            etag: null,
            lastModified: null,
          });
        }
      }
      saveCosmeticManifest(nextCosmetics);
      setCosmeticEntries(nextCosmetics);

      if (failCount > 0) notify(`Saved (${failCount} failed)`, 'danger');
      else if (addedCount > 0) notify(`Saved. Added ${addedCount} list${addedCount === 1 ? '' : 's'}`, 'success');
      else notify('Filters saved.', 'success');
    } finally {
      setFiltersSaving(false);
    }
  }, [blocklistEntries, cosmeticEntries, notify]);

  const handleRefreshAllFilters = useCallback(async (silent = false) => {
    setFiltersSaving(true);
    try {
      let updatedCount = 0;
      let failCount = 0;

      const nextBlocklist: BlocklistEntry[] = [];
      for (const entry of blocklistEntries) {
        const now = Date.now();
        try {
          const resp = await fetch('/api/fetch-list', {
            method: 'POST',
            headers: {
              'Content-Type': 'application/json',
              'X-Requested-With': 'MinimalBrowser',
            },
            body: JSON.stringify({
              url: entry.url,
              kind: 'blocklist',
              etag: entry.etag,
              lastModified: entry.lastModified,
            }),
          });
          const json = await resp.json();
          if (json.notModified) {
            nextBlocklist.push({
              ...entry,
              lastAttemptAt: now,
              etag: json.etag || entry.etag,
              lastModified: json.lastModified || entry.lastModified,
            });
            continue;
          }
          if (!resp.ok || json.error) throw new Error(json.error || `HTTP ${resp.status}`);
          const parsed = await parseBlocklistOffThread(json.text || '');
          const saved = await putWarehouseBlocklistParsed(entry.url, parsed);
          const ruleCount =
            parsed.hosts.length + parsed.thirdPartyHosts.length + parsed.scopedBlocks.length;
          if (saved) updatedCount++;
          else failCount++;
          nextBlocklist.push({
            url: entry.url,
            hostCount: saved ? ruleCount : entry.hostCount,
            byteSize: saved ? json.byteSize || 0 : entry.byteSize,
            lastFetched: saved ? now : entry.lastFetched,
            lastAttemptAt: now,
            ok: saved ? true : entry.ok,
            error: saved ? null : 'Storage quota exceeded',
            etag: json.etag || entry.etag,
            lastModified: json.lastModified || entry.lastModified,
          });
        } catch (err) {
          failCount++;
          nextBlocklist.push({
            ...entry,
            lastAttemptAt: now,
            error: err instanceof Error ? err.message : 'Refresh failed',
          });
        }
      }
      saveBlocklistManifest(nextBlocklist);
      setBlocklistEntries(nextBlocklist);

      const nextCosmetics: CosmeticEntry[] = [];
      for (const entry of cosmeticEntries) {
        const now = Date.now();
        try {
          const resp = await fetch('/api/fetch-list', {
            method: 'POST',
            headers: {
              'Content-Type': 'application/json',
              'X-Requested-With': 'MinimalBrowser',
            },
            body: JSON.stringify({
              url: entry.url,
              kind: 'cosmetic',
              etag: entry.etag,
              lastModified: entry.lastModified,
            }),
          });
          const json = await resp.json();
          if (json.notModified) {
            nextCosmetics.push({
              ...entry,
              lastAttemptAt: now,
              etag: json.etag || entry.etag,
              lastModified: json.lastModified || entry.lastModified,
            });
            continue;
          }
          if (!resp.ok || json.error) throw new Error(json.error || `HTTP ${resp.status}`);
          const rawText = String(json.text || '');
          const ruleCount = await parseCosmeticCountOffThread(rawText);
          const saved = await putWarehouseCosmeticRaw(entry.url, rawText);
          if (saved) updatedCount++;
          else failCount++;
          nextCosmetics.push({
            url: entry.url,
            ruleCount: saved ? ruleCount : entry.ruleCount,
            byteSize: saved ? json.byteSize || 0 : entry.byteSize,
            lastFetched: saved ? now : entry.lastFetched,
            lastAttemptAt: now,
            ok: saved ? true : entry.ok,
            error: saved ? null : 'Storage quota exceeded',
            etag: json.etag || entry.etag,
            lastModified: json.lastModified || entry.lastModified,
          });
        } catch (err) {
          failCount++;
          nextCosmetics.push({
            ...entry,
            lastAttemptAt: now,
            error: err instanceof Error ? err.message : 'Refresh failed',
          });
        }
      }
      saveCosmeticManifest(nextCosmetics);
      setCosmeticEntries(nextCosmetics);

      if (!silent) {
        if (failCount > 0) notify(`Refreshed (${failCount} failed)`, 'danger');
        else if (updatedCount > 0) notify(`Refreshed ${updatedCount} list${updatedCount === 1 ? '' : 's'}`, 'success');
        else notify('All lists up to date', 'success');
      }
    } finally {
      setFiltersSaving(false);
    }
  }, [blocklistEntries, cosmeticEntries, notify]);

  // Scheduled background auto-refresh for stale filter lists
  const autoRefreshRunningRef = useRef(false);
  useEffect(() => {
    const hours = prefs.blocklistAutoRefreshHours ?? 24;
    if (hours <= 0) return;
    if (blocklistEntries.length === 0 && cosmeticEntries.length === 0) return;

    const checkAndRefresh = () => {
      if (autoRefreshRunningRef.current || filtersSaving) return;
      const maxAgeMs = hours * 60 * 60 * 1000;
      const now = Date.now();
      const anyStale =
        blocklistEntries.some((e) => now - (e.lastAttemptAt || 0) >= maxAgeMs) ||
        cosmeticEntries.some((e) => now - (e.lastAttemptAt || 0) >= maxAgeMs);
      if (!anyStale) return;
      autoRefreshRunningRef.current = true;
      void handleRefreshAllFilters(true).finally(() => {
        autoRefreshRunningRef.current = false;
      });
    };

    const initialTimer = window.setTimeout(checkAndRefresh, 4_000);
    const interval = window.setInterval(checkAndRefresh, 30 * 60_000);
    return () => {
      window.clearTimeout(initialTimer);
      window.clearInterval(interval);
    };
  }, [prefs.blocklistAutoRefreshHours, blocklistEntries, cosmeticEntries, filtersSaving, handleRefreshAllFilters]);

  const handleExportBackup = () => {
    const payload = buildBackupPayload({
      prefs,
      bookmarks,
      blocklistEntries,
      cosmeticEntries,
    });
    const blob = new Blob([JSON.stringify(payload, null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `minimal-browser-backup-${new Date().toISOString().slice(0, 10)}.json`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 5000);
    notify('Backup exported', 'success');
  };

  const handleImportBackupFile = async (file: File | undefined) => {
    if (!file) return;
    if (file.size > 2 * 1024 * 1024) {
      notify('Backup file too large (max 2 MB)', 'danger');
      return;
    }
    try {
      const text = await file.text();
      const result = parseBackupPayload(text);
      if (!result.ok) {
        notify(result.error, 'danger');
        return;
      }
      const { prefs: importedPrefs, bookmarks: importedBookmarks, subscriptionUrls, cosmeticUrls } = result.data;
      setPrefs(importedPrefs);
      saveBookmarks(importedBookmarks);
      setBookmarks(importedBookmarks);
      notify('Backup restored. Updating filter lists...', 'success');
      if (subscriptionUrls.length > 0 || cosmeticUrls.length > 0) {
        await handleSaveFilters({
          subscriptionUrls,
          cosmeticUrls,
          customBlocklist: importedPrefs.customBlocklist,
          customFilters: importedPrefs.customFilters,
        });
      }
    } catch {
      notify('Could not read backup file', 'danger');
    }
  };

  // Global keyboard shortcuts (browser-style navigation & quick actions)
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const mod = e.ctrlKey || e.metaKey;
      const target = e.target as HTMLElement | null;
      const inEditable = Boolean(
        target && (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' || target.isContentEditable)
      );

      if (e.key === 'Escape') {
        if (findOpen) {
          handleFindClose();
        } else if (menuOpen) {
          setMenuOpen(false);
        } else if (tabSheetOpen) {
          setTabSheetOpen(false);
        } else if (settingsOpen) {
          setSettingsOpen(false);
        } else if (siteExceptionsOpen) {
          setSiteExceptionsOpen(false);
        } else if (activeTab && readerTabIds.has(activeTab.id)) {
          setReaderTabIds((prev) => {
            const next = new Set(prev);
            next.delete(activeTab.id);
            return next;
          });
        }
        return;
      }

      if (mod && e.key.toLowerCase() === 'l') {
        e.preventDefault();
        setActiveView('browser');
        setTimeout(() => {
          addressInputRef.current?.focus();
          addressInputRef.current?.select();
        }, 0);
        return;
      }
      if (mod && e.key.toLowerCase() === 't') {
        e.preventDefault();
        createNewTab(HOME_URL, true);
        return;
      }
      if (mod && e.key.toLowerCase() === 'w' && activeView === 'browser') {
        e.preventDefault();
        closeTab(activeIndex);
        return;
      }
      if (mod && e.key.toLowerCase() === 'r' && activeView === 'browser') {
        e.preventDefault();
        reloadActive();
        return;
      }
      if (mod && e.key.toLowerCase() === 'f' && activeView === 'browser') {
        if (activeTab && !activeTab.url.startsWith('minimal://')) {
          e.preventDefault();
          setFindOpen(true);
        }
        return;
      }
      if (!inEditable && e.altKey && e.key === 'ArrowLeft' && activeView === 'browser') {
        e.preventDefault();
        goBack();
      } else if (!inEditable && e.altKey && e.key === 'ArrowRight' && activeView === 'browser') {
        e.preventDefault();
        goForward();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  });

  // Vault Autofill matching accounts for active tab
  const matchingVaultAccounts = useMemo(() => {
    if (!vaultReady || vaultStatus !== 'unlocked' || !activeTab?.hasPasswordForm || !activeTab.passwordFormOrigin) {
      return [];
    }
    if (vaultPillDismissedFor === activeTab.passwordFormOrigin) return [];
    return vaultStore.accountsForHost(activeTab.passwordFormOrigin);
  }, [vaultReady, vaultStatus, activeTab?.hasPasswordForm, activeTab?.passwordFormOrigin, vaultPillDismissedFor, credentials]);

  const filterStats = useMemo(() => {
    void rulesVersion;
    const s = blockerRef.current.stats();
    return {
      hosts: s.hosts,
      thirdPartyHosts: s.thirdPartyHosts,
      allowHosts: s.allowHosts,
      patterns: s.patterns,
      exceptions: s.exceptions,
      cosmetics: cosmeticRulesRef.current.totalCount,
    };
  }, [rulesVersion]);

  const handleExit = () => {
    fetchControllersRef.current.forEach((c) => c.abort());
    fetchControllersRef.current.clear();
    readerArticlesRef.current.clear();
    setReaderTabIds(new Set());
    clearSession();
    const fresh = createTabObject(HOME_URL, prefs.javaScriptEnabled);
    setTabs([fresh]);
    setActiveIndex(0);
    setActiveView('browser');
    setConfirmExitOpen(false);
    notify('All tabs closed');
  };

  const handleClearBrowserData = () => {
    fetchControllersRef.current.forEach((c) => c.abort());
    fetchControllersRef.current.clear();
    downloadControllersRef.current.forEach((c) => c.abort());
    downloadControllersRef.current.clear();
    readerArticlesRef.current.clear();
    setReaderTabIds(new Set());
    clearSession();
    setHistory(clearAllHistory());
    setDownloads([]);
    saveDownloads([]);
    const fresh = createTabObject(HOME_URL, prefs.javaScriptEnabled);
    setTabs([fresh]);
    setActiveIndex(0);
    setActiveView('browser');
    setConfirmClearDataOpen(false);
    notify('Browser data cleared');
  };

  // Secondary screens
  if (activeView === 'history') {
    return (
      <div className="h-full bg-black">
        <HistoryView
          entries={history}
          onBack={() => setActiveView('browser')}
          onOpen={(url) => {
            setActiveView('browser');
            if (activeTab) void fetchIntoTab(activeTab.id, url, { pushHistory: true });
          }}
          onOpenNewTab={(url) => createNewTab(url, true)}
          onCopyUrl={(url) => void copyToClipboard(url, 'URL copied')}
          onDelete={(url) => setHistory((h) => removeHistoryEntry(h, url))}
          onClearOlder={(days) => {
            const { entries, removed } = clearHistoryOlderThan(history, days);
            setHistory(entries);
            notify(removed > 0 ? `Removed ${removed} entries` : 'Nothing older than 30 days');
          }}
          onClearAll={() => {
            setHistory(clearAllHistory());
            notify('History cleared');
          }}
        />
        <ToastHost toasts={toasts} />
      </div>
    );
  }

  if (activeView === 'bookmarks') {
    return (
      <div className="h-full bg-black">
        <BookmarksView
          entries={bookmarks}
          onBack={() => setActiveView('browser')}
          onOpen={(url) => {
            setActiveView('browser');
            if (activeTab) void fetchIntoTab(activeTab.id, url, { pushHistory: true });
          }}
          onOpenNewTab={(url) => createNewTab(url, true)}
          onCopyUrl={(url) => void copyToClipboard(url, 'URL copied')}
          onDelete={(url) => {
            const next = bookmarks.filter((b) => b.url !== url);
            saveBookmarks(next);
            setBookmarks(next);
          }}
          onClearAll={() => {
            saveBookmarks([]);
            setBookmarks([]);
            notify('Bookmarks cleared');
          }}
        />
        <ToastHost toasts={toasts} />
      </div>
    );
  }

  if (activeView === 'vault') {
    return (
      <div className="h-full bg-black">
        <VaultView
          status={vaultStatus}
          hasLegacyData={vaultHasLegacy}
          credentials={credentials}
          neverSaveHosts={prefs.vaultNeverSaveHosts}
          onBack={() => setActiveView('browser')}
          onSetup={async (passphrase) => {
            const ok = await vaultStore.setup(passphrase);
            setVaultStatus(vaultStore.status);
            setVaultHasLegacy(vaultStore.hasLegacyData);
            setCredentials(vaultStore.listAll());
            return ok;
          }}
          onUnlock={async (passphrase) => {
            const ok = await vaultStore.unlock(passphrase);
            setVaultStatus(vaultStore.status);
            if (ok) setCredentials(vaultStore.listAll());
            return ok;
          }}
          onLock={() => lockVaultNow(false)}
          onResetVault={() => {
            vaultStore.reset();
            setVaultStatus(vaultStore.status);
            setVaultHasLegacy(false);
            setCredentials([]);
            setPendingSave(null);
            setVaultPillDismissedFor(null);
          }}
          onRemoveNeverSaveHost={(host) => {
            setPrefs((p) => ({
              ...p,
              vaultNeverSaveHosts: p.vaultNeverSaveHosts.filter((h) => h !== host),
            }));
          }}
          onSave={async (host, username, password, prev) => {
            if (prev && (prev.host !== host || prev.username !== username)) {
              await vaultStore.remove(prev.host, prev.username);
            }
            await vaultStore.save(host, username, password);
            setCredentials(vaultStore.listAll());
          }}
          onRemove={async (host, username) => {
            await vaultStore.remove(host, username);
            setCredentials(vaultStore.listAll());
          }}
          onClearAll={async () => {
            await vaultStore.clear();
            setCredentials([]);
          }}
          onNotify={(msg, tone) => notify(msg, tone)}
        />
        <ToastHost toasts={toasts} />
      </div>
    );
  }

  if (activeView === 'downloads') {
    return (
      <div className="h-full bg-black">
        <DownloadsView
          entries={downloads}
          onBack={() => setActiveView('browser')}
          onDownloadAgain={(url, name) => void triggerDownload(url, name)}
          onCancel={cancelDownload}
          onCopyUrl={(url) => void copyToClipboard(url, 'URL copied')}
          onDelete={(id) => {
            const controller = downloadControllersRef.current.get(id);
            if (controller) {
              controller.abort();
              downloadControllersRef.current.delete(id);
            }
            const next = downloads.filter((d) => d.id !== id);
            saveDownloads(next);
            setDownloads(next);
          }}
          onClearCompleted={() => {
            const next = downloads.filter((d) => d.status !== 'completed');
            saveDownloads(next);
            setDownloads(next);
          }}
        />
        <ToastHost toasts={toasts} />
      </div>
    );
  }

  const isHome = !activeTab || activeTab.url.startsWith('minimal://');
  void readerVersion;
  const activeReaderArticle = activeTab ? readerArticlesRef.current.get(activeTab.id) ?? null : null;
  const isReaderAvailable = Boolean(!isHome && activeReaderArticle);
  const isReaderActive = Boolean(activeTab && activeReaderArticle && readerTabIds.has(activeTab.id));
  const toggleReaderMode = () => {
    if (!activeTab || !activeReaderArticle) {
      notify('Reader Mode unavailable for this page');
      return;
    }
    setReaderTabIds((prev) => {
      const next = new Set(prev);
      if (next.has(activeTab.id)) next.delete(activeTab.id);
      else next.add(activeTab.id);
      return next;
    });
  };
  const siteExceptionsCount =
    prefs.disabledHosts.length + prefs.desktopHosts.length + prefs.vaultNeverSaveHosts.length;

  return (
    <div className="flex h-full flex-col bg-black text-white">
      <input
        ref={backupFileInputRef}
        type="file"
        accept="application/json,.json"
        className="hidden"
        onChange={(e) => {
          const f = e.target.files?.[0];
          e.target.value = '';
          void handleImportBackupFile(f);
        }}
      />

      <TopBar
        tab={activeTab}
        activeIndex={activeIndex}
        totalTabs={tabs.length}
        history={history}
        findOpen={findOpen}
        findQuery={findQuery}
        findActive={findActive}
        findTotal={findTotal}
        onBack={goBack}
        onForward={goForward}
        onNavigate={navigateActive}
        onOpenTabs={() => setTabSheetOpen(true)}
        onToggleJs={toggleActiveJs}
        onShowBlocked={() => setBlockedModalOpen(true)}
        onToggleMenu={() => setMenuOpen((v) => !v)}
        onFindQueryChange={handleFindQueryChange}
        onFindNext={handleFindNext}
        onFindClose={handleFindClose}
        readerAvailable={isReaderAvailable}
        readerActive={isReaderActive}
        onToggleReader={toggleReaderMode}
        addressInputRef={addressInputRef}
        menuButtonRef={menuButtonRef}
      />

      <main className="relative flex min-h-0 flex-1 flex-col bg-black">
        <ErrorBoundary scope="viewport" onReset={reloadActive}>
          {isHome ? (
            <HomeView onNavigate={navigateActive} />
          ) : isReaderActive && activeReaderArticle ? (
            <ReaderView article={activeReaderArticle} onClose={toggleReaderMode} />
          ) : (
            <div className="relative flex min-h-0 flex-1 flex-col bg-[#0A0A0A]">
              <iframe
                ref={iframeRef}
                key={`${activeTab.id}-${activeTab.javaScriptEnabled ? 'js' : 'nojs'}`}
                title={activeTab.title || activeTab.url}
                srcDoc={activeTab.srcDoc ?? ''}
                sandbox={activeTab.javaScriptEnabled ? 'allow-forms allow-scripts' : 'allow-forms'}
                className="h-full w-full flex-1 border-0 bg-white"
              />
              {activeTab.error && (
                <div className="absolute bottom-5 left-1/2 -translate-x-1/2">
                  <a
                    href={activeTab.url}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="mb-icon-glass flex items-center gap-2 rounded-full px-4 py-2 text-[13px] font-medium text-[#F5F5F5]"
                  >
                    <ExternalLink className="h-3.5 w-3.5" />
                    Open in external tab
                  </a>
                </div>
              )}
            </div>
          )}
        </ErrorBoundary>

        {/* Vault Autofill Pill */}
        {matchingVaultAccounts.length > 0 && !isHome && (
          <div className="mb-popup fixed bottom-5 left-1/2 z-40 flex -translate-x-1/2 items-center gap-2 rounded-full border border-[#4D6BFE]/40 px-3.5 py-2 shadow-2xl">
            <KeyRound className="h-4 w-4 text-[#4D6BFE]" />
            <button
              type="button"
              onClick={() => {
                const cred = matchingVaultAccounts[0];
                iframeRef.current?.contentWindow?.postMessage(
                  { type: 'mb:vault-fill', username: cred.username, password: cred.password },
                  '*'
                );
                setVaultPillDismissedFor(activeTab.passwordFormOrigin);
                notify(`Filled ${cred.username}`);
              }}
              className="text-[13px] font-medium text-white hover:text-[#9CB0FF]"
            >
              Fill {matchingVaultAccounts[0].username}
            </button>
            <button
              type="button"
              onClick={() => setVaultPillDismissedFor(activeTab.passwordFormOrigin)}
              aria-label="Dismiss"
              className="ml-1 flex h-6 w-6 items-center justify-center rounded-full text-[#8A8A8A] hover:bg-white/[0.1] hover:text-white"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          </div>
        )}
      </main>

      {isHome && (
        <footer className="flex h-10 shrink-0 items-center justify-center select-none text-[10px] tracking-[0.32em] text-[#5C5C5C]">
          MINIMAL BROWSER
        </footer>
      )}

      {/* Overflow Menu */}
      <OverflowMenu
        open={menuOpen}
        onClose={() => setMenuOpen(false)}
        anchorRef={menuButtonRef}
        tabCount={tabs.length}
        currentUrl={activeTab.url}
        isBookmarked={isCurrentBookmarked}
        onHome={() => navigateActive(HOME_URL)}
        onReload={reloadActive}
        onNewTab={() => createNewTab(HOME_URL, true)}
        onTabs={() => setTabSheetOpen(true)}
        onFindInPage={() => {
          if (isHome) {
            notify('Open a page first');
            return;
          }
          setFindOpen(true);
        }}
        readerAvailable={isReaderAvailable}
        readerActive={isReaderActive}
        onToggleReader={toggleReaderMode}
        onToggleBookmark={handleToggleBookmark}
        onHistory={() => setActiveView('history')}
        onBookmarks={() => setActiveView('bookmarks')}
        onVault={() => setActiveView('vault')}
        onDownloads={() => setActiveView('downloads')}
        onSettings={() => setSettingsOpen(true)}
        onExit={() => setConfirmExitOpen(true)}
      />

      {/* Tab Switcher Sheet */}
      <TabSwitcherSheet
        open={tabSheetOpen}
        tabs={tabs}
        activeIndex={activeIndex}
        onClose={() => setTabSheetOpen(false)}
        onSelect={selectTab}
        onCloseTab={closeTab}
        onNewTab={() => createNewTab(HOME_URL, true)}
      />

      {/* Settings Dialog */}
      <SettingsModal
        open={settingsOpen}
        onClose={() => setSettingsOpen(false)}
        host={currentHost}
        jsEnabled={activeTab.javaScriptEnabled}
        isDesktop={currentHost ? hostInList(currentHost, prefs.desktopHosts) : false}
        isBlockingDisabled={currentHost ? hostInList(currentHost, prefs.disabledHosts) : false}
        onToggleJs={toggleActiveJs}
        onToggleDesktop={toggleDesktopMode}
        onToggleSiteBlocking={toggleSiteBlocking}
        onOpenCustomFilters={() => setFiltersOpen(true)}
        onOpenFreezeSettings={() => setFreezeOpen(true)}
        siteExceptionsCount={siteExceptionsCount}
        onOpenSiteExceptions={() => setSiteExceptionsOpen(true)}
        onExportBackup={handleExportBackup}
        onImportBackup={() => backupFileInputRef.current?.click()}
        onResetSiteOverrides={() => {
          setPrefs((p) => ({ ...p, disabledHosts: [], desktopHosts: [], vaultNeverSaveHosts: [] }));
          notify('All site settings cleared');
        }}
        onClearCache={() => {
          setTabs((prev) =>
            prev.map((t, i) => (i === activeIndex ? t : { ...t, srcDoc: null, frozen: !t.url.startsWith('minimal://') }))
          );
          notify('Cache cleared');
        }}
        onClearBrowserData={() => setConfirmClearDataOpen(true)}
        onOpenAbout={() => setAboutOpen(true)}
      />

      {/* Site Exceptions Manager Dialog */}
      <SiteExceptionsModal
        open={siteExceptionsOpen}
        onClose={() => setSiteExceptionsOpen(false)}
        desktopHosts={prefs.desktopHosts}
        disabledHosts={prefs.disabledHosts}
        vaultNeverSaveHosts={prefs.vaultNeverSaveHosts}
        onRemoveDesktopHost={(host) => {
          setPrefs((p) => ({ ...p, desktopHosts: p.desktopHosts.filter((h) => h !== host) }));
          notify(`Removed desktop override for ${host}`);
        }}
        onRemoveDisabledHost={(host) => {
          setPrefs((p) => ({ ...p, disabledHosts: p.disabledHosts.filter((h) => h !== host) }));
          notify(`Blocking re-enabled for ${host}`);
        }}
        onRemoveNeverSaveHost={(host) => {
          setPrefs((p) => ({
            ...p,
            vaultNeverSaveHosts: p.vaultNeverSaveHosts.filter((h) => h !== host),
          }));
          notify(`Removed ${host}`);
        }}
        onResetAll={() => {
          setPrefs((p) => ({ ...p, disabledHosts: [], desktopHosts: [], vaultNeverSaveHosts: [] }));
          notify('All site exceptions cleared');
        }}
      />

      {/* Ad Blocking / Custom Filters Warehouse Dialog */}
      <CustomFiltersModal
        open={filtersOpen}
        onClose={() => setFiltersOpen(false)}
        blocklistEntries={blocklistEntries}
        cosmeticEntries={cosmeticEntries}
        customBlocklist={prefs.customBlocklist}
        customFilters={prefs.customFilters}
        autoRefreshHours={prefs.blocklistAutoRefreshHours ?? 24}
        stats={filterStats}
        saving={filtersSaving}
        onSave={handleSaveFilters}
        onRefreshAll={() => handleRefreshAllFilters(false)}
        onClearCustom={() => {
          setPrefs((p) => ({ ...p, customBlocklist: '', customFilters: '' }));
          notify('Filters cleared');
        }}
        onRemoveBlocklist={(url) => {
          void deleteWarehouseBlocklist(url);
          const next = blocklistEntries.filter((e) => e.url !== url);
          saveBlocklistManifest(next);
          setBlocklistEntries(next);
        }}
        onRemoveCosmetic={(url) => {
          void deleteWarehouseCosmetic(url);
          const next = cosmeticEntries.filter((e) => e.url !== url);
          saveCosmeticManifest(next);
          setCosmeticEntries(next);
        }}
      />

      {/* Freeze Settings Dialog */}
      <FreezeSettingsModal
        open={freezeOpen}
        fgMinutes={prefs.freezeIdleForegroundMinutes}
        bgMinutes={prefs.freezeIdleBackgroundMinutes}
        onClose={() => setFreezeOpen(false)}
        onSave={(fg, bg) => {
          setPrefs((p) => ({
            ...p,
            freezeIdleForegroundMinutes: fg,
            freezeIdleBackgroundMinutes: bg,
          }));
          notify('Auto-freeze settings saved');
        }}
      />

      {/* About Dialog */}
      <AboutModal
        open={aboutOpen}
        onClose={() => setAboutOpen(false)}
        onOpenRepo={() => createNewTab('https://github.com/FunOasis/minimal-browser/', true)}
      />

      {/* Blocked Items Detail Modal */}
      {blockedModalOpen && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs"
          onClick={() => setBlockedModalOpen(false)}
        >
          <div
            className="mb-popup flex max-h-[75vh] w-full max-w-md flex-col overflow-hidden rounded-2xl shadow-2xl"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between border-b border-white/[0.08] px-5 py-3.5">
              <div className="flex items-center gap-2">
                <Shield className="h-4 w-4 text-[#8FE3AE]" />
                <h2 className="text-[15px] font-semibold text-white">
                  {activeTab.blockedCount} blocked on this page
                </h2>
              </div>
              <button
                type="button"
                onClick={() => setBlockedModalOpen(false)}
                className="flex h-8 w-8 items-center justify-center rounded-full text-[#8A8A8A] hover:bg-white/[0.08] hover:text-white"
              >
                <X className="h-4 w-4" />
              </button>
            </div>
            <div className="flex-1 space-y-1.5 overflow-y-auto px-5 py-3">
              {activeTab.blockedItems.map((item, i) => (
                <div
                  key={`${item}-${i}`}
                  className="flex items-start gap-2 rounded-lg bg-white/[0.04] px-3 py-2"
                >
                  <span className="min-w-0 flex-1 break-all font-mono text-[11px] text-[#8A8A8A]">
                    {item}
                  </span>
                  <button
                    type="button"
                    onClick={() => allowBlockedUrl(item)}
                    className="shrink-0 rounded-md border border-[#4ADE80]/30 bg-[#4ADE80]/10 px-2 py-0.5 text-[11px] font-medium text-[#8FE3AE] hover:bg-[#4ADE80]/20"
                  >
                    Allow
                  </button>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}

      {/* Save Password Prompt */}
      {pendingSave && vaultStatus === 'unlocked' && (
        <div className="mb-popup fixed bottom-5 left-1/2 z-50 w-[min(92vw,360px)] -translate-x-1/2 rounded-2xl p-4 shadow-2xl">
          <h3 className="text-[15px] font-semibold text-white">Save password?</h3>
          <p className="mt-1 text-[13px] text-[#8A8A8A]">
            {pendingSave.host} · {pendingSave.username}
          </p>
          <div className="mt-3 flex flex-wrap justify-end gap-2">
            <button
              type="button"
              onClick={() => setPendingSave(null)}
              className="rounded-lg px-3 py-1.5 text-[12px] font-medium text-[#8A8A8A] hover:bg-white/[0.06] hover:text-white"
            >
              Not now
            </button>
            <button
              type="button"
              onClick={() => {
                const h = pendingSave.host;
                setPrefs((p) => ({
                  ...p,
                  vaultNeverSaveHosts: Array.from(new Set([...p.vaultNeverSaveHosts, h])).sort(),
                }));
                setPendingSave(null);
                notify("Won't ask to save passwords for this site");
              }}
              className="rounded-lg px-3 py-1.5 text-[12px] font-medium text-[#8A8A8A] hover:bg-white/[0.06] hover:text-white"
            >
              Never for this site
            </button>
            <button
              type="button"
              onClick={async () => {
                const s = pendingSave;
                setPendingSave(null);
                await vaultStore.save(s.host, s.username, s.password);
                setCredentials(vaultStore.listAll());
                notify('Password saved', 'success');
              }}
              className="rounded-lg bg-[#4D6BFE] px-3.5 py-1.5 text-[12px] font-semibold text-white hover:bg-[#3D5BE0]"
            >
              Save
            </button>
          </div>
        </div>
      )}

      {/* Confirm Exit */}
      {confirmExitOpen && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs"
          onClick={() => setConfirmExitOpen(false)}
        >
          <div
            className="mb-popup w-full max-w-sm rounded-2xl p-5"
            onClick={(e) => e.stopPropagation()}
          >
            <h2 className="text-[16px] font-semibold text-white">Exit Minimal Browser?</h2>
            <p className="mt-2 text-[14px] text-[#8A8A8A]">This will close all tabs.</p>
            <div className="mt-5 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setConfirmExitOpen(false)}
                className="rounded-lg px-4 py-2 text-[13px] font-medium text-[#8A8A8A] hover:bg-white/[0.06] hover:text-white"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleExit}
                className="rounded-lg bg-[#FF6B6B]/20 px-4 py-2 text-[13px] font-semibold text-[#FF6B6B] hover:bg-[#FF6B6B]/30"
              >
                Exit
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Confirm Clear Browser Data */}
      {confirmClearDataOpen && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs"
          onClick={() => setConfirmClearDataOpen(false)}
        >
          <div
            className="mb-popup w-full max-w-sm rounded-2xl p-5"
            onClick={(e) => e.stopPropagation()}
          >
            <h2 className="text-[16px] font-semibold text-white">Clear browser data?</h2>
            <p className="mt-2 text-[14px] text-[#8A8A8A]">
              Removes cache, history, downloads, and ends all tabs. Custom filters and site settings are kept.
            </p>
            <div className="mt-5 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setConfirmClearDataOpen(false)}
                className="rounded-lg px-4 py-2 text-[13px] font-medium text-[#8A8A8A] hover:bg-white/[0.06] hover:text-white"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleClearBrowserData}
                className="rounded-lg bg-[#FF6B6B]/20 px-4 py-2 text-[13px] font-semibold text-[#FF6B6B] hover:bg-[#FF6B6B]/30"
              >
                Clear
              </button>
            </div>
          </div>
        </div>
      )}

      <ToastHost toasts={toasts} />
    </div>
  );
};

const ToastHost: React.FC<{ toasts: ToastMessage[] }> = ({ toasts }) => {
  if (toasts.length === 0) return null;
  return (
    <div className="pointer-events-none fixed bottom-12 left-1/2 z-[60] flex -translate-x-1/2 flex-col items-center gap-2">
      {toasts.map((t) => (
        <div
          key={t.id}
          className={`mb-popup rounded-full px-4 py-2 text-[13px] font-medium shadow-xl ${
            t.tone === 'danger'
              ? 'border-[#FF6B6B]/40 text-[#FFB3B3]'
              : t.tone === 'success'
                ? 'border-[#4ADE80]/35 text-[#8FE3AE]'
                : 'text-white'
          }`}
        >
          {t.text}
        </div>
      ))}
    </div>
  );
};

export default App;
