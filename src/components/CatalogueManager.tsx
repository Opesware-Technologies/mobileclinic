/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Clinic catalogue management (D730-D749): medications, lab tests, imaging, services, beds and tariff prices, with create / edit and
 * CSV / JSON import. Flag api.revenue_cycle OFF: nothing happens here (existing pricing screens are untouched). Flag ON: the server holds
 * the catalogue; only the admin role may change it (others read). The server has no dry-run mode for the import, so the PREVIEW is computed
 * in the browser against the current catalogue and the real import is disabled until a preview of exactly this data exists.
 * No price or tariff is ever invented: items without a tariff code are flagged "unpriced".
 */
import React, { useCallback, useMemo, useState } from 'react';
import { BookOpen, AlertTriangle } from 'lucide-react';
import type { AppRole } from '../types/index.ts';
import { useModuleApi } from '../api/moduleSource';
import { collectAll, newIdempotencyKey, toProblemInfo } from '../api/apiCommon';
import { usePolling } from '../api/usePolling';
import {
  createWorkflowApi, CATALOGUE_KINDS, TARIFF_CATEGORIES, type CatalogueImportRow, type CatalogueItem, type CatalogueKind, type TariffCategory, type TariffPrice, type WorkflowApi,
} from '../api/workflowApi';
import { wfT, type WfLanguage } from '../i18n/workflowScreens';
import { problemText } from './DeskQueue';
import { PricingMoneyPanel } from './PricingMoneyPanel';
import { anyRole, effectiveRoles } from '../auth/effectiveRoles';
import { Badge, Button } from './ui';
import { createMasterCatalogueApi, masterTypeForKind, type LinkedCatalogueItem, type MasterCatalogueApi, type AutoLinkResult } from '../api/masterCatalogueApi';
import { mcT } from '../i18n/masterCatalogue';
import { CatalogueAddBar } from './master/CatalogueAddBar';
import { MasterItemPicker, MasterStatusBadge } from './master/MasterItemPicker';

/** Mirrors the server (CatalogueService.WRITE_ROLES). */
export const canManageCatalogue = (role: AppRole) => role === 'admin';
export const MAX_IMPORT_ROWS = 2000;

const KIND_LABEL: Record<CatalogueKind, string> = { medication: 'Medications', lab_test: 'Lab tests', imaging: 'Imaging', service: 'Services', bed: 'Beds', package: 'Packages' };
type TabId = CatalogueKind | 'tariffs' | 'import' | 'pricing';

// ---- pure import helpers (exported for tests) ---------------------------------------------------------------------
export function splitCsvLine(line: string): string[] {
  const out: string[] = []; let cur = ''; let q = false;
  for (let i = 0; i < line.length; i++) {
    const c = line[i];
    if (q) { if (c === '"' && line[i + 1] === '"') { cur += '"'; i++; } else if (c === '"') q = false; else cur += c; }
    else if (c === '"') q = true; else if (c === ',') { out.push(cur); cur = ''; } else cur += c;
  }
  out.push(cur);
  return out.map((s) => s.trim());
}

export interface ParsedImport { rows: CatalogueImportRow[]; errors: string[] }

/** Parses CSV (header kind,code,name,tariffCode[,active]) or a JSON array / {items:[...]}. Validation only; nothing is guessed or defaulted. */
export function parseCatalogueImport(text: string): ParsedImport {
  const errors: string[] = [];
  const rows: CatalogueImportRow[] = [];
  const src = text.trim();
  if (!src) return { rows, errors: ['Nothing to import.'] };
  let raw: Array<Record<string, unknown>> = [];
  if (src.startsWith('[') || src.startsWith('{')) {
    try {
      const j = JSON.parse(src);
      raw = Array.isArray(j) ? j : Array.isArray(j?.items) ? j.items : [];
      if (!raw.length) errors.push('JSON must be an array of rows or an object with an "items" array.');
    } catch { errors.push('The JSON could not be parsed.'); }
  } else {
    const lines = src.split(/\r?\n/).filter((l) => l.trim());
    const header = splitCsvLine(lines[0]).map((h) => h.toLowerCase());
    const need = ['kind', 'code', 'name'];
    if (need.some((n) => !header.includes(n))) errors.push('CSV header must contain kind, code, name (and optionally tariffCode, active).');
    else raw = lines.slice(1).map((l) => { const c = splitCsvLine(l); const o: Record<string, unknown> = {}; header.forEach((h, i) => { o[h === 'tariffcode' ? 'tariffCode' : h] = c[i] ?? ''; }); return o; });
  }
  if (raw.length > MAX_IMPORT_ROWS) errors.push(`At most ${MAX_IMPORT_ROWS} rows per import.`);
  const seen = new Set<string>();
  raw.forEach((r, idx) => {
    const n = idx + 1;
    if (r == null || typeof r !== 'object' || Array.isArray(r)) { errors.push(`Row ${n}: must be an object with kind, code and name.`); return; }
    const kind = String(r.kind ?? '').trim() as CatalogueKind;
    const code = String(r.code ?? '').trim();
    const name = String(r.name ?? '').trim();
    if (!CATALOGUE_KINDS.includes(kind)) { errors.push(`Row ${n}: kind must be one of ${CATALOGUE_KINDS.join(', ')}.`); return; }
    if (!code || !name) { errors.push(`Row ${n}: code and name are required.`); return; }
    const k = `${kind}|${code.toLowerCase()}`;
    if (seen.has(k)) { errors.push(`Row ${n}: duplicate ${kind} code ${code} in this file.`); return; }
    seen.add(k);
    const tariff = r.tariffCode == null ? '' : String(r.tariffCode).trim();
    const row: CatalogueImportRow = { kind, code, name, tariffCode: tariff || null };
    if (r.active !== undefined && r.active !== '' && r.active !== null) {
      const a = String(r.active).trim().toLowerCase();
      if (a === 'true' || a === '1' || a === 'yes') row.active = true; else if (a === 'false' || a === '0' || a === 'no') row.active = false;
      else { errors.push(`Row ${n}: active must be true or false.`); return; }
    }
    rows.push(row);
  });
  return { rows, errors };
}

export interface ImportPreview { created: number; updated: number; unchanged: number }
/** Mirrors the documented upsert by (kind, code, case-insensitive): what the real import would do to the current catalogue. */
export function previewImport(rows: CatalogueImportRow[], existing: CatalogueItem[]): ImportPreview {
  const idx = new Map(existing.map((e) => [`${e.kind}|${e.code.toLowerCase()}`, e]));
  const p = { created: 0, updated: 0, unchanged: 0 };
  for (const r of rows) {
    const e = idx.get(`${r.kind}|${r.code.toLowerCase()}`);
    if (!e) { p.created++; continue; }
    const same = e.name === r.name && (e.tariffCode ?? null) === (r.tariffCode ?? null) && (r.active == null || e.active === r.active);
    if (same) p.unchanged++; else p.updated++;
  }
  return p;
}

// ---- component ----------------------------------------------------------------------------------------------------
export const CatalogueManager: React.FC<{ role: AppRole; roles?: readonly AppRole[]; language?: WfLanguage }> = ({ role, roles, language = 'en' }) => {
  const t = wfT(language);
  const api = useModuleApi('revenue_cycle', createWorkflowApi);
  const master = useModuleApi('revenue_cycle', createMasterCatalogueApi);
  const mayManage = anyRole(effectiveRoles(role, roles), canManageCatalogue);
  const [tab, setTab] = useState<TabId>('medication');
  const tabs: TabId[] = [...CATALOGUE_KINDS, 'tariffs', ...(mayManage ? (['import', 'pricing'] as TabId[]) : [])];

  return (
    <section className="max-w-6xl mx-auto p-4 md:p-6 space-y-4 text-sm" lang={language} aria-labelledby="catalogue-title" data-testid="catalogue">
      <h1 id="catalogue-title" className="text-lg font-bold flex items-center gap-2"><BookOpen className="w-5 h-5 text-teal-700" aria-hidden="true" />{t('Clinic catalogue')}</h1>
      {!api && <div role="status" className="p-3 rounded-xl border bg-slate-50">{t('The server catalogue is not enabled for this clinic. Pricing keeps working on the existing screens.')}</div>}
      {api && (
        <>
          {!mayManage && <p role="note" className="text-xs p-2 rounded border bg-slate-50">{t('Read-only: only an administrator can change the catalogue.')}</p>}
          <div role="tablist" aria-label={t('Clinic catalogue')} className="flex flex-wrap gap-1">
            {tabs.map((id) => (
              <button key={id} role="tab" type="button" aria-selected={tab === id} onClick={() => setTab(id)}
                className={`px-3 py-1.5 rounded-lg border text-xs font-semibold ${tab === id ? 'bg-teal-700 text-white' : ''}`}>
                {id === 'tariffs' ? t('Tariffs') : id === 'import' ? t('Import') : id === 'pricing' ? t('Pricing and journal') : t(KIND_LABEL[id])}
              </button>
            ))}
          </div>
          <div role="tabpanel">
            {tab === 'tariffs' ? <TariffPanel api={api} mayManage={mayManage} t={t} />
              : tab === 'import' ? <ImportPanel api={api} t={t} />
              : tab === 'pricing' ? <PricingMoneyPanel language={language} />
              : <ItemsPanel key={tab} api={api} master={master} kind={tab} mayManage={mayManage} t={t} language={language} />}
          </div>
        </>
      )}
    </section>
  );
};

const field = 'border rounded px-2 py-1 w-full';
const Err: React.FC<{ msg: string | null }> = ({ msg }) => (msg ? <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{msg}</div> : null);

const ItemsPanel: React.FC<{ api: WorkflowApi; master: MasterCatalogueApi | null; kind: CatalogueKind; mayManage: boolean; t: (s: string) => string; language: string }> = ({ api, master, kind, mayManage, t, language }) => {
  const mt = mcT(language);
  const masterType = masterTypeForKind(kind);
  const withMaster = !!master && !!masterType;
  const [linking, setLinking] = useState<LinkedCatalogueItem | null>(null);
  const [auto, setAuto] = useState<AutoLinkResult | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const load = useMemo(() => () => collectAll((cursor) => api.listCatalogue({ kind, cursor, limit: 200 })), [api, kind]);
  const poll = usePolling(load, { baseMs: 60_000 });
  const [code, setCode] = useState(''); const [name, setName] = useState(''); const [tariff, setTariff] = useState('');
  const [editing, setEditing] = useState<CatalogueItem | null>(null);
  const [eName, setEName] = useState(''); const [eTariff, setETariff] = useState(''); const [eActive, setEActive] = useState(true);
  const [error, setError] = useState<string | null>(null); const [note, setNote] = useState<string | null>(null);
  const [key, setKey] = useState<{ fp: string; k: string } | null>(null);

  const create = async (e: React.FormEvent) => {
    e.preventDefault(); setError(null); setNote(null);
    if (!code.trim() || !name.trim()) return setError(t('Code and name are required.'));
    const input = { kind, code: code.trim(), name: name.trim(), tariffCode: tariff.trim() || null };
    const fp = JSON.stringify(input);
    const k = key && key.fp === fp ? key.k : newIdempotencyKey(); // same input retried => same Idempotency-Key
    setKey({ fp, k });
    try { await api.createCatalogueItem(input, k); setKey(null); setCode(''); setName(''); setTariff(''); setNote(t('Saved.')); poll.refresh(); }
    catch (err) { setError(problemText(toProblemInfo(err), t)); }
  };
  const save = async (e: React.FormEvent) => {
    e.preventDefault(); if (!editing) return; setError(null); setNote(null);
    try {
      await api.updateCatalogueItem(editing.id, { version: editing.version, name: eName.trim() || null, tariffCode: eTariff.trim(), active: eActive });
      setEditing(null); setNote(t('Saved.')); poll.refresh();
    } catch (err) { setError(problemText(toProblemInfo(err), t)); }
  };

  const items = (poll.data ?? []) as LinkedCatalogueItem[];
  const taken = useMemo(() => new Set(items.map((i) => i.masterItemId).filter((x): x is string => !!x)), [items]);
  const masterCall = async (id: string, fn: () => Promise<string | void>, ok: string) => {
    setBusyId(id); setError(null); setNote(null);
    try { const msg = await fn(); setNote(msg || ok); poll.refresh(); } catch (err) { setError(problemText(toProblemInfo(err), t)); } finally { setBusyId(null); }
  };
  const runAuto = (dryRun: boolean) => master && masterCall('auto', async () => {
    const r = await master.autoLink(dryRun);
    setAuto(dryRun ? r : null);
    return dryRun ? '' : mt('Auto-linked: {l} linked, {p} proposed, {r} need review.', { l: r.linked, p: r.proposed, r: r.review });
  }, '');
  return (
    <div className="space-y-3">
      {poll.error && <Err msg={problemText(poll.error, t)} />}
      <Err msg={error} />
      {note && <div role="status" className="p-2 rounded border border-emerald-300 bg-emerald-50 text-xs">{note}</div>}
      <table className="w-full border text-left" aria-label={t(KIND_LABEL[kind])}>
        <thead><tr className="bg-slate-50 text-xs">
          <th scope="col" className="p-2">{t('Code')}</th><th scope="col" className="p-2">{t('Name')}</th><th scope="col" className="p-2">{t('Tariff code')}</th>
          <th scope="col" className="p-2">{t('Active')}</th>{withMaster && <th scope="col" className="p-2">{mt('Catalogue match')}</th>}{mayManage && <th scope="col" className="p-2">{t('Actions')}</th>}
        </tr></thead>
        <tbody>
          {items.length === 0 && !poll.loading && <tr><td colSpan={6} className="p-3 text-slate-500">{t('Nothing in this list yet.')}</td></tr>}
          {items.map((it) => (
            <tr key={it.id} className="border-t" data-testid="catalogue-row">
              <td className="p-2">{it.code}</td><td className="p-2">{it.name}</td>
              <td className="p-2">{it.tariffCode ? it.tariffCode : <span className="inline-flex items-center gap-1 text-amber-800 font-semibold"><AlertTriangle className="w-3 h-3" aria-hidden="true" />{t('UNPRICED')}</span>}</td>
              <td className="p-2">{it.active ? t('Yes') : t('No')}</td>
              {withMaster && <td className="p-2"><span className="flex flex-wrap items-center gap-1.5"><MasterStatusBadge status={it.masterStatus} language={language} />{it.masterName && <span className="text-xs text-slate-600">{it.masterName}</span>}</span></td>}
              {mayManage && <td className="p-2"><span className="flex flex-wrap gap-1.5"><button type="button" className="px-2 py-1 border rounded text-xs" aria-label={`${t('Edit')} ${it.code}`}
                onClick={() => { setEditing(it); setEName(it.name); setETariff(it.tariffCode ?? ''); setEActive(it.active); }}>{t('Edit')}</button>
                {withMaster && (it.masterStatus === 'linked'
                  ? <Button size="sm" tone="plain" busy={busyId === it.id} aria-label={`${mt('Unlink')} ${it.code}`} onClick={() => void masterCall(it.id, async () => { await master!.unlink(it.id); }, mt('Saved.'))}>{mt('Unlink')}</Button>
                  : it.masterStatus !== 'pending_review' && <Button size="sm" tone="plain" busy={busyId === it.id} aria-label={`${mt('Link')} ${it.code}`} onClick={() => setLinking(it)}>{mt('Link')}</Button>)}
              </span></td>}
            </tr>
          ))}
        </tbody>
      </table>
      {mayManage && editing && (
        <form onSubmit={save} className="p-3 border rounded-xl space-y-2" aria-label={`${t('Edit')} ${editing.code}`}>
          <label className="block text-xs font-semibold">{t('Name')}<input className={field} value={eName} onChange={(e) => setEName(e.target.value)} /></label>
          <label className="block text-xs font-semibold">{t('Tariff code')}<input className={field} value={eTariff} onChange={(e) => setETariff(e.target.value)} /></label>
          <label className="flex gap-2 text-xs font-semibold"><input type="checkbox" checked={eActive} onChange={(e) => setEActive(e.target.checked)} />{t('Active')}</label>
          <div className="flex gap-2"><button type="submit" className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold">{t('Save')}</button>
            <button type="button" className="px-3 py-1.5 rounded-lg border text-xs" onClick={() => setEditing(null)}>{t('Cancel')}</button></div>
        </form>
      )}
      {mayManage && withMaster && (
        <div className="p-3 border rounded-xl space-y-2" data-testid="catalogue-add-master">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 className="font-bold">{mt('Add from catalogue')}</h2>
            <Button size="sm" tone="plain" busy={busyId === 'auto'} onClick={() => void runAuto(true)} data-testid="auto-link">{mt('Auto-link existing items')}</Button>
          </div>
          {auto && (
            <div role="status" className="flex flex-wrap items-center gap-2 text-xs" data-testid="auto-link-preview">
              <span>{mt('Auto-link preview: {l} will be linked, {p} proposed, {r} need review, {u} unchanged.', { l: auto.linked, p: auto.proposed, r: auto.review, u: auto.unchanged })}</span>
              <Button size="sm" onClick={() => void runAuto(false)}>{mt('Apply auto-link')}</Button>
              <Button size="sm" tone="ghost" onClick={() => setAuto(null)}>{mt('Cancel')}</Button>
            </div>
          )}
          <CatalogueAddBar master={master!} workflow={api} type={masterType!} takenIds={taken} language={language}
            onChanged={(m) => { setError(null); setNote(m); poll.refresh(); }} onError={(m) => { setNote(null); setError(m); }} />
        </div>
      )}
      {linking && master && masterType && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4" role="presentation">
          <div role="dialog" aria-modal="true" aria-label={`${mt('Link to catalogue item')}: ${linking.name}`} className="w-full max-w-lg rounded-2xl bg-white p-5 space-y-4 shadow-xl"
            onKeyDown={(e) => { if (e.key === 'Escape') setLinking(null); }}>
            <h2 className="text-base font-semibold text-slate-900">{mt('Link to catalogue item')}</h2>
            <p className="text-sm text-slate-700">{linking.name} <Badge tone="warn">{mt('Unmatched')}</Badge></p>
            <MasterItemPicker api={master} type={masterType} takenIds={taken} language={language}
              onSelect={(c) => { const it = linking; setLinking(null); void masterCall(it.id, async () => { await master.link(it.id, c.item.id); }, mt('Saved.')); }}
              onPropose={() => { const it = linking; setLinking(null); void masterCall(it.id, async () => { await master.propose(it.id); }, mt('Sent to the platform team for review.')); }} />
            <div className="flex justify-end"><Button tone="plain" onClick={() => setLinking(null)}>{mt('Cancel')}</Button></div>
          </div>
        </div>
      )}
      {mayManage && !withMaster && (
        <form onSubmit={create} className="p-3 border rounded-xl space-y-2" aria-label={t('Add an item')}>
          <h2 className="font-bold">{t('Add an item')}</h2>
          <label className="block text-xs font-semibold">{t('Code')}<input className={field} value={code} onChange={(e) => setCode(e.target.value)} /></label>
          <label className="block text-xs font-semibold">{t('Name')}<input className={field} value={name} onChange={(e) => setName(e.target.value)} /></label>
          <label className="block text-xs font-semibold">{t('Tariff code (optional)')}<input className={field} value={tariff} onChange={(e) => setTariff(e.target.value)} /></label>
          <button type="submit" className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold">{t('Add')}</button>
        </form>
      )}
    </div>
  );
};

const TariffPanel: React.FC<{ api: WorkflowApi; mayManage: boolean; t: (s: string) => string }> = ({ api, mayManage, t }) => {
  const load = useMemo(() => () => collectAll((cursor) => api.listTariffs({ cursor, limit: 200 })), [api]);
  const poll = usePolling(load, { baseMs: 60_000 });
  const [f, setF] = useState({ category: 'consultation' as TariffCategory, code: '', name: '', price: '', copay: '0', subsidized: '', ledgerCode: '', ledgerName: '', exempt: false });
  const [editing, setEditing] = useState<TariffPrice | null>(null); const [ePrice, setEPrice] = useState('');
  const [error, setError] = useState<string | null>(null); const [note, setNote] = useState<string | null>(null);
  const [key, setKey] = useState<{ fp: string; k: string } | null>(null);
  const whole = (s: string) => /^\d+$/.test(s.trim());

  const create = async (e: React.FormEvent) => {
    e.preventDefault(); setError(null); setNote(null);
    if (!f.code.trim() || !f.name.trim() || !f.ledgerCode.trim() || !f.ledgerName.trim()) return setError(t('Tariff code, name and ledger account are required.'));
    if (!whole(f.price) || !whole(f.subsidized) || !whole(f.copay) || Number(f.copay) > 100) return setError(t('Prices are whole XAF amounts (no decimals); co-pay is 0 to 100.'));
    const input = { category: f.category, minsanteTariffCode: f.code.trim(), name: f.name.trim(), standardPriceXaf: Number(f.price), cnpsCoPayPercentage: Number(f.copay),
      subsidizedPriceXaf: Number(f.subsidized), ledgerAccountCode: f.ledgerCode.trim(), ledgerAccountName: f.ledgerName.trim(), isTaxExempt: f.exempt };
    const fp = JSON.stringify(input); const k = key && key.fp === fp ? key.k : newIdempotencyKey(); setKey({ fp, k });
    try { await api.createTariff(input, k); setKey(null); setNote(t('Proposed. A second admin must approve it before it is used.')); poll.refresh(); } catch (err) { setError(problemText(toProblemInfo(err), t)); }
  };
  const save = async (e: React.FormEvent) => {
    e.preventDefault(); if (!editing) return; setError(null);
    if (!whole(ePrice)) return setError(t('Prices are whole XAF amounts (no decimals); co-pay is 0 to 100.'));
    try { await api.updateTariff(editing.id, { version: editing.version, standardPriceXaf: Number(ePrice) }); setEditing(null); setNote(t('Proposed. A second admin must approve it before it is used.')); poll.refresh(); }
    catch (err) { setError(problemText(toProblemInfo(err), t)); }
  };
  const loadChanges = useMemo(() => () => collectAll((cursor) => api.listTariffChanges({ status: 'draft', cursor, limit: 100 })), [api]);
  const changes = usePolling(loadChanges, { baseMs: 60_000 });
  const [decisionNote, setDecisionNote] = useState<Record<string, string>>({});
  const [retireReason, setRetireReason] = useState('');
  const decide = async (id: string, approve: boolean) => {
    setError(null); setNote(null);
    const n = (decisionNote[id] ?? '').trim();
    if (!approve && !n) return setError(t('A note is required to reject.'));
    try { if (approve) await api.approveTariffChange(id, n || undefined); else await api.rejectTariffChange(id, n); setNote(approve ? t('Change approved.') : t('Change rejected.')); changes.refresh(); poll.refresh(); }
    catch (err) { setError(problemText(toProblemInfo(err), t)); }
  };
  const retire = async (p: TariffPrice) => {
    setError(null); setNote(null);
    if (!retireReason.trim()) return setError(t('A reason is required to retire a tariff.'));
    try { await api.retireTariff(p.id, retireReason.trim()); setNote(t('Proposed. A second admin must approve it before it is used.')); changes.refresh(); }
    catch (err) { setError(problemText(toProblemInfo(err), t)); }
  };
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) => setF({ ...f, [k]: e.target.type === 'checkbox' ? (e.target as HTMLInputElement).checked : e.target.value });

  return (
    <div className="space-y-3">
      {poll.error && <Err msg={problemText(poll.error, t)} />}
      <Err msg={error} />
      {note && <div role="status" className="p-2 rounded border border-emerald-300 bg-emerald-50 text-xs">{note}</div>}
      <table className="w-full border text-left" aria-label={t('Tariffs')}>
        <thead><tr className="bg-slate-50 text-xs"><th scope="col" className="p-2">{t('Tariff code')}</th><th scope="col" className="p-2">{t('Name')}</th><th scope="col" className="p-2">{t('Category')}</th>
          <th scope="col" className="p-2">{t('Standard price (XAF)')}</th>{mayManage && <th scope="col" className="p-2">{t('Actions')}</th>}</tr></thead>
        <tbody>
          {(poll.data ?? []).length === 0 && !poll.loading && <tr><td colSpan={5} className="p-3 text-slate-500">{t('Nothing in this list yet.')}</td></tr>}
          {(poll.data ?? []).map((p) => (
            <tr key={p.id} className="border-t" data-testid="tariff-row"><td className="p-2">{p.minsanteTariffCode}</td><td className="p-2">{p.name}</td><td className="p-2">{p.category}</td><td className="p-2">{p.standardPriceXaf.toLocaleString()}</td>
              {mayManage && <td className="p-2"><button type="button" className="px-2 py-1 border rounded text-xs" aria-label={`${t('Edit')} ${p.minsanteTariffCode}`} onClick={() => { setEditing(p); setEPrice(String(p.standardPriceXaf)); }}>{t('Edit')}</button>{' '}
                <button type="button" className="px-2 py-1 border rounded text-xs" aria-label={`${t('Retire')} ${p.minsanteTariffCode}`} onClick={() => retire(p)}>{t('Retire')}</button></td>}</tr>
          ))}
        </tbody>
      </table>
      {mayManage && (
        <section aria-label={t('Pending tariff changes')} className="p-3 border rounded-xl space-y-2">
          <h2 className="font-bold">{t('Pending tariff changes')}</h2>
          <label className="block text-xs font-semibold">{t('Reason (to retire a tariff)')}<input className={field} value={retireReason} onChange={(e) => setRetireReason(e.target.value)} /></label>
          {changes.error && <Err msg={problemText(changes.error, t)} />}
          {(changes.data ?? []).length === 0 && !changes.loading && <p className="text-xs text-slate-500">{t('No pending changes.')}</p>}
          {(changes.data ?? []).map((c) => (
            <div key={c.id} className="border-t pt-2 text-xs space-y-1" data-testid="tariff-change">
              <div><b>{c.op}</b> {c.tariffCode} · {t('Proposed by')} {c.proposedBy} · {JSON.stringify(c.proposed)}</div>
              <div className="flex gap-2">
                <input aria-label={`${t('Note')} ${c.id}`} className={field} placeholder={t('Note')} value={decisionNote[c.id] ?? ''} onChange={(e) => setDecisionNote({ ...decisionNote, [c.id]: e.target.value })} />
                <button type="button" className="px-2 py-1 rounded bg-teal-700 text-white font-semibold" onClick={() => decide(c.id, true)}>{t('Approve')}</button>
                <button type="button" className="px-2 py-1 rounded border font-semibold" onClick={() => decide(c.id, false)}>{t('Reject')}</button>
              </div>
            </div>
          ))}
        </section>
      )}
      {mayManage && editing && (
        <form onSubmit={save} className="p-3 border rounded-xl space-y-2" aria-label={`${t('Edit')} ${editing.minsanteTariffCode}`}>
          <label className="block text-xs font-semibold">{t('Standard price (XAF)')}<input className={field} inputMode="numeric" value={ePrice} onChange={(e) => setEPrice(e.target.value)} /></label>
          <div className="flex gap-2"><button type="submit" className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold">{t('Save')}</button>
            <button type="button" className="px-3 py-1.5 rounded-lg border text-xs" onClick={() => setEditing(null)}>{t('Cancel')}</button></div>
        </form>
      )}
      {mayManage && (
        <form onSubmit={create} className="p-3 border rounded-xl grid sm:grid-cols-2 gap-2" aria-label={t('Add a tariff')}>
          <h2 className="font-bold sm:col-span-2">{t('Add a tariff')}</h2>
          <label className="text-xs font-semibold">{t('Category')}<select className={field} value={f.category} onChange={set('category')}>{TARIFF_CATEGORIES.map((c) => <option key={c} value={c}>{c}</option>)}</select></label>
          <label className="text-xs font-semibold">{t('Tariff code')}<input className={field} value={f.code} onChange={set('code')} /></label>
          <label className="text-xs font-semibold">{t('Name')}<input className={field} value={f.name} onChange={set('name')} /></label>
          <label className="text-xs font-semibold">{t('Standard price (XAF)')}<input className={field} inputMode="numeric" value={f.price} onChange={set('price')} /></label>
          <label className="text-xs font-semibold">{t('Subsidised price (XAF)')}<input className={field} inputMode="numeric" value={f.subsidized} onChange={set('subsidized')} /></label>
          <label className="text-xs font-semibold">{t('CNPS co-pay %')}<input className={field} inputMode="numeric" value={f.copay} onChange={set('copay')} /></label>
          <label className="text-xs font-semibold">{t('Ledger account code')}<input className={field} value={f.ledgerCode} onChange={set('ledgerCode')} /></label>
          <label className="text-xs font-semibold">{t('Ledger account name')}<input className={field} value={f.ledgerName} onChange={set('ledgerName')} /></label>
          <label className="flex gap-2 text-xs font-semibold"><input type="checkbox" checked={f.exempt} onChange={set('exempt')} />{t('Tax exempt')}</label>
          <button type="submit" className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold sm:col-span-2 justify-self-start">{t('Add')}</button>
        </form>
      )}
    </div>
  );
};

const ImportPanel: React.FC<{ api: WorkflowApi; t: (s: string) => string }> = ({ api, t }) => {
  const [text, setText] = useState('');
  const [previewed, setPreviewed] = useState<{ text: string; rows: CatalogueImportRow[]; preview: ImportPreview } | null>(null);
  const [errors, setErrors] = useState<string[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState<ImportPreview | null>(null);
  const [busy, setBusy] = useState(false);

  const onFile = async (e: React.ChangeEvent<HTMLInputElement>) => { const f = e.target.files?.[0]; if (f) { setText(await f.text()); setPreviewed(null); setDone(null); } };
  const dryRun = async () => {
    setError(null); setDone(null); setPreviewed(null);
    const parsed = parseCatalogueImport(text);
    setErrors(parsed.errors);
    if (parsed.errors.length) return;
    setBusy(true);
    try {
      const existing = await collectAll((cursor) => api.listCatalogue({ cursor, limit: 200 }));
      setPreviewed({ text, rows: parsed.rows, preview: previewImport(parsed.rows, existing) });
    } catch (e) { setError(problemText(toProblemInfo(e), t)); } finally { setBusy(false); }
  };
  const real = async () => {
    if (!previewed || previewed.text !== text) return;
    setBusy(true); setError(null);
    try { const r = await api.importCatalogue(previewed.rows); setDone(r); setPreviewed(null); }
    catch (e) { setError(problemText(toProblemInfo(e), t)); } finally { setBusy(false); }
  };
  const ready = previewed !== null && previewed.text === text;
  const onEdit = useCallback((v: string) => { setText(v); }, []);

  return (
    <div className="space-y-3">
      <p className="text-xs">{t('Paste CSV (header: kind,code,name,tariffCode,active) or a JSON array, or choose a file. Existing items with the same kind and code are updated. All or nothing.')}</p>
      <label className="block text-xs font-semibold">{t('Choose a file')}<input type="file" accept=".csv,.json,text/csv,application/json" onChange={onFile} className="block" /></label>
      <label className="block text-xs font-semibold">{t('Import data')}<textarea className={`${field} h-40 font-mono`} value={text} onChange={(e) => onEdit(e.target.value)} /></label>
      {errors.length > 0 && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-xs"><p className="font-bold">{t('Fix these rows first')}</p><ul className="list-disc pl-4">{errors.map((m, i) => <li key={i}>{m}</li>)}</ul></div>}
      <Err msg={error} />
      <div className="flex flex-wrap gap-2">
        <button type="button" disabled={busy || !text.trim()} onClick={dryRun} className="px-3 py-1.5 rounded-lg border text-xs font-semibold">{t('Preview (dry run)')}</button>
        <button type="button" disabled={busy || !ready} onClick={real} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold disabled:opacity-40">{t('Import for real')}</button>
      </div>
      {!ready && <p className="text-xs text-slate-500">{t('A preview of exactly this data is required first.')}</p>}
      {ready && previewed && (
        <div role="status" className="p-2 rounded border bg-slate-50 text-xs" data-testid="import-preview">
          {t('Preview (computed here against the current catalogue; the server result is authoritative)')}: {t('would create')} {previewed.preview.created}, {t('would update')} {previewed.preview.updated}, {t('unchanged')} {previewed.preview.unchanged}.
        </div>
      )}
      {done && <div role="status" className="p-2 rounded border border-emerald-300 bg-emerald-50 text-xs" data-testid="import-done">{t('Imported by the server')}: {t('created')} {done.created}, {t('updated')} {done.updated}, {t('unchanged')} {done.unchanged}.</div>}
    </div>
  );
};
