/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Immunisation register + due calculation (module 43, flag api.immunisation_cold_chain), on the existing Java endpoints
 * (StdControllers.Immunisation):
 *  - GET  /schedule            the clinic's IMPORTED EPI schedule (422 when none has been imported; nothing is built in)
 *  - GET  /vaccinations        the vaccination register, filtered by subjectRef (= the patient id)
 *  - POST /vaccinations        record a dose (EpiStandard: vaccine from the schedule, dose 1-20, administeredOn not in the future)
 *  - POST /due-calculation     {dateOfBirth, asOf, subjectRef?, given?} -> {items: [{vaccine, dose, name, status, dueFrom, overdueFrom, givenOn}]}
 *                              status is GIVEN | UPCOMING | DUE | OVERDUE; with subjectRef the server also reads the register.
 */
import type { components } from './generated/opes-v1';
import { type Client, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type PhsRecord = S['PhsRecord'];
export type PhsRecordPage = S['PhsRecordPage'];

export interface EpiScheduleDose { vaccine: string; dose: number; name?: string }
export interface EpiSchedule { source?: string; version?: string; doses: EpiScheduleDose[] }
export interface VaccinationInput { subjectRef: string; facilityId?: string; data: { vaccine: string; dose: number; administeredOn: string; lotNumber?: string; site?: string; dateOfBirth?: string } }

export type DueStatus = 'GIVEN' | 'UPCOMING' | 'DUE' | 'OVERDUE';
export interface DueItem { vaccine: string; dose: number; name?: string | null; status: DueStatus | string; dueFrom?: string | null; overdueFrom?: string | null; givenOn?: string | null }
export interface DueRequest { dateOfBirth: string; asOf: string; subjectRef?: string; given?: Array<{ vaccine: string; dose: number; date: string }> }

export function createImmunisationApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/immunisation-cold-chain');
  return {
    schedule: () => m.get<EpiSchedule>('/schedule'),
    recordVaccination: (input: VaccinationInput, key: string) => m.create<{ id: string; status: string }>('/vaccinations', input, key),
    vaccinations: (subjectRef: string, cursor?: string) => m.get<PhsRecordPage>('/vaccinations', { subjectRef, cursor, limit: 100 }),
    due: (input: DueRequest) => m.post<{ standard?: string; items: DueItem[] }>('/due-calculation', input),
  };
}

/** A vaccination register record in display form (data fields as validated by EpiStandard). */
export interface VaccinationRow { id: string; vaccine: string; dose?: number; administeredOn?: string; lotNumber?: string; site?: string; recordedBy?: string }

export function toVaccinationRow(r: PhsRecord): VaccinationRow {
  const d = (r.data ?? {}) as Record<string, unknown>;
  return {
    id: r.id,
    vaccine: typeof d.vaccine === 'string' ? d.vaccine : r.code,
    dose: typeof d.dose === 'number' ? d.dose : undefined,
    administeredOn: typeof d.administeredOn === 'string' ? d.administeredOn : r.eventDate,
    lotNumber: typeof d.lotNumber === 'string' ? d.lotNumber : undefined,
    site: typeof d.site === 'string' ? d.site : undefined,
    recordedBy: r.createdBy,
  };
}
