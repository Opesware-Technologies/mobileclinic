/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataSource switch for the outpatient screens (triage / pre-consult queue, encounter recording, follow-ups).
 *  - mode 'offline' (default: flag api.outpatient_clinical OFF or runtime not configured): the screens keep using offlineDb unchanged.
 *  - mode 'api' (flag ON): reads and writes go through the typed outpatient client.
 * Reads may show the offline copy with a visible banner when the API fails; WRITES NEVER fall back to the offline engine.
 * Creates reuse the Idempotency-Key while the same form is retried. Server-owned values (triage acuity/score, encounter id,
 * follow-up id, closed visits) are never recomputed here. Patient identity still comes from the screen's patient list (patients slice).
 */
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import type { ClinicalEncounter, FollowUpRecord, FollowUpStatus, PreconsultRecord, Patient, VitalSigns } from '../types/index';
import { useApiFlag } from './apiFlags';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from './apiRuntime';
import { collectAll, toProblemInfo, newIdempotencyKey } from './apiCommon';
import {
  createOutpatientApi, type Encounter as ApiEncounter, type EncounterRequest, type FollowUp as ApiFollowUp,
  type QueueEntry, type TriageObservations, type TriageOutcome, type TriageRequest,
} from './outpatientApi';

export type OutpatientApi = ReturnType<typeof createOutpatientApi>;
export type QueueItem = PreconsultRecord & { patient?: Patient; vitals?: VitalSigns };

/** Typed client when api.outpatient_clinical is ON for the tenant, else null (offline path). */
export function useOutpatientApi(): OutpatientApi | null {
  const flagOn = useApiFlag('outpatient_clinical');
  const [version, setVersion] = useState(getApiRuntimeVersion());
  useEffect(() => subscribeApiRuntime(() => setVersion(getApiRuntimeVersion())), []);
  return useMemo<OutpatientApi | null>(() => {
    const rt = getApiRuntime();
    return flagOn && rt ? createOutpatientApi(rt.client) : null;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [flagOn, version]);
}

/** Same payload => same key (a retry after an error cannot duplicate); a changed payload gets a fresh key. */
function useIdempotency() {
  const pending = useRef<{ fp: string; key: string } | null>(null);
  const keyFor = useCallback((payload: unknown) => {
    const fp = JSON.stringify(payload);
    if (!pending.current || pending.current.fp !== fp) pending.current = { fp, key: newIdempotencyKey() };
    return pending.current.key;
  }, []);
  const done = useCallback(() => { pending.current = null; }, []);
  return { keyFor, done };
}

const nn = <T,>(v: T | null | undefined): T | undefined => (v === null || v === undefined ? undefined : v);

function toUiVitals(v: object | null | undefined): VitalSigns | undefined {
  if (!v) return undefined;
  const out: Record<string, number> = {};
  for (const [k, val] of Object.entries(v)) if (typeof val === 'number') out[k] = val;
  return out as VitalSigns;
}

/** Only recorded values are sent; absent stays absent (nothing is invented). */
export function toApiVitals(v: VitalSigns | undefined | null): Record<string, number> | null {
  if (!v) return null;
  const out: Record<string, number> = {};
  for (const [k, val] of Object.entries(v)) if (typeof val === 'number' && Number.isFinite(val)) out[k] = val;
  return Object.keys(out).length ? out : null;
}

export function toQueueItems(entries: QueueEntry[]): QueueItem[] {
  return entries.map((e) => ({
    id: e.preconsult.id,
    patientId: e.preconsult.patientId,
    patientName: e.preconsult.patientName,
    clinicNumber: e.preconsult.clinicNumber,
    reasonForVisit: e.preconsult.reasonForVisit,
    symptoms: e.preconsult.symptoms,
    symptomNotes: nn(e.preconsult.symptomNotes),
    durationValue: e.preconsult.durationValue ?? 0,
    durationUnit: e.preconsult.durationUnit ?? 'days',
    tookPriorMedication: e.preconsult.tookPriorMedication ?? false,
    priorMedicationDetails: nn(e.preconsult.priorMedicationDetails),
    painScore: e.preconsult.painScore ?? 0,
    triageAcuity: e.preconsult.triageAcuity,
    createdAt: e.preconsult.createdAt,
    vitals: toUiVitals(e.latestVitals?.vitals),
  }));
}

export function toUiEncounter(e: ApiEncounter): ClinicalEncounter {
  return {
    id: e.id,
    patientId: e.patientId,
    patientName: e.patientName,
    clinicNumber: e.clinicNumber,
    preconsultId: nn(e.preconsultId),
    clinicianName: e.clinicianName,
    clinicianRole: e.clinicianRole,
    date: e.date,
    chiefComplaint: e.chiefComplaint,
    examinationNotes: e.examinationNotes,
    primaryDiagnosis: e.primaryDiagnosis,
    secondaryDiagnosis: nn(e.secondaryDiagnosis),
    vitals: toUiVitals(e.vitals) ?? {},
    labTests: (e.labTests ?? []).map((l, i) => ({ id: `${e.id}-lab-${i}`, testName: l.testName, result: l.result, conductedAt: l.conductedAt, notes: nn(l.notes) })),
    prescriptions: e.prescriptions ?? [],
    followUpRequired: e.followUpRequired,
    followUpDate: nn(e.followUpDate),
    followUpReason: nn(e.followUpReason),
    encounterNotes: nn(e.encounterNotes),
  } as ClinicalEncounter;
}

export function toUiFollowUp(f: ApiFollowUp): FollowUpRecord {
  return {
    id: f.id,
    patientId: f.patientId,
    patientName: f.patientName,
    patientPhone: f.patientPhone,
    encounterId: f.encounterId ?? '',
    dueDate: f.dueDate,
    reason: f.reason,
    assignedStaff: f.assignedStaff,
    status: f.status,
    contactNotes: (f.notes ?? []).map((n) => `${(n.notedAt ?? '').slice(0, 10)}${n.notedBy ? ` ${n.notedBy}` : ''}: ${n.text ?? ''}`),
    lastContactedAt: nn(f.lastContactedAt),
  };
}

// ---------- triage / pre-consult queue ----------
export interface TriageForm {
  patientId: string;
  reasonForVisit: string;
  symptoms: string[];
  symptomNotes?: string;
  durationValue: number;
  durationUnit: 'hours' | 'days' | 'weeks' | 'months';
  tookPriorMedication: boolean;
  priorMedicationDetails?: string;
  painScore: number;
  vitals?: VitalSigns;
  /** NEWS2 inputs the nurse recorded (ACVPU, supplemental oxygen). Absent = not recorded, never assumed. */
  observations?: TriageObservationsForm;
}

export type Consciousness = 'A' | 'C' | 'V' | 'P' | 'U';
export interface TriageObservationsForm {
  consciousness?: Consciousness | null;
  onSupplementalO2?: boolean | null;
}

/** Only recorded observations are sent; nothing recorded => the block is omitted. */
export function toApiObservations(o: TriageObservationsForm | undefined): TriageObservations | undefined {
  if (!o) return undefined;
  const out: TriageObservations = {};
  if (o.consciousness) out.consciousness = o.consciousness;
  if (typeof o.onSupplementalO2 === 'boolean') out.onSupplementalO2 = o.onSupplementalO2;
  return Object.keys(out).length ? out : undefined;
}

export function toTriageRequest(f: TriageForm): TriageRequest {
  const observations = toApiObservations(f.observations);
  return {
    ...(observations ? { observations } : {}),
    patientId: f.patientId,
    reasonForVisit: f.reasonForVisit,
    symptoms: f.symptoms,
    symptomNotes: f.symptomNotes ?? null,
    durationValue: f.durationValue,
    durationUnit: f.durationUnit,
    tookPriorMedication: f.tookPriorMedication,
    priorMedicationDetails: f.priorMedicationDetails ?? null,
    painScore: f.painScore,
    vitals: toApiVitals(f.vitals),
  };
}

/**
 * Which server route records the triage: 'clinician' = POST /preconsults (clinician only), 'nursing' = POST /nursing/preconsults
 * (triage_nurse or clinician; needs the tenant gate consultation_record_controls).
 */
export type TriageRoute = 'clinician' | 'nursing';

export interface TriageQueueSource {
  mode: 'offline' | 'api';
  /** API queue (empty while loading); null = the caller uses the offline queue (flag OFF or the read failed). */
  queue: QueueItem[] | null;
  /** True while the first API read is in flight (the empty queue is not "nobody waiting" yet). */
  loading: boolean;
  loadError: string | null;
  api: OutpatientApi | null;
  /** Rejects with the server problem; the caller MUST show it. Acuity, score and NEWS2 come back from the server. */
  recordTriage: (form: TriageForm, opts?: { route?: TriageRoute }) => Promise<TriageOutcome>;
  reload: () => void;
}

export function useTriageQueueSource(): TriageQueueSource {
  const api = useOutpatientApi();
  const [queue, setQueue] = useState<QueueItem[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [tick, setTick] = useState(0);
  const idem = useIdempotency();

  useEffect(() => {
    if (!api) { setQueue(null); setLoadError(null); return; }
    let live = true;
    collectAll((cursor) => api.listWaitingPreconsults({ cursor, limit: 200 })).then(
      (items) => { if (live) { setQueue(toQueueItems(items)); setLoadError(null); } },
      (e) => { if (live) { setQueue(null); setLoadError(toProblemInfo(e).message); } },
    );
    return () => { live = false; };
  }, [api, tick]);

  const reload = useCallback(() => setTick((n) => n + 1), []);
  const recordTriage = useCallback(async (form: TriageForm, opts?: { route?: TriageRoute }) => {
    if (!api) throw new Error('The outpatient API is not enabled for this tenant.');
    const input = toTriageRequest(form);
    const key = idem.keyFor(input);
    const out = opts?.route === 'nursing' ? await api.recordNursingTriage(input, key) : await api.recordTriage(input, key);
    idem.done();
    setTick((n) => n + 1);
    return out;
  }, [api, idem]);

  const loading = !!api && !loadError && queue === null;
  const shown = loading ? [] : queue;
  return { mode: api ? 'api' : 'offline', queue: shown, loading, loadError, api, recordTriage, reload };
}

// ---------- encounter recording ----------
export interface EncounterSink {
  mode: 'offline' | 'api';
  api: OutpatientApi | null;
  /** Rejects with the server problem; the caller MUST show it. Prescriptions, lab tests and follow-up travel in the one request. */
  recordEncounter: (req: EncounterRequest) => Promise<{ encounter: ClinicalEncounter; followUpId: string | null; closedVisits: number }>;
}

export function useEncounterSink(): EncounterSink {
  const api = useOutpatientApi();
  const idem = useIdempotency();
  const recordEncounter = useCallback(async (req: EncounterRequest) => {
    if (!api) throw new Error('The outpatient API is not enabled for this tenant.');
    const r = await api.recordEncounter(req, idem.keyFor(req));
    idem.done();
    return { encounter: toUiEncounter(r.encounter), followUpId: r.followUp?.id ?? null, closedVisits: r.closedVisits };
  }, [api, idem]);
  return { mode: api ? 'api' : 'offline', api, recordEncounter };
}

// ---------- follow-ups ----------
export interface FollowUpSource {
  mode: 'offline' | 'api';
  followUps: FollowUpRecord[] | null;
  loadError: string | null;
  api: OutpatientApi | null;
  /** Rejects with the server problem; the caller MUST show it. */
  updateStatus: (id: string, status: FollowUpStatus, note?: string) => Promise<void>;
  reload: () => void;
}

export function useFollowUpSource(): FollowUpSource {
  const api = useOutpatientApi();
  const [items, setItems] = useState<FollowUpRecord[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [tick, setTick] = useState(0);

  useEffect(() => {
    if (!api) { setItems(null); setLoadError(null); return; }
    let live = true;
    collectAll((cursor) => api.listFollowUps({ cursor, limit: 200 })).then(
      (list) => { if (live) { setItems(list.map(toUiFollowUp)); setLoadError(null); } },
      (e) => { if (live) { setItems(null); setLoadError(toProblemInfo(e).message); } },
    );
    return () => { live = false; };
  }, [api, tick]);

  const reload = useCallback(() => setTick((n) => n + 1), []);
  const updateStatus = useCallback(async (id: string, status: FollowUpStatus, note?: string) => {
    if (!api) throw new Error('The outpatient API is not enabled for this tenant.');
    await api.updateFollowUpStatus(id, { status, note: note ?? null });
    setTick((n) => n + 1);
  }, [api]);

  const shown = api && !loadError && items === null ? [] : items;
  return { mode: api ? 'api' : 'offline', followUps: shown, loadError, api, updateStatus, reload };
}

// ---------- NEWS2 (Royal College of Physicians, 2017) ----------
export type News2Parameter = 'respiratoryRate' | 'spO2Percent' | 'supplementalO2' | 'temperatureC' | 'systolicBp' | 'heartRate' | 'consciousness';
export type News2Risk = 'low' | 'low_medium' | 'medium' | 'high';
export interface News2Input {
  respiratoryRate?: number | null;
  spO2Percent?: number | null;
  onSupplementalO2?: boolean | null;
  temperatureC?: number | null;
  systolicBp?: number | null;
  heartRate?: number | null;
  consciousness?: Consciousness | null;
}
export interface News2Result {
  /** Sum of the parameters that were recorded (the full NEWS2 only when `complete`). */
  score: number;
  /** All seven parameters recorded: only then is `score` a NEWS2 score and `risk` set. */
  complete: boolean;
  missing: News2Parameter[];
  /** Parameters scoring 3 (a single red score). */
  redParameters: News2Parameter[];
  parts: Partial<Record<News2Parameter, number>>;
  risk: News2Risk | null;
}

const isNum = (v: number | null | undefined): v is number => typeof v === 'number' && Number.isFinite(v);

/**
 * NEWS2 with SpO2 scale 1 (RCP 2017 thresholds). Pure: nothing is assumed for a parameter that was not recorded.
 * Risk: 0-4 low (any single 3 => low-medium), 5-6 medium, 7+ high.
 */
export function computeNews2(v: News2Input): News2Result {
  const parts: Partial<Record<News2Parameter, number>> = {};
  if (isNum(v.respiratoryRate)) { const r = v.respiratoryRate; parts.respiratoryRate = r <= 8 ? 3 : r <= 11 ? 1 : r <= 20 ? 0 : r <= 24 ? 2 : 3; }
  if (isNum(v.spO2Percent)) { const s = v.spO2Percent; parts.spO2Percent = s <= 91 ? 3 : s <= 93 ? 2 : s <= 95 ? 1 : 0; }
  if (typeof v.onSupplementalO2 === 'boolean') parts.supplementalO2 = v.onSupplementalO2 ? 2 : 0;
  if (isNum(v.temperatureC)) { const t = v.temperatureC; parts.temperatureC = t <= 35.0 ? 3 : t <= 36.0 ? 1 : t <= 38.0 ? 0 : t <= 39.0 ? 1 : 2; }
  if (isNum(v.systolicBp)) { const b = v.systolicBp; parts.systolicBp = b <= 90 ? 3 : b <= 100 ? 2 : b <= 110 ? 1 : b <= 219 ? 0 : 3; }
  if (isNum(v.heartRate)) { const h = v.heartRate; parts.heartRate = h <= 40 ? 3 : h <= 50 ? 1 : h <= 90 ? 0 : h <= 110 ? 1 : h <= 130 ? 2 : 3; }
  if (v.consciousness) parts.consciousness = v.consciousness === 'A' ? 0 : 3;
  const all: News2Parameter[] = ['respiratoryRate', 'spO2Percent', 'supplementalO2', 'temperatureC', 'systolicBp', 'heartRate', 'consciousness'];
  const missing = all.filter((k) => parts[k] === undefined);
  const score = Object.values(parts).reduce<number>((a, b) => a + (b ?? 0), 0);
  const redParameters = all.filter((k) => parts[k] === 3);
  const complete = missing.length === 0;
  const risk: News2Risk | null = !complete ? null : score >= 7 ? 'high' : score >= 5 ? 'medium' : redParameters.length > 0 ? 'low_medium' : 'low';
  return { score, complete, missing, redParameters, parts, risk };
}
