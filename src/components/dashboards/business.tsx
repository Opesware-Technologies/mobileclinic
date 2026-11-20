/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Need-first landing dashboards for the business roles (cashier, accountant, HR, administrator). Amounts are whole XAF as recorded;
 * nothing is estimated. Widgets without a source in the current mode say "Not available yet".
 */
import React from 'react';
import { offlineDb } from '../../db/offlineSqlEngine';
import { createRevenueCycleApi } from '../../api/revenueCycleApi';
import { createMoneyControlsApi } from '../../api/moneyControlsApi';
import { createWorkforceApi } from '../../api/workforceApi';
import { createInpatientApi } from '../../api/inpatientApi';
import { createClaimsApi } from '../../api/financeGovernanceApi';
import { createPublicHealthApi } from '../../api/publicHealthApi';
import { getApiRuntime } from '../../api/apiRuntime';
import { dt } from '../../i18n/dashboards';
import { DashboardShell, Widget, PAGE, pageCount, listCount, isToday, daysUntil, xaf, type DashboardProps, type WidgetSpec, type WidgetValue } from './kit';

type W = { key: string; title: string; spec: WidgetSpec; tab?: string };
const render = (ws: W[], p: DashboardProps) =>
  ws.map((w) => <Widget key={w.key} testId={`w-${w.key}`} title={dt(p.language, w.title)} spec={w.spec} tab={w.tab} language={p.language} onNavigate={p.onNavigate} />);

type ShiftLike = { id: string; shiftCode: string; cashierName?: string; status: string; varianceXaf?: number | null };
type InvLike = { id: string; patientName?: string; status: string; balanceDue?: number; dueDate?: string };

const openShifts: WidgetSpec = {
  module: 'revenue_cycle',
  server: async (c) => pageCount(await createRevenueCycleApi(c).listCashierShifts({ status: 'open', limit: PAGE }), (s) => ({ id: s.id, label: s.cashierName, detail: s.shiftCode })),
  offline: () => listCount(offlineDb.getCashierShifts().filter((s) => s.status === 'open'), (s) => ({ id: s.id, label: s.cashierName, detail: s.shiftCode })),
};
const paymentsToday = (lang?: string): WidgetSpec => {
  const sum = (xs: number[], more = false): WidgetValue => ({ count: xs.length, more, display: xaf(xs.reduce((a, b) => a + b, 0)), sub: `${xs.length}${more ? '+' : ''}` });
  void lang;
  return {
    module: 'revenue_cycle',
    server: async (c) => { const pg = await createRevenueCycleApi(c).listPayments({ limit: PAGE }); return sum(pg.items.filter((x) => isToday(x.paidAt)).map((x) => x.amount), !!pg.nextCursor); },
    offline: () => sum(offlineDb.getPayments().filter((x) => isToday(x.timestamp)).map((x) => x.amount)),
  };
};
const pendingInvoicesRaw = async (c: Parameters<NonNullable<WidgetSpec['server']>>[0]): Promise<{ xs: InvLike[]; more: boolean }> => {
  const api = createRevenueCycleApi(c);
  const [a, b] = await Promise.all([api.listInvoices({ status: 'unpaid', limit: PAGE }), api.listInvoices({ status: 'partial', limit: PAGE })]);
  return { xs: [...a.items, ...b.items], more: !!a.nextCursor || !!b.nextCursor };
};
const offlinePending = (): InvLike[] => offlineDb.getInvoices().filter((i) => i.status === 'unpaid' || i.status === 'partial');
const invItem = (i: InvLike) => ({ id: i.id, label: i.patientName, detail: xaf(i.balanceDue ?? 0) });
const pendingInvoices: WidgetSpec = {
  module: 'revenue_cycle',
  server: async (c) => { const r = await pendingInvoicesRaw(c); return { ...listCount(r.xs, invItem), more: r.more }; },
  offline: () => listCount(offlinePending(), invItem),
};
const refunds: WidgetSpec = {
  module: 'revenue_cycle',
  server: async (c) => pageCount(await createMoneyControlsApi(c).listRefunds({ status: 'requested', limit: PAGE }), (r) => ({ id: r.id, label: r.reason, detail: xaf(r.amount) }), 'warn'),
};
const reconciliation: WidgetSpec = {
  module: 'revenue_cycle',
  server: async (c) => listCount((await createMoneyControlsApi(c).listPendingReconciliations({ limit: PAGE })).items, (x) => ({ id: x.id, label: x.paymentNumber, detail: xaf(x.amount) }), 'warn'),
};

/** Front-desk money widgets (also used by the pharmacy, imaging and laboratory dashboards). */
export function takingsWidgets(language?: string) {
  return [
    { key: 'payments', title: 'Payments today (XAF)', spec: paymentsToday(language), tab: 'billing' },
    { key: 'invoices', title: 'Pending invoices', spec: pendingInvoices, tab: 'billing' },
    { key: 'shift', title: 'Open cashier shifts', spec: openShifts, tab: 'desk-cashier' },
  ];
}
export const CashierDashboard: React.FC<DashboardProps> = (p) => (
  <DashboardShell title={dt(p.language, 'Cashier dashboard')} language={p.language} testId="dash-cashier">
    {render([
      { key: 'shift', title: 'Open cashier shifts', spec: openShifts, tab: 'desk-cashier' },
      { key: 'payments', title: 'Payments today (XAF)', spec: paymentsToday(p.language), tab: 'billing' },
      { key: 'invoices', title: 'Pending invoices', spec: pendingInvoices, tab: 'billing' },
      { key: 'refunds', title: 'Refunds awaiting decision', spec: refunds, tab: 'money-controls' },
      { key: 'recon', title: 'Reconciliation pending', spec: reconciliation, tab: 'money-controls' },
    ], p)}
  </DashboardShell>
);

/** Buckets open balances by days past due date (0-30 includes not yet due). */
export function arAgeing(xs: InvLike[], lang?: string, more = false): WidgetValue {
  const b = [0, 0, 0, 0];
  for (const i of xs) { const late = -(daysUntil(i.dueDate) ?? 0); b[late <= 30 ? 0 : late <= 60 ? 1 : late <= 90 ? 2 : 3] += i.balanceDue ?? 0; }
  const names = ['0-30 days', '31-60 days', '61-90 days', 'Over 90 days'];
  return { count: xs.length, more, display: xaf(b.reduce((a, c) => a + c, 0)),
    items: names.map((n, k) => ({ id: n, label: dt(lang, n), detail: xaf(b[k]), tone: k === 3 && b[3] > 0 ? 'critical' : k >= 1 && b[k] > 0 ? 'warn' : undefined })) };
}
const variances: WidgetSpec = {
  module: 'revenue_cycle',
  server: async (c) => pageCount(await createRevenueCycleApi(c).listCashierShifts({ status: 'closed_variance', limit: PAGE }), (s: ShiftLike) => ({ id: s.id, label: `${s.shiftCode} · ${s.cashierName}`, detail: xaf(s.varianceXaf ?? 0) }), 'warn'),
  offline: () => listCount(offlineDb.getCashierShifts().filter((s) => s.status === 'closed_variance'), (s) => ({ id: s.id, label: `${s.shiftCode} · ${s.cashierName}`, detail: xaf(s.varianceXaf ?? 0) }), 'warn'),
};
const payrollDue: WidgetSpec = {
  module: 'workforce',
  server: async (c) => pageCount(await createWorkforceApi(c).listPayslips({ status: 'approved', limit: PAGE }), (s) => ({ id: s.id, label: s.employeeName, detail: xaf(s.netPayableXaf ?? 0) })),
  offline: () => listCount(offlineDb.getPayrollSlips().filter((s) => s.status === 'approved'), (s) => ({ id: s.id, label: s.employeeName, detail: xaf(s.netPayableXaf) })),
};
const payrollAwaiting: WidgetSpec = {
  module: 'workforce',
  server: async (c) => pageCount(await createWorkforceApi(c).listPayslips({ status: 'submitted', limit: PAGE }), (s) => ({ id: s.id, label: s.employeeName, detail: xaf(s.netPayableXaf ?? 0) }), 'warn'),
};
const claimsPending: WidgetSpec = {
  module: 'claims_register',
  server: async (c) => listCount((await createClaimsApi(c).list({ limit: PAGE })).filter((x) => x.status === 'draft'), (x) => ({ id: x.id, label: x.id })),
};

export const AccountantDashboard: React.FC<DashboardProps> = (p) => {
  const ar: WidgetSpec = {
    module: 'revenue_cycle',
    server: async (c) => { const r = await pendingInvoicesRaw(c); return arAgeing(r.xs, p.language, r.more); },
    offline: () => arAgeing(offlinePending(), p.language),
  };
  const links: WidgetSpec = { offline: () => ({ count: null, display: '', items: [] }) };
  return (
    <DashboardShell title={dt(p.language, 'Accountant dashboard')} language={p.language} testId="dash-accountant">
      {render([
        { key: 'cash', title: 'Payments today (XAF)', spec: paymentsToday(p.language), tab: 'billing' },
        { key: 'variances', title: 'Shift variances', spec: variances, tab: 'desk-cashier' },
        { key: 'ar', title: 'Receivables ageing (XAF)', spec: ar, tab: 'billing' },
        { key: 'payables', title: 'Payables', spec: {} },
        { key: 'payroll-approval', title: 'Payroll awaiting approval', spec: payrollAwaiting, tab: 'payroll-approval' },
        { key: 'payroll', title: 'Payroll due (approved, unpaid)', spec: payrollDue, tab: 'payroll-approval' },
        { key: 'recon', title: 'Reconciliation pending', spec: reconciliation, tab: 'money-controls' },
        { key: 'claims', title: 'Claims pending submission', spec: claimsPending, tab: 'insurance' },
        { key: 'claims-rejected', title: 'Rejected claims', spec: {}, tab: 'insurance' },
      ], p)}
      <ReportLinks language={p.language} onNavigate={p.onNavigate} spec={links} />
    </DashboardShell>
  );
};

const ReportLinks: React.FC<DashboardProps & { spec: WidgetSpec }> = ({ language, onNavigate }) => (
  <section data-testid="w-reports" className="min-w-0 rounded-lg border border-slate-200 bg-white p-4 text-sm">
    <h3 className="font-semibold text-slate-900 mb-2">{dt(language, 'Reports and exports')}</h3>
    <ul className="space-y-1">
      {([['reports', 'Financial reports'], ['templates', 'Document templates']] as const).map(([tab, label]) => (
        <li key={tab}>
          {onNavigate
            ? <button type="button" onClick={() => onNavigate(tab)} className="underline text-slate-800 font-medium">{dt(language, label)}</button>
            : <span className="text-slate-800">{dt(language, label)}</span>}
        </li>
      ))}
    </ul>
  </section>
);

// ---- HR ----
export const HrDashboard: React.FC<DashboardProps> = (p) => {
  const shifts = (status: string): WidgetSpec => ({
    module: 'workforce',
    server: async (c) => { const pg = await createWorkforceApi(c).listStaffShifts({ status, limit: PAGE });
      const xs = status === 'active' ? pg.items : pg.items.filter((s) => isToday(s.startTime));
      return { ...listCount(xs, (s) => ({ id: s.id, label: s.userName, detail: s.assignedArea }), status === 'absent' ? 'warn' : undefined), more: !!pg.nextCursor }; },
    offline: () => listCount(offlineDb.getStaffShifts().filter((s) => s.status === status && (status === 'active' || isToday(s.startTime))),
      (s) => ({ id: s.id, label: s.userName, detail: s.assignedArea }), status === 'absent' ? 'warn' : undefined),
  });
  const leave: WidgetSpec = {
    module: 'workforce',
    server: async (c) => pageCount(await createWorkforceApi(c).listStaffEmployees({ status: 'leave', limit: PAGE }), (e) => ({ id: e.id, label: e.fullName, detail: e.department })),
    offline: () => listCount(offlineDb.getStaffEmployees().filter((e) => e.status === 'leave'), (e) => ({ id: e.id, label: e.fullName, detail: e.department })),
  };
  const month = new Date().toISOString().slice(0, 7);
  const payroll = (xs: Array<{ status: string }>, more = false): WidgetValue => {
    const n = (s: string) => xs.filter((x) => x.status === s).length;
    return { count: xs.length, more, items: ['draft', 'approved', 'paid'].map((s) => ({ id: s, label: dt(p.language, s), detail: String(n(s)) })) };
  };
  const pay: WidgetSpec = {
    module: 'workforce',
    server: async (c) => { const pg = await createWorkforceApi(c).listPayslips({ periodMonth: month, limit: PAGE }); return payroll(pg.items, !!pg.nextCursor); },
    offline: () => payroll(offlineDb.getPayrollSlips().filter((s) => s.periodMonth === month)),
  };
  const soon = (d: string | null | undefined) => { const n = daysUntil(d); return n !== null && n <= 60; };
  const cred = (e: { id: string; fullName: string; licenseExpiryDate?: string | null }) =>
    ({ id: e.id, label: e.fullName, detail: e.licenseExpiryDate ?? '', tone: (daysUntil(e.licenseExpiryDate) ?? 0) < 0 ? 'critical' as const : 'warn' as const });
  const creds: WidgetSpec = {
    module: 'workforce',
    server: async (c) => { const pg = await createWorkforceApi(c).listStaffEmployees({ limit: PAGE });
      return { ...listCount(pg.items.filter((e) => e.status !== 'offboarded' && soon(e.licenseExpiryDate)), cred, 'warn'), more: !!pg.nextCursor }; },
    offline: () => listCount(offlineDb.getStaffEmployees().filter((e) => e.status !== 'offboarded' && soon(e.licenseExpiryDate)), cred, 'warn'),
  };
  return (
    <DashboardShell title={dt(p.language, 'HR dashboard')} language={p.language} testId="dash-hr">
      {render([
        { key: 'on-duty', title: 'Staff on duty', spec: shifts('active'), tab: 'hr-management' },
        { key: 'gaps', title: 'Absences today (roster gaps)', spec: shifts('absent'), tab: 'hr-management' },
        { key: 'leave', title: 'Staff on leave', spec: leave, tab: 'hr-management' },
        { key: 'payroll', title: 'Payroll status this month', spec: pay, tab: 'payroll' },
        { key: 'creds', title: 'Licences expiring within 60 days', spec: creds, tab: 'hr-management' },
      ], p)}
    </DashboardShell>
  );
};

// ---- Administrator ----
export const AdminDashboard: React.FC<DashboardProps> = (p) => {
  const beds = (xs: Array<{ status: string }>, more = false): WidgetValue => {
    const occ = xs.filter((b) => b.status === 'occupied').length;
    return { count: xs.length, more, display: xs.length ? `${Math.round((occ / xs.length) * 100)}%` : '0%', sub: `${occ} ${dt(p.language, 'occupied of {n} beds', xs.length)}` };
  };
  const bedSpec: WidgetSpec = {
    module: 'inpatient_acute',
    server: async (c) => { const pg = await createInpatientApi(c).listBeds({ limit: PAGE }); return beds(pg.items, !!pg.nextCursor); },
    offline: () => beds(offlineDb.getBeds()),
  };
  const patients: WidgetSpec = { module: 'patient_access', offline: () => ({ count: offlineDb.getPatients().length }) };
  const encounters: WidgetSpec = { module: 'outpatient_clinical', offline: () => ({ count: offlineDb.getEncounters().filter((e) => isToday(e.date)).length }) };
  const alerts: WidgetSpec = { module: 'public_health', server: async (c) => pageCount(await createPublicHealthApi(c).listPublicHealthAlerts({ limit: PAGE }), (a) => ({ id: a.id, label: a.title, detail: a.severity })), offline: () => listCount(offlineDb.getPublicHealthAlerts(), (a) => ({ id: a.id, label: a.title, detail: a.severity })) };
  const flags: WidgetSpec = {
    offline: () => {
      const f = getApiRuntime()?.flags.peek();
      const on = f ? Object.entries(f).filter(([, v]) => v === true).map(([k]) => k).sort() : [];
      return { count: on.length, items: on.map((k) => ({ id: k, label: `api.${k}` })), sub: on.length ? undefined : dt(p.language, 'All modules use offline data.') };
    },
  };
  return (
    <DashboardShell title={dt(p.language, 'Administrator dashboard')} language={p.language} testId="dash-admin">
      {render([
        { key: 'patients', title: 'Registered patients', spec: patients, tab: 'directory' },
        { key: 'beds', title: 'Bed occupancy', spec: bedSpec, tab: 'ipd' },
        { key: 'encounters', title: 'Encounters today', spec: encounters, tab: 'reports' },
        { key: 'alerts', title: 'Public health alerts', spec: alerts, tab: 'alerts' },
        { key: 'flags', title: 'Server modules switched on', spec: flags, tab: 'go-live' },
      ], p)}
    </DashboardShell>
  );
};
