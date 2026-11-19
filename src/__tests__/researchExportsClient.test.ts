import { describe, expect, it } from 'vitest';
import { describeClient, type Row } from './apiHarness';
import { vi } from 'vitest';
import { createResearchExportsApi, createExportJobsApi, createNerScrubApi, facilityIdsFor, javaExportFormat, needsFacilityPick, savePipelineOnServer, pipelineRequestBody } from '../api/researchExportsApi';

const body = { x: 1 } as never;
const R = '/api/v1/research-ctms';
type A = ReturnType<typeof createResearchExportsApi>;
const r: Row<A>[] = [
  { name: 'recordScrubbingLog', call: (a) => a.recordScrubbingLog(body), method: 'POST', path: `${R}/scrubbing-logs`, idem: true, body: { x: 1 } },
  { name: 'createPipeline', call: (a) => a.createPipeline(body), method: 'POST', path: `${R}/pipelines`, idem: true, body: { x: 1 } },
  { name: 'ingestFhir', call: (a) => a.ingestFhir(body), method: 'POST', path: `${R}/fhir/ingest`, idem: true, body: { x: 1 } },
  { name: 'replayDeadLetter', call: (a) => a.replayDeadLetter('d 1'), method: 'POST', path: `${R}/fhir/dead-letters/d%201/replay`, idem: true, body: {} },
  { name: 'privacyAudit', call: (a) => a.privacyAudit(body), method: 'POST', path: `${R}/pharmacy-exports/privacy-audit`, idem: false, body: { x: 1 } },
  { name: 'updatePipeline', call: (a) => a.updatePipeline('p 1', body, 3), method: 'PUT', path: `${R}/pipelines/p%201`, idem: false, body: { x: 1 }, ifMatch: '3' },
  { name: 'pharmacyPreview', call: (a) => a.pharmacyPreview(['fac-1'], 'antibiotic'), method: 'GET', path: `${R}/pharmacy-exports/preview?facilityIds=fac-1&drugCategory=antibiotic`, idem: false },
  { name: 'pharmacyPreview all classes', call: (a) => a.pharmacyPreview(['fac-1'], 'all'), method: 'GET', path: `${R}/pharmacy-exports/preview?facilityIds=fac-1`, idem: false },
  { name: 'createPharmacyExport', call: (a) => a.createPharmacyExport(body), method: 'POST', path: `${R}/pharmacy-exports`, idem: true, body: { x: 1 } },
  { name: 'listPharmacyExports', call: (a) => a.listPharmacyExports(), method: 'GET', path: `${R}/pharmacy-exports?limit=20`, idem: false },
  { name: 'getPharmacyExport', call: (a) => a.getPharmacyExport('x 1'), method: 'GET', path: `${R}/pharmacy-exports/x%201`, idem: false },
];
describeClient('research exports (Node replacements)', (c) => createResearchExportsApi(c), r, { idemRetry: (a, k) => a.ingestFhir(body, k) });

type J = ReturnType<typeof createExportJobsApi>;
const j: Row<J>[] = [
  { name: 'createJob', call: (a) => a.createJob(body), method: 'POST', path: `${R}/export-jobs`, idem: true, body: { x: 1 } },
  { name: 'getJob', call: (a) => a.getJob('j1'), method: 'GET', path: `${R}/export-jobs/j1`, idem: false },
  { name: 'issueDownloadLink', call: (a) => a.issueDownloadLink('j1'), method: 'POST', path: `${R}/export-jobs/j1/download-links`, idem: false },
  { name: 'download', call: (a) => a.download('j1', '9.ab'), method: 'GET', path: `${R}/export-jobs/j1/download?ref=9.ab`, idem: false },
];
describeClient('export jobs', (c) => createExportJobsApi(c), j, { idemRetry: (a, k) => a.createJob(body, k) });

describe('ner scrub client', () => {
  it('POSTs the text to the analytics-ai NER endpoint', async () => {
    const seen: Array<[string, string, unknown]> = [];
    const client = { call: async (m: string, p: string, b?: unknown) => { seen.push([m, p, b]); return {} as never; } } as never;
    await createNerScrubApi(client).scrub({ rawText: 'x' });
    expect(seen).toEqual([['POST', '/api/v1/analytics-ai/ner-scrub-requests', { rawText: 'x' }]]);
  });
});

describe('Node-route replacement helpers', () => {
  it('maps facility scope: explicit id, all -> own facility, or stay offline', () => {
    expect(facilityIdsFor('f1')).toEqual(['f1']);
    expect(facilityIdsFor('all', 'own')).toEqual(['own']);
    expect(facilityIdsFor('all')).toBeNull();
  });
  it('asks for one facility only when Java is on and the scope is "all"', () => {
    expect(needsFacilityPick(true, 'all')).toBe(true);
    expect(needsFacilityPick(true, 'f1')).toBe(false);
    expect(needsFacilityPick(false, 'all')).toBe(false);   // flag OFF: offline behaviour unchanged
    expect(needsFacilityPick(true, 'all', 'own')).toBe(false);
  });
  it('json/csv/FHIR bundle go to Java export jobs; sql/jsonl stay offline', () => {
    expect(javaExportFormat('csv')).toBe('csv');
    expect(javaExportFormat('fhir_json')).toBe('fhir');
    expect(javaExportFormat('sql')).toBeNull();
    expect(javaExportFormat('jsonl')).toBeNull();
  });
  it('saving an edited pipeline updates the linked server pipeline (If-Match) instead of creating a new one', async () => {
    const api = { createPipeline: vi.fn(async () => ({ id: 'srv-1', version: 1 }) as never), updatePipeline: vi.fn(async () => ({ id: 'srv-1', version: 2 }) as never) };
    const local = { id: 'pipe-1', name: 'P', createdAt: 'c', updatedAt: 'u' };
    await savePipelineOnServer(api, local);
    expect(api.createPipeline).toHaveBeenCalledWith({ name: 'P' }, 'pipeline-pipe-1');
    await savePipelineOnServer(api, { ...local, name: 'P2', serverId: 'srv-1', serverVersion: 1 });
    expect(api.updatePipeline).toHaveBeenCalledWith('srv-1', { name: 'P2' }, 1);
    expect(api.createPipeline).toHaveBeenCalledTimes(1);
    expect(pipelineRequestBody({ id: 'x', serverId: 's', serverVersion: 2, name: 'n' })).toEqual({ name: 'n' });
  });
});
