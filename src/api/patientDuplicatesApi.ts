/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for patient duplicate candidates and merge requests (/api/v1/patient-access), flag api.patient_access (D220).
 * Candidates are exact matches (national health id / phone) computed by the server. A merge request and its admin decision are
 * RECORDS ONLY: no merge execution exists (owner decision), so nothing in the UI may claim records were merged.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type DuplicateCandidate = S['DuplicateCandidate'];
export type MergeRequest = S['MergeRequest'];
export type MergeRequestInput = S['MergeRequestInput'];
export type MergeDecisionInput = S['MergeDecisionInput'];

export function createPatientDuplicatesApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/patient-access');
  return {
    listCandidates: (o: ListOptions = {}) => m.get<S['DuplicateCandidatePage']>('/duplicate-candidates', o),
    listMergeRequests: (o: ListOptions & { status?: string } = {}) => m.get<S['MergeRequestPage']>('/merge-requests', o),
    createMergeRequest: (input: MergeRequestInput, key?: string) => m.create<MergeRequest>('/merge-requests', input, key),
    /** Admin only, never the requester. Records the decision; does not merge. */
    decide: (id: string, input: MergeDecisionInput) => m.post<MergeRequest>(`/merge-requests/${enc(id)}/decision`, input),
  };
}
