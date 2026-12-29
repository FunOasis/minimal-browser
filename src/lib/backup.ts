import type { BlocklistEntry, BookmarkEntry, CosmeticEntry, PrefsState } from './types';
import { DEFAULT_PREFS } from './storage';

export interface MinimalBrowserBackup {
  version: 1;
  exportedAt: number;
  prefs: Partial<PrefsState>;
  bookmarks: BookmarkEntry[];
  subscriptionUrls: string[];
  cosmeticUrls: string[];
}

function isSafeHttpUrl(raw: unknown): raw is string {
  if (typeof raw !== 'string') return false;
  try {
    const u = new URL(raw.trim());
    return u.protocol === 'http:' || u.protocol === 'https:';
  } catch {
    return false;
  }
}

function sanitizeStringList(raw: unknown, max = 500): string[] {
  if (!Array.isArray(raw)) return [];
  const out: string[] = [];
  const seen = new Set<string>();
  for (const item of raw) {
    if (typeof item !== 'string') continue;
    const cleaned = item.trim().toLowerCase();
    if (!cleaned || cleaned.length > 253 || seen.has(cleaned)) continue;
    seen.add(cleaned);
    out.push(cleaned);
    if (out.length >= max) break;
  }
  return out.sort();
}

/**
 * Builds a portable JSON backup of bookmarks, settings, and filter subscriptions.
 * Password vault entries are intentionally excluded so plaintext credentials are never exported.
 */
export function buildBackupPayload(params: {
  prefs: PrefsState;
  bookmarks: BookmarkEntry[];
  blocklistEntries: BlocklistEntry[];
  cosmeticEntries: CosmeticEntry[];
}): MinimalBrowserBackup {
  return {
    version: 1,
    exportedAt: Date.now(),
    prefs: {
      javaScriptEnabled: params.prefs.javaScriptEnabled,
      customBlocklist: params.prefs.customBlocklist,
      customFilters: params.prefs.customFilters,
      disabledHosts: params.prefs.disabledHosts,
      desktopHosts: params.prefs.desktopHosts,
      removeParams: params.prefs.removeParams,
      freezeIdleForegroundMinutes: params.prefs.freezeIdleForegroundMinutes,
      freezeIdleBackgroundMinutes: params.prefs.freezeIdleBackgroundMinutes,
      vaultNeverSaveHosts: params.prefs.vaultNeverSaveHosts,
      blocklistAutoRefreshHours: params.prefs.blocklistAutoRefreshHours ?? 24,
    },
    bookmarks: params.bookmarks.slice(0, 500),
    subscriptionUrls: params.blocklistEntries.map((e) => e.url).slice(0, 100),
    cosmeticUrls: params.cosmeticEntries.map((e) => e.url).slice(0, 100),
  };
}

export function parseBackupPayload(rawJson: string): {
  ok: true;
  data: {
    prefs: PrefsState;
    bookmarks: BookmarkEntry[];
    subscriptionUrls: string[];
    cosmeticUrls: string[];
  };
} | {
  ok: false;
  error: string;
} {
  let parsed: unknown;
  try {
    parsed = JSON.parse(rawJson);
  } catch {
    return { ok: false, error: 'Invalid JSON file.' };
  }

  if (!parsed || typeof parsed !== 'object') {
    return { ok: false, error: 'Backup file has an unexpected format.' };
  }

  const obj = parsed as Partial<MinimalBrowserBackup>;
  if (obj.version !== 1) {
    return { ok: false, error: 'Unsupported backup version.' };
  }

  const rawPrefs = (obj.prefs && typeof obj.prefs === 'object' ? obj.prefs : {}) as Partial<PrefsState>;
  const prefs: PrefsState = {
    ...DEFAULT_PREFS,
    javaScriptEnabled:
      typeof rawPrefs.javaScriptEnabled === 'boolean'
        ? rawPrefs.javaScriptEnabled
        : DEFAULT_PREFS.javaScriptEnabled,
    customBlocklist: typeof rawPrefs.customBlocklist === 'string' ? rawPrefs.customBlocklist.slice(0, 200_000) : '',
    customFilters: typeof rawPrefs.customFilters === 'string' ? rawPrefs.customFilters.slice(0, 200_000) : '',
    disabledHosts: sanitizeStringList(rawPrefs.disabledHosts),
    desktopHosts: sanitizeStringList(rawPrefs.desktopHosts),
    removeParams:
      Array.isArray(rawPrefs.removeParams) && rawPrefs.removeParams.length > 0
        ? sanitizeStringList(rawPrefs.removeParams, 200)
        : DEFAULT_PREFS.removeParams,
    freezeIdleForegroundMinutes:
      typeof rawPrefs.freezeIdleForegroundMinutes === 'number' &&
      rawPrefs.freezeIdleForegroundMinutes >= 0 &&
      rawPrefs.freezeIdleForegroundMinutes <= 1440
        ? Math.round(rawPrefs.freezeIdleForegroundMinutes)
        : DEFAULT_PREFS.freezeIdleForegroundMinutes,
    freezeIdleBackgroundMinutes:
      typeof rawPrefs.freezeIdleBackgroundMinutes === 'number' &&
      rawPrefs.freezeIdleBackgroundMinutes >= 0 &&
      rawPrefs.freezeIdleBackgroundMinutes <= 1440
        ? Math.round(rawPrefs.freezeIdleBackgroundMinutes)
        : DEFAULT_PREFS.freezeIdleBackgroundMinutes,
    vaultNeverSaveHosts: sanitizeStringList(rawPrefs.vaultNeverSaveHosts),
    blocklistAutoRefreshHours:
      typeof rawPrefs.blocklistAutoRefreshHours === 'number' &&
      rawPrefs.blocklistAutoRefreshHours >= 0 &&
      rawPrefs.blocklistAutoRefreshHours <= 720
        ? Math.round(rawPrefs.blocklistAutoRefreshHours)
        : 24,
  };

  const bookmarks: BookmarkEntry[] = [];
  if (Array.isArray(obj.bookmarks)) {
    const seen = new Set<string>();
    for (const item of obj.bookmarks) {
      if (!item || typeof item !== 'object') continue;
      const b = item as Partial<BookmarkEntry>;
      if (!isSafeHttpUrl(b.url) || seen.has(b.url)) continue;
      seen.add(b.url);
      bookmarks.push({
        url: b.url.trim(),
        title: typeof b.title === 'string' && b.title.trim() ? b.title.trim().slice(0, 240) : b.url.trim(),
        createdAt: typeof b.createdAt === 'number' && b.createdAt > 0 ? b.createdAt : Date.now(),
      });
      if (bookmarks.length >= 500) break;
    }
  }

  const subscriptionUrls = Array.isArray(obj.subscriptionUrls)
    ? Array.from(new Set(obj.subscriptionUrls.filter(isSafeHttpUrl))).slice(0, 100)
    : [];

  const cosmeticUrls = Array.isArray(obj.cosmeticUrls)
    ? Array.from(new Set(obj.cosmeticUrls.filter(isSafeHttpUrl))).slice(0, 100)
    : [];

  return {
    ok: true,
    data: {
      prefs,
      bookmarks,
      subscriptionUrls,
      cosmeticUrls,
    },
  };
}
