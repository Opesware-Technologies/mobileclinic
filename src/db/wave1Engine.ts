/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Wave 1 Domain Engine — Payer Conventions, Prise en Charge, Cashier Shifts,
 * CNPS Payroll, Terminology Service, Versioned Forms, Workflow Rules,
 * Bilingual Notification Dispatcher & Change Requests
 * Developed by Opes Health Systems
 */

import {
  PayerConvention,
  LetterOfGuarantee,
  CashierShiftRecord,
  PayrollSlipRecord,
  TerminologyConcept,
  TerminologySystem,
  VersionedFormTemplate,
  FormFieldDefinition,
  FormSubmissionRecord,
  WorkflowRuleRecord,
  BilingualNotificationTemplate,
  NotificationChannel,
  ChangeRequestRecord,
  Patient,
  StaffEmployee,
  SmsLog,
} from '../types/index.ts';
import {
  calculateCameroonPayroll,
  INITIAL_PAYER_CONVENTIONS,
  INITIAL_LETTERS_OF_GUARANTEE,
  INITIAL_CASHIER_SHIFTS,
  INITIAL_PAYROLL_SLIPS,
  INITIAL_TERMINOLOGY_CONCEPTS,
  INITIAL_VERSIONED_FORMS,
  INITIAL_FORM_SUBMISSIONS,
  INITIAL_WORKFLOW_RULES,
  INITIAL_BILINGUAL_NOTIFICATION_TEMPLATES,
  INITIAL_CHANGE_REQUESTS,
} from './wave1SeedData.ts';

export interface Wave1State {
  payerConventions: PayerConvention[];
  lettersOfGuarantee: LetterOfGuarantee[];
  cashierShifts: CashierShiftRecord[];
  payrollSlips: PayrollSlipRecord[];
  terminologyConcepts: TerminologyConcept[];
  versionedForms: VersionedFormTemplate[];
  formSubmissions: FormSubmissionRecord[];
  workflowRules: WorkflowRuleRecord[];
  notificationTemplates: BilingualNotificationTemplate[];
  changeRequests: ChangeRequestRecord[];
}

export function createInitialWave1State(): Wave1State {
  return {
    payerConventions: INITIAL_PAYER_CONVENTIONS.map((c) => ({ ...c })),
    lettersOfGuarantee: INITIAL_LETTERS_OF_GUARANTEE.map((l) => ({
      ...l,
      coveredServices: [...l.coveredServices],
    })),
    cashierShifts: INITIAL_CASHIER_SHIFTS.map((s) => ({ ...s })),
    payrollSlips: INITIAL_PAYROLL_SLIPS.map((p) => ({ ...p })),
    terminologyConcepts: INITIAL_TERMINOLOGY_CONCEPTS.map((t) => ({
      ...t,
      mappings: t.mappings.map((m) => ({ ...m })),
    })),
    versionedForms: INITIAL_VERSIONED_FORMS.map((f) => ({
      ...f,
      fields: f.fields.map((fld) => ({ ...fld, options: fld.options ? [...fld.options] : undefined })),
    })),
    formSubmissions: INITIAL_FORM_SUBMISSIONS.map((s) => ({
      ...s,
      values: { ...s.values },
    })),
    workflowRules: INITIAL_WORKFLOW_RULES.map((r) => ({ ...r })),
    notificationTemplates: INITIAL_BILINGUAL_NOTIFICATION_TEMPLATES.map((n) => ({
      ...n,
      channels: [...n.channels],
      variables: [...n.variables],
    })),
    changeRequests: INITIAL_CHANGE_REQUESTS.map((cr) => ({
      ...cr,
      modulesAffected: [...cr.modulesAffected],
    })),
  };
}

export function issueLetterOfGuaranteeRecord(
  list: LetterOfGuarantee[],
  input: {
    conventionId: string;
    payerName: string;
    patientId: string;
    patientName: string;
    coveragePct: number;
    ceilingAmountXaf: number;
    issuedAt: string;
    expiresAt: string;
    coveredServices: LetterOfGuarantee['coveredServices'];
    authorizedBy: string;
    diagnosisCode?: string;
    notes?: string;
  }
): LetterOfGuarantee {
  const seq = 8841 + list.length + 1;
  const record: LetterOfGuarantee = {
    id: `pec-${Date.now()}`,
    pecNumber: `PEC-CM-2026-${seq}`,
    patientId: input.patientId,
    patientName: input.patientName,
    payerName: input.payerName,
    conventionId: input.conventionId,
    coveragePct: input.coveragePct,
    ceilingAmountXaf: input.ceilingAmountXaf,
    consumedAmountXaf: 0,
    coveredServices: [...input.coveredServices],
    issuedAt: input.issuedAt,
    expiresAt: input.expiresAt,
    authorizedBy: input.authorizedBy,
    diagnosisCode: input.diagnosisCode,
    status: 'active',
    notes: input.notes,
  };
  return record;
}

export function openCashierShiftRecord(
  list: CashierShiftRecord[],
  input: {
    cashierId?: string;
    cashierName: string;
    deskName: string;
    openingFloatXaf: number;
    notes?: string;
  }
): CashierShiftRecord {
  const now = new Date();
  const datePart = now.toISOString().slice(0, 10).replace(/-/g, '');
  const seq = String(list.length + 1).padStart(2, '0');
  return {
    id: `shift-csh-${Date.now()}`,
    shiftCode: `CSH-${datePart}-${seq}`,
    cashierId: input.cashierId || 'emp-06',
    cashierName: input.cashierName,
    deskName: input.deskName,
    openedAt: now.toISOString(),
    status: 'open',
    openingFloatXaf: input.openingFloatXaf,
    cashCollectedXaf: 0,
    mtnMomoCollectedXaf: 0,
    orangeMoneyCollectedXaf: 0,
    insurancePecVouchersXaf: 0,
    refundsDisbursedXaf: 0,
    expectedClosingCashXaf: input.openingFloatXaf,
    notes: input.notes,
  };
}

export function closeCashierShiftRecord(
  shift: CashierShiftRecord,
  countedPhysicalCashXaf: number,
  supervisorSignOff: string,
  notes?: string
): CashierShiftRecord {
  const expected =
    shift.expectedClosingCashXaf ??
    shift.openingFloatXaf + shift.cashCollectedXaf - shift.refundsDisbursedXaf;
  const varianceXaf = countedPhysicalCashXaf - expected;
  return {
    ...shift,
    closedAt: new Date().toISOString(),
    countedPhysicalCashXaf,
    varianceXaf,
    supervisorSignOff,
    status: varianceXaf === 0 ? 'closed_balanced' : 'closed_variance',
    notes: notes || shift.notes,
  };
}

export function generatePayrollSlipRecord(
  list: PayrollSlipRecord[],
  staff: StaffEmployee,
  input: {
    periodMonth: string;
    cnpsMatricule?: string;
    baseSalaryXaf: number;
    onCallAllowanceXaf: number;
    clinicalRiskAllowanceXaf: number;
    transportHousingAllowanceXaf: number;
    paymentMethod: string;
  }
): PayrollSlipRecord {
  const calc = calculateCameroonPayroll(
    input.baseSalaryXaf,
    input.onCallAllowanceXaf,
    input.clinicalRiskAllowanceXaf,
    input.transportHousingAllowanceXaf
  );
  const seq = String(list.length + 1).padStart(3, '0');
  return {
    id: `pay-slip-${Date.now()}`,
    payslipNumber: `PAIE-CM-${input.periodMonth}-${seq}`,
    employeeId: staff.id,
    employeeNumber: staff.employeeNumber,
    employeeName: staff.fullName,
    role: staff.role,
    department: staff.department,
    contractType: staff.contractType,
    cnpsMatricule: input.cnpsMatricule || `CNPS-CM-${staff.employeeNumber}`,
    periodMonth: input.periodMonth,
    baseSalaryXaf: input.baseSalaryXaf,
    onCallAllowanceXaf: input.onCallAllowanceXaf,
    clinicalRiskAllowanceXaf: input.clinicalRiskAllowanceXaf,
    transportHousingAllowanceXaf: input.transportHousingAllowanceXaf,
    ...calc,
    paymentMethod: input.paymentMethod,
    dipeDeclared: true,
    status: 'approved',
    generatedAt: new Date().toISOString(),
  };
}

export function createTerminologyConceptRecord(input: {
  domain: TerminologyConcept['domain'];
  primaryCode: string;
  primarySystem: TerminologySystem;
  displayEn: string;
  displayFr: string;
  minsanteCategory: string;
  mappings: TerminologyConcept['mappings'];
}): TerminologyConcept {
  return {
    id: `term-${Date.now()}`,
    domain: input.domain,
    primaryCode: input.primaryCode,
    primarySystem: input.primarySystem,
    displayEn: input.displayEn,
    displayFr: input.displayFr,
    minsanteCategory: input.minsanteCategory,
    status: 'active',
    mappings: input.mappings,
  };
}

export function createFormSubmissionRecord(
  form: VersionedFormTemplate,
  patient: Patient,
  values: Record<string, any>,
  submittedBy: string
): FormSubmissionRecord {
  const randHex = Math.floor(0x1000000 + Math.random() * 0xeffffff)
    .toString(16)
    .toUpperCase();
  return {
    id: `fsub-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
    formId: form.id,
    formCode: form.formCode,
    formTitle: form.titleEn,
    lockedVersion: form.version,
    lockedVersionLabel: form.versionLabel,
    patientId: patient.id,
    patientName: patient.fullName,
    submittedBy,
    submittedAt: new Date().toISOString(),
    values: { ...values },
    verificationHash: `SHA256-FRM-${randHex}`,
  };
}

export function buildNextFormVersion(
  existing: VersionedFormTemplate,
  updatedData: {
    formCode?: string;
    blueprintSection?: string;
    moduleNumber?: number;
    titleEn?: string;
    titleFr?: string;
    fields: FormFieldDefinition[];
    changelogNote: string;
  },
  updatedBy: string
): VersionedFormTemplate {
  const nextVersion = existing.version + 1;
  return {
    ...existing,
    ...updatedData,
    version: nextVersion,
    versionLabel: `v${nextVersion}.0`,
    status: 'published',
    updatedAt: new Date().toISOString(),
    updatedBy,
  };
}

export function renderBilingualTemplateMessage(
  template: BilingualNotificationTemplate,
  patient: Patient,
  facilityName: string,
  channel: NotificationChannel
): { message: string; type: SmsLog['type'] } {
  const lang = patient.preferredLanguage || 'fr';
  const isEnglish = lang === 'en' || lang === 'pidgin';
  const langTag = isEnglish ? 'EN' : 'FR';
  const rawBody = isEnglish ? template.bodyEn : template.bodyFr;
  const dateStr = new Date().toISOString().split('T')[0];

  const renderedBody = rawBody
    .replace(/\{\{patientName\}\}/g, patient.fullName)
    .replace(/\{\{facilityName\}\}/g, facilityName)
    .replace(/\{\{date\}\}/g, dateStr);

  const type: SmsLog['type'] =
    template.category === 'Results & medicines'
      ? template.templateCode.includes('RX')
        ? 'medication_alert'
        : 'lab_ready'
      : 'appointment_reminder';

  return {
    message: `[${channel.toUpperCase()}] · ${langTag} · ${template.templateCode}: ${renderedBody}`,
    type,
  };
}

export function createChangeRequestRecord(
  list: ChangeRequestRecord[],
  input: Omit<ChangeRequestRecord, 'id' | 'crNumber' | 'deployedAt'>
): ChangeRequestRecord {
  const seq = String(list.length + 1).padStart(3, '0');
  return {
    ...input,
    id: `cr-${Date.now()}`,
    crNumber: `CR-2026-WAVE-${seq}`,
    deployedAt: new Date().toISOString(),
  };
}
