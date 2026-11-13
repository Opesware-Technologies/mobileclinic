/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * GOLDEN VECTORS for the dosing rules ported to Java (BR-008). Produced by running the REAL TypeScript code (src/lib/dosing.ts, extracted verbatim
 * from PrescriptionHelper.tsx) over every regimen branch x ages x weights, in English and French, and consumed by the Java parity test.
 * Once the file exists this test FAILS if the TypeScript behaviour changes, so TypeScript and Java cannot drift silently.
 * Regenerate deliberately with: UPDATE_GOLDEN=1 npx vitest run dosing.golden
 */
import { describe, it, expect } from 'vitest';
import fs from 'node:fs';
import path from 'node:path';
import { defaultWeightKg, isPediatricPatient, suggestRegimen } from './dosing.ts';
import { translations } from '../i18n/translations.ts';
import type { InventoryItem } from '../types/index.ts';

const FILE = path.resolve('src/test/resources/golden/dosing-vectors.json');

// [name, category, form, unit]: every branch, aliases, the category-only matches, and the documented quirks (substring name match, e.g. "Torsemide" contains "ors")
const ITEMS: Array<[string, string, string, string]> = [
  ['Coartem 20/120', 'antimalarial', 'tablet', 'strips'],
  ['Artemether-Lumefantrine', 'antimalarial', 'tablet', 'strips'],
  ['Quinine', 'antimalarial', 'tablet', 'strips'],                 // category match only
  ['COARTEM DISPERSIBLE', 'other', 'tablet', 'strips'],            // name match, upper case
  ['Paracetamol 500mg', 'analgesic', 'tablet', 'strips'],
  ['Acetaminophen', 'other', 'tablet', 'strips'],
  ['Ibuprofen 400mg', 'analgesic', 'tablet', 'strips'],            // category match: gets the paracetamol regimen (quirk)
  ['Amoxicillin 500mg', 'antibiotic', 'tablet', 'strips'],
  ['Ciprofloxacin 500mg', 'antibiotic', 'tablet', 'strips'],       // category match: gets the amoxicillin regimen (quirk)
  ['Oral Rehydration Salts', 'supplies', 'kit', 'sachets'],
  ['ORS sachet', 'other', 'kit', 'sachets'],
  ['Zinc 20mg', 'supplies', 'tablet', 'strips'],                   // category match: gets the ORS regimen (quirk)
  ['Torsemide 10mg', 'antihypertensive', 'tablet', 'strips'],      // name contains "ors" => ORS regimen (substring quirk)
  ['Metformin 500mg', 'antidiabetic', 'tablet', 'strips'],
  ['Glibenclamide 5mg', 'antidiabetic', 'tablet', 'strips'],
  ['Amlodipine 5mg', 'antihypertensive', 'tablet', 'strips'],
  ['Enalapril 5mg', 'antihypertensive', 'tablet', 'strips'],
  ['Salbutamol Inhaler 100mcg', 'respiratory', 'solution', 'inhalers'],
  ['Beclometasone', 'respiratory', 'solution', 'inhalers'],
  ['Vitamin A', 'other', 'syrup', 'bottles'],                      // generic branch (unreachable with the 7 official categories, reachable with legacy data)
  ['Cough Syrup', 'other', 'syrup', 'bottles'],
  ['First Aid Pack', 'other', 'kit', 'kits'],
];
const AGES = [0, 1, 3, 5, 8, 11, 12, 14, 17, 18, 30, 70];
const WEIGHTS = [3, 8, 12, 14, 15, 19, 24, 25, 34, 35, 39, 40, 65];

function mk(i: number): InventoryItem {
  const [name, category, form, unit] = ITEMS[i];
  return { id: `i${i}`, name, genericName: name, category, form, unit, stockQuantity: 10, minThreshold: 5, batchNumber: 'B', expiryDate: '2030-01-01' } as unknown as InventoryItem;
}

function build() {
  const suggestions: unknown[] = [];
  let n = 0;
  for (let i = 0; i < ITEMS.length; i++) for (const age of AGES) for (const w of WEIGHTS) {
    for (const lang of ['en', 'fr'] as const) {
      if (lang === 'fr' && n++ % 4 !== 0) continue;               // French on a quarter of the grid keeps the file small but covers both texts everywhere
      const t = translations[lang];
      const texts = { freqTDS: t.freqTDS, contraindicatedChild: t.contraindicatedChild };
      const isPediatric = isPediatricPatient(age, w);
      const s = suggestRegimen(mk(i), { currentWeight: w, patientAge: age, isPediatric, t: texts });
      suggestions.push({ item: { name: ITEMS[i][0], category: ITEMS[i][1], form: ITEMS[i][2], unit: ITEMS[i][3] }, age, weight: w, texts,
        out: { suitable: s.suitable, dosage: s.dosage, frequency: s.frequency, durationDays: s.durationDays, quantityDispensed: s.quantityDispensed, instructions: s.instructions,
               formulaReason: s.formulaReason, warningNote: s.warningNote, isPediatricRegimen: s.isPediatricRegimen } });
    }
  }
  const weights: unknown[] = [];
  for (const initial of [undefined, 0, -3, 55.5]) for (let age = 0; age <= 90; age++) for (const gender of ['male', 'female', 'other']) {
    weights.push({ initialWeight: initial ?? null, age, gender, out: defaultWeightKg(initial, age, gender) });
  }
  const pediatric: unknown[] = [];
  for (const age of [0, 5, 11, 12, 30]) for (const w of [3, 39, 40, 41, 80]) pediatric.push({ age, weight: w, out: isPediatricPatient(age, w) });
  return JSON.parse(JSON.stringify({ generator: 'src/lib/dosing.golden.test.ts', suggestions, weights, pediatric }));
}

describe('golden vectors for the Java dosing parity test', () => {
  it('match the committed file (the TypeScript dosing rules did not change)', () => {
    const fresh = build();
    if (process.env.UPDATE_GOLDEN === '1' || !fs.existsSync(FILE)) {
      fs.mkdirSync(path.dirname(FILE), { recursive: true });
      fs.writeFileSync(FILE, JSON.stringify(fresh));
    }
    const committed = JSON.parse(fs.readFileSync(FILE, 'utf8'));
    expect(committed.suggestions.length).toBeGreaterThan(3000);
    expect(committed).toEqual(fresh);
  });

  it('covers every regimen branch and every outcome shape', () => {
    const c = JSON.parse(fs.readFileSync(FILE, 'utf8'));
    const reasons = new Set(c.suggestions.map((s: any) => String(s.out.formulaReason).split(':')[0].replace(/\(.*$/, '').trim()));
    expect(reasons.size).toBeGreaterThan(10);
    expect(new Set(c.suggestions.map((s: any) => s.out.suitable))).toEqual(new Set([true, false]));
    expect(c.suggestions.some((s: any) => s.out.warningNote)).toBe(true);
    expect(c.suggestions.some((s: any) => s.out.formulaReason.startsWith('Estimated from unit stock'))).toBe(true);
    expect(new Set(c.suggestions.map((s: any) => s.texts.freqTDS)).size).toBe(2);   // English and French
  });
});
