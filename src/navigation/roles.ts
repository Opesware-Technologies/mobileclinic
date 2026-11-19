/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * UI roles and how they are derived from the roles the server/identity provider hands us.
 * Developed by Opes Health Systems
 */
import type { AppRole } from '../types/index.ts';

/** All UI roles, in primary-role priority order (the first one held becomes the account's primary role). */
export const ALL_ROLES: AppRole[] = [
  'platform_admin',
  'saas_admin',
  'admin',
  'clinician',
  'triage_nurse',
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

/**
 * 'accountant' is a UI role only: the server has no accountant realm role yet. An account gets it when the identity provider
 * sends an 'accountant' realm role; its screens are limited to those the server already opens to cashier or hr_payroll.
 */
export const ACCOUNTANT_SERVER_EQUIVALENT: AppRole[] = ['cashier', 'hr_payroll'];

/** Maps raw realm/membership role names to UI roles (unknown names are dropped), sorted by priority. */
export function mapServerRoles(raw: readonly string[]): AppRole[] {
  const set = new Set(raw.map((r) => r.trim().toLowerCase()));
  const roles = ALL_ROLES.filter((r) => set.has(r));
  return roles;
}

/** Primary role for menus and landing; defaults to clinician as before when nothing is recognised. */
export function primaryRole(roles: readonly AppRole[]): AppRole {
  return ALL_ROLES.find((r) => roles.includes(r)) ?? 'clinician';
}

export const ROLE_LABELS: Record<AppRole, { en: string; fr: string }> = {
  platform_admin: { en: 'Platform administrator', fr: 'Administrateur plateforme' },
  saas_admin: { en: 'SaaS administrator', fr: 'Administrateur SaaS' },
  admin: { en: 'Facility administrator', fr: 'Administrateur de l’établissement' },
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
