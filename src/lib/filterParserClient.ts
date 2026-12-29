import { parseSubscriptionList, type ParsedSubscriptionList } from './adBlocker';
import { CosmeticRules } from './cosmeticRules';

let workerInstance: Worker | null = null;
let workerFailed = false;
let nextId = 1;
const pending = new Map<
  number,
  {
    resolve: (val: unknown) => void;
    reject: (err: Error) => void;
  }
>();

function getWorker(): Worker | null {
  if (workerFailed || typeof Worker === 'undefined') return null;
  if (workerInstance) return workerInstance;
  try {
    workerInstance = new Worker(new URL('./filterParserWorker.ts', import.meta.url), {
      type: 'module',
    });
    workerInstance.addEventListener('message', (event: MessageEvent) => {
      const data = event.data;
      if (!data || typeof data.id !== 'number') return;
      const entry = pending.get(data.id);
      if (!entry) return;
      pending.delete(data.id);
      if (data.ok) entry.resolve(data);
      else entry.reject(new Error(data.error || 'Worker parse failed'));
    });
    workerInstance.addEventListener('error', () => {
      workerFailed = true;
      workerInstance?.terminate();
      workerInstance = null;
      pending.forEach((p) => p.reject(new Error('Worker unavailable')));
      pending.clear();
    });
    return workerInstance;
  } catch {
    workerFailed = true;
    return null;
  }
}

export async function parseBlocklistOffThread(text: string): Promise<ParsedSubscriptionList> {
  const w = getWorker();
  if (!w) {
    return parseSubscriptionList(text);
  }
  const id = nextId++;
  try {
    const resp = (await new Promise<unknown>((resolve, reject) => {
      pending.set(id, { resolve, reject });
      w.postMessage({ id, type: 'parse-blocklist', text });
    })) as { parsed: ParsedSubscriptionList };
    return resp.parsed;
  } catch {
    return parseSubscriptionList(text);
  }
}

export async function parseCosmeticCountOffThread(text: string): Promise<number> {
  const w = getWorker();
  if (!w) {
    return CosmeticRules.parse(text).totalCount;
  }
  const id = nextId++;
  try {
    const resp = (await new Promise<unknown>((resolve, reject) => {
      pending.set(id, { resolve, reject });
      w.postMessage({ id, type: 'parse-cosmetic', text });
    })) as { totalCount: number };
    return resp.totalCount;
  } catch {
    return CosmeticRules.parse(text).totalCount;
  }
}
