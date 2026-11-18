/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * GOLDEN VECTORS for module 81 (pharmacy dispensation ingest, study-salt rotation, scrubbing-log exports) ported to Java (D1610-D1619). The REAL TypeScript runs on synthetic input.
 * Regenerate deliberately: UPDATE_GOLDEN=1 npx vitest run module81Golden
 */
process.env.TZ = 'UTC';
import { describe, it, expect, vi } from 'vitest';
import fs from 'node:fs';
import path from 'node:path';
import { clinicalDeidentifier } from '../../services/clinicalDeidentifierService.ts';
import { offlineDb } from '../offlineSqlEngine.ts';

const FILE = path.resolve('src/test/resources/golden/module81-vectors.json');
const proto = Object.getPrototypeOf(offlineDb) as Record<string, (...a: unknown[]) => unknown>;

const bundle = (entries: unknown[]) => ({ resourceType: 'Bundle', entry: entries.map((resource) => ({ resource })) });
const pat = { resourceType: 'Patient', id: 'pt-1', gender: 'female', birthDate: '1985-03-09', name: [{ given: ['Aline', 'Marie'], family: 'Test' }], telecom: [{ value: '+000 0' }], address: [{ state: 'Littoral', city: 'CityA', district: 'DistA' }] };
const cond = { resourceType: 'Condition', subject: { reference: 'Patient/pt-1' }, code: { coding: [{ code: 'B54', display: 'Malaria' }] } };
const disp = (id: string, atc: string, extra: Record<string, unknown> = {}) => ({ resourceType: 'MedicationDispense', id, subject: { reference: 'Patient/pt-1' }, medicationCodeableConcept: { text: `Med ${id}`, coding: [{ code: atc, display: `Gen ${id}` }] }, quantity: { value: 12, unit: 'caps' }, daysSupply: { value: 3 }, dosageInstruction: [{ text: '2 caps TID' }], ...extra });

// Java reads a bundle with strict FHIR R4 validation and no defaults (D1658): the vectors are COMPLETE inputs only (every dispense has a subject, a Condition and a named facility),
// so no value the TypeScript invents for a missing field is pinned here.
const FAC = { id: 'fac-g1', name: 'Golden Facility', code: 'G-1', region: 'Centre' };
const INGEST_CASES: Record<string, unknown> = {
  happy: bundle([pat, cond, disp('d1', 'P01BF01'), disp('d2', 'J01CA04'), disp('d3', 'J05AR01'), disp('d4', 'C09AA05'), disp('d5', 'A10BA02'), disp('d6', 'N02BE01'), disp('d1', 'P01BF01')]),
  noIdentifier: bundle([pat, cond, disp('', 'N02BE01', { id: undefined })]),
  identifierValue: bundle([pat, cond, disp('', 'N02BE01', { id: undefined, identifier: [{ value: 'EXT-9' }] })]),
  notBundle: { resourceType: 'Patient' },
  emptyEntry: { resourceType: 'Bundle', entry: [] },
  noDispense: bundle([pat, cond]),
  notObject: null,
};

const LOGS = [
  { logId: 'SCRUB-20261112-101', timestamp: '2026-11-12T08:00:00.000Z', operationType: 'RESEARCH_EXPORT_DOWNLOAD', selectedCategory: 'clinical_medicine_research', categoryLabel: 'Clinical, Medicine Research', outputFormat: 'csv', recordCount: 5, piiFieldsScrubbedCount: 20, complianceStandard: 'HIPAA "Safe" Harbor', rulesApplied: ['a', 'b'], schemaValidationStatus: 'VERIFIED', certificateDigestShort: 'abc123', zeroPhiAttested: true },
  { logId: 'SCRUB-20261112-102', timestamp: '2026-11-12T09:00:00.000Z', operationType: 'PHARMACY_DATASET_DOWNLOAD', selectedCategory: 'pharmacy_safe_harbor', categoryLabel: 'Pharmacy', outputFormat: 'json', recordCount: 0, piiFieldsScrubbedCount: 0, complianceStandard: 'X', rulesApplied: [], schemaValidationStatus: 'NOT_APPLICABLE', certificateDigestShort: 'def456', zeroPhiAttested: false },
];

describe('module 81 golden vectors', () => {
  it('replays the real TypeScript', () => {
    const ingest: Record<string, unknown> = {};
    for (const [k, v] of Object.entries(INGEST_CASES)) {
      const r = clinicalDeidentifier.parseFhirR4BundleToIngestions(v, FAC);
      // non-deterministic / invented-price fields are excluded: Java takes ids/time/price from injected sources
      const records = r.records.map((x) => {
        const { encounterId: _e, batchNumber: _b, unitCostXaf: _u, totalCostXaf: _t, patientId, ...rest } = x as Record<string, unknown>;
        return { ...rest, patientIdGiven: !String(patientId).startsWith('fhir-pt-') ? patientId : null };
      });
      ingest[k] = { input: v, errors: r.errors, records };
    }
    const salts: unknown[] = [];
    for (const id of ['IRB-2026-MINSANTE-084', 'STUDY-X']) {
      const self = { state: {} as Record<string, unknown>, saveState() {}, getActiveActorName: () => 'actor', getCurrentUser: () => null, recordGlobalAuditLog() {}, getStudyProtocolSalt: proto.getStudyProtocolSalt };
      const init = proto.getStudyProtocolSalt.call(self, id) as { salt: string; keyVersion: number };
      const buf = new Uint8Array(16).map((_, i) => i * 7 + 1);
      const spy = vi.spyOn(globalThis.crypto, 'getRandomValues').mockImplementation(((a: Uint8Array) => { a.set(buf); return a; }) as never);
      const rot = proto.rotateStudySalt.call(self, id, 'rot-actor') as { salt: string; keyVersion: number };
      spy.mockRestore();
      salts.push({ protocolId: id, masterKey: 'OPES-STUDY-KMS-MASTER', initialSalt: init.salt, entropyHex: Array.from(buf).map((b) => b.toString(16).padStart(2, '0')).join(''), rotatedSalt: rot.salt, rotatedVersion: rot.keyVersion });
    }
    const self = { getScrubbingLogs: () => LOGS };
    const csv = proto.exportScrubbingLogsCsv.call(self) as string;
    const jsonRaw = JSON.parse(proto.exportScrubbingLogsJson.call(self) as string);
    const out = { ingest, salts, scrubbing: { logs: LOGS, csv, json: { ...jsonRaw, exportedAt: '<injected>' } } };
    if (process.env.UPDATE_GOLDEN) fs.writeFileSync(FILE, JSON.stringify(out, null, 2) + '\n');
    expect(JSON.parse(fs.readFileSync(FILE, 'utf8'))).toEqual(JSON.parse(JSON.stringify(out)));
  });
});
