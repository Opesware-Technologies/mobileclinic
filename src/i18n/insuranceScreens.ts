/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * English -> French labels for the API-mode insurance screens. Missing entry falls back to English.
 */
const FR: Record<string, string> = {
  'Policies could not be loaded from the server.': 'Impossible de charger les polices depuis le serveur.',
  'A reason is required for a paper-certificate override.': 'Un motif est requis pour une dérogation sur certificat papier.',
  'Verification result': 'Résultat de la vérification',
  'The server refused the request. Nothing was changed.': 'Le serveur a refusé la demande. Rien n’a été modifié.',
  'Override reason (paper certificate)': 'Motif de la dérogation (certificat papier)',
};
export const insuranceT = (language: string | undefined) => (en: string): string => (language === 'fr' ? FR[en] ?? en : en);
export const INSURANCE_FR_KEYS = Object.keys(FR);
