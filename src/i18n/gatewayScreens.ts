/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * English -> French labels for the API-mode payment gateway screens. English is the key; a missing entry falls back to English.
 */
const FR: Record<string, string> = {
  'Gateway ping': 'Test de la passerelle', 'Gateway settings saved on the server.': 'Paramètres de la passerelle enregistrés sur le serveur.',
  'Gateways could not be loaded from the server.': 'Impossible de charger les passerelles depuis le serveur.',
  'The server rejected the change. Nothing was changed.': 'Le serveur a refusé la modification. Rien n’a été modifié.',
  'The USSD test simulation is not available in API mode. Nothing was recorded.': 'La simulation de test USSD n’est pas disponible en mode API. Rien n’a été enregistré.',
  'Manual mobile-money entry': 'Saisie manuelle Mobile Money',
  'Transaction reference (from the SMS or receipt)': 'Référence de transaction (du SMS ou du reçu)',
  'A transaction reference is required.': 'Une référence de transaction est requise.',
  'Record manual entry': 'Enregistrer la saisie manuelle',
  'Reconciliation': 'Rapprochement', 'Pending reconciliation': 'Rapprochement en attente', 'Reconciled': 'Rapproché', 'Failed': 'Échec',
  'Recorded with reference {ref}. Status: pending reconciliation. A cashier must confirm it against the operator statement; no payment was posted to the invoice.':
    'Enregistré avec la référence {ref}. Statut : rapprochement en attente. Un caissier doit le confirmer avec le relevé de l’opérateur ; aucun paiement n’a été imputé à la facture.',
  'Gateway log': 'Journal de la passerelle', 'Reference': 'Référence', 'No gateway log entries.': 'Aucune entrée dans le journal.',
  'Server unreachable or refused. Nothing was recorded.': 'Serveur injoignable ou refus. Rien n’a été enregistré.',
};
export const gatewayT = (language: string | undefined) => (en: string): string => (language === 'fr' ? FR[en] ?? en : en);
export const GATEWAY_FR_KEYS = Object.keys(FR);
