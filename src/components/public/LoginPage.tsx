/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Public Login Page (/login & /platform) — Clean, responsive blue-and-glass authentication
 * experience with email/password inputs, Enterprise SSO options (Keycloak OIDC, WebAuthn biometrics,
 * Google SSO), and a collapsible 14-role interactive demo drawer.
 * Developed by Opes Health Systems.
 */
import React, { useEffect, useState } from 'react';
import {
  AlertCircle,
  ArrowRight,
  Banknote,
  Building2,
  Calculator,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Eye,
  EyeOff,
  Fingerprint,
  FlaskConical,
  Globe2,
  HeartPulse,
  Hospital,
  Info,
  KeyRound,
  Lock,
  Mail,
  Microscope,
  Network,
  Pill,
  ScanLine,
  ShieldCheck,
  Stethoscope,
  UserRound,
  Users,
  type LucideIcon,
} from 'lucide-react';
import type { AppRole, FacilityType, Language, UserAccount } from '../../types/index';
import type { PublicRoute } from './PublicShell';
import { INITIAL_USERS } from '../../db/offlineSqlEngine';
import { getApiAuthMode } from '../../api/idTokenProvider';
import { keycloakConfigFromEnv } from '../../api/keycloakAuth';
import { firebaseEnabled } from '../../lib/firebaseConfig';
import { translations } from '../../i18n/translations';
import { useAuth } from '../../context/AuthContext';
import { liveDemoAccountFor, isDemoSeedEnabled, liveDemoLoginsEnabled, isLiveDemoSession, beginLiveDemoSession, takePendingDemoEntry } from '../../db/demoMode';
import {
  BRAND_EMBLEM_WHITE,
  BRAND_LOGO_HORIZONTAL,
  BRAND_NAME,
  BRAND_SEAL,
  DEVELOPED_BY,
} from '../../brand';

export interface LoginPageProps {
  language: Language;
  onLoginSuccess: (user: UserAccount) => void;
  onNavigate: (route: PublicRoute) => void;
  variant?: 'hospital' | 'platform';
}

type Lang3 = 'en' | 'fr' | 'es';

interface DemoRoleEntry {
  role: AppRole;
  icon: LucideIcon;
  name: string;
  label: Record<Lang3, string>;
  facilityType?: FacilityType;
  facilityName?: string;
}

const DEMO_GROUPS: Array<{
  key: 'care' | 'office' | 'facilities' | 'specialized';
  title: Record<Lang3, string>;
  roles: DemoRoleEntry[];
}> = [
  {
    key: 'care',
    title: {
      en: 'Clinical Care & Diagnostics',
      fr: 'Soins cliniques et diagnostics',
      es: 'Atención clínica y diagnóstico',
    },
    roles: [
      { role: 'triage_nurse', icon: HeartPulse, name: 'Chidi Mockridge', label: { en: 'Triage Nurse', fr: 'Infirmier de triage', es: 'Enfermería de triaje' } },
      { role: 'clinician', icon: Stethoscope, name: 'Dr. Kwame Mensah', label: { en: 'Clinician / Doctor', fr: 'Médecin clinicien', es: 'Médico clínico' } },
      { role: 'lab_technician', icon: FlaskConical, name: 'Emeka Dummett', label: { en: 'Lab Technician', fr: 'Technicien de laboratoire', es: 'Técnico de laboratorio' } },
      { role: 'radiographer', icon: ScanLine, name: 'Fatou Placeholder', label: { en: 'Radiographer', fr: 'Radiographe', es: 'Radiógrafo' } },
      { role: 'pharmacist', icon: Pill, name: 'Delphine Fakenham', label: { en: 'Pharmacist', fr: 'Pharmacien', es: 'Farmacéutico' } },
    ],
  },
  {
    key: 'office',
    title: {
      en: 'Front Desk, Revenue & Payroll',
      fr: 'Accueil, finances et paie',
      es: 'Recepción, finanzas y nómina',
    },
    roles: [
      { role: 'cashier', icon: Banknote, name: 'Gideon Trialson', label: { en: 'Cashier', fr: 'Caissier', es: 'Cajero' } },
      { role: 'accountant', icon: Calculator, name: 'Hawa Specimen', label: { en: 'OHADA Accountant', fr: 'Comptable OHADA', es: 'Contador OHADA' } },
      { role: 'hr_payroll', icon: Users, name: 'Idris Exampleton', label: { en: 'HR & CNPS Payroll', fr: 'RH et paie CNPS', es: 'RR. HH. y nómina' } },
    ],
  },
  {
    key: 'facilities',
    title: {
      en: 'Facility Administration (All 6 Facility Plans)',
      fr: 'Administration d’établissement (6 types)',
      es: 'Administración de centros (6 tipos)',
    },
    roles: [
      { role: 'admin', icon: Hospital, name: 'Dr. André Mballa', label: { en: 'Hospital Admin', fr: 'Admin Hôpital', es: 'Admin Hospital' } },
      { role: 'admin', facilityType: 'clinic', facilityName: 'Clinique Sainte-Marie (demo)', icon: Stethoscope, name: 'Dr. Nadine Etoa', label: { en: 'Clinic Admin', fr: 'Admin Clinique', es: 'Admin Clínica' } },
      { role: 'admin', facilityType: 'health_centre', facilityName: 'Centre de Santé Biyem-Assi (demo)', icon: Building2, name: 'Samuel Nkoa', label: { en: 'Health Centre Admin', fr: 'Admin Centre de Santé', es: 'Admin Centro de Salud' } },
      { role: 'admin', facilityType: 'pharmacy', facilityName: 'Pharmacie du Marché (demo)', icon: Pill, name: 'Joséphine Sampleton', label: { en: 'Pharmacy Owner', fr: 'Titulaire Pharmacie', es: 'Titular Farmacia' } },
      { role: 'admin', facilityType: 'imaging_centre', facilityName: 'Centre d’Imagerie Akwa (demo)', icon: ScanLine, name: 'Dr. Paul Exemplar', label: { en: 'Imaging Centre Admin', fr: 'Admin Imagerie', es: 'Admin Imágenes' } },
      { role: 'admin', facilityType: 'laboratory', facilityName: 'Laboratoire Bastos (demo)', icon: FlaskConical, name: 'Aïcha Mockwell', label: { en: 'Laboratory Admin', fr: 'Admin Laboratoire', es: 'Admin Laboratorio' } },
    ],
  },
  {
    key: 'specialized',
    title: {
      en: 'Research, Interoperability & Patient Portal',
      fr: 'Recherche, FHIR et portail patient',
      es: 'Investigación, FHIR y portal paciente',
    },
    roles: [
      { role: 'research_officer', icon: Microscope, name: 'Dr. Claire Ondoua', label: { en: 'Research Officer', fr: 'Chargé de recherche', es: 'Oficial de investigación' } },
      { role: 'fhir_partner', icon: Network, name: 'InterOp Gateway Partner', label: { en: 'FHIR Partner', fr: 'Partenaire FHIR', es: 'Socio FHIR' } },
      { role: 'patient', icon: UserRound, name: 'Maria Elena Santos', label: { en: 'Patient Portal', fr: 'Portail patient', es: 'Portal del paciente' } },
    ],
  },
];

const PLATFORM_ENTRY: DemoRoleEntry = {
  role: 'saas_admin',
  icon: Globe2,
  name: 'Prof. Diane Ngono',
  label: {
    en: 'Platform Operator Console',
    fr: 'Console opérateur plateforme',
    es: 'Consola de operador de plataforma',
  },
};

function buildDemoAccount(entry: DemoRoleEntry): UserAccount {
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

export const LoginPage: React.FC<LoginPageProps> = ({
  language,
  onLoginSuccess,
  onNavigate,
  variant = 'hospital',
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

  const lang: Lang3 = language === 'fr' || language === 'es' ? language : 'en';
  const fr = lang === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);
  const platform = variant === 'platform';

  // Keycloak is the real sign-in; the local form only checks the browser sample directory, so sandbox builds only.
  const localSignInOn = getApiAuthMode() !== 'keycloak' && isDemoSeedEnabled();
  const kcOn = getApiAuthMode() === 'keycloak' && !!keycloakConfigFromEnv();
  const googleOn = firebaseEnabled();
  const kcT = translations[fr ? 'fr' : 'en'];

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [rememberMe, setRememberMe] = useState(true);
  const [showForgotInfo, setShowForgotInfo] = useState(false);
  const [ssoNotice, setSsoNotice] = useState<string | null>(null);
  // One-click demo profiles are sample data in this browser only: never offered when Keycloak or a real tenant is configured.
  const demoOn = (isDemoSeedEnabled() && getApiAuthMode() !== 'keycloak') || liveDemoLoginsEnabled();
  const [demoExpanded, setDemoExpanded] = useState(true);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [busy, setBusy] = useState<'password' | 'google' | 'biometric' | null>(null);

  const handleClassicalSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg(null);
    setSsoNotice(null);
    const trimmedEmail = email.trim();
    if (!trimmedEmail || !password) {
      setErrorMsg(
        tr(
          'Please enter both your work email and password.',
          'Veuillez saisir votre adresse e-mail professionnelle et votre mot de passe.',
        ),
      );
      return;
    }
    setBusy('password');
    const res = login(trimmedEmail, password, rememberMe);
    setBusy(null);
    if (res.success && res.user) {
      onLoginSuccess(res.user);
    } else {
      setErrorMsg(
        res.error ||
          tr(
            'Invalid email or password. Use a registered facility account or open the Role Demo Drawer below.',
            'E-mail ou mot de passe incorrect. Utilisez un compte enregistré ou ouvrez le tiroir de démo par rôle ci-dessous.',
          ),
      );
    }
  };

  const handleKeycloakClick = () => {
    setErrorMsg(null);
    setSsoNotice(null);
    if (kcOn) {
      void loginWithKeycloak();
      return;
    }
    setSsoNotice(
      tr(
        'Enterprise Keycloak OIDC SSO activates automatically when your facility domain is linked to our managed cloud identity provider. Use your work email above or test any workspace in the Role Demo Drawer below.',
        'Le SSO Keycloak OIDC s’active automatiquement dès que votre établissement est rattaché à notre annuaire cloud géré. Connectez-vous par e-mail ou testez la démo par rôle ci-dessous.',
      ),
    );
  };

  const handleBiometricClick = async () => {
    setErrorMsg(null);
    setSsoNotice(null);
    if (!isBiometricAvailable) {
      setSsoNotice(
        tr(
          'Biometric Passkey (Face ID / Touch ID / Windows Hello) is available on supported devices once enrolled inside your profile settings.',
          'La connexion biométrique (Face ID / Touch ID) est disponible sur appareil compatible après activation dans votre profil.',
        ),
      );
      return;
    }
    setBusy('biometric');
    const res = await loginWithBiometrics();
    setBusy(null);
    if (res.success && res.user) onLoginSuccess(res.user);
    else if (res.error) setErrorMsg(res.error);
  };

  const handleGoogleClick = async () => {
    setErrorMsg(null);
    setSsoNotice(null);
    setBusy('google');
    const res = await loginWithGoogle();
    setBusy(null);
    if (res.success && res.user) onLoginSuccess(res.user);
    else if (res.error) setErrorMsg(res.error);
  };

  const demoKey = (entry: DemoRoleEntry) => `${entry.role}|${entry.facilityType ?? ''}|${entry.name}`;
  const enterDemo = (entry: DemoRoleEntry) => {
    if (!demoOn) return;
    // Live site with server test accounts (VITE_DEMO_ACCOUNT_PREFIX, e.g. "test."): the role button signs in to that role's REAL
    // test account on the server (Keycloak, username prefilled; the password is typed on the secure page), so the live data is used.
    const serverAccount = liveDemoAccountFor(entry.role);
    if (kcOn && serverAccount) { setErrorMsg(null); void loginWithKeycloak(serverAccount); return; }
    // Otherwise: switch this tab into the offline demo sandbox first (reload), then open the chosen role.
    if (liveDemoLoginsEnabled() && !isLiveDemoSession()) { beginLiveDemoSession(demoKey(entry), window.location.pathname); return; }
    const user = buildDemoAccount(entry);
    updateCurrentUser(user);
    onLoginSuccess(user);
  };

  const groups = platform
    ? [
        {
          key: 'specialized' as const,
          title: { en: 'Platform Governance', fr: 'Gouvernance plateforme', es: 'Gobernanza' },
          roles: [PLATFORM_ENTRY],
        },
      ]
    : DEMO_GROUPS;

  // After the reload into a live demo session, open the demo role that was chosen.
  useEffect(() => {
    if (!isLiveDemoSession()) return;
    const key = takePendingDemoEntry();
    if (!key) return;
    const entry = groups.flatMap((g) => g.roles).find((e) => demoKey(e) === key);
    if (entry) enterDemo(entry);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const secondaryBtn =
    'w-full min-h-11 px-4 rounded-xl border border-slate-300 bg-white text-slate-900 text-sm font-medium ' +
    'hover:bg-slate-50 hover:border-[#10345F]/50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#10345F] ' +
    'transition-colors cursor-pointer flex items-center justify-center gap-2 whitespace-nowrap disabled:opacity-50';

  return (
    <div
      data-testid={platform ? 'page-platform-login' : 'page-login'}
      className="w-full bg-[#F8FAFC] border-b border-slate-200/70"
    >
      <div className="mx-auto w-full max-w-5xl px-4 sm:px-6 lg:px-8 py-8 sm:py-12 lg:py-14 space-y-5">
      {/* Unified Clinical Portal Split Card */}
      <div className="grid grid-cols-1 lg:grid-cols-12 items-stretch rounded-2xl border border-slate-200/90 bg-white shadow-sm overflow-hidden">
        {/* Left Institutional Authority Panel (Deep Clinical Navy + Official Seal) */}
        <aside className="lg:col-span-5 relative overflow-hidden bg-[#0B2545] text-white p-7 sm:p-9 flex flex-col justify-between gap-8">
          {/* Subtle Architectural Emblem Watermark Backdrop */}
          <img
            src={BRAND_EMBLEM_WHITE}
            alt=""
            aria-hidden="true"
            data-testid="login-emblem-watermark"
            referrerPolicy="no-referrer"
            className="pointer-events-none select-none absolute -right-20 -bottom-20 w-80 h-80 object-contain opacity-[0.07]"
          />

          <div className="relative z-10 space-y-6">
            {/* Official Medicabria Institutional Seal */}
            <div className="flex flex-col items-center lg:items-start text-center lg:text-left gap-4">
              <div className="w-32 h-32 sm:w-36 sm:h-36 rounded-full bg-white p-2 shadow-md ring-2 ring-white/25 shrink-0">
                <img
                  src={BRAND_SEAL}
                  alt={`${BRAND_NAME} Integrated Health Information System Official Seal`}
                  data-testid="login-official-seal"
                  referrerPolicy="no-referrer"
                  className="w-full h-full object-contain rounded-full"
                />
              </div>

              <div className="space-y-2">
                <p className="text-xs font-semibold text-[#5EEAD4]">
                  {platform
                    ? tr('Platform Control Plane · IHIS', 'Console Plateforme · SIHS')
                    : tr('Integrated Health Information System', 'Système d’Information Hospitalier Intégré')}
                </p>
                <h1
                  className="text-2xl font-semibold tracking-tight text-white leading-snug"
                  style={{ textWrap: 'balance' }}
                >
                  {platform
                    ? tr('Multi-tenant operator sign in', 'Connexion opérateur multi-établissements')
                    : tr('Authorized clinical & facility access', 'Accès clinique et hospitalier sécurisé')}
                </h1>
                <p className="text-sm text-slate-300 leading-relaxed">
                  {platform
                    ? tr(
                        'Restricted to Opes Health Systems platform administrators managing cloud tenants, trials, and compliance oversight.',
                        'Réservée aux administrateurs Opes Health Systems supervisant les établissements cloud et les essais.',
                      )
                    : tr(
                        'Clinical EHR, laboratory, imaging, pharmacy, and OHADA revenue operations on managed cloud or on-premise infrastructure with offline continuity.',
                        'Dossier patient informatisé, laboratoire, imagerie, pharmacie et facturation OHADA avec continuité hors ligne.',
                      )}
                </p>
              </div>
            </div>

            <div className="border-t border-white/15 pt-5">
              <ul className="space-y-3">
                {[
                  tr(
                    'Encrypted daily backups & point-in-time recovery',
                    'Sauvegardes chiffrées quotidiennes et restauration ponctuelle',
                  ),
                  tr(
                    'Strict tenant isolation via PostgreSQL Row-Level Security',
                    'Isolation stricte par établissement (PostgreSQL RLS)',
                  ),
                  tr(
                    'Keycloak OIDC SSO, passkey MFA & immutable audit trails',
                    'SSO Keycloak OIDC, MFA biométrique et piste d’audit immuable',
                  ),
                ].map((point) => (
                  <li key={point} className="flex items-start gap-2.5 text-xs sm:text-sm text-slate-200 leading-snug">
                    <CheckCircle2 className="w-4 h-4 text-[#5EEAD4] shrink-0 mt-0.5" aria-hidden="true" />
                    <span>{point}</span>
                  </li>
                ))}
              </ul>
            </div>
          </div>

          {/* Institutional Links Footer */}
          <div className="relative z-10 pt-5 border-t border-white/15 space-y-2.5 text-xs sm:text-sm">
            {!platform && (
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="text-slate-300">{tr('New healthcare facility?', 'Nouvel établissement ?')}</span>
                <button
                  type="button"
                  data-testid="login-signup-link"
                  onClick={() => onNavigate('signup')}
                  className="font-semibold text-[#5EEAD4] hover:text-white hover:underline whitespace-nowrap cursor-pointer transition-colors"
                >
                  {tr('Start 90-Day Cloud Trial', 'Démarrer l’essai 90 jours')}
                </button>
              </div>
            )}
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-slate-400">
                {tr('In-house hospital server?', 'Serveur installé sur site ?')}
              </span>
              <button
                type="button"
                onClick={() => onNavigate('on_premise')}
                className="font-medium text-slate-200 hover:text-white hover:underline whitespace-nowrap cursor-pointer transition-colors"
              >
                {tr('On-Premise Licence', 'Licence sur site')}
              </button>
            </div>
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-slate-400">
                {platform
                  ? tr('Facility staff portal', 'Portail établissement')
                  : tr('Platform operations', 'Administration plateforme')}
              </span>
              <button
                type="button"
                data-testid="login-switch-link"
                onClick={() => onNavigate(platform ? 'login' : 'platform')}
                className="font-medium text-slate-200 hover:text-white hover:underline whitespace-nowrap cursor-pointer transition-colors"
              >
                {platform
                  ? tr('Facility staff sign in', 'Connexion personnel établissement')
                  : tr('Platform operator console', 'Console opérateur plateforme')}
              </button>
            </div>
          </div>
        </aside>

        {/* Right Authentication Surface (Crisp Clinical White Card) */}
        <section
          aria-labelledby="login-page-heading"
          className="lg:col-span-7 bg-white p-6 sm:p-9 lg:p-10 flex flex-col justify-between gap-6"
        >
          <div className="space-y-6">
            {/* Official Horizontal Brand Lockup */}
            <div className="pb-5 border-b border-slate-200/80 flex items-center justify-between gap-4">
              <img
                src={BRAND_LOGO_HORIZONTAL}
                alt={`${BRAND_NAME} — Integrated Healthcare Information System`}
                data-testid="login-brand-logo"
                referrerPolicy="no-referrer"
                className="h-9 sm:h-11 w-auto max-w-[260px] object-contain"
              />
              <span className="hidden sm:inline-flex items-center gap-1.5 text-xs font-medium text-slate-500">
                <ShieldCheck className="w-4 h-4 text-[#008A6E]" aria-hidden="true" />
                <span>{tr('Encrypted Session', 'Session chiffrée')}</span>
              </span>
            </div>

            <div className="space-y-1">
              <h2 id="login-page-heading" className="text-xl sm:text-2xl font-semibold tracking-tight text-[#10345F]">
                {platform
                  ? tr('Platform operator sign in', 'Connexion opérateur plateforme')
                  : tr('Sign in to your facility account', 'Connectez-vous à votre établissement')}
              </h2>
              <p className="text-sm text-slate-600 leading-relaxed">
                {tr(
                  'Enter your institutional work email and password, or authenticate via your facility’s identity provider.',
                  'Saisissez votre e-mail professionnel et votre mot de passe, ou authentifiez-vous via le SSO de votre établissement.',
                )}
              </p>
            </div>

            {errorMsg && (
              <div
                role="alert"
                className="p-3.5 bg-red-50 border border-red-200 rounded-xl text-red-800 text-sm flex items-start gap-2.5"
              >
                <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
                <span>{errorMsg}</span>
              </div>
            )}

            {ssoNotice && (
              <div
                role="status"
                className="p-3.5 bg-slate-50 border border-slate-200 rounded-xl text-[#10345F] text-sm flex items-start gap-2.5"
              >
                <Info className="w-4 h-4 text-[#008A6E] shrink-0 mt-0.5" aria-hidden="true" />
                <span>{ssoNotice}</span>
              </div>
            )}

            {localSignInOn && (
            <form onSubmit={handleClassicalSubmit} className="space-y-4" noValidate>
              <div className="space-y-1.5">
                <label htmlFor="public-login-email" className="block text-sm font-medium text-slate-800">
                  {tr('Work email', 'Adresse e-mail professionnelle')}
                </label>
                <div className="relative">
                  <Mail
                    className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none"
                    aria-hidden="true"
                  />
                  <input
                    id="public-login-email"
                    name="email"
                    type="email"
                    autoComplete="username"
                    required
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    placeholder={tr('clinician@hospital.org', 'medecin@hopital.org')}
                    className="w-full min-h-11 pl-10 pr-3.5 rounded-xl border border-slate-300 bg-white text-sm text-slate-900 placeholder:text-slate-400 focus:outline-none focus:ring-2 focus:ring-[#10345F]/20 focus:border-[#10345F] transition-colors"
                  />
                </div>
              </div>

              <div className="space-y-1.5">
                <div className="flex items-center justify-between gap-2">
                  <label htmlFor="public-login-password" className="block text-sm font-medium text-slate-800">
                    {tr('Password', 'Mot de passe')}
                  </label>
                  <button
                    type="button"
                    onClick={() => setShowForgotInfo((prev) => !prev)}
                    className="text-xs font-medium text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer transition-colors"
                  >
                    {tr('Forgot password?', 'Mot de passe oublié ?')}
                  </button>
                </div>
                <div className="relative">
                  <Lock
                    className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none"
                    aria-hidden="true"
                  />
                  <input
                    id="public-login-password"
                    name="password"
                    type={showPassword ? 'text' : 'password'}
                    autoComplete="current-password"
                    required
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    placeholder={tr('Enter your password', 'Saisissez votre mot de passe')}
                    className="w-full min-h-11 pl-10 pr-11 rounded-xl border border-slate-300 bg-white text-sm text-slate-900 placeholder:text-slate-400 focus:outline-none focus:ring-2 focus:ring-[#10345F]/20 focus:border-[#10345F] transition-colors"
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword((prev) => !prev)}
                    aria-label={showPassword ? tr('Hide password', 'Masquer') : tr('Show password', 'Afficher')}
                    className="absolute right-2.5 top-1/2 -translate-y-1/2 w-8 h-8 rounded-lg text-slate-500 hover:text-slate-800 hover:bg-slate-100 flex items-center justify-center cursor-pointer transition-colors"
                  >
                    {showPassword ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                  </button>
                </div>
              </div>

              {showForgotInfo && (
                <div className="p-3 rounded-xl bg-slate-50 border border-slate-200 text-xs sm:text-sm text-[#10345F] flex items-start gap-2">
                  <Info className="w-4 h-4 text-[#008A6E] shrink-0 mt-0.5" aria-hidden="true" />
                  <span>
                    {tr(
                      'Contact your Facility Administrator to trigger a password reset, or use your hospital’s Keycloak SSO recovery link.',
                      'Contactez votre administrateur d’établissement pour réinitialiser votre mot de passe, ou utilisez la récupération Keycloak SSO.',
                    )}
                  </span>
                </div>
              )}

              <label className="inline-flex items-center gap-2 text-sm text-slate-700 cursor-pointer select-none">
                <input
                  type="checkbox"
                  checked={rememberMe}
                  onChange={(e) => setRememberMe(e.target.checked)}
                  className="w-4 h-4 rounded border-slate-300 text-[#10345F] focus:ring-[#10345F]"
                />
                <span>{tr('Keep me signed in on this workstation', 'Rester connecté sur ce poste')}</span>
              </label>

              <button
                type="submit"
                disabled={busy !== null}
                data-testid="classical-signin-btn"
                className="w-full min-h-11 px-4 rounded-xl bg-[#10345F] hover:bg-[#0B2545] text-white text-sm font-semibold transition-colors cursor-pointer flex items-center justify-center gap-2 whitespace-nowrap focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#10345F] disabled:opacity-50"
              >
                <span>{tr('Sign In', 'Se connecter')}</span>
                <ArrowRight className="w-4 h-4" aria-hidden="true" />
              </button>
            </form>
            )}

            {kcOn && !localSignInOn && (
            <form
              data-testid="kc-signin-form"
              onSubmit={(e) => { e.preventDefault(); setErrorMsg(null); setSsoNotice(null); void loginWithKeycloak(email); }}
              className="space-y-4"
              noValidate
            >
              <div className="space-y-1.5">
                <label htmlFor="kc-login-email" className="block text-sm font-medium text-slate-800">
                  {tr('Work email', 'Adresse e-mail professionnelle')}
                </label>
                <div className="relative">
                  <Mail className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" aria-hidden="true" />
                  <input
                    id="kc-login-email"
                    name="email"
                    type="email"
                    autoComplete="username"
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    placeholder="name@facility.cm"
                    className="w-full min-h-11 pl-10 pr-3.5 rounded-xl border border-slate-300 bg-white text-sm text-slate-900 focus:outline-none focus:ring-2 focus:ring-[#1d4f91]/40 focus:border-[#1d4f91]"
                  />
                </div>
              </div>
              <button
                type="submit"
                data-testid="kc-signin-submit"
                className="w-full min-h-11 px-4 rounded-xl bg-[#10345F] hover:bg-[#0B2545] text-white text-sm font-semibold flex items-center justify-center gap-2 cursor-pointer focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#1d4f91]"
              >
                <span>{tr('Sign In', 'Se connecter')}</span>
                <ArrowRight className="w-4 h-4" aria-hidden="true" />
              </button>
              <p className="text-xs text-slate-500 text-center">
                {tr('You will enter your password and verification code on the secure Medicabria sign-in page.', 'Vous saisirez votre mot de passe et votre code de vérification sur la page de connexion sécurisée Medicabria.')}
              </p>
            </form>
            )}

            {/* Enterprise SSO Options (sandbox only: in production the form above is the sign-in) */}
            <div className="space-y-3 pt-1">
              {!kcOn && (<>
              <div className="relative flex items-center">
                <div className="flex-1 border-t border-slate-200" />
                <span className="px-3 text-xs font-medium text-slate-500">
                  {tr('Or continue with Single Sign-On (SSO)', 'Ou continuer avec le SSO d’entreprise')}
                </span>
                <div className="flex-1 border-t border-slate-200" />
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                <button
                  type="button"
                  data-testid="keycloak-signin-btn"
                  aria-label={kcT.keycloakSignIn}
                  onClick={handleKeycloakClick}
                  className={secondaryBtn}
                >
                  <KeyRound className="w-4 h-4 text-[#10345F] shrink-0" aria-hidden="true" />
                  <span>{tr('Keycloak OIDC SSO', 'SSO Keycloak OIDC')}</span>
                </button>

                <button
                  type="button"
                  data-testid="biometric-signin-btn"
                  onClick={() => void handleBiometricClick()}
                  disabled={busy !== null}
                  className={secondaryBtn}
                >
                  <Fingerprint className="w-4 h-4 text-[#008A6E] shrink-0" aria-hidden="true" />
                  <span>{tr('Biometric Passkey', 'Biométrie / Passkey')}</span>
                </button>

                {googleOn && (
                  <button
                    type="button"
                    data-testid="google-signin-btn"
                    onClick={() => void handleGoogleClick()}
                    disabled={busy !== null}
                    className={`${secondaryBtn} sm:col-span-2`}
                  >
                    <ShieldCheck className="w-4 h-4 text-[#10345F] shrink-0" aria-hidden="true" />
                    <span>
                      {busy === 'google'
                        ? tr('Connecting…', 'Connexion…')
                        : tr('Continue with Google Workspace', 'Continuer avec Google Workspace')}
                    </span>
                  </button>
                )}
              </div>
              </>)}

              {keycloakError && (
                <p role="alert" data-testid="keycloak-error" className="text-sm text-red-700">
                  {kcT.keycloakSignInFailed}
                </p>
              )}
            </div>
          </div>

          <p className="pt-4 border-t border-slate-100 text-xs text-slate-500 flex flex-wrap items-center justify-between gap-2">
            <span>
              {tr(
                'Authorized personnel only. All sign-in activity is recorded for clinical audit.',
                'Personnel autorisé uniquement. Toute connexion est journalisée pour l’audit clinique.',
              )}
            </span>
            <span className="font-medium text-slate-600">{DEVELOPED_BY}</span>
          </p>
        </section>
      </div>

      {/* Collapsible Role-Demo Drawer */}
      {demoOn && (
      <section
        aria-labelledby="public-demo-drawer-title"
        className="rounded-2xl border border-slate-200/90 bg-white shadow-2xs overflow-hidden"
      >
        <button
          type="button"
          id="public-demo-drawer-title"
          data-testid="demo-drawer-toggle"
          aria-expanded={demoExpanded}
          onClick={() => setDemoExpanded((prev) => !prev)}
          className="w-full px-6 py-4 text-left flex items-center justify-between gap-4 hover:bg-slate-50/80 transition-colors cursor-pointer"
        >
          <div className="min-w-0">
            <div className="text-sm sm:text-base font-semibold text-[#10345F]">
              {platform
                ? tr('Open Platform Operator Demo', 'Ouvrir la démo console plateforme')
                : tr('Explore Interactive Role-Demo Drawer', 'Ouvrir le tiroir de démo interactive par rôle')}
            </div>
            <div className="text-xs sm:text-sm text-slate-600 mt-0.5">
              {platform
                ? tr(
                    'Inspect multi-facility subscriptions, cloud operations, and onboarding queue with sample data',
                    'Explorez les abonnements multi-établissements et le suivi cloud avec des données d’exemple',
                  )
                : tr(
                    'Instant 1-click access to all 14 clinical, finance, specialized, and facility-admin dashboards',
                    'Accès en 1 clic aux 14 tableaux de bord cliniques, financiers et d’administration',
                  )}
            </div>
          </div>
          <span className="w-9 h-9 shrink-0 rounded-xl bg-[#10345F]/8 text-[#10345F] flex items-center justify-center">
            {demoExpanded ? <ChevronUp className="w-5 h-5" /> : <ChevronDown className="w-5 h-5" />}
          </span>
        </button>

        {demoExpanded && (
          <div
            data-testid="demo-drawer-content"
            className="px-6 pb-6 pt-4 border-t border-slate-200/80 space-y-5 bg-slate-50/40"
          >
            {groups.map((group) => (
              <div key={group.key} className="space-y-2.5">
                <h3 className="text-xs font-semibold text-slate-600">
                  {group.title[lang]}
                </h3>
                <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2.5">
                  {group.roles.map((entry) => {
                    const Icon = entry.icon;
                    return (
                      <button
                        key={`${entry.role}-${entry.facilityType ?? ''}`}
                        type="button"
                        data-testid={
                          entry.facilityType ? `demo-facility-${entry.facilityType}` : `demo-role-${entry.role}`
                        }
                        onClick={() => enterDemo(entry)}
                        className="group min-h-14 px-3 py-2.5 rounded-xl border border-slate-200 bg-white text-left hover:border-[#10345F] hover:bg-white focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#10345F] transition-colors cursor-pointer flex items-center gap-3"
                      >
                        <span
                          aria-hidden="true"
                          className="w-9 h-9 shrink-0 rounded-lg bg-[#10345F]/8 text-[#10345F] group-hover:bg-[#10345F] group-hover:text-white flex items-center justify-center transition-colors"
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
              {tr(
                'Demo mode uses fictional clinical records stored locally in your browser. Zero real patient data is accessed.',
                'Le mode démo utilise des dossiers fictifs stockés localement dans votre navigateur. Aucune donnée patient réelle n’est utilisée.',
              )}
            </p>
          </div>
        )}
      </section>
      )}
      </div>
    </div>
  );
};
