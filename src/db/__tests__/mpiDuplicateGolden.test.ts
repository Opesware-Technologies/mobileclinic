/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * GOLDEN VECTORS for the ONLY patient-identity matching rule that exists in the TypeScript: the "already known locally?" test inside
 * offlineDb.importMpiPatientToLocal: (p.nationalHealthId && p.nationalHealthId === mpi.ins) || p.phone === mpi.phone.
 * The vectors are produced by running the REAL engine method (not a copy of the rule); the Java DuplicateMatcher is parity-tested against them.
 * The TypeScript has no duplicate detection or merge. Blank phones are excluded from the vectors: there the TS matches two empty strings
 * (a defect, fixed in Java, where a blank phone never matches).
 * Regenerate deliberately with: UPDATE_GOLDEN=1 npx vitest run mpiDuplicateGolden
 */
import { describe, it, expect } from 'vitest';
import fs from 'node:fs';
import path from 'node:path';
import { offlineDb } from '../offlineSqlEngine.ts';

const FILE = path.resolve('src/test/resources/golden/mpi-duplicate-vectors.json');
const NHIDS: Array<string | undefined> = [undefined, '', 'INS-1', 'INS-2', 'ins-1', ' INS-1'];
const PHONES = ['+237600000001', '+237600000002', '+237 600000001', '237600000001'];

function build() {
  const rows: any[] = [];
  for (const an of NHIDS) for (const ap of PHONES) for (const bn of NHIDS) for (const bp of PHONES) {
    const existing: any = { id: 'existing', clinicNumber: 'MC-1', nationalHealthId: an, fullName: 'A', age: 30, gender: 'female', phone: ap, village: 'V', knownAllergies: [], chronicConditions: [], registeredAt: '2026-01-01T00:00:00.000Z' };
    (offlineDb as any).state.patients = [existing];
    const got = offlineDb.importMpiPatientToLocal({ ins: bn ?? '', fullName: 'B', birthDate: '1990-01-01', gender: 'female', phone: bp, region: 'Centre', healthDistrict: 'D', primaryFacility: 'F', matchConfidence: 1, status: 'active' });
    rows.push({ a: { nationalHealthId: an ?? null, phone: ap }, b: { nationalHealthId: bn ?? null, phone: bp }, match: got.id === 'existing' });
  }
  return rows;
}

describe('golden vectors: patient identity match (importMpiPatientToLocal)', () => {
  it('matches the committed vectors (regenerate with UPDATE_GOLDEN=1)', () => {
    offlineDb.resetToDefault();
    const vectors = build();
    offlineDb.resetToDefault();
    const doc = { rule: 'importMpiPatientToLocal existing-patient test', count: vectors.length, vectors };
    if (process.env.UPDATE_GOLDEN === '1' || !fs.existsSync(FILE)) {
      fs.mkdirSync(path.dirname(FILE), { recursive: true });
      fs.writeFileSync(FILE, JSON.stringify(doc));
    }
    const committed = JSON.parse(fs.readFileSync(FILE, 'utf8'));
    expect(committed.count).toBe(NHIDS.length ** 2 * PHONES.length ** 2);
    expect(committed.vectors.some((v: any) => v.match) && committed.vectors.some((v: any) => !v.match)).toBe(true);
    expect(doc).toEqual(committed);
  });
});
