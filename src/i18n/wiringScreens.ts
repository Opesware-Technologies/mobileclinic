/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * English -> French labels for the server-wiring screens (money controls, vitals, scheduling/queue/referrals, ordering, approvals inbox,
 * rule policies). English is the key; a missing French entry falls back to English, never to an empty label. Wording only.
 */
const FR: Record<string, string> = {
  'Refresh': 'Actualiser', 'Loading…': 'Chargement…', 'Save': 'Enregistrer', 'Cancel': 'Annuler', 'Reason': 'Motif', 'Patient ID': 'Identifiant du patient',
  'Not recorded': 'Non renseigné', 'Status': 'Statut', 'Actions': 'Actions', 'None.': 'Aucun.', 'Load more': 'Charger plus',
  'Read-only: your role can view this screen but cannot act on it.': 'Lecture seule : votre rôle peut consulter cet écran mais pas y agir.',
  'This server screen is not enabled for your clinic. The existing screens of the app keep working.': 'Cet écran serveur n’est pas activé pour votre clinique. Les écrans existants de l’application continuent de fonctionner.',
  'The list below may be out of date.': 'La liste ci-dessous peut être périmée.',
  // money
  'Money controls': 'Contrôles financiers', 'Money rules': 'Règles financières', 'Refunds': 'Remboursements', 'Reconciliation': 'Rapprochement',
  'Price list and mobile-money proof rules are enforced': 'Les règles de liste de prix et de preuve de mobile money sont appliquées',
  'Enforced': 'Appliquées', 'Not enforced': 'Non appliquées', 'Set by tenant': 'Définies par la clinique', 'Default (not set by the clinic)': 'Par défaut (non défini par la clinique)',
  'Last changed by': 'Dernière modification par', 'Enforce the rules': 'Appliquer les règles', 'Written reason for this change': 'Motif écrit de ce changement',
  'A written reason is required.': 'Un motif écrit est obligatoire.', 'Money rules saved.': 'Règles financières enregistrées.',
  'Request a refund': 'Demander un remboursement', 'Payment ID': 'Identifiant du paiement', 'Amount (whole XAF)': 'Montant (XAF entiers)',
  'Amount must be a whole number of XAF above zero.': 'Le montant doit être un nombre entier de XAF supérieur à zéro.', 'Payment ID is required.': 'L’identifiant du paiement est obligatoire.',
  'Request refund': 'Demander le remboursement', 'Refund requested. A different supervisor must decide it before any money moves.': 'Remboursement demandé. Un autre superviseur doit en décider avant tout mouvement d’argent.',
  'Requested by': 'Demandé par', 'Amount': 'Montant', 'Decision reason': 'Motif de la décision', 'Approve': 'Approuver', 'Reject': 'Rejeter',
  'requested': 'demandé', 'approved': 'approuvé', 'rejected': 'rejeté', 'All': 'Tous',
  'Reason category': 'Catégorie de motif',
  'Overpayment': 'Trop-perçu',
  'Duplicate payment': 'Paiement en double',
  'Service not rendered': 'Prestation non réalisée',
  'Billing error': 'Erreur de facturation',
  'Insurance adjustment': 'Ajustement assurance',
  'Patient request': 'Demande du patient',
  'Other': 'Autre',
  'free text withheld for finance': 'texte libre masqué pour la finance',
  'Dual control: the person who requested a refund can never decide it.': 'Double contrôle : la personne qui a demandé un remboursement ne peut jamais en décider.',
  'Refund approved.': 'Remboursement approuvé.', 'Refund rejected.': 'Remboursement rejeté.',
  'Payments waiting for reconciliation': 'Paiements en attente de rapprochement', 'Statement reference': 'Référence du relevé', 'Note (optional)': 'Note (facultatif)', 'Mark reconciled': 'Marquer rapproché',
  'Statement reference is required.': 'La référence du relevé est obligatoire.', 'Payment reconciled.': 'Paiement rapproché.',
  'Nothing is waiting for reconciliation.': 'Rien n’attend de rapprochement.', 'Paid at': 'Payé le', 'Method': 'Mode', 'Payment': 'Paiement', 'Invoice': 'Facture',
  // vitals
  'Showing the vitals recorded on the server for this patient. A value that was not recorded is left blank.': 'Affichage des constantes enregistrées sur le serveur pour ce patient. Une valeur non enregistrée reste vide.',
  'The server history could not be loaded; showing the copy on this device.': 'L’historique du serveur n’a pas pu être chargé ; affichage de la copie de cet appareil.',
  'No vitals have been recorded for this patient.': 'Aucune constante n’a été enregistrée pour ce patient.',
  // scheduling
  'Appointments, queue and referrals': 'Rendez-vous, file d’attente et orientations', 'Appointments': 'Rendez-vous', 'Queue': 'File d’attente', 'Referrals': 'Orientations',
  'Book an appointment': 'Prendre un rendez-vous', 'Facility ID': 'Identifiant de l’établissement', 'Visit type code': 'Code du type de visite', 'Provider ID (optional)': 'Identifiant du praticien (facultatif)',
  'Room ID (optional)': 'Identifiant de la salle (facultatif)', 'Starts at': 'Début', 'Ends at': 'Fin', 'Channel': 'Canal', 'Book': 'Réserver',
  'Start and end time are required and the end must be after the start.': 'Les heures de début et de fin sont obligatoires et la fin doit suivre le début.',
  'Patient ID, facility and visit type are required.': 'Le patient, l’établissement et le type de visite sont obligatoires.', 'Appointment booked.': 'Rendez-vous réservé.',
  'Confirm': 'Confirmer', 'Check in': 'Enregistrer l’arrivée', 'No-show': 'Absent', 'Cancel appointment': 'Annuler le rendez-vous', 'Reason (optional)': 'Motif (facultatif)',
  'Starts': 'Début', 'Provider': 'Praticien', 'No appointments.': 'Aucun rendez-vous.',
  'Check a patient in to the queue': 'Enregistrer un patient dans la file', 'Service point code': 'Code du point de service', 'Add to queue': 'Ajouter à la file',
  'Ticket': 'Ticket', 'Service point': 'Point de service', 'Waiting (min)': 'Attente (min)', 'Wait target': 'Objectif d’attente', 'Call': 'Appeler', 'Serve': 'Servir', 'Exit': 'Sortir',
  'Wait target UNSET: the clinic has not configured one.': 'Objectif d’attente NON DÉFINI : la clinique n’en a pas configuré.', 'Nobody is in the queue.': 'Personne dans la file.',
  'Patient checked in to the queue.': 'Patient ajouté à la file.',
  'Refer a patient': 'Orienter un patient', 'Destination facility': 'Établissement de destination', 'Care level': 'Niveau de soins', 'Reason for referral': 'Motif de l’orientation',
  'Transport required': 'Transport nécessaire', 'Create referral': 'Créer l’orientation', 'Referral created.': 'Orientation créée.', 'Send': 'Envoyer', 'Accept': 'Accepter', 'Mark seen': 'Marquer vu', 'Close': 'Clore',
  'Patient, destination facility, care level and reason are required.': 'Le patient, l’établissement de destination, le niveau de soins et le motif sont obligatoires.', 'No open referrals.': 'Aucune orientation ouverte.',
  'Open referrals (not yet completed)': 'Orientations ouvertes (non terminées)', 'Recipient': 'Destinataire', 'Complete': 'Terminer',
  'Patient, recipient and reason are required.': 'Le patient, le destinataire et le motif sont obligatoires.',
  'Open referrals (not yet closed)': 'Orientations ouvertes (non closes)',
  // ordering
  'Orders and medication reconciliation': 'Ordonnances et réconciliation médicamenteuse', 'Order entry': 'Saisie des ordonnances', 'Verbal orders': 'Ordres verbaux', 'Medication reconciliation': 'Réconciliation médicamenteuse',
  'No dose, allergy or interaction check runs on this order. The prescriber is responsible for it.': 'Aucun contrôle de dose, d’allergie ou d’interaction n’est effectué sur cette ordonnance. Le prescripteur en est responsable.',
  'Encounter ID': 'Identifiant de la consultation', 'Prescriber licence number': 'Numéro de licence du prescripteur', 'Signature reference': 'Référence de signature',
  'Medication ID': 'Identifiant du médicament', 'Medication name': 'Nom du médicament', 'Dosage': 'Posologie', 'Frequency': 'Fréquence', 'Duration (days)': 'Durée (jours)', 'Quantity': 'Quantité', 'Instructions': 'Instructions',
  'Add line': 'Ajouter une ligne', 'Remove line': 'Retirer la ligne', 'Sign and send order': 'Signer et envoyer l’ordonnance', 'Order sent.': 'Ordonnance envoyée.',
  'Encounter, licence number, signature reference and at least one complete line are required.': 'La consultation, le numéro de licence, la référence de signature et au moins une ligne complète sont obligatoires.',
  'Line {n}': 'Ligne {n}', 'Recent orders': 'Ordonnances récentes', 'State': 'État',
  'Record a verbal order': 'Enregistrer un ordre verbal', 'Order text': 'Texte de l’ordre', 'Prescriber ID': 'Identifiant du prescripteur', 'Channel (verbal or telephone)': 'Canal (verbal ou téléphone)', 'verbal': 'verbal', 'telephone': 'téléphone',
  'Order was read back to the prescriber': 'L’ordre a été relu au prescripteur', 'Read-back must be confirmed.': 'La relecture doit être confirmée.', 'Verbal order recorded. The named prescriber must co-sign it.': 'Ordre verbal enregistré. Le prescripteur désigné doit le cosigner.',
  'Co-sign': 'Cosigner', 'Reject order': 'Rejeter l’ordre', 'Overdue': 'En retard', 'Order': 'Ordre', 'Only the prescriber named on the order can co-sign it, never the person who recorded it.': 'Seul le prescripteur désigné sur l’ordre peut le cosigner, jamais la personne qui l’a enregistré.',
  'Verbal order co-signed.': 'Ordre verbal cosigné.', 'Verbal order rejected.': 'Ordre verbal rejeté.', 'Recorded': 'Enregistré', 'No verbal orders.': 'Aucun ordre verbal.',
  'Start a reconciliation': 'Commencer une réconciliation', 'Context': 'Contexte', 'outpatient': 'ambulatoire', 'admission': 'admission', 'transfer': 'transfert', 'discharge': 'sortie',
  'Source': 'Source', 'Decision': 'Décision', 'Note': 'Note', 'Dose': 'Dose', 'Start': 'Commencer', 'Save lines': 'Enregistrer les lignes', 'Complete reconciliation': 'Terminer la réconciliation',
  'Reconciliation started.': 'Réconciliation commencée.', 'Lines saved.': 'Lignes enregistrées.', 'Reconciliation completed.': 'Réconciliation terminée.', 'Open': 'Ouvrir', 'No reconciliations.': 'Aucune réconciliation.',
  'The platform suggests nothing: you decide every line.': 'La plateforme ne suggère rien : vous décidez de chaque ligne.', 'Every line needs a decision before completing.': 'Chaque ligne nécessite une décision avant de terminer.',
  'patient_reported': 'déclaré par le patient', 'prescription': 'ordonnance', 'pharmacy_record': 'dossier de pharmacie', 'other': 'autre',
  'unreviewed': 'non revu', 'continue': 'continuer', 'stop': 'arrêter', 'change': 'modifier', 'draft': 'brouillon', 'completed': 'terminée',
  // approvals inbox
  'Approvals inbox': 'Boîte d’approbations', 'Items waiting for a decision from you or a colleague, gathered from the screens enabled for your clinic.': 'Éléments en attente d’une décision de votre part ou d’un collègue, issus des écrans activés pour votre clinique.',
  'Source: refunds': 'Source : remboursements', 'Source: verbal orders': 'Source : ordres verbaux', 'Source: payment reconciliation': 'Source : rapprochement des paiements', 'Source: rule policies': 'Source : politiques de règles',
  'Nothing is waiting for approval.': 'Rien n’attend d’approbation.', 'Refund request': 'Demande de remboursement', 'Verbal order to co-sign': 'Ordre verbal à cosigner', 'Payment to reconcile': 'Paiement à rapprocher', 'Rule change proposal': 'Proposition de changement de règle',
  'Some sources could not be loaded:': 'Certaines sources n’ont pas pu être chargées :', 'Review': 'Examiner', 'No approval source is enabled for your clinic.': 'Aucune source d’approbation n’est activée pour votre clinique.',
  // rule policies
  'Rule policies': 'Politiques de règles', 'Rule family': 'Famille de règles', 'Rule': 'Règle', 'Version in force': 'Version en vigueur', 'Pending proposals': 'Propositions en attente', 'Latest version': 'Dernière version',
  'Parameters in force': 'Paramètres en vigueur', 'Default parameters': 'Paramètres par défaut', 'Version history': 'Historique des versions', 'Propose a new version': 'Proposer une nouvelle version',
  'Label': 'Libellé', 'Sign-off reference': 'Référence de validation', 'Effective from (optional)': 'En vigueur à partir de (facultatif)', 'Parameters (JSON object)': 'Paramètres (objet JSON)',
  'Parameters must be a JSON object.': 'Les paramètres doivent être un objet JSON.', 'Label and sign-off reference are required.': 'Le libellé et la référence de validation sont obligatoires.',
  'Propose (draft)': 'Proposer (brouillon)', 'Draft proposed. A different admin must approve it before anything changes.': 'Brouillon proposé. Un autre administrateur doit l’approuver avant tout changement.',
  'Maker': 'Auteur', 'Checker': 'Vérificateur', 'Version': 'Version', 'Decision note (optional)': 'Note de décision (facultatif)', 'Version approved.': 'Version approuvée.', 'Version rejected.': 'Version rejetée.',
  'Approval is by a different admin than the proposer; the server refuses otherwise.': 'L’approbation est faite par un autre administrateur que l’auteur ; le serveur refuse sinon.',
  'This version changed since you opened it (412). It was reloaded: check it and try again.': 'Cette version a changé depuis votre ouverture (412). Elle a été rechargée : vérifiez et réessayez.',
  'Select a rule family.': 'Sélectionnez une famille de règles.', 'Using the built-in default': 'Valeur par défaut intégrée',
};
export type WpLanguage = 'en' | 'fr';
const EN = (en: string): string => en;
const FRT = (en: string): string => FR[en] ?? en;
/** Returns a STABLE function per language (safe in hook dependency lists). */
export const wpT = (language: WpLanguage | string | undefined): ((en: string) => string) => (language === 'fr' ? FRT : EN);
export const WP_FR_KEYS = Object.keys(FR);

/* Call-site picker used by the server-backed panels from main: `t('Save', 'Enregistrer')`. */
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
