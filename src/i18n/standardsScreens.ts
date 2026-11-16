/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * English / French labels for the generic standards-assessment screen. English is the key; a missing French entry falls back to English.
 * Wording only: no behaviour depends on these strings. Placeholders {n} {x} are replaced by the screen.
 */
import type { RegLanguage } from './registerScreens';

const FR: Record<string, string> = {
  'Standards assessments': 'Évaluations selon les normes',
  'Module': 'Module', 'Facility ID': 'Identifiant de l’établissement',
  'Standards': 'Normes', 'Assessments': 'Évaluations', 'Rule settings': 'Paramètres des règles',
  'Rule': 'Règle', 'Standard': 'Norme', 'Edition': 'Édition', 'Citation': 'Référence',
  'Choose a rule': 'Choisir une règle', 'New assessment': 'Nouvelle évaluation', 'Save assessment': 'Enregistrer l’évaluation',
  'Subject reference': 'Référence du sujet', 'Patient ID': 'Identifiant du patient',
  'Input type': 'Type de saisie', 'Number': 'Nombre', 'Yes / no': 'Oui / non', 'Text': 'Texte', 'Yes': 'Oui', 'No': 'Non',
  'Leave a value empty to omit it. The server refuses unknown or out-of-range values.': 'Laissez une valeur vide pour l’omettre. Le serveur refuse les valeurs inconnues ou hors plage.',
  'Enter a valid number for {x}.': 'Saisissez un nombre valide pour {x}.',
  'Facility ID and rule are required.': 'L’identifiant de l’établissement et la règle sont obligatoires.',
  'Assessment saved.': 'Évaluation enregistrée.',
  'Score': 'Score', 'Band': 'Catégorie', 'Flags': 'Alertes', 'None': 'Aucune', 'Rule edition': 'Édition de la règle', 'Status': 'Statut', 'Recorded': 'Enregistrée', 'Reviewed': 'Revue',
  'Inputs': 'Saisies', 'Parameters in force': 'Paramètres en vigueur', 'Recorded by': 'Enregistrée par', 'Reviewed by': 'Revue par',
  'Review': 'Revue', 'Review note': 'Note de revue', 'Mark as reviewed': 'Marquer comme revue',
  'A note is required because this assessment has flags.': 'Une note est obligatoire car cette évaluation comporte des alertes.',
  'Review saved.': 'Revue enregistrée.',
  'All statuses': 'Tous les statuts', 'Filter by status': 'Filtrer par statut', 'Filter by rule': 'Filtrer par règle', 'All rules': 'Toutes les règles',
  'Refresh': 'Actualiser', 'Load more': 'Charger plus', 'Loading…': 'Chargement…', 'Nothing recorded yet.': 'Rien n’est encore enregistré.',
  'Read-only: your role can view assessments but cannot record or review them.': 'Lecture seule : votre rôle peut consulter les évaluations mais pas les enregistrer ni les réviser.',
  'Your role cannot open this screen.': 'Votre rôle ne peut pas ouvrir cet écran.',
  'Clinic parameters for this rule. Values are text (numbers as text). Admin only.': 'Paramètres de la clinique pour cette règle. Les valeurs sont du texte (nombres en texte). Administrateur uniquement.',
  'Save parameters': 'Enregistrer les paramètres', 'Parameters saved.': 'Paramètres enregistrés.', 'Not set': 'Non défini', 'Version': 'Version',
  'This rule has no clinic parameters.': 'Cette règle n’a pas de paramètres de clinique.',
  'Could not load: {x}': 'Chargement impossible : {x}',
  'No module with this screen is enabled for your clinic.': 'Aucun module avec cet écran n’est activé pour votre clinique.',
};

export function standardsT(language: RegLanguage): (s: string, x?: string) => string {
  return (s, x) => (language === 'fr' ? FR[s] ?? s : s).replace('{x}', x ?? '');
}
export const STANDARDS_FR_KEYS = Object.keys(FR);
/** Every English string the screen uses (kept in sync by the test). */
