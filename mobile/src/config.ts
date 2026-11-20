/**
 * Runtime configuration. Values come from EXPO_PUBLIC_* env vars (inlined at build time) with production defaults.
 */
export const BRAND_NAME = 'Medicabria';
export const DEVELOPED_BY = 'Developed by Opes Health Systems';
export const BRAND_FOOTER = `${BRAND_NAME} · ${DEVELOPED_BY}`;

const trim = (s: string) => s.trim().replace(/\/+$/, '');

export const API_BASE_URL = trim(process.env.EXPO_PUBLIC_API_BASE_URL || 'https://medicabria.com');
export const KEYCLOAK_ISSUER = trim(process.env.EXPO_PUBLIC_KEYCLOAK_ISSUER || 'https://medicabria.com/auth/realms/opes');
export const KEYCLOAK_CLIENT_ID = process.env.EXPO_PUBLIC_KEYCLOAK_CLIENT_ID || 'medicabria-mobile';
/**
 * S-05: OAuth redirect is a CLAIMED https URL (Android App Links / iOS Universal Links, verified via
 * https://<host>/.well-known/assetlinks.json and apple-app-site-association; templates in deploy/mobile-app-links/). No other app can
 * register it, unlike a custom scheme. Must equal the only redirect URI of the Keycloak client medicabria-mobile.
 */
export const APP_LINK_HOST = new URL(API_BASE_URL).host;
export const REDIRECT_URI = `https://${APP_LINK_HOST}/app/auth`;
export const DEFAULT_AUTO_LOCK_MINUTES = 5;
/** Public document verification page (target of the QR printed on every document). */
export const verifyUrl = (code: string) => `${API_BASE_URL}/verify/${encodeURIComponent(code.trim())}`;
/**
 * Hidden fallback: the previous Keycloak browser sign-in (authorization code + PKCE in the system browser). OFF by default; the native
 * in-app sign-in (src/auth/native) is the only visible path. Set EXPO_PUBLIC_BROWSER_SIGNIN=1 in an EAS profile to show a small
 * "Sign in with the browser" link under the form (e.g. while the broker is switched off on a server).
 */
export const BROWSER_SIGNIN_FALLBACK = process.env.EXPO_PUBLIC_BROWSER_SIGNIN === '1';
