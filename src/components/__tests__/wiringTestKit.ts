/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mocked-fetch harness shared by the server-backed panel tests. Flags come from /platform/api-flags; every other request is recorded and answered by `route`.
 */
import { configureApiRuntime } from '../../api/apiRuntime';

export const BASE = 'https://api.test';
export interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
export type Reply = { status: number; body: unknown };
export type Route = (r: Req) => Reply | undefined;

export function installApi(flagsOn: string[], route: Route = () => undefined): Req[] {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (x: Reply) => ({ ok: x.status < 300, status: x.status, json: async () => x.body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply({ status: 200, body: { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) } });
    return reply(route(r) ?? { status: 200, body: { items: [] } });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
export const uninstallApi = () => configureApiRuntime(null);
export const apiCalls = (reqs: Req[]) => reqs.filter((r) => !r.path.startsWith('/api/v1/platform/api-flags'));
