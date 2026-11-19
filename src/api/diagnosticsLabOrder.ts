/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * ONE builder for a lab order (category / specimen / urgency mapping) used by the consultation and exported for the lab dashboard's walk-in orders,
 * so both screens send the same request to the diagnostics module (api.diagnostics ON) or the offline engine (OFF).
 * The mapping is the existing offline LIS dispatch map, moved here unchanged; no clinical rule is added.
 */
import type { LabOrderRequest } from './diagnosticsApi';

export type LabCategory = 'hematology' | 'parasitology' | 'biochemistry' | 'serology' | 'urinalysis';
export type LabSpecimen = 'blood' | 'serum' | 'urine';
export type LabUrgency = 'routine' | 'urgent' | 'stat_emergency';

/** Tests the consultation offers, with the category and specimen the LIS files them under. */
export const LAB_TEST_CATALOG: Record<string, { cat: LabCategory; spec: LabSpecimen }> = {
  'Malaria RDT (Ag/Pf)': { cat: 'parasitology', spec: 'blood' },
  'Blood Glucose (Strip)': { cat: 'biochemistry', spec: 'serum' },
  'Rapid HIV 1/2 Test': { cat: 'serology', spec: 'serum' },
  'Urine Dipstick (Prot/Gluc)': { cat: 'urinalysis', spec: 'urine' },
  'Hemoglobin (Hb)': { cat: 'hematology', spec: 'blood' },
  'COVID-19 Rapid Ag': { cat: 'serology', spec: 'serum' },
};
export const LAB_TEST_NAMES = Object.keys(LAB_TEST_CATALOG);

export interface BuildLabOrderInput {
  patientId: string;
  testName: string;
  /** Triage acuity of the visit, if any. Emergency => stat; otherwise the explicit urgency, else 'urgent' (the existing consultation rule). */
  triageAcuity?: string | null;
  urgency?: LabUrgency;
  clinicalIndication?: string | null;
  /** The signed-in user; never a placeholder name. */
  requestedBy: string;
  /** Override for a test not in the catalogue (walk-in orders). */
  category?: LabCategory;
  specimen?: LabSpecimen;
}

export function labMeta(testName: string): { cat: LabCategory; spec: LabSpecimen } {
  return LAB_TEST_CATALOG[testName] ?? { cat: 'hematology', spec: 'blood' };
}

export function buildLabOrder(i: BuildLabOrderInput): LabOrderRequest & { testCategory: LabCategory; specimenType: LabSpecimen; urgency: LabUrgency } {
  if (!i.patientId) throw new Error('A lab order needs a patient.');
  if (!i.requestedBy || !i.requestedBy.trim()) throw new Error('A lab order needs the signed-in requester.');
  const meta = labMeta(i.testName);
  const urgency: LabUrgency = i.triageAcuity === 'emergency' ? 'stat_emergency' : i.urgency ?? 'urgent';
  return {
    patientId: i.patientId,
    testCategory: i.category ?? meta.cat,
    testName: i.testName,
    specimenType: i.specimen ?? meta.spec,
    urgency,
    clinicalIndication: i.clinicalIndication?.trim() || null,
    requestedBy: i.requestedBy.trim(),
  };
}
