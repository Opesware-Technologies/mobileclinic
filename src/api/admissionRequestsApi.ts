/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Admission requests (hospital_operations, flag api.hospital_operations): the doctor's admission order goes to the ADMISSION worklist queue
 * (POST /admission-requests, admin or clinician) until a bed is assigned (POST /worklist-items/{id}/bed-assignment, admin or clinician), which admits the
 * patient through inpatient_acute and closes the request in one step. Both creates need an Idempotency-Key. There is no device store for requests.
 *
 * `requestAdmission(client, {...})` is the stable entry point for other screens (consultation, ED). The server request has no priority field: every
 * admission request is queued as routine, so a priority passed here is NOT sent; `ADMISSION_PRIORITY_RECORDED` says so for the caller's message.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls, newIdempotencyKey } from './apiCommon';

type S = components['schemas'];
export type WorkItem = S['WorkItem'];
export type WorkItemPage = S['WorkItemPage'];
export type AdmissionRequestRequest = S['AdmissionRequestRequest'];
export type BedAssignmentRequest = S['BedAssignmentRequest'];
export type BedAssignment = S['BedAssignment'];
export type WardCategory = S['Ward']['category'];
export type AdmissionPriority = WorkItem['priority'];

/** false: the server stores every admission request as routine (AdmissionRequestRequest has no priority). */
export const ADMISSION_PRIORITY_RECORDED = false;

export function createAdmissionRequestsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/hospital-operations');
  return {
    createAdmissionRequest: (input: AdmissionRequestRequest, key?: string) => m.create<WorkItem>('/admission-requests', input, key),
    /** The ADMISSION queue (open requests by default), oldest first. */
    listAdmissionRequests: (o: ListOptions & { status?: WorkItem['status']; patientId?: string } = {}) =>
      m.get<WorkItemPage>('/queues/admission', { status: 'open', ...o }),
    /** Admits the request's patient to an available bed and marks the request done. Pass the same key on retry. */
    assignBed: (itemId: string, input: BedAssignmentRequest, key?: string) => m.create<BedAssignment>(`/worklist-items/${enc(itemId)}/bed-assignment`, input, key),
  };
}
export type AdmissionRequestsApi = ReturnType<typeof createAdmissionRequestsApi>;

export interface RequestAdmissionInput {
  patientId: string;
  /** Reason for admission / provisional diagnosis (required, sent as provisionalDiagnosis). */
  reason: string;
  /** Not sent: the server has no priority on admission requests (see ADMISSION_PRIORITY_RECORDED). */
  priority?: AdmissionPriority;
  /** Preferred ward category (general, pediatric, maternity, surgical, icu). */
  wardPreference?: WardCategory | null;
}

/**
 * The doctor's admission order (consultation, ED, ward). Rejects with the server's problem (403 for other roles, 404 when hospital_operations is OFF).
 * Pass the same `idempotencyKey` when retrying the same request after a failure.
 */
export async function requestAdmission(client: Client, input: RequestAdmissionInput, idempotencyKey: string = newIdempotencyKey()): Promise<WorkItem> {
  const patientId = input.patientId?.trim();
  const reason = input.reason?.trim();
  if (!patientId) throw new Error('An admission request needs a patient.');
  if (!reason) throw new Error('An admission request needs the reason (provisional diagnosis).');
  const body: AdmissionRequestRequest = { patientId, provisionalDiagnosis: reason, ...(input.wardPreference ? { wardCategory: input.wardPreference } : {}) };
  return createAdmissionRequestsApi(client).createAdmissionRequest(body, idempotencyKey);
}
