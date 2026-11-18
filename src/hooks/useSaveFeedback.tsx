/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Consistent save feedback: a success toast (role=status, auto-dismiss) and an error banner (role=alert, stays until
 * dismissed or the next attempt). Error text comes from toProblemInfo (server detail, never stack traces).
 */
import React, { useCallback, useEffect, useRef, useState } from 'react';
import { toProblemInfo } from '../api/apiCommon';

export function useSaveFeedback(language?: string) {
  const [toast, setToast] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);
  useEffect(() => () => { if (timer.current) clearTimeout(timer.current); }, []);

  const success = useCallback((msg: string) => {
    setError(null); setToast(msg);
    if (timer.current) clearTimeout(timer.current);
    timer.current = setTimeout(() => setToast(null), 4000);
  }, []);
  const fail = useCallback((what: string, e?: unknown) => {
    setToast(null);
    setError(e === undefined ? what : `${what}: ${toProblemInfo(e).message}`);
  }, []);
  const clear = useCallback(() => { setError(null); setToast(null); }, []);

  const view = (
    <>
      {error && (
        <div role="alert" className="flex items-start justify-between gap-3 p-3 rounded-lg border border-red-300 bg-red-50 text-red-900 text-sm">
          <span>{error}</span>
          <button type="button" onClick={() => setError(null)} className="underline font-semibold shrink-0">{language === 'fr' ? 'Fermer' : 'Dismiss'}</button>
        </div>
      )}
      {toast && (
        <div role="status" aria-live="polite" className="fixed bottom-4 right-4 z-50 max-w-sm p-3 rounded-lg border border-emerald-300 bg-white text-emerald-900 text-sm">
          {toast}
        </div>
      )}
    </>
  );
  return { toast, error, success, fail, clear, view };
}
