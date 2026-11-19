/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Double-submit protection: one submission in flight at a time (a synchronous ref, so two clicks in the same frame
 * cannot both start), a `busy` flag for the button label, and an Idempotency-Key that is STABLE for retries of the same
 * submission (same input fingerprint) and fresh once that submission succeeded or the input changed.
 */
import { useCallback, useRef, useState } from 'react';
import { newIdempotencyKey } from '../api/apiCommon';

export interface SubmitGuard {
  busy: boolean;
  /** Runs `fn` with the submission's key unless a submission is already in flight (then resolves to undefined). Errors are rethrown. */
  run: <R>(input: unknown, fn: (idempotencyKey: string) => Promise<R> | R) => Promise<R | undefined>;
  /** Forget the pending key (e.g. after the user discarded the draft). */
  reset: () => void;
}

export function useSubmitGuard(): SubmitGuard {
  const inFlight = useRef(false);
  const pending = useRef<{ fp: string; key: string } | null>(null);
  const [busy, setBusy] = useState(false);

  const run = useCallback(async <R,>(input: unknown, fn: (idempotencyKey: string) => Promise<R> | R): Promise<R | undefined> => {
    if (inFlight.current) return undefined;
    inFlight.current = true;
    setBusy(true);
    const fp = JSON.stringify(input ?? null);
    if (!pending.current || pending.current.fp !== fp) pending.current = { fp, key: newIdempotencyKey() };
    try {
      const out = await fn(pending.current.key);
      pending.current = null;
      return out;
    } finally {
      inFlight.current = false;
      setBusy(false);
    }
  }, []);

  const reset = useCallback(() => { pending.current = null; }, []);
  return { busy, run, reset };
}

/** Button label while saving, EN/FR. */
export const savingLabel = (language?: string) => (language === 'fr' ? 'Enregistrement…' : 'Saving…');
