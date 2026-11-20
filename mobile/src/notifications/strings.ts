/** Strings of the header bell and the Notifications screens (EN + FR, type-checked). */
import { useI18n, type Lang } from '../i18n';

export const notifEn = {
  notifications: 'Notifications', bellLabel: 'Notifications', bellLabelUnread: 'Notifications, {n} unread', bellHint: 'Opens your notifications',
  unread: 'Unread', earlier: 'Earlier', allCaughtUp: 'You are all caught up', allCaughtUpBody: 'Shift alerts, new results, messages and decisions on your requests appear here.',
  sentToPatients: 'Notifications sent to patients', sentToPatientsHint: 'Administrator view of SMS and push messages sent to patients.',
  newResult: 'New result', newImaging: 'New imaging result', visitSoon: 'Upcoming visit', billDue: 'Bill to pay', sentReminder: 'Reminder from your clinic',
  fromClinic: 'Sent by your clinic', needsAttention: 'Needs your attention', reminders: 'Reminders',
  patientGap: 'Built from your messages, results, visits and bills. Reminders sent by SMS are listed for reference.',
  unreadBadge: 'New',
  grpMyWork: 'My work', grpClinical: 'Clinical', grpAccount: 'Account & settings', grpMyCare: 'My care', inboxChats: 'Health Chats', inboxChatsGap: 'Chat threads are not on mobile yet; Health Chat alerts arrive in Notifications.', inboxResults: 'Results', inboxResultsHint: 'Critical and new results to acknowledge', identityServer: 'Sign-in server',
};
export type NotifKey = keyof typeof notifEn;
export const notifFr: Record<NotifKey, string> = {
  notifications: 'Notifications', bellLabel: 'Notifications', bellLabelUnread: 'Notifications, {n} non lues', bellHint: 'Ouvre vos notifications',
  unread: 'Non lues', earlier: 'Plus tôt', allCaughtUp: 'Vous êtes à jour', allCaughtUpBody: 'Les alertes de garde, nouveaux résultats, messages et décisions sur vos demandes apparaissent ici.',
  sentToPatients: 'Notifications envoyées aux patients', sentToPatientsHint: 'Vue administrateur des SMS et notifications push envoyés aux patients.',
  newResult: 'Nouveau résultat', newImaging: 'Nouveau résultat d’imagerie', visitSoon: 'Rendez-vous proche', billDue: 'Facture à régler', sentReminder: 'Rappel de votre clinique',
  fromClinic: 'Envoyé par votre clinique', needsAttention: 'À traiter', reminders: 'Rappels',
  patientGap: 'Construit à partir de vos messages, résultats, rendez-vous et factures. Les rappels envoyés par SMS sont listés pour information.',
  unreadBadge: 'Nouveau',
  grpMyWork: 'Mon travail', grpClinical: 'Clinique', grpAccount: 'Compte et réglages', grpMyCare: 'Mes soins', inboxChats: 'Discussions santé', inboxChatsGap: 'Les fils de discussion ne sont pas encore sur mobile ; les alertes arrivent dans Notifications.', inboxResults: 'Résultats', inboxResultsHint: 'Résultats critiques et nouveaux à accuser', identityServer: 'Serveur de connexion',
};
export function notifText(lang: Lang, key: NotifKey, vars?: Record<string, string | number>): string {
  let s = (lang === 'fr' ? notifFr : notifEn)[key];
  if (vars) for (const [k, v] of Object.entries(vars)) s = s.replace(`{${k}}`, String(v));
  return s;
}
export function useNt() {
  const { lang } = useI18n();
  return { lang, n: (k: NotifKey, vars?: Record<string, string | number>) => notifText(lang, k, vars) };
}
/** "Notifications, 3 unread" / "Notifications" (screen-reader label of the bell). */
export const bellLabel = (lang: Lang, count: number) => (count > 0 ? notifText(lang, 'bellLabelUnread', { n: count }) : notifText(lang, 'bellLabel'));
