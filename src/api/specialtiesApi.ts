/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the specialties module (/api/v1/specialties: pregnancy and HIV programme records).
 * NOT wired into any screen: components keep using the offline store until api.specialties is ON for the tenant (default OFF).
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type PregnancyRecord = S['PregnancyRecord'];
export type PregnancyRecordPage = S['PregnancyRecordPage'];
export type PregnancyRequest = S['PregnancyRequest'];
export type HivProgramRecord = S['HivProgramRecord'];
export type HivProgramRecordPage = S['HivProgramRecordPage'];
export type HivProgramRequest = S['HivProgramRequest'];

export type TbDotsRecord = components['schemas']['TbDotsRecord'];
export type TbDotsRecordPage = components['schemas']['TbDotsRecordPage'];
export type TbDotsRequest = components['schemas']['TbDotsRequest'];
/** adherencePct may be omitted: the server (TbDotsService) applies the tenant's configured default. The generated schema still marks it
 *  required, so the client widens it here rather than sending an invented clinical number. */
export type TbDotsCreateInput = Omit<TbDotsRequest, 'adherencePct'> & { adherencePct?: number };

export function createSpecialtiesApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/specialties');
  return {
    listPregnancyRecords: (o: ListOptions & { patientId?: string; status?: string } = {}) => m.get<PregnancyRecordPage>('/pregnancy-records', o),
    createPregnancyRecord: (input: PregnancyRequest, key?: string) => m.create<PregnancyRecord>('/pregnancy-records', input, key),
    getPregnancyRecord: (id: string) => m.get<PregnancyRecord>(`/pregnancy-records/${enc(id)}`),
    /** Sensitive programme data: the server restricts reads by role and audits access. */
    listHivProgramRecords: (o: ListOptions & { patientId?: string; status?: string } = {}) => m.get<HivProgramRecordPage>('/hiv-program-records', o),
    createHivProgramRecord: (input: HivProgramRequest, key?: string) => m.create<HivProgramRecord>('/hiv-program-records', input, key),
    listTbDotsRecords: (o: ListOptions & { patientId?: string; status?: string } = {}) => m.get<TbDotsRecordPage>('/tb-dots-records', o),
    createTbDotsRecord: (input: TbDotsCreateInput, key?: string) => m.create<TbDotsRecord>('/tb-dots-records', input, key),
    getTbDotsRecord: (id: string) => m.get<TbDotsRecord>(`/tb-dots-records/${enc(id)}`),
    getHivProgramRecord: (id: string) => m.get<HivProgramRecord>(`/hiv-program-records/${enc(id)}`),
  };
}
