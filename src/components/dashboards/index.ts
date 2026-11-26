/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Role landing dashboards (tab ids dash-<role> are wired by the navigation).
 */
export { NurseDashboard, ClinicianDashboard, PharmacistDashboard, LabDashboard } from './clinical';
export { CashierDashboard, AccountantDashboard, HrDashboard, AdminDashboard } from './business';
export type { DashboardProps } from './kit';
export { RadiographerDashboard, ResearchDashboard, PartnerDashboard, PlatformExecutiveAnalytics, PatientCommandStrip } from './specialized';
