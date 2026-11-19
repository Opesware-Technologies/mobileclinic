/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Need-first, grouped menus per role. The first five reachable items also fill the mobile bottom bar.
 * Developed by Opes Health Systems
 */
import type { AppRole } from '../types/index.ts';
import { canSeeTab } from './permissions';
import { TAB_BY_ID, type TabDef } from './tabs';

export type SectionKey =
  | 'today' | 'care' | 'diagnostics' | 'pharmacy' | 'finance' | 'people' | 'clinical' | 'records' | 'platform' | 'other';

export const SECTION_LABELS: Record<SectionKey, { en: string; fr: string }> = {
  today: { en: 'Today', fr: 'Aujourd’hui' },
  care: { en: 'Patient care', fr: 'Soins aux patients' },
  diagnostics: { en: 'Laboratory and imaging', fr: 'Laboratoire et imagerie' },
  pharmacy: { en: 'Pharmacy', fr: 'Pharmacie' },
  finance: { en: 'Finance', fr: 'Finances' },
  people: { en: 'People', fr: 'Personnel' },
  clinical: { en: 'Clinical administration', fr: 'Administration clinique' },
  records: { en: 'Records and reports', fr: 'Dossiers et rapports' },
  platform: { en: 'Platform and integration', fr: 'Plateforme et intégration' },
  other: { en: 'Other screens', fr: 'Autres écrans' },
};

export interface MenuSection { section: SectionKey; tabs: string[] }

export const LANDING_TAB: Record<AppRole, string> = {
  clinician: 'dash-clinician',
  triage_nurse: 'dash-nurse',
  pharmacist: 'dash-pharmacist',
  lab_technician: 'dash-lab',
  radiographer: 'radiology',
  cashier: 'dash-cashier',
  accountant: 'dash-accountant',
  hr_payroll: 'dash-hr',
  admin: 'dash-admin',
  saas_admin: 'dash-admin',
  platform_admin: 'dash-admin',
  research_officer: 'deid-exports',
  fhir_partner: 'gateway',
  patient: 'patient-portal',
};

export const ROLE_MENUS: Record<AppRole, MenuSection[]> = {
  clinician: [
    { section: 'today', tabs: ['dash-clinician', 'desk-doctor', 'consult', 'ordering-desk', 'lab', 'radiology', 'facility'] },
    { section: 'care', tabs: ['directory', 'triage', 'intake', 'followups', 'scheduling-desk', 'telehealth', 'ipd', 'acute-java-hub', 'clinics', 'mobile', 'standards'] },
    { section: 'pharmacy', tabs: ['pharmacy'] },
    { section: 'records', tabs: ['templates', 'reports', 'alerts', 'comm', 'deid-exports', 'scheduling', 'approvals', 'rule-policies'] },
  ],
  triage_nurse: [
    { section: 'today', tabs: ['dash-nurse', 'desk-triage', 'triage', 'intake', 'ipd'] },
    { section: 'care', tabs: ['scheduling-desk', 'desk-admission', 'facility', 'mobile', 'standards'] },
  ],
  pharmacist: [
    { section: 'today', tabs: ['dash-pharmacist', 'desk-pharmacy', 'pharmacy', 'ordering-desk'] },
  ],
  lab_technician: [
    { section: 'today', tabs: ['dash-lab', 'desk-lab', 'lab'] },
  ],
  radiographer: [
    { section: 'today', tabs: ['radiology', 'dash-lab', 'desk-imaging', 'lab'] },
  ],
  cashier: [
    { section: 'today', tabs: ['dash-cashier', 'desk-cashier', 'billing'] },
    { section: 'finance', tabs: ['insurance', 'money-controls'] },
  ],
  accountant: [
    { section: 'today', tabs: ['dash-accountant', 'billing', 'pricing-ledger', 'insurance'] },
    { section: 'finance', tabs: ['money-controls', 'payroll-approval'] },
  ],
  hr_payroll: [
    { section: 'today', tabs: ['dash-hr', 'hr-management', 'payroll', 'payroll-approval', 'salaries-setup'] },
  ],
  research_officer: [
    { section: 'today', tabs: ['deid-exports', 'pharmacy-data-engine'] },
  ],
  fhir_partner: [
    { section: 'today', tabs: ['gateway'] },
  ],
  patient: [
    { section: 'today', tabs: ['patient-portal'] },
  ],
  admin: [
    { section: 'today', tabs: ['dash-admin', 'facility', 'approvals', 'reports', 'alerts'] },
    { section: 'clinical', tabs: ['directory', 'ipd', 'lab', 'pharmacy', 'scheduling', 'scheduling-desk', 'templates', 'platform-multipliers', 'rule-policies'] },
    { section: 'finance', tabs: ['billing', 'insurance', 'money-controls', 'prices-setup', 'catalogue', 'pricing-ledger', 'desk-cashier'] },
    { section: 'people', tabs: ['hr-management', 'payroll', 'payroll-approval', 'salaries-setup', 'user-memberships', 'rbac'] },
    { section: 'platform', tabs: ['admin-hub', 'facility-settings', 'go-live', 'audsaas', 'api-access', 'gateway', 'data-import', 'sync', 'sync-review', 'deid-exports', 'pharmacy-data-engine', 'system'] },
  ],
  saas_admin: [
    { section: 'today', tabs: ['dash-admin', 'platform-admin', 'tenant-onboarding', 'platform-pricing', 'approvals'] },
    { section: 'platform', tabs: ['gateway', 'pharmacy-data-engine', 'deid-exports', 'audsaas', 'rule-policies', 'platform-multipliers', 'system'] },
    { section: 'clinical', tabs: ['facility', 'admin-hub', 'billing'] },
  ],
  platform_admin: [
    { section: 'today', tabs: ['dash-admin', 'platform-admin', 'tenant-onboarding', 'platform-pricing', 'go-live'] },
    { section: 'platform', tabs: ['rule-policies'] },
  ],
};

export interface ResolvedSection { section: SectionKey; items: TabDef[] }

/**
 * Menu for an account: the primary role's need-first menu, then any screen another held role adds (in that role's order),
 * filtered by canSeeTab and de-duplicated.
 */
export function menuFor(primary: AppRole, roles: readonly AppRole[]): ResolvedSection[] {
  const all = roles.includes(primary) ? roles : [primary, ...roles];
  const seen = new Set<string>();
  const take = (ids: string[]) => ids.filter((id) => {
    if (seen.has(id) || !TAB_BY_ID[id] || !canSeeTab(all, id)) return false;
    seen.add(id);
    return true;
  }).map((id) => TAB_BY_ID[id]);
  const out: ResolvedSection[] = [];
  for (const s of ROLE_MENUS[primary]) {
    const items = take(s.tabs);
    if (items.length) out.push({ section: s.section, items });
  }
  const extra = all.filter((r) => r !== primary).flatMap((r) => ROLE_MENUS[r].flatMap((s) => s.tabs));
  const extraItems = take(extra);
  if (extraItems.length) out.push({ section: 'other', items: extraItems });
  return out;
}

/** Top five need-first screens for the mobile bottom bar (flagged screens whose module is OFF are skipped). */
export function bottomBarTabs(primary: AppRole, roles: readonly AppRole[], flagOn: (f: string) => boolean = () => true): TabDef[] {
  return menuFor(primary, roles).flatMap((s) => s.items).filter((t) => !t.flag || flagOn(t.flag)).slice(0, 5);
}

export function landingTab(primary: AppRole): string {
  return LANDING_TAB[primary];
}
