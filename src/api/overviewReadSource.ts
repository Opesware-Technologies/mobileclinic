/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Read-only DataSource for the overview/report screens (PatientOverview, OutreachReports, FacilityOverview), D151-D153.
 *  - flag OFF (api.outpatient_clinical / api.inpatient_acute) or runtime not configured => null: the screens keep their offlineDb reads.
 *  - flag ON => typed client reads; a failed read => loadError (screen shows a banner and its offline copy). These screens write nothing.
 */
import type { Bed, ClinicalEncounter, FollowUpRecord, Ward } from '../types/index';
import { collectAll } from './apiCommon';
import { useApiLoad, useModuleApi } from './dataSourceCommon';
import { createOutpatientApi } from './outpatientApi';
import { createInpatientApi } from './inpatientApi';
import { toQueueItems, toUiEncounter, toUiFollowUp, type QueueItem } from './outpatientDataSource';

export interface OutpatientSnapshot { encounters: ClinicalEncounter[]; followUps: FollowUpRecord[]; queue: QueueItem[] }
export interface WardSnapshot { wards: Ward[]; beds: Bed[] }

/** Reload key when the patient changes (useApiLoad reloads on api/tick). */
const keyOf = (s?: string) => { let h = 0; for (const c of s ?? '') h = (Math.imul(h, 31) + c.charCodeAt(0)) | 0; return h; };

/** Outpatient reads; `patientId` narrows encounters (server filter) and follow-ups (client filter: the API has no patient filter). */
export function useOutpatientReads(patientId?: string): { mode: 'api' | 'offline'; data: OutpatientSnapshot | null; loadError: string | null } {
  const api = useModuleApi('outpatient_clinical', createOutpatientApi);
  const { data, loadError } = useApiLoad<OutpatientSnapshot>(api, api ? async () => {
    const [enc, fu, q] = await Promise.all([
      collectAll((cursor) => api.listPatientEncounters({ cursor, limit: 200, ...(patientId ? { patientId } : {}) })),
      collectAll((cursor) => api.listFollowUps({ cursor, limit: 200 })),
      collectAll((cursor) => api.listWaitingPreconsults({ cursor, limit: 200 })),
    ]);
    const followUps = fu.map(toUiFollowUp);
    const queue = toQueueItems(q);
    return {
      encounters: enc.map(toUiEncounter),
      followUps: patientId ? followUps.filter((f) => f.patientId === patientId) : followUps,
      queue: patientId ? queue.filter((p) => p.patientId === patientId) : queue,
    };
  } : null, keyOf(patientId));
  return { mode: api ? 'api' : 'offline', data, loadError };
}

/** Ward + bed board reads from the inpatient module. */
export function useWardReads(): { mode: 'api' | 'offline'; data: WardSnapshot | null; loadError: string | null } {
  const api = useModuleApi('inpatient_acute', createInpatientApi);
  const { data, loadError } = useApiLoad<WardSnapshot>(api, api ? async () => {
    const [w, b] = await Promise.all([
      collectAll((cursor) => api.listWards({ cursor, limit: 200 })),
      collectAll((cursor) => api.listBeds({ cursor, limit: 500 })),
    ]);
    return {
      wards: w.map((x) => ({ id: x.id, name: x.name, category: x.category, capacity: x.capacity, facilityId: x.facilityId ?? '' })),
      beds: b.map((x) => ({ id: x.id, wardId: x.wardId, label: x.label, status: x.status, currentAdmissionId: x.currentAdmissionId ?? undefined })),
    };
  } : null, 0);
  return { mode: api ? 'api' : 'offline', data, loadError };
}
