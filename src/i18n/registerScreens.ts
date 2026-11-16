/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * English / French labels for the generic register module screen (D780-D799). English is the key; a missing French entry falls back to
 * English, never to an empty label. Module names are the blueprint titles ("OPES Health Platform - Master Blueprint of Modules, Forms &
 * Reports", Part 1). Wording only: no behaviour depends on these strings. Placeholders {n} {x} {status} are kept.
 */
export type RegLanguage = 'en' | 'fr';

/** module key -> blueprint title (en) and French label. */
export const REGISTER_MODULE_NAMES: Record<string, { en: string; fr: string }> = {
  data_master: { en: 'Data Warehouse & Master Data', fr: 'Entrepôt de données et données de référence' },
  clinical_media: { en: 'Clinical Photography & Media Management', fr: 'Photographie et médias cliniques' },
  health_information_mgmt: { en: 'Health Information Management (Medical Records)', fr: 'Gestion de l’information de santé (dossiers médicaux)' },
  long_term_care: { en: 'Long-Term Care & Nursing Homes', fr: 'Soins de longue durée et maisons de retraite' },
  school_health: { en: 'School Health', fr: 'Santé scolaire' },
  correctional_health: { en: 'Correctional (Prison) Health', fr: 'Santé en milieu carcéral' },
  committees_policies: { en: 'Committees, Policies & Document Control', fr: 'Comités, politiques et maîtrise documentaire' },
  patient_relations: { en: 'Patient Relations, Social Work & Chaplaincy', fr: 'Relations avec les patients, travail social et aumônerie' },
  infection_control: { en: 'Infection Prevention & Control', fr: 'Prévention et contrôle des infections' },
  medico_legal_roi: { en: 'Medical-Legal & Release of Information', fr: 'Médico-légal et communication d’informations' },
  document_services: { en: 'Document, Print & Verification Service', fr: 'Service de documents, d’impression et de vérification' },
  retention_policy: { en: 'Records Retention Policy', fr: 'Politique de conservation des dossiers' },
  partner_ecosystem: { en: 'Partner & Developer Ecosystem', fr: 'Écosystème de partenaires et de développeurs' },
  vigilance: { en: 'Pharmacovigilance & Medical Device Vigilance', fr: 'Pharmacovigilance et matériovigilance' },
  analytics_bi: { en: 'Analytics, BI & Population Health', fr: 'Analytique, BI et santé des populations' },
  biomedical_equipment: { en: 'Biomedical Asset & Equipment Maintenance', fr: 'Équipements biomédicaux et maintenance' },
  inventory_procurement: { en: 'Inventory, Procurement & Supply Chain', fr: 'Stocks, achats et chaîne logistique' },
  linen_laundry: { en: 'Linen & Laundry', fr: 'Linge et buanderie' },
  housekeeping: { en: 'Housekeeping & Environmental Services', fr: 'Entretien et services environnementaux' },
  cssd: { en: 'Central Sterile Supply (CSSD)', fr: 'Stérilisation centrale (CSSD)' },
  budgeting_treasury_assets: { en: 'Budgeting, Treasury & Fixed Assets', fr: 'Budget, trésorerie et immobilisations' },
  charity_donor_grants: { en: 'Charity, Donor & Grant Management', fr: 'Gestion des œuvres, donateurs et subventions' },
  clinical_coding_cdi: { en: 'Clinical Coding & Documentation Improvement', fr: 'Codage clinique et amélioration de la documentation' },
  contact_centre: { en: 'Contact Centre & Tele-Triage', fr: 'Centre de contact et télétriage' },
  chw_mobile: { en: 'Community Health Worker (CHW) Mobile', fr: 'Agents de santé communautaire (mobile)' },
  immunisation_cold_chain: { en: 'Immunisation (EPI) & Vaccine Cold Chain', fr: 'Vaccination (PEV) et chaîne du froid' },
  dermatology_wound_care: { en: 'Dermatology, Burns & Wound Care', fr: 'Dermatologie, brûlures et soins de plaies' },
  sports_pain_integrative: { en: 'Sports Medicine, Pain & Integrative Medicine', fr: 'Médecine du sport, douleur et médecine intégrative' },
  occupational_health: { en: 'Occupational Health & Corporate Wellness', fr: 'Santé au travail et bien-être en entreprise' },
  fertility_ivf: { en: 'Fertility, IVF & Reproductive Health', fr: 'Fertilité, FIV et santé reproductive' },
  forensic_medico_legal: { en: 'Forensic Medicine & Medico-Legal Unit', fr: 'Médecine légale et unité médico-légale' },
  transplant_management: { en: 'Transplant Management', fr: 'Gestion des greffes' },
  clinical_nutrition: { en: 'Clinical Nutrition & Dietetics', fr: 'Nutrition clinique et diététique' },
  home_health_palliative: { en: 'Home Health, Palliative & Hospice', fr: 'Soins à domicile, palliatifs et fin de vie' },
  dietary_food_services: { en: 'Dietary & Food Services', fr: 'Services diététiques et restauration' },
  medical_waste: { en: 'Medical Waste Management', fr: 'Gestion des déchets médicaux' },
  facility_preparedness: { en: 'Facility, Utilities & Emergency Preparedness', fr: 'Installations, utilités et préparation aux urgences' },
  staff_learning: { en: 'Staff Learning & Certification (LMS)', fr: 'Formation et certification du personnel (LMS)' },
  medical_education: { en: 'Academic & Medical Education', fr: 'Enseignement universitaire et médical' },
  mortuary: { en: 'Mortuary', fr: 'Morgue' },
  patient_transport: { en: 'Porter & Internal Patient Transport', fr: 'Brancardage et transport interne des patients' },
  ambulance_fleet: { en: 'Ambulance & Fleet', fr: 'Ambulances et parc de véhicules' },
  visitor_security: { en: 'Visitor, Security & Parking', fr: 'Visiteurs, sécurité et stationnement' },
};

export function registerModuleName(module: string, language: RegLanguage): string {
  const n = REGISTER_MODULE_NAMES[module];
  if (!n) return module.replace(/_/g, ' ');
  return language === 'fr' ? n.fr : n.en;
}

const FR: Record<string, string> = {
  'More modules': 'Autres modules',
  'Records': 'Enregistrements', 'Counts': 'Comptages', 'Catalogue': 'Catalogue',
  'This module is not enabled for your clinic. Nothing is read or written here.': 'Ce module n’est pas activé pour votre clinique. Rien n’est lu ni écrit ici.',
  'Your role cannot open this module.': 'Votre rôle ne peut pas ouvrir ce module.',
  'Read-only: your role can view this register but cannot change it.': 'Lecture seule : votre rôle peut consulter ce registre mais pas le modifier.',
  'Form kind': 'Type de formulaire', 'Status': 'Statut', 'All': 'Tous', 'Filter by form kind': 'Filtrer par type de formulaire', 'Filter by status': 'Filtrer par statut',
  'New record': 'Nouvel enregistrement', 'Edit': 'Modifier', 'History': 'Historique', 'Hide history': 'Masquer l’historique', 'Refresh': 'Actualiser', 'Load more': 'Charger plus',
  'Loading…': 'Chargement…', 'No records yet.': 'Aucun enregistrement pour le moment.',
  'Title': 'Titre', 'Subject reference': 'Référence du sujet', 'Subject': 'Sujet', 'Updated': 'Mis à jour', 'Version': 'Version', 'Actions': 'Actions',
  'Quantity': 'Quantité', 'Unit': 'Unité', 'Flagged': 'Signalé', 'outside the limits set for this record type': 'hors des limites définies pour ce type d’enregistrement',
  'Fields': 'Champs', 'Field name': 'Nom du champ', 'Value': 'Valeur', 'Add field': 'Ajouter un champ', 'Remove field': 'Retirer le champ',
  'Fields are free-form: the blueprint lists none for this form. Add the keys your clinic needs.': 'Les champs sont libres : le plan directeur n’en liste aucun pour ce formulaire. Ajoutez les clés dont votre clinique a besoin.',
  'Create record': 'Créer l’enregistrement', 'Save changes': 'Enregistrer les modifications', 'Cancel': 'Annuler', 'Close': 'Fermer',
  'Record created.': 'Enregistrement créé.', 'Record saved.': 'Enregistrement enregistré.', 'Moved to {status}.': 'Passé au statut {status}.',
  'Move to {status}': 'Passer à {status}',
  'Choose a form kind.': 'Choisissez un type de formulaire.', 'A title is required.': 'Un titre est obligatoire.',
  'A field has a value but no name.': 'Un champ a une valeur mais pas de nom.', 'Two fields have the same name.': 'Deux champs portent le même nom.',
  'No record types are defined yet. An administrator must add one in the Catalogue tab.': 'Aucun type d’enregistrement n’est défini. Un administrateur doit en ajouter un dans l’onglet Catalogue.',
  'Required': 'Obligatoire', 'yes': 'oui', 'no': 'non', 'Choose…': 'Choisir…',
  'No history for this record yet.': 'Aucun historique pour cet enregistrement.', 'From': 'De', 'To': 'Vers', 'When': 'Quand', 'By': 'Par', 'Note': 'Note', 'Start': 'Début',
  'Counts per form kind and status, as computed by the server.': 'Comptages par type de formulaire et statut, calculés par le serveur.',
  'Count': 'Nombre', 'Total quantity': 'Quantité totale', 'Flagged records': 'Enregistrements signalés', 'No counts yet.': 'Aucun comptage pour le moment.',
  'Catalogue entries are the options and record types your clinic defines for this module. Only an administrator can change them.': 'Les entrées du catalogue sont les options et types d’enregistrement que votre clinique définit pour ce module. Seul un administrateur peut les modifier.',
  'Catalogue key': 'Clé de catalogue', 'Code': 'Code', 'Label (English)': 'Libellé (anglais)', 'Label (French)': 'Libellé (français)', 'Active': 'Actif', 'Inactive': 'Inactif',
  'Add entry': 'Ajouter une entrée', 'Save entry': 'Enregistrer l’entrée', 'Entry saved.': 'Entrée enregistrée.', 'No catalogue entries yet.': 'Aucune entrée de catalogue pour le moment.',
  'Record type name': 'Nom du type d’enregistrement', 'Status flow (comma separated, in order)': 'Flux de statuts (séparés par des virgules, dans l’ordre)',
  'Typed fields': 'Champs typés', 'Type': 'Type', 'text': 'texte', 'number': 'nombre', 'date': 'date', 'boolean': 'oui/non', 'choice': 'choix', 'Choices (comma separated)': 'Choix (séparés par des virgules)',
  'Minimum quantity': 'Quantité minimale', 'Maximum quantity': 'Quantité maximale', 'Requires a release check': 'Exige un contrôle avant libération',
  'Field suggestions use catalogue entries with the key fields.<form kind>.': 'Les suggestions de champs utilisent les entrées de catalogue dont la clé est fields.<type de formulaire>.',
  'Access refused (403): your role is not allowed to do this. Nothing was changed.': 'Accès refusé (403) : votre rôle n’est pas autorisé à faire cela. Rien n’a été modifié.',
  'Conflict (409): the server refused this change.': 'Conflit (409) : le serveur a refusé ce changement.',
  'The record was changed by someone else. Reload the list and try again.': 'L’enregistrement a été modifié par quelqu’un d’autre. Rechargez la liste et réessayez.',
  'Not accepted (422): the server rejected this input.': 'Non accepté (422) : le serveur a rejeté cette saisie.',
  'Not available: the server does not know this item or the module is not enabled for your clinic.': 'Indisponible : le serveur ne connaît pas cet élément ou le module n’est pas activé pour votre clinique.',
  'The server cannot be reached. Nothing was saved. Pressing the button again is safe.': 'Le serveur est injoignable. Rien n’a été enregistré. Appuyer de nouveau sur le bouton est sans risque.',
  'The list below may be out of date.': 'La liste ci-dessous peut être périmée.',
  'Only the next status of the flow is offered. The server decides what is allowed.': 'Seul le statut suivant du flux est proposé. Le serveur décide de ce qui est autorisé.',
  'Records are read from the server only. Nothing is stored offline for this module.': 'Les enregistrements sont lus depuis le serveur uniquement. Rien n’est conservé hors ligne pour ce module.',
};

export function regT(language: RegLanguage): (s: string) => string {
  return (s) => (language === 'fr' ? FR[s] ?? s : s);
}
export const REG_FR_KEYS = Object.keys(FR);
