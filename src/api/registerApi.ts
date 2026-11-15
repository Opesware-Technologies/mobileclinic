/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * One typed client for every configurable "register" module (D780-D799). The backend has two generic engines with the same idea
 * (records with a form kind and free JSON data, clinic-defined catalogue entries, optional status flow) but slightly different wire shapes:
 *   engine 'generic'  : /records (formKey, data), PATCH with expectedVersion (also carries the next status), /catalogue-entries, /reports/counts;
 *   engine 'register' : /records (kind, payload, quantity, unit), PUT with version, POST /transitions, GET /history, /catalogue (record
 *                       types that carry the flow and typed fields), /reports/summary.
 * This client hides that difference behind one normalised shape. The module list is generated from openapi/opes-v1.json
 * (registerModules.generated.ts) and a test re-derives it, so a spec change that is not reflected here fails the build.
 * Rules: the client never invents a status; it never computes a figure the server owns; creates take an Idempotency-Key.
 */
import { type Client, enc, moduleCalls, newIdempotencyKey } from './apiCommon';
import type { ApiModule } from './opesClient';
import { GENERATED_REGISTER_MODULES } from './registerModules.generated';

export type RegisterEngine = 'generic' | 'register';
export interface RegisterModuleDef {
  module: ApiModule;
  basePath: string;
  engine: RegisterEngine;
  /** engine 'generic': the form keys of the contract; engine 'register': empty (record types come from the catalogue). */
  forms: string[];
  /** engine 'generic': the contract's status order; engine 'register': empty (the flow comes with each record type). */
  statuses: string[];
}

export const REGISTER_MODULES: RegisterModuleDef[] = GENERATED_REGISTER_MODULES.map((m) => ({ ...m, module: m.module as ApiModule }));
export const getRegisterModule = (module: string): RegisterModuleDef | undefined => REGISTER_MODULES.find((m) => m.module === module);

/** Mirrors the server: read = admin|clinician|saas_admin, write = admin|clinician, catalogue write = admin. */
export const canWriteRecords = (role: string) => role === 'admin' || role === 'clinician';
export const canWriteCatalogue = (role: string) => role === 'admin';
export const canReadRegisters = (role: string) => role === 'admin' || role === 'clinician' || role === 'saas_admin';

export interface RegisterRow {
  id: string;
  kind: string;
  status: string;
  title: string;
  subjectRef?: string | null;
  data: Record<string, unknown>;
  version: number;
  flagged?: boolean;
  quantity?: number | null;
  unit?: string | null;
  createdAt?: string;
  updatedAt?: string;
  occurredAt?: string;
}
export interface RegisterRowPage { items: RegisterRow[]; nextCursor?: string | null }

export type RegisterFieldType = 'text' | 'number' | 'date' | 'boolean' | 'choice';
export interface RegisterFieldDef { name: string; type: RegisterFieldType; required?: boolean; choices?: string[] }

/** A record kind: a form key (engine 'generic') or a clinic-defined record type (engine 'register'). */
export interface RegisterKind {
  code: string;
  label: string;
  flow: string[];
  fields: RegisterFieldDef[];
  active: boolean;
}

/** A catalogue row of either engine. `raw` keeps the engine's own object so an edit can send back what it did not change. */
export interface CatalogueRow {
  id: string;
  code: string;
  labelEn: string;
  labelFr?: string | null;
  active: boolean;
  /** engine 'generic' only */
  catalogueKey?: string;
  /** engine 'register' only */
  flow?: string[];
  fields?: RegisterFieldDef[];
  minValue?: number | null;
  maxValue?: number | null;
  requiresReleaseCheck?: boolean;
  version?: number;
}
export interface CatalogueRowPage { items: CatalogueRow[]; nextCursor?: string | null }

export interface CatalogueInput {
  code: string;
  labelEn: string;
  labelFr?: string;
  catalogueKey?: string;
  flow?: string[];
  fields?: RegisterFieldDef[];
  active?: boolean;
  minValue?: number | null;
  maxValue?: number | null;
  requiresReleaseCheck?: boolean;
}

export interface CountRow { kind: string; status: string; count: number; flaggedCount?: number; totalQuantity?: number | null; unit?: string | null }
export interface HistoryEvent { fromStatus?: string | null; toStatus: string; at: string; actor: string; note?: string | null }

export interface RecordInput {
  kind: string;
  title: string;
  subjectRef?: string;
  data: Record<string, unknown>;
  quantity?: number | null;
  unit?: string | null;
}
export interface RecordEdit {
  title: string;
  subjectRef?: string;
  data: Record<string, unknown>;
  quantity?: number | null;
  unit?: string | null;
}

type Raw = Record<string, any>;

function normRow(r: Raw): RegisterRow {
  return {
    id: r.id, kind: r.formKey ?? r.kind, status: r.status, title: r.title, subjectRef: r.subjectRef ?? null,
    data: (r.data ?? r.payload ?? {}) as Record<string, unknown>, version: r.version,
    flagged: r.flagged, quantity: r.quantity ?? null, unit: r.unit ?? null,
    createdAt: r.createdAt, updatedAt: r.updatedAt, occurredAt: r.occurredAt,
  };
}

function normCatalogue(r: Raw): CatalogueRow {
  if (r.catalogueKey !== undefined) {
    return { id: r.id, code: r.code, labelEn: r.labelEn, labelFr: r.labelFr ?? null, active: r.active !== false, catalogueKey: r.catalogueKey };
  }
  return {
    id: r.id, code: r.code, labelEn: r.name, labelFr: null, active: r.active !== false, flow: r.flow ?? [], fields: r.fields ?? [],
    minValue: r.minValue ?? null, maxValue: r.maxValue ?? null, requiresReleaseCheck: !!r.requiresReleaseCheck, version: r.version,
  };
}

const humanise = (code: string) => code.replace(/[_-]+/g, ' ').replace(/^./, (c) => c.toUpperCase());

export function createRegisterApi(client: Client, def: RegisterModuleDef) {
  const m = moduleCalls(client, def.basePath);
  const gen = def.engine === 'generic';
  const call = client.call;
  const id = (x: string) => enc(x);

  return {
    def,
    supportsHistory: !gen,

    listRecords: async (o: { kind?: string; status?: string; cursor?: string; limit?: number } = {}): Promise<RegisterRowPage> => {
      const q = gen ? { formKey: o.kind, status: o.status, cursor: o.cursor, limit: o.limit } : { kind: o.kind, status: o.status, cursor: o.cursor, limit: o.limit };
      const p = await m.get<{ items: Raw[]; nextCursor?: string | null }>('/records', q);
      return { items: (p.items ?? []).map(normRow), nextCursor: p.nextCursor ?? null };
    },

    /** The Idempotency-Key is REQUIRED by the server: pass the same key when the same input is retried. */
    createRecord: async (input: RecordInput, key: string = newIdempotencyKey()): Promise<RegisterRow> => {
      const base = { title: input.title, subjectRef: input.subjectRef || null };
      const body = gen
        ? { formKey: input.kind, ...base, data: input.data }
        : { kind: input.kind, ...base, payload: input.data, quantity: input.quantity ?? null, unit: input.unit || null };
      return normRow(await m.create<Raw>('/records', body, key));
    },

    /** Optimistic concurrency: the version the user saw is sent (expectedVersion for 'generic', version + If-Match for 'register'). */
    updateRecord: async (row: RegisterRow, edit: RecordEdit): Promise<RegisterRow> => {
      if (gen) {
        return normRow(await call<Raw>('PATCH', `${def.basePath}/records/${id(row.id)}`, { expectedVersion: row.version, title: edit.title, data: edit.data }));
      }
      return normRow(await m.put<Raw>(`/records/${id(row.id)}`, {
        title: edit.title, subjectRef: edit.subjectRef || null, quantity: edit.quantity ?? null, unit: edit.unit || null, payload: edit.data, version: row.version,
      }, row.version));
    },

    /** Moves a record to `to`. The caller only offers states returned by offeredTransitions; the server still validates. */
    transition: async (row: RegisterRow, to: string, note?: string): Promise<RegisterRow> => {
      if (gen) return normRow(await call<Raw>('PATCH', `${def.basePath}/records/${id(row.id)}`, { expectedVersion: row.version, status: to }));
      return normRow(await m.post<Raw>(`/records/${id(row.id)}/transitions`, { to, ...(note ? { note } : {}) }));
    },

    history: async (recordId: string): Promise<HistoryEvent[]> => {
      if (gen) return [];
      return (await m.get<{ items: HistoryEvent[] }>(`/records/${id(recordId)}/history`)).items ?? [];
    },

    counts: async (): Promise<CountRow[]> => {
      if (gen) return ((await m.get<{ items: Raw[] }>('/reports/counts')).items ?? []).map((i) => ({ kind: i.formKey, status: i.status, count: i.count }));
      return ((await m.get<{ groups: Raw[] }>('/reports/summary')).groups ?? []).map((g) => ({
        kind: g.kind, status: g.status, count: g.count, flaggedCount: g.flaggedCount, totalQuantity: g.totalQuantity ?? null, unit: g.unit ?? null,
      }));
    },

    listCatalogue: async (o: { cursor?: string; limit?: number } = {}): Promise<CatalogueRowPage> => {
      const p = await m.get<{ items: Raw[]; nextCursor?: string | null }>(gen ? '/catalogue-entries' : '/catalogue', o);
      return { items: (p.items ?? []).map(normCatalogue), nextCursor: p.nextCursor ?? null };
    },

    createCatalogueEntry: async (input: CatalogueInput, key: string = newIdempotencyKey()): Promise<CatalogueRow> => {
      if (gen) return normCatalogue(await m.create<Raw>('/catalogue-entries', { catalogueKey: input.catalogueKey, code: input.code, labelEn: input.labelEn, labelFr: input.labelFr || null }, key));
      return normCatalogue(await m.create<Raw>('/catalogue', registerTypeBody(input), key));
    },

    /** engine 'register' only (record types are editable); engine 'generic' catalogue entries have no update in the contract. */
    updateCatalogueEntry: async (row: CatalogueRow, input: CatalogueInput): Promise<CatalogueRow> => {
      if (gen) throw new Error('Catalogue entries of this module cannot be edited.');
      return normCatalogue(await m.put<Raw>(`/catalogue/${id(row.id)}`, { ...registerTypeBody(input), version: row.version }));
    },
    supportsCatalogueEdit: !gen,
  };
}

function registerTypeBody(i: CatalogueInput) {
  return {
    code: i.code, name: i.labelEn, active: i.active !== false, flow: i.flow ?? [], fields: i.fields ?? [],
    minValue: i.minValue ?? null, maxValue: i.maxValue ?? null, requiresReleaseCheck: !!i.requiresReleaseCheck,
  };
}
export type RegisterApi = ReturnType<typeof createRegisterApi>;

/** Record kinds for the filter and the create form: contract form keys (generic) or the clinic's record types (register). */
export function kindsFor(def: RegisterModuleDef, catalogue: CatalogueRow[]): RegisterKind[] {
  if (def.engine === 'generic') return def.forms.map((f) => ({ code: f, label: humanise(f), flow: [], fields: [], active: true }));
  return catalogue.map((c) => ({ code: c.code, label: c.labelEn, flow: c.flow ?? [], fields: c.fields ?? [], active: c.active }));
}

/** Statuses the status filter offers: the contract's (generic) or every state used by a clinic record type's flow (register). */
export function statusesFor(def: RegisterModuleDef, kinds: RegisterKind[]): string[] {
  if (def.engine === 'generic') return def.statuses;
  return Array.from(new Set(kinds.flatMap((k) => k.flow)));
}

/**
 * The status buttons to show for a record. Only states the contract / the server's own record type define, and only the NEXT one
 * (states cannot be skipped or reversed). 'register': the next state in the record type's flow read from the API. 'generic': the next state
 * in the contract's order, never `recorded` (that value means "no flow" for forms without one), so a form without a flow gets no button.
 * The server still validates and a refusal is shown to the user.
 */
export function offeredTransitions(def: RegisterModuleDef, row: RegisterRow, kinds: RegisterKind[]): string[] {
  if (def.engine === 'register') {
    const flow = kinds.find((k) => k.code === row.kind)?.flow ?? [];
    const i = flow.indexOf(row.status);
    return i >= 0 && i + 1 < flow.length ? [flow[i + 1]] : [];
  }
  if (row.status === 'recorded') return [];
  const i = def.statuses.indexOf(row.status);
  const next = i >= 0 ? def.statuses[i + 1] : undefined;
  return next && next !== 'recorded' ? [next] : [];
}

/** Field-name suggestions for a form: catalogue entries whose catalogueKey is `fields.<formKey>` (code = field name). Suggestions only. */
export function fieldSuggestions(catalogue: CatalogueRow[], kind: string): string[] {
  return catalogue.filter((c) => c.catalogueKey === `fields.${kind}` && c.active).map((c) => c.code);
}

// ---- key/value rows <-> JSON object (free-form fields) ----

export interface KvRow { key: string; value: string; /** the original non-string value, kept when the text was not edited */ orig?: unknown }

export function dataToRows(data: Record<string, unknown> | null | undefined): KvRow[] {
  return Object.entries(data ?? {}).map(([key, v]) =>
    typeof v === 'string' ? { key, value: v } : { key, value: JSON.stringify(v), orig: v });
}

export interface RowsResult { data: Record<string, unknown>; errors: Array<'empty_key' | 'duplicate_key'>; }

/** Builds the JSON object. Blank rows are ignored; a value that was not edited keeps its original type; an edited non-string value is
 *  parsed as JSON when it parses (so numbers/booleans/objects round-trip) and kept as text otherwise. */
export function rowsToData(rows: KvRow[]): RowsResult {
  const data: Record<string, unknown> = {};
  const errors: RowsResult['errors'] = [];
  for (const r of rows) {
    const key = r.key.trim();
    if (!key && !r.value.trim()) continue;
    if (!key) { if (!errors.includes('empty_key')) errors.push('empty_key'); continue; }
    if (Object.prototype.hasOwnProperty.call(data, key)) { if (!errors.includes('duplicate_key')) errors.push('duplicate_key'); continue; }
    if (r.orig !== undefined) {
      if (r.value === JSON.stringify(r.orig)) { data[key] = r.orig; continue; }
      try { data[key] = JSON.parse(r.value); } catch { data[key] = r.value; }
    } else data[key] = r.value;
  }
  return { data, errors };
}

/** Typed value for a declared field of a 'register' record type (the server validates keys and types against the same definition). */
export function coerceField(f: RegisterFieldDef, text: string): unknown {
  if (text === '') return undefined;
  if (f.type === 'number') { const n = Number(text); return Number.isFinite(n) ? n : text; }
  if (f.type === 'boolean') return text === 'true';
  return text;
}
