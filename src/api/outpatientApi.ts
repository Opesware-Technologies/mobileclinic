/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the outpatient_clinical module (/api/v1/outpatient-clinical). Types come from the generated OpenAPI client.
 * Used through outpatientDataSource only while api.outpatient_clinical is ON for the tenant (default OFF).
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type QueuePage = S['QueuePage'];
export type QueueEntry = S['QueueEntry'];
export type TriageRequest = S['TriageRequest'];
export type TriageOutcome = S['TriageOutcome'];
export type TriageObservations = NonNullable<S['TriageObservations']>;
export type TriageNews2 = NonNullable<S['TriageNews2']>;
export type AlertRequest = S['AlertRequest'];
export type AlertList = S['AlertList'];
export type EncounterPage = S['EncounterPage'];
export type EncounterRequest = S['EncounterRequest'];
export type EncounterRecorded = S['EncounterRecorded'];
export type Encounter = S['Encounter'];
export type FollowUpPage = S['FollowUpPage'];
export type FollowUp = S['FollowUp'];
export type FollowUpStatusRequest = S['FollowUpStatusRequest'];
export type FollowUpBulkRequest = S['FollowUpBulkRequest'];
export type FollowUpBulkResult = S['FollowUpBulkResult'];

export function createOutpatientApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/outpatient-clinical');
  return {
    /** Patients waiting for the clinician (pre-consult queue). */
    listWaitingPreconsults: (o: ListOptions & { q?: string } = {}) => m.get<QueuePage>('/preconsults', o),
    /** Records triage; the server applies the documented triage rules. Pass the same key on retry. */
    recordTriage: (input: TriageRequest, key?: string) => m.create<TriageOutcome>('/preconsults', input, key),
    /**
     * Nurse triage (triage_nurse or clinician): same body, checks and effects as POST /preconsults. Refused with
     * FEATURE_NOT_ENABLED (403) while the tenant gate consultation_record_controls is OFF. Pass the same key on retry.
     */
    recordNursingTriage: (input: TriageRequest, key?: string) => m.create<TriageOutcome>('/nursing/preconsults', input, key),
    evaluateClinicalAlerts: (input: AlertRequest) => m.post<AlertList>('/decision-support/alerts', input),
    listPatientEncounters: (o: ListOptions & { patientId?: string } = {}) => m.get<EncounterPage>('/encounters', o),
    recordEncounter: (input: EncounterRequest, key?: string) => m.create<EncounterRecorded>('/encounters', input, key),
    getEncounter: (id: string) => m.get<Encounter>(`/encounters/${enc(id)}`),
    listFollowUps: (o: ListOptions & { status?: string } = {}) => m.get<FollowUpPage>('/follow-ups', o),
    getFollowUp: (id: string) => m.get<FollowUp>(`/follow-ups/${enc(id)}`),
    updateFollowUpStatus: (id: string, input: FollowUpStatusRequest) => m.post<FollowUp>(`/follow-ups/${enc(id)}/status`, input),
    bulkAssignFollowUps: (input: FollowUpBulkRequest) => m.post<FollowUpBulkResult>('/follow-ups/bulk', input),
  };
}
