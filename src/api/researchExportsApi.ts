/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Java replacements for the deprecated Node/Express research routes in server.ts (docs/MIGRATION_STATUS.md, "Node server retirement").
 * - research_ctms flag: scrubbing logs, de-identification pipelines, FHIR dispensation ingest + dead-letter replay, pharmacy privacy audit.
 * - export_jobs flag:   asynchronous category export jobs (replaces POST /api/exports/jobs and GET /api/exports/jobs/:jobId).
 * - analytics_ai flag:  NER free-text scrubbing (replaces POST /api/exports/scrub-notes-ner).
 * Every create sends an Idempotency-Key; errors surface as ApiProblem (RFC 9457) so callers can fall back to the offline engine.
 */
import type { components } from './generated/opes-v1';
import { type Client, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type ScrubbingLogRequest = S['ScrubbingLogRequest'];
export type ScrubbingLogEntry = S['ScrubbingLogEntry'];
export type DeidPipelineRequest = S['DeidPipelineRequest'];
export type DeidPipeline = S['DeidPipeline'];
export type FhirIngestRequest = S['FhirIngestRequest'];
export type FhirIngestResult = S['FhirIngestResult'];
export type FhirReplayRequest = S['FhirReplayRequest'];
export type PharmacyPrivacyAuditRequest = S['PharmacyPrivacyAuditRequest'];
export type PharmacyPrivacyAudit = S['PharmacyPrivacyAudit'];
export type CategoryExportJobRequest = S['CategoryExportJobRequest'];
export type CategoryExportJob = S['CategoryExportJob'];
export type PharmacyExportRequest = S['PharmacyExportRequest'];
export type PharmacyExportJob = S['PharmacyExportJob'];
export type PharmacyExportJobPage = S['PharmacyExportJobPage'];
export type PharmacyExportPreview = S['PharmacyExportPreview'];
export type ExportDownloadLink = S['ExportDownloadLink'];
export type NerScrubRequest = S['NerScrubRequest'];
export type NerScrubOutcome = S['NerScrubOutcome'];

/** api.research_ctms */
export function createResearchExportsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/research-ctms');
  return {
    recordScrubbingLog: (input: ScrubbingLogRequest, key?: string) => m.create<ScrubbingLogEntry>('/scrubbing-logs', input, key),
    createPipeline: (input: DeidPipelineRequest, key?: string) => m.create<DeidPipeline>('/pipelines', input, key),
    /** Updates the server pipeline in place: If-Match carries the server version (428 without it, 412 when stale). */
    updatePipeline: (id: string, input: DeidPipelineRequest, version: number) => m.put<DeidPipeline>(`/pipelines/${enc(id)}`, input, version),
    ingestFhir: (input: FhirIngestRequest, key?: string) => m.create<FhirIngestResult>('/fhir/ingest', input, key),
    replayDeadLetter: (id: string, input: FhirReplayRequest = {}, key?: string) =>
      m.create<FhirIngestResult>(`/fhir/dead-letters/${enc(id)}/replay`, input, key),
    privacyAudit: (input: PharmacyPrivacyAuditRequest) => m.post<PharmacyPrivacyAudit>('/pharmacy-exports/privacy-audit', input),
    /** Aggregates only (cells below 5 come back as -1). */
    pharmacyPreview: (facilityIds: string[], drugCategory?: string) =>
      m.get<PharmacyExportPreview>('/pharmacy-exports/preview', { facilityIds: facilityIds.join(','), ...(drugCategory && drugCategory !== 'all' ? { drugCategory } : {}) }),
    /** The artefact RECORD only: the payload is never returned (D139). */
    createPharmacyExport: (input: PharmacyExportRequest, key?: string) => m.create<PharmacyExportJob>('/pharmacy-exports', input, key),
    listPharmacyExports: () => m.get<PharmacyExportJobPage>('/pharmacy-exports', { limit: 20 }),
    getPharmacyExport: (id: string) => m.get<PharmacyExportJob>(`/pharmacy-exports/${enc(id)}`),
  };
}

/** api.export_jobs */
export function createExportJobsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/research-ctms');
  return {
    createJob: (input: CategoryExportJobRequest, key?: string) => m.create<CategoryExportJob>('/export-jobs', input, key),
    getJob: (id: string) => m.get<CategoryExportJob>(`/export-jobs/${enc(id)}`),
    /** Short-lived, requester-bound reference; every issue is audited server-side. */
    issueDownloadLink: (id: string) => m.post<ExportDownloadLink>(`/export-jobs/${enc(id)}/download-links`),
    /** The de-identified payload (JSON, FHIR R4 Bundle or CSV text). */
    download: (id: string, ref: string) => m.get<unknown>(`/export-jobs/${enc(id)}/download`, { ref }),
  };
}

/** api.analytics_ai */
export function createNerScrubApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/analytics-ai');
  return {
    scrub: (input: NerScrubRequest) => m.post<NerScrubOutcome>('/ner-scrub-requests', input),
  };
}

/** Java needs explicit facility ids (1..100). 'all' maps to the caller's own facility; no facility = null (the UI asks the user to pick one). */
export function facilityIdsFor(scope: string | null | undefined, ownFacilityId?: string | null): string[] | null {
  if (scope && scope !== 'all') return [scope];
  return ownFacilityId ? [ownFacilityId] : null;
}

/** True when a Java call is about to run but the scope is "all" (no explicit facility): the UI must ask the user to pick ONE facility instead of silently staying offline. */
export function needsFacilityPick(javaOn: boolean, scope: string | null | undefined, ownFacilityId?: string | null): boolean {
  return javaOn && facilityIdsFor(scope, ownFacilityId) === null;
}

/** Java export jobs produce json, csv and a de-identified FHIR R4 Bundle ('fhir'); sql/jsonl keep the offline engine. */
export function javaExportFormat(format: string): 'json' | 'csv' | 'fhir' | null {
  if (format === 'fhir_json') return 'fhir';
  return format === 'json' || format === 'csv' ? format : null;
}

/** The request body of a local pipeline: local ids, timestamps and the server link are never sent. */
export function pipelineRequestBody(pipeline: { id: string; createdAt?: string; updatedAt?: string; serverId?: string; serverVersion?: number } & Record<string, unknown>): DeidPipelineRequest {
  const { id: _id, createdAt: _c, updatedAt: _u, serverId: _s, serverVersion: _v, ...body } = pipeline;
  return body as unknown as DeidPipelineRequest;
}

/**
 * Saves a local pipeline on the server: an already-linked pipeline is UPDATED in place (PUT with If-Match = server version), only a
 * never-saved one is created. Returns the server pipeline (its id and new version are the link to keep).
 */
export function savePipelineOnServer(
  api: Pick<ReturnType<typeof createResearchExportsApi>, 'createPipeline' | 'updatePipeline'>,
  pipeline: { id: string; updatedAt?: string; serverId?: string; serverVersion?: number } & Record<string, unknown>,
): Promise<DeidPipeline> {
  const body = pipelineRequestBody(pipeline);
  if (pipeline.serverId && typeof pipeline.serverVersion === 'number') return api.updatePipeline(pipeline.serverId, body, pipeline.serverVersion);
  return api.createPipeline(body, `pipeline-${pipeline.id}`);
}
