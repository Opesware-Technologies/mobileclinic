/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Facility types (pure data, no React): what each kind of facility gets — its screens, its roles and its landing dashboard.
 * Hospitals, health centres and clinics keep the full hospital scope. A pharmacy, an imaging centre or a laboratory only gets the
 * screens needed to run that business. Enforced in ONE place: canSeeTab (src/navigation/permissions.ts) intersects role permissions
 * with screensFor(type), and menuFor / landingTab use the same data.
 * Developed by Opes Health Systems
 */
import type { AppRole, FacilityType, TenantHospital } from '../types/index.ts';

export type { FacilityType };

export const FACILITY_TYPES: readonly FacilityType[] = ['health_centre', 'clinic', 'hospital', 'pharmacy', 'laboratory', 'imaging_centre'];

export const FACILITY_TYPE_LABELS: Record<FacilityType, { en: string; fr: string }> = {
  hospital: { en: 'Hospital', fr: 'Hôpital' },
  health_centre: { en: 'Health centre', fr: 'Centre de santé' },
  clinic: { en: 'Clinic', fr: 'Clinique' },
  pharmacy: { en: 'Pharmacy', fr: 'Pharmacie' },
  imaging_centre: { en: 'Imaging centre', fr: 'Centre d’imagerie' },
  laboratory: { en: 'Laboratory', fr: 'Laboratoire' },
};

export function facilityTypeLabel(type: FacilityType | undefined | null, language?: string): string {
  const l = FACILITY_TYPE_LABELS[normalizeFacilityType(type)];
  return language === 'fr' ? l.fr : l.en;
}

/** Landing dashboards that exist only for one facility type (registered in src/navigation/tabs.ts). */
export const FACILITY_DASHBOARD_TABS: Record<'pharmacy' | 'imaging_centre' | 'laboratory', string> = {
  pharmacy: 'dash-pharmacy',
  imaging_centre: 'dash-imaging',
  laboratory: 'dash-laboratory',
};

const FINANCE = ['desk-cashier', 'billing', 'insurance', 'money-controls', 'prices-setup', 'catalogue', 'pricing-ledger', 'dash-cashier', 'dash-accountant'];
const ADMIN = ['reports', 'user-memberships', 'rbac', 'facility-settings', 'hr-management', 'payroll', 'payroll-approval', 'system'];

/**
 * Screens per scoped facility type. null = full hospital scope (every screen except other types' dashboards).
 * Patient lookup uses the patient directory (it also registers new patients).
 */
const SCOPED_SCREENS: Record<FacilityType, readonly string[] | null> = {
  hospital: null,
  health_centre: null,
  clinic: null,
  pharmacy: ['dash-pharmacy', 'dash-pharmacist', 'desk-pharmacy', 'ordering-desk', 'pharmacy', 'directory', 'my-shifts', ...FINANCE, ...ADMIN],
  imaging_centre: ['dash-imaging', 'dash-radiographer', 'radiology', 'desk-imaging', 'lab', 'directory', 'my-shifts', ...FINANCE, ...ADMIN],
  laboratory: ['dash-laboratory', 'dash-lab', 'desk-lab', 'lab', 'directory', 'my-shifts', ...FINANCE, ...ADMIN],
};

/** Roles a facility of this type can hold (staff accounts). null = every hospital role. */
export const FACILITY_ROLES: Record<FacilityType, readonly AppRole[] | null> = {
  hospital: null,
  health_centre: null,
  clinic: null,
  pharmacy: ['admin', 'pharmacist', 'cashier', 'accountant'],
  // The clinician is the reporting radiologist.
  imaging_centre: ['admin', 'radiographer', 'clinician', 'cashier', 'accountant'],
  laboratory: ['admin', 'lab_technician', 'cashier', 'accountant'],
};

/** Roles whose screens are never limited by a facility type (the platform operator's console). */
export const PLATFORM_ROLES: readonly AppRole[] = ['saas_admin', 'platform_admin'];

const ALL_FACILITY_DASHBOARDS = new Set(Object.values(FACILITY_DASHBOARD_TABS));

export function normalizeFacilityType(type: string | undefined | null): FacilityType {
  return (FACILITY_TYPES as readonly string[]).includes(type ?? '') ? (type as FacilityType) : 'hospital';
}

/** True for the types that keep the full hospital scope. */
export function isHospitalScope(type: FacilityType | undefined | null): boolean {
  return SCOPED_SCREENS[normalizeFacilityType(type)] === null;
}

/** Screens a facility type includes, or null when it has the full hospital scope. */
export function screensFor(type: FacilityType | undefined | null): readonly string[] | null {
  return SCOPED_SCREENS[normalizeFacilityType(type)];
}

/** Whether a facility of this type includes the screen (canonical id or a dynamic reg-/clin- module id). */
export function facilityIncludesTab(type: FacilityType | undefined | null, tabId: string): boolean {
  const ft = normalizeFacilityType(type);
  const set = SCOPED_SCREENS[ft];
  if (set === null) return !ALL_FACILITY_DASHBOARDS.has(tabId);
  return set.includes(tabId);
}

/** Admin menu for a scoped facility type (sections of tab ids), or null to use the role's usual menu. */
export const FACILITY_ADMIN_MENU: Record<FacilityType, { section: 'today' | 'pharmacy' | 'diagnostics' | 'finance' | 'people' | 'platform'; tabs: string[] }[] | null> = {
  hospital: null,
  health_centre: null,
  clinic: null,
  pharmacy: [
    { section: 'today', tabs: ['dash-pharmacy', 'desk-pharmacy', 'ordering-desk', 'pharmacy', 'directory', 'reports'] },
    { section: 'finance', tabs: ['desk-cashier', 'billing', 'insurance', 'money-controls', 'prices-setup', 'catalogue', 'pricing-ledger'] },
    { section: 'people', tabs: ['hr-management', 'payroll', 'payroll-approval', 'user-memberships', 'rbac'] },
    { section: 'platform', tabs: ['facility-settings', 'system'] },
  ],
  imaging_centre: [
    { section: 'today', tabs: ['dash-imaging', 'radiology', 'desk-imaging', 'directory', 'reports'] },
    { section: 'finance', tabs: ['desk-cashier', 'billing', 'insurance', 'money-controls', 'prices-setup', 'catalogue', 'pricing-ledger'] },
    { section: 'people', tabs: ['hr-management', 'payroll', 'payroll-approval', 'user-memberships', 'rbac'] },
    { section: 'platform', tabs: ['facility-settings', 'system'] },
  ],
  laboratory: [
    { section: 'today', tabs: ['dash-laboratory', 'desk-lab', 'lab', 'directory', 'reports'] },
    { section: 'finance', tabs: ['desk-cashier', 'billing', 'insurance', 'money-controls', 'prices-setup', 'catalogue', 'pricing-ledger'] },
    { section: 'people', tabs: ['hr-management', 'payroll', 'payroll-approval', 'user-memberships', 'rbac'] },
    { section: 'platform', tabs: ['facility-settings', 'system'] },
  ],
};

/**
 * Landing screen for a role in a facility type, or null to use the role's usual landing (LANDING_TAB).
 * A scoped facility's admin lands on that type's dashboard; the imaging centre's reporting radiologist lands on the worklist.
 */
export function facilityLandingTab(type: FacilityType | undefined | null, role: AppRole): string | null {
  const ft = normalizeFacilityType(type);
  if (isHospitalScope(ft) || PLATFORM_ROLES.includes(role)) return null;
  const dash = FACILITY_DASHBOARD_TABS[ft as keyof typeof FACILITY_DASHBOARD_TABS];
  if (role === 'admin') return dash;
  if (ft === 'imaging_centre' && role === 'clinician') return 'radiology';
  return null;
}

/** Facility type of a tenant record: the stored value, else derived from its category / name (CSI / CMA = health centre). */
export function facilityTypeOfTenant(t: Pick<TenantHospital, 'category' | 'name'> & { facilityType?: FacilityType }): FacilityType {
  if (t.facilityType) return normalizeFacilityType(t.facilityType);
  const c = `${t.category ?? ''} ${t.name ?? ''}`;
  if (/pharmac/i.test(t.category ?? '')) return 'pharmacy';
  if (/imaging|imagerie/i.test(t.category ?? '')) return 'imaging_centre';
  if (/laborato/i.test(t.category ?? '')) return 'laboratory';
  if (/^clinic$/i.test(t.category ?? '')) return 'clinic';
  if (/\bCSI\b|\bCMA\b|health centre|centre de santé/i.test(c)) return 'health_centre';
  return 'hospital';
}

/** Tenant category written for a new facility of this type. */
export const CATEGORY_FOR_TYPE: Record<FacilityType, TenantHospital['category']> = {
  hospital: 'District Hospital',
  health_centre: 'Integrated Health Centre (CSI)',
  clinic: 'Clinic',
  pharmacy: 'Pharmacy',
  imaging_centre: 'Imaging Centre',
  laboratory: 'Laboratory',
};
