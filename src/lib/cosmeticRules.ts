/**
 * Cosmetic filter rule parser and store.
 * Direct TypeScript port of Android CosmeticRules.kt.
 *
 * Supports EasyList ## / #@# rules, generic rules, domain rules,
 * negative domains (~domain##sel), mixed rules, and selector safety checks.
 * Drops procedural rules (#?#, #$#, #%#, :has(), :has-text(), :-abp-*).
 */
interface Separator {
  index: number;
  len: number;
  isException: boolean;
}

const FORBIDDEN = [
  '{', '}', ';', '/*', '*/',
  '@',
  '`', '<', '>',
  ':has(', ':has-text(', ':matches-', ':xpath(',
  ':-abp-', ':contains(', ':watch-attr(',
  ':remove(', ':style(', ':if(', ':if-not(',
  ':-abp-contains(',
];

function findSeparator(line: string): Separator | null {
  if (
    line.includes('#?#') ||
    line.includes('#$#') ||
    line.includes('#%#') ||
    line.includes('#@?#') ||
    line.includes('#@$#') ||
    line.includes('#@%#')
  ) {
    return null;
  }

  let bestIndex = -1;
  let bestLen = 0;
  let bestIsExc = false;
  let found = false;

  const idxHash = line.indexOf('##');
  if (idxHash >= 0) {
    bestIndex = idxHash;
    bestLen = 2;
    bestIsExc = false;
    found = true;
  }

  const idxExc = line.indexOf('#@#');
  if (idxExc >= 0 && (!found || idxExc < bestIndex)) {
    bestIndex = idxExc;
    bestLen = 3;
    bestIsExc = true;
    found = true;
  }

  return found ? { index: bestIndex, len: bestLen, isException: bestIsExc } : null;
}

function isSafeSelector(sel: string): boolean {
  if (sel.length > 400) return false;
  for (const bad of FORBIDDEN) {
    if (sel.includes(bad)) return false;
  }
  let paren = 0;
  let sq = 0;
  for (let i = 0; i < sel.length; i++) {
    const c = sel[i];
    if (c === '(') paren++;
    else if (c === ')') paren--;
    else if (c === '[') sq++;
    else if (c === ']') sq--;
    if (paren < 0 || sq < 0) return false;
  }
  return paren === 0 && sq === 0;
}

function parseDomainTokens(s: string): { positives: string[]; negatives: string[] } {
  if (!s.trim()) return { positives: [], negatives: [] };
  const positives: string[] = [];
  const negatives: string[] = [];
  for (const part of s.split(',')) {
    let h = part.trim().toLowerCase().replace(/^www\./, '');
    if (!h) continue;
    const isNeg = h.startsWith('~');
    if (isNeg) h = h.slice(1).trim();
    if (!h || !h.includes('.')) continue;
    if (isNeg) negatives.push(h);
    else positives.push(h);
  }
  return { positives, negatives };
}

function hostOf(url: string): string | null {
  try {
    return new URL(url).hostname.toLowerCase().replace(/^www\./, '') || null;
  } catch {
    return null;
  }
}

function suffixesOf(host: string): string[] {
  const out: string[] = [];
  let cur = host;
  while (true) {
    out.push(cur);
    const dot = cur.indexOf('.');
    if (dot < 0) break;
    const rest = cur.slice(dot + 1);
    if (!rest.includes('.')) break;
    cur = rest;
  }
  return out;
}

export class CosmeticRules {
  static readonly EMPTY = new CosmeticRules([], new Map(), new Map(), 0, 0, 0);

  private readonly generic: string[];
  private readonly byDomain: Map<string, string[]>;
  private readonly exceptionsByDomain: Map<string, Set<string>>;
  readonly genericCount: number;
  readonly domainCount: number;
  readonly domainKeys: number;

  private constructor(
    generic: string[],
    byDomain: Map<string, string[]>,
    exceptionsByDomain: Map<string, Set<string>>,
    genericCount: number,
    domainCount: number,
    domainKeys: number
  ) {
    this.generic = generic;
    this.byDomain = byDomain;
    this.exceptionsByDomain = exceptionsByDomain;
    this.genericCount = genericCount;
    this.domainCount = domainCount;
    this.domainKeys = domainKeys;
  }

  get totalCount(): number {
    return this.genericCount + this.domainCount;
  }

  selectorsFor(url: string): string[] {
    const host = hostOf(url);
    if (!host) return this.generic;
    if (this.byDomain.size === 0 && this.exceptionsByDomain.size === 0) {
      return this.generic;
    }

    const out = new Set<string>(this.generic);
    const suffixes = suffixesOf(host);
    for (const s of suffixes) {
      const inc = this.byDomain.get(s);
      if (inc) {
        for (const sel of inc) out.add(sel);
      }
    }
    for (const s of suffixes) {
      const exc = this.exceptionsByDomain.get(s);
      if (exc) {
        for (const sel of exc) out.delete(sel);
      }
    }
    return Array.from(out);
  }

  cssFor(url: string): string {
    const selectors = this.selectorsFor(url);
    if (selectors.length === 0) return '';
    // Chunk CSS rules so one malformed selector never breaks the whole sheet
    const chunkSize = 400;
    const chunks: string[] = [];
    for (let i = 0; i < selectors.length; i += chunkSize) {
      const group = selectors.slice(i, i + chunkSize).join(',\n');
      chunks.push(`${group} { display: none !important; }`);
    }
    return chunks.join('\n');
  }

  static parse(text: string, genericCap = 30000, perDomainCap = 800): CosmeticRules {
    if (!text) return CosmeticRules.EMPTY;

    const generic = new Set<string>();
    const byDomain = new Map<string, Set<string>>();
    const exByDomain = new Map<string, Set<string>>();

    const lines = text.split(/\r?\n/);
    for (const raw of lines) {
      const line = raw.trim();
      if (!line || line.startsWith('!') || line.startsWith('[')) continue;

      const sep = findSeparator(line);
      if (!sep) continue;

      const domainsPart = line.slice(0, sep.index);
      const selector = line.slice(sep.index + sep.len).trim();
      if (!selector || !isSafeSelector(selector)) continue;

      const tokens = parseDomainTokens(domainsPart);

      if (sep.isException) {
        if (tokens.positives.length === 0) continue;
        for (const h of tokens.positives) {
          let set = exByDomain.get(h);
          if (!set) {
            set = new Set();
            exByDomain.set(h, set);
          }
          if (set.size < perDomainCap) set.add(selector);
        }
        continue;
      }

      if (tokens.positives.length === 0 && tokens.negatives.length === 0) {
        if (generic.size < genericCap) generic.add(selector);
        continue;
      }

      if (tokens.positives.length === 0) {
        if (generic.size < genericCap) generic.add(selector);
      } else {
        for (const h of tokens.positives) {
          let set = byDomain.get(h);
          if (!set) {
            set = new Set();
            byDomain.set(h, set);
          }
          if (set.size < perDomainCap) set.add(selector);
        }
      }

      for (const h of tokens.negatives) {
        let set = exByDomain.get(h);
        if (!set) {
          set = new Set();
          exByDomain.set(h, set);
        }
        if (set.size < perDomainCap) set.add(selector);
      }
    }

    let domainCount = 0;
    const frozen = new Map<string, string[]>();
    for (const [k, v] of byDomain.entries()) {
      domainCount += v.size;
      frozen.set(k, Array.from(v));
    }

    return new CosmeticRules(
      Array.from(generic),
      frozen,
      exByDomain,
      generic.size,
      domainCount,
      byDomain.size
    );
  }
}
