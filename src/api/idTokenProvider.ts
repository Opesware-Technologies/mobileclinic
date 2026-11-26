/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * ID-token seam for the typed API client (D264-D266), identity bridge option A (backend D230/D231).
 * - Mode comes from VITE_OPES_API_AUTH_MODE ('keycloak' => same, with the Keycloak access token from src/api/keycloakAuth.ts; 'firebase' => send `Authorization: Bearer <Firebase ID token>`; anything else,
 *   including unset => send no Authorization header). Default OFF.
 * - The token SOURCE is registered by the auth layer (the Firebase SDK, which refreshes tokens itself). This module asks the
 *   source on EVERY request and never caches, stores, logs or returns the token anywhere else. A failing source yields no
 *   header (the server then answers 401 and the global signed-out banner shows); it never throws into the request.
 */
export type ApiAuthMode = 'firebase' | 'keycloak' | 'none';
export type IdTokenSource = () => Promise<string | null>;

let source: IdTokenSource | null = null;
let modeOverride: ApiAuthMode | null = null;

export function apiAuthModeFromEnv(): ApiAuthMode {
  try {
    const v = (import.meta as { env?: Record<string, string | undefined> }).env?.VITE_OPES_API_AUTH_MODE;
    const m = v?.trim().toLowerCase();
    return m === 'firebase' || m === 'keycloak' ? m : 'none';
  } catch {
    return 'none';
  }
}

/** A live-site demo session (sessionStorage flag, see db/demoMode.ts) runs as the offline sandbox: no server auth. */
function liveDemoSession(): boolean { try { return window.sessionStorage.getItem('opes.demo.session') === '1'; } catch { return false; } }
export function getApiAuthMode(): ApiAuthMode { return modeOverride ?? (liveDemoSession() ? 'none' : apiAuthModeFromEnv()); }

/** For tests and explicit wiring only; null restores the environment value. */
export function setApiAuthMode(mode: ApiAuthMode | null): void { modeOverride = mode; }

/** Registered by the auth layer; null unregisters (e.g. on sign-out). */
export function setIdTokenSource(fn: IdTokenSource | null): void { source = fn; }

/** The getToken function handed to the API runtime. Fresh per call; no caching. */
export async function apiIdToken(): Promise<string | null> {
  if (getApiAuthMode() === 'none' || !source) return null;
  try {
    const t = await source();
    return typeof t === 'string' && t.length > 0 ? t : null;
  } catch {
    return null;
  }
}
