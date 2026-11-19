/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the lab release workflow (/api/v1/diagnostics/lab-orders/{id}/...): validate-and-release by an authorised verifier
 * (separation of duties enforced by the server), signed result versions, and the critical-result call log (critical escalations).
 * The server decides what is critical; the client only shows `hasCriticalResult`. Gated per tenant (lab_release_workflow) by the server.
 *
 * Results seam for the ordering clinician (area C): `releasedResultsFor(api, patientId)` returns only RELEASED results (latest signed
 * version per order, with its critical flag). Unreleased results are never returned by it.
 */
import type { components } from './generated/opes-v1';
import { type Client, enc, moduleCalls, newIdempotencyKey, collectAll } from './apiCommon';

type S = components['schemas'];
export type LabOrder = S['LabOrder'];
export type LabWorkflowState = S['LabWorkflowState'];
export type LabResultVersion = S['LabResultVersion'];
export type CriticalEscalationRequest = S['CriticalEscalationRequest'];
export type CriticalEscalation = S['CriticalEscalation'];

const BASE = '/api/v1/diagnostics';

export function createLabWorkflowApi(client: Client) {
  const m = moduleCalls(client, BASE);
  const c = client.call;
  const p = (id: string, tail: string) => `${BASE}/lab-orders/${enc(id)}${tail}`;
  return {
    getLabOrder: (id: string) => m.get<LabOrder>(`/lab-orders/${enc(id)}`),
    workflow: (id: string) => m.get<LabWorkflowState>(`/lab-orders/${enc(id)}/workflow`),
    versions: (id: string) => m.get<{ items: LabResultVersion[] }>(`/lab-orders/${enc(id)}/versions`),
    /** Validate and release: `version` is the lab order version (If-Match). */
    release: (id: string, version: number, key: string = newIdempotencyKey()) =>
      c<LabOrder>('POST', p(id, '/release'), undefined, { 'If-Match': String(version), 'Idempotency-Key': key }),
    escalations: (id: string) => m.get<{ items: CriticalEscalation[] }>(`/lab-orders/${enc(id)}/critical-escalations`),
    recordEscalation: (id: string, input: CriticalEscalationRequest, key?: string) =>
      m.create<CriticalEscalation>(`/lab-orders/${enc(id)}/critical-escalations`, input, key),
    listLabOrders: (o: { patientId?: string; status?: string; cursor?: string; limit?: number }) =>
      m.get<{ items: LabOrder[]; nextCursor?: string | null }>('/lab-orders', o),
  };
}

export type LabWorkflowApi = ReturnType<typeof createLabWorkflowApi>;

export interface ReleasedResult { order: LabOrder; version: LabResultVersion; critical: boolean }

/** Released results of one patient, newest signed version per order. For the ordering clinician's screens. */
export async function releasedResultsFor(api: LabWorkflowApi, patientId: string): Promise<ReleasedResult[]> {
  const orders = await collectAll((cursor) => api.listLabOrders({ patientId, cursor, limit: 200 }));
  const out: ReleasedResult[] = [];
  for (const order of orders) {
    const st = await api.workflow(order.id);
    if (st.releaseState !== 'released') continue;
    const vs = (await api.versions(order.id)).items;
    const latest = vs.reduce<LabResultVersion | null>((a, v) => (!a || v.versionNo > a.versionNo ? v : a), null);
    if (latest) out.push({ order, version: latest, critical: latest.hasCriticalResult });
  }
  return out;
}
