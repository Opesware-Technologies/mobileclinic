/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Clinical calculators: reference values, units and safe-range warnings.
 */
import { describe, it, expect } from 'vitest';
import { paediatricDose, bodyMassIndex, creatinineClearance, ivDripRate, bodySurfaceArea } from '../clinicalCalculators';

const value = <T,>(r: { ok: boolean }) => (r as { ok: true; value: T }).value;
const warnings = (r: { ok: boolean }) => (r as { ok: true; warnings: string[] }).warnings;

describe('paediatricDose', () => {
  it('weight x mg/kg, daily total and volume from the concentration', () => {
    const r = paediatricDose({ weightKg: 12, mgPerKg: 15, dosesPerDay: 4, concentrationMgPerMl: 24 });
    expect(r.ok).toBe(true);
    expect(value(r)).toEqual({ singleDoseMg: 180, calculatedDoseMg: 180, dailyDoseMg: 720, volumeMl: 7.5 });
    expect(warnings(r)).toEqual([]);
  });

  it('caps at the maximum single dose and says so', () => {
    const r = paediatricDose({ weightKg: 12, mgPerKg: 15, dosesPerDay: 4, maxSingleDoseMg: 150 });
    expect(value<{ singleDoseMg: number; calculatedDoseMg: number; dailyDoseMg: number }>(r)).toMatchObject({ singleDoseMg: 150, calculatedDoseMg: 180, dailyDoseMg: 600 });
    expect(warnings(r)).toContain('dose_capped');
  });

  it('warns for adult weights and impossible weights; refuses missing or zero input', () => {
    expect(warnings(paediatricDose({ weightKg: 45, mgPerKg: 10, dosesPerDay: 3 }))).toContain('adult_weight');
    expect(warnings(paediatricDose({ weightKg: 0.3, mgPerKg: 10, dosesPerDay: 3 }))).toContain('weight_out_of_range');
    expect(paediatricDose({ weightKg: NaN, mgPerKg: 10, dosesPerDay: 3 })).toEqual({ ok: false, error: 'missing_input' });
    expect(paediatricDose({ weightKg: 10, mgPerKg: 0, dosesPerDay: 3 })).toEqual({ ok: false, error: 'non_positive' });
    expect(paediatricDose({ weightKg: 10, mgPerKg: 5, dosesPerDay: 3, maxSingleDoseMg: -1 })).toEqual({ ok: false, error: 'non_positive' });
  });
});

describe('bodyMassIndex', () => {
  it('kg/m2 with WHO adult bands', () => {
    expect(value(bodyMassIndex(70, 175))).toEqual({ bmi: 22.9, band: 'normal' });
    expect(value(bodyMassIndex(50, 175))).toEqual({ bmi: 16.3, band: 'underweight' });
    expect(value(bodyMassIndex(85, 175))).toEqual({ bmi: 27.8, band: 'overweight' });
    expect(value(bodyMassIndex(100, 175))).toEqual({ bmi: 32.7, band: 'obese' });
  });

  it('warns for children and implausible values', () => {
    expect(warnings(bodyMassIndex(30, 130, 10))).toContain('paediatric_bmi');
    expect(warnings(bodyMassIndex(70, 17.5))).toEqual(expect.arrayContaining(['height_out_of_range', 'bmi_extreme']));
    expect(bodyMassIndex(70, 0)).toEqual({ ok: false, error: 'non_positive' });
  });
});

describe('creatinineClearance (Cockcroft-Gault)', () => {
  it('male, mg/dL', () => {
    expect(value(creatinineClearance({ ageYears: 60, weightKg: 70, serumCreatinine: 1, unit: 'mg/dL', sex: 'male' }))).toEqual({ mlPerMin: 77.8, band: 'mild', creatinineMgDl: 1 });
  });

  it('female factor 0.85 and umol/L conversion (88.4 umol/L = 1 mg/dL)', () => {
    const r = creatinineClearance({ ageYears: 60, weightKg: 70, serumCreatinine: 88.4, unit: 'umol/L', sex: 'female' });
    expect(value(r)).toEqual({ mlPerMin: 66.1, band: 'mild', creatinineMgDl: 1 });
  });

  it('flags severe impairment, kidney failure, children and unit mistakes', () => {
    expect(warnings(creatinineClearance({ ageYears: 80, weightKg: 50, serumCreatinine: 150, unit: 'umol/L', sex: 'female' }))).toContain('crcl_severe');
    expect(warnings(creatinineClearance({ ageYears: 80, weightKg: 50, serumCreatinine: 600, unit: 'umol/L', sex: 'female' }))).toContain('crcl_kidney_failure');
    expect(warnings(creatinineClearance({ ageYears: 12, weightKg: 40, serumCreatinine: 50, unit: 'umol/L', sex: 'male' }))).toContain('age_out_of_range');
    // 90 entered as mg/dL by mistake (it was umol/L)
    expect(warnings(creatinineClearance({ ageYears: 50, weightKg: 70, serumCreatinine: 90, unit: 'mg/dL', sex: 'male' }))).toContain('creatinine_out_of_range');
  });
});

describe('ivDripRate', () => {
  it('mL/h and drops/min for a 20 drops/mL set', () => {
    expect(value(ivDripRate({ volumeMl: 1000, durationMin: 480, dropFactor: 20 }))).toEqual({ mlPerHour: 125, dropsPerMin: 42 });
  });

  it('micro-drop set: drops/min equals mL/h', () => {
    expect(value(ivDripRate({ volumeMl: 100, durationMin: 60, dropFactor: 60 }))).toEqual({ mlPerHour: 100, dropsPerMin: 100 });
  });

  it('warns for fast rates, uncountable drips and very short durations', () => {
    expect(warnings(ivDripRate({ volumeMl: 1000, durationMin: 60, dropFactor: 20 }))).toEqual(expect.arrayContaining(['rate_high', 'drops_uncountable']));
    expect(warnings(ivDripRate({ volumeMl: 10, durationMin: 2, dropFactor: 20 }))).toContain('duration_short');
    expect(ivDripRate({ volumeMl: 500, durationMin: 0, dropFactor: 20 })).toEqual({ ok: false, error: 'non_positive' });
  });
});

describe('bodySurfaceArea (Mosteller)', () => {
  it('m2', () => {
    expect(value(bodySurfaceArea(170, 70))).toEqual({ m2: 1.82 });
    expect(value(bodySurfaceArea(100, 16))).toEqual({ m2: 0.67 });
  });

  it('warns for implausible height or weight', () => {
    expect(warnings(bodySurfaceArea(300, 70))).toContain('height_out_of_range');
    expect(bodySurfaceArea(NaN, 70)).toEqual({ ok: false, error: 'missing_input' });
  });
});
