/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * GOLDEN VECTORS for the Cameroon statutory payroll calculation ported to Java (BR-017). Produced by running the REAL TypeScript function
 * (calculateCameroonPayroll in src/db/wave1SeedData.ts) over the bracket/threshold boundaries and a seeded pseudo-random sample, and consumed by the Java
 * parity test. Once the file exists this test FAILS if the TypeScript behaviour changes, so TypeScript and Java cannot drift silently.
 * Regenerate deliberately with: UPDATE_GOLDEN=1 npx vitest run payrollGolden
 */
import { describe, it, expect } from 'vitest';
import fs from 'node:fs';
import path from 'node:path';
import { calculateCameroonPayroll } from '../wave1SeedData.ts';

const FILE = path.resolve('src/test/resources/golden/payroll-vectors.json');

function lcg(seed: number) {
  let s = seed >>> 0;
  return () => { s = (Math.imul(s, 1664525) + 1013904223) >>> 0; return s / 0x100000000; };
}

function build() {
  const rows: Array<[number, number, number, number]> = [];
  // boundaries around every threshold of the rules: gross 62,000 / 100,000 / 300,000, CNPS ceiling 750,000, taxable-after-abatement brackets 166,667 / 250,000 / 416,667
  const grossTargets = [0, 1, 61999, 62000, 62001, 99999, 100000, 100001, 299999, 300000, 300001, 749999, 750000, 750001, 1000000, 5000000, 20000000];
  for (const g of grossTargets) {
    rows.push([g, 0, 0, 0]);
    rows.push([Math.floor(g * 0.7), Math.floor(g * 0.1), Math.floor(g * 0.1), g - Math.floor(g * 0.7) - 2 * Math.floor(g * 0.1)]);
  }
  // gross values whose taxable base (0.7*gross - 4.2%*min(gross,750000) - 41667) lands next to each bracket edge
  for (const edge of [166667, 250000, 416667]) {
    for (let g = 200000; g < 2000000; g += 1) {
      const pens = Math.min(g, 750000);
      const taxable = Math.max(0, g * 0.7 - Math.round(pens * 0.042) - 41667);
      if (Math.abs(taxable - edge) < 1.5) { rows.push([g, 0, 0, 0]); if (rows.length > 400) break; }
    }
  }
  const rnd = lcg(20260713);
  for (let i = 0; i < 4000; i++) {
    const scale = [50000, 150000, 400000, 900000, 3000000][Math.floor(rnd() * 5)];
    const base = Math.round(rnd() * scale);
    const a = rnd() < 0.5 ? 0 : Math.round(rnd() * scale * 0.2);
    const b = rnd() < 0.5 ? 0 : Math.round(rnd() * scale * 0.2);
    const c = rnd() < 0.5 ? 0 : Math.round(rnd() * scale * 0.2);
    rows.push([base, a, b, c]);
  }
  // fractional inputs (the TypeScript function accepts any number; the API will accept whole XAF only)
  for (let i = 0; i < 200; i++) rows.push([Math.round(rnd() * 8000000) / 100, Math.round(rnd() * 100000) / 100, 0, Math.round(rnd() * 50000) / 100]);
  // negatives and zero base: documented behaviour (net floored at 0, taxable floored at 0)
  rows.push([-1000, 0, 0, 0], [0, 0, 0, 0], [-5, 100, 0, 0]);
  return rows.map(([a, b, c, d]) => ({ in: { baseSalaryXaf: a, onCallAllowanceXaf: b, clinicalRiskAllowanceXaf: c, transportHousingAllowanceXaf: d }, out: calculateCameroonPayroll(a, b, c, d) }));
}

describe('golden vectors: Cameroon payroll (BR-017)', () => {
  it('matches the committed vectors (regenerate with UPDATE_GOLDEN=1)', () => {
    const vectors = build();
    const doc = { rule: 'calculateCameroonPayroll', count: vectors.length, vectors };
    if (process.env.UPDATE_GOLDEN === '1' || !fs.existsSync(FILE)) {
      fs.mkdirSync(path.dirname(FILE), { recursive: true });
      fs.writeFileSync(FILE, JSON.stringify(doc));
    }
    const committed = JSON.parse(fs.readFileSync(FILE, 'utf8'));
    expect(committed.count).toBeGreaterThan(4000);
    expect(JSON.parse(JSON.stringify(doc))).toEqual(committed);
  });
});
