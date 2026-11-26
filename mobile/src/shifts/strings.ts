/** Strings of "My shifts" (EN + FR, type-checked). Kept beside the shared dictionary so parallel work on src/i18n/strings.ts does not collide. */
import { useI18n, type Lang } from '../i18n';

export const shiftEn = {
  myShifts: 'My shifts', todayShift: "Today's shift", noShiftToday: 'No shift today', upcoming: 'Upcoming', past: 'Past', calendar: 'Calendar',
  week: 'Week', month: 'Month', thisWeek: 'This week', thisMonth: 'This month', scheduled: 'Scheduled', worked: 'Worked', shiftsCount: '{n} shifts',
  noShifts: 'No shifts here.', ward: 'Ward / unit', facility: 'Facility', roleOnShift: 'Role on shift', colleagues: 'On shift with you', noColleagues: 'Nobody else on this shift.',
  clockIn: 'Clock in', clockOut: 'Clock out', clockedIn: 'Clocked in', clockedOut: 'Clocked out', serverTime: 'server', deviceTime: 'device',
  late: 'Late by {n} min', onTime: 'On time', earlyLeave: 'Left {n} min early', clockOff: 'Clock in / out is not used by your organisation.',
  st_scheduled: 'Scheduled', st_active: 'In progress', st_completed: 'Completed', st_absent: 'Cancelled', st_reassigned: 'Reassigned',
  swapOrCover: 'Swap or cover', requestSwap: 'Ask a colleague to swap', requestCover: 'Ask a colleague to cover', swapWith: 'Swap with {name}', coverBy: 'Cover by {name}',
  reason: 'Reason (optional)', send: 'Send request', noColleaguesSameRole: 'No colleague with the same role is on the roster.', requestSent: 'Request sent',
  swaps: 'Swap requests', mine: 'Mine', incoming: 'For me', approvals: 'To approve', noSwaps: 'No requests.',
  sw_pending_colleague: 'Waiting for colleague', sw_pending_approval: 'Waiting for approval', sw_approved: 'Approved', sw_rejected: 'Not approved', sw_declined: 'Declined', sw_cancelled: 'Cancelled',
  kind_swap: 'Swap', kind_cover: 'Cover', accept: 'Accept', decline: 'Decline', cancelRequest: 'Cancel request', approve: 'Approve', reject: 'Reject', note: 'Note', noteRequired: 'A note is required to reject.',
  timeOff: 'Request time off', timeOffList: 'Time off', startDate: 'From (YYYY-MM-DD)', endDate: 'To (YYYY-MM-DD)', dateInvalid: 'Enter dates as YYYY-MM-DD, the end not before the start.',
  to_pending: 'Pending', to_approved: 'Approved', to_rejected: 'Not approved', to_cancelled: 'Cancelled', noTimeOff: 'No time-off requests.',
  availability: 'Availability', unavailableDays: 'Days I am unavailable', markUnavailable: 'Mark unavailable', day: 'Day (YYYY-MM-DD)', withdraw: 'Withdraw', noUnavailable: 'No unavailable days marked.',
  availabilityHint: 'HR sees these days when planning the roster.', viewAll: 'Open my shifts', selectShift: 'Select a shift to see its details.', done: 'Saved',
  onShiftNow: 'On shift now', startsIn: 'Starts in {t}', offToday: 'Off today', shiftEnded: 'Shift ended', nextShift: 'Next shift', viewShift: 'View shift', shiftCardLabel: '{status}. {time}, {ward}',
};
export type ShiftKey = keyof typeof shiftEn;
export const shiftFr: Record<ShiftKey, string> = {
  myShifts: 'Mes gardes', todayShift: 'Garde du jour', noShiftToday: 'Pas de garde aujourd’hui', upcoming: 'À venir', past: 'Passées', calendar: 'Calendrier',
  week: 'Semaine', month: 'Mois', thisWeek: 'Cette semaine', thisMonth: 'Ce mois-ci', scheduled: 'Prévu', worked: 'Effectué', shiftsCount: '{n} gardes',
  noShifts: 'Aucune garde ici.', ward: 'Service / unité', facility: 'Établissement', roleOnShift: 'Rôle pendant la garde', colleagues: 'De garde avec vous', noColleagues: 'Personne d’autre sur cette garde.',
  clockIn: 'Pointer l’arrivée', clockOut: 'Pointer le départ', clockedIn: 'Arrivée pointée', clockedOut: 'Départ pointé', serverTime: 'serveur', deviceTime: 'appareil',
  late: 'En retard de {n} min', onTime: 'À l’heure', earlyLeave: 'Parti(e) {n} min plus tôt', clockOff: 'Le pointage n’est pas utilisé par votre organisation.',
  st_scheduled: 'Prévue', st_active: 'En cours', st_completed: 'Terminée', st_absent: 'Annulée', st_reassigned: 'Réattribuée',
  swapOrCover: 'Échange ou remplacement', requestSwap: 'Demander un échange', requestCover: 'Demander un remplacement', swapWith: 'Échanger avec {name}', coverBy: 'Remplacement par {name}',
  reason: 'Motif (facultatif)', send: 'Envoyer la demande', noColleaguesSameRole: 'Aucun collègue du même rôle au planning.', requestSent: 'Demande envoyée',
  swaps: 'Demandes d’échange', mine: 'Les miennes', incoming: 'Pour moi', approvals: 'À approuver', noSwaps: 'Aucune demande.',
  sw_pending_colleague: 'En attente du collègue', sw_pending_approval: 'En attente d’approbation', sw_approved: 'Approuvée', sw_rejected: 'Refusée', sw_declined: 'Déclinée', sw_cancelled: 'Annulée',
  kind_swap: 'Échange', kind_cover: 'Remplacement', accept: 'Accepter', decline: 'Décliner', cancelRequest: 'Annuler la demande', approve: 'Approuver', reject: 'Refuser', note: 'Note', noteRequired: 'Une note est requise pour refuser.',
  timeOff: 'Demander un congé', timeOffList: 'Congés', startDate: 'Du (AAAA-MM-JJ)', endDate: 'Au (AAAA-MM-JJ)', dateInvalid: 'Saisissez les dates au format AAAA-MM-JJ, la fin pas avant le début.',
  to_pending: 'En attente', to_approved: 'Approuvé', to_rejected: 'Refusé', to_cancelled: 'Annulé', noTimeOff: 'Aucune demande de congé.',
  availability: 'Disponibilités', unavailableDays: 'Jours où je suis indisponible', markUnavailable: 'Marquer indisponible', day: 'Jour (AAAA-MM-JJ)', withdraw: 'Retirer', noUnavailable: 'Aucun jour d’indisponibilité.',
  availabilityHint: 'Les RH voient ces jours lors de la planification.', viewAll: 'Ouvrir mes gardes', selectShift: 'Sélectionnez une garde pour voir le détail.', done: 'Enregistré',
  onShiftNow: 'En garde', startsIn: 'Commence dans {t}', offToday: 'Repos aujourd’hui', shiftEnded: 'Garde terminée', nextShift: 'Prochaine garde', viewShift: 'Voir la garde', shiftCardLabel: '{status}. {time}, {ward}',
};
export function shiftText(lang: Lang, key: ShiftKey, vars?: Record<string, string | number>): string {
  let s = (lang === 'fr' ? shiftFr : shiftEn)[key];
  if (vars) for (const [k, v] of Object.entries(vars)) s = s.replace(`{${k}}`, String(v));
  return s;
}
export function useSt() {
  const { lang } = useI18n();
  return { lang, locale: lang === 'fr' ? 'fr-FR' : 'en-GB', s: (k: ShiftKey, vars?: Record<string, string | number>) => shiftText(lang, k, vars) };
}
export const validDate = (v: string) => /^\d{4}-\d{2}-\d{2}$/.test(v) && !Number.isNaN(new Date(`${v}T00:00:00Z`).getTime()) && new Date(`${v}T00:00:00Z`).toISOString().startsWith(v);
