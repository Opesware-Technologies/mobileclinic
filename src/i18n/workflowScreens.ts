/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * English -> French labels for the paperless-workflow screens (desk queues, catalogue). English is the key; a missing French entry falls back
 * to English, never to an empty label. Wording only: no behaviour depends on these strings. Placeholders {n} {req} {ded} {miss} are kept.
 */
const FR: Record<string, string> = {
  'Triage desk': 'Poste de triage', 'Doctor desk': 'Poste du médecin', 'Pharmacy desk': 'Poste de pharmacie', 'Laboratory desk': 'Poste du laboratoire',
  'Imaging desk': 'Poste d’imagerie', 'Admission desk': 'Poste d’admission', 'Cashier desk': 'Poste de caisse',
  'Refresh': 'Actualiser', 'Updated': 'Mis à jour', 'Loading…': 'Chargement…',
  'refreshes about every {n} s': 'actualisation environ toutes les {n} s', 'automatic refresh stopped': 'actualisation automatique arrêtée',
  'Server desk queues are not enabled for this clinic. This desk keeps working on the existing screens of the app.': 'Les files d’attente serveur ne sont pas activées pour cette clinique. Ce poste continue de fonctionner avec les écrans existants de l’application.',
  'Read-only: your role can view this desk but cannot act on it.': 'Lecture seule : votre rôle peut consulter ce poste mais pas y agir.',
  'The list below may be out of date.': 'La liste ci-dessous peut être périmée.',
  'Access refused (403): your role is not allowed to do this. Nothing was changed.': 'Accès refusé (403) : votre rôle n’est pas autorisé à faire cela. Rien n’a été modifié.',
  'Not available: the server does not know this item or the module is not enabled for your clinic.': 'Indisponible : le serveur ne connaît pas cet élément ou le module n’est pas activé pour votre clinique.',
  'The server cannot be reached. Nothing was saved. Pressing the button again is safe.': 'Le serveur est injoignable. Rien n’a été enregistré. Appuyer de nouveau sur le bouton est sans risque.',
  'Marked as done.': 'Marqué comme terminé.',
  'Check in a returning patient': 'Enregistrer l’arrivée d’un patient connu',
  'Patient': 'Patient', 'Item': 'Élément', 'Priority': 'Priorité', 'Waiting since': 'En attente depuis', 'Actions': 'Actions',
  'routine': 'routine', 'urgent': 'urgent', 'stat': 'immédiat',
  'Nobody is waiting at this desk.': 'Personne n’attend à ce poste.',
  'Dispense': 'Dispenser', 'Mark done': 'Marquer terminé', 'Mark admitted': 'Marquer admis',
  'Record treatment / service': 'Enregistrer un soin / service', 'Request admission': 'Demander une admission',
  'Only the first 200 entries are shown.': 'Seules les 200 premières entrées sont affichées.',
  'Already dispensed earlier: nothing changed.': 'Déjà dispensé précédemment : rien n’a changé.',
  'Nothing was dispensed: no stock available for {req} unit(s). The item stays open and a stock shortfall of {miss} is recorded.': 'Rien n’a été dispensé : aucun stock disponible pour {req} unité(s). L’élément reste ouvert et un déficit de stock de {miss} est enregistré.',
  'No clinic tariff for this drug.': 'Aucun tarif de la clinique pour ce médicament.',
  'Stock shortfall: dispensed {ded} of {req} unit(s); {miss} could not be supplied and is recorded as a shortfall.': 'Déficit de stock : {ded} unité(s) dispensée(s) sur {req} ; {miss} n’ont pas pu être fournies et sont enregistrées comme déficit.',
  'Dispensed {ded} of {req} unit(s); stock deducted and the charge added to the open invoice.': '{ded} unité(s) dispensée(s) sur {req} ; stock déduit et frais ajoutés à la facture ouverte.',
  'No clinic tariff for this drug: the charge is flagged unpriced for the cashier.': 'Aucun tarif de la clinique pour ce médicament : les frais sont signalés « sans prix » pour la caisse.',
  'Patient ID is required.': 'L’identifiant du patient est obligatoire.', 'Provisional diagnosis is required.': 'Le diagnostic provisoire est obligatoire.',
  'Catalogue code or name is required.': 'Le code ou le nom du catalogue est obligatoire.', 'Quantity must be a whole number of at least 1.': 'La quantité doit être un nombre entier d’au moins 1.',
  'Patient checked in: they now appear in the triage queue.': 'Arrivée enregistrée : le patient apparaît maintenant dans la file de triage.',
  'Admission requested: the admission desk now sees it.': 'Admission demandée : le poste d’admission la voit maintenant.',
  'Recorded, but there is no clinic tariff for this item: the charge is flagged unpriced. Ask the clinic to price it in the Catalogue.': 'Enregistré, mais il n’y a pas de tarif de la clinique pour cet élément : les frais sont signalés « sans prix ». Demandez à la clinique de le tarifer dans le Catalogue.',
  'Recorded and the charge was added to the open invoice.': 'Enregistré et les frais ont été ajoutés à la facture ouverte.',
  'Patient ID': 'Identifiant du patient', 'Provisional diagnosis': 'Diagnostic provisoire', 'Ward category (optional)': 'Catégorie de service (facultatif)',
  'Kind': 'Type', 'treatment': 'soin', 'procedure': 'acte', 'service': 'service', 'medication': 'médicament',
  'Catalogue code or name': 'Code ou nom du catalogue', 'Description (optional)': 'Description (facultatif)', 'Quantity': 'Quantité', 'Save': 'Enregistrer', 'Cancel': 'Annuler',
  'The invoice view needs the revenue module to be enabled for this clinic.': 'L’affichage de la facture nécessite que le module de recettes soit activé pour cette clinique.',
  'No open invoice for this patient.': 'Aucune facture ouverte pour ce patient.', 'Balance due': 'Solde dû',
  'draft': 'brouillon', 'unpaid': 'impayée', 'partial': 'partielle',
  '{n} line(s) are UNPRICED (shown at 0 XAF). The clinic must set their tariff in the Catalogue before the invoice is final.': '{n} ligne(s) SANS PRIX (affichées à 0 XAF). La clinique doit fixer leur tarif dans le Catalogue avant que la facture soit définitive.',
  'UNPRICED': 'SANS PRIX',
  'Clinic workflow': 'Flux de la clinique',
  // Catalogue
  'Clinic catalogue': 'Catalogue de la clinique',
  'The server catalogue is not enabled for this clinic. Pricing keeps working on the existing screens.': 'Le catalogue serveur n’est pas activé pour cette clinique. La tarification continue de fonctionner avec les écrans existants.',
  'Read-only: only an administrator can change the catalogue.': 'Lecture seule : seul un administrateur peut modifier le catalogue.',
  'Medications': 'Médicaments', 'Lab tests': 'Examens de laboratoire', 'Imaging': 'Imagerie', 'Services': 'Services', 'Beds': 'Lits', 'Tariffs': 'Tarifs', 'Import': 'Importer',
  'Code and name are required.': 'Le code et le nom sont obligatoires.', 'Saved.': 'Enregistré.', 'Proposed. A second platform admin must approve it before it is used.': 'Proposé. Un second administrateur de la plateforme doit l\'approuver avant son utilisation.', 'Proposed. A second admin must approve it before it is used.': 'Proposé. Un second administrateur doit l\'approuver avant son utilisation.',
  'Code': 'Code', 'Name': 'Nom', 'Tariff code': 'Code tarifaire', 'Active': 'Actif', 'Yes': 'Oui', 'No': 'Non', 'Edit': 'Modifier',
  'Nothing in this list yet.': 'Rien dans cette liste pour l’instant.', 'Add an item': 'Ajouter un élément', 'Tariff code (optional)': 'Code tarifaire (facultatif)', 'Add': 'Ajouter',
  'Tariff code, name and ledger account are required.': 'Le code tarifaire, le nom et le compte comptable sont obligatoires.',
  'Prices are whole XAF amounts (no decimals); co-pay is 0 to 100.': 'Les prix sont des montants entiers en XAF (sans décimales) ; la quote-part est de 0 à 100.',
  'Category': 'Catégorie', 'Standard price (XAF)': 'Prix standard (XAF)', 'Add a tariff': 'Ajouter un tarif', 'Subsidised price (XAF)': 'Prix subventionné (XAF)',
  'CNPS co-pay %': 'Quote-part CNPS %', 'Ledger account code': 'Code du compte comptable', 'Ledger account name': 'Nom du compte comptable', 'Tax exempt': 'Exonéré de taxe',
  'Paste CSV (header: kind,code,name,tariffCode,active) or a JSON array, or choose a file. Existing items with the same kind and code are updated. All or nothing.': 'Collez du CSV (en-tête : kind,code,name,tariffCode,active) ou un tableau JSON, ou choisissez un fichier. Les éléments existants de même type et code sont mis à jour. Tout ou rien.',
  'Choose a file': 'Choisir un fichier', 'Import data': 'Données à importer', 'Fix these rows first': 'Corrigez d’abord ces lignes',
  'Preview (dry run)': 'Aperçu (essai à blanc)', 'Import for real': 'Importer réellement', 'A preview of exactly this data is required first.': 'Un aperçu de exactement ces données est requis d’abord.',
  'Preview (computed here against the current catalogue; the server result is authoritative)': 'Aperçu (calculé ici par rapport au catalogue actuel ; le résultat du serveur fait foi)',
  'would create': 'créerait', 'would update': 'mettrait à jour', 'unchanged': 'inchangés', 'Imported by the server': 'Importé par le serveur', 'created': 'créés', 'updated': 'mis à jour',
};

export type WfLanguage = 'en' | 'fr';
export const wfT = (language: WfLanguage | string | undefined) => (en: string): string => (language === 'fr' ? FR[en] ?? en : en);
export const WF_FR_KEYS = Object.keys(FR);
