/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the Java remote-consult endpoints (/api/v1/outpatient-clinical/remote-consults), types from the generated
 * contract. Used by RemoteConsult.tsx only when api.outpatient_clinical is ON for the tenant (D156).
 */
import type { components } from './generated/opes-v1';
import type { RemoteConsultRequest } from '../types/index';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type RemoteConsult = S['RemoteConsult'];
export type RemoteConsultPage = S['RemoteConsultPage'];
export type RemoteConsultCreate = S['RemoteConsultRequest'];
export type RemoteConsultStatusChange = S['RemoteConsultStatusRequest'];
/** POST /follow-ups/{id}/escalate-to-consult (admin or clinician). Not in the generated contract yet: typed from RemoteConsultsController. */
export interface FollowUpEscalation { consultantName: string; meetingUrl?: string | null }
export interface FollowUpEscalated { consult: RemoteConsult; followUp: { id: string; status: string; [k: string]: unknown } }

export function createRemoteConsultApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/outpatient-clinical');
  return {
    listRemoteConsults: (o: ListOptions & { status?: string; patientId?: string } = {}) => m.get<RemoteConsultPage>('/remote-consults', o),
    createRemoteConsult: (input: RemoteConsultCreate, key?: string) => m.create<RemoteConsult>('/remote-consults', input, key),
    getRemoteConsult: (id: string) => m.get<RemoteConsult>(`/remote-consults/${enc(id)}`),
    updateRemoteConsultStatus: (id: string, input: RemoteConsultStatusChange) => m.post<RemoteConsult>(`/remote-consults/${enc(id)}/status`, input),
    /** Turns a follow-up into a video remote consult and marks the follow-up contacted (server side, one transaction). Idempotency-Key required. */
    escalateFollowUp: (followUpId: string, input: FollowUpEscalation, key?: string) => m.create<FollowUpEscalated>(`/follow-ups/${enc(followUpId)}/escalate-to-consult`, input, key),
  };
}

/** Server remote consult -> the offline UI shape (nullable fields become absent; nothing is invented). */
export function toUiRemoteConsult(r: RemoteConsult): RemoteConsultRequest {
  return {
    id: r.id, patientId: r.patientId, patientName: r.patientName, requestingClinician: r.requestingClinician,
    consultantName: r.consultantName ?? undefined, priority: r.priority, requestedAt: r.requestedAt, status: r.status, reason: r.reason,
    meetingUrl: r.meetingUrl ?? undefined, consultationType: r.consultationType ?? undefined, durationMinutes: r.durationMinutes ?? undefined,
    consultationNotes: r.consultationNotes ?? undefined, completedAt: r.completedAt ?? undefined, clinicNumber: r.clinicNumber ?? undefined,
  };
}
