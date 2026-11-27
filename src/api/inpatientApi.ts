/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the inpatient_acute module (/api/v1/inpatient-acute: wards, beds, admissions, nursing notes).
 * Used by the ward screen only when api.inpatient_acute is ON for the tenant (default OFF); otherwise the screen keeps the offline store.
 * Also: bed transfer (If-Match + Idempotency-Key), stateless NEWS2 evaluation and the generic nursing form records (fluid balance, care plan).
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type Ward = S['Ward'];
export type WardPage = S['WardPage'];
export type WardRequest = S['WardRequest'];
export type Bed = S['Bed'];
export type BedPage = S['BedPage'];
export type BedRequest = S['BedRequest'];
export type Admission = S['Admission'];
export type AdmissionPage = S['AdmissionPage'];
export type AdmissionRequest = S['AdmissionRequest'];
export type DischargeRequest = S['DischargeRequest'];
export type NursingNote = S['NursingNote'];
export type NursingNotePage = S['NursingNotePage'];
export type NursingNoteRequest = S['NursingNoteRequest'];
export type BedTransferRequest = S['BedTransferRequest'];
export type BedTransfer = S['BedTransfer'];
export type BedTransferList = S['BedTransferList'];
export type News2Request = S['News2Request'];
export type News2Result = S['News2Result'];
export type NursingFormRecordRequest = S['NursingFormRecordRequest'];
export type NursingFormKind = NursingFormRecordRequest['kind'];
export type ClinicalRecord = S['ClinicalRecord'];
export type ClinicalRecordPage = S['ClinicalRecordPage'];
export type ClinicalRecordUpdateRequest = S['ClinicalRecordUpdateRequest'];

export function createInpatientApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/inpatient-acute');
  return {
    listWards: (o: ListOptions = {}) => m.get<WardPage>('/wards', o),
    createWard: (input: WardRequest) => m.post<Ward>('/wards', input),
    addBed: (wardId: string, input: BedRequest) => m.post<Bed>(`/wards/${enc(wardId)}/beds`, input),
    listBeds: (o: ListOptions & { wardId?: string; status?: string } = {}) => m.get<BedPage>('/beds', o),
    markBedClean: (bedId: string) => m.post<Bed>(`/beds/${enc(bedId)}/clean`),
    listAdmissions: (o: ListOptions & { patientId?: string; status?: string } = {}) => m.get<AdmissionPage>('/admissions', o),
    /** The server assigns the bed atomically (no double occupancy). Pass the same key on retry. */
    admitPatient: (input: AdmissionRequest, key?: string) => m.create<Admission>('/admissions', input, key),
    getAdmission: (id: string) => m.get<Admission>(`/admissions/${enc(id)}`),
    dischargePatient: (id: string, input: DischargeRequest) => m.post<Admission>(`/admissions/${enc(id)}/discharge`, input),
    listNursingNotes: (admissionId: string, o: ListOptions = {}) => m.get<NursingNotePage>(`/admissions/${enc(admissionId)}/nursing-notes`, o),
    addNursingNote: (admissionId: string, input: NursingNoteRequest) => m.post<NursingNote>(`/admissions/${enc(admissionId)}/nursing-notes`, input),
    /** Moves the SAME admission to another available bed in one transaction. If-Match is the admission version; pass the same key on retry. */
    transferAdmission: (id: string, input: BedTransferRequest, version: number, key: string) =>
      client.call<Admission>('POST', `/api/v1/inpatient-acute/admissions/${enc(id)}/transfer`, input, { 'If-Match': String(version), 'Idempotency-Key': key }),
    listTransfers: (id: string) => m.get<BedTransferList>(`/admissions/${enc(id)}/transfers`),
    /** Stateless NEWS2 (adults only); the escalation responder comes from the clinic's configured levels. Nothing is stored. */
    evaluateNews2: (input: News2Request) => m.post<News2Result>('/news2/evaluations', input),
    listNursingForms: (o: ListOptions & { kind?: NursingFormKind; patientId?: string } = {}) => m.get<ClinicalRecordPage>('/nursing/form-records', o),
    createNursingForm: (input: NursingFormRecordRequest, key?: string) => m.create<ClinicalRecord>('/nursing/form-records', input, key),
    updateNursingForm: (id: string, input: ClinicalRecordUpdateRequest, version: number) => m.put<ClinicalRecord>(`/nursing/form-records/${enc(id)}`, input, version),
  };
}
