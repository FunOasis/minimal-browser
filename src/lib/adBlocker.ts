import { HostSet } from './hostSet';

/**
 * Ad blocker rule parser & evaluator.
 * Supports:
 *  - Hosts-file syntax (0.0.0.0 / 127.0.0.1 domain)
 *  - Adblock-Plus network syntax (||domain^$options) & exceptions (@@||domain^$options)
 *  - $third-party / ~third-party / $first-party scoping
 *  - $domain=example.com|~excluded.com scoping
 *  - Plain custom URL substring patterns & @@ exceptions
 *  - Strict hostname validation (skips cosmetic ##, #?#, #$#, #%# lines cleanly)
 *  - Page-host-aware memoization cache
 *
 * Ships with ZERO bundled lists — entirely opt-in.
 */

export interface DomainScopedRule {
  host: string;
  thirdPartyOnly: boolean;
  firstPartyOnly: boolean;
  includeDomains: string[];
  excludeDomains: string[];
}

export interface ParsedSubscriptionList {
  /** Global block hosts (unscoped) */
  hosts: string[];
  /** Hosts blocked only when third-party relative to pageHost */
  thirdPartyHosts: string[];
  /** Hosts with $domain= or ~third-party scoping */
  scopedBlocks: DomainScopedRule[];
  /** Global allowlist hosts (@@||domain^) */
  allowHosts: string[];
  /** Domain-scoped or third-party-scoped allowlist rules */
  scopedAllows: DomainScopedRule[];
}

export interface SerializedRuntimeRules {
  pageHost: string;
  hosts: string[];
  thirdPartyHosts: string[];
  scopedBlocks: DomainScopedRule[];
  allowHosts: string[];
  scopedAllows: DomainScopedRule[];
  patterns: string[];
  exceptions: string[];
}

const COSMETIC_MARKERS = ['##', '#@#', '#?#', '#$#', '#%#', '#@?#', '#@$#', '#@%#'];
const VALID_HOST_RE = /^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$/;
const IGNORED_HOSTS = new Set([
  'localhost',
  'localhost.localdomain',
  'local',
  'broadcasthost',
  'ip6-localhost',
  'ip6-loopback',
  'ip6-localnet',
  'ip6-mcastprefix',
  'ip6-allnodes',
  'ip6-allrouters',
  'ip6-allhosts',
  '0.0.0.0',
  '127.0.0.1',
  '255.255.255.255',
]);

function isCosmeticLine(line: string): boolean {
  for (const m of COSMETIC_MARKERS) {
    if (line.includes(m)) return true;
  }
  return false;
}

export function isValidHostname(raw: string): boolean {
  const h = raw.trim().toLowerCase();
  if (!h || IGNORED_HOSTS.has(h)) return false;
  return VALID_HOST_RE.test(h);
}

function normalizeHost(raw: string): string {
  return raw.trim().toLowerCase().replace(/^www\./, '');
}

function matchesHostSuffix(host: string, target: string): boolean {
  if (!host || !target) return false;
  return host === target || host.endsWith(`.${target}`);
}

function isSameSite(reqHost: string, pageHost: string): boolean {
  const a = normalizeHost(reqHost);
  const b = normalizeHost(pageHost);
  if (!a || !b) return false;
  if (a === b) return true;
  const partsA = a.split('.');
  const partsB = b.split('.');
  if (partsA.length >= 2 && partsB.length >= 2) {
    // Handle common two-part public suffixes conservatively (co.uk, com.au, etc.)
    const twoPartTlds = new Set(['co.uk', 'org.uk', 'ac.uk', 'com.au', 'co.jp', 'com.br', 'co.in', 'net.au']);
    const tailA = partsA.slice(-2).join('.');
    const tailB = partsB.slice(-2).join('.');
    const takeA = twoPartTlds.has(tailA) && partsA.length >= 3 ? partsA.slice(-3).join('.') : tailA;
    const takeB = twoPartTlds.has(tailB) && partsB.length >= 3 ? partsB.slice(-3).join('.') : tailB;
    return takeA === takeB;
  }
  return false;
}

function parseRuleOptions(optStr: string): {
  thirdPartyOnly: boolean;
  firstPartyOnly: boolean;
  includeDomains: string[];
  excludeDomains: string[];
  unsupported: boolean;
} {
  let thirdPartyOnly = false;
  let firstPartyOnly = false;
  const includeDomains: string[] = [];
  const excludeDomains: string[] = [];

  const tokens = optStr
    .split(',')
    .map((t) => t.trim().toLowerCase())
    .filter(Boolean);

  for (const tok of tokens) {
    if (tok === 'third-party' || tok === '3p') {
      thirdPartyOnly = true;
    } else if (tok === '~third-party' || tok === 'first-party' || tok === '1p' || tok === '~3p') {
      firstPartyOnly = true;
    } else if (tok.startsWith('domain=')) {
      const doms = tok.slice(7).split('|');
      for (const dRaw of doms) {
        const neg = dRaw.startsWith('~');
        const clean = normalizeHost(neg ? dRaw.slice(1) : dRaw);
        if (!isValidHostname(clean)) continue;
        if (neg) excludeDomains.push(clean);
        else includeDomains.push(clean);
      }
    } else if (
      tok === 'important' ||
      tok === 'all' ||
      tok === 'document' ||
      tok === 'subdocument' ||
      tok === 'script' ||
      tok === 'image' ||
      tok === 'stylesheet' ||
      tok === 'xmlhttprequest' ||
      tok === 'xhr' ||
      tok === 'ping' ||
      tok === 'media' ||
      tok === 'object' ||
      tok === 'font' ||
      tok === 'other'
    ) {
      // Compatible network option — keep rule
    } else if (tok === 'badfilter' || tok.startsWith('redirect') || tok.startsWith('csp') || tok.startsWith('removeparam')) {
      // Unsupported rewrite/negation modifier — skip to avoid false positives
      return { thirdPartyOnly, firstPartyOnly, includeDomains, excludeDomains, unsupported: true };
    }
  }

  return { thirdPartyOnly, firstPartyOnly, includeDomains, excludeDomains, unsupported: false };
}

function matchesScopedRule(rule: DomainScopedRule, reqHost: string, pageHost?: string | null): boolean {
  if (!matchesHostSuffix(reqHost, rule.host)) return false;

  const pHost = pageHost ? normalizeHost(pageHost) : '';
  if (rule.thirdPartyOnly) {
    if (!pHost) return false;
    if (isSameSite(reqHost, pHost)) return false;
  }
  if (rule.firstPartyOnly) {
    if (!pHost) return false;
    if (!isSameSite(reqHost, pHost)) return false;
  }
  if (rule.includeDomains.length > 0) {
    if (!pHost) return false;
    if (!rule.includeDomains.some((d) => matchesHostSuffix(pHost, d))) return false;
  }
  if (rule.excludeDomains.length > 0 && pHost) {
    if (rule.excludeDomains.some((d) => matchesHostSuffix(pHost, d))) return false;
  }
  return true;
}

/**
 * Full parser for subscription lists (hosts-file + ABP ||domain^ + @@allow + $third-party/$domain).
 * Properly ignores cosmetic rules (##, #?#, #$#, #%#), comments, and invalid host tokens.
 */
export function parseSubscriptionList(text: string): ParsedSubscriptionList {
  const hosts = new Set<string>();
  const thirdPartyHosts = new Set<string>();
  const scopedBlocks: DomainScopedRule[] = [];
  const allowHosts = new Set<string>();
  const scopedAllows: DomainScopedRule[] = [];

  if (!text) {
    return { hosts: [], thirdPartyHosts: [], scopedBlocks, allowHosts: [], scopedAllows };
  }

  for (const raw of text.split(/\r?\n/)) {
    let line = raw.trim();
    if (!line || line.startsWith('#') || line.startsWith('!') || line.startsWith('[')) continue;
    if (isCosmeticLine(line)) continue;

    // Strip inline hosts-file comments
    const hashPos = line.indexOf('#');
    if (hashPos > 0) line = line.slice(0, hashPos).trim();
    if (!line) continue;

    // Adblock-Plus allowlist rule: @@||domain^$options
    const isAllow = line.startsWith('@@');
    if (isAllow) {
      line = line.slice(2).trim();
    }

    if (line.startsWith('||')) {
      let body = line.slice(2);
      let optStr = '';
      const dollarIdx = body.indexOf('$');
      if (dollarIdx >= 0) {
        optStr = body.slice(dollarIdx + 1);
        body = body.slice(0, dollarIdx);
      }

      // Skip path-specific ABP rules with slashes/wildcards unless cleanly anchored at host end
      const cut = body.search(/[\^/:]/);
      const pathAfter = cut >= 0 ? body.slice(cut) : '';
      const host = (cut >= 0 ? body.slice(0, cut) : body).trim().toLowerCase();
      if (!isValidHostname(host)) continue;
      // If rule narrows down to a non-trivial path (e.g. ||example.com/ads/*), don't block the entire domain
      if (pathAfter.startsWith('/') && pathAfter.length > 1) continue;

      const opts = optStr
        ? parseRuleOptions(optStr)
        : {
            thirdPartyOnly: false,
            firstPartyOnly: false,
            includeDomains: [],
            excludeDomains: [],
            unsupported: false,
          };
      if (opts.unsupported) continue;

      const hasDomainScope = opts.includeDomains.length > 0 || opts.excludeDomains.length > 0;
      if (isAllow) {
        if (!hasDomainScope && !opts.thirdPartyOnly && !opts.firstPartyOnly) {
          allowHosts.add(host);
        } else if (scopedAllows.length < 25_000) {
          scopedAllows.push({
            host,
            thirdPartyOnly: opts.thirdPartyOnly,
            firstPartyOnly: opts.firstPartyOnly,
            includeDomains: opts.includeDomains,
            excludeDomains: opts.excludeDomains,
          });
        }
      } else if (!hasDomainScope && !opts.thirdPartyOnly && !opts.firstPartyOnly) {
        hosts.add(host);
      } else if (!hasDomainScope && opts.thirdPartyOnly && !opts.firstPartyOnly) {
        thirdPartyHosts.add(host);
      } else if (scopedBlocks.length < 25_000) {
        scopedBlocks.push({
          host,
          thirdPartyOnly: opts.thirdPartyOnly,
          firstPartyOnly: opts.firstPartyOnly,
          includeDomains: opts.includeDomains,
          excludeDomains: opts.excludeDomains,
        });
      }
      continue;
    }

    if (isAllow) continue; // Ignore non-host @@ rules in subscription lists

    // Hosts-file format: `0.0.0.0 example.com` or bare `example.com`
    const parts = line.split(/\s+/);
    const candidate = (parts.length >= 2 ? parts[1] : parts[0]).toLowerCase();
    if (parts.length >= 2 && parts[0] !== '0.0.0.0' && parts[0] !== '127.0.0.1' && parts[0] !== '::' && parts[0] !== '::1') {
      continue;
    }
    if (!isValidHostname(candidate)) continue;
    hosts.add(candidate);
  }

  return {
    hosts: Array.from(hosts),
    thirdPartyHosts: Array.from(thirdPartyHosts),
    scopedBlocks,
    allowHosts: Array.from(allowHosts),
    scopedAllows,
  };
}

/**
 * Convenience helper returning the global block host Set for callers/tests.
 */
export function parseSubscriptionHosts(text: string): Set<string> {
  return new Set(parseSubscriptionList(text).hosts);
}

export function parseCustomHosts(text: string): Set<string> {
  const out = new Set<string>();
  if (!text) return out;
  for (const raw of text.split(/\r?\n/)) {
    let t = raw.trim();
    if (!t || t.startsWith('#') || t.startsWith('!')) continue;
    if (isCosmeticLine(t)) continue;
    const hashPos = t.indexOf('#');
    if (hashPos > 0) t = t.slice(0, hashPos).trim();
    const parts = t.split(/\s+/);
    const host = (parts.length >= 2 ? parts[1] : parts[0]).toLowerCase();
    if (isValidHostname(host)) {
      out.add(host);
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
  private rawHosts: string[] = [];
  private thirdPartyHostSet: HostSet = HostSet.EMPTY;
  private rawThirdPartyHosts: string[] = [];
  private allowHostSet: HostSet = HostSet.EMPTY;
  private rawAllowHosts: string[] = [];
  private scopedBlocks: DomainScopedRule[] = [];
  private scopedBlocksByHost: Map<string, DomainScopedRule[]> = new Map();
  private scopedAllows: DomainScopedRule[] = [];
  private patterns: string[] = [];
  private exceptions: string[] = [];
  private hostCount = 0;
  private disabledHosts: Set<string> = new Set();
  private cache: Map<string, boolean> = new Map();
  private readonly cacheLimit = 4000;

  update(params: {
    subscriptionHosts: Iterable<string>;
    thirdPartyHosts?: Iterable<string>;
    allowHosts?: Iterable<string>;
    scopedBlocks?: DomainScopedRule[];
    scopedAllows?: DomainScopedRule[];
    customBlocklist: string;
    customFilters: string;
    disabledHosts: Iterable<string>;
  }): void {
    const mergedHosts = new Set<string>();
    for (const h of params.subscriptionHosts) {
      if (h) mergedHosts.add(h.toLowerCase());
    }
    for (const h of parseCustomHosts(params.customBlocklist)) {
      mergedHosts.add(h);
    }

    const mergedThirdParty = new Set<string>();
    if (params.thirdPartyHosts) {
      for (const h of params.thirdPartyHosts) {
        if (h) mergedThirdParty.add(h.toLowerCase());
      }
    }

    const mergedAllow = new Set<string>();
    if (params.allowHosts) {
      for (const h of params.allowHosts) {
        if (h) mergedAllow.add(h.toLowerCase());
      }
    }

    this.rawHosts = Array.from(mergedHosts);
    this.hostSet = HostSet.from(this.rawHosts);
    this.rawThirdPartyHosts = Array.from(mergedThirdParty);
    this.thirdPartyHostSet = HostSet.from(this.rawThirdPartyHosts);
    this.rawAllowHosts = Array.from(mergedAllow);
    this.allowHostSet = HostSet.from(this.rawAllowHosts);

    this.scopedBlocks = params.scopedBlocks ? [...params.scopedBlocks] : [];
    this.scopedBlocksByHost = new Map();
    for (const rule of this.scopedBlocks) {
      const list = this.scopedBlocksByHost.get(rule.host);
      if (list) list.push(rule);
      else this.scopedBlocksByHost.set(rule.host, [rule]);
    }
    this.scopedAllows = params.scopedAllows ? [...params.scopedAllows] : [];

    this.hostCount = this.hostSet.size + this.thirdPartyHostSet.size + this.scopedBlocks.length;
    this.patterns = parseCustomPatterns(params.customFilters);
    this.exceptions = parseCustomExceptions(params.customFilters);
    this.setDisabledHosts(params.disabledHosts);
    this.cache.clear();
  }

  /**
   * Synchronously updates per-site disabled hosts without requiring a full list rebuild.
   */
  setDisabledHosts(hosts: Iterable<string>): void {
    this.disabledHosts = new Set(Array.from(hosts).map((h) => normalizeHost(h)).filter(Boolean));
    this.cache.clear();
  }

  /**
   * Synchronously updates custom exceptions/patterns (used by one-tap allowlisting).
   */
  setCustomFilters(customFilters: string): void {
    this.patterns = parseCustomPatterns(customFilters);
    this.exceptions = parseCustomExceptions(customFilters);
    this.cache.clear();
  }

  isHostDisabled(host: string): boolean {
    let cur = normalizeHost(host);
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
    const pHost = pageHost ? normalizeHost(pageHost) : '';
    if (pHost && this.isHostDisabled(pHost)) return false;

    const lower = url.toLowerCase();
    const cacheKey = `${pHost}\0${lower}`;
    const cached = this.cache.get(cacheKey);
    if (cached !== undefined) return cached;

    const host = extractHost(lower);
    let blocked = false;

    if (this.exceptions.some((p) => lower.includes(p))) {
      blocked = false;
    } else if (host && this.allowHostSet.matches(host)) {
      blocked = false;
    } else if (host && this.scopedAllows.some((r) => matchesScopedRule(r, host, pHost))) {
      blocked = false;
    } else if (host && this.hostSet.matches(host)) {
      blocked = true;
    } else if (host && pHost && this.thirdPartyHostSet.matches(host) && !isSameSite(host, pHost)) {
      blocked = true;
    } else if (host && this.matchesAnyScopedBlock(host, pHost)) {
      blocked = true;
    } else if (this.patterns.some((p) => lower.includes(p))) {
      blocked = true;
    }

    if (this.cache.size >= this.cacheLimit) {
      this.cache.clear();
    }
    this.cache.set(cacheKey, blocked);
    return blocked;
  }

  private matchesAnyScopedBlock(reqHost: string, pageHost: string): boolean {
    if (this.scopedBlocksByHost.size === 0) return false;
    let cur = normalizeHost(reqHost);
    while (cur) {
      const rules = this.scopedBlocksByHost.get(cur);
      if (rules && rules.some((r) => matchesScopedRule(r, reqHost, pageHost))) {
        return true;
      }
      const dot = cur.indexOf('.');
      if (dot < 0) break;
      cur = cur.slice(dot + 1);
    }
    return false;
  }

  /**
   * Produces a compact, page-specific subset of rules for runtime fetch/XHR blocking
   * inside the sandboxed iframe bridge script.
   */
  exportRuntimeRulesForHost(pageHost: string, maxHosts = 1200): SerializedRuntimeRules {
    const pHost = normalizeHost(pageHost);
    const activeScopedBlocks = this.scopedBlocks
      .filter((r) => {
        if (r.includeDomains.length > 0 && !r.includeDomains.some((d) => matchesHostSuffix(pHost, d))) {
          return false;
        }
        if (r.excludeDomains.length > 0 && r.excludeDomains.some((d) => matchesHostSuffix(pHost, d))) {
          return false;
        }
        return true;
      })
      .slice(0, 300);

    const activeScopedAllows = this.scopedAllows
      .filter((r) => {
        if (r.includeDomains.length > 0 && !r.includeDomains.some((d) => matchesHostSuffix(pHost, d))) {
          return false;
        }
        return true;
      })
      .slice(0, 200);

    return {
      pageHost: pHost,
      hosts: this.rawHosts.slice(0, maxHosts),
      thirdPartyHosts: this.rawThirdPartyHosts.slice(0, maxHosts),
      scopedBlocks: activeScopedBlocks,
      allowHosts: this.rawAllowHosts.slice(0, 400),
      scopedAllows: activeScopedAllows,
      patterns: this.patterns.slice(0, 300),
      exceptions: this.exceptions.slice(0, 300),
    };
  }

  stats(): {
    hosts: number;
    thirdPartyHosts: number;
    allowHosts: number;
    patterns: number;
    exceptions: number;
  } {
    return {
      hosts: this.hostCount,
      thirdPartyHosts: this.thirdPartyHostSet.size,
      allowHosts: this.allowHostSet.size + this.scopedAllows.length,
      patterns: this.patterns.length,
      exceptions: this.exceptions.length,
    };
  }
}
