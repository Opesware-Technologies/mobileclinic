/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Firebase sign-in adapter, loaded ON DEMAND only (dynamic import from AuthContext when firebaseEnabled()). Opes Health Systems
 * In Keycloak mode this module, and with it the Firebase SDK, is never downloaded by the browser.
 */
import { signInWithPopup, signOut, onAuthStateChanged } from 'firebase/auth';
import { doc, getDoc, setDoc, serverTimestamp } from 'firebase/firestore';
import { auth, db, googleAuthProvider, testFirestoreConnection } from './firebase.ts';

export interface FirebaseSignInResult {
  uid: string;
  email: string;
  displayName: string | null;
  idToken: string;
  /** Role stored in Firestore users/{uid}, if any. */
  storedRole: string | null;
}

export function checkConnection(): Promise<boolean> {
  return testFirestoreConnection();
}

export function watchIdToken(cb: (token: string | null) => void): () => void {
  return onAuthStateChanged(auth, async (fbUser) => {
    if (!fbUser) { cb(null); return; }
    try { cb(await fbUser.getIdToken()); } catch { cb(null); }
  });
}

export async function currentIdToken(forceRefresh = false): Promise<string | null> {
  return auth.currentUser ? auth.currentUser.getIdToken(forceRefresh) : null;
}

export async function signInWithGoogle(): Promise<FirebaseSignInResult> {
  const cred = await signInWithPopup(auth, googleAuthProvider);
  const fbUser = cred.user;
  const idToken = await fbUser.getIdToken();
  let storedRole: string | null = null;
  try {
    const userRef = doc(db, 'users', fbUser.uid);
    const snap = await getDoc(userRef);
    if (snap.exists() && snap.data()?.role) {
      storedRole = String(snap.data().role);
    } else {
      await setDoc(
        userRef,
        {
          uid: fbUser.uid,
          email: fbUser.email || '',
          fullName: fbUser.displayName || fbUser.email || 'Google Authenticated User',
          role: 'clinician',
          updatedAt: serverTimestamp(),
        },
        { merge: true }
      );
    }
  } catch {
    // Gracefully handle offline / non-admin initial lookup
  }
  return { uid: fbUser.uid, email: fbUser.email || '', displayName: fbUser.displayName, idToken, storedRole };
}

export async function signOutFirebase(): Promise<void> {
  await signOut(auth);
}
