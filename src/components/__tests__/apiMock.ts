/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Test helper: installs a mock API runtime. `routes` maps "METHOD /path-prefix" (longest prefix wins) to a handler returning {status, body}.
 */
import { configureApiRuntime } from '../../api/apiRuntime';

export const BASE = 'https://api.test';
export interface Req { url: string; path: string; method: string; headers: Record<string, string>; body?: any }
export type Handler = (r: Req) => { status: number; body: unknown };

export function installMockApi(flags: Record<string, boolean>, routes: Record<string, Handler>, flagsStatus = 200): Req[] {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const path = url.replace(BASE, '');
    const r: Req = { url, path, method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(flagsStatus, { flags });
    const key = Object.keys(routes).filter((k) => k.startsWith(`${r.method} `) && path.split('?')[0].startsWith(k.slice(r.method.length + 1))).sort((a, b) => b.length - a.length)[0];
    if (!key) return reply(404, { title: 'NOT_FOUND', detail: 'no mock route' });
    const out = routes[key](r);
    return reply(out.status, out.body);
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}

export const page = (items: unknown[]) => ({ status: 200, body: { items, nextCursor: null } });
export const problem = (status: number, detail: string) => ({ status, body: { title: 'ERR', status, detail } });
