/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Wave 2 Domain Engine — Clinician Workspace (#6), Blood Bank (#17),
 * Nursing & eMAR (#19), Emergency Department (#20), ICU/HDU (#21),
 * Operating Theatre (#22) & NICU (#24)
 */

import {
  ClinicianInboxTask,
  EmergencyBayRecord,
  IcuNicuFlowsheetRecord,
  SurgicalTheatreCaseRecord,
  BloodBankUnitRecord,
  INITIAL_CLINICIAN_INBOX_TASKS,
  INITIAL_EMERGENCY_BAYS,
  INITIAL_ICU_NICU_FLOWSHEETS,
  INITIAL_SURGICAL_THEATRE_CASES,
  INITIAL_BLOOD_BANK_UNITS,
} from './wave2SeedData.ts';

export interface Wave2State {
  clinicianInboxTasks: ClinicianInboxTask[];
  emergencyBays: EmergencyBayRecord[];
  icuNicuFlowsheets: IcuNicuFlowsheetRecord[];
  surgicalTheatreCases: SurgicalTheatreCaseRecord[];
  bloodBankUnits: BloodBankUnitRecord[];
}

export function createInitialWave2State(): Wave2State {
  return {
    clinicianInboxTasks: INITIAL_CLINICIAN_INBOX_TASKS.map((t) => ({ ...t })),
    emergencyBays: INITIAL_EMERGENCY_BAYS.map((b) => ({ ...b })),
    icuNicuFlowsheets: INITIAL_ICU_NICU_FLOWSHEETS.map((f) => ({ ...f })),
    surgicalTheatreCases: INITIAL_SURGICAL_THEATRE_CASES.map((c) => ({ ...c })),
    bloodBankUnits: INITIAL_BLOOD_BANK_UNITS.map((u) => ({ ...u })),
  };
}

/**
 * Calculates the National Early Warning Score 2 (NEWS2) per Royal College of Physicians / MINSANTE Acute Care guidelines.
 */
export function calculateNews2Score(input: {
  respiratoryRate: number;
  spo2Pct: number;
  onSupplementalO2: boolean;
  systolicBp: number;
  heartRate: number;
  temperatureCelsius: number;
  avpuLevel: 'A' | 'V' | 'P' | 'U';
}): { score: number; riskLevel: 'low' | 'medium' | 'high'; sepsisScreeningRequired: boolean } {
  let score = 0;

  if (input.respiratoryRate <= 8 || input.respiratoryRate >= 25) score += 3;
  else if (input.respiratoryRate >= 21) score += 2;
  else if (input.respiratoryRate <= 11) score += 1;

  if (input.spo2Pct <= 91) score += 3;
  else if (input.spo2Pct <= 93) score += 2;
  else if (input.spo2Pct <= 95) score += 1;

  if (input.onSupplementalO2) score += 2;

  if (input.systolicBp <= 90 || input.systolicBp >= 220) score += 3;
  else if (input.systolicBp <= 100) score += 2;
  else if (input.systolicBp <= 110) score += 1;

  if (input.heartRate <= 40 || input.heartRate >= 131) score += 3;
  else if (input.heartRate >= 111) score += 2;
  else if (input.heartRate <= 50 || input.heartRate >= 91) score += 1;

  if (input.temperatureCelsius <= 35.0) score += 3;
  else if (input.temperatureCelsius >= 39.1) score += 2;
  else if (input.temperatureCelsius <= 36.0 || input.temperatureCelsius >= 38.1) score += 1;

  if (input.avpuLevel !== 'A') score += 3;

  const riskLevel = score >= 7 ? 'high' : score >= 5 ? 'medium' : 'low';
  return {
    score,
    riskLevel,
    sepsisScreeningRequired: score >= 5,
  };
}

export function signClinicianInboxTaskRecord(
  list: ClinicianInboxTask[],
  taskId: string,
  signedBy: string
): ClinicianInboxTask[] {
  return list.map((t) =>
    t.id === taskId
      ? { ...t, status: 'signed', signedBy, signedAt: new Date().toISOString() }
      : t
  );
}
