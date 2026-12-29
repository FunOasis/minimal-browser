import { HOME_URL, type HistoryEntry } from './types';

export function prettyHost(url: string): string {
  if (!url || url.startsWith('minimal://')) return '';
  try {
    return new URL(url).hostname.toLowerCase().replace(/^www\./, '');
  } catch {
    return '';
  }
}

export function normalizeHostInput(input: string): string {
  let h = input.trim().toLowerCase();
  if (h.includes('://')) h = h.split('://')[1];
  h = h.split(/[/?#]/)[0].split(':')[0];
  return h.replace(/^www\./, '');
}

export function displayUrl(url: string): string {
  return url.startsWith('minimal://') ? '' : url;
}

export function normalizeUrlInput(input: string): string {
  const trimmed = input.trim();
  if (!trimmed) return HOME_URL;
  if (/^minimal:\/\/home$/i.test(trimmed)) return HOME_URL;
  if (/^https?:\/\//i.test(trimmed)) return trimmed;
  if (trimmed.includes(' ') || !trimmed.includes('.')) {
    return `https://search.brave.com/search?q=${encodeURIComponent(trimmed)}`;
  }
  return `https://${trimmed}`;
}

export function mobileSubdomainParent(host: string): string | null {
  if (!host.startsWith('m.')) return null;
  const parent = host.slice(2);
  return parent.includes('.') ? parent : null;
}

export function hostInList(host: string, list: string[]): boolean {
  let cur = host.trim().toLowerCase().replace(/^www\./, '');
  if (!cur || list.length === 0) return false;
  const set = new Set(list.map((x) => x.trim().toLowerCase()));
  while (cur) {
    if (set.has(cur)) return true;
    const dot = cur.indexOf('.');
    if (dot < 0) break;
    cur = cur.slice(dot + 1);
  }
  return false;
}

/**
 * Port of TabManager.shouldFreezeTab().
 */
export function shouldFreezeTab(params: {
  isActive: boolean;
  isBackgrounded: boolean;
  lastUsedAt: number;
  now: number;
  freezeIdleForegroundMinutes: number;
  freezeIdleBackgroundMinutes: number;
}): boolean {
  const minutes = params.isBackgrounded
    ? params.freezeIdleBackgroundMinutes
    : params.freezeIdleForegroundMinutes;
  if (minutes <= 0) return false;
  if (params.isActive && !params.isBackgrounded) return false;
  return params.now - params.lastUsedAt >= minutes * 60_000;
}

/**
 * Exact port of MainActivity.scoreMatch() for address-bar suggestions.
 * Excludes the TLD so typing "com" does not surface every .com site.
 * Lower score is better; -1 means no match.
 */
export function scoreMatch(entry: HistoryEntry, rawQuery: string): number {
  const q = rawQuery.trim().toLowerCase();
  if (!q) return -1;
  const url = entry.url.toLowerCase();
  const title = entry.title.toLowerCase();

  const looksLikeUrl = q.includes('://') || (q.length >= 4 && q.includes('.'));
  if (looksLikeUrl) {
    const urlNoScheme = url.includes('://') ? url.split('://')[1] : url;
    if (url === q || urlNoScheme === q) return 0;
    if (url.startsWith(q) || urlNoScheme.startsWith(q)) return 1;
    if (url.includes(q)) return 2;
    return -1;
  }

  let host: string;
  try {
    host = new URL(url).hostname.toLowerCase();
  } catch {
    return -1;
  }
  if (!host) return -1;

  const labels = host.split('.');
  const nonTldLabels = labels.length > 1 ? labels.slice(0, -1) : labels;

  for (const label of nonTldLabels) {
    if (label && label.startsWith(q)) return 0;
  }
  if (host.startsWith(q)) return 1;

  const urlNoScheme = url.includes('://') ? url.split('://')[1] : url;
  const slashIdx = urlNoScheme.indexOf('/');
  if (slashIdx >= 0) {
    const path = urlNoScheme.slice(slashIdx);
    for (const seg of path.split(/[/?&=#;]/)) {
      if (seg && seg.startsWith(q)) return 2;
    }
  }

  if (title && title.startsWith(q)) return 3;
  for (const word of title.split(/[\s\-_/.:,()[\]|]+/)) {
    if (word && word.startsWith(q)) return 3;
  }

  for (const label of nonTldLabels) {
    if (label && label.includes(q)) return 4;
  }

  if (slashIdx >= 0 && urlNoScheme.slice(slashIdx).includes(q)) return 5;
  if (title.includes(q)) return 6;

  return -1;
}

export function getSuggestions(entries: HistoryEntry[], query: string, limit = 6): HistoryEntry[] {
  const q = query.trim().toLowerCase();
  if (!q || entries.length === 0) return [];
  const scored: Array<{ entry: HistoryEntry; score: number }> = [];
  for (const entry of entries) {
    const score = scoreMatch(entry, q);
    if (score >= 0) scored.push({ entry, score });
  }
  if (scored.length === 0) return [];

  const prefix = scored.filter((item) => item.score <= 3);
  const pool = prefix.length > 0 ? prefix : scored;
  pool.sort((a, b) => {
    if (a.score !== b.score) return a.score - b.score;
    if (a.entry.lastVisited !== b.entry.lastVisited) return b.entry.lastVisited - a.entry.lastVisited;
    return b.entry.visitCount - a.entry.visitCount;
  });
  return pool.slice(0, limit).map((item) => item.entry);
}

export function formatBytes(bytes: number): string {
  if (bytes <= 0) return '0 B';
  if (bytes >= 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(bytes >= 10 * 1024 * 1024 ? 0 : 1)} MB`;
  if (bytes >= 1024) return `${Math.round(bytes / 1024)} KB`;
  return `${bytes} B`;
}

export function formatAge(ms: number): string {
  if (!ms || ms <= 0) return 'never';
  const diff = Date.now() - ms;
  if (diff < 0) return 'just now';
  const mins = Math.floor(diff / 60_000);
  if (mins < 1) return 'just now';
  if (mins < 60) return `${mins}m ago`;
  const hours = Math.floor(mins / 60);
  if (hours < 24) return `${hours}h ago`;
  const days = Math.floor(hours / 24);
  return `${days}d ago`;
}

export function sanitizeFilename(name: string): string {
  let s = name.replace(/[/\\]/g, '_').trim().replace(/\.+$/, '');
  if (!s || s === '.' || s === '..') s = 'download';
  if (s.length > 180) {
    const dot = s.lastIndexOf('.');
    if (dot > 0) {
      const ext = s.slice(dot + 1);
      const keep = Math.max(1, 180 - ext.length - 1);
      s = `${s.slice(0, keep)}.${ext}`;
    } else {
      s = s.slice(0, 180);
    }
  }
  return s;
}
