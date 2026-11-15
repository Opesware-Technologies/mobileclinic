/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Thin salary data layer (D617). Today: the offline store. When the backend salary-config endpoints are on main, replace these three
 * functions (nothing else in the UI knows where salaries live).
 */
import { offlineDb } from '../db/offlineSqlEngine.ts';
import type { SalaryProfile, StaffEmployee } from '../types/index.ts';

export const loadSalaryData = (): { staff: StaffEmployee[]; profiles: SalaryProfile[] } => ({ staff: offlineDb.getStaffEmployees(), profiles: offlineDb.getSalaryProfiles() });
export const saveSalaryProfile = (p: Omit<SalaryProfile, 'updatedAt'>): SalaryProfile => offlineDb.upsertSalaryProfile(p);
export const salaryFor = (employeeId: string): SalaryProfile | undefined => offlineDb.getSalaryProfile(employeeId);
