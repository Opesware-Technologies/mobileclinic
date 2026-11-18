/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Secure Authentication & Role-Based Access Control
 * Developed for Cameroon National Health Architecture & Opes Health Systems
 */

import React, { useState, useEffect } from 'react';
import {
  ShieldCheck,
  Lock,
  Mail,
  User,
  Eye,
  EyeOff,
  Stethoscope,
  Building2,
  Heart,
  CheckCircle2,
  AlertCircle,
  Database,
  Globe2,
  Sparkles,
  ArrowRight,
  Fingerprint,
} from 'lucide-react';
import { Language, AppRole, UserAccount } from '../types/index.ts';
import { offlineDb, INITIAL_USERS } from '../db/offlineSqlEngine.ts';
import { getApiAuthMode } from '../api/idTokenProvider';
import { keycloakConfigFromEnv } from '../api/keycloakAuth';
import { translations } from '../i18n/translations.ts';
import { useAuth } from '../context/AuthContext.tsx';

interface LoginViewProps {
  language: Language;
  onLanguageChange: (lang: Language) => void;
  onLoginSuccess: (user: UserAccount) => void;
  darkMode: boolean;
}

export const LoginView: React.FC<LoginViewProps> = ({
  language,
  onLanguageChange,
  onLoginSuccess,
  darkMode,
}) => {
  const { loginWithBiometrics, loginWithGoogle, loginWithKeycloak, keycloakError, isBiometricAvailable } = useAuth();
  const kcOn = getApiAuthMode() === 'keycloak' && !!keycloakConfigFromEnv();
  const kcT = translations[language === 'fr' ? 'fr' : 'en'];
  const [selectedRole, setSelectedRole] = useState<AppRole>('clinician');
  const [isGoogleLoading, setIsGoogleLoading] = useState(false);
  const [emailOrId, setEmailOrId] = useState('');
  const [password, setPassword] = useState('');
  const [rememberMe, setRememberMe] = useState(true);
  const [showPassword, setShowPassword] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [isBiometricLoading, setIsBiometricLoading] = useState(false);
  const [validationErrors, setValidationErrors] = useState<{ email?: string; password?: string }>({});

  const handleBiometricLogin = async () => {
    setErrorMsg(null);
    setIsBiometricLoading(true);
    const res = await loginWithBiometrics();
    setIsBiometricLoading(false);

    if (res.success && res.user) {
      onLoginSuccess(res.user);
    } else if (res.error) {
      setErrorMsg(res.error);
    }
  };

  const handleGoogleLogin = async () => {
    setErrorMsg(null);
    setIsGoogleLoading(true);
    const res = await loginWithGoogle();
    setIsGoogleLoading(false);
    if (res.success && res.user) {
      onLoginSuccess(res.user);
    } else if (res.error) {
      setErrorMsg(res.error);
    }
  };

  // Check for remembered user credentials on mount
  useEffect(() => {
    const remembered = offlineDb.getRememberMeUser();
    if (remembered?.email) {
      setEmailOrId(remembered.email);
      setRememberMe(true);
      const matched = INITIAL_USERS.find((u) => u.email.toLowerCase() === remembered.email.toLowerCase());
      if (matched) {
        setSelectedRole(matched.role);
        setPassword(matched.email.split('@')[0] + '123');
      }
    } else {
      // Default to doctor
      handleSelectDemoUser(INITIAL_USERS[0]);
    }
  }, []);

  const handleSelectDemoUser = (user: UserAccount) => {
    setSelectedRole(user.role);
    setEmailOrId(user.email);
    setPassword(user.email.split('@')[0] + '123');
    setErrorMsg(null);
    setValidationErrors({});
  };

  const validateFields = () => {
    const errs: { email?: string; password?: string } = {};
    if (!emailOrId.trim()) {
      errs.email = 'Email address or MINSANTE ID is required.';
    } else if (!emailOrId.includes('@') && !emailOrId.startsWith('CM-')) {
      errs.email = 'Please enter a valid email or professional MINSANTE ID (e.g. CM-ONMC-4821).';
    }

    if (!password) {
      errs.password = 'Password is required.';
    } else if (password.length < 4) {
      errs.password = 'Password must be at least 4 characters.';
    }

    setValidationErrors(errs);
    return Object.keys(errs).length === 0;
  };

  const handleLoginSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg(null);

    if (!validateFields()) {
      return;
    }

    setIsSubmitting(true);
    setTimeout(() => {
      const res = offlineDb.login(emailOrId, password, rememberMe);
      setIsSubmitting(false);

      if (res.success && res.user) {
        onLoginSuccess(res.user);
      } else {
        setErrorMsg(res.error || 'Authentication failed. Please verify credentials.');
      }
    }, 250);
  };

  return (
    <div className="min-h-screen bg-slate-50 dark:bg-slate-950 text-slate-900 dark:text-slate-100 flex flex-col justify-between">
      {/* Top Header Bar */}
      <header className="border-b border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 px-4 sm:px-8 py-3 flex items-center justify-between">
        <div className="flex items-center gap-3">
          <div className="w-9 h-9 rounded-xl bg-teal-700 text-white flex items-center justify-center font-black text-sm shadow-xs">
            +
          </div>
          <div>
            <div className="flex items-center gap-2">
              <span className="font-display font-black text-lg tracking-tight text-slate-900 dark:text-white uppercase">
                Medicabria
              </span>
              <span className="text-[11px] font-bold px-1.5 py-0.5 rounded bg-teal-100 dark:bg-teal-950 text-teal-800 dark:text-teal-200">
                Cameroon National Health Architecture
              </span>
            </div>
            <p className="text-[11px] text-slate-500 dark:text-slate-400">
              Hospital SaaS & Field Medical Network · Opes Health Systems
            </p>
          </div>
        </div>

        <div className="flex items-center gap-3">
          <div className="hidden sm:flex items-center gap-1.5 text-xs text-slate-500 font-mono">
            <Database className="w-3.5 h-3.5 text-teal-600" />
            <span>100% Offline SQLite Engine</span>
          </div>

          {/* Language Switcher */}
          <div className="flex items-center border border-slate-200 dark:border-slate-700 rounded-lg overflow-hidden text-xs">
            <button
              type="button"
              onClick={() => onLanguageChange('en')}
              className={`px-2.5 py-1 font-medium transition cursor-pointer ${
                language === 'en'
                  ? 'bg-teal-700 text-white font-bold'
                  : 'bg-white dark:bg-slate-800 text-slate-600 dark:text-slate-300'
              }`}
            >
              EN
            </button>
            <button
              type="button"
              onClick={() => onLanguageChange('fr')}
              className={`px-2.5 py-1 font-medium transition cursor-pointer ${
                language === 'fr'
                  ? 'bg-teal-700 text-white font-bold'
                  : 'bg-white dark:bg-slate-800 text-slate-600 dark:text-slate-300'
              }`}
            >
              FR
            </button>
            <button
              type="button"
              onClick={() => onLanguageChange('es')}
              className={`px-2.5 py-1 font-medium transition cursor-pointer ${
                language === 'es'
                  ? 'bg-teal-700 text-white font-bold'
                  : 'bg-white dark:bg-slate-800 text-slate-600 dark:text-slate-300'
              }`}
            >
              ES
            </button>
          </div>
        </div>
      </header>

      {/* Main Authentication Container */}
      <main className="flex-1 flex items-center justify-center p-4 sm:p-8">
        <div className="max-w-4xl w-full grid grid-cols-1 lg:grid-cols-12 gap-8 items-center">
          {/* Left Context / Ecosystem Column */}
          <div className="lg:col-span-5 space-y-6">
            <div className="space-y-2">
              <span className="text-xs font-mono font-bold uppercase tracking-wider text-teal-700 dark:text-teal-400">
                Cameroon EMR Ecosystem
              </span>
              <h1 className="text-2xl sm:text-3xl font-black tracking-tight text-slate-900 dark:text-white font-display">
                Field-Resilient Hospital & Outreach Cloud
              </h1>
              <p className="text-sm text-slate-600 dark:text-slate-400 leading-relaxed">
                Engineered for District Hospitals, Sub-Divisional Centres (CMA), Integrated Health Centres (CSI), and Mobile Outreach Vans across all 10 regions of Cameroon.
              </p>
            </div>

            <div className="space-y-3 text-xs">
              <div className="p-3 bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 flex items-start gap-3">
                <ShieldCheck className="w-5 h-5 text-teal-600 shrink-0 mt-0.5" />
                <div>
                  <strong className="text-slate-900 dark:text-white block">
                    MINSANTE Master Patient Index (MPI / INS)
                  </strong>
                  <span className="text-slate-500 dark:text-slate-400">
                    Interoperable with Cameroon national health identifiers and DHIS2 reporting standards.
                  </span>
                </div>
              </div>

              <div className="p-3 bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 flex items-start gap-3">
                <Database className="w-5 h-5 text-teal-600 shrink-0 mt-0.5" />
                <div>
                  <strong className="text-slate-900 dark:text-white block">
                    Zero-Interruption Offline Relational SQLite
                  </strong>
                  <span className="text-slate-500 dark:text-slate-400">
                    100% operational during power cuts or network blackouts with automated PostgreSQL bi-directional edge sync.
                  </span>
                </div>
              </div>

              <div className="p-3 bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 flex items-start gap-3">
                <Building2 className="w-5 h-5 text-teal-600 shrink-0 mt-0.5" />
                <div>
                  <strong className="text-slate-900 dark:text-white block">
                    Multi-Facility Role-Based Access Control
                  </strong>
                  <span className="text-slate-500 dark:text-slate-400">
                    Strict boundary isolation across Clinicians, Regional Administrators, and Patient Portals.
                  </span>
                </div>
              </div>
            </div>
          </div>

          {/* Right Login Form Card */}
          <div className="lg:col-span-7 bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 sm:p-8 shadow-sm space-y-6">
            <div>
              <h2 className="text-xl font-bold text-slate-900 dark:text-white">
                Sign in to Medicabria
              </h2>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
                Enter your credentials or choose a pre-configured Cameroon health profile
              </p>
            </div>

            {/* Role Tabs */}
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-1.5 p-1 bg-slate-100 dark:bg-slate-800 rounded-xl text-xs font-semibold">
              <button
                type="button"
                onClick={() => {
                  setSelectedRole('clinician');
                  handleSelectDemoUser(INITIAL_USERS[0]);
                }}
                className={`py-2 px-2 rounded-lg text-center transition cursor-pointer flex items-center justify-center gap-1.5 ${
                  selectedRole === 'clinician'
                    ? 'bg-white dark:bg-slate-900 text-teal-700 dark:text-teal-400 shadow-2xs font-bold'
                    : 'text-slate-600 dark:text-slate-400 hover:text-slate-900'
                }`}
              >
                <Stethoscope className="w-3.5 h-3.5" />
                <span>Clinician</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  setSelectedRole('admin');
                  handleSelectDemoUser(INITIAL_USERS[2]);
                }}
                className={`py-2 px-2 rounded-lg text-center transition cursor-pointer flex items-center justify-center gap-1.5 ${
                  selectedRole === 'admin'
                    ? 'bg-white dark:bg-slate-900 text-teal-700 dark:text-teal-400 shadow-2xs font-bold'
                    : 'text-slate-600 dark:text-slate-400 hover:text-slate-900'
                }`}
              >
                <Building2 className="w-3.5 h-3.5" />
                <span>Hospital Admin</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  setSelectedRole('saas_admin');
                  const saasUser = INITIAL_USERS.find((u) => u.role === 'saas_admin') || INITIAL_USERS[INITIAL_USERS.length - 1];
                  handleSelectDemoUser(saasUser);
                }}
                className={`py-2 px-2 rounded-lg text-center transition cursor-pointer flex items-center justify-center gap-1.5 ${
                  selectedRole === 'saas_admin'
                    ? 'bg-indigo-700 text-white shadow-2xs font-bold'
                    : 'text-slate-600 dark:text-slate-400 hover:text-slate-900'
                }`}
              >
                <Globe2 className="w-3.5 h-3.5" />
                <span>SaaS Admin</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  setSelectedRole('patient');
                  handleSelectDemoUser(INITIAL_USERS[3]);
                }}
                className={`py-2 px-2 rounded-lg text-center transition cursor-pointer flex items-center justify-center gap-1.5 ${
                  selectedRole === 'patient'
                    ? 'bg-white dark:bg-slate-900 text-teal-700 dark:text-teal-400 shadow-2xs font-bold'
                    : 'text-slate-600 dark:text-slate-400 hover:text-slate-900'
                }`}
              >
                <Heart className="w-3.5 h-3.5" />
                <span>Patient</span>
              </button>
            </div>

            {/* Quick Demo Pre-Fill Profile Selector */}
            <div className="space-y-1.5">
              <span className="text-[11px] font-semibold text-slate-500 uppercase tracking-wider block">
                Quick-Select Cameroon Verified Profiles:
              </span>
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
                {INITIAL_USERS.map((user) => {
                  const isCurrent = emailOrId.toLowerCase() === user.email.toLowerCase();
                  return (
                    <button
                      key={user.id}
                      type="button"
                      onClick={() => handleSelectDemoUser(user)}
                      className={`p-2 rounded-lg border text-left text-[11px] transition cursor-pointer ${
                        isCurrent
                          ? 'border-teal-600 bg-teal-50 dark:bg-teal-950/60 text-teal-900 dark:text-teal-200 font-bold'
                          : 'border-slate-200 dark:border-slate-800 hover:bg-slate-50 dark:hover:bg-slate-800 text-slate-700 dark:text-slate-300'
                      }`}
                    >
                      <div className="truncate font-semibold">{user.fullName.split(' ')[0]} {user.fullName.split(' ')[1]}</div>
                      <div className="text-[10px] text-slate-400 capitalize">{user.role}</div>
                    </button>
                  );
                })}
              </div>
            </div>

            {/* Error Banner */}
            {errorMsg && (
              <div className="p-3 bg-rose-50 dark:bg-rose-950/50 border border-rose-200 dark:border-rose-800 rounded-xl text-rose-700 dark:text-rose-300 text-xs flex items-center gap-2">
                <AlertCircle className="w-4 h-4 shrink-0" />
                <span>{errorMsg}</span>
              </div>
            )}

            {/* Login Form */}
            <form onSubmit={handleLoginSubmit} className="space-y-4">
              {/* Email / ID Field */}
              <div className="space-y-1">
                <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300">
                  Email Address or Professional MINSANTE ID
                </label>
                <div className="relative">
                  <div className="absolute inset-y-0 left-0 pl-3 flex items-center pointer-events-none text-slate-400">
                    <Mail className="w-4 h-4" />
                  </div>
                  <input
                    type="text"
                    value={emailOrId}
                    onChange={(e) => {
                      setEmailOrId(e.target.value);
                      if (validationErrors.email) setValidationErrors((prev) => ({ ...prev, email: undefined }));
                    }}
                    placeholder="e.g. doctor@mobileemr.cm or CM-ONMC-4821"
                    className={`w-full pl-9 pr-3 py-2 text-xs rounded-lg border bg-white dark:bg-slate-800 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500 font-mono ${
                      validationErrors.email
                        ? 'border-rose-500'
                        : 'border-slate-200 dark:border-slate-700'
                    }`}
                  />
                </div>
                {validationErrors.email && (
                  <p className="text-[11px] text-rose-600 dark:text-rose-400">{validationErrors.email}</p>
                )}
              </div>

              {/* Password Field */}
              <div className="space-y-1">
                <div className="flex items-center justify-between">
                  <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300">
                    Password
                  </label>
                  <span className="text-[11px] text-slate-400 font-mono">
                    Demo: {emailOrId.split('@')[0] || 'doctor'}123
                  </span>
                </div>
                <div className="relative">
                  <div className="absolute inset-y-0 left-0 pl-3 flex items-center pointer-events-none text-slate-400">
                    <Lock className="w-4 h-4" />
                  </div>
                  <input
                    type={showPassword ? 'text' : 'password'}
                    value={password}
                    onChange={(e) => {
                      setPassword(e.target.value);
                      if (validationErrors.password) setValidationErrors((prev) => ({ ...prev, password: undefined }));
                    }}
                    placeholder="••••••••"
                    className={`w-full pl-9 pr-9 py-2 text-xs rounded-lg border bg-white dark:bg-slate-800 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500 font-mono ${
                      validationErrors.password
                        ? 'border-rose-500'
                        : 'border-slate-200 dark:border-slate-700'
                    }`}
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword(!showPassword)}
                    className="absolute inset-y-0 right-0 pr-3 flex items-center text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 cursor-pointer"
                  >
                    {showPassword ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                  </button>
                </div>
                {validationErrors.password && (
                  <p className="text-[11px] text-rose-600 dark:text-rose-400">{validationErrors.password}</p>
                )}
              </div>

              {/* Remember Me Checkbox */}
              <div className="flex items-center justify-between pt-1">
                <label className="flex items-center gap-2 cursor-pointer text-xs text-slate-700 dark:text-slate-300">
                  <input
                    type="checkbox"
                    checked={rememberMe}
                    onChange={(e) => setRememberMe(e.target.checked)}
                    className="rounded border-slate-300 text-teal-600 focus:ring-teal-500 w-4 h-4"
                  />
                  <span className="font-medium">Remember me in local SQLite store</span>
                </label>
                <span className="text-[11px] text-teal-700 dark:text-teal-400 font-mono font-medium">
                  Persists offline session
                </span>
              </div>

              {/* Submit Button */}
              <button
                type="submit"
                disabled={isSubmitting || isGoogleLoading}
                className="w-full py-2.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-white font-semibold text-xs shadow-xs transition cursor-pointer flex items-center justify-center gap-2 disabled:opacity-50"
              >
                {isSubmitting ? (
                  <span>Authenticating via SQLite Edge DB...</span>
                ) : (
                  <>
                    <span>Sign in as {selectedRole.toUpperCase()}</span>
                    <ArrowRight className="w-4 h-4" />
                  </>
                )}
              </button>

              {kcOn && (
                <>
                  <button type="button" data-testid="keycloak-signin-btn" onClick={() => void loginWithKeycloak()}
                    className="w-full py-2.5 rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white font-semibold text-xs transition cursor-pointer flex items-center justify-center gap-2">
                    <ShieldCheck className="w-4 h-4 text-teal-700 dark:text-teal-400" />
                    <span>{kcT.keycloakSignIn}</span>
                  </button>
                  {keycloakError && <p role="alert" data-testid="keycloak-error" className="text-xs text-red-600">{kcT.keycloakSignInFailed}</p>}
                </>
              )}

              <button
                type="button"
                data-testid="google-signin-btn"
                onClick={handleGoogleLogin}
                disabled={isGoogleLoading || isSubmitting}
                className="w-full py-2.5 rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 hover:bg-slate-50 dark:hover:bg-slate-700 text-slate-900 dark:text-white font-semibold text-xs transition cursor-pointer flex items-center justify-center gap-2 disabled:opacity-50"
              >
                <ShieldCheck className="w-4 h-4 text-teal-700 dark:text-teal-400" />
                <span>{isGoogleLoading ? 'Connecting Google Account...' : 'Sign in with Google (Firebase Auth)'}</span>
              </button>

              {isBiometricAvailable && (
                <div className="space-y-4">
                  <div className="relative py-2">
                    <div className="absolute inset-0 flex items-center">
                      <div className="w-full border-t border-slate-200 dark:border-slate-800"></div>
                    </div>
                    <div className="relative flex justify-center text-[10px] uppercase font-bold tracking-widest text-slate-400">
                      <span className="bg-white dark:bg-slate-900 px-3">Secure Biometric Alternative</span>
                    </div>
                  </div>

                  <button
                    type="button"
                    onClick={handleBiometricLogin}
                    disabled={isBiometricLoading || isSubmitting}
                    className="w-full py-2.5 rounded-xl bg-white dark:bg-slate-800 border-2 border-teal-600 text-teal-700 dark:text-teal-400 font-bold text-xs shadow-xs transition cursor-pointer flex items-center justify-center gap-2 hover:bg-teal-50 dark:hover:bg-teal-900/30 disabled:opacity-50"
                  >
                    {isBiometricLoading ? (
                      <div className="h-4 w-4 border-2 border-teal-600/30 border-t-teal-600 rounded-full animate-spin" />
                    ) : (
                      <Fingerprint className="w-4 h-4" />
                    )}
                    <span>Biometric Verification</span>
                  </button>
                </div>
              )}
            </form>

            <div className="pt-2 border-t border-slate-100 dark:border-slate-800 text-center">
              <span className="text-[11px] text-slate-400 font-mono">
                Medicabria v3.2 · Health Data Privacy & Protection Law Compliant
              </span>
            </div>
          </div>
        </div>
      </main>

      {/* Footer */}
      <footer className="border-t border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 px-4 sm:px-8 py-3 text-center text-xs text-slate-500">
        <span>© 2026 Medicabria — Developed by Opes Health Systems. All rights reserved.</span>
      </footer>
    </div>
  );
};
