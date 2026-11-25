/**
 * Strings of the flows owned here (registration form, notification / inbox / sync detail pages, shift handover, progress notes, medication history).
 * Kept beside the shared dictionary so parallel work on src/i18n/strings.ts does not collide; EN and FR are always both present (type-checked).
 */
import { useI18n, type Lang } from '../i18n';

export const flowEn = {
  required: 'Required',
  dateOfBirth: 'Date of birth', dobFormat: 'YYYY-MM-DD', dobApproximate: 'Exact date unknown (estimated year)', estimatedYear: 'Estimated year of birth',
  dobInvalid: 'Enter a real date, not in the future, as YYYY-MM-DD.', yearInvalid: 'Enter a year from {min} to {max}.', dobApproxShort: 'approx.',
  emergencyContacts: 'Emergency contacts', emergencyContact: 'Emergency contact', contactName: 'Name', contactPhone: 'Phone', relationship: 'Relationship',
  addContact: 'Add another contact', removeContact: 'Remove', primaryContact: 'Primary', phoneInvalid: 'Enter a phone number (digits, + allowed).',
  rel_parent: 'Parent', rel_spouse_partner: 'Spouse / partner', rel_child: 'Child', rel_sibling: 'Sibling', rel_other_relative: 'Other relative', rel_guardian: 'Guardian',
  rel_friend: 'Friend', rel_other: 'Other', noContacts: 'No emergency contact recorded.', dobNotRecorded: 'Not recorded',
  requiredHint: 'Fields marked * are required.',
  yearsShort: 'y',
  rangeError: 'Enter a whole number from {min} to {max} {unit}.',
  tooLong: 'Too long: at most {max} characters.',
  draftRestored: 'Draft restored from this device (encrypted).',
  draftSaved: 'Draft saved on this device',
  discardDraft: 'Discard draft',
  stepOf: 'Step {n} of {total}',
  // detail pages
  notificationDetail: 'Notification', taskDetail: 'Task', syncItem: 'Queued change',
  category: 'Category', received: 'Received', readAt: 'Read', unreadState: 'Not read yet', openRecord: 'Open the record',
  noMobileScreen: 'This record opens on the web (medicabria.com); there is no mobile screen for it.',
  priority: 'Priority', status: 'Status', type: 'Type', created: 'Created', patient: 'Patient', summaryLabel: 'Summary',
  attempts: 'Attempts', lastError: 'Last error', queuedAt: 'Queued', kind: 'Kind', notFound: 'This item is no longer here.',
  kind_triage: 'Triage vitals', kind_message_send: 'Secure message', kind_worklist_complete: 'Worklist item done', kind_emar_administer: 'Medication given',
  cat_result: 'Result', cat_medication: 'Medication', cat_task: 'Task', cat_queue: 'Queue', cat_system: 'System', cat_shift: 'Shift', cat_workforce: 'Roster',
  task_result_sign_off: 'Result sign-off', task_resident_cosign: 'Co-signature', task_verbal_order: 'Verbal order', task_shift_handoff: 'Shift handoff',
  prio_critical: 'Critical', prio_high: 'High', prio_routine: 'Routine',
  // handover (SBAR)
  handover: 'Shift handover', handovers: 'Shift handovers', writeHandover: 'Write handover', newHandover: 'New handover',
  sbarS: 'Situation', sbarB: 'Background', sbarA: 'Assessment', sbarR: 'Recommendation',
  sbarSHint: 'What is happening with the patient now?', sbarBHint: 'Relevant history, diagnosis, treatment so far.',
  sbarAHint: 'Your assessment: what you think the problem is.', sbarRHint: 'What the incoming team should do, and when.',
  open: 'Open', acknowledged: 'Acknowledged', acknowledge: 'Acknowledge handover', acknowledgeConfirm: 'Confirm you have read this handover and take over the patient.',
  writtenBy: 'Written by', acknowledgedBy: 'Acknowledged by', ownHandover: 'You wrote this handover: the incoming nurse or doctor acknowledges it.',
  noHandovers: 'No handovers.', noNotes: 'No progress notes yet.', noMeds: 'No medicines recorded.', change: 'Change',
  choosePatient: 'Choose a patient', searchPatient: 'Search by name or clinic number',
  // progress notes
  progressNotes: 'Progress notes', newNote: 'New progress note', template: 'Template',
  tpl_soap: 'SOAP', tpl_ward_round: 'Ward round', tpl_procedure: 'Procedure', tpl_free: 'Free text',
  noteS: 'Subjective', noteO: 'Objective', noteA: 'Assessment', noteP: 'Plan',
  saveDraft: 'Save draft', sign: 'Sign', signConfirm: 'Sign this note? A signed note cannot be changed.', draft: 'Draft', signed: 'Signed',
  oneSection: 'Write at least one section.',
  tplHint_soap: 'Subjective, objective, assessment, plan.', tplHint_ward_round: 'Overnight events, examination, impression, today’s plan.',
  tplHint_procedure: 'Indication and consent, procedure done, findings, aftercare.', tplHint_free: 'Write in any section.',
  notesScope: 'Prescribing, lab orders and referrals are done on the web in this phase. Orders are shown read-only.',
  // medications (read-only)
  medHistory: 'Medication history', prnOrders: 'As-needed (PRN) medicines', lastGiven: 'Last given', neverGiven: 'Not given yet',
  minInterval: 'Minimum interval', nextAllowed: 'Next dose allowed from', allowedNow: 'Can be given now if needed',
  intervalNotSet: 'No minimum interval on the order: check the prescription before giving.',
  prnGiveVia: 'Give from the eMAR screen (patient and drug are checked there).',
  given: 'Given', held: 'Held', refused: 'Refused', omitted: 'Omitted', scheduledS: 'Scheduled',
  minutesShort: 'min', hoursShort: 'h',
  f_channel: 'Channel', f_templateCode: 'Template', f_status: 'Status', f_createdAt: 'Created', f_sentAt: 'Sent', f_failureReason: 'Failure reason',
};
export type FlowKey = keyof typeof flowEn;

export const flowFr: Record<FlowKey, string> = {
  required: 'Obligatoire',
  dateOfBirth: 'Date de naissance', dobFormat: 'AAAA-MM-JJ', dobApproximate: 'Date exacte inconnue (année estimée)', estimatedYear: 'Année de naissance estimée',
  dobInvalid: 'Saisissez une date réelle, pas dans le futur, au format AAAA-MM-JJ.', yearInvalid: 'Saisissez une année de {min} à {max}.', dobApproxShort: 'approx.',
  emergencyContacts: 'Contacts d’urgence', emergencyContact: 'Contact d’urgence', contactName: 'Nom', contactPhone: 'Téléphone', relationship: 'Lien',
  addContact: 'Ajouter un contact', removeContact: 'Retirer', primaryContact: 'Principal', phoneInvalid: 'Saisissez un numéro de téléphone (chiffres, + autorisé).',
  rel_parent: 'Parent', rel_spouse_partner: 'Conjoint(e) / partenaire', rel_child: 'Enfant', rel_sibling: 'Frère / sœur', rel_other_relative: 'Autre membre de la famille', rel_guardian: 'Tuteur / tutrice',
  rel_friend: 'Ami(e)', rel_other: 'Autre', noContacts: 'Aucun contact d’urgence enregistré.', dobNotRecorded: 'Non renseignée',
  requiredHint: 'Les champs marqués * sont obligatoires.',
  yearsShort: 'ans',
  rangeError: 'Saisissez un nombre entier de {min} à {max} {unit}.',
  tooLong: 'Trop long : {max} caractères au maximum.',
  draftRestored: 'Brouillon restauré depuis cet appareil (chiffré).',
  draftSaved: 'Brouillon enregistré sur cet appareil',
  discardDraft: 'Supprimer le brouillon',
  stepOf: 'Étape {n} sur {total}',
  notificationDetail: 'Notification', taskDetail: 'Tâche', syncItem: 'Modification en attente',
  category: 'Catégorie', received: 'Reçue', readAt: 'Lue', unreadState: 'Pas encore lue', openRecord: 'Ouvrir le dossier',
  noMobileScreen: 'Ce dossier s’ouvre sur le web (medicabria.com) ; il n’a pas d’écran mobile.',
  priority: 'Priorité', status: 'Statut', type: 'Type', created: 'Créée', patient: 'Patient', summaryLabel: 'Résumé',
  attempts: 'Tentatives', lastError: 'Dernière erreur', queuedAt: 'En file depuis', kind: 'Nature', notFound: 'Cet élément n’est plus ici.',
  kind_triage: 'Constantes de tri', kind_message_send: 'Message sécurisé', kind_worklist_complete: 'Élément de liste terminé', kind_emar_administer: 'Médicament administré',
  cat_result: 'Résultat', cat_medication: 'Médicament', cat_task: 'Tâche', cat_queue: 'File d’attente', cat_system: 'Système', cat_shift: 'Garde', cat_workforce: 'Planning',
  task_result_sign_off: 'Validation de résultat', task_resident_cosign: 'Contre-signature', task_verbal_order: 'Prescription orale', task_shift_handoff: 'Relève',
  prio_critical: 'Critique', prio_high: 'Haute', prio_routine: 'Routine',
  handover: 'Relève d’équipe', handovers: 'Relèves d’équipe', writeHandover: 'Rédiger la relève', newHandover: 'Nouvelle relève',
  sbarS: 'Situation', sbarB: 'Contexte', sbarA: 'Évaluation', sbarR: 'Recommandation',
  sbarSHint: 'Que se passe-t-il pour le patient maintenant ?', sbarBHint: 'Antécédents utiles, diagnostic, traitement en cours.',
  sbarAHint: 'Votre évaluation : quel est le problème selon vous.', sbarRHint: 'Ce que l’équipe suivante doit faire, et quand.',
  open: 'Ouverte', acknowledged: 'Prise en compte', acknowledge: 'Prendre en compte la relève', acknowledgeConfirm: 'Confirmez avoir lu cette relève et prendre en charge le patient.',
  writtenBy: 'Rédigée par', acknowledgedBy: 'Prise en compte par', ownHandover: 'Vous avez rédigé cette relève : l’infirmier(ère) ou le médecin entrant la prend en compte.',
  noHandovers: 'Aucune relève.', noNotes: 'Pas encore de note d’évolution.', noMeds: 'Aucun médicament enregistré.', change: 'Changer',
  choosePatient: 'Choisir un patient', searchPatient: 'Rechercher par nom ou numéro de dossier',
  progressNotes: 'Notes d’évolution', newNote: 'Nouvelle note d’évolution', template: 'Modèle',
  tpl_soap: 'SOAP', tpl_ward_round: 'Visite', tpl_procedure: 'Acte', tpl_free: 'Texte libre',
  noteS: 'Subjectif', noteO: 'Objectif', noteA: 'Évaluation', noteP: 'Plan',
  saveDraft: 'Enregistrer le brouillon', sign: 'Signer', signConfirm: 'Signer cette note ? Une note signée ne peut plus être modifiée.', draft: 'Brouillon', signed: 'Signée',
  oneSection: 'Rédigez au moins une section.',
  tplHint_soap: 'Subjectif, objectif, évaluation, plan.', tplHint_ward_round: 'Événements de la nuit, examen, impression, plan du jour.',
  tplHint_procedure: 'Indication et consentement, acte réalisé, constatations, suites.', tplHint_free: 'Rédigez dans n’importe quelle section.',
  notesScope: 'Les prescriptions, examens et orientations se font sur le web pour cette phase. Les prescriptions sont affichées en lecture seule.',
  medHistory: 'Historique des médicaments', prnOrders: 'Médicaments si besoin', lastGiven: 'Dernière prise', neverGiven: 'Pas encore donné',
  minInterval: 'Intervalle minimal', nextAllowed: 'Prochaine prise possible à partir de', allowedNow: 'Peut être donné maintenant si besoin',
  intervalNotSet: 'Pas d’intervalle minimal sur la prescription : vérifiez-la avant de donner.',
  prnGiveVia: 'Administrer depuis l’écran eMAR (patient et médicament y sont vérifiés).',
  given: 'Donné', held: 'Suspendu', refused: 'Refusé', omitted: 'Omis', scheduledS: 'Prévu',
  minutesShort: 'min', hoursShort: 'h',
  f_channel: 'Canal', f_templateCode: 'Modèle', f_status: 'Statut', f_createdAt: 'Créée', f_sentAt: 'Envoyée', f_failureReason: 'Motif d’échec',
};

export function flowText(lang: Lang, key: FlowKey, vars?: Record<string, string | number>): string {
  let s = (lang === 'fr' ? flowFr : flowEn)[key] ?? flowEn[key];
  if (vars) for (const [k, v] of Object.entries(vars)) s = s.split(`{${k}}`).join(String(v));
  return s.replace(/\s+\./g, '.').trim();
}

/** `ft('key', {vars})` in the current app language. */
export function useFt() {
  const { lang } = useI18n();
  return (key: FlowKey, vars?: Record<string, string | number>) => flowText(lang, key, vars);
}
/** Look up a dynamic key (enum value) with a fallback that is never a raw enum string with underscores. */
export function flowLabel(lang: Lang, prefix: string, value: string | null | undefined): string {
  if (!value) return '—';
  const k = `${prefix}${value}` as FlowKey;
  return k in flowEn ? flowText(lang, k) : value.replace(/_/g, ' ');
}
