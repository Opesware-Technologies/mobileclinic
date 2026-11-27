/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the diagnostics module (/api/v1/diagnostics: lab orders and radiology studies).
 * NOT wired into any screen: components keep using the offline store until api.diagnostics is ON for the tenant (default OFF).
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls, newIdempotencyKey } from './apiCommon';

type S = components['schemas'];
export type LabOrder = S['LabOrder'];
export type LabOrderPage = S['LabOrderPage'];
export type LabOrderRequest = S['LabOrderRequest'];
export type LabSpecimenRequest = S['LabSpecimenRequest'];
export type LabResultsRequest = S['LabResultsRequest'];
export type LabCancelRequest = S['LabCancelRequest'];
export type RadiologyStudy = S['RadiologyStudy'];
export type RadiologyStudyPage = S['RadiologyStudyPage'];
export type RadiologyRequest = S['RadiologyRequest'];
export type RadiologyCompleteRequest = S['RadiologyCompleteRequest'];
export type RadiologyFinalReportRequest = S['RadiologyFinalReportRequest'];

export function createDiagnosticsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/diagnostics');
  return {
    listLabOrders: (o: ListOptions & { patientId?: string; status?: string; urgency?: string } = {}) => m.get<LabOrderPage>('/lab-orders', o),
    orderLabTest: (input: LabOrderRequest, key?: string) => m.create<LabOrder>('/lab-orders', input, key),
    getLabOrder: (id: string) => m.get<LabOrder>(`/lab-orders/${enc(id)}`),
    updateLabSpecimen: (id: string, input: LabSpecimenRequest) => m.post<LabOrder>(`/lab-orders/${enc(id)}/specimen`, input),
    /** The server flags critical values by the configured rule; the client never decides what is critical. */
    recordLabResults: (id: string, input: LabResultsRequest) => m.post<LabOrder>(`/lab-orders/${enc(id)}/results`, input),
    cancelLabOrder: (id: string, input: LabCancelRequest) => m.post<LabOrder>(`/lab-orders/${enc(id)}/cancel`, input),
    listRadiologyStudies: (o: ListOptions & { patientId?: string; status?: string } = {}) => m.get<RadiologyStudyPage>('/radiology-studies', o),
    orderRadiologyStudy: (input: RadiologyRequest, key?: string) => m.create<RadiologyStudy>('/radiology-studies', input, key),
    getRadiologyStudy: (id: string) => m.get<RadiologyStudy>(`/radiology-studies/${enc(id)}`),
    completeRadiologyStudy: (id: string, input: RadiologyCompleteRequest) => m.post<RadiologyStudy>(`/radiology-studies/${enc(id)}/complete`, input),
    /**
     * Signed final report (clinician who is an active authorised radiologist / responsible doctor; tenant gate radiology_signed_reports,
     * else 403 FEATURE_NOT_ENABLED). `version` is the study version (If-Match); reuse `key` when retrying the same report.
     */
    signRadiologyFinalReport: (id: string, version: number, input: RadiologyFinalReportRequest, key: string = newIdempotencyKey()) =>
      client.call<RadiologyStudy>('POST', `/api/v1/diagnostics/radiology-studies/${enc(id)}/final-report`, input, {
        'If-Match': String(version),
        'Idempotency-Key': key,
      }),
  };
}
