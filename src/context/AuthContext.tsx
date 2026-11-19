/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Authentication & Role-Based Access Control Context
 * Developed by Opes Health Systems
 */

import React, { createContext, useContext, useState, useEffect, ReactNode } from 'react';
import { signInWithPopup, signOut as firebaseSignOut, onAuthStateChanged } from 'firebase/auth';
import { doc, getDoc, setDoc, serverTimestamp } from 'firebase/firestore';
import { AppRole, UserAccount } from '../types/index.ts';
import { offlineDb, INITIAL_USERS } from '../db/offlineSqlEngine.ts';
import { apiIdToken, getApiAuthMode, setIdTokenSource } from '../api/idTokenProvider';
import { biometricService } from '../services/biometricService.ts';
import { auth, db, googleAuthProvider, testFirestoreConnection } from '../lib/firebase.ts';
import { configureApiRuntime, apiBaseUrlFromEnv } from '../api/apiRuntime';
import { createKeycloakClient, keycloakConfigFromEnv, type KeycloakClient, type KeycloakSession } from '../api/keycloakAuth';
import { reportAuthProblem } from '../api/authState';
import { mapServerRoles, primaryRole } from '../navigation/roles';
import { createIdentityBridge, identityBridgeModeFromEnv } from '../api/identityBridge';

interface AuthContextType {
  currentUser: UserAccount | null;
  isAuthenticated: boolean;
  role: AppRole;
  /** Every role the account holds (primary role first when known). */
  roles: AppRole[];
  firebaseIdToken: string | null;
  login: (email: string, password: string, rememberMe?: boolean) => { success: boolean; user?: UserAccount; error?: string };
  loginWithGoogle: () => Promise<{ success: boolean; user?: UserAccount; error?: string }>;
  getFirebaseIdToken: () => Promise<string | null>;
  loginWithKeycloak: () => Promise<void>;
  keycloakError: string | null;
  logout: () => void;
  switchRole: (newRole: AppRole) => void;
  updateCurrentUser: (user: UserAccount) => void;
  loginWithBiometrics: () => Promise<{ success: boolean; user?: UserAccount; error?: string }>;
  registerBiometrics: () => Promise<{ success: boolean; error?: string }>;
  isBiometricAvailable: boolean;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const AuthProvider: React.FC<{ children: ReactNode }> = ({ children }) => {
  const [currentUser, setCurrentUser] = useState<UserAccount | null>(() => {
    // Check if rememberMe session was active
    const remembered = offlineDb.getRememberMeUser();
    if (remembered?.email) {
      return offlineDb.getCurrentUser();
    }
    // Check if there is an active session
    try {
      const stored = localStorage.getItem('mobileemr_auth_session');
      if (stored) {
        return JSON.parse(stored);
      }
    } catch (e) {
      // ignore
    }
    return null;
  });

  const [isAuthenticated, setIsAuthenticated] = useState<boolean>(() => {
    return currentUser !== null;
  });

  const [firebaseIdToken, setFirebaseIdToken] = useState<string | null>(null);

  // Keep isAuthenticated in sync with currentUser
  useEffect(() => {
    setIsAuthenticated(currentUser !== null);
  }, [currentUser]);

  // Verify Firestore connection and subscribe to Firebase Auth state changes (memory-only ID token)
  useEffect(() => {
    void testFirestoreConnection();
    const unsub = onAuthStateChanged(auth, async (fbUser) => {
      if (fbUser) {
        try {
          const idToken = await fbUser.getIdToken();
          setFirebaseIdToken(idToken);
        } catch {
          setFirebaseIdToken(null);
        }
      } else {
        setFirebaseIdToken(null);
      }
    });
    return () => unsub();
  }, []);

  const login = (email: string, password: string, rememberMe: boolean = false) => {
    const result = offlineDb.login(email, password, rememberMe);
    if (result.success && result.user) {
      setCurrentUser(result.user);
      setIsAuthenticated(true);
    }
    return result;
  };

  const loginWithGoogle = async () => {
    try {
      const cred = await signInWithPopup(auth, googleAuthProvider);
      const fbUser = cred.user;
      const idToken = await fbUser.getIdToken();
      setFirebaseIdToken(idToken);

      let resolvedRole: AppRole = 'clinician';
      try {
        const userRef = doc(db, 'users', fbUser.uid);
        const snap = await getDoc(userRef);
        if (snap.exists() && snap.data()?.role) {
          resolvedRole = snap.data().role as AppRole;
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

      const mappedUser: UserAccount = {
        id: fbUser.uid,
        email: fbUser.email || '',
        fullName: fbUser.displayName || fbUser.email || 'Google Authenticated User',
        role: resolvedRole,
        facilityName: 'Medicabria Federated Hub',
        facilityLevel: 'District Hospital',
        region: 'Centre',
        healthDistrict: 'Yaoundé Central District',
      };
      offlineDb.setCurrentUser(mappedUser);
      setCurrentUser(mappedUser);
      setIsAuthenticated(true);
      return { success: true, user: mappedUser };
    } catch (e: unknown) {
      const msg = e instanceof Error ? e.message : 'Google Sign-In cancelled or failed.';
      return { success: false, error: msg };
    }
  };

  const getFirebaseIdToken = async (): Promise<string | null> => {
    if (auth.currentUser) {
      const fresh = await auth.currentUser.getIdToken();
      setFirebaseIdToken(fresh);
      return fresh;
    }
    return firebaseIdToken;
  };

  // Typed Spring Boot client wiring (Pass 4). Does nothing unless VITE_OPES_API_BASE_URL is set; every api.<module> flag stays OFF otherwise.
  // D264: the API token goes through the ID-token seam: only when VITE_OPES_API_AUTH_MODE=firebase, asked from the Firebase SDK on
  // every request (the SDK refreshes it), never cached or stored by this app.
  // Option B (D243): only when VITE_OPES_IDENTITY_BRIDGE=exchange as well, that Firebase token is swapped for a short-lived backend
  // bearer instead of being sent to the API. Unset = the D264 wiring, unchanged.
  const kcRef = React.useRef<KeycloakClient | null>(null);
  const [keycloakError, setKeycloakError] = useState<string | null>(null);
  if (kcRef.current === null && getApiAuthMode() === 'keycloak') {
    const cfg = keycloakConfigFromEnv();
    if (cfg) kcRef.current = createKeycloakClient(cfg, { onSessionExpired: () => { reportAuthProblem(401, 'GET', '/session-expired'); } });
  }
  const bridgeRef = React.useRef<ReturnType<typeof createIdentityBridge> | null>(null);
  useEffect(() => {
    const kc = kcRef.current;
    if (getApiAuthMode() === 'keycloak' && kc) setIdTokenSource(() => kc.getAccessToken());
    else setIdTokenSource(() => (auth.currentUser ? auth.currentUser.getIdToken() : Promise.resolve(null)));
    const baseUrl = apiBaseUrlFromEnv();
    if (baseUrl && identityBridgeModeFromEnv() === 'exchange' && getApiAuthMode() === 'firebase') {
      const bridge = createIdentityBridge({
        baseUrl,
        getFirebaseToken: async (forceRefresh) => (auth.currentUser ? auth.currentUser.getIdToken(forceRefresh === true) : null),
      });
      bridgeRef.current = bridge;
      configureApiRuntime({ baseUrl, getToken: bridge.getToken, fetchImpl: bridge.fetch });
    } else {
      configureApiRuntime({ baseUrl, getToken: apiIdToken });
    }
    return () => { bridgeRef.current = null; configureApiRuntime(null); setIdTokenSource(null); };
  }, []);

  // Keycloak (option C): handle the authorization response, else try a silent SSO restore after a reload; map claims to the app user.
  useEffect(() => {
    const kc = kcRef.current;
    if (!kc) return;
    const apply = () => {
      const ses: KeycloakSession | null = kc.session();
      if (!ses) { setCurrentUser((u) => (u?.id.startsWith('kc:') ? null : u)); return; }
      const roles = ses.roles;
      const uiRoles = mapServerRoles(roles);
      const role: AppRole = primaryRole(uiRoles);
      setCurrentUser({ id: `kc:${ses.subject}`, email: ses.email, fullName: ses.name || ses.email, role, roles: uiRoles.length ? uiRoles : [role], facilityName: 'Medicabria', facilityLevel: 'District Hospital', region: '', healthDistrict: '' });
    };
    const unsub = kc.subscribe(apply);
    void (async () => {
      const r = await kc.handleRedirect(window.location.href);
      if (r.handled) {
        window.history.replaceState(null, '', window.location.pathname);
        // prompt=none answers login_required when the SSO session is gone: that is just "signed out", not an error to show
        if (r.error && r.error !== 'login_required') setKeycloakError(r.error);
      } else {
        await kc.restore();
      }
    })();
    return () => { unsub(); };
  }, []);

  const loginWithKeycloak = async () => {
    setKeycloakError(null);
    try { await kcRef.current?.login(); } catch (e) { setKeycloakError(e instanceof Error ? e.message : 'login_failed'); }
  };

  const logout = () => {
    void kcRef.current?.logout();
    offlineDb.logout();
    void firebaseSignOut(auth).catch(() => {});
    bridgeRef.current?.reset();
    setFirebaseIdToken(null);
    setCurrentUser(null);
    setIsAuthenticated(false);
  };

  const switchRole = (newRole: AppRole) => {
    const matched = INITIAL_USERS.find((u) => u.role === newRole) || INITIAL_USERS[0];
    const updated: UserAccount = {
      ...matched,
      role: newRole,
      roles: [newRole],
    };
    offlineDb.login(updated.email, updated.email.split('@')[0] + '123', true);
    setCurrentUser(updated);
    setIsAuthenticated(true);
  };

  const updateCurrentUser = (user: UserAccount) => {
    offlineDb.setCurrentUser(user);
    setCurrentUser(user);
  };

  const [isBiometricAvailable, setIsBiometricAvailable] = useState(false);

  useEffect(() => {
    biometricService.isAvailable().then(setIsBiometricAvailable);
  }, []);

  const loginWithBiometrics = async () => {
    try {
      const users = offlineDb.getUsers();
      const allCreds = users.flatMap((u: UserAccount) => u.biometricCredentials || []).map((c) => ({ id: c.id }));
      
      if (allCreds.length === 0) {
        return { success: false, error: 'No biometric credentials registered on this device.' };
      }

      const credentialId = await biometricService.authenticate(allCreds);
      if (!credentialId) return { success: false, error: 'Biometric verification cancelled.' };

      const result = offlineDb.loginWithBiometrics(credentialId);
      if (result.success && result.user) {
        setCurrentUser(result.user);
        setIsAuthenticated(true);
      }
      return result;
    } catch (e) {
      return { success: false, error: 'Biometric authentication failed.' };
    }
  };

  const registerBiometrics = async () => {
    if (!currentUser) return { success: false, error: 'You must be signed in to register biometrics.' };
    
    try {
      const cred = await biometricService.register(currentUser);
      if (cred) {
        offlineDb.addBiometricCredential(currentUser.id, cred);
        updateCurrentUser(offlineDb.getCurrentUser()!);
        return { success: true };
      }
      return { success: false, error: 'Registration cancelled.' };
    } catch (e) {
      return { success: false, error: 'Biometric registration failed.' };
    }
  };

  const role: AppRole = currentUser?.role || 'clinician';
  const roles: AppRole[] = currentUser?.roles?.length && currentUser.roles.includes(role) ? currentUser.roles : [role];

  return (
    <AuthContext.Provider
      value={{
        currentUser,
        isAuthenticated,
        role,
        roles,
        firebaseIdToken,
        login,
        loginWithGoogle,
        getFirebaseIdToken,
        loginWithKeycloak,
        keycloakError,
        logout,
        switchRole,
        updateCurrentUser,
        loginWithBiometrics,
        registerBiometrics,
        isBiometricAvailable,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
};

export const useAuth = (): AuthContextType => {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
};
