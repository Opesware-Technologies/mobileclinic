/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Optional Firebase web config. Opes Health Systems
 *
 * firebase-applet-config.json is OPTIONAL. Self-hosted deployments (Docker Compose on a VPS or a dedicated server) sign in with
 * Keycloak and ship without it; .dockerignore keeps it out of the image. import.meta.glob resolves to {} when the file is absent,
 * so the SPA builds either way. This module imports no Firebase SDK code.
 */
import { getApiAuthMode } from '../api/idTokenProvider';

export interface FirebaseWebConfig {
  apiKey: string;
  authDomain?: string;
  projectId: string;
  appId?: string;
  firestoreDatabaseId: string;
  [key: string]: unknown;
}

const found = import.meta.glob<FirebaseWebConfig>('../../firebase-applet-config.json', { eager: true, import: 'default' });

export const firebaseConfig: FirebaseWebConfig | null = Object.values(found)[0] ?? null;

/** Firebase (Google sign-in, Firestore) is used only when a config was present at build time AND sign-in is not Keycloak. */
export function firebaseEnabled(): boolean {
  return firebaseConfig !== null && getApiAuthMode() !== 'keycloak';
}

/** The ONLY way app code may reach the Firebase SDK: loads it on demand, or returns null when Firebase is disabled. */
export type FirebaseLogin = typeof import('./firebaseLogin.ts');
let firebaseLoginPromise: Promise<FirebaseLogin> | null = null;
export function loadFirebase(): Promise<FirebaseLogin> | null {
  if (!firebaseEnabled()) return null;
  firebaseLoginPromise ??= import('./firebaseLogin.ts');
  return firebaseLoginPromise;
}

/** Current Firebase ID token, or null when Firebase is disabled / nobody is signed in to it. */
export async function firebaseIdTokenOrNull(forceRefresh = false): Promise<string | null> {
  const fb = loadFirebase();
  return fb ? (await fb).currentIdToken(forceRefresh) : null;
}
