/** Care-plan strings (EN + FR, type-checked). Kept beside the shared dictionary so parallel work on src/i18n/strings.ts does not collide. */
import { useI18n, type Lang } from '../i18n';

export const cpEn = {
  myCarePlans: 'My care plans', carePlans: 'Care plans', noPlans: 'You are not on a care plan yet.', findPlan: 'Find a care plan', catalogue: 'Plans you can join',
  noCatalogue: 'No plan is open for self-subscription at your clinic.', yourDay: 'Your day', nextVisit: 'Next visit', noNextVisit: 'No visit booked yet',
  tasks: 'To do', education: 'Guidance', progress: 'Progress', attendance: 'Visits attended', refills: 'Medicines collected', visits: 'Visits',
  verificationRequired: 'Targets not configured – verification required', patientReported: 'patient-reported', noValues: 'No values recorded yet.',
  subscribe: 'Join this plan', subscribed: 'Request sent. Your care team will review it before the plan starts.', unsubscribe: 'Leave this plan',
  unsubscribeConfirm: 'Leave this plan? Your future visits will be cancelled. Your history is kept.', free: 'No charge', perMonth: 'per month', perQuarter: 'per quarter', perProgramme: 'for the programme',
  pay: 'Pay by mobile money', payPhone: 'Your registered phone number', payProvider: 'Provider', paySent: 'Approve the payment on your phone. Your plan activates once the payment is confirmed.',
  renew: 'Renew', renewHint: 'Plans do not renew automatically. Renew before the end date to keep your visits.', paidUntil: 'Paid until {date}',
  chat: 'Chat with my care team', chatClosed: 'The chat with your care team is not open.', openChat: 'Start a chat', message: 'Message', send: 'Send',
  notEmergency: 'This chat is not for emergencies. If you are unwell or it is urgent, go to the nearest health facility or call emergency services.',
  emergencyNumber: 'Emergency number: {n}', replyTime: 'Expected reply: {t}', shareResult: 'Share a released result', shared: 'Shared: {kind}',
  st_pending_acceptance: 'Waiting for the care team', st_pending_payment: 'Waiting for payment', st_active: 'Active', st_paused: 'Paused', st_completed: 'Completed',
  st_withdrawn: 'Left', st_discharged: 'Discharged', st_declined: 'Not accepted',
  v_planned: 'Planned', v_booked: 'Booked', v_attended: 'Attended', v_missed: 'Missed', v_excused: 'Excused', v_cancelled: 'Cancelled',
  // staff
  myCarePlanPatients: 'My care-plan patients', dueToday: 'Due today', overdue: 'Overdue', reviewsDue: 'Monthly reviews', pendingAcceptance: 'To accept',
  noDue: 'No care-plan visit due today.', noOverdue: 'No missed visit.', noReviews: 'No review due.', caseload: 'Caseload', noCaseload: 'No patient on your caseload.',
  markAttended: 'Attended', markMissed: 'Missed', markExcused: 'Excused', review: 'Monthly review', summary: 'Summary', decisions: 'Decisions (optional)',
  followUpDue: 'Follow-up date (YYYY-MM-DD, optional)', followUpReason: 'Follow-up reason', signReview: 'Sign review', signed: 'Signed',
  enrol: 'Enrol a patient', patientId: 'Patient ID', plan: 'Plan', facility: 'Facility ID', weekday: 'Day of the week', time: 'Time (HH:MM)', timeZone: 'Time zone',
  enrolDone: 'Patient enrolled. Visits are booked on the schedule.', accept: 'Accept and set the day', missedCount: '{n} missed', registry: 'Register link',
  invalid: 'Check the highlighted fields.', done: 'Saved', seq: 'Visit {n}',
};
export type CpKey = keyof typeof cpEn;
export const cpFr: Record<CpKey, string> = {
  myCarePlans: 'Mes plans de soins', carePlans: 'Plans de soins', noPlans: 'Vous ne suivez pas encore de plan de soins.', findPlan: 'Trouver un plan de soins', catalogue: 'Plans auxquels vous pouvez adhérer',
  noCatalogue: 'Aucun plan n’est ouvert à l’adhésion dans votre centre.', yourDay: 'Votre jour', nextVisit: 'Prochaine visite', noNextVisit: 'Aucune visite réservée',
  tasks: 'À faire', education: 'Conseils', progress: 'Évolution', attendance: 'Visites honorées', refills: 'Médicaments retirés', visits: 'Visites',
  verificationRequired: 'Objectifs non configurés – vérification requise', patientReported: 'déclaré par le patient', noValues: 'Aucune valeur enregistrée.',
  subscribe: 'Adhérer à ce plan', subscribed: 'Demande envoyée. Votre équipe soignante l’examinera avant le début du plan.', unsubscribe: 'Quitter ce plan',
  unsubscribeConfirm: 'Quitter ce plan ? Vos visites à venir seront annulées. Votre historique est conservé.', free: 'Gratuit', perMonth: 'par mois', perQuarter: 'par trimestre', perProgramme: 'pour le programme',
  pay: 'Payer par mobile money', payPhone: 'Votre numéro de téléphone enregistré', payProvider: 'Opérateur', paySent: 'Validez le paiement sur votre téléphone. Le plan s’active dès la confirmation du paiement.',
  renew: 'Renouveler', renewHint: 'Les plans ne se renouvellent pas automatiquement. Renouvelez avant la date de fin pour garder vos visites.', paidUntil: 'Payé jusqu’au {date}',
  chat: 'Discuter avec mon équipe soignante', chatClosed: 'La discussion avec votre équipe soignante n’est pas ouverte.', openChat: 'Démarrer une discussion', message: 'Message', send: 'Envoyer',
  notEmergency: 'Cette discussion n’est pas destinée aux urgences. Si vous allez mal ou si c’est urgent, rendez-vous au centre de santé le plus proche ou appelez les secours.',
  emergencyNumber: 'Numéro d’urgence : {n}', replyTime: 'Réponse attendue : {t}', shareResult: 'Partager un résultat publié', shared: 'Partagé : {kind}',
  st_pending_acceptance: 'En attente de l’équipe soignante', st_pending_payment: 'En attente de paiement', st_active: 'Actif', st_paused: 'En pause', st_completed: 'Terminé',
  st_withdrawn: 'Quitté', st_discharged: 'Sorti du plan', st_declined: 'Non accepté',
  v_planned: 'Prévue', v_booked: 'Réservée', v_attended: 'Honorée', v_missed: 'Manquée', v_excused: 'Excusée', v_cancelled: 'Annulée',
  myCarePlanPatients: 'Mes patients en plan de soins', dueToday: 'Prévus aujourd’hui', overdue: 'En retard', reviewsDue: 'Revues mensuelles', pendingAcceptance: 'À accepter',
  noDue: 'Aucune visite de plan de soins aujourd’hui.', noOverdue: 'Aucune visite manquée.', noReviews: 'Aucune revue à faire.', caseload: 'Patients suivis', noCaseload: 'Aucun patient suivi.',
  markAttended: 'Honorée', markMissed: 'Manquée', markExcused: 'Excusée', review: 'Revue mensuelle', summary: 'Synthèse', decisions: 'Décisions (facultatif)',
  followUpDue: 'Date de suivi (AAAA-MM-JJ, facultatif)', followUpReason: 'Motif du suivi', signReview: 'Signer la revue', signed: 'Signée',
  enrol: 'Inscrire un patient', patientId: 'ID du patient', plan: 'Plan', facility: 'ID de l’établissement', weekday: 'Jour de la semaine', time: 'Heure (HH:MM)', timeZone: 'Fuseau horaire',
  enrolDone: 'Patient inscrit. Les visites sont réservées au planning.', accept: 'Accepter et fixer le jour', missedCount: '{n} manquée(s)', registry: 'Lien registre',
  invalid: 'Vérifiez les champs signalés.', done: 'Enregistré', seq: 'Visite {n}',
};
export function cpText(lang: Lang, key: CpKey, vars?: Record<string, string | number>): string {
  let s = (lang === 'fr' ? cpFr : cpEn)[key];
  if (vars) for (const [k, v] of Object.entries(vars)) s = s.replace(`{${k}}`, String(v));
  return s;
}
export function useCp() {
  const { lang } = useI18n();
  return { lang, locale: lang === 'fr' ? 'fr-FR' : 'en-GB', s: (k: CpKey, vars?: Record<string, string | number>) => cpText(lang, k, vars) };
}
