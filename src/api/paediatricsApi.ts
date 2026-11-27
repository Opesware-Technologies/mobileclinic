/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed clients for the paediatrics screen, on routes the Java backend already serves:
 *  - POST /api/v1/orders-medication/dosing/paediatric-doses (flag api.orders_medication; admin|clinician). Weight x mg/kg arithmetic only,
 *    refused with FEATURE_NOT_ENABLED while the clinic's paediatric_auto_dose gate is OFF. The response is {mg, ml, guard, notice}
 *    (DosingController.PaediatricDoseView; the generated schema name "PaediatricDose" collides with a vaccine-schedule type, so the
 *    response is typed here from the controller).
 *  - /api/v1/inpatient-acute/neonatal/form-records (flag api.neonatal; read admin|clinician, write clinician). Growth measurements are saved
 *    as kind "growth_curve" and the structured IMCI assessment as kind "imci_sick_child" (answers stored as entered; the server scores nothing).
 *  - z-scores: createPaediatricsApi (clinicalWiringApi) POST /inpatient-acute/paediatrics/growth-zscores.
 */
import type { components } from './generated/opes-v1';
import { type Client, moduleCalls } from './apiCommon';

type S = components['schemas'];

export interface PaediatricDoseRequest { weightKg: number; mgPerKg: number; concentrationMgPerMl?: number | null }
export interface PaediatricDoseResult { mg: number; ml?: number | null; guard?: string | null; notice?: string | null }

export function createPaediatricDosingApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/orders-medication/dosing');
  return { paediatricDose: (input: PaediatricDoseRequest) => m.post<PaediatricDoseResult>('/paediatric-doses', input) };
}

export type PaedFormKind = 'growth_curve' | 'imci_sick_child';
export type ClinicalRecord = S['ClinicalRecord'];
export type ClinicalRecordPage = S['ClinicalRecordPage'];

export interface PaedFormInput { kind: PaedFormKind; patientId: string; answers: Record<string, unknown>; notes?: string | null; facilityId?: string | null }

export function createPaediatricFormsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/inpatient-acute/neonatal');
  return {
    list: (kind: PaedFormKind, patientId: string, cursor?: string) =>
      m.get<ClinicalRecordPage>('/form-records', { kind, patientId, cursor, limit: 100 }),
    create: (input: PaedFormInput, key: string) => m.create<ClinicalRecord>('/form-records', input, key),
  };
}

/** Saved growth measurement (answers of a growth_curve record). Absent values stay absent. */
export interface GrowthAnswers {
  measuredOn: string;
  dateOfBirth: string;
  sex: 'female' | 'male';
  weightKg?: number;
  /** Recumbent length (under 2 years) or standing height, in cm. */
  heightCm?: number;
  heightMethod?: 'length' | 'height';
  muacMm?: number;
  headCircumferenceCm?: number;
  /** Server z-scores at save time, keyed by indicator. */
  zScores?: Record<string, number>;
  reference?: string;
}

export const GROWTH_INDICATORS = ['weight_for_age', 'length_for_age', 'height_for_age', 'bmi_for_age', 'head_circumference_for_age'] as const;
export type GrowthIndicator = typeof GROWTH_INDICATORS[number];

const num = (v: unknown) => (typeof v === 'number' && Number.isFinite(v) ? v : undefined);

/** A server record -> growth answers, or null when the record is not a usable measurement. */
export function toGrowthAnswers(r: ClinicalRecord): (GrowthAnswers & { id: string; recordedBy?: string }) | null {
  const a = (r.answers ?? {}) as Record<string, unknown>;
  if (typeof a.measuredOn !== 'string' || typeof a.dateOfBirth !== 'string') return null;
  const z: Record<string, number> = {};
  if (a.zScores && typeof a.zScores === 'object') for (const [k, v] of Object.entries(a.zScores as Record<string, unknown>)) { const n = num(v); if (n !== undefined) z[k] = n; }
  return {
    id: r.id, recordedBy: r.recordedBy,
    measuredOn: a.measuredOn, dateOfBirth: a.dateOfBirth, sex: a.sex === 'male' ? 'male' : 'female',
    weightKg: num(a.weightKg), heightCm: num(a.heightCm), heightMethod: a.heightMethod === 'length' ? 'length' : a.heightMethod === 'height' ? 'height' : undefined,
    muacMm: num(a.muacMm), headCircumferenceCm: num(a.headCircumferenceCm), zScores: z, reference: typeof a.reference === 'string' ? a.reference : undefined,
  };
}

/** Whole days between two ISO dates (UTC). */
export function daysBetween(fromIso: string, toIso: string): number {
  return Math.round((Date.parse(`${toIso}T00:00:00Z`) - Date.parse(`${fromIso}T00:00:00Z`)) / 86_400_000);
}

/** Age in completed months on a date (null when either date is missing or the date is before birth). */
export function ageInMonths(dobIso: string, onIso: string): number | null {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(dobIso) || !/^\d{4}-\d{2}-\d{2}$/.test(onIso) || onIso < dobIso) return null;
  const [y1, m1, d1] = dobIso.split('-').map(Number);
  const [y2, m2, d2] = onIso.split('-').map(Number);
  let months = (y2 - y1) * 12 + (m2 - m1);
  if (d2 < d1) months -= 1;
  return Math.max(0, months);
}
