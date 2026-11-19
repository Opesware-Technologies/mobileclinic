import { ApiProblem, NetworkError } from '../src/api/problem';
import { createWriteQueue } from '../src/offline/queue';
import { submitOrQueue } from '../src/offline/submit';
import { memoryKv } from '../test-utils/helpers';

const base = { kind: 'triage' as const, path: '/p', body: { a: 1 }, label: 'Vitals' };

describe('offline write queue', () => {
  it('persists per user and replays with the original Idempotency-Key', async () => {
    const kv = memoryKv();
    const q = createWriteQueue(kv);
    await q.setOwner('nurse-a');
    await q.enqueue({ ...base, idempotencyKey: 'k1' });
    expect(kv.m.has('mb.queue.nurse-a')).toBe(true);
    const q2 = createWriteQueue(kv);
    await q2.setOwner('nurse-a');
    expect(q2.pendingCount()).toBe(1);
    const send = jest.fn(async () => ({}));
    const r = await q2.replay(send);
    expect(send).toHaveBeenCalledWith('/p', { a: 1 }, 'k1');
    expect(r).toMatchObject({ sent: 1, remaining: 0 });
    expect(kv.m.has('mb.queue.nurse-a')).toBe(false);
  });

  it('never shows or replays another user’s queue (shared device)', async () => {
    const kv = memoryKv();
    const q = createWriteQueue(kv);
    await q.setOwner('nurse-a');
    await q.enqueue({ ...base, idempotencyKey: 'k1' });
    await q.setOwner('nurse-b');
    expect(q.list()).toHaveLength(0);
    await expect(q.setOwner(null).then(() => q.enqueue({ ...base, idempotencyKey: 'k2' }))).rejects.toThrow();
  });

  it('stops on network errors and keeps the item pending', async () => {
    const q = createWriteQueue(memoryKv());
    await q.setOwner('u');
    await q.enqueue({ ...base, idempotencyKey: 'k1' });
    await q.enqueue({ ...base, idempotencyKey: 'k2' });
    const send = jest.fn(async () => { throw new NetworkError(); });
    const r = await q.replay(send);
    expect(send).toHaveBeenCalledTimes(1);
    expect(r).toMatchObject({ sent: 0, remaining: 2, stoppedBy: 'offline' });
  });

  it('marks refused writes (409/412/422) failed with the server message and continues', async () => {
    const q = createWriteQueue(memoryKv());
    await q.setOwner('u');
    await q.enqueue({ ...base, idempotencyKey: 'k1' });
    await q.enqueue({ ...base, idempotencyKey: 'k2' });
    const send = jest.fn()
      .mockRejectedValueOnce(new ApiProblem(409, { status: 409, title: 'Conflict', detail: 'dose already given' }))
      .mockResolvedValueOnce({});
    const r = await q.replay(send);
    expect(r).toMatchObject({ sent: 1, failed: 1 });
    expect(q.list()[0]).toMatchObject({ status: 'failed', error: 'dose already given', errorStatus: 409 });
    await q.retry(q.list()[0]!.id);
    expect(q.pendingCount()).toBe(1);
  });

  it('stops on 401 so a fresh sign-in can replay', async () => {
    const q = createWriteQueue(memoryKv());
    await q.setOwner('u');
    await q.enqueue({ ...base, idempotencyKey: 'k1' });
    const r = await q.replay(async () => { throw new ApiProblem(401, { status: 401 }); });
    expect(r.stoppedBy).toBe('auth');
    expect(q.pendingCount()).toBe(1);
  });

  it('submitOrQueue sends online, queues offline or on transient errors, throws refusals', async () => {
    const q = createWriteQueue(memoryKv());
    await q.setOwner('u');
    const ok = await submitOrQueue({ ...base, online: true, queue: q, idempotencyKey: 'a', send: async () => 'done' });
    expect(ok).toEqual({ kind: 'sent', result: 'done' });
    expect((await submitOrQueue({ ...base, online: false, queue: q, idempotencyKey: 'b', send: async () => 'x' })).kind).toBe('queued');
    expect((await submitOrQueue({ ...base, online: true, queue: q, idempotencyKey: 'c', send: async () => { throw new ApiProblem(503, { status: 503 }); } })).kind).toBe('queued');
    expect(q.list().map((i) => i.idempotencyKey)).toEqual(['b', 'c']);
    await expect(submitOrQueue({ ...base, online: true, queue: q, idempotencyKey: 'd', send: async () => { throw new ApiProblem(422, { status: 422 }); } })).rejects.toBeInstanceOf(ApiProblem);
  });
});
