/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Platform price catalogue (flag api.platform_admin ON): items as they stand today, UNCONFIGURED when no amount is set, and a form that
 * adds ONE new price version (insert-only). A write may answer "saved" or "submitted for approval".
 */
import React, { useCallback, useEffect, useState } from 'react';
import { toProblemInfo } from '../api/apiCommon';
import { isDraftResult, type PriceCatalogueApi, type CpCatalogueItem, type CpPriceRequest } from '../api/payPricingApi';

const FR: Record<string, string> = {
  'Price catalogue': 'Catalogue de prix', 'Kind': 'Type', 'Code': 'Code', 'Unit': 'Unité', 'Amount': 'Montant', 'Currency': 'Devise', 'Effective from': 'En vigueur depuis', 'State': 'État',
  'UNCONFIGURED': 'NON CONFIGURÉ', 'Add price version': 'Ajouter une version de prix', 'Reason': 'Motif', 'Saved.': 'Enregistré.',
  'Submitted for approval. It takes effect once another person approves it.': 'Soumis pour approbation. Il prendra effet quand une autre personne l’aura approuvé.',
  'All fields are required; the amount is a whole number.': 'Tous les champs sont requis ; le montant est un nombre entier.',
};
const KINDS: CpPriceRequest['kind'][] = ['plan', 'module', 'addon', 'storage', 'data', 'api_metering', 'support', 'licence', 'research_licence', 'messaging', 'discount', 'tax'];
const UNITS: CpPriceRequest['unit'][] = ['per_month', 'per_year', 'once', 'per_unit', 'per_1000', 'percent_bp'];

export const PriceCataloguePanel: React.FC<{ api: PriceCatalogueApi; mayEdit: boolean; language?: string }> = ({ api, mayEdit, language = 'en' }) => {
  const t = (s: string) => (language === 'fr' ? FR[s] ?? s : s);
  const [items, setItems] = useState<CpCatalogueItem[]>([]);
  const [d, setD] = useState({ kind: 'module' as CpPriceRequest['kind'], code: '', unit: 'per_month' as CpPriceRequest['unit'], amount: '', currency: '', from: '', note: '' });
  const [error, setError] = useState<string | null>(null); const [note, setNote] = useState<string | null>(null);
  const load = useCallback(async () => { try { setItems((await api.getCatalogue()).items); } catch (e) { setError(toProblemInfo(e).message); } }, [api]);
  useEffect(() => { void load(); }, [load]);
  const add = async () => {
    setError(null); setNote(null);
    if (!d.code.trim() || !/^\d+$/.test(d.amount.trim()) || !d.currency.trim() || !/^\d{4}-\d{2}-\d{2}$/.test(d.from) || !d.note.trim()) return setError(t('All fields are required; the amount is a whole number.'));
    try {
      const r = await api.addPrice({ kind: d.kind, code: d.code.trim(), unit: d.unit, amount: Number(d.amount), currency: d.currency.trim().toUpperCase(), effectiveFrom: d.from, note: d.note.trim() });
      setNote(isDraftResult(r, 'kind') ? t('Submitted for approval. It takes effect once another person approves it.') : t('Saved.'));
      setD({ ...d, code: '', amount: '', note: '' }); await load();
    } catch (e) { setError(toProblemInfo(e).message); }
  };
  const f = 'border rounded px-2 py-1 w-full text-xs';
  return (
    <div className="space-y-2" data-testid="price-catalogue-panel">
      <h2 className="font-bold">{t('Price catalogue')}</h2>
      {error && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{error}</div>}
      {note && <div role="status" className="p-2 rounded border border-emerald-300 bg-emerald-50 text-xs">{note}</div>}
      <table className="w-full border text-left text-xs" aria-label={t('Price catalogue')}>
        <thead><tr className="bg-slate-50"><th className="p-2">{t('Kind')}</th><th className="p-2">{t('Code')}</th><th className="p-2">{t('Unit')}</th><th className="p-2">{t('Amount')}</th><th className="p-2">{t('State')}</th></tr></thead>
        <tbody>{items.map((i) => (
          <tr key={`${i.kind}:${i.code}`} className="border-t" data-testid="catalogue-row"><td className="p-2">{i.kind}</td><td className="p-2">{i.code}</td><td className="p-2">{i.unit ?? ''}</td>
            <td className="p-2">{i.amount == null ? <em className="text-amber-800">{t('UNCONFIGURED')}</em> : `${i.amount.toLocaleString('en-US')} ${i.currency ?? ''}`}</td><td className="p-2">{i.state}</td></tr>))}</tbody>
      </table>
      {mayEdit && (
        <div className="grid sm:grid-cols-4 gap-2 items-end">
          <label className="text-xs font-semibold">{t('Kind')}<select className={f} value={d.kind} onChange={(e) => setD({ ...d, kind: e.target.value as CpPriceRequest['kind'] })}>{KINDS.map((k) => <option key={k}>{k}</option>)}</select></label>
          <label className="text-xs font-semibold">{t('Code')}<input className={f} value={d.code} onChange={(e) => setD({ ...d, code: e.target.value })} /></label>
          <label className="text-xs font-semibold">{t('Unit')}<select className={f} value={d.unit} onChange={(e) => setD({ ...d, unit: e.target.value as CpPriceRequest['unit'] })}>{UNITS.map((k) => <option key={k}>{k}</option>)}</select></label>
          <label className="text-xs font-semibold">{t('Amount')}<input className={f} inputMode="numeric" value={d.amount} onChange={(e) => setD({ ...d, amount: e.target.value })} /></label>
          <label className="text-xs font-semibold">{t('Currency')}<input className={f} value={d.currency} onChange={(e) => setD({ ...d, currency: e.target.value })} /></label>
          <label className="text-xs font-semibold">{t('Effective from')}<input className={f} type="date" value={d.from} onChange={(e) => setD({ ...d, from: e.target.value })} /></label>
          <label className="text-xs font-semibold">{t('Reason')}<input className={f} value={d.note} onChange={(e) => setD({ ...d, note: e.target.value })} /></label>
          <button type="button" onClick={add} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold cursor-pointer">{t('Add price version')}</button>
        </div>
      )}
    </div>
  );
};
