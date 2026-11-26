/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Pieces shared by the ED and theatre board actions: the signed-in user (AuthProvider only; never a fixed or sample name),
 * the EN/FR text for the shared patient picker and the server-refusal sentences, and a hook that runs one board action with busy / error
 * state. Developed by Opes Health Systems
 */
import { useCallback, useRef, useState } from 'react';
import { useAuth } from '../../context/AuthContext.tsx';
import { newIdempotencyKey, toProblemInfo } from '../../api/apiCommon';
import { registerProblemText } from '../../api/registerProblem';

export type Lang = 'en' | 'fr';
export const tr = (l: Lang, en: string, fr: string) => (l === 'fr' ? fr : en);

export interface SignedInUser { id?: string; name: string }

/** The signed-in user, or null when nobody is known (the "assign to me" choice is then not offered). */
export function useSignedInUser(override?: SignedInUser | null): SignedInUser | null {
  let auth: ReturnType<typeof useAuth> | null = null;
  try { auth = useAuth(); } catch { auth = null; }
  if (override !== undefined) return override;
  const u = auth?.currentUser;
  const name = u?.fullName?.trim();
  return name ? { id: u?.id || undefined, name } : null;
}

const FR: Record<string, string> = {
  Facility: 'Établissement',
  'Clear patient': 'Retirer le patient',
  'Search by name or clinic number': 'Rechercher par nom ou numéro de dossier',
  'Search patients': 'Rechercher',
  'Patient ID': 'Identifiant patient',
  'Use this patient': 'Utiliser ce patient',
  'Patient search is not enabled for your clinic: type the patient ID.': 'La recherche de patients n’est pas activée pour votre établissement : saisissez l’identifiant du patient.',
  'No patient found.': 'Aucun patient trouvé.',
  'Search results': 'Résultats',
  'Access refused (403): your role is not allowed to do this. Nothing was changed.': 'Accès refusé (403) : votre rôle ne permet pas cette action. Rien n’a été modifié.',
  'Conflict (409): the server refused this change.': 'Conflit (409) : le serveur a refusé cette modification.',
  'The record was changed by someone else. Reload the list and try again.': 'Le dossier a été modifié par quelqu’un d’autre. Le tableau a été rechargé : réessayez.',
  'Not accepted (422): the server rejected this input.': 'Refusé (422) : le serveur a rejeté cette saisie.',
  'Not available: the server does not know this item or the module is not enabled for your clinic.': 'Indisponible : le serveur ne connaît pas cet élément ou le module n’est pas activé pour votre établissement.',
  'The server cannot be reached. Nothing was saved. Pressing the button again is safe.': 'Le serveur est injoignable. Rien n’a été enregistré. Vous pouvez réessayer sans risque.',
};
export const boardT = (l: Lang) => (s: string) => (l === 'fr' ? FR[s] ?? s : s);

/**
 * Runs one server action: busy flag, readable error (403/409/412/422/network), and a per-submission Idempotency-Key that stays the same
 * across retries of the same dialog and is renewed after a success. `onChanged` runs after a success (the board closes the dialog and
 * reloads there); a 412 calls `onStale` (the board reloads and the open dialog gets the current version, so a retry can succeed).
 */
export function useBoardAction(language: Lang, onChanged: () => void, onStale?: () => void) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const key = useRef(newIdempotencyKey());
  const run = useCallback(async <T,>(fn: (idempotencyKey: string) => Promise<T>): Promise<T | null> => {
    setBusy(true); setError(null);
    try {
      const out = await fn(key.current);
      key.current = newIdempotencyKey();
      onChanged();
      return out;
    } catch (e) {
      const p = toProblemInfo(e);
      setError(registerProblemText(p, boardT(language)));
      if (p.kind === 'precondition_failed') onStale?.();
      return null;
    } finally { setBusy(false); }
  }, [language, onChanged, onStale]);
  const reset = useCallback(() => { setError(null); key.current = newIdempotencyKey(); }, []);
  return { busy, error, run, reset };
}

/** Value for a datetime-local input (local time, minutes). */
export const toLocalInput = (ms: number) => {
  const d = new Date(ms);
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}`;
};
