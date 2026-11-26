/**
 * OAuth 2.0 / OIDC error codes (RFC 6749 §4.1.2.1 and §5.2, OIDC Core §3.1.2.6) -> what the user is told, in plain words, EN + FR.
 * Used by the browser (PKCE) sign-in and by the native form when the broker passes Keycloak's code through. The code itself is
 * appended so the user can quote it to their administrator. Never says whether an account exists.
 */
export type OAuthLang = 'en' | 'fr';

/** Codes that mean "the server or the app's registration is misconfigured", not "your password is wrong". */
export const SERVER_SIDE_CODES = ['invalid_scope', 'unauthorized_client', 'invalid_client', 'unsupported_response_type', 'unsupported_grant_type', 'server_error', 'temporarily_unavailable', 'invalid_request', 'access_denied'] as const;
export const isServerSideCode = (code: string | null | undefined): boolean => !!code && (SERVER_SIDE_CODES as readonly string[]).includes(code);

const TEXT: Record<string, { en: string; fr: string }> = {
  invalid_scope: {
    en: 'The Medicabria server refused the sign-in settings this app uses. Your clinic’s administrator needs to update the server; please tell them.',
    fr: 'Le serveur Medicabria a refusé les paramètres de connexion de cette application. L’administrateur de votre établissement doit mettre à jour le serveur ; prévenez-le.',
  },
  unauthorized_client: {
    en: 'This app is not yet allowed to sign in on the Medicabria server. Please tell your clinic’s administrator.',
    fr: 'Cette application n’est pas encore autorisée à se connecter au serveur Medicabria. Prévenez l’administrateur de votre établissement.',
  },
  invalid_client: {
    en: 'This app is not yet allowed to sign in on the Medicabria server. Please tell your clinic’s administrator.',
    fr: 'Cette application n’est pas encore autorisée à se connecter au serveur Medicabria. Prévenez l’administrateur de votre établissement.',
  },
  unsupported_response_type: {
    en: 'The Medicabria server does not accept this app’s way of signing in. Please tell your clinic’s administrator.',
    fr: 'Le serveur Medicabria n’accepte pas le mode de connexion de cette application. Prévenez l’administrateur de votre établissement.',
  },
  unsupported_grant_type: {
    en: 'The Medicabria server does not accept this app’s way of signing in. Please tell your clinic’s administrator.',
    fr: 'Le serveur Medicabria n’accepte pas le mode de connexion de cette application. Prévenez l’administrateur de votre établissement.',
  },
  invalid_request: {
    en: 'The Medicabria server could not understand the sign-in request. Update the app, then try again; if it keeps happening, tell your clinic’s administrator.',
    fr: 'Le serveur Medicabria n’a pas compris la demande de connexion. Mettez l’application à jour puis réessayez ; si cela continue, prévenez l’administrateur.',
  },
  access_denied: {
    en: 'Sign-in was refused. Your account may not have access to the app yet; ask your clinic’s administrator.',
    fr: 'La connexion a été refusée. Votre compte n’a peut-être pas encore accès à l’application ; demandez à l’administrateur de votre établissement.',
  },
  server_error: {
    en: 'The sign-in server had a problem. Try again in a few minutes.',
    fr: 'Le serveur de connexion a rencontré un problème. Réessayez dans quelques minutes.',
  },
  temporarily_unavailable: {
    en: 'The sign-in server is busy or under maintenance. Try again in a few minutes.',
    fr: 'Le serveur de connexion est occupé ou en maintenance. Réessayez dans quelques minutes.',
  },
  invalid_grant: {
    en: 'The sign-in expired before it finished. Start again.',
    fr: 'La connexion a expiré avant la fin. Recommencez.',
  },
  login_required: { en: 'Please sign in again.', fr: 'Veuillez vous reconnecter.' },
  interaction_required: { en: 'Please sign in again.', fr: 'Veuillez vous reconnecter.' },
};

/** Plain-language explanation of an OAuth error code, with the code appended ("Error code: invalid_scope"). */
export function oauthErrorText(code: string | null | undefined, lang: OAuthLang): string {
  const c = (code ?? '').trim().slice(0, 64).replace(/[^A-Za-z0-9_.-]/g, '') || 'unknown';
  const known = TEXT[c];
  const base = known ? known[lang]
    : lang === 'fr' ? 'La connexion a échoué. Réessayez ; si cela continue, prévenez l’administrateur de votre établissement.'
      : 'Sign-in failed. Try again; if it keeps happening, tell your clinic’s administrator.';
  return `${base} ${lang === 'fr' ? 'Code d’erreur' : 'Error code'} : ${c}`.replace(' : ', lang === 'fr' ? ' : ' : ': ');
}

/** Error code out of whatever expo-auth-session gives back (an AuthSessionResult of type "error", or a thrown TokenError / AuthError). */
export function oauthCodeOf(x: unknown): string {
  const o = x as { params?: Record<string, unknown>; error?: { code?: unknown } | null; code?: unknown } | null | undefined;
  const c = o?.params?.error ?? o?.error?.code ?? o?.code;
  return typeof c === 'string' && c ? c : 'unknown';
}
