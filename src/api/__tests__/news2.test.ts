/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * computeNews2: RCP NEWS2 (2017) thresholds, SpO2 scale 1; nothing assumed for a missing parameter.
 */
import { describe, it, expect } from 'vitest';
import { computeNews2, toTriageRequest, type News2Input } from '../outpatientDataSource';

const normal: Required<News2Input> = {
  respiratoryRate: 16, spO2Percent: 97, onSupplementalO2: false, temperatureC: 37, systolicBp: 120, heartRate: 70, consciousness: 'A',
};
const part = (k: keyof News2Input, v: unknown) => computeNews2({ ...normal, [k]: v }).parts;

describe('computeNews2', () => {
  it('all normal = 0, low risk, complete', () => {
    expect(computeNews2(normal)).toMatchObject({ score: 0, complete: true, missing: [], risk: 'low', redParameters: [] });
  });

  it.each([
    [8, 3], [9, 1], [11, 1], [12, 0], [20, 0], [21, 2], [24, 2], [25, 3],
  ])('respiratory rate %s => %s', (v, s) => expect(part('respiratoryRate', v).respiratoryRate).toBe(s));

  it.each([[91, 3], [92, 2], [93, 2], [94, 1], [95, 1], [96, 0]])('SpO2 scale 1 %s => %s', (v, s) => expect(part('spO2Percent', v).spO2Percent).toBe(s));

  it('supplemental oxygen scores 2, air 0', () => {
    expect(part('onSupplementalO2', true).supplementalO2).toBe(2);
    expect(part('onSupplementalO2', false).supplementalO2).toBe(0);
  });

  it.each([[35.0, 3], [35.1, 1], [36.0, 1], [36.1, 0], [38.0, 0], [38.1, 1], [39.0, 1], [39.1, 2]])('temperature %s => %s', (v, s) =>
    expect(part('temperatureC', v).temperatureC).toBe(s));

  it.each([[90, 3], [91, 2], [100, 2], [101, 1], [110, 1], [111, 0], [219, 0], [220, 3]])('systolic %s => %s', (v, s) =>
    expect(part('systolicBp', v).systolicBp).toBe(s));

  it.each([[40, 3], [41, 1], [50, 1], [51, 0], [90, 0], [91, 1], [110, 1], [111, 2], [130, 2], [131, 3]])('heart rate %s => %s', (v, s) =>
    expect(part('heartRate', v).heartRate).toBe(s));

  it.each([['A', 0], ['C', 3], ['V', 3], ['P', 3], ['U', 3]])('consciousness %s => %s', (v, s) => expect(part('consciousness', v).consciousness).toBe(s));

  it('a single red parameter => low-medium; 5-6 medium; 7+ high', () => {
    expect(computeNews2({ ...normal, consciousness: 'V' })).toMatchObject({ score: 3, risk: 'low_medium', redParameters: ['consciousness'] });
    expect(computeNews2({ ...normal, respiratoryRate: 22, onSupplementalO2: true, heartRate: 95 }).risk).toBe('medium');
    expect(computeNews2({ ...normal, respiratoryRate: 26, spO2Percent: 90, onSupplementalO2: true }).risk).toBe('high');
  });

  it('missing parameters are reported and never assumed normal', () => {
    const r = computeNews2({ heartRate: 135, systolicBp: 85 });
    expect(r.complete).toBe(false);
    expect(r.risk).toBeNull();
    expect(r.score).toBe(6);
    expect(r.missing).toEqual(['respiratoryRate', 'spO2Percent', 'supplementalO2', 'temperatureC', 'consciousness']);
    expect(computeNews2({ ...normal, onSupplementalO2: null }).missing).toEqual(['supplementalO2']);
  });
});

describe('toTriageRequest observations', () => {
  const base = { patientId: 'p', reasonForVisit: 'r', symptoms: [], durationValue: 1, durationUnit: 'days' as const, tookPriorMedication: false, painScore: 0 };
  it('only recorded observations are sent', () => {
    expect(toTriageRequest({ ...base, observations: { consciousness: null, onSupplementalO2: null } }).observations).toBeUndefined();
    expect(toTriageRequest({ ...base, observations: { consciousness: 'P', onSupplementalO2: false } }).observations).toEqual({ consciousness: 'P', onSupplementalO2: false });
  });
});
