/**
 * Fetch client for /api/v1: bearer token, JSON, Idempotency-Key on creates, If-Match on versioned updates,
 * RFC 9457 problems, and ONE transparent token refresh + retry on 401. Tenant and facility scope come from the
 * token claims (tenant_id, allowed_facility_ids), exactly like the web: no tenant header is sent.
 */
import { ApiProblem, NetworkError } from './problem';
import type { ProblemDetail } from './types';
import { secureUuid } from '../auth/random';

export interface ClientDeps {
  baseUrl: string;
  /** Current access token (refreshing first when it is about to expire), or null when signed out/locked. */
  getAccessToken: () => Promise<string | null>;
  /** Forces a refresh after a 401; returns the new token or null (session is over). */
  refreshAccessToken: () => Promise<string | null>;
  /** Called on a 401 that a refresh could not fix, and on 403 (for the global "not authorised" state). */
  onAuthFailure?: (status: 401 | 403, method: string, path: string) => void;
  /** A 401 that the one refresh + retry could not fix: the session is over (never a feature/module signal). */
  onSessionRejected?: (method: string, path: string) => void;
  /** Every non-2xx answer, before it is thrown (capability learning: a switched-off module's 404 hides the feature). */
  onProblem?: (method: string, path: string, problem: ApiProblem) => void;
  fetchImpl?: typeof fetch;
  acceptLanguage?: () => string;
  timeoutMs?: number;
  /** Per-install CSPRNG device id (W3, SecureStore; not a hardware id) sent as X-Device-Id for the server's read audit / sync log (W7). Null until loaded. */
  deviceId?: () => string | null;
  /** App version sent as X-App-Version (W7 audit columns). */
  appVersion?: string | null;
}

const DEVICE_ID_RE = /^[A-Za-z0-9._:-]{1,128}$/;

export interface RequestOptions {
  body?: unknown;
  query?: Record<string, string | number | boolean | null | undefined>;
  idempotencyKey?: string;
  ifMatch?: number | string;
  /** Conditional GET (polling): sent as If-None-Match; a 304 resolves to undefined. */
  ifNoneMatch?: string;
  /** Receives the response ETag (null when absent). */
  onEtag?: (etag: string | null) => void;
}

export function qs(params: RequestOptions['query'] = {}): string {
  const e = Object.entries(params).filter(([, v]) => v !== undefined && v !== null && v !== '');
  return e.length ? `?${e.map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(String(v))}`).join('&')}` : '';
}

/** CSPRNG UUID v4 (expo-crypto). */
export function newIdempotencyKey(): string {
  return secureUuid();
}

export function createApiClient(deps: ClientDeps) {
  const f = deps.fetchImpl ?? ((...a: Parameters<typeof fetch>) => fetch(...a));

  async function send(method: string, path: string, opts: RequestOptions, token: string | null): Promise<Response> {
    const headers: Record<string, string> = { Accept: 'application/json, application/problem+json' };
    if (opts.body !== undefined) headers['Content-Type'] = 'application/json';
    if (token) headers.Authorization = `Bearer ${token}`;
    if (opts.idempotencyKey) headers['Idempotency-Key'] = opts.idempotencyKey;
    if (opts.ifMatch !== undefined) headers['If-Match'] = String(opts.ifMatch);
    if (opts.ifNoneMatch) headers['If-None-Match'] = opts.ifNoneMatch;
    const lang = deps.acceptLanguage?.();
    if (lang) headers['Accept-Language'] = lang;
    const dev = deps.deviceId?.();
    if (dev && DEVICE_ID_RE.test(dev)) headers['X-Device-Id'] = dev;
    if (deps.appVersion) headers['X-App-Version'] = deps.appVersion.slice(0, 40);
    const ctrl = typeof AbortController !== 'undefined' ? new AbortController() : null;
    const timer = ctrl ? setTimeout(() => ctrl.abort(), deps.timeoutMs ?? 30000) : null;
    try {
      return await f(`${deps.baseUrl}${path}${qs(opts.query)}`, {
        method,
        headers,
        body: opts.body === undefined ? undefined : JSON.stringify(opts.body),
        signal: ctrl?.signal,
      });
    } catch (e) {
      throw new NetworkError(e instanceof Error ? e.message : undefined);
    } finally {
      if (timer) clearTimeout(timer);
    }
  }

  async function request<T>(method: string, path: string, opts: RequestOptions = {}): Promise<T> {
    let res = await send(method, path, opts, await deps.getAccessToken());
    if (res.status === 401) {
      const fresh = await deps.refreshAccessToken();
      if (fresh) res = await send(method, path, opts, fresh);
    }
    opts.onEtag?.(res.headers?.get?.('ETag') ?? null);
    if (res.status === 304) return undefined as T;
    if (!res.ok) {
      let problem: ProblemDetail = { status: res.status };
      try {
        const text = await res.text();
        if (text) problem = { status: res.status, ...(JSON.parse(text) as ProblemDetail) };
      } catch { /* non-JSON body */ }
      if (res.status === 401 || res.status === 403) deps.onAuthFailure?.(res.status, method, path);
      if (res.status === 401) { try { deps.onSessionRejected?.(method, path); } catch { /* observers never break a request */ } }
      const err = new ApiProblem(res.status, problem);
      try { deps.onProblem?.(method, path, err); } catch { /* observers never break a request */ }
      throw err;
    }
    if (res.status === 204) return undefined as T;
    const text = await res.text();
    return (text ? JSON.parse(text) : undefined) as T;
  }

  return {
    request,
    get: <T>(path: string, query?: RequestOptions['query']) => request<T>('GET', path, { query }),
    create: <T>(path: string, body: unknown, idempotencyKey: string = newIdempotencyKey()) =>
      request<T>('POST', path, { body, idempotencyKey }),
    post: <T>(path: string, body?: unknown, extra: Omit<RequestOptions, 'body'> = {}) => request<T>('POST', path, { body, ...extra }),
    put: <T>(path: string, body: unknown, version?: number) => request<T>('PUT', path, { body, ifMatch: version }),
  };
}
export type ApiClient = ReturnType<typeof createApiClient>;
