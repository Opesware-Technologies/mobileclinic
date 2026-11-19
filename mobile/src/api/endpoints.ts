/**
 * The /api/v1 operations the app uses. Every path here exists in openapi/opes-v1.json; screens whose endpoint does
 * not exist render "Not available yet" instead (see src/ui/NotAvailable.tsx).
 */
import type { ApiClient } from './client';
import type {
  ClinicianInboxSummary, ClinicianInboxTask, EmarAdministerRequest, EmarNotGivenRequest, EmarOrderWithTasks, EmarTask,
  Encounter, IdentityMe, Invoice, LabOrder, Page, Patient, PatientInput, PortalPatient, PortalPatientList, QueueTicket,
  TicketAction, TriageRequest, WorkItem,
} from './types';
import type { WorkQueue } from '../auth/roles';

const e = encodeURIComponent;

export const paths = {
  me: '/api/v1/platform/identity/me',
  patients: '/api/v1/patient-access/patients',
  patient: (id: string) => `/api/v1/patient-access/patients/${e(id)}`,
  encounters: '/api/v1/outpatient-clinical/encounters',
  encounter: (id: string) => `/api/v1/outpatient-clinical/encounters/${e(id)}`,
  vitalsHistory: (patientId: string) => `/api/v1/outpatient-clinical/patients/${e(patientId)}/vitals-history`,
  tickets: '/api/v1/outpatient-clinical/patient-queue/tickets',
  ticketTransition: (id: string) => `/api/v1/outpatient-clinical/patient-queue/tickets/${e(id)}/transitions`,
  nursingPreconsults: '/api/v1/outpatient-clinical/nursing/preconsults',
  emarTasks: '/api/v1/orders-medication/emar/administrations',
  emarOrder: (id: string) => `/api/v1/orders-medication/emar/orders/${e(id)}`,
  emarAdminister: (id: string) => `/api/v1/orders-medication/emar/administrations/${e(id)}/administer`,
  emarNotGiven: (id: string) => `/api/v1/orders-medication/emar/administrations/${e(id)}/not-given`,
  labOrders: '/api/v1/diagnostics/lab-orders',
  labOrder: (id: string) => `/api/v1/diagnostics/lab-orders/${e(id)}`,
  workQueue: (q: WorkQueue) => `/api/v1/hospital-operations/queues/${e(q)}`,
  dispense: (id: string) => `/api/v1/hospital-operations/worklist-items/${e(id)}/dispense`,
  inboxTasks: '/api/v1/outpatient-clinical/clinician-inbox-tasks',
  inboxSummary: '/api/v1/outpatient-clinical/clinician-inbox-tasks/summary',
  inboxSign: (id: string) => `/api/v1/outpatient-clinical/clinician-inbox-tasks/${e(id)}/sign`,
  notifications: '/api/v1/patient-engagement/notifications',
  invoices: '/api/v1/revenue-cycle/invoices',
  portalPatients: '/api/v1/patient-access/portal/patients',
  portalPatient: (id: string) => `/api/v1/patient-access/portal/patients/${e(id)}`,
} as const;

export interface VitalsHistoryPoint { recordedAt?: string; source?: string; vitals: Record<string, number | string | null | undefined>; [k: string]: unknown }

export function endpoints(c: ApiClient) {
  return {
    me: () => c.get<IdentityMe>(paths.me),

    searchPatients: (q: string, cursor?: string) => c.get<Page<Patient>>(paths.patients, { q, cursor, limit: 25 }),
    getPatient: (id: string) => c.get<Patient>(paths.patient(id)),
    registerPatient: (input: PatientInput, key: string) => c.create<Patient>(paths.patients, input, key),
    patientEncounters: (patientId: string) => c.get<Page<Encounter>>(paths.encounters, { patientId, limit: 20 }),
    getEncounter: (id: string) => c.get<Encounter>(paths.encounter(id)),
    vitalsHistory: (patientId: string) => c.get<Page<VitalsHistoryPoint>>(paths.vitalsHistory(patientId), { limit: 20 }),

    tickets: (q: { facilityId?: string; status?: string } = {}) => c.get<Page<QueueTicket>>(paths.tickets, { ...q, limit: 50 }),
    transitionTicket: (id: string, action: TicketAction, version: number) =>
      c.post<QueueTicket>(paths.ticketTransition(id), { action }, { ifMatch: version }),

    emarDue: (dueBefore: string) => c.get<EmarTask[]>(paths.emarTasks, { status: 'scheduled', dueBefore, limit: 100 }),
    emarOrder: (id: string) => c.get<EmarOrderWithTasks>(paths.emarOrder(id)),
    emarAdminister: (id: string, body: EmarAdministerRequest, key: string) => c.create<EmarTask>(paths.emarAdminister(id), body, key),
    emarNotGiven: (id: string, body: EmarNotGivenRequest) => c.post<EmarTask>(paths.emarNotGiven(id), body),

    labOrders: (status?: string) => c.get<Page<LabOrder>>(paths.labOrders, { status, limit: 50 }),
    labOrder: (id: string) => c.get<LabOrder>(paths.labOrder(id)),
    labOrdersFor: (patientId: string) => c.get<Page<LabOrder>>(paths.labOrders, { patientId, limit: 50 }),
    emarFor: (patientId: string) => c.get<EmarTask[]>(paths.emarTasks, { patientId, limit: 100 }),
    invoicesFor: (patientId: string) => c.get<Page<Invoice>>(paths.invoices, { patientId, limit: 50 }),

    workQueue: (q: WorkQueue) => c.get<Page<WorkItem>>(paths.workQueue(q), { status: 'open', limit: 50 }),
    dispense: (id: string) => c.post<WorkItem>(paths.dispense(id)),

    inboxTasks: () => c.get<Page<ClinicianInboxTask>>(paths.inboxTasks, { status: 'pending', limit: 50 }),
    inboxSummary: () => c.get<ClinicianInboxSummary>(paths.inboxSummary),
    notifications: () => c.get<Page<Record<string, unknown>>>(paths.notifications, { limit: 50 }),
    invoices: (status?: string) => c.get<Page<Invoice>>(paths.invoices, { status, limit: 50 }),

    portalPatients: () => c.get<PortalPatientList>(paths.portalPatients),
    portalPatient: (id: string) => c.get<PortalPatient>(paths.portalPatient(id)),
  };
}
export type Endpoints = ReturnType<typeof endpoints>;

/** Body of POST nursing/preconsults (acuity is computed by the server, never sent). */
export type TriageInput = TriageRequest;

/**
 * Patient-portal reads. Each is scoped server-side to patients linked to the caller's account (PortalService.requireLinkedJoined):
 * an unlinked id answers 404. Shapes are kept loose here; the screens read only display fields.
 */
export type PortalRow = Record<string, unknown> & { id: string };
export const portalPaths = {
  appointments: (pid: string) => `/api/v1/patient-access/portal/patients/${e(pid)}/appointments`,
  labResults: (pid: string) => `/api/v1/diagnostics/portal/patients/${e(pid)}/lab-results`,
  prescriptions: (pid: string) => `/api/v1/orders-medication/portal/patients/${e(pid)}/prescriptions`,
  invoices: (pid: string) => `/api/v1/revenue-cycle/portal/patients/${e(pid)}/invoices`,
  documents: (pid: string) => `/api/v1/governance/portal/patients/${e(pid)}/documents`,
};
export function portalEndpoints(c: ApiClient) {
  const list = (p: string) => c.get<{ items: PortalRow[] }>(p);
  return {
    appointments: (pid: string) => list(portalPaths.appointments(pid)),
    labResults: (pid: string) => list(portalPaths.labResults(pid)),
    prescriptions: (pid: string) => list(portalPaths.prescriptions(pid)),
    invoices: (pid: string) => list(portalPaths.invoices(pid)),
    documents: (pid: string) => list(portalPaths.documents(pid)),
  };
}
