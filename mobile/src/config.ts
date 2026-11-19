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
/** Native redirect URI registered on the Keycloak client (scheme from app.config.ts). */
export const REDIRECT_URI = 'medicabria://auth';
export const DEFAULT_AUTO_LOCK_MINUTES = 5;
/** Public document verification page (target of the QR printed on every document). */
export const verifyUrl = (code: string) => `${API_BASE_URL}/verify/${encodeURIComponent(code.trim())}`;
