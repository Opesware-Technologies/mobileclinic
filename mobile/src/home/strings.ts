/** Role home strings (EN + FR). */
import { useI18n, type Lang } from '../i18n';

export const homeEn = {
  alerts: 'Alerts', emergency: 'Emergency', urgent: 'Urgent', acknowledge: 'Acknowledge', open: 'Open', allClear: 'Nothing needs you right now.', countsUnavailable: 'Your work counts could not be loaded. Pull down to try again.',
  s_criticalResults: 'Critical results to acknowledge', s_deteriorating: 'Deteriorating patients (early warning)', s_myPatients: 'My patients', s_urgentChats: 'Urgent Health Chats',
  s_todayClinic: "Today's clinic (waiting)", s_toSign: 'Items to sign', s_handover: 'Shift handover',
  s_queueAcuity: 'Queue (by acuity)', s_breaches: 'Waiting-time breaches', s_redFlags: 'Red flags (NEWS2)', s_vitalsDue: 'Vitals due (triage)', s_dosesDue: 'Doses due', s_dosesOverdue: 'Doses overdue',
  s_verifyStat: 'Verify: STAT first', s_dispense: 'To dispense', s_stock: 'Stock', s_counterSales: 'Counter sales',
  s_criticalToPhone: 'Critical values to phone', s_statSamples: 'STAT samples', s_collect: 'To collect / receive', s_inProgress: 'In progress', s_toRelease: 'To release',
  s_urgentStudies: 'Imaging worklist', s_pendingPayments: 'Invoices awaiting payment', s_operational: 'Operational worklists', s_approvals: 'Shift and time-off approvals',
  s_wardPatients: 'My patients: doses due or overdue', s_news2Due: 'NEWS2 due', s_highAlertMeds: 'High-alert medication', s_wardTasks: 'Ward tasks',
  collapsed: 'Nothing pending: {list}',
  k_emergency_code: 'Emergency code active', k_critical_result_unacknowledged: 'Critical result not acknowledged', k_news2_escalation: 'Early warning escalation (NEWS2)', emergencyCodes: 'Emergency codes',
};
export type HomeKey = keyof typeof homeEn;
export const homeFr: Record<HomeKey, string> = {
  alerts: 'Alertes', emergency: 'Urgence vitale', urgent: 'Urgent', acknowledge: 'Accuser réception', open: 'Ouvrir', allClear: 'Rien ne requiert votre attention pour le moment.', countsUnavailable: 'Impossible de charger vos compteurs. Tirez vers le bas pour réessayer.',
  s_criticalResults: 'Résultats critiques à accuser', s_deteriorating: 'Patients qui se dégradent (alerte précoce)', s_myPatients: 'Mes patients', s_urgentChats: 'Discussions santé urgentes',
  s_todayClinic: 'Consultation du jour (en attente)', s_toSign: 'Éléments à signer', s_handover: 'Transmissions',
  s_queueAcuity: 'File (par gravité)', s_breaches: 'Délais d’attente dépassés', s_redFlags: 'Signaux d’alarme (NEWS2)', s_vitalsDue: 'Constantes à prendre (tri)', s_dosesDue: 'Doses à donner', s_dosesOverdue: 'Doses en retard',
  s_verifyStat: 'À valider : STAT d’abord', s_dispense: 'À délivrer', s_stock: 'Stock', s_counterSales: 'Ventes au comptoir',
  s_criticalToPhone: 'Valeurs critiques à téléphoner', s_statSamples: 'Prélèvements STAT', s_collect: 'À prélever / réceptionner', s_inProgress: 'En cours', s_toRelease: 'À valider et diffuser',
  s_urgentStudies: 'Liste d’imagerie', s_pendingPayments: 'Factures en attente de paiement', s_operational: 'Listes de travail', s_approvals: 'Approbations gardes et congés',
  s_wardPatients: 'Mes patients : doses à donner ou en retard', s_news2Due: 'NEWS2 à faire', s_highAlertMeds: 'Médicaments à haut risque', s_wardTasks: 'Tâches du service',
  collapsed: 'Rien en attente : {list}',
  k_emergency_code: 'Code d’urgence actif', k_critical_result_unacknowledged: 'Résultat critique non accusé', k_news2_escalation: 'Escalade d’alerte précoce (NEWS2)', emergencyCodes: 'Codes d’urgence',
};
export function homeText(lang: Lang, k: HomeKey, vars?: Record<string, string>) {
  let s = (lang === 'fr' ? homeFr : homeEn)[k];
  if (vars) for (const [a, b] of Object.entries(vars)) s = s.replace(`{${a}}`, b);
  return s;
}
export const useHt = () => { const { lang } = useI18n(); return { lang, h: (k: HomeKey, v?: Record<string, string>) => homeText(lang, k, v) }; };
