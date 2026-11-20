/**
 * Contract types re-used from the web app's generated OpenAPI types (openapi/opes-v1.json -> src/api/generated/opes-v1.d.ts),
 * so the mobile app and the server stay on one contract. Type-only import: nothing from the web bundle is shipped.
 */
import type { components } from '../../../src/api/generated/opes-v1';

type S = components['schemas'];
export type ProblemDetail = S['ProblemDetail'];
export type IdentityMe = S['IdentityMe'];
export type Patient = S['Patient'];
export type PatientInput = S['PatientInput'];
export type Encounter = S['Encounter'];
export type Vitals = S['Vitals'];
export type TriageRequest = S['TriageRequest'];
export type EmarTask = S['EmarTask'];
export type EmarOrder = S['EmarOrder'];
export type EmarOrderWithTasks = S['EmarOrderWithTasks'];
export type EmarAdministerRequest = S['EmarAdministerRequest'];
export type EmarNotGivenRequest = S['EmarNotGivenRequest'];
export type EmarSafetyCheck = S['EmarSafetyCheck'];
export type EmarWitnessGrant = S['EmarWitnessGrant'];
export type LabOrder = S['LabOrder'];
export type WorkItem = S['WorkItem'];
export type ClinicianInboxTask = S['ClinicianInboxTask'];
export type ClinicianInboxSummary = S['ClinicianInboxSummary'];
export type Invoice = S['Invoice'];
export type PortalPatient = S['PortalPatient'];
export type PortalPatientList = S['PortalPatientList'];

/** Queue tickets are an open object in the contract (G1FlowPage); these are the fields the web reads (src/api/schedulingApi.ts). */
export interface QueueTicket {
  id: string; label?: string; token?: string; patientId?: string; patientName?: string; servicePointCode?: string;
  status: string; waitMinutes?: number | null; targetState?: string; version?: number; [k: string]: unknown;
}
export type TicketAction = 'call' | 'serve' | 'route' | 'exit';

export interface Page<T> { items: T[]; nextCursor?: string | null }
