/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Facility self sign-up ("Register your facility", /signup) and public deployment contact intake.
 *  - Demo / offline: creates the tenant in the offline engine with status 'trial' and a 90-day trial, and returns a demo admin
 *    account for that facility so the person can open its dashboard at once (sample data, this browser only).
 *  - Live Spring Boot VPS (when VITE_OPES_API_BASE_URL is configured): POSTs to /api/v1/public/signup-requests or
 *    /api/v1/public/contact-inquiries (stored for the platform team and e-mailed to the sales inbox; rate limited, honeypot-protected,
 *    never creates tenants or credentials).
 * Developed by Opes Health Systems
 */
import type { FacilityType, TenantHospital, UserAccount } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { apiBaseUrlFromEnv } from '../api/apiRuntime';
import { CATEGORY_FOR_TYPE } from './facilityTypes';
import { newTrialSubscription, planForFacilityType } from './pricing';

export interface SignupForm {
  facilityType: FacilityType;
  facilityName: string;
  region: string;
  town: string;
  phone: string;
  email: string;
  licenceNumber: string;
  adminName: string;
  adminEmail: string;
  adminPhone: string;
  planId: string;
}

export const EMPTY_SIGNUP: SignupForm = {
  facilityType: 'health_centre', facilityName: '', region: '', town: '', phone: '', email: '', licenceNumber: '',
  adminName: '', adminEmail: '', adminPhone: '', planId: '',
};

export const SIGNUP_REGIONS = ['Adamawa', 'Centre', 'East', 'Far North', 'Littoral', 'North', 'North-West', 'South', 'South-West', 'West'];

export interface SignupRequest {
  id: string;
  referenceCode?: string;
  createdAt: string;
  status: 'pending' | 'provisioned' | 'rejected';
  form: SignupForm;
  planName: string;
  monthlyFeeXaf: number;
  source?: 'server' | 'local';
}

export interface OnboardingPrefill {
  signupRequestId?: string;
  referenceCode?: string;
  facilityType: FacilityType;
  facilityName: string;
  licenceNumber: string;
  region: string;
  town: string;
  adminName: string;
  adminEmail: string;
  planId: string;
  monthlyFeeXaf: number;
}

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const PHONE = /^\+?[0-9 ()-]{6,20}$/;

/** Errors per field for a step (1 facility details, 2 admin contact); empty object = valid. English keys, translated by the screen. */
export function validateSignupStep(step: 1 | 2, f: SignupForm): Partial<Record<keyof SignupForm, string>> {
  const e: Partial<Record<keyof SignupForm, string>> = {};
  if (step === 1) {
    if (f.facilityName.trim().length < 3) e.facilityName = 'Enter the facility name.';
    if (!f.region) e.region = 'Choose a region.';
    if (!f.town.trim()) e.town = 'Enter the town.';
    if (!PHONE.test(f.phone.trim())) e.phone = 'Enter a phone number.';
    if (!EMAIL.test(f.email.trim())) e.email = 'Enter a valid email address.';
    if (!f.licenceNumber.trim()) e.licenceNumber = 'Enter the licence number.';
  } else {
    if (f.adminName.trim().length < 3) e.adminName = 'Enter the administrator’s full name.';
    if (!EMAIL.test(f.adminEmail.trim())) e.adminEmail = 'Enter a valid email address.';
    if (!PHONE.test(f.adminPhone.trim())) e.adminPhone = 'Enter a phone number.';
  }
  return e;
}

const REQ_KEY = 'medicabria.signupRequests.v1';
const PREFILL_KEY = 'medicabria.onboardingPrefill.v1';

function storage(): Storage | null {
  try { return typeof localStorage === 'undefined' ? null : localStorage; } catch { return null; }
}

function sessionStore(): Storage | null {
  try { return typeof sessionStorage === 'undefined' ? null : sessionStorage; } catch { return null; }
}

/** Sign-up requests cached locally when offline or before a live server is configured. */
export function listSignupRequests(): SignupRequest[] {
  try { const v = JSON.parse(storage()?.getItem(REQ_KEY) ?? '[]'); return Array.isArray(v) ? v : []; } catch { return []; }
}

export function removeSignupRequest(id: string): void {
  try { storage()?.setItem(REQ_KEY, JSON.stringify(listSignupRequests().filter((r) => r.id !== id))); } catch { /* storage unavailable */ }
}

/** Stages a pending signup request so TenantOnboardingWizard pre-fills Step 1 in one click. */
export function stageOnboardingPrefill(prefill: OnboardingPrefill): void {
  try { sessionStore()?.setItem(PREFILL_KEY, JSON.stringify(prefill)); } catch { /* storage unavailable */ }
}

export function consumeOnboardingPrefill(): OnboardingPrefill | null {
  try {
    const raw = sessionStore()?.getItem(PREFILL_KEY);
    if (!raw) return null;
    sessionStore()?.removeItem(PREFILL_KEY);
    return JSON.parse(raw) as OnboardingPrefill;
  } catch {
    return null;
  }
}

function generateLocalReference(prefix: 'MED' | 'INQ' | 'ONP' | 'ENT', now: Date): string {
  const num = String(Math.floor(100000 + Math.random() * 900000));
  return `${prefix}-${now.getUTCFullYear()}-${num}`;
}

function recordSignupRequest(form: SignupForm, now: Date = new Date(), referenceCode?: string, source: 'server' | 'local' = 'local'): SignupRequest {
  const plan = planForFacilityType(form.facilityType);
  const req: SignupRequest = {
    id: `sr-${now.getTime()}-${Math.floor(Math.random() * 1000)}`,
    referenceCode: referenceCode ?? generateLocalReference('MED', now),
    createdAt: now.toISOString(),
    status: 'pending',
    form,
    planName: plan.name,
    monthlyFeeXaf: plan.monthlyFeeXaf,
    source,
  };
  try { storage()?.setItem(REQ_KEY, JSON.stringify([req, ...listSignupRequests()])); } catch { /* storage unavailable */ }
  return req;
}

export type SignupResult =
  | { kind: 'created'; tenant: TenantHospital; admin: UserAccount; referenceCode: string }
  | { kind: 'requested'; request: SignupRequest };

/** Demo admin account for a facility created by sign-up (no password: a demo session in this browser). */
export function demoAdminFor(tenant: TenantHospital, form: SignupForm): UserAccount {
  return {
    id: `demo-admin-${tenant.id}`,
    email: form.adminEmail.trim(),
    fullName: form.adminName.trim(),
    role: 'admin',
    roles: ['admin'],
    facilityName: tenant.name,
    facilityLevel: form.facilityType === 'health_centre' ? 'CSI' : 'District Hospital',
    facilityType: form.facilityType,
    region: tenant.region,
    healthDistrict: tenant.district,
  };
}

/**
 * Synchronous sign-up submission (preserves offline/unit-test contract without network calls).
 */
export function submitSignup(form: SignupForm, mode: 'offline' | 'server', now: Date = new Date()): SignupResult {
  if (mode === 'server') return { kind: 'requested', request: recordSignupRequest(form, now) };
  const sub = newTrialSubscription(form.facilityType, now);
  const tenant = offlineDb.createTenantHospital({
    name: form.facilityName.trim(),
    legalEntity: form.facilityName.trim(),
    code: form.licenceNumber.trim(),
    category: CATEGORY_FOR_TYPE[form.facilityType],
    facilityType: form.facilityType,
    region: form.region,
    district: form.town.trim(),
    address: form.town.trim(),
    directorName: form.adminName.trim(),
    directorEmail: form.adminEmail.trim(),
    directorPhone: form.adminPhone.trim(),
    adminName: form.adminName.trim(),
    adminEmail: form.adminEmail.trim(),
    bedCapacity: 0,
    activeStaff: 1,
    monthlyPatients: 0,
    ...sub,
    lastSyncTimestamp: now.toISOString(),
    syncHealth: 'healthy',
    edgeStorageMb: 0,
    activeModules: [],
    notes: `Self sign-up. Phone ${form.phone.trim()}, email ${form.email.trim()}.`,
  });
  return { kind: 'created', tenant, admin: demoAdminFor(tenant, form), referenceCode: generateLocalReference('MED', now) };
}

/**
 * Live Spring Boot VPS submission: POSTs to /api/v1/public/signup-requests when VITE_OPES_API_BASE_URL is configured,
 * returning the PostgreSQL-persisted tracking reference code. Falls back cleanly if the backend URL is unset.
 */
/**
 * The server stores every public submission (platform.website_inquiry) and e-mails the sales inbox, so a live build posts to it by default.
 * VITE_PUBLIC_INTAKE_ENDPOINTS="false" keeps the submissions in this browser only (offline demos); without VITE_OPES_API_BASE_URL nothing is sent.
 */
function publicIntakeEnabled(): boolean {
  return (import.meta as { env?: Record<string, string | undefined> }).env?.VITE_PUBLIC_INTAKE_ENDPOINTS !== 'false';
}

/** A server refusal as one readable sentence (problem+json detail, or the status). */
async function intakeError(res: Response, fallback: string): Promise<string> {
  if (res.status === 429) return 'Too many submissions from this connection. Please try again in a little while.';
  const errBody = await res.json().catch(() => null);
  const detail = errBody?.detail || errBody?.message;
  return detail ? `${fallback} ${String(detail)}` : `${fallback} (HTTP ${res.status})`;
}

/**
 * The language the acknowledgement e-mail is written in ("en" / "fr"): the page language when the caller knows it, else the saved UI language.
 */
export function intakeLanguage(language?: string): 'en' | 'fr' {
  let l = language;
  if (!l) {
    try { l = localStorage.getItem('mobileemr_language') ?? undefined; } catch { l = undefined; }
  }
  if (!l && typeof document !== 'undefined') l = document.documentElement.lang;
  return typeof l === 'string' && l.toLowerCase().startsWith('fr') ? 'fr' : 'en';
}

export async function submitSignupToSpringBoot(
  form: SignupForm,
  websiteHoneypot = '',
  language?: string,
): Promise<{ ok: true; result: SignupResult } | { ok: false; error: string }> {
  const baseUrl = apiBaseUrlFromEnv();
  if (!baseUrl || !publicIntakeEnabled()) {
    return { ok: true, result: submitSignup(form, 'server') };
  }
  try {
    const res = await fetch(`${baseUrl.replace(/\/$/, '')}/api/v1/public/signup-requests`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({
        facilityType: form.facilityType,
        facilityName: form.facilityName.trim(),
        region: form.region,
        town: form.town.trim(),
        phone: form.phone.trim(),
        email: form.email.trim(),
        licenceNumber: form.licenceNumber.trim(),
        adminName: form.adminName.trim(),
        adminEmail: form.adminEmail.trim(),
        adminPhone: form.adminPhone.trim(),
        planId: form.planId,
        termsAccepted: true,
        websiteHoneypot,
        language: intakeLanguage(language),
      }),
    });
    if (!res.ok) {
      return { ok: false, error: await intakeError(res, 'Your registration could not be sent.') };
    }
    const receipt = (await res.json()) as { referenceCode?: string; submittedAt?: string };
    const req = recordSignupRequest(form, receipt.submittedAt ? new Date(receipt.submittedAt) : new Date(), receipt.referenceCode, 'server');
    return { ok: true, result: { kind: 'requested', request: req } };
  } catch {
    return { ok: false, error: 'Unable to reach the registration server. Please check your connection and try again.' };
  }
}

export type PublicInquiryType =
  | 'general_contact'
  | 'cloud_saas'
  | 'on_premise_perpetual'
  | 'custom_enterprise';

/**
 * Live Spring Boot inquiry submission: POSTs to /api/v1/public/contact-inquiries when configured,
 * supporting Cloud SaaS consultations, On-Premise Perpetual Licence quotes, and Custom Owned Software scoping.
 */
export async function submitContactInquiry(payload: {
  fullName: string;
  email: string;
  organization: string;
  facilityType: string;
  message: string;
  websiteHoneypot?: string;
  inquiryType?: PublicInquiryType;
  estimatedBudgetXaf?: string;
  bedCapacity?: number;
  siteCount?: number;
  mobileAppRequired?: boolean;
  /** Page language: the submitter's acknowledgement e-mail is written in it. */
  language?: string;
}): Promise<{ ok: true; referenceCode: string } | { ok: false; error: string }> {
  const inquiryType: PublicInquiryType = payload.inquiryType ?? 'general_contact';
  const refPrefix =
    inquiryType === 'on_premise_perpetual'
      ? 'ONP'
      : inquiryType === 'custom_enterprise'
        ? 'ENT'
        : 'INQ';

  const baseUrl = apiBaseUrlFromEnv();
  if (!baseUrl || !publicIntakeEnabled()) {
    return { ok: true, referenceCode: generateLocalReference(refPrefix, new Date()) };
  }
  try {
    const res = await fetch(`${baseUrl.replace(/\/$/, '')}/api/v1/public/contact-inquiries`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({
        fullName: payload.fullName.trim(),
        email: payload.email.trim(),
        organization: payload.organization.trim(),
        facilityType: payload.facilityType,
        message: payload.message.trim(),
        websiteHoneypot: payload.websiteHoneypot ?? '',
        inquiryType,
        estimatedBudgetXaf: payload.estimatedBudgetXaf?.trim() || null,
        bedCapacity: typeof payload.bedCapacity === 'number' && Number.isFinite(payload.bedCapacity) ? payload.bedCapacity : null,
        siteCount: typeof payload.siteCount === 'number' && Number.isFinite(payload.siteCount) ? payload.siteCount : null,
        mobileAppRequired: Boolean(payload.mobileAppRequired),
        language: intakeLanguage(payload.language),
      }),
    });
    if (!res.ok) {
      return { ok: false, error: await intakeError(res, 'Your request could not be sent.') };
    }
    const receipt = (await res.json()) as { referenceCode?: string };
    return { ok: true, referenceCode: receipt.referenceCode || generateLocalReference(refPrefix, new Date()) };
  } catch {
    return { ok: false, error: 'Unable to reach the deployment team server. Please try again shortly.' };
  }
}
