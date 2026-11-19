import type { EmarAdministerRequest, EmarOrder, EmarSafetyCheck } from '../api/types';

/** Bedside evidence gathered on the give panel. The server resolves the wristband and the product barcode; the app never self-confirms (C-01, C-02). */
export interface Bedside {
  bandCode: string | null;           // scanned wristband code
  manualIdReason: string;            // used when no band was scanned
  idsConfirmed: boolean;             // two identifiers confirmed with the patient
  productBarcode: string | null;     // scanned medication barcode
  manualMedReason: string;           // used when no pack was scanned
  witnessToken: string | null;
  lateReason: string;
  allergyReason: string;
  /** Offline high-alert double check: the witness typed their PIN on this device at the bedside; verified by the server at sync. */
  offlineWitness?: { witnessUserId: string; pin: string; witnessedAt: string } | null;
}

export function administerBody(o: EmarOrder, patientId: string, b: Bedside): EmarAdministerRequest {
  const scannedBand = !!b.bandCode;
  const scannedMed = !!b.productBarcode;
  return {
    identificationMethod: scannedBand ? 'wristband_scan' : 'manual_override',
    wristbandCode: scannedBand ? b.bandCode : null,
    patientId: scannedBand ? null : patientId,
    identificationOverrideReason: scannedBand ? null : b.manualIdReason.trim() || null,
    identityConfirmed: b.idsConfirmed,
    productBarcode: scannedMed ? b.productBarcode : null,
    productOverrideReason: scannedMed ? null : b.manualMedReason.trim() || null,
    drugCode: scannedMed ? null : o.drugCode,
    doseValue: o.doseValue, doseUnit: o.doseUnit, route: o.route,
    witnessToken: b.witnessToken,
    lateReason: b.lateReason.trim() || null,
    allergyOverrideReason: b.allergyReason.trim() || null,
    ...(b.offlineWitness && !b.witnessToken ? { offlineWitness: b.offlineWitness } : {}),
  };
}

/** Why the Give button is still disabled (null = ready). Mirrors the server rules so the nurse sees what is missing before submitting. */
export function missingStep(b: Bedside, safety: EmarSafetyCheck | undefined, late: boolean, offline = false): string | null {
  if (!b.bandCode && !b.manualIdReason.trim()) return 'patient';
  if (!b.idsConfirmed) return 'identifiers';
  if (!b.productBarcode && !b.manualMedReason.trim()) return 'medication';
  if (!safety) return 'safety';
  if (safety.allergyLevel === 'stop') return 'allergy_stop';
  if (safety.allergyLevel === 'warning' && !b.allergyReason.trim()) return 'allergy';
  const offlineWitnessed = offline && !!b.offlineWitness?.witnessUserId.trim() && /^\d{6,12}$/.test(b.offlineWitness.pin);
  if (safety.highAlert && !b.witnessToken && !offlineWitnessed) return 'witness';
  if (late && !b.lateReason.trim()) return 'late';
  return null;
}
