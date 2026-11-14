import { describe, it, expect } from 'vitest';
import { collectAll, iterateItems, newIdempotencyKey, qs, toProblemInfo } from '../api/apiCommon';
import { ApiProblem } from '../api/opesClient';

describe('apiCommon', () => {
  it('qs skips empty values but keeps false and 0', () => {
    expect(qs({ a: 'x y', b: undefined, c: null, d: '', e: false, f: 0 })).toBe('?a=x%20y&e=false&f=0');
    expect(qs({})).toBe('');
  });

  it('newIdempotencyKey is unique', () => {
    expect(newIdempotencyKey()).not.toBe(newIdempotencyKey());
  });

  it('iterates all pages following nextCursor and stops when it is null', async () => {
    const seen: (string | undefined)[] = [];
    const pages = [{ items: [1, 2], nextCursor: 'c1' }, { items: [3], nextCursor: 'c2' }, { items: [4], nextCursor: null }];
    const all = await collectAll(async (cursor) => { seen.push(cursor); return pages[seen.length - 1]; });
    expect(all).toEqual([1, 2, 3, 4]);
    expect(seen).toEqual([undefined, 'c1', 'c2']);
  });

  it('refuses to loop forever on a server that never ends the cursor', async () => {
    const it = iterateItems(async () => ({ items: [], nextCursor: 'again' }), 3);
    await expect(it.next()).rejects.toThrow(/did not finish/);
  });

  it('maps problem statuses to kinds and retryability', () => {
    const p = (status: number) => toProblemInfo(new ApiProblem(status, { status, detail: 'd' }));
    expect(p(401).kind).toBe('unauthorized');
    expect(p(403).kind).toBe('forbidden');
    expect(p(400).kind).toBe('validation');
    expect(p(412).kind).toBe('precondition_failed');
    expect(p(429)).toMatchObject({ kind: 'rate_limited', retryable: true });
    expect(p(503)).toMatchObject({ kind: 'server', retryable: true });
    expect(p(409).retryable).toBe(false);
    expect(toProblemInfo(new Error('boom'))).toMatchObject({ kind: 'unknown', message: 'boom' });
  });
});
