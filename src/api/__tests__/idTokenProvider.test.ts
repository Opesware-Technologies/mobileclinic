/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * D264-D266: ID-token seam. (a) mode not 'firebase' => no Authorization header even with a source; (b) firebase mode =>
 * `Authorization: Bearer <token>` fresh from the source on every request (no caching); (c) the token is never written to
 * local/session storage or logged, and a failing source sends no header instead of throwing.
 */
import { describe, it, expect, afterEach, vi } from 'vitest';
import { configureApiRuntime, getApiRuntime } from '../apiRuntime';
import { apiIdToken, setIdTokenSource, setApiAuthMode, getApiAuthMode } from '../apiCommon';

const BASE = 'https://api.test';
function install() {
  const auths: (string | undefined)[] = [];
  const fetchImpl = (async (_url: string, init: RequestInit) => {
    auths.push((init.headers as Record<string, string>).Authorization);
    return { ok: true, status: 200, json: async () => ({ items: [], nextCursor: null }) } as Response;
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: apiIdToken, fetchImpl, flagTtlMs: 0 });
  return auths;
}
const call = () => getApiRuntime()!.client.call('GET', '/api/v1/patient-access/patients');

afterEach(() => { configureApiRuntime(null); setIdTokenSource(null); setApiAuthMode(null); vi.restoreAllMocks(); window.localStorage.clear(); window.sessionStorage.clear(); });

describe('ID-token seam', () => {
  it('(a) default mode is none: no Authorization header even when a source exists', async () => {
    expect(getApiAuthMode()).toBe('none');
    const auths = install();
    setIdTokenSource(async () => 'synthetic.id.token');
    await call();
    expect(auths).toEqual([undefined]);
  });

  it('(b) firebase mode: Bearer token asked from the source on every request (no caching)', async () => {
    setApiAuthMode('firebase');
    const auths = install();
    let n = 0;
    const src = vi.fn(async () => `synthetic.token.${++n}`);
    setIdTokenSource(src);
    await call();
    await call();
    expect(auths).toEqual(['Bearer synthetic.token.1', 'Bearer synthetic.token.2']);
    expect(src).toHaveBeenCalledTimes(2);
  });

  it('(c) token never persisted or logged; failing or empty source => no header, no throw', async () => {
    setApiAuthMode('firebase');
    const logs = [vi.spyOn(console, 'log'), vi.spyOn(console, 'info'), vi.spyOn(console, 'warn'), vi.spyOn(console, 'error'), vi.spyOn(console, 'debug')];
    const auths = install();
    setIdTokenSource(async () => 'SECRET-SYNTHETIC-TOKEN');
    await call();
    const persisted = JSON.stringify({ ...window.localStorage }) + JSON.stringify({ ...window.sessionStorage });
    expect(persisted).not.toContain('SECRET-SYNTHETIC-TOKEN');
    for (const l of logs) expect(JSON.stringify(l.mock.calls)).not.toContain('SECRET-SYNTHETIC-TOKEN');
    setIdTokenSource(async () => { throw new Error('token refresh failed'); });
    await call();
    setIdTokenSource(async () => '');
    await call();
    setIdTokenSource(null);
    await call();
    expect(auths).toEqual(['Bearer SECRET-SYNTHETIC-TOKEN', undefined, undefined, undefined]);
  });
});
