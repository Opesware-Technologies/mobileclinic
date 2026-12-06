/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * UI roles and how they are derived from the roles the server/identity provider hands us.
 * Developed by Opes Health Systems
 */
import type { AppRole, UserAccount } from '../types/index.ts';

/** All UI roles, in primary-role priority order (the first one held becomes the account's primary role). */
export const ALL_ROLES: AppRole[] = [
  'platform_admin',
  'saas_admin',
  'admin',
  'clinician',
  'triage_nurse',
  'ward_nurse',
  'pharmacist',
  'lab_technician',
  'radiographer',
  'cashier',
  'accountant',
  'hr_payroll',
  'research_officer',
  'fhir_partner',
  'patient',
];

/** Maps raw realm/membership role names to UI roles (unknown names are dropped), sorted by priority. */
export function mapServerRoles(raw: readonly string[]): AppRole[] {
  const set = new Set(raw.filter((r) => typeof r === 'string').map((r) => r.trim().toLowerCase()));
  const roles = ALL_ROLES.filter((r) => set.has(r));
  return roles;
}

/** Primary role for menus and landing. An unprovisioned identity has no application privileges. */
export function primaryRole(roles: readonly AppRole[]): AppRole {
  return ALL_ROLES.find((r) => roles.includes(r)) ?? 'unassigned';
}

/** Preserve an explicitly selected held role and recheck stored or imported account roles. */
export function rolesForAccount(user: Pick<UserAccount, 'role' | 'roles'> | null): { role: AppRole; roles: AppRole[] } {
  const raw = user && Array.isArray(user.roles) && user.roles.length ? user.roles : user ? [user.role] : [];
  const roles = mapServerRoles(raw);
  return { role: user && roles.includes(user.role) ? user.role : primaryRole(roles), roles };
}

export const ROLE_LABELS: Record<AppRole, { en: string; fr: string }> = {
  platform_admin: { en: 'Platform administrator', fr: 'Administrateur plateforme' },
  saas_admin: { en: 'SaaS administrator', fr: 'Administrateur SaaS' },
  admin: { en: 'Facility administrator', fr: 'Administrateur de l’établissement' },
  unassigned: { en: 'No assigned role', fr: 'Aucun rôle attribué' },
  ward_nurse: { en: 'Ward nurse', fr: 'Infirmier(ère) de service' },
  clinician: { en: 'Doctor', fr: 'Médecin' },
  triage_nurse: { en: 'Nurse', fr: 'Infirmier(ère)' },
  pharmacist: { en: 'Pharmacist', fr: 'Pharmacien(ne)' },
  lab_technician: { en: 'Laboratory technician', fr: 'Technicien(ne) de laboratoire' },
  radiographer: { en: 'Radiographer', fr: 'Manipulateur(trice) radio' },
  cashier: { en: 'Cashier', fr: 'Caissier(ère)' },
  accountant: { en: 'Accountant', fr: 'Comptable' },
  hr_payroll: { en: 'HR & payroll', fr: 'RH et paie' },
  research_officer: { en: 'Research officer', fr: 'Chargé(e) de recherche' },
  fhir_partner: { en: 'Integration partner', fr: 'Partenaire d’intégration' },
  patient: { en: 'Patient', fr: 'Patient' },
};
