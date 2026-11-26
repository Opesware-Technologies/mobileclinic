/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * NEWS2 (RCP 2017, SpO2 scale 1) thresholds at every band edge, totals, red single parameter and escalation.
 */
import { describe, it, expect } from 'vitest';
import {
  computeNews2, escalationFor, news2InputsFrom, news2OfVitals, scoreAvpu, scoreHeartRate, scoreRespiratoryRate, scoreSpO2Scale1, scoreSystolicBp, scoreTemperature,
} from '../news2';

describe('NEWS2 parameter bands', () => {
  it('respiratory rate', () => {
    expect([8, 9, 11, 12, 20, 21, 24, 25].map(scoreRespiratoryRate)).toEqual([3, 1, 1, 0, 0, 2, 2, 3]);
  });
  it('SpO2 scale 1', () => {
    expect([91, 92, 93, 94, 95, 96, 100].map(scoreSpO2Scale1)).toEqual([3, 2, 2, 1, 1, 0, 0]);
  });
  it('systolic BP', () => {
    expect([90, 91, 100, 101, 110, 111, 219, 220].map(scoreSystolicBp)).toEqual([3, 2, 2, 1, 1, 0, 0, 3]);
  });
  it('heart rate', () => {
    expect([40, 41, 50, 51, 90, 91, 110, 111, 130, 131].map(scoreHeartRate)).toEqual([3, 1, 1, 0, 0, 1, 1, 2, 2, 3]);
  });
  it('temperature', () => {
    expect([35.0, 35.1, 36.0, 36.1, 38.0, 38.1, 39.0, 39.1].map(scoreTemperature)).toEqual([3, 1, 1, 0, 0, 1, 1, 2]);
  });
  it('consciousness: anything but Alert scores 3 (new confusion included)', () => {
    expect((['A', 'C', 'V', 'P', 'U'] as const).map(scoreAvpu)).toEqual([0, 3, 3, 3, 3]);
  });
});

describe('NEWS2 totals and escalation', () => {
  const normal = { respiratoryRate: 16, spO2Percent: 97, onSupplementalO2: false, systolicBp: 120, heartRate: 75, temperatureC: 37, avpu: 'A' as const };
  it('a normal set scores 0, low, no escalation', () => {
    expect(computeNews2(normal)).toMatchObject({ total: 0, band: 'low', escalation: 'none', redParameters: [] });
  });
  it('supplemental oxygen adds 2', () => {
    expect(computeNews2({ ...normal, onSupplementalO2: true }).total).toBe(2);
  });
  it('one parameter at 3 with a low total is an urgent review', () => {
    const s = computeNews2({ ...normal, avpu: 'V' });
    expect(s).toMatchObject({ total: 3, band: 'low_single_red', escalation: 'urgent', redParameters: ['avpu'] });
  });
  it('5-6 is medium (urgent), 7+ is high (emergency)', () => {
    expect(computeNews2({ ...normal, respiratoryRate: 22, heartRate: 115, temperatureC: 38.5 })).toMatchObject({ total: 5, band: 'medium', escalation: 'urgent' });
    expect(computeNews2({ ...normal, respiratoryRate: 26, spO2Percent: 93, systolicBp: 105, heartRate: 115 })).toMatchObject({ total: 8, band: 'high', escalation: 'emergency' });
    expect(escalationFor(4, false)).toBe('none');
    expect(escalationFor(7, false)).toBe('emergency');
  });
  it('builds inputs from form strings and stored vitals; incomplete sets give no score', () => {
    expect(news2InputsFrom({ respiratoryRate: '18', spO2Percent: '95', onSupplementalO2: 'no', systolicBp: '120', heartRate: '80', temperatureC: '37.2', avpu: 'A' })).toEqual({ ...normal, respiratoryRate: 18, spO2Percent: 95, heartRate: 80, temperatureC: 37.2 });
    expect(news2InputsFrom({ respiratoryRate: '18' })).toBeNull();
    expect(news2OfVitals({ systolicBp: 120 })).toBeNull();
    expect(news2OfVitals({ ...normal, avpu: 'U' })).toBe(3);
    expect(news2OfVitals({ news2Score: 6 })).toBe(6);
  });
});
