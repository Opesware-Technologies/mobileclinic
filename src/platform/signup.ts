/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Facility self sign-up ("Register your facility", /signup).
 *  - Demo / offline: creates the tenant in the offline engine with status 'trial' and a 90-day trial, and returns a demo admin
 *    account for that facility so the person can open its dashboard at once (sample data, this browser only).
 *  - Server mode: the backend has NO public self-registration endpoint, so nothing is POSTed (no unauthenticated write, no Keycloak
 *    user or password is created from the browser). The request is recorded where the platform admin sees it ("Sign-up requests"
 *    on the console's Hospitals page) and the person is told the team will activate the account.
 * Developed by Opes Health Systems
 */
import type { FacilityType, TenantHospital, UserAccount } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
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
  createdAt: string;
  status: 'pending';
  form: SignupForm;
  planName: string;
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
function storage(): Storage | null {
  try { return typeof localStorage === 'undefined' ? null : localStorage; } catch { return null; }
}

/** Sign-up requests waiting for the platform team (this browser's store until a backend endpoint exists). */
export function listSignupRequests(): SignupRequest[] {
  try { const v = JSON.parse(storage()?.getItem(REQ_KEY) ?? '[]'); return Array.isArray(v) ? v : []; } catch { return []; }
}

export function removeSignupRequest(id: string): void {
  try { storage()?.setItem(REQ_KEY, JSON.stringify(listSignupRequests().filter((r) => r.id !== id))); } catch { /* storage unavailable */ }
}

function recordSignupRequest(form: SignupForm): SignupRequest {
  const plan = planForFacilityType(form.facilityType);
  const req: SignupRequest = { id: `sr-${Date.now()}-${Math.floor(Math.random() * 1000)}`, createdAt: new Date().toISOString(), status: 'pending', form, planName: plan.name, monthlyFeeXaf: plan.monthlyFeeXaf };
  try { storage()?.setItem(REQ_KEY, JSON.stringify([req, ...listSignupRequests()])); } catch { /* storage unavailable */ }
  return req;
}

export type SignupResult =
  | { kind: 'created'; tenant: TenantHospital; admin: UserAccount }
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
 * Completes a sign-up. `mode` 'server' never calls the network (no public endpoint exists): it records the request only.
 */
export function submitSignup(form: SignupForm, mode: 'offline' | 'server', now: Date = new Date()): SignupResult {
  if (mode === 'server') return { kind: 'requested', request: recordSignupRequest(form) };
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
  return { kind: 'created', tenant, admin: demoAdminFor(tenant, form) };
}
