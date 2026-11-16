/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * English / French picker for the server-backed panels. Each string is written next to its French wording at the call site: `t('Save', 'Enregistrer')`.
 * Anything other than 'fr' shows English. Wording only; no behaviour depends on it.
 */
export type WiringLanguage = 'en' | 'fr';
export const tr = (language: string | undefined) => (en: string, fr: string): string => (language === 'fr' ? fr : en);

import { wfT } from './workflowScreens';
const FR_PROBLEM: Record<string, string> = {
  'Conflict (409): the server refused this change.': 'Conflit (409) : le serveur a refusé cette modification.',
  'The record was changed by someone else. Reload the list and try again.': 'L’enregistrement a été modifié par quelqu’un d’autre. Actualisez la liste et réessayez.',
  'Not accepted (422): the server rejected this input.': 'Non accepté (422) : le serveur a rejeté cette saisie.',
};
/** Translator for the fixed problem sentences used by registerProblemText (403/404/network come from the workflow screens map). */
export const problemT = (language: string | undefined) => (en: string): string => (language === 'fr' && FR_PROBLEM[en]) || wfT(language)(en);
