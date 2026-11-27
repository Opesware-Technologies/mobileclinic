/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed adapters for the merged clinical backends that had no screen: clinical scores (flag api.outpatient_clinical), medication safety (api.orders_medication) and
 * eMAR (api.emar), referrals (api.referrals), paediatrics (api.neonatal) and oncology (api.oncology).
 * Used ONLY when the tenant flag is ON. Creates carry an Idempotency-Key; changes to an existing record carry If-Match (its version).
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type ScoreResult = S['ClinicalScoreResult'];
export type ReferralView = S['Referral'];
export type ReferralCreateRequest = S['ReferralRequest'];
export type ReferralDirectoryEntry = S['ReferralDirectoryEntry'];

export type ScoreKind = 'gcs' | 'qsofa' | 'curb-65' | 'sofa' | 'apache-ii' | 'egfr/cockcroft-gault' | 'egfr/ckd-epi-2021';

/** Stateless calculators: nothing is stored server-side. */
export function createClinicalScoresApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/outpatient-clinical/clinical-scores');
  return { calculate: (kind: ScoreKind, input: Record<string, unknown>) => m.post<ScoreResult>(`/${kind}`, input) };
}

export interface SafetyCodeRef { system: string; code: string }
export interface SafetyLine { drug: SafetyCodeRef; dailyDose?: number; unit?: string }
export interface SafetyCheckRequest { proposed: SafetyLine[]; current?: SafetyLine[]; allergies?: SafetyCodeRef[]; egfr?: number; ageGroup?: 'adult' | 'paediatric' }
export interface SafetyDatasetView { id: string; version: number; source: string; sourceVersion: string; licence: string; entryCount: number; active: boolean; importedBy: string; importedAt: string; contentSha256: string; replay: boolean }
export interface SafetyFinding { type: string; severity: string; message: string; codes: string[]; reference?: string }
export interface SafetyCheckView { dataset: SafetyDatasetView; findings: SafetyFinding[]; notChecked: string[]; review: string }

export function createMedicationSafetyApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/orders-medication/medication-safety');
  return {
    check: (input: SafetyCheckRequest) => m.post<SafetyCheckView>('/checks', input),
    listDatasets: (limit = 20) => m.get<{ items: SafetyDatasetView[] }>('/datasets', { limit }),
    activeDataset: () => m.get<SafetyDatasetView>('/datasets/active'),
    /** The dataset body is the clinic's own licensed file; the server validates it. Same key on retry. */
    importDataset: (dataset: Record<string, unknown>, key?: string) => m.create<SafetyDatasetView>('/datasets', dataset, key),
  };
}

export type EmarOrder = S['EmarOrder'];
export type EmarTask = S['EmarTask'];
export type EmarOrderCreateRequest = S['EmarOrderRequest'];
export type EmarAdministerRequest = S['EmarAdministerRequest'];
export type EmarNotGivenRequest = S['EmarNotGivenRequest'];
export type EmarConfig = S['EmarConfig'];
export type EmarHighAlertDrug = S['EmarHighAlert'];
export type EmarSafetyCheck = S['EmarSafetyCheck'];
export type EmarWitnessGrant = S['EmarWitnessGrant'];
export type EmarWitnessRequest = S['EmarWitnessRequest'];
export type EmarWitnessPinRequest = S['EmarWitnessPinRequest'];
export type EmarNotGivenReason = EmarNotGivenRequest['reasonCode'];
export type EmarPrnSafetyCheck = S['EmarPrnSafetyCheck'];
export type EmarPrnAdministerRequest = S['EmarPrnAdministerRequest'];

export function createEmarApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/orders-medication/emar');
  return {
    listOrders: (patientId?: string, limit = 100) => m.get<EmarOrder[]>('/orders', { patientId, limit }),
    /** PRN (as-needed) orders only, each with lastGivenAt and nextDoseAllowedAt (server-computed from the prescriber's minimum interval). */
    listPrnOrders: (patientId?: string, limit = 200) => m.get<EmarOrder[]>('/orders', { patientId, prn: true, limit }),
    /** PRN dose given now (no scheduled task): 409 not a PRN order, 422 inside the minimum interval or a failed bedside check. */
    givePrn: (orderId: string, input: EmarPrnAdministerRequest, key?: string) => m.create<EmarTask>(`/orders/${enc(orderId)}/prn-administrations`, input, key),
    /** Safety check of a PRN order before a dose is given on demand. */
    prnSafetyCheck: (orderId: string) => m.get<EmarPrnSafetyCheck>(`/orders/${enc(orderId)}/safety-check`),
    /** High-alert PRN: the second checker's PIN; the one-time token is bound to the order and the giver. */
    prnWitness: (orderId: string, input: EmarWitnessRequest, key?: string) => m.create<EmarWitnessGrant>(`/orders/${enc(orderId)}/witness`, input, key),
    createOrder: (input: EmarOrderCreateRequest, key?: string) => m.create<{ order: EmarOrder; tasks: EmarTask[] }>('/orders', input, key),
    listAdministrations: (o: { patientId?: string; status?: string; dueBefore?: string; limit?: number } = {}) => m.get<EmarTask[]>('/administrations', o),
    /** The server refuses these without an Idempotency-Key; pass the action's retry-stable key. */
    administer: (id: string, input: EmarAdministerRequest, key?: string) => m.create<EmarTask>(`/administrations/${enc(id)}/administer`, input, key),
    notGiven: (id: string, input: EmarNotGivenRequest, key?: string) => m.create<EmarTask>(`/administrations/${enc(id)}/not-given`, input, key),
    /** Bedside safety check before giving (high-alert flag, allergy level). Nurse, clinician or admin. */
    safetyCheck: (id: string) => m.get<EmarSafetyCheck>(`/administrations/${enc(id)}/safety-check`),
    /** High-alert double check: the SECOND checker authenticates with their own PIN; the server returns a one-time witnessToken for the administer call. */
    witness: (id: string, input: EmarWitnessRequest, key?: string) => m.create<EmarWitnessGrant>(`/administrations/${enc(id)}/witness`, input, key),
    /** Sets (or, with currentPin, changes) the signed-in user's own witness PIN (6-12 digits). */
    setWitnessPin: (input: EmarWitnessPinRequest) => m.put<void>('/witness-pin', input),
    getConfig: () => m.get<EmarConfig>('/config'),
    putConfig: (input: { windowMinutes: number; timeCriticalWindowMinutes: number }, version: number) => m.put<EmarConfig>('/config', input, version),
    listHighAlert: () => m.get<EmarHighAlertDrug[]>('/high-alert-drugs'),
    importIsmp: (key?: string) => m.create<{ added: number; source: string }>('/high-alert-drugs/ismp-import', undefined, key),
  };
}

export type ReferralWorklistPage = S['ReferralWorklistPage'];
export type CounterReferralRequest = S['CounterReferralRequest'];
export type CounterReferralView = S['CounterReferral'];

export function createReferralsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/outpatient-clinical');
  const step = (id: string, verb: 'accept' | 'decline' | 'cancel' | 'complete', version: number, reason?: string) =>
    client.call<ReferralView>('POST', `/api/v1/outpatient-clinical/referrals/${enc(id)}/${verb}`, reason ? { reason } : undefined, { 'If-Match': String(version) });
  return {
    list: (o: { patientId?: string; workflowStatus?: string; limit?: number } = {}) => m.get<ReferralView[]>('/referrals', o),
    create: (input: ReferralCreateRequest, key?: string) => m.create<ReferralView>('/referrals', input, key),
    accept: (id: string, version: number) => step(id, 'accept', version),
    decline: (id: string, version: number, reason?: string) => step(id, 'decline', version, reason),
    cancel: (id: string, version: number, reason?: string) => step(id, 'cancel', version, reason),
    complete: (id: string, version: number, reason?: string) => step(id, 'complete', version, reason),
    listDirectory: (o: ListOptions & { active?: boolean } = {}) => m.get<ReferralDirectoryEntry[]>('/referral-directory', o),
    worklist: (o: { facilityId?: string; service?: string; workflowStatus?: string; priority?: string; cursor?: string; limit?: number } = {}) => m.get<ReferralWorklistPage>('/referrals/worklist', o),
    addCounterReferral: (id: string, input: CounterReferralRequest, key?: string) => m.create<CounterReferralView>(`/referrals/${enc(id)}/counter-referral`, input, key),
    listCounterReferrals: (id: string) => m.get<CounterReferralView[]>(`/referrals/${enc(id)}/counter-referral`),
  };
}

export type PaedReferenceSet = S['PaediatricReferenceSet'];
export type PaedGrowthRequest = S['PaediatricZScoreRequest'];
export type PaedGrowthResult = S['PaediatricZScore'];
export type PaedImmunisationRequest = S['PaediatricAssessmentRequest'];
export type PaedImmunisationResult = S['PaediatricAssessment'];

export function createPaediatricsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/inpatient-acute/paediatrics');
  return {
    growthReferences: () => m.get<{ items: PaedReferenceSet[] }>('/growth-references'),
    immunisationSchedules: () => m.get<{ items: PaedReferenceSet[] }>('/immunisation-schedules'),
    growthZScore: (input: PaedGrowthRequest) => m.post<PaedGrowthResult>('/growth-zscores', input),
    assessImmunisation: (input: PaedImmunisationRequest) => m.post<PaedImmunisationResult>('/immunisation-assessments', input),
  };
}

export type OncReferenceSet = S['OncologyReferenceSet'];
export type OncCtcaeTerm = S['OncologyCtcaeTermView'];
export type OncStaging = S['OncologyStaging'];
export type OncStagingRequest = S['OncologyStagingRequest'];
export type OncAdverseEvent = S['OncologyAdverseEvent'];
export type OncAdverseEventRequest = S['OncologyAdverseEventRequest'];
export type IcdoValidation = S['OncologyIcdoValidation'];

export function createOncologyApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/specialties/oncology');
  return {
    tnmReferences: () => m.get<{ items: OncReferenceSet[] }>('/tnm-references'),
    ctcaeCatalogues: () => m.get<{ items: OncReferenceSet[] }>('/ctcae-catalogues'),
    ctcaeTerms: (id: string, q?: string) => m.get<{ items: OncCtcaeTerm[] }>(`/ctcae-catalogues/${enc(id)}/terms`, { q }),
    validateIcdo: (topography?: string, morphology?: string) => m.get<IcdoValidation>('/icdo-validation', { topography, morphology }),
    listStaging: (patientId?: string) => m.get<{ items: OncStaging[] }>('/staging-records', { patientId }),
    createStaging: (input: OncStagingRequest, key?: string) => m.create<OncStaging>('/staging-records', input, key),
    listAdverseEvents: (patientId?: string) => m.get<{ items: OncAdverseEvent[] }>('/adverse-events', { patientId }),
    createAdverseEvent: (input: OncAdverseEventRequest, key?: string) => m.create<OncAdverseEvent>('/adverse-events', input, key),
  };
}
