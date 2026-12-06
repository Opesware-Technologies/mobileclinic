/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Records behind the procurement / biomedical equipment and cold-chain screens.
 *
 * The server already has generic register modules for this data (inventory_procurement, biomedical_equipment,
 * immunisation_cold_chain: /api/v1/<module>/records with a formKey and free JSON data). They are read by admin, clinician and
 * saas_admin and written by admin and clinician. So:
 *  - mode 'api'  : the tenant's api.<module> flag is ON, the runtime is configured AND the signed-in role is one the server allows;
 *  - mode 'local': otherwise (offline build, flag OFF, or a pharmacist / triage nurse whom the server register does not admit).
 *    Rows are then kept on this device per facility (localStorage), in the SAME row shape, and are not sent to the server.
 * Writes in API mode never fall back to the local store: a refusal is shown to the user.
 *
 * Form keys and status flows mirror the server catalogue (ModulesCCatalogue.java); the client never invents a status.
 * Developed by Opes Health Systems
 */
import { useCallback, useEffect, useMemo, useState } from 'react';
import type { ApiModule } from '../api/opesClient';
import { useModuleApi, useIdempotentWrite } from '../api/moduleSource';
import { collectAll, toProblemInfo } from '../api/apiCommon';
import { createRegisterApi, getRegisterModule, type RegisterRow } from '../api/registerApi';
import { getActiveFacility } from '../api/activeFacility';

export type OpsModule = 'inventory_procurement' | 'biomedical_equipment' | 'immunisation_cold_chain';

/** Per-form status flows of the server catalogue. A form without a flow is stored with status `recorded`. */
export const FORM_FLOWS: Record<string, readonly string[]> = {
  requisition: ['requested', 'approved', 'quoted', 'ordered', 'goods_received'],
  purchase_order: ['draft', 'approved', 'sent', 'received', 'closed'],
  breakdown_ticket: ['reported', 'triaged', 'repaired', 'back_in_service'],
};

export function initialStatus(kind: string): string {
  return FORM_FLOWS[kind]?.[0] ?? 'recorded';
}

/** The single next status of a record (no skipping, no going back), or null at the end / for a form without a flow. */
export function nextStatus(kind: string, status: string): string | null {
  const flow = FORM_FLOWS[kind];
  if (!flow) return null;
  const i = flow.indexOf(status);
  return i >= 0 && i + 1 < flow.length ? flow[i + 1] : null;
}

// --- Pure helpers ---------------------------------------------------------------------------------------------------------------

export interface StockLevel { id: string; name: string; stockQuantity: number; minThreshold: number; unit?: string }
export interface ReorderSuggestion { id: string; name: string; stock: number; minimum: number; suggestedQuantity: number; unit: string; outOfStock: boolean }

/**
 * Items at or below their minimum (reorder) level. The suggested quantity brings stock back to twice the minimum, so one order
 * covers the next cycle. Items with no minimum set are never suggested (nothing to compare with). Most urgent first.
 */
export function reorderSuggestions(items: readonly StockLevel[]): ReorderSuggestion[] {
  const byName = new Map<string, ReorderSuggestion>();
  for (const it of items) {
    const min = Number(it.minThreshold) || 0;
    if (min <= 0) continue;
    const key = it.name.trim().toLowerCase();
    const prev = byName.get(key);
    // several lots of one product: compare the total stock with the product's minimum
    const stock = (prev?.stock ?? 0) + Math.max(0, Number(it.stockQuantity) || 0);
    const minimum = Math.max(prev?.minimum ?? 0, min);
    byName.set(key, { id: prev?.id ?? it.id, name: prev?.name ?? it.name, stock, minimum, suggestedQuantity: 0, unit: prev?.unit || it.unit || '', outOfStock: false });
  }
  return [...byName.values()]
    .filter((s) => s.stock <= s.minimum)
    .map((s) => ({ ...s, suggestedQuantity: Math.max(s.minimum * 2 - s.stock, 1), outOfStock: s.stock === 0 }))
    .sort((a, b) => a.stock / a.minimum - b.stock / b.minimum || a.name.localeCompare(b.name));
}

export type DueState = 'overdue' | 'due_soon' | 'ok' | 'unknown';

/** State of a maintenance / calibration due date compared with today (date-only, local). `soonDays` defaults to 30. */
export function dueState(dateIso: string | null | undefined, today: Date = new Date(), soonDays = 30): DueState {
  if (!dateIso || !/^\d{4}-\d{2}-\d{2}/.test(dateIso)) return 'unknown';
  const [y, m, d] = dateIso.slice(0, 10).split('-').map(Number);
  const due = Date.UTC(y, m - 1, d);
  const now = Date.UTC(today.getFullYear(), today.getMonth(), today.getDate());
  const days = Math.round((due - now) / 86_400_000);
  if (days < 0) return 'overdue';
  if (days <= soonDays) return 'due_soon';
  return 'ok';
}

export type FridgeState = 'ok' | 'low' | 'high';
/** WHO / EPI range for vaccines and most refrigerated medicines: +2 to +8 degrees C inclusive. */
export const FRIDGE_MIN_C = 2;
export const FRIDGE_MAX_C = 8;

export function fridgeState(tempC: number): FridgeState {
  if (tempC < FRIDGE_MIN_C) return 'low';
  if (tempC > FRIDGE_MAX_C) return 'high';
  return 'ok';
}

export interface FridgeReading { fridge: string; tempC: number; at: string }

/** Latest reading of each fridge (by `at`), sorted by fridge name. */
export function latestByFridge(readings: readonly FridgeReading[]): FridgeReading[] {
  const m = new Map<string, FridgeReading>();
  for (const r of readings) {
    const k = r.fridge.trim();
    const prev = m.get(k);
    if (!prev || r.at > prev.at) m.set(k, r);
  }
  return [...m.values()].sort((a, b) => a.fridge.localeCompare(b.fridge));
}

// --- Local store (same row shape as the server register) -----------------------------------------------------------------------

const KEY_PREFIX = 'medicabria.ops.v1';
export const localKey = (module: OpsModule, scope: string) => `${KEY_PREFIX}.${module}.${scope}`;

function readStoredRows(module: OpsModule, scope: string): RegisterRow[] {
  const raw = window.localStorage.getItem(localKey(module, scope));
  if (raw === null) return [];
  const rows: unknown = JSON.parse(raw);
  if (!Array.isArray(rows) || !rows.every(row => row && typeof row.id === 'string'
      && typeof row.kind === 'string' && typeof row.status === 'string'
      && typeof row.title === 'string' && Number.isInteger(row.version)
      && row.data && typeof row.data === 'object' && !Array.isArray(row.data))) {
    throw new Error('The saved device register could not be read.');
  }
  return rows;
}

/** Retains the display-only fallback for existing standalone readers. Mutations use readStoredRows. */
export function readLocal(module: OpsModule, scope: string): RegisterRow[] {
  try {
    return readStoredRows(module, scope);
  } catch {
    return [];
  }
}

function writeLocal(module: OpsModule, scope: string, rows: RegisterRow[]): void {
  window.localStorage.setItem(localKey(module, scope), JSON.stringify(rows));
}

const newId = () => (typeof crypto !== 'undefined' && 'randomUUID' in crypto ? crypto.randomUUID() : `ops-${Date.now()}-${Math.random().toString(36).slice(2)}`);

export function createLocal(module: OpsModule, scope: string, kind: string, title: string, data: Record<string, unknown>, now = new Date()): RegisterRow {
  const at = now.toISOString();
  const row: RegisterRow = { id: newId(), kind, status: initialStatus(kind), title, data, version: 1, createdAt: at, updatedAt: at };
  writeLocal(module, scope, [row, ...readStoredRows(module, scope)]);
  return row;
}

/** Moves a local row to its next status (only the next one) and merges extra data. Throws when the move is not allowed. */
export function advanceLocal(module: OpsModule, scope: string, id: string, to: string, extra: Record<string, unknown> = {}, now = new Date()): RegisterRow {
  const rows = readStoredRows(module, scope);
  const i = rows.findIndex((r) => r.id === id);
  if (i < 0) throw new Error('Record not found on this device.');
  const row = rows[i];
  if (nextStatus(row.kind, row.status) !== to) throw new Error(`A ${row.kind} cannot move from ${row.status} to ${to}.`);
  const updated: RegisterRow = { ...row, status: to, data: { ...row.data, ...extra }, version: row.version + 1, updatedAt: now.toISOString() };
  rows[i] = updated;
  writeLocal(module, scope, rows);
  return updated;
}

// --- Hook -------------------------------------------------------------------------------------------------------------------------

export interface OpsRecords {
  mode: 'api' | 'local';
  rows: RegisterRow[];
  loading: boolean;
  loadError: string | null;
  create: (kind: string, title: string, data: Record<string, unknown>) => Promise<RegisterRow>;
  /** Moves a record to its next status; `extra` data is saved first (API: PATCH data, then PATCH status). */
  advance: (row: RegisterRow, to: string, extra?: Record<string, unknown>) => Promise<RegisterRow>;
  reload: () => void;
}

/** `serverAllowed`: the signed-in role is one the server register admits for reads AND writes (admin, clinician). */
export function useOpsRecords(module: OpsModule, serverAllowed: boolean): OpsRecords {
  const def = getRegisterModule(module);
  const api = useModuleApi(module as ApiModule, (c) => (def ? createRegisterApi(c, def) : null));
  const live = serverAllowed && api ? api : null;
  const scope = getActiveFacility() ?? 'default';
  const [tick, setTick] = useState(0);
  const [serverRows, setServerRows] = useState<RegisterRow[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const write = useIdempotentWrite();

  useEffect(() => {
    if (!live) { setServerRows(null); setLoadError(null); return; }
    let on = true;
    setServerRows(null);
    collectAll((cursor) => live.listRecords({ cursor, limit: 200 }), 20).then(
      (rows) => { if (on) { setServerRows(rows); setLoadError(null); } },
      (e) => { if (on) { setServerRows([]); setLoadError(toProblemInfo(e).message); } },
    );
    return () => { on = false; };
  }, [live, tick]);

  const local = useMemo(() => {
    if (live) return { rows: [], error: null };
    try {
      return { rows: readStoredRows(module, scope), error: null };
    } catch (e) {
      return { rows: [], error: e instanceof Error ? e.message : String(e) };
    }
    // Re-read after a confirmed mutation or an explicit reload.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [live, module, scope, tick]);
  const reload = useCallback(() => setTick((n) => n + 1), []);

  const create = useCallback(async (kind: string, title: string, data: Record<string, unknown>) => {
    if (!live) { const r = createLocal(module, scope, kind, title, data); reload(); return r; }
    const r = await write({ module, kind, title, data }, (key) => live.createRecord({ kind, title, data }, key));
    reload();
    return r;
  }, [live, module, scope, reload, write]);

  const advance = useCallback(async (row: RegisterRow, to: string, extra: Record<string, unknown> = {}) => {
    if (!live) { const r = advanceLocal(module, scope, row.id, to, extra); reload(); return r; }
    let current = row;
    if (Object.keys(extra).length) current = await live.updateRecord(row, { title: row.title, data: { ...row.data, ...extra } });
    const r = await live.transition(current, to);
    reload();
    return r;
  }, [live, module, scope, reload]);

  const rows = live ? serverRows ?? [] : local.rows;
  return { mode: live ? 'api' : 'local', rows, loading: !!live && serverRows === null, loadError: live ? loadError : local.error, create, advance, reload };
}

/** Text of a data field ('' when absent). */
export const dataText = (row: RegisterRow, key: string): string => {
  const v = row.data?.[key];
  return v === null || v === undefined ? '' : String(v);
};
