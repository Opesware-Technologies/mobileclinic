/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Shared helpers for the typed module clients: Idempotency-Key generation, query strings, cursor-pagination iteration
 * and RFC 9457 (problem+json) error mapping. No clinical logic lives here.
 */
import { ApiProblem, createOpesApiClient } from './opesClient';
export { apiIdToken, setIdTokenSource, getApiAuthMode, setApiAuthMode, apiAuthModeFromEnv, type ApiAuthMode, type IdTokenSource } from './idTokenProvider';
export { reportAuthProblem, getAuthProblem, clearAuthProblem, subscribeAuthProblem, type AuthProblem } from './authState';

export type Client = ReturnType<typeof createOpesApiClient>;
export type Query = object;
export interface ListOptions { cursor?: string; limit?: number }
export interface Page<T> { items: T[]; nextCursor?: string | null }

/** A fresh key per user action; reuse the SAME key when retrying that action so the server returns the original result. */
export function newIdempotencyKey(): string {
  return globalThis.crypto?.randomUUID?.() ?? `k-${Date.now()}-${Math.random().toString(36).slice(2)}`;
}

/**
 * Keys for create calls whose caller did not pass one. The key is remembered per (path + body) until that call
 * SUCCEEDS, so a retry of the same action after a network error or 5xx re-sends the SAME key (the server then replays
 * the first result instead of creating a duplicate). After success the entry is dropped, so a genuinely new identical
 * submission later gets a fresh key. Forms should still pass their own per-submission key (see useSubmitGuard).
 */
const pendingKeys = new Map<string, string>();
function stableJson(v: unknown): string {
  if (v === null || typeof v !== 'object') return JSON.stringify(v) ?? 'undefined';
  if (Array.isArray(v)) return `[${v.map(stableJson).join(',')}]`;
  return `{${Object.keys(v as object).sort().map(k => `${JSON.stringify(k)}:${stableJson((v as Record<string, unknown>)[k])}`).join(',')}}`;
}
/** The key a create without an explicit key will use for this (path, body) until it succeeds. */
export function pendingIdempotencyKey(path: string, body: unknown): string {
  const id = `${path}\u0000${stableJson(body)}`;
  let k = pendingKeys.get(id);
  if (!k) { k = newIdempotencyKey(); pendingKeys.set(id, k); }
  return k;
}
function settlePendingKey(path: string, body: unknown): void { pendingKeys.delete(`${path}\u0000${stableJson(body)}`); }
/** Test hook. */
export function _resetPendingIdempotencyKeys(): void { pendingKeys.clear(); }

/** Builds `?a=1&b=2`, skipping undefined, null and empty-string values. `false` is kept (it is a real filter value). */
export function qs(params: Query): string {
  const e = Object.entries(params as Record<string, string | number | boolean | undefined | null>).filter(([, v]) => v !== undefined && v !== null && v !== '');
  return e.length ? `?${e.map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(String(v))}`).join('&')}` : '';
}

export const enc = encodeURIComponent;

/** Iterates every item of a cursor-paginated list, one page at a time (stops when nextCursor is empty). */
export async function* iterateItems<T>(fetchPage: (cursor?: string) => Promise<Page<T>>, maxPages = 1000): AsyncGenerator<T> {
  let cursor: string | undefined;
  for (let i = 0; i < maxPages; i++) {
    const page = await fetchPage(cursor);
    for (const item of page.items) yield item;
    if (!page.nextCursor) return;
    cursor = page.nextCursor;
  }
  throw new Error(`pagination did not finish within ${maxPages} pages`);
}

/** Collects all pages into an array. Prefer iterateItems for large lists. */
export async function collectAll<T>(fetchPage: (cursor?: string) => Promise<Page<T>>, maxPages = 1000): Promise<T[]> {
  const out: T[] = [];
  for await (const item of iterateItems(fetchPage, maxPages)) out.push(item);
  return out;
}

export type ProblemKind =
  | 'unauthorized' | 'forbidden' | 'not_found' | 'validation' | 'conflict' | 'precondition_failed'
  | 'rate_limited' | 'server' | 'network' | 'unknown';

export interface ProblemInfo {
  kind: ProblemKind;
  /** HTTP status, or 0 when the request never got a response. */
  status: number;
  title: string;
  /** Server-supplied detail (never SQL or stack traces) or a generic fallback. Safe to show to the user. */
  message: string;
  /** Network failures, 429 and 5xx may succeed on retry; for creates retry with the SAME Idempotency-Key. */
  retryable: boolean;
}

function kindOf(status: number): ProblemKind {
  if (status === 401) return 'unauthorized';
  if (status === 403) return 'forbidden';
  if (status === 404) return 'not_found';
  if (status === 400 || status === 422) return 'validation';
  if (status === 409) return 'conflict';
  if (status === 412) return 'precondition_failed';
  if (status === 429) return 'rate_limited';
  if (status >= 500) return 'server';
  return 'unknown';
}

/** Maps anything thrown by a client call (ApiProblem, fetch network error, other) to a stable shape for the UI. */
export function toProblemInfo(e: unknown): ProblemInfo {
  if (e instanceof ApiProblem) {
    const kind = kindOf(e.status);
    return {
      kind,
      status: e.status,
      title: e.problem?.title || `HTTP ${e.status}`,
      message: e.problem?.detail || e.problem?.title || `The server answered HTTP ${e.status}.`,
      retryable: kind === 'rate_limited' || kind === 'server',
    };
  }
  const message = e instanceof Error && e.message ? e.message : 'The request could not be completed.';
  const net = e instanceof TypeError; // fetch rejects with TypeError on network failure
  return { kind: net ? 'network' : 'unknown', status: 0, title: net ? 'Network error' : 'Error', message, retryable: net };
}

export function isApiProblem(e: unknown): e is ApiProblem { return e instanceof ApiProblem; }

/** Small call helpers shared by every module client; paths are relative to the module base (e.g. `/api/v1/diagnostics`). */
export function moduleCalls(client: Client, base: string) {
  const c = client.call;
  return {
    get: <T>(path: string, query: Query = {}) => c<T>('GET', `${base}${path}${qs(query)}`),
    /** Create with the REQUIRED Idempotency-Key. Without a key, a key stable across retries of the same (path, body) is used until it succeeds. */
    create: async <T>(path: string, body: unknown, key?: string): Promise<T> => {
      const full = `${base}${path}`;
      if (key) return c<T>('POST', full, body, { 'Idempotency-Key': key });
      const r = await c<T>('POST', full, body, { 'Idempotency-Key': pendingIdempotencyKey(full, body) });
      settlePendingKey(full, body);
      return r;
    },
    post: <T>(path: string, body?: unknown) => c<T>('POST', `${base}${path}`, body),
    put: <T>(path: string, body: unknown, version?: number) =>
      c<T>('PUT', `${base}${path}`, body, version === undefined ? {} : { 'If-Match': String(version) }),
  };
}
