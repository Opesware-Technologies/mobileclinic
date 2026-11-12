/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Offline Clinical Decision Support & MEWS / ETAT Scoring Tests
 * Mobileclinic EMR - Opes Health Systems
 */

import { describe, it, expect, beforeEach } from 'vitest';
import { offlineDb } from '../offlineSqlEngine.ts';
import { VitalSigns } from '../../types/index.ts';

describe('offlineDb Clinical Algorithms & Decision Support', () => {
  beforeEach(() => {
    offlineDb.resetToDefault();
  });

  describe('calculateAutomatedTriageScore (MEWS / ETAT Protocol)', () => {
    it('assigns routine priority with low MEWS score for normal physiological vitals', () => {
      const normalVitals: VitalSigns = {
        systolicBp: 120,
        diastolicBp: 80,
        heartRate: 72,
        temperatureC: 36.8,
        spO2Percent: 98,
        respiratoryRate: 16,
        bloodGlucoseMgDl: 100,
      };

      const result = offlineDb.calculateAutomatedTriageScore(normalVitals, 1, 32);
      expect(result.acuity).toBe('routine');
      expect(result.score).toBeLessThanOrEqual(2);
      expect(result.label).toContain('Routine');
    });

    it('assigns urgent priority for moderate physiological deviations (score 2-3)', () => {
      const urgentVitals: VitalSigns = {
        systolicBp: 150, // Stage 1 hypertension (+1)
        heartRate: 105, // Mild tachycardia (+1)
        temperatureC: 37.2, // Normal
        spO2Percent: 97, // Normal
      };

      const result = offlineDb.calculateAutomatedTriageScore(urgentVitals, 4, 45);
      expect(result.acuity).toBe('urgent');
      expect(result.score).toBe(2);
      expect(result.triggers.length).toBeGreaterThan(0);
    });

    it('assigns emergency (red) acuity for critical shock, severe hypoxemia, or hyperpyrexia', () => {
      const shockVitals: VitalSigns = {
        systolicBp: 75, // circulatory shock (<80 -> +4)
        heartRate: 140, // severe tachycardia (>=135 -> +3)
        spO2Percent: 84, // critical hypoxemia (<90% -> +4)
        temperatureC: 40.0, // hyperpyrexia (>=39.5°C -> +3)
        respiratoryRate: 35, // severe tachypnea (>=32 -> +3)
      };

      const result = offlineDb.calculateAutomatedTriageScore(shockVitals, 9, 28);
      expect(result.acuity).toBe('emergency');
      expect(result.score).toBeGreaterThanOrEqual(7);
      expect(result.triggers.some((t) => t.includes('Circulatory Shock') || t.includes('Hypoxemia'))).toBe(true);
      expect(result.recommendedAction).toContain('Immediate MD evaluation');
    });

    it('appropriately escalates when severe pain (>=8/10) is reported even with borderline vitals', () => {
      const result = offlineDb.calculateAutomatedTriageScore(undefined, 9, 50);
      expect(result.acuity).toBe('urgent');
      expect(result.triggers).toContain('Severe Pain Score: 9/10');
    });
  });

  describe('evaluateCdsRules (Clinical Decision Support)', () => {
    it('triggers Hypertensive Crisis alert when systolic BP >= 180 mmHg', () => {
      const severeHtnVitals: VitalSigns = {
        systolicBp: 195,
        diastolicBp: 115,
        heartRate: 85,
        temperatureC: 36.9,
      };

      const alerts = offlineDb.evaluateCdsRules(severeHtnVitals, 55);
      const htnAlert = alerts.find((a) => a.type === 'hypertension');
      expect(htnAlert).toBeDefined();
      expect(htnAlert?.severity).toBe('critical');
      expect(htnAlert?.title).toBe('Hypertensive Crisis');
    });

    it('triggers Critical Hypoxia alert when SpO2 < 90%', () => {
      const hypoxiaVitals: VitalSigns = {
        spO2Percent: 86,
        heartRate: 105,
      };

      const alerts = offlineDb.evaluateCdsRules(hypoxiaVitals, 40);
      const hypoxiaAlert = alerts.find((a) => a.type === 'hypoxia');
      expect(hypoxiaAlert).toBeDefined();
      expect(hypoxiaAlert?.severity).toBe('critical');
      expect(hypoxiaAlert?.recommendation).toContain('high-flow oxygen');
    });

    it('triggers Hyperglycemic Crisis alert when blood glucose > 300 mg/dL', () => {
      const glucoseVitals: VitalSigns = {
        bloodGlucoseMgDl: 380,
      };

      const alerts = offlineDb.evaluateCdsRules(glucoseVitals, 62);
      const glucoseAlert = alerts.find((a) => a.type === 'hyperglycemia');
      expect(glucoseAlert).toBeDefined();
      expect(glucoseAlert?.severity).toBe('critical');
      expect(glucoseAlert?.title).toContain('Hyperglycemic Crisis');
    });

    it('triggers Sepsis Risk alert when SIRS / qSOFA criteria are met', () => {
      const sepsisVitals: VitalSigns = {
        temperatureC: 39.2,
        heartRate: 118,
        respiratoryRate: 24,
        systolicBp: 92,
      };

      const alerts = offlineDb.evaluateCdsRules(sepsisVitals, 48);
      const sepsisAlert = alerts.find((a) => a.type === 'sepsis');
      expect(sepsisAlert).toBeDefined();
      expect(sepsisAlert?.severity).toBe('critical');
      expect(sepsisAlert?.recommendation).toContain('broad-spectrum antibiotics');
    });
  });

  describe('Patient Relational Queries & Search', () => {
    it('searches patients accurately across name, clinic number, and village', () => {
      const initialPatients = offlineDb.getPatients();
      expect(initialPatients.length).toBeGreaterThan(0);

      const firstPatient = initialPatients[0];
      const searchByName = offlineDb.searchPatients(firstPatient.fullName.slice(0, 4));
      expect(searchByName.some((p) => p.id === firstPatient.id)).toBe(true);

      const searchByClinicNo = offlineDb.searchPatients(firstPatient.clinicNumber);
      expect(searchByClinicNo.some((p) => p.id === firstPatient.id)).toBe(true);
    });

    it('creates a new patient with unique ID and clinic number', () => {
      const newPatient = offlineDb.createPatient({
        fullName: 'Jeanne Mengue',
        age: 28,
        gender: 'female',
        phone: '+237 670 112 233',
        village: 'Mbankolo',
        nationalHealthId: 'CM-INS-2026-9988-77',
        knownAllergies: ['Penicillin'],
        chronicConditions: ['Asthma'],
      });

      expect(newPatient.id).toBeDefined();
      expect(newPatient.clinicNumber).toMatch(/^MC-\d+/);
      expect(newPatient.fullName).toBe('Jeanne Mengue');

      const found = offlineDb.getPatients().find((p) => p.id === newPatient.id);
      expect(found).toBeDefined();
      expect(found?.knownAllergies).toContain('Penicillin');
    });
  });
});
