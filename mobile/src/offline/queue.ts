/**
 * Offline write queue for bedside writes (triage/vitals, eMAR administration). Each item keeps the Idempotency-Key it
 * was created with, so replaying after a lost response never creates a duplicate on the server. The queue is stored
 * per signed-in user (subject) so a shared device never replays one nurse's work under another nurse's token.
 */
import { isTransient, toProblemInfo } from '../api/problem';

export type QueuedKind = 'triage' | 'emar_administer' | 'emar_not_given' | 'emar_offline_review' | 'message_send' | 'worklist_complete';
/** pending -> sent (removed) | failed (refused; needs the user) -> pending (retry) | resolved (confirmed + reason; kept in "needs review"). */
export type QueuedStatus = 'pending' | 'failed' | 'resolved';
export type Resolution = 'documented_elsewhere' | 'not_given' | 'entered_in_error' | 'other';
export const RESOLUTIONS: readonly Resolution[] = ['documented_elsewhere', 'not_given', 'entered_in_error', 'other'];
/** eMAR writes carry the bedside event time and get the device clock stamped at each send (server measures skew). */
const CLINICAL_TIMED: ReadonlySet<QueuedKind> = new Set(['emar_administer', 'emar_not_given']);
export const OFFLINE_REVIEW_PATH = '/api/v1/orders-medication/emar/offline-reviews';

export interface QueuedWrite {
  id: string;
  kind: QueuedKind;
  path: string;
  body: unknown;
  idempotencyKey: string;
  /** Short non-clinical label for the sync list (e.g. "Vitals · ticket A12"). */
  label: string;
  createdAt: number;
  /** Clinical event time captured on the device (givenAt / recordedAt), epoch ms. Never replaced by the sync time. */
  eventAt?: number;
  /** Optimistic version sent as If-Match on replay (worklist_complete). The server answers an already-done item idempotently. */
  ifMatch?: number;
  /** The record the write is about (eMAR task id): used to hide a queued dose from "due" so it cannot be given twice. */
  refId?: string;
  attempts: number;
  status: QueuedStatus;
  /** Server message when status = failed (needs the user's attention; never retried automatically). */
  error?: string;
  errorStatus?: number;
  /** status = resolved: what the nurse confirmed happened instead; the supervisor is notified via an emar_offline_review item. */
  resolution?: Resolution;
  resolutionNote?: string;
  resolvedAt?: number;
  /** emar_offline_review items: id of the refused item they report. */
  reviewOf?: string;
}

/** Device-clock stamp added to an eMAR body at send time. recordedOffline = replayed from the queue. */
export function stampBody(kind: QueuedKind, body: unknown, nowMs: number, recordedOffline: boolean): unknown {
  if (!CLINICAL_TIMED.has(kind) || !body || typeof body !== 'object') return body;
  return { ...(body as Record<string, unknown>), deviceSentAt: new Date(nowMs).toISOString(), recordedOffline };
}

/**
 * eMAR offline double check (W1): a queued high-alert dose carries the witness PIN inside the encrypted queue (the queue's storage is encrypted with the
 * device data key). It is sent once; on success the item is deleted, and when the server refuses it the PIN is wiped here so it never lingers.
 */
export function wipeSecrets(body: unknown): unknown {
  if (!body || typeof body !== 'object') return body;
  const b = body as Record<string, unknown>;
  const w = b.offlineWitness as Record<string, unknown> | undefined;
  if (!w || typeof w !== 'object') return body;
  return { ...b, offlineWitness: { ...w, pin: null, pinWiped: true } };
}

export function heldTaskIds(list: readonly QueuedWrite[]): ReadonlySet<string> {
  return new Set(list.filter((i) => i.refId && CLINICAL_TIMED.has(i.kind) && !(i.status === 'resolved' && (i.resolution === 'not_given' || i.resolution === 'entered_in_error'))).map((i) => i.refId!));
}

/** 409/412 on replay: the server state changed (dose already decided by someone else / stale version). Shown on a resolution screen. */
export const isConflict = (i: QueuedWrite) => i.status === 'failed' && (i.errorStatus === 409 || i.errorStatus === 412);

export interface KeyValueStorage {
  getItem(key: string): Promise<string | null>;
  setItem(key: string, value: string): Promise<void>;
  removeItem(key: string): Promise<void>;
}

export type Sender = (path: string, body: unknown, idempotencyKey: string, extra?: { ifMatch?: number }) => Promise<unknown>;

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
    /** Refused items the nurse resolved: never silently dropped; kept until the supervisor report has been sent and the nurse dismisses them. */
    needsReview: (): readonly QueuedWrite[] => items.filter((i) => i.status === 'resolved'),
    subscribe(fn: () => void) { listeners.add(fn); return () => { listeners.delete(fn); }; },

    async enqueue(w: Omit<QueuedWrite, 'id' | 'createdAt' | 'attempts' | 'status'>): Promise<QueuedWrite> {
      if (!owner) throw new Error('No signed-in user: cannot queue a write');
      const item: QueuedWrite = { ...w, id: `${now()}-${Math.random().toString(36).slice(2, 8)}`, createdAt: now(), attempts: 0, status: 'pending' };
      items = [...items, item];
      await persist();
      emit();
      return item;
    },

    /**
     * Resolves a REFUSED item. Requires an explicit resolution (and a note for "other"); the item stays in the needs-review list and a report to the
     * supervisor (emar_offline_review) is queued with its own Idempotency-Key. Pending items cannot be resolved - they are still going to be sent.
     */
    async resolve(id: string, resolution: Resolution, note: string | undefined, reviewKey: string) {
      const item = items.find((i) => i.id === id);
      if (!item || item.status !== 'failed') throw new Error('Only a refused item can be resolved');
      if (!RESOLUTIONS.includes(resolution)) throw new Error('A resolution is required');
      if (resolution === 'other' && !note?.trim()) throw new Error('A note is required');
      const at = now();
      items = items.map((i) => (i.id === id ? { ...i, status: 'resolved' as const, resolution, resolutionNote: note?.trim() || undefined, resolvedAt: at } : i));
      if (item.kind !== 'emar_offline_review') {
        const review: QueuedWrite = {
          id: `${at}-${Math.random().toString(36).slice(2, 8)}`, kind: 'emar_offline_review', path: OFFLINE_REVIEW_PATH, idempotencyKey: reviewKey, label: item.label,
          createdAt: at, attempts: 0, status: 'pending', reviewOf: item.id, refId: item.refId,
          body: { taskId: item.refId ?? null, writeKind: item.kind, idempotencyKey: item.idempotencyKey, errorStatus: item.errorStatus ?? null, errorDetail: item.error ?? null,
            resolution, note: note?.trim() || null, eventAt: item.eventAt ? new Date(item.eventAt).toISOString() : null },
        };
        items = [...items, review];
      }
      await persist();
      emit();
    },

    /** Removes a resolved item from the needs-review list - only once its supervisor report has been sent. */
    async dismissReviewed(id: string) {
      const item = items.find((i) => i.id === id);
      if (!item || item.status !== 'resolved') throw new Error('Only a resolved item can be dismissed');
      if (items.some((i) => i.reviewOf === id)) throw new Error('The supervisor report has not been sent yet');
      items = items.filter((i) => i.id !== id);
      await persist();
      emit();
    },

    /**
     * eMAR task ids with a write on this device the server has not accepted: pending, refused, or resolved as documented elsewhere / other. These are not
     * "due" any more, so the dose cannot be given twice. Resolved as not given / entered in error releases the task.
     */
    heldTaskIds(): ReadonlySet<string> { return heldTaskIds(items); },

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
    /** True while a replay is sending (OTA restarts wait for it). */
    isReplaying: () => replaying !== null,

    replay(send: Sender): Promise<ReplayResult> {
      if (replaying) return replaying;
      replaying = (async () => {
        let sent = 0;
        let failed = 0;
        let stoppedBy: ReplayResult['stoppedBy'];
        for (const item of [...items]) {
          if (item.status !== 'pending') continue;
          try {
            const replayBody = stampBody(item.kind, item.body, now(), true);
            await (item.ifMatch === undefined ? send(item.path, replayBody, item.idempotencyKey) : send(item.path, replayBody, item.idempotencyKey, { ifMatch: item.ifMatch }));
            items = items.filter((i) => i.id !== item.id);
            sent++;
          } catch (e) {
            const info = toProblemInfo(e);
            if (info.kind === 'unauthorized') { stoppedBy = 'auth'; bump(item.id); break; }
            if (isTransient(info)) { stoppedBy = info.kind === 'network' ? 'offline' : 'server'; bump(item.id); break; }
            items = items.map((i) => (i.id === item.id ? { ...i, body: wipeSecrets(i.body), attempts: i.attempts + 1, status: 'failed' as const, error: info.message, errorStatus: info.status } : i));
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
