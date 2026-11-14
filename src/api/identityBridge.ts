/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Option B of the identity bridge for the typed Spring Boot client (docs/IDENTITY_BRIDGE_DECISION.md part 2, backend D241).
 * Sending the Firebase ID token itself (option A) is the ID-token seam of D264 (idTokenProvider.ts) and is NOT duplicated here.
 * Build flag VITE_OPES_IDENTITY_BRIDGE: `exchange` = the Firebase ID token is swapped at /api/v1/platform/identity/token-exchange for a
 * short-lived backend bearer, kept in memory only and renewed shortly before it expires; anything else (default) = this module is unused.
 * A 401 on an API call forces ONE new exchange and ONE retry of the same request (the membership changed or the bearer expired).
 * Whatever remains (401, 403) reaches the typed client, which reports it to the global auth state (D262, ApiAuthBanner); a refused
 * exchange is reported to the same state. Nothing here decides a tenant, a facility or a role: the server derives them from its
 * membership table. Tokens are never written to localStorage/sessionStorage and never logged.
 */
import type { components } from './generated/opes-v1';
import { reportAuthProblem } from './authState';

export type IdentityBridgeMode = 'off' | 'exchange';

export const TOKEN_EXCHANGE_PATH = '/api/v1/platform/identity/token-exchange';

export function parseIdentityBridgeMode(v: string | undefined | null): IdentityBridgeMode {
  return (v ?? '').trim().toLowerCase() === 'exchange' ? 'exchange' : 'off';
}

export function identityBridgeModeFromEnv(): IdentityBridgeMode {
  try {
    return parseIdentityBridgeMode((import.meta as { env?: Record<string, string | undefined> }).env?.VITE_OPES_IDENTITY_BRIDGE);
  } catch {
    return 'off';
  }
}

export interface IdentityBridgeOptions {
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
  /** fetch with one re-exchange-and-retry on 401. Pass it to the API client as fetchImpl. */
  fetch: typeof fetch;
  /** Drops the cached backend token (sign-out, user switch). */
  reset: () => void;
}

function withBearer(init: RequestInit | undefined, token: string): RequestInit {
  const h: Record<string, string> = { ...((init?.headers as Record<string, string> | undefined) ?? {}) };
  h.Authorization = `Bearer ${token}`;
  return { ...init, headers: h };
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
      // 403: verified upstream token but no active membership. 401 after a forced refresh: the upstream session itself is not accepted.
      if (res.status === 403 || (res.status === 401 && forceRefresh)) reportAuthProblem(res.status, 'POST', TOKEN_EXCHANGE_PATH);
      return null;
    }
    const body = (await res.json()) as components['schemas']['TokenExchangeResponse'];
    if (!body || typeof body.accessToken !== 'string' || typeof body.expiresIn !== 'number' || body.expiresIn <= 0) return null;
    cached = { token: body.accessToken, expiresAt: now() + body.expiresIn * 1000 };
    return cached.token;
  }

  async function token(forceRefresh: boolean): Promise<string | null> {
    try {
      if (!forceRefresh && cached && cached.expiresAt - renewBefore > now()) return cached.token;
      if (forceRefresh) cached = null;
      if (!inflight) inflight = exchange(forceRefresh).finally(() => { inflight = null; });
      return await inflight;
    } catch {
      return null; // offline or the SDK refused: the request goes out without a bearer and the client reports the 401
    }
  }

  const bridgedFetch = (async (input: RequestInfo | URL, init?: RequestInit) => {
    const res = await f(input, init);
    if (res.status !== 401) return res;
    // The backend bearer expired or the membership changed (its version is inside the token): exchange ONCE more and retry the SAME
    // request. Safe for creates: the retry carries the same Idempotency-Key header.
    const fresh = await token(true);
    return fresh ? f(input, withBearer(init, fresh)) : res;
  }) as typeof fetch;

  return { getToken: () => token(false), fetch: bridgedFetch, reset: () => { cached = null; } };
}
