/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Need-first landing dashboards for business & executive roles (cashier, accountant, HR, Hospital / Clinic administrator).
 * Whole XAF amounts as recorded; clinical-blue frosted glass with radial gauges, 7-day trends, AR ageing charts, and quick views.
 */
import React from 'react';
import type { LucideIcon } from 'lucide-react';
import {
  Activity,
  AlertTriangle,
  ArrowUpRight,
  BadgeCheck,
  Banknote,
  BedDouble,
  BellRing,
  Building2,
  CalendarClock,
  ClipboardCheck,
  ClipboardList,
  FileBarChart2,
  FileText,
  HandCoins,
  HeartPulse,
  Receipt,
  Scale,
  Server,
  ShieldAlert,
  Siren,
  Stethoscope,
  TrendingUp,
  UserCheck,
  UserCog,
  UserPlus,
  UserRound,
  Users,
  Wallet,
  Wrench,
} from 'lucide-react';
import { offlineDb } from '../../db/offlineSqlEngine';
import { createRevenueCycleApi } from '../../api/revenueCycleApi';
import { createMoneyControlsApi } from '../../api/moneyControlsApi';
import { createWorkforceApi } from '../../api/workforceApi';
import { createInpatientApi } from '../../api/inpatientApi';
import { createClaimsApi } from '../../api/financeGovernanceApi';
import { createPublicHealthApi } from '../../api/publicHealthApi';
import { createPatientAccessApi } from '../../api/patientAccessApi';
import { createOutpatientApi } from '../../api/outpatientApi';
import { getApiRuntime } from '../../api/apiRuntime';
import { useAuth } from '../../context/AuthContext';
import { canSeeTab } from '../../navigation/permissions';
import { normalizeFacilityType } from '../../platform/facilityTypes';
import { dt } from '../../i18n/dashboards';
import type { AppRole } from '../../types/index';
import type { QuickViewKind } from '../ui/QuickViewDrawer';
import { StatGrid, StatTile } from '../ui/StatGrid';
import {
  DistributionBarCard,
  QuickActionStrip,
  RadialGaugeCard,
  TrendChartCard,
  type TrendPoint,
} from './analytics';
import { SystemActivityLog } from './SystemActivityLog';
import { RevenueAnalyticsDashboardBlock } from './RevenueAnalyticsDashboard';
import {
  DashboardShell,
  Widget,
  PAGE,
  pageCount,
  listCount,
  isToday,
  daysUntil,
  xaf,
  type DashboardProps,
  type WidgetSpec,
  type WidgetValue,
} from './kit';

type W = {
  key: string;
  title: string;
  spec: WidgetSpec;
  tab?: string;
  icon?: LucideIcon;
  quickViewKind?: QuickViewKind;
};

const render = (ws: W[], p: DashboardProps) =>
  ws.map((w) => (
    <Widget
      key={w.key}
      testId={`w-${w.key}`}
      title={dt(p.language, w.title)}
      spec={w.spec}
      tab={w.tab}
      icon={w.icon}
      quickViewKind={w.quickViewKind}
      language={p.language}
      onNavigate={p.onNavigate}
      onQuickView={p.onQuickView}
    />
  ));

const tr = (lang: string | undefined, en: string, fr: string) => (lang === 'fr' ? fr : en);

function buildSevenDaySumTrend(
  records: Array<{ iso: string | null | undefined; amount: number }>,
  language?: string,
): TrendPoint[] {
  const locale = language === 'fr' ? 'fr-FR' : 'en-GB';
  const days: { key: string; label: string; total: number }[] = [];
  for (let i = 6; i >= 0; i--) {
    const d = new Date();
    d.setDate(d.getDate() - i);
    const key = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
    days.push({ key, label: d.toLocaleDateString(locale, { weekday: 'short' }), total: 0 });
  }
  const byKey = new Map(days.map((d) => [d.key, d]));
  for (const r of records) {
    if (!r.iso) continue;
    const hit = byKey.get(r.iso.slice(0, 10));
    if (hit) hit.total += r.amount;
  }
  return days.map((d) => ({ label: d.label, primary: Math.round(d.total) }));
}

type ShiftLike = { id: string; shiftCode: string; cashierName?: string; status: string; varianceXaf?: number | null };
type InvLike = { id: string; patientName?: string; status: string; balanceDue?: number; dueDate?: string; totalAmount?: number };

const openShifts: WidgetSpec = {
  module: 'revenue_cycle',
  server: async (c) =>
    pageCount(await createRevenueCycleApi(c).listCashierShifts({ status: 'open', limit: PAGE }), (s) => ({
      id: s.id,
      label: s.cashierName,
      detail: s.shiftCode,
    })),
  offline: () =>
    listCount(
      offlineDb.getCashierShifts().filter((s) => s.status === 'open'),
      (s) => ({ id: s.id, label: s.cashierName, detail: s.shiftCode }),
    ),
};

const paymentsToday = (lang?: string): WidgetSpec => {
  const sum = (xs: number[], more = false): WidgetValue => ({
    count: xs.length,
    more,
    display: xaf(xs.reduce((a, b) => a + b, 0)),
    sub: `${xs.length}${more ? '+' : ''} ${tr(lang, 'payments', 'paiements')}`,
  });
  return {
    module: 'revenue_cycle',
    server: async (c) => {
      const pg = await createRevenueCycleApi(c).listPayments({ limit: PAGE });
      return sum(
        pg.items.filter((x) => isToday(x.paidAt)).map((x) => x.amount),
        !!pg.nextCursor,
      );
    },
    offline: () => sum(offlineDb.getPayments().filter((x) => isToday(x.timestamp)).map((x) => x.amount)),
  };
};

const pendingInvoicesRaw = async (
  c: Parameters<NonNullable<WidgetSpec['server']>>[0],
): Promise<{ xs: InvLike[]; more: boolean }> => {
  const api = createRevenueCycleApi(c);
  const [a, b] = await Promise.all([api.listInvoices({ status: 'unpaid', limit: PAGE }), api.listInvoices({ status: 'partial', limit: PAGE })]);
  return { xs: [...a.items, ...b.items], more: !!a.nextCursor || !!b.nextCursor };
};

const offlinePending = (): InvLike[] => offlineDb.getInvoices().filter((i) => i.status === 'unpaid' || i.status === 'partial');
const invItem = (i: InvLike) => ({
  id: i.id,
  label: i.patientName,
  detail: xaf(i.balanceDue ?? 0),
  quickViewKind: 'invoice' as const,
});

const pendingInvoices: WidgetSpec = {
  module: 'revenue_cycle',
  server: async (c) => {
    const r = await pendingInvoicesRaw(c);
    return { ...listCount(r.xs, invItem), more: r.more };
  },
  offline: () => listCount(offlinePending(), invItem),
};

const refunds: WidgetSpec = {
  module: 'revenue_cycle',
  server: async (c) =>
    pageCount(
      await createMoneyControlsApi(c).listRefunds({ status: 'requested', limit: PAGE }),
      (r) => ({ id: r.id, label: r.reason, detail: xaf(r.amount) }),
      'warn',
    ),
  offline: () => {
    const voided = offlineDb.getPayments().filter((x) => x.amount < 0);
    return listCount(
      voided,
      (x) => ({ id: x.id, label: x.reference || x.invoiceId, detail: xaf(Math.abs(x.amount)), tone: 'warn' }),
      voided.length > 0 ? 'warn' : undefined,
    );
  },
};

const reconciliation: WidgetSpec = {
  module: 'revenue_cycle',
  server: async (c) =>
    listCount(
      (await createMoneyControlsApi(c).listPendingReconciliations({ limit: PAGE })).items,
      (x) => ({ id: x.id, label: x.paymentNumber, detail: xaf(x.amount) }),
      'warn',
    ),
  offline: () => {
    const pendingShifts = offlineDb.getCashierShifts().filter((s) => s.status === 'closed_variance' || s.status === 'open');
    return listCount(
      pendingShifts,
      (s) => ({
        id: s.id,
        label: `${s.shiftCode} · ${s.cashierName}`,
        detail: xaf(Math.abs(s.varianceXaf ?? 0)),
        tone: s.status === 'closed_variance' ? 'warn' : undefined,
      }),
      pendingShifts.some((s) => s.status === 'closed_variance') ? 'warn' : undefined,
    );
  },
};

/** Front-desk money widgets (also used by the pharmacy, imaging and laboratory dashboards). */
export function takingsWidgets(language?: string): W[] {
  return [
    { key: 'payments', title: 'Payments today (XAF)', spec: paymentsToday(language), tab: 'billing', icon: Banknote },
    { key: 'invoices', title: 'Pending invoices', spec: pendingInvoices, tab: 'billing', icon: Receipt, quickViewKind: 'invoice' },
    { key: 'shift', title: 'Open cashier shifts', spec: openShifts, tab: 'desk-cashier', icon: HandCoins },
  ];
}

// ---- Cashier ----
export const CashierDashboard: React.FC<DashboardProps> = (p) => {
  const allInv = offlineDb.getInvoices();
  const paidCount = allInv.filter((i) => i.status === 'paid').length;
  const openInvCount = allInv.filter((i) => i.status === 'unpaid' || i.status === 'partial').length;
  const collectionPct = allInv.length > 0 ? Math.round((paidCount / allInv.length) * 100) : 100;
  const payments = offlineDb.getPayments();
  const paymentsTodaySum = payments.filter((pay) => isToday(pay.timestamp)).reduce((sum, pay) => sum + pay.amount, 0);
  const openShiftCount = offlineDb.getCashierShifts().filter((s) => s.status === 'open').length;
  const cashCnt = payments.filter((pay) => pay.method === 'cash').length;
  const mobileCnt = payments.filter((pay) => pay.method === 'mobile_money').length;
  const insCnt = payments.filter((pay) => pay.method === 'insurance' || pay.method === 'bank_transfer').length;

  const insuranceChecksSpec: WidgetSpec = {
    offline: () => {
      const logs = offlineDb.getInsuranceVerificationLogs();
      return listCount(logs, (l) => ({
        id: l.id,
        label: l.policyId || l.verifiedBy,
        detail: l.status,
        tone: l.status === 'verified' ? undefined : 'warn',
      }));
    },
  };

  return (
    <DashboardShell
      title={dt(p.language, 'Cashier dashboard')}
      subtitle={tr(p.language, 'Active cashier shifts, daily receipts, pending patient invoices, and drawer reconciliation.', 'Sessions de caisse actives, encaissements du jour, factures ouvertes et rapprochements.')}
      badge={tr(p.language, 'Front-Desk Collections', 'Encaissements')}
      language={p.language}
      testId="dash-cashier"
      kpiBar={
        <StatGrid className="xl:grid-cols-4">
          <StatTile
            testId="kpi-cashier-payments"
            label={tr(p.language, 'Payments today (XAF)', 'Encaissements du jour')}
            value={xaf(paymentsTodaySum)}
            hint={tr(p.language, `${payments.filter((x) => isToday(x.timestamp)).length} receipts today`, `${payments.filter((x) => isToday(x.timestamp)).length} reçus aujourd’hui`)}
            icon={Banknote}
            tone="ok"
            onClick={() => p.onNavigate?.('billing')}
          />
          <StatTile
            testId="kpi-cashier-shifts"
            label={tr(p.language, 'Open cashier shifts', 'Caisses ouvertes')}
            value={openShiftCount}
            hint={tr(p.language, 'Active front-desk tills', 'Postes de caisse actifs')}
            icon={HandCoins}
            tone={openShiftCount > 0 ? 'info' : 'warn'}
            onClick={() => p.onNavigate?.('desk-cashier')}
          />
          <StatTile
            testId="kpi-cashier-pending"
            label={tr(p.language, 'Pending invoices', 'Factures en attente')}
            value={openInvCount}
            hint={tr(p.language, `${allInv.length} total invoices`, `${allInv.length} factures totales`)}
            icon={Receipt}
            tone={openInvCount > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('billing')}
          />
          <StatTile
            testId="kpi-cashier-settlement"
            label={tr(p.language, 'Settlement rate', 'Taux de règlement')}
            value={`${collectionPct}%`}
            hint={tr(p.language, `${paidCount} of ${allInv.length} settled`, `${paidCount} sur ${allInv.length} réglées`)}
            icon={Wallet}
            tone={collectionPct < 60 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('billing')}
          />
        </StatGrid>
      }
      quickActions={
        <QuickActionStrip
          onNavigate={p.onNavigate}
          actions={[
            { id: 'qa-cashier', label: tr(p.language, 'Open Cashier Desk', 'Ouvrir la caisse'), tab: 'desk-cashier', icon: HandCoins, primary: true },
            { id: 'qa-bill', label: tr(p.language, 'New Invoice / Receipt', 'Nouvelle facture'), tab: 'billing', icon: Receipt },
            { id: 'qa-ins', label: tr(p.language, 'Verify Insurance', 'Vérifier assurance'), tab: 'insurance', icon: BadgeCheck },
            { id: 'qa-mc', label: tr(p.language, 'Money Controls', 'Contrôles financiers'), tab: 'money-controls', icon: Scale },
          ]}
        />
      }
      analytics={
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
          <div className="lg:col-span-4">
            <RadialGaugeCard
              title={tr(p.language, 'Invoice Settlement Rate', 'Taux de règlement')}
              subtitle={tr(p.language, 'Paid vs open patient invoices', 'Factures payées vs ouvertes')}
              valuePct={collectionPct}
              caption={tr(p.language, `${paidCount} of ${allInv.length} settled`, `${paidCount} sur ${allInv.length} réglées`)}
              tone={collectionPct < 60 ? 'warn' : 'ok'}
              icon={Wallet}
              language={p.language}
              onClick={() => p.onNavigate?.('billing')}
            />
          </div>
          <div className="lg:col-span-4">
            <DistributionBarCard
              title={tr(p.language, 'Payment Channel Mix', 'Modes de paiement')}
              subtitle={tr(p.language, 'Recorded transactions', 'Transactions enregistrées')}
              icon={Banknote}
              segments={[
                { label: tr(p.language, 'Cash', 'Espèces'), count: cashCnt, tone: 'blue' },
                { label: tr(p.language, 'Mobile Money', 'Mobile Money'), count: mobileCnt, tone: 'ok' },
                { label: tr(p.language, 'Insurance / Transfer', 'Assurance / Virement'), count: insCnt, tone: 'warn' },
              ]}
            />
          </div>
          <div className="lg:col-span-4">
            <TrendChartCard
              title={tr(p.language, '7-Day Cashflow (k XAF)', 'Encaissements 7j (k XAF)')}
              subtitle={tr(p.language, 'Daily receipts collected', 'Recettes quotidiennes')}
              data={buildSevenDaySumTrend(
                payments.map((x) => ({ iso: x.timestamp, amount: x.amount / 1000 })),
                p.language,
              )}
              variant="bar"
              primaryName={tr(p.language, 'k XAF', 'k XAF')}
              icon={TrendingUp}
            />
          </div>
        </div>
      }
    >
      {render(
        [
          { key: 'shift', title: 'Open cashier shifts', spec: openShifts, tab: 'desk-cashier', icon: HandCoins },
          { key: 'payments', title: 'Payments today (XAF)', spec: paymentsToday(p.language), tab: 'billing', icon: Banknote },
          { key: 'invoices', title: 'Pending invoices', spec: pendingInvoices, tab: 'billing', icon: Receipt, quickViewKind: 'invoice' },
          { key: 'refunds', title: 'Refunds awaiting decision', spec: refunds, tab: 'money-controls', icon: Scale },
          { key: 'recon', title: 'Reconciliation pending', spec: reconciliation, tab: 'money-controls', icon: ClipboardCheck },
          { key: 'insurance-checks', title: 'Insurance verifications', spec: insuranceChecksSpec, tab: 'insurance', icon: BadgeCheck },
        ],
        p,
      )}
    </DashboardShell>
  );
};

/** Buckets open balances by days past due date (0-30 includes not yet due). */
export function arAgeing(xs: InvLike[], lang?: string, more = false): WidgetValue {
  const b = [0, 0, 0, 0];
  for (const i of xs) {
    const late = -(daysUntil(i.dueDate) ?? 0);
    b[late <= 30 ? 0 : late <= 60 ? 1 : late <= 90 ? 2 : 3] += i.balanceDue ?? 0;
  }
  const names = ['0-30 days', '31-60 days', '61-90 days', 'Over 90 days'];
  return {
    count: xs.length,
    more,
    display: xaf(b.reduce((a, c) => a + c, 0)),
    items: names.map((n, k) => ({
      id: n,
      label: dt(lang, n),
      detail: xaf(b[k]),
      tone: k === 3 && b[3] > 0 ? 'critical' : k >= 1 && b[k] > 0 ? 'warn' : undefined,
    })),
  };
}

const variances: WidgetSpec = {
  module: 'revenue_cycle',
  server: async (c) =>
    pageCount(
      await createRevenueCycleApi(c).listCashierShifts({ status: 'closed_variance', limit: PAGE }),
      (s: ShiftLike) => ({ id: s.id, label: `${s.shiftCode} · ${s.cashierName}`, detail: xaf(s.varianceXaf ?? 0) }),
      'warn',
    ),
  offline: () =>
    listCount(
      offlineDb.getCashierShifts().filter((s) => s.status === 'closed_variance'),
      (s) => ({ id: s.id, label: `${s.shiftCode} · ${s.cashierName}`, detail: xaf(s.varianceXaf ?? 0) }),
      'warn',
    ),
};

const payrollDue: WidgetSpec = {
  module: 'workforce',
  server: async (c) =>
    pageCount(await createWorkforceApi(c).listPayslips({ status: 'approved', limit: PAGE }), (s) => ({
      id: s.id,
      label: s.employeeName,
      detail: xaf(s.netPayableXaf ?? 0),
    })),
  offline: () =>
    listCount(
      offlineDb.getPayrollSlips().filter((s) => s.status === 'approved'),
      (s) => ({ id: s.id, label: s.employeeName, detail: xaf(s.netPayableXaf) }),
    ),
};

const payrollAwaiting: WidgetSpec = {
  module: 'workforce',
  server: async (c) =>
    pageCount(
      await createWorkforceApi(c).listPayslips({ status: 'submitted', limit: PAGE }),
      (s) => ({ id: s.id, label: s.employeeName, detail: xaf(s.netPayableXaf ?? 0) }),
      'warn',
    ),
  offline: () => {
    const drafts = offlineDb.getPayrollSlips().filter((s) => s.status === 'draft');
    return listCount(
      drafts,
      (s) => ({ id: s.id, label: s.employeeName, detail: xaf(s.netPayableXaf), tone: 'warn' }),
      drafts.length > 0 ? 'warn' : undefined,
    );
  },
};

const claimsPending: WidgetSpec = {
  module: 'claims_register',
  server: async (c) =>
    listCount(
      (await createClaimsApi(c).list({ limit: PAGE })).filter((x) => x.status === 'draft'),
      (x) => ({ id: x.id, label: x.id }),
    ),
  offline: () => {
    const pendingGuarantees = offlineDb.getLettersOfGuarantee().filter((g) => g.status === 'active');
    return listCount(pendingGuarantees, (g) => ({
      id: g.id,
      label: `${g.patientName} · ${g.payerName}`,
      detail: xaf(g.ceilingAmountXaf),
    }));
  },
};

const claimsRejected: WidgetSpec = {
  module: 'claims_register',
  server: async (c) =>
    listCount(
      (await createClaimsApi(c).list({ limit: PAGE })).filter(
        (x) => x.status === 'cancelled' || x.status === 'entered-in-error',
      ),
      (x) => ({ id: x.id, label: x.id, detail: x.status, tone: 'critical' }),
      'critical',
    ),
  offline: () =>
    listCount(
      offlineDb.getInvoices().filter((inv) => Boolean(inv.insurancePolicyId) && inv.status === 'unpaid'),
      (inv) => ({ id: inv.id, label: inv.patientName, detail: xaf(inv.balanceDue), tone: 'warn', quickViewKind: 'invoice' }),
      'warn',
    ),
};

const payablesObligations: WidgetSpec = {
  module: 'workforce',
  server: async (c) => {
    const pg = await createWorkforceApi(c).listPayslips({ status: 'approved', limit: PAGE });
    const total = pg.items.reduce((sum, s) => sum + (s.netPayableXaf ?? 0), 0);
    return {
      count: pg.items.length,
      more: !!pg.nextCursor,
      display: xaf(total),
      items: pg.items.slice(0, 5).map((s) => ({ id: s.id, label: s.employeeName, detail: xaf(s.netPayableXaf ?? 0) })),
    };
  },
  offline: () => {
    const slips = offlineDb.getPayrollSlips().filter((s) => s.status === 'approved' || s.status === 'draft');
    const total = slips.reduce((sum, s) => sum + (s.netPayableXaf ?? 0), 0);
    return {
      count: slips.length,
      display: xaf(total),
      items: slips.slice(0, 5).map((s) => ({ id: s.id, label: s.employeeName, detail: xaf(s.netPayableXaf) })),
    };
  },
};

// ---- Accountant ----
export const AccountantDashboard: React.FC<DashboardProps> = (p) => {
  const ar: WidgetSpec = {
    module: 'revenue_cycle',
    server: async (c) => {
      const r = await pendingInvoicesRaw(c);
      return arAgeing(r.xs, p.language, r.more);
    },
    offline: () => arAgeing(offlinePending(), p.language),
  };

  const allInv = offlineDb.getInvoices();
  const billed = allInv.reduce((s, i) => s + (i.totalAmount ?? 0), 0);
  const outstanding = allInv.reduce((s, i) => s + (i.balanceDue ?? 0), 0);
  const collectedPct = billed > 0 ? Math.round(((billed - outstanding) / billed) * 100) : 100;
  const arBuckets = arAgeing(offlinePending(), p.language).items ?? [];
  const paymentsTodayAmt = offlineDb
    .getPayments()
    .filter((x) => isToday(x.timestamp))
    .reduce((sum, x) => sum + x.amount, 0);
  const payrollDraftCount = offlineDb.getPayrollSlips().filter((s) => s.status === 'draft').length;
  const varianceCount = offlineDb.getCashierShifts().filter((s) => s.status === 'closed_variance').length;

  return (
    <DashboardShell
      title={dt(p.language, 'Accountant dashboard')}
      subtitle={tr(p.language, 'OHADA general ledger, receivables ageing, payroll approvals, insurance claims, and shift controls.', 'Grand livre OHADA, ancienneté des créances, approbations de paie, assurances et contrôles de caisse.')}
      badge={tr(p.language, 'OHADA Finance & AR', 'Finance OHADA')}
      language={p.language}
      testId="dash-accountant"
      kpiBar={
        <StatGrid className="xl:grid-cols-4">
          <StatTile
            testId="kpi-acct-payments"
            label={tr(p.language, 'Payments today (XAF)', 'Encaissements du jour')}
            value={xaf(paymentsTodayAmt)}
            hint={tr(p.language, `${collectedPct}% overall collection ratio`, `${collectedPct}% de taux de recouvrement`)}
            icon={Banknote}
            tone="ok"
            onClick={() => p.onNavigate?.('billing')}
          />
          <StatTile
            testId="kpi-acct-ar"
            label={tr(p.language, 'Open receivables (XAF)', 'Créances ouvertes (XAF)')}
            value={xaf(outstanding)}
            hint={tr(p.language, `${offlinePending().length} unpaid/partial invoices`, `${offlinePending().length} factures impayées/part.`)}
            icon={Receipt}
            tone={outstanding > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('billing')}
          />
          <StatTile
            testId="kpi-acct-payroll"
            label={tr(p.language, 'Payroll awaiting approval', 'Paie à approuver')}
            value={payrollDraftCount}
            hint={tr(p.language, 'CNPS & DIPE verification', 'Vérification CNPS & DIPE')}
            icon={ClipboardCheck}
            tone={payrollDraftCount > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('payroll-approval')}
          />
          <StatTile
            testId="kpi-acct-variances"
            label={tr(p.language, 'Shift variances', 'Écarts de caisse')}
            value={varianceCount}
            hint={tr(p.language, 'Reconciliation & audit review', 'Rapprochement et contrôle')}
            icon={Scale}
            tone={varianceCount > 0 ? 'danger' : 'ok'}
            onClick={() => p.onNavigate?.('money-controls')}
          />
        </StatGrid>
      }
      quickActions={
        <QuickActionStrip
          onNavigate={p.onNavigate}
          actions={[
            { id: 'qa-ledger', label: tr(p.language, 'General Ledger', 'Grand livre'), tab: 'pricing-ledger', icon: Receipt, primary: true },
            { id: 'qa-bill', label: tr(p.language, 'Revenue & Billing', 'Facturation'), tab: 'billing', icon: Wallet },
            { id: 'qa-ins', label: tr(p.language, 'Insurance Claims', 'Assurances'), tab: 'insurance', icon: BadgeCheck },
            { id: 'qa-pay', label: tr(p.language, 'Payroll Approval', 'Approbation paie'), tab: 'payroll-approval', icon: Banknote },
            { id: 'qa-mc', label: tr(p.language, 'Money Controls', 'Contrôles financiers'), tab: 'money-controls', icon: Scale },
          ]}
        />
      }
      analytics={
        <div className="space-y-4">
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
            <div className="lg:col-span-4">
              <RadialGaugeCard
                title={tr(p.language, 'Revenue Collection Ratio', 'Taux de recouvrement')}
                subtitle={tr(p.language, 'Collected vs total billed XAF', 'Encaissé vs facturé (XAF)')}
                valuePct={collectedPct}
                caption={`${xaf(outstanding)} XAF ${tr(p.language, 'open AR', 'créances')}`}
                tone={collectedPct < 65 ? 'warn' : 'ok'}
                icon={Scale}
                language={p.language}
                onClick={() => p.onNavigate?.('billing')}
              />
            </div>
            <div className="lg:col-span-4">
              <DistributionBarCard
                title={tr(p.language, 'Receivables Ageing Buckets', 'Ancienneté des créances')}
                subtitle={tr(p.language, 'Open invoice balance distribution', 'Répartition des factures ouvertes')}
                icon={Receipt}
                segments={arBuckets.map((b, idx) => ({
                  label: b.label || '',
                  count: Number((b.detail || '0').replace(/\s/g, '')) || 0,
                  tone: idx === 3 ? 'danger' : idx >= 1 ? 'warn' : 'blue',
                }))}
              />
            </div>
            <div className="lg:col-span-4">
              <TrendChartCard
                title={tr(p.language, '7-Day Collections (k XAF)', 'Recouvrements 7j (k XAF)')}
                subtitle={tr(p.language, 'Settled receipts posted', 'Encaissements comptabilisés')}
                data={buildSevenDaySumTrend(
                  offlineDb.getPayments().map((x) => ({ iso: x.timestamp, amount: x.amount / 1000 })),
                  p.language,
                )}
                primaryName={tr(p.language, 'k XAF', 'k XAF')}
                icon={TrendingUp}
              />
            </div>
          </div>
          <RevenueAnalyticsDashboardBlock language={p.language} onNavigate={p.onNavigate} />
        </div>
      }
    >
      {render(
        [
          { key: 'cash', title: 'Payments today (XAF)', spec: paymentsToday(p.language), tab: 'billing', icon: Banknote },
          { key: 'variances', title: 'Shift variances', spec: variances, tab: 'money-controls', icon: AlertTriangle },
          { key: 'ar', title: 'Receivables ageing (XAF)', spec: ar, tab: 'billing', icon: Receipt, quickViewKind: 'invoice' },
          { key: 'payables', title: 'Payables', spec: payablesObligations, tab: 'payroll-approval', icon: Wallet },
          { key: 'payroll-approval', title: 'Payroll awaiting approval', spec: payrollAwaiting, tab: 'payroll-approval', icon: ClipboardCheck },
          { key: 'payroll', title: 'Payroll due (approved, unpaid)', spec: payrollDue, tab: 'payroll-approval', icon: Banknote },
          { key: 'recon', title: 'Reconciliation pending', spec: reconciliation, tab: 'money-controls', icon: Scale },
          { key: 'claims', title: 'Claims pending submission', spec: claimsPending, tab: 'insurance', icon: BadgeCheck },
          { key: 'claims-rejected', title: 'Rejected claims', spec: claimsRejected, tab: 'insurance', icon: ShieldAlert },
        ],
        p,
      )}
      <ReportLinks language={p.language} onNavigate={p.onNavigate} />
    </DashboardShell>
  );
};

const ReportLinks: React.FC<DashboardProps> = ({ language, onNavigate }) => {
  let roles: readonly AppRole[] | null = null;
  try {
    roles = useAuth().roles;
  } catch {
    roles = null;
  }
  const links = ([
    ['pricing-ledger', tr(language, 'OHADA General Ledger', 'Grand livre OHADA'), FileBarChart2],
    ['money-controls', tr(language, 'Reconciliation & Controls', 'Contrôles et rapprochements'), Scale],
    ['billing', tr(language, 'Billing & AR Statements', 'États de facturation et créances'), FileText],
  ] as const).filter(([tab]) => !roles || canSeeTab(roles, tab));

  if (!links.length) return null;

  return (
    <section data-testid="w-reports" className="glass rounded-2xl p-5 min-w-0 flex flex-col gap-3 text-sm md:col-span-2 xl:col-span-3">
      <div className="flex items-center gap-2.5">
        <span
          aria-hidden="true"
          className="w-8 h-8 rounded-lg bg-[#1d4f91]/8 text-[#1d4f91] inline-flex items-center justify-center shrink-0"
        >
          <FileBarChart2 className="w-4 h-4" strokeWidth={1.75} />
        </span>
        <h3 className="text-sm font-semibold text-slate-900">{dt(language, 'Reports and exports')}</h3>
      </div>
      <ul className="grid grid-cols-1 sm:grid-cols-3 gap-2">
        {links.map(([tab, label, Icon]) => (
          <li key={tab}>
            {onNavigate ? (
              <button
                type="button"
                onClick={() => onNavigate(tab)}
                className="w-full px-3 py-2.5 rounded-xl border border-slate-200/80 bg-white/70 hover:border-[#1d4f91]/50 hover:text-[#1d4f91] flex items-center justify-between gap-2 text-left font-medium text-slate-800 transition-colors cursor-pointer"
              >
                <span className="inline-flex items-center gap-2 min-w-0 truncate">
                  <Icon className="w-4 h-4 text-[#1d4f91] shrink-0" strokeWidth={1.75} />
                  <span className="truncate">{label}</span>
                </span>
                <ArrowUpRight className="w-4 h-4 text-slate-400 shrink-0" />
              </button>
            ) : (
              <span className="text-slate-800">{label}</span>
            )}
          </li>
        ))}
      </ul>
    </section>
  );
};

// ---- HR ----
export const HrDashboard: React.FC<DashboardProps> = (p) => {
  const shifts = (status: string): WidgetSpec => ({
    module: 'workforce',
    server: async (c) => {
      const pg = await createWorkforceApi(c).listStaffShifts({ status, limit: PAGE });
      const xs = status === 'active' ? pg.items : pg.items.filter((s) => isToday(s.startTime));
      return {
        ...listCount(
          xs,
          (s) => ({ id: s.id, label: s.userName, detail: s.assignedArea }),
          status === 'absent' ? 'warn' : undefined,
        ),
        more: !!pg.nextCursor,
      };
    },
    offline: () =>
      listCount(
        offlineDb.getStaffShifts().filter((s) => s.status === status && (status === 'active' || isToday(s.startTime))),
        (s) => ({ id: s.id, label: s.userName, detail: s.assignedArea }),
        status === 'absent' ? 'warn' : undefined,
      ),
  });
  const leave: WidgetSpec = {
    module: 'workforce',
    server: async (c) =>
      pageCount(await createWorkforceApi(c).listStaffEmployees({ status: 'leave', limit: PAGE }), (e) => ({
        id: e.id,
        label: e.fullName,
        detail: e.department,
      })),
    offline: () =>
      listCount(
        offlineDb.getStaffEmployees().filter((e) => e.status === 'leave'),
        (e) => ({ id: e.id, label: e.fullName, detail: e.department }),
      ),
  };
  const month = new Date().toISOString().slice(0, 7);
  const payroll = (xs: Array<{ status: string }>, more = false): WidgetValue => {
    const n = (s: string) => xs.filter((x) => x.status === s).length;
    return {
      count: xs.length,
      more,
      items: ['draft', 'approved', 'paid'].map((s) => ({ id: s, label: dt(p.language, s), detail: String(n(s)) })),
    };
  };
  const pay: WidgetSpec = {
    module: 'workforce',
    server: async (c) => {
      const pg = await createWorkforceApi(c).listPayslips({ periodMonth: month, limit: PAGE });
      return payroll(pg.items, !!pg.nextCursor);
    },
    offline: () => payroll(offlineDb.getPayrollSlips().filter((s) => s.periodMonth === month)),
  };
  const soon = (d: string | null | undefined) => {
    const n = daysUntil(d);
    return n !== null && n <= 60;
  };
  const cred = (e: { id: string; fullName: string; licenseExpiryDate?: string | null }) => ({
    id: e.id,
    label: e.fullName,
    detail: e.licenseExpiryDate ?? '',
    tone: (daysUntil(e.licenseExpiryDate) ?? 0) < 0 ? ('critical' as const) : ('warn' as const),
  });
  const creds: WidgetSpec = {
    module: 'workforce',
    server: async (c) => {
      const pg = await createWorkforceApi(c).listStaffEmployees({ limit: PAGE });
      return {
        ...listCount(pg.items.filter((e) => e.status !== 'offboarded' && soon(e.licenseExpiryDate)), cred, 'warn'),
        more: !!pg.nextCursor,
      };
    },
    offline: () =>
      listCount(
        offlineDb.getStaffEmployees().filter((e) => e.status !== 'offboarded' && soon(e.licenseExpiryDate)),
        cred,
        'warn',
      ),
  };

  const staff = offlineDb.getStaffEmployees();
  const activeStaff = staff.filter((s) => s.status === 'active').length;
  const leaveStaff = staff.filter((s) => s.status === 'leave').length;
  const availabilityPct = staff.length > 0 ? Math.round((activeStaff / staff.length) * 100) : 100;
  const allShifts = offlineDb.getStaffShifts();
  const activeOnDuty = allShifts.filter((s) => s.status === 'active').length;
  const absentToday = allShifts.filter((s) => s.status === 'absent' && isToday(s.startTime)).length;
  const expiringCreds = staff.filter((e) => e.status !== 'offboarded' && soon(e.licenseExpiryDate)).length;
  const deptCounts = Array.from(
    staff.reduce((map, s) => {
      const dept = (s.department || 'General').slice(0, 12);
      map.set(dept, (map.get(dept) ?? 0) + 1);
      return map;
    }, new Map<string, number>()),
  ).map(([label, primary]) => ({ label, primary }));

  return (
    <DashboardShell
      title={dt(p.language, 'HR dashboard')}
      subtitle={tr(p.language, 'Workforce rosters, CNPS/DIPE payroll runs, credential renewals, and leave coverage.', 'Plannings du personnel, paie CNPS/DIPE, renouvellement des licences et gestion des congés.')}
      badge={tr(p.language, 'Workforce & CNPS Payroll', 'Personnel et Paie CNPS')}
      language={p.language}
      testId="dash-hr"
      kpiBar={
        <StatGrid className="xl:grid-cols-4">
          <StatTile
            testId="kpi-hr-duty"
            label={tr(p.language, 'Staff on duty', 'Personnel en poste')}
            value={activeOnDuty}
            hint={tr(p.language, `${activeStaff} active of ${staff.length} staff`, `${activeStaff} actifs sur ${staff.length}`)}
            icon={UserCheck}
            tone="ok"
            onClick={() => p.onNavigate?.('hr-management')}
          />
          <StatTile
            testId="kpi-hr-absent"
            label={tr(p.language, 'Absences today', 'Absences du jour')}
            value={absentToday}
            hint={tr(p.language, 'Roster coverage gaps', 'Postes à couvrir')}
            icon={AlertTriangle}
            tone={absentToday > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('hr-management')}
          />
          <StatTile
            testId="kpi-hr-leave"
            label={tr(p.language, 'Staff on leave', 'Personnel en congé')}
            value={leaveStaff}
            hint={tr(p.language, `${availabilityPct}% workforce available`, `${availabilityPct}% de disponibilité`)}
            icon={CalendarClock}
            tone="info"
            onClick={() => p.onNavigate?.('hr-management')}
          />
          <StatTile
            testId="kpi-hr-creds"
            label={tr(p.language, 'Licences expiring ≤ 60d', 'Licences expirant ≤ 60 j')}
            value={expiringCreds}
            hint={tr(p.language, 'Clinical & technical renewals', 'Renouvellements requis')}
            icon={BadgeCheck}
            tone={expiringCreds > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('hr-management')}
          />
        </StatGrid>
      }
      quickActions={
        <QuickActionStrip
          onNavigate={p.onNavigate}
          actions={[
            { id: 'qa-hr', label: tr(p.language, 'Staff Records', 'Dossiers personnel'), tab: 'hr-management', icon: UserCog, primary: true },
            { id: 'qa-pay', label: tr(p.language, 'Run CNPS Payroll', 'Paie CNPS / DIPE'), tab: 'payroll', icon: Banknote },
            { id: 'qa-app', label: tr(p.language, 'Approve Payslips', 'Approuver paie'), tab: 'payroll-approval', icon: ClipboardCheck },
            { id: 'qa-sal', label: tr(p.language, 'Salary Setup', 'Grilles salariales'), tab: 'salaries-setup', icon: Wallet },
          ]}
        />
      }
      analytics={
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
          <div className="lg:col-span-4">
            <RadialGaugeCard
              title={tr(p.language, 'Workforce Availability', 'Disponibilité du personnel')}
              subtitle={tr(p.language, 'Active clinicians & operations staff', 'Personnel actif sur effectif total')}
              valuePct={availabilityPct}
              caption={tr(p.language, `${activeStaff} active · ${leaveStaff} on leave`, `${activeStaff} actifs · ${leaveStaff} en congé`)}
              tone={availabilityPct < 75 ? 'warn' : 'ok'}
              icon={UserCheck}
              language={p.language}
              onClick={() => p.onNavigate?.('hr-management')}
            />
          </div>
          <div className="lg:col-span-4">
            <DistributionBarCard
              title={tr(p.language, 'Shift & Roster Pulse', 'État des équipes')}
              subtitle={tr(p.language, 'Current facility staffing snapshot', 'Effectifs en poste')}
              icon={Users}
              segments={[
                { label: tr(p.language, 'Active on duty', 'En service'), count: activeOnDuty, tone: 'ok' },
                { label: tr(p.language, 'Scheduled upcoming', 'Planifiés'), count: allShifts.filter((s) => s.status === 'scheduled').length, tone: 'blue' },
                { label: tr(p.language, 'On leave', 'En congé'), count: leaveStaff, tone: 'warn' },
              ]}
            />
          </div>
          <div className="lg:col-span-4">
            <TrendChartCard
              title={tr(p.language, 'Headcount by Department', 'Effectifs par service')}
              subtitle={tr(p.language, 'Active staff distribution', 'Répartition des effectifs')}
              data={deptCounts.length > 0 ? deptCounts : [{ label: 'Staff', primary: 0 }]}
              variant="bar"
              primaryName={tr(p.language, 'Staff', 'Agents')}
              icon={TrendingUp}
            />
          </div>
        </div>
      }
    >
      {render(
        [
          { key: 'on-duty', title: 'Staff on duty', spec: shifts('active'), tab: 'hr-management', icon: UserCheck },
          { key: 'gaps', title: 'Absences today (roster gaps)', spec: shifts('absent'), tab: 'hr-management', icon: AlertTriangle },
          { key: 'leave', title: 'Staff on leave', spec: leave, tab: 'hr-management', icon: CalendarClock },
          { key: 'payroll', title: 'Payroll status this month', spec: pay, tab: 'payroll', icon: Banknote },
          { key: 'payroll-approval', title: 'Payroll awaiting approval', spec: payrollAwaiting, tab: 'payroll-approval', icon: ClipboardCheck },
          { key: 'creds', title: 'Licences expiring within 60 days', spec: creds, tab: 'hr-management', icon: BadgeCheck },
        ],
        p,
      )}
    </DashboardShell>
  );
};

// ---- Hospital & Clinic / Health Centre Administrator ----
export const AdminDashboard: React.FC<DashboardProps> = (p) => {
  let facilityType: ReturnType<typeof normalizeFacilityType> = 'hospital';
  try {
    facilityType = normalizeFacilityType(useAuth().currentUser?.facilityType);
  } catch {
    facilityType = 'hospital';
  }
  const isClinicProfile = facilityType === 'clinic' || facilityType === 'health_centre';

  const beds = (xs: Array<{ status: string }>, more = false): WidgetValue => {
    const occ = xs.filter((b) => b.status === 'occupied').length;
    const pct = xs.length ? Math.round((occ / xs.length) * 100) : 0;
    return {
      count: xs.length,
      more,
      display: `${pct}%`,
      sub: `${occ} ${dt(p.language, 'occupied of {n} beds', xs.length)}`,
      tone: pct > 90 ? 'critical' : pct > 75 ? 'warn' : undefined,
    };
  };
  const bedSpec: WidgetSpec = {
    module: 'inpatient_acute',
    server: async (c) => {
      const pg = await createInpatientApi(c).listBeds({ limit: PAGE });
      return beds(pg.items, !!pg.nextCursor);
    },
    offline: () => beds(offlineDb.getBeds()),
  };
  // Live server + offline loaders for patients & encounters (fixes legacy server "Not available yet" bug!)
  const patients: WidgetSpec = {
    module: 'patient_access',
    server: async (c) => {
      const pg = await createPatientAccessApi(c).listPatients({ limit: PAGE });
      return {
        count: pg.items.length,
        more: !!pg.nextCursor,
        items: pg.items.slice(0, 5).map((pt) => ({
          id: pt.id,
          label: pt.fullName,
          detail: pt.clinicNumber,
          quickViewKind: 'patient',
        })),
      };
    },
    offline: () => {
      const list = offlineDb.getPatients();
      return {
        count: list.length,
        items: list.slice(0, 5).map((pt) => ({
          id: pt.id,
          label: pt.fullName,
          detail: pt.clinicNumber,
          quickViewKind: 'patient',
        })),
      };
    },
  };
  const encounters: WidgetSpec = {
    module: 'outpatient_clinical',
    server: async (c) => {
      const pg = await createOutpatientApi(c).listPatientEncounters({ limit: PAGE });
      const todayList = pg.items.filter((e) => isToday((e as { recordedAt?: string; encounterDate?: string }).recordedAt ?? (e as { encounterDate?: string }).encounterDate));
      return { count: todayList.length, more: !!pg.nextCursor };
    },
    offline: () => ({ count: offlineDb.getEncounters().filter((e) => isToday(e.date)).length }),
  };
  const alerts: WidgetSpec = {
    module: 'public_health',
    server: async (c) =>
      pageCount(await createPublicHealthApi(c).listPublicHealthAlerts({ limit: PAGE }), (a) => ({
        id: a.id,
        label: a.title,
        detail: a.severity,
        tone: a.severity === 'critical' ? 'critical' : a.severity === 'high' ? 'warn' : undefined,
        quickViewKind: 'alert',
      })),
    offline: () =>
      listCount(offlineDb.getPublicHealthAlerts(), (a) => ({
        id: a.id,
        label: a.title,
        detail: a.severity,
        tone: a.severity === 'critical' ? 'critical' : a.severity === 'high' ? 'warn' : undefined,
        quickViewKind: 'alert',
      })),
  };
  const flags: WidgetSpec = {
    offline: () => {
      const f = getApiRuntime()?.flags.peek();
      const on = f ? Object.entries(f).filter(([, v]) => v === true).map(([k]) => k).sort() : [];
      return {
        count: on.length,
        items: on.map((k) => ({ id: k, label: `api.${k}` })),
        sub: on.length ? undefined : dt(p.language, 'All modules use offline data.'),
      };
    },
  };

  // Clinical & operational KPI snapshot
  const localBeds = offlineDb.getBeds();
  const occBeds = localBeds.filter((b) => b.status === 'occupied').length;
  const occPct = localBeds.length > 0 ? Math.round((occBeds / localBeds.length) * 100) : 0;

  const localQueue = offlineDb.getPreconsultQueue();
  const pendingTriageAdmin = localQueue.filter((q) => q.vitals == null).length;
  const triagedLocal = localQueue.filter((q) => q.vitals != null).length;
  const queueFlowPct = localQueue.length > 0 ? Math.round((triagedLocal / localQueue.length) * 100) : 100;

  const localEncounters = offlineDb.getEncounters();
  const encountersTodayAdmin = localEncounters.filter((e) => isToday(e.date)).length;
  const localAdmissions = offlineDb.getAdmissions().filter((a) => a.status === 'admitted').length;
  const localPatients = offlineDb.getPatients();
  const paymentsTodaySum = offlineDb
    .getPayments()
    .filter((x) => isToday(x.timestamp))
    .reduce((sum, x) => sum + x.amount, 0);
  const openInvCount = offlinePending().length;
  const featuredPatient = localQueue[0]?.patient ?? localPatients[0];

  const encounterTrend = buildSevenDaySumTrend(
    localEncounters.map((e) => ({ iso: e.date, amount: 1 })),
    p.language,
  );
  const revenueTrend = buildSevenDaySumTrend(
    offlineDb.getPayments().map((x) => ({ iso: x.timestamp, amount: x.amount / 1000 })),
    p.language,
  );

  return (
    <DashboardShell
      title={dt(p.language, isClinicProfile ? 'Clinic & health centre dashboard' : 'Administrator dashboard')}
      subtitle={dt(
        p.language,
        isClinicProfile
          ? 'Outpatient flow, clinical safety, and daily collections.'
          : 'Live bed capacity, emergency throughput, and revenue pulse.',
      )}
      badge={
        isClinicProfile
          ? tr(p.language, 'Outpatient Clinic', 'Clinique / CSI')
          : tr(p.language, 'Hospital Command', 'Commande Hôpital')
      }
      language={p.language}
      testId="dash-admin"
      kpiBar={
        <StatGrid className="xl:grid-cols-5">
          <StatTile
            testId="kpi-admin-encounters"
            label={tr(p.language, 'Total encounters today', 'Consultations du jour')}
            value={encountersTodayAdmin}
            hint={tr(p.language, `${localEncounters.length} total recorded`, `${localEncounters.length} au total`)}
            icon={Stethoscope}
            tone="info"
            onClick={() => p.onNavigate?.('reports')}
          />
          <StatTile
            testId="kpi-admin-triage"
            label={tr(p.language, 'Pending triage cases', 'Cas en attente de triage')}
            value={pendingTriageAdmin}
            hint={tr(p.language, `${triagedLocal} triaged · ${localQueue.length} waiting`, `${triagedLocal} triés · ${localQueue.length} en attente`)}
            icon={ClipboardList}
            tone={pendingTriageAdmin > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('triage')}
          />
          {isClinicProfile ? (
            <>
              <StatTile
                testId="kpi-admin-patients"
                label={tr(p.language, 'Registered patients', 'Patients enregistrés')}
                value={localPatients.length}
                hint={tr(p.language, `${queueFlowPct}% waiting queue triaged`, `${queueFlowPct}% de la file triée`)}
                icon={Users}
                tone="info"
                onClick={() => p.onNavigate?.('directory')}
              />
              <StatTile
                testId="kpi-admin-open-inv"
                label={tr(p.language, 'Open invoices', 'Factures ouvertes')}
                value={openInvCount}
                hint={tr(p.language, 'Awaiting patient or payer settlement', 'En attente de règlement')}
                icon={Receipt}
                tone={openInvCount > 0 ? 'warn' : 'ok'}
                onClick={() => p.onNavigate?.('billing')}
              />
            </>
          ) : (
            <>
              <StatTile
                testId="kpi-admin-beds"
                label={tr(p.language, 'Bed occupancy', 'Occupation des lits')}
                value={`${occPct}%`}
                hint={tr(p.language, `${occBeds} of ${localBeds.length} beds occupied`, `${occBeds} sur ${localBeds.length} lits occupés`)}
                icon={BedDouble}
                tone={occPct > 90 ? 'danger' : occPct > 75 ? 'warn' : 'info'}
                onClick={() => p.onNavigate?.('ipd')}
              />
              <StatTile
                testId="kpi-admin-admissions"
                label={tr(p.language, 'Active admissions', 'Hospitalisations actives')}
                value={localAdmissions}
                hint={tr(p.language, `${localPatients.length} registered patients`, `${localPatients.length} patients enregistrés`)}
                icon={Users}
                tone="neutral"
                onClick={() => p.onNavigate?.('ipd')}
              />
            </>
          )}
          <StatTile
            testId="kpi-admin-revenue"
            label={tr(p.language, 'Payments today (XAF)', 'Encaissements du jour')}
            value={xaf(paymentsTodaySum)}
            hint={tr(p.language, `${openInvCount} open invoices`, `${openInvCount} factures ouvertes`)}
            icon={Banknote}
            tone="ok"
            onClick={() => p.onNavigate?.('billing')}
          />
        </StatGrid>
      }
      quickActions={
        <QuickActionStrip
          onNavigate={p.onNavigate}
          actions={
            isClinicProfile
              ? [
                  { id: 'qa-reg', label: tr(p.language, 'Register Patient', 'Nouveau patient'), tab: 'directory', icon: UserPlus, primary: true },
                  ...(featuredPatient && p.onQuickView
                    ? [
                        {
                          id: 'qa-patient-qv',
                          label: tr(p.language, 'Patient Health Summary', 'Synthèse patient'),
                          icon: UserRound,
                          onClick: () =>
                            p.onQuickView?.({
                              kind: 'patient',
                              id: featuredPatient.id,
                              title: featuredPatient.fullName,
                              subtitle: featuredPatient.clinicNumber,
                              targetTab: 'directory',
                            }),
                        },
                      ]
                    : []),
                  { id: 'qa-triage', label: tr(p.language, 'Triage Queue', 'Triage'), tab: 'triage', icon: HeartPulse },
                  { id: 'qa-consult', label: tr(p.language, 'Consultations', 'Consultations'), tab: 'consult', icon: Stethoscope },
                  { id: 'qa-bill', label: tr(p.language, 'Billing & Cash', 'Facturation'), tab: 'billing', icon: Wallet },
                  { id: 'qa-audit', label: tr(p.language, 'Access Audit Log', 'Audit des accès'), tab: 'access-audit-log', icon: ShieldAlert },
                ]
              : [
                  ...(featuredPatient && p.onQuickView
                    ? [
                        {
                          id: 'qa-patient-qv',
                          label: tr(p.language, 'Patient Health Summary', 'Synthèse patient'),
                          icon: UserRound,
                          onClick: () =>
                            p.onQuickView?.({
                              kind: 'patient',
                              id: featuredPatient.id,
                              title: featuredPatient.fullName,
                              subtitle: featuredPatient.clinicNumber,
                              targetTab: 'directory',
                            }),
                        },
                      ]
                    : []),
                  { id: 'qa-ipd', label: tr(p.language, 'Wards & Beds', 'Services et lits'), tab: 'ipd', icon: BedDouble },
                  { id: 'qa-bill', label: tr(p.language, 'Revenue & Billing', 'Facturation'), tab: 'billing', icon: Wallet },
                  { id: 'qa-audit', label: tr(p.language, 'Access Audit Log', 'Audit des accès'), tab: 'access-audit-log', icon: ShieldAlert },
                ]
          }
        />
      }
      analytics={
        <div className="space-y-4">
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
            <div className="lg:col-span-4">
              {isClinicProfile ? (
                <RadialGaugeCard
                  title={tr(p.language, 'Outpatient Triage Readiness', 'Flux ambulatoire trié')}
                  subtitle={tr(p.language, 'Waiting patients ready for consultation', 'Patients prêts pour consultation')}
                  valuePct={queueFlowPct}
                  caption={tr(p.language, `${triagedLocal} of ${localQueue.length} triaged`, `${triagedLocal} sur ${localQueue.length} triés`)}
                  tone={queueFlowPct < 60 ? 'warn' : 'blue'}
                  icon={HeartPulse}
                  language={p.language}
                  onClick={() => p.onNavigate?.('triage')}
                />
              ) : (
                <RadialGaugeCard
                  title={tr(p.language, 'Hospital Bed Occupancy', 'Occupation des lits')}
                  subtitle={tr(p.language, 'Live inpatient ward capacity', 'Capacité d’hospitalisation')}
                  valuePct={occPct}
                  caption={tr(p.language, `${occBeds} of ${localBeds.length} beds occupied`, `${occBeds} sur ${localBeds.length} lits occupés`)}
                  tone={occPct > 90 ? 'danger' : occPct > 75 ? 'warn' : 'blue'}
                  icon={BedDouble}
                  language={p.language}
                  onClick={() => p.onNavigate?.('ipd')}
                />
              )}
            </div>
            <div className="lg:col-span-4">
              <TrendChartCard
                title={tr(p.language, '7-Day Patient Volume', 'Volume patients (7 jours)')}
                subtitle={tr(p.language, 'Clinical encounters recorded', 'Consultations enregistrées')}
                data={encounterTrend}
                primaryName={tr(p.language, 'Encounters', 'Visites')}
                icon={Stethoscope}
              />
            </div>
            <div className="lg:col-span-4">
              <TrendChartCard
                title={tr(p.language, '7-Day Revenue (k XAF)', 'Recettes 7j (k XAF)')}
                subtitle={tr(p.language, 'Daily collections settled', 'Encaissements quotidiens')}
                data={revenueTrend}
                variant="bar"
                primaryName={tr(p.language, 'k XAF', 'k XAF')}
                icon={TrendingUp}
              />
            </div>
          </div>
          <RevenueAnalyticsDashboardBlock language={p.language} onNavigate={p.onNavigate} />
          <SystemActivityLog language={p.language} />
        </div>
      }
    >
      {render(
        [
          { key: 'patients', title: 'Registered patients', spec: patients, tab: 'directory', icon: Users, quickViewKind: 'patient' },
          isClinicProfile
            ? { key: 'triage', title: 'Pending invoices', spec: pendingInvoices, tab: 'billing', icon: Receipt, quickViewKind: 'invoice' }
            : { key: 'beds', title: 'Bed occupancy', spec: bedSpec, tab: 'ipd', icon: BedDouble },
          { key: 'encounters', title: 'Encounters today', spec: encounters, tab: 'reports', icon: Stethoscope },
          { key: 'payments', title: 'Payments today (XAF)', spec: paymentsToday(p.language), tab: 'billing', icon: Banknote },
          { key: 'alerts', title: 'Public health alerts', spec: alerts, tab: 'alerts', icon: BellRing, quickViewKind: 'alert' },
          { key: 'flags', title: 'Server modules switched on', spec: flags, tab: 'go-live', icon: Server },
        ],
        p,
      )}
    </DashboardShell>
  );
};
