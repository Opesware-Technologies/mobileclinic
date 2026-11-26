/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Bedside clinical calculators (pure functions, no I/O). Every result carries its unit and the warnings a clinician must see.
 * They support a decision; they never replace the facility protocol, the product leaflet or a pharmacist check.
 * Formulas:
 *  - paediatric weight-based dose: dose (mg) = weight (kg) x mg/kg, capped at the maximum single dose when one is given;
 *  - BMI = weight (kg) / height (m)^2, WHO adult bands;
 *  - creatinine clearance, Cockcroft-Gault: ((140 - age) x weight) / (72 x SCr mg/dL), x 0.85 for women; SCr in umol/L / 88.4 = mg/dL;
 *  - IV drip rate: mL/h = volume / hours; drops/min = volume x drop factor / minutes;
 *  - body surface area, Mosteller: sqrt(height cm x weight kg / 3600).
 * Developed by Opes Health Systems
 */

export type CalcResult<T> = { ok: true; value: T; warnings: CalcWarning[] } | { ok: false; error: CalcError };

/** Input that cannot be calculated at all (missing, zero, negative or not a number). */
export type CalcError = 'missing_input' | 'non_positive';

/** Codes the screen turns into EN/FR text. A warning never blocks the result; it is shown next to it. */
export type CalcWarning =
  | 'weight_out_of_range' // weight outside 0.5-250 kg
  | 'adult_weight' // >= 40 kg: an adult dose may apply
  | 'dose_capped' // the weight-based dose exceeded the maximum single dose
  | 'height_out_of_range' // height outside 30-250 cm
  | 'bmi_extreme' // BMI < 12 or > 60: check the inputs
  | 'paediatric_bmi' // BMI bands are for adults; use BMI-for-age charts under 18
  | 'age_out_of_range' // age outside 18-120 years for Cockcroft-Gault
  | 'creatinine_out_of_range' // SCr outside 20-1500 umol/L (0.2-17 mg/dL)
  | 'crcl_severe' // CrCl < 30 mL/min: renal dose adjustment likely
  | 'crcl_kidney_failure' // CrCl < 15 mL/min
  | 'rate_high' // > 500 mL/h
  | 'drops_uncountable' // > 120 drops/min cannot be counted by hand: use a pump
  | 'duration_short'; // under 5 minutes: not a drip, check the order

const num = (v: number | null | undefined): number | null => (typeof v === 'number' && Number.isFinite(v) ? v : null);
const round = (v: number, dp: number) => { const f = 10 ** dp; return Math.round(v * f) / f; };

function need(...vals: Array<number | null | undefined>): CalcError | null {
  if (vals.some((v) => num(v) === null)) return 'missing_input';
  if (vals.some((v) => (v as number) <= 0)) return 'non_positive';
  return null;
}

// --- Paediatric weight-based dose -------------------------------------------------------------------------------------------

export interface PaediatricDoseInput {
  weightKg: number;
  mgPerKg: number;
  dosesPerDay: number;
  /** Optional maximum single dose in mg (from the protocol or the leaflet). */
  maxSingleDoseMg?: number | null;
  /** Optional concentration in mg/mL (syrup, suspension, injection) to also give the volume. */
  concentrationMgPerMl?: number | null;
}
export interface PaediatricDose {
  singleDoseMg: number;
  /** The uncapped weight-based dose, kept so the screen can show what was capped. */
  calculatedDoseMg: number;
  dailyDoseMg: number;
  /** mL per dose when a concentration was given. */
  volumeMl: number | null;
}

export function paediatricDose(i: PaediatricDoseInput): CalcResult<PaediatricDose> {
  const err = need(i.weightKg, i.mgPerKg, i.dosesPerDay);
  if (err) return { ok: false, error: err };
  const max = num(i.maxSingleDoseMg);
  const conc = num(i.concentrationMgPerMl);
  if ((max !== null && max <= 0) || (conc !== null && conc <= 0)) return { ok: false, error: 'non_positive' };
  const warnings: CalcWarning[] = [];
  if (i.weightKg < 0.5 || i.weightKg > 250) warnings.push('weight_out_of_range');
  if (i.weightKg >= 40) warnings.push('adult_weight');
  const calculated = i.weightKg * i.mgPerKg;
  let single = calculated;
  if (max !== null && calculated > max) { single = max; warnings.push('dose_capped'); }
  return {
    ok: true,
    value: {
      singleDoseMg: round(single, 2),
      calculatedDoseMg: round(calculated, 2),
      dailyDoseMg: round(single * i.dosesPerDay, 2),
      volumeMl: conc !== null ? round(single / conc, 2) : null,
    },
    warnings,
  };
}

// --- BMI ----------------------------------------------------------------------------------------------------------------------

export type BmiBand = 'underweight' | 'normal' | 'overweight' | 'obese';
export interface Bmi { bmi: number; band: BmiBand }

export function bodyMassIndex(weightKg: number, heightCm: number, ageYears?: number | null): CalcResult<Bmi> {
  const err = need(weightKg, heightCm);
  if (err) return { ok: false, error: err };
  const warnings: CalcWarning[] = [];
  if (weightKg < 0.5 || weightKg > 250) warnings.push('weight_out_of_range');
  if (heightCm < 30 || heightCm > 250) warnings.push('height_out_of_range');
  const m = heightCm / 100;
  const bmi = round(weightKg / (m * m), 1);
  if (bmi < 12 || bmi > 60) warnings.push('bmi_extreme');
  const age = num(ageYears);
  if (age !== null && age < 18) warnings.push('paediatric_bmi');
  const band: BmiBand = bmi < 18.5 ? 'underweight' : bmi < 25 ? 'normal' : bmi < 30 ? 'overweight' : 'obese';
  return { ok: true, value: { bmi, band }, warnings };
}

// --- Creatinine clearance (Cockcroft-Gault) -----------------------------------------------------------------------------------

export type CreatinineUnit = 'umol/L' | 'mg/dL';
export type Sex = 'female' | 'male';
export interface CrClInput { ageYears: number; weightKg: number; serumCreatinine: number; unit: CreatinineUnit; sex: Sex }
export type CrClBand = 'normal' | 'mild' | 'moderate' | 'severe' | 'kidney_failure';
export interface CrCl { mlPerMin: number; band: CrClBand; creatinineMgDl: number }

export const UMOL_PER_MG_DL = 88.4;

export function creatinineClearance(i: CrClInput): CalcResult<CrCl> {
  const err = need(i.ageYears, i.weightKg, i.serumCreatinine);
  if (err) return { ok: false, error: err };
  const warnings: CalcWarning[] = [];
  if (i.ageYears < 18 || i.ageYears > 120) warnings.push('age_out_of_range');
  if (i.weightKg < 0.5 || i.weightKg > 250) warnings.push('weight_out_of_range');
  const mgDl = i.unit === 'umol/L' ? i.serumCreatinine / UMOL_PER_MG_DL : i.serumCreatinine;
  if (mgDl < 0.2 || mgDl > 17) warnings.push('creatinine_out_of_range');
  const raw = ((140 - i.ageYears) * i.weightKg) / (72 * mgDl) * (i.sex === 'female' ? 0.85 : 1);
  const mlPerMin = Math.max(0, round(raw, 1));
  const band: CrClBand = mlPerMin >= 90 ? 'normal' : mlPerMin >= 60 ? 'mild' : mlPerMin >= 30 ? 'moderate' : mlPerMin >= 15 ? 'severe' : 'kidney_failure';
  if (band === 'severe') warnings.push('crcl_severe');
  if (band === 'kidney_failure') warnings.push('crcl_kidney_failure');
  return { ok: true, value: { mlPerMin, band, creatinineMgDl: round(mgDl, 2) }, warnings };
}

// --- IV drip rate -------------------------------------------------------------------------------------------------------------

/** Common giving sets: 10, 15, 20 drops/mL (macro), 60 drops/mL (micro / paediatric burette). */
export const DROP_FACTORS = [10, 15, 20, 60] as const;
export interface DripInput { volumeMl: number; durationMin: number; dropFactor: number }
export interface Drip { mlPerHour: number; dropsPerMin: number }

export function ivDripRate(i: DripInput): CalcResult<Drip> {
  const err = need(i.volumeMl, i.durationMin, i.dropFactor);
  if (err) return { ok: false, error: err };
  const warnings: CalcWarning[] = [];
  const mlPerHour = round(i.volumeMl / (i.durationMin / 60), 1);
  const dropsPerMin = Math.round((i.volumeMl * i.dropFactor) / i.durationMin);
  if (i.durationMin < 5) warnings.push('duration_short');
  if (mlPerHour > 500) warnings.push('rate_high');
  if (dropsPerMin > 120) warnings.push('drops_uncountable');
  return { ok: true, value: { mlPerHour, dropsPerMin }, warnings };
}

// --- Body surface area (Mosteller) --------------------------------------------------------------------------------------------

export interface Bsa { m2: number }

export function bodySurfaceArea(heightCm: number, weightKg: number): CalcResult<Bsa> {
  const err = need(heightCm, weightKg);
  if (err) return { ok: false, error: err };
  const warnings: CalcWarning[] = [];
  if (heightCm < 30 || heightCm > 250) warnings.push('height_out_of_range');
  if (weightKg < 0.5 || weightKg > 250) warnings.push('weight_out_of_range');
  return { ok: true, value: { m2: round(Math.sqrt((heightCm * weightKg) / 3600), 2) }, warnings };
}
