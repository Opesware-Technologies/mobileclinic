/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Admin pricing and money screens (server mode only): settings, readiness, CSV import/export, journal entries.
 * Flag api.revenue_cycle OFF: renders a note and sends NO request. Nothing is invented: absent values show "Not recorded",
 * an unconfigured currency/tax shows UNCONFIGURED. Amounts are whole XAF exactly as the server returned them.
 */
import React, { useCallback, useEffect, useState } from 'react';
import { useModuleApi } from '../api/moduleSource';
import { toProblemInfo, newIdempotencyKey } from '../api/apiCommon';
import { createPricingMoneyApi, JOURNAL_TYPES, type JournalEntry, type JournalType, type PricingReadiness, type PricingSettings, type PriceImportResult } from '../api/pricingMoneyApi';
import { wfT, type WfLanguage } from '../i18n/workflowScreens';
import { problemText } from './DeskQueue';

const field = 'w-full border rounded px-2 py-1 text-sm';
const dash = (v: unknown, t: (s: string) => string) => (v === null || v === undefined || v === '' ? t('Not recorded') : String(v));

export const PricingMoneyPanel: React.FC<{ language?: WfLanguage }> = ({ language = 'en' }) => {
  const t = wfT(language);
  const api = useModuleApi('revenue_cycle', createPricingMoneyApi);
  const [settings, setSettings] = useState<PricingSettings | null>(null);
  const [ready, setReady] = useState<PricingReadiness | null>(null);
  const [journal, setJournal] = useState<JournalEntry[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [note, setNote] = useState<string | null>(null);
  const [form, setForm] = useState({ currencyCode: '', currencySymbol: '', taxLabel: '', defaultTaxRateBp: '' });
  const [csv, setCsv] = useState('');
  const [result, setResult] = useState<PriceImportResult | null>(null);
  const [j, setJ] = useState({ transactionType: 'patient_billing' as JournalType, accountDebitCode: '', accountDebitName: '', accountCreditCode: '', accountCreditName: '', amountXaf: '', referenceId: '', description: '' });
  const [jKey, setJKey] = useState(newIdempotencyKey());
  const fail = (e: unknown) => setError(problemText(toProblemInfo(e), t));

  const load = useCallback(async () => {
    if (!api) return;
    setError(null);
    try {
      const [s, r, je] = await Promise.all([api.getSettings(), api.getReadiness(), api.listJournal({ limit: 50 })]);
      setSettings(s); setReady(r); setJournal(je.items);
      setForm({ currencyCode: s.currencyCode ?? '', currencySymbol: s.currencySymbol ?? '', taxLabel: s.taxLabel ?? '', defaultTaxRateBp: s.defaultTaxRateBp == null ? '' : String(s.defaultTaxRateBp) });
    } catch (e) { fail(e); }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [api]);
  useEffect(() => { void load(); }, [load]);

  if (!api) return <div role="status" className="p-3 rounded-xl border bg-slate-50 text-xs">{t('The server pricing screens are not enabled for this clinic.')}</div>;

  const saveSettings = async (e: React.FormEvent) => {
    e.preventDefault(); setError(null); setNote(null);
    try {
      const bp = form.defaultTaxRateBp.trim();
      if (bp !== '' && !/^\d+$/.test(bp)) return setError(t('Tax rate must be a whole number of basis points.'));
      setSettings(await api.setSettings({ currencyCode: form.currencyCode || null, currencySymbol: form.currencySymbol || null, taxLabel: form.taxLabel || null, defaultTaxRateBp: bp === '' ? null : Number(bp) }));
      setNote(t('Settings saved.')); void load();
    } catch (err) { fail(err); }
  };
  const doImport = async (dryRun: boolean) => {
    setError(null); setNote(null);
    if (!csv.trim()) return setError(t('Paste the CSV first.'));
    try { setResult(await api.importCsv(csv, dryRun)); if (!dryRun) void load(); } catch (err) { fail(err); }
  };
  const doExport = async () => {
    setError(null);
    try { const out = await api.exportCsv(); setCsv(out); setNote(t('Price list loaded below.')); } catch (err) { fail(err); }
  };
  const record = async (e: React.FormEvent) => {
    e.preventDefault(); setError(null); setNote(null);
    if (!/^\d+$/.test(j.amountXaf) || Number(j.amountXaf) <= 0) return setError(t('Amount must be a whole number of XAF.'));
    try {
      await api.recordJournal({ ...j, amountXaf: Number(j.amountXaf) }, jKey);
      setJKey(newIdempotencyKey()); setNote(t('Journal entry recorded.')); void load();
    } catch (err) { fail(err); }
  };
  const setJF = (k: keyof typeof j) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) => setJ({ ...j, [k]: e.target.value });

  return (
    <div className="space-y-4" data-testid="pricing-money">
      {error && <p role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{error}</p>}
      {note && <p role="status" className="p-2 rounded border border-emerald-300 bg-emerald-50 text-xs">{note}</p>}

      <section aria-label={t('Pricing readiness')} className="p-3 border rounded-xl space-y-1 text-xs">
        <h2 className="font-bold text-sm">{t('Pricing readiness')}</h2>
        {!ready ? <p>{t('Not recorded')}</p> : (
          <>
            <p data-testid="readiness-state">{ready.ready ? t('Ready') : t('Not ready')} · {t('Catalogued')}: {ready.catalogued} · {t('Unpriced items')}: {ready.unpricedItems} · {t('Zero-priced items')}: {ready.zeroPricedItems} · {t('Unpriced invoice lines')}: {ready.unpricedInvoiceLines}</p>
            <p data-testid="currency-state">{t('Currency')}: {ready.currencyConfigured ? dash(settings?.currencyCode, t) : t('UNCONFIGURED')} · {t('Tax')}: {ready.taxConfigured ? dash(settings?.taxLabel, t) : t('UNCONFIGURED')}</p>
            {ready.wardsWithoutBedPrice.length > 0 && <p>{t('Wards without a bed price')}: {ready.wardsWithoutBedPrice.join(', ')}</p>}
            <ul>{ready.gaps.map((g) => <li key={`${g.category}-${g.code}`}>{g.category} {g.code} {g.name}: {g.reason}</li>)}</ul>
            {ready.gapsTruncated && <p>{t('Only the first 500 gaps are listed.')}</p>}
          </>
        )}
      </section>

      <form onSubmit={saveSettings} aria-label={t('Pricing settings')} className="p-3 border rounded-xl space-y-2">
        <h2 className="font-bold text-sm">{t('Pricing settings')}</h2>
        <p className="text-xs text-slate-600">{t('Version')}: {dash(settings?.version, t)} · {t('Updated by')}: {dash(settings?.updatedBy, t)}</p>
        <label className="block text-xs font-semibold">{t('Currency code')}<input className={field} value={form.currencyCode} onChange={(e) => setForm({ ...form, currencyCode: e.target.value })} /></label>
        <label className="block text-xs font-semibold">{t('Currency symbol')}<input className={field} value={form.currencySymbol} onChange={(e) => setForm({ ...form, currencySymbol: e.target.value })} /></label>
        <label className="block text-xs font-semibold">{t('Tax label')}<input className={field} value={form.taxLabel} onChange={(e) => setForm({ ...form, taxLabel: e.target.value })} /></label>
        <label className="block text-xs font-semibold">{t('Default tax rate (basis points)')}<input className={field} inputMode="numeric" value={form.defaultTaxRateBp} onChange={(e) => setForm({ ...form, defaultTaxRateBp: e.target.value })} /></label>
        <button type="submit" className="px-3 py-1.5 rounded bg-teal-700 text-white text-xs font-semibold">{t('Save settings')}</button>
      </form>

      <section aria-label={t('Price list CSV')} className="p-3 border rounded-xl space-y-2">
        <h2 className="font-bold text-sm">{t('Price list CSV')}</h2>
        <textarea aria-label={t('Price list CSV')} className={`${field} font-mono h-28`} value={csv} onChange={(e) => { setCsv(e.target.value); setResult(null); }} />
        <div className="flex gap-2">
          <button type="button" className="px-3 py-1.5 border rounded text-xs font-semibold" onClick={doExport}>{t('Export')}</button>
          <button type="button" className="px-3 py-1.5 border rounded text-xs font-semibold" onClick={() => doImport(true)}>{t('Check only (no changes)')}</button>
          <button type="button" className="px-3 py-1.5 rounded bg-teal-700 text-white text-xs font-semibold" onClick={() => doImport(false)}>{t('Import')}</button>
        </div>
        {result && (
          <div role="status" data-testid="price-import-result" className="text-xs p-2 rounded border bg-slate-50">
            {result.dryRun ? t('Check only') : t('Imported by the server')}: {t('created')} {result.created}, {t('updated')} {result.updated}, {t('unchanged')} {result.unchanged}, {t('rejected')} {result.rejected}.
            <ul>{result.rejects.map((r) => <li key={r.row}>{t('Row')} {r.row}: {r.reason}</li>)}</ul>
          </div>
        )}
      </section>

      <section aria-label={t('Journal entries')} className="p-3 border rounded-xl space-y-2">
        <h2 className="font-bold text-sm">{t('Journal entries')}</h2>
        {journal.length === 0 ? <p className="text-xs text-slate-500">{t('Nothing in this list yet.')}</p> : (
          <table className="w-full text-xs"><thead><tr className="text-left"><th>{t('Voucher')}</th><th>{t('Type')}</th><th>{t('Debit')}</th><th>{t('Credit')}</th><th>{t('Amount (XAF)')}</th></tr></thead>
            <tbody>{journal.map((e) => (
              <tr key={e.id} className="border-t" data-testid="journal-row"><td>{e.voucherNumber}</td><td>{e.transactionType}</td><td>{dash(e.accountDebitCode, t)}</td><td>{dash(e.accountCreditCode, t)}</td><td>{e.amountXaf.toLocaleString()}</td></tr>
            ))}</tbody></table>
        )}
        <form onSubmit={record} aria-label={t('Record journal entry')} className="space-y-1">
          <label className="block text-xs font-semibold">{t('Type')}<select className={field} value={j.transactionType} onChange={setJF('transactionType')}>{JOURNAL_TYPES.map((x) => <option key={x} value={x}>{x}</option>)}</select></label>
          <label className="block text-xs font-semibold">{t('Debit account code')}<input className={field} value={j.accountDebitCode} onChange={setJF('accountDebitCode')} required /></label>
          <label className="block text-xs font-semibold">{t('Debit account name')}<input className={field} value={j.accountDebitName} onChange={setJF('accountDebitName')} required /></label>
          <label className="block text-xs font-semibold">{t('Credit account code')}<input className={field} value={j.accountCreditCode} onChange={setJF('accountCreditCode')} required /></label>
          <label className="block text-xs font-semibold">{t('Credit account name')}<input className={field} value={j.accountCreditName} onChange={setJF('accountCreditName')} required /></label>
          <label className="block text-xs font-semibold">{t('Amount (XAF)')}<input className={field} inputMode="numeric" value={j.amountXaf} onChange={setJF('amountXaf')} required /></label>
          <label className="block text-xs font-semibold">{t('Reference id')}<input className={field} value={j.referenceId} onChange={setJF('referenceId')} required /></label>
          <label className="block text-xs font-semibold">{t('Description')}<input className={field} value={j.description} onChange={setJF('description')} required /></label>
          <button type="submit" className="px-3 py-1.5 rounded bg-teal-700 text-white text-xs font-semibold">{t('Record journal entry')}</button>
        </form>
      </section>
    </div>
  );
};
