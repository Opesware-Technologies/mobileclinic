/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Need-first, grouped menus per role. The first five reachable items also fill the mobile bottom bar.
 * Developed by Opes Health Systems
 */
import type { AppRole, FacilityType } from '../types/index.ts';
import { canSeeTab, getActiveFacilityType } from './permissions';
import { FACILITY_ADMIN_MENU, facilityLandingTab, normalizeFacilityType } from '../platform/facilityTypes';
import { TAB_BY_ID, type TabDef } from './tabs';

export type SectionKey =
  | 'today' | 'care' | 'diagnostics' | 'pharmacy' | 'finance' | 'people' | 'clinical' | 'records' | 'platform' | 'other'
  | 'customers' | 'revenue' | 'operations';

export const SECTION_LABELS: Record<SectionKey, { en: string; fr: string }> = {
  today: { en: 'Today', fr: 'Aujourd’hui' },
  care: { en: 'Patient care', fr: 'Soins aux patients' },
  diagnostics: { en: 'Laboratory and imaging', fr: 'Laboratoire et imagerie' },
  pharmacy: { en: 'Pharmacy', fr: 'Pharmacie' },
  finance: { en: 'Finance', fr: 'Finances' },
  people: { en: 'People', fr: 'Personnel' },
  clinical: { en: 'Clinical administration', fr: 'Administration clinique' },
  records: { en: 'Records and reports', fr: 'Dossiers et rapports' },
  platform: { en: 'Settings and setup', fr: 'Paramètres et mise en service' },
  customers: { en: 'Customers', fr: 'Clients' },
  revenue: { en: 'Revenue', fr: 'Revenus' },
  operations: { en: 'Operations', fr: 'Exploitation' },
  other: { en: 'Other screens', fr: 'Autres écrans' },
};

export interface MenuSection { section: SectionKey; tabs: string[] }

export const LANDING_TAB: Record<AppRole, string> = {
  clinician: 'dash-clinician',
  triage_nurse: 'dash-nurse',
  ward_nurse: 'emar',
  unassigned: 'access-pending',
  pharmacist: 'dash-pharmacist',
  lab_technician: 'dash-lab',
  radiographer: 'dash-radiographer',
  cashier: 'dash-cashier',
  accountant: 'dash-accountant',
  hr_payroll: 'dash-hr',
  admin: 'dash-admin',
  // The platform operator's own console, not the hospital dashboard (a clinic admin and the platform admin are different jobs).
  saas_admin: 'platform-admin',
  platform_admin: 'platform-admin',
  research_officer: 'dash-research',
  fhir_partner: 'dash-partner',
  patient: 'patient-portal',
};

/**
 * What each role sees in the sidebar: the handful of screens it uses day to day, most-used first.
 * A menu is NOT the permission list (that is `roles` in tabs.ts / canSeeTab): screens left out here stay reachable by URL and
 * search for a role that may open them. Simulators, launch tooling and duplicate entry points are deliberately not listed.
 */
export const ROLE_MENUS: Record<AppRole, MenuSection[]> = {
  unassigned: [],
  ward_nurse: [{ section: 'today', tabs: ['emar'] }],
  clinician: [
    { section: 'today', tabs: ['dash-clinician', 'desk-doctor', 'consult', 'ordering-desk', 'lab', 'radiology', 'facility'] },
    { section: 'care', tabs: ['ed-board', 'operating-theatre', 'directory', 'triage', 'intake', 'followups', 'scheduling-desk', 'telehealth', 'ipd', 'emar', 'handover', 'clinics', 'paediatrics', 'standards', 'cold-chain-calculators', 'my-shifts'] },
    { section: 'pharmacy', tabs: ['pharmacy'] },
    { section: 'records', tabs: ['templates', 'reports', 'alerts', 'comm', 'deid-exports', 'scheduling', 'approvals', 'rule-policies'] },
  ],
  triage_nurse: [
    { section: 'today', tabs: ['dash-nurse', 'desk-triage', 'triage', 'ipd', 'emar', 'handover'] },
    { section: 'care', tabs: ['ed-board', 'scheduling-desk', 'facility', 'standards', 'cold-chain-calculators', 'my-shifts'] },
  ],
  pharmacist: [
    { section: 'today', tabs: ['dash-pharmacist', 'desk-pharmacy', 'pharmacy', 'ordering-desk'] },
    { section: 'pharmacy', tabs: ['procurement-biomed', 'cold-chain-calculators'] },
  ],
  lab_technician: [
    { section: 'today', tabs: ['dash-lab', 'desk-lab', 'lab'] },
  ],
  radiographer: [
    { section: 'today', tabs: ['dash-radiographer', 'radiology', 'desk-imaging', 'lab'] },
  ],
  cashier: [
    { section: 'today', tabs: ['dash-cashier', 'desk-cashier', 'billing'] },
    { section: 'finance', tabs: ['insurance', 'money-controls'] },
  ],
  accountant: [
    { section: 'today', tabs: ['dash-accountant', 'billing', 'pricing-ledger', 'insurance', 'revenue-analytics'] },
    { section: 'finance', tabs: ['money-controls', 'payroll-approval'] },
  ],
  hr_payroll: [
    { section: 'today', tabs: ['dash-hr', 'hr-management', 'payroll', 'payroll-approval', 'salaries-setup'] },
  ],
  research_officer: [
    { section: 'today', tabs: ['dash-research', 'deid-exports', 'pharmacy-data-engine'] },
  ],
  fhir_partner: [
    { section: 'today', tabs: ['dash-partner', 'gateway'] },
  ],
  patient: [
    { section: 'today', tabs: ['patient-portal'] },
  ],
  admin: [
    { section: 'today', tabs: ['dash-admin', 'facility', 'approvals', 'reports', 'alerts'] },
    { section: 'clinical', tabs: ['ed-board', 'operating-theatre', 'directory', 'ipd', 'pharmacy', 'scheduling', 'scheduling-desk', 'templates', 'rule-policies', 'procurement-biomed', 'cold-chain-calculators'] },
    { section: 'finance', tabs: ['billing', 'revenue-analytics', 'insurance', 'money-controls', 'prices-setup', 'facility-offer', 'catalogue', 'pricing-ledger', 'desk-cashier'] },
    { section: 'people', tabs: ['hr-management', 'payroll', 'payroll-approval', 'salaries-setup', 'user-memberships', 'rbac', 'access-audit-log'] },
    { section: 'platform', tabs: ['admin-hub', 'facility-settings', 'system', 'go-live', 'api-access', 'gateway', 'data-import', 'sync', 'sync-review', 'deid-exports', 'pharmacy-data-engine'] },
  ],
  // The platform console: its own structure (customers, revenue, operations), not the hospital menu.
  saas_admin: [
    { section: 'today', tabs: ['platform-admin'] },
    { section: 'customers', tabs: ['platform-hospitals', 'tenant-onboarding'] },
    { section: 'revenue', tabs: ['platform-subscriptions', 'platform-pricing'] },
    { section: 'operations', tabs: ['platform-features', 'platform-activity', 'platform-audit', 'access-audit-log', 'system', 'gateway', 'deid-exports', 'pharmacy-data-engine', 'rule-policies', 'approvals', 'vps-operations'] },
  ],
  platform_admin: [
    { section: 'today', tabs: ['platform-admin'] },
    { section: 'customers', tabs: ['platform-hospitals', 'tenant-onboarding', 'master-catalogue'] },
    { section: 'revenue', tabs: ['platform-subscriptions', 'platform-pricing'] },
    { section: 'operations', tabs: ['platform-features', 'platform-activity', 'platform-audit', 'access-audit-log', 'rule-policies', 'go-live', 'vps-operations'] },
  ],
};

export interface ResolvedSection { section: SectionKey; items: TabDef[] }

/**
 * Menu for an account: the primary role's need-first menu, then any screen another held role adds (in that role's order),
 * filtered by canSeeTab and de-duplicated.
 */
export function menuFor(primary: AppRole, roles: readonly AppRole[], facilityType: FacilityType = getActiveFacilityType()): ResolvedSection[] {
  const all = roles.includes(primary) ? roles : [primary, ...roles];
  const seen = new Set<string>();
  const ft = normalizeFacilityType(facilityType);
  // A pharmacy / imaging centre / laboratory admin gets that business's own menu; every item still goes through canSeeTab.
  const menuOf = (r: AppRole): MenuSection[] => (r === 'admin' && FACILITY_ADMIN_MENU[ft]) || ROLE_MENUS[r];
  const take = (ids: string[]) => ids.filter((id) => {
    if (seen.has(id) || !TAB_BY_ID[id] || !canSeeTab(all, id, ft)) return false;
    seen.add(id);
    return true;
  }).map((id) => TAB_BY_ID[id]);
  const out: ResolvedSection[] = [];
  for (const s of menuOf(primary)) {
    const items = take(s.tabs);
    if (items.length) out.push({ section: s.section, items });
  }
  const extra = all.filter((r) => r !== primary).flatMap((r) => menuOf(r).flatMap((s) => s.tabs));
  const extraItems = take(extra);
  if (extraItems.length) out.push({ section: 'other', items: extraItems });
  return out;
}

/** Top five need-first screens for the mobile bottom bar (flagged screens whose module is OFF are skipped). */
export function bottomBarTabs(primary: AppRole, roles: readonly AppRole[], flagOn: (f: string) => boolean = () => true, facilityType: FacilityType = getActiveFacilityType()): TabDef[] {
  return menuFor(primary, roles, facilityType).flatMap((s) => s.items).filter((t) => !t.flag || flagOn(t.flag)).slice(0, 5);
}

/** Landing screen of a role; in a pharmacy / imaging centre / laboratory the admin lands on that type's dashboard. */
export function landingTab(primary: AppRole, facilityType: FacilityType = getActiveFacilityType()): string {
  return facilityLandingTab(facilityType, primary) ?? LANDING_TAB[primary];
}

export interface SystemNavGroup {
  id: 'access' | 'infrastructure' | 'operations';
  en: string;
  fr: string;
  items: TabDef[];
}

export interface HeaderNavigation {
  /** Highest-traffic daily operational modules for the user's role (ordered by priority). */
  primary: TabDef[];
  /** Administrative & system governance screens grouped logically for the 'System' dropdown. */
  systemGroups: SystemNavGroup[];
}

const SYSTEM_GROUP_DEFS: ReadonlyArray<{
  id: SystemNavGroup['id'];
  en: string;
  fr: string;
  tabs: ReadonlyArray<string>;
}> = [
  {
    id: 'access',
    en: 'Access & Governance',
    fr: 'Accès et gouvernance',
    tabs: ['admin-hub', 'facility-settings', 'user-memberships', 'rbac', 'access-audit-log', 'platform-audit'],
  },
  {
    id: 'infrastructure',
    en: 'Infrastructure & Sync',
    fr: 'Infrastructure et synchronisation',
    tabs: ['system', 'go-live', 'api-access', 'gateway', 'sync', 'sync-review', 'data-import', 'vps-operations'],
  },
  {
    id: 'operations',
    en: 'Policies & Operations',
    fr: 'Politiques et exploitation',
    tabs: ['rule-policies', 'platform-features', 'platform-activity', 'deid-exports', 'pharmacy-data-engine'],
  },
];

const SYSTEM_TAB_IDS = new Set<string>(SYSTEM_GROUP_DEFS.flatMap((g) => g.tabs));

/**
 * Computes role-scoped header navigation:
 * - `primary`: up to `maxPrimary` high-traffic operational modules (never administrative/system utilities).
 * - `systemGroups`: permitted administrative functions organized into logical sub-groups for the 'System' dropdown.
 */
export function headerNavigationFor(
  primaryRole: AppRole,
  roles: readonly AppRole[],
  facilityType: FacilityType = getActiveFacilityType(),
  maxPrimary = 4,
  flagOn: (f: string) => boolean = () => true,
): HeaderNavigation {
  const sections = menuFor(primaryRole, roles, facilityType);
  // Same rule as the sidebar and the bottom bar: a server-only screen is listed only while its module is on.
  const allPermitted = sections.flatMap((s) => s.items).filter((t) => !t.flag || flagOn(t.flag));
  const permittedById = new Map<string, TabDef>(allPermitted.map((t) => [t.id, t]));

  const primary = allPermitted
    .filter((item) => !SYSTEM_TAB_IDS.has(item.id))
    .slice(0, maxPrimary);

  const systemGroups: SystemNavGroup[] = [];
  for (const group of SYSTEM_GROUP_DEFS) {
    const items = group.tabs
      .map((id) => permittedById.get(id))
      .filter((item): item is TabDef => Boolean(item));
    if (items.length > 0) {
      systemGroups.push({
        id: group.id,
        en: group.en,
        fr: group.fr,
        items,
      });
    }
  }

  return { primary, systemGroups };
}

