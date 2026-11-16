/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Server pay scales (flag api.workforce ON) shown under the Salaries screen. Grade base salary per effective date; employee resolved
 * base read-only (UNCONFIGURED when neither a scale nor an explicit base exists). A write may answer "saved" or "submitted for approval".
 */
import React, { useCallback, useEffect, useState } from 'react';
import { toProblemInfo } from '../api/apiCommon';
import { isDraftResult, type PayApi, type PayScale, type EmployeePayList } from '../api/payPricingApi';

const FR: Record<string, string> = {
  'Server pay scales': 'Échelles de paie du serveur', 'Grade': 'Grade', 'Base salary (XAF)': 'Salaire de base (XAF)', 'Effective from': 'En vigueur depuis', 'Save scale': 'Enregistrer l’échelle',
  'UNCONFIGURED': 'NON CONFIGURÉ', 'Employee pay (resolved base)': 'Paie des employés (base retenue)', 'Employee': 'Employé', 'Base from scale': 'Base issue de l’échelle',
  'Saved.': 'Enregistré.', 'Submitted for approval. It takes effect once another person approves it.': 'Soumis pour approbation. Il prendra effet quand une autre personne l’aura approuvé.',
  'Whole XAF and a date are required.': 'Un montant entier en XAF et une date sont requis.', 'Grade code': 'Code du grade',
};

export const PayScalesPanel: React.FC<{ api: PayApi; mayEdit: boolean; language?: string }> = ({ api, mayEdit, language = 'en' }) => {
  const t = (s: string) => (language === 'fr' ? FR[s] ?? s : s);
  const [scales, setScales] = useState<PayScale[]>([]);
  const [pay, setPay] = useState<EmployeePayList | null>(null);
  const [draft, setDraft] = useState({ grade: '', amount: '', from: '' });
  const [error, setError] = useState<string | null>(null); const [note, setNote] = useState<string | null>(null);
  const load = useCallback(async () => {
    try { setScales((await api.listPayScales()).items); setPay(await api.listPayConfigurations()); } catch (e) { setError(toProblemInfo(e).message); }
  }, [api]);
  useEffect(() => { void load(); }, [load]);
  const save = async () => {
    setError(null); setNote(null);
    if (!draft.grade.trim() || !/^\d+$/.test(draft.amount.trim()) || !/^\d{4}-\d{2}-\d{2}$/.test(draft.from)) return setError(t('Whole XAF and a date are required.'));
    const known = scales.find((s) => s.gradeCode === draft.grade.trim().toUpperCase());
    try {
      const r = await api.putPayScale(draft.grade.trim(), { effectiveFrom: draft.from, baseSalaryXaf: Number(draft.amount), expectedVersion: known?.version ?? 0 });
      setNote(isDraftResult(r, 'scale') ? t('Submitted for approval. It takes effect once another person approves it.') : t('Saved.'));
      setDraft({ grade: '', amount: '', from: '' }); await load();
    } catch (e) { setError(toProblemInfo(e).message); }
  };
  const f = 'border rounded px-2 py-1 w-full text-xs';
  return (
    <div className="space-y-2" data-testid="pay-scales-panel">
      <h2 className="font-bold">{t('Server pay scales')}</h2>
      {error && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{error}</div>}
      {note && <div role="status" className="p-2 rounded border border-emerald-300 bg-emerald-50 text-xs">{note}</div>}
      <table className="w-full border text-left text-xs" aria-label={t('Server pay scales')}>
        <thead><tr className="bg-slate-50"><th className="p-2">{t('Grade')}</th><th className="p-2">{t('Base salary (XAF)')}</th><th className="p-2">{t('Effective from')}</th></tr></thead>
        <tbody>{scales.map((s) => <tr key={s.id} className="border-t" data-testid="scale-row"><td className="p-2">{s.gradeCode}</td><td className="p-2">{s.baseSalaryXaf.toLocaleString('en-US')}</td><td className="p-2">{s.effectiveFrom}</td></tr>)}</tbody>
      </table>
      {mayEdit && (
        <div className="grid sm:grid-cols-4 gap-2 items-end">
          <label className="text-xs font-semibold">{t('Grade code')}<input className={f} value={draft.grade} onChange={(e) => setDraft({ ...draft, grade: e.target.value })} /></label>
          <label className="text-xs font-semibold">{t('Base salary (XAF)')}<input className={f} inputMode="numeric" value={draft.amount} onChange={(e) => setDraft({ ...draft, amount: e.target.value })} /></label>
          <label className="text-xs font-semibold">{t('Effective from')}<input className={f} type="date" value={draft.from} onChange={(e) => setDraft({ ...draft, from: e.target.value })} /></label>
          <button type="button" onClick={save} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold cursor-pointer">{t('Save scale')}</button>
        </div>
      )}
      {pay && (
        <table className="w-full border text-left text-xs" aria-label={t('Employee pay (resolved base)')}>
          <thead><tr className="bg-slate-50"><th className="p-2">{t('Employee')}</th><th className="p-2">{t('Base salary (XAF)')}</th></tr></thead>
          <tbody>{pay.items.map((i) => {
            const b = i.current.resolvedBaseSalaryXaf;
            return <tr key={i.employeeId} className="border-t" data-testid="emp-pay-row"><td className="p-2">{i.employeeNumber} · {i.fullName}</td>
              <td className="p-2">{b == null ? <em className="text-amber-800">{t('UNCONFIGURED')}</em> : <>{b.toLocaleString('en-US')}{i.current.baseFromScale && <span className="ml-1 text-slate-500">({t('Base from scale')})</span>}</>}</td></tr>;
          })}</tbody>
        </table>
      )}
    </div>
  );
};
