/**
 * RFC 9457 problem details -> a stable shape the UI can render. Same kinds as the web (src/api/apiCommon.ts toProblemInfo).
 */
import type { ProblemDetail } from './types';

export class ApiProblem extends Error {
  constructor(public status: number, public problem: ProblemDetail) {
    super(problem.detail || problem.title || `HTTP ${status}`);
    this.name = 'ApiProblem';
  }
}

/** Thrown when the request never got a response (offline, DNS, TLS, timeout). */
export class NetworkError extends Error {
  constructor(message = 'Network request failed') { super(message); this.name = 'NetworkError'; }
}

export type ProblemKind =
  | 'unauthorized' | 'forbidden' | 'not_found' | 'validation' | 'conflict' | 'precondition_failed'
  | 'rate_limited' | 'server' | 'network' | 'unknown';

export interface ProblemInfo {
  kind: ProblemKind;
  status: number;
  title: string;
  /** Server detail (safe to show) or a generic fallback. */
  message: string;
  retryable: boolean;
  /** Per-field errors when the server sends them (problem.errors). */
  fieldErrors?: Record<string, string>;
}

export function kindOf(status: number): ProblemKind {
  if (status === 401) return 'unauthorized';
  if (status === 403) return 'forbidden';
  if (status === 404) return 'not_found';
  if (status === 400 || status === 422) return 'validation';
  if (status === 409) return 'conflict';
  if (status === 412 || status === 428) return 'precondition_failed';
  if (status === 429) return 'rate_limited';
  if (status >= 500) return 'server';
  return 'unknown';
}

function fieldErrorsOf(p: ProblemDetail): Record<string, string> | undefined {
  const raw = (p as Record<string, unknown>).errors;
  if (!raw || typeof raw !== 'object') return undefined;
  const out: Record<string, string> = {};
  if (Array.isArray(raw)) {
    for (const e of raw) {
      const f = e as { field?: unknown; pointer?: unknown; message?: unknown; detail?: unknown };
      const key = typeof f.field === 'string' ? f.field : typeof f.pointer === 'string' ? f.pointer.replace(/^\/+/, '') : null;
      const msg = typeof f.message === 'string' ? f.message : typeof f.detail === 'string' ? f.detail : null;
      if (key && msg) out[key] = msg;
    }
  } else {
    for (const [k, v] of Object.entries(raw as Record<string, unknown>)) if (typeof v === 'string') out[k] = v;
  }
  return Object.keys(out).length ? out : undefined;
}

export function toProblemInfo(e: unknown): ProblemInfo {
  if (e instanceof ApiProblem) {
    const kind = kindOf(e.status);
    return {
      kind,
      status: e.status,
      title: e.problem?.title || `HTTP ${e.status}`,
      message: e.problem?.detail || e.problem?.title || `The server answered HTTP ${e.status}.`,
      retryable: kind === 'rate_limited' || kind === 'server',
      fieldErrors: fieldErrorsOf(e.problem ?? {}),
    };
  }
  if (e instanceof NetworkError || e instanceof TypeError) {
    return { kind: 'network', status: 0, title: 'Network error', message: e.message || 'No connection.', retryable: true };
  }
  const message = e instanceof Error && e.message ? e.message : 'The request could not be completed.';
  return { kind: 'unknown', status: 0, title: 'Error', message, retryable: false };
}

/** Writes that hit these should be retried later (offline queue keeps them). Everything else needs the user's attention. */
export function isTransient(info: ProblemInfo): boolean {
  return info.kind === 'network' || info.kind === 'server' || info.kind === 'rate_limited';
}
