/** Prescription order shapes (orders_medication RxController, C-14 dispense review). */
export interface RxLine { lineNo: number; medicationId: string; medicationName: string; dosage: string; frequency: string; durationDays: number; quantityOrdered: number; quantityDispensed: number; quantityReturned: number; instructions: string }
export type RxState = 'ordered' | 'pharmacist_verified' | 'partially_dispensed' | 'dispensed' | 'cancelled' | 'rejected';
export interface RxOrder { id: string; facilityId: string; patientId: string; encounterId: string; state: RxState | string; verifiedBy: string | null; verifiedAt: string | null; version: number; lines: RxLine[] }
export interface RxDispensing { id: string; orderId: string; lineNo: number; kind: 'dispense' | 'return' | 'void' | string; quantity: number; requested: number; lotId: string | null; billingRef: string | null; reason: string | null; actor: string; occurredAt: string }
export interface RxPatient { patientId: string; fullName: string; ageYears: number | null; sex: string; mrn: string; allergies: string[]; allergiesRecorded: boolean; weightKg: number | null }
export interface RxAlert { key: string; type: string; severity: string; message: string; overrideRequired: boolean }
export interface RxSafety { status: 'checked' | 'not_configured' | 'not_enabled' | 'not_permitted' | string; datasetId: string | null; datasetVersion: number | null; alerts: RxAlert[]; notChecked: string[]; review: string }
export interface RxLot { lotId: string; batchNumber: string; expiryDate: string; onHand: number }
export interface RxReviewLine { lineNo: number; itemName: string | null; unit: string | null; remaining: number; suggestedLot: RxLot | null; usableLots: number; unitPriceXaf: number | null; barcodes: string[]; drugCodes: string[] }
export interface RxActiveMed { orderId: string; state: string; medicationName: string; dosage: string; frequency: string; orderedAt: string }
export interface RxOverride { alertKey: string; alertType: string; severity: string; message: string; reason: string; actor: string; occurredAt: string }
export interface RxReview {
  order: RxOrder; patient: RxPatient | null; activeMedications: RxActiveMed[]; safety: RxSafety; lines: RxReviewLine[]; voidWindowMinutes: number;
  overrides: RxOverride[]; voidable: RxDispensing[];
}
export interface RxDispenseOutcome { order: RxOrder; dispensings: RxDispensing[]; missing: number; unpriced: boolean; replay: boolean }
export interface ConfirmedLine { lineNo: number; quantity: number; barcode: string | null; scanSkippedReason: string | null; lotId: string | null; lotOverrideReason: string | null }
export interface ProductIdentifier { id: string; facilityId: string; itemName: string; kind: string; value: string }
