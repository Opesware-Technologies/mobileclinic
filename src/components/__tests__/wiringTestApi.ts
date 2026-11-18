import { configureApiRuntime } from '../../api/apiRuntime';

export const BASE = 'https://api.test';
export interface Req { path: string; method: string; body?: any; headers: Record<string, string> }
/** Mock API: flags ON for the listed modules; handlers keyed "METHOD /path-prefix" return a body or { status, body }. Synthetic data only. */
export function installApi(flags: string[], handlers: Record<string, (r: Req) => unknown> = {}) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const path = url.replace(BASE, '');
    const r: Req = { path, method: init.method ?? 'GET', body: init.body ? JSON.parse(String(init.body)) : undefined, headers: (init.headers ?? {}) as Record<string, string> };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flags.map((m) => [m, true])) });
    const key = Object.keys(handlers).find((k) => { const [m, p] = k.split(' '); return m === r.method && path.split('?')[0] === p; });
    if (key) { const out = handlers[key](r) as any; return out && typeof out === 'object' && typeof out.status === 'number' && 'body' in out ? reply(out.status, out.body) : reply(200, out); }
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
export const off = () => configureApiRuntime(null);
