/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * English -> French labels for the Prices and setup screen and the unpriced notices (D616). English is the key; a missing entry falls back to English.
 */
const FR: Record<string, string> = {
  'Prices and setup': 'Tarifs et configuration',
  'UNPRICED': 'SANS PRIX',
  'Set price': 'Définir le prix',
  'No price is set for {item}. Nothing is assumed: set the clinic price first.': 'Aucun prix n’est défini pour {item}. Rien n’est supposé : définissez d’abord le prix de la clinique.',
  'What is not priced yet': 'Ce qui n’a pas encore de prix',
  'Consultations': 'Consultations', 'Procedures': 'Actes', 'Lab tests': 'Analyses de laboratoire', 'Imaging': 'Imagerie', 'Drugs': 'Médicaments',
  'Bed-day per ward': 'Journée d’hospitalisation par service', 'Packages': 'Forfaits', 'Insurance price lists': 'Listes de prix des assureurs',
  'All priced': 'Tout est tarifé', 'Needs a price': 'À tarifer', 'Not tracked yet': 'Pas encore suivi',
  'items': 'éléments', 'unpriced': 'sans prix', 'wards': 'services', 'Fix': 'Corriger',
  'Price all at once': 'Tarifer tout d’un coup', 'Category': 'Catégorie', 'Code': 'Code', 'Name': 'Nom', 'Price (XAF)': 'Prix (XAF)',
  'Save all prices': 'Enregistrer tous les prix', 'Add a row': 'Ajouter une ligne', 'Saved {n} price(s).': '{n} prix enregistré(s).',
  'Prices are whole XAF amounts (no decimals).': 'Les prix sont des montants entiers en XAF (sans décimales).',
  'Import and export prices (CSV)': 'Importer et exporter les prix (CSV)', 'Export CSV': 'Exporter en CSV', 'Choose a file': 'Choisir un fichier',
  'Paste CSV (header: category,code,name,priceXaf)': 'Collez le CSV (en-tête : category,code,name,priceXaf)',
  'Preview': 'Aperçu', 'Apply accepted rows': 'Appliquer les lignes acceptées', 'Accepted': 'Acceptées', 'Rejected': 'Rejetées',
  'would create': 'créerait', 'would update': 'modifierait', 'unchanged': 'inchangées', 'Row': 'Ligne', 'Reason': 'Motif',
  'Only an administrator can change prices.': 'Seul un administrateur peut modifier les prix.',
  'Prices come from the clinic server. Edit them here or in the Clinic catalogue.': 'Les prix viennent du serveur de la clinique. Modifiez-les ici ou dans le catalogue de la clinique.',
  'Prices are stored on this device (offline price list).': 'Les prix sont enregistrés sur cet appareil (liste de prix hors ligne).',
  'The server price list could not be loaded; showing the offline copy.': 'La liste de prix du serveur n’a pas pu être chargée ; copie hors ligne affichée.',
  'Open the Clinic catalogue': 'Ouvrir le catalogue de la clinique',
  'Plan prices are set by the platform administrator.': 'Les prix des offres sont fixés par l’administrateur de la plateforme.',
  'Not configured by the platform administrator': 'Non configuré par l’administrateur de la plateforme',
  'Add from your price list': 'Ajouter depuis votre liste de prix', 'Add line': 'Ajouter la ligne', 'Add a blank line': 'Ajouter une ligne vide',
  'Some lines have no price. Set the price before issuing the invoice.': 'Certaines lignes n’ont pas de prix. Définissez le prix avant d’émettre la facture.',
};
export const prT = (language: string | undefined) => (en: string): string => (language === 'fr' ? FR[en] ?? en : en);
export const PR_FR_KEYS = Object.keys(FR);
