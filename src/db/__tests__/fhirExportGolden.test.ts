/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * GOLDEN VECTORS for the FHIR R4 ingest parser (BR-021), the pharmacy de-identification, the WHO ATC hierarchy and the age band, ported to Java (D1650-D1655).
 * The REAL TypeScript runs over synthetic inputs (no real data); outputs are written to src/test/resources/golden/fhir-export-vectors.json, which the Java test replays.
 * Only COMPLETE, FHIR-typed inputs and Bundle-level errors are vectors: the TypeScript invents defaults for missing fields (N02BE01, 10 units, 1990-01-01, R69, the first Patient as subject ...) and coerces
 * strings to numbers, which Java refuses (D1650, D1658 strict FHIR R4 validation). Every dispense here names its subject and has a Condition; quantities are JSON numbers.
 * Regenerate deliberately with: UPDATE_GOLDEN=1 npx vitest run fhirExportGolden
 */
process.env.TZ = 'UTC';
import { describe, it, expect, vi } from 'vitest';
import fs from 'node:fs';
import path from 'node:path';
import { clinicalDeidentifier } from '../../services/clinicalDeidentifierService.ts';
import { deidentifyPharmacyRecord, calculateSafeHarborAgeBand } from '../pharmacyDataEngine.ts';

const FILE = path.resolve('src/test/resources/golden/fhir-export-vectors.json');
const FAC = { id: 'fac-test-1', name: 'Test Facility', code: 'T-1', region: 'Littoral' };

const disp = (id: string | undefined, over: Record<string, unknown> = {}) => ({
  resourceType: 'MedicationDispense', ...(id ? { id } : {}), subject: { reference: 'Patient/p1' },
  medicationCodeableConcept: { text: 'Coartem 20/120', coding: [{ code: 'P01BF01', display: 'Artemether/Lumefantrine' }] },
  quantity: { value: 24, unit: 'tablets' }, daysSupply: { value: 3 }, dosageInstruction: [{ text: '4 tablets twice daily' }], ...over,
});
const pat = (id: string, over: Record<string, unknown> = {}) => ({ resourceType: 'Patient', id, gender: 'female', birthDate: '1990-05-14', name: [{ family: 'Famille', given: ['Test'] }], telecom: [{ value: '000' }], address: [{ state: 'Centre', city: 'X' }], ...over });
const cond = (ref: string, code: string, display: string) => ({ resourceType: 'Condition', subject: { reference: ref }, code: { coding: [{ code, display }] } });
const bundle = (...resources: unknown[]) => ({ resourceType: 'Bundle', type: 'collection', entry: resources.map((resource) => ({ resource })) });

const PARSE_CASES: Record<string, unknown> = {
  basic: bundle(pat('p1'), cond('Patient/p1', 'B50.9', 'Malaria'), disp('d1')),
  two_patients: bundle(pat('p1'), pat('p2', { gender: 'male', birthDate: '1950-01-31', address: [{ city: 'Y' }] }), cond('Patient/p1', 'B50.9', 'Malaria'), cond('Patient/p2', 'I10', 'Hypertension'),
    disp('d1'), disp('d2', { subject: { reference: 'Patient/p2' }, medicationCodeableConcept: { coding: [{ code: 'C08CA01', display: 'Amlodipine' }] }, quantity: { value: 30, unit: 'tablets' } })),
  unknown_gender: bundle(pat('p9', { gender: 'unknown' }), cond('Patient/p9', 'J18.9', 'Pneumonia'), disp('d3', { subject: { reference: 'Patient/p9' } })),
  identifier_key: bundle(pat('p1'), cond('Patient/p1', 'B50.9', 'Malaria'), disp(undefined, { identifier: [{ value: ' ext-77 ' }] })),
  no_key: bundle(pat('p1'), cond('Patient/p1', 'B50.9', 'Malaria'), disp(undefined)),
  bare_ref: bundle(pat('p1'), cond('p1', 'B20', 'HIV disease'), disp('d4', { subject: { reference: 'p1' }, medicationCodeableConcept: { coding: [{ code: 'J05AR10', display: 'DTG/3TC/TDF' }] } })),
  other_atc: bundle(pat('p1'), cond('Patient/p1', 'B50.9', 'Malaria'), disp('d5', { medicationCodeableConcept: { text: 'Metformin', coding: [{ code: 'A10BA02' }] } }), disp('d6', { medicationCodeableConcept: { text: 'Amox', coding: [{ code: 'J01CR02', display: 'amoxi' }] } }), disp('d7', { medicationCodeableConcept: { text: 'Ibuprofen', coding: [{ code: 'M01AE01' }] } })),
  err_not_object: 'nope',
  err_not_bundle: { resourceType: 'Patient' },
  err_no_resource_type: { entry: [{}] },
  err_empty_entry: { resourceType: 'Bundle', entry: [] },
  err_no_dispense: bundle(pat('p1')),
  err_both: { resourceType: 'Bundle' },
};

const DOBS = ['1990-05-14', '1936-11-12', '1936-11-13', '1900-01-01', '2026-11-12', '2026-11-13', '2025-11-13', '2010-02-28', '1971-12-31', '2000-02-29', '1980-11-12'];
const DISPENSED = ['2026-01-01T00:00:00Z', '2026-03-31T23:59:59Z', '2026-04-15T10:00:00Z', '2026-11-12T08:30:00Z', '2025-12-31T23:00:00Z', '2026-07-31T12:00:00Z', '2026-09-30T12:00:00Z'];
const ATCS = ['P01BF01', 'J01CR02', 'C08CA01', 'A10BA02', 'J05AR10', 'N02BE01', 'M01AE01', 'J01CR02X', 'B', 'S01'];

describe('FHIR ingest and pharmacy export golden vectors', () => {
  it('replays the TypeScript behaviour', () => {
    const parse: Record<string, unknown> = {};
    for (const [k, input] of Object.entries(PARSE_CASES)) {
      const r = clinicalDeidentifier.parseFhirR4BundleToIngestions(input, FAC);
      parse[k] = {
        input, errors: r.errors,
        records: r.records.map((x) => ({ fhirExternalKey: x.fhirExternalKey ?? null, patientId: x.patientId, dateOfBirth: x.dateOfBirth, gender: x.gender, facilityRegion: x.facilityRegion, medicationName: x.medicationName, genericName: x.genericName,
          atcCode: x.atcCode, drugCategory: x.drugCategory, dosage: x.dosage, durationDays: x.durationDays, quantityDispensed: x.quantityDispensed, unit: x.unit, indicationIcd10: x.indicationIcd10, indicationDescription: x.indicationDescription })),
      };
    }

    const SALT = 'GOLDEN-PHARM-SALT-0001';
    const deid = DOBS.flatMap((dob, i) => DISPENSED.map((at, j) => {
      const rec = { id: `rec-${i}-${j}`, patientId: `pt-${i}`, dateOfBirth: dob, dispensedAt: at, gender: (['male', 'female', 'other'] as const)[(i + j) % 3], facilityName: 'Test Facility', facilityRegion: 'Littoral', prescriberId: 'x', prescriberName: 'Dr X',
        prescriberRole: 'doctor', medicationName: 'Med', genericName: 'Gen', atcCode: ATCS[(i + j) % ATCS.length], drugCategory: 'antibiotic', formulation: 'tablet', dosage: '1 tab', frequency: 'BID', durationDays: 5, quantityDispensed: 10, unit: 'tablets',
        indicationIcd10: 'B50.9', indicationDescription: 'Malaria', adverseReactionObserved: false, unitCostXaf: 1, totalCostXaf: 10, paymentMethod: 'cash' } as never;
      const d = deidentifyPharmacyRecord(rec, SALT);
      return { id: `rec-${i}-${j}`, patientId: `pt-${i}`, dateOfBirth: dob, dispensedAt: at, gender: d.gender, atcCode: d.atcCode, recordToken: d.recordToken, pseudonymPatientToken: d.pseudonymPatientToken, ageBand: d.ageBand,
        dispensationYear: d.dispensationYear, dispensationQuarter: d.dispensationQuarter, relativeDayOffset: d.relativeDayOffset };
    }));

    const ageBands = DOBS.map((dob) => ({ dob, band: calculateSafeHarborAgeBand(dob) }));
    const atc = ATCS.map((code) => {
      const r = clinicalDeidentifier.generateDrugBettermentDataset([{ recordToken: 'T', genericName: 'Gen name', atcCode: code, formulation: 'tablet', dosage: '1', durationDays: 5, adverseReactionObserved: false, ageBand: '30-34', gender: 'male', indicationIcd10: 'X' } as never]);
      return { code, genericName: 'Gen name', hierarchy: r[0].atcHierarchy };
    });
    const out = { parse, salt: SALT, deid, ageBands, atc };

    if (process.env.UPDATE_GOLDEN === '1') {
      fs.mkdirSync(path.dirname(FILE), { recursive: true });
      fs.writeFileSync(FILE, JSON.stringify(out, null, 1) + '\n');
    }
    const stored = JSON.parse(fs.readFileSync(FILE, 'utf8'));
    expect(JSON.parse(JSON.stringify(out))).toEqual(stored);
  });
});
