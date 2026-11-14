/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataSource switch for the inpatient screen (wards/beds board, admit, discharge, nursing notes, mark bed clean).
 *  - mode 'offline' (flag api.inpatient_acute OFF or runtime missing): the screen uses offlineDb exactly as before.
 *  - mode 'api': typed inpatient client. Reads may fall back to the offline copy ONLY with a visible banner; writes never fall back.
 */
import { useCallback, useState } from 'react';
import type { Ward, Bed, InpatientAdmission, NursingNote } from '../types/index';
import { collectAll } from './apiCommon';
import { createInpatientApi, type Admission, type NursingNote as ApiNote } from './inpatientApi';
import { useModuleApi, useIdempotencyKeys, useApiLoad } from './dataSourceCommon';

export type InpatientApi = ReturnType<typeof createInpatientApi>;

export interface InpatientSnapshot { wards: Ward[]; beds: Bed[]; admissions: InpatientAdmission[] }

export function toUiAdmission(a: Admission): InpatientAdmission {
  return {
    id: a.id, patientId: a.patientId, patientName: a.patientName ?? '', wardId: a.wardId, bedId: a.bedId,
    admittedAt: a.admittedAt ?? '', admittedBy: a.admittedBy ?? '', provisionalDiagnosis: a.provisionalDiagnosis,
    status: a.status, dischargeDate: a.dischargedAt ?? undefined, summary: a.summary ?? undefined,
  };
}

export function toUiNote(n: ApiNote): NursingNote {
  return { id: n.id, admissionId: n.admissionId, timestamp: n.notedAt, nurseName: n.nurseName ?? '', vitals: (n.vitals ?? undefined) as NursingNote['vitals'], observation: n.observation, interventions: n.interventions ?? '' };
}

export async function loadInpatientSnapshot(api: InpatientApi): Promise<InpatientSnapshot> {
  const [wards, beds, admissions] = await Promise.all([
    collectAll((cursor) => api.listWards({ cursor, limit: 200 })),
    collectAll((cursor) => api.listBeds({ cursor, limit: 200 })),
    collectAll((cursor) => api.listAdmissions({ cursor, limit: 200 })),
  ]);
  return {
    wards: wards.map((w) => ({ id: w.id, name: w.name, category: w.category, capacity: w.capacity, facilityId: w.facilityId ?? '' })),
    beds: beds.map((b) => ({ id: b.id, wardId: b.wardId, label: b.label, status: b.status, currentAdmissionId: b.currentAdmissionId ?? undefined })),
    admissions: admissions.map(toUiAdmission),
  };
}

export interface AdmitForm { patientId: string; wardId: string; bedId: string; provisionalDiagnosis: string; admittedBy: string }
export interface NoteForm { nurseName: string; vitals: Record<string, number>; observation: string; interventions: string }

export function useInpatientSource() {
  const api = useModuleApi('inpatient_acute', createInpatientApi);
  const keys = useIdempotencyKeys();
  const [tick, setTick] = useState(0);
  const reload = useCallback(() => setTick((n) => n + 1), []);
  const { data, loadError } = useApiLoad(api, api ? () => loadInpatientSnapshot(api) : null, tick);

  const admit = useCallback(async (f: AdmitForm): Promise<Admission> => {
    if (!api) throw new Error('The inpatient API is not enabled for this tenant.');
    const input = { patientId: f.patientId, bedId: f.bedId, wardId: f.wardId, provisionalDiagnosis: f.provisionalDiagnosis, admittedBy: f.admittedBy };
    const out = await api.admitPatient(input, keys.keyFor(input));
    keys.done(input); reload();
    return out;
  }, [api, keys, reload]);

  const discharge = useCallback(async (id: string, summary: string) => {
    if (!api) throw new Error('The inpatient API is not enabled for this tenant.');
    const out = await api.dischargePatient(id, { summary }); reload(); return out;
  }, [api, reload]);

  const markClean = useCallback(async (bedId: string) => {
    if (!api) throw new Error('The inpatient API is not enabled for this tenant.');
    const out = await api.markBedClean(bedId); reload(); return out;
  }, [api, reload]);

  const addNote = useCallback(async (admissionId: string, f: NoteForm) => {
    if (!api) throw new Error('The inpatient API is not enabled for this tenant.');
    const out = await api.addNursingNote(admissionId, { nurseName: f.nurseName, vitals: f.vitals, observation: f.observation, interventions: f.interventions || null });
    reload(); return out;
  }, [api, reload]);

  const loadNotes = useCallback(async (admissionId: string): Promise<NursingNote[]> => {
    if (!api) return [];
    return (await collectAll((cursor) => api.listNursingNotes(admissionId, { cursor, limit: 200 }))).map(toUiNote);
  }, [api]);

  return { mode: (api ? 'api' : 'offline') as 'api' | 'offline', api, snapshot: data, loadError, reload, tick, admit, discharge, markClean, addNote, loadNotes };
}
