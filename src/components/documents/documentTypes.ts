/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Every printable document type. Must equal the Java GeneratedDocuments.TEMPLATE_TYPES (checked by GeneratedDocumentsTest).
 */
export const DOCUMENT_TYPES = [
  'medical_certificate', 'lab_referral', 'immunization_record', 'counter_referral', 'epidemic_notification',
  'birth_notification', 'death_certificate', 'surgical_consent', 'admission_form', 'discharge_summary', 'prescription_official', 'anc_followup_detailed',
  'lab_results_report', 'radiology_report', 'treatment_sheet', 'consultation_form', 'inventory_requisition', 'staff_schedule_official',
  'invoice', 'payment_receipt', 'credit_note', 'refund_note', 'salary_payslip', 'payroll_summary', 'insurance_claim', 'referral_letter', 'sick_leave_certificate',
  'consent_form',
] as const;

export type DocumentType = (typeof DOCUMENT_TYPES)[number];

/** Issued to staff / the organisation: no patient. */
export const NON_PATIENT_TYPES: ReadonlySet<DocumentType> = new Set(['salary_payslip', 'payroll_summary', 'inventory_requisition', 'staff_schedule_official']);

export const DOCUMENT_TYPE_LABELS: Record<DocumentType, string> = {
  medical_certificate: 'Medical certificate',
  lab_referral: 'Laboratory referral',
  immunization_record: 'Immunisation card',
  counter_referral: 'Counter-referral letter',
  epidemic_notification: 'Notifiable disease report',
  birth_notification: 'Birth notice',
  death_certificate: 'Death notice',
  surgical_consent: 'Surgical consent form',
  admission_form: 'Admission form',
  discharge_summary: 'Discharge summary',
  prescription_official: 'Prescription',
  anc_followup_detailed: 'Antenatal follow-up sheet',
  lab_results_report: 'Laboratory report',
  radiology_report: 'Imaging report',
  treatment_sheet: 'Treatment sheet',
  consultation_form: 'Consultation form',
  inventory_requisition: 'Inventory requisition',
  staff_schedule_official: 'Staff schedule',
  invoice: 'Invoice',
  payment_receipt: 'Payment receipt',
  credit_note: 'Credit note',
  refund_note: 'Refund note',
  salary_payslip: 'Salary payslip',
  payroll_summary: 'Payroll summary',
  insurance_claim: 'Insurance claim',
  referral_letter: 'Referral letter',
  sick_leave_certificate: 'Sick leave certificate',
  consent_form: 'Consent form',
};

export const VERIFY_BASE_URL = 'https://medicabria.com/verify/';
export const verifyUrl = (code: string) => VERIFY_BASE_URL + encodeURIComponent(code);
