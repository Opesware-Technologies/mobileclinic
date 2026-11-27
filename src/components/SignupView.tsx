/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * "Register your facility" (/signup, public, before sign-in):
 *   facility type → facility details → administrator → plan & review → confirmation.
 *   - Demo / offline: creates a 90-day trial tenant locally and opens its admin dashboard immediately.
 *   - Live Spring Boot VPS (when VITE_OPES_API_BASE_URL is configured): POSTs to /api/v1/public/signup-requests
 *     in PostgreSQL (rate-limited, honeypot-protected) and returns a tracking reference (MED-YYYY-XXXXXX).
 * Developed by Opes Health Systems
 */
import React, { useState } from 'react';
import {
  AlertCircle,
  ArrowLeft,
  ArrowRight,
  Building2,
  Check,
  CheckCircle2,
  FileBadge2,
  FlaskConical,
  Hospital,
  Mail,
  MapPin,
  Phone,
  Pill,
  ScanLine,
  Server,
  ShieldCheck,
  Stethoscope,
  UserRound,
  WifiOff,
  type LucideIcon,
} from 'lucide-react';
import type { FacilityType, UserAccount } from '../types/index.ts';
import type { PublicRoute } from './public/PublicShell';
import { FACILITY_TYPES, facilityTypeLabel } from '../platform/facilityTypes';
import { TRIAL_DAYS, TRIAL_MONTHS, fcfa, planForFacilityType, startingPriceXaf } from '../platform/pricing';
import {
  EMPTY_SIGNUP,
  SIGNUP_REGIONS,
  submitSignup,
  submitSignupToSpringBoot,
  validateSignupStep,
  type SignupForm,
  type SignupResult,
} from '../platform/signup';
import { apiBaseUrlFromEnv } from '../api/apiRuntime';
import {
  BRAND_EMBLEM_WHITE,
  BRAND_LOGO_HORIZONTAL,
  BRAND_NAME,
  BRAND_SEAL,
  DEVELOPED_BY,
} from '../brand';

const FR: Record<string, string> = {
  '90-Day Managed Cloud Trial': 'Essai Cloud Géré de 90 Jours',
  'Register your facility': 'Inscrire votre établissement',
  'Plans from {p} per month per facility. The first 3 months are free.': 'Formules à partir de {p} par mois et par établissement. Les 3 premiers mois sont gratuits.',
  'Full clinical EHR, laboratory, imaging, pharmacy, and OHADA billing with zero server setup and daily encrypted backups.':
    'DPI complet, laboratoire, imagerie, pharmacie et facturation OHADA sans serveur à installer, avec sauvegardes quotidiennes chiffrées.',
  'Facility type': 'Type d’établissement',
  'Facility details': 'Détails de l’établissement',
  'Administrator': 'Administrateur',
  'Plan & review': 'Formule et récapitulatif',
  'Plan': 'Formule',
  'Confirmation': 'Confirmation',
  'Step {n} of 4': 'Étape {n} sur 4',
  'Step {n} of 5': 'Étape {n} sur 5',
  'Select your facility category': 'Sélectionnez la catégorie de votre établissement',
  'Your clinical modules and monthly FCFA plan adjust automatically to match your care setting.':
    'Vos modules cliniques et votre tarif mensuel en FCFA s’adaptent automatiquement à votre structure.',
  'Enter facility registration details': 'Informations de l’établissement',
  'Used to configure your hospital tenant, regional reporting, and official clinical letterheads.':
    'Utilisées pour configurer votre espace sécurisé, les rapports régionaux et vos en-têtes cliniques.',
  'Assign the facility administrator': 'Désigner l’administrateur de l’établissement',
  'The administrator manages staff accounts and settings for the facility.': 'L’administrateur gère les comptes du personnel et les paramètres de l’établissement.',
  'Review plan & confirm registration': 'Vérifier la formule et confirmer l’inscription',
  'Verify your selected trial plan and facility information before activation.':
    'Vérifiez votre formule d’essai et les coordonnées de l’établissement avant activation.',
  'Facility name': 'Nom de l’établissement',
  'Region': 'Région',
  'Choose a region': 'Choisissez une région',
  'Town': 'Ville',
  'Phone': 'Téléphone',
  'Email': 'Adresse e-mail',
  'Licence number': 'Numéro d’autorisation',
  'Full name': 'Nom complet',
  'per month': 'par mois',
  '3 months free': '3 mois gratuits',
  'What is included': 'Ce qui est inclus',
  'Back': 'Retour',
  'Continue': 'Continuer',
  'Register': 'S’inscrire',
  'Submitting…': 'Envoi en cours…',
  'Then {p} per month after the free trial. No payment is taken during the trial.': 'Puis {p} par mois après l’essai gratuit. Aucun paiement pendant l’essai.',
  'Your facility is registered': 'Votre établissement est inscrit',
  'Free trial until {d}.': 'Essai gratuit jusqu’au {d}.',
  'Open my dashboard': 'Ouvrir mon tableau de bord',
  'This is a demo: the facility and its data stay in this browser.': 'Ceci est une démonstration : l’établissement et ses données restent dans ce navigateur.',
  'Thank you, our team will activate your account': 'Merci, notre équipe activera votre compte',
  'We will contact {e} to confirm the details and send the administrator’s sign-in.': 'Nous contacterons {e} pour confirmer les informations et envoyer l’accès de l’administrateur.',
  'Back to sign in': 'Retour à la connexion',
  'Review': 'Récapitulatif',
  'Edit': 'Modifier',
  'Already registered?': 'Déjà inscrit ?',
  'Sign in': 'Se connecter',
  'Already registered? Sign in': 'Déjà inscrit ? Se connecter',
  'Prefer an in-house server?': 'Serveur installé sur site ?',
  'On-Premise Licence': 'Licence sur site',
  'Encrypted onboarding': 'Inscription chiffrée',
  'Enter the facility name.': 'Saisissez le nom de l’établissement.',
  'Choose a region.': 'Choisissez une région.',
  'Enter the town.': 'Saisissez la ville.',
  'Enter a phone number.': 'Saisissez un numéro de téléphone.',
  'Enter a valid email address.': 'Saisissez une adresse e-mail valide.',
  'Enter the licence number.': 'Saisissez le numéro d’autorisation.',
  'Enter the administrator’s full name.': 'Saisissez le nom complet de l’administrateur.',
  'Reference code': 'Code de référence',
  'Selected trial plan': 'Formule d’essai sélectionnée',
  'Due today': 'Dû aujourd’hui',
  '0 FCFA (90-day full trial)': '0 FCFA (essai complet 90 jours)',
  'After trial': 'Après l’essai',
  'No credit card required during trial': 'Aucune carte requise pendant l’essai',
  'Managed cloud backups, encrypted storage & 99.95% uptime': 'Sauvegardes cloud, stockage chiffré et disponibilité 99,95 %',
  'Full offline continuity for clinical teams': 'Continuité hors ligne pour les équipes cliniques',
  'By registering, you agree to Medicabria’s': 'En vous inscrivant, vous acceptez les',
  'Terms of Service': 'Conditions d’utilisation',
  'and': 'et la',
  'Privacy Policy': 'Politique de confidentialité',
  'Authorized clinical onboarding · Isolated PostgreSQL tenant provisioning':
    'Inscription clinique sécurisée · Provisionnement d’espace PostgreSQL isolé',
};

const ICONS: Record<FacilityType, LucideIcon> = {
  hospital: Hospital,
  health_centre: Building2,
  clinic: Stethoscope,
  pharmacy: Pill,
  imaging_centre: ScanLine,
  laboratory: FlaskConical,
};

const FACILITY_SHORT_DESC: Record<FacilityType, { en: string; fr: string }> = {
  hospital: { en: 'OPD, IPD wards, theatre, lab, imaging, pharmacy & OHADA', fr: 'Consultations, hospitalisation, bloc, labo, imagerie, pharmacie et OHADA' },
  health_centre: { en: 'Triage, maternal/ANC, outpatient care, pharmacy & billing', fr: 'Triage, maternité/CPN, soins ambulatoires, pharmacie et caisse' },
  clinic: { en: 'Specialist consultations, diagnostics, prescriptions & receipts', fr: 'Consultations spécialisées, examens, ordonnances et facturation' },
  pharmacy: { en: 'Batch/FEFO stock, POS dispensing, expiry alerts & accounting', fr: 'Stocks FEFO, dispensation comptoir, alertes péremption et comptabilité' },
  imaging_centre: { en: 'RIS/DICOM worklists, structured reporting & referral portal', fr: 'Listes RIS/DICOM, comptes-rendus structurés et portail prescripteurs' },
  laboratory: { en: 'Specimen tracking, QC validation, analyser feeds & PDF results', fr: 'Suivi prélèvements, contrôle qualité, automates et résultats PDF' },
};

export interface SignupViewProps {
  language: string;
  /** 'server' submits to Spring Boot PostgreSQL intake (when configured) or records a local request; never creates credentials in the browser. */
  mode: 'offline' | 'server';
  /** Pre-select a facility type (e.g. from Pricing page). */
  initialFacilityType?: FacilityType;
  /** Demo session for the new facility's admin (offline only). */
  onEnterDemo?: (user: UserAccount) => void;
  onBackToSignIn?: () => void;
  /** Optional SPA router callback for Terms, Privacy, and On-Premise links. */
  onNavigate?: (route: PublicRoute) => void;
}

export const SignupView: React.FC<SignupViewProps> = ({
  language,
  mode,
  initialFacilityType,
  onEnterDemo,
  onBackToSignIn,
  onNavigate,
}) => {
  const fr = language === 'fr';
  const t = (s: string, k?: string, v?: string) => {
    const out = fr ? FR[s] ?? s : s;
    return k ? out.replace(`{${k}}`, v ?? '') : out;
  };
  const [step, setStep] = useState(0);
  const [form, setForm] = useState<SignupForm>(() => ({
    ...EMPTY_SIGNUP,
    facilityType: initialFacilityType ?? EMPTY_SIGNUP.facilityType,
  }));
  const [honeypot, setHoneypot] = useState('');
  const [errors, setErrors] = useState<Partial<Record<keyof SignupForm, string>>>({});
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [result, setResult] = useState<SignupResult | null>(null);

  const set = (k: keyof SignupForm) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) => {
    setForm({ ...form, [k]: e.target.value });
    if (errors[k]) {
      setErrors((prev) => ({ ...prev, [k]: undefined }));
    }
  };

  const plan = planForFacilityType(form.facilityType);
  const wizardSteps = ['Facility type', 'Facility details', 'Administrator', 'Plan & review'];

  const next = () => {
    setSubmitError(null);
    if (step === 1 || step === 2) {
      const e = validateSignupStep(step as 1 | 2, form);
      setErrors(e);
      if (Object.keys(e).length) return;
    }
    if (step === 3) {
      const payload: SignupForm = { ...form, planId: plan.id };
      if (mode === 'server' && apiBaseUrlFromEnv()) {
        setSubmitting(true);
        void submitSignupToSpringBoot(payload, honeypot, language).then((resp) => {
          setSubmitting(false);
          if (resp.ok) {
            setResult(resp.result);
            setStep(4);
          } else {
            setSubmitError(resp.error);
          }
        });
        return;
      }
      setResult(submitSignup(payload, mode));
    }
    setStep(step + 1);
  };

  const handleFormSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (step < 4 && !submitting) {
      next();
    }
  };

  const renderInputField = (
    k: keyof SignupForm,
    label: string,
    opts: {
      type?: string;
      autoComplete?: string;
      placeholder?: string;
      icon: LucideIcon;
    },
  ) => {
    const Icon = opts.icon;
    const err = errors[k] ? t(errors[k] as string) : null;
    const inputId = `signup-field-${k}`;
    return (
      <div className="space-y-1.5 min-w-0">
        <label htmlFor={inputId} className="block text-sm font-medium text-slate-800">
          {t(label)} <span className="text-[#008A6E]" aria-hidden="true">*</span>
        </label>
        <div className="relative">
          <Icon
            className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none"
            aria-hidden="true"
          />
          <input
            id={inputId}
            type={opts.type ?? 'text'}
            autoComplete={opts.autoComplete}
            placeholder={opts.placeholder}
            value={form[k]}
            onChange={set(k)}
            aria-invalid={err ? true : undefined}
            aria-required="true"
            data-testid={`signup-${k}`}
            className={`w-full min-h-11 pl-10 pr-3.5 rounded-xl border bg-white text-sm text-slate-900 placeholder:text-slate-400 focus:outline-none focus:ring-2 transition-colors ${
              err
                ? 'border-red-400 focus:border-red-500 focus:ring-red-500/15'
                : 'border-slate-300 focus:border-[#10345F] focus:ring-[#10345F]/20'
            }`}
          />
        </div>
        {err && (
          <p role="alert" className="text-xs font-medium text-red-700">
            {err}
          </p>
        )}
      </div>
    );
  };

  const referenceCode =
    result?.kind === 'created' ? result.referenceCode : result?.request.referenceCode;

  return (
    <div
      className="w-full bg-[#F8FAFC] border-b border-slate-200/70"
      lang={fr ? 'fr' : 'en'}
      data-testid="signup-view"
    >
      <div className="mx-auto w-full max-w-6xl px-4 sm:px-6 lg:px-8 py-8 sm:py-12 lg:py-14">
        {/* Unified Institutional Split Card (Matches Clinical Login Architecture) */}
        <div className="grid grid-cols-1 lg:grid-cols-12 items-stretch rounded-2xl border border-slate-200/90 bg-white shadow-sm overflow-hidden">
          {/* Left Institutional Authority & Live Plan Panel */}
          <aside className="lg:col-span-5 relative overflow-hidden bg-[#0B2545] text-white p-7 sm:p-9 flex flex-col justify-between gap-7">
            {/* Subtle Architectural Emblem Watermark Backdrop */}
            <img
              src={BRAND_EMBLEM_WHITE}
              alt=""
              aria-hidden="true"
              data-testid="signup-emblem-watermark"
              referrerPolicy="no-referrer"
              className="pointer-events-none select-none absolute -right-20 -bottom-20 w-80 h-80 object-contain opacity-[0.07]"
            />

            <div className="relative z-10 space-y-6">
              {/* Official Medicabria Institutional Seal */}
              <div className="flex flex-col items-center lg:items-start text-center lg:text-left gap-4">
                <div className="w-28 h-28 sm:w-32 sm:h-32 rounded-full bg-white p-2 shadow-md ring-2 ring-white/25 shrink-0">
                  <img
                    src={BRAND_SEAL}
                    alt={`${BRAND_NAME} Integrated Health Information System Official Seal`}
                    data-testid="signup-official-seal"
                    referrerPolicy="no-referrer"
                    className="w-full h-full object-contain rounded-full"
                  />
                </div>

                <div className="space-y-2">
                  <p className="text-xs font-semibold text-[#5EEAD4]">
                    {t('90-Day Managed Cloud Trial')}
                  </p>
                  <h1
                    className="text-2xl sm:text-[1.65rem] font-semibold tracking-tight text-white leading-snug"
                    style={{ textWrap: 'balance' }}
                  >
                    {t('Register your facility')}
                  </h1>
                  <p className="text-sm text-slate-300 leading-relaxed">
                    {t('Full clinical EHR, laboratory, imaging, pharmacy, and OHADA billing with zero server setup and daily encrypted backups.')}
                  </p>
                </div>
              </div>

              {/* Live Selected Plan Breakdown */}
              <div className="border-t border-white/15 pt-5 space-y-4">
                <div className="flex items-baseline justify-between gap-3">
                  <div>
                    <p className="text-xs text-slate-300">{t('Selected trial plan')}</p>
                    <p className="text-base font-semibold text-white mt-0.5">
                      {fr ? plan.nameFr : plan.name}
                    </p>
                  </div>
                  <span className="text-xs font-semibold text-[#5EEAD4] tabular-nums whitespace-nowrap">
                    {TRIAL_DAYS} {fr ? 'jours gratuits' : 'days free'}
                  </span>
                </div>

                <dl className="space-y-2 text-sm border-y border-white/15 py-3.5">
                  <div className="flex items-center justify-between gap-2">
                    <dt className="text-slate-300">{t('Due today')}</dt>
                    <dd className="font-semibold text-[#5EEAD4] tabular-nums">
                      {t('0 FCFA (90-day full trial)')}
                    </dd>
                  </div>
                  <div className="flex items-center justify-between gap-2">
                    <dt className="text-slate-300">{t('After trial')}</dt>
                    <dd className="font-semibold text-white tabular-nums">
                      {fcfa(plan.monthlyFeeXaf)} / {fr ? 'mois' : 'mo'}
                    </dd>
                  </div>
                </dl>

                <ul className="space-y-2.5">
                  {[
                    { icon: ShieldCheck, text: t('No credit card required during trial') },
                    { icon: Server, text: t('Managed cloud backups, encrypted storage & 99.95% uptime') },
                    { icon: WifiOff, text: t('Full offline continuity for clinical teams') },
                  ].map(({ icon: ItemIcon, text }) => (
                    <li key={text} className="flex items-start gap-2.5 text-xs sm:text-sm text-slate-200 leading-snug">
                      <ItemIcon className="w-4 h-4 text-[#5EEAD4] shrink-0 mt-0.5" aria-hidden="true" />
                      <span>{text}</span>
                    </li>
                  ))}
                </ul>
              </div>
            </div>

            {/* Institutional Links Footer */}
            <div className="relative z-10 pt-5 border-t border-white/15 space-y-2.5 text-xs sm:text-sm">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="text-slate-300">{t('Already registered?')}</span>
                <button
                  type="button"
                  onClick={onBackToSignIn}
                  className="font-semibold text-[#5EEAD4] hover:text-white hover:underline whitespace-nowrap cursor-pointer transition-colors"
                >
                  {t('Sign in')}
                </button>
              </div>
              {onNavigate && (
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="text-slate-400">{t('Prefer an in-house server?')}</span>
                  <button
                    type="button"
                    onClick={() => onNavigate('on_premise')}
                    className="font-medium text-slate-200 hover:text-white hover:underline whitespace-nowrap cursor-pointer transition-colors"
                  >
                    {t('On-Premise Licence')}
                  </button>
                </div>
              )}
              <p className="text-xs text-slate-400 pt-1">
                {t('Plans from {p} per month per facility. The first 3 months are free.', 'p', fcfa(startingPriceXaf()))}
              </p>
            </div>
          </aside>

          {/* Right Clinical Registration Wizard Surface */}
          <section
            aria-label={t('Register your facility')}
            className="lg:col-span-7 bg-white p-6 sm:p-9 lg:p-10 flex flex-col justify-between gap-6"
          >
            <div className="space-y-6">
              {/* Official Horizontal Brand Lockup Bar */}
              <div className="pb-5 border-b border-slate-200/80 flex items-center justify-between gap-4">
                <img
                  src={BRAND_LOGO_HORIZONTAL}
                  alt={`${BRAND_NAME} — Integrated Healthcare Information System`}
                  data-testid="signup-brand-logo"
                  referrerPolicy="no-referrer"
                  className="h-9 sm:h-10 w-auto max-w-[240px] object-contain"
                />
                <span className="hidden sm:inline-flex items-center gap-1.5 text-xs font-medium text-slate-500 whitespace-nowrap">
                  <ShieldCheck className="w-4 h-4 text-[#008A6E]" aria-hidden="true" />
                  <span>{t('Encrypted onboarding')}</span>
                </span>
              </div>

              {/* Clean Horizontal Stepper */}
              {step < 4 && (
                <nav aria-label={t('Step {n} of 4', 'n', String(step + 1))}>
                  <ol className="grid grid-cols-2 sm:grid-cols-4 gap-2">
                    {wizardSteps.map((s, i) => {
                      const active = i === step;
                      const done = i < step;
                      return (
                        <li key={s} aria-current={active ? 'step' : undefined}>
                          {done ? (
                            <button
                              type="button"
                              onClick={() => {
                                setErrors({});
                                setSubmitError(null);
                                setStep(i);
                              }}
                              className="w-full text-left group pb-2.5 border-b-2 border-[#008A6E] transition-colors cursor-pointer"
                            >
                              <span className="flex items-center gap-1.5 text-xs font-semibold text-[#008A6E]">
                                <span className="w-4 h-4 rounded-full bg-[#008A6E] text-white inline-flex items-center justify-center shrink-0">
                                  <Check className="w-2.5 h-2.5" aria-hidden="true" />
                                </span>
                                <span className="truncate group-hover:underline">{t(s)}</span>
                              </span>
                            </button>
                          ) : (
                            <div
                              className={`pb-2.5 border-b-2 transition-colors ${
                                active ? 'border-[#10345F]' : 'border-slate-200'
                              }`}
                            >
                              <span
                                className={`flex items-center gap-1.5 text-xs font-semibold ${
                                  active ? 'text-[#10345F]' : 'text-slate-400'
                                }`}
                              >
                                <span
                                  className={`w-4 h-4 rounded-full text-[11px] tabular-nums inline-flex items-center justify-center shrink-0 ${
                                    active
                                      ? 'bg-[#10345F] text-white'
                                      : 'bg-slate-100 text-slate-500'
                                  }`}
                                >
                                  {i + 1}
                                </span>
                                <span className="truncate">{t(s)}</span>
                              </span>
                            </div>
                          )}
                        </li>
                      );
                    })}
                  </ol>
                </nav>
              )}

              {submitError && (
                <div
                  role="alert"
                  className="p-3.5 rounded-xl border border-red-200 bg-red-50 text-red-800 text-sm flex items-start gap-2.5"
                >
                  <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
                  <span>{submitError}</span>
                </div>
              )}

              {/* Anti-bot honeypot (visually hidden, never filled by human users) */}
              <div className="sr-only" aria-hidden="true">
                <label htmlFor="signup-website-hp">Website</label>
                <input
                  id="signup-website-hp"
                  type="text"
                  tabIndex={-1}
                  autoComplete="off"
                  value={honeypot}
                  onChange={(e) => setHoneypot(e.target.value)}
                />
              </div>

              <form onSubmit={handleFormSubmit} className="space-y-6" noValidate>
                {/* STEP 0: Facility Type */}
                {step === 0 && (
                  <div className="space-y-4">
                    <div className="space-y-1">
                      <h2 className="text-lg sm:text-xl font-semibold tracking-tight text-[#0B2545]">
                        {t('Select your facility category')}
                      </h2>
                      <p className="text-sm text-slate-600 leading-relaxed">
                        {t('Your clinical modules and monthly FCFA plan adjust automatically to match your care setting.')}
                      </p>
                    </div>

                    <div
                      className="grid grid-cols-1 sm:grid-cols-2 gap-3"
                      role="radiogroup"
                      aria-label={t('Facility type')}
                    >
                      {FACILITY_TYPES.map((ft) => {
                        const Icon = ICONS[ft];
                        const on = form.facilityType === ft;
                        const p = planForFacilityType(ft);
                        const desc = fr ? FACILITY_SHORT_DESC[ft].fr : FACILITY_SHORT_DESC[ft].en;
                        return (
                          <button
                            key={ft}
                            type="button"
                            role="radio"
                            aria-checked={on}
                            data-testid={`signup-type-${ft}`}
                            onClick={() => setForm({ ...form, facilityType: ft })}
                            className={`p-4 rounded-xl border text-left transition-colors cursor-pointer flex flex-col justify-between gap-2.5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#10345F] ${
                              on
                                ? 'border-[#10345F] bg-[#10345F]/[0.04] ring-1 ring-[#10345F]/25'
                                : 'border-slate-200 bg-white hover:border-[#10345F]/45 hover:bg-slate-50/70'
                            }`}
                          >
                            <div className="flex items-start justify-between gap-2.5">
                              <div className="flex items-center gap-3 min-w-0">
                                <span
                                  aria-hidden="true"
                                  className={`w-9 h-9 shrink-0 rounded-lg flex items-center justify-center transition-colors ${
                                    on ? 'bg-[#10345F] text-white' : 'bg-[#10345F]/8 text-[#10345F]'
                                  }`}
                                >
                                  <Icon className="w-4 h-4" />
                                </span>
                                <div className="min-w-0">
                                  <span className="block text-sm font-semibold text-[#0B2545] truncate">
                                    {facilityTypeLabel(ft, language)}
                                  </span>
                                  <span className="block text-xs font-semibold text-[#008A6E] tabular-nums">
                                    {fcfa(p.monthlyFeeXaf)} / {fr ? 'mois' : 'mo'}
                                  </span>
                                </div>
                              </div>

                              <span
                                aria-hidden="true"
                                className={`w-4 h-4 mt-0.5 rounded-full border shrink-0 flex items-center justify-center transition-colors ${
                                  on ? 'border-[#10345F] bg-[#10345F]' : 'border-slate-300 bg-white'
                                }`}
                              >
                                {on && <span className="w-1.5 h-1.5 rounded-full bg-white" />}
                              </span>
                            </div>

                            <p className="text-xs text-slate-600 leading-relaxed line-clamp-2">
                              {desc}
                            </p>
                          </button>
                        );
                      })}
                    </div>
                  </div>
                )}

                {/* STEP 1: Facility Details */}
                {step === 1 && (
                  <div className="space-y-5">
                    <div className="space-y-1">
                      <h2 className="text-lg sm:text-xl font-semibold tracking-tight text-[#0B2545]">
                        {t('Enter facility registration details')}
                      </h2>
                      <p className="text-sm text-slate-600 leading-relaxed">
                        {t('Used to configure your hospital tenant, regional reporting, and official clinical letterheads.')}
                      </p>
                    </div>

                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                      {renderInputField('facilityName', 'Facility name', {
                        autoComplete: 'organization',
                        placeholder: fr ? 'Ex. Clinique Sainte-Marie' : 'e.g. St. Mary’s Regional Hospital',
                        icon: Building2,
                      })}

                      <div className="space-y-1.5 min-w-0">
                        <label htmlFor="signup-field-region" className="block text-sm font-medium text-slate-800">
                          {t('Region')} <span className="text-[#008A6E]" aria-hidden="true">*</span>
                        </label>
                        <div className="relative">
                          <MapPin
                            className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none"
                            aria-hidden="true"
                          />
                          <select
                            id="signup-field-region"
                            value={form.region}
                            onChange={set('region')}
                            aria-invalid={errors.region ? true : undefined}
                            aria-required="true"
                            data-testid="signup-region"
                            className={`w-full min-h-11 pl-10 pr-3.5 rounded-xl border bg-white text-sm text-slate-900 focus:outline-none focus:ring-2 transition-colors ${
                              errors.region
                                ? 'border-red-400 focus:border-red-500 focus:ring-red-500/15'
                                : 'border-slate-300 focus:border-[#10345F] focus:ring-[#10345F]/20'
                            }`}
                          >
                            <option value="">{t('Choose a region')}</option>
                            {SIGNUP_REGIONS.map((r) => (
                              <option key={r} value={r}>
                                {r}
                              </option>
                            ))}
                          </select>
                        </div>
                        {errors.region && (
                          <p role="alert" className="text-xs font-medium text-red-700">
                            {t(errors.region)}
                          </p>
                        )}
                      </div>

                      {renderInputField('town', 'Town', {
                        autoComplete: 'address-level2',
                        placeholder: fr ? 'Ex. Douala' : 'e.g. Douala',
                        icon: MapPin,
                      })}

                      {renderInputField('phone', 'Phone', {
                        type: 'tel',
                        autoComplete: 'tel',
                        placeholder: '+237 6XX XXX XXX',
                        icon: Phone,
                      })}

                      {renderInputField('email', 'Email', {
                        type: 'email',
                        autoComplete: 'email',
                        placeholder: fr ? 'contact@hopital.cm' : 'contact@hospital.org',
                        icon: Mail,
                      })}

                      {renderInputField('licenceNumber', 'Licence number', {
                        placeholder: 'MINSANTE-2026-0412',
                        icon: FileBadge2,
                      })}
                    </div>
                  </div>
                )}

                {/* STEP 2: Administrator */}
                {step === 2 && (
                  <div className="space-y-5">
                    <div className="space-y-1">
                      <h2 className="text-lg sm:text-xl font-semibold tracking-tight text-[#0B2545]">
                        {t('Assign the facility administrator')}
                      </h2>
                      <p className="text-sm text-slate-600 leading-relaxed">
                        {t('The administrator manages staff accounts and settings for the facility.')}
                      </p>
                    </div>

                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                      <div className="sm:col-span-2">
                        {renderInputField('adminName', 'Full name', {
                          autoComplete: 'name',
                          placeholder: fr ? 'Dr. André Mballa' : 'Dr. André Mballa',
                          icon: UserRound,
                        })}
                      </div>

                      {renderInputField('adminEmail', 'Email', {
                        type: 'email',
                        autoComplete: 'email',
                        placeholder: fr ? 'direction@hopital.cm' : 'admin@hospital.org',
                        icon: Mail,
                      })}

                      {renderInputField('adminPhone', 'Phone', {
                        type: 'tel',
                        autoComplete: 'tel',
                        placeholder: '+237 6XX XXX XXX',
                        icon: Phone,
                      })}
                    </div>
                  </div>
                )}

                {/* STEP 3: Plan & Review */}
                {step === 3 && (
                  <div className="space-y-5">
                    <div className="space-y-1">
                      <h2 className="text-lg sm:text-xl font-semibold tracking-tight text-[#0B2545]">
                        {t('Review plan & confirm registration')}
                      </h2>
                      <p className="text-sm text-slate-600 leading-relaxed">
                        {t('Verify your selected trial plan and facility information before activation.')}
                      </p>
                    </div>

                    <div
                      className="rounded-xl border border-[#10345F]/20 bg-[#F8FAFC] p-5 space-y-2.5"
                      data-testid="signup-plan"
                    >
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <h3 className="text-base font-semibold text-[#0B2545]">
                          {fr ? plan.nameFr : plan.name}
                        </h3>
                        <span className="text-xs font-semibold text-[#008A6E]">
                          {t('3 months free')}
                        </span>
                      </div>
                      <p className="text-2xl font-bold tabular-nums text-[#0B2545]">
                        {fcfa(plan.monthlyFeeXaf)}{' '}
                        <span className="text-sm font-normal text-slate-600">{t('per month')}</span>
                      </p>
                      <p className="text-sm text-slate-700 leading-relaxed">
                        <span className="font-semibold text-[#0B2545]">{t('What is included')}:</span>{' '}
                        {fr ? plan.includes.fr : plan.includes.en}
                      </p>
                      <p className="text-xs sm:text-sm text-slate-600">
                        {t('Then {p} per month after the free trial. No payment is taken during the trial.', 'p', fcfa(plan.monthlyFeeXaf))}
                      </p>
                    </div>

                    <dl className="grid grid-cols-1 sm:grid-cols-2 gap-x-6 gap-y-4 text-sm border-t border-slate-200/80 pt-4">
                      <div className="flex items-start justify-between gap-2">
                        <div>
                          <dt className="text-xs font-medium text-slate-500">{t('Facility type')}</dt>
                          <dd className="text-[#0B2545] font-semibold mt-0.5">
                            {facilityTypeLabel(form.facilityType, language)}
                          </dd>
                        </div>
                        <button
                          type="button"
                          onClick={() => setStep(0)}
                          className="text-xs font-medium text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer"
                        >
                          {t('Edit')}
                        </button>
                      </div>

                      <div className="flex items-start justify-between gap-2">
                        <div>
                          <dt className="text-xs font-medium text-slate-500">{t('Facility name')}</dt>
                          <dd className="text-[#0B2545] font-semibold mt-0.5">{form.facilityName}</dd>
                        </div>
                        <button
                          type="button"
                          onClick={() => setStep(1)}
                          className="text-xs font-medium text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer"
                        >
                          {t('Edit')}
                        </button>
                      </div>

                      <div>
                        <dt className="text-xs font-medium text-slate-500">{t('Region')}</dt>
                        <dd className="text-[#0B2545] font-semibold mt-0.5">
                          {form.region} · {form.town}
                        </dd>
                      </div>

                      <div>
                        <dt className="text-xs font-medium text-slate-500">{t('Licence number')}</dt>
                        <dd className="text-[#0B2545] font-mono text-xs sm:text-sm font-semibold mt-0.5">
                          {form.licenceNumber}
                        </dd>
                      </div>

                      <div className="sm:col-span-2 flex items-start justify-between gap-2 pt-2 border-t border-slate-100">
                        <div>
                          <dt className="text-xs font-medium text-slate-500">{t('Administrator')}</dt>
                          <dd className="text-[#0B2545] font-semibold mt-0.5">
                            {form.adminName} · {form.adminEmail} · {form.adminPhone}
                          </dd>
                        </div>
                        <button
                          type="button"
                          onClick={() => setStep(2)}
                          className="text-xs font-medium text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer shrink-0"
                        >
                          {t('Edit')}
                        </button>
                      </div>
                    </dl>

                    <p className="text-xs text-slate-500 leading-relaxed border-t border-slate-200/80 pt-3">
                      {t('By registering, you agree to Medicabria’s')}{' '}
                      {onNavigate ? (
                        <button
                          type="button"
                          onClick={() => onNavigate('terms')}
                          className="font-medium text-[#10345F] hover:text-[#008A6E] underline cursor-pointer"
                        >
                          {t('Terms of Service')}
                        </button>
                      ) : (
                        <span className="font-medium text-slate-700">{t('Terms of Service')}</span>
                      )}{' '}
                      {t('and')}{' '}
                      {onNavigate ? (
                        <button
                          type="button"
                          onClick={() => onNavigate('privacy')}
                          className="font-medium text-[#10345F] hover:text-[#008A6E] underline cursor-pointer"
                        >
                          {t('Privacy Policy')}
                        </button>
                      ) : (
                        <span className="font-medium text-slate-700">{t('Privacy Policy')}</span>
                      )}
                      .
                    </p>
                  </div>
                )}

                {/* STEP 4: Confirmation */}
                {step === 4 && result && (
                  <div
                    role="status"
                    data-testid={`signup-done-${result.kind}`}
                    className="rounded-xl border border-slate-200 bg-[#F8FAFC] p-6 space-y-4"
                  >
                    <div className="flex items-start gap-4">
                      <span className="w-11 h-11 rounded-xl bg-[#008A6E]/12 text-[#008A6E] flex items-center justify-center shrink-0">
                        <CheckCircle2 className="w-6 h-6" aria-hidden="true" />
                      </span>
                      {result.kind === 'created' ? (
                        <div className="space-y-3 min-w-0">
                          <div>
                            <h2 className="text-lg sm:text-xl font-bold text-[#0B2545]">
                              {t('Your facility is registered')}
                            </h2>
                            {referenceCode && (
                              <p className="text-xs font-mono text-[#10345F] mt-1">
                                {t('Reference code')}: <strong>{referenceCode}</strong>
                              </p>
                            )}
                          </div>
                          <p className="text-sm text-slate-700">
                            {t(
                              'Free trial until {d}.',
                              'd',
                              new Date(result.tenant.trialEndsAt ?? '').toLocaleDateString(fr ? 'fr-FR' : 'en-GB', {
                                day: 'numeric',
                                month: 'long',
                                year: 'numeric',
                              }),
                            )}{' '}
                            ({TRIAL_MONTHS} × 30 {fr ? 'jours' : 'days'})
                          </p>
                          <p className="text-xs sm:text-sm text-slate-500">
                            {t('This is a demo: the facility and its data stay in this browser.')}
                          </p>
                          <div className="pt-2" hidden={!onEnterDemo}>
                            <button
                              type="button"
                              onClick={() => onEnterDemo?.(result.admin)}
                              data-testid="signup-enter"
                              className="min-h-11 px-6 rounded-xl bg-[#10345F] hover:bg-[#0B2545] text-white text-sm font-semibold transition-colors cursor-pointer inline-flex items-center justify-center gap-2 whitespace-nowrap"
                            >
                              <span>{t('Open my dashboard')}</span>
                              <ArrowRight className="w-4 h-4" aria-hidden="true" />
                            </button>
                          </div>
                        </div>
                      ) : (
                        <div className="space-y-3 min-w-0">
                          <div>
                            <h2 className="text-lg sm:text-xl font-bold text-[#0B2545]">
                              {t('Thank you, our team will activate your account')}
                            </h2>
                            {referenceCode && (
                              <p className="text-xs font-mono text-[#10345F] mt-1" data-testid="signup-ref-code">
                                {t('Reference code')}: <strong>{referenceCode}</strong>
                              </p>
                            )}
                          </div>
                          <p className="text-sm text-slate-700 leading-relaxed">
                            {t(
                              'We will contact {e} to confirm the details and send the administrator’s sign-in.',
                              'e',
                              result.request.form.adminEmail,
                            )}
                          </p>
                          <div className="pt-2">
                            <button
                              type="button"
                              onClick={onBackToSignIn}
                              className="min-h-11 px-5 rounded-xl border border-slate-300 bg-white hover:bg-slate-50 text-slate-900 text-sm font-semibold transition-colors cursor-pointer inline-flex items-center justify-center gap-2 whitespace-nowrap"
                            >
                              <ArrowLeft className="w-4 h-4" aria-hidden="true" />
                              <span>{t('Back to sign in')}</span>
                            </button>
                          </div>
                        </div>
                      )}
                    </div>
                  </div>
                )}

                {/* Wizard Navigation Controls */}
                {step < 4 && (
                  <div className="pt-4 border-t border-slate-200/80 flex flex-wrap items-center justify-between gap-3">
                    {step > 0 ? (
                      <button
                        type="button"
                        onClick={() => {
                          setErrors({});
                          setSubmitError(null);
                          setStep(step - 1);
                        }}
                        disabled={submitting}
                        className="min-h-11 px-4 rounded-xl border border-slate-300 bg-white hover:bg-slate-50 hover:border-[#10345F]/40 text-slate-800 text-sm font-medium transition-colors cursor-pointer inline-flex items-center gap-2 whitespace-nowrap disabled:opacity-50"
                      >
                        <ArrowLeft className="w-4 h-4" aria-hidden="true" />
                        <span>{t('Back')}</span>
                      </button>
                    ) : (
                      <button
                        type="button"
                        onClick={onBackToSignIn}
                        className="min-h-11 px-2 text-sm font-medium text-slate-600 hover:text-[#10345F] hover:underline transition-colors cursor-pointer whitespace-nowrap"
                      >
                        {t('Already registered? Sign in')}
                      </button>
                    )}

                    <button
                      type="submit"
                      disabled={submitting}
                      data-testid="signup-next"
                      className="min-h-11 px-6 rounded-xl bg-[#10345F] hover:bg-[#0B2545] text-white text-sm font-semibold transition-colors cursor-pointer inline-flex items-center justify-center gap-2 whitespace-nowrap focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#10345F] disabled:opacity-50"
                    >
                      <span>{submitting ? t('Submitting…') : step === 3 ? t('Register') : t('Continue')}</span>
                      <ArrowRight className="w-4 h-4" aria-hidden="true" />
                    </button>
                  </div>
                )}
              </form>
            </div>

            {/* Quiet Institutional Audit Footer */}
            <p className="pt-4 border-t border-slate-100 text-xs text-slate-500 flex flex-wrap items-center justify-between gap-2">
              <span>{t('Authorized clinical onboarding · Isolated PostgreSQL tenant provisioning')}</span>
              <span className="font-medium text-slate-600">{DEVELOPED_BY}</span>
            </p>
          </section>
        </div>
      </div>
    </div>
  );
};
