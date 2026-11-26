/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Keycloak OIDC for the SPA (identity bridge option C, D1510): authorization-code flow with PKCE (S256), public client `opes-web`.
 * - Tokens live in MEMORY only. sessionStorage holds only the transient PKCE verifier/state/nonce across the redirect and a
 *   non-secret "was signed in" flag; nothing is written to localStorage.
 * - The access token is refreshed (single flight) shortly before it expires. If refresh fails, or the SSO session is gone,
 *   the session is dropped and `onSessionExpired` fires (the UI shows the signed-out state).
 * - After a page reload the memory is empty: if the flag is set the app calls `restore()`, which does a prompt=none round trip
 *   through Keycloak's SSO cookie. No token is ever persisted by this app.
 * Everything external (fetch, storage, redirect, crypto, clock) is injectable so tests run against a mocked provider.
 */
export interface KeycloakConfig {
  /** Realm issuer, e.g. https://idp.example/realms/opes (must equal the discovery `issuer`). */
  issuer: string;
  clientId: string;
  redirectUri: string;
  postLogoutRedirectUri?: string;
}

export interface KeycloakDeps {
  fetchImpl?: typeof fetch;
  storage?: Pick<Storage, 'getItem' | 'setItem' | 'removeItem'>;
  redirect?: (url: string) => void;
  cryptoImpl?: Crypto;
  now?: () => number;
  onSessionExpired?: () => void;
  /** Refresh this long before expiry (ms). */
  skewMs?: number;
}

export interface KeycloakSession {
  subject: string;
  name: string;
  email: string;
  roles: string[];
  tenantId: string | null;
  mfaVerified: boolean;
}

interface Tokens { access: string; refresh: string | null; id: string | null; expiresAt: number; refreshExpiresAt: number | null }
interface Discovery { issuer: string; authorization_endpoint: string; token_endpoint: string; end_session_endpoint?: string }

export class KeycloakError extends Error {
  constructor(public code: string, message?: string) { super(message ?? code); }
}

const K_VERIFIER = 'opes.kc.verifier';
const K_STATE = 'opes.kc.state';
const K_NONCE = 'opes.kc.nonce';
const K_FLAG = 'opes.kc.signedin';
/** Set by logout(): the next interactive sign-in must show the credential screen, even if the Keycloak SSO cookie survived. */
const K_LOGGED_OUT = 'opes.kc.loggedout';

export function keycloakConfigFromEnv(origin = typeof window !== 'undefined' ? window.location.origin : ''): KeycloakConfig | null {
  let env: Record<string, string | undefined> = {};
  try { env = (import.meta as { env?: Record<string, string | undefined> }).env ?? {}; } catch { /* none */ }
  const issuer = env.VITE_OPES_KEYCLOAK_ISSUER?.trim().replace(/\/+$/, '');
  if (!issuer) return null;
  return {
    issuer,
    clientId: env.VITE_OPES_KEYCLOAK_CLIENT_ID?.trim() || 'opes-web',
    redirectUri: env.VITE_OPES_KEYCLOAK_REDIRECT_URI?.trim() || `${origin}/`,
  };
}

function b64url(bytes: Uint8Array): string {
  let s = '';
  bytes.forEach((b) => { s += String.fromCharCode(b); });
  return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

export function decodeJwtPayload(jwt: string): Record<string, unknown> {
  const part = jwt.split('.')[1];
  if (!part) throw new KeycloakError('bad_token', 'not a JWT');
  const json = decodeURIComponent(Array.from(atob(part.replace(/-/g, '+').replace(/_/g, '/')), (c) => '%' + c.charCodeAt(0).toString(16).padStart(2, '0')).join(''));
  return JSON.parse(json) as Record<string, unknown>;
}

export function createKeycloakClient(cfg: KeycloakConfig, deps: KeycloakDeps = {}) {
  const f = deps.fetchImpl ?? ((...a: Parameters<typeof fetch>) => fetch(...a));
  const store = deps.storage ?? window.sessionStorage;
  const redirect = deps.redirect ?? ((u: string) => { window.location.assign(u); });
  const cr = deps.cryptoImpl ?? globalThis.crypto;
  const now = deps.now ?? Date.now;
  const skew = deps.skewMs ?? 30_000;
  const safe = {
    get: (k: string) => { try { return store.getItem(k); } catch { return null; } },
    set: (k: string, v: string) => { try { store.setItem(k, v); } catch { /* private mode */ } },
    del: (k: string) => { try { store.removeItem(k); } catch { /* ignore */ } },
  };

  let tokens: Tokens | null = null;
  let discovery: Discovery | null = null;
  let refreshing: Promise<Tokens | null> | null = null;
  let timer: ReturnType<typeof setTimeout> | null = null;
  const listeners = new Set<() => void>();
  const notify = () => listeners.forEach((l) => l());

  const rand = (n: number) => b64url(cr.getRandomValues(new Uint8Array(n)));

  async function disco(): Promise<Discovery> {
    if (discovery) return discovery;
    const r = await f(`${cfg.issuer}/.well-known/openid-configuration`);
    if (!r.ok) throw new KeycloakError('discovery_failed');
    const d = (await r.json()) as Discovery;
    if (d.issuer !== cfg.issuer) throw new KeycloakError('issuer_mismatch', 'discovery issuer differs from the configured issuer');
    for (const u of [d.authorization_endpoint, d.token_endpoint]) if (typeof u !== 'string' || !u.startsWith(cfg.issuer.split('/realms/')[0])) throw new KeycloakError('endpoint_origin', 'endpoint not on the issuer origin');
    discovery = d;
    return d;
  }

  function drop(expired: boolean) {
    tokens = null;
    if (timer) { clearTimeout(timer); timer = null; }
    safe.del(K_FLAG);
    notify();
    if (expired) deps.onSessionExpired?.();
  }

  function schedule() {
    if (timer) clearTimeout(timer);
    if (!tokens) return;
    const t = tokens;
    const wait = Math.max(1000, t.expiresAt - now() - skew);
    timer = setTimeout(() => { void getAccessToken(); }, Math.min(wait, 2 ** 31 - 1));
  }

  async function tokenRequest(body: Record<string, string>): Promise<Tokens> {
    const d = await disco();
    const r = await f(d.token_endpoint, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ client_id: cfg.clientId, ...body }).toString(),
    });
    const j = (await r.json().catch(() => ({}))) as Record<string, unknown>;
    if (!r.ok || typeof j.access_token !== 'string') throw new KeycloakError(typeof j.error === 'string' ? j.error : 'token_failed');
    const t = now();
    return {
      access: j.access_token,
      refresh: typeof j.refresh_token === 'string' ? j.refresh_token : null,
      id: typeof j.id_token === 'string' ? j.id_token : null,
      expiresAt: t + (Number(j.expires_in) || 60) * 1000,
      refreshExpiresAt: j.refresh_expires_in ? t + Number(j.refresh_expires_in) * 1000 : null,
    };
  }

  async function startAuth(silent: boolean, loginHint?: string): Promise<void> {
    const d = await disco();
    const verifier = rand(48), state = rand(16), nonce = rand(16);
    const challenge = b64url(new Uint8Array(await cr.subtle.digest('SHA-256', new TextEncoder().encode(verifier))));
    safe.set(K_VERIFIER, verifier); safe.set(K_STATE, state); safe.set(K_NONCE, nonce);
    const q = new URLSearchParams({
      client_id: cfg.clientId, redirect_uri: cfg.redirectUri, response_type: 'code', scope: 'openid',
      state, nonce, code_challenge: challenge, code_challenge_method: 'S256',
    });
    if (silent) q.set('prompt', 'none');
    else if (safe.get(K_LOGGED_OUT) === '1') { q.set('prompt', 'login'); q.set('max_age', '0'); safe.del(K_LOGGED_OUT); }
    if (!silent && loginHint?.trim()) q.set('login_hint', loginHint.trim());
    redirect(`${d.authorization_endpoint}?${q.toString()}`);
  }

  /** Redirect to Keycloak (interactive sign-in; TOTP is enforced by the realm flow). */
  const login = (loginHint?: string) => startAuth(false, loginHint);

  /** After a reload: SSO round trip without UI. Only when this tab was signed in before. */
  async function restore(): Promise<boolean> {
    if (tokens) return true;
    if (safe.get(K_FLAG) !== '1' || safe.get(K_LOGGED_OUT) === '1') return false;
    await startAuth(true);
    return false;
  }

  /** Call once at startup. Returns true when the URL was an authorization response (handled or rejected). */
  async function handleRedirect(href: string): Promise<{ handled: boolean; error?: string }> {
    const u = new URL(href);
    const err = u.searchParams.get('error');
    const code = u.searchParams.get('code');
    const state = u.searchParams.get('state');
    if (!code && !err) return { handled: false };
    const expectedState = safe.get(K_STATE), verifier = safe.get(K_VERIFIER), nonce = safe.get(K_NONCE);
    safe.del(K_STATE); safe.del(K_VERIFIER); safe.del(K_NONCE);
    if (!expectedState || !state || state !== expectedState) return { handled: true, error: 'state_mismatch' };
    if (err) { safe.del(K_FLAG); return { handled: true, error: err }; }
    if (!verifier) return { handled: true, error: 'missing_verifier' };
    try {
      const t = await tokenRequest({ grant_type: 'authorization_code', code: code!, redirect_uri: cfg.redirectUri, code_verifier: verifier });
      // scope=openid always yields an ID token; without one the nonce cannot be checked, so the response is refused.
      if (!t.id || !nonce) throw new KeycloakError('id_token_invalid');
      const c = decodeJwtPayload(t.id);
      const aud = Array.isArray(c.aud) ? c.aud : [c.aud];
      if (c.iss !== cfg.issuer || !aud.includes(cfg.clientId) || c.nonce !== nonce) throw new KeycloakError('id_token_invalid');
      tokens = t;
      safe.set(K_FLAG, '1');
      schedule();
      notify();
      return { handled: true };
    } catch (e) {
      return { handled: true, error: e instanceof KeycloakError ? e.code : 'token_failed' };
    }
  }

  async function doRefresh(): Promise<Tokens | null> {
    const cur = tokens;
    if (!cur?.refresh || (cur.refreshExpiresAt && cur.refreshExpiresAt <= now())) { drop(true); return null; }
    try {
      const t = await tokenRequest({ grant_type: 'refresh_token', refresh_token: cur.refresh });
      tokens = { ...t, refresh: t.refresh ?? cur.refresh, id: t.id ?? cur.id };
      schedule();
      notify();
      return tokens;
    } catch (e) {
      // invalid_grant / invalid_token: the SSO session ended or the refresh token was revoked. Network errors keep the session.
      if (e instanceof KeycloakError && e.code !== 'token_failed') { drop(true); return null; }
      return cur.expiresAt > now() ? cur : null;
    }
  }

  /** The token source for the API runtime: fresh, refreshed when close to expiry, null when signed out. Never throws. */
  async function getAccessToken(): Promise<string | null> {
    if (!tokens) return null;
    if (tokens.expiresAt - now() > skew) return tokens.access;
    refreshing ??= doRefresh().finally(() => { refreshing = null; });
    const t = await refreshing;
    return t ? t.access : null;
  }

  async function logout(): Promise<void> {
    const idHint = tokens?.id ?? null;
    drop(false);
    safe.set(K_LOGGED_OUT, '1');
    try {
      const d = await disco();
      if (!d.end_session_endpoint) return;
      const q = new URLSearchParams({ client_id: cfg.clientId, post_logout_redirect_uri: cfg.postLogoutRedirectUri ?? cfg.redirectUri });
      if (idHint) q.set('id_token_hint', idHint);
      redirect(`${d.end_session_endpoint}?${q.toString()}`);
    } catch { /* offline: the local session is already gone */ }
  }

  function session(): KeycloakSession | null {
    if (!tokens) return null;
    try {
      const c = decodeJwtPayload(tokens.access);
      const realm = (c.realm_access as { roles?: unknown } | undefined)?.roles;
      const amr = Array.isArray(c.amr) ? (c.amr as unknown[]) : [];
      return {
        subject: String(c.sub ?? ''),
        name: String(c.name ?? c.preferred_username ?? c.email ?? ''),
        email: String(c.email ?? ''),
        roles: Array.isArray(realm) ? realm.filter((r): r is string => typeof r === 'string') : [],
        tenantId: typeof c.tenant_id === 'string' ? c.tenant_id : null,
        mfaVerified: amr.includes('otp') || amr.includes('mfa'),
      };
    } catch { return null; }
  }

  return {
    login, restore, handleRedirect, getAccessToken, logout, session,
    isSignedIn: () => tokens !== null,
    subscribe: (fn: () => void) => { listeners.add(fn); return () => { listeners.delete(fn); }; },
  };
}
export type KeycloakClient = ReturnType<typeof createKeycloakClient>;
