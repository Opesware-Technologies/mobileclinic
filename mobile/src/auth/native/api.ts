/**
 * Client for the native sign-in broker (backend branch feat/native-auth, contract v1 in NATIVE_AUTH_API.md):
 * base `${API_BASE_URL}/api/v1/auth/native`. JSON only, no cookies, no redirects. Errors are RFC 9457 with a stable `code`; the UI maps
 * codes to its own EN/FR text and never shows `detail`.
 */
import type { TokenEndpoint, TokenSet } from '../session';

export type BrokerCode =
  | 'invalid_request' | 'rate_limited' | 'locked' | 'invalid_credentials' | 'flow_invalid' | 'invalid_otp' | 'invalid_grant'
  | 'network' | 'unknown';

export class BrokerError extends Error {
  /** raw: the server's own code (problem `code`, or the OAuth `error` Keycloak sent, e.g. invalid_scope), for the plain-language message. */
  constructor(public code: BrokerCode, public status: number, public retryAfterSec: number | null = null, public raw: string | null = null) {
    super(code);
    this.name = 'BrokerError';
  }
}

export interface OtpEnrollment { secret: string; otpauthUri: string; digits: number; period: number; algorithm: string }
export type PasswordNext =
  | { next: 'code'; code: string }
  | { next: 'otp'; flowId: string }
  | { next: 'otp_enroll'; flowId: string; enrollment: OtpEnrollment };
export interface PasskeyOptions { flowId: string; publicKey: Record<string, unknown> & { challenge: string; rpId?: string } }

export interface NativeAuthApi {
  /** tenant: optional clinic code; staff IDs are unique per clinic (PR #337). */
  start(identifier: string, codeChallenge: string, tenant?: string): Promise<{ flowId: string; methods: string[] }>;
  password(flowId: string, password: string): Promise<PasswordNext>;
  otp(flowId: string, code: string): Promise<{ code: string }>;
  passkeyOptions(codeChallenge: string): Promise<PasskeyOptions>;
  passkeyVerify(flowId: string, credential: unknown): Promise<{ code: string }>;
  token(code: string, codeVerifier: string): Promise<TokenSet>;
}

const KNOWN: readonly BrokerCode[] = ['invalid_request', 'rate_limited', 'locked', 'invalid_credentials', 'flow_invalid', 'invalid_otp', 'invalid_grant'];

export function brokerTokenSet(json: Record<string, unknown>, now: number): TokenSet {
  if (typeof json.accessToken !== 'string') throw new BrokerError('unknown', 200);
  return {
    accessToken: json.accessToken,
    refreshToken: typeof json.refreshToken === 'string' ? json.refreshToken : null,
    idToken: typeof json.idToken === 'string' ? json.idToken : null,
    expiresAt: now + (typeof json.expiresIn === 'number' ? json.expiresIn : 300) * 1000,
  };
}

export function createNativeAuthApi(baseUrl: string, fetchImpl: typeof fetch = fetch, now: () => number = Date.now) {
  const root = `${baseUrl.replace(/\/+$/, '')}/api/v1/auth/native`;

  async function post<T>(path: string, body: unknown, lang?: string): Promise<T> {
    let res: Response;
    try {
      res = await fetchImpl(`${root}${path}`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json, application/problem+json', ...(lang ? { 'Accept-Language': lang } : {}) },
        body: JSON.stringify(body),
        credentials: 'omit',
        redirect: 'error',
      } as RequestInit);
    } catch {
      throw new BrokerError('network', 0);
    }
    if (res.status === 204) return undefined as T;
    let json: Record<string, unknown> = {};
    try { json = (await res.json()) as Record<string, unknown>; } catch { /* empty body */ }
    if (!res.ok) {
      const raw = typeof json.code === 'string' ? json.code : typeof json.error === 'string' ? json.error : '';
      const code: BrokerCode = (KNOWN as readonly string[]).includes(raw) ? (raw as BrokerCode) : res.status === 429 ? 'rate_limited' : 'unknown';
      const ra = Number(res.headers?.get?.('Retry-After'));
      throw new BrokerError(code, res.status, Number.isFinite(ra) && ra > 0 ? ra : null, raw || null);
    }
    return json as T;
  }

  const api: NativeAuthApi & { refresh: TokenEndpoint['refresh']; logout(refreshToken: string): Promise<void> } = {
    start: (identifier, codeChallenge, tenant) => post('/start', { identifier, codeChallenge, codeChallengeMethod: 'S256', ...(tenant ? { tenant } : {}) }),
    password: (flowId, password) => post('/password', { flowId, password }),
    otp: (flowId, code) => post('/otp', { flowId, code }),
    passkeyOptions: (codeChallenge) => post('/passkey/options', { codeChallenge, codeChallengeMethod: 'S256' }),
    passkeyVerify: (flowId, credential) => post('/passkey/verify', { flowId, credential }),
    token: async (code, codeVerifier) => brokerTokenSet(await post('/token', { code, codeVerifier }), now()),
    refresh: async (refreshToken) => brokerTokenSet(await post('/refresh', { refreshToken }), now()),
    logout: async (refreshToken) => { await post('/logout', { refreshToken }).catch(() => undefined); },
  };
  return api;
}
export type NativeAuthClient = ReturnType<typeof createNativeAuthApi>;

/** Refresh/revoke through the broker: tokens from the native flow belong to its confidential client, not to the public Keycloak client. */
export function brokerTokenEndpoint(client: NativeAuthClient): TokenEndpoint {
  return { refresh: (rt) => client.refresh(rt), revoke: (rt) => client.logout(rt) };
}
