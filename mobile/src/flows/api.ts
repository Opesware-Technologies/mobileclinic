/**
 * Shift handover (SBAR) and progress notes: outpatient_clinical endpoints of the mobile practitioner backend (flag api.mobile_practitioner).
 * Roles: handover clinician|triage_nurse; progress notes read clinician|triage_nurse, write and sign clinician.
 */
import type { ApiClient } from '../api/client';

const e = encodeURIComponent;
export const flowPaths = {
  handovers: '/api/v1/outpatient-clinical/handovers',
  handover: (id: string) => `/api/v1/outpatient-clinical/handovers/${e(id)}`,
  handoverAck: (id: string) => `/api/v1/outpatient-clinical/handovers/${e(id)}/acknowledge`,
  progressNotes: (patientId: string) => `/api/v1/outpatient-clinical/patients/${e(patientId)}/progress-notes`,
  progressNoteCreate: '/api/v1/outpatient-clinical/progress-notes',
  progressNoteSign: (id: string) => `/api/v1/outpatient-clinical/progress-notes/${e(id)}/sign`,
  registrations: '/api/v1/patient-access/registrations',
  emergencyContacts: (patientId: string) => `/api/v1/patient-access/patients/${e(patientId)}/emergency-contacts`,
  portalEmergencyContacts: (patientId: string) => `/api/v1/patient-access/portal/patients/${e(patientId)}/emergency-contacts`,
} as const;

export type Relationship = 'parent' | 'spouse_partner' | 'child' | 'sibling' | 'other_relative' | 'guardian' | 'friend' | 'other';
export const RELATIONSHIPS: Relationship[] = ['parent', 'spouse_partner', 'child', 'sibling', 'other_relative', 'guardian', 'friend', 'other'];
export interface EmergencyContactInput { fullName: string; phone: string; relationship: Relationship; primary?: boolean }
export interface EmergencyContact { id: string; patientId: string; fullName: string; phone: string; relationship: Relationship; primary: boolean; createdAt: string; version: number }
export interface RegistrationInput {
  patient: import('../api/types').PatientInput; dateOfBirth: string; dateOfBirthApproximate: boolean; emergencyContacts: EmergencyContactInput[];
}
export interface Registration { patient: import('../api/types').Patient; dateOfBirth: string; dateOfBirthApproximate: boolean; emergencyContacts: EmergencyContact[] }

export interface ShiftHandover {
  id: string; facilityId: string | null; patientId: string; patientName: string; clinicNumber: string | null;
  situation: string; background: string; assessment: string; recommendation: string;
  writtenBy: string; writtenAt: string; acknowledgedBy: string | null; acknowledgedAt: string | null; status: 'open' | 'acknowledged'; version: number;
}
export interface SbarInput { patientId: string; situation: string; background: string; assessment: string; recommendation: string }
export type NoteTemplate = 'soap' | 'ward_round' | 'procedure' | 'free';
export const NOTE_TEMPLATES: NoteTemplate[] = ['soap', 'ward_round', 'procedure', 'free'];
export interface ProgressNote {
  id: string; facilityId: string | null; patientId: string; patientName: string; clinicNumber: string | null; template: NoteTemplate;
  subjective: string | null; objective: string | null; assessment: string | null; plan: string | null;
  status: 'draft' | 'signed'; author: string; createdAt: string; signedAt: string | null; version: number;
}
export interface NoteInput { patientId: string; template: NoteTemplate; subjective: string | null; objective: string | null; assessment: string | null; plan: string | null }

export function flowEndpoints(c: ApiClient) {
  return {
    handovers: (q: { facilityId?: string | null; status?: 'open' | 'acknowledged'; cursor?: string } = {}) =>
      c.get<{ items: ShiftHandover[]; nextCursor: string | null }>(flowPaths.handovers, { facilityId: q.facilityId ?? undefined, status: q.status, cursor: q.cursor, limit: 50 }),
    handover: (id: string) => c.get<ShiftHandover>(flowPaths.handover(id)),
    writeHandover: (body: SbarInput, key: string) => c.request<ShiftHandover>('POST', flowPaths.handovers, { body, idempotencyKey: key }),
    acknowledgeHandover: (id: string, version: number) => c.post<ShiftHandover>(flowPaths.handoverAck(id), undefined, { ifMatch: version }),
    progressNotes: (patientId: string) => c.get<{ items: ProgressNote[] }>(flowPaths.progressNotes(patientId)),
    writeProgressNote: (body: NoteInput, key: string) => c.request<ProgressNote>('POST', flowPaths.progressNoteCreate, { body, idempotencyKey: key }),
    signProgressNote: (id: string, version: number) => c.post<ProgressNote>(flowPaths.progressNoteSign(id), undefined, { ifMatch: version }),
    registerWithDetails: (body: RegistrationInput, key: string) => c.request<Registration>('POST', flowPaths.registrations, { body, idempotencyKey: key }),
    emergencyContacts: (patientId: string) => c.get<{ items: EmergencyContact[] }>(flowPaths.emergencyContacts(patientId)),
    portalEmergencyContacts: (patientId: string) => c.get<{ items: EmergencyContact[] }>(flowPaths.portalEmergencyContacts(patientId)),
  };
}
export type FlowEndpoints = ReturnType<typeof flowEndpoints>;
