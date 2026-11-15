/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * English -> French strings for the new admin screens (D263). English is the key, so a missing French entry falls back to
 * the English text (never to an empty label). Wording only: no behaviour depends on these strings.
 */
import { FR_TENANT } from './adminScreensTenant';

const FR: Record<string, string> = {
  ...FR_TENANT,
  // DataImportAdmin
  'Legacy data import (clinic onboarding)': 'Importation des données existantes (intégration de la clinique)',
  'Importer': 'Importateur',
  'Module flag': 'Indicateur du module',
  'Facility ID': 'Identifiant de l’établissement',
  'Tenant-wide import (no facility).': 'Importation pour tout le locataire (sans établissement).',
  "Load this device's offline export": 'Charger l’export hors ligne de cet appareil',
  'Upload export file': 'Téléverser un fichier d’export',
  'Export JSON': 'Export JSON',
  'Dry run': 'Essai à blanc',
  'Import for real': 'Importer réellement',
  'A dry run on this exact data is required first.': 'Un essai à blanc sur exactement ces données est requis d’abord.',
  'Entity': 'Entité', 'Source': 'Source', 'Imported': 'Importés', 'Skipped (existing)': 'Ignorés (existants)', 'Rejected': 'Rejetés', 'Checksum': 'Somme de contrôle',
  'Warnings (nothing was adjusted)': 'Avertissements (rien n’a été modifié)',
  // DeidExportAdmin
  'De-identified research exports': 'Exports de recherche dé-identifiés',
  'Choose a live pipeline': 'Choisir un pipeline actif',
  'Pipeline': 'Pipeline',
  'IRB protocol': 'Protocole du comité d’éthique',
  'IRB protocol (required, no default)': 'Protocole du comité d’éthique (obligatoire, sans valeur par défaut)',
  'Intended use': 'Usage prévu',
  'k-anonymity threshold': 'Seuil de k-anonymat',
  'k (>= 5, required)': 'k (>= 5, obligatoire)',
  'Facility IDs': 'Identifiants des établissements',
  'Facility ids, comma separated': 'Identifiants des établissements, séparés par des virgules',
  'Run de-identified export': 'Lancer l’export dé-identifié',
  'Details': 'Détails',
  'The payload is stored on the server only; there is no download or release in this version.': 'Les données sont conservées sur le serveur uniquement ; aucun téléchargement ni diffusion dans cette version.',
  // ApiAccessAdmin
  'API clients & keys': 'Clients et clés d’API',
  'New client name': 'Nom du nouveau client',
  'Integration name': 'Nom de l’intégration',
  'Create client': 'Créer le client',
  'Revoke client': 'Révoquer le client',
  'Key product': 'Produit de la clé',
  'Key access': 'Accès de la clé',
  'Issue key': 'Émettre une clé',
  'Rotate': 'Renouveler',
  'Revoke': 'Révoquer',
  'Webhooks': 'Webhooks',
  'Webhook URL': 'URL du webhook',
  'Create webhook': 'Créer le webhook',
  'Rotate secret': 'Renouveler le secret',
  'Recent deliveries': 'Livraisons récentes',
  'Redeliver': 'Relivrer',
  'Copy': 'Copier',
  'Copied': 'Copié',
  'I have stored it': 'Je l’ai enregistré',
  'This is shown ONCE. Copy it now: it cannot be displayed again (only a hash is stored).': 'Affiché UNE SEULE fois. Copiez-le maintenant : il ne pourra plus être affiché (seule une empreinte est conservée).',
  // PatientDuplicatesPanel
  'Possible duplicate patients': 'Doublons possibles de patients',
  'No exact-match duplicates found.': 'Aucun doublon exact trouvé.',
  'Reason': 'Motif',
  'Request merge review': 'Demander un examen de fusion',
  'Merge requests': 'Demandes de fusion',
  'Decision note': 'Note de décision',
  'Approve (record only)': 'Approuver (enregistrement seulement)',
  'Reject': 'Rejeter',
};

export type AdminLanguage = 'en' | 'fr';
export const adminT = (language: AdminLanguage | string | undefined) => (en: string): string =>
  language === 'fr' ? FR[en] ?? en : en;
export const ADMIN_FR_KEYS = Object.keys(FR);
