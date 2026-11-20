/** Strings of "Continue on another device" (EN + FR, type-checked). Kept beside the shared dictionary so parallel work on src/i18n/strings.ts does not collide. */
import { useI18n, type Lang } from '../i18n';

export const hoEn = {
  continueOnPc: 'Continue on PC', continueOnPcIntro: 'The draft is saved to the server first, then it opens on the PC you choose.',
  sendTo: 'Send to {pc}', pairNewPc: 'Pair a new PC', linkedDevices: 'Linked devices',
  noLinkedDevices: 'No PC is linked. Pair one to continue your work there.', signOutAll: 'Sign out of all linked devices',
  signOutAllConfirm: 'Every linked PC stops receiving your work. You stay signed in on this phone.', signOutDevice: 'Sign out', thisBrowser: 'Linked {time}', until: 'Until {time}',
  pairTitle: 'Pair with your PC', pairIntro: 'On the PC, sign in as yourself and open “Pair phone”. Scan the QR code or type the code shown there.',
  pairNeverSignsIn: 'Pairing never signs anyone in: the PC must already be signed in as you.', scanQr: 'Scan QR code', typeCode: 'Type the code',
  codeLabel: 'Pairing code (8 characters)', codeInvalid: 'Enter the 8-character code shown on the PC.', next: 'Continue',
  confirmTitle: 'Is this your PC?', pcBrowser: 'Browser', pcAddress: 'Network address', requestedAt: 'Requested', pickNumber: 'Tap the number shown on the PC',
  choiceA11y: 'Number {n}', notMe: 'This is not me', linked: 'PC linked. You can now continue your work there.', denied: 'Pairing refused.',
  pairFailed: 'Pairing did not work. Start again on the PC.', scanHint: 'Point the camera at the QR code on the PC screen.', cancelScan: 'Cancel',
  notAPairCode: 'This is not a Medicabria pairing code.', sentToPc: 'Sent. It opens on {pc}.', saving: 'Saving the draft…',
  nowEditingOn: 'Now editing on {device}', nowEditingHint: 'Changes made here could be overwritten. Take over to edit on this phone.', takeOverHere: 'Take over here',
  tookOver: 'You are editing on this phone.', incomingTitle: 'Continue from your PC', incomingBody: '{what} is waiting on this phone.', open: 'Open',
  what_encounter: 'A consultation', what_treatment: 'A treatment', what_progress_note: 'A progress note', notOnMobile: 'This item can only be continued on a PC.',
  serverSaved: 'Saved to the server', savedOffline: 'Saved on this phone; it will sync when you are online', conflict: 'This draft changed on another device.',
  reload: 'Load the latest version', openFailed: 'Could not open it; it may have expired.', saveFirst: 'Save the note as a draft first.', openRecord: 'Open on PC',
};
export type HoKey = keyof typeof hoEn;
export const hoFr: Record<HoKey, string> = {
  continueOnPc: 'Continuer sur le PC', continueOnPcIntro: 'Le brouillon est d’abord enregistré sur le serveur, puis il s’ouvre sur le PC choisi.',
  sendTo: 'Envoyer vers {pc}', pairNewPc: 'Associer un nouveau PC', linkedDevices: 'Appareils associés',
  noLinkedDevices: 'Aucun PC associé. Associez-en un pour y poursuivre votre travail.', signOutAll: 'Déconnecter tous les appareils associés',
  signOutAllConfirm: 'Aucun PC associé ne recevra plus votre travail. Vous restez connecté(e) sur ce téléphone.', signOutDevice: 'Déconnecter', thisBrowser: 'Associé {time}', until: 'Jusqu’à {time}',
  pairTitle: 'Associer votre PC', pairIntro: 'Sur le PC, connectez-vous avec votre compte et ouvrez « Associer le téléphone ». Scannez le QR code ou saisissez le code affiché.',
  pairNeverSignsIn: 'L’association ne connecte jamais personne : le PC doit déjà être connecté avec votre compte.', scanQr: 'Scanner le QR code', typeCode: 'Saisir le code',
  codeLabel: 'Code d’association (8 caractères)', codeInvalid: 'Saisissez le code à 8 caractères affiché sur le PC.', next: 'Continuer',
  confirmTitle: 'Est-ce bien votre PC ?', pcBrowser: 'Navigateur', pcAddress: 'Adresse réseau', requestedAt: 'Demandé', pickNumber: 'Touchez le nombre affiché sur le PC',
  choiceA11y: 'Nombre {n}', notMe: 'Ce n’est pas moi', linked: 'PC associé. Vous pouvez y poursuivre votre travail.', denied: 'Association refusée.',
  pairFailed: 'L’association a échoué. Recommencez sur le PC.', scanHint: 'Visez le QR code affiché sur l’écran du PC.', cancelScan: 'Annuler',
  notAPairCode: 'Ce n’est pas un code d’association Medicabria.', sentToPc: 'Envoyé. Il s’ouvre sur {pc}.', saving: 'Enregistrement du brouillon…',
  nowEditingOn: 'En cours de modification sur {device}', nowEditingHint: 'Les modifications faites ici pourraient être écrasées. Reprenez la main pour modifier sur ce téléphone.',
  takeOverHere: 'Reprendre ici', tookOver: 'Vous modifiez sur ce téléphone.', incomingTitle: 'Continuer depuis votre PC', incomingBody: '{what} vous attend sur ce téléphone.', open: 'Ouvrir',
  what_encounter: 'Une consultation', what_treatment: 'Un traitement', what_progress_note: 'Une note d’évolution', notOnMobile: 'Cet élément ne peut être poursuivi que sur un PC.',
  serverSaved: 'Enregistré sur le serveur', savedOffline: 'Enregistré sur ce téléphone ; synchronisation dès le retour en ligne', conflict: 'Ce brouillon a été modifié sur un autre appareil.',
  reload: 'Charger la dernière version', openFailed: 'Impossible de l’ouvrir ; il a peut-être expiré.', saveFirst: 'Enregistrez d’abord la note comme brouillon.', openRecord: 'Ouvrir sur le PC',
};
export function hoText(lang: Lang, key: HoKey, vars?: Record<string, string | number>): string {
  let s = (lang === 'fr' ? hoFr : hoEn)[key];
  if (vars) for (const [k, v] of Object.entries(vars)) s = s.replace(`{${k}}`, String(v));
  return s;
}
export function useHo() {
  const { lang } = useI18n();
  return { lang, locale: lang === 'fr' ? 'fr-FR' : 'en-GB', h: (k: HoKey, vars?: Record<string, string | number>) => hoText(lang, k, vars) };
}
