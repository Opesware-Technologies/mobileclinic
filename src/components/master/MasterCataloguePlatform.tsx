/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Platform-owner master catalogue (/api/v1/platform/control-plane/master-catalogue, flag api.platform_admin):
 *  - Items: search / filter by type and status, create, edit (optimistic version), deprecate / reactivate, merge, history, bulk import.
 *  - Proposals: what facilities typed that was not in the catalogue; accept as a new item, merge into an existing one, or reject.
 */
import React, { useCallback, useEffect, useId, useMemo, useRef, useState } from 'react';
import { BookMarked, Plus, Upload } from 'lucide-react';
import type { AppRole } from '../../types/index.ts';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls } from '../ui';
import { Page, Panel, Segmented, StatGrid, StatTile, Toolbar } from '../ui/page';
import { SearchInput, useDebouncedValue } from '../ui/list';
import { useModuleApi } from '../../api/moduleSource';
import { newIdempotencyKey, toProblemInfo } from '../../api/apiCommon';
import {
  createMasterCatalogueAdminApi, masterItemDetail, readImportFile, MASTER_ITEM_TYPES, MAX_IMPORT_BYTES,
  type MasterCatalogueAdminApi, type MasterCatalogueApi, type MasterHistoryEntry, type MasterImportResult, type MasterItem,
  type MasterItemRequest, type MasterItemStatus, type MasterItemType, type Proposal, type ProposalStatus,
} from '../../api/masterCatalogueApi';
import { anyRole, effectiveRoles } from '../../auth/effectiveRoles';
import { mcT, TYPE_LABEL, TYPE_LABEL_PLURAL, type McT } from '../../i18n/masterCatalogue';
import { MasterItemPicker } from './MasterItemPicker';

export const canEditMasterCatalogue = (r: AppRole) => r === 'platform_admin' || r === 'saas_admin';
type View = 'items' | 'proposals';
type FieldKey = 'strength' | 'form' | 'route' | 'atcCode' | 'loincCode' | 'specimen' | 'unit' | 'referenceRange' | 'modality' | 'bodyPart' | 'category';
const TYPE_FIELDS: Record<MasterItemType, FieldKey[]> = {
  drug: ['strength', 'form', 'route', 'atcCode'],
  lab_test: ['specimen', 'unit', 'referenceRange', 'loincCode'],
  imaging: ['modality', 'bodyPart'],
  service: ['category'],
};
const FIELD_LABEL: Record<FieldKey, string> = {
  strength: 'Strength', form: 'Form', route: 'Route', atcCode: 'ATC code', loincCode: 'LOINC code', specimen: 'Specimen', unit: 'Unit',
  referenceRange: 'Reference range', modality: 'Modality', bodyPart: 'Body part', category: 'Category',
};
const STATUS_TONE = { active: 'ok', deprecated: 'neutral', merged: 'info' } as const;
const STATUS_LABEL = { active: 'Active', deprecated: 'Deprecated', merged: 'Merged' } as const;
const fmt = (iso: string | null | undefined, lang: string) => (iso ? new Date(iso).toLocaleString(lang === 'fr' ? 'fr-FR' : 'en-GB', { dateStyle: 'medium', timeStyle: 'short' }) : '-');

/** Lets the shared picker search the platform list (unranked, so no score is shown). */
const adminSearch = (api: MasterCatalogueAdminApi): Pick<MasterCatalogueApi, 'search'> => ({
  search: async ({ type, q, limit }) => {
    const p = await api.listItems({ type, q, status: 'active', limit });
    return { items: p.items.map((item) => ({ item, score: 1, matchedOn: 'exact' as const, matchedText: item.name })), nextCursor: p.nextCursor };
  },
});

const Dialog: React.FC<{ title: string; onClose: () => void; children: React.ReactNode; wide?: boolean }> = ({ title, onClose, children, wide }) => {
  const id = useId();
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4" role="presentation">
      <div role="dialog" aria-modal="true" aria-labelledby={id} onKeyDown={(e) => { if (e.key === 'Escape') onClose(); }}
        className={`w-full ${wide ? 'max-w-2xl' : 'max-w-lg'} max-h-[90vh] overflow-y-auto rounded-2xl bg-white p-5 space-y-4 shadow-xl`}>
        <h2 id={id} className="text-base font-semibold text-slate-900">{title}</h2>
        {children}
      </div>
    </div>
  );
};
const Alert: React.FC<{ msg: string | null }> = ({ msg }) => (msg ? <div role="alert" className="p-3 rounded-lg border border-red-200 bg-red-50 text-sm text-red-800">{msg}</div> : null);

export const MasterCataloguePlatform: React.FC<{ role: AppRole; roles?: readonly AppRole[]; language?: string }> = ({ role, roles, language = 'en' }) => {
  const t = mcT(language);
  const api = useModuleApi('platform_admin', createMasterCatalogueAdminApi);
  const mayEdit = anyRole(effectiveRoles(role, roles), canEditMasterCatalogue);
  const [view, setView] = useState<View>('items');
  const [pendingCount, setPendingCount] = useState<number | null>(null);

  if (!mayEdit) return <Page narrow><Panel><p role="note" className="text-sm text-slate-700">{t('Platform administrators only.')}</p></Panel></Page>;
  return (
    <Page lang={language} data-testid="master-catalogue-platform">
      <PageHeader title={t('Master catalogue')} subtitle={t('One shared list of drugs, lab tests, imaging and services that facilities pick from.')} />
      {!api ? <Panel><p role="status" className="text-sm text-slate-700">{t('The platform service is not enabled for this account.')}</p></Panel> : (
        <>
          <Segmented<View> label={t('Master catalogue')} value={view} onChange={setView}
            options={[{ value: 'items', label: t('Items') }, { value: 'proposals', label: t('Proposals'), count: pendingCount ?? undefined }]} />
          {view === 'items' ? <ItemsView api={api} t={t} language={language} /> : <ProposalsView api={api} t={t} language={language} onPending={setPendingCount} />}
          {view === 'items' && <PendingCounter api={api} onPending={setPendingCount} />}
        </>
      )}
    </Page>
  );
};

/** Keeps the Proposals tab count fresh while the Items view is shown. */
const PendingCounter: React.FC<{ api: MasterCatalogueAdminApi; onPending: (n: number) => void }> = ({ api, onPending }) => {
  useEffect(() => { let live = true; api.listProposals({ status: 'pending', limit: 100 }).then((p) => { if (live) onPending(p.items.length); }, () => undefined); return () => { live = false; }; }, [api, onPending]);
  return null;
};

// ---- items ---------------------------------------------------------------------------------------------------------
const ItemsView: React.FC<{ api: MasterCatalogueAdminApi; t: McT; language: string }> = ({ api, t, language }) => {
  const [q, setQ] = useState('');
  const dq = useDebouncedValue(q.trim(), 250);
  const [type, setType] = useState<MasterItemType | ''>('');
  const [status, setStatus] = useState<MasterItemStatus | ''>('active');
  const [items, setItems] = useState<MasterItem[]>([]);
  const [cursor, setCursor] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [note, setNote] = useState<string | null>(null);
  const [editing, setEditing] = useState<MasterItem | 'new' | null>(null);
  const [importing, setImporting] = useState(false);
  const seq = useRef(0);

  const load = useCallback(async (after?: string) => {
    const mine = ++seq.current; setLoading(true);
    try {
      const p = await api.listItems({ q: dq || undefined, type: type || undefined, status: status || undefined, cursor: after, limit: 50 });
      if (mine !== seq.current) return;
      setItems((prev) => (after ? [...prev, ...p.items] : p.items)); setCursor(p.nextCursor); setError(null);
    } catch (e) { if (mine === seq.current) setError(toProblemInfo(e).message); }
    finally { if (mine === seq.current) setLoading(false); }
  }, [api, dq, type, status]);
  useEffect(() => { void load(); }, [load]);

  const saved = (m: string) => { setEditing(null); setImporting(false); setNote(m); void load(); };

  return (
    <Panel title={t('Items')} actions={<>
      <Button tone="plain" onClick={() => setImporting(true)}><Upload className="w-4 h-4" aria-hidden="true" />{t('Import items')}</Button>
      <Button onClick={() => setEditing('new')}><Plus className="w-4 h-4" aria-hidden="true" />{t('New item')}</Button>
    </>}>
      <Toolbar>
        <SearchInput value={q} onChange={setQ} label={t('Search')} />
        <select aria-label={t('Type')} value={type} onChange={(e) => setType(e.target.value as MasterItemType | '')} className="border border-slate-300 bg-white">
          <option value="">{t('All types')}</option>
          {MASTER_ITEM_TYPES.map((v) => <option key={v} value={v}>{t(TYPE_LABEL_PLURAL[v])}</option>)}
        </select>
        <select aria-label={t('Status')} value={status} onChange={(e) => setStatus(e.target.value as MasterItemStatus | '')} className="border border-slate-300 bg-white">
          <option value="">{t('All statuses')}</option>
          {(['active', 'deprecated', 'merged'] as const).map((v) => <option key={v} value={v}>{t(STATUS_LABEL[v])}</option>)}
        </select>
      </Toolbar>
      <div className="space-y-3">
        <Alert msg={error} />
        {note && <p role="status" className="text-sm text-emerald-800">{note}</p>}
        {items.length === 0 && !loading ? <EmptyState icon={<BookMarked className="w-6 h-6" />} title={t('No items match this search.')} action={<Button onClick={() => setEditing('new')}>{t('New item')}</Button>} /> : (
          <Table label={t('Items')}>
            <thead><tr><th scope="col">{t('Name')}</th><th scope="col">{t('Type')}</th><th scope="col">{t('Detail')}</th><th scope="col">{t('Also known as')}</th><th scope="col">{t('Status')}</th><th scope="col"><span className="sr-only">{t('Action')}</span></th></tr></thead>
            <tbody>
              {items.map((it) => (
                <tr key={it.id} data-testid="master-row">
                  <td className="text-slate-900 font-medium">{it.name}</td>
                  <td className="text-slate-600">{t(TYPE_LABEL[it.type])}</td>
                  <td className="text-slate-600">{masterItemDetail(it) || '-'}</td>
                  <td className="text-xs text-slate-600">{it.synonyms.join(', ') || '-'}</td>
                  <td><Badge tone={STATUS_TONE[it.status]}>{t(STATUS_LABEL[it.status])}</Badge></td>
                  <td className="text-right"><Button size="sm" tone="plain" onClick={() => setEditing(it)} aria-label={`${t('Edit')} ${it.name}`}>{t('Edit')}</Button></td>
                </tr>
              ))}
            </tbody>
          </Table>
        )}
        {cursor && <div className="flex justify-center"><Button tone="plain" busy={loading} onClick={() => void load(cursor)}>{t('Load more')}</Button></div>}
      </div>
      {editing && <ItemDialog api={api} t={t} language={language} item={editing === 'new' ? null : editing} onClose={() => setEditing(null)} onSaved={saved} />}
      {importing && <ImportDialog api={api} t={t} onClose={() => setImporting(false)} onSaved={saved} />}
    </Panel>
  );
};

interface Draft { type: MasterItemType; name: string; synonyms: string; fields: Partial<Record<FieldKey, string>> }
const draftOf = (i: MasterItem | null, seed?: Partial<Draft>): Draft => ({
  type: i?.type ?? seed?.type ?? 'drug', name: i?.name ?? seed?.name ?? '', synonyms: i ? i.synonyms.join(', ') : seed?.synonyms ?? '',
  fields: i ? Object.fromEntries((Object.keys(FIELD_LABEL) as FieldKey[]).map((k) => [k, i[k] ?? ''])) : seed?.fields ?? {},
});
export function requestOf(d: Draft): MasterItemRequest {
  const out: MasterItemRequest = { type: d.type, name: d.name.trim(), synonyms: d.synonyms.split(',').map((s) => s.trim()).filter(Boolean) };
  for (const k of TYPE_FIELDS[d.type]) { const v = d.fields[k]?.trim(); if (v) out[k] = v; }
  return out;
}

const DraftFields: React.FC<{ d: Draft; set: (d: Draft) => void; t: McT; lockType?: boolean }> = ({ d, set, t, lockType }) => (
  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
    <FormField label={t('Type')}>{(p) => (
      <select {...p} disabled={lockType} className={`${controlCls} h-10`} value={d.type} onChange={(e) => set({ ...d, type: e.target.value as MasterItemType })}>
        {MASTER_ITEM_TYPES.map((v) => <option key={v} value={v}>{t(TYPE_LABEL[v])}</option>)}
      </select>)}</FormField>
    <FormField label={t('Name')} required>{(p) => <input {...p} className={`${controlCls} h-10`} value={d.name} onChange={(e) => set({ ...d, name: e.target.value })} />}</FormField>
    {TYPE_FIELDS[d.type].map((k) => (
      <FormField key={k} label={t(FIELD_LABEL[k])}>{(p) => <input {...p} className={`${controlCls} h-10`} value={d.fields[k] ?? ''} onChange={(e) => set({ ...d, fields: { ...d.fields, [k]: e.target.value } })} />}</FormField>
    ))}
    <div className="sm:col-span-2"><FormField label={t('Synonyms (comma separated)')}>{(p) => <input {...p} className={`${controlCls} h-10`} value={d.synonyms} onChange={(e) => set({ ...d, synonyms: e.target.value })} />}</FormField></div>
  </div>
);

const ItemDialog: React.FC<{ api: MasterCatalogueAdminApi; t: McT; language: string; item: MasterItem | null; onClose: () => void; onSaved: (m: string) => void }> = ({ api, t, language, item, onClose, onSaved }) => {
  const [d, setD] = useState<Draft>(() => draftOf(item));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [mergeOpen, setMergeOpen] = useState(false);
  const [history, setHistory] = useState<MasterHistoryEntry[] | null>(null);
  const key = useRef(newIdempotencyKey());
  const run = async (fn: () => Promise<unknown>) => {
    setBusy(true); setError(null);
    try { await fn(); onSaved(t('Saved.')); }
    catch (e) { const p = toProblemInfo(e); setError(p.kind === 'conflict' && !item ? t('An item with this name already exists.') : p.message); }
    finally { setBusy(false); }
  };
  const save = (e: React.FormEvent) => {
    e.preventDefault();
    if (!d.name.trim()) { setError(t('Name is required.')); return; }
    const req = requestOf(d);
    void run(() => (item ? api.updateItem(item.id, { ...req, version: item.version }) : api.createItem(req, key.current)));
  };
  const picker = useMemo(() => adminSearch(api), [api]);

  return (
    <Dialog title={item ? t('Edit item') : t('New item')} onClose={onClose} wide>
      <form onSubmit={save} className="space-y-4">
        <DraftFields d={d} set={setD} t={t} lockType={!!item} />
        <Alert msg={error} />
        {item && item.status !== 'merged' && (
          <div className="flex flex-wrap gap-2 border-t border-slate-200/70 pt-4">
            {item.status === 'active'
              ? <Button tone="plain" disabled={busy} onClick={() => void run(() => api.updateItem(item.id, { version: item.version, status: 'deprecated' }))}>{t('Deprecate')}</Button>
              : <Button tone="plain" disabled={busy} onClick={() => void run(() => api.updateItem(item.id, { version: item.version, status: 'active' }))}>{t('Reactivate')}</Button>}
            <Button tone="plain" disabled={busy} onClick={() => setMergeOpen((v) => !v)}>{t('Merge into…')}</Button>
            <Button tone="ghost" disabled={busy} onClick={() => void api.history(item.id, { limit: 20 }).then((p) => setHistory(p.items), (e) => setError(toProblemInfo(e).message))}>{t('History')}</Button>
          </div>
        )}
        {item && mergeOpen && (
          <MasterItemPicker api={picker} type={item.type} showScore={false} takenIds={new Set([item.id])} language={language} label={t('Merge into…')}
            onSelect={(c) => void run(() => api.mergeItem(item.id, c.item.id))} />
        )}
        {history && (
          <ul className="text-xs text-slate-600 space-y-1" aria-label={t('History')}>
            {history.map((h) => <li key={h.version}>{t('Version')} {h.version} · {h.action} · {h.actor} · {fmt(h.at, language)}</li>)}
          </ul>
        )}
        <div className="flex justify-end gap-2">
          <Button tone="plain" onClick={onClose}>{t('Cancel')}</Button>
          <Button type="submit" busy={busy}>{t('Save')}</Button>
        </div>
      </form>
    </Dialog>
  );
};

const ImportDialog: React.FC<{ api: MasterCatalogueAdminApi; t: McT; onClose: () => void; onSaved: (m: string) => void }> = ({ api, t, onClose, onSaved }) => {
  const [src, setSrc] = useState<{ csv?: string; xlsxBase64?: string } | null>(null);
  const [check, setCheck] = useState<MasterImportResult | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const choose = async (f: File | undefined) => {
    if (!f) return; setError(null); setCheck(null);
    if (f.size > MAX_IMPORT_BYTES) { setError(t('The file is larger than 2 MB.')); return; }
    setBusy(true);
    try { const { csv, xlsxBase64 } = await readImportFile(f); setSrc({ csv, xlsxBase64 }); setCheck(await api.importItems({ csv, xlsxBase64, dryRun: true })); }
    catch (e) { setError(toProblemInfo(e).message); } finally { setBusy(false); }
  };
  const commit = async () => {
    if (!src) return; setBusy(true); setError(null);
    try { const r = await api.importItems({ ...src, dryRun: false }); onSaved(t('Imported: {c} new, {s} synonyms added, {d} duplicates, {r} rejected.', { c: r.created, s: r.synonymsAdded, d: r.duplicates, r: r.rejected })); }
    catch (e) { setError(toProblemInfo(e).message); } finally { setBusy(false); }
  };
  return (
    <Dialog title={t('Import items')} onClose={onClose}>
      <FormField label={t('Choose a file')} hint="type, name, strength, form, route, synonyms…">{(p) => <input {...p} type="file" accept=".xlsx,.xls,.csv,text/csv" className="text-sm" onChange={(e) => void choose(e.target.files?.[0])} />}</FormField>
      <Alert msg={error} />
      {check && (
        <div role="status" className="text-sm text-slate-700 space-y-2">
          <p>{t('Check: {c} new, {s} synonyms added, {d} duplicates, {r} rejected.', { c: check.created, s: check.synonymsAdded, d: check.duplicates, r: check.rejected })}</p>
          {check.rejects.length > 0 && <ul className="text-xs text-red-700">{check.rejects.slice(0, 10).map((r) => <li key={r.row}>{t('Row')} {r.row}: {r.reason}</li>)}</ul>}
        </div>
      )}
      <div className="flex justify-end gap-2">
        <Button tone="plain" onClick={onClose}>{t('Cancel')}</Button>
        <Button onClick={() => void commit()} busy={busy} disabled={!check}>{t('Import now')}</Button>
      </div>
    </Dialog>
  );
};

// ---- proposals -----------------------------------------------------------------------------------------------------
const PROPOSAL_TONE = { pending: 'warn', accepted: 'ok', merged: 'info', rejected: 'neutral' } as const;
const PROPOSAL_LABEL = { pending: 'Pending', accepted: 'Accepted', merged: 'Merged', rejected: 'Rejected' } as const;

const ProposalsView: React.FC<{ api: MasterCatalogueAdminApi; t: McT; language: string; onPending: (n: number) => void }> = ({ api, t, language, onPending }) => {
  const [status, setStatus] = useState<ProposalStatus>('pending');
  const [items, setItems] = useState<Proposal[]>([]);
  const [cursor, setCursor] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [note, setNote] = useState<string | null>(null);
  const [open, setOpen] = useState<Proposal | null>(null);
  const load = useCallback(async (after?: string) => {
    try {
      const p = await api.listProposals({ status, cursor: after, limit: 50 });
      setItems((prev) => (after ? [...prev, ...p.items] : p.items)); setCursor(p.nextCursor); setError(null);
      if (status === 'pending' && !after) onPending(p.items.length);
    } catch (e) { setError(toProblemInfo(e).message); }
  }, [api, status, onPending]);
  useEffect(() => { void load(); }, [load]);

  return (
    <>
      {status === 'pending' && <StatGrid><StatTile label={t('Pending proposals')} value={items.length} tone={items.length ? 'warn' : 'neutral'} /></StatGrid>}
      <Panel title={t('Proposals')} actions={
        <select aria-label={t('Status')} value={status} onChange={(e) => setStatus(e.target.value as ProposalStatus)} className="h-10 rounded-lg px-2 text-sm border border-slate-300 bg-white">
          {(['pending', 'accepted', 'merged', 'rejected'] as const).map((v) => <option key={v} value={v}>{t(PROPOSAL_LABEL[v])}</option>)}
        </select>}>
        <div className="space-y-3">
          <Alert msg={error} />
          {note && <p role="status" className="text-sm text-emerald-800">{note}</p>}
          {items.length === 0 ? <EmptyState title={t('No proposals waiting.')} /> : (
            <Table label={t('Proposals')}>
              <thead><tr><th scope="col">{t('Proposed name')}</th><th scope="col">{t('Type')}</th><th scope="col">{t('Facility')}</th><th scope="col">{t('Received')}</th><th scope="col">{t('Status')}</th><th scope="col"><span className="sr-only">{t('Action')}</span></th></tr></thead>
              <tbody>
                {items.map((p) => (
                  <tr key={p.id} data-testid="proposal-row">
                    <td className="text-slate-900 font-medium">{p.proposedName}{p.detail && <span className="block text-xs text-slate-500">{p.detail}</span>}</td>
                    <td className="text-slate-600">{t(TYPE_LABEL[p.type])}</td>
                    <td className="text-slate-600">{p.tenantId}</td>
                    <td className="text-slate-600 tabular-nums">{fmt(p.createdAt, language)}</td>
                    <td><Badge tone={PROPOSAL_TONE[p.status]}>{t(PROPOSAL_LABEL[p.status])}</Badge></td>
                    <td className="text-right">{p.status === 'pending' && <Button size="sm" onClick={() => setOpen(p)} aria-label={`${t('Proposal')}: ${p.proposedName}`}>{t('Proposal')}</Button>}</td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
          {cursor && <div className="flex justify-center"><Button tone="plain" onClick={() => void load(cursor)}>{t('Load more')}</Button></div>}
        </div>
        {open && <DecisionDialog api={api} t={t} language={language} proposal={open} onClose={() => setOpen(null)} onDone={(m) => { setOpen(null); setNote(m); void load(); }} />}
      </Panel>
    </>
  );
};

type DecisionMode = 'accept' | 'merge' | 'reject';
const DecisionDialog: React.FC<{ api: MasterCatalogueAdminApi; t: McT; language: string; proposal: Proposal; onClose: () => void; onDone: (m: string) => void }> = ({ api, t, language, proposal, onClose, onDone }) => {
  const [mode, setMode] = useState<DecisionMode>('accept');
  const [d, setD] = useState<Draft>(() => draftOf(null, { type: proposal.type, name: proposal.proposedName }));
  const [target, setTarget] = useState<MasterItem | null>(null);
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const picker = useMemo(() => adminSearch(api), [api]);

  const submit = async () => {
    setError(null);
    if (mode === 'accept' && !d.name.trim()) { setError(t('Name is required.')); return; }
    if (mode === 'merge' && !target) { setError(t('Choose a match')); return; }
    setBusy(true);
    try {
      await api.decide(proposal.id, mode === 'accept' ? { action: 'accept', item: requestOf(d), note: note.trim() || undefined }
        : mode === 'merge' ? { action: 'merge', masterItemId: target!.id, note: note.trim() || undefined }
        : { action: 'reject', note: note.trim() || undefined });
      onDone(t('Saved.'));
    } catch (e) { setError(toProblemInfo(e).message); } finally { setBusy(false); }
  };

  return (
    <Dialog title={`${t('Proposal')}: ${proposal.proposedName}`} onClose={onClose} wide>
      <p className="text-sm text-slate-600">{proposal.tenantId} · {t(TYPE_LABEL[proposal.type])}{proposal.detail ? ` · ${proposal.detail}` : ''}</p>
      <Segmented<DecisionMode> label={t('Action')} value={mode} onChange={setMode}
        options={[{ value: 'accept', label: t('Accept as new') }, { value: 'merge', label: t('Merge into existing') }, { value: 'reject', label: t('Reject') }]} />
      {mode === 'accept' && <DraftFields d={d} set={setD} t={t} lockType />}
      {mode === 'merge' && (
        <div className="space-y-2">
          <MasterItemPicker api={picker} type={proposal.type} showScore={false} language={language} clearOnSelect={false} onSelect={(c) => setTarget(c.item)} />
          {target && <p className="text-sm text-slate-800">{t('Merge')}: <span className="font-medium">{target.name}</span> <span className="text-slate-500">{masterItemDetail(target)}</span></p>}
        </div>
      )}
      <FormField label={t('Note (optional)')}>{(p) => <textarea {...p} rows={2} className={controlCls} value={note} onChange={(e) => setNote(e.target.value)} />}</FormField>
      <Alert msg={error} />
      <div className="flex justify-end gap-2">
        <Button tone="plain" onClick={onClose}>{t('Cancel')}</Button>
        <Button tone={mode === 'reject' ? 'danger' : 'primary'} busy={busy} onClick={() => void submit()}>
          {mode === 'accept' ? t('Accept as new') : mode === 'merge' ? t('Merge') : t('Reject')}
        </Button>
      </div>
    </Dialog>
  );
};
