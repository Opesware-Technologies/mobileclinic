/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * "Register your facility" (/signup, public, before sign-in): facility type → facility details → admin contact → plan → confirmation.
 * Demo / offline: creates a trial tenant (90 days free) and opens its admin dashboard as a demo session. Server mode: records the request
 * for the platform team (no public registration endpoint exists; no account or password is created from the browser).
 * Developed by Opes Health Systems
 */
import React, { useState } from 'react';
import { Building2, CheckCircle2, FlaskConical, Hospital, Pill, ScanLine, Stethoscope, type LucideIcon } from 'lucide-react';
import type { FacilityType, UserAccount } from '../types/index.ts';
import { Badge, Button, FormField, PageHeader, controlCls } from './ui';
import { Panel } from './ui/page';
import { FACILITY_TYPES, facilityTypeLabel } from '../platform/facilityTypes';
import { TRIAL_MONTHS, fcfa, planForFacilityType, startingPriceXaf } from '../platform/pricing';
import { EMPTY_SIGNUP, SIGNUP_REGIONS, submitSignup, validateSignupStep, type SignupForm, type SignupResult } from '../platform/signup';

const FR: Record<string, string> = {
  'Register your facility': 'Inscrire votre établissement',
  'Plans from {p} per month per facility. The first 3 months are free.': 'Formules à partir de {p} par mois et par établissement. Les 3 premiers mois sont gratuits.',
  'Facility type': 'Type d’établissement', 'Facility details': 'Détails de l’établissement', 'Administrator': 'Administrateur', 'Plan': 'Formule', 'Confirmation': 'Confirmation',
  'Step {n} of 5': 'Étape {n} sur 5', 'Facility name': 'Nom de l’établissement', 'Region': 'Région', 'Choose a region': 'Choisissez une région', 'Town': 'Ville',
  'Phone': 'Téléphone', 'Email': 'Adresse e-mail', 'Licence number': 'Numéro d’autorisation', 'Full name': 'Nom complet',
  'The administrator manages staff accounts and settings for the facility.': 'L’administrateur gère les comptes du personnel et les paramètres de l’établissement.',
  'per month': 'par mois', '3 months free': '3 mois gratuits', 'What is included': 'Ce qui est inclus', 'Back': 'Retour', 'Continue': 'Continuer', 'Register': 'S’inscrire',
  'Then {p} per month after the free trial. No payment is taken during the trial.': 'Puis {p} par mois après l’essai gratuit. Aucun paiement pendant l’essai.',
  'Your facility is registered': 'Votre établissement est inscrit',
  'Free trial until {d}.': 'Essai gratuit jusqu’au {d}.',
  'Open my dashboard': 'Ouvrir mon tableau de bord',
  'This is a demo: the facility and its data stay in this browser.': 'Ceci est une démonstration : l’établissement et ses données restent dans ce navigateur.',
  'Thank you, our team will activate your account': 'Merci, notre équipe activera votre compte',
  'We will contact {e} to confirm the details and send the administrator’s sign-in.': 'Nous contacterons {e} pour confirmer les informations et envoyer l’accès de l’administrateur.',
  'Back to sign in': 'Retour à la connexion', 'Review': 'Récapitulatif', 'Already registered? Sign in': 'Déjà inscrit ? Se connecter',
  'Enter the facility name.': 'Saisissez le nom de l’établissement.', 'Choose a region.': 'Choisissez une région.', 'Enter the town.': 'Saisissez la ville.',
  'Enter a phone number.': 'Saisissez un numéro de téléphone.', 'Enter a valid email address.': 'Saisissez une adresse e-mail valide.',
  'Enter the licence number.': 'Saisissez le numéro d’autorisation.', 'Enter the administrator’s full name.': 'Saisissez le nom complet de l’administrateur.',
};

const ICONS: Record<FacilityType, LucideIcon> = { hospital: Hospital, health_centre: Building2, clinic: Stethoscope, pharmacy: Pill, imaging_centre: ScanLine, laboratory: FlaskConical };

export interface SignupViewProps {
  language: string;
  /** 'server' never creates a tenant: the request is recorded for the platform team. */
  mode: 'offline' | 'server';
  /** Demo session for the new facility's admin (offline only). */
  onEnterDemo?: (user: UserAccount) => void;
  onBackToSignIn?: () => void;
}

export const SignupView: React.FC<SignupViewProps> = ({ language, mode, onEnterDemo, onBackToSignIn }) => {
  const fr = language === 'fr';
  const t = (s: string, k?: string, v?: string) => { const out = fr ? FR[s] ?? s : s; return k ? out.replace(`{${k}}`, v ?? '') : out; };
  const [step, setStep] = useState(0);
  const [form, setForm] = useState<SignupForm>(EMPTY_SIGNUP);
  const [errors, setErrors] = useState<Partial<Record<keyof SignupForm, string>>>({});
  const [result, setResult] = useState<SignupResult | null>(null);
  const set = (k: keyof SignupForm) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) => setForm({ ...form, [k]: e.target.value });
  const plan = planForFacilityType(form.facilityType);
  const steps = ['Facility type', 'Facility details', 'Administrator', 'Plan', 'Confirmation'];

  const next = () => {
    if (step === 1 || step === 2) {
      const e = validateSignupStep(step as 1 | 2, form);
      setErrors(e);
      if (Object.keys(e).length) return;
    }
    if (step === 3) { setResult(submitSignup({ ...form, planId: plan.id }, mode)); }
    setStep(step + 1);
  };

  const field = (k: keyof SignupForm, label: string, type = 'text', autoComplete?: string) => (
    <FormField label={t(label)} required error={errors[k] ? t(errors[k] as string) : null}>
      {(p) => <input {...p} type={type} autoComplete={autoComplete} className={controlCls} value={form[k]} onChange={set(k)} data-testid={`signup-${k}`} />}
    </FormField>
  );

  return (
    <main className="flex-1 mx-auto w-full max-w-3xl px-4 sm:px-6 py-8 sm:py-12" lang={fr ? 'fr' : 'en'} data-testid="signup-view">
      <PageHeader title={t('Register your facility')} subtitle={t('Plans from {p} per month per facility. The first 3 months are free.', 'p', fcfa(startingPriceXaf()))} />
      {step < 4 && (
        <ol className="flex flex-wrap gap-2 mb-4 text-sm" aria-label={t('Step {n} of 5', 'n', String(step + 1))}>
          {steps.map((s, i) => (
            <li key={s} aria-current={i === step ? 'step' : undefined}
              className={`px-2.5 py-1 rounded-lg border ${i === step ? 'border-teal-700 text-teal-800 bg-white font-medium' : 'border-slate-200 text-slate-600 bg-white/60'}`}>
              {i + 1}. {t(s)}
            </li>
          ))}
        </ol>
      )}

      {step === 0 && (
        <Panel title={t('Facility type')}>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-2" role="radiogroup" aria-label={t('Facility type')}>
            {FACILITY_TYPES.map((ft) => {
              const Icon = ICONS[ft]; const on = form.facilityType === ft; const p = planForFacilityType(ft);
              return (
                <button key={ft} type="button" role="radio" aria-checked={on} data-testid={`signup-type-${ft}`} onClick={() => setForm({ ...form, facilityType: ft })}
                  className={`min-h-14 px-3 py-2 rounded-lg border text-left flex items-center gap-3 cursor-pointer transition-colors ${on ? 'border-teal-700 bg-white' : 'border-slate-200/80 bg-white/70 hover:border-teal-700'}`}>
                  <span aria-hidden="true" className={`w-9 h-9 shrink-0 rounded-lg flex items-center justify-center ${on ? 'text-teal-700 bg-teal-50' : 'text-slate-700 bg-slate-100'}`}><Icon className="w-5 h-5" /></span>
                  <span className="min-w-0">
                    <span className="block text-sm font-medium text-slate-900">{facilityTypeLabel(ft, language)}</span>
                    <span className="block text-sm text-slate-500">{fcfa(p.monthlyFeeXaf)} {t('per month')}</span>
                  </span>
                </button>
              );
            })}
          </div>
        </Panel>
      )}

      {step === 1 && (
        <Panel title={t('Facility details')}>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            {field('facilityName', 'Facility name', 'text', 'organization')}
            <FormField label={t('Region')} required error={errors.region ? t(errors.region) : null}>
              {(p) => (
                <select {...p} className={controlCls} value={form.region} onChange={set('region')} data-testid="signup-region">
                  <option value="">{t('Choose a region')}</option>
                  {SIGNUP_REGIONS.map((r) => <option key={r} value={r}>{r}</option>)}
                </select>
              )}
            </FormField>
            {field('town', 'Town', 'text', 'address-level2')}
            {field('phone', 'Phone', 'tel', 'tel')}
            {field('email', 'Email', 'email', 'email')}
            {field('licenceNumber', 'Licence number')}
          </div>
        </Panel>
      )}

      {step === 2 && (
        <Panel title={t('Administrator')}>
          <p className="text-sm text-slate-600 mb-3">{t('The administrator manages staff accounts and settings for the facility.')}</p>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            {field('adminName', 'Full name', 'text', 'name')}
            {field('adminEmail', 'Email', 'email', 'email')}
            {field('adminPhone', 'Phone', 'tel', 'tel')}
          </div>
        </Panel>
      )}

      {step === 3 && (
        <Panel title={t('Plan')}>
          <div className="rounded-xl border border-teal-700 bg-white p-4 space-y-2" data-testid="signup-plan">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h3 className="text-base font-semibold text-slate-900">{fr ? plan.nameFr : plan.name}</h3>
              <Badge tone="ok">{t('3 months free')}</Badge>
            </div>
            <p className="text-2xl font-semibold tabular-nums text-slate-900">{fcfa(plan.monthlyFeeXaf)} <span className="text-sm font-normal text-slate-600">{t('per month')}</span></p>
            <p className="text-sm text-slate-700"><span className="font-medium">{t('What is included')}:</span> {fr ? plan.includes.fr : plan.includes.en}</p>
            <p className="text-sm text-slate-600">{t('Then {p} per month after the free trial. No payment is taken during the trial.', 'p', fcfa(plan.monthlyFeeXaf))}</p>
          </div>
          <dl className="mt-4 grid grid-cols-1 sm:grid-cols-2 gap-3 text-sm">
            <div><dt className="text-slate-500">{t('Facility type')}</dt><dd className="text-slate-900">{facilityTypeLabel(form.facilityType, language)}</dd></div>
            <div><dt className="text-slate-500">{t('Facility name')}</dt><dd className="text-slate-900">{form.facilityName}</dd></div>
            <div><dt className="text-slate-500">{t('Region')}</dt><dd className="text-slate-900">{form.region} · {form.town}</dd></div>
            <div><dt className="text-slate-500">{t('Administrator')}</dt><dd className="text-slate-900">{form.adminName} · {form.adminEmail}</dd></div>
          </dl>
        </Panel>
      )}

      {step === 4 && result && (
        <Panel>
          <div className="flex items-start gap-3" role="status" data-testid={`signup-done-${result.kind}`}>
            <CheckCircle2 className="w-6 h-6 text-teal-700 shrink-0" aria-hidden="true" />
            {result.kind === 'created' ? (
              <div className="space-y-2">
                <h2 className="text-lg font-semibold text-slate-900">{t('Your facility is registered')}</h2>
                <p className="text-sm text-slate-700">{t('Free trial until {d}.', 'd', new Date(result.tenant.trialEndsAt ?? '').toLocaleDateString(fr ? 'fr-FR' : 'en-GB', { day: 'numeric', month: 'long', year: 'numeric' }))} ({TRIAL_MONTHS} × 30 {fr ? 'jours' : 'days'})</p>
                <p className="text-sm text-slate-500">{t('This is a demo: the facility and its data stay in this browser.')}</p>
                <Button onClick={() => onEnterDemo?.(result.admin)} data-testid="signup-enter">{t('Open my dashboard')}</Button>
              </div>
            ) : (
              <div className="space-y-2">
                <h2 className="text-lg font-semibold text-slate-900">{t('Thank you, our team will activate your account')}</h2>
                <p className="text-sm text-slate-700">{t('We will contact {e} to confirm the details and send the administrator’s sign-in.', 'e', result.request.form.adminEmail)}</p>
                <Button tone="plain" onClick={onBackToSignIn}>{t('Back to sign in')}</Button>
              </div>
            )}
          </div>
        </Panel>
      )}

      {step < 4 && (
        <div className="mt-4 flex flex-wrap items-center justify-between gap-2">
          {step > 0 ? <Button tone="plain" onClick={() => setStep(step - 1)}>{t('Back')}</Button> : <Button tone="ghost" onClick={onBackToSignIn}>{t('Already registered? Sign in')}</Button>}
          <Button onClick={next} data-testid="signup-next">{step === 3 ? t('Register') : t('Continue')}</Button>
        </div>
      )}
    </main>
  );
};
