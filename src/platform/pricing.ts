/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Per-facility subscription plans (ONE data module): price per facility per month in XAF (FCFA), starting at 5 000 FCFA for a
 * health centre, and the free trial every new subscription starts with (90 days). The defaults below are editable by the platform
 * administrator on "Plans and pricing": in server mode through PUT /plans/{id}/price (a server price wins over the default when a
 * control-plane plan has the same name), offline through the browser store below.
 * Developed by Opes Health Systems
 */
import type { FacilityType, TenantHospital, TenantSubscriptionPlan } from '../types/index.ts';
import { FACILITY_TYPES } from './facilityTypes';

/** Every new subscription starts with this free trial. */
export const TRIAL_DAYS = 90;
export const TRIAL_MONTHS = 3;

export interface FacilityPlan {
  id: string;
  facilityType: FacilityType;
  name: TenantSubscriptionPlan;
  nameFr: string;
  /** Price per facility per month, whole XAF. */
  monthlyFeeXaf: number;
  includes: { en: string; fr: string };
}

/** Default prices (whole XAF per facility per month). Change them here or on the console's "Plans and pricing" page. */
export const DEFAULT_FACILITY_PLANS: readonly FacilityPlan[] = [
  { id: 'plan-health-centre', facilityType: 'health_centre', name: 'Health centre plan', nameFr: 'Formule centre de santé', monthlyFeeXaf: 5000,
    includes: { en: 'Full clinical scope for a health centre: patients, triage, consultation, pharmacy, lab, billing, staff', fr: 'Tout le périmètre clinique d’un centre de santé : patients, triage, consultation, pharmacie, laboratoire, facturation, personnel' } },
  { id: 'plan-pharmacy', facilityType: 'pharmacy', name: 'Pharmacy plan', nameFr: 'Formule pharmacie', monthlyFeeXaf: 7500,
    includes: { en: 'Dispensing queue, prescriptions, stock and lots, cashier, reports, staff', fr: 'File de dispensation, ordonnances, stock et lots, caisse, rapports, personnel' } },
  { id: 'plan-laboratory', facilityType: 'laboratory', name: 'Laboratory plan', nameFr: 'Formule laboratoire', monthlyFeeXaf: 10000,
    includes: { en: 'Lab worklist, results and validation, patient registration, cashier, reports, staff', fr: 'Liste de travail, résultats et validation, enregistrement des patients, caisse, rapports, personnel' } },
  { id: 'plan-imaging-centre', facilityType: 'imaging_centre', name: 'Imaging centre plan', nameFr: 'Formule centre d’imagerie', monthlyFeeXaf: 15000,
    includes: { en: 'Radiology worklist and reports, patient registration, cashier, reports, staff', fr: 'Liste de travail de radiologie et comptes rendus, enregistrement des patients, caisse, rapports, personnel' } },
  { id: 'plan-clinic', facilityType: 'clinic', name: 'Clinic plan', nameFr: 'Formule clinique', monthlyFeeXaf: 20000,
    includes: { en: 'Full clinical scope for a clinic, with wards, lab, imaging and pharmacy', fr: 'Tout le périmètre clinique d’une clinique, avec hospitalisation, laboratoire, imagerie et pharmacie' } },
  { id: 'plan-hospital', facilityType: 'hospital', name: 'Hospital plan', nameFr: 'Formule hôpital', monthlyFeeXaf: 50000,
    includes: { en: 'Full hospital scope: every department, finance, HR and payroll, integrations', fr: 'Tout le périmètre hospitalier : tous les services, finances, RH et paie, intégrations' } },
];

const STORE_KEY = 'medicabria.facilityPlanPrices.v1';

function storage(): Storage | null {
  try { return typeof localStorage === 'undefined' ? null : localStorage; } catch { return null; }
}

/** Platform-admin price edits kept offline (plan id -> whole XAF). */
export function loadPriceOverrides(): Record<string, number> {
  try {
    const raw = storage()?.getItem(STORE_KEY);
    const v = raw ? JSON.parse(raw) : {};
    return v && typeof v === 'object' ? Object.fromEntries(Object.entries(v).filter(([, n]) => Number.isInteger(n) && (n as number) >= 0)) as Record<string, number> : {};
  } catch { return {}; }
}

/** Saves an offline price edit; returns an error message or null. */
export function savePlanPrice(planId: string, monthlyFeeXaf: number): string | null {
  if (!DEFAULT_FACILITY_PLANS.some((p) => p.id === planId)) return 'Unknown plan.';
  if (!Number.isInteger(monthlyFeeXaf) || monthlyFeeXaf < 0) return 'Whole XAF only.';
  try { storage()?.setItem(STORE_KEY, JSON.stringify({ ...loadPriceOverrides(), [planId]: monthlyFeeXaf })); return null; }
  catch { return 'This browser could not store the price.'; }
}

/**
 * Plans with their current price: server price (by plan name) first, then the offline edit, then the default.
 * `serverPriceFor` is usePlanPrices().priceFor in the console; omit it offline.
 */
export function facilityPlans(serverPriceFor?: (name: string) => number | null): FacilityPlan[] {
  const overrides = loadPriceOverrides();
  return DEFAULT_FACILITY_PLANS.map((p) => {
    const server = serverPriceFor?.(p.name) ?? null;
    return { ...p, monthlyFeeXaf: server ?? overrides[p.id] ?? p.monthlyFeeXaf };
  });
}

export function planForFacilityType(type: FacilityType, serverPriceFor?: (name: string) => number | null): FacilityPlan {
  const plans = facilityPlans(serverPriceFor);
  return plans.find((p) => p.facilityType === type) ?? plans[plans.length - 1];
}

/** Cheapest facility plan price ("from 5 000 FCFA per month"). */
export function startingPriceXaf(serverPriceFor?: (name: string) => number | null): number {
  return Math.min(...facilityPlans(serverPriceFor).map((p) => p.monthlyFeeXaf));
}

/** Trial end: start + 90 days (ISO). */
export function trialEndDate(start: Date | string = new Date()): string {
  const d = new Date(start);
  return new Date(d.getTime() + TRIAL_DAYS * 86_400_000).toISOString();
}

/** Whole days left on a trial (0 once ended), or null when the tenant is not on trial / has no end date. */
export function trialDaysLeft(t: Pick<TenantHospital, 'subscriptionStatus' | 'trialEndsAt'>, now: Date = new Date()): number | null {
  if (t.subscriptionStatus !== 'trial' || !t.trialEndsAt) return null;
  const end = Date.parse(t.trialEndsAt);
  if (Number.isNaN(end)) return null;
  return Math.max(0, Math.ceil((end - now.getTime()) / 86_400_000));
}

/** "Trial — N days left" (EN/FR), or null when not on trial. */
export function trialLabel(t: Pick<TenantHospital, 'subscriptionStatus' | 'trialEndsAt'>, language?: string, now: Date = new Date()): string | null {
  const n = trialDaysLeft(t, now);
  if (n === null) return null;
  return language === 'fr' ? `Essai — ${n} jour${n === 1 ? '' : 's'} restant${n === 1 ? '' : 's'}` : `Trial — ${n} day${n === 1 ? '' : 's'} left`;
}

/** A trial whose end date has passed becomes 'active' at the plan's monthly price; anything else is returned unchanged. */
export function convertExpiredTrial<T extends TenantHospital>(t: T, now: Date = new Date(), serverPriceFor?: (name: string) => number | null): T {
  if (t.subscriptionStatus !== 'trial' || !t.trialEndsAt || Date.parse(t.trialEndsAt) > now.getTime()) return t;
  const plan = DEFAULT_FACILITY_PLANS.find((p) => p.name === t.subscriptionPlan)
    ? planForFacilityType(DEFAULT_FACILITY_PLANS.find((p) => p.name === t.subscriptionPlan)!.facilityType, serverPriceFor)
    : null;
  return { ...t, subscriptionStatus: 'active', monthlyFeeXaf: plan ? plan.monthlyFeeXaf : t.monthlyFeeXaf };
}

/** Subscription fields for a new facility of this type: status 'trial', 90-day trial, plan price (charged after the trial). */
export function newTrialSubscription(type: FacilityType, now: Date = new Date(), serverPriceFor?: (name: string) => number | null) {
  const plan = planForFacilityType(type, serverPriceFor);
  return {
    subscriptionPlan: plan.name,
    subscriptionStatus: 'trial' as const,
    trialEndsAt: trialEndDate(now),
    monthlyFeeXaf: plan.monthlyFeeXaf,
    currency: 'XAF' as const,
    billingCycle: 'monthly' as const,
  };
}

/** Whole XAF with a thin space for thousands ("5 000 FCFA"). */
export function fcfa(n: number): string {
  return `${Math.round(n).toLocaleString('en-US').replace(/,/g, ' ')} FCFA`;
}

export { FACILITY_TYPES };
