import { createApiClient, qs } from '../src/api/client';
import { ApiProblem, toProblemInfo, NetworkError } from '../src/api/problem';

const json = (status: number, body: unknown, type = 'application/json') => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': type } });

describe('API client and problem handling', () => {
  it('sends bearer, Idempotency-Key and If-Match headers', async () => {
    const calls: [string, RequestInit][] = [];
    const c = createApiClient({ baseUrl: 'https://x', getAccessToken: async () => 'AT', refreshAccessToken: async () => null,
      fetchImpl: (async (u: string, i: RequestInit) => { calls.push([u, i]); return json(200, { ok: true }); }) as unknown as typeof fetch });
    await c.create('/a', { v: 1 }, 'key-1');
    await c.put('/b', { v: 2 }, 7);
    const h0 = calls[0]![1].headers as Record<string, string>;
    expect(h0.Authorization).toBe('Bearer AT');
    expect(h0['Idempotency-Key']).toBe('key-1');
    expect((calls[1]![1].headers as Record<string, string>)['If-Match']).toBe('7');
  });

  it('sends X-Device-Id (secure per-install id) and X-App-Version when known, and drops a malformed device id', async () => {
    const calls: RequestInit[] = [];
    let dev: string | null = null;
    const c = createApiClient({ baseUrl: '', getAccessToken: async () => 'AT', refreshAccessToken: async () => null, deviceId: () => dev, appVersion: '1.4.0',
      fetchImpl: (async (_u: string, i: RequestInit) => { calls.push(i); return json(200, {}); }) as unknown as typeof fetch });
    await c.get('/a');
    dev = '3f1c2d4e-0000-4000-8000-000000000001';
    await c.get('/b');
    dev = 'bad id with spaces';
    await c.get('/c');
    const h = (i: number) => calls[i]!.headers as Record<string, string>;
    expect(h(0)['X-Device-Id']).toBeUndefined();
    expect(h(0)['X-App-Version']).toBe('1.4.0');
    expect(h(1)['X-Device-Id']).toBe('3f1c2d4e-0000-4000-8000-000000000001');
    expect(h(2)['X-Device-Id']).toBeUndefined();
  });

  it('refreshes once on 401 and retries', async () => {
    let n = 0;
    const refresh = jest.fn(async () => 'NEW');
    const c = createApiClient({ baseUrl: '', getAccessToken: async () => 'OLD', refreshAccessToken: refresh,
      fetchImpl: (async (_u: string, i: RequestInit) => { n++; return (i.headers as Record<string, string>).Authorization === 'Bearer NEW' ? json(200, { ok: 1 }) : json(401, {}); }) as unknown as typeof fetch });
    await expect(c.get('/x')).resolves.toEqual({ ok: 1 });
    expect(refresh).toHaveBeenCalledTimes(1);
    expect(n).toBe(2);
  });

  it('maps RFC 9457 problems and reports 401/403', async () => {
    const onAuthFailure = jest.fn();
    const c = createApiClient({ baseUrl: '', getAccessToken: async () => 't', refreshAccessToken: async () => null, onAuthFailure,
      fetchImpl: (async () => json(403, { type: 'about:blank', title: 'Forbidden', status: 403, detail: 'role not permitted' }, 'application/problem+json')) as unknown as typeof fetch });
    const e = await c.get('/x').catch((x) => x);
    expect(e).toBeInstanceOf(ApiProblem);
    expect(toProblemInfo(e)).toMatchObject({ kind: 'forbidden', message: 'role not permitted', retryable: false });
    expect(onAuthFailure).toHaveBeenCalledWith(403, 'GET', '/x');
  });

  it('classifies conflict, precondition, validation field errors, server and network', () => {
    expect(toProblemInfo(new ApiProblem(409, { status: 409 })).kind).toBe('conflict');
    expect(toProblemInfo(new ApiProblem(412, { status: 412 })).kind).toBe('precondition_failed');
    const v = toProblemInfo(new ApiProblem(422, { status: 422, errors: [{ field: 'age', message: 'must be >= 0' }] } as never));
    expect(v).toMatchObject({ kind: 'validation', fieldErrors: { age: 'must be >= 0' } });
    expect(toProblemInfo(new ApiProblem(503, { status: 503 }))).toMatchObject({ kind: 'server', retryable: true });
    expect(toProblemInfo(new NetworkError())).toMatchObject({ kind: 'network', retryable: true });
  });

  it('wraps fetch failures as NetworkError and builds query strings', async () => {
    const c = createApiClient({ baseUrl: '', getAccessToken: async () => null, refreshAccessToken: async () => null,
      fetchImpl: (async () => { throw new TypeError('offline'); }) as unknown as typeof fetch });
    await expect(c.get('/x')).rejects.toBeInstanceOf(NetworkError);
    expect(qs({ a: 1, b: undefined, c: '', d: false, e: 'x y' })).toBe('?a=1&d=false&e=x%20y');
  });
});
