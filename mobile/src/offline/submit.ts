import { isTransient, toProblemInfo } from '../api/problem';
import type { QueuedKind, WriteQueue } from './queue';

export type SubmitOutcome = { kind: 'sent'; result: unknown } | { kind: 'queued' };

/**
 * Sends a bedside write now when online; when offline (or the network/server fails transiently) it is queued with the
 * SAME Idempotency-Key and replayed later. Refusals (400/403/409/412/422) are thrown to the caller to show.
 */
export async function submitOrQueue(opts: {
  online: boolean; queue: WriteQueue; kind: QueuedKind; path: string; body: unknown; idempotencyKey: string; label: string;
  send: (path: string, body: unknown, key: string) => Promise<unknown>;
}): Promise<SubmitOutcome> {
  const enqueue = async () => {
    await opts.queue.enqueue({ kind: opts.kind, path: opts.path, body: opts.body, idempotencyKey: opts.idempotencyKey, label: opts.label });
    return { kind: 'queued' } as const;
  };
  if (!opts.online) return enqueue();
  try {
    return { kind: 'sent', result: await opts.send(opts.path, opts.body, opts.idempotencyKey) };
  } catch (e) {
    if (isTransient(toProblemInfo(e))) return enqueue();
    throw e;
  }
}
