/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataSource switch for the inpatient screen (wards/beds board, admit, discharge, nursing notes, mark bed clean).
 *  - mode 'offline' (flag api.inpatient_acute OFF or runtime missing): the screen uses offlineDb exactly as before.
 *  - mode 'api': typed inpatient client. Reads may fall back to the offline copy ONLY with a visible banner; writes never fall back.
 *  Server-only extras (no offline store exists for them): bed transfer, NEWS2 evaluation, nursing form records (fluid balance, care plan).
 *  Bed controls (gate inpatient_bed_controls): probed once per load with GET /census (200 = ON, 403 FEATURE_NOT_ENABLED = OFF, anything else = unknown);
 *  a refusal seen later (plain discharge => ON, transfer => OFF) corrects it. ON => structured discharge + census sign-off; OFF => plain discharge, no transfer.
 */
import { useCallback, useEffect, useState } from 'react';
import type { Ward, Bed, InpatientAdmission, NursingNote } from '../types/index';
import { collectAll } from './apiCommon';
import {
  createInpatientApi, isFeatureNotEnabled, isStructuredDischargeRequired, type Admission, type NursingNote as ApiNote, type News2Request, type News2Result,
  type NursingFormKind, type ClinicalRecord, type Census, type StructuredDischargeRequest, type DischargeSummary,
} from './inpatientApi';
import { useModuleApi, useIdempotencyKeys, useApiLoad } from './dataSourceCommon';
import { getActiveFacility } from './activeFacility';

/** Tenant gate inpatient_bed_controls as seen by this screen; 'unknown' when it could not be determined (the screen then keeps both paths and reacts to refusals). */
export type BedControls = 'on' | 'off' | 'unknown';
export const BED_CONTROLS_GATE = 'inpatient_bed_controls';

export type InpatientApi = ReturnType<typeof createInpatientApi>;

export interface InpatientSnapshot {
  wards: Ward[]; beds: Bed[]; admissions: InpatientAdmission[];
  /** Server version of each admission (If-Match for a bed transfer). */
  admissionVersions?: Record<string, number>;
}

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
    admissionVersions: Object.fromEntries(admissions.map((a) => [a.id, a.version])),
  };
}

export interface AdmitForm { patientId: string; wardId: string; bedId: string; provisionalDiagnosis: string; admittedBy: string }
/** Vitals as entered (numbers) plus the NEWS2 inputs (AVPU letter, oxygen yes/no, pain score) and the score shown to the nurse. */
export interface NoteForm { nurseName: string; vitals: Record<string, number | string | boolean>; observation: string; interventions: string }
export interface FormRecordInput { kind: NursingFormKind; patientId: string; admissionId: string; answers: Record<string, unknown>; notes?: string | null }

export function useInpatientSource() {
  const api = useModuleApi('inpatient_acute', createInpatientApi);
  const keys = useIdempotencyKeys();
  const [tick, setTick] = useState(0);
  const reload = useCallback(() => setTick((n) => n + 1), []);
  const { data, loadError } = useApiLoad(api, api ? () => loadInpatientSnapshot(api) : null, tick);

  // Bed controls: the census read tells ON (200) from OFF (403 FEATURE_NOT_ENABLED). Needs a facility (active facility, else the wards' facility).
  const facilityId = getActiveFacility() || data?.wards.find((w) => w.facilityId)?.facilityId || null;
  const [probe, setProbe] = useState<{ controls: BedControls; census: Census | null }>({ controls: 'unknown', census: null });
  const [override, setOverride] = useState<BedControls | null>(null);
  useEffect(() => {
    if (!api || !facilityId) { setProbe({ controls: 'unknown', census: null }); return; }
    let live = true;
    api.getCensus(facilityId).then(
      // Only a real census body means ON (a proxy or stub answering 200 with something else proves nothing).
      (c) => { if (live) setProbe(c && typeof c.signed === 'boolean' && Array.isArray(c.wards) ? { controls: 'on', census: c } : { controls: 'unknown', census: null }); },
      (e) => { if (live) setProbe({ controls: isFeatureNotEnabled(e, BED_CONTROLS_GATE) ? 'off' : 'unknown', census: null }); },
    );
    return () => { live = false; };
  }, [api, facilityId, tick]);
  const bedControls: BedControls = api ? (override ?? probe.controls) : 'unknown';
  /** Learns the gate from a refusal: plain discharge refused => ON; a FEATURE_NOT_ENABLED for the bed-controls gate => OFF. Returns true when it changed the mode. */
  const learnFromRefusal = useCallback((e: unknown): boolean => {
    if (isStructuredDischargeRequired(e)) { setOverride('on'); return true; }
    if (isFeatureNotEnabled(e, BED_CONTROLS_GATE)) { setOverride('off'); return true; }
    return false;
  }, []);

  const admit = useCallback(async (f: AdmitForm): Promise<Admission> => {
    if (!api) throw new Error('The inpatient API is not enabled for this tenant.');
    const input = { patientId: f.patientId, bedId: f.bedId, wardId: f.wardId, provisionalDiagnosis: f.provisionalDiagnosis, admittedBy: f.admittedBy };
    const out = await api.admitPatient(input, keys.keyFor(input));
    keys.done(input); reload();
    return out;
  }, [api, keys, reload]);

  const discharge = useCallback(async (id: string, summary: string) => {
    if (!api) throw new Error('The inpatient API is not enabled for this tenant.');
    try {
      const out = await api.dischargePatient(id, { summary }); reload(); return out;
    } catch (e) { learnFromRefusal(e); throw e; }
  }, [api, reload, learnFromRefusal]);

  /** Signed structured discharge (gate ON, clinician). If-Match is the admission version; the same form reuses one Idempotency-Key until it succeeds. */
  const structuredDischarge = useCallback(async (id: string, input: Omit<StructuredDischargeRequest, 'signed'>) => {
    if (!api) throw new Error('The inpatient API is not enabled for this tenant.');
    const version = data?.admissionVersions?.[id];
    if (version === undefined) throw new Error('The admission version is not loaded; reload the ward and try again.');
    const body: StructuredDischargeRequest = { ...input, signed: true };
    const fp = { structuredDischarge: id, body };
    try {
      const out = await api.structuredDischarge(id, body, version, keys.keyFor(fp));
      keys.done(fp); reload();
      return out;
    } catch (e) { learnFromRefusal(e); throw e; }
  }, [api, data, keys, reload, learnFromRefusal]);

  const loadDischargeSummary = useCallback(async (id: string): Promise<DischargeSummary> => {
    if (!api) throw new Error('The inpatient API is not enabled for this tenant.');
    return api.getDischargeSummary(id);
  }, [api]);

  /** Census sign-off (gate ON): admissions are refused until the facility census is signed and current. */
  const signCensus = useCallback(async (reference: string): Promise<Census> => {
    if (!api) throw new Error('The inpatient API is not enabled for this tenant.');
    if (!facilityId) throw new Error('No facility is selected.');
    const input = { facilityId, reference };
    const out = await api.signCensus(input, keys.keyFor(input));
    keys.done(input); setProbe({ controls: 'on', census: out });
    return out;
  }, [api, facilityId, keys]);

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

  /** If-Match is the admission version from the last snapshot; the same (admission, bed, reason) reuses one Idempotency-Key until it succeeds. */
  const transfer = useCallback(async (admissionId: string, toBedId: string, reason: string) => {
    if (!api) throw new Error('The inpatient API is not enabled for this tenant.');
    const version = data?.admissionVersions?.[admissionId];
    if (version === undefined) throw new Error('The admission version is not loaded; reload the ward and try again.');
    const fp = { transfer: admissionId, toBedId, reason };
    try {
      const out = await api.transferAdmission(admissionId, { toBedId, reason }, version, keys.keyFor(fp));
      keys.done(fp); reload();
      return out;
    } catch (e) { learnFromRefusal(e); throw e; }
  }, [api, data, keys, reload, learnFromRefusal]);

  const evaluateNews2 = useCallback(async (input: News2Request): Promise<News2Result> => {
    if (!api) throw new Error('The inpatient API is not enabled for this tenant.');
    return api.evaluateNews2(input);
  }, [api]);

  /** Form records of one kind for the admission (reference = admission id), newest first. */
  const loadForms = useCallback(async (kind: NursingFormKind, patientId: string, admissionId: string): Promise<ClinicalRecord[]> => {
    if (!api) return [];
    const all = await collectAll((cursor) => api.listNursingForms({ kind, patientId, cursor, limit: 200 }));
    return all.filter((r) => r.reference === admissionId || (r.answers as { admissionId?: string } | undefined)?.admissionId === admissionId);
  }, [api]);

  const createForm = useCallback(async (f: FormRecordInput): Promise<ClinicalRecord> => {
    if (!api) throw new Error('The inpatient API is not enabled for this tenant.');
    const input = { kind: f.kind, patientId: f.patientId, reference: f.admissionId, answers: { ...f.answers, admissionId: f.admissionId }, notes: f.notes ?? null };
    const out = await api.createNursingForm(input, keys.keyFor(input));
    keys.done(input);
    return out;
  }, [api, keys]);

  const updateForm = useCallback(async (record: ClinicalRecord, answers: Record<string, unknown>, notes?: string | null): Promise<ClinicalRecord> => {
    if (!api) throw new Error('The inpatient API is not enabled for this tenant.');
    return api.updateNursingForm(record.id, { reference: record.reference ?? null, answers, notes: notes ?? record.notes ?? null }, record.version);
  }, [api]);

  return {
    mode: (api ? 'api' : 'offline') as 'api' | 'offline', api, snapshot: data, loadError, reload, tick, admit, discharge, markClean, addNote, loadNotes, transfer, evaluateNews2, loadForms, createForm, updateForm,
    bedControls, census: probe.census, facilityId, learnFromRefusal, structuredDischarge, loadDischargeSummary, signCensus,
  };
}
