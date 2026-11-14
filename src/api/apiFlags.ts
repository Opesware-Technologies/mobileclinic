/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Per-tenant `api.<module>` flag resolver. The browser learns which Spring Boot modules are ON for the caller's OWN tenant from
 * GET /api/v1/platform/api-flags (tenant comes from the verified token). Rules:
 *  - default OFF: any error (network, 401, 404, malformed body, no runtime configured) means every module is OFF;
 *  - only a literal `true` counts as ON;
 *  - results are cached (success: ttlMs, failure: shorter errorTtlMs so a recovered server is noticed) and concurrent calls share one request.
 */
import { useEffect, useState } from 'react';
import type { createOpesApiClient, ApiModule, ModuleFlags } from './opesClient';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from './apiRuntime';

type Client = ReturnType<typeof createOpesApiClient>;

export const API_FLAGS_PATH = '/api/v1/platform/api-flags';

export interface ApiFlagResolver {
  /** Never rejects. Resolves to the cached or freshly fetched flags (all OFF on error). */
  get(): Promise<ModuleFlags>;
  isEnabled(module: ApiModule): Promise<boolean>;
  /** Cached flags if still fresh, else null (no request is made). */
  peek(): ModuleFlags | null;
  invalidate(): void;
}

export function parseApiFlags(body: unknown): ModuleFlags {
  const raw = (body as { flags?: unknown } | null)?.flags;
  if (!raw || typeof raw !== 'object') return {};
  const out: ModuleFlags = {};
  for (const [k, v] of Object.entries(raw as Record<string, unknown>)) {
    if (v === true) out[k as ApiModule] = true;
  }
  return out;
}

export function createApiFlagResolver(opts: { client: Client; ttlMs?: number; errorTtlMs?: number; now?: () => number }): ApiFlagResolver {
  const ttl = opts.ttlMs ?? 60_000;
  const errTtl = opts.errorTtlMs ?? 15_000;
  const now = opts.now ?? Date.now;
  let cache: { flags: ModuleFlags; expires: number } | null = null;
  let inflight: Promise<ModuleFlags> | null = null;

  const fresh = () => (cache && cache.expires > now() ? cache.flags : null);

  const get = (): Promise<ModuleFlags> => {
    const hit = fresh();
    if (hit) return Promise.resolve(hit);
    if (inflight) return inflight;
    inflight = opts.client.call<unknown>('GET', API_FLAGS_PATH)
      .then((body) => { cache = { flags: parseApiFlags(body), expires: now() + ttl }; return cache.flags; })
      .catch(() => { cache = { flags: {}, expires: now() + errTtl }; return cache.flags; })
      .finally(() => { inflight = null; });
    return inflight;
  };

  return {
    get,
    isEnabled: async (m) => (await get())[m] === true,
    peek: fresh,
    invalidate: () => { cache = null; },
  };
}

/** True only when the runtime is configured AND the tenant's api.<module> flag is ON. OFF while loading and on any error. */
export function useApiFlag(module: ApiModule): boolean {
  const [runtimeVersion, setRuntimeVersion] = useState(getApiRuntimeVersion());
  const [enabled, setEnabled] = useState<boolean>(() => getApiRuntime()?.flags.peek()?.[module] === true);

  useEffect(() => subscribeApiRuntime(() => setRuntimeVersion(getApiRuntimeVersion())), []);

  useEffect(() => {
    const rt = getApiRuntime();
    if (!rt) { setEnabled(false); return; }
    let live = true;
    void rt.flags.isEnabled(module).then((v) => { if (live) setEnabled(v); });
    return () => { live = false; };
  }, [module, runtimeVersion]);

  return enabled;
}
