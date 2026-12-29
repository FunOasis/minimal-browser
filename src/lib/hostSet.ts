/**
 * Compact immutable set of hashed reversed hostnames.
 * Direct TypeScript port of Android HostSet.kt using 64-bit FNV-1a hashes
 * stored in a sorted BigUint64Array for O(log n) binary-search matching.
 */
const FNV_OFFSET = 0xcbf29ce484222325n;
const FNV_PRIME = 0x100000001b3n;
const MASK_64 = 0xffffffffffffffffn;
const DOT_CODE = BigInt('.'.charCodeAt(0));

function fnv1a64(s: string): bigint {
  let h = FNV_OFFSET;
  for (let i = 0; i < s.length; i++) {
    h = ((h ^ BigInt(s.charCodeAt(i))) * FNV_PRIME) & MASK_64;
  }
  return h;
}

function reverseHost(host: string): string {
  if (!host) return host;
  const parts = host.split('.');
  if (parts.length === 1) return parts[0];
  let out = '';
  for (let i = parts.length - 1; i >= 0; i--) {
    if (i !== parts.length - 1) out += '.';
    out += parts[i];
  }
  return out;
}

export class HostSet {
  static readonly EMPTY = new HostSet(new BigUint64Array(0));

  private readonly hashes: BigUint64Array;

  private constructor(hashes: BigUint64Array) {
    this.hashes = hashes;
  }

  get size(): number {
    return this.hashes.length;
  }

  matches(host: string): boolean {
    const n = host.length;
    if (this.hashes.length === 0 || n === 0) return false;

    const lower = host.toLowerCase();
    let h = FNV_OFFSET;
    let labelEnd = n;
    let firstLabel = true;

    while (labelEnd > 0) {
      let labelStart = labelEnd;
      while (labelStart > 0 && lower.charCodeAt(labelStart - 1) !== 46) {
        labelStart--;
      }

      if (!firstLabel) {
        h = ((h ^ DOT_CODE) * FNV_PRIME) & MASK_64;
      }

      for (let i = labelStart; i < labelEnd; i++) {
        h = ((h ^ BigInt(lower.charCodeAt(i))) * FNV_PRIME) & MASK_64;
      }

      if (this.containsHash(h)) return true;

      firstLabel = false;
      labelEnd = labelStart - 1;
    }
    return false;
  }

  private containsHash(target: bigint): boolean {
    let lo = 0;
    let hi = this.hashes.length - 1;
    while (lo <= hi) {
      const mid = (lo + hi) >>> 1;
      const val = this.hashes[mid];
      if (val === target) return true;
      if (val < target) lo = mid + 1;
      else hi = mid - 1;
    }
    return false;
  }

  static from(hosts: Iterable<string>): HostSet {
    const raw: bigint[] = [];
    for (const host of hosts) {
      const cleaned = host.trim().toLowerCase();
      if (!cleaned) continue;
      raw.push(fnv1a64(reverseHost(cleaned)));
    }
    if (raw.length === 0) return HostSet.EMPTY;
    raw.sort((a, b) => (a < b ? -1 : a > b ? 1 : 0));

    let write = 0;
    for (let read = 0; read < raw.length; read++) {
      if (read === 0 || raw[read] !== raw[read - 1]) {
        raw[write++] = raw[read];
      }
    }
    const arr = new BigUint64Array(write);
    for (let i = 0; i < write; i++) {
      arr[i] = raw[i];
    }
    return new HostSet(arr);
  }
}
