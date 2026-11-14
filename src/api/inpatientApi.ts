/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the inpatient_acute module (/api/v1/inpatient-acute: wards, beds, admissions, nursing notes).
 * NOT wired into any screen: components keep using the offline store until api.inpatient_acute is ON for the tenant (default OFF).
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
  };
}
