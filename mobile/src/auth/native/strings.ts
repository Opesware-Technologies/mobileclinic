/** Native sign-in strings (EN + FR). Error texts are deliberately generic: they never say whether an account exists. */
import { useI18n } from '../../i18n';
import { fill } from '../../shell/strings';

export const len = {
  welcome: 'Welcome', welcomeSub: 'Sign in to continue to Medicabria.',
  identifier: 'Phone, staff ID or email', identifierPlaceholder: '6XX XXX XXX',
  kindPhone: 'Phone', kindEmail: 'Email', kindStaff: 'Staff ID',
  country: 'Country code', countryPick: 'Choose a country code', countrySelected: '{name}, +{dial}',
  password: 'Password', showPassword: 'Show password', hidePassword: 'Hide password',
  signIn: 'Sign in', signingIn: 'Signing in…', or: 'or',
  passkey: 'Sign in with passkey', passkeyHint: 'Uses Face ID, fingerprint or your device PIN.',
  errGeneric: 'Check your details and try again.',
  errRateLimited: 'Too many attempts. Wait {time} and try again.', errRateLimitedNoTime: 'Too many attempts. Wait a few minutes and try again.',
  errLocked: 'Sign-in is paused for this account for {time}. Ask your facility administrator if you need help now.',
  errLockedNoTime: 'Sign-in is paused for this account for a while. Ask your facility administrator if you need help now.',
  errExpired: 'Sign-in took too long. Start again.', errNetwork: 'No internet connection. Check your connection and try again.',
  errOtp: 'That code did not work. Check your authenticator app and try again.',
  errPasskeyUnavailable: 'Passkeys are not available on this device. Sign in with your password.',
  otpTitle: 'Verification code', otpSub: 'Enter the 6-digit code from your authenticator app.', otpDigit: 'Digit {n} of 6',
  otpField: 'Verification code, 6 digits', verify: 'Verify', back: 'Back', useOtherAccount: 'Use another account',
  enrollTitle: 'Set up two-step verification', enrollSub: 'Your role needs a verification code at every sign-in. Scan this QR code with an authenticator app (for example Google Authenticator or Microsoft Authenticator), then enter the 6-digit code it shows.',
  enrollQr: 'QR code for your authenticator app', enrollManual: 'Or enter this key by hand', enrollOpen: 'Open authenticator app',
  copyKey: 'Copy key', keyCopied: 'Key copied',
  browserFallback: 'Sign in with the Medicabria website',
  browserHelp: 'Opens medicabria.com in your browser. It returns to the app once your clinic has enabled app links.',
  errUnavailable: 'In-app sign-in is being switched on for your clinic. Use the website sign-in below for now, or try a demo.',
  clinicCode: 'Clinic code', clinicCodeHint: 'Staff IDs are unique per clinic. Enter your clinic code if your administrator gave you one.', clinicCodePlaceholder: 'e.g. DEMO1',
  demoTitle: 'Try a demo', demoSub: 'Explore the app with sample data on this device. Nothing is sent to a server.',
  demoRole: 'Demo role', demoRolePick: 'Choose a demo role', demoFacilityType: 'Facility type', demoFacilityTypePick: 'Choose a facility type', demoStart: 'Start demo', demoStartHint: 'Opens a demo session with sample data, not real patients.',
  secureNote: 'Your password is sent only to the Medicabria server over an encrypted connection.',
  language: 'Language', langEn: 'English', langFr: 'Français',
  minutes: '{n} min', seconds: '{n} s',
};
export type LoginKey = keyof typeof len;
export const lfr: Record<LoginKey, string> = {
  welcome: 'Bienvenue', welcomeSub: 'Connectez-vous pour continuer sur Medicabria.',
  identifier: 'Téléphone, matricule ou e-mail', identifierPlaceholder: '6XX XXX XXX',
  kindPhone: 'Téléphone', kindEmail: 'E-mail', kindStaff: 'Matricule',
  country: 'Indicatif pays', countryPick: 'Choisir un indicatif pays', countrySelected: '{name}, +{dial}',
  password: 'Mot de passe', showPassword: 'Afficher le mot de passe', hidePassword: 'Masquer le mot de passe',
  signIn: 'Se connecter', signingIn: 'Connexion…', or: 'ou',
  passkey: 'Se connecter avec une clé d’accès', passkeyHint: 'Utilise Face ID, l’empreinte digitale ou le code de l’appareil.',
  errGeneric: 'Vérifiez vos informations et réessayez.',
  errRateLimited: 'Trop de tentatives. Patientez {time} puis réessayez.', errRateLimitedNoTime: 'Trop de tentatives. Patientez quelques minutes puis réessayez.',
  errLocked: 'La connexion est suspendue pour ce compte pendant {time}. Contactez l’administrateur de votre établissement si besoin.',
  errLockedNoTime: 'La connexion est suspendue pour ce compte pendant un moment. Contactez l’administrateur de votre établissement si besoin.',
  errExpired: 'La connexion a pris trop de temps. Recommencez.', errNetwork: 'Pas de connexion Internet. Vérifiez votre connexion et réessayez.',
  errOtp: 'Ce code n’a pas fonctionné. Vérifiez votre application d’authentification et réessayez.',
  errPasskeyUnavailable: 'Les clés d’accès ne sont pas disponibles sur cet appareil. Connectez-vous avec votre mot de passe.',
  otpTitle: 'Code de vérification', otpSub: 'Saisissez le code à 6 chiffres de votre application d’authentification.', otpDigit: 'Chiffre {n} sur 6',
  otpField: 'Code de vérification, 6 chiffres', verify: 'Vérifier', back: 'Retour', useOtherAccount: 'Utiliser un autre compte',
  enrollTitle: 'Activer la vérification en deux étapes', enrollSub: 'Votre rôle exige un code de vérification à chaque connexion. Scannez ce QR code avec une application d’authentification (par exemple Google Authenticator ou Microsoft Authenticator), puis saisissez le code à 6 chiffres affiché.',
  enrollQr: 'QR code pour votre application d’authentification', enrollManual: 'Ou saisissez cette clé à la main', enrollOpen: 'Ouvrir l’application d’authentification',
  copyKey: 'Copier la clé', keyCopied: 'Clé copiée',
  browserFallback: 'Se connecter avec le site Medicabria',
  browserHelp: 'Ouvre medicabria.com dans votre navigateur. Le retour vers l’application fonctionnera dès que votre clinique aura activé les liens d’application.',
  errUnavailable: 'La connexion dans l’application est en cours d’activation pour votre clinique. Utilisez pour l’instant la connexion par le site ci-dessous, ou essayez une démo.',
  clinicCode: 'Code de la clinique', clinicCodeHint: 'Les matricules sont uniques par clinique. Saisissez le code de votre clinique si votre administrateur vous l’a donné.', clinicCodePlaceholder: 'ex. DEMO1',
  demoTitle: 'Essayer une démo', demoSub: 'Découvrez l’application avec des données fictives sur cet appareil. Rien n’est envoyé à un serveur.',
  demoRole: 'Rôle de démonstration', demoRolePick: 'Choisir un rôle de démonstration', demoFacilityType: 'Type d’établissement', demoFacilityTypePick: 'Choisir un type d’établissement', demoStart: 'Lancer la démo', demoStartHint: 'Ouvre une session de démonstration avec des données fictives, pas de vrais patients.',
  secureNote: 'Votre mot de passe est envoyé uniquement au serveur Medicabria, par une connexion chiffrée.',
  language: 'Langue', langEn: 'English', langFr: 'Français',
  minutes: '{n} min', seconds: '{n} s',
};

export function useLT() {
  const { lang } = useI18n();
  return { lang, t: (k: LoginKey, vars?: Record<string, string | number>) => fill((lang === 'fr' ? lfr : len)[k] ?? len[k], vars) };
}

/** "4 min" / "45 s" until retryAt (rounded up). */
export function waitText(retryAt: number, now: number, t: (k: LoginKey, v?: Record<string, string | number>) => string): string {
  const s = Math.max(1, Math.ceil((retryAt - now) / 1000));
  return s >= 60 ? t('minutes', { n: Math.ceil(s / 60) }) : t('seconds', { n: s });
}
