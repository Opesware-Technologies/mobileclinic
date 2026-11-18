/**
 * Test harness for the platform wiring panels: mocked fetch that records requests; flags come from /platform/api-flags.
 */
import { configureApiRuntime } from '../../api/apiRuntime';

export const BASE = 'https://api.test';
export interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
export type Responder = (r: Req) => { status: number; body: unknown } | undefined;

export function installApi(flagsOn: string[], responder: Responder): Req[] {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    const out = responder(r) ?? { status: 200, body: {} };
    return reply(out.status, out.body);
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
export const noModuleRequests = (reqs: Req[]) => reqs.filter((r) => !r.path.startsWith('/api/v1/platform/api-flags'));
export const reset = () => configureApiRuntime(null);
