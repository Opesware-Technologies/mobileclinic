/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Live refresh without websockets (D730): poll, and back off when the server is failing. Success resets the delay; each failure doubles it up
 * to maxMs; a hidden tab pauses polling; 401/403/404 stop automatic polling (retrying cannot help; the user can press Refresh).
 */
import { useCallback, useEffect, useRef, useState } from 'react';
import { toProblemInfo, type ProblemInfo } from './apiCommon';

/** A loader may retain already received records when a later page fails. Retry and stop rules still use the underlying error. */
export class PartialPollingError<T> extends Error {
  constructor(readonly data: T, cause: unknown) {
    super('Partial polling result', { cause });
  }
}

export interface PollingOptions { baseMs?: number; maxMs?: number }
export interface PollingState<T> {
  data: T | null;
  error: ProblemInfo | null;
  loading: boolean;
  lastUpdated: number | null;
  /** Delay before the next automatic refresh (ms), or null when polling is stopped. */
  nextDelayMs: number | null;
  refresh: () => void;
}

export function nextPollDelay(current: number, ok: boolean, baseMs: number, maxMs: number): number {
  return ok ? baseMs : Math.min(maxMs, Math.max(baseMs, current) * 2);
}

export function usePolling<T>(load: (() => Promise<T>) | null, opts: PollingOptions = {}): PollingState<T> {
  const baseMs = opts.baseMs ?? 10_000;
  const maxMs = opts.maxMs ?? 120_000;
  const [state, setState] = useState<Omit<PollingState<T>, 'refresh'>>({ data: null, error: null, loading: !!load, lastUpdated: null, nextDelayMs: load ? baseMs : null });
  const [tick, setTick] = useState(0);
  const loadRef = useRef(load);
  loadRef.current = load;
  const refresh = useCallback(() => setTick((n) => n + 1), []);

  useEffect(() => {
    if (!load) { setState({ data: null, error: null, loading: false, lastUpdated: null, nextDelayMs: null }); return; }
    let live = true;
    let timer: ReturnType<typeof setTimeout> | undefined;
    let delay = baseMs;
    const run = async () => {
      if (!live) return;
      let ok = true;
      let stop = false;
      try {
        const data = await loadRef.current!();
        if (live) setState({ data, error: null, loading: false, lastUpdated: Date.now(), nextDelayMs: baseMs });
      } catch (e) {
        ok = false;
        const p = toProblemInfo(e instanceof PartialPollingError ? e.cause : e);
        stop = p.status === 401 || p.status === 403 || p.status === 404;
        delay = nextPollDelay(delay, false, baseMs, maxMs);
        if (live) setState((s) => ({
          ...s,
          ...(e instanceof PartialPollingError ? { data: e.data, lastUpdated: Date.now() } : {}),
          error: p, loading: false, nextDelayMs: stop ? null : delay,
        }));
      }
      if (ok) delay = baseMs;
      if (!live || stop) return;
      timer = setTimeout(schedule, delay);
    };
    const schedule = () => {
      if (typeof document !== 'undefined' && document.hidden) { timer = setTimeout(schedule, delay); return; } // paused while the tab is hidden
      void run();
    };
    setState((s) => ({ ...s, loading: s.data === null }));
    void run();
    return () => { live = false; if (timer) clearTimeout(timer); };
  }, [load === null, tick, baseMs, maxMs]); // eslint-disable-line react-hooks/exhaustive-deps

  return { ...state, refresh };
}
