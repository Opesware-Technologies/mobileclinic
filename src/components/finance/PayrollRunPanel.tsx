/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Payroll run and approval (server mode, flag api.workforce; renders nothing when OFF). Segregation of duties (maker-checker):
 * - PREPARE (hr_payroll or admin): select a period, compute a DRAFT payslip for every active employee through the server's payroll rule (one Idempotency-Key per
 *   employee and month so a retry never duplicates), review, and SUBMIT each draft for approval.
 * - CHECK (admin or accountant, never the preparer): APPROVE or REJECT (back to draft with a reason) a submitted payslip, then RELEASE PAYMENT of an approved one.
 * The server enforces every rule (403 wrong role, 409 same person); this screen only hides what the user may not do and explains why. Each transition sends
 * If-Match (the payslip version) and an Idempotency-Key. Amounts are exactly what the server computed. Pay configuration stays in SalarySetup.
 */
import React, { useCallback, useEffect, useState } from 'react';
import { useModuleApi } from '../../api/moduleSource';
import { toProblemInfo } from '../../api/apiCommon';
import { createWorkforceApi, type Payslip } from '../../api/workforceApi';
import { useRuntimeApi } from '../../api/kernelSource';
import { createIdentityApi } from '../../api/identityApi';
import { anyRole } from '../../auth/effectiveRoles';
import { createPayrollSummaryApi, type PayrollSummary } from '../../api/financeReportsApi';
import { LabeledInput, ReportTable, btn, fmtXaf, primaryBtn } from './financeUi';
import { DocumentFooter, DocumentHeader, PrintStyle, printNode } from './documentAdapter';

type Tr = (en: string, fr: string) => string;
const thisMonth = () => new Date().toISOString().slice(0, 7);

export const PREPARER_ROLES = ['admin', 'hr_payroll'] as const;
export const CHECKER_ROLES = ['admin', 'accountant'] as const;

/** What the user may do with a payslip: role union, and never check their own preparation. Unknown roles/actor leave the decision to the server. */
export function payslipActions(p: Pick<Payslip, 'status' | 'preparedBy'>, roles: readonly string[] | null, actorId: string | null) {
  const prepare = roles === null || anyRole(roles, PREPARER_ROLES);
  const check = roles === null || anyRole(roles, CHECKER_ROLES);
  const ownWork = !!actorId && !!p.preparedBy && p.preparedBy === actorId;
  return {
    submit: p.status === 'draft' && prepare,
    approve: p.status === 'submitted' && check && !ownWork,
    reject: p.status === 'submitted' && check && !ownWork,
    pay: p.status === 'approved' && check && !ownWork,
    blockedAsPreparer: check && ownWork && (p.status === 'submitted' || p.status === 'approved'),
  };
}

export const PayrollRunPanel: React.FC<{ language?: string; roles?: readonly string[] }> = ({ language, roles: uiRoles }) => {
  const api = useModuleApi('workforce', createWorkforceApi);
  const identity = useRuntimeApi(createIdentityApi);
  const [me, setMe] = useState<{ actorId: string | null; roles: string[] | null }>({ actorId: null, roles: null });
  useEffect(() => {
    let live = true;
    if (identity) identity.me().then((m) => { if (live) setMe({ actorId: m?.actorId ?? null, roles: Array.isArray(m?.roles) && m.roles.length ? m.roles : null }); }).catch(() => undefined);
    return () => { live = false; };
  }, [identity]);
  const roles: readonly string[] | null = me.roles ?? (uiRoles && uiRoles.length ? uiRoles : null);
  const sumApi = useModuleApi('workforce', createPayrollSummaryApi);
  const t: Tr = (en, fr) => (language === 'fr' ? fr : en);
  const [period, setPeriod] = useState(thisMonth());
  const [slips, setSlips] = useState<Payslip[]>([]);
  const [summary, setSummary] = useState<PayrollSummary | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [open, setOpen] = useState<Payslip | null>(null);
  const [rejecting, setRejecting] = useState<{ id: string; reason: string } | null>(null);

  const load = useCallback(async () => {
    if (!api) return;
    const all: Payslip[] = [];
    let cursor: string | undefined;
    do { const p = await api.listPayslips({ periodMonth: period, limit: 200, cursor }); all.push(...p.items); cursor = p.nextCursor ?? undefined; } while (cursor);
    setSlips(all);
    if (sumApi) { try { const r = await sumApi.summary({ fromMonth: period, toMonth: period }); setSummary(Array.isArray(r?.rows) ? r : null); } catch { setSummary(null); } }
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
  const key = (p: Payslip, what: string) => `payslip-${what}:${p.id}:${p.version}`;
  const submit = (p: Payslip) => act(p.id, async () => { await api.submitPayslip(p.id, p.version, key(p, 'submit')); return `${p.payslipNumber} ${t('submitted for approval.', 'soumis pour approbation.')}`; });
  const approve = (p: Payslip) => act(p.id, async () => { await api.approvePayslip(p.id, p.version, key(p, 'approve')); return `${p.payslipNumber} ${t('approved.', 'approuvé.')}`; });
  const reject = (p: Payslip, reason: string) => act(p.id, async () => { await api.rejectPayslip(p.id, p.version, reason, key(p, 'reject')); setRejecting(null); return `${p.payslipNumber} ${t('returned to the preparer.', 'renvoyé au préparateur.')}`; });
  const pay = (p: Payslip) => act(p.id, async () => { await api.markPayslipPaid(p.id, p.version, key(p, 'pay')); return `${p.payslipNumber} ${t('payment released.', 'paiement libéré.')}`; });
  const mayPrepare = roles === null || anyRole(roles, PREPARER_ROLES);
  const mayCheck = roles === null || anyRole(roles, CHECKER_ROLES);

  const status = (s: string) => ({ draft: t('Draft', 'Brouillon'), submitted: t('Awaiting approval', 'En attente d’approbation'), approved: t('Approved', 'Approuvé'), paid: t('Paid', 'Payé') }[s] ?? s);
  return (
    <section aria-labelledby="payroll-run-h" data-testid="payroll-run" lang={language === 'fr' ? 'fr' : 'en'} className="p-4 rounded-xl border border-slate-200 bg-white space-y-3 text-sm text-slate-900">
      <PrintStyle />
      <h2 id="payroll-run-h" className="text-base font-bold">{t('Payroll run and approval', 'Paie : préparation et approbation')}</h2>
      <ol className="text-slate-700 list-decimal pl-5" data-testid="payroll-workflow">
        <li>{t('Payroll (HR) computes the payslips for the month and submits them for approval.', 'La paie (RH) calcule les bulletins du mois et les soumet pour approbation.')}</li>
        <li>{t('Finance (accountant or administrator) approves or rejects them with a reason. The person who prepared a payslip can never approve it.', 'La finance (comptable ou administrateur) les approuve ou les rejette avec un motif. La personne qui a préparé un bulletin ne peut jamais l’approuver.')}</li>
        <li>{t('Finance releases the payment of approved payslips, again never the preparer. Every step is recorded in the audit trail.', 'La finance libère le paiement des bulletins approuvés, jamais par le préparateur. Chaque étape est enregistrée dans le journal d’audit.')}</li>
      </ol>
      {!mayPrepare && mayCheck && <p className="text-slate-700" data-testid="payroll-checker-note">{t('Your role reviews, approves and pays payroll; payslips are prepared by payroll (HR). Personal identifiers are hidden from finance.', 'Votre rôle vérifie, approuve et paie la paie ; les bulletins sont préparés par la paie (RH). Les identifiants personnels sont masqués pour la finance.')}</p>}
      <div className="flex flex-wrap gap-3 items-end">
        <LabeledInput label={t('Pay period (YYYY-MM)', 'Période de paie (AAAA-MM)')} type="month" value={period} onChange={setPeriod} />
        <button type="button" className={btn} disabled={!valid || busy !== null} onClick={() => void act('load', async () => undefined)}>{busy === 'load' ? t('Loading…', 'Chargement…') : t('Show period', 'Afficher la période')}</button>
        {mayPrepare && <button type="button" className={primaryBtn} disabled={!valid || busy !== null} aria-busy={busy === 'compute'} onClick={() => void compute()}>{busy === 'compute' ? t('Computing…', 'Calcul…') : t('Compute payslips', 'Calculer les bulletins')}</button>}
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
                <td className="px-2 py-2">{(() => { const a = payslipActions(p, roles, me.actorId); return (<div className="flex flex-wrap gap-2 items-center">
                  {a.submit && <button type="button" className={btn} disabled={busy !== null} aria-busy={busy === p.id} onClick={() => void submit(p)}>{busy === p.id ? '…' : t('Submit for approval', 'Soumettre pour approbation')}</button>}
                  {a.approve && <button type="button" className={btn} disabled={busy !== null} aria-busy={busy === p.id} onClick={() => void approve(p)}>{busy === p.id ? '…' : t('Approve', 'Approuver')}</button>}
                  {a.reject && <button type="button" className={btn} disabled={busy !== null} onClick={() => setRejecting({ id: p.id, reason: '' })}>{t('Reject', 'Rejeter')}</button>}
                  {a.pay && <button type="button" className={btn} disabled={busy !== null} aria-busy={busy === p.id} onClick={() => void pay(p)}>{busy === p.id ? '…' : t('Release payment', 'Libérer le paiement')}</button>}
                  <button type="button" className={btn} onClick={() => setOpen(p)}>{t('Payslip', 'Bulletin')}</button>
                  {a.blockedAsPreparer && <span className="text-slate-700" data-testid={`sod-note-${p.id}`}>{t('You prepared this payslip: another person must approve it and release the payment.', 'Vous avez préparé ce bulletin : une autre personne doit l’approuver et libérer le paiement.')}</span>}
                  {p.status === 'draft' && p.rejectionReason && <span className="text-red-800">{t('Rejected', 'Rejeté')}{p.rejectedBy ? ` (${p.rejectedBy})` : ''}: {p.rejectionReason}</span>}
                  {rejecting?.id === p.id && (
                    <form className="flex flex-wrap gap-2 items-end" onSubmit={(e) => { e.preventDefault(); if (rejecting.reason.trim()) void reject(p, rejecting.reason.trim()); }}>
                      <LabeledInput label={t('Reason for rejection', 'Motif du rejet')} value={rejecting.reason} onChange={(v) => setRejecting({ id: p.id, reason: v })} />
                      <button type="submit" className={btn} disabled={busy !== null || !rejecting.reason.trim()}>{t('Send back', 'Renvoyer')}</button>
                      <button type="button" className={btn} onClick={() => setRejecting(null)}>{t('Cancel', 'Annuler')}</button>
                    </form>)}
                </div>); })()}</td>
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
            <p className="text-slate-700 mt-2">{t('Status', 'Statut')}: {status(open.status)}{open.preparedBy ? ` · ${t('prepared by', 'préparé par')} ${open.preparedBy}` : ''}{open.approvedBy ? ` · ${t('approved by', 'approuvé par')} ${open.approvedBy}` : ''}{open.paidBy ? ` · ${t('paid by', 'payé par')} ${open.paidBy}` : ''}</p>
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
