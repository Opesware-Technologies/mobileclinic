/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Finance reports screen (server mode, flag api.revenue_cycle; renders nothing and sends nothing when OFF): AR ageing, daily cash, cashier shift
 * reconciliation, claims denials, discounts/waivers/write-offs, tax summary, trial balance, profit and loss and balance sheet. Each report is a plain
 * table with filters, CSV export and print / PDF. Read-only: the server checks the role (admin or saas_admin) and computes every amount.
 */
import React, { useState } from 'react';
import { useModuleApi } from '../../api/moduleSource';
import { toProblemInfo } from '../../api/apiCommon';
import { createFinanceReportsApi, type FinanceReportsApi } from '../../api/financeReportsApi';
import { type Cell, type Column, LabeledInput, ReportTable, btn, primaryBtn } from './financeUi';

export type ReportId = 'ar-ageing' | 'daily-cash' | 'cashier-shifts' | 'claims-denials' | 'adjustments' | 'tax-summary' | 'trial-balance' | 'profit-loss' | 'balance-sheet';
type Tr = (en: string, fr: string) => string;
interface Result { columns: Column[]; rows: Record<string, Cell>[]; totals?: Record<string, Cell>; subtitle?: string; nextCursor?: string | null }
interface Filters { from: string; to: string; asOf: string; status: string; kind: string }

export const REPORTS: { id: ReportId; en: string; fr: string; filter: 'range' | 'asOf' }[] = [
  { id: 'ar-ageing', en: 'Accounts receivable ageing', fr: 'Balance âgée des créances', filter: 'asOf' },
  { id: 'daily-cash', en: 'Daily cash collection', fr: 'Encaissements journaliers', filter: 'range' },
  { id: 'cashier-shifts', en: 'Cashier shift reconciliation', fr: 'Rapprochement des sessions de caisse', filter: 'range' },
  { id: 'claims-denials', en: 'Claims denial analysis', fr: 'Analyse des rejets de demandes', filter: 'range' },
  { id: 'adjustments', en: 'Discounts, waivers and write-offs', fr: 'Remises, exonérations et pertes', filter: 'range' },
  { id: 'tax-summary', en: 'VAT / tax summary', fr: 'Récapitulatif TVA / taxes', filter: 'range' },
  { id: 'trial-balance', en: 'Trial balance', fr: 'Balance générale', filter: 'asOf' },
  { id: 'profit-loss', en: 'Profit and loss', fr: 'Compte de résultat', filter: 'range' },
  { id: 'balance-sheet', en: 'Balance sheet', fr: 'Bilan', filter: 'asOf' },
];

const BUCKETS = ['0-30', '31-60', '61-90', '91-120', '120+'];
const n = (v: unknown) => (typeof v === 'number' ? v : 0);

/** Pure mapping from a server report to table rows (exported for tests). */
export async function runReport(api: FinanceReportsApi, id: ReportId, f: Filters, t: Tr, cursor?: string): Promise<Result> {
  const range = { from: f.from || undefined, to: f.to || undefined };
  const asOf = { asOf: f.asOf || undefined };
  const money = (key: string, label: string): Column => ({ key, label, numeric: true });
  switch (id) {
    case 'ar-ageing': {
      const r = await api.arAgeing(asOf);
      const columns: Column[] = [{ key: 'payer', label: t('Payer', 'Payeur') }, { key: 'invoices', label: t('Invoices', 'Factures') }, ...BUCKETS.map((b, i) => money(`b${i}`, `${b} ${t('days', 'jours')}`)), money('total', 'Total')];
      const row = (x: typeof r.total, label?: string) => ({ payer: label ?? x.payer, invoices: x.invoices, ...Object.fromEntries(x.buckets.map((v, i) => [`b${i}`, v])), total: x.total });
      return { columns, rows: r.byPayer.map((x) => row(x)), totals: row(r.total, t('All payers', 'Tous payeurs')), subtitle: `${t('As of', 'Au')} ${r.asOf}` };
    }
    case 'daily-cash': {
      const r = await api.dailyCash(range);
      const rows: Record<string, Cell>[] = [...r.collections.map((x) => ({ day: x.day, kind: t('Collection', 'Encaissement'), method: x.method, count: x.payments, amount: x.amount })),
        ...r.refunds.map((x) => ({ day: x.day, kind: t('Refund', 'Remboursement'), method: '', count: x.refunds, amount: -x.amount }))].sort((a, b) => String(a.day).localeCompare(String(b.day)));
      return { columns: [{ key: 'day', label: t('Day', 'Jour') }, { key: 'kind', label: t('Type', 'Type') }, { key: 'method', label: t('Method', 'Mode') }, { key: 'count', label: t('Count', 'Nombre') }, money('amount', t('Amount', 'Montant'))],
        rows, totals: { day: t('Net', 'Net'), kind: '', method: '', count: '', amount: r.net }, subtitle: `${r.from} → ${r.to} · ${t('Collected', 'Encaissé')} ${r.totalCollected} · ${t('Refunded', 'Remboursé')} ${r.totalRefunded}` };
    }
    case 'cashier-shifts': {
      const r = await api.cashierShifts({ ...range, status: f.status || undefined, cursor, limit: 50 });
      return { columns: [{ key: 'shiftCode', label: t('Shift', 'Session') }, { key: 'cashierName', label: t('Cashier', 'Caissier') }, { key: 'openedAt', label: t('Opened', 'Ouverte') }, { key: 'status', label: t('Status', 'Statut') },
        money('expectedCash', t('Expected cash', 'Espèces attendues')), money('countedCash', t('Counted cash', 'Espèces comptées')), money('variance', t('Variance', 'Écart')), { key: 'supervisorSignOff', label: t('Supervisor', 'Superviseur') }],
        rows: r.items.map((x) => ({ ...x, openedAt: x.openedAt.slice(0, 16).replace('T', ' ') })) as unknown as Record<string, Cell>[],
        totals: { shiftCode: `${r.shifts ?? 0} ${t('shifts', 'sessions')}`, cashierName: `${r.withVariance ?? 0} ${t('with a variance', 'avec écart')}`, openedAt: '', status: `${r.open ?? 0} ${t('open', 'ouvertes')}`, expectedCash: r.totalExpected, countedCash: r.totalCounted, variance: r.totalVariance, supervisorSignOff: '' },
        nextCursor: r.nextCursor };
    }
    case 'claims-denials': {
      const r = await api.claimsDenials(range);
      const cols: Column[] = [{ key: 'insurer', label: t('Insurer', 'Assureur') }, { key: 'claims', label: t('Claims', 'Demandes') }, { key: 'answered', label: t('Answered', 'Répondues') }, { key: 'paidInFull', label: t('Paid in full', 'Payées') },
        { key: 'partial', label: t('Partial', 'Partielles') }, { key: 'denied', label: t('Denied', 'Rejetées') }, money('claimed', t('Claimed', 'Réclamé')), money('paid', t('Paid', 'Payé')), money('shortfall', t('Shortfall', 'Manque'))];
      const reasons = r.topReasons.map((x) => `${x.reason} (${x.claims})`).join('; ');
      return { columns: cols, rows: r.byInsurer as unknown as Record<string, Cell>[], totals: { ...r.total, insurer: t('All insurers', 'Tous assureurs') } as unknown as Record<string, Cell>,
        subtitle: `${r.from} → ${r.to}${reasons ? ` · ${t('Top reasons', 'Motifs principaux')}: ${reasons}` : ''}` };
    }
    case 'adjustments': {
      const r = await api.adjustments({ ...range, kind: f.kind || undefined, cursor, limit: 50 });
      return { columns: [{ key: 'at', label: t('Date', 'Date') }, { key: 'kind', label: t('Type', 'Type') }, { key: 'invoiceNumber', label: t('Invoice', 'Facture') }, money('amount', t('Amount', 'Montant')),
        { key: 'reason', label: t('Reason', 'Motif') }, { key: 'requestedBy', label: t('Requested by', 'Demandé par') }, { key: 'approvedBy', label: t('Approved by', 'Approuvé par') }, { key: 'status', label: t('Status', 'Statut') }],
        rows: r.items.map((x) => ({ ...x, at: x.at.slice(0, 10) })) as unknown as Record<string, Cell>[], nextCursor: r.nextCursor };
    }
    case 'tax-summary': {
      const r = await api.taxSummary(range);
      return { columns: [{ key: 'month', label: t('Month', 'Mois') }, { key: 'invoices', label: t('Invoices', 'Factures') }, money('subtotal', t('Subtotal', 'Sous-total')), money('discount', t('Discount', 'Remise')), money('tax', t('Tax', 'Taxe')), money('total', 'Total')],
        rows: r.months as unknown as Record<string, Cell>[], totals: { ...r.total, month: 'Total' } as unknown as Record<string, Cell>, subtitle: `${r.from} → ${r.to} · ${t('Credit notes approved', 'Avoirs approuvés')}: ${r.creditNotesApproved} XAF` };
    }
    case 'trial-balance': {
      const r = await api.trialBalance(asOf);
      return { columns: [{ key: 'code', label: t('Account', 'Compte') }, { key: 'name', label: t('Name', 'Libellé') }, money('debit', t('Debits', 'Débits')), money('credit', t('Credits', 'Crédits')), money('balanceDebit', t('Debit balance', 'Solde débiteur')), money('balanceCredit', t('Credit balance', 'Solde créditeur'))],
        rows: r.rows as unknown as Record<string, Cell>[], totals: { code: 'Total', name: r.balanced ? t('Balanced', 'Équilibrée') : t('NOT balanced', 'NON équilibrée'), debit: '', credit: '', balanceDebit: r.totalDebit, balanceCredit: r.totalCredit }, subtitle: `${t('As of', 'Au')} ${r.asOf}` };
    }
    case 'profit-loss': {
      const r = await api.profitLoss(range);
      const rows = [...r.revenue.map((x) => ({ section: t('Revenue', 'Produits'), ...x })), { section: t('Total revenue', 'Total produits'), code: '', name: '', amount: r.totalRevenue },
        ...r.expenses.map((x) => ({ section: t('Expenses', 'Charges'), ...x })), { section: t('Total expenses', 'Total charges'), code: '', name: '', amount: r.totalExpenses }];
      return { columns: [{ key: 'section', label: t('Section', 'Rubrique') }, { key: 'code', label: t('Account', 'Compte') }, { key: 'name', label: t('Name', 'Libellé') }, money('amount', t('Amount', 'Montant'))],
        rows, totals: { section: t('Net result', 'Résultat net'), code: '', name: '', amount: r.netResult }, subtitle: `${r.from} → ${r.to} · ${t('No cost centres are defined in the ledger.', "Aucun centre de coût n'est défini dans le grand livre.")}` };
    }
    case 'balance-sheet': {
      const r = await api.balanceSheet(asOf);
      const rows = [...r.assets.map((x) => ({ section: t('Assets', 'Actif'), ...x })), { section: t('Total assets', 'Total actif'), code: '', name: '', amount: r.totalAssets },
        ...r.liabilities.map((x) => ({ section: t('Liabilities', 'Dettes'), ...x })), ...r.equity.map((x) => ({ section: t('Equity', 'Capitaux propres'), ...x })),
        { section: t('Current earnings', 'Résultat de la période'), code: '', name: '', amount: r.currentEarnings }];
      return { columns: [{ key: 'section', label: t('Section', 'Rubrique') }, { key: 'code', label: t('Account', 'Compte') }, { key: 'name', label: t('Name', 'Libellé') }, money('amount', t('Amount', 'Montant'))],
        rows, totals: { section: t('Liabilities and equity', 'Passif'), code: '', name: r.balanced ? t('Balanced', 'Équilibré') : t('NOT balanced', 'NON équilibré'), amount: r.totalLiabilitiesAndEquity }, subtitle: `${t('As of', 'Au')} ${r.asOf}` };
    }
  }
}

export const FinanceReportsPanel: React.FC<{ language?: string }> = ({ language }) => {
  const api = useModuleApi('revenue_cycle', createFinanceReportsApi);
  const t: Tr = (en, fr) => (language === 'fr' ? fr : en);
  const [report, setReport] = useState<ReportId>('ar-ageing');
  const [f, setF] = useState<Filters>({ from: '', to: '', asOf: '', status: '', kind: '' });
  const [res, setRes] = useState<Result | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  if (!api) return null;
  const meta = REPORTS.find((r) => r.id === report)!;
  const run = async (more?: boolean) => {
    setBusy(true); setError(null);
    try {
      const r = await runReport(api, report, f, t, more ? res?.nextCursor ?? undefined : undefined);
      setRes(more && res ? { ...r, rows: [...res.rows, ...r.rows] } : r);
    } catch (e) { setError(toProblemInfo(e).message); setRes(null); } finally { setBusy(false); }
  };
  const set = (k: keyof Filters) => (v: string) => setF((x) => ({ ...x, [k]: v }));
  return (
    <section aria-labelledby="fin-reports-h" data-testid="finance-reports" lang={language === 'fr' ? 'fr' : 'en'} className="p-4 rounded-xl border border-slate-200 bg-white space-y-3 text-sm text-slate-900">
      <h2 id="fin-reports-h" className="text-base font-bold">{t('Finance reports', 'Rapports financiers')}</h2>
      <div className="grid gap-3 grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 items-end">
        <LabeledInput label={t('Report', 'Rapport')} value={report} onChange={(v) => { setReport(v as ReportId); setRes(null); }} options={REPORTS.map((r) => ({ value: r.id, label: t(r.en, r.fr) }))} />
        {meta.filter === 'range' ? (<>
          <LabeledInput label={t('From', 'Du')} type="date" value={f.from} onChange={set('from')} />
          <LabeledInput label={t('To', 'Au')} type="date" value={f.to} onChange={set('to')} />
        </>) : <LabeledInput label={t('As of', 'Au')} type="date" value={f.asOf} onChange={set('asOf')} />}
        {report === 'cashier-shifts' && <LabeledInput label={t('Status', 'Statut')} value={f.status} onChange={set('status')} options={[{ value: '', label: t('All', 'Tous') }, { value: 'open', label: t('Open', 'Ouverte') }, { value: 'closed_balanced', label: t('Balanced', 'Équilibrée') }, { value: 'closed_variance', label: t('With variance', 'Avec écart') }]} />}
        {report === 'adjustments' && <LabeledInput label={t('Type', 'Type')} value={f.kind} onChange={set('kind')} options={[{ value: '', label: t('All', 'Tous') }, { value: 'discount', label: t('Discount', 'Remise') }, { value: 'price_override', label: t('Price override', 'Prix modifié') }, { value: 'credit', label: t('Credit note (waiver)', 'Avoir (exonération)') }, { value: 'void', label: t('Void (write-off)', 'Annulation (perte)') }]} />}
        <button type="button" className={primaryBtn} onClick={() => void run()} disabled={busy} aria-busy={busy}>{busy ? t('Loading…', 'Chargement…') : t('Run report', 'Afficher le rapport')}</button>
      </div>
      <div role="status" aria-live="polite" className="sr-only">{busy ? t('Loading…', 'Chargement…') : ''}</div>
      {error && <div role="alert" className="p-2 rounded border border-red-300 text-red-900">{error}</div>}
      {res && <ReportTable id={`fin-report-${report}`} title={t(meta.en, meta.fr)} subtitle={res.subtitle} columns={res.columns} rows={res.rows} totals={res.totals} language={language} csvName={report} emptyText={t('Nothing to report for these filters.', 'Rien à signaler pour ces filtres.')} />}
      {res?.nextCursor && <button type="button" className={btn} onClick={() => void run(true)} disabled={busy}>{t('Load more', 'Charger plus')}</button>}
    </section>
  );
};
