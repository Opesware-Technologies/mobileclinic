/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Global "signed out / access refused" banner (D262). Renders nothing unless an API call answered 401 or 403, which can only
 * happen when the API runtime is configured and a module flag is ON (the existing switch pattern). Never retries, never
 * falls back offline and never shows a token: it states what was refused and what to do.
 */
import React, { useEffect, useState } from 'react';
import { getAuthProblem, subscribeAuthProblem, clearAuthProblem } from '../api/authState';

export const ApiAuthBanner: React.FC<{ language?: 'en' | 'fr' }> = ({ language = 'en' }) => {
  const [problem, setProblem] = useState(getAuthProblem());
  useEffect(() => subscribeAuthProblem(() => setProblem(getAuthProblem())), []);
  if (!problem) return null;
  const fr = language === 'fr';
  const signedOut = problem.status === 401;
  const text = signedOut
    ? (fr ? 'Session expirée : le serveur ne vous reconnaît plus. Reconnectez-vous ; aucune donnée n’a été enregistrée par la dernière action.'
          : 'Signed out: the server no longer accepts your session. Sign in again; the last action was not saved.')
    : (fr ? `Accès refusé (403) par le serveur pour ${problem.method} ${problem.path}. Votre rôle ne permet pas cette action ; rien n’a été modifié.`
          : `Access refused (403) by the server for ${problem.method} ${problem.path}. Your role does not allow this action; nothing was changed.`);
  return (
    <div role="alert" aria-live="assertive" data-testid="api-auth-banner"
      className={`m-3 p-3 rounded-xl border text-xs flex items-start justify-between gap-3 ${signedOut ? 'bg-rose-50 border-rose-300 text-rose-900' : 'bg-amber-50 border-amber-300 text-amber-900'}`}>
      <span>{text}</span>
      {!signedOut && (
        <button type="button" onClick={clearAuthProblem} className="px-2 py-1 border rounded shrink-0" aria-label={fr ? 'Fermer le message' : 'Dismiss message'}>
          {fr ? 'Fermer' : 'Dismiss'}
        </button>
      )}
    </div>
  );
};
