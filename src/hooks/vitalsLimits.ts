/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * PHYSIOLOGICAL PLAUSIBILITY limits for vitals INPUT checking only. A value outside these bounds is almost certainly a
 * typing or unit error (e.g. 375 for 37.5 °C) and is refused with an inline message. These are NOT clinical alert or
 * triage thresholds: abnormal-but-possible values are accepted and judged by the configured CDS / triage rules
 * (offlineDb.evaluateCdsRules, server triage). Status: verification required (docs/CERTIFICATION_REGISTER.md) before
 * the bounds are relied on beyond entry checking.
 */
export type VitalKey = 'systolicBp' | 'diastolicBp' | 'heartRate' | 'temperatureC' | 'spO2Percent' | 'respiratoryRate' | 'bloodGlucoseMgDl' | 'weightKg';

export interface VitalLimit { min: number; max: number; step: number; unit: string; integer: boolean }

export const VITAL_PLAUSIBILITY: Record<VitalKey, VitalLimit> = {
  systolicBp: { min: 40, max: 300, step: 1, unit: 'mmHg', integer: true },
  diastolicBp: { min: 20, max: 200, step: 1, unit: 'mmHg', integer: true },
  heartRate: { min: 20, max: 300, step: 1, unit: 'bpm', integer: true },
  temperatureC: { min: 25, max: 45, step: 0.1, unit: '°C', integer: false },
  spO2Percent: { min: 30, max: 100, step: 1, unit: '%', integer: true },
  respiratoryRate: { min: 2, max: 100, step: 1, unit: '/min', integer: true },
  bloodGlucoseMgDl: { min: 10, max: 1500, step: 1, unit: 'mg/dL', integer: true },
  weightKg: { min: 0.3, max: 400, step: 0.1, unit: 'kg', integer: false },
};

/** null when empty or plausible; otherwise an EN/FR message. */
export function vitalProblem(key: VitalKey, raw: string, language?: string): string | null {
  if (raw.trim() === '') return null;
  const l = VITAL_PLAUSIBILITY[key];
  const n = Number(raw);
  const fr = language === 'fr';
  if (!Number.isFinite(n)) return fr ? 'Saisissez un nombre.' : 'Enter a number.';
  if (l.integer && !Number.isInteger(n)) return fr ? 'Saisissez un nombre entier.' : 'Enter a whole number.';
  if (n < l.min || n > l.max) {
    const range = `${l.min}–${l.max} ${l.unit}`;
    return fr ? `Hors de la plage plausible (${range}) : vérifiez la saisie.` : `Outside the plausible range (${range}): check the entry.`;
  }
  return null;
}

/** min/max/step attributes for <input type="number">. */
export const vitalInputAttrs = (key: VitalKey) => {
  const l = VITAL_PLAUSIBILITY[key];
  return { type: 'number' as const, inputMode: (l.integer ? 'numeric' : 'decimal') as 'numeric' | 'decimal', min: l.min, max: l.max, step: l.step };
};
