import { isTransient, toProblemInfo } from '../api/problem';
import { stampBody, type QueuedKind, type WriteQueue } from './queue';

export type SubmitOutcome = { kind: 'sent'; result: unknown } | { kind: 'queued' };

/**
 * Sends a bedside write now when online; when offline (or the network/server fails transiently) it is queued with the
 * SAME Idempotency-Key and replayed later. Refusals (400/403/409/412/422) are thrown to the caller to show.
 */
export async function submitOrQueue(opts: {
  online: boolean; queue: WriteQueue; kind: QueuedKind; path: string; body: unknown; idempotencyKey: string; label: string;
  send: (path: string, body: unknown, key: string, extra?: { ifMatch?: number }) => Promise<unknown>;
  /** Clinical event time captured at the bedside (epoch ms) and the record it is about (eMAR task id). */
  eventAt?: number; refId?: string; now?: () => number;
  /** If-Match version kept with the queued write and sent on replay. */
  ifMatch?: number;
}): Promise<SubmitOutcome> {
  const now = opts.now ?? Date.now;
  const enqueue = async () => {
    await opts.queue.enqueue({ kind: opts.kind, path: opts.path, body: opts.body, idempotencyKey: opts.idempotencyKey, label: opts.label, eventAt: opts.eventAt, refId: opts.refId,
      ...(opts.ifMatch === undefined ? {} : { ifMatch: opts.ifMatch }) });
    return { kind: 'queued' } as const;
  };
  if (!opts.online) return enqueue();
  try {
    return { kind: 'sent', result: (opts.ifMatch === undefined
      ? await opts.send(opts.path, stampBody(opts.kind, opts.body, now(), false), opts.idempotencyKey)
      : await opts.send(opts.path, stampBody(opts.kind, opts.body, now(), false), opts.idempotencyKey, { ifMatch: opts.ifMatch })) };
  } catch (e) {
    if (isTransient(toProblemInfo(e))) return enqueue();
    throw e;
  }
}
