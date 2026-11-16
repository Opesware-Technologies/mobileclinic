/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * GOLDEN VECTORS for the age-bracket statistics (module 1, D1540) ported to Java (PatientRepository.ageBracketStats, GET patient-access/patients/age-bracket-stats).
 * Produced by running the REAL TypeScript method offlineDb.getAgeBracketStats() over boundary ages (14/15, 64/65) and seeded pseudo-random age lists; consumed
 * by the Java parity test PatientAgeBracketStatsTest; this test fails if the TypeScript behaviour changes.
 * Regenerate deliberately with: UPDATE_GOLDEN=1 npx vitest run ageBracketGolden
 */
import { describe, it, expect } from 'vitest';
import fs from 'node:fs';
import path from 'node:path';
import { offlineDb } from '../offlineSqlEngine.ts';

const FILE = path.resolve('src/test/resources/golden/age-bracket-vectors.json');

function lcg(seed: number) {
  let s = seed >>> 0;
  return () => { s = (Math.imul(s, 1664525) + 1013904223) >>> 0; return s / 0x100000000; };
}

function build() {
  const rnd = lcg(20261115);
  const lists: number[][] = [[], [0], [14], [15], [64], [65], [150], [14, 15, 64, 65], [0, 0, 14, 15, 15, 64, 64, 65, 65, 120]];
  for (let n = 0; n < 200; n++) lists.push(Array.from({ length: 1 + Math.floor(rnd() * 40) }, () => Math.floor(rnd() * 151)));
  const state = (offlineDb as unknown as { state: { patients: unknown[] } }).state;
  const original = state.patients;
  try {
    return lists.map((ages) => {
      state.patients = ages.map((age, i) => ({ id: `a${i}`, age }));
      return { ages, out: offlineDb.getAgeBracketStats() };
    });
  } finally {
    state.patients = original;
  }
}

describe('golden vectors: age-bracket statistics (module 1)', () => {
  it('matches the committed vectors (regenerate with UPDATE_GOLDEN=1)', () => {
    const vectors = build();
    const doc = { rule: 'getAgeBracketStats', count: vectors.length, vectors };
    if (process.env.UPDATE_GOLDEN === '1') { fs.mkdirSync(path.dirname(FILE), { recursive: true }); fs.writeFileSync(FILE, JSON.stringify(doc, null, 1) + '\n'); }
    expect(JSON.parse(fs.readFileSync(FILE, 'utf8'))).toEqual(JSON.parse(JSON.stringify(doc)));
  });
});
