/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * One typed client for the PATIENT-BOUND clinical form modules (D800-D819): consent, clinician inbox, anatomic pathology, procedure
 * diagnostics, blood bank, emergency department, theatre, neonatal, dental, ophthalmology, ENT, oncology, nephrology, cardiology,
 * neurology, behavioural health, rehabilitation. The backend has four wire shapes with the same idea (patient + facility bound record with a
 * form kind and free JSON `answers` that the server checks for shape only):
 *   'clinical'  : kind / answers / reference / notes, PUT with If-Match, POST /transition {to, outcome} (theatre cases, ED visits);
 *   'specialty' : formType / answers / notes (+ regimenId for oncology), PUT with If-Match, activity or record-counts report;
 *   'staged'    : formType / stage / answers / signatories, PUT with If-Match, POST /advance {toStage}, /summary (+ /withdraw for consent);
 *   'inbox'     : clinician task (type, priority, assignee, EN/FR summary), POST /sign with If-Match, /summary.
 * The module list, kinds, status lists, outcomes and report endpoints are generated from openapi/opes-v1.json
 * (clinicalModules.generated.ts, scripts/generate-clinical-modules.py) and a test re-derives them. Rules: the client never invents a status,
 * outcome or figure; creates take an Idempotency-Key; edits and steps send the version the user saw (If-Match); there is no offline path.
 */
import { type Client, enc, newIdempotencyKey, qs } from './apiCommon';
import type { ApiModule } from './opesClient';
import {
  CLINICAL_REGIMEN_WRITE_ROLES, GENERATED_CLINICAL_MODULES,
  type GeneratedClinicalCollection, type GeneratedClinicalModule, type GeneratedClinicalReport,
} from './clinicalModules.generated';

export type ClinicalCollectionDef = GeneratedClinicalCollection;
export interface ClinicalModuleDef extends Omit<GeneratedClinicalModule, 'module'> { module: ApiModule }

export const CLINICAL_MODULES: ClinicalModuleDef[] = GENERATED_CLINICAL_MODULES.map((m) => ({ ...m, module: m.module as ApiModule }));
export const getClinicalModule = (module: string): ClinicalModuleDef | undefined => CLINICAL_MODULES.find((m) => m.module === module);

/** Roles mirror the server (placeholder roles D37, copied into the generated registry): the UI hides what the server would refuse. */
export const canReadCollection = (role: string, c: ClinicalCollectionDef) => c.read.includes(role);
export const canWriteCollection = (role: string, c: ClinicalCollectionDef) => c.write.includes(role);
export const canStepCollection = (role: string, c: ClinicalCollectionDef) => c.stepRoles.includes(role);
export const canWriteRegimens = (role: string) => CLINICAL_REGIMEN_WRITE_ROLES.includes(role);
export const canReadClinical = (role: string, def: ClinicalModuleDef) => def.collections.some((c) => canReadCollection(role, c));

export const humanise = (code: string) => code.replace(/[_-]+/g, ' ').replace(/^./, (c) => c.toUpperCase());

export interface Signatory { role: string; name: string }
export interface ClinicalRow {
  id: string;
  kind: string;
  /** record status (clinical / inbox) or stage (staged); null when the form has no flow */
  status: string | null;
  outcome?: string | null;
  outcomeAt?: string | null;
  reference?: string | null;
  patientId: string | null;
  facilityId: string | null;
  linkedPatientId?: string | null;
  regimenId?: string | null;
  formVersion?: string | null;
  answers: Record<string, unknown>;
  notes: string | null;
  version: number;
  updatedAt?: string;
  signatories: Signatory[];
  signedAt?: string | null;
  signedBy?: string | null;
  withdrawnAt?: string | null;
  withdrawnBy?: string | null;
  /** inbox only */
  inbox?: { priority: string; assignedClinician: string; summaryEn: string; summaryFr: string; taskCode?: string | null };
}
export interface ClinicalRowPage { items: ClinicalRow[]; nextCursor?: string | null }

export interface ClinicalCreate {
  kind: string;
  patientId?: string;
  facilityId?: string;
  linkedPatientId?: string;
  reference?: string;
  formVersion?: string;
  regimenId?: string;
  notes?: string;
  answers: Record<string, unknown>;
}
export interface ClinicalEdit { reference?: string; regimenId?: string; notes?: string; answers: Record<string, unknown> }
export interface InboxCreate { patientId: string; taskType: string; priority: string; assignedClinician: string; taskCode?: string; summaryEn: string; summaryFr: string }
export interface StepExtra { outcome?: string; signatories?: Signatory[] }

export interface ReportRow { kind: string; status?: string; count: number }
export interface ReportResult { rows: ReportRow[]; distinctPatients?: number | null }

export interface Regimen { id: string; name: string; description: string | null; active: boolean; version: number; updatedAt?: string }
export interface RegimenPage { items: Regimen[]; nextCursor?: string | null }
export interface RegimenInput { name: string; description?: string; active: boolean }

type Raw = Record<string, any>;

function normRow(r: Raw): ClinicalRow {
  const inbox = r.taskType !== undefined && r.summaryEn !== undefined;
  return {
    id: r.id,
    kind: r.kind ?? r.formType ?? r.taskType,
    status: r.status ?? r.stage ?? null,
    outcome: r.outcome ?? null, outcomeAt: r.outcomeAt ?? null, reference: r.reference ?? null,
    patientId: r.patientId ?? null, facilityId: r.facilityId ?? null, linkedPatientId: r.linkedPatientId ?? null, regimenId: r.regimenId ?? null,
    formVersion: r.formVersion ?? null,
    answers: (r.answers ?? {}) as Record<string, unknown>, notes: r.notes ?? null, version: r.version,
    updatedAt: r.updatedAt ?? r.recordedAt ?? r.createdAt,
    signatories: Array.isArray(r.signatories) ? r.signatories : [],
    signedAt: r.signedAt ?? null, signedBy: r.signedBy ?? null, withdrawnAt: r.withdrawnAt ?? null, withdrawnBy: r.withdrawnBy ?? null,
    inbox: inbox ? { priority: r.priority, assignedClinician: r.assignedClinician, summaryEn: r.summaryEn, summaryFr: r.summaryFr, taskCode: r.taskCode ?? null } : undefined,
  };
}

const isoDay = (d: string) => `${d}T00:00:00Z`;
function nextDay(d: string): string {
  const t = new Date(`${d}T00:00:00Z`);
  t.setUTCDate(t.getUTCDate() + 1);
  return t.toISOString().slice(0, 10);
}

export function createClinicalApi(client: Client, def: ClinicalModuleDef) {
  const call = client.call;
  const coll = (id: string): ClinicalCollectionDef => {
    const c = def.collections.find((x) => x.id === id);
    if (!c) throw new Error(`unknown collection ${id}`);
    return c;
  };

  return {
    def,

    list: async (cid: string, o: { patientId?: string; kind?: string; status?: string; cursor?: string; limit?: number } = {}): Promise<ClinicalRowPage> => {
      const c = coll(cid);
      const q: Record<string, string | number | undefined> = { patientId: o.patientId, cursor: o.cursor, limit: o.limit };
      if (c.kindParam) q[c.kindParam] = o.kind;
      if (c.statusParam) q[c.statusParam] = o.status;
      const p = await call<{ items: Raw[]; nextCursor?: string | null }>('GET', `${c.path}${qs(q)}`);
      return { items: (p.items ?? []).map(normRow), nextCursor: p.nextCursor ?? null };
    },

    /** The Idempotency-Key is REQUIRED by the server: pass the same key when the same input is retried. */
    create: async (cid: string, input: ClinicalCreate, key: string = newIdempotencyKey()): Promise<ClinicalRow> => {
      const c = coll(cid);
      const base: Raw = {
        patientId: input.patientId || null, facilityId: input.patientId ? null : input.facilityId || null,
        notes: input.notes || null, answers: input.answers,
      };
      let body: Raw;
      if (c.shape === 'clinical') {
        body = { kind: input.kind, ...base, reference: input.reference || null, ...(c.linkedPatient ? { linkedPatientId: input.linkedPatientId || null } : {}) };
      } else if (c.shape === 'staged') {
        body = { formType: input.kind, ...base, ...(c.formVersion ? { formVersion: input.formVersion || null } : {}) };
      } else {
        body = { formType: input.kind, ...base, ...(c.regimenLink ? { regimenId: input.regimenId || null } : {}) };
      }
      return normRow(await call<Raw>('POST', c.path, body, { 'Idempotency-Key': key }));
    },

    createInboxTask: async (input: InboxCreate, key: string = newIdempotencyKey()): Promise<ClinicalRow> => {
      const c = coll('tasks');
      return normRow(await call<Raw>('POST', c.path, { ...input, taskCode: input.taskCode || null }, { 'Idempotency-Key': key }));
    },

    /** Optimistic concurrency: the version the user saw goes in If-Match; a 412 means someone else changed the record. */
    update: async (cid: string, row: ClinicalRow, edit: ClinicalEdit): Promise<ClinicalRow> => {
      const c = coll(cid);
      let body: Raw;
      if (c.shape === 'clinical') body = { reference: edit.reference || null, answers: edit.answers, notes: edit.notes || null };
      else if (c.shape === 'staged') body = { answers: edit.answers, notes: edit.notes || null };
      else body = { notes: edit.notes || null, answers: edit.answers, ...(c.regimenLink ? { regimenId: edit.regimenId || null } : {}) };
      return normRow(await call<Raw>('PUT', `${c.path}/${enc(row.id)}`, body, { 'If-Match': String(row.version) }));
    },

    /** Moves a record one step: transition (clinical), advance (staged) or sign (inbox). The server decides; a refusal is shown. */
    step: async (cid: string, row: ClinicalRow, to: string, extra: StepExtra = {}): Promise<ClinicalRow> => {
      const c = coll(cid);
      const headers = { 'If-Match': String(row.version) };
      const url = `${c.path}/${enc(row.id)}`;
      if (c.step === 'transition') return normRow(await call<Raw>('POST', `${url}/transition`, { to, ...(extra.outcome ? { outcome: extra.outcome } : {}) }, headers));
      if (c.step === 'advance') return normRow(await call<Raw>('POST', `${url}/advance`, { toStage: to, ...(extra.signatories?.length ? { signatories: extra.signatories } : {}) }, headers));
      if (c.step === 'sign') return normRow(await call<Raw>('POST', `${url}/sign`, undefined, headers));
      throw new Error('This collection has no status flow.');
    },

    /** Consent only: withdraws a signed record (kept, with actor and time). */
    withdraw: async (cid: string, row: ClinicalRow, reason?: string): Promise<ClinicalRow> => {
      const c = coll(cid);
      return normRow(await call<Raw>('POST', `${c.path}/${enc(row.id)}/withdraw`, { reason: reason || null }, { 'If-Match': String(row.version) }));
    },

    /** The server's own counts. Dates are inclusive UI days; a date-time report gets a half-open [from, to + 1 day) range. */
    report: async (range?: { from: string; to: string }): Promise<ReportResult> => {
      const r = def.report;
      if (!r) return { rows: [] };
      let q: Record<string, string | undefined> = {};
      if (r.kind !== 'summary' && range) q = r.dates === 'date-time' ? { from: isoDay(range.from), to: isoDay(nextDay(range.to)) } : { from: range.from, to: range.to };
      const b = await call<Raw>('GET', `${r.path}${qs(q)}`);
      if (r.kind === 'activity') return { rows: (b.byFormType ?? []).map((i: Raw) => ({ kind: i.formType, count: i.count })), distinctPatients: b.distinctPatients ?? null };
      if (r.kind === 'record-counts') return { rows: (b.items ?? []).map((i: Raw) => ({ kind: i.formType, count: i.count })) };
      return { rows: (b.counts ?? []).map((i: Raw) => ({ kind: i.formType ?? i.taskType, status: i.stage ?? i.status ?? undefined, count: i.count })) };
    },

    // ---- oncology regimen catalogue (the clinic's own list; EMPTY by default; nothing is computed from it)
    listRegimens: async (o: { active?: boolean; cursor?: string; limit?: number } = {}): Promise<RegimenPage> => {
      if (!def.regimens) return { items: [], nextCursor: null };
      const p = await call<{ items: Regimen[]; nextCursor?: string | null }>('GET', `${def.regimens}${qs({ active: o.active, cursor: o.cursor, limit: o.limit })}`);
      return { items: p.items ?? [], nextCursor: p.nextCursor ?? null };
    },
    createRegimen: async (input: RegimenInput, key: string = newIdempotencyKey()): Promise<Regimen> =>
      call<Regimen>('POST', def.regimens!, { name: input.name, description: input.description || null, active: input.active }, { 'Idempotency-Key': key }),
    updateRegimen: async (row: Regimen, input: RegimenInput): Promise<Regimen> =>
      call<Regimen>('PUT', `${def.regimens}/${enc(row.id)}`, { name: input.name, description: input.description || null, active: input.active }, { 'If-Match': String(row.version) }),
  };
}
export type ClinicalApi = ReturnType<typeof createClinicalApi>;

/**
 * The step button for a record: ONLY the next state of the server's own flow (generated from the contract), never a skip or a reversal.
 * clinical: next status; staged: next stage (none once withdrawn); inbox: `signed` while pending or escalated. A record without a flow, or
 * at its last state, gets none. The server still validates every step.
 */
export function offeredStep(c: ClinicalCollectionDef, row: ClinicalRow): string | null {
  if (!c.step || row.withdrawnAt) return null;
  if (c.step === 'sign') return row.status === 'pending' || row.status === 'escalated' ? 'signed' : null;
  const i = c.statuses.indexOf(row.status ?? '');
  return i >= 0 && i + 1 < c.statuses.length ? c.statuses[i + 1] : null;
}
/** The server needs an outcome code on the last state of a transition flow (ED disposition, theatre transfer). */
export const stepNeedsOutcome = (c: ClinicalCollectionDef, to: string) => c.step === 'transition' && c.outcomes.length > 0 && to === c.statuses[c.statuses.length - 1];
/** The server needs at least one named signatory when the sign stage of a staged register that has signatory roles is entered. */
export const stepNeedsSignatories = (c: ClinicalCollectionDef, to: string) => c.step === 'advance' && c.signatoryRoles.length > 0 && to === c.statuses[c.statuses.length - 1];
/** A signed or withdrawn record cannot be edited (the server answers 409), so the Edit button is hidden. */
export const rowIsLocked = (row: ClinicalRow) => !!row.signedAt || !!row.withdrawnAt;
export const canWithdraw = (c: ClinicalCollectionDef, row: ClinicalRow) => c.withdraw && !!row.signedAt && !row.withdrawnAt;
/** A kind may be recorded without a patient (facility-level log) only where the contract says so. */
export const kindNeedsPatient = (c: ClinicalCollectionDef, kind: string) => !c.patientOptional.includes(kind);

export type { GeneratedClinicalReport };
