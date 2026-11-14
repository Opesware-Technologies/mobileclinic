import { describe, it, expect, afterEach } from 'vitest';
import React from 'react';
import { render, screen } from '@testing-library/react';
import { createIdentityBridge, parseIdentityBridgeMode, TOKEN_EXCHANGE_PATH } from '../api/identityBridge';
import { createOpesApiClient, ApiProblem } from '../api/opesClient';
import { createIdentityApi } from '../api/identityApi';
import { getAuthProblem, clearAuthProblem } from '../api/authState';
import { ApiAuthBanner } from '../components/ApiAuthBanner';
import { BASE } from './apiHarness';

type Call = { url: string; init: RequestInit };
type Answer = { status?: number; body?: unknown };

/** Fake fetch with real Response objects. No network. */
function fakeFetch(responder: (c: Call, n: number) => Answer) {
  const calls: Call[] = [];
  const impl = (async (url: string, init: RequestInit) => {
    const c = { url: String(url), init };
    calls.push(c);
    const r = responder(c, calls.length);
    return new Response(JSON.stringify(r.body ?? {}), { status: r.status ?? 200, headers: { 'Content-Type': 'application/json' } });
  }) as unknown as typeof fetch;
  return { impl, calls };
}
const auth = (c: Call) => (c.init.headers as Record<string, string>).Authorization;
const UNAUTH = { status: 401, body: { title: 'UNAUTHENTICATED', status: 401, detail: 'invalid or expired token' } };
const NO_ACCESS = { status: 403, body: { title: 'FORBIDDEN', status: 403, detail: 'this account has no access' } };

afterEach(() => clearAuthProblem());

describe('identity bridge flag', () => {
  it('is OFF unless explicitly exchange (sending the Firebase token itself is the D264 seam, not this module)', () => {
    for (const v of [undefined, null, '', 'off', 'true', '1', 'firebase', 'keycloak', 'permit-all', 'firebase,exchange']) expect(parseIdentityBridgeMode(v)).toBe('off');
    expect(parseIdentityBridgeMode(' Exchange ')).toBe('exchange');
  });
});

describe('typed identity client', () => {
  it('who-am-I and login roles: paths, methods, no tenant in the request', async () => {
    const { impl, calls } = fakeFetch((c) => (c.url.endsWith('/me') ? { body: { tenantId: 'ten_a', actorId: 'u', roles: ['clinician'], facilityIds: ['fac_1'], mfaVerified: false, permissions: [] } }
      : { body: { subjectId: 'uid 1', roles: ['clinician'], version: 2 } }));
    const api = createIdentityApi(createOpesApiClient({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl: impl }));
    expect((await api.me()).facilityIds).toEqual(['fac_1']);
    await api.getLoginRoles('uid 1');
    await api.setLoginRoles('uid 1', { roles: ['clinician'], version: 1, reason: 'nurse' });
    expect(calls.map((c) => `${c.init.method} ${c.url.slice(BASE.length)}`)).toEqual([
      'GET /api/v1/platform/identity/me', 'GET /api/v1/platform/user-memberships/uid%201/login-roles', 'PUT /api/v1/platform/user-memberships/uid%201/login-roles']);
    expect(JSON.parse(String(calls[2].init.body))).toEqual({ roles: ['clinician'], version: 1, reason: 'nurse' });
    for (const c of calls) expect(Object.keys(c.init.headers as object).filter((h) => /tenant|facility|role/i.test(h))).toEqual([]);
  });
});

describe('option B (exchange)', () => {
  function setup(api: (c: Call) => Answer, exchange: (n: number) => Answer = (n) => ({ body: { accessToken: `at-${n}`, tokenType: 'Bearer', expiresIn: 300 } })) {
    let t = 0;
    let exchanges = 0;
    const { impl, calls } = fakeFetch((c) => (c.url.endsWith(TOKEN_EXCHANGE_PATH) ? exchange(++exchanges) : api(c)));
    const bridge = createIdentityBridge({ baseUrl: BASE, fetchImpl: impl, now: () => t, getFirebaseToken: async () => 'fb-token' });
    const client = createOpesApiClient({ baseUrl: BASE, getToken: bridge.getToken, fetchImpl: bridge.fetch });
    const apiCalls = () => calls.filter((c) => !c.url.endsWith(TOKEN_EXCHANGE_PATH));
    const exchangeCalls = () => calls.filter((c) => c.url.endsWith(TOKEN_EXCHANGE_PATH));
    return { client, bridge, apiCalls, exchangeCalls, advance: (ms: number) => { t += ms; } };
  }

  it('exchanges once, caches in memory, renews before expiry, never sends the Firebase token to the API', async () => {
    const s = setup(() => ({ body: {} }));
    await Promise.all([s.client.call('GET', '/a'), s.client.call('GET', '/b')]);
    await s.client.call('GET', '/c');
    expect(s.exchangeCalls()).toHaveLength(1);
    expect(JSON.parse(String(s.exchangeCalls()[0].init.body))).toEqual({ subjectToken: 'fb-token' });
    expect(auth(s.exchangeCalls()[0])).toBeUndefined();
    expect(s.apiCalls().map(auth)).toEqual(['Bearer at-1', 'Bearer at-1', 'Bearer at-1']);
    s.advance(271_000); // inside the 30 s renewal window of a 300 s token
    await s.client.call('GET', '/d');
    expect(s.exchangeCalls()).toHaveLength(2);
    expect(auth(s.apiCalls()[3])).toBe('Bearer at-2');
    expect(JSON.stringify(s.apiCalls().map((c) => c.init))).not.toContain('fb-token');
  });

  it('401 on the API (stale membership version): exchanges again once and retries', async () => {
    let n = 0;
    const s = setup(() => (++n === 1 ? UNAUTH : { body: {} }));
    await s.client.call('GET', '/a');
    expect(s.exchangeCalls()).toHaveLength(2);
    expect(s.apiCalls().map(auth)).toEqual(['Bearer at-1', 'Bearer at-2']);
    expect(getAuthProblem()).toBeNull();
  });

  it('exchange refused with 403: no bearer, the refusal is shown; reset() drops the cached token', async () => {
    const s = setup(() => UNAUTH, () => NO_ACCESS);
    expect(await s.bridge.getToken()).toBeNull();
    expect(getAuthProblem()).toMatchObject({ status: 403, method: 'POST', path: TOKEN_EXCHANGE_PATH });
    expect(s.apiCalls()).toHaveLength(0);
    const ok = setup(() => ({ body: {} }));
    await ok.client.call('GET', '/a');
    ok.bridge.reset();
    await ok.client.call('GET', '/b');
    expect(ok.exchangeCalls()).toHaveLength(2);
  });

  it('a malformed exchange answer, or a failing Firebase SDK, yields no token and never rejects', async () => {
    const s = setup(() => UNAUTH, () => ({ body: { accessToken: 'x', expiresIn: -1 } }));
    expect(await s.bridge.getToken()).toBeNull();
    const { impl, calls } = fakeFetch(() => ({ body: {} }));
    const offline = createIdentityBridge({ baseUrl: BASE, fetchImpl: impl, getFirebaseToken: async () => { throw new Error('offline'); } });
    expect(await offline.getToken()).toBeNull();
    expect(calls).toHaveLength(0);
  });

  it('a 401 that survives the retry reaches the caller and the global banner says signed out; a 403 is never retried', async () => {
    const s = setup(() => UNAUTH);
    await expect(s.client.call('GET', '/api/v1/platform/identity/me')).rejects.toBeInstanceOf(ApiProblem);
    expect(s.apiCalls()).toHaveLength(2);
    expect(getAuthProblem()).toMatchObject({ status: 401, path: '/api/v1/platform/identity/me' });
    render(<ApiAuthBanner />);
    expect(screen.getByRole('alert').textContent).toContain('Signed out');
    clearAuthProblem();
    const f = setup(() => NO_ACCESS);
    await expect(f.client.call('GET', '/x')).rejects.toMatchObject({ status: 403 });
    expect(f.apiCalls()).toHaveLength(1);
    expect(getAuthProblem()).toMatchObject({ status: 403 });
  });
});
