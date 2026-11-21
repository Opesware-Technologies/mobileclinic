/** "My achievements" strings, EN + FR (type-checked: FR must have every EN key). Labels only; counts always come from the server. */
import { useI18n, type Lang } from '../i18n';

export const achEn = {
  title: 'My achievements', subtitle: 'Your own recorded work, as counts only.',
  period: 'Period', week: 'This week', month: 'This month', quarter: 'This quarter', year: 'This year',
  weekShort: 'Week', monthShort: 'Month', quarterShort: 'Quarter', yearShort: 'Year',
  vsPrevious: 'vs previous {period}: {value}', prev_week: 'week', prev_month: 'month', prev_quarter: 'quarter', prev_year: 'year',
  same: 'same', up: '+{n}', down: '−{n}',
  patientsAttended: 'Patients attended', tasksRecorded: 'Tasks recorded', streak: 'Day streak', activeDays: 'Active days this period',
  streakDays: '{n} days in a row', noStreak: 'Record work today to start a streak',
  milestones: 'Milestones', milestoneReached: 'New milestone', noMilestones: 'Your first milestone is at 10 patients attended or 100 tasks recorded.',
  thankYou: 'From Medicabria',
  share: 'Share card', sharePreview: 'Share preview', shareCreate: 'Create and share', sharing: 'Preparing image…',
  chooseCounts: 'Choose 3 to 6 counts', chosen: '{n} of 6 chosen', format: 'Format', story: 'Story 9:16', square: 'Square 1:1',
  showStaffId: 'Show my staff ID', showOrganisation: 'Show my organisation name', privacyNote: 'The card shows only counts of your own work. No patient names, IDs or dates.',
  verifyNote: 'Anyone can check the card with its QR code. You can revoke it at any time.',
  myCards: 'My shared cards', revoke: 'Revoke', revoked: 'Revoked', active: 'Active', noCards: 'No shared cards yet.', revokeConfirm: 'Revoke this card? Its QR code will show “revoked”.',
  shareUnavailable: 'Sharing is not available on this device. The image was saved for you to share.', staffName: 'Your name on the card', nameRequired: 'Your staff record is not linked; enter the name to show.',
  scanToVerify: 'Scan to verify this card', developedBy: 'Developed by Opes Health Systems', cardPeriod_week: 'Week of {date}', cardPeriod_month: '{date}',
  cardPeriod_quarter: 'Q{q} {year}', cardPeriod_year: '{year}', heroLabel_week: 'This week you cared for', heroLabel_month: 'This month you cared for',
  heroLabel_quarter: 'This quarter you cared for', heroLabel_year: 'This year you cared for', patientsWord: 'patients',
  group_triage_nurse: 'Triage & nursing', group_clinician: 'Clinical', group_lab_technician: 'Laboratory', group_pharmacist: 'Pharmacy', group_radiographer: 'Imaging',
  group_cashier: 'Cashier', group_accountant: 'Finance', group_hr_payroll: 'HR & payroll',
  'm_triage.patients_triaged': 'Patients triaged', 'm_triage.vitals_sets': 'Vital-sign sets recorded', 'm_vitals.temperature': 'Temperatures recorded',
  'm_vitals.blood_pressure': 'Blood pressures', 'm_vitals.spo2': 'Oxygen levels (SpO₂)', 'm_vitals.pulse': 'Pulse readings', 'm_vitals.news2': 'NEWS2 scores calculated',
  'm_emar.doses_given': 'Medication doses given', 'm_handover.written': 'Handovers written', 'm_consult.patients_seen': 'Patients seen', 'm_consult.encounters': 'Consultations',
  'm_rx.prescriptions_written': 'Prescriptions written', 'm_lab.orders_placed': 'Lab orders', 'm_imaging.orders_placed': 'Imaging orders', 'm_results.acknowledged': 'Results acknowledged',
  'm_appointments.booked': 'Appointments booked', 'm_referrals.made': 'Referrals', 'm_notes.signed': 'Progress notes signed', 'm_lab.results_performed': 'Tests performed',
  'm_lab.results_verified': 'Results verified', 'm_lab.results_released': 'Results released', 'm_lab.critical_communicated': 'Critical results communicated',
  'm_rx.verified': 'Prescriptions verified', 'm_rx.dispensed': 'Dispensings', 'm_rx.interventions': 'Interventions documented', 'm_imaging.studies_completed': 'Imaging studies completed',
  'm_imaging.reports_signed': 'Imaging reports signed', 'm_payments.recorded': 'Payments processed', 'm_payments.reconciled': 'Payments reconciled',
  'm_payslips.prepared': 'Payslips prepared', 'm_payslips.approved': 'Payslips approved', 'm_patients.distinct': 'Patients attended',
};
export type AchKey = keyof typeof achEn;

export const achFr: Record<AchKey, string> = {
  title: 'Mes réalisations', subtitle: 'Votre propre travail enregistré, en nombres uniquement.',
  period: 'Période', week: 'Cette semaine', month: 'Ce mois-ci', quarter: 'Ce trimestre', year: 'Cette année',
  weekShort: 'Semaine', monthShort: 'Mois', quarterShort: 'Trimestre', yearShort: 'Année',
  vsPrevious: 'vs {period} précédent(e) : {value}', prev_week: 'semaine', prev_month: 'mois', prev_quarter: 'trimestre', prev_year: 'année',
  same: 'identique', up: '+{n}', down: '−{n}',
  patientsAttended: 'Patients accompagnés', tasksRecorded: 'Tâches enregistrées', streak: 'Jours d’affilée', activeDays: 'Jours actifs sur la période',
  streakDays: '{n} jours d’affilée', noStreak: 'Enregistrez une tâche aujourd’hui pour démarrer une série',
  milestones: 'Étapes', milestoneReached: 'Nouvelle étape', noMilestones: 'Votre première étape : 10 patients accompagnés ou 100 tâches enregistrées.',
  thankYou: 'De la part de Medicabria',
  share: 'Partager la carte', sharePreview: 'Aperçu du partage', shareCreate: 'Créer et partager', sharing: 'Préparation de l’image…',
  chooseCounts: 'Choisissez 3 à 6 nombres', chosen: '{n} sur 6 choisis', format: 'Format', story: 'Story 9:16', square: 'Carré 1:1',
  showStaffId: 'Afficher mon matricule', showOrganisation: 'Afficher le nom de mon établissement', privacyNote: 'La carte ne montre que des nombres de votre propre travail. Aucun nom, identifiant ni date de patient.',
  verifyNote: 'Chacun peut vérifier la carte avec son code QR. Vous pouvez la révoquer à tout moment.',
  myCards: 'Mes cartes partagées', revoke: 'Révoquer', revoked: 'Révoquée', active: 'Active', noCards: 'Aucune carte partagée pour l’instant.', revokeConfirm: 'Révoquer cette carte ? Son code QR affichera « révoquée ».',
  shareUnavailable: 'Le partage n’est pas disponible sur cet appareil. L’image a été enregistrée pour que vous la partagiez.', staffName: 'Votre nom sur la carte', nameRequired: 'Votre dossier du personnel n’est pas lié ; saisissez le nom à afficher.',
  scanToVerify: 'Scannez pour vérifier cette carte', developedBy: 'Développé par Opes Health Systems', cardPeriod_week: 'Semaine du {date}', cardPeriod_month: '{date}',
  cardPeriod_quarter: 'T{q} {year}', cardPeriod_year: '{year}', heroLabel_week: 'Cette semaine, vous avez accompagné', heroLabel_month: 'Ce mois-ci, vous avez accompagné',
  heroLabel_quarter: 'Ce trimestre, vous avez accompagné', heroLabel_year: 'Cette année, vous avez accompagné', patientsWord: 'patients',
  group_triage_nurse: 'Triage et soins', group_clinician: 'Clinique', group_lab_technician: 'Laboratoire', group_pharmacist: 'Pharmacie', group_radiographer: 'Imagerie',
  group_cashier: 'Caisse', group_accountant: 'Finances', group_hr_payroll: 'RH et paie',
  'm_triage.patients_triaged': 'Patients triés', 'm_triage.vitals_sets': 'Relevés de constantes', 'm_vitals.temperature': 'Températures relevées',
  'm_vitals.blood_pressure': 'Tensions artérielles', 'm_vitals.spo2': 'Saturations (SpO₂)', 'm_vitals.pulse': 'Pouls relevés', 'm_vitals.news2': 'Scores NEWS2 calculés',
  'm_emar.doses_given': 'Doses de médicaments administrées', 'm_handover.written': 'Transmissions rédigées', 'm_consult.patients_seen': 'Patients vus', 'm_consult.encounters': 'Consultations',
  'm_rx.prescriptions_written': 'Ordonnances rédigées', 'm_lab.orders_placed': 'Demandes d’analyses', 'm_imaging.orders_placed': 'Demandes d’imagerie', 'm_results.acknowledged': 'Résultats pris en compte',
  'm_appointments.booked': 'Rendez-vous pris', 'm_referrals.made': 'Orientations', 'm_notes.signed': 'Notes d’évolution signées', 'm_lab.results_performed': 'Analyses réalisées',
  'm_lab.results_verified': 'Résultats vérifiés', 'm_lab.results_released': 'Résultats validés', 'm_lab.critical_communicated': 'Résultats critiques communiqués',
  'm_rx.verified': 'Ordonnances vérifiées', 'm_rx.dispensed': 'Dispensations', 'm_rx.interventions': 'Interventions documentées', 'm_imaging.studies_completed': 'Examens d’imagerie réalisés',
  'm_imaging.reports_signed': 'Comptes rendus d’imagerie signés', 'm_payments.recorded': 'Paiements encaissés', 'm_payments.reconciled': 'Paiements rapprochés',
  'm_payslips.prepared': 'Bulletins de paie préparés', 'm_payslips.approved': 'Bulletins de paie approuvés', 'm_patients.distinct': 'Patients accompagnés',
};

export function achText(lang: Lang, key: AchKey, vars?: Record<string, string | number>): string {
  let s = (lang === 'fr' ? achFr : achEn)[key];
  if (vars) for (const [k, v] of Object.entries(vars)) s = s.split(`{${k}}`).join(String(v));
  return s;
}

/** Label of a metric key; unknown keys (a newer server) fall back to the key itself. */
export function metricLabel(lang: Lang, key: string): string {
  const k = `m_${key}` as AchKey;
  return k in achEn ? achText(lang, k) : key;
}

export function useAch() {
  const { lang } = useI18n();
  return { lang, a: (key: AchKey, vars?: Record<string, string | number>) => achText(lang, key, vars) };
}
