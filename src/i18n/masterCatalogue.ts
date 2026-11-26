/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * English / French strings for the master catalogue screens (picker, import review, facility onboarding, platform catalogue).
 * English is the key; `{x}` placeholders are replaced by mcT(lang)(text, {x: value}).
 */
const FR: Record<string, string> = {
  // types
  'Drugs': 'Médicaments', 'Lab tests': 'Examens de laboratoire', 'Imaging': 'Imagerie', 'Services': 'Prestations',
  'Drug': 'Médicament', 'Lab test': 'Examen de laboratoire', 'Imaging exam': 'Examen d’imagerie', 'Service': 'Prestation',
  // picker
  'Search the catalogue': 'Rechercher dans le catalogue', 'Type at least 2 letters': 'Saisissez au moins 2 lettres',
  'Searching…': 'Recherche…', 'No match in the catalogue.': 'Aucune correspondance dans le catalogue.',
  'Not in list? Propose “{q}”': 'Absent de la liste ? Proposer « {q} »',
  'Exact': 'Exact', 'Synonym': 'Synonyme', 'Close match': 'Proche', 'Also known as': 'Aussi appelé',
  'Already in your list': 'Déjà dans votre liste', 'Search failed. Try again.': 'La recherche a échoué. Réessayez.',
  'Deprecated': 'Obsolète', '{n} results': '{n} résultats',
  // badges
  'Linked': 'Lié', 'Unmatched': 'Non apparié', 'Pending review': 'En attente de revue',
  // import review
  'Row': 'Ligne', 'Name in file': 'Nom dans le fichier', 'Type': 'Type', 'Match': 'Correspondance', 'Action': 'Action', 'Status': 'Statut',
  'Link': 'Lier', 'Add as new (pending review)': 'Ajouter comme nouveau (en attente de revue)', 'Skip': 'Ignorer', 'Needs a choice': 'Choix requis',
  'Choose a match': 'Choisir une correspondance', 'No candidate': 'Aucun candidat',
  'Accept all high-confidence matches': 'Accepter toutes les correspondances sûres',
  'Import {n} rows': 'Importer {n} lignes', 'Rows to link': 'Lignes à lier', 'New, pending review': 'Nouvelles, en attente de revue',
  'Skipped': 'Ignorées', 'Undecided': 'Sans décision', 'Rejected': 'Rejetées',
  'Every row needs a decision before import.': 'Chaque ligne doit avoir une décision avant l’import.',
  'Imported: {c} added, {l} linked, {p} sent for review, {s} skipped, {r} rejected.': 'Importé : {c} ajoutés, {l} liés, {p} envoyés en revue, {s} ignorés, {r} rejetés.',
  'Already in your list (unchanged)': 'Déjà dans votre liste (inchangé)', 'Duplicate row': 'Ligne en double',
  // onboarding
  'What do you offer?': 'Que proposez-vous ?',
  'Pick what your facility provides from the shared catalogue, or import your existing list.': 'Choisissez ce que propose votre établissement dans le catalogue commun, ou importez votre liste existante.',
  'Pick from the catalogue': 'Choisir dans le catalogue', 'Import from Excel': 'Importer depuis Excel',
  'Your list': 'Votre liste', 'Nothing added yet.': 'Rien n’a encore été ajouté.', 'Added.': 'Ajouté.',
  'Sent to the platform team for review.': 'Envoyé à l’équipe de la plateforme pour revue.',
  'Choose a file': 'Choisir un fichier', 'Columns: kind, name, code, tariff code, active. Excel (.xlsx) or CSV, up to 2000 rows.': 'Colonnes : type, nom, code, code tarifaire, actif. Excel (.xlsx) ou CSV, jusqu’à 2000 lignes.',
  'The file is larger than 2 MB.': 'Le fichier dépasse 2 Mo.', 'Checking the file…': 'Vérification du fichier…',
  'Start again': 'Recommencer', 'Done': 'Terminé', 'Go to the clinic catalogue': 'Aller au catalogue de la clinique',
  'The server catalogue is not enabled for this facility yet.': 'Le catalogue serveur n’est pas encore activé pour cet établissement.',
  'Only an administrator can change the catalogue.': 'Seul un administrateur peut modifier le catalogue.',
  'Proposal': 'Proposition', 'Note for the platform team (optional)': 'Note pour l’équipe de la plateforme (facultatif)', 'Send proposal': 'Envoyer la proposition', 'Cancel': 'Annuler',
  // catalogue manager
  'Add from catalogue': 'Ajouter depuis le catalogue', 'Auto-link existing items': 'Lier automatiquement les éléments existants',
  'Catalogue match': 'Correspondance catalogue', 'Unlink': 'Délier', 'Propose': 'Proposer', 'Change link': 'Changer le lien',
  'Auto-link preview: {l} will be linked, {p} proposed, {r} need review, {u} unchanged.': 'Aperçu : {l} seront liés, {p} proposés, {r} à revoir, {u} inchangés.',
  'Apply auto-link': 'Appliquer la liaison automatique',
  'Auto-linked: {l} linked, {p} proposed, {r} need review.': 'Liaison automatique : {l} liés, {p} proposés, {r} à revoir.',
  'Link to catalogue item': 'Lier à un élément du catalogue', 'Facility code (optional)': 'Code de l’établissement (facultatif)', 'Tariff code (optional)': 'Code tarifaire (facultatif)',
  // platform
  'Master catalogue': 'Catalogue de référence', 'Items': 'Éléments', 'Proposals': 'Propositions',
  'One shared list of drugs, lab tests, imaging and services that facilities pick from.': 'Une liste commune de médicaments, examens, imagerie et prestations dans laquelle les établissements choisissent.',
  'New item': 'Nouvel élément', 'Edit item': 'Modifier l’élément', 'Name': 'Nom', 'Synonyms (comma separated)': 'Synonymes (séparés par des virgules)',
  'Strength': 'Dosage', 'Form': 'Forme', 'Route': 'Voie', 'ATC code': 'Code ATC', 'LOINC code': 'Code LOINC', 'Specimen': 'Prélèvement', 'Unit': 'Unité',
  'Reference range': 'Valeurs de référence', 'Modality': 'Modalité', 'Body part': 'Région anatomique', 'Category': 'Catégorie',
  'Save': 'Enregistrer', 'Saved.': 'Enregistré.', 'Active': 'Actif', 'Merged': 'Fusionné', 'All types': 'Tous les types', 'All statuses': 'Tous les statuts',
  'Deprecate': 'Rendre obsolète', 'Reactivate': 'Réactiver', 'Merge into…': 'Fusionner dans…', 'Merge': 'Fusionner',
  'Pending': 'En attente', 'Accepted': 'Accepté', 'Accept as new': 'Accepter comme nouveau', 'Merge into existing': 'Fusionner avec un existant', 'Reject': 'Rejeter',
  'Facility': 'Établissement', 'Proposed name': 'Nom proposé', 'Received': 'Reçu', 'Detail': 'Détail', 'Note (optional)': 'Note (facultatif)',
  'Pending proposals': 'Propositions en attente', 'Active items': 'Éléments actifs', 'No proposals waiting.': 'Aucune proposition en attente.',
  'No items match this search.': 'Aucun élément ne correspond à cette recherche.', 'Load more': 'Charger plus', 'Edit': 'Modifier', 'History': 'Historique',
  'Platform administrators only.': 'Réservé aux administrateurs de la plateforme.',
  'The platform service is not enabled for this account.': 'Le service de la plateforme n’est pas activé pour ce compte.',
  'Import items': 'Importer des éléments', 'Check file': 'Vérifier le fichier', 'Import now': 'Importer maintenant',
  'Check: {c} new, {s} synonyms added, {d} duplicates, {r} rejected.': 'Vérification : {c} nouveaux, {s} synonymes ajoutés, {d} doublons, {r} rejetés.',
  'Imported: {c} new, {s} synonyms added, {d} duplicates, {r} rejected.': 'Importé : {c} nouveaux, {s} synonymes ajoutés, {d} doublons, {r} rejetés.',
  'An item with this name already exists.': 'Un élément portant ce nom existe déjà.', 'Close': 'Fermer', 'Version': 'Version', 'By': 'Par', 'When': 'Quand',
  'Name is required.': 'Le nom est requis.', 'Search': 'Rechercher',
};

export type McLanguage = 'en' | 'fr';
export const MC_FR_KEYS = Object.keys(FR);
export const mcT = (language: string | undefined) => (en: string, vars?: Record<string, string | number>): string => {
  let out = language === 'fr' ? FR[en] ?? en : en;
  if (vars) for (const [k, v] of Object.entries(vars)) out = out.split(`{${k}}`).join(String(v));
  return out;
};
export type McT = ReturnType<typeof mcT>;

export const TYPE_LABEL_PLURAL = { drug: 'Drugs', lab_test: 'Lab tests', imaging: 'Imaging', service: 'Services' } as const;
export const TYPE_LABEL = { drug: 'Drug', lab_test: 'Lab test', imaging: 'Imaging exam', service: 'Service' } as const;
