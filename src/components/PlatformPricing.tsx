/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Platform pricing (D618): ONE place where the platform administrator edits everything the platform charges. Plans, price band, cycle
 * discounts and trial length use the existing control-plane client (GET /plans, PUT /plans/{id}/price, GET/PUT /pricing-settings). Other
 * charges (modules, add-ons, storage, usage/API, support tiers, research licensing, messaging, tax, currency) have no endpoint on main yet:
 * they are kept in this browser through src/pricing/platformChargesStore.ts and the screen says so. No price is shipped.
 */
import React, { useCallback, useEffect, useState } from 'react';
import { Tags } from 'lucide-react';
import type { AppRole } from '../types/index.ts';
import { useModuleApi } from '../api/moduleSource';
import { toProblemInfo } from '../api/apiCommon';
import { createControlPlaneApi, type CpPlan, type CpPricingSettings } from '../api/controlPlaneApi';
import { createPriceCatalogueApi } from '../api/payPricingApi';
import { isDraftResult } from '../api/payPricingApi';
import { PriceCataloguePanel } from './PriceCataloguePanel.tsx';
import { CHARGE_KINDS, loadPlatformCharges, savePlatformCharges, validateCharge, type ChargeKind, type PlatformChargesData } from '../pricing/platformChargesStore.ts';
import { anyRole, effectiveRoles } from '../auth/effectiveRoles';
import { FacilityPlansPanel } from './FacilityPlansPanel.tsx';

export const canEditPlatformPricing = (role: AppRole) => role === 'saas_admin';

const FR: Record<string, string> = {
  'Platform pricing': 'Tarification de la plateforme', 'Subscription plans': 'Offres d’abonnement', 'Monthly fee (XAF)': 'Redevance mensuelle (XAF)', 'Not configured': 'Non configuré',
  'Save': 'Enregistrer', 'Price band, discounts and trial': 'Fourchette de prix, remises et essai', 'Minimum monthly fee': 'Redevance mensuelle minimale', 'Maximum monthly fee': 'Redevance mensuelle maximale',
  'Quarterly discount %': 'Remise trimestrielle %', 'Annual discount %': 'Remise annuelle %', 'Trial length (months)': 'Durée de l’essai (mois)',
  'Other charges': 'Autres frais', 'Kind': 'Type', 'Name': 'Nom', 'Unit': 'Unité', 'Amount (XAF)': 'Montant (XAF)', 'Add charge': 'Ajouter des frais', 'Remove': 'Retirer',
  'Currency': 'Devise', 'Tax %': 'Taxe %', 'Platform administrators only.': 'Réservé aux administrateurs de la plateforme.',
  'Saved.': 'Enregistré.', 'Submitted for approval. It takes effect once another person approves it.': 'Soumis pour approbation. Il prendra effet quand une autre personne l’aura approuvé.', 'The platform pricing service is not enabled for this account.': 'Le service de tarification de la plateforme n’est pas activé pour ce compte.',
  'These charges are stored in this browser only until the platform pricing endpoint is available.': 'Ces frais sont conservés uniquement dans ce navigateur jusqu’à la disponibilité du service de tarification.',
  'module': 'module', 'add_on': 'option', 'data_storage': 'données / stockage', 'usage_api': 'usage / API', 'support_tier': 'niveau de support', 'research_licence': 'licence de données de recherche', 'messaging': 'messagerie (refacturation)', 'other': 'autre',
};
const field = 'border rounded px-2 py-1 w-full text-xs';
const whole = (s: string) => /^\d+$/.test(s.trim());

export const PlatformPricing: React.FC<{ role: AppRole; roles?: readonly AppRole[]; language?: string }> = ({ role, roles, language = 'en' }) => {
  const t = (s: string) => (language === 'fr' ? FR[s] ?? s : s);
  const api = useModuleApi('platform_admin', createControlPlaneApi);
  const catApi = useModuleApi('platform_admin', createPriceCatalogueApi);
  const mayEdit = anyRole(effectiveRoles(role, roles), canEditPlatformPricing);
  const [plans, setPlans] = useState<CpPlan[]>([]);
  const [fees, setFees] = useState<Record<string, string>>({});
  const [settings, setSettings] = useState<Record<keyof CpPricingSettings, string> | null>(null);
  const [error, setError] = useState<string | null>(null); const [note, setNote] = useState<string | null>(null);
  const [data, setData] = useState<PlatformChargesData>(() => loadPlatformCharges());
  const [draft, setDraft] = useState({ kind: 'module' as ChargeKind, name: '', unit: '', amount: '' });

  const load = useCallback(async () => {
    if (!api) return;
    try {
      const p = await api.listPlans(); setPlans(p);
      setFees(Object.fromEntries(p.map((x) => [x.id, x.monthlyFeeXaf == null ? '' : String(x.monthlyFeeXaf)])));
      const v = await api.getPricingSettings(); const s = v.settings;
      setSettings({ minMonthlyFeeXaf: s.minMonthlyFeeXaf == null ? '' : String(s.minMonthlyFeeXaf), maxMonthlyFeeXaf: s.maxMonthlyFeeXaf == null ? '' : String(s.maxMonthlyFeeXaf), quarterlyDiscountPct: s.quarterlyDiscountPct == null ? '' : String(s.quarterlyDiscountPct), annualDiscountPct: s.annualDiscountPct == null ? '' : String(s.annualDiscountPct), trialMonths: s.trialMonths == null ? '' : String(s.trialMonths) });
    } catch (e) { setError(toProblemInfo(e).message); }
  }, [api]);
  useEffect(() => { void load(); }, [load]);

  const savePlan = async (p: CpPlan) => {
    setError(null); setNote(null);
    if (!whole(fees[p.id] ?? '')) return setError(`${p.name}: ${t('Monthly fee (XAF)')} - whole XAF only.`);
    try { const r = await api!.setPlanPrice(p.id, { monthlyFeeXaf: Number(fees[p.id]) }); setNote(isDraftResult(r, 'monthlyFeeXaf') ? t('Proposed. A second platform admin must approve it before it is used.') : t('Saved.')); await load(); } catch (e) { setError(toProblemInfo(e).message); }
  };
  const saveSettings = async () => {
    if (!settings) return; setError(null); setNote(null);
    if (Object.values(settings).some((v) => v.trim() !== '' && !/^\d+(\.\d+)?$/.test(v.trim()))) return setError('Numbers only.');
    const num = (v: string) => (v.trim() === '' ? undefined : Number(v));   // empty = stays UNCONFIGURED, never a guessed number
    try {
      await api!.setPricingSettings({ minMonthlyFeeXaf: num(settings.minMonthlyFeeXaf), maxMonthlyFeeXaf: num(settings.maxMonthlyFeeXaf), quarterlyDiscountPct: num(settings.quarterlyDiscountPct),
        annualDiscountPct: num(settings.annualDiscountPct), trialMonths: num(settings.trialMonths) });
      setNote(t('Saved.')); await load();
    } catch (e) { setError(toProblemInfo(e).message); }
  };
  const persist = (next: PlatformChargesData) => { setData(next); if (!savePlatformCharges(next)) setError('This browser could not store the charges.'); else setNote(t('Saved.')); };
  const addCharge = () => {
    setError(null); const bad = validateCharge(draft); if (bad) return setError(bad);
    persist({ ...data, charges: [...data.charges, { id: `ch-${Date.now()}`, kind: draft.kind, name: draft.name.trim(), unit: draft.unit.trim(), amountXaf: Number(draft.amount) }] });
    setDraft({ kind: draft.kind, name: '', unit: '', amount: '' });
  };

  return (
    <section className="max-w-5xl mx-auto p-4 md:p-6 space-y-6 text-sm" lang={language} aria-labelledby="pp-title" data-testid="platform-pricing">
      <h1 id="pp-title" className="text-lg font-bold flex items-center gap-2"><Tags className="w-5 h-5 text-teal-700" aria-hidden="true" />{t('Platform pricing')}</h1>
      {!mayEdit && <p role="note" className="text-xs p-2 rounded border bg-slate-50">{t('Platform administrators only.')}</p>}
      {error && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{error}</div>}
      {note && <div role="status" className="p-2 rounded border border-emerald-300 bg-emerald-50 text-xs">{note}</div>}

      {/* Per-facility plans (defaults in src/platform/pricing.ts); a control-plane plan of the same name is priced through PUT /plans/{id}/price. */}
      <FacilityPlansPanel key={plans.map((p) => `${p.id}:${p.monthlyFeeXaf}`).join('|')} language={language} mayEdit={mayEdit} serverPlans={plans}
        onSaveServerPrice={async (p, fee) => { await api!.setPlanPrice(p.id, { monthlyFeeXaf: fee }); await load(); }} />

      <div className="space-y-2">
        <h2 className="font-bold">{t('Subscription plans')}</h2>
        {!api && <p role="status" className="text-xs p-2 rounded border bg-slate-50">{t('The platform pricing service is not enabled for this account.')}</p>}
        {api && (
          <table className="w-full border text-left" aria-label={t('Subscription plans')}>
            <thead><tr className="bg-slate-50 text-xs"><th className="p-2">{t('Name')}</th><th className="p-2">{t('Monthly fee (XAF)')}</th><th className="p-2" /></tr></thead>
            <tbody>
              {plans.map((p) => (
                <tr key={p.id} className="border-t" data-testid="plan-row">
                  <td className="p-2">{p.name}{p.monthlyFeeXaf == null && <em className="ml-1 text-amber-800">({t('Not configured')})</em>}</td>
                  <td className="p-1"><input className={field} inputMode="numeric" disabled={!mayEdit} aria-label={`${t('Monthly fee (XAF)')} ${p.name}`} value={fees[p.id] ?? ''} onChange={(e) => setFees({ ...fees, [p.id]: e.target.value })} /></td>
                  <td className="p-1">{mayEdit && <button type="button" onClick={() => savePlan(p)} aria-label={`${t('Save')} ${p.name}`} className="px-2 py-1 rounded border text-xs font-semibold cursor-pointer">{t('Save')}</button>}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>

      {api && settings && (
        <div className="space-y-2">
          <h2 className="font-bold">{t('Price band, discounts and trial')}</h2>
          <div className="grid sm:grid-cols-2 gap-2">
            {([['minMonthlyFeeXaf', 'Minimum monthly fee'], ['maxMonthlyFeeXaf', 'Maximum monthly fee'], ['quarterlyDiscountPct', 'Quarterly discount %'], ['annualDiscountPct', 'Annual discount %'], ['trialMonths', 'Trial length (months)']] as const).map(([k, l]) => (
              <label key={k} className="text-xs font-semibold">{t(l)}<input className={field} inputMode="decimal" disabled={!mayEdit} placeholder={t('UNCONFIGURED')} value={settings[k]} onChange={(e) => setSettings({ ...settings, [k]: e.target.value })} /></label>
            ))}
          </div>
          {mayEdit && <button type="button" onClick={saveSettings} aria-label={`${t('Save')} ${t('Price band, discounts and trial')}`} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold cursor-pointer">{t('Save')}</button>}
        </div>
      )}

      {catApi && <PriceCataloguePanel api={catApi} mayEdit={mayEdit} language={language} />}

      <div className="space-y-2">
        <h2 className="font-bold">{t('Other charges')}</h2>
        <p role="note" className="text-xs p-2 rounded border bg-amber-50 text-amber-900">{t('These charges are stored in this browser only until the platform pricing endpoint is available.')}</p>
        <div className="grid sm:grid-cols-2 gap-2">
          <label className="text-xs font-semibold">{t('Currency')}<input className={field} disabled={!mayEdit} value={data.settings.currency} onChange={(e) => persist({ ...data, settings: { ...data.settings, currency: e.target.value.toUpperCase().slice(0, 3) } })} /></label>
          <label className="text-xs font-semibold">{t('Tax %')}<input className={field} inputMode="decimal" disabled={!mayEdit} value={data.settings.taxPct ?? ''} onChange={(e) => persist({ ...data, settings: { ...data.settings, taxPct: e.target.value === '' ? null : Number(e.target.value) } })} /></label>
        </div>
        <table className="w-full border text-left" aria-label={t('Other charges')}>
          <thead><tr className="bg-slate-50 text-xs"><th className="p-2">{t('Kind')}</th><th className="p-2">{t('Name')}</th><th className="p-2">{t('Unit')}</th><th className="p-2">{t('Amount (XAF)')}</th><th className="p-2" /></tr></thead>
          <tbody>
            {data.charges.map((c) => (
              <tr key={c.id} className="border-t" data-testid="charge-row"><td className="p-2">{t(c.kind)}</td><td className="p-2">{c.name}</td><td className="p-2">{c.unit}</td><td className="p-2">{c.amountXaf.toLocaleString('en-US')}</td>
                <td className="p-1">{mayEdit && <button type="button" onClick={() => persist({ ...data, charges: data.charges.filter((x) => x.id !== c.id) })} className="px-2 py-1 rounded border text-xs cursor-pointer">{t('Remove')}</button>}</td></tr>
            ))}
          </tbody>
        </table>
        {mayEdit && (
          <div className="grid sm:grid-cols-5 gap-2 items-end">
            <label className="text-xs font-semibold">{t('Kind')}<select className={field} value={draft.kind} onChange={(e) => setDraft({ ...draft, kind: e.target.value as ChargeKind })}>{CHARGE_KINDS.map((k) => <option key={k} value={k}>{t(k)}</option>)}</select></label>
            <label className="text-xs font-semibold">{t('Name')}<input className={field} value={draft.name} onChange={(e) => setDraft({ ...draft, name: e.target.value })} /></label>
            <label className="text-xs font-semibold">{t('Unit')}<input className={field} value={draft.unit} onChange={(e) => setDraft({ ...draft, unit: e.target.value })} /></label>
            <label className="text-xs font-semibold">{t('Amount (XAF)')}<input className={field} inputMode="numeric" value={draft.amount} onChange={(e) => setDraft({ ...draft, amount: e.target.value })} /></label>
            <button type="button" onClick={addCharge} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold cursor-pointer">{t('Add charge')}</button>
          </div>
        )}
      </div>
    </section>
  );
};
