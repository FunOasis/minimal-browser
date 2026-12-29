/**
 * IndexedDB storage for blocklist host subscriptions and cosmetic filter lists.
 * Frees localStorage from 5 MB quota pressure and transparently migrates any
 * legacy localStorage entries on first read.
 */
import type { BlocklistEntry, CosmeticEntry } from './types';

const DB_NAME = 'minimal-browser-warehouse';
const DB_VERSION = 1;
const STORE_BLOCKLISTS = 'blocklists';
const STORE_COSMETICS = 'cosmetics';

const LEGACY_BLOCKLIST_PREFIX = 'mb_blocklist_data_';
const LEGACY_COSMETIC_PREFIX = 'mb_cosmetic_data_';

function hashKey(url: string): string {
  let h = 2166136261;
  for (let i = 0; i < url.length; i++) {
    h ^= url.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return (h >>> 0).toString(16);
}

function hasIndexedDb(): boolean {
  return typeof indexedDB !== 'undefined';
}

let dbPromise: Promise<IDBDatabase | null> | null = null;

function openDb(): Promise<IDBDatabase | null> {
  if (!hasIndexedDb()) return Promise.resolve(null);
  if (dbPromise) return dbPromise;

  dbPromise = new Promise((resolve) => {
    try {
      const req = indexedDB.open(DB_NAME, DB_VERSION);
      req.onupgradeneeded = () => {
        const db = req.result;
        if (!db.objectStoreNames.contains(STORE_BLOCKLISTS)) {
          db.createObjectStore(STORE_BLOCKLISTS, { keyPath: 'url' });
        }
        if (!db.objectStoreNames.contains(STORE_COSMETICS)) {
          db.createObjectStore(STORE_COSMETICS, { keyPath: 'url' });
        }
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => resolve(null);
      req.onblocked = () => resolve(null);
    } catch {
      resolve(null);
    }
  });
  return dbPromise;
}

function idbGet<T>(storeName: string, key: string): Promise<T | undefined> {
  return openDb().then((db) => {
    if (!db) return undefined;
    return new Promise((resolve) => {
      try {
        const tx = db.transaction(storeName, 'readonly');
        const req = tx.objectStore(storeName).get(key);
        req.onsuccess = () => resolve(req.result as T | undefined);
        req.onerror = () => resolve(undefined);
      } catch {
        resolve(undefined);
      }
    });
  });
}

function idbPut(storeName: string, value: unknown): Promise<boolean> {
  return openDb().then((db) => {
    if (!db) return false;
    return new Promise((resolve) => {
      try {
        const tx = db.transaction(storeName, 'readwrite');
        tx.objectStore(storeName).put(value);
        tx.oncomplete = () => resolve(true);
        tx.onerror = () => resolve(false);
        tx.onabort = () => resolve(false);
      } catch {
        resolve(false);
      }
    });
  });
}

function idbDelete(storeName: string, key: string): Promise<void> {
  return openDb().then((db) => {
    if (!db) return;
    return new Promise((resolve) => {
      try {
        const tx = db.transaction(storeName, 'readwrite');
        tx.objectStore(storeName).delete(key);
        tx.oncomplete = () => resolve();
        tx.onerror = () => resolve();
      } catch {
        resolve();
      }
    });
  });
}

function readLegacyBlocklist(url: string): string[] {
  try {
    const raw = localStorage.getItem(`${LEGACY_BLOCKLIST_PREFIX}${hashKey(url)}`);
    if (!raw) return [];
    return raw.split('\n').filter(Boolean);
  } catch {
    return [];
  }
}

function removeLegacyBlocklist(url: string): void {
  try {
    localStorage.removeItem(`${LEGACY_BLOCKLIST_PREFIX}${hashKey(url)}`);
  } catch {
    // ignore
  }
}

function readLegacyCosmetic(url: string): string {
  try {
    return localStorage.getItem(`${LEGACY_COSMETIC_PREFIX}${hashKey(url)}`) || '';
  } catch {
    return '';
  }
}

function removeLegacyCosmetic(url: string): void {
  try {
    localStorage.removeItem(`${LEGACY_COSMETIC_PREFIX}${hashKey(url)}`);
  } catch {
    // ignore
  }
}

export async function putWarehouseBlocklistHosts(url: string, hosts: string[]): Promise<boolean> {
  const savedInIdb = await idbPut(STORE_BLOCKLISTS, { url, hosts });
  if (savedInIdb) {
    removeLegacyBlocklist(url);
    return true;
  }
  try {
    localStorage.setItem(`${LEGACY_BLOCKLIST_PREFIX}${hashKey(url)}`, hosts.join('\n'));
    return true;
  } catch {
    return false;
  }
}

export async function getWarehouseBlocklistHosts(url: string): Promise<string[]> {
  const record = await idbGet<{ url: string; hosts: string[] }>(STORE_BLOCKLISTS, url);
  if (record && Array.isArray(record.hosts)) {
    return record.hosts;
  }
  const legacy = readLegacyBlocklist(url);
  if (legacy.length > 0) {
    const migrated = await idbPut(STORE_BLOCKLISTS, { url, hosts: legacy });
    if (migrated) removeLegacyBlocklist(url);
    return legacy;
  }
  return [];
}

export async function deleteWarehouseBlocklist(url: string): Promise<void> {
  await idbDelete(STORE_BLOCKLISTS, url);
  removeLegacyBlocklist(url);
}

export async function loadAllWarehouseHostsAsync(entries: BlocklistEntry[]): Promise<Set<string>> {
  const out = new Set<string>();
  const active = entries.filter((e) => e.ok);
  const lists = await Promise.all(active.map((e) => getWarehouseBlocklistHosts(e.url)));
  for (const hosts of lists) {
    for (const h of hosts) out.add(h);
  }
  return out;
}

export async function putWarehouseCosmeticRaw(url: string, text: string): Promise<boolean> {
  const savedInIdb = await idbPut(STORE_COSMETICS, { url, text });
  if (savedInIdb) {
    removeLegacyCosmetic(url);
    return true;
  }
  try {
    localStorage.setItem(`${LEGACY_COSMETIC_PREFIX}${hashKey(url)}`, text);
    return true;
  } catch {
    return false;
  }
}

export async function getWarehouseCosmeticRaw(url: string): Promise<string> {
  const record = await idbGet<{ url: string; text: string }>(STORE_COSMETICS, url);
  if (record && typeof record.text === 'string') {
    return record.text;
  }
  const legacy = readLegacyCosmetic(url);
  if (legacy) {
    const migrated = await idbPut(STORE_COSMETICS, { url, text: legacy });
    if (migrated) removeLegacyCosmetic(url);
    return legacy;
  }
  return '';
}

export async function deleteWarehouseCosmetic(url: string): Promise<void> {
  await idbDelete(STORE_COSMETICS, url);
  removeLegacyCosmetic(url);
}

export async function loadAllWarehouseCosmeticsAsync(entries: CosmeticEntry[]): Promise<string> {
  const active = entries.filter((e) => e.ok);
  const parts = await Promise.all(active.map((e) => getWarehouseCosmeticRaw(e.url)));
  return parts.filter(Boolean).join('\n');
}
