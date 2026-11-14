/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for research de-identified exports (/api/v1/research-ctms/deid-exports, pipelines), flag api.research_ctms (D198).
 * The server records the payload artefact and its checksum but NEVER returns or releases the payload: there is no download route.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type DeidExportJob = S['DeidExportJob'];
export type DeidExportJobPage = S['DeidExportJobPage'];
export type DeidExportRequest = S['DeidExportRequest'];
export type DeidExportArtefact = S['DeidExportArtefact'];
export type DeidPipeline = S['DeidPipeline'];
export type DeidPipelinePage = S['DeidPipelinePage'];

export function createDeidExportApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/research-ctms');
  return {
    listPipelines: (o: ListOptions = {}) => m.get<DeidPipelinePage>('/pipelines', o),
    listJobs: (o: ListOptions & { status?: string } = {}) => m.get<DeidExportJobPage>('/deid-exports', o),
    getJob: (id: string) => m.get<DeidExportJob>(`/deid-exports/${enc(id)}`),
    /** CLINICAL-RISK gate run on the server (consent, k-anonymity, residual-identifier scan). Idempotency-Key required. */
    requestExport: (input: DeidExportRequest, key?: string) => m.create<DeidExportJob>('/deid-exports', input, key),
  };
}
