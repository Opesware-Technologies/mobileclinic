/** Emergency code strings (EN + FR). Code names and meanings come from the tenant catalogue, never from here. */
import { useI18n, type Lang } from '../i18n';

export const emEn = {
  title: 'Emergency codes', active: 'Active emergency codes', noneActive: 'No active emergency code.', emergency: 'EMERGENCY',
  acknowledge: 'Acknowledge', acknowledged: 'You acknowledged', notAcknowledged: 'Not acknowledged by you', ackCount: '{n} of {total} acknowledged',
  raisedAt: 'Raised {time}', location: 'Location', facility: 'Facility', raise: 'Raise emergency code', raiseTitle: 'Raise an emergency code',
  pickCode: 'Code', pickFacility: 'Facility', locationLabel: 'Location (place only)', locationHint: 'Ward, room or area. Never a patient name or details.',
  review: 'Review', confirmTitle: 'Raise this code now?', confirmBody: '{code} at {location} ({facility}). Everyone on the code’s list at this facility is alerted at once.',
  confirm: 'Raise now', raised: 'Emergency code raised', noCodes: 'No code is set up for your role. Your administrator manages the code list.',
  err_code: 'Choose a code.', err_facility: 'Choose a facility.', err_location: 'Enter the location (up to 200 characters).',
  response: 'What to do', open: 'Open emergency codes', retry: 'Try again',
};
export type EmKey = keyof typeof emEn;
export const emFr: Record<EmKey, string> = {
  title: 'Codes d’urgence', active: 'Codes d’urgence actifs', noneActive: 'Aucun code d’urgence actif.', emergency: 'URGENCE',
  acknowledge: 'Accuser réception', acknowledged: 'Vous avez accusé réception', notAcknowledged: 'Réception non accusée par vous', ackCount: '{n} sur {total} ont accusé réception',
  raisedAt: 'Déclenché {time}', location: 'Lieu', facility: 'Établissement', raise: 'Déclencher un code d’urgence', raiseTitle: 'Déclencher un code d’urgence',
  pickCode: 'Code', pickFacility: 'Établissement', locationLabel: 'Lieu (endroit uniquement)', locationHint: 'Service, salle ou zone. Jamais le nom ni les données d’un patient.',
  review: 'Vérifier', confirmTitle: 'Déclencher ce code maintenant ?', confirmBody: '{code} à {location} ({facility}). Toutes les personnes prévues pour ce code dans cet établissement sont alertées immédiatement.',
  confirm: 'Déclencher', raised: 'Code d’urgence déclenché', noCodes: 'Aucun code n’est prévu pour votre rôle. Votre administrateur gère la liste des codes.',
  err_code: 'Choisissez un code.', err_facility: 'Choisissez un établissement.', err_location: 'Saisissez le lieu (200 caractères au plus).',
  response: 'Conduite à tenir', open: 'Ouvrir les codes d’urgence', retry: 'Réessayer',
};
export function emText(lang: Lang, k: EmKey, vars?: Record<string, string | number>) {
  let s = (lang === 'fr' ? emFr : emEn)[k];
  if (vars) for (const [a, b] of Object.entries(vars)) s = s.replace(`{${a}}`, String(b));
  return s;
}
export const useEm = () => { const { lang } = useI18n(); return { lang, e: (k: EmKey, v?: Record<string, string | number>) => emText(lang, k, v) }; };
