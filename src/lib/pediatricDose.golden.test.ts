/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * GOLDEN VECTORS for BR-009 (pediatric dose arithmetic) ported to Java. Produced by running the REAL TypeScript (src/lib/pediatricDose.ts, which
 * OfflineSqlEngine.calculatePediatricDose calls). Numbers are encoded as strings so NaN, Infinity and -0 survive JSON. The test FAILS if the TypeScript
 * changes. Regenerate deliberately with: UPDATE_GOLDEN=1 npx vitest run pediatricDose.golden
 */
import { describe, it, expect } from 'vitest';
import fs from 'node:fs';
import path from 'node:path';
import { calculatePediatricDose } from './pediatricDose.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';

const FILE = path.resolve('src/test/resources/golden/pediatric-dose-vectors.json');
const enc = (x: number | undefined): string | null => (x === undefined ? null : Object.is(x, -0) ? '-0' : String(x));
const WEIGHTS = [0, -0, 0.5, 2.5, 3, 7.25, 10, 12.3, 19.99, 25, 40, 65.5, 120, -5, NaN, Infinity];
const MG_PER_KG = [0, 0.1, 1, 7.5, 10, 12.5, 15, 33.33, 100, -2, NaN, Infinity];
const CONC: Array<number | undefined> = [undefined, 0, -0, NaN, 0.5, 1, 24, 40, 120, 250, 0.1, -50, Infinity];

function build() {
  const vectors: unknown[] = [];
  for (const w of WEIGHTS) for (const m of MG_PER_KG) for (const c of CONC) {
    const r = calculatePediatricDose(w, m, c);
    vectors.push({ weightKg: enc(w), mgPerKg: enc(m), concentration: enc(c), mg: enc(r.mg), ml: enc(r.ml) });
  }
  return JSON.parse(JSON.stringify({ generator: 'src/lib/pediatricDose.golden.test.ts', vectors }));
}

describe('golden vectors for the Java pediatric dose parity test (BR-009)', () => {
  it('match the committed file (the TypeScript arithmetic did not change)', () => {
    const fresh = build();
    if (process.env.UPDATE_GOLDEN === '1' || !fs.existsSync(FILE)) {
      fs.mkdirSync(path.dirname(FILE), { recursive: true });
      fs.writeFileSync(FILE, JSON.stringify(fresh));
    }
    expect(JSON.parse(fs.readFileSync(FILE, 'utf8'))).toEqual(fresh);
  });

  it('the offline engine returns exactly what the extracted module returns', () => {
    for (const [w, m, c] of [[12, 15, 24], [3.5, 10, undefined], [20, 7.5, 0], [8, 100, 250]] as const) {
      expect(offlineDb.calculatePediatricDose(w, m, c)).toEqual(calculatePediatricDose(w, m, c));
    }
  });

  it('documents the absence of safety limits: no cap, no validation, falsy concentration gives no ml', () => {
    expect(calculatePediatricDose(1000, 1000)).toEqual({ mg: 1000000, ml: undefined });
    expect(calculatePediatricDose(-5, 10, 2)).toEqual({ mg: -50, ml: -25 });
    expect(calculatePediatricDose(10, 10, 0).ml).toBeUndefined();
    expect(Number.isNaN(calculatePediatricDose(NaN, 10, 2).mg)).toBe(true);
  });
});
