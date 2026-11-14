/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Process-wide wiring of the typed API client + flag resolver. NOTHING is configured by default: until the app supplies
 * a base URL (VITE_OPES_API_BASE_URL) and a token getter, there is no runtime, every flag reads OFF and no request is ever sent.
 */
import { clearAuthProblem } from './authState';
import { createOpesApiClient } from './opesClient';
import { createApiFlagResolver, type ApiFlagResolver } from './apiFlags';

export interface ApiRuntimeConfig {
  baseUrl?: string | null;
  getToken: () => Promise<string | null>;
  fetchImpl?: typeof fetch;
  /** Flag cache lifetime in ms (default 60 s). */
  flagTtlMs?: number;
}

export interface ApiRuntime {
  client: ReturnType<typeof createOpesApiClient>;
  flags: ApiFlagResolver;
}

let current: ApiRuntime | null = null;
let version = 0;
const listeners = new Set<() => void>();

/** Base URL from the Vite env, or undefined when the Spring Boot API is not configured for this build. */
export function apiBaseUrlFromEnv(): string | undefined {
  try {
    const v = (import.meta as { env?: Record<string, string | undefined> }).env?.VITE_OPES_API_BASE_URL;
    return v && v.trim() ? v.trim().replace(/\/+$/, '') : undefined;
  } catch {
    return undefined;
  }
}

/** Installs (or with null / empty baseUrl removes) the runtime. Safe to call repeatedly. */
export function configureApiRuntime(cfg: ApiRuntimeConfig | null): void {
  clearAuthProblem(); // a new runtime (e.g. after signing in again) starts with a clean auth state (D262)
  if (!cfg || !cfg.baseUrl) {
    current = null;
  } else {
    const client = createOpesApiClient({ baseUrl: cfg.baseUrl, getToken: cfg.getToken, fetchImpl: cfg.fetchImpl });
    current = { client, flags: createApiFlagResolver({ client, ttlMs: cfg.flagTtlMs }) };
  }
  version++;
  listeners.forEach((l) => l());
}

export function getApiRuntime(): ApiRuntime | null { return current; }
export function getApiRuntimeVersion(): number { return version; }
export function subscribeApiRuntime(fn: () => void): () => void {
  listeners.add(fn);
  return () => { listeners.delete(fn); };
}
