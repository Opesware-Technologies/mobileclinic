import { ApiProblem, NetworkError } from '../src/api/problem';
import { freshness } from '../src/offline/freshness';
import { createWriteQueue, heldTaskIds, isConflict, OFFLINE_REVIEW_PATH, stampBody } from '../src/offline/queue';
import { submitOrQueue } from '../src/offline/submit';
import { memoryKv } from '../test-utils/helpers';

const GIVEN = Date.parse('2030-01-01T08:05:00Z');
const dose = { kind: 'emar_administer' as const, path: '/emar/t1/administer', body: { patientId: 'p1', givenAt: new Date(GIVEN).toISOString() }, label: 'Synthetic drug 5 mg', eventAt: GIVEN, refId: 't1' };

async function queueWith(now: () => number) {
  const q = createWriteQueue(memoryKv(), now);
  await q.setOwner('nurse-a');
  return q;
}

describe('C-05 clinical event time', () => {
  it('keeps the bedside givenAt and stamps the device clock + recordedOffline at replay', async () => {
    let clock = GIVEN;
    const q = await queueWith(() => clock);
    await q.enqueue({ ...dose, idempotencyKey: 'k1' });
    clock = GIVEN + 4 * 3600_000;   // synced 4h later
    const send = jest.fn(async () => ({}));
    await q.replay(send);
    expect(send).toHaveBeenCalledWith('/emar/t1/administer', { patientId: 'p1', givenAt: '2030-01-01T08:05:00.000Z', deviceSentAt: '2030-01-01T12:05:00.000Z', recordedOffline: true }, 'k1');
  });

  it('online submits are stamped recordedOffline=false; offline ones keep eventAt/refId in the queue', async () => {
    const q = await queueWith(() => GIVEN);
    const send = jest.fn(async (_p: string, _b: unknown, _k: string) => 'ok');
    await submitOrQueue({ ...dose, online: true, queue: q, idempotencyKey: 'a', send, now: () => GIVEN });
    expect(send.mock.calls[0]![1]).toMatchObject({ givenAt: '2030-01-01T08:05:00.000Z', recordedOffline: false, deviceSentAt: '2030-01-01T08:05:00.000Z' });
    await submitOrQueue({ ...dose, online: false, queue: q, idempotencyKey: 'b', send });
    expect(q.list()[0]).toMatchObject({ eventAt: GIVEN, refId: 't1', status: 'pending' });
  });

  it('reopens a queued administration with its original key and leaves a conflicting edit available for review', async () => {
    const storage = memoryKv();
    const original = '58c2f75b-4af8-4c51-96cc-266934141802';
    const amended = 'c25ccd9b-e23b-4544-9a40-d6d0ab741761';
    const body = { ...dose.body, doseValue: 5, doseUnit: 'mg' };
    const first = createWriteQueue(storage, () => GIVEN);
    await first.setOwner('nurse-a');
    await submitOrQueue({ ...dose, body, online: true, queue: first, idempotencyKey: original,
      send: async () => { throw new NetworkError(); }, now: () => GIVEN });

    const restored = createWriteQueue(storage, () => GIVEN + 30_000);
    await restored.setOwner('nurse-a');
    const receipt = jest.fn(async () => ({ id: 't1', status: 'given' }));
    await restored.replay(receipt);
    expect(receipt).toHaveBeenCalledWith(dose.path, { ...body, recordedOffline: true, deviceSentAt: new Date(GIVEN + 30_000).toISOString() }, original);
    expect(restored.list()).toHaveLength(0);

    await restored.enqueue({ ...dose, body: { ...body, doseValue: 2 }, idempotencyKey: amended });
    await restored.replay(async () => { throw new ApiProblem(409, { status: 409, detail: 'reconcile the medication record' }); });
    expect(restored.list()).toHaveLength(1);
    expect(restored.list()[0]).toMatchObject({ idempotencyKey: amended, refId: 't1', status: 'failed', errorStatus: 409, body: { doseValue: 2 } });
  });

  it('does not touch non-clinical bodies', () => {
    expect(stampBody('triage', { a: 1 }, 0, true)).toEqual({ a: 1 });
  });
});

describe('C-06 refused items are never silently discarded', () => {
  it('requires a resolution (and a note for other), keeps the item for review and queues a supervisor report', async () => {
    const q = await queueWith(() => GIVEN);
    await q.enqueue({ ...dose, idempotencyKey: 'k1' });
    await q.replay(async () => { throw new ApiProblem(422, { status: 422, detail: 'offline record is older than the maximum offline age' }); });
    const item = q.list()[0]!;
    expect(item.status).toBe('failed');
    expect('discard' in q).toBe(false);
    await expect(q.resolve(item.id, 'other', '  ', 'r1')).rejects.toThrow('note');
    await expect(q.resolve(item.id, 'bogus' as never, undefined, 'r1')).rejects.toThrow();
    await q.resolve(item.id, 'documented_elsewhere', 'paper MAR', 'r1');
    expect(q.needsReview()).toHaveLength(1);
    const report = q.list().find((i) => i.kind === 'emar_offline_review')!;
    expect(report).toMatchObject({ path: OFFLINE_REVIEW_PATH, idempotencyKey: 'r1', reviewOf: item.id, status: 'pending' });
    expect(report.body).toMatchObject({ taskId: 't1', writeKind: 'emar_administer', idempotencyKey: 'k1', errorStatus: 422, resolution: 'documented_elsewhere', eventAt: '2030-01-01T08:05:00.000Z' });
    await expect(q.dismissReviewed(item.id)).rejects.toThrow('supervisor');
    const send = jest.fn(async () => ({}));
    await q.replay(send);
    expect(send).toHaveBeenCalledWith(OFFLINE_REVIEW_PATH, report.body, 'r1');
    await q.dismissReviewed(item.id);
    expect(q.list()).toHaveLength(0);
  });

  it('a pending item cannot be resolved', async () => {
    const q = await queueWith(() => GIVEN);
    const i = await q.enqueue({ ...dose, idempotencyKey: 'k1' });
    await expect(q.resolve(i.id, 'not_given', undefined, 'r')).rejects.toThrow();
  });

  it('queued doses are held out of "due" until accepted; not-given / entered-in-error resolutions release them', async () => {
    const q = await queueWith(() => GIVEN);
    await q.enqueue({ ...dose, idempotencyKey: 'k1' });
    await q.enqueue({ ...dose, kind: 'emar_not_given', path: '/emar/t2/not-given', refId: 't2', idempotencyKey: 'k2' });
    expect([...q.heldTaskIds()].sort()).toEqual(['t1', 't2']);
    await q.replay(async (p) => { if (p === dose.path) throw new ApiProblem(409, { status: 409, detail: 'task is already given' }); return {}; });
    const failed = q.list().find((i) => i.status === 'failed')!;
    expect(isConflict(failed)).toBe(true);
    expect([...q.heldTaskIds()]).toEqual(['t1']);   // refused, unresolved: still not due
    await q.resolve(failed.id, 'entered_in_error', undefined, 'r');
    expect(q.heldTaskIds().size).toBe(0);
    expect(heldTaskIds([{ ...failed, status: 'resolved', resolution: 'documented_elsewhere' }]).has('t1')).toBe(true);
  });
});

describe('C-08 not-given is offline-safe', () => {
  it('queues with its own Idempotency-Key, recordedAt, and replays the same key after a network loss', async () => {
    const q = await queueWith(() => GIVEN);
    const body = { reasonCode: 'patient_refused', note: null, recordedAt: new Date(GIVEN).toISOString() };
    const r = await submitOrQueue({ online: true, queue: q, kind: 'emar_not_given', path: '/emar/t9/not-given', body, idempotencyKey: 'ng1', label: 'Not given', eventAt: GIVEN, refId: 't9',
      send: async () => { throw new NetworkError(); } });
    expect(r.kind).toBe('queued');
    const send = jest.fn(async () => ({}));
    await q.replay(send);
    expect(send).toHaveBeenCalledWith('/emar/t9/not-given', expect.objectContaining({ reasonCode: 'patient_refused', recordedAt: body.recordedAt, recordedOffline: true }), 'ng1');
    expect(body).not.toHaveProperty('status');   // the server derives the status from the reason
  });
});

describe('C-17 freshness', () => {
  const at = new Date(2030, 0, 1, 9, 7).getTime();
  it('labels hh:mm and is fresh when online and recent', () => {
    expect(freshness(at, at + 60_000, true, 5)).toMatchObject({ label: '09:07', stale: false, reason: null });
  });
  it('is stale when offline or older than N minutes', () => {
    expect(freshness(at, at + 60_000, false, 5)).toMatchObject({ stale: true, reason: 'offline' });
    expect(freshness(at, at + 6 * 60_000, true, 5)).toMatchObject({ stale: true, reason: 'old', ageMinutes: 6 });
  });
  it('nothing to show before the first load', () => { expect(freshness(0, at, true)).toBeNull(); });
});
