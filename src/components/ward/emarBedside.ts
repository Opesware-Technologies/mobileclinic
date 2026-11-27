/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Bedside administration rules for the web eMAR, ported from the mobile app (mobile/src/emar/administerBody.ts) so both clients send the same body.
 * CLINICAL-RISK: the server resolves the wristband and the product barcode and verifies the witness token; the browser never self-confirms.
 * The deprecated free-text secondCheckerId is never sent: a high-alert dose needs the witnessToken from POST .../witness.
 */
import type { EmarAdministerRequest, EmarNotGivenReason, EmarOrder, EmarSafetyCheck } from '../../api/clinicalWiringApi';

export interface Bedside {
  bandCode: string;           // scanned wristband code ('' when not scanned)
  manualIdReason: string;     // used when no band was scanned
  idsConfirmed: boolean;      // two identifiers confirmed with the patient
  productBarcode: string;     // scanned medication barcode ('' when not scanned)
  manualMedReason: string;    // used when no pack was scanned
  witnessToken: string | null;
  lateReason: string;
  allergyReason: string;
}

export const emptyBedside = (): Bedside => ({ bandCode: '', manualIdReason: '', idsConfirmed: false, productBarcode: '', manualMedReason: '', witnessToken: null, lateReason: '', allergyReason: '' });

export function administerBody(o: Pick<EmarOrder, 'drugCode' | 'doseValue' | 'doseUnit' | 'route'>, patientId: string, b: Bedside, givenAt: Date = new Date()): EmarAdministerRequest {
  const band = b.bandCode.trim();
  const med = b.productBarcode.trim();
  return {
    identificationMethod: band ? 'wristband_scan' : 'manual_override',
    wristbandCode: band || null,
    patientId: band ? null : patientId,
    identificationOverrideReason: band ? null : b.manualIdReason.trim() || null,
    identityConfirmed: b.idsConfirmed,
    productBarcode: med || null,
    productOverrideReason: med ? null : b.manualMedReason.trim() || null,
    drugCode: med ? null : o.drugCode,
    doseValue: o.doseValue, doseUnit: o.doseUnit, route: o.route,
    witnessToken: b.witnessToken,
    lateReason: b.lateReason.trim() || null,
    allergyOverrideReason: b.allergyReason.trim() || null,
    givenAt: givenAt.toISOString(),
  };
}

export type MissingStep = 'patient' | 'identifiers' | 'medication' | 'safety' | 'allergy_stop' | 'allergy' | 'witness' | 'late';

/** Why the Give button is still disabled (null = ready). Mirrors the server rules so the nurse sees what is missing before submitting. */
export function missingStep(b: Bedside, safety: Pick<EmarSafetyCheck, 'highAlert' | 'allergyLevel'> | null | undefined, late: boolean): MissingStep | null {
  if (!b.bandCode.trim() && !b.manualIdReason.trim()) return 'patient';
  if (!b.idsConfirmed) return 'identifiers';
  if (!b.productBarcode.trim() && !b.manualMedReason.trim()) return 'medication';
  if (!safety) return 'safety';
  if (safety.allergyLevel === 'stop') return 'allergy_stop';
  if (safety.allergyLevel === 'warning' && !b.allergyReason.trim()) return 'allergy';
  if (safety.highAlert && !b.witnessToken) return 'witness';
  if (late && !b.lateReason.trim()) return 'late';
  return null;
}

export const NOT_GIVEN_REASONS: EmarNotGivenReason[] = ['patient_refused', 'clinical_hold', 'patient_npo', 'drug_unavailable', 'patient_off_unit', 'adverse_reaction_suspected', 'other'];

const T = {
  en: {
    patient_refused: 'Patient refused', clinical_hold: 'Clinical hold', patient_npo: 'Nil by mouth (NPO)', drug_unavailable: 'Drug unavailable',
    patient_off_unit: 'Patient off the ward', adverse_reaction_suspected: 'Suspected adverse reaction', other: 'Other (note required)',
    m_patient: 'Scan the wristband, or give the reason it cannot be scanned.',
    m_identifiers: 'Confirm two patient identifiers (name and date of birth or clinic number).',
    m_medication: 'Scan the medication barcode, or give the reason it cannot be scanned.',
    m_safety: 'Waiting for the safety check.',
    m_allergy_stop: 'Allergy stop: this drug must not be given. Contact the prescriber.',
    m_allergy: 'Allergy warning: give the reason for overriding it.',
    m_witness: 'High-alert drug: a second nurse or doctor must witness with their PIN.',
    m_late: 'This dose is outside the time window: give the reason.',
    s_scheduled: 'Due', s_given: 'Given', s_held: 'Held', s_refused: 'Refused', s_omitted: 'Omitted',
  },
  fr: {
    patient_refused: 'Refus du patient', clinical_hold: 'Suspension clinique', patient_npo: 'À jeun (NPO)', drug_unavailable: 'Médicament indisponible',
    patient_off_unit: 'Patient absent du service', adverse_reaction_suspected: 'Effet indésirable suspecté', other: 'Autre (note requise)',
    m_patient: 'Scannez le bracelet, ou indiquez pourquoi il ne peut pas l’être.',
    m_identifiers: 'Confirmez deux identifiants du patient (nom et date de naissance ou numéro de dossier).',
    m_medication: 'Scannez le code-barres du médicament, ou indiquez pourquoi il ne peut pas l’être.',
    m_safety: 'Contrôle de sécurité en cours.',
    m_allergy_stop: 'Arrêt allergie : ce médicament ne doit pas être administré. Contactez le prescripteur.',
    m_allergy: 'Alerte allergie : indiquez le motif de la dérogation.',
    m_witness: 'Médicament à haut risque : un second infirmier ou médecin doit attester avec son code PIN.',
    m_late: 'Cette dose est hors de la fenêtre horaire : indiquez le motif.',
    s_scheduled: 'À donner', s_given: 'Administré', s_held: 'Suspendu', s_refused: 'Refusé', s_omitted: 'Omis',
  },
};

export function reasonLabel(language: string, code: string | null | undefined): string {
  if (!code) return '';
  const t = (language === 'fr' ? T.fr : T.en) as Record<string, string>;
  return t[code] ?? code.replace(/_/g, ' ');
}

export function missingLabel(language: string, step: MissingStep): string {
  return (language === 'fr' ? T.fr : T.en)[`m_${step}`];
}

export function statusLabel(language: string, status: string): string {
  const t = (language === 'fr' ? T.fr : T.en) as Record<string, string>;
  return t[`s_${status}`] ?? status;
}

export type DoseBucket = 'due' | 'overdue' | 'later' | 'done';

/** due = inside the clinic's window around the scheduled time; overdue = past the window (or the server says so); later = not yet; done = given or not given. */
export function doseBucket(task: { status: string; scheduledAt: string; withinWindow?: boolean | null }, now: number, windowMinutes: number): DoseBucket {
  if (task.status !== 'scheduled') return 'done';
  const at = Date.parse(task.scheduledAt);
  if (Number.isNaN(at)) return 'due';
  const diffMin = (at - now) / 60000;
  if (task.withinWindow === false || diffMin < -windowMinutes) return 'overdue';
  if (diffMin <= windowMinutes) return 'due';
  return 'later';
}
