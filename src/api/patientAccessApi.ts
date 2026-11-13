/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the patient_access module of the Spring Boot API (/api/v1/patient-access).
 * Types come from the generated OpenAPI client. NOT wired into any screen: components keep using the offline
 * store until the module flag (api.patient_access, default OFF) is switched on per tenant (Pass 4).
 */
import type { components } from './generated/opes-v1';
import type { createOpesApiClient } from './opesClient';

type S = components['schemas'];
export type Patient = S['Patient'];
export type PatientInput = S['PatientInput'];
export type PatientPage = S['PatientPage'];
export type InsurancePolicy = S['InsurancePolicy'];
export type InsurancePolicyInput = S['InsurancePolicyInput'];
export type InsurancePolicyPage = S['InsurancePolicyPage'];
export type InsuranceVerification = S['InsuranceVerification'];
export type InsuranceVerificationPage = S['InsuranceVerificationPage'];
export type Numbering = S['Numbering'];
export type MigrationReport = S['MigrationReport'];

export type AgeBracket = 'all' | 'pediatric' | 'adult' | 'geriatric';

const BASE = '/api/v1/patient-access';
type Client = ReturnType<typeof createOpesApiClient>;

/** A fresh key per user action; reuse the SAME key when retrying that action so the server returns the original result. */
export function newIdempotencyKey(): string {
  return globalThis.crypto?.randomUUID?.() ?? `k-${Date.now()}-${Math.random().toString(36).slice(2)}`;
}

function qs(params: Record<string, string | number | boolean | undefined | null>): string {
  const e = Object.entries(params).filter(([, v]) => v !== undefined && v !== null && v !== '');
  return e.length ? `?${e.map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(String(v))}`).join('&')}` : '';
}

export function createPatientAccessApi(client: Client) {
  const c = client.call;
  return {
    listPatients: (o: { q?: string; ageBracket?: AgeBracket; includeArchived?: boolean; cursor?: string; limit?: number } = {}) =>
      c<PatientPage>('GET', `${BASE}/patients${qs({ q: o.q, ageBracket: o.ageBracket, includeArchived: o.includeArchived || undefined, cursor: o.cursor, limit: o.limit })}`),
    getPatient: (id: string) => c<Patient>('GET', `${BASE}/patients/${encodeURIComponent(id)}`),
    /** The server assigns the clinic number. Pass the same idempotencyKey when retrying. */
    registerPatient: (input: PatientInput, idempotencyKey: string = newIdempotencyKey()) =>
      c<Patient>('POST', `${BASE}/patients`, input, { 'Idempotency-Key': idempotencyKey }),
    updatePatient: (id: string, version: number, input: PatientInput) =>
      c<Patient>('PUT', `${BASE}/patients/${encodeURIComponent(id)}`, input, { 'If-Match': String(version) }),
    /** Replaces deletion: the record is kept with actor, time and reason. */
    archivePatient: (id: string, reason: string) => c<void>('POST', `${BASE}/patients/${encodeURIComponent(id)}/archive`, { reason }),
    /** Admin only. */
    changeClinicNumber: (id: string, version: number, clinicNumber: string, reason: string) =>
      c<Patient>('PUT', `${BASE}/patients/${encodeURIComponent(id)}/clinic-number`, { clinicNumber, reason }, { 'If-Match': String(version) }),
    /** facilityId or 'default' for the tenant default. */
    getNumbering: (facilityId = 'default') => c<Numbering>('GET', `${BASE}/numbering/${encodeURIComponent(facilityId)}`),
    /** Admin only. */
    updateNumbering: (facilityId: string, prefix: string, start?: number) =>
      c<Numbering>('PUT', `${BASE}/numbering/${encodeURIComponent(facilityId)}`, start === undefined ? { prefix } : { prefix, start }),

    listPolicies: (patientId: string, o: { cursor?: string; limit?: number } = {}) =>
      c<InsurancePolicyPage>('GET', `${BASE}/insurance-policies${qs({ patientId, cursor: o.cursor, limit: o.limit })}`),
    getPolicy: (id: string) => c<InsurancePolicy>('GET', `${BASE}/insurance-policies/${encodeURIComponent(id)}`),
    enrollPolicy: (input: InsurancePolicyInput, idempotencyKey: string = newIdempotencyKey()) =>
      c<InsurancePolicy>('POST', `${BASE}/insurance-policies`, input, { 'Idempotency-Key': idempotencyKey }),
    /** Without an insurer integration the server answers status 'error' (never an invented success). A paper-certificate override needs a reason. */
    verifyPolicy: (id: string, offlineOverrideReason?: string) =>
      c<InsuranceVerification>('POST', `${BASE}/insurance-policies/${encodeURIComponent(id)}/verify`, offlineOverrideReason === undefined ? {} : { offlineOverrideReason }),
    listVerifications: (id: string, o: { cursor?: string; limit?: number } = {}) =>
      c<InsuranceVerificationPage>('GET', `${BASE}/insurance-policies/${encodeURIComponent(id)}/verifications${qs({ cursor: o.cursor, limit: o.limit })}`),

    /** Admin only. `exportJson` is the string produced by offlineDb.exportJson(); use dryRun first and read the report before the real run. */
    migrateBrowserExport: (facilityId: string, exportJson: string, dryRun = true) =>
      c<MigrationReport>('POST', `${BASE}/migrations`, { facilityId, dryRun, data: JSON.parse(exportJson) }),
  };
}
