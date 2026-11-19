/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * "Prices and setup" (D610-D616): one screen where a clinic sets its own prices. (1) checklist of what is not priced yet, each item linking to
 * where to fix it; (2) "price all at once" table editor; (3) CSV export / import with a preview (accepted / rejected rows with reasons).
 * No price is shipped: every number shown here was entered by the clinic. Server mode uses the existing catalogue / tariff client; offline
 * mode edits the local tariff store.
 */
import React, { useEffect, useMemo, useState } from 'react';
import { Coins, CheckCircle2, AlertTriangle } from 'lucide-react';
import type { AppRole } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { collectAll, newIdempotencyKey, toProblemInfo } from '../api/apiCommon';
import { problemText } from './DeskQueue';
import { prT } from '../i18n/pricingScreens';
import { PRICE_CATEGORIES, type PriceCategory } from '../pricing/priceBook.ts';
import { usePriceBook } from '../pricing/usePriceBook.ts';
import { computeReadiness, type ReadinessItem, type ReadinessKey } from '../pricing/pricingReadiness.ts';
import { exportPricesCsv, previewPricesCsv, type PricePreview } from '../pricing/priceCsv.ts';
import { consumePriceFocus } from '../pricing/setPriceNavigation.ts';
import type { CatalogueItem, WorkflowApi } from '../api/workflowApi';
import { anyRole, effectiveRoles } from '../auth/effectiveRoles';

export const canEditPrices = (role: AppRole) => role === 'admin';

const READINESS_LABEL: Record<ReadinessKey, string> = {
  consultations: 'Consultations', procedures: 'Procedures', lab_tests: 'Lab tests', imaging: 'Imaging', drugs: 'Drugs',
  bed_days: 'Bed-day per ward', packages: 'Packages', insurance_price_lists: 'Insurance price lists',
};
const field = 'border rounded px-2 py-1 w-full text-xs';

interface EditRow { key: string; id?: string; category: PriceCategory; code: string; name: string; price: string; isNew: boolean; ledgerCode?: string; ledgerName?: string }

export const PricesAndSetup: React.FC<{ role: AppRole; roles?: readonly AppRole[]; language?: string; onNavigateTab?: (tab: string) => void }> = ({ role, roles, language = 'en', onNavigateTab }) => {
  const t = prT(language);
  const mayEdit = anyRole(effectiveRoles(role, roles), canEditPrices);
  const { book, api, error: loadError, refresh } = usePriceBook();
  const [catalogue, setCatalogue] = useState<CatalogueItem[]>([]);
  const [focus] = useState<PriceCategory | null>(() => consumePriceFocus());
  const wardCount = useMemo(() => { try { return offlineDb.getWards().length; } catch { return 0; } }, []);

  useEffect(() => {
    if (!api) { setCatalogue([]); return; }
    let live = true;
    collectAll((cursor) => api.listCatalogue({ cursor, limit: 200 })).then((c) => { if (live) setCatalogue(c); }, () => { if (live) setCatalogue([]); });
    return () => { live = false; };
  }, [api]);

  const readiness = useMemo(() => computeReadiness({ book, catalogue, wardCount }), [book, catalogue, wardCount]);

  return (
    <section className="max-w-6xl mx-auto p-4 md:p-6 space-y-6 text-sm" lang={language} aria-labelledby="prices-title" data-testid="prices-setup">
      <h1 id="prices-title" className="text-lg font-bold flex items-center gap-2"><Coins className="w-5 h-5 text-teal-700" aria-hidden="true" />{t('Prices and setup')}</h1>
      <p role="note" className="text-xs p-2 rounded border bg-slate-50">{api ? t('Prices come from the clinic server. Edit them here or in the Clinic catalogue.') : t('Prices are stored on this device (offline price list).')}</p>
      {loadError && <div role="alert" className="p-2 rounded border border-amber-300 bg-amber-50 text-amber-900 text-xs">{t('The server price list could not be loaded; showing the offline copy.')}</div>}
      {!mayEdit && <p role="note" className="text-xs p-2 rounded border bg-slate-50">{t('Only an administrator can change prices.')}</p>}
      <Checklist items={readiness} t={t} focus={focus} onFix={(it) => onNavigateTab?.(it.fix.tab)} />
      <TableEditor key={`${book.entries.length}-${book.source}`} book={book} api={api} mayEdit={mayEdit} t={t} onSaved={refresh} focus={focus} />
      <CsvPanel book={book} api={api} mayEdit={mayEdit} t={t} onSaved={refresh} />
    </section>
  );
};

export const Checklist: React.FC<{ items: ReadinessItem[]; t: (s: string) => string; focus?: PriceCategory | null; onFix: (i: ReadinessItem) => void }> = ({ items, t, focus, onFix }) => (
  <div aria-labelledby="checklist-title" className="space-y-2">
    <h2 id="checklist-title" className="font-bold">{t('What is not priced yet')}</h2>
    <ul className="grid sm:grid-cols-2 gap-2" data-testid="price-checklist">
      {items.map((it) => (
        <li key={it.key} data-testid={`check-${it.key}`} data-status={it.status}
          className={`flex items-center justify-between gap-2 p-2 rounded-lg border ${focus && it.fix.category === focus ? 'ring-2 ring-teal-600' : ''} ${it.status === 'missing' ? 'border-amber-300 bg-amber-50/60' : ''}`}>
          <span className="flex items-center gap-2">
            {it.status === 'ok' ? <CheckCircle2 className="w-4 h-4 text-emerald-600" aria-hidden="true" /> : <AlertTriangle className={`w-4 h-4 ${it.status === 'missing' ? 'text-amber-700' : 'text-slate-400'}`} aria-hidden="true" />}
            <span><strong>{t(READINESS_LABEL[it.key])}</strong>{' '}
              <span className="text-xs text-slate-600">
                {it.status === 'not_tracked' ? t('Not tracked yet')
                  : it.status === 'ok' ? `${t('All priced')} (${it.total} ${it.key === 'bed_days' ? t('wards') : t('items')})`
                  : `${t('Needs a price')}: ${it.unpriced} ${t('unpriced')} / ${it.total}`}
              </span></span>
          </span>
          {it.status === 'missing' && <button type="button" onClick={() => onFix(it)} className="px-2 py-1 rounded border text-xs font-semibold cursor-pointer">{t('Fix')}</button>}
        </li>
      ))}
    </ul>
  </div>
);

const TableEditor: React.FC<{ book: ReturnType<typeof usePriceBook>['book']; api: WorkflowApi | null; mayEdit: boolean; t: (s: string) => string; onSaved: () => void; focus: PriceCategory | null }> = ({ book, api, mayEdit, t, onSaved, focus }) => {
  const [rows, setRows] = useState<EditRow[]>(() => book.entries.map((e) => ({ key: e.id, id: e.id, category: e.category, code: e.code, name: e.name, price: String(e.priceXaf), isNew: false })));
  const [error, setError] = useState<string | null>(null); const [note, setNote] = useState<string | null>(null);
  const set = (key: string, patch: Partial<EditRow>) => setRows((rs) => rs.map((r) => (r.key === key ? { ...r, ...patch } : r)));
  const add = () => setRows((rs) => [...rs, { key: `new-${rs.length}-${Date.now()}`, category: focus ?? 'consultation', code: '', name: '', price: '', isNew: true }]);
  const save = async () => {
    setError(null); setNote(null);
    const changed = rows.filter((r) => r.isNew ? (r.code || r.name || r.price) : book.entries.find((e) => e.id === r.id)?.priceXaf !== Number(r.price));
    for (const r of changed) {
      if (!/^\d+$/.test(r.price.trim())) return setError(`${r.code || r.name || '?'}: ${t('Prices are whole XAF amounts (no decimals).')}`);
      if (!r.code.trim() || !r.name.trim()) return setError(`${t('Code')} / ${t('Name')}: required.`);
    }
    try {
      let n = 0;
      if (api) {
        const all = await collectAll((cursor) => api.listTariffs({ cursor, limit: 200 }));
        for (const r of changed) {
          const ex = all.find((a) => a.minsanteTariffCode.toLowerCase() === r.code.trim().toLowerCase());
          if (ex) await api.updateTariff(ex.id, { version: ex.version, standardPriceXaf: Number(r.price) });
          else return setError(`${r.code}: a new server tariff needs a ledger account. Create it in the Clinic catalogue (Tariffs), then set its price here.`);
          n++;
        }
      } else {
        for (const r of changed) { offlineDb.upsertTariffPrice({ category: r.category, minsanteTariffCode: r.code, name: r.name, standardPriceXaf: Number(r.price) }); n++; }
      }
      setNote(t('Saved {n} price(s).').replace('{n}', String(n))); onSaved();
    } catch (e) { setError(problemText(toProblemInfo(e), t)); }
  };
  const visible = focus ? [...rows].sort((a, b) => Number(b.category === focus) - Number(a.category === focus)) : rows;
  return (
    <div className="space-y-2">
      <h2 className="font-bold">{t('Price all at once')}</h2>
      {error && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{error}</div>}
      {note && <div role="status" className="p-2 rounded border border-emerald-300 bg-emerald-50 text-xs">{note}</div>}
      <div className="overflow-x-auto">
        <table className="w-full border text-left" aria-label={t('Price all at once')}>
          <thead><tr className="bg-slate-50 text-xs"><th className="p-2">{t('Category')}</th><th className="p-2">{t('Code')}</th><th className="p-2">{t('Name')}</th><th className="p-2">{t('Price (XAF)')}</th></tr></thead>
          <tbody>
            {visible.map((r) => (
              <tr key={r.key} className="border-t" data-testid="price-row">
                <td className="p-1"><select className={field} disabled={!mayEdit || !r.isNew} value={r.category} aria-label={t('Category')} onChange={(e) => set(r.key, { category: e.target.value as PriceCategory })}>{PRICE_CATEGORIES.map((c) => <option key={c} value={c}>{c}</option>)}</select></td>
                <td className="p-1"><input className={field} disabled={!mayEdit || !r.isNew} value={r.code} aria-label={t('Code')} onChange={(e) => set(r.key, { code: e.target.value })} /></td>
                <td className="p-1"><input className={field} disabled={!mayEdit || !r.isNew} value={r.name} aria-label={t('Name')} onChange={(e) => set(r.key, { name: e.target.value })} /></td>
                <td className="p-1"><input className={field} inputMode="numeric" disabled={!mayEdit} value={r.price} aria-label={`${t('Price (XAF)')} ${r.code}`} onChange={(e) => set(r.key, { price: e.target.value })} /></td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {mayEdit && <div className="flex gap-2">
        <button type="button" onClick={add} className="px-3 py-1.5 rounded-lg border text-xs font-semibold cursor-pointer">{t('Add a row')}</button>
        <button type="button" onClick={save} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold cursor-pointer">{t('Save all prices')}</button>
      </div>}
    </div>
  );
};

export const CsvPanel: React.FC<{ book: ReturnType<typeof usePriceBook>['book']; api: WorkflowApi | null; mayEdit: boolean; t: (s: string) => string; onSaved: () => void }> = ({ book, api, mayEdit, t, onSaved }) => {
  const [text, setText] = useState(''); const [preview, setPreview] = useState<{ text: string; p: PricePreview } | null>(null);
  const [error, setError] = useState<string | null>(null); const [note, setNote] = useState<string | null>(null);
  const download = () => {
    const url = URL.createObjectURL(new Blob([exportPricesCsv(book)], { type: 'text/csv' }));
    const a = document.createElement('a'); a.href = url; a.download = 'clinic-prices.csv'; a.click(); URL.revokeObjectURL(url);
  };
  const onFile = async (e: React.ChangeEvent<HTMLInputElement>) => { const f = e.target.files?.[0]; if (f) { setText(await f.text()); setPreview(null); } };
  const ready = preview !== null && preview.text === text && preview.p.accepted.length > 0;
  const apply = async () => {
    if (!preview || preview.text !== text) return; setError(null); setNote(null);
    try {
      let n = 0;
      const todo = preview.p.accepted.filter((r) => r.action !== 'unchanged');
      if (api) {
        const all = await collectAll((cursor) => api.listTariffs({ cursor, limit: 200 }));
        for (const r of todo) {
          const ex = all.find((a) => a.minsanteTariffCode.toLowerCase() === r.code.toLowerCase());
          if (ex) await api.updateTariff(ex.id, { version: ex.version, standardPriceXaf: r.priceXaf });
          else await api.createTariff({ category: r.category, minsanteTariffCode: r.code, name: r.name, standardPriceXaf: r.priceXaf, cnpsCoPayPercentage: 0, subsidizedPriceXaf: r.priceXaf,
            ledgerAccountCode: r.ledgerCode ?? '', ledgerAccountName: r.ledgerName ?? '', isTaxExempt: false }, newIdempotencyKey());
          n++;
        }
      } else for (const r of todo) { offlineDb.upsertTariffPrice({ category: r.category, minsanteTariffCode: r.code, name: r.name, standardPriceXaf: r.priceXaf }); n++; }
      setNote(t('Saved {n} price(s).').replace('{n}', String(n))); setPreview(null); onSaved();
    } catch (e) { setError(problemText(toProblemInfo(e), t)); }
  };
  return (
    <div className="space-y-2">
      <h2 className="font-bold">{t('Import and export prices (CSV)')}</h2>
      <button type="button" onClick={download} className="px-3 py-1.5 rounded-lg border text-xs font-semibold cursor-pointer">{t('Export CSV')}</button>
      {mayEdit && <>
        <label className="block text-xs font-semibold">{t('Choose a file')}<input type="file" accept=".csv,text/csv" onChange={onFile} className="block" /></label>
        <label className="block text-xs font-semibold">{t('Paste CSV (header: category,code,name,priceXaf)')}<textarea className={`${field} h-32 font-mono`} value={text} onChange={(e) => setText(e.target.value)} /></label>
        <div className="flex gap-2">
          <button type="button" disabled={!text.trim()} onClick={() => setPreview({ text, p: previewPricesCsv(text, book, { requireLedgerForNew: !!api }) })} className="px-3 py-1.5 rounded-lg border text-xs font-semibold disabled:opacity-40 cursor-pointer">{t('Preview')}</button>
          <button type="button" disabled={!ready} onClick={apply} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold disabled:opacity-40 cursor-pointer">{t('Apply accepted rows')}</button>
        </div>
      </>}
      {error && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{error}</div>}
      {note && <div role="status" className="p-2 rounded border border-emerald-300 bg-emerald-50 text-xs">{note}</div>}
      {preview && preview.text === text && (
        <div className="space-y-2" data-testid="csv-preview">
          <p role="status" className="text-xs">{t('Accepted')}: {preview.p.accepted.length} ({t('would create')} {preview.p.counts.create}, {t('would update')} {preview.p.counts.update}, {t('unchanged')} {preview.p.counts.unchanged}). {t('Rejected')}: {preview.p.counts.rejected}.</p>
          {preview.p.rejected.length > 0 && (
            <table className="w-full border text-left text-xs" aria-label={t('Rejected')}>
              <thead><tr className="bg-slate-50"><th className="p-1">{t('Row')}</th><th className="p-1">{t('Reason')}</th></tr></thead>
              <tbody>{preview.p.rejected.map((r, i) => <tr key={i} className="border-t" data-testid="csv-rejected"><td className="p-1">{r.line}</td><td className="p-1">{r.reason}</td></tr>)}</tbody>
            </table>
          )}
        </div>
      )}
    </div>
  );
};
