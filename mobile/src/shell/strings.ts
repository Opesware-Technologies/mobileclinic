/** App-shell strings (EN + FR): onboarding, consent, privacy rights, facility, help, licences, maintenance, update, session expiry. */
import { useI18n } from '../i18n';

export const sen = {
  skip: 'Skip', next: 'Next', getStarted: 'Get started', stepOf: 'Step {n} of {total}',
  ob_staff1_t: 'Your work, by role', ob_staff1_b: 'Home shows what your role needs next: the queue, doses due, results to sign or orders to prepare.',
  ob_staff2_t: 'Works when the network drops', ob_staff2_b: 'Recordings are saved on the device, encrypted, and sent as soon as you are back online. Check Sync for anything waiting.',
  ob_staff3_t: 'Keep patient data safe', ob_staff3_b: 'The app locks itself when idle. Never share your device unlocked, and sign out on shared phones.',
  ob_pat1_t: 'Your visits', ob_pat1_b: 'See upcoming visits and ask your clinic for a new one. The clinic confirms the time.',
  ob_pat2_t: 'Your results and bills', ob_pat2_b: 'Read results once your clinician releases them, see documents and pay bills by mobile money.',
  ob_pat3_t: 'Private by design', ob_pat3_b: 'Only you can see your record here. You can ask for a copy of your data or to close your account at any time.',
  consentTitle: 'Privacy notice and terms', consentIntro: 'Before you continue, read how Medicabria uses your information and the terms of use.',
  consentUpdated: 'We updated the privacy notice and terms (version {v}). Please read and accept them to continue.',
  consentVersion: 'Version {v}', readFull: 'Read the full text', consentAgree: 'I have read and accept the privacy notice and terms',
  accept: 'Accept and continue', declineSignOut: 'Decline and sign out', consentFailed: 'Your acceptance could not be recorded. Check your connection and try again.',
  c_staff1: 'You use this app as a member of staff of your clinic. Every view and change of a patient record is recorded with your name and time.',
  c_staff2: 'Patient information may only be used for care and the clinic’s legitimate work, as required by the law of Cameroon on personal data.',
  c_staff3: 'Data saved for offline use is encrypted on this device and erased when you sign out.',
  c_pat1: 'Your clinic holds your health record. This app shows you part of it: visits, released results, documents and bills.',
  c_pat2: 'We use your information to provide care and contact you. We never sell it. Clinic staff only see it to care for you, and every access is recorded.',
  c_pat3: 'You can ask for a copy of your data or ask to close your account in Me › Privacy and data.',
  privacyRights: 'Privacy and data', privacyRightsIntro: 'You can ask your clinic for a copy of your data or to close your app account. Your clinic handles each request and may contact you to confirm your identity.',
  requestExport: 'Request a copy of my data', requestExportBody: 'Your clinic prepares a copy of your record and tells you how to collect it.',
  requestDeletion: 'Request account deletion', requestDeletionBody: 'Your app account is closed. Your clinic must keep your medical record for the period the law requires, so the record itself is not erased.',
  confirmDeletion: 'Ask to close your account? You will be signed out once the clinic processes the request.',
  noteOptional: 'Message to the clinic (optional)', sendRequestBtn: 'Send request', requestRecorded: 'Request sent. Your clinic will contact you.',
  requestAlreadyOpen: 'You already have an open request of this type.', myRequests: 'My requests', noRequests: 'No requests yet.',
  rq_export: 'Copy of my data', rq_deletion: 'Account deletion', rs_received: 'Received', rs_in_progress: 'In progress', rs_completed: 'Completed', rs_rejected: 'Declined',
  policyAccepted: 'Privacy notice accepted', policyAcceptedOn: 'Version {v}, accepted {d}',
  facilityTitle: 'Facility', facilityIntro: 'Lists and dashboards show the facility you choose here.', allFacilities: 'All my facilities', facilityChanged: 'Now showing {name}',
  help: 'Help and support', faq: 'Frequently asked questions', contactClinic: 'Contact support', callClinic: 'Call', emailClinic: 'Send an e-mail',
  reportProblem: 'Report a problem', reportIntro: 'Describe what happened. We add the app version and device model so we can help; never include patient details.',
  whatHappened: 'What happened?', describeRequired: 'Describe the problem (at least 10 characters).', openMail: 'Open e-mail', mailUnavailable: 'No e-mail app is set up. Write to {email}.',
  diagnostics: 'Added to your report', licences: 'Open-source licences', licencesIntro: 'Medicabria is built with these open-source libraries. Thank you to their authors.',
  mitLicence: 'MIT licence',
  maintenanceTitle: 'Down for maintenance', maintenanceBody: 'Medicabria is being updated. Please try again shortly. In an emergency, go to the nearest health facility.',
  tryAgain: 'Try again', updateRequiredTitle: 'Update required', updateRequiredBody: 'This version ({current}) is no longer supported. Install version {min} or later to continue.',
  updateAvailable: 'A new version ({v}) is available.', openStore: 'Update the app',
  sessionExpiredTitle: 'Your session expired — sign in again', sessionExpiredBody: 'Your session ended, so patient information was hidden. Sign in again to continue.',
  inactiveBody: 'For security you were signed out after a period without activity. Sign in again to continue.',
  draftsKept: '{n} unsent change(s) stay encrypted on this device and are sent when the same person signs in again.',
  faq_staff_q1: 'Why did the app lock?', faq_staff_a1: 'It locks after a few minutes without activity or when you leave it. Change the delay in Settings.',
  faq_staff_q2: 'I recorded something offline. Is it saved?', faq_staff_a2: 'Yes. It is encrypted on the device and sent automatically. Open Sync to see what is waiting.',
  faq_staff_q3: 'I cannot see a screen my colleague has.', faq_staff_a3: 'Screens depend on your role and facility. Ask your facility administrator if you need access.',
  faq_pat_q1: 'When will I see my results?', faq_pat_a1: 'After your clinician has reviewed and released them. You get a notification when they are ready.',
  faq_pat_q2: 'How do I change my phone number?', faq_pat_a2: 'Go to Me, edit your contact details and save.',
  faq_pat_q3: 'Who can see my information?', faq_pat_a3: 'You, and the clinic staff who care for you. Every access is recorded.',
};
export type ShellKey = keyof typeof sen;

export const sfr: Record<ShellKey, string> = {
  skip: 'Passer', next: 'Suivant', getStarted: 'Commencer', stepOf: 'Étape {n} sur {total}',
  ob_staff1_t: 'Votre travail, selon votre rôle', ob_staff1_b: 'L’accueil montre ce que votre rôle doit faire ensuite : la file, les doses à donner, les résultats à signer ou les ordonnances à préparer.',
  ob_staff2_t: 'Fonctionne sans réseau', ob_staff2_b: 'Les saisies sont enregistrées sur l’appareil, chiffrées, puis envoyées dès le retour du réseau. Consultez Synchronisation pour voir ce qui attend.',
  ob_staff3_t: 'Protégez les données des patients', ob_staff3_b: 'L’application se verrouille en cas d’inactivité. Ne prêtez jamais l’appareil déverrouillé et déconnectez-vous sur les téléphones partagés.',
  ob_pat1_t: 'Vos visites', ob_pat1_b: 'Voyez vos prochaines visites et demandez-en une nouvelle. La clinique confirme l’heure.',
  ob_pat2_t: 'Vos résultats et factures', ob_pat2_b: 'Lisez vos résultats dès que votre soignant les publie, consultez vos documents et payez par mobile money.',
  ob_pat3_t: 'La confidentialité avant tout', ob_pat3_b: 'Vous seul voyez votre dossier ici. Vous pouvez demander une copie de vos données ou la fermeture de votre compte à tout moment.',
  consentTitle: 'Avis de confidentialité et conditions', consentIntro: 'Avant de continuer, lisez comment Medicabria utilise vos informations et les conditions d’utilisation.',
  consentUpdated: 'Nous avons mis à jour l’avis de confidentialité et les conditions (version {v}). Lisez-les et acceptez-les pour continuer.',
  consentVersion: 'Version {v}', readFull: 'Lire le texte complet', consentAgree: 'J’ai lu et j’accepte l’avis de confidentialité et les conditions',
  accept: 'Accepter et continuer', declineSignOut: 'Refuser et se déconnecter', consentFailed: 'Votre acceptation n’a pas pu être enregistrée. Vérifiez la connexion et réessayez.',
  c_staff1: 'Vous utilisez cette application en tant que membre du personnel de votre clinique. Chaque consultation et modification d’un dossier est enregistrée avec votre nom et l’heure.',
  c_staff2: 'Les informations des patients ne servent qu’aux soins et aux activités légitimes de la clinique, comme l’exige la loi camerounaise sur les données personnelles.',
  c_staff3: 'Les données conservées hors ligne sont chiffrées sur cet appareil et effacées à la déconnexion.',
  c_pat1: 'Votre clinique détient votre dossier de santé. Cette application vous en montre une partie : visites, résultats publiés, documents et factures.',
  c_pat2: 'Nous utilisons vos informations pour vous soigner et vous contacter. Nous ne les vendons jamais. Le personnel ne les consulte que pour vos soins et chaque accès est enregistré.',
  c_pat3: 'Vous pouvez demander une copie de vos données ou la fermeture de votre compte dans Moi › Confidentialité et données.',
  privacyRights: 'Confidentialité et données', privacyRightsIntro: 'Vous pouvez demander à votre clinique une copie de vos données ou la fermeture de votre compte. La clinique traite chaque demande et peut vous contacter pour vérifier votre identité.',
  requestExport: 'Demander une copie de mes données', requestExportBody: 'Votre clinique prépare une copie de votre dossier et vous indique comment la récupérer.',
  requestDeletion: 'Demander la suppression du compte', requestDeletionBody: 'Votre compte est fermé. La clinique doit conserver votre dossier médical pendant la durée prévue par la loi : le dossier lui-même n’est donc pas effacé.',
  confirmDeletion: 'Demander la fermeture de votre compte ? Vous serez déconnecté une fois la demande traitée par la clinique.',
  noteOptional: 'Message à la clinique (facultatif)', sendRequestBtn: 'Envoyer la demande', requestRecorded: 'Demande envoyée. Votre clinique vous contactera.',
  requestAlreadyOpen: 'Vous avez déjà une demande de ce type en cours.', myRequests: 'Mes demandes', noRequests: 'Aucune demande pour le moment.',
  rq_export: 'Copie de mes données', rq_deletion: 'Suppression du compte', rs_received: 'Reçue', rs_in_progress: 'En cours', rs_completed: 'Terminée', rs_rejected: 'Refusée',
  policyAccepted: 'Avis de confidentialité accepté', policyAcceptedOn: 'Version {v}, acceptée le {d}',
  facilityTitle: 'Établissement', facilityIntro: 'Les listes et le tableau de bord affichent l’établissement choisi ici.', allFacilities: 'Tous mes établissements', facilityChanged: 'Affichage : {name}',
  help: 'Aide et assistance', faq: 'Questions fréquentes', contactClinic: 'Contacter l’assistance', callClinic: 'Appeler', emailClinic: 'Envoyer un e-mail',
  reportProblem: 'Signaler un problème', reportIntro: 'Décrivez ce qui s’est passé. Nous ajoutons la version de l’application et le modèle de l’appareil ; n’indiquez jamais de données de patient.',
  whatHappened: 'Que s’est-il passé ?', describeRequired: 'Décrivez le problème (au moins 10 caractères).', openMail: 'Ouvrir l’e-mail', mailUnavailable: 'Aucune application e-mail n’est configurée. Écrivez à {email}.',
  diagnostics: 'Ajouté à votre signalement', licences: 'Licences open source', licencesIntro: 'Medicabria utilise ces bibliothèques open source. Merci à leurs auteurs.',
  mitLicence: 'Licence MIT',
  maintenanceTitle: 'Maintenance en cours', maintenanceBody: 'Medicabria est en cours de mise à jour. Réessayez dans quelques instants. En cas d’urgence, rendez-vous dans la formation sanitaire la plus proche.',
  tryAgain: 'Réessayer', updateRequiredTitle: 'Mise à jour obligatoire', updateRequiredBody: 'Cette version ({current}) n’est plus prise en charge. Installez la version {min} ou plus récente pour continuer.',
  updateAvailable: 'Une nouvelle version ({v}) est disponible.', openStore: 'Mettre à jour',
  sessionExpiredTitle: 'Votre session a expiré — reconnectez-vous', sessionExpiredBody: 'Votre session a pris fin et les informations des patients ont été masquées. Reconnectez-vous pour continuer.',
  inactiveBody: 'Par sécurité, vous avez été déconnecté après une période d’inactivité. Reconnectez-vous pour continuer.',
  draftsKept: '{n} modification(s) non envoyée(s) restent chiffrées sur cet appareil et seront envoyées quand la même personne se reconnectera.',
  faq_staff_q1: 'Pourquoi l’application s’est-elle verrouillée ?', faq_staff_a1: 'Elle se verrouille après quelques minutes d’inactivité ou quand vous la quittez. Modifiez le délai dans Réglages.',
  faq_staff_q2: 'J’ai saisi des données hors ligne. Sont-elles enregistrées ?', faq_staff_a2: 'Oui. Elles sont chiffrées sur l’appareil et envoyées automatiquement. Ouvrez Synchronisation pour voir ce qui attend.',
  faq_staff_q3: 'Je ne vois pas un écran qu’a mon collègue.', faq_staff_a3: 'Les écrans dépendent de votre rôle et de votre établissement. Demandez l’accès à l’administrateur de votre établissement.',
  faq_pat_q1: 'Quand verrai-je mes résultats ?', faq_pat_a1: 'Après que votre soignant les a vérifiés et publiés. Vous recevez une notification quand ils sont prêts.',
  faq_pat_q2: 'Comment changer mon numéro de téléphone ?', faq_pat_a2: 'Allez dans Moi, modifiez vos coordonnées et enregistrez.',
  faq_pat_q3: 'Qui peut voir mes informations ?', faq_pat_a3: 'Vous, et le personnel de la clinique qui vous soigne. Chaque accès est enregistré.',
};

export function fill(s: string, vars?: Record<string, string | number>): string {
  if (!vars) return s;
  return Object.entries(vars).reduce((acc, [k, v]) => acc.split(`{${k}}`).join(String(v)), s);
}

export function shellT(lang: 'en' | 'fr', k: ShellKey, vars?: Record<string, string | number>): string {
  return fill((lang === 'fr' ? sfr : sen)[k] ?? sen[k], vars);
}

export function useST() {
  const { lang } = useI18n();
  return { lang, t: (k: ShellKey, vars?: Record<string, string | number>) => shellT(lang, k, vars) };
}
