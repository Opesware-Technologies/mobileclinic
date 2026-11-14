/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed access to the admin-only legacy data importers (POST /api/v1/<module>/migrations, operationIds run*Migration), D195.
 * Every importer accepts { facilityId, dryRun, data } (governance is tenant-wide: no facilityId) and answers a reconciliation
 * report where source = imported + skippedExisting + rejected (nothing silently dropped). Importers skip existing ids, so a
 * re-run is safe; the client still reuses one Idempotency-Key per real-run attempt.
 */
import type { components } from './generated/opes-v1';
import type { Client } from './apiCommon';
import type { ApiModule } from './opesClient';

type S = components['schemas'];
export type ReconciliationReport = S['ReconciliationReport'];
export type ReconciliationEntity = S['ReconciliationEntityReport'];

export interface ImportTarget {
  id: string;
  label: string;
  module: ApiModule;
  path: string;
  facilityScoped: boolean;
  /** Keys of the legacy export this importer reads (shown so the admin sees what is used). */
  reads: string[];
}

export const IMPORT_TARGETS: ImportTarget[] = [
  { id: 'patients', label: 'Patients, insurance policies, verifications', module: 'patient_access', path: '/api/v1/patient-access/migrations', facilityScoped: true, reads: ['patients', 'policies', 'verificationLogs'] },
  { id: 'outpatient', label: 'Pre-consults, vitals, encounters, follow-ups', module: 'outpatient_clinical', path: '/api/v1/outpatient-clinical/migrations', facilityScoped: true, reads: ['preconsults', 'vitals', 'encounters', 'followups'] },
  { id: 'stock', label: 'Pharmacy stock', module: 'orders_medication', path: '/api/v1/orders-medication/migrations', facilityScoped: true, reads: ['inventory'] },
  { id: 'billing', label: 'Invoices and payments', module: 'revenue_cycle', path: '/api/v1/revenue-cycle/migrations', facilityScoped: true, reads: ['invoices', 'payments'] },
  { id: 'cash', label: 'Payer conventions, letters of guarantee, closed cashier shifts', module: 'revenue_cycle', path: '/api/v1/revenue-cycle/migrations/cash', facilityScoped: true, reads: ['conventions', 'letters', 'shifts'] },
  { id: 'diagnostics', label: 'Lab orders and radiology studies', module: 'diagnostics', path: '/api/v1/diagnostics/migrations', facilityScoped: true, reads: ['labOrders', 'radiologyStudies'] },
  { id: 'inpatient', label: 'Wards, beds, admissions, nursing notes', module: 'inpatient_acute', path: '/api/v1/inpatient-acute/migrations', facilityScoped: true, reads: ['wards', 'beds', 'admissions', 'nursingNotes'] },
  { id: 'operations', label: 'Resources and bookings', module: 'hospital_operations', path: '/api/v1/hospital-operations/migrations', facilityScoped: true, reads: ['resources', 'bookings'] },
  { id: 'workforce', label: 'Staff and draft payslips (recomputed by the server)', module: 'workforce', path: '/api/v1/workforce/migrations', facilityScoped: true, reads: ['staffEmployees', 'payrollSlips'] },
  { id: 'governance', label: 'Terminology, forms, workflow rules, change requests (tenant-wide)', module: 'governance', path: '/api/v1/governance/migrations', facilityScoped: false, reads: ['terminologyConcepts', 'formTemplates', 'workflowRules', 'changeRequests'] },
  { id: 'engagement', label: 'Notification templates and SMS log', module: 'patient_engagement', path: '/api/v1/patient-engagement/migrations', facilityScoped: true, reads: ['notificationTemplates', 'smsLogs'] },
];

/** The patient-access importer answers MigrationReport (no module/warnings); normalise it to the reconciliation shape. */
function normalise(target: ImportTarget, r: Record<string, unknown>): ReconciliationReport {
  return { module: target.module, warnings: [], ...r } as unknown as ReconciliationReport;
}

export function createMigrationApi(client: Client) {
  return {
    run: async (target: ImportTarget, input: { facilityId?: string; dryRun: boolean; data: unknown }, idempotencyKey?: string) => {
      const body: Record<string, unknown> = { dryRun: input.dryRun, data: input.data };
      if (target.facilityScoped) body.facilityId = input.facilityId;
      const r = await client.call<Record<string, unknown>>('POST', target.path, body, idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {});
      return normalise(target, r);
    },
  };
}
