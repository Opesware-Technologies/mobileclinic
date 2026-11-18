/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for module 76 incident reporting, RCA and CAPA (/api/v1/governance/quality-incidents, flag api.quality_incidents).
 * Used ONLY when the tenant flag is ON; severity scale and lifecycle are server-owned (never recomputed here).
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type QualityIncident = S['QualityIncident'];
export type QualityIncidentPage = S['QualityIncidentPage'];
export type QualityReportRequest = S['QualityReportRequest'];
export type QualityTriageRequest = S['QualityTriageRequest'];
export type QualityRcaRequest = S['QualityRcaRequest'];
export type QualityRca = S['QualityRca'];
export type QualityCapaRequest = S['QualityCapaRequest'];
export type QualityCapa = S['QualityCapa'];
export type QualityCapaStatusRequest = S['QualityCapaStatusRequest'];
export type QualityCloseRequest = S['QualityCloseRequest'];
export type QualityLessonsRequest = S['QualityLessonsRequest'];
export type QualitySeverityLevel = S['QualitySeverityLevel'];

export function createQualityIncidentsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/governance');
  const im = (v: number) => ({ 'If-Match': String(v) });
  const inc = (id: string) => `/quality-incidents/${enc(id)}`;
  return {
    listSeverityLevels: () => m.get<S['QualitySeverityLevelList']>('/quality-severity-levels'),
    reportIncident: (input: QualityReportRequest, key?: string) => m.create<QualityIncident>('/quality-incidents', input, key),
    listIncidents: (o: ListOptions & { status?: string; type?: string } = {}) => m.get<QualityIncidentPage>('/quality-incidents', o),
    getIncident: (id: string) => m.get<QualityIncident>(inc(id)),
    triageIncident: (id: string, version: number, input: QualityTriageRequest) =>
      client.call<QualityIncident>('POST', `/api/v1/governance${inc(id)}/triage`, input, im(version)),
    startInvestigation: (id: string, version: number) =>
      client.call<QualityIncident>('POST', `/api/v1/governance${inc(id)}/investigation`, undefined, im(version)),
    getRca: (id: string) => m.get<QualityRca>(`${inc(id)}/rca`),
    saveRca: (id: string, input: QualityRcaRequest) => m.put<QualityRca>(`${inc(id)}/rca`, input),
    listCapas: (id: string) => m.get<S['QualityCapaList']>(`${inc(id)}/capas`),
    addCapa: (id: string, input: QualityCapaRequest, key?: string) => m.create<QualityCapa>(`${inc(id)}/capas`, input, key),
    updateCapaStatus: (capaId: string, version: number, input: QualityCapaStatusRequest) =>
      client.call<QualityCapa>('POST', `/api/v1/governance/quality-capas/${enc(capaId)}/status`, input, im(version)),
    closeIncident: (id: string, version: number, input: QualityCloseRequest) =>
      client.call<QualityIncident>('POST', `/api/v1/governance${inc(id)}/closure`, input, im(version)),
    shareLessons: (id: string, version: number, input: QualityLessonsRequest) =>
      client.call<QualityIncident>('POST', `/api/v1/governance${inc(id)}/lessons`, input, im(version)),
  };
}
