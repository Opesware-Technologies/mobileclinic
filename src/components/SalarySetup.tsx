/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Clinic salary configuration (D617): a table editor (grade, base salary, allowances, bonus, deductions, overtime rate, visible effective date)
 * plus CSV export / import with preview. The clinic's own numbers only; no default salary exists anywhere. Offline store today; the server
 * salary endpoint is not on main yet (see src/salary/salaryStore.ts: the only place to swap).
 */
import React, { useMemo, useState } from 'react';
import { Banknote } from 'lucide-react';
import type { AppRole, SalaryProfile } from '../types/index.ts';
import { exportSalariesCsv, previewSalariesCsv, type SalaryPreview } from '../salary/salaryCsv.ts';
import { useModuleApi } from '../api/dataSourceCommon';
import { createPayApi } from '../api/payPricingApi';
import { PayScalesPanel } from './PayScalesPanel.tsx';
import { loadSalaryData, saveSalaryProfile } from '../salary/salaryStore.ts';
import { anyRole, effectiveRoles } from '../auth/effectiveRoles';

export const canEditSalaries = (role: AppRole) => role === 'admin';

const FR: Record<string, string> = {
  'Salaries': 'Salaires', 'Employee': 'Employé', 'Grade / scale': 'Grade / échelle', 'Base salary': 'Salaire de base', 'On-call allowance': 'Prime de garde',
  'Clinical risk allowance': 'Prime de risque clinique', 'Transport and housing': 'Transport et logement', 'Other allowances': 'Autres indemnités', 'Bonus': 'Prime',
  'Fixed deductions': 'Retenues fixes', 'Overtime rate per hour': 'Taux horaire des heures supplémentaires', 'Effective date': 'Date d’effet',
  'Save salaries': 'Enregistrer les salaires', 'Export CSV': 'Exporter en CSV', 'Preview': 'Aperçu', 'Apply accepted rows': 'Appliquer les lignes acceptées',
  'Accepted': 'Acceptées', 'Rejected': 'Rejetées', 'Row': 'Ligne', 'Reason': 'Motif', 'Only an administrator can change salaries.': 'Seul un administrateur peut modifier les salaires.',
  'Paste CSV': 'Collez le CSV', 'Saved {n} salary record(s).': '{n} fiche(s) de salaire enregistrée(s).', 'Not set': 'Non défini',
  'Amounts are whole XAF. Statutory CNPS and tax are computed by the payroll engine, not here.': 'Montants en XAF entiers. Les cotisations CNPS et impôts légaux sont calculés par le moteur de paie, pas ici.',
};
const tr = (lang: string) => (s: string) => (lang === 'fr' ? FR[s] ?? s : s);

type Field = Exclude<keyof SalaryProfile, 'employeeId' | 'updatedAt' | 'grade' | 'effectiveDate'>;
const FIELDS: Array<[Field, string]> = [['baseSalaryXaf', 'Base salary'], ['onCallAllowanceXaf', 'On-call allowance'], ['clinicalRiskAllowanceXaf', 'Clinical risk allowance'],
  ['transportHousingAllowanceXaf', 'Transport and housing'], ['otherAllowancesXaf', 'Other allowances'], ['bonusXaf', 'Bonus'], ['deductionsXaf', 'Fixed deductions'], ['overtimeRateXaf', 'Overtime rate per hour']];
interface Row { grade: string; effectiveDate: string; values: Record<Field, string>; set: boolean }
const input = 'border rounded px-2 py-1 w-full text-xs';

export const SalarySetup: React.FC<{ role: AppRole; roles?: readonly AppRole[]; language?: string }> = ({ role, roles, language = 'en' }) => {
  const t = tr(language); const mayEdit = anyRole(effectiveRoles(role, roles), canEditSalaries);
  const payApi = useModuleApi('workforce', createPayApi);
  const [tick, setTick] = useState(0);
  const { staff, profiles } = useMemo(() => loadSalaryData(), [tick]);
  const [rows, setRows] = useState<Record<string, Row>>(() => {
    const out: Record<string, Row> = {};
    for (const e of loadSalaryData().staff) {
      const p = loadSalaryData().profiles.find((x) => x.employeeId === e.id);
      out[e.id] = { grade: p?.grade ?? '', effectiveDate: p?.effectiveDate ?? '', set: !!p, values: Object.fromEntries(FIELDS.map(([k]) => [k, p ? String(p[k]) : ''])) as Record<Field, string> };
    }
    return out;
  });
  const [error, setError] = useState<string | null>(null); const [note, setNote] = useState<string | null>(null);
  const [text, setText] = useState(''); const [preview, setPreview] = useState<{ text: string; p: SalaryPreview } | null>(null);
  const patch = (id: string, f: Partial<Row>) => setRows((r) => ({ ...r, [id]: { ...r[id], ...f } }));

  const save = () => {
    setError(null); setNote(null); let n = 0;
    for (const e of staff) {
      const r = rows[e.id]; const touched = r.grade || r.effectiveDate || Object.values(r.values).some((v) => v !== '');
      if (!touched) continue;
      const bad = FIELDS.find(([k]) => !/^\d+$/.test(r.values[k].trim()));
      if (bad) return setError(`${e.employeeNumber}: ${t(bad[1])} must be a whole number of XAF.`);
      if (!r.grade.trim()) return setError(`${e.employeeNumber}: ${t('Grade / scale')} required.`);
      if (!/^\d{4}-\d{2}-\d{2}$/.test(r.effectiveDate)) return setError(`${e.employeeNumber}: ${t('Effective date')} YYYY-MM-DD.`);
      try {
        saveSalaryProfile({ employeeId: e.id, grade: r.grade.trim(), effectiveDate: r.effectiveDate, ...(Object.fromEntries(FIELDS.map(([k]) => [k, Number(r.values[k])])) as Record<Field, number>) });
        n++;
      } catch (err) { return setError(`${e.employeeNumber}: ${err instanceof Error ? err.message : 'not saved'}`); }
    }
    setNote(t('Saved {n} salary record(s).').replace('{n}', String(n))); setTick((x) => x + 1);
  };
  const download = () => {
    const url = URL.createObjectURL(new Blob([exportSalariesCsv(staff, profiles)], { type: 'text/csv' }));
    const a = document.createElement('a'); a.href = url; a.download = 'clinic-salaries.csv'; a.click(); URL.revokeObjectURL(url);
  };
  const ready = !!preview && preview.text === text && preview.p.accepted.length > 0;
  const apply = () => {
    if (!preview || preview.text !== text) return; setError(null); let n = 0;
    try { for (const r of preview.p.accepted) if (r.action !== 'unchanged') { saveSalaryProfile(r.profile); n++; } } catch (e) { return setError(e instanceof Error ? e.message : 'not saved'); }
    setNote(t('Saved {n} salary record(s).').replace('{n}', String(n))); setPreview(null); setTick((x) => x + 1);
    setRows((old) => { const next = { ...old }; for (const r of preview.p.accepted) { const p = r.profile; next[p.employeeId] = { grade: p.grade, effectiveDate: p.effectiveDate, set: true, values: Object.fromEntries(FIELDS.map(([k]) => [k, String(p[k])])) as Record<Field, string> }; } return next; });
  };

  return (
    <section className="max-w-7xl mx-auto p-4 md:p-6 space-y-4 text-sm" lang={language} aria-labelledby="salary-title" data-testid="salary-setup">
      <h1 id="salary-title" className="text-lg font-bold flex items-center gap-2"><Banknote className="w-5 h-5 text-teal-700" aria-hidden="true" />{t('Salaries')}</h1>
      <p role="note" className="text-xs p-2 rounded border bg-slate-50">{t('Amounts are whole XAF. Statutory CNPS and tax are computed by the payroll engine, not here.')}</p>
      {!mayEdit && <p role="note" className="text-xs p-2 rounded border bg-slate-50">{t('Only an administrator can change salaries.')}</p>}
      {error && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{error}</div>}
      {note && <div role="status" className="p-2 rounded border border-emerald-300 bg-emerald-50 text-xs">{note}</div>}
      <div className="overflow-x-auto">
        <table className="w-full border text-left" aria-label={t('Salaries')}>
          <thead><tr className="bg-slate-50 text-xs">
            <th className="p-2">{t('Employee')}</th><th className="p-2">{t('Grade / scale')}</th>{FIELDS.map(([k, l]) => <th key={k} className="p-2">{t(l)}</th>)}<th className="p-2">{t('Effective date')}</th>
          </tr></thead>
          <tbody>
            {staff.map((e) => { const r = rows[e.id]; if (!r) return null; return (
              <tr key={e.id} className="border-t" data-testid="salary-row">
                <td className="p-1 whitespace-nowrap">{e.employeeNumber} · {e.fullName}{!r.set && <em className="ml-1 text-amber-800">({t('Not set')})</em>}</td>
                <td className="p-1"><input className={input} disabled={!mayEdit} value={r.grade} aria-label={`${t('Grade / scale')} ${e.employeeNumber}`} onChange={(ev) => patch(e.id, { grade: ev.target.value })} /></td>
                {FIELDS.map(([k, l]) => <td key={k} className="p-1"><input className={input} inputMode="numeric" disabled={!mayEdit} value={r.values[k]} aria-label={`${t(l)} ${e.employeeNumber}`} onChange={(ev) => patch(e.id, { values: { ...r.values, [k]: ev.target.value } })} /></td>)}
                <td className="p-1"><input className={input} type="date" disabled={!mayEdit} value={r.effectiveDate} aria-label={`${t('Effective date')} ${e.employeeNumber}`} onChange={(ev) => patch(e.id, { effectiveDate: ev.target.value })} /></td>
              </tr>); })}
          </tbody>
        </table>
      </div>
      {mayEdit && <button type="button" onClick={save} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold cursor-pointer">{t('Save salaries')}</button>}
      <div className="space-y-2">
        <button type="button" onClick={download} className="px-3 py-1.5 rounded-lg border text-xs font-semibold cursor-pointer">{t('Export CSV')}</button>
        {mayEdit && <>
          <label className="block text-xs font-semibold">{t('Paste CSV')}<textarea className={`${input} h-28 font-mono`} value={text} onChange={(e) => setText(e.target.value)} /></label>
          <div className="flex gap-2">
            <button type="button" disabled={!text.trim()} onClick={() => setPreview({ text, p: previewSalariesCsv(text, staff, profiles) })} className="px-3 py-1.5 rounded-lg border text-xs font-semibold disabled:opacity-40 cursor-pointer">{t('Preview')}</button>
            <button type="button" disabled={!ready} onClick={apply} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold disabled:opacity-40 cursor-pointer">{t('Apply accepted rows')}</button>
          </div>
        </>}
        {preview && preview.text === text && (
          <div data-testid="salary-preview" className="space-y-1">
            <p role="status" className="text-xs">{t('Accepted')}: {preview.p.accepted.length}. {t('Rejected')}: {preview.p.counts.rejected}.</p>
            {preview.p.rejected.length > 0 && <table className="border text-xs w-full" aria-label={t('Rejected')}><tbody>{preview.p.rejected.map((r, i) => <tr key={i} className="border-t" data-testid="salary-rejected"><td className="p-1">{t('Row')} {r.line}</td><td className="p-1">{r.reason}</td></tr>)}</tbody></table>}
          </div>
        )}
      </div>
      {payApi && <PayScalesPanel api={payApi} mayEdit={mayEdit} language={language} />}
    </section>
  );
};
