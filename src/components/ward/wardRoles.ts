/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Who may see each ward / eMAR action. Mirrors the server role lists (src/test/resources/authz/expected-roles.json) so a button is shown
 * only when the server would accept it. The same rules apply in device-only mode, so a nurse never sees an action she could not do on the server.
 */
import type { AppRole } from '../../types/index';

/** POST /inpatient-acute/admissions */
export const ADMIT_ROLES: readonly AppRole[] = ['clinician'];
/** POST /inpatient-acute/admissions/{id}/discharge */
export const DISCHARGE_ROLES: readonly AppRole[] = ['admin', 'clinician'];
/** POST /inpatient-acute/beds/{id}/clean */
export const CLEAN_ROLES: readonly AppRole[] = ['clinician'];
/** POST /inpatient-acute/admissions/{id}/transfer */
export const TRANSFER_ROLES: readonly AppRole[] = ['clinician', 'triage_nurse'];
/** POST nursing notes, NEWS2 evaluation and nursing form records (fluid balance, care plan). */
export const NURSING_WRITE_ROLES: readonly AppRole[] = ['admin', 'clinician', 'triage_nurse'];
/** POST /orders-medication/emar/orders (EmarService ORDER_ROLES). */
export const EMAR_ORDER_ROLES: readonly AppRole[] = ['clinician'];
/** POST administer / not-given / witness. */
export const EMAR_GIVE_ROLES: readonly AppRole[] = ['clinician', 'triage_nurse', 'ward_nurse'];
/** PUT /orders-medication/emar/witness-pin */
export const WITNESS_PIN_ROLES: readonly AppRole[] = ['clinician', 'triage_nurse', 'ward_nurse'];

export const hasAnyRole = (roles: readonly AppRole[], allowed: readonly AppRole[]): boolean => roles.some((r) => allowed.includes(r));

/** Every role of the signed-in account (falls back to the primary role). */
export function rolesOf(auth: { roles?: AppRole[] | null; currentUser?: { role?: AppRole; roles?: AppRole[] } | null }): AppRole[] {
  if (auth.roles && auth.roles.length) return auth.roles;
  if (auth.currentUser?.roles && auth.currentUser.roles.length) return auth.currentUser.roles;
  return auth.currentUser?.role ? [auth.currentUser.role] : [];
}
/** POST /inpatient-acute/admissions/{id}/structured-discharge (bed controls ON). */
export const STRUCTURED_DISCHARGE_ROLES: readonly AppRole[] = ['clinician'];
/** POST /inpatient-acute/census-signoffs (bed controls ON). */
export const CENSUS_SIGN_ROLES: readonly AppRole[] = ['admin', 'clinician', 'triage_nurse'];
/** POST /outpatient-clinical/progress-notes and /progress-notes/{id}/sign. */
export const PROGRESS_NOTE_WRITE_ROLES: readonly AppRole[] = ['clinician'];
/** GET /outpatient-clinical/patients/{patientId}/progress-notes. */
export const PROGRESS_NOTE_READ_ROLES: readonly AppRole[] = ['clinician', 'triage_nurse'];
/** POST /hospital-operations/admission-requests and /worklist-items/{id}/bed-assignment. */
export const ADMISSION_REQUEST_ROLES: readonly AppRole[] = ['admin', 'clinician'];
/** POST /diagnostics/lab-orders and /diagnostics/radiology-studies. */
export const DIAGNOSTIC_ORDER_ROLES: readonly AppRole[] = ['clinician'];
/** POST /inpatient-acute/icu-flowsheets (GET also saas_admin). */
export const ICU_FLOWSHEET_ROLES: readonly AppRole[] = ['admin', 'clinician'];
