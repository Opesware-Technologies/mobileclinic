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
export type NerScrubRequest = S['NerScrubRequest'];
export type NerScrubOutcome = S['NerScrubOutcome'];

/** api.research_ctms */
export function createResearchExportsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/research-ctms');
  return {
    recordScrubbingLog: (input: ScrubbingLogRequest, key?: string) => m.create<ScrubbingLogEntry>('/scrubbing-logs', input, key),
    createPipeline: (input: DeidPipelineRequest, key?: string) => m.create<DeidPipeline>('/pipelines', input, key),
    ingestFhir: (input: FhirIngestRequest, key?: string) => m.create<FhirIngestResult>('/fhir/ingest', input, key),
    replayDeadLetter: (id: string, input: FhirReplayRequest = {}, key?: string) =>
      m.create<FhirIngestResult>(`/fhir/dead-letters/${enc(id)}/replay`, input, key),
    privacyAudit: (input: PharmacyPrivacyAuditRequest) => m.post<PharmacyPrivacyAudit>('/pharmacy-exports/privacy-audit', input),
  };
}

/** api.export_jobs */
export function createExportJobsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/research-ctms');
  return {
    createJob: (input: CategoryExportJobRequest, key?: string) => m.create<CategoryExportJob>('/export-jobs', input, key),
    getJob: (id: string) => m.get<CategoryExportJob>(`/export-jobs/${enc(id)}`),
  };
}

/** api.analytics_ai */
export function createNerScrubApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/analytics-ai');
  return {
    scrub: (input: NerScrubRequest) => m.post<NerScrubOutcome>('/ner-scrub-requests', input),
  };
}

/** Java needs explicit facility ids (1..100). 'all' maps to the caller's own facility; no facility = stay offline (null). */
export function facilityIdsFor(scope: string | null | undefined, ownFacilityId?: string | null): string[] | null {
  if (scope && scope !== 'all') return [scope];
  return ownFacilityId ? [ownFacilityId] : null;
}

/** Java export jobs only produce json/csv; other UI formats keep the offline engine. */
export function javaExportFormat(format: string): 'json' | 'csv' | null {
  return format === 'json' || format === 'csv' ? format : null;
}
