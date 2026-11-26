/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Measured-weight rules for dosing: no weight => blocked (never an age estimate), implausible weight => blocked, French display of the device table.
 */
import { describe, it, expect } from 'vitest';
import { validateMeasuredWeight, plausibleWeightRange, weightProblemText, localiseSuggestion, localiseDoseText, suggestRegimen } from '../dosing.ts';
import type { InventoryItem } from '../../types/index.ts';

const item = (name: string, category: string): InventoryItem =>
  ({ id: name, name, genericName: name, category, form: 'tablet', unit: 'strips', stockQuantity: 10, minThreshold: 1, batchNumber: 'B', expiryDate: '2030-01-01' }) as unknown as InventoryItem;

describe('validateMeasuredWeight', () => {
  it('no weight blocks dosing (empty, blank, null, undefined, zero)', () => {
    for (const raw of ['', '   ', null, undefined, 0, '0']) {
      const c = validateMeasuredWeight(raw as never, 1);
      expect(c.ok).toBe(false);
      if (!c.ok) expect(c.reason).toBe('missing');
    }
    expect(weightProblemText(validateMeasuredWeight('', 1), 'en')).toMatch(/measured weight/);
    expect(weightProblemText(validateMeasuredWeight('', 1), 'fr')).toMatch(/poids mesuré/);
  });

  it('never invents a weight for a neonate or infant', () => {
    const c = validateMeasuredWeight(undefined, 0);
    expect(c.ok).toBe(false);
  });

  it('accepts a plausible measured weight (decimal comma too)', () => {
    expect(validateMeasuredWeight('3,4', 0)).toEqual({ ok: true, kg: 3.4 });
    expect(validateMeasuredWeight(18.5, 5)).toEqual({ ok: true, kg: 18.5 });
  });

  it('refuses non-numbers and negatives', () => {
    const c = validateMeasuredWeight('abc', 4);
    expect(c.ok || c.reason).toBe('not_a_number');
    const d = validateMeasuredWeight(-2, 4);
    expect(d.ok || d.reason).toBe('not_a_number');
  });

  it('refuses a weight outside the plausible range for the age (typing / unit error)', () => {
    const c = validateMeasuredWeight('185', 4); // 18.5 typed as 185
    expect(c.ok).toBe(false);
    if (!c.ok) { expect(c.reason).toBe('out_of_range'); expect(c.range).toEqual(plausibleWeightRange(4)); }
    expect(weightProblemText(c, 'en')).toMatch(/plausible range.*6–45 kg/);
    expect(validateMeasuredWeight('3500', 0).ok).toBe(false); // grams typed for kg
    expect(validateMeasuredWeight('2', 10).ok).toBe(false);
  });

  it('range edges are inclusive; unknown age uses the widest bounds', () => {
    const r = plausibleWeightRange(2);
    expect(validateMeasuredWeight(r.min, 2).ok).toBe(true);
    expect(validateMeasuredWeight(r.max, 2).ok).toBe(true);
    expect(validateMeasuredWeight(r.max + 0.1, 2).ok).toBe(false);
    expect(plausibleWeightRange(undefined)).toEqual({ min: 0.3, max: 300 });
    expect(validateMeasuredWeight(120, null).ok).toBe(true);
  });
});

describe('device dose table display language', () => {
  const t = { freqTDS: '3 fois par jour', contraindicatedChild: 'Contre-indiqué chez l’enfant' };
  it('translates static and computed labels to French; English is unchanged', () => {
    const s = suggestRegimen(item('Paracetamol 500mg', 'analgesic'), { currentWeight: 14, patientAge: 3, isPediatric: true, t });
    expect(localiseSuggestion(s, 'en')).toBe(s);
    const fr = localiseSuggestion(s, 'fr');
    expect(fr.dosage).toBe('250 mg (1/2 comprimé)');
    expect(fr.frequency).toBe('3 fois par jour (TID)');
    expect(fr.formulaReason).toBe('Posologie pédiatrique : 10–15 mg/kg par prise (~189 mg pour 14 kg)');
    expect(fr.instructions).toMatch(/^Dissoudre 1\/2 comprimé/);
  });
  it('every Coartem band and the amoxicillin rationale have a French label', () => {
    for (const w of [10, 20, 30, 40]) {
      const s = suggestRegimen(item('Coartem', 'antimalarial'), { currentWeight: w, patientAge: 8, isPediatric: true, t });
      expect(localiseDoseText(s.formulaReason, 'fr')).not.toBe(s.formulaReason);
      expect(localiseDoseText(s.dosage, 'fr')).not.toBe(s.dosage);
    }
    const a = suggestRegimen(item('Amoxicillin', 'antibiotic'), { currentWeight: 12, patientAge: 2, isPediatric: true, t });
    expect(localiseDoseText(a.formulaReason, 'fr')).toBe('Pédiatrique : 35 mg/kg/jour en 3 prises (~140 mg 3 fois par jour pour 12 kg)');
  });
  it('an unknown string is returned unchanged, never blanked', () => {
    expect(localiseDoseText('Something new', 'fr')).toBe('Something new');
  });
});
