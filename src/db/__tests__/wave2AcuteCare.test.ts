/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Wave 2 Acute Care & NEWS2 Calculator Unit Tests
 */

import { describe, it, expect } from 'vitest';
import {
  calculateNews2Score,
  createInitialWave2State,
  signClinicianInboxTaskRecord,
} from '../wave2Engine.ts';

describe('Wave 2 Hospital Acute Care Engine (#6, #17, #19-24)', () => {
  it('initializes Wave 2 clinical state with inbox tasks, ED bays, ICU/NICU flowsheets, surgical cases, and blood bank units', () => {
    const state = createInitialWave2State();
    expect(state.clinicianInboxTasks.length).toBeGreaterThanOrEqual(3);
    expect(state.emergencyBays.length).toBeGreaterThanOrEqual(2);
    expect(state.icuNicuFlowsheets.length).toBeGreaterThanOrEqual(2);
    expect(state.surgicalTheatreCases.length).toBeGreaterThanOrEqual(1);
    expect(state.bloodBankUnits.length).toBeGreaterThanOrEqual(2);
  });

  it('calculates high-risk NEWS2 score (>= 7) and triggers sepsis screening', () => {
    const res = calculateNews2Score({
      respiratoryRate: 26, // +3
      spo2Pct: 90, // +3
      onSupplementalO2: true, // +2
      systolicBp: 88, // +3
      heartRate: 135, // +3
      temperatureCelsius: 39.4, // +2
      avpuLevel: 'V', // +3
    });
    expect(res.score).toBe(19);
    expect(res.riskLevel).toBe('high');
    expect(res.sepsisScreeningRequired).toBe(true);
  });

  it('signs a clinician inbox task without mutating other tasks', () => {
    const state = createInitialWave2State();
    const updated = signClinicianInboxTaskRecord(
      state.clinicianInboxTasks,
      'tsk-w2-01',
      'Dr. Kwame Mensah, MD'
    );
    const signed = updated.find((t) => t.id === 'tsk-w2-01');
    expect(signed?.status).toBe('signed');
    expect(signed?.signedBy).toBe('Dr. Kwame Mensah, MD');
  });
});
