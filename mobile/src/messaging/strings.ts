/**
 * Strings of secure clinical messaging (staff Health Chats tab, patient portal attachments). Kept beside the shared dictionary so parallel work on
 * src/i18n/strings.ts does not collide; EN and FR are always both present (type-checked).
 */
import { useI18n, type Lang } from '../i18n';

export const msgEn = {
  messages: 'Health Chats', newConversation: 'New health chat', newGroup: 'New group', directory: 'Directory', search: 'Search',
  searchStaff: 'Name, staff ID, department or role', noConversations: 'No health chats yet.', noMessages: 'No messages yet.',
  unread: 'unread', muted: 'Muted', mute: 'Mute', unmute: 'Unmute', members: 'Members', addMembers: 'Add members',
  kind_direct: 'Direct', kind_group: 'Group', kind_care_team: 'Care team', kind_department: 'Department', kind_consult: 'Consult',
  title: 'Title', department: 'Department / specialty', create: 'Create', start: 'Start conversation', chooseKind: 'Conversation type',
  carePatient: 'Patient for the care team', pickPatient: 'Find a patient', searchPatient: 'Name or clinic number (3+ characters)',
  routedTo: 'Routed to on-call', noOnCall: 'Nobody is entered as on-call for this department. The consult is open for the department.',
  composerOptions: 'Message options: priority, template, attach', composerPlaceholder: 'Write a message', send: 'Send', sending: 'Sending…', queued: 'Queued: will send when back online', attach: 'Attach from Medicabria',
  attachTitle: 'Attach from Medicabria', attachHint: 'Only a reference is shared. Each reader sees the item only if they are cleared to view it.',
  remove: 'Remove', ordersNotice: 'Chat is not an order channel: place orders through ordering, never by message.',
  priority: 'Priority', prio_routine: 'Routine', prio_urgent: 'Urgent', prio_stat: 'STAT',
  template: 'Template', tpl_none: 'Free text', tpl_sbar: 'SBAR', tpl_consult_request: 'Consult request', tpl_result_notification: 'Result notification',
  tpl_handover_note: 'Handover note', tpl_callback_request: 'Callback request',
  f_situation: 'Situation', f_background: 'Background', f_assessment: 'Assessment', f_recommendation: 'Recommendation', f_question: 'Question',
  f_urgency: 'Urgency', f_reason: 'Reason', f_specialty: 'Specialty', f_summary: 'Summary', f_action: 'Action needed', f_outstanding: 'Outstanding tasks',
  f_risks: 'Risks', f_callbackBy: 'Call back by', f_extension: 'Extension / bleep',
  ackRequired: 'Acknowledgement required', acknowledge: 'Acknowledge', ackedBy: 'Acknowledged by {name} at {time}', readBy: 'Read by {n}',
  escalated: 'Escalated to on-call', escalatedTo: 'Escalated to {name} (on-call)',
  breakGlassUsed: '{name} used emergency access to this care team', notOnCareTeam: 'You are not on this patient’s care team. Ask a member to invite you, or use emergency access.',
  breakGlass: 'Emergency access', breakGlassPurpose: 'Reason for emergency access (required)', breakGlassHint: 'Recorded and audited. Every care-team member is alerted.', saveToChart: 'Save to chart', savedToChart: 'Saved to chart',
  deleteForMe: 'Delete for me', deleteForMeHint: 'Hidden for you only. The record is kept per the retention policy.',
  you: 'You', clinicalItem: 'Clinical item', notCleared: "You don't have clearance to view this item", open: 'Open', changedSince: 'Updated since it was shared',
  item_lab_result: 'Lab result', item_imaging_report: 'Imaging report', item_prescription: 'Prescription', item_vitals: 'Vitals / NEWS2',
  item_encounter: 'Encounter note', item_progress_note: 'Progress note', item_emar_entry: 'Medication administration', item_invoice: 'Invoice',
  item_appointment: 'Appointment', item_document: 'Document', itemDetail: 'Shared item',
  patientContext: 'Patient', allergies: 'Allergies', nkda: 'No known allergies', allergiesNotRecorded: 'Allergies not recorded', mrn: 'MRN',
  selectConversation: 'Select a conversation', loadingOlder: 'Load older', onCall: 'On call', noStaff: 'No staff found.',
  pickType: 'Record type', close: 'Close', noRecords: 'No records of this type.', polling: 'Updates every few seconds while open.',
  attachMenu: 'Attach', attachCamera: 'Take photo', attachLibrary: 'Photo library', attachDocument: 'Document (PDF)', attachRecord: 'Record from Medicabria',
  attachLimits: 'JPEG, PNG or PDF · up to {size} each · {n} per message', attachLimitsImagesOnly: 'JPEG or PNG · up to {size} each · {n} per message',
  attachLimitsDocsOnly: 'PDF · up to {size} each · {n} per message',
  needsAppUpdate: 'Needs an app update', cameraDenied: 'Camera access is off. Allow it in Settings to take a photo.', libraryDenied: 'Photo access is off. Allow it in Settings.',
  fileTooBig: 'This file is larger than {size}.', fileWrongType: 'Only JPEG, PNG and PDF files can be sent.', fileHeic: 'HEIC photos cannot be sent. Take or choose the photo again (it is converted to JPEG).',
  fileDisabled: 'Your organisation does not allow this type of file.', fileTooMany: 'At most {n} files per message.',
  uploading: 'Uploading {p}%', uploadWaiting: 'Waiting for network', uploadFailed: 'Upload failed', uploaded: 'Ready to send', cancel: 'Cancel',
  filesQueued: 'Files queued: they will upload and send when back online', filesPending: 'Wait for the files to finish uploading',
  photo: 'Photo', document: 'Document', openImage: 'Open photo {name}', openDocument: 'Open document {name}, {type}, {size}',
  viewerClose: 'Close viewer', viewerZoomHint: 'Pinch or double-tap to zoom', share: 'Share', shareBlocked: 'Sharing outside the app is turned off by your organisation for this chat.',
  pdfNoViewer: 'This app version has no built-in PDF viewer, and your organisation does not allow opening patient files in other apps. Ask an administrator, or view it on the web.',
  pdfOpening: 'Opening document…', fileUnavailable: 'This file is no longer available to you.', removeFile: 'Remove {name}',
  purposeLoading: 'Loading the purposes of sharing…', purposeUnavailable: 'The purposes of sharing could not be loaded, so this message cannot be sent yet.', retry: 'Try again',
  purpose: 'Purpose of sharing', purposeHint: 'This chat shares patient data. Choose why; it is recorded in the disclosure log.',
  purposeText: 'State the purpose', purposeInvalid: 'The purpose was not accepted. Choose a purpose from the list and try again.',
  purpose_consult: 'Consult', purpose_second_opinion: 'Second opinion', purpose_handover: 'Handover', purpose_referral: 'Referral',
  purpose_medication_query: 'Medication query', purpose_result_review: 'Result review', purpose_other: 'Other (state the purpose)',
  purposeResolve: 'Mark purpose resolved', purposeNotNeeded: 'Not needed', purposeResolvedDone: 'Purpose marked resolved',
  purposeNotNeededDone: 'Marked not needed', purposeAlready: 'Already resolved', purposeNothing: 'Nothing to resolve for this message',
  screenshotTitle: 'Screenshot detected', screenshotBody: 'This screen shows confidential patient information. Screenshots are recorded in the audit log. Delete the image and do not share it.',
} as const;

export type MsgKey = keyof typeof msgEn;

export const msgFr: Record<MsgKey, string> = {
  messages: 'Discussions santé', newConversation: 'Nouvelle discussion santé', newGroup: 'Nouveau groupe', directory: 'Annuaire', search: 'Rechercher',
  searchStaff: 'Nom, matricule, service ou rôle', noConversations: 'Aucune discussion santé.', noMessages: 'Aucun message.',
  unread: 'non lu(s)', muted: 'En sourdine', mute: 'Mettre en sourdine', unmute: 'Réactiver', members: 'Membres', addMembers: 'Ajouter des membres',
  kind_direct: 'Direct', kind_group: 'Groupe', kind_care_team: 'Équipe de soins', kind_department: 'Service', kind_consult: 'Avis spécialisé',
  title: 'Titre', department: 'Service / spécialité', create: 'Créer', start: 'Démarrer la conversation', chooseKind: 'Type de conversation',
  carePatient: 'Patient de l’équipe de soins', pickPatient: 'Trouver un patient', searchPatient: 'Nom ou numéro de dossier (3 caractères min.)',
  routedTo: 'Transmis à l’astreinte', noOnCall: 'Personne n’est inscrit d’astreinte pour ce service. La demande d’avis reste ouverte au service.',
  composerOptions: 'Options du message : priorité, modèle, pièce jointe', composerPlaceholder: 'Écrire un message', send: 'Envoyer', sending: 'Envoi…', queued: 'En attente : sera envoyé au retour du réseau', attach: 'Joindre depuis Medicabria',
  attachTitle: 'Joindre depuis Medicabria', attachHint: 'Seule une référence est partagée. Chaque lecteur ne voit l’élément que s’il y est habilité.',
  remove: 'Retirer', ordersNotice: 'La messagerie n’est pas un canal de prescription : passez les ordres par la prescription, jamais par message.',
  priority: 'Priorité', prio_routine: 'Routine', prio_urgent: 'Urgent', prio_stat: 'Immédiat (STAT)',
  template: 'Modèle', tpl_none: 'Texte libre', tpl_sbar: 'SBAR', tpl_consult_request: 'Demande d’avis', tpl_result_notification: 'Notification de résultat',
  tpl_handover_note: 'Note de relève', tpl_callback_request: 'Demande de rappel',
  f_situation: 'Situation', f_background: 'Contexte', f_assessment: 'Évaluation', f_recommendation: 'Recommandation', f_question: 'Question',
  f_urgency: 'Urgence', f_reason: 'Motif', f_specialty: 'Spécialité', f_summary: 'Résumé', f_action: 'Action requise', f_outstanding: 'Tâches en suspens',
  f_risks: 'Risques', f_callbackBy: 'Rappeler avant', f_extension: 'Poste / bip',
  ackRequired: 'Accusé de réception requis', acknowledge: 'Accuser réception', ackedBy: 'Reçu par {name} à {time}', readBy: 'Lu par {n}',
  escalated: 'Escaladé à l’astreinte', escalatedTo: 'Escaladé à {name} (astreinte)',
  breakGlassUsed: '{name} a utilisé l’accès d’urgence à cette équipe de soins', notOnCareTeam: 'Vous ne faites pas partie de l’équipe de soins de ce patient. Demandez à un membre de vous inviter, ou utilisez l’accès d’urgence.',
  breakGlass: 'Accès d’urgence', breakGlassPurpose: 'Motif de l’accès d’urgence (obligatoire)', breakGlassHint: 'Enregistré et audité. Tous les membres de l’équipe de soins sont alertés.', saveToChart: 'Verser au dossier', savedToChart: 'Versé au dossier',
  deleteForMe: 'Supprimer pour moi', deleteForMeHint: 'Masqué pour vous seulement. L’enregistrement est conservé selon la politique de conservation.',
  you: 'Vous', clinicalItem: 'Élément clinique', notCleared: 'Vous n’êtes pas habilité(e) à voir cet élément', open: 'Ouvrir', changedSince: 'Mis à jour depuis le partage',
  item_lab_result: 'Résultat de laboratoire', item_imaging_report: 'Compte rendu d’imagerie', item_prescription: 'Ordonnance', item_vitals: 'Constantes / NEWS2',
  item_encounter: 'Note de consultation', item_progress_note: 'Note d’évolution', item_emar_entry: 'Administration de médicament', item_invoice: 'Facture',
  item_appointment: 'Rendez-vous', item_document: 'Document', itemDetail: 'Élément partagé',
  patientContext: 'Patient', allergies: 'Allergies', nkda: 'Aucune allergie connue', allergiesNotRecorded: 'Allergies non renseignées', mrn: 'N° dossier',
  selectConversation: 'Sélectionnez une conversation', loadingOlder: 'Messages plus anciens', onCall: 'Astreinte', noStaff: 'Aucun membre du personnel trouvé.',
  pickType: 'Type d’élément', close: 'Fermer', noRecords: 'Aucun élément de ce type.', polling: 'Mise à jour toutes les quelques secondes.',
  attachMenu: 'Joindre', attachCamera: 'Prendre une photo', attachLibrary: 'Photothèque', attachDocument: 'Document (PDF)', attachRecord: 'Élément de Medicabria',
  attachLimits: 'JPEG, PNG ou PDF · jusqu’à {size} chacun · {n} par message', attachLimitsImagesOnly: 'JPEG ou PNG · jusqu’à {size} chacun · {n} par message',
  attachLimitsDocsOnly: 'PDF · jusqu’à {size} chacun · {n} par message',
  needsAppUpdate: 'Mise à jour de l’application requise', cameraDenied: 'L’accès à l’appareil photo est désactivé. Autorisez-le dans les Réglages.', libraryDenied: 'L’accès aux photos est désactivé. Autorisez-le dans les Réglages.',
  fileTooBig: 'Ce fichier dépasse {size}.', fileWrongType: 'Seuls les fichiers JPEG, PNG et PDF peuvent être envoyés.', fileHeic: 'Les photos HEIC ne peuvent pas être envoyées. Reprenez ou choisissez à nouveau la photo (elle est convertie en JPEG).',
  fileDisabled: 'Votre organisation n’autorise pas ce type de fichier.', fileTooMany: '{n} fichiers au maximum par message.',
  uploading: 'Envoi {p} %', uploadWaiting: 'En attente du réseau', uploadFailed: 'Échec de l’envoi', uploaded: 'Prêt à envoyer', cancel: 'Annuler',
  filesQueued: 'Fichiers en attente : ils seront envoyés au retour du réseau', filesPending: 'Attendez la fin de l’envoi des fichiers',
  photo: 'Photo', document: 'Document', openImage: 'Ouvrir la photo {name}', openDocument: 'Ouvrir le document {name}, {type}, {size}',
  viewerClose: 'Fermer la visionneuse', viewerZoomHint: 'Pincez ou touchez deux fois pour zoomer', share: 'Partager', shareBlocked: 'Le partage hors de l’application est désactivé par votre organisation pour cette discussion.',
  pdfNoViewer: 'Cette version de l’application n’a pas de lecteur PDF intégré, et votre organisation n’autorise pas l’ouverture des fichiers patients dans d’autres applications. Contactez un administrateur, ou consultez-le sur le web.',
  pdfOpening: 'Ouverture du document…', fileUnavailable: 'Ce fichier ne vous est plus accessible.', removeFile: 'Retirer {name}',
  purposeLoading: 'Chargement des finalités du partage…', purposeUnavailable: 'Impossible de charger les finalités du partage : ce message ne peut pas encore être envoyé.', retry: 'Réessayer',
  purpose: 'Finalité du partage', purposeHint: 'Cette discussion partage des données patient. Indiquez pourquoi ; c’est consigné dans le registre des communications.',
  purposeText: 'Précisez la finalité', purposeInvalid: 'La finalité n’a pas été acceptée. Choisissez une finalité dans la liste et réessayez.',
  purpose_consult: 'Avis', purpose_second_opinion: 'Second avis', purpose_handover: 'Relève', purpose_referral: 'Orientation',
  purpose_medication_query: 'Question sur un médicament', purpose_result_review: 'Revue de résultat', purpose_other: 'Autre (précisez la finalité)',
  purposeResolve: 'Finalité atteinte', purposeNotNeeded: 'Sans objet', purposeResolvedDone: 'Finalité marquée comme atteinte',
  purposeNotNeededDone: 'Marqué sans objet', purposeAlready: 'Déjà clôturé', purposeNothing: 'Rien à clôturer pour ce message',
  screenshotTitle: 'Capture d’écran détectée', screenshotBody: 'Cet écran contient des informations patient confidentielles. Les captures d’écran sont consignées dans le journal d’audit. Supprimez l’image et ne la partagez pas.',
};

export function msgText(lang: Lang, key: MsgKey, vars?: Record<string, string | number>): string {
  let s: string = (lang === 'fr' ? msgFr : msgEn)[key] ?? msgEn[key];
  if (vars) for (const [k, v] of Object.entries(vars)) s = s.split(`{${k}}`).join(String(v));
  return s;
}

export function useMt() {
  const { lang } = useI18n();
  return { lang, mt: (k: MsgKey, vars?: Record<string, string | number>) => msgText(lang, k, vars) };
}

/** Label of an item type ("Lab result"); unknown types fall back to the generic "Clinical item". */
export function itemLabel(lang: Lang, type: string | null | undefined): string {
  const k = `item_${type ?? ''}` as MsgKey;
  return k in msgEn ? msgText(lang, k) : msgText(lang, 'clinicalItem');
}

/** Localised purpose label: built-in codes are translated, tenant-defined ones use the server label. */
export function purposeLabel(lang: Lang, code: string, serverLabel?: string | null): string {
  const k = `purpose_${code}` as MsgKey;
  return k in msgEn ? msgText(lang, k) : serverLabel || code;
}
