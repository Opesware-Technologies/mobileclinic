/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Classical Sign-In Screen: email/password authentication, Keycloak OIDC SSO, WebAuthn biometrics,
 * and a collapsible interactive Role Demo Explorer covering all 14 roles and 6 facility types.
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
  Hospital,
  HeartPulse,
  Pill,
  FlaskConical,
  ScanLine,
  Banknote,
  Calculator,
  Users,
  UserRound,
  Globe2,
  Eye,
  EyeOff,
  Lock,
  Mail,
  ChevronDown,
  ChevronUp,
  Microscope,
  Network,
  CheckCircle2,
  Info,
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
import { isDemoSeedEnabled } from '../db/demoMode.ts';
import type { PublicRoute } from './public/PublicShell.tsx';
import {
  BRAND_EMBLEM_WHITE,
  BRAND_LOGO_HORIZONTAL,
  BRAND_NAME,
  BRAND_SEAL,
} from '../brand';

interface LoginViewProps {
  language: Language;
  onLanguageChange: (lang: Language) => void;
  onLoginSuccess: (user: UserAccount) => void;
  /** 'platform' is the operator's own sign-in page (/platform); 'signup' is "Register your facility" (/signup); hospital staff and patients use the default page. */
  variant?: 'hospital' | 'platform' | 'signup';
  /** Set true when rendered inside PublicShell to avoid duplicate header/footer chrome. */
  embeddedInPublicShell?: boolean;
  /** Optional SPA navigation callback for public links (Sign up, Platform console, Terms). */
  onNavigatePublic?: (route: PublicRoute) => void;
  /** Optional pre-selected facility type when navigating from Pricing to Signup. */
  initialFacilityType?: FacilityType;
}

type Lang3 = 'en' | 'fr' | 'es';

interface LoginCopy {
  tagline: string;
  staffTitle: string;
  staffBody: string;
  emailLabel: string;
  emailPlaceholder: string;
  passwordLabel: string;
  passwordPlaceholder: string;
  rememberMe: string;
  forgotPassword: string;
  forgotHint: string;
  signInBtn: string;
  ssoDivider: string;
  keycloakBtn: string;
  biometric: string;
  google: string;
  googleBusy: string;
  demoToggleTitle: string;
  demoToggleSub: string;
  demoNote: string;
  groupCare: string;
  groupOffice: string;
  groupFacilities: string;
  groupSpecialized: string;
  footer: string;
  signup: string;
  noAccount: string;
  trustHeading: string;
  trustSub: string;
  trustPoints: [string, string, string];
  invalidCredentials: string;
  enterEmailPassword: string;
}

const COPY: Record<Lang3, LoginCopy> = {
  en: {
    tagline: 'Hospital and clinic management',
    staffTitle: 'Sign in to your workspace',
    staffBody: 'Enter your facility email and password, or sign in via your organisation’s identity provider.',
    emailLabel: 'Work email',
    emailPlaceholder: 'name@hospital.org',
    passwordLabel: 'Password',
    passwordPlaceholder: 'Enter your password',
    rememberMe: 'Remember this device',
    forgotPassword: 'Forgot password?',
    forgotHint: 'Contact your Facility Administrator to reset local credentials, or use your Keycloak SSO recovery link.',
    signInBtn: 'Sign In',
    ssoDivider: 'Or continue with enterprise identity',
    keycloakBtn: 'Sign in with Keycloak SSO',
    biometric: 'Use fingerprint or face',
    google: 'Sign in with Google',
    googleBusy: 'Connecting…',
    demoToggleTitle: 'Explore Interactive Role Demo',
    demoToggleSub: 'Try all 14 clinical, finance, specialized, and facility admin workspaces with sample data',
    demoNote: 'Demo data is fictional and stored locally in this browser. No real patient records are accessed.',
    groupCare: 'Clinical care',
    groupOffice: 'Front office & finance',
    groupFacilities: 'Facility administration (6 facility types)',
    groupSpecialized: 'Research, interoperability & patient portal',
    footer: '© 2026 Medicabria · Opes Health Systems',
    signup: 'Register your facility',
    noAccount: 'New hospital, clinic, or pharmacy?',
    trustHeading: 'Role-scoped clinical access',
    trustSub: 'Every session is bound to your facility tenant, clinical role, and audit trail.',
    trustPoints: [
      'Row-level tenant isolation on self-hosted PostgreSQL 16',
      'Keycloak OIDC with TOTP multi-factor & step-up approvals',
      'Offline-resilient clinical workflows with cryptographic audit chain',
    ],
    invalidCredentials: 'Invalid email or password. Use a registered account or open the Role Demo Explorer below.',
    enterEmailPassword: 'Please enter both your work email and password.',
  },
  fr: {
    tagline: 'Gestion hospitalière et clinique',
    staffTitle: 'Connexion à votre espace',
    staffBody: 'Saisissez votre e-mail professionnel et votre mot de passe, ou connectez-vous via votre fournisseur d’identité.',
    emailLabel: 'Adresse e-mail professionnelle',
    emailPlaceholder: 'nom@hopital.org',
    passwordLabel: 'Mot de passe',
    passwordPlaceholder: 'Saisissez votre mot de passe',
    rememberMe: 'Mémoriser cet appareil',
    forgotPassword: 'Mot de passe oublié ?',
    forgotHint: 'Contactez votre administrateur d’établissement pour réinitialiser vos accès, ou utilisez la récupération Keycloak SSO.',
    signInBtn: 'Se connecter',
    ssoDivider: 'Ou continuer avec l’identité d’entreprise',
    keycloakBtn: 'Connexion via Keycloak SSO',
    biometric: 'Utiliser l’empreinte ou le visage',
    google: 'Se connecter avec Google',
    googleBusy: 'Connexion…',
    demoToggleTitle: 'Explorer la démo interactive par rôle',
    demoToggleSub: 'Testez les 14 espaces cliniques, financiers, spécialisés et d’administration avec des données d’exemple',
    demoNote: 'Les données de démonstration sont fictives et restent dans ce navigateur. Aucun patient réel.',
    groupCare: 'Soins cliniques',
    groupOffice: 'Accueil et finances',
    groupFacilities: 'Administration d’établissement (6 types)',
    groupSpecialized: 'Recherche, interopérabilité et portail patient',
    footer: '© 2026 Medicabria · Opes Health Systems',
    signup: 'Inscrire votre établissement',
    noAccount: 'Nouvel hôpital, clinique ou pharmacie ?',
    trustHeading: 'Accès clinique cloisonné par rôle',
    trustSub: 'Chaque session est liée à votre établissement, votre rôle et votre piste d’audit.',
    trustPoints: [
      'Isolation multi-établissements RLS sur PostgreSQL 16 auto-hébergé',
      'Keycloak OIDC avec MFA TOTP et validations renforcées',
      'Continuité hors-ligne et chaîne d’audit cryptographique',
    ],
    invalidCredentials: 'E-mail ou mot de passe incorrect. Utilisez un compte enregistré ou ouvrez la démo par rôle ci-dessous.',
    enterEmailPassword: 'Veuillez saisir votre adresse e-mail et votre mot de passe.',
  },
  es: {
    tagline: 'Gestión hospitalaria y clínica',
    staffTitle: 'Iniciar sesión en su espacio',
    staffBody: 'Ingrese su correo laboral y contraseña, o acceda mediante el proveedor de identidad de su organización.',
    emailLabel: 'Correo laboral',
    emailPlaceholder: 'nombre@hospital.org',
    passwordLabel: 'Contraseña',
    passwordPlaceholder: 'Ingrese su contraseña',
    rememberMe: 'Recordar este dispositivo',
    forgotPassword: '¿Olvidó su contraseña?',
    forgotHint: 'Contacte al administrador de su centro para restablecer sus credenciales o utilice la recuperación de Keycloak SSO.',
    signInBtn: 'Iniciar sesión',
    ssoDivider: 'O continuar con identidad corporativa',
    keycloakBtn: 'Acceder con Keycloak SSO',
    biometric: 'Usar huella o rostro',
    google: 'Iniciar sesión con Google',
    googleBusy: 'Conectando…',
    demoToggleTitle: 'Explorar demo interactiva por rol',
    demoToggleSub: 'Pruebe los 14 espacios clínicos, financieros, especializados y de administración con datos de ejemplo',
    demoNote: 'Los datos de demostración son ficticios y permanecen en este navegador. Sin pacientes reales.',
    groupCare: 'Atención clínica',
    groupOffice: 'Recepción y finanzas',
    groupFacilities: 'Administración de centros (6 tipos)',
    groupSpecialized: 'Investigación, interoperabilidad y portal del paciente',
    footer: '© 2026 Medicabria · Opes Health Systems',
    signup: 'Registrar su centro',
    noAccount: '¿Nuevo hospital, clínica o farmacia?',
    trustHeading: 'Acceso clínico por rol',
    trustSub: 'Cada sesión está vinculada a su centro, su rol clínico y su registro de auditoría.',
    trustPoints: [
      'Aislamiento por centro RLS en PostgreSQL 16 autoalojado',
      'Keycloak OIDC con MFA TOTP y aprobaciones reforzadas',
      'Flujos clínicos resistentes sin conexión con cadena de auditoría',
    ],
    invalidCredentials: 'Correo o contraseña incorrectos. Use una cuenta registrada o abra el explorador de demo abajo.',
    enterEmailPassword: 'Por favor ingrese su correo laboral y contraseña.',
  },
};

interface DemoRole {
  role: AppRole;
  icon: LucideIcon;
  name: string;
  label: Record<Lang3, string>;
  facilityType?: FacilityType;
  facilityName?: string;
}

const DEMO_GROUPS: {
  key: 'groupCare' | 'groupOffice' | 'groupFacilities' | 'groupSpecialized';
  roles: DemoRole[];
}[] = [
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
      { role: 'hr_payroll', icon: Users, name: 'Idris Exampleton', label: { en: 'HR & payroll', fr: 'RH et paie', es: 'RR. HH. y nómina' } },
    ],
  },
  {
    key: 'groupFacilities',
    roles: [
      { role: 'admin', icon: Hospital, name: 'Dr. André Mballa', label: { en: 'Hospital admin', fr: 'Admin hôpital', es: 'Admin hospital' } },
      { role: 'admin', facilityType: 'clinic', facilityName: 'Clinique Sainte-Marie (demo)', icon: Stethoscope, name: 'Dr. Nadine Etoa', label: { en: 'Clinic admin', fr: 'Admin clinique', es: 'Admin clínica' } },
      { role: 'admin', facilityType: 'health_centre', facilityName: 'Centre de Santé Biyem-Assi (demo)', icon: Building2, name: 'Samuel Nkoa', label: { en: 'Health centre admin', fr: 'Admin centre de santé', es: 'Admin centro de salud' } },
      { role: 'admin', facilityType: 'pharmacy', facilityName: 'Pharmacie du Marché (demo)', icon: Pill, name: 'Joséphine Sampleton', label: { en: 'Pharmacy owner', fr: 'Titulaire pharmacie', es: 'Titular farmacia' } },
      { role: 'admin', facilityType: 'imaging_centre', facilityName: 'Centre d’Imagerie Akwa (demo)', icon: ScanLine, name: 'Dr. Paul Exemplar', label: { en: 'Imaging centre admin', fr: 'Admin imagerie', es: 'Admin centro imagen' } },
      { role: 'admin', facilityType: 'laboratory', facilityName: 'Laboratoire Bastos (demo)', icon: FlaskConical, name: 'Aïcha Mockwell', label: { en: 'Laboratory admin', fr: 'Admin laboratoire', es: 'Admin laboratorio' } },
    ],
  },
  {
    key: 'groupSpecialized',
    roles: [
      { role: 'research_officer', icon: Microscope, name: 'Dr. Claire Ondoua', label: { en: 'Research officer', fr: 'Chargé de recherche', es: 'Oficial de investigación' } },
      { role: 'fhir_partner', icon: Network, name: 'InterOp Gateway Partner', label: { en: 'FHIR partner', fr: 'Partenaire FHIR', es: 'Socio FHIR' } },
      { role: 'patient', icon: UserRound, name: 'Maria Elena Santos', label: { en: 'Patient portal', fr: 'Portail patient', es: 'Portal del paciente' } },
    ],
  },
];

const PLATFORM_ENTRY: DemoRole = {
  role: 'saas_admin',
  icon: Globe2,
  name: 'Prof. Diane Ngono',
  label: { en: 'Platform operator', fr: 'Opérateur de la plateforme', es: 'Operador de plataforma' },
};

const PLATFORM_COPY: Record<Lang3, {
  tagline: string;
  staffTitle: string;
  staffBody: string;
  demoToggleTitle: string;
  demoToggleSub: string;
  toHospital: string;
  toPlatform: string;
}> = {
  en: {
    tagline: 'Platform console',
    staffTitle: 'Platform operator sign in',
    staffBody: 'Restricted to multi-tenant platform administrators. Hospital staff and patients sign in from the facility portal.',
    demoToggleTitle: 'Open Platform Console Demo',
    demoToggleSub: 'Explore multi-facility tenant governance, subscriptions, and VPS health with sample data',
    toHospital: 'Facility staff sign in',
    toPlatform: 'Platform operator console',
  },
  fr: {
    tagline: 'Console de la plateforme',
    staffTitle: 'Connexion opérateur de plateforme',
    staffBody: 'Réservée aux administrateurs multi-établissements. Le personnel hospitalier et les patients se connectent depuis le portail établissement.',
    demoToggleTitle: 'Ouvrir la démo console plateforme',
    demoToggleSub: 'Explorez la gouvernance multi-établissements, les abonnements et le VPS avec des données d’exemple',
    toHospital: 'Connexion personnel établissement',
    toPlatform: 'Console opérateur plateforme',
  },
  es: {
    tagline: 'Consola de la plataforma',
    staffTitle: 'Acceso de operadores de plataforma',
    staffBody: 'Solo para administradores multi-centro. El personal del hospital y los pacientes acceden desde el portal del centro.',
    demoToggleTitle: 'Abrir demo de consola de plataforma',
    demoToggleSub: 'Explore gobernanza multi-centro, suscripciones y estado VPS con datos de ejemplo',
    toHospital: 'Acceso personal del centro',
    toPlatform: 'Consola de operadores',
  },
};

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

export const LoginView: React.FC<LoginViewProps> = ({
  language,
  onLanguageChange,
  onLoginSuccess,
  variant = 'hospital',
  embeddedInPublicShell = false,
  onNavigatePublic,
  initialFacilityType,
}) => {
  const {
    login,
    loginWithBiometrics,
    loginWithGoogle,
    loginWithKeycloak,
    keycloakError,
    isBiometricAvailable,
    updateCurrentUser,
  } = useAuth();

  const kcOn = getApiAuthMode() === 'keycloak' && !!keycloakConfigFromEnv();
  const googleOn = firebaseEnabled();
  const lang: Lang3 = language === 'fr' || language === 'es' ? language : 'en';
  const platform = variant === 'platform';
  const signup = variant === 'signup';
  const pt = PLATFORM_COPY[lang];
  const baseCopy = COPY[lang];
  const t = platform
    ? {
        ...baseCopy,
        tagline: pt.tagline,
        staffTitle: pt.staffTitle,
        staffBody: pt.staffBody,
        demoToggleTitle: pt.demoToggleTitle,
        demoToggleSub: pt.demoToggleSub,
      }
    : baseCopy;

  const groups = platform
    ? [{ key: 'groupSpecialized' as const, roles: [PLATFORM_ENTRY] }]
    : DEMO_GROUPS;
  const kcT = translations[language === 'fr' ? 'fr' : 'en'];

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [rememberMe, setRememberMe] = useState(true);
  const [showForgotInfo, setShowForgotInfo] = useState(false);
  // One-click demo profiles are sample data in this browser only: never offered when Keycloak or a real tenant is configured.
  const demoOn = isDemoSeedEnabled() && getApiAuthMode() !== 'keycloak';
  const [demoExpanded, setDemoExpanded] = useState(true);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [busy, setBusy] = useState<'password' | 'google' | 'biometric' | null>(null);

  const navigateOrHref = (target: PublicRoute, fallbackPath: string) => {
    if (onNavigatePublic) {
      onNavigatePublic(target);
    } else {
      window.location.assign(fallbackPath);
    }
  };

  const enterDemo = (entry: DemoRole) => {
    if (!demoOn) return;
    const user = demoAccount(entry);
    updateCurrentUser(user);
    onLoginSuccess(user);
  };

  const handleClassicalSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg(null);
    const trimmedEmail = email.trim();
    if (!trimmedEmail || !password) {
      setErrorMsg(t.enterEmailPassword);
      return;
    }
    setBusy('password');
    const res = login(trimmedEmail, password, rememberMe);
    setBusy(null);
    if (res.success && res.user) {
      onLoginSuccess(res.user);
    } else {
      setErrorMsg(res.error || t.invalidCredentials);
    }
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

  const hasEnterpriseSso = kcOn || googleOn || isBiometricAvailable;
  // Keycloak is the real sign-in. The local email/password form only checks the browser's sample
  // directory (any 4+ character password is accepted), so it is shown only in the stand-alone
  // sandbox build: never when Keycloak is configured or a real tenant is connected.
  const localSignInOn = !kcOn && isDemoSeedEnabled();

  const secondaryBtn =
    'w-full min-h-11 px-4 rounded-xl border border-slate-300/90 bg-white/85 text-slate-900 text-sm font-medium hover:bg-white hover:border-[#1d4f91]/50 ' +
    'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#1d4f91] transition-colors cursor-pointer ' +
    'flex items-center justify-center gap-2 disabled:opacity-50 disabled:cursor-not-allowed';

  const mainContent = signup ? (
    <SignupView
      language={lang === 'fr' ? 'fr' : 'en'}
      mode={getApiAuthMode() === 'keycloak' ? 'server' : 'offline'}
      initialFacilityType={initialFacilityType}
      onEnterDemo={demoOn ? (user) => {
        updateCurrentUser(user);
        onLoginSuccess(user);
      } : undefined}
      onBackToSignIn={() => navigateOrHref('login', '/login')}
      onNavigate={onNavigatePublic}
    />
  ) : (
    <main className="flex-1 mx-auto w-full max-w-5xl px-4 sm:px-6 lg:px-8 py-8 sm:py-12 space-y-5">
      <div className="grid grid-cols-1 lg:grid-cols-12 items-stretch rounded-2xl border border-slate-200/90 bg-white shadow-sm overflow-hidden">
        {/* Left Institutional Trust & Access Context */}
        <aside className="lg:col-span-5 relative overflow-hidden bg-gradient-to-b from-[#0B2545] via-[#10345F] to-[#0B2545] text-white p-7 sm:p-9 flex flex-col justify-between gap-8">
          <img
            src={BRAND_EMBLEM_WHITE}
            alt=""
            aria-hidden="true"
            data-testid="login-emblem-watermark"
            referrerPolicy="no-referrer"
            className="pointer-events-none select-none absolute -right-20 -bottom-20 w-80 h-80 object-contain opacity-[0.07]"
          />

          <div className="relative z-10 space-y-6">
            <div className="flex flex-col items-center lg:items-start text-center lg:text-left gap-4">
              <div className="w-32 h-32 sm:w-36 sm:h-36 rounded-full bg-white p-2 shadow-md ring-2 ring-white/25 shrink-0">
                <img
                  src={BRAND_SEAL}
                  alt={`${BRAND_NAME} Official Institutional Seal`}
                  data-testid="login-official-seal"
                  referrerPolicy="no-referrer"
                  className="w-full h-full object-contain rounded-full"
                />
              </div>
              <div className="space-y-2">
                <p className="text-[11px] font-semibold uppercase tracking-[0.14em] text-[#5EEAD4]">
                  {platform ? pt.tagline : t.tagline}
                </p>
                <h1 className="text-2xl font-semibold tracking-tight text-white leading-snug" style={{ textWrap: 'balance' }}>
                  {t.trustHeading}
                </h1>
                <p className="text-sm text-slate-300 leading-relaxed">
                  {t.trustSub}
                </p>
              </div>
            </div>

            <div className="border-t border-white/15 pt-5">
              <ul className="space-y-3">
                {t.trustPoints.map((point) => (
                  <li key={point} className="flex items-start gap-2.5 text-xs sm:text-sm text-slate-200 leading-snug">
                    <CheckCircle2 className="w-4 h-4 text-[#2DD4BF] shrink-0 mt-0.5" aria-hidden="true" />
                    <span>{point}</span>
                  </li>
                ))}
              </ul>
            </div>
          </div>

          <div className="relative z-10 pt-5 border-t border-white/15 space-y-2.5 text-xs sm:text-sm">
            {!platform && (
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="text-slate-300">{t.noAccount}</span>
                <a
                  href="/signup"
                  data-testid="login-signup-link"
                  onClick={(e) => {
                    if (onNavigatePublic) {
                      e.preventDefault();
                      onNavigatePublic('signup');
                    }
                  }}
                  className="font-semibold text-[#5EEAD4] hover:text-white hover:underline whitespace-nowrap"
                >
                  {t.signup}
                </a>
              </div>
            )}
            <div className="flex items-center justify-between gap-2">
              <span className="text-slate-400">
                {platform ? (lang === 'fr' ? 'Accès établissement' : 'Facility workspace') : (lang === 'fr' ? 'Accès opérateur' : 'Multi-tenant operator')}
              </span>
              <a
                href={platform ? '/login' : '/platform'}
                data-testid="login-switch-link"
                onClick={(e) => {
                  if (onNavigatePublic) {
                    e.preventDefault();
                    onNavigatePublic(platform ? 'login' : 'platform');
                  }
                }}
                className="font-medium text-slate-200 hover:text-white hover:underline whitespace-nowrap"
              >
                {platform ? pt.toHospital : pt.toPlatform}
              </a>
            </div>
          </div>
        </aside>

        {/* Right Classical Login Form */}
        <section aria-labelledby="staff-signin-title" className="lg:col-span-7 bg-white p-6 sm:p-9 lg:p-10 space-y-6">
          <div className="pb-5 border-b border-slate-200/80 flex items-center justify-between gap-4">
            <img
              src={BRAND_LOGO_HORIZONTAL}
              alt={`${BRAND_NAME} — Integrated Healthcare Information System`}
              data-testid="login-brand-logo"
              referrerPolicy="no-referrer"
              className="h-9 sm:h-11 w-auto max-w-[260px] object-contain"
            />
            <span className="hidden sm:inline-flex items-center gap-1.5 text-xs font-medium text-slate-500">
              <ShieldCheck className="w-4 h-4 text-[#008F8C]" aria-hidden="true" />
              <span>{lang === 'fr' ? 'Session chiffrée' : 'Encrypted Session'}</span>
            </span>
          </div>

          <div className="space-y-1">
            <h2 id="staff-signin-title" className="text-xl sm:text-2xl font-semibold tracking-tight text-[#10345F]">
              {t.staffTitle}
            </h2>
            <p className="text-sm text-slate-600 leading-relaxed">{t.staffBody}</p>
          </div>

          {errorMsg && (
            <div role="alert" className="p-3.5 bg-red-50 border border-red-200 rounded-xl text-red-800 text-sm flex items-start gap-2.5">
              <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
              <span>{errorMsg}</span>
            </div>
          )}

          {localSignInOn && (
          <form onSubmit={handleClassicalSubmit} className="space-y-4" noValidate>
            <div className="space-y-1.5">
              <label htmlFor="login-email" className="block text-sm font-medium text-slate-800">
                {t.emailLabel}
              </label>
              <div className="relative">
                <Mail className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" aria-hidden="true" />
                <input
                  id="login-email"
                  name="email"
                  type="email"
                  autoComplete="username"
                  required
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder={t.emailPlaceholder}
                  className="w-full min-h-11 pl-10 pr-3.5 rounded-xl border border-slate-300 bg-white text-sm text-slate-900 placeholder:text-slate-400 focus:outline-none focus:ring-2 focus:ring-[#10345F]/20 focus:border-[#10345F] transition-colors"
                />
              </div>
            </div>

            <div className="space-y-1.5">
              <div className="flex items-center justify-between gap-2">
                <label htmlFor="login-password" className="block text-sm font-medium text-slate-800">
                  {t.passwordLabel}
                </label>
                <button
                  type="button"
                  onClick={() => setShowForgotInfo((prev) => !prev)}
                  className="text-xs font-medium text-[#10345F] hover:text-[#008F8C] hover:underline cursor-pointer"
                >
                  {t.forgotPassword}
                </button>
              </div>
              <div className="relative">
                <Lock className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" aria-hidden="true" />
                <input
                  id="login-password"
                  name="password"
                  type={showPassword ? 'text' : 'password'}
                  autoComplete="current-password"
                  required
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder={t.passwordPlaceholder}
                  className="w-full min-h-11 pl-10 pr-11 rounded-xl border border-slate-300 bg-white text-sm text-slate-900 placeholder:text-slate-400 focus:outline-none focus:ring-2 focus:ring-[#10345F]/20 focus:border-[#10345F] transition-colors"
                />
                <button
                  type="button"
                  onClick={() => setShowPassword((prev) => !prev)}
                  aria-label={showPassword ? 'Hide password' : 'Show password'}
                  className="absolute right-2.5 top-1/2 -translate-y-1/2 w-8 h-8 rounded-lg text-slate-500 hover:text-slate-800 hover:bg-slate-100 flex items-center justify-center cursor-pointer transition-colors"
                >
                  {showPassword ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                </button>
              </div>
            </div>

            {showForgotInfo && (
              <div className="p-3 rounded-xl bg-slate-50 border border-slate-200 text-xs sm:text-sm text-[#10345F] flex items-start gap-2">
                <Info className="w-4 h-4 text-[#008F8C] shrink-0 mt-0.5" aria-hidden="true" />
                <span>{t.forgotHint}</span>
              </div>
            )}

            <div className="flex items-center justify-between gap-3">
              <label className="inline-flex items-center gap-2 text-sm text-slate-700 cursor-pointer select-none">
                <input
                  type="checkbox"
                  checked={rememberMe}
                  onChange={(e) => setRememberMe(e.target.checked)}
                  className="w-4 h-4 rounded border-slate-300 text-[#10345F] focus:ring-[#10345F]"
                />
                <span>{t.rememberMe}</span>
              </label>
            </div>

            <button
              type="submit"
              disabled={busy !== null}
              data-testid="classical-signin-btn"
              className="w-full min-h-11 px-4 rounded-xl bg-[#10345F] hover:bg-[#0B2545] text-white text-sm font-semibold transition-colors cursor-pointer flex items-center justify-center gap-2 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#10345F] disabled:opacity-50"
            >
              <span>{t.signInBtn}</span>
              <ArrowRight className="w-4 h-4" aria-hidden="true" />
            </button>
          </form>
          )}

          {hasEnterpriseSso && (
            <div className="space-y-3 pt-2">
              <div className="relative flex items-center">
                <div className="flex-1 border-t border-slate-200" />
                <span className="px-3 text-xs font-medium text-slate-500">{t.ssoDivider}</span>
                <div className="flex-1 border-t border-slate-200" />
              </div>

              <div className="space-y-2.5">
                {kcOn && (
                  <>
                    <button
                      type="button"
                      data-testid="keycloak-signin-btn"
                      aria-label={kcT.keycloakSignIn}
                      onClick={() => void loginWithKeycloak()}
                      className={secondaryBtn}
                    >
                      <ShieldCheck className="w-4 h-4 text-[#10345F]" aria-hidden="true" />
                      <span>{t.keycloakBtn}</span>
                    </button>
                    {keycloakError && (
                      <p role="alert" data-testid="keycloak-error" className="text-sm text-red-700">
                        {kcT.keycloakSignInFailed}
                      </p>
                    )}
                  </>
                )}

                {isBiometricAvailable && (
                  <button type="button" onClick={handleBiometricLogin} disabled={busy !== null} className={secondaryBtn}>
                    <Fingerprint className="w-4 h-4 text-[#008F8C]" aria-hidden="true" />
                    <span>{t.biometric}</span>
                  </button>
                )}

                {googleOn && (
                  <button type="button" data-testid="google-signin-btn" onClick={handleGoogleLogin} disabled={busy !== null} className={secondaryBtn}>
                    <ShieldCheck className="w-4 h-4 text-[#10345F]" aria-hidden="true" />
                    <span>{busy === 'google' ? t.googleBusy : t.google}</span>
                  </button>
                )}
              </div>
            </div>
          )}
        </section>
      </div>

      {/* Collapsible Interactive Role Demo Explorer Drawer */}
      {demoOn && (
      <section aria-labelledby="demo-drawer-title" className="rounded-2xl border border-slate-200/90 bg-white shadow-2xs overflow-hidden">
        <button
          type="button"
          id="demo-drawer-title"
          data-testid="demo-drawer-toggle"
          aria-expanded={demoExpanded}
          onClick={() => setDemoExpanded((prev) => !prev)}
          className="w-full px-6 py-4 text-left flex items-center justify-between gap-4 hover:bg-slate-50/80 transition-colors cursor-pointer"
        >
          <div className="min-w-0">
            <div className="text-sm sm:text-base font-semibold text-[#10345F]">
              {t.demoToggleTitle}
            </div>
            <div className="text-xs sm:text-sm text-slate-600 mt-0.5">
              {t.demoToggleSub}
            </div>
          </div>
          <span className="w-9 h-9 shrink-0 rounded-xl bg-[#10345F]/8 text-[#10345F] flex items-center justify-center">
            {demoExpanded ? <ChevronUp className="w-5 h-5" /> : <ChevronDown className="w-5 h-5" />}
          </span>
        </button>

            {demoExpanded && (
              <div className="px-6 pb-6 pt-2 border-t border-slate-200/80 space-y-5">
                {groups.map((group) => (
                  <div key={group.key} className="space-y-2">
                    {!platform && (
                      <h3 className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                        {t[group.key]}
                      </h3>
                    )}
                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                      {group.roles.map((entry) => {
                        const Icon = entry.icon;
                        return (
                          <button
                            key={`${entry.role}-${entry.facilityType ?? ''}`}
                            type="button"
                            data-testid={entry.facilityType ? `demo-facility-${entry.facilityType}` : `demo-role-${entry.role}`}
                            onClick={() => enterDemo(entry)}
                            className="group min-h-14 px-3 py-2.5 rounded-xl border border-slate-200/90 bg-white/75 text-left hover:border-[#1d4f91] hover:bg-white focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#1d4f91] transition-colors cursor-pointer flex items-center gap-3"
                          >
                            <span
                              aria-hidden="true"
                              className="w-9 h-9 shrink-0 rounded-lg bg-[#1d4f91]/10 text-[#1d4f91] group-hover:bg-[#1d4f91] group-hover:text-white flex items-center justify-center transition-colors"
                            >
                              <Icon className="w-4 h-4" />
                            </span>
                            <span className="min-w-0">
                              <span className="block text-sm font-semibold text-slate-900 truncate">
                                {entry.label[lang]}
                              </span>
                              <span className="block text-xs text-slate-500 truncate">
                                {entry.name}
                              </span>
                            </span>
                          </button>
                        );
                      })}
                    </div>
                  </div>
                ))}

                <p className="text-xs text-slate-500 border-t border-slate-200/80 pt-3">
                  {t.demoNote}
                </p>
              </div>
            )}
          </section>
      )}
    </main>
  );

  if (embeddedInPublicShell) {
    return mainContent;
  }

  return (
    <div className="min-h-screen app-bg text-slate-900 flex flex-col">
      <header className="app-header">
        <div className="mx-auto max-w-6xl px-4 sm:px-6 h-16 flex items-center justify-between gap-4">
          <div className="flex items-center gap-2.5 min-w-0">
            <img
              src={BRAND_LOGO_HORIZONTAL}
              alt={`${BRAND_NAME} Integrated Healthcare Information System`}
              referrerPolicy="no-referrer"
              className="h-9 w-auto object-contain"
            />
          </div>
          <div role="group" aria-label="Language" className="flex items-center rounded-lg border border-slate-300 overflow-hidden text-xs shrink-0">
            {LANGS.map((code) => (
              <button
                key={code}
                type="button"
                onClick={() => onLanguageChange(code)}
                aria-pressed={lang === code}
                className={`px-2.5 h-8 font-semibold transition-colors cursor-pointer ${
                  lang === code ? 'bg-[#1d4f91] text-white' : 'bg-white text-slate-600 hover:bg-slate-50'
                }`}
              >
                {code.toUpperCase()}
              </button>
            ))}
          </div>
        </div>
      </header>

      {mainContent}

      <footer className="glass-bar border-t">
        <div className="mx-auto max-w-6xl px-4 sm:px-6 py-4 text-sm text-slate-500 flex flex-wrap items-center justify-between gap-2">
          <span>{t.footer}</span>
          <a href={platform || signup ? '/login' : '/platform'} className="font-medium text-[#1d4f91] hover:underline">
            {platform || signup ? pt.toHospital : pt.toPlatform}
          </a>
        </div>
      </footer>
    </div>
  );
};
