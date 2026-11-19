/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Payroll run (server mode, flag api.workforce; renders nothing when OFF): select a period, compute a DRAFT payslip for every active employee through
 * the server's payroll rule (POST /workforce/payslips, one Idempotency-Key per employee and month so a retry never duplicates), review, approve
 * (dual control: the server refuses an approval by the person who generated the payslip, and that refusal is shown as is), mark paid, and print
 * each payslip. Also shows the payroll summary for the period. Amounts are exactly what the server computed. Pay configuration stays in SalarySetup.
 */
import React, { useCallback, useState } from 'react';
import { useModuleApi } from '../../api/moduleSource';
import { toProblemInfo } from '../../api/apiCommon';
import { createWorkforceApi, type Payslip } from '../../api/workforceApi';
import { createPayrollSummaryApi, type PayrollSummary } from '../../api/financeReportsApi';
import { LabeledInput, ReportTable, btn, fmtXaf, primaryBtn } from './financeUi';
import { DocumentFooter, DocumentHeader, PrintStyle, printNode } from './documentAdapter';

type Tr = (en: string, fr: string) => string;
const thisMonth = () => new Date().toISOString().slice(0, 7);

export const PayrollRunPanel: React.FC<{ language?: string }> = ({ language }) => {
  const api = useModuleApi('workforce', createWorkforceApi);
  const sumApi = useModuleApi('workforce', createPayrollSummaryApi);
  const t: Tr = (en, fr) => (language === 'fr' ? fr : en);
  const [period, setPeriod] = useState(thisMonth());
  const [slips, setSlips] = useState<Payslip[]>([]);
  const [summary, setSummary] = useState<PayrollSummary | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [open, setOpen] = useState<Payslip | null>(null);

  const load = useCallback(async () => {
    if (!api) return;
    const all: Payslip[] = [];
    let cursor: string | undefined;
    do { const p = await api.listPayslips({ periodMonth: period, limit: 200, cursor }); all.push(...p.items); cursor = p.nextCursor ?? undefined; } while (cursor);
    setSlips(all);
    if (sumApi) { try { setSummary(await sumApi.summary({ fromMonth: period, toMonth: period })); } catch { setSummary(null); } }
  }, [api, sumApi, period]);

  if (!api) return null;
  const valid = /^\d{4}-(0[1-9]|1[0-2])$/.test(period);
  const act = async (label: string, fn: () => Promise<string | void>) => {
    setBusy(label); setError(null); setNotice(null);
    try { const m = await fn(); if (m) setNotice(m); await load(); } catch (e) { setError(toProblemInfo(e).message); } finally { setBusy(null); }
  };

  const compute = () => act('compute', async () => {
    const staff = [];
    let cursor: string | undefined;
    do { const p = await api.listStaffEmployees({ status: 'active', limit: 200, cursor }); staff.push(...p.items); cursor = p.nextCursor ?? undefined; } while (cursor);
    let made = 0; const failed: string[] = [];
    for (const s of staff) {
      const id = (s as { id: string }).id;
      try { await api.generatePayslip({ employeeId: id, periodMonth: period }, `payroll-run:${id}:${period}`); made++; }
      catch (e) { failed.push(`${s.fullName}: ${toProblemInfo(e).message}`); }
    }
    if (failed.length) setError(`${t('Not computed', 'Non calculés')} (${failed.length}): ${failed.join(' · ')}`);
    return `${made} ${t('payslips computed or already present for', 'bulletins calculés ou déjà présents pour')} ${period}.`;
  });
  const approve = (p: Payslip) => act(p.id, async () => { await api.approvePayslip(p.id); return `${p.payslipNumber} ${t('approved.', 'approuvé.')}`; });
  const pay = (p: Payslip) => act(p.id, async () => { await api.markPayslipPaid(p.id); return `${p.payslipNumber} ${t('marked paid.', 'marqué payé.')}`; });

  const status = (s: string) => ({ draft: t('Draft', 'Brouillon'), approved: t('Approved', 'Approuvé'), paid: t('Paid', 'Payé') }[s] ?? s);
  return (
    <section aria-labelledby="payroll-run-h" data-testid="payroll-run" lang={language === 'fr' ? 'fr' : 'en'} className="p-4 rounded-xl border border-slate-200 bg-white space-y-3 text-sm text-slate-900">
      <PrintStyle />
      <h2 id="payroll-run-h" className="text-base font-bold">{t('Payroll run', 'Exécution de la paie')}</h2>
      <p className="text-slate-700">{t('1. Select the month. 2. Compute payslips for all active staff. 3. Review. 4. A different person approves. 5. Mark paid and print.', "1. Choisir le mois. 2. Calculer les bulletins du personnel actif. 3. Vérifier. 4. Une autre personne approuve. 5. Marquer payé et imprimer.")}</p>
      <div className="flex flex-wrap gap-3 items-end">
        <LabeledInput label={t('Pay period (YYYY-MM)', 'Période de paie (AAAA-MM)')} type="month" value={period} onChange={setPeriod} />
        <button type="button" className={btn} disabled={!valid || busy !== null} onClick={() => void act('load', async () => undefined)}>{busy === 'load' ? t('Loading…', 'Chargement…') : t('Show period', 'Afficher la période')}</button>
        <button type="button" className={primaryBtn} disabled={!valid || busy !== null} aria-busy={busy === 'compute'} onClick={() => void compute()}>{busy === 'compute' ? t('Computing…', 'Calcul…') : t('Compute payslips', 'Calculer les bulletins')}</button>
      </div>
      <div role="status" aria-live="polite" className="text-slate-800">{notice ?? ''}</div>
      {error && <div role="alert" className="p-2 rounded border border-red-300 text-red-900">{error}</div>}
      {slips.length > 0 && (
        <div className="overflow-x-auto">
          <table className="min-w-full text-sm border-collapse">
            <thead><tr>{[t('Payslip', 'Bulletin'), t('Employee', 'Employé'), t('Gross', 'Brut'), t('Deductions', 'Retenues'), t('Net payable', 'Net à payer'), t('Status', 'Statut'), ''].map((h, i) => <th key={i} scope="col" className={`px-2 py-2 border-b border-slate-300 font-semibold ${i >= 2 && i <= 4 ? 'text-right' : 'text-left'}`}>{h}</th>)}</tr></thead>
            <tbody>{slips.map((p) => (
              <tr key={p.id} className="border-b border-slate-100">
                <td className="px-2 py-2">{p.payslipNumber}</td><td className="px-2 py-2">{p.employeeName ?? p.employeeId}</td>
                <td className="px-2 py-2 text-right tabular-nums whitespace-nowrap">{fmtXaf(p.grossSalaryXaf)}</td><td className="px-2 py-2 text-right tabular-nums whitespace-nowrap">{fmtXaf(p.totalEmployeeDeductionsXaf)}</td>
                <td className="px-2 py-2 text-right tabular-nums whitespace-nowrap">{fmtXaf(p.netPayableXaf)}</td><td className="px-2 py-2">{status(p.status)}</td>
                <td className="px-2 py-2"><div className="flex flex-wrap gap-2">
                  {p.status === 'draft' && <button type="button" className={btn} disabled={busy !== null} onClick={() => void approve(p)}>{busy === p.id ? '…' : t('Approve', 'Approuver')}</button>}
                  {p.status === 'approved' && <button type="button" className={btn} disabled={busy !== null} onClick={() => void pay(p)}>{busy === p.id ? '…' : t('Mark paid', 'Marquer payé')}</button>}
                  <button type="button" className={btn} onClick={() => setOpen(p)}>{t('Payslip', 'Bulletin')}</button>
                </div></td>
              </tr>))}</tbody>
          </table>
        </div>
      )}
      {open && (
        <div className="space-y-2 border-t border-slate-200 pt-3">
          <div className="flex gap-2"><button type="button" className={btn} onClick={() => printNode('payslip-doc')}>{t('Print / PDF', 'Imprimer / PDF')}</button><button type="button" className={btn} onClick={() => setOpen(null)}>{t('Close', 'Fermer')}</button></div>
          <div id="payslip-doc" className="bg-white">
            <DocumentHeader title={`${t('Payslip', 'Bulletin de paie')} ${open.payslipNumber}`} subtitle={`${open.employeeName ?? ''} · ${open.periodMonth}`} language={language} />
            <dl className="grid grid-cols-[1fr_auto] gap-x-4 gap-y-1">
              {([[t('Base salary', 'Salaire de base'), open.baseSalaryXaf], [t('Gross salary', 'Salaire brut'), open.grossSalaryXaf], [t('CNPS (employee)', 'CNPS (salarié)'), open.cnpsPvidEmployeeXaf], [t('IRPP', 'IRPP'), open.irppTaxXaf],
                [t('CAC', 'CAC'), open.cacSurtaxXaf], [t('Crédit foncier', 'Crédit foncier'), open.creditFoncierEmployeeXaf], [t('RAV', 'RAV'), open.ravTaxXaf], [t('TDL', 'TDL'), open.tdlTaxXaf],
                [t('Total deductions', 'Total retenues'), open.totalEmployeeDeductionsXaf], [t('Net payable', 'Net à payer'), open.netPayableXaf]] as [string, number | undefined][]).map(([k, v]) => (
                <React.Fragment key={k}><dt>{k}</dt><dd className="text-right tabular-nums">{fmtXaf(v)}</dd></React.Fragment>))}
            </dl>
            <p className="text-slate-700 mt-2">{t('Status', 'Statut')}: {status(open.status)}{open.approvedBy ? ` · ${t('approved by', 'approuvé par')} ${open.approvedBy}` : ''}</p>
            <DocumentFooter language={language} />
          </div>
        </div>
      )}
      {summary && (
        <ReportTable id="payroll-summary" title={t('Payroll summary', 'Récapitulatif de paie')} subtitle={period} language={language} csvName={`payroll-summary-${period}`} emptyText={t('No payslips for this period.', 'Aucun bulletin pour cette période.')}
          columns={[{ key: 'status', label: t('Status', 'Statut') }, { key: 'payslips', label: t('Payslips', 'Bulletins') }, { key: 'gross', label: t('Gross', 'Brut'), numeric: true }, { key: 'employeeDeductions', label: t('Deductions', 'Retenues'), numeric: true },
            { key: 'employerCnps', label: t('Employer CNPS', 'CNPS employeur'), numeric: true }, { key: 'netPayable', label: t('Net payable', 'Net à payer'), numeric: true }]}
          rows={summary.rows.map((r) => ({ ...r, status: status(r.status) }))} totals={{ ...summary.total, status: 'Total' }} />
      )}
    </section>
  );
};
