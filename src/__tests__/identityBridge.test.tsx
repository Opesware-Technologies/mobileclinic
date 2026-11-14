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
  it('is OFF unless explicitly firebase or exchange', () => {
    for (const v of [undefined, null, '', 'off', 'true', '1', 'keycloak', 'permit-all', 'firebase,exchange']) expect(parseIdentityBridgeMode(v)).toBe('off');
    expect(parseIdentityBridgeMode(' Firebase ')).toBe('firebase');
    expect(parseIdentityBridgeMode('exchange')).toBe('exchange');
  });
});

describe('option A (firebase): attach, refresh once on 401, visible failure', () => {
  function setup(responder: (c: Call, n: number) => Answer, tokens: (string | null)[] = ['fb-1', 'fb-2']) {
    const { impl, calls } = fakeFetch(responder);
    const refreshes: boolean[] = [];
    let i = 0;
    const bridge = createIdentityBridge({
      mode: 'firebase', baseUrl: BASE, fetchImpl: impl, now: () => 1000,
      getFirebaseToken: async (force) => { refreshes.push(force === true); if (force) i = Math.min(i + 1, tokens.length - 1); return tokens[i]; },
    });
    const client = createOpesApiClient({ baseUrl: BASE, getToken: bridge.getToken, fetchImpl: bridge.fetch });
    return { client, calls, refreshes, bridge };
  }

  it('sends the Firebase ID token as bearer and nothing that names a tenant', async () => {
    const { client, calls, refreshes } = setup(() => ({ body: { tenantId: 'ten_a', actorId: 'u', roles: ['clinician'], facilityIds: ['fac_1'], mfaVerified: false, permissions: [] } }));
    const me = await createIdentityApi(client).me();
    expect(me.facilityIds).toEqual(['fac_1']);
    expect(calls).toHaveLength(1);
    expect(auth(calls[0])).toBe('Bearer fb-1');
    expect(Object.keys(calls[0].init.headers as object).filter((h) => /tenant|facility|role/i.test(h))).toEqual([]);
    expect(refreshes).toEqual([false]);
    expect(getAuthProblem()).toBeNull();
  });

  it('401: refreshes the token ONCE and retries the same request (same Idempotency-Key); nothing is shown', async () => {
    const { client, calls, refreshes } = setup((_c, n) => (n === 1 ? UNAUTH : { status: 201, body: { userId: 'x' } }));
    await client.create('/api/v1/patient-access/patients', { a: 1 }, 'key-1');
    expect(calls).toHaveLength(2);
    expect(auth(calls[0])).toBe('Bearer fb-1');
    expect(auth(calls[1])).toBe('Bearer fb-2');
    expect((calls[1].init.headers as Record<string, string>)['Idempotency-Key']).toBe('key-1');
    expect(calls[1].init.body).toBe(calls[0].init.body);
    expect(refreshes).toEqual([false, true]);
    expect(getAuthProblem()).toBeNull();
  });

  it('401 twice: no loop, the error reaches the caller and the global banner says signed out', async () => {
    const { client, calls } = setup(() => UNAUTH);
    await expect(client.call('GET', '/api/v1/platform/identity/me')).rejects.toBeInstanceOf(ApiProblem);
    expect(calls).toHaveLength(2);
    expect(getAuthProblem()).toMatchObject({ status: 401, path: '/api/v1/platform/identity/me' });
    render(<ApiAuthBanner />);
    expect(screen.getByRole('alert').textContent).toContain('Signed out');
  });

  it('403 (no membership / disabled / role) is never retried and is shown', async () => {
    const { client, calls } = setup(() => NO_ACCESS);
    await expect(client.call('GET', '/api/v1/platform/identity/me')).rejects.toMatchObject({ status: 403 });
    expect(calls).toHaveLength(1);
    expect(getAuthProblem()).toMatchObject({ status: 403 });
    render(<ApiAuthBanner />);
    expect(screen.getByRole('alert').textContent).toContain('403');
  });

  it('no Firebase session: no bearer is sent, no retry storm', async () => {
    const none = setup(() => UNAUTH, [null]);
    await expect(none.client.call('GET', '/x')).rejects.toMatchObject({ status: 401 });
    expect(none.calls).toHaveLength(1);
    expect(auth(none.calls[0])).toBeUndefined();
  });

  it('a failing token getter never rejects the request pipeline', async () => {
    const { impl, calls } = fakeFetch(() => ({ body: {} }));
    const bridge = createIdentityBridge({ mode: 'firebase', baseUrl: BASE, fetchImpl: impl, getFirebaseToken: async () => { throw new Error('offline'); } });
    expect(await bridge.getToken()).toBeNull();
    expect(calls).toHaveLength(0);
  });
});

describe('option B (exchange)', () => {
  function setup(api: (c: Call) => Answer, exchange: (n: number) => Answer = (n) => ({ body: { accessToken: `at-${n}`, tokenType: 'Bearer', expiresIn: 300 } })) {
    let t = 0;
    let exchanges = 0;
    const { impl, calls } = fakeFetch((c) => (c.url.endsWith(TOKEN_EXCHANGE_PATH) ? exchange(++exchanges) : api(c)));
    const bridge = createIdentityBridge({ mode: 'exchange', baseUrl: BASE, fetchImpl: impl, now: () => t, getFirebaseToken: async () => 'fb-token' });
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

  it('a malformed exchange answer yields no token', async () => {
    const s = setup(() => UNAUTH, () => ({ body: { accessToken: 'x', expiresIn: -1 } }));
    expect(await s.bridge.getToken()).toBeNull();
  });
});
