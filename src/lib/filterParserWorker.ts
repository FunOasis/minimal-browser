/// <reference lib="webworker" />
import { parseSubscriptionList, type ParsedSubscriptionList } from './adBlocker';
import { CosmeticRules } from './cosmeticRules';

type WorkerRequest =
  | { id: number; type: 'parse-blocklist'; text: string }
  | { id: number; type: 'parse-cosmetic'; text: string };

type WorkerResponse =
  | { id: number; ok: true; kind: 'blocklist'; parsed: ParsedSubscriptionList }
  | { id: number; ok: true; kind: 'cosmetic'; totalCount: number }
  | { id: number; ok: false; error: string };

self.addEventListener('message', (event: MessageEvent<WorkerRequest>) => {
  const msg = event.data;
  try {
    if (msg.type === 'parse-blocklist') {
      const parsed = parseSubscriptionList(msg.text);
      const resp: WorkerResponse = { id: msg.id, ok: true, kind: 'blocklist', parsed };
      self.postMessage(resp);
    } else if (msg.type === 'parse-cosmetic') {
      const rules = CosmeticRules.parse(msg.text);
      const resp: WorkerResponse = { id: msg.id, ok: true, kind: 'cosmetic', totalCount: rules.totalCount };
      self.postMessage(resp);
    }
  } catch (err) {
    const resp: WorkerResponse = {
      id: msg.id,
      ok: false,
      error: err instanceof Error ? err.message : 'Parse error',
    };
    self.postMessage(resp);
  }
});
