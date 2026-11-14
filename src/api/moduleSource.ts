/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Generic DataSource helpers for the module switches (same rules as patientDataSource.ts):
 *  - useModuleApi: typed client only when the runtime is configured AND api.<module> is ON for the tenant, else null (old offlineDb path);
 *  - useApiRead: loads a list; on failure exposes a visible loadError (the screen then shows its offline copy with a banner);
 *  - useIdempotentWrite: a write that reuses ONE Idempotency-Key while the same input is retried, and never falls back offline.
 */
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import type { ApiModule } from './opesClient';
import { useApiFlag } from './apiFlags';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from './apiRuntime';
import { newIdempotencyKey, toProblemInfo, type Client } from './apiCommon';

export function useModuleApi<A>(module: ApiModule, factory: (client: Client) => A): A | null {
  const flagOn = useApiFlag(module);
  const [version, setVersion] = useState(getApiRuntimeVersion());
  useEffect(() => subscribeApiRuntime(() => setVersion(getApiRuntimeVersion())), []);
  return useMemo<A | null>(() => {
    const rt = getApiRuntime();
    return flagOn && rt ? factory(rt.client) : null;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [flagOn, version]);
}

export interface ApiRead<T> {
  /** null = flag OFF, still no data after a failed read (use offline copy); [] while the first read is in flight. */
  items: T[] | null;
  loadError: string | null;
  loading: boolean;
  reload: () => void;
}

export function useApiRead<A, T>(api: A | null, load: (api: A) => Promise<T[]>): ApiRead<T> {
  const [items, setItems] = useState<T[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [tick, setTick] = useState(0);
  const loadRef = useRef(load);
  loadRef.current = load;
  useEffect(() => {
    if (!api) { setItems(null); setLoadError(null); return; }
    let live = true;
    loadRef.current(api).then(
      (l) => { if (live) { setItems(l); setLoadError(null); } },
      (e) => { if (live) { setItems(null); setLoadError(toProblemInfo(e).message); } },
    );
    return () => { live = false; };
  }, [api, tick]);
  const reload = useCallback(() => setTick((n) => n + 1), []);
  return { items: api && !loadError && items === null ? [] : items, loadError, loading: !!api && !loadError && items === null, reload };
}

/** Runs `fn(key)`; the same input (JSON fingerprint) reuses the same key until it succeeds. Rejections are for the caller to SHOW. */
export function useIdempotentWrite() {
  const pending = useRef<{ fp: string; key: string } | null>(null);
  return useCallback(async <R,>(input: unknown, fn: (key: string) => Promise<R>): Promise<R> => {
    const fp = JSON.stringify(input);
    if (!pending.current || pending.current.fp !== fp) pending.current = { fp, key: newIdempotencyKey() };
    const out = await fn(pending.current.key);
    pending.current = null;
    return out;
  }, []);
}

export const problemMessage = (e: unknown): string => toProblemInfo(e).message;
