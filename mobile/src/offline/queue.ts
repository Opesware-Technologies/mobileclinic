/**
 * Offline write queue for bedside writes (triage/vitals, eMAR administration). Each item keeps the Idempotency-Key it
 * was created with, so replaying after a lost response never creates a duplicate on the server. The queue is stored
 * per signed-in user (subject) so a shared device never replays one nurse's work under another nurse's token.
 */
import { isTransient, toProblemInfo } from '../api/problem';

export type QueuedKind = 'triage' | 'emar_administer';
export type QueuedStatus = 'pending' | 'failed';

export interface QueuedWrite {
  id: string;
  kind: QueuedKind;
  path: string;
  body: unknown;
  idempotencyKey: string;
  /** Short non-clinical label for the sync list (e.g. "Vitals · ticket A12"). */
  label: string;
  createdAt: number;
  attempts: number;
  status: QueuedStatus;
  /** Server message when status = failed (needs the user's attention; never retried automatically). */
  error?: string;
  errorStatus?: number;
}

export interface KeyValueStorage {
  getItem(key: string): Promise<string | null>;
  setItem(key: string, value: string): Promise<void>;
  removeItem(key: string): Promise<void>;
}

export type Sender = (path: string, body: unknown, idempotencyKey: string) => Promise<unknown>;

export interface ReplayResult { sent: number; failed: number; remaining: number; stoppedBy?: 'offline' | 'auth' | 'server' }

export function createWriteQueue(storage: KeyValueStorage, now: () => number = Date.now) {
  let owner: string | null = null;
  let items: QueuedWrite[] = [];
  let replaying: Promise<ReplayResult> | null = null;
  const listeners = new Set<() => void>();
  const keyOf = (sub: string) => `mb.queue.${sub}`;

  const emit = () => listeners.forEach((l) => l());
  async function persist() {
    if (!owner) return;
    if (items.length === 0) await storage.removeItem(keyOf(owner));
    else await storage.setItem(keyOf(owner), JSON.stringify(items));
  }

  return {
    /** Loads the queue of this user (call after sign-in / unlock); null detaches (lock, sign-out). */
    async setOwner(sub: string | null) {
      owner = sub;
      items = [];
      if (sub) {
        try { items = JSON.parse((await storage.getItem(keyOf(sub))) ?? '[]') as QueuedWrite[]; } catch { items = []; }
      }
      emit();
    },
    list: (): readonly QueuedWrite[] => items,
    pendingCount: () => items.filter((i) => i.status === 'pending').length,
    failedCount: () => items.filter((i) => i.status === 'failed').length,
    subscribe(fn: () => void) { listeners.add(fn); return () => { listeners.delete(fn); }; },

    async enqueue(w: Omit<QueuedWrite, 'id' | 'createdAt' | 'attempts' | 'status'>): Promise<QueuedWrite> {
      if (!owner) throw new Error('No signed-in user: cannot queue a write');
      const item: QueuedWrite = { ...w, id: `${now()}-${Math.random().toString(36).slice(2, 8)}`, createdAt: now(), attempts: 0, status: 'pending' };
      items = [...items, item];
      await persist();
      emit();
      return item;
    },

    async discard(id: string) {
      items = items.filter((i) => i.id !== id);
      await persist();
      emit();
    },

    /** Moves a failed item back to pending (same Idempotency-Key) after the user fixed the cause. */
    async retry(id: string) {
      items = items.map((i) => (i.id === id ? { ...i, status: 'pending' as const, error: undefined, errorStatus: undefined } : i));
      await persist();
      emit();
    },

    /**
     * Sends pending items oldest first. Transient failures (offline, 5xx, 429) stop the run and keep the item pending;
     * 401 stops the run (needs a fresh sign-in); any other refusal (400/403/409/412/422) marks just that item failed.
     */
    replay(send: Sender): Promise<ReplayResult> {
      if (replaying) return replaying;
      replaying = (async () => {
        let sent = 0;
        let failed = 0;
        let stoppedBy: ReplayResult['stoppedBy'];
        for (const item of [...items]) {
          if (item.status !== 'pending') continue;
          try {
            await send(item.path, item.body, item.idempotencyKey);
            items = items.filter((i) => i.id !== item.id);
            sent++;
          } catch (e) {
            const info = toProblemInfo(e);
            if (info.kind === 'unauthorized') { stoppedBy = 'auth'; bump(item.id); break; }
            if (isTransient(info)) { stoppedBy = info.kind === 'network' ? 'offline' : 'server'; bump(item.id); break; }
            items = items.map((i) => (i.id === item.id ? { ...i, attempts: i.attempts + 1, status: 'failed' as const, error: info.message, errorStatus: info.status } : i));
            failed++;
          }
          await persist();
          emit();
        }
        await persist();
        emit();
        return { sent, failed, remaining: items.filter((i) => i.status === 'pending').length, stoppedBy };
      })().finally(() => { replaying = null; });
      return replaying;

      function bump(id: string) { items = items.map((i) => (i.id === id ? { ...i, attempts: i.attempts + 1 } : i)); }
    },
  };
}
export type WriteQueue = ReturnType<typeof createWriteQueue>;
