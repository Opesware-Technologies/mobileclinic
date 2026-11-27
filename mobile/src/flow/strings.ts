/** Clinical flow strings (EN + FR): triage queue, next step after triage, doctor ready-for-consult list, priority chips. */
import { useI18n, type Lang } from '../i18n';

export const flowEn = {
  p_stat: 'STAT', p_urgent: 'Urgent', p_untriaged: 'Not yet triaged', p_routine: 'Routine',
  overTarget: 'Over target', waited: 'Waiting {age}', allPoints: 'All points', servicePoint: 'Service point',
  autoRefresh: 'Updates every 30 seconds', updatedAt: 'Updated {time}',
  nextStep: 'Next step', nextStepHint: 'Where should this patient go now?',
  sendToDoctor: 'Send to doctor', sendToDoctorHint: 'Ready for consultation. Pick a consultation room.',
  sendElsewhere: 'Send to another service point', keepInQueue: 'Keep in queue',
  noTicket: 'This patient has no open queue ticket, so they cannot be routed from here. The triage is saved and the doctor list is updated by the server.',
  noRooms: 'No consultation room is set up. Choose another service point, or ask an admin to add one.',
  routedTo: 'Sent to {point}.', routing: 'Sending…', anyRoom: 'Any room', room: 'Room',
  readyTitle: 'Ready for consult', readyEmpty: 'No triaged patients are waiting.', readyHint: 'Triaged patients, most urgent first, then the longest wait.',
  criticalPinned: 'Critical results to acknowledge', waitingTriage: 'Waiting for triage', seeAll: 'See all ({n})',
  doctorAssignNote: 'Rooms are service points. Assigning a named doctor is not supported by the server yet.',
  q_triage: 'Triage', q_doctor: 'Doctor', q_pharmacy: 'Pharmacy', q_lab: 'Laboratory', q_imaging: 'Imaging', q_admission: 'Admissions', q_cashier: 'Cashier',
  myWork: 'Your work now',
  readyTruncated: 'This list is very long: more patients are waiting than can be shown here. The list refills as patients are seen.',
  acuityTruncated: 'The doctor list is too long to load in full: some triaged patients may show as “Not yet triaged”.',
};
export type FlowKey = keyof typeof flowEn;
export const flowFr: Record<FlowKey, string> = {
  p_stat: 'STAT', p_urgent: 'Urgent', p_untriaged: 'Pas encore trié', p_routine: 'Routine',
  overTarget: 'Délai dépassé', waited: 'Attend depuis {age}', allPoints: 'Tous les postes', servicePoint: 'Poste de service',
  autoRefresh: 'Mise à jour toutes les 30 secondes', updatedAt: 'Mis à jour à {time}',
  nextStep: 'Étape suivante', nextStepHint: 'Où ce patient doit-il aller maintenant ?',
  sendToDoctor: 'Envoyer au médecin', sendToDoctorHint: 'Prêt pour la consultation. Choisissez une salle de consultation.',
  sendElsewhere: 'Envoyer vers un autre poste', keepInQueue: 'Garder dans la file',
  noTicket: 'Ce patient n’a pas de ticket ouvert : impossible de l’orienter d’ici. Le tri est enregistré et la liste du médecin est mise à jour par le serveur.',
  noRooms: 'Aucune salle de consultation n’est configurée. Choisissez un autre poste ou demandez à un administrateur d’en ajouter une.',
  routedTo: 'Envoyé vers {point}.', routing: 'Envoi…', anyRoom: 'Toutes les salles', room: 'Salle',
  readyTitle: 'Prêts pour la consultation', readyEmpty: 'Aucun patient trié en attente.', readyHint: 'Patients triés, les plus urgents d’abord, puis la plus longue attente.',
  criticalPinned: 'Résultats critiques à accuser', waitingTriage: 'En attente de tri', seeAll: 'Tout voir ({n})',
  doctorAssignNote: 'Les salles sont des postes de service. L’affectation à un médecin nommé n’est pas encore prise en charge par le serveur.',
  q_triage: 'Tri', q_doctor: 'Médecin', q_pharmacy: 'Pharmacie', q_lab: 'Laboratoire', q_imaging: 'Imagerie', q_admission: 'Admissions', q_cashier: 'Caisse',
  myWork: 'Votre travail maintenant',
  readyTruncated: 'Cette liste est très longue : d’autres patients attendent en plus de ceux affichés. La liste se complète à mesure que les patients sont vus.',
  acuityTruncated: 'La liste du médecin est trop longue pour être chargée en entier : certains patients triés peuvent apparaître « Pas encore trié ».',
};
export function flowT(lang: Lang, k: FlowKey, vars?: Record<string, string>) {
  let s = (lang === 'fr' ? flowFr : flowEn)[k];
  if (vars) for (const [a, b] of Object.entries(vars)) s = s.replace(`{${a}}`, b);
  return s;
}
export const useFt = () => { const { lang } = useI18n(); return { lang, f: (k: FlowKey, v?: Record<string, string>) => flowT(lang, k, v) }; };
