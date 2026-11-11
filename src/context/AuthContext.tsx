/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR Authentication & Role-Based Access Control Context
 * Developed by Opes Health Systems
 */

import React, { createContext, useContext, useState, useEffect, ReactNode } from 'react';
import { AppRole, UserAccount } from '../types/index.ts';
import { offlineDb, INITIAL_USERS } from '../db/offlineSqlEngine.ts';
import { biometricService } from '../services/biometricService.ts';

interface AuthContextType {
  currentUser: UserAccount | null;
  isAuthenticated: boolean;
  role: AppRole;
  login: (email: string, password: string, rememberMe?: boolean) => { success: boolean; user?: UserAccount; error?: string };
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

  // Keep isAuthenticated in sync with currentUser
  useEffect(() => {
    setIsAuthenticated(currentUser !== null);
  }, [currentUser]);

  const login = (email: string, password: string, rememberMe: boolean = false) => {
    const result = offlineDb.login(email, password, rememberMe);
    if (result.success && result.user) {
      setCurrentUser(result.user);
      setIsAuthenticated(true);
    }
    return result;
  };

  const logout = () => {
    offlineDb.logout();
    setCurrentUser(null);
    setIsAuthenticated(false);
  };

  const switchRole = (newRole: AppRole) => {
    const matched = INITIAL_USERS.find((u) => u.role === newRole) || INITIAL_USERS[0];
    const updated: UserAccount = {
      ...matched,
      role: newRole,
    };
    offlineDb.login(updated.email, updated.email.split('@')[0] + '123', true);
    setCurrentUser(updated);
    setIsAuthenticated(true);
  };

  const updateCurrentUser = (user: UserAccount) => {
    setCurrentUser(user);
    try {
      localStorage.setItem('mobileemr_auth_session', JSON.stringify(user));
    } catch (e) {
      // ignore
    }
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

  return (
    <AuthContext.Provider
      value={{
        currentUser,
        isAuthenticated,
        role,
        login,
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
