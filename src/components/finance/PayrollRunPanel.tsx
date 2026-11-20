/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Payroll run and approval (server mode, flag api.workforce; renders nothing when OFF). Segregation of duties (maker-checker):
 * - PREPARE (hr_payroll or admin): select a period, compute a DRAFT payslip for every active employee through the server's payroll rule (one Idempotency-Key per
 *   employee and month so a retry never duplicates), review, and SUBMIT each draft for approval.
 * - CHECK (admin or accountant, never the preparer): APPROVE or REJECT (back to draft with a reason) a submitted payslip, then RELEASE PAYMENT of an approved one.
 * The server enforces every rule (403 wrong role, 409 same person); this screen only hides what the user may not do and explains why. Each transition sends
 * If-Match (the payslip version) and an Idempotency-Key. Amounts are exactly what the server computed. Pay configuration stays in SalarySetup.
 * PAYROLL RUNS (V60420): the payslips of a period are grouped in a run; HR submits the whole run and finance approves, rejects or pays it as ONE action, with the run totals
 * (frozen at submission) shown. Only off-cycle payslips (not in a run) move one by one. While a payslip is DRAFT, HR edits its adjustment lines (bonus, overtime, advance recovery,
 * correction, reversal...) with a reason; the server recomputes the payslip and refuses any change once submitted.
 */
import React, { useCallback, useEffect, useState } from 'react';
import { useModuleApi } from '../../api/moduleSource';
import { toProblemInfo } from '../../api/apiCommon';
import { createWorkforceApi, type Payslip, type PayrollRun, type PayrollAdjustment } from '../../api/workforceApi';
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

/** What the user may do with a whole run: the preparer and the submitter never approve, reject or pay it. */
export function runActions(r: Pick<PayrollRun, 'status' | 'preparedBy' | 'submittedBy'>, roles: readonly string[] | null, actorId: string | null) {
  const prepare = roles === null || anyRole(roles, PREPARER_ROLES);
  const check = roles === null || anyRole(roles, CHECKER_ROLES);
  const ownWork = !!actorId && (r.preparedBy === actorId || r.submittedBy === actorId);
  return {
    submit: r.status === 'draft' && prepare,
    approve: r.status === 'submitted' && check && !ownWork,
    reject: r.status === 'submitted' && check && !ownWork,
    pay: r.status === 'approved' && check && !ownWork,
    blockedAsPreparer: check && ownWork && (r.status === 'submitted' || r.status === 'approved'),
  };
}

export const ADJUSTMENT_TYPES = ['bonus', 'overtime', 'allowance', 'advance_recovery', 'loan_repayment', 'correction', 'reversal', 'other'] as const;
const EARNING_ONLY = ['bonus', 'overtime', 'allowance'];
const DEDUCTION_ONLY = ['advance_recovery', 'loan_repayment'];

type Api = NonNullable<ReturnType<typeof createWorkforceApi>>;

/** Adjustment lines of one DRAFT payslip: add (kind, type, amount, reason) and remove (with a reason). Every change goes to the server, which recomputes and audits it. */
export const AdjustmentEditor: React.FC<{ api: Api; payslip: Payslip; t: Tr; editable: boolean; onChanged: () => Promise<void> }> = ({ api, payslip, t, editable, onChanged }) => {
  const [items, setItems] = useState<PayrollAdjustment[] | null>(null);
  const [form, setForm] = useState({ kind: 'earning', type: 'bonus', amount: '', reason: '', related: '' });
  const [removing, setRemoving] = useState<{ id: string; reason: string } | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const reload = useCallback(async () => { try { setItems((await api.listPayslipAdjustments(payslip.id)).items ?? []); } catch (e) { setError(toProblemInfo(e).message); } }, [api, payslip.id]);
  useEffect(() => { void reload(); }, [reload]);
  const typeLabel = (x: string) => ({ bonus: t('Bonus', 'Prime'), overtime: t('Overtime', 'Heures supplémentaires'), allowance: t('Allowance', 'Indemnité'), advance_recovery: t('Advance recovery', 'Remboursement d’avance'),
    loan_repayment: t('Loan repayment', 'Remboursement de prêt'), correction: t('Correction', 'Correction'), reversal: t('Reversal of a paid payslip', 'Régularisation d’un bulletin payé'), other: t('Other', 'Autre') }[x] ?? x);
  const amount = Number(form.amount);
  const typeOk = !(EARNING_ONLY.includes(form.type) && form.kind !== 'earning') && !(DEDUCTION_ONLY.includes(form.type) && form.kind !== 'deduction');
  const valid = Number.isInteger(amount) && amount > 0 && form.reason.trim().length > 0 && typeOk && (form.type !== 'reversal' || form.related.trim().length > 0);
  const run = async (fn: () => Promise<unknown>) => {
    setBusy(true); setError(null);
    try { await fn(); await onChanged(); await reload(); } catch (e) { setError(toProblemInfo(e).message); } finally { setBusy(false); }
  };
  const add = () => run(async () => {
    await api.addPayslipAdjustment(payslip.id, payslip.version, { kind: form.kind as 'earning' | 'deduction', type: form.type as (typeof ADJUSTMENT_TYPES)[number], amountXaf: amount, reason: form.reason.trim(),
      relatedPayslipId: form.related.trim() || null }, `payslip-adjust:${payslip.id}:${payslip.version}`);
    setForm({ ...form, amount: '', reason: '', related: '' });
  });
  const remove = (a: PayrollAdjustment, reason: string) => run(async () => { await api.removePayslipAdjustment(payslip.id, a.id, payslip.version, reason, `payslip-adjust-remove:${a.id}:${payslip.version}`); setRemoving(null); });
  return (
    <div className="space-y-2 border border-slate-200 rounded p-3" data-testid={`adjustments-${payslip.id}`}>
      <h4 className="font-semibold">{t('Adjustments', 'Ajustements')} · {payslip.payslipNumber}</h4>
      {!editable && <p className="text-slate-700">{t('Amounts are locked once the payslip is submitted. Before payment, ask finance to reject it; after payment, add a reversal or correction in the next run.', 'Les montants sont verrouillés dès la soumission. Avant paiement, demandez à la finance de le rejeter ; après paiement, ajoutez une régularisation ou une correction dans la paie suivante.')}</p>}
      {error && <div role="alert" className="p-2 rounded border border-red-300 text-red-900">{error}</div>}
      {items && items.length === 0 && <p className="text-slate-700">{t('No adjustment lines.', 'Aucune ligne d’ajustement.')}</p>}
      {items && items.length > 0 && (
        <ul className="space-y-1">{items.map((a) => (
          <li key={a.id} className={`flex flex-wrap gap-2 items-center ${a.active ? '' : 'line-through text-slate-600'}`}>
            <span>{typeLabel(a.type)} ({a.kind === 'earning' ? t('earning', 'gain') : t('deduction', 'retenue')})</span>
            <span className="tabular-nums">{a.kind === 'deduction' ? '−' : '+'}{fmtXaf(a.amountXaf)}</span>
            <span className="text-slate-700">{a.reason} · {a.createdBy}</span>
            {!a.active && <span className="text-slate-700">{t('removed by', 'retiré par')} {a.removedBy}: {a.removalReason}</span>}
            {a.active && editable && removing?.id !== a.id && <button type="button" className={btn} disabled={busy} onClick={() => setRemoving({ id: a.id, reason: '' })}>{t('Remove', 'Retirer')}</button>}
            {removing?.id === a.id && (
              <form className="flex flex-wrap gap-2 items-end" onSubmit={(e) => { e.preventDefault(); if (removing.reason.trim()) void remove(a, removing.reason.trim()); }}>
                <LabeledInput label={t('Reason for removal', 'Motif du retrait')} value={removing.reason} onChange={(v) => setRemoving({ id: a.id, reason: v })} />
                <button type="submit" className={btn} disabled={busy || !removing.reason.trim()}>{t('Confirm removal', 'Confirmer le retrait')}</button>
                <button type="button" className={btn} onClick={() => setRemoving(null)}>{t('Cancel', 'Annuler')}</button>
              </form>)}
          </li>))}</ul>)}
      {editable && (
        <form className="flex flex-wrap gap-3 items-end" onSubmit={(e) => { e.preventDefault(); if (valid) void add(); }}>
          <label className="flex flex-col text-sm">{t('Kind', 'Nature')}
            <select className="border border-slate-300 rounded px-2 py-1" value={form.kind} onChange={(e) => setForm({ ...form, kind: e.target.value })}>
              <option value="earning">{t('Earning', 'Gain')}</option><option value="deduction">{t('Deduction', 'Retenue')}</option></select></label>
          <label className="flex flex-col text-sm">{t('Type', 'Type')}
            <select className="border border-slate-300 rounded px-2 py-1" value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value, kind: EARNING_ONLY.includes(e.target.value) ? 'earning' : DEDUCTION_ONLY.includes(e.target.value) ? 'deduction' : form.kind })}>
              {ADJUSTMENT_TYPES.map((x) => <option key={x} value={x}>{typeLabel(x)}</option>)}</select></label>
          <LabeledInput label={t('Amount (XAF)', 'Montant (XAF)')} type="number" value={form.amount} onChange={(v) => setForm({ ...form, amount: v })} />
          <LabeledInput label={t('Reason', 'Motif')} value={form.reason} onChange={(v) => setForm({ ...form, reason: v })} />
          {form.type === 'reversal' && <LabeledInput label={t('Paid payslip id being corrected', 'Identifiant du bulletin payé corrigé')} value={form.related} onChange={(v) => setForm({ ...form, related: v })} />}
          <button type="submit" className={primaryBtn} disabled={busy || !valid} aria-busy={busy}>{busy ? '…' : t('Add adjustment', 'Ajouter l’ajustement')}</button>
        </form>)}
    </div>
  );
};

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
  const [run, setRun] = useState<PayrollRun | null>(null);
  const [runRejecting, setRunRejecting] = useState<string | null>(null);
  const [adjusting, setAdjusting] = useState<string | null>(null);

  const load = useCallback(async () => {
    if (!api) return;
    const all: Payslip[] = [];
    let cursor: string | undefined;
    do { const p = await api.listPayslips({ periodMonth: period, limit: 200, cursor }); all.push(...p.items); cursor = p.nextCursor ?? undefined; } while (cursor);
    setSlips(all);
    try { const r = await api.listPayrollRuns({ periodMonth: period, limit: 50 }); setRun(r?.items?.[0] ?? null); } catch { setRun(null); }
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
  const runKey = (r: PayrollRun, what: string) => `payroll-run-${what}:${r.id}:${r.version}`;
  const createRun = () => act('run', async () => { const r = await api.createPayrollRun({ periodMonth: period }, `payroll-run-create:${period}`); return `${r.runNumber} ${t('created with', 'créée avec')} ${r.totals.headcount} ${t('payslip(s).', 'bulletin(s).')}`; });
  const submitRun = (r: PayrollRun) => act('run', async () => { await api.submitPayrollRun(r.id, r.version, runKey(r, 'submit')); return `${r.runNumber} ${t('submitted for approval.', 'soumise pour approbation.')}`; });
  const approveRun = (r: PayrollRun) => act('run', async () => { await api.approvePayrollRun(r.id, r.version, runKey(r, 'approve')); return `${r.runNumber} ${t('approved: every payslip is locked.', 'approuvée : tous les bulletins sont verrouillés.')}`; });
  const rejectRun = (r: PayrollRun, reason: string) => act('run', async () => { await api.rejectPayrollRun(r.id, r.version, reason, runKey(r, 'reject')); setRunRejecting(null); return `${r.runNumber} ${t('returned to payroll.', 'renvoyée à la paie.')}`; });
  const payRun = (r: PayrollRun) => act('run', async () => { await api.markPayrollRunPaid(r.id, r.version, runKey(r, 'pay')); return `${r.runNumber} ${t('payment released.', 'paiement libéré.')}`; });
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
      {valid && !run && mayPrepare && slips.length > 0 && (
        <button type="button" className={primaryBtn} disabled={busy !== null} aria-busy={busy === 'run'} onClick={() => void createRun()}>{busy === 'run' ? '…' : t('Create payroll run for this period', 'Créer la paie de cette période')}</button>)}
      {run && (() => { const a = runActions(run, roles, me.actorId); const x = run.totals; return (
        <div className="border border-slate-300 rounded p-3 space-y-2" data-testid="payroll-run-card">
          <h3 className="font-semibold">{t('Payroll run', 'Paie')} {run.runNumber} · {status(run.status)}</h3>
          <dl className="grid grid-cols-2 sm:grid-cols-5 gap-2" data-testid="payroll-run-totals">
            {([[t('Headcount', 'Effectif'), String(x.headcount)], [t('Gross', 'Brut'), fmtXaf(x.grossXaf)], [t('Employee deductions', 'Retenues salariales'), fmtXaf(x.employeeDeductionsXaf)],
              [t('Employer contributions', 'Charges patronales'), fmtXaf(x.employerContributionsXaf)], [t('Net payable', 'Net à payer'), fmtXaf(x.netXaf)]] as [string, string][]).map(([k, v]) => (
              <div key={k}><dt className="text-slate-700">{k}</dt><dd className="font-semibold tabular-nums">{v}</dd></div>))}
          </dl>
          <p className="text-slate-700">{run.totalsFrozen ? t('Totals frozen at submission: these are the amounts being approved.', 'Totaux figés à la soumission : ce sont les montants soumis à approbation.') : t('Draft: totals are recomputed from the payslips and their adjustments.', 'Brouillon : les totaux sont recalculés à partir des bulletins et de leurs ajustements.')}
            {run.preparedBy ? ` · ${t('prepared by', 'préparée par')} ${run.preparedBy}` : ''}{run.approvedBy ? ` · ${t('approved by', 'approuvée par')} ${run.approvedBy}` : ''}{run.paidBy ? ` · ${t('paid by', 'payée par')} ${run.paidBy}` : ''}</p>
          {run.status === 'draft' && run.rejectionReason && <p className="text-red-800">{t('Rejected', 'Rejetée')}{run.rejectedBy ? ` (${run.rejectedBy})` : ''}: {run.rejectionReason}</p>}
          <div className="flex flex-wrap gap-2 items-center">
            {a.submit && <button type="button" className={primaryBtn} disabled={busy !== null || x.headcount === 0} aria-busy={busy === 'run'} onClick={() => void submitRun(run)}>{busy === 'run' ? '…' : t('Submit run for approval', 'Soumettre la paie pour approbation')}</button>}
            {a.approve && <button type="button" className={primaryBtn} disabled={busy !== null} aria-busy={busy === 'run'} onClick={() => void approveRun(run)}>{busy === 'run' ? '…' : t('Approve run', 'Approuver la paie')}</button>}
            {a.reject && runRejecting === null && <button type="button" className={btn} disabled={busy !== null} onClick={() => setRunRejecting('')}>{t('Reject run', 'Rejeter la paie')}</button>}
            {a.pay && <button type="button" className={primaryBtn} disabled={busy !== null} aria-busy={busy === 'run'} onClick={() => void payRun(run)}>{busy === 'run' ? '…' : t('Release payment of the run', 'Libérer le paiement de la paie')}</button>}
            {a.blockedAsPreparer && <span className="text-slate-700" data-testid="run-sod-note">{t('You prepared or submitted this run: another person must approve it and release the payment.', 'Vous avez préparé ou soumis cette paie : une autre personne doit l’approuver et libérer le paiement.')}</span>}
            {runRejecting !== null && (
              <form className="flex flex-wrap gap-2 items-end" onSubmit={(e) => { e.preventDefault(); if (runRejecting.trim()) void rejectRun(run, runRejecting.trim()); }}>
                <LabeledInput label={t('Reason for rejecting the run', 'Motif du rejet de la paie')} value={runRejecting} onChange={setRunRejecting} />
                <button type="submit" className={btn} disabled={busy !== null || !runRejecting.trim()}>{t('Send back', 'Renvoyer')}</button>
                <button type="button" className={btn} onClick={() => setRunRejecting(null)}>{t('Cancel', 'Annuler')}</button>
              </form>)}
          </div>
        </div>); })()}
      {slips.length > 0 && (
        <div className="overflow-x-auto">
          <table className="min-w-full text-sm border-collapse">
            <thead><tr>{[t('Payslip', 'Bulletin'), t('Employee', 'Employé'), t('Gross', 'Brut'), t('Deductions', 'Retenues'), t('Net payable', 'Net à payer'), t('Status', 'Statut'), ''].map((h, i) => <th key={i} scope="col" className={`px-2 py-2 border-b border-slate-300 font-semibold ${i >= 2 && i <= 4 ? 'text-right' : 'text-left'}`}>{h}</th>)}</tr></thead>
            <tbody>{slips.map((p) => (
              <tr key={p.id} className="border-b border-slate-100">
                <td className="px-2 py-2">{p.payslipNumber}</td><td className="px-2 py-2">{p.employeeName ?? p.employeeId}</td>
                <td className="px-2 py-2 text-right tabular-nums whitespace-nowrap">{fmtXaf(p.grossSalaryXaf)}</td><td className="px-2 py-2 text-right tabular-nums whitespace-nowrap">{fmtXaf(p.totalEmployeeDeductionsXaf)}</td>
                <td className="px-2 py-2 text-right tabular-nums whitespace-nowrap">{fmtXaf(p.netPayableXaf)}</td><td className="px-2 py-2">{status(p.status)}</td>
                <td className="px-2 py-2">{(() => { const inRun = !!p.payrollRunId; const a0 = payslipActions(p, roles, me.actorId); const a = inRun ? { ...a0, submit: false, approve: false, reject: false, pay: false, blockedAsPreparer: false } : a0; return (<div className="flex flex-wrap gap-2 items-center">
                  {inRun && <span className="text-slate-700">{t('In the run', 'Dans la paie')}</span>}
                  {mayPrepare && p.status === 'draft' && <button type="button" className={btn} onClick={() => setAdjusting(adjusting === p.id ? null : p.id)}>{t('Adjustments', 'Ajustements')}</button>}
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
      {adjusting && (() => { const p = slips.find((x) => x.id === adjusting); return p ? <AdjustmentEditor api={api} payslip={p} t={t} editable={p.status === 'draft' && mayPrepare} onChanged={load} /> : null; })()}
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
