/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Client hook for KERNEL routes (identity, user memberships, sync review): they have no `api.<module>` flag on the server, so the
 * screen is available whenever the typed API runtime is configured (VITE_OPES_API_BASE_URL). With no runtime the hook returns null and the
 * screen only explains that the server API is not configured (there is no offline version). Server refusals (403, 404, 409, 422)
 * are always shown by the screen; nothing falls back silently.
 */
import { useEffect, useMemo, useState } from 'react';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from './apiRuntime';
import { toProblemInfo, type Client } from './apiCommon';

export function useRuntimeApi<A>(factory: (client: Client) => A): A | null {
  const [version, setVersion] = useState(getApiRuntimeVersion());
  useEffect(() => subscribeApiRuntime(() => setVersion(getApiRuntimeVersion())), []);
  return useMemo<A | null>(() => {
    const rt = getApiRuntime();
    return rt ? factory(rt.client) : null;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [version]);
}

/** Refusal wording that explains the three most common first-time causes (shown with the server's own detail). */
export function refusalHint(status: number, language: 'en' | 'fr'): string {
  const fr = language === 'fr';
  if (status === 403) return fr ? 'Votre rôle n’autorise pas cette action.' : 'Your role does not allow this action.';
  if (status === 404) return fr ? 'Introuvable, ou ce module est désactivé sur le serveur.' : 'Not found, or this module is switched off on the server.';
  if (status === 409) return fr ? 'Conflit : l’état a changé ou existe déjà. Rechargez puis réessayez.' : 'Conflict: the state changed or already exists. Reload and try again.';
  if (status === 422 || status === 400) return fr ? 'Données refusées par le serveur. Corrigez-les puis réessayez.' : 'The server refused the data. Correct it and try again.';
  return '';
}

/** One readable line for any failure: hint for the status, the server's own detail, and the HTTP status. Never includes tokens. */
export function describeProblem(e: unknown, language: 'en' | 'fr'): string {
  const p = toProblemInfo(e);
  const hint = refusalHint(p.status, language);
  return `${hint ? `${hint} ` : ''}${p.message} (${p.status ? `HTTP ${p.status}` : (language === 'fr' ? 'réseau' : 'network')})`;
}
