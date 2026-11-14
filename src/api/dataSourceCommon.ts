/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Shared pieces of the per-screen DataSource hooks (inpatient, revenue, workforce): flag-gated typed client and
 * Idempotency-Key reuse for retries of the same user action. Copy of the pattern in patientDataSource.ts.
 */
import { useEffect, useMemo, useRef, useState } from 'react';
import { useApiFlag } from './apiFlags';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from './apiRuntime';
import { newIdempotencyKey, toProblemInfo } from './apiCommon';
import type { ApiModule, createOpesApiClient } from './opesClient';

type Client = ReturnType<typeof createOpesApiClient>;

/** The typed client when the tenant flag is ON and the runtime is configured; null otherwise (=> offline path untouched). */
export function useModuleApi<T>(module: ApiModule, create: (client: Client) => T): T | null {
  const flagOn = useApiFlag(module);
  const [version, setVersion] = useState(getApiRuntimeVersion());
  useEffect(() => subscribeApiRuntime(() => setVersion(getApiRuntimeVersion())), []);
  return useMemo<T | null>(() => {
    const rt = getApiRuntime();
    return flagOn && rt ? create(rt.client) : null;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [flagOn, version]);
}

/** Same action payload => same key until it succeeds, so a retry after a timeout/error can never double-post. */
export function useIdempotencyKeys() {
  const keys = useRef(new Map<string, string>());
  return useRef({
    keyFor(fingerprint: unknown): string {
      const fp = JSON.stringify(fingerprint);
      let k = keys.current.get(fp);
      if (!k) { k = newIdempotencyKey(); keys.current.set(fp, k); }
      return k;
    },
    done(fingerprint: unknown) { keys.current.delete(JSON.stringify(fingerprint)); },
  }).current;
}

/** Loads data when `api` is set; a failed read yields loadError (the screen then shows the offline copy with a banner). */
export function useApiLoad<D>(api: unknown, loader: (() => Promise<D>) | null, tick: number): { data: D | null; loadError: string | null } {
  const [data, setData] = useState<D | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const loaderRef = useRef(loader);
  loaderRef.current = loader;
  useEffect(() => {
    if (!api || !loaderRef.current) { setData(null); setLoadError(null); return; }
    let live = true;
    loaderRef.current().then(
      (d) => { if (live) { setData(d); setLoadError(null); } },
      (e) => { if (live) { setData(null); setLoadError(toProblemInfo(e).message); } },
    );
    return () => { live = false; };
  }, [api, tick]);
  return { data, loadError };
}

/** Money in API mode is whole XAF: reject anything that is not a non-negative safe integer. */
export function isWholeXaf(n: unknown, min = 0): n is number {
  return typeof n === 'number' && Number.isSafeInteger(n) && n >= min;
}

export function errorMessage(e: unknown): string { return toProblemInfo(e).message; }
