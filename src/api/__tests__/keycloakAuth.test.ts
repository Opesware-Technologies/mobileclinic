/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Keycloak OIDC client against a MOCKED provider (no network): PKCE S256, state/nonce checks, memory-only tokens, single-flight
 * refresh, expiry handling, logout, silent restore, and the 'keycloak' API auth mode through the ID-token seam.
 */
import { describe, it, expect, afterEach } from 'vitest';
import { createKeycloakClient, decodeJwtPayload, type KeycloakConfig } from '../keycloakAuth';
import { apiIdToken, setApiAuthMode, setIdTokenSource } from '../apiCommon';

const ISS = 'https://idp.test/realms/opes';
const cfg: KeycloakConfig = { issuer: ISS, clientId: 'opes-web', redirectUri: 'https://app.test/' };
const enc = (o: object) => btoa(JSON.stringify(o)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const jwt = (c: object) => `${enc({ alg: 'RS256' })}.${enc(c)}.sig`;

function mockProvider(opts: { refreshError?: string; noIdToken?: boolean } = {}) {
  const calls: { url: string; body: URLSearchParams | null }[] = [];
  let n = 0, nonce = '';
  const fetchImpl = (async (url: string, init?: RequestInit) => {
    const body = init?.body ? new URLSearchParams(String(init.body)) : null;
    calls.push({ url, body });
    const json = (status: number, o: object) => ({ ok: status < 400, status, json: async () => o }) as Response;
    if (url.endsWith('/.well-known/openid-configuration')) return json(200, { issuer: ISS, authorization_endpoint: `${ISS}/protocol/openid-connect/auth`, token_endpoint: `${ISS}/protocol/openid-connect/token`, end_session_endpoint: `${ISS}/protocol/openid-connect/logout` });
    if (body?.get('grant_type') === 'refresh_token' && opts.refreshError) return json(400, { error: opts.refreshError });
    n++;
    return json(200, {
      access_token: jwt({ sub: 'u1', name: 'Dr A', email: 'a@x.invalid', realm_access: { roles: ['clinician'] }, tenant_id: 't1', amr: ['pwd', 'otp'], n }),
      refresh_token: `r${n}`, id_token: opts.noIdToken ? undefined : jwt({ iss: ISS, aud: 'opes-web', nonce, sub: 'u1' }), expires_in: 300, refresh_expires_in: 1800,
    });
  }) as unknown as typeof fetch;
  return { fetchImpl, calls, setNonce: (v: string) => { nonce = v; } };
}

function setup(opts: { refreshError?: string; noIdToken?: boolean } = {}) {
  const p = mockProvider(opts);
  const store = new Map<string, string>();
  const storage = { getItem: (k: string) => store.get(k) ?? null, setItem: (k: string, v: string) => { store.set(k, v); }, removeItem: (k: string) => { store.delete(k); } };
  const redirects: string[] = [];
  let t = 1_000_000, expired = 0;
  const c = createKeycloakClient(cfg, { fetchImpl: p.fetchImpl, storage, redirect: (u) => redirects.push(u), now: () => t, onSessionExpired: () => { expired++; } });
  const signIn = async () => {
    await c.login();
    const u = new URL(redirects.at(-1)!);
    p.setNonce(store.get('opes.kc.nonce')!);
    const res = await c.handleRedirect(`https://app.test/?code=abc&state=${u.searchParams.get('state')}`);
    return { res, u };
  };
  return { c, p, store, redirects, signIn, advance: (ms: number) => { t += ms; }, expired: () => expired };
}

afterEach(() => { setApiAuthMode(null); setIdTokenSource(null); window.localStorage.clear(); });

describe('Keycloak OIDC client (mocked provider)', () => {
  it('login redirects with PKCE S256, state, nonce, client opes-web and no prompt=none', async () => {
    const s = setup();
    await s.c.login();
    const u = new URL(s.redirects[0]);
    expect(u.origin + u.pathname).toBe(`${ISS}/protocol/openid-connect/auth`);
    expect(u.searchParams.get('client_id')).toBe('opes-web');
    expect(u.searchParams.get('response_type')).toBe('code');
    expect(u.searchParams.get('code_challenge_method')).toBe('S256');
    expect(u.searchParams.get('code_challenge')).toMatch(/^[A-Za-z0-9_-]{43}$/);
    expect(u.searchParams.get('prompt')).toBeNull();
    // the challenge is the SHA-256 of the stored verifier
    const v = s.store.get('opes.kc.verifier')!;
    const d = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(v)));
    expect(u.searchParams.get('code_challenge')).toBe(btoa(String.fromCharCode(...d)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, ''));
  });

  it('code exchange sends the verifier, keeps tokens in memory only and exposes mfa/tenant/roles', async () => {
    const s = setup();
    const { res } = await s.signIn();
    expect(res).toEqual({ handled: true });
    const tok = s.p.calls.find((x) => x.body?.get('grant_type') === 'authorization_code')!.body!;
    expect(tok.get('code_verifier')).toBeTruthy();
    expect(tok.get('client_id')).toBe('opes-web');
    expect(await s.c.getAccessToken()).toMatch(/\./);
    expect(s.c.session()).toMatchObject({ subject: 'u1', tenantId: 't1', roles: ['clinician'], mfaVerified: true });
    for (const store of [window.localStorage, window.sessionStorage]) for (let i = 0; i < store.length; i++) expect(store.getItem(store.key(i)!)).not.toMatch(/\.sig|r\d/);
    expect([...s.store.entries()].some(([, v]) => v.includes('.sig'))).toBe(false); // verifier/state/nonce are cleared, no token stored
    expect(s.store.has('opes.kc.verifier')).toBe(false);
  });

  it('rejects a wrong state and a wrong nonce', async () => {
    const s = setup();
    await s.c.login();
    expect((await s.c.handleRedirect('https://app.test/?code=abc&state=evil')).error).toBe('state_mismatch');
    expect(s.c.isSignedIn()).toBe(false);
    await s.c.login();
    const st = new URL(s.redirects.at(-1)!).searchParams.get('state');
    s.p.setNonce('someone-elses-nonce');
    expect((await s.c.handleRedirect(`https://app.test/?code=abc&state=${st}`)).error).toBe('id_token_invalid');
    expect(s.c.isSignedIn()).toBe(false);
  });

  it('refuses a code exchange that returns no ID token (nonce cannot be checked)', async () => {
    const s = setup({ noIdToken: true });
    const { res } = await s.signIn();
    expect(res.error).toBe('id_token_invalid');
    expect(s.c.isSignedIn()).toBe(false);
  });

  it('refreshes once (single flight) when close to expiry, rotating the refresh token', async () => {
    const s = setup();
    await s.signIn();
    const first = await s.c.getAccessToken();
    s.advance(280_000);
    const [a, b] = await Promise.all([s.c.getAccessToken(), s.c.getAccessToken()]);
    expect(a).toBe(b);
    expect(a).not.toBe(first);
    expect(s.p.calls.filter((x) => x.body?.get('grant_type') === 'refresh_token')).toHaveLength(1);
    expect(s.p.calls.find((x) => x.body?.get('grant_type') === 'refresh_token')!.body!.get('refresh_token')).toBe('r1');
  });

  it('a revoked or expired SSO session ends the local session and fires the expiry callback', async () => {
    const s = setup({ refreshError: 'invalid_grant' });
    await s.signIn();
    s.advance(280_000);
    expect(await s.c.getAccessToken()).toBeNull();
    expect(s.c.isSignedIn()).toBe(false);
    expect(s.expired()).toBe(1);
    const s2 = setup();
    await s2.signIn();
    s2.advance(1_900_000); // beyond refresh_expires_in
    expect(await s2.c.getAccessToken()).toBeNull();
    expect(s2.expired()).toBe(1);
  });

  it('logout clears memory and redirects to end_session with the id token hint', async () => {
    const s = setup();
    await s.signIn();
    await s.c.logout();
    expect(s.c.isSignedIn()).toBe(false);
    expect(await s.c.getAccessToken()).toBeNull();
    const u = new URL(s.redirects.at(-1)!);
    expect(u.pathname).toMatch(/logout$/);
    expect(u.searchParams.get('id_token_hint')).toMatch(/\./);
    expect(u.searchParams.get('post_logout_redirect_uri')).toBe('https://app.test/');
  });

  it('login(email) passes the typed work email as login_hint', async () => {
    const s = setup();
    await s.c.login('  nurse@clinic.cm ');
    expect(new URL(s.redirects.at(-1)!).searchParams.get('login_hint')).toBe('nurse@clinic.cm');
    await s.c.login();
    expect(new URL(s.redirects.at(-1)!).searchParams.get('login_hint')).toBeNull();
  });

  it('after logout the next sign-in forces the credential screen and no silent restore happens (no auto re-login)', async () => {
    const s = setup();
    await s.signIn();
    await s.c.logout();
    const n = s.redirects.length;
    expect(await s.c.restore()).toBe(false);
    expect(s.redirects).toHaveLength(n);
    await s.c.login();
    const u = new URL(s.redirects.at(-1)!);
    expect(u.searchParams.get('prompt')).toBe('login');
    expect(u.searchParams.get('max_age')).toBe('0');
    await s.c.login();
    expect(new URL(s.redirects.at(-1)!).searchParams.get('prompt')).toBeNull();
  });

  it('after a reload restore() does a prompt=none round trip only if this tab was signed in; login_required is a plain sign-out', async () => {
    const s = setup();
    expect(await s.c.restore()).toBe(false);
    expect(s.redirects).toHaveLength(0);
    await s.signIn();
    const reloaded = createKeycloakClient(cfg, { fetchImpl: s.p.fetchImpl, storage: { getItem: (k) => s.store.get(k) ?? null, setItem: (k, v) => { s.store.set(k, v); }, removeItem: (k) => { s.store.delete(k); } }, redirect: (u) => s.redirects.push(u) });
    await reloaded.restore();
    const u = new URL(s.redirects.at(-1)!);
    expect(u.searchParams.get('prompt')).toBe('none');
    const r = await reloaded.handleRedirect(`https://app.test/?error=login_required&state=${u.searchParams.get('state')}`);
    expect(r.error).toBe('login_required');
    expect(await reloaded.restore()).toBe(false);
    expect(s.redirects.length).toBe(2); // flag cleared: no further redirect loop
  });

  it('refuses a discovery document for another issuer', async () => {
    const f = (async () => ({ ok: true, status: 200, json: async () => ({ issuer: 'https://evil.test/realms/opes', authorization_endpoint: 'x', token_endpoint: 'y' }) }) as Response) as unknown as typeof fetch;
    const c = createKeycloakClient(cfg, { fetchImpl: f, storage: window.sessionStorage, redirect: () => {} });
    await expect(c.login()).rejects.toMatchObject({ code: 'issuer_mismatch' });
  });

  it("'keycloak' API auth mode sends the Keycloak token through the seam; 'none' sends nothing; firebase mode still works", async () => {
    const s = setup();
    await s.signIn();
    setIdTokenSource(() => s.c.getAccessToken());
    setApiAuthMode('none');
    expect(await apiIdToken()).toBeNull();
    setApiAuthMode('keycloak');
    expect(decodeJwtPayload((await apiIdToken())!).sub).toBe('u1');
    setIdTokenSource(async () => 'firebase.id.token');
    setApiAuthMode('firebase');
    expect(await apiIdToken()).toBe('firebase.id.token');
  });
});
