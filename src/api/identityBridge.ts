/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Identity bridge for the typed Spring Boot client (docs/IDENTITY_BRIDGE_DECISION.md). Behind the build flag VITE_OPES_IDENTITY_BRIDGE:
 *   off (default / unset / anything unknown): this module is not used at all; the client keeps its old wiring untouched;
 *   firebase (option A): the bearer is the Firebase ID token; a 401 forces ONE token refresh and ONE retry;
 *   exchange (option B): the Firebase ID token is swapped at /api/v1/platform/identity/token-exchange for a short-lived backend
 *                        bearer, kept in memory only and renewed shortly before it expires.
 * In both modes a final 401, or the bridge's own 403 ("this account has no access"), is published as an AuthNotice so the UI can show it
 * (IdentityBridgeNotice). Nothing here decides a tenant, a facility or a role: the server derives them from its membership table.
 * Tokens are never written to localStorage/sessionStorage and never logged.
 */
import type { components } from './generated/opes-v1';

export type IdentityBridgeMode = 'off' | 'firebase' | 'exchange';
export type IdentityMe = components['schemas']['IdentityMe'];

export const TOKEN_EXCHANGE_PATH = '/api/v1/platform/identity/token-exchange';
export const IDENTITY_ME_PATH = '/api/v1/platform/identity/me';
/** The fixed detail of the bridge's membership refusal (IdentityBridgeAuthenticationFilter); ordinary role 403s carry other details. */
export const NO_ACCESS_DETAIL = 'this account has no access';

export function parseIdentityBridgeMode(v: string | undefined | null): IdentityBridgeMode {
  const s = (v ?? '').trim().toLowerCase();
  return s === 'firebase' || s === 'exchange' ? s : 'off';
}

export function identityBridgeModeFromEnv(): IdentityBridgeMode {
  try {
    return parseIdentityBridgeMode((import.meta as { env?: Record<string, string | undefined> }).env?.VITE_OPES_IDENTITY_BRIDGE);
  } catch {
    return 'off';
  }
}

// ---- visible 401 / 403 -------------------------------------------------------------------------------------------------------------------

export interface AuthNotice {
  /** unauthorized: the session is not accepted (sign in again). forbidden: signed in, but this account has no access to the clinic. */
  kind: 'unauthorized' | 'forbidden';
  status: 401 | 403;
  at: number;
}

let notice: AuthNotice | null = null;
const noticeListeners = new Set<() => void>();

export function getAuthNotice(): AuthNotice | null { return notice; }
export function subscribeAuthNotice(fn: () => void): () => void {
  noticeListeners.add(fn);
  return () => { noticeListeners.delete(fn); };
}
export function publishAuthNotice(n: AuthNotice | null): void {
  notice = n;
  noticeListeners.forEach((l) => l());
}
export function clearAuthNotice(): void { publishAuthNotice(null); }

// ---- token provider ----------------------------------------------------------------------------------------------------------------------

export interface IdentityBridgeOptions {
  mode: Exclude<IdentityBridgeMode, 'off'>;
  baseUrl: string;
  /** The Firebase ID token; `forceRefresh` asks the SDK for a new one. null = not signed in with Firebase. */
  getFirebaseToken: (forceRefresh?: boolean) => Promise<string | null>;
  fetchImpl?: typeof fetch;
  now?: () => number;
  /** Renew an exchanged token this many ms before it expires (default 30 s). */
  renewBeforeMs?: number;
}

export interface IdentityBridgeRuntime {
  /** The bearer for the next request (never rejects; null = send no Authorization header, the server answers 401). */
  getToken: () => Promise<string | null>;
  /** fetch with one refresh-and-retry on 401 and AuthNotice publication. Pass it to the API client as fetchImpl. */
  fetch: typeof fetch;
  /** Drops any cached backend token (sign-out, user switch). */
  reset: () => void;
}

function withBearer(init: RequestInit | undefined, token: string | null): RequestInit {
  const h: Record<string, string> = { ...((init?.headers as Record<string, string> | undefined) ?? {}) };
  delete h.Authorization;
  if (token) h.Authorization = `Bearer ${token}`;
  return { ...init, headers: h };
}

async function isBridgeRefusal(res: Response): Promise<boolean> {
  try {
    const body = (await res.clone().json()) as { detail?: unknown } | null;
    return body?.detail === NO_ACCESS_DETAIL;
  } catch {
    return false;
  }
}

export function createIdentityBridge(opts: IdentityBridgeOptions): IdentityBridgeRuntime {
  const f = opts.fetchImpl ?? fetch;
  const now = opts.now ?? Date.now;
  const renewBefore = opts.renewBeforeMs ?? 30_000;
  let cached: { token: string; expiresAt: number } | null = null;
  let inflight: Promise<string | null> | null = null;

  async function exchange(forceRefresh: boolean): Promise<string | null> {
    const upstream = await opts.getFirebaseToken(forceRefresh);
    if (!upstream) return null;
    const res = await f(`${opts.baseUrl}${TOKEN_EXCHANGE_PATH}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ subjectToken: upstream }),
    });
    if (!res.ok) {
      if (res.status === 403) publishAuthNotice({ kind: 'forbidden', status: 403, at: now() });
      else if (res.status === 401 && forceRefresh) publishAuthNotice({ kind: 'unauthorized', status: 401, at: now() });
      return null;
    }
    const body = (await res.json()) as components['schemas']['TokenExchangeResponse'];
    if (!body || typeof body.accessToken !== 'string' || typeof body.expiresIn !== 'number' || body.expiresIn <= 0) return null;
    cached = { token: body.accessToken, expiresAt: now() + body.expiresIn * 1000 };
    return cached.token;
  }

  async function token(forceRefresh: boolean): Promise<string | null> {
    try {
      if (opts.mode === 'firebase') return await opts.getFirebaseToken(forceRefresh);
      if (!forceRefresh && cached && cached.expiresAt - renewBefore > now()) return cached.token;
      if (forceRefresh) cached = null;
      if (!inflight) inflight = exchange(forceRefresh).finally(() => { inflight = null; });
      return await inflight;
    } catch {
      return null; // offline or the SDK refused: the request goes out without a bearer and the 401 is handled below
    }
  }

  const bridgedFetch = (async (input: RequestInfo | URL, init?: RequestInit) => {
    let res = await f(input, init);
    if (res.status === 401) {
      // The token may simply have expired (or, in exchange mode, the membership changed): refresh once and retry the SAME request.
      // Safe for creates: the retry carries the same Idempotency-Key header.
      const hadBearer = Boolean((init?.headers as Record<string, string> | undefined)?.Authorization);
      const fresh = await token(true);
      if (fresh) res = await f(input, withBearer(init, fresh));
      // Only a session that WAS presented and refused is announced; a user without any Firebase session (legacy sign-in) stays on the old path silently, as before.
      if (res.status === 401 && (hadBearer || fresh)) publishAuthNotice({ kind: 'unauthorized', status: 401, at: now() });
    }
    if (res.status === 403 && (await isBridgeRefusal(res))) publishAuthNotice({ kind: 'forbidden', status: 403, at: now() });
    else if (res.ok && notice) clearAuthNotice();
    return res;
  }) as typeof fetch;

  return { getToken: () => token(false), fetch: bridgedFetch, reset: () => { cached = null; } };
}
