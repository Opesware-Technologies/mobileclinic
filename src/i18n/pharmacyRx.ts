/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * English -> French labels for the server prescription-order and FEFO stock panels. English is the key; a missing entry falls back to English.
 */
const FR: Record<string, string> = {
  'Prescription orders (server)': 'Ordonnances (serveur)', 'State': 'État', 'All': 'Toutes', 'Refresh': 'Actualiser',
  'ordered': 'prescrite', 'pharmacist_verified': 'vérifiée par le pharmacien', 'partially_dispensed': 'partiellement dispensée', 'dispensed': 'dispensée', 'cancelled': 'annulée', 'rejected': 'rejetée',
  'No prescription orders.': 'Aucune ordonnance.', 'Encounter ID': 'Identifiant de la consultation', 'Prescriber licence number': 'Numéro de licence du prescripteur',
  'Signature reference': 'Référence de signature', 'Medication (stock item id)': 'Médicament (identifiant du stock)', 'Medication name': 'Nom du médicament', 'Quantity': 'Quantité',
  'Dosage': 'Posologie', 'Frequency': 'Fréquence', 'Create order': 'Créer l’ordonnance', 'Encounter, licence, signature, medication and a quantity of at least 1 are required.': 'La consultation, la licence, la signature, le médicament et une quantité d’au moins 1 sont obligatoires.',
  'Order created.': 'Ordonnance créée.', 'Verify': 'Vérifier', 'Reject': 'Rejeter', 'Cancel order': 'Annuler l’ordonnance', 'Reason': 'Motif', 'A reason is required.': 'Un motif est obligatoire.',
  'Dispense': 'Dispenser', 'Return': 'Retour', 'Ordered': 'Prescrit', 'Dispensed': 'Dispensé', 'Returned': 'Retourné', 'Patient': 'Patient', 'Not recorded': 'Non renseigné',
  'Enter a quantity of at least 1 on at least one line.': 'Saisissez une quantité d’au moins 1 sur au moins une ligne.',
  'Dispensed. Stock was deducted by the server.': 'Dispensé. Le stock a été déduit par le serveur.',
  'Short of stock: {n} unit(s) could not be supplied and are recorded as a shortfall.': 'Stock insuffisant : {n} unité(s) n’ont pas pu être fournies et sont enregistrées comme déficit.',
  'No clinic tariff for a billed line: it is flagged unpriced for the cashier.': 'Aucun tarif de la clinique pour une ligne facturée : elle est signalée « sans prix » pour la caisse.',
  'Already applied earlier: nothing was supplied or billed again.': 'Déjà appliqué précédemment : rien n’a été fourni ni facturé de nouveau.',
  'Return recorded.': 'Retour enregistré.', 'Someone else changed this order. The list was reloaded; check it and try again.': 'Quelqu’un d’autre a modifié cette ordonnance. La liste a été rechargée ; vérifiez-la et réessayez.',
  'Dispensing history': 'Historique des dispensations', 'Could not load prescription orders from the server': 'Impossible de charger les ordonnances depuis le serveur',
  'Nothing was saved': 'Rien n’a été enregistré', 'Rejected': 'Rejetée', 'Cancelled': 'Annulée',
  'FEFO stock (server)': 'Stock FEFO (serveur)', 'Lot': 'Lot', 'Select a lot': 'Choisir un lot', 'Recommended lot (first to expire)': 'Lot recommandé (premier à expirer)',
  'No usable lot for this medication.': 'Aucun lot utilisable pour ce médicament.', 'Usable lots': 'Lots utilisables', 'Expiry': 'Péremption',
  'Dispense from stock': 'Dispenser depuis le stock', 'Dispensing facility ID': 'Identifiant de l’établissement de dispensation', 'Chosen lot (optional)': 'Lot choisi (facultatif)',
  'Override reason (needed when not the recommended lot)': 'Motif de dérogation (requis hors lot recommandé)',
  'Facility and a quantity of at least 1 are required.': 'L’établissement et une quantité d’au moins 1 sont obligatoires.',
  'Stock deducted: {n} unit(s).': 'Stock déduit : {n} unité(s).', 'Change lot status': 'Changer le statut du lot', 'Status': 'Statut',
  'available': 'disponible', 'quarantined': 'en quarantaine', 'recalled': 'rappelé', 'expired': 'périmé', 'Expiry date (only if the lot has none)': 'Date de péremption (seulement si le lot n’en a pas)',
  'Lot status changed.': 'Statut du lot modifié.', 'Apply': 'Appliquer',
};
export type RxLanguage = 'en' | 'fr';
export const rxT = (language: string | undefined) => (en: string): string => (language === 'fr' ? FR[en] ?? en : en);
export const RX_FR_KEYS = Object.keys(FR);
