/**
 * The /api/v1 operations the app uses. Every path here exists in openapi/opes-v1.json; screens whose endpoint does
 * not exist render "Not available yet" instead (see src/ui/NotAvailable.tsx).
 */
import type { ApiClient } from './client';
import type {
  ClinicianInboxSummary, ClinicianInboxTask, EmarAdministerRequest, EmarNotGivenRequest, EmarSafetyCheck, EmarWitnessGrant, EmarOrderWithTasks, EmarTask,
  Encounter, IdentityMe, Invoice, LabOrder, Page, Patient, PatientInput, PortalPatient, PortalPatientList, QueueTicket,
  TicketAction, TriageRequest, WorkItem,
} from './types';
import type { WorkQueue } from '../auth/roles';
import { loadAllPages, normTicket, type ServicePoint } from '../flow/logic';

const e = encodeURIComponent;

export const paths = {
  me: '/api/v1/platform/identity/me',
  patients: '/api/v1/patient-access/patients',
  patient: (id: string) => `/api/v1/patient-access/patients/${e(id)}`,
  encounters: '/api/v1/outpatient-clinical/encounters',
  encounter: (id: string) => `/api/v1/outpatient-clinical/encounters/${e(id)}`,
  vitalsHistory: (patientId: string) => `/api/v1/outpatient-clinical/patients/${e(patientId)}/vitals-history`,
  tickets: '/api/v1/outpatient-clinical/patient-queue/tickets',
  servicePoints: '/api/v1/outpatient-clinical/patient-queue/service-points',
  ticketTransition: (id: string) => `/api/v1/outpatient-clinical/patient-queue/tickets/${e(id)}/transitions`,
  nursingPreconsults: '/api/v1/outpatient-clinical/nursing/preconsults',
  emarTasks: '/api/v1/orders-medication/emar/administrations',
  emarOrder: (id: string) => `/api/v1/orders-medication/emar/orders/${e(id)}`,
  emarAdminister: (id: string) => `/api/v1/orders-medication/emar/administrations/${e(id)}/administer`,
  emarNotGiven: (id: string) => `/api/v1/orders-medication/emar/administrations/${e(id)}/not-given`,
  emarSafety: (id: string) => `/api/v1/orders-medication/emar/administrations/${e(id)}/safety-check`,
  emarWitness: (id: string) => `/api/v1/orders-medication/emar/administrations/${e(id)}/witness`,
  emarWitnessPin: '/api/v1/orders-medication/emar/witness-pin',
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
  // mobile practitioner backend (flag api.mobile_practitioner)
  practitionerDashboard: '/api/v1/outpatient-clinical/practitioner-dashboard',
  banner: (id: string) => `/api/v1/patient-access/patients/${e(id)}/banner`,
  patientLookup: '/api/v1/patient-access/patient-lookup',
  wristbands: (patientId: string) => `/api/v1/patient-access/patients/${e(patientId)}/wristbands`,
  precautions: (patientId: string) => `/api/v1/patient-access/patients/${e(patientId)}/precautions`,
  precautionEnd: (patientId: string, id: string) => `/api/v1/patient-access/patients/${e(patientId)}/precautions/${e(id)}/end`,
  wristband: (code: string) => `/api/v1/patient-access/wristbands/${e(code)}`,
  healthIdTags: '/api/v1/patient-access/health-id-tags',
  healthIdTagResolve: '/api/v1/patient-access/health-id-tags/resolve',
  healthIdTagRevocation: (id: string) => `/api/v1/patient-access/health-id-tags/${e(id)}/revocation`,
  resultAcks: (labOrderId: string) => `/api/v1/outpatient-clinical/lab-results/${e(labOrderId)}/acknowledgements`,
  resultLoop: (labOrderId: string) => `/api/v1/outpatient-clinical/lab-results/${e(labOrderId)}/loop`,
  labSpecimen: (id: string) => `/api/v1/diagnostics/lab-orders/${e(id)}/specimen`,
  labRelease: (id: string) => `/api/v1/diagnostics/lab-orders/${e(id)}/release`,
  labCriticalCalls: (id: string) => `/api/v1/diagnostics/lab-orders/${e(id)}/critical-escalations`,
  pushDevice: (deviceId: string) => `/api/v1/platform/push-devices/${e(deviceId)}`,
  myNotifications: '/api/v1/platform/my-notifications',
  myNotificationRead: (id: string) => `/api/v1/platform/my-notifications/${e(id)}/read`,
  // emergency codes (flag api.hospital_operations; 404 while off)
  emergencyCodes: '/api/v1/hospital-operations/emergency-codes',
  emergencyRaise: (codeId: string) => `/api/v1/hospital-operations/emergency-codes/${e(codeId)}/broadcasts`,
  emergencyActive: '/api/v1/hospital-operations/emergency-codes/broadcasts/active',
  emergencyAck: (broadcastId: string) => `/api/v1/hospital-operations/emergency-codes/broadcasts/${e(broadcastId)}/acknowledgements`,
} as const;

/** DTOs of the mobile practitioner backend (controllers on feat/mobile-backend-gaps). */
export type TileStatus = 'ok' | 'not_configured' | 'not_available';
export type AlertSeverity = 'emergency' | 'urgent' | 'important' | 'routine';
/** `order` (clinical sort, lower first) and `severity` are sent by feat/alerting; optional so an older server still works. */
export interface DashboardTile { key: string; role: string; count: number | null; status: TileStatus; note: string | null; order?: number; severity?: AlertSeverity }
/** PractitionerAlert (feat/alerting): a pointer only, never patient details. */
export interface PractitionerAlert { kind: 'emergency_code' | 'critical_result_unacknowledged' | 'news2_escalation' | string; severity: AlertSeverity; refType: string; refId: string; facilityId?: string | null; at?: string | null }
export interface PractitionerDashboard { generatedAt: string; facilityId: string | null; roles: string[]; emarWindowMinutes: number | null; tiles: DashboardTile[]; alerts?: PractitionerAlert[] }
/** Tenant emergency-code catalogue entry (nothing seeded; meanings are set per facility). */
export interface EmergencyCode {
  id: string; code: string; labelEn: string; labelFr: string; colourToken: string; severity: AlertSeverity; audienceRoles: string[]; triggerRoles: string[];
  responseEn?: string | null; responseFr?: string | null; enabled: boolean; version: number;
}
export interface EmergencyBroadcast {
  id: string; codeId: string; code: string; labelEn: string; labelFr: string; colourToken: string; severity: AlertSeverity; responseEn?: string | null; responseFr?: string | null;
  facilityId: string; locationText: string; raisedBy: string; raisedAt: string; recipients: number; status: 'active' | 'ended';
  endedBy?: string | null; endedAt?: string | null; acknowledgements: number; acknowledgedByMe: boolean; version: number;
}
export interface Banner {
  patientId: string; facilityId: string; fullName: string; ageYears: number; sex: string; mrn: string; nationalHealthId: string | null;
  /** C-20: ISO date of birth when the server banner provides it (second identifier beside the name); null when only an age is recorded. */
  dateOfBirth?: string | null;
  allergies: string[]; allergiesRecorded: boolean;
  /** 'active' when at least one precaution is running, 'none_recorded' otherwise (never a guess). */
  isolation: 'active' | 'none_recorded' | string | null;
  precautions?: PrecautionType[]; version: number;
  /** W10: approximate = estimated year (dateOfBirth above, null = not recorded) and the primary emergency contact (patient_access V60531). */
  dateOfBirthApproximate?: boolean;
  primaryEmergencyContact?: { fullName: string; relationship: string; phone: string } | null;
}
export type PrecautionType = 'contact' | 'droplet' | 'airborne' | 'protective';
export interface Precaution { id: string; patientId: string; facilityId: string; type: PrecautionType; note: string | null; startedAt: string; startedBy: string; endedAt: string | null; endedBy: string | null; active: boolean; version: number }
export interface LookupRow { patientId: string; facilityId: string; fullName: string; ageYears: number; sex: string; mrn: string }
/** NFC health ID tags (OPES Health Network patient ID). The token is opaque and signed: write it, never log or display it. */
export interface HealthIdTag { id: string; patientId: string; facilityId: string | null; keyId: string; issuedBy: string; issuedAt: string; expiresAt: string | null; active: boolean; revokedAt: string | null; revokedBy: string | null; revokeReason: string | null; version: number }
export interface HealthIdNdef { uri: string | null; externalType: 'opeshealth.net:hid'; token: string }
export interface HealthIdTagIssued { tag: HealthIdTag; ndef: HealthIdNdef }
export interface NetworkPatientSummary { networkPatientId: string; displayName: string | null; ageYears: number | null; sex: string | null; homeFacilityName: string | null; allergyFlags: string[] | null }
export interface HealthIdResolution { outcome: 'local' | 'network' | 'network_not_configured'; tag: HealthIdTag | null; banner: Banner | null; network: NetworkPatientSummary | null }
export interface Wristband { code: string; patientId: string; facilityId: string; issuedBy: string; issuedAt: string; active: boolean; revokedAt: string | null }
export interface WristbandLookup { wristband: Wristband; banner: Banner }
export interface ResultAck { id: string; labOrderId: string; orderVersion: number; facilityId: string; patientId: string; acknowledgedBy: string; acknowledgedAt: string; note: string | null }
export interface CriticalCall { id: string; resultVersionNo: number; recordedBy: string; calledPersonName: string; calledPersonRole: string; method: string; calledAt: string; readBackConfirmed: boolean; recordedAt: string; note?: string | null }
export interface ResultCover { id: string; principal: string; coverActor: string; kind: 'covering' | 'delegate'; validFrom: string; validTo: string | null; active: boolean; version: number }
/** Closed-loop view of one result (GET lab-results/{id}/loop). */
export interface ResultLoop {
  labOrderId: string; orderVersion: number; status: string; critical: boolean; testName: string; accessionNumber: string; patientId: string; facilityId: string | null;
  orderingClinician: string; releasedAt: string | null; activeCovers: ResultCover[]; acknowledgements: ResultAck[]; acknowledged: boolean; canAcknowledge: boolean;
  actingAs: 'ordering' | 'covering' | 'delegate' | null; communications: CriticalCall[]; communicated: boolean;
  escalation: { status: 'not_applicable' | 'acknowledged' | 'escalated' | 'pending' | 'not_configured'; dueAt: string | null };
  routings: { orderVersion: number; level: number; recipient: string; routedAt: string }[];
}
export interface CriticalCallInput { calledPersonName: string; calledPersonRole: string; method: 'telephone' | 'in_person' | 'secure_message'; calledAt: string; readBackConfirmed: boolean; note: string | null }
export interface PushDevice { deviceId: string; platform: string; pushTokenMasked: string; appVersion: string | null; registeredAt: string; updatedAt: string; version: number }
export interface StaffNotification { id: string; facilityId: string | null; category: string; messageKey: string; refType: string | null; refId: string | null; createdAt: string; readAt: string | null; version: number }
export interface FeedPage { items: StaffNotification[]; nextCursor: string | null; unread: number }

export interface VitalsHistoryPoint { recordedAt?: string; source?: string; vitals: Record<string, number | string | null | undefined>; news2?: import('../news2/news2').News2 | null; [k: string]: unknown }

export function endpoints(c: ApiClient) {
  return {
    me: () => c.get<IdentityMe>(paths.me),

    searchPatients: (q: string, cursor?: string) => c.get<Page<Patient>>(paths.patients, { q, cursor, limit: 25 }),
    getPatient: (id: string) => c.get<Patient>(paths.patient(id)),
    registerPatient: (input: PatientInput, key: string) => c.create<Patient>(paths.patients, input, key),
    patientEncounters: (patientId: string) => c.get<Page<Encounter>>(paths.encounters, { patientId, limit: 20 }),
    getEncounter: (id: string) => c.get<Encounter>(paths.encounter(id)),
    vitalsHistory: (patientId: string) => c.get<Page<VitalsHistoryPoint>>(paths.vitalsHistory(patientId), { limit: 20 }),

    // the server sends TicketView {ticket, currentWaitMinutes, targetState}; normTicket flattens it (and passes flat demo rows through)
    tickets: async (q: { facilityId?: string; status?: string; servicePointCode?: string; patientId?: string } = {}) => {
      const p = await c.get<Page<unknown>>(paths.tickets, { ...q, limit: 50 });
      return { ...p, items: (p.items ?? []).map(normTicket) } as Page<QueueTicket>;
    },
    servicePoints: () => c.get<ServicePoint[]>(paths.servicePoints),
    transitionTicket: async (id: string, action: TicketAction, version: number, servicePointCode?: string) =>
      normTicket(await c.post<unknown>(paths.ticketTransition(id), servicePointCode ? { action, servicePointCode } : { action }, { ifMatch: version })),

    emarDue: (dueBefore: string) => c.get<EmarTask[]>(paths.emarTasks, { status: 'scheduled', dueBefore, limit: 100 }),
    emarOrder: (id: string) => c.get<EmarOrderWithTasks>(paths.emarOrder(id)),
    emarAdminister: (id: string, body: EmarAdministerRequest, key: string) => c.create<EmarTask>(paths.emarAdminister(id), body, key),
    emarNotGiven: (id: string, body: EmarNotGivenRequest) => c.post<EmarTask>(paths.emarNotGiven(id), body),
    emarSafety: (id: string) => c.get<EmarSafetyCheck>(paths.emarSafety(id)),
    emarWitness: (id: string, witnessUserId: string, pin: string, key: string) => c.create<EmarWitnessGrant>(paths.emarWitness(id), { witnessUserId, pin }, key),
    setWitnessPin: (pin: string, currentPin: string | null) => c.put<void>(paths.emarWitnessPin, { pin, currentPin }),

    labOrders: (status?: string) => c.get<Page<LabOrder>>(paths.labOrders, { status, limit: 50 }),
    labOrder: (id: string) => c.get<LabOrder>(paths.labOrder(id)),
    labOrdersFor: (patientId: string) => c.get<Page<LabOrder>>(paths.labOrders, { patientId, limit: 50 }),
    emarFor: (patientId: string) => c.get<EmarTask[]>(paths.emarTasks, { patientId, limit: 100 }),
    invoicesFor: (patientId: string) => c.get<Page<Invoice>>(paths.invoices, { patientId, limit: 50 }),

    workQueue: (q: WorkQueue) => c.get<Page<WorkItem>>(paths.workQueue(q), { status: 'open', limit: 50 }),
    /** Every open item of a queue (follows nextCursor, 200 per page, capped; `truncated` when the cap is hit). Used where a missing row is a clinical risk. */
    workQueueAll: (q: WorkQueue) => loadAllPages<WorkItem>((cursor) => c.get<Page<WorkItem>>(paths.workQueue(q), { status: 'open', limit: 200, cursor })),
    dispense: (id: string) => c.post<WorkItem>(paths.dispense(id)),

    inboxTasks: () => c.get<Page<ClinicianInboxTask>>(paths.inboxTasks, { status: 'pending', limit: 50 }),
    inboxSummary: () => c.get<ClinicianInboxSummary>(paths.inboxSummary),
    notifications: () => c.get<Page<Record<string, unknown>>>(paths.notifications, { limit: 50 }),
    invoices: (status?: string) => c.get<Page<Invoice>>(paths.invoices, { status, limit: 50 }),

    practitionerDashboard: (facilityId?: string) => c.get<PractitionerDashboard>(paths.practitionerDashboard, { facilityId }),
    banner: (id: string) => c.get<Banner>(paths.banner(id)),
    lookupPatients: (q: string, cursor?: string) => c.get<{ items: LookupRow[]; nextCursor: string | null }>(paths.patientLookup, { q, cursor, limit: 25 }),
    issueWristband: (patientId: string, key: string) => c.request<Wristband>('POST', paths.wristbands(patientId), { idempotencyKey: key }),
    precautions: (patientId: string) => c.get<{ items: Precaution[] }>(paths.precautions(patientId)),
    startPrecaution: (patientId: string, type: PrecautionType, note: string | null, key: string) =>
      c.request<Precaution>('POST', paths.precautions(patientId), { body: { type, note }, idempotencyKey: key }),
    endPrecaution: (patientId: string, id: string, version: number) => c.post<Precaution>(paths.precautionEnd(patientId, id), undefined, { ifMatch: version }),
    scanWristband: (code: string) => c.get<WristbandLookup>(paths.wristband(code)),
    issueHealthIdTag: (patientId: string, key: string) => c.request<HealthIdTagIssued>('POST', paths.healthIdTags, { body: { patientId }, idempotencyKey: key }),
    resolveHealthIdTag: (payload: string, purposeOfUse: 'treatment' | 'emergency' = 'treatment') => c.post<HealthIdResolution>(paths.healthIdTagResolve, { payload, purposeOfUse }),
    healthIdTags: (patientId: string, cursor?: string) => c.get<{ items: HealthIdTag[]; nextCursor: string | null }>(paths.healthIdTags, { patientId, cursor, limit: 25 }),
    revokeHealthIdTag: (id: string, version: number, reason: 'lost' | 'damaged' | 'other') => c.post<HealthIdTag>(paths.healthIdTagRevocation(id), { reason }, { ifMatch: version }),
    resultAcks: (labOrderId: string) => c.get<{ items: ResultAck[] }>(paths.resultAcks(labOrderId)),
    acknowledgeResult: (labOrderId: string, orderVersion: number, key: string, note?: string) =>
      c.request<ResultAck>('POST', paths.resultAcks(labOrderId), { body: { note: note ?? null }, ifMatch: orderVersion, idempotencyKey: key }),
    resultLoop: (labOrderId: string) => c.get<ResultLoop>(paths.resultLoop(labOrderId)),
    labSpecimen: (id: string, specimenStatus: 'collected' | 'received', note?: string) => c.post<LabOrder>(paths.labSpecimen(id), { specimenStatus, note: note ?? null }),
    labRelease: (id: string, version: number, key: string) => c.request<LabOrder>('POST', paths.labRelease(id), { ifMatch: version, idempotencyKey: key }),
    labCriticalCalls: (id: string) => c.get<{ items: CriticalCall[] }>(paths.labCriticalCalls(id)),
    logCriticalCall: (id: string, body: CriticalCallInput, key: string) => c.request<CriticalCall>('POST', paths.labCriticalCalls(id), { body, idempotencyKey: key }),
    signInboxTask: (id: string, version: number) => c.post<ClinicianInboxTask>(paths.inboxSign(id), undefined, { ifMatch: version }),
    registerPushDevice: (deviceId: string, body: { platform: 'ios' | 'android'; pushToken: string; appVersion: string | null }) => c.put<PushDevice>(paths.pushDevice(deviceId), body),
    removePushDevice: (deviceId: string) => c.request<void>('DELETE', paths.pushDevice(deviceId)),
    myNotifications: (unread?: boolean) => c.get<FeedPage>(paths.myNotifications, { unread: unread ? 'true' : undefined, limit: 50 }),
    markNotificationRead: (id: string, version: number) => c.post<StaffNotification>(paths.myNotificationRead(id), undefined, { ifMatch: version }),
    emergencyCodes: () => c.get<{ items: EmergencyCode[]; nextCursor?: string | null }>(paths.emergencyCodes, { limit: 100 }),
    emergencyActive: (facilityId?: string) => c.get<{ items: EmergencyBroadcast[] }>(paths.emergencyActive, { facilityId }),
    /** Body is exactly { facilityId, locationText }: a place only, never patient details (any other field is refused). */
    raiseEmergency: (codeId: string, body: { facilityId: string; locationText: string }, key: string) =>
      c.request<EmergencyBroadcast>('POST', paths.emergencyRaise(codeId), { body, idempotencyKey: key }),
    acknowledgeEmergency: (broadcastId: string) => c.post<EmergencyBroadcast>(paths.emergencyAck(broadcastId)),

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
