import { HostSet } from './hostSet';

/**
 * Ad blocker rule parser & evaluator.
 * Direct TypeScript port of Android AdBlocker.kt & BlocklistStore.parseHosts.
 * Ships with ZERO bundled lists — entirely opt-in.
 */
export function parseSubscriptionHosts(text: string): Set<string> {
  const out = new Set<string>();
  if (!text) return out;
  for (const raw of text.split(/\r?\n/)) {
    let line = raw.trim();
    if (!line || line.startsWith('#') || line.startsWith('!')) continue;
    if (line.startsWith('||')) {
      line = line.slice(2);
      const cut = line.search(/[\^/$]/);
      if (cut > 0) line = line.slice(0, cut);
      if (line && line.includes('.')) out.add(line.toLowerCase());
      continue;
    }
    const parts = line.split(/\s+/);
    const host = parts.length >= 2 ? parts[1] : parts[0];
    if (!host || host === '0.0.0.0' || host === '127.0.0.1' || !host.includes('.')) continue;
    out.add(host.toLowerCase());
  }
  return out;
}

export function parseCustomHosts(text: string): Set<string> {
  const out = new Set<string>();
  if (!text) return out;
  for (const raw of text.split(/\r?\n/)) {
    const t = raw.trim();
    if (!t || t.startsWith('#') || t.startsWith('!')) continue;
    const parts = t.split(/\s+/);
    const host = parts.length >= 2 ? parts[1] : parts[0];
    if (host && host !== '0.0.0.0' && host !== '127.0.0.1') {
      out.add(host.toLowerCase());
    }
  }
  return out;
}

export function parseCustomPatterns(text: string): string[] {
  const out = new Set<string>();
  if (!text) return [];
  for (const raw of text.split(/\r?\n/)) {
    const t = raw.trim().toLowerCase();
    if (!t || t.startsWith('#') || t.startsWith('!') || t.startsWith('@@')) continue;
    out.add(t);
  }
  return Array.from(out);
}

export function parseCustomExceptions(text: string): string[] {
  const out = new Set<string>();
  if (!text) return [];
  for (const raw of text.split(/\r?\n/)) {
    let t = raw.trim().toLowerCase();
    if (!t || t.startsWith('#') || t.startsWith('!') || !t.startsWith('@@')) continue;
    t = t.slice(2).trim();
    if (t.startsWith('||')) t = t.slice(2);
    if (t.startsWith('|')) t = t.slice(1);
    if (t.endsWith('^') || t.endsWith('|')) t = t.slice(0, -1);
    if (t) out.add(t);
  }
  return Array.from(out);
}

function extractHost(url: string): string | null {
  try {
    return new URL(url).hostname.toLowerCase() || null;
  } catch {
    const afterScheme = url.includes('://') ? url.split('://')[1] : url;
    const host = afterScheme.split(/[/?#]/)[0]?.split(':')[0]?.trim().toLowerCase();
    if (!host || !host.includes('.') || host.includes(' ')) return null;
    return host;
  }
}

export class AdBlockerEngine {
  private hostSet: HostSet = HostSet.EMPTY;
  private patterns: string[] = [];
  private exceptions: string[] = [];
  private hostCount = 0;
  private disabledHosts: Set<string> = new Set();
  private cache: Map<string, boolean> = new Map();
  private readonly cacheLimit = 4000;

  update(params: {
    subscriptionHosts: Iterable<string>;
    customBlocklist: string;
    customFilters: string;
    disabledHosts: Iterable<string>;
  }): void {
    const merged = new Set<string>();
    for (const h of params.subscriptionHosts) {
      if (h) merged.add(h.toLowerCase());
    }
    for (const h of parseCustomHosts(params.customBlocklist)) {
      merged.add(h);
    }
    this.hostSet = HostSet.from(merged);
    this.hostCount = this.hostSet.size;
    this.patterns = parseCustomPatterns(params.customFilters);
    this.exceptions = parseCustomExceptions(params.customFilters);
    this.disabledHosts = new Set(Array.from(params.disabledHosts).map((h) => h.trim().toLowerCase()));
    this.cache.clear();
  }

  isHostDisabled(host: string): boolean {
    let cur = host.trim().toLowerCase().replace(/^www\./, '');
    if (!cur || this.disabledHosts.size === 0) return false;
    while (cur) {
      if (this.disabledHosts.has(cur)) return true;
      const dot = cur.indexOf('.');
      if (dot < 0) break;
      cur = cur.slice(dot + 1);
    }
    return false;
  }

  isBlocked(url: string, pageHost?: string | null): boolean {
    if (!url) return false;
    if (pageHost && this.isHostDisabled(pageHost)) return false;

    const lower = url.toLowerCase();
    const cached = this.cache.get(lower);
    if (cached !== undefined) return cached;

    const host = extractHost(lower);
    let blocked = false;

    if (this.exceptions.some((p) => lower.includes(p))) {
      blocked = false;
    } else if (host && this.hostSet.matches(host)) {
      blocked = true;
    } else if (this.patterns.some((p) => lower.includes(p))) {
      blocked = true;
    }

    if (this.cache.size >= this.cacheLimit) {
      this.cache.clear();
    }
    this.cache.set(lower, blocked);
    return blocked;
  }

  stats(): { hosts: number; patterns: number; exceptions: number } {
    return {
      hosts: this.hostCount,
      patterns: this.patterns.length,
      exceptions: this.exceptions.length,
    };
  }
}
