/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria sign-in screen: staff sign-in (Keycloak) and one-click demo entry per role (sample data, this browser only).
 * Developed by Opes Health Systems
 */

import React, { useState } from 'react';
import {
  ShieldCheck,
  AlertCircle,
  ArrowRight,
  Fingerprint,
  Stethoscope,
  Building2,
  HeartPulse,
  Pill,
  FlaskConical,
  ScanLine,
  Banknote,
  Calculator,
  Users,
  UserRound,
  Globe2,
  type LucideIcon,
} from 'lucide-react';
import { Language, AppRole, UserAccount, FacilityType } from '../types/index.ts';
import { SignupView } from './SignupView.tsx';
import { INITIAL_USERS } from '../db/offlineSqlEngine.ts';
import { getApiAuthMode } from '../api/idTokenProvider';
import { keycloakConfigFromEnv } from '../api/keycloakAuth';
import { firebaseEnabled } from '../lib/firebaseConfig.ts';
import { translations } from '../i18n/translations.ts';
import { useAuth } from '../context/AuthContext.tsx';

interface LoginViewProps {
  language: Language;
  onLanguageChange: (lang: Language) => void;
  onLoginSuccess: (user: UserAccount) => void;
  /** 'platform' is the operator's own sign-in page (/platform); 'signup' is "Register your facility" (/signup); hospital staff and patients use the default page. */
  variant?: 'hospital' | 'platform' | 'signup';
}

type Lang3 = 'en' | 'fr' | 'es';

const COPY: Record<Lang3, {
  tagline: string; staffTitle: string; staffBody: string; staffButton: string; biometric: string; google: string; googleBusy: string;
  demoTitle: string; demoBody: string; demoNote: string; groupCare: string; groupOffice: string; groupOther: string; groupFacilities: string; footer: string; signup: string;
}> = {
  en: {
    tagline: 'Hospital and clinic management',
    staffTitle: 'Staff sign in',
    staffBody: 'Use your work account. You will be asked for your password and your authenticator code.',
    staffButton: 'Sign in',
    biometric: 'Use fingerprint or face',
    google: 'Sign in with Google',
    googleBusy: 'Connecting…',
    demoTitle: 'Explore the demo',
    demoBody: 'Pick a role to open its workspace with sample data.',
    demoNote: 'Demo data is fictional and stays in this browser. No real patients.',
    groupCare: 'Clinical',
    groupOffice: 'Front office and finance',
    groupOther: 'Administration and patients',
    groupFacilities: 'Other facility types',
    footer: '© 2026 Medicabria · Opes Health Systems',
    signup: 'Register your facility',
  },
  fr: {
    tagline: 'Gestion hospitalière et clinique',
    staffTitle: 'Connexion du personnel',
    staffBody: 'Utilisez votre compte professionnel. Votre mot de passe et votre code d’authentification vous seront demandés.',
    staffButton: 'Se connecter',
    biometric: 'Utiliser l’empreinte ou le visage',
    google: 'Se connecter avec Google',
    googleBusy: 'Connexion…',
    demoTitle: 'Découvrir la démo',
    demoBody: 'Choisissez un rôle pour ouvrir son espace avec des données d’exemple.',
    demoNote: 'Les données de démonstration sont fictives et restent dans ce navigateur. Aucun patient réel.',
    groupCare: 'Clinique',
    groupOffice: 'Accueil et finances',
    groupOther: 'Administration et patients',
    groupFacilities: 'Autres types d’établissement',
    footer: '© 2026 Medicabria · Opes Health Systems',
    signup: 'Inscrire votre établissement',
  },
  es: {
    tagline: 'Gestión hospitalaria y clínica',
    staffTitle: 'Acceso del personal',
    staffBody: 'Use su cuenta de trabajo. Se le pedirá su contraseña y su código de autenticación.',
    staffButton: 'Iniciar sesión',
    biometric: 'Usar huella o rostro',
    google: 'Iniciar sesión con Google',
    googleBusy: 'Conectando…',
    demoTitle: 'Explorar la demo',
    demoBody: 'Elija un rol para abrir su espacio con datos de ejemplo.',
    demoNote: 'Los datos de demostración son ficticios y permanecen en este navegador. Sin pacientes reales.',
    groupCare: 'Clínico',
    groupOffice: 'Recepción y finanzas',
    groupOther: 'Administración y pacientes',
    groupFacilities: 'Otros tipos de centro',
    footer: '© 2026 Medicabria · Opes Health Systems',
    signup: 'Registrar su centro',
  },
};

interface DemoRole { role: AppRole; icon: LucideIcon; name: string; label: Record<Lang3, string>; facilityType?: FacilityType; facilityName?: string }

/** One demo entry per role, in order of how often the role is used at a clinic. Names are fictional. */
const DEMO_GROUPS: { key: 'groupCare' | 'groupOffice' | 'groupOther' | 'groupFacilities'; roles: DemoRole[] }[] = [
  {
    key: 'groupCare',
    roles: [
      { role: 'triage_nurse', icon: HeartPulse, name: 'Chidi Mockridge', label: { en: 'Triage nurse', fr: 'Infirmier de triage', es: 'Enfermería de triaje' } },
      { role: 'clinician', icon: Stethoscope, name: 'Dr. Kwame Mensah', label: { en: 'Clinician', fr: 'Clinicien', es: 'Clínico' } },
      { role: 'lab_technician', icon: FlaskConical, name: 'Emeka Dummett', label: { en: 'Lab technician', fr: 'Technicien de laboratoire', es: 'Técnico de laboratorio' } },
      { role: 'radiographer', icon: ScanLine, name: 'Fatou Placeholder', label: { en: 'Radiographer', fr: 'Radiographe', es: 'Radiógrafo' } },
      { role: 'pharmacist', icon: Pill, name: 'Delphine Fakenham', label: { en: 'Pharmacist', fr: 'Pharmacien', es: 'Farmacéutico' } },
    ],
  },
  {
    key: 'groupOffice',
    roles: [
      { role: 'cashier', icon: Banknote, name: 'Gideon Trialson', label: { en: 'Cashier', fr: 'Caissier', es: 'Cajero' } },
      { role: 'accountant', icon: Calculator, name: 'Hawa Specimen', label: { en: 'Accountant', fr: 'Comptable', es: 'Contador' } },
      { role: 'hr_payroll', icon: Users, name: 'Idris Exampleton', label: { en: 'HR and payroll', fr: 'RH et paie', es: 'RR. HH. y nómina' } },
    ],
  },
  {
    key: 'groupOther',
    roles: [
      { role: 'admin', icon: Building2, name: 'Dr. André Mballa', label: { en: 'Hospital admin', fr: 'Administrateur de l’hôpital', es: 'Administrador del hospital' } },
      { role: 'patient', icon: UserRound, name: 'Maria Elena Santos', label: { en: 'Patient', fr: 'Patient', es: 'Paciente' } },
    ],
  },
  {
    // Each facility type gets its own dashboard and screens (src/platform/facilityTypes.ts).
    key: 'groupFacilities',
    roles: [
      { role: 'admin', facilityType: 'pharmacy', facilityName: 'Pharmacie du Marché (demo)', icon: Pill, name: 'Joséphine Sampleton', label: { en: 'Pharmacy owner', fr: 'Titulaire de la pharmacie', es: 'Titular de la farmacia' } },
      { role: 'admin', facilityType: 'imaging_centre', facilityName: 'Centre d’Imagerie Akwa (demo)', icon: ScanLine, name: 'Dr. Paul Exemplar', label: { en: 'Imaging centre admin', fr: 'Administrateur du centre d’imagerie', es: 'Administrador del centro de imagen' } },
      { role: 'admin', facilityType: 'laboratory', facilityName: 'Laboratoire Bastos (demo)', icon: FlaskConical, name: 'Aïcha Mockwell', label: { en: 'Laboratory admin', fr: 'Administrateur du laboratoire', es: 'Administrador del laboratorio' } },
    ],
  },
];

/** The platform operator has its own page: it is not offered next to hospital roles. */
const PLATFORM_ENTRY: DemoRole = { role: 'saas_admin', icon: Globe2, name: 'Prof. Diane Ngono', label: { en: 'Platform admin', fr: 'Administrateur de la plateforme', es: 'Administrador de la plataforma' } };

const PLATFORM_COPY: Record<Lang3, { tagline: string; staffTitle: string; staffBody: string; demoTitle: string; demoBody: string; toHospital: string; toPlatform: string }> = {
  en: { tagline: 'Platform console', staffTitle: 'Platform console sign in', staffBody: 'For platform operators only. Hospital staff and patients sign in from the hospital page.', demoTitle: 'Explore the platform console', demoBody: 'Open the console with sample data.', toHospital: 'Hospital sign in', toPlatform: 'Platform operator sign in' },
  fr: { tagline: 'Console de la plateforme', staffTitle: 'Connexion à la console de la plateforme', staffBody: 'Réservée aux opérateurs de la plateforme. Le personnel hospitalier et les patients se connectent depuis la page de l’hôpital.', demoTitle: 'Découvrir la console de la plateforme', demoBody: 'Ouvrez la console avec des données d’exemple.', toHospital: 'Connexion hôpital', toPlatform: 'Connexion opérateur de la plateforme' },
  es: { tagline: 'Consola de la plataforma', staffTitle: 'Acceso a la consola de la plataforma', staffBody: 'Solo para operadores de la plataforma. El personal del hospital y los pacientes acceden desde la página del hospital.', demoTitle: 'Explorar la consola de la plataforma', demoBody: 'Abra la consola con datos de ejemplo.', toHospital: 'Acceso del hospital', toPlatform: 'Acceso de operadores de la plataforma' },
};

/** The demo account for a role: the seeded offline profile when one exists, otherwise a fictional one built on the first seed. */
function demoAccount(entry: DemoRole): UserAccount {
  if (entry.facilityType) {
    return {
      ...INITIAL_USERS[0],
      id: `demo-${entry.facilityType}-${entry.role}`,
      email: `${entry.facilityType.replace(/_/g, '.')}.${entry.role}@demo.medicabria.test`,
      fullName: entry.name,
      role: entry.role,
      roles: [entry.role],
      clinicianRole: undefined,
      minSanteId: undefined,
      biometricCredentials: undefined,
      facilityName: entry.facilityName ?? INITIAL_USERS[0].facilityName,
      facilityType: entry.facilityType,
    };
  }
  const seeded = INITIAL_USERS.find((u) => u.role === entry.role);
  if (seeded) return { ...seeded, roles: [entry.role] };
  return {
    ...INITIAL_USERS[0],
    id: `demo-${entry.role}`,
    email: `${entry.role.replace(/_/g, '.')}@demo.medicabria.test`,
    fullName: entry.name,
    role: entry.role,
    roles: [entry.role],
    clinicianRole: undefined,
    biometricCredentials: undefined,
  };
}

const LANGS: Lang3[] = ['en', 'fr', 'es'];

export const LoginView: React.FC<LoginViewProps> = ({ language, onLanguageChange, onLoginSuccess, variant = 'hospital' }) => {
  const { loginWithBiometrics, loginWithGoogle, loginWithKeycloak, keycloakError, isBiometricAvailable, updateCurrentUser } = useAuth();
  const kcOn = getApiAuthMode() === 'keycloak' && !!keycloakConfigFromEnv();
  const googleOn = firebaseEnabled();
  const lang: Lang3 = language === 'fr' || language === 'es' ? language : 'en';
  const platform = variant === 'platform';
  const signup = variant === 'signup';
  const pt = PLATFORM_COPY[lang];
  const t = platform ? { ...COPY[lang], tagline: pt.tagline, staffTitle: pt.staffTitle, staffBody: pt.staffBody, demoTitle: pt.demoTitle, demoBody: pt.demoBody } : COPY[lang];
  const groups = platform ? [{ key: 'groupOther' as const, roles: [PLATFORM_ENTRY] }] : DEMO_GROUPS;
  const kcT = translations[language === 'fr' ? 'fr' : 'en'];
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [busy, setBusy] = useState<'google' | 'biometric' | null>(null);

  const enterDemo = (entry: DemoRole) => {
    const user = demoAccount(entry);
    updateCurrentUser(user);
    onLoginSuccess(user);
  };

  const handleBiometricLogin = async () => {
    setErrorMsg(null);
    setBusy('biometric');
    const res = await loginWithBiometrics();
    setBusy(null);
    if (res.success && res.user) onLoginSuccess(res.user);
    else if (res.error) setErrorMsg(res.error);
  };

  const handleGoogleLogin = async () => {
    setErrorMsg(null);
    setBusy('google');
    const res = await loginWithGoogle();
    setBusy(null);
    if (res.success && res.user) onLoginSuccess(res.user);
    else if (res.error) setErrorMsg(res.error);
  };

  const hasStaffSignIn = kcOn || googleOn || isBiometricAvailable;
  const secondaryBtn =
    'w-full min-h-11 px-4 rounded-lg border border-slate-300 bg-white text-slate-900 text-sm font-medium hover:bg-slate-50 ' +
    'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 transition-colors cursor-pointer ' +
    'flex items-center justify-center gap-2 disabled:opacity-50 disabled:cursor-not-allowed';

  return (
    <div className="min-h-screen app-bg text-slate-900 flex flex-col">
      <header className="app-header">
        <div className="mx-auto max-w-5xl px-4 sm:px-6 h-16 flex items-center justify-between gap-4">
          <div className="flex items-center gap-3 min-w-0">
            <div aria-hidden="true" className="w-9 h-9 shrink-0 rounded-lg bg-teal-700 text-white flex items-center justify-center text-lg font-semibold">+</div>
            <div className="min-w-0">
              <div className="text-base font-semibold leading-tight text-slate-900">Medicabria</div>
              <div className="text-sm leading-tight text-slate-500 truncate">{t.tagline}</div>
            </div>
          </div>
          <div role="group" aria-label="Language" className="flex items-center rounded-lg border border-slate-300 overflow-hidden text-sm shrink-0">
            {LANGS.map((code) => (
              <button
                key={code}
                type="button"
                onClick={() => onLanguageChange(code)}
                aria-pressed={lang === code}
                className={`px-3 h-9 font-medium transition-colors cursor-pointer ${lang === code ? 'bg-teal-700 text-white' : 'bg-white text-slate-600 hover:bg-slate-50'}`}
              >
                {code.toUpperCase()}
              </button>
            ))}
          </div>
        </div>
      </header>

      {signup ? (
        <SignupView
          language={lang === 'fr' ? 'fr' : 'en'}
          mode={getApiAuthMode() === 'keycloak' ? 'server' : 'offline'}
          onEnterDemo={(user) => { updateCurrentUser(user); onLoginSuccess(user); }}
          onBackToSignIn={() => { window.location.assign('/'); }}
        />
      ) : (
      <main className="flex-1 mx-auto w-full max-w-5xl px-4 sm:px-6 py-8 sm:py-12">
        <div className={`grid grid-cols-1 gap-6 items-start ${hasStaffSignIn ? 'lg:grid-cols-[minmax(0,22rem)_minmax(0,1fr)]' : ''}`}>
          {hasStaffSignIn && (
            <section aria-labelledby="staff-signin-title" className="glass rounded-2xl p-6 space-y-4">
              <div className="space-y-1">
                <h1 id="staff-signin-title" className="text-xl font-semibold text-slate-900">{t.staffTitle}</h1>
                <p className="text-sm leading-relaxed text-slate-600">{t.staffBody}</p>
              </div>

              {errorMsg && (
                <div role="alert" className="p-3 bg-red-50 border border-red-200 rounded-lg text-red-800 text-sm flex items-start gap-2">
                  <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
                  <span>{errorMsg}</span>
                </div>
              )}

              {kcOn && (
                <>
                  <button
                    type="button"
                    data-testid="keycloak-signin-btn"
                    aria-label={kcT.keycloakSignIn}
                    onClick={() => void loginWithKeycloak()}
                    className="w-full min-h-11 px-4 rounded-lg bg-teal-700 hover:bg-teal-800 text-white text-sm font-semibold transition-colors cursor-pointer flex items-center justify-center gap-2 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                  >
                    <ShieldCheck className="w-4 h-4" aria-hidden="true" />
                    <span>{t.staffButton}</span>
                    <ArrowRight className="w-4 h-4" aria-hidden="true" />
                  </button>
                  {keycloakError && <p role="alert" data-testid="keycloak-error" className="text-sm text-red-700">{kcT.keycloakSignInFailed}</p>}
                </>
              )}

              {isBiometricAvailable && (
                <button type="button" onClick={handleBiometricLogin} disabled={busy !== null} className={secondaryBtn}>
                  <Fingerprint className="w-4 h-4 text-teal-700" aria-hidden="true" />
                  <span>{t.biometric}</span>
                </button>
              )}

              {googleOn && (
                <button type="button" data-testid="google-signin-btn" onClick={handleGoogleLogin} disabled={busy !== null} className={secondaryBtn}>
                  <ShieldCheck className="w-4 h-4 text-teal-700" aria-hidden="true" />
                  <span>{busy === 'google' ? t.googleBusy : t.google}</span>
                </button>
              )}
            </section>
          )}

          <section aria-labelledby="demo-title" className="glass rounded-2xl p-6 space-y-5">
            <div className="space-y-1">
              <h2 id="demo-title" className="text-xl font-semibold text-slate-900">{t.demoTitle}</h2>
              <p className="text-sm leading-relaxed text-slate-600">{t.demoBody}</p>
            </div>

            {groups.map((group) => (
              <div key={group.key} className="space-y-2">
                {!platform && <h3 className="text-sm font-medium text-slate-500">{t[group.key]}</h3>}
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                  {group.roles.map((entry) => {
                    const Icon = entry.icon;
                    return (
                      <button
                        key={`${entry.role}-${entry.facilityType ?? ''}`}
                        type="button"
                        data-testid={entry.facilityType ? `demo-facility-${entry.facilityType}` : `demo-role-${entry.role}`}
                        onClick={() => enterDemo(entry)}
                        className="group min-h-14 px-3 py-2 rounded-lg border border-slate-200/80 bg-white/70 text-left hover:border-teal-700 hover:bg-white focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 transition-colors cursor-pointer flex items-center gap-3"
                      >
                        <span aria-hidden="true" className="w-9 h-9 shrink-0 rounded-lg bg-slate-100 text-slate-700 group-hover:bg-white group-hover:text-teal-700 flex items-center justify-center transition-colors">
                          <Icon className="w-5 h-5" />
                        </span>
                        <span className="min-w-0">
                          <span className="block text-sm font-medium text-slate-900 truncate">{entry.label[lang]}</span>
                          <span className="block text-sm text-slate-500 truncate">{entry.name}</span>
                        </span>
                      </button>
                    );
                  })}
                </div>
              </div>
            ))}

            <p className="text-sm text-slate-500 border-t border-slate-200 pt-4">{t.demoNote}</p>
          </section>
        </div>
      </main>
      )}

      <footer className="glass-bar border-t">
        <div className="mx-auto max-w-5xl px-4 sm:px-6 py-4 text-sm text-slate-500 flex flex-wrap items-center justify-between gap-2">
          <span>{t.footer}</span>
          {!platform && !signup && <a href="/signup" data-testid="login-signup-link" className="font-medium text-teal-700 hover:underline">{t.signup}</a>}
          <a href={platform || signup ? '/' : '/platform'} data-testid="login-switch-link" className="font-medium text-teal-700 hover:underline">{platform || signup ? pt.toHospital : pt.toPlatform}</a>
        </div>
      </footer>
    </div>
  );
};
