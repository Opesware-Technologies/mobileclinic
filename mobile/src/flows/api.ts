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
} as const;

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
  };
}
export type FlowEndpoints = ReturnType<typeof flowEndpoints>;
