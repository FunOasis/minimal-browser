import { normalizeHostInput } from './scoring';
import type { VaultCredential } from './types';

/**
 * Passphrase-protected Web Crypto AES-256-GCM password vault.
 * Uses PBKDF2-SHA256 (210,000 iterations, random 16-byte salt) to derive a
 * non-extractable AES-256-GCM key held strictly in memory while unlocked.
 */
const VAULT_V2_KEY = 'mb_secure_vault_v2';
const LEGACY_VAULT_DATA_KEY = 'mb_secure_vault_data_v1';
const LEGACY_VAULT_MASTER_KEY = 'mb_secure_vault_key_v1';

const PBKDF2_ITERATIONS = 210_000;
const SALT_BYTES = 16;
const IV_BYTES = 12;

export type VaultStatus = 'unavailable' | 'setup' | 'locked' | 'unlocked';

interface VaultEnvelopeV2 {
  version: 2;
  salt: string;
  iterations: number;
  iv: string;
  ct: string;
}

interface LegacyPayload {
  iv: string;
  ct: string;
}

function bytesToBase64(bytes: Uint8Array): string {
  let s = '';
  for (let i = 0; i < bytes.length; i++) s += String.fromCharCode(bytes[i]);
  return btoa(s);
}

function base64ToBytes(b64: string): Uint8Array {
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

function toArrayBuffer(bytes: Uint8Array): ArrayBuffer {
  const copy = new ArrayBuffer(bytes.byteLength);
  new Uint8Array(copy).set(bytes);
  return copy;
}

function isCryptoAvailable(): boolean {
  return typeof window !== 'undefined' && Boolean(window.crypto?.subtle);
}

async function deriveKey(
  passphrase: string,
  salt: Uint8Array,
  iterations: number
): Promise<CryptoKey> {
  const passBytes = new TextEncoder().encode(passphrase);
  const keyMaterial = await crypto.subtle.importKey(
    'raw',
    toArrayBuffer(passBytes),
    'PBKDF2',
    false,
    ['deriveKey']
  );
  return crypto.subtle.deriveKey(
    {
      name: 'PBKDF2',
      salt: toArrayBuffer(salt),
      iterations,
      hash: 'SHA-256',
    },
    keyMaterial,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt', 'decrypt']
  );
}

function readEnvelopeV2(): VaultEnvelopeV2 | null {
  try {
    const raw = localStorage.getItem(VAULT_V2_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<VaultEnvelopeV2>;
    if (
      parsed.version !== 2 ||
      typeof parsed.salt !== 'string' ||
      typeof parsed.iv !== 'string' ||
      typeof parsed.ct !== 'string' ||
      typeof parsed.iterations !== 'number' ||
      parsed.iterations < 10_000
    ) {
      return null;
    }
    return parsed as VaultEnvelopeV2;
  } catch {
    return null;
  }
}

async function writeEnvelopeV2(
  key: CryptoKey,
  salt: Uint8Array,
  iterations: number,
  creds: VaultCredential[]
): Promise<void> {
  const iv = crypto.getRandomValues(new Uint8Array(IV_BYTES));
  const data = new TextEncoder().encode(JSON.stringify(creds));
  const ct = await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv: toArrayBuffer(iv) },
    key,
    toArrayBuffer(data)
  );
  const envelope: VaultEnvelopeV2 = {
    version: 2,
    salt: bytesToBase64(salt),
    iterations,
    iv: bytesToBase64(iv),
    ct: bytesToBase64(new Uint8Array(ct)),
  };
  localStorage.setItem(VAULT_V2_KEY, JSON.stringify(envelope));
}

async function decryptEnvelopeV2(
  key: CryptoKey,
  envelope: VaultEnvelopeV2
): Promise<VaultCredential[]> {
  const iv = base64ToBytes(envelope.iv);
  const ct = base64ToBytes(envelope.ct);
  const plain = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: toArrayBuffer(iv) },
    key,
    toArrayBuffer(ct)
  );
  const text = new TextDecoder().decode(plain);
  const parsed = JSON.parse(text);
  return Array.isArray(parsed) ? (parsed as VaultCredential[]) : [];
}

function hasLegacyVaultStorage(): boolean {
  try {
    return Boolean(
      localStorage.getItem(LEGACY_VAULT_DATA_KEY) &&
        localStorage.getItem(LEGACY_VAULT_MASTER_KEY)
    );
  } catch {
    return false;
  }
}

async function tryDecryptLegacyVault(): Promise<VaultCredential[]> {
  try {
    const rawKey = localStorage.getItem(LEGACY_VAULT_MASTER_KEY);
    const rawData = localStorage.getItem(LEGACY_VAULT_DATA_KEY);
    if (!rawKey || !rawData) return [];

    const keyBytes = base64ToBytes(rawKey);
    const legacyKey = await crypto.subtle.importKey(
      'raw',
      toArrayBuffer(keyBytes),
      { name: 'AES-GCM' },
      false,
      ['decrypt']
    );
    const payload = JSON.parse(rawData) as LegacyPayload;
    const iv = base64ToBytes(payload.iv);
    const ct = base64ToBytes(payload.ct);
    const plain = await crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: toArrayBuffer(iv) },
      legacyKey,
      toArrayBuffer(ct)
    );
    const parsed = JSON.parse(new TextDecoder().decode(plain));
    return Array.isArray(parsed) ? (parsed as VaultCredential[]) : [];
  } catch {
    return [];
  }
}

function clearLegacyStorage(): void {
  try {
    localStorage.removeItem(LEGACY_VAULT_DATA_KEY);
    localStorage.removeItem(LEGACY_VAULT_MASTER_KEY);
  } catch {
    // Ignore storage cleanup errors
  }
}

export class VaultStore {
  private _status: VaultStatus = 'unavailable';
  private _hasLegacyData = false;
  private key: CryptoKey | null = null;
  private salt: Uint8Array | null = null;
  private iterations: number = PBKDF2_ITERATIONS;
  private cache: VaultCredential[] = [];

  get status(): VaultStatus {
    return this._status;
  }

  get isAvailable(): boolean {
    return this._status !== 'unavailable';
  }

  get isUnlocked(): boolean {
    return this._status === 'unlocked' && this.key !== null;
  }

  get hasLegacyData(): boolean {
    return this._hasLegacyData;
  }

  async init(): Promise<VaultStatus> {
    if (!isCryptoAvailable()) {
      this._status = 'unavailable';
      this._hasLegacyData = false;
      this.key = null;
      this.salt = null;
      this.cache = [];
      return this._status;
    }

    const env = readEnvelopeV2();
    if (env) {
      this._status = 'locked';
      this._hasLegacyData = false;
    } else {
      this._status = 'setup';
      this._hasLegacyData = hasLegacyVaultStorage();
    }
    this.key = null;
    this.salt = null;
    this.cache = [];
    return this._status;
  }

  async setup(passphrase: string): Promise<boolean> {
    if (!isCryptoAvailable()) {
      this._status = 'unavailable';
      return false;
    }
    if (passphrase.length < 8) {
      return false;
    }

    const migrated = this._hasLegacyData ? await tryDecryptLegacyVault() : [];
    const salt = crypto.getRandomValues(new Uint8Array(SALT_BYTES));
    const key = await deriveKey(passphrase, salt, PBKDF2_ITERATIONS);
    await writeEnvelopeV2(key, salt, PBKDF2_ITERATIONS, migrated);
    clearLegacyStorage();

    this.key = key;
    this.salt = salt;
    this.iterations = PBKDF2_ITERATIONS;
    this.cache = migrated;
    this._hasLegacyData = false;
    this._status = 'unlocked';
    return true;
  }

  async unlock(passphrase: string): Promise<boolean> {
    if (!isCryptoAvailable()) {
      this._status = 'unavailable';
      return false;
    }
    const env = readEnvelopeV2();
    if (!env) {
      this._status = 'setup';
      return false;
    }
    if (!passphrase) return false;

    try {
      const salt = base64ToBytes(env.salt);
      const key = await deriveKey(passphrase, salt, env.iterations);
      const creds = await decryptEnvelopeV2(key, env);
      this.key = key;
      this.salt = salt;
      this.iterations = env.iterations;
      this.cache = creds;
      this._status = 'unlocked';
      return true;
    } catch {
      // Leave encrypted data untouched on wrong passphrase
      return false;
    }
  }

  lock(): void {
    if (this._status === 'unavailable' || this._status === 'setup') return;
    this.key = null;
    this.salt = null;
    this.cache = [];
    this._status = readEnvelopeV2() ? 'locked' : 'setup';
  }

  reset(): void {
    try {
      localStorage.removeItem(VAULT_V2_KEY);
    } catch {
      // Ignore storage errors
    }
    clearLegacyStorage();
    this.key = null;
    this.salt = null;
    this.cache = [];
    this._hasLegacyData = false;
    this._status = isCryptoAvailable() ? 'setup' : 'unavailable';
  }

  listAll(): VaultCredential[] {
    if (!this.isUnlocked) return [];
    return [...this.cache].sort(
      (a, b) => a.host.localeCompare(b.host) || a.username.localeCompare(b.username)
    );
  }

  accountsForHost(host: string): VaultCredential[] {
    if (!this.isUnlocked) return [];
    const h = normalizeHostInput(host);
    if (!h) return [];
    const alt = h.startsWith('www.') ? h.slice(4) : `www.${h}`;
    return this.cache.filter((c) => c.host === h || c.host === alt);
  }

  async save(host: string, username: string, password: string): Promise<void> {
    if (!this.isUnlocked || !this.key || !this.salt) return;
    const h = normalizeHostInput(host);
    const u = username.trim();
    if (!h || !u) return;
    const filtered = this.cache.filter((c) => !(c.host === h && c.username === u));
    const next = [{ host: h, username: u, password }, ...filtered];
    await writeEnvelopeV2(this.key, this.salt, this.iterations, next);
    this.cache = next;
  }

  async remove(host: string, username: string): Promise<void> {
    if (!this.isUnlocked || !this.key || !this.salt) return;
    const h = normalizeHostInput(host);
    const u = username.trim();
    const next = this.cache.filter((c) => !(c.host === h && c.username === u));
    await writeEnvelopeV2(this.key, this.salt, this.iterations, next);
    this.cache = next;
  }

  async clear(): Promise<void> {
    if (!this.isUnlocked || !this.key || !this.salt) return;
    await writeEnvelopeV2(this.key, this.salt, this.iterations, []);
    this.cache = [];
  }
}

export const vaultStore = new VaultStore();
