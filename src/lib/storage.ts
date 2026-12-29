import { DEFAULT_REMOVE_PARAMS } from './urlCleaner';
import { prettyHost } from './scoring';
import {
  HOME_URL,
  type BlocklistEntry,
  type BookmarkEntry,
  type CosmeticEntry,
  type DownloadEntry,
  type HistoryEntry,
  type PrefsState,
} from './types';

const KEYS = {
  prefs: 'mb_prefs_v1',
  session: 'mb_session_v1',
  history: 'mb_history_v1',
  bookmarks: 'mb_bookmarks_v1',
  downloads: 'mb_downloads_v1',
  blocklistManifest: 'mb_blocklist_manifest_v1',
  blocklistPrefix: 'mb_blocklist_data_',
  cosmeticManifest: 'mb_cosmetic_manifest_v1',
  cosmeticPrefix: 'mb_cosmetic_data_',
};

const MAX_HISTORY = 1000;
const MAX_BOOKMARKS = 500;
const MAX_DOWNLOADS = 200;

export const DEFAULT_PREFS: PrefsState = {
  homepage: HOME_URL,
  javaScriptEnabled: true,
  customBlocklist: '',
  customFilters: '',
  disabledHosts: [],
  desktopHosts: [],
  removeParams: [...DEFAULT_REMOVE_PARAMS],
  freezeIdleForegroundMinutes: 10,
  freezeIdleBackgroundMinutes: 2,
  vaultNeverSaveHosts: [],
  blocklistAutoRefreshHours: 24,
};

function readJson<T>(key: string, fallback: T): T {
  try {
    const raw = localStorage.getItem(key);
    if (!raw) return fallback;
    return JSON.parse(raw) as T;
  } catch {
    return fallback;
  }
}

function writeJson(key: string, value: unknown): boolean {
  try {
    localStorage.setItem(key, JSON.stringify(value));
    return true;
  } catch {
    return false;
  }
}

// Prefs
export function loadPrefs(): PrefsState {
  const saved = readJson<Partial<PrefsState>>(KEYS.prefs, {});
  return {
    ...DEFAULT_PREFS,
    ...saved,
    disabledHosts: Array.isArray(saved.disabledHosts) ? saved.disabledHosts : [],
    desktopHosts: Array.isArray(saved.desktopHosts) ? saved.desktopHosts : [],
    removeParams: Array.isArray(saved.removeParams) ? saved.removeParams : [...DEFAULT_REMOVE_PARAMS],
    vaultNeverSaveHosts: Array.isArray(saved.vaultNeverSaveHosts) ? saved.vaultNeverSaveHosts : [],
    blocklistAutoRefreshHours:
      typeof saved.blocklistAutoRefreshHours === 'number' && saved.blocklistAutoRefreshHours >= 0
        ? saved.blocklistAutoRefreshHours
        : 24,
  };
}

export function savePrefs(prefs: PrefsState): void {
  writeJson(KEYS.prefs, prefs);
}

// Session
export interface SavedSession {
  urls: string[];
  titles: string[];
  jsFlags: boolean[];
  activeIndex: number;
}

export function loadSession(): SavedSession | null {
  const data = readJson<SavedSession | null>(KEYS.session, null);
  if (!data || !Array.isArray(data.urls) || data.urls.length === 0) return null;
  return data;
}

export function saveSession(session: SavedSession): void {
  writeJson(KEYS.session, session);
}

export function clearSession(): void {
  try {
    localStorage.removeItem(KEYS.session);
  } catch {
    // ignore
  }
}

// History
export function loadHistory(): HistoryEntry[] {
  const list = readJson<HistoryEntry[]>(KEYS.history, []);
  return Array.isArray(list) ? list : [];
}

export function saveHistory(list: HistoryEntry[]): void {
  writeJson(KEYS.history, list);
}

export function recordHistoryEntry(
  current: HistoryEntry[],
  url: string,
  title: string,
  favicon: string | null,
  now = Date.now()
): HistoryEntry[] {
  if (!url || (!url.startsWith('http://') && !url.startsWith('https://'))) {
    return current;
  }
  const existing = current.find((e) => e.url === url);
  const rest = current.filter((e) => e.url !== url);
  const nextEntry: HistoryEntry = {
    url,
    title: title.trim() || existing?.title || prettyHost(url) || url,
    lastVisited: now,
    visitCount: (existing?.visitCount ?? 0) + 1,
    favicon: favicon ?? existing?.favicon ?? null,
  };
  const next = [nextEntry, ...rest].slice(0, MAX_HISTORY);
  saveHistory(next);
  return next;
}

export function removeHistoryEntry(current: HistoryEntry[], url: string): HistoryEntry[] {
  const next = current.filter((e) => e.url !== url);
  saveHistory(next);
  return next;
}

export function clearHistoryOlderThan(current: HistoryEntry[], days: number): {
  entries: HistoryEntry[];
  removed: number;
} {
  if (days <= 0) return { entries: current, removed: 0 };
  const cutoff = Date.now() - days * 24 * 60 * 60 * 1000;
  const kept = current.filter((e) => !(e.lastVisited > 0 && e.lastVisited < cutoff));
  const removed = current.length - kept.length;
  if (removed > 0) saveHistory(kept);
  return { entries: kept, removed };
}

export function clearAllHistory(): HistoryEntry[] {
  saveHistory([]);
  return [];
}

// Bookmarks
export function loadBookmarks(): BookmarkEntry[] {
  const list = readJson<BookmarkEntry[]>(KEYS.bookmarks, []);
  return Array.isArray(list) ? list : [];
}

export function saveBookmarks(list: BookmarkEntry[]): void {
  writeJson(KEYS.bookmarks, list);
}

export function toggleBookmarkEntry(
  current: BookmarkEntry[],
  url: string,
  title: string
): { entries: BookmarkEntry[]; added: boolean } {
  if (!url || (!url.startsWith('http://') && !url.startsWith('https://'))) {
    return { entries: current, added: false };
  }
  const exists = current.some((b) => b.url === url);
  if (exists) {
    const next = current.filter((b) => b.url !== url);
    saveBookmarks(next);
    return { entries: next, added: false };
  }
  const next: BookmarkEntry[] = [
    { url, title: title.trim() || prettyHost(url) || url, createdAt: Date.now() },
    ...current,
  ].slice(0, MAX_BOOKMARKS);
  saveBookmarks(next);
  return { entries: next, added: true };
}

// Downloads
export function loadDownloads(): DownloadEntry[] {
  const list = readJson<DownloadEntry[]>(KEYS.downloads, []);
  return Array.isArray(list) ? list : [];
}

export function saveDownloads(list: DownloadEntry[]): void {
  writeJson(KEYS.downloads, list.slice(0, MAX_DOWNLOADS));
}

// Blocklist Warehouse
function hashKey(url: string): string {
  let h = 2166136261;
  for (let i = 0; i < url.length; i++) {
    h ^= url.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return (h >>> 0).toString(16);
}

export function loadBlocklistManifest(): BlocklistEntry[] {
  const list = readJson<BlocklistEntry[]>(KEYS.blocklistManifest, []);
  return Array.isArray(list) ? list : [];
}

export function saveBlocklistManifest(entries: BlocklistEntry[]): void {
  writeJson(KEYS.blocklistManifest, entries);
}

export function saveBlocklistHosts(url: string, hosts: string[]): boolean {
  try {
    localStorage.setItem(`${KEYS.blocklistPrefix}${hashKey(url)}`, hosts.join('\n'));
    return true;
  } catch {
    return false;
  }
}

export function loadBlocklistHosts(url: string): string[] {
  try {
    const raw = localStorage.getItem(`${KEYS.blocklistPrefix}${hashKey(url)}`);
    if (!raw) return [];
    return raw.split('\n').filter(Boolean);
  } catch {
    return [];
  }
}

export function deleteBlocklistData(url: string): void {
  try {
    localStorage.removeItem(`${KEYS.blocklistPrefix}${hashKey(url)}`);
  } catch {
    // ignore
  }
}

export function loadAllWarehouseHosts(entries: BlocklistEntry[]): Set<string> {
  const out = new Set<string>();
  for (const e of entries) {
    if (!e.ok) continue;
    for (const h of loadBlocklistHosts(e.url)) out.add(h);
  }
  return out;
}

// Cosmetic Warehouse
export function loadCosmeticManifest(): CosmeticEntry[] {
  const list = readJson<CosmeticEntry[]>(KEYS.cosmeticManifest, []);
  return Array.isArray(list) ? list : [];
}

export function saveCosmeticManifest(entries: CosmeticEntry[]): void {
  writeJson(KEYS.cosmeticManifest, entries);
}

export function saveCosmeticRaw(url: string, text: string): boolean {
  try {
    localStorage.setItem(`${KEYS.cosmeticPrefix}${hashKey(url)}`, text);
    return true;
  } catch {
    return false;
  }
}

export function loadCosmeticRaw(url: string): string {
  try {
    return localStorage.getItem(`${KEYS.cosmeticPrefix}${hashKey(url)}`) || '';
  } catch {
    return '';
  }
}

export function deleteCosmeticData(url: string): void {
  try {
    localStorage.removeItem(`${KEYS.cosmeticPrefix}${hashKey(url)}`);
  } catch {
    // ignore
  }
}

export function loadAllWarehouseCosmetics(entries: CosmeticEntry[]): string {
  const parts: string[] = [];
  for (const e of entries) {
    if (!e.ok) continue;
    const raw = loadCosmeticRaw(e.url);
    if (raw) parts.push(raw);
  }
  return parts.join('\n');
}
