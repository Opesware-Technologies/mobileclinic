/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * English -> French labels for the role landing dashboards. English is the key; a missing French entry falls back to English.
 * Placeholders {n} are kept.
 */
const FR: Record<string, string> = {
  'Studies to perform': 'Examens à réaliser', 'Studies to report': 'Examens à interpréter', 'Studies ordered today': 'Examens prescrits aujourd’hui',
  'Loading…': 'Chargement…', 'Not available yet': 'Pas encore disponible', 'Nothing waiting.': 'Rien en attente.',
  'Could not load this item.': 'Impossible de charger cet élément.', 'Retry': 'Réessayer', 'Open': 'Ouvrir',
  'Server data': 'Données serveur', 'Offline data': 'Données hors ligne', 'and {n} more': 'et {n} de plus',
  'Nurse dashboard': 'Tableau de bord infirmier', 'Clinician dashboard': 'Tableau de bord clinicien',
  'Pharmacist dashboard': 'Tableau de bord pharmacien', 'Laboratory dashboard': 'Tableau de bord laboratoire',
  'Cashier dashboard': 'Tableau de bord caissier', 'Accountant dashboard': 'Tableau de bord comptable',
  'HR dashboard': 'Tableau de bord RH', 'Administrator dashboard': "Tableau de bord administrateur",
  'What needs your attention now.': 'Ce qui demande votre attention maintenant.',
  'Patients waiting triage': 'Patients en attente de triage', 'Vitals due': 'Constantes à prendre',
  'eMAR doses due (next hour)': 'Doses eMAR dues (prochaine heure)', 'eMAR doses overdue': 'Doses eMAR en retard',
  'Clinical alerts': 'Alertes cliniques', 'Public health alerts': 'Alertes de santé publique',
  'Pending triage tasks': 'Tâches de triage en attente',
  'My queue (triaged, waiting consult)': 'Ma file (triés, en attente de consultation)',
  'Results to review': 'Résultats à revoir', 'Critical results': 'Résultats critiques',
  'Pending prescription orders': 'Prescriptions en attente', 'Referrals awaiting decision': 'Références en attente de décision',
  'Follow-ups due': 'Suivis à échéance', 'Prescriptions to verify': 'Prescriptions à vérifier',
  'Prescriptions to dispense': 'Prescriptions à dispenser', 'Low stock': 'Stock bas', 'Lots expiring within 90 days': 'Lots expirant sous 90 jours',
  'To collect': 'À prélever', 'To run': 'À analyser', 'To validate / release': 'À valider / libérer',
  'Median turnaround (hours)': 'Délai médian (heures)', 'Based on {n} completed orders': 'Sur {n} demandes terminées',
  'Open cashier shifts': 'Sessions de caisse ouvertes', 'Payments today (XAF)': "Paiements aujourd'hui (XAF)",
  'Pending invoices': 'Factures en attente', 'Refunds awaiting decision': 'Remboursements en attente de décision',
  'Reconciliation pending': 'Rapprochements en attente',
  'Shift variances': 'Écarts de caisse', 'Receivables ageing (XAF)': 'Ancienneté des créances (XAF)',
  'Payables': 'Dettes fournisseurs', 'Payroll due (approved, unpaid)': 'Paie due (approuvée, non payée)', 'Payroll awaiting approval': 'Paie en attente d’approbation',
  'Claims pending submission': 'Demandes de remboursement à soumettre', 'Rejected claims': 'Demandes rejetées',
  'Reports and exports': 'Rapports et exports', 'Financial reports': 'Rapports financiers', 'Document templates': 'Modèles de documents',
  'Staff on duty': 'Personnel en service', 'Absences today (roster gaps)': "Absences aujourd'hui (trous de planning)",
  'Staff on leave': 'Personnel en congé', 'Payroll status this month': 'État de la paie ce mois-ci',
  'Licences expiring within 60 days': 'Licences expirant sous 60 jours',
  'Registered patients': 'Patients enregistrés', 'Bed occupancy': 'Occupation des lits', 'Encounters today': "Consultations aujourd'hui",
  'Server modules switched on': 'Modules serveur activés', 'not current': 'non à jour',
  'draft': 'brouillon', 'approved': 'approuvé', 'paid': 'payé', 'variance': 'écart', 'overdue': 'en retard', 'critical': 'critique',
  '0-30 days': '0-30 jours', '31-60 days': '31-60 jours', '61-90 days': '61-90 jours', 'Over 90 days': 'Plus de 90 jours',
  'occupied of {n} beds': 'occupés sur {n} lits', 'All modules use offline data.': 'Tous les modules utilisent les données hors ligne.',
  'Detail': 'Détail',
  'Clinic & health centre dashboard': 'Tableau de bord clinique et centre de santé',
  'Hospital command dashboard': 'Tableau de bord de commande hospitalière',
  'Outpatient flow, clinical safety, and daily collections.': 'Flux ambulatoire, sécurité clinique et recettes du jour.',
  'Live bed capacity, emergency throughput, and revenue pulse.': 'Capacité lits en direct, urgences et suivi des recettes.',
  'Radiographer dashboard': 'Tableau de bord radiologie',
  'Research dashboard': 'Tableau de bord recherche',
  'Interoperability dashboard': 'Tableau de bord interopérabilité',
  // Nurse dashboard (one source of truth, nurse widgets).
  'Triaged, waiting for the doctor': 'Triés, en attente du médecin',
  'Medication doses due / overdue': 'Doses de médicaments dues / en retard',
  'Handovers to acknowledge': 'Relèves à accuser',
  'My shift today': "Ma garde aujourd'hui",
  'Admitted patients (ward round)': 'Patients hospitalisés (tour de salle)',
  'Unknown patient': 'Patient inconnu', 'Overdue': 'En retard', 'Due next hr': 'Dû dans l’heure',
  '{n} overdue': '{n} en retard', '{n} doses': '{n} doses',
  'Available when the eMAR module is on.': 'Disponible lorsque le module eMAR est activé.',
  'Available when the workforce module is on.': 'Disponible lorsque le module RH est activé.',
  'Available when connected to the server.': 'Disponible une fois connecté au serveur.',
  'Shift handover is not switched on for this facility.': 'La relève de service n’est pas activée pour cet établissement.',
  'No shift scheduled today.': "Aucune garde prévue aujourd'hui.",
  'Colleague on shift': 'Collègue de garde',
};

export function dt(language: string | undefined, s: string, n?: number | string): string {
  const out = language === 'fr' ? FR[s] ?? s : s;
  return n === undefined ? out : out.replace('{n}', String(n));
}
