/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Generic register module screen (D780-D799): ONE screen for every configurable blueprint module (the "More modules" section of the
 * sidebar). Flag api.<module> OFF: nothing is read or written. Flag ON: records list (cursor pagination, filter by form kind and status),
 * create / edit with a free-form key/value fields editor (typed inputs when a record type declares its fields), status buttons only for
 * the state the flow offers next, a read-only history (engine 'register'), the counts report, and (admin only) the clinic catalogue.
 * Roles mirror the server: write = admin|clinician, catalogue = admin, saas_admin reads. Refusals (403/409/412/422) are shown readably;
 * creates reuse their Idempotency-Key while the same input is retried; edits send the version the user saw; there is no offline fallback.
 */
import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { RefreshCw, AlertTriangle, CheckCircle2, Plus, Trash2, ClipboardList } from 'lucide-react';
import type { AppRole } from '../types/index.ts';
import { useModuleApi, useIdempotentWrite } from '../api/moduleSource';
import { useApiFlag } from '../api/apiFlags';
import { toProblemInfo } from '../api/apiCommon';
import {
  type CatalogueRow, type CountRow, type HistoryEvent, type RegisterApi, type RegisterFieldDef, type RegisterKind, type RegisterModuleDef, type RegisterRow, type KvRow,
  canReadRegisters, canWriteCatalogue, canWriteRecords, coerceField, createRegisterApi, dataToRows, fieldSuggestions, kindsFor, offeredTransitions, rowsToData, statusesFor,
} from '../api/registerApi';
import { registerProblemText } from '../api/registerProblem';
import { registerModuleName, regT, type RegLanguage } from '../i18n/registerScreens';
import { RegisterCatalogue } from './RegisterCatalogue.tsx';
import { anyRole, effectiveRoles } from '../auth/effectiveRoles';

type Tab = 'records' | 'counts' | 'catalogue';
type Outcome = { tone: 'ok' | 'warn'; text: string } | null;
type Editor = { mode: 'create' } | { mode: 'edit'; row: RegisterRow } | null;

export const RegisterModuleScreen: React.FC<{ def: RegisterModuleDef; role: AppRole; roles?: readonly AppRole[]; language?: RegLanguage }> = ({ def, role, roles, language = 'en' }) => {
  const rs = effectiveRoles(role, roles);
  const t = useMemo(() => regT(language), [language]); // stable identity: it is a dependency of the load callbacks
  const flagOn = useApiFlag(def.module);
  const api = useModuleApi(def.module, (c) => createRegisterApi(c, def));
  const mayRead = anyRole(rs, canReadRegisters);
  const mayWrite = anyRole(rs, canWriteRecords);
  const mayCatalogue = anyRole(rs, canWriteCatalogue);
  const name = registerModuleName(def.module, language);
  const headingId = `reg-${def.module}-title`;
  const active = api !== null && mayRead;

  const [tab, setTab] = useState<Tab>('records');
  const [catalogue, setCatalogue] = useState<CatalogueRow[]>([]);
  const [catalogueError, setCatalogueError] = useState<string | null>(null);
  const [outcome, setOutcome] = useState<Outcome>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  const loadCatalogue = useCallback(async () => {
    if (!api) return;
    try {
      const all: CatalogueRow[] = [];
      let cursor: string | undefined;
      for (let i = 0; i < 20; i++) {
        const p = await api.listCatalogue({ cursor, limit: 200 });
        all.push(...p.items);
        if (!p.nextCursor) break;
        cursor = p.nextCursor;
      }
      setCatalogue(all); setCatalogueError(null);
    } catch (e) { setCatalogueError(registerProblemText(toProblemInfo(e), t)); }
  }, [api, t]);
  useEffect(() => { if (active) void loadCatalogue(); }, [active, loadCatalogue]);

  const kinds = useMemo(() => kindsFor(def, catalogue), [def, catalogue]);
  const statuses = useMemo(() => statusesFor(def, kinds), [def, kinds]);

  const fail = useCallback((e: unknown) => { setOutcome(null); setActionError(registerProblemText(toProblemInfo(e), t)); }, [t]);
  const done = (text: string) => { setActionError(null); setOutcome({ tone: 'ok', text }); };

  return (
    <section className="max-w-6xl mx-auto p-4 md:p-6 space-y-4 text-sm" lang={language} aria-labelledby={headingId} data-testid={`reg-${def.module}`}>
      <header className="flex flex-wrap items-center gap-3">
        <h1 id={headingId} className="text-lg font-bold flex items-center gap-2"><ClipboardList className="w-5 h-5 text-teal-700" aria-hidden="true" />{name}</h1>
      </header>

      {!flagOn && <div role="status" className="p-3 rounded-xl border bg-slate-50">{t('This module is not enabled for your clinic. Nothing is read or written here.')}</div>}
      {flagOn && !mayRead && <div role="status" className="p-3 rounded-xl border bg-slate-50">{t('Your role cannot open this module.')}</div>}

      {active && api && (
        <>
          {!mayWrite && <p role="note" className="text-xs p-2 rounded border bg-slate-50">{t('Read-only: your role can view this register but cannot change it.')}</p>}
          {actionError && <div role="alert" className="p-3 rounded-xl border border-red-300 bg-red-50 text-red-900" data-testid="reg-error">{actionError}</div>}
          {outcome && (
            <div role="status" className="p-3 rounded-xl border flex gap-2 border-emerald-300 bg-emerald-50 text-emerald-900">
              <CheckCircle2 className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" /><span>{outcome.text}</span>
            </div>
          )}

          <div role="tablist" aria-label={name} className="flex gap-1 border-b">
            {([['records', 'Records'], ['counts', 'Counts'], ...(mayCatalogue ? [['catalogue', 'Catalogue']] : [])] as Array<[Tab, string]>).map(([id, label]) => (
              <button key={id} type="button" role="tab" id={`reg-${def.module}-tab-${id}`} aria-selected={tab === id} aria-controls={`reg-${def.module}-panel-${id}`}
                onClick={() => { setTab(id); setOutcome(null); setActionError(null); }}
                className={`px-3 py-2 text-xs font-semibold border-b-2 ${tab === id ? 'border-teal-700 text-teal-800' : 'border-transparent text-slate-500'}`}>{t(label)}</button>
            ))}
          </div>

          {tab === 'records' && (
            <div role="tabpanel" id={`reg-${def.module}-panel-records`} aria-labelledby={`reg-${def.module}-tab-records`}>
              <RecordsPanel api={api} def={def} kinds={kinds} statuses={statuses} catalogue={catalogue} catalogueError={catalogueError} mayWrite={mayWrite} t={t}
                onOutcome={done} onError={fail} onClearMessages={() => { setOutcome(null); setActionError(null); }} />
            </div>
          )}
          {tab === 'counts' && (
            <div role="tabpanel" id={`reg-${def.module}-panel-counts`} aria-labelledby={`reg-${def.module}-tab-counts`}>
              <CountsPanel api={api} t={t} />
            </div>
          )}
          {tab === 'catalogue' && mayCatalogue && (
            <div role="tabpanel" id={`reg-${def.module}-panel-catalogue`} aria-labelledby={`reg-${def.module}-tab-catalogue`}>
              <RegisterCatalogue api={api} def={def} rows={catalogue} error={catalogueError} t={t} onChanged={loadCatalogue} onOutcome={done} onError={fail} />
            </div>
          )}
        </>
      )}
    </section>
  );
};

// ---------------------------------------------------------------- records

interface RecordsPanelProps {
  api: RegisterApi; def: RegisterModuleDef; kinds: RegisterKind[]; statuses: string[]; catalogue: CatalogueRow[]; catalogueError: string | null;
  mayWrite: boolean; t: (s: string) => string;
  onOutcome: (text: string) => void; onError: (e: unknown) => void; onClearMessages: () => void;
}

const RecordsPanel: React.FC<RecordsPanelProps> = ({ api, def, kinds, statuses, catalogue, catalogueError, mayWrite, t, onOutcome, onError, onClearMessages }) => {
  const [kind, setKind] = useState('');
  const [status, setStatus] = useState('');
  const [rows, setRows] = useState<RegisterRow[]>([]);
  const [next, setNext] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [editor, setEditor] = useState<Editor>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [history, setHistory] = useState<Record<string, HistoryEvent[] | 'loading' | 'error'>>({});
  const seq = useRef(0);

  const load = useCallback(async (cursor?: string) => {
    const my = ++seq.current;
    setLoading(true);
    try {
      const p = await api.listRecords({ kind: kind || undefined, status: status || undefined, cursor, limit: 25 });
      if (my !== seq.current) return;
      setRows((prev) => (cursor ? [...prev, ...p.items] : p.items));
      setNext(p.nextCursor ?? null); setLoadError(null);
    } catch (e) {
      if (my !== seq.current) return;
      setLoadError(registerProblemText(toProblemInfo(e), t));
    } finally { if (my === seq.current) setLoading(false); }
  }, [api, kind, status, t]);
  useEffect(() => { setRows([]); setNext(null); void load(); }, [load]);

  const transition = async (row: RegisterRow, to: string) => {
    setBusyId(row.id); onClearMessages();
    try {
      const updated = await api.transition(row, to);
      setRows((rs) => rs.map((r) => (r.id === updated.id ? updated : r)));
      setHistory((h) => { const { [row.id]: _drop, ...rest } = h; return rest; });
      onOutcome(t('Moved to {status}.').replace('{status}', updated.status));
    } catch (e) { onError(e); } finally { setBusyId(null); }
  };

  const toggleHistory = async (row: RegisterRow) => {
    if (history[row.id]) { setHistory(({ [row.id]: _x, ...rest }) => rest); return; }
    setHistory((h) => ({ ...h, [row.id]: 'loading' }));
    try { const ev = await api.history(row.id); setHistory((h) => ({ ...h, [row.id]: ev })); }
    catch (e) { setHistory((h) => ({ ...h, [row.id]: 'error' })); onError(e); }
  };

  const colSpan = 7;
  return (
    <div className="space-y-3 pt-3">
      <div className="flex flex-wrap items-end gap-3">
        <label className="text-xs font-semibold flex flex-col gap-1">{t('Form kind')}
          <select value={kind} onChange={(e) => setKind(e.target.value)} aria-label={t('Filter by form kind')} className="border rounded-lg px-2 py-1.5 text-sm font-normal">
            <option value="">{t('All')}</option>
            {kinds.map((k) => <option key={k.code} value={k.code}>{k.label}</option>)}
          </select>
        </label>
        <label className="text-xs font-semibold flex flex-col gap-1">{t('Status')}
          <select value={status} onChange={(e) => setStatus(e.target.value)} aria-label={t('Filter by status')} className="border rounded-lg px-2 py-1.5 text-sm font-normal">
            <option value="">{t('All')}</option>
            {statuses.map((s) => <option key={s} value={s}>{s}</option>)}
          </select>
        </label>
        <button type="button" onClick={() => void load()} className="inline-flex items-center gap-1 px-3 py-1.5 border rounded-lg text-xs font-semibold">
          <RefreshCw className="w-3.5 h-3.5" aria-hidden="true" />{t('Refresh')}
        </button>
        {mayWrite && !editor && (
          <button type="button" onClick={() => { onClearMessages(); setEditor({ mode: 'create' }); }} className="ml-auto inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold">
            <Plus className="w-3.5 h-3.5" aria-hidden="true" />{t('New record')}
          </button>
        )}
      </div>

      {catalogueError && <div role="alert" className="p-3 rounded-xl border border-amber-300 bg-amber-50 text-amber-900">{catalogueError}</div>}
      {loadError && (
        <div role="alert" className="p-3 rounded-xl border border-amber-300 bg-amber-50 text-amber-900 flex gap-2">
          <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" /><span>{loadError}{rows.length ? ` ${t('The list below may be out of date.')}` : ''}</span>
        </div>
      )}

      {mayWrite && editor && (
        <RecordForm key={editor.mode === 'edit' ? editor.row.id : 'create'} api={api} def={def} kinds={kinds} catalogue={catalogue} editor={editor} t={t}
          onCancel={() => setEditor(null)}
          onSaved={(row, created) => {
            setEditor(null);
            setRows((rs) => (created ? [row, ...rs] : rs.map((r) => (r.id === row.id ? row : r))));
            setHistory((h) => { const { [row.id]: _d, ...rest } = h; return rest; });
            onOutcome(t(created ? 'Record created.' : 'Record saved.'));
          }}
          onError={onError} />
      )}

      <div className="overflow-x-auto">
        <table className="w-full border text-left" aria-label={t('Records')}>
          <caption className="sr-only">{t('Records')}</caption>
          <thead><tr className="bg-slate-50 text-xs">
            <th scope="col" className="p-2">{t('Title')}</th>
            <th scope="col" className="p-2">{t('Form kind')}</th>
            <th scope="col" className="p-2">{t('Status')}</th>
            <th scope="col" className="p-2">{t('Subject')}</th>
            <th scope="col" className="p-2">{t('Updated')}</th>
            <th scope="col" className="p-2">{t('Version')}</th>
            <th scope="col" className="p-2">{t('Actions')}</th>
          </tr></thead>
          <tbody>
            {rows.length === 0 && !loading && !loadError && <tr><td colSpan={colSpan} className="p-3 text-slate-500">{t('No records yet.')}</td></tr>}
            {loading && rows.length === 0 && <tr><td colSpan={colSpan} className="p-3 text-slate-500">{t('Loading…')}</td></tr>}
            {rows.map((r) => {
              const offered = mayWrite ? offeredTransitions(def, r, kinds) : [];
              const h = history[r.id];
              return (
                <React.Fragment key={r.id}>
                  <tr className="border-t align-top" data-testid="reg-row">
                    <td className="p-2 font-semibold">{r.title}{r.flagged && <span className="ml-2 text-xs text-red-700 font-bold" title={t('outside the limits set for this record type')}>{t('Flagged')}</span>}</td>
                    <td className="p-2">{kinds.find((k) => k.code === r.kind)?.label ?? r.kind}</td>
                    <td className="p-2"><span className="font-semibold">{r.status}</span></td>
                    <td className="p-2">{r.subjectRef ?? ''}{r.quantity != null ? ` · ${r.quantity}${r.unit ? ` ${r.unit}` : ''}` : ''}</td>
                    <td className="p-2 text-xs">{r.updatedAt ? new Date(r.updatedAt).toLocaleString() : ''}</td>
                    <td className="p-2 text-xs">{r.version}</td>
                    <td className="p-2 space-x-2 whitespace-nowrap">
                      {mayWrite && <button type="button" onClick={() => { onClearMessages(); setEditor({ mode: 'edit', row: r }); }} className="px-2 py-1 rounded border text-xs font-semibold" aria-label={`${t('Edit')} ${r.title}`}>{t('Edit')}</button>}
                      {offered.map((to) => (
                        <button key={to} type="button" disabled={busyId === r.id} onClick={() => void transition(r, to)} className="px-2 py-1 rounded border text-xs font-semibold bg-teal-50" aria-label={`${t('Move to {status}').replace('{status}', to)}: ${r.title}`}>
                          {t('Move to {status}').replace('{status}', to)}
                        </button>
                      ))}
                      {api.supportsHistory && <button type="button" onClick={() => void toggleHistory(r)} aria-expanded={!!h} className="px-2 py-1 rounded border text-xs font-semibold" aria-label={`${h ? t('Hide history') : t('History')}: ${r.title}`}>{h ? t('Hide history') : t('History')}</button>}
                    </td>
                  </tr>
                  {h && (
                    <tr data-testid="reg-history"><td colSpan={colSpan} className="p-2 bg-slate-50">
                      {h === 'loading' ? t('Loading…') : h === 'error' ? null : h.length === 0 ? t('No history for this record yet.') : (
                        <table className="w-full text-xs" aria-label={`${t('History')}: ${r.title}`}>
                          <thead><tr><th scope="col" className="text-left p-1">{t('When')}</th><th scope="col" className="text-left p-1">{t('From')}</th><th scope="col" className="text-left p-1">{t('To')}</th><th scope="col" className="text-left p-1">{t('By')}</th><th scope="col" className="text-left p-1">{t('Note')}</th></tr></thead>
                          <tbody>{h.map((ev, i) => (
                            <tr key={i} className="border-t"><td className="p-1">{new Date(ev.at).toLocaleString()}</td><td className="p-1">{ev.fromStatus ?? t('Start')}</td><td className="p-1">{ev.toStatus}</td><td className="p-1">{ev.actor}</td><td className="p-1">{ev.note ?? ''}</td></tr>
                          ))}</tbody>
                        </table>
                      )}
                    </td></tr>
                  )}
                </React.Fragment>
              );
            })}
          </tbody>
        </table>
      </div>
      {mayWrite && def.engine === 'register' && <p className="text-xs text-slate-500">{t('Only the next status of the flow is offered. The server decides what is allowed.')}</p>}
      {next && (
        <button type="button" disabled={loading} onClick={() => void load(next)} className="px-3 py-1.5 border rounded-lg text-xs font-semibold">{t('Load more')}</button>
      )}
      <p className="text-xs text-slate-500">{t('Records are read from the server only. Nothing is stored offline for this module.')}</p>
    </div>
  );
};

// ---------------------------------------------------------------- create / edit form

interface RecordFormProps {
  api: RegisterApi; def: RegisterModuleDef; kinds: RegisterKind[]; catalogue: CatalogueRow[]; editor: Exclude<Editor, null>; t: (s: string) => string;
  onCancel: () => void; onSaved: (row: RegisterRow, created: boolean) => void; onError: (e: unknown) => void;
}

const RecordForm: React.FC<RecordFormProps> = ({ api, def, kinds, catalogue, editor, t, onCancel, onSaved, onError }) => {
  const editing = editor.mode === 'edit' ? editor.row : null;
  const write = useIdempotentWrite();
  const activeKinds = kinds.filter((k) => k.active || k.code === editing?.kind);
  const [kind, setKind] = useState(editing?.kind ?? (def.engine === 'generic' && activeKinds.length === 1 ? activeKinds[0].code : ''));
  const [title, setTitle] = useState(editing?.title ?? '');
  const [subjectRef, setSubjectRef] = useState(editing?.subjectRef ?? '');
  const [quantity, setQuantity] = useState(editing?.quantity != null ? String(editing.quantity) : '');
  const [unit, setUnit] = useState(editing?.unit ?? '');
  const [kv, setKv] = useState<KvRow[]>(() => dataToRows(editing?.data));
  const [typed, setTyped] = useState<Record<string, string>>(() => Object.fromEntries(Object.entries(editing?.data ?? {}).map(([k, v]) => [k, String(v)])));
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const kindDef = kinds.find((k) => k.code === kind);
  const declared: RegisterFieldDef[] = def.engine === 'register' ? kindDef?.fields ?? [] : [];
  const suggestions = fieldSuggestions(catalogue, kind);
  const listId = `reg-${def.module}-suggest`;
  const id = (s: string) => `reg-${def.module}-f-${s}`;

  const submit = async (ev: React.FormEvent) => {
    ev.preventDefault();
    if (!editing && !kind) { setFormError(t('Choose a form kind.')); return; }
    if (!title.trim()) { setFormError(t('A title is required.')); return; }
    let data: Record<string, unknown>;
    if (declared.length) {
      data = {};
      for (const f of declared) { const v = coerceField(f, typed[f.name] ?? ''); if (v !== undefined) data[f.name] = v; }
    } else {
      const r = rowsToData(kv);
      if (r.errors.includes('empty_key')) { setFormError(t('A field has a value but no name.')); return; }
      if (r.errors.includes('duplicate_key')) { setFormError(t('Two fields have the same name.')); return; }
      data = r.data;
    }
    const q = quantity.trim() === '' ? null : Number(quantity);
    setFormError(null); setBusy(true);
    try {
      if (editing) {
        const row = await api.updateRecord(editing, { title: title.trim(), subjectRef: subjectRef.trim(), data, quantity: q, unit: unit.trim() });
        onSaved(row, false);
      } else {
        const input = { kind, title: title.trim(), subjectRef: subjectRef.trim(), data, quantity: q, unit: unit.trim() };
        const row = await write(input, (key) => api.createRecord(input, key));
        onSaved(row, true);
      }
    } catch (e) { onError(e); } finally { setBusy(false); }
  };

  return (
    <form onSubmit={submit} className="p-3 border rounded-xl space-y-3 bg-white" aria-label={t(editing ? 'Edit' : 'New record')} data-testid="reg-form">
      <div className="grid gap-3 md:grid-cols-2">
        {!editing && (
          <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={id('kind')}>{t('Form kind')}
            <select id={id('kind')} value={kind} onChange={(e) => setKind(e.target.value)} required className="border rounded-lg px-2 py-1.5 text-sm font-normal">
              <option value="">{t('Choose…')}</option>
              {activeKinds.map((k) => <option key={k.code} value={k.code}>{k.label}</option>)}
            </select>
          </label>
        )}
        <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={id('title')}>{t('Title')}
          <input id={id('title')} value={title} onChange={(e) => setTitle(e.target.value)} required maxLength={300} className="border rounded-lg px-2 py-1.5 text-sm font-normal" />
        </label>
        {(def.engine === 'register' || !editing) && (
          <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={id('subject')}>{t('Subject reference')}
            <input id={id('subject')} value={subjectRef} onChange={(e) => setSubjectRef(e.target.value)} maxLength={200} className="border rounded-lg px-2 py-1.5 text-sm font-normal" />
          </label>
        )}
        {def.engine === 'register' && (
          <>
            <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={id('qty')}>{t('Quantity')}
              <input id={id('qty')} type="number" step="any" value={quantity} onChange={(e) => setQuantity(e.target.value)} className="border rounded-lg px-2 py-1.5 text-sm font-normal" />
            </label>
            <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={id('unit')}>{t('Unit')}
              <input id={id('unit')} value={unit} onChange={(e) => setUnit(e.target.value)} maxLength={30} className="border rounded-lg px-2 py-1.5 text-sm font-normal" />
            </label>
          </>
        )}
      </div>

      <fieldset className="space-y-2">
        <legend className="text-xs font-bold">{t('Fields')}</legend>
        {declared.length > 0 ? declared.map((f) => (
          <label key={f.name} className="text-xs font-semibold flex flex-col gap-1" htmlFor={id(`d-${f.name}`)}>{f.name}{f.required ? ` (${t('Required')})` : ''}
            {f.type === 'choice' ? (
              <select id={id(`d-${f.name}`)} value={typed[f.name] ?? ''} required={f.required} onChange={(e) => setTyped((s) => ({ ...s, [f.name]: e.target.value }))} className="border rounded-lg px-2 py-1.5 text-sm font-normal">
                <option value="">{t('Choose…')}</option>{(f.choices ?? []).map((c) => <option key={c} value={c}>{c}</option>)}
              </select>
            ) : f.type === 'boolean' ? (
              <select id={id(`d-${f.name}`)} value={typed[f.name] ?? ''} required={f.required} onChange={(e) => setTyped((s) => ({ ...s, [f.name]: e.target.value }))} className="border rounded-lg px-2 py-1.5 text-sm font-normal">
                <option value="">{t('Choose…')}</option><option value="true">{t('yes')}</option><option value="false">{t('no')}</option>
              </select>
            ) : (
              <input id={id(`d-${f.name}`)} type={f.type === 'number' ? 'number' : f.type === 'date' ? 'date' : 'text'} step={f.type === 'number' ? 'any' : undefined} required={f.required}
                value={typed[f.name] ?? ''} onChange={(e) => setTyped((s) => ({ ...s, [f.name]: e.target.value }))} className="border rounded-lg px-2 py-1.5 text-sm font-normal" />
            )}
          </label>
        )) : (
          <>
            <p className="text-xs text-slate-500">{t('Fields are free-form: the blueprint lists none for this form. Add the keys your clinic needs.')}</p>
            {suggestions.length > 0 && <datalist id={listId}>{suggestions.map((s) => <option key={s} value={s} />)}</datalist>}
            {kv.map((r, i) => (
              <div key={i} className="flex flex-wrap gap-2 items-end" data-testid="reg-kv-row">
                <label className="text-xs font-semibold flex flex-col gap-1 flex-1 min-w-[8rem]">{t('Field name')}
                  <input value={r.key} list={suggestions.length ? listId : undefined} onChange={(e) => setKv((rs) => rs.map((x, j) => (j === i ? { ...x, key: e.target.value } : x)))} className="border rounded-lg px-2 py-1.5 text-sm font-normal" />
                </label>
                <label className="text-xs font-semibold flex flex-col gap-1 flex-[2] min-w-[10rem]">{t('Value')}
                  <input value={r.value} onChange={(e) => setKv((rs) => rs.map((x, j) => (j === i ? { ...x, value: e.target.value } : x)))} className="border rounded-lg px-2 py-1.5 text-sm font-normal" />
                </label>
                <button type="button" onClick={() => setKv((rs) => rs.filter((_, j) => j !== i))} aria-label={`${t('Remove field')} ${r.key || i + 1}`} className="p-2 border rounded-lg"><Trash2 className="w-4 h-4" aria-hidden="true" /></button>
              </div>
            ))}
            <button type="button" onClick={() => setKv((rs) => [...rs, { key: '', value: '' }])} className="inline-flex items-center gap-1 px-2 py-1 border rounded-lg text-xs font-semibold"><Plus className="w-3.5 h-3.5" aria-hidden="true" />{t('Add field')}</button>
          </>
        )}
      </fieldset>

      {formError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{formError}</div>}
      {def.engine === 'register' && activeKinds.length === 0 && <p role="note" className="text-xs p-2 rounded border bg-amber-50">{t('No record types are defined yet. An administrator must add one in the Catalogue tab.')}</p>}
      <div className="flex gap-2">
        <button type="submit" disabled={busy} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold">{t(editing ? 'Save changes' : 'Create record')}</button>
        <button type="button" onClick={onCancel} className="px-3 py-1.5 border rounded-lg text-xs font-semibold">{t('Cancel')}</button>
      </div>
    </form>
  );
};

// ---------------------------------------------------------------- counts

const CountsPanel: React.FC<{ api: RegisterApi; t: (s: string) => string }> = ({ api, t }) => {
  const [rows, setRows] = useState<CountRow[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const load = useCallback(() => {
    api.counts().then((r) => { setRows(r); setError(null); }, (e) => setError(registerProblemText(toProblemInfo(e), t)));
  }, [api, t]);
  useEffect(() => { load(); }, [load]);
  const hasQty = rows?.some((r) => r.totalQuantity != null || r.flaggedCount != null) ?? false;
  return (
    <div className="space-y-3 pt-3">
      <p className="text-xs text-slate-500">{t('Counts per form kind and status, as computed by the server.')}</p>
      <button type="button" onClick={load} className="inline-flex items-center gap-1 px-3 py-1.5 border rounded-lg text-xs font-semibold"><RefreshCw className="w-3.5 h-3.5" aria-hidden="true" />{t('Refresh')}</button>
      {error && <div role="alert" className="p-3 rounded-xl border border-amber-300 bg-amber-50 text-amber-900">{error}</div>}
      <div className="overflow-x-auto">
        <table className="w-full border text-left" aria-label={t('Counts')}>
          <caption className="sr-only">{t('Counts')}</caption>
          <thead><tr className="bg-slate-50 text-xs">
            <th scope="col" className="p-2">{t('Form kind')}</th><th scope="col" className="p-2">{t('Status')}</th><th scope="col" className="p-2">{t('Count')}</th>
            {hasQty && <th scope="col" className="p-2">{t('Total quantity')}</th>}{hasQty && <th scope="col" className="p-2">{t('Flagged records')}</th>}
          </tr></thead>
          <tbody>
            {rows && rows.length === 0 && <tr><td colSpan={hasQty ? 5 : 3} className="p-3 text-slate-500">{t('No counts yet.')}</td></tr>}
            {rows?.map((r, i) => (
              <tr key={i} className="border-t" data-testid="reg-count-row">
                <td className="p-2">{r.kind}</td><td className="p-2">{r.status}</td><td className="p-2 font-semibold">{r.count}</td>
                {hasQty && <td className="p-2">{r.totalQuantity != null ? `${r.totalQuantity}${r.unit ? ` ${r.unit}` : ''}` : ''}</td>}
                {hasQty && <td className="p-2">{r.flaggedCount ?? ''}</td>}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
};
