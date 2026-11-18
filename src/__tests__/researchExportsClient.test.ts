import { describe, expect, it } from 'vitest';
import { describeClient, type Row } from './apiHarness';
import { createResearchExportsApi, createExportJobsApi, createNerScrubApi, facilityIdsFor, javaExportFormat } from '../api/researchExportsApi';

const body = { x: 1 } as never;
const R = '/api/v1/research-ctms';
type A = ReturnType<typeof createResearchExportsApi>;
const r: Row<A>[] = [
  { name: 'recordScrubbingLog', call: (a) => a.recordScrubbingLog(body), method: 'POST', path: `${R}/scrubbing-logs`, idem: true, body: { x: 1 } },
  { name: 'createPipeline', call: (a) => a.createPipeline(body), method: 'POST', path: `${R}/pipelines`, idem: true, body: { x: 1 } },
  { name: 'ingestFhir', call: (a) => a.ingestFhir(body), method: 'POST', path: `${R}/fhir/ingest`, idem: true, body: { x: 1 } },
  { name: 'replayDeadLetter', call: (a) => a.replayDeadLetter('d 1'), method: 'POST', path: `${R}/fhir/dead-letters/d%201/replay`, idem: true, body: {} },
  { name: 'privacyAudit', call: (a) => a.privacyAudit(body), method: 'POST', path: `${R}/pharmacy-exports/privacy-audit`, idem: false, body: { x: 1 } },
];
describeClient('research exports (Node replacements)', (c) => createResearchExportsApi(c), r, { idemRetry: (a, k) => a.ingestFhir(body, k) });

type J = ReturnType<typeof createExportJobsApi>;
const j: Row<J>[] = [
  { name: 'createJob', call: (a) => a.createJob(body), method: 'POST', path: `${R}/export-jobs`, idem: true, body: { x: 1 } },
  { name: 'getJob', call: (a) => a.getJob('j1'), method: 'GET', path: `${R}/export-jobs/j1`, idem: false },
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
  it('only json/csv go to Java export jobs', () => {
    expect(javaExportFormat('csv')).toBe('csv');
    expect(javaExportFormat('fhir_json')).toBeNull();
  });
});
