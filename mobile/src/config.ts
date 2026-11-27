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
 * Secondary sign-in link: the in-app form (src/auth/native) is ALWAYS the main sign-in. EXPO_PUBLIC_BROWSER_SIGNIN=1 adds a small
 * "Sign in with the Medicabria website" link below it (Keycloak authorization code + PKCE in the system browser, claimed https redirect).
 * The browser returns to the app only once the server serves /.well-known/assetlinks.json (Android) / apple-app-site-association (iOS).
 */
export const SHOW_WEBSITE_SIGNIN_LINK = process.env.EXPO_PUBLIC_BROWSER_SIGNIN === '1';
/** "Try a demo" on the login screen (on-device, synthetic data). Off in every build the owner ships; EXPO_PUBLIC_DEMO_PICKER=1 shows it (development only). */
export const SHOW_DEMO_PICKER = process.env.EXPO_PUBLIC_DEMO_PICKER === '1';
