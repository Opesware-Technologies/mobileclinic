/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * English -> French for the platform / research / gateway wiring panels. English is the key; a missing French entry falls
 * back to the English text (tests assert every panel string has a French entry).
 */
const FR: Record<string, string> = {
  // common
  'Loading...': 'Chargement...', 'Refresh': 'Actualiser', 'Reason (required, audited)': 'Motif (obligatoire, journalisé)',
  'Tenant ID': 'Identifiant du locataire', 'Save': 'Enregistrer', 'Cancel': 'Annuler', 'Yes': 'Oui', 'No': 'Non', 'none': 'aucun',
  'Details': 'Détails', 'Version': 'Version', 'Status': 'Statut', 'Not set': 'Non défini',
  // my subscription
  'My subscription': 'Mon abonnement', 'Plan': 'Formule', 'Billing cycle': 'Cycle de facturation', 'Monthly fee': 'Frais mensuels',
  'Trial started': 'Début de l’essai', 'Trial ends': 'Fin de l’essai', 'Max beds': 'Lits maximum', 'Max active staff users': 'Utilisateurs actifs maximum',
  'Max facilities': 'Établissements maximum', 'API modules included': 'Modules d’API inclus',
  'Not yet configured by the platform administrator': 'Pas encore configuré par l’administrateur de la plateforme',
  'Billing standing': 'Situation de facturation', 'Grace period ends': 'Fin du délai de grâce', 'Overdue since': 'En retard depuis',
  'Writes are currently restricted because of billing standing.': 'Les écritures sont actuellement restreintes en raison de la situation de facturation.',
  'Read only: values are exactly what the platform administrator configured.': 'Lecture seule : les valeurs sont exactement celles configurées par l’administrateur de la plateforme.',
  'Subscription could not be loaded': 'L’abonnement n’a pas pu être chargé', 'Billing standing could not be loaded': 'La situation de facturation n’a pas pu être chargée',
  'UNCONFIGURED': 'NON CONFIGURÉ', 'CURRENT': 'À JOUR', 'GRACE': 'DÉLAI DE GRÂCE', 'READ_ONLY': 'LECTURE SEULE', 'OVERDUE_NO_RESTRICTION': 'EN RETARD SANS RESTRICTION',
  // billing terms
  'Billing terms (platform operator)': 'Conditions de facturation (opérateur de la plateforme)', 'Load terms': 'Charger les conditions',
  'Contract reference': 'Référence du contrat', 'Grace days': 'Jours de grâce', 'Action after grace': 'Action après le délai de grâce',
  'Notify only': 'Notifier seulement', 'Read only (restrict writes)': 'Lecture seule (restreindre les écritures)', 'Save terms': 'Enregistrer les conditions',
  'Terms saved and audited.': 'Conditions enregistrées et journalisées.', 'Terms not loaded': 'Conditions non chargées', 'Terms not saved': 'Conditions non enregistrées',
  'Overdue since (date)': 'En retard depuis (date)', 'Mark overdue': 'Marquer en retard', 'Clear overdue': 'Effacer le retard', 'Overdue marker saved.': 'Marqueur de retard enregistré.',
  'Overdue marker not saved': 'Marqueur de retard non enregistré', 'Computed standing': 'Situation calculée', 'A reason is required.': 'Un motif est obligatoire.',
  'Another operator changed these terms (precondition failed). Reload and retry.': 'Un autre opérateur a modifié ces conditions (précondition échouée). Rechargez et réessayez.',
  // payments
  'Subscription payments': 'Paiements d’abonnement', 'Recorded payments are insert-only; this screen does not collect money.': 'Les paiements enregistrés ne peuvent qu’être ajoutés ; cet écran ne collecte pas d’argent.',
  'Plan name': 'Nom de la formule', 'Amount (whole units)': 'Montant (unités entières)', 'Currency': 'Devise', 'Provider': 'Prestataire', 'Record payment': 'Enregistrer le paiement',
  'Payment recorded.': 'Paiement enregistré.', 'Payment not recorded': 'Paiement non enregistré', 'Payments not loaded': 'Paiements non chargés',
  'Plan, a positive whole amount, currency and provider are required.': 'La formule, un montant entier positif, la devise et le prestataire sont obligatoires.',
  'Recorded at': 'Enregistré le', 'Recorded by': 'Enregistré par', 'Amount': 'Montant', 'Clinic': 'Clinique',
  // gateway
  'Integration gateway nodes': 'Nœuds de la passerelle d’intégration', 'Registry only: the server never calls a node endpoint and nothing is dispatched.': 'Registre seulement : le serveur n’appelle jamais le point d’accès d’un nœud et rien n’est envoyé.',
  'Node name': 'Nom du nœud', 'Node kind': 'Type de nœud', 'Endpoint URL (https)': 'URL du point d’accès (https)', 'Secret reference (optional)': 'Référence du secret (facultatif)',
  'Enabled': 'Activé', 'Disabled': 'Désactivé', 'Add node': 'Ajouter le nœud', 'Enable': 'Activer', 'Disable': 'Désactiver', 'Test runs': 'Essais',
  'Test outcome': 'Résultat de l’essai', 'passed': 'réussi', 'failed': 'échoué', 'skipped': 'ignoré', 'Note (optional)': 'Note (facultative)', 'Record test run': 'Enregistrer l’essai',
  'Test runs are operator-recorded results; nothing is sent to the node.': 'Les essais sont des résultats saisis par l’opérateur ; rien n’est envoyé au nœud.',
  'Name and an https:// endpoint URL are required.': 'Un nom et une URL https:// sont obligatoires.', 'Node not saved': 'Nœud non enregistré', 'Nodes not loaded': 'Nœuds non chargés',
  'Test run not recorded': 'Essai non enregistré', 'Test runs not loaded': 'Essais non chargés', 'Test run recorded.': 'Essai enregistré.', 'Node saved.': 'Nœud enregistré.',
  'Master patient index (local registry)': 'Index patient maître (registre local)', 'National health ID': 'Identifiant national de santé', 'Phone': 'Téléphone',
  'Search local registry': 'Rechercher dans le registre local', 'Check import for duplicates': 'Vérifier les doublons avant import',
  'Enter a national health ID or a phone number.': 'Saisissez un identifiant national de santé ou un numéro de téléphone.', 'Search failed': 'La recherche a échoué',
  'No matches.': 'Aucune correspondance.', 'Matched on': 'Correspondance sur', 'Import check: new patient, no duplicate.': 'Vérification : nouveau patient, aucun doublon.',
  'Import check: this would duplicate a local patient.': 'Vérification : ceci doublonnerait un patient local.', 'Local search only. Nothing is created or sent.': 'Recherche locale seulement. Rien n’est créé ni envoyé.',
  // research
  'Pharmacy dispensation ingest (FHIR)': 'Ingestion des dispensations de pharmacie (FHIR)', 'FHIR Bundle (JSON)': 'Bundle FHIR (JSON)', 'Facility ID (optional)': 'Identifiant de l’établissement (facultatif)',
  'Ingest bundle': 'Ingérer le bundle', 'Bundle is not valid JSON.': 'Le bundle n’est pas un JSON valide.', 'Ingest failed': 'Ingestion échouée', 'Ingested': 'Ingérés', 'Skipped duplicates': 'Doublons ignorés',
  'The bundle was rejected and dead-lettered by the server.': 'Le bundle a été rejeté et mis en file des échecs par le serveur.', 'Errors': 'Erreurs',
  'Dead-letter listing, replay and dismissal are not available in this server version.': 'La liste, le rejeu et le rejet de la file des échecs ne sont pas disponibles dans cette version du serveur.',
  'Replays of the same bundle skip duplicates (idempotent per FHIR external key).': 'Le rejeu du même bundle ignore les doublons (idempotent par clé externe FHIR).',
  'Study salt rotation': 'Rotation du sel d’étude', 'Protocol ID': 'Identifiant du protocole', 'I understand new pseudonyms cannot be linked to earlier versions.': 'Je comprends que les nouveaux pseudonymes ne peuvent pas être liés aux versions précédentes.',
  'Rotate salt': 'Faire pivoter le sel', 'Salt rotated: version': 'Sel pivoté : version', 'Rotation failed': 'Rotation échouée', 'Protocol ID and confirmation are required.': 'L’identifiant du protocole et la confirmation sont obligatoires.',
  'Data licensing agreements': 'Accords de licence de données', 'Agreements not loaded': 'Accords non chargés', 'Facility': 'Établissement', 'Facility ID': 'Identifiant de l’établissement', 'Facility code': 'Code de l’établissement', 'Facility name': 'Nom de l’établissement',
  'License type': 'Type de licence', 'Compliance standard': 'Norme de conformité', 'Compensation model': 'Modèle de compensation', 'Cash per 100 records (XAF)': 'Espèces par 100 enregistrements (XAF)',
  'Purposes allowed': 'Finalités autorisées', 'Create agreement': 'Créer l’accord', 'Agreement not saved': 'Accord non enregistré', 'Agreement saved.': 'Accord enregistré.',
  'All fields and at least one purpose are required.': 'Tous les champs et au moins une finalité sont obligatoires.', 'Balance (XAF)': 'Solde (XAF)', 'pending_signature': 'en attente de signature', 'active': 'actif', 'suspended': 'suspendu',
  'Open': 'Ouvrir', 'Signatory director name': 'Nom du directeur signataire', 'Signatory title': 'Titre du signataire', 'Sign agreement': 'Signer l’accord', 'Sign failed': 'Signature échouée',
  'Signing seals the terms with a hash.': 'La signature scelle les conditions avec une empreinte.', 'Ledger': 'Grand livre', 'Ledger not loaded': 'Grand livre non chargé', 'Kind': 'Nature',
  'Cash payout instruction': 'Instruction de paiement en espèces', 'Amount (XAF)': 'Montant (XAF)', 'Payout method': 'Mode de paiement', 'Account details': 'Détails du compte',
  'Record payout instruction': 'Enregistrer l’instruction de paiement', 'No payment is executed; this records an instruction against the balance.': 'Aucun paiement n’est exécuté ; ceci enregistre une instruction sur le solde.',
  'Payout not recorded': 'Paiement non enregistré', 'Payout instruction recorded.': 'Instruction de paiement enregistrée.', 'In-kind claim': 'Réclamation en nature', 'Product ID': 'Identifiant du produit',
  'Quantity': 'Quantité', 'Record claim': 'Enregistrer la réclamation', 'Claim not recorded': 'Réclamation non enregistrée', 'Claim recorded.': 'Réclamation enregistrée.', 'Positive amount, method and account are required.': 'Un montant positif, le mode et le compte sont obligatoires.',
  'Product ID and a positive quantity are required.': 'L’identifiant du produit et une quantité positive sont obligatoires.',
};
export type PlatformLanguage = 'en' | 'fr';
export const platformT = (language: string | undefined) => (en: string): string => (language === 'fr' ? FR[en] ?? en : en);
export const PLATFORM_FR_KEYS = Object.keys(FR);
