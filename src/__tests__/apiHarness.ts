import { describe, it, expect } from 'vitest';
import { createOpesApiClient, ApiProblem } from '../api/opesClient';
import { toProblemInfo } from '../api/apiCommon';

export type Call = { url: string; init: RequestInit };
export const BASE = 'https://api.test';

/** A mocked fetch that records every request and answers with the responder's status/body. */
export function mockClient(responder: (c: Call) => { status?: number; body?: unknown } = () => ({ body: {} })) {
  const calls: Call[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const c = { url, init };
    calls.push(c);
    const r = responder(c);
    const status = r.status ?? 200;
    return { ok: status >= 200 && status < 300, status, json: async () => r.body } as Response;
  }) as unknown as typeof fetch;
  const client = createOpesApiClient({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl });
  return { client, calls };
}

export const headers = (c: Call) => c.init.headers as Record<string, string>;

export interface Row<A> {
  name: string;
  call: (api: A) => Promise<unknown>;
  method: 'GET' | 'POST' | 'PUT';
  /** Path after the base URL, including the query string. */
  path: string;
  /** true: Idempotency-Key header must be present (creates). false: must be absent. */
  idem: boolean;
  body?: unknown;
  ifMatch?: string;
}

/** Table-driven assertions: URL, method, Authorization, Idempotency-Key presence, body; plus retry-key reuse and problem+json mapping. */
export function describeClient<A>(title: string, make: (client: ReturnType<typeof createOpesApiClient>) => A, rows: Row<A>[], opts: { idemRetry?: (api: A, key: string) => Promise<unknown>; idemPath?: string } = {}) {
  describe(`${title} client`, () => {
    for (const r of rows) {
      it(`${r.name}: ${r.method} ${r.path}`, async () => {
        const { client, calls } = mockClient(() => ({ body: r.method === 'GET' ? { items: [], nextCursor: null } : {} }));
        await r.call(make(client));
        expect(calls).toHaveLength(1);
        expect(calls[0].url).toBe(`${BASE}${r.path}`);
        expect(calls[0].init.method).toBe(r.method);
        expect(headers(calls[0]).Authorization).toBe('Bearer tok');
        if (r.idem) expect(headers(calls[0])['Idempotency-Key']).toMatch(/\S{8,}/);
        else expect(headers(calls[0])['Idempotency-Key']).toBeUndefined();
        if (r.ifMatch) expect(headers(calls[0])['If-Match']).toBe(r.ifMatch);
        if (r.body === undefined) expect(calls[0].init.body).toBeUndefined();
        else expect(JSON.parse(calls[0].init.body as string)).toEqual(r.body);
      });
    }

    it('creates generate a fresh Idempotency-Key per action and reuse an explicit key on retry', async () => {
      const createRows = rows.filter((r) => r.idem);
      expect(createRows.length).toBeGreaterThan(0);
      const { client, calls } = mockClient();
      const api = make(client);
      await createRows[0].call(api);
      await createRows[0].call(api);
      expect(headers(calls[0])['Idempotency-Key']).not.toBe(headers(calls[1])['Idempotency-Key']);
      if (opts.idemRetry) {
        await opts.idemRetry(api, 'retry-key');
        await opts.idemRetry(api, 'retry-key');
        expect(headers(calls[2])['Idempotency-Key']).toBe('retry-key');
        expect(headers(calls[3])['Idempotency-Key']).toBe('retry-key');
      }
    });

    it('maps an RFC 9457 problem to ApiProblem and a stable ProblemInfo (also 404 flag-off and network errors)', async () => {
      const { client } = mockClient(() => ({ status: 409, body: { title: 'CONFLICT', status: 409, detail: 'already booked' } }));
      const api = make(client);
      const first = rows[0];
      const err = await first.call(api).catch((e) => e);
      expect(err).toBeInstanceOf(ApiProblem);
      expect((err as ApiProblem).status).toBe(409);
      expect(toProblemInfo(err)).toMatchObject({ kind: 'conflict', status: 409, message: 'already booked', retryable: false });

      const off = mockClient(() => ({ status: 404, body: { title: 'NOT_FOUND', detail: 'module API not enabled for this tenant' } }));
      const e404 = await first.call(make(off.client)).catch((e) => e);
      expect(toProblemInfo(e404).kind).toBe('not_found');

      const down = createOpesApiClient({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl: (async () => { throw new TypeError('Failed to fetch'); }) as unknown as typeof fetch });
      const e = await first.call(make(down)).catch((x) => x);
      expect(toProblemInfo(e)).toMatchObject({ kind: 'network', status: 0, retryable: true });
    });
  });
}
