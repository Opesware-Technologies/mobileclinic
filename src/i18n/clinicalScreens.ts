/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * English / French labels for the patient-bound clinical form screen (D800-D819). English is the key; a missing French entry falls back to the
 * register screen's French (shared sentences such as refusals) and then to English, never to an empty label. Module names are the blueprint
 * titles ("OPES Health Platform - Master Blueprint of Modules, Forms & Reports", Part 1; a test compares them with that file). Form kinds are
 * shown as readable codes (not translated: the blueprint form names are the clinic's vocabulary). Wording only: no behaviour depends on them.
 */
import { regT } from './registerScreens';

export type ClinLanguage = 'en' | 'fr';

/** module key -> blueprint module number, English blueprint title, French label. */
export const CLINICAL_MODULE_NAMES: Record<string, { number: number; en: string; fr: string }> = {
  consent: { number: 4, en: 'Consent & e-Signature Management', fr: 'Gestion des consentements et signatures électroniques' },
  clinician_inbox: { number: 6, en: 'Clinician Workspace & Task Inbox', fr: 'Espace du clinicien et boîte de tâches' },
  anatomic_pathology: { number: 13, en: 'Anatomic Pathology & Cytology', fr: 'Anatomie pathologique et cytologie' },
  procedure_diagnostics: { number: 15, en: 'Procedure & Functional Diagnostics Suite', fr: 'Explorations fonctionnelles et actes diagnostiques' },
  blood_bank: { number: 17, en: 'Blood Bank & Transfusion', fr: 'Banque de sang et transfusion' },
  emergency: { number: 20, en: 'Emergency Department', fr: 'Service des urgences' },
  theatre: { number: 22, en: 'Operating Theatre, Anaesthesia & Surgery', fr: 'Bloc opératoire, anesthésie et chirurgie' },
  neonatal: { number: 24, en: 'Paediatrics, Neonatology & NICU', fr: 'Pédiatrie, néonatologie et réanimation néonatale' },
  dental: { number: 25, en: 'Dental & Oral Health', fr: 'Santé bucco-dentaire' },
  ophthalmology: { number: 26, en: 'Ophthalmology & Optometry', fr: 'Ophtalmologie et optométrie' },
  ent: { number: 27, en: 'ENT & Audiology', fr: 'ORL et audiologie' },
  oncology: { number: 28, en: 'Oncology, Chemotherapy & Radiation Oncology', fr: 'Oncologie, chimiothérapie et radiothérapie' },
  nephrology: { number: 29, en: 'Nephrology, Urology & Dialysis', fr: 'Néphrologie, urologie et dialyse' },
  cardiology: { number: 30, en: 'Cardiology, Pulmonology & Anticoagulation Clinic', fr: 'Cardiologie, pneumologie et clinique d’anticoagulation' },
  neurology: { number: 31, en: 'Neurology, Sleep Medicine & Genetics', fr: 'Neurologie, médecine du sommeil et génétique' },
  behavioural_health: { number: 32, en: 'Behavioural Health & Psychiatry', fr: 'Santé comportementale et psychiatrie' },
  rehabilitation: { number: 33, en: 'Physiotherapy, Rehabilitation, Prosthetics & Orthotics', fr: 'Kinésithérapie, rééducation, prothèses et orthèses' },
};

export function clinicalModuleName(module: string, language: ClinLanguage): string {
  const n = CLINICAL_MODULE_NAMES[module];
  if (!n) return module.replace(/_/g, ' ');
  return language === 'fr' ? n.fr : n.en;
}

const COLLECTION_LABELS: Record<string, { en: string; fr: string }> = {
  records: { en: 'Records', fr: 'Enregistrements' },
  forms: { en: 'Forms', fr: 'Formulaires' },
  cases: { en: 'Theatre cases', fr: 'Interventions au bloc' },
  visits: { en: 'ED visits', fr: 'Passages aux urgences' },
  units: { en: 'Blood unit register', fr: 'Registre des poches de sang' },
  tasks: { en: 'Tasks', fr: 'Tâches' },
};
export function clinicalCollectionLabel(_module: string, collection: string, language: ClinLanguage): string {
  const l = COLLECTION_LABELS[collection] ?? { en: collection, fr: collection };
  return language === 'fr' ? l.fr : l.en;
}

const FR: Record<string, string> = {
  'Clinical modules': 'Modules cliniques',
  'Counts': 'Comptages', 'Regimen catalogue': 'Catalogue des protocoles',
  'Patient filter': 'Filtre patient',
  'Patient': 'Patient', 'Facility': 'Établissement', 'Clear patient': 'Retirer le patient', 'Search by name or clinic number': 'Rechercher par nom ou numéro de clinique',
  'Search patients': 'Rechercher des patients', 'Search results': 'Résultats de la recherche', 'No patient found.': 'Aucun patient trouvé.',
  'Patient ID': 'Identifiant du patient', 'Use this patient': 'Utiliser ce patient',
  'Patient search is not enabled for your clinic: type the patient ID.': 'La recherche de patients n’est pas activée pour votre clinique : saisissez l’identifiant du patient.',
  'Read-only: your role can view these records but cannot change them.': 'Lecture seule : votre rôle peut consulter ces enregistrements mais pas les modifier.',
  'Reference': 'Référence', 'Notes': 'Notes', 'Summary': 'Résumé', 'Task type': 'Type de tâche', 'Assigned clinician': 'Clinicien assigné', 'Priority': 'Priorité',
  'Facility log': 'Registre d’établissement', 'Signed': 'Signé', 'Withdrawn': 'Retiré', 'Sign': 'Signer', 'Withdraw': 'Retirer', 'Confirm': 'Confirmer',
  'Confirm withdrawal': 'Confirmer le retrait', 'Reason (optional)': 'Motif (facultatif)',
  'A withdrawn record is kept with who withdrew it and when. This cannot be undone.': 'Un enregistrement retiré est conservé avec l’auteur du retrait et l’heure. Cette action est irréversible.',
  'Record withdrawn. It is kept with who withdrew it and when.': 'Enregistrement retiré. Il est conservé avec l’auteur du retrait et l’heure.',
  'Outcome': 'Issue', 'Choose an outcome: the server requires it on the last status.': 'Choisissez une issue : le serveur l’exige sur le dernier statut.',
  'Signatories': 'Signataires', 'Signatory role': 'Rôle du signataire', 'Signatory name': 'Nom du signataire', 'Add signatory': 'Ajouter un signataire', 'Remove signatory': 'Retirer le signataire',
  'Name at least one signatory to sign.': 'Nommez au moins un signataire pour signer.', 'Guardian': 'Tuteur', 'Witness': 'Témoin',
  'Choose a patient first: this form is recorded against one patient.': 'Choisissez d’abord un patient : ce formulaire est enregistré pour un seul patient.',
  'A facility ID is required for a log without a patient.': 'Un identifiant d’établissement est obligatoire pour un registre sans patient.',
  'A reference (for example the unit number) is required.': 'Une référence (par exemple le numéro de poche) est obligatoire.',
  'Unit number (reference)': 'Numéro de poche (référence)', 'Form version': 'Version du formulaire', 'Regimen (from the clinic catalogue)': 'Protocole (catalogue de la clinique)', 'None': 'Aucun',
  'Facility ID (log without a patient)': 'Identifiant d’établissement (registre sans patient)', 'Linked patient (mother), optional': 'Patient lié (mère), facultatif',
  'Answers': 'Réponses', 'Answers are free-form: the blueprint lists no fields for this form. Add the keys your clinic needs. Nothing is scored or totalled.': 'Les réponses sont libres : le plan directeur ne liste aucun champ pour ce formulaire. Ajoutez les clés dont votre clinique a besoin. Rien n’est noté ni totalisé.',
  'Assignee and both summaries (English and French) are required.': 'Le clinicien assigné et les deux résumés (anglais et français) sont obligatoires.',
  'Task code (optional)': 'Code de tâche (facultatif)', 'Summary (English)': 'Résumé (anglais)', 'Summary (French)': 'Résumé (français)',
  'A new task is always pending. Which events create tasks automatically is not decided yet.': 'Une nouvelle tâche est toujours en attente. Les événements qui créent des tâches automatiquement ne sont pas encore décidés.',
  'Counts only, as computed by the server. No patient details are shown here.': 'Comptages uniquement, calculés par le serveur. Aucun détail patient n’est affiché ici.',
  'Run report': 'Lancer le rapport', 'Distinct patients': 'Patients distincts', 'Choose a start date that is not after the end date.': 'Choisissez une date de début qui n’est pas postérieure à la date de fin.',
  'The regimen catalogue is the clinic’s own list and is empty until an administrator adds entries. A regimen is a reference only: no dose, cycle or body-surface figure is computed from it.': 'Le catalogue des protocoles est la liste propre à la clinique et reste vide tant qu’un administrateur n’ajoute pas d’entrées. Un protocole n’est qu’une référence : aucune dose, aucun cycle ni aucune surface corporelle n’en est calculé.',
  'Read-only: only an administrator can change the regimen catalogue.': 'Lecture seule : seul un administrateur peut modifier le catalogue des protocoles.',
  'Add regimen': 'Ajouter un protocole', 'Regimen': 'Protocole', 'Regimen name': 'Nom du protocole', 'Description': 'Description', 'Save regimen': 'Enregistrer le protocole',
  'Regimen saved.': 'Protocole enregistré.', 'A name is required.': 'Un nom est obligatoire.', 'No regimens defined yet.': 'Aucun protocole défini pour le moment.',
};

export function clinT(language: ClinLanguage): (s: string) => string {
  const reg = regT(language);
  return (s) => (language === 'fr' ? FR[s] ?? reg(s) : s);
}
export const CLIN_FR_KEYS = Object.keys(FR);
