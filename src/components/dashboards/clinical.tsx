/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Need-first landing dashboards for the clinical roles (nurse, clinician, pharmacist, laboratory). Each widget shows only data that role
 * works with; tab ids are the existing screens' ids, wired by the navigation via onNavigate.
 */
import React from 'react';
import { offlineDb } from '../../db/offlineSqlEngine';
import { createOutpatientApi } from '../../api/outpatientApi';
import { createDiagnosticsApi } from '../../api/diagnosticsApi';
import { createOrderingApi } from '../../api/orderingApi';
import { createEmarApi, createReferralsApi } from '../../api/clinicalWiringApi';
import { createPharmacyStockApi } from '../../api/pharmacyStockApi';
import { createPublicHealthApi } from '../../api/publicHealthApi';
import { dt } from '../../i18n/dashboards';
import { DashboardShell, Widget, PAGE, pageCount, listCount, isToday, daysUntil, todayIso, type DashboardProps, type WidgetSpec, type WidgetValue } from './kit';

export type W = { key: string; title: string; spec: WidgetSpec; tab?: string };
export const render = (ws: W[], p: DashboardProps) =>
  ws.map((w) => <Widget key={w.key} testId={`w-${w.key}`} title={dt(p.language, w.title)} spec={w.spec} tab={w.tab} language={p.language} onNavigate={p.onNavigate} />);

// ---- shared specs ----
const queueSpec = (wantTriaged: boolean): WidgetSpec => ({
  module: 'outpatient_clinical',
  server: async (c) => {
    const p = await createOutpatientApi(c).listWaitingPreconsults({ limit: PAGE });
    const xs = p.items.filter((e) => (e.latestVitals != null) === wantTriaged);
    return { ...listCount(xs, (e) => ({ id: e.preconsult.id, label: e.preconsult.patientName, detail: e.preconsult.clinicNumber })), more: !!p.nextCursor };
  },
  offline: () => listCount(offlineDb.getPreconsultQueue().filter((e) => (e.vitals != null) === wantTriaged),
    (e) => ({ id: e.id, label: e.patientName, detail: e.clinicNumber })),
});
const alertsSpec: WidgetSpec = {
  module: 'public_health',
  server: async (c) => pageCount(await createPublicHealthApi(c).listPublicHealthAlerts({ limit: PAGE }), (a) => ({ id: a.id, label: a.title, detail: a.severity })),
  offline: () => listCount(offlineDb.getPublicHealthAlerts(), (a) => ({ id: a.id, label: a.title, detail: a.severity })),
};
const rxState = (states: string[]): WidgetSpec => ({
  module: 'orders_medication',
  server: async (c) => {
    const api = createOrderingApi(c);
    const pages = await Promise.all(states.map((state) => api.listPrescriptionOrders({ state, limit: PAGE })));
    const items = pages.flatMap((p) => p.items);
    return { ...listCount(items, (o) => ({ id: o.id, label: o.patientId, detail: o.state })), more: pages.some((p) => !!p.nextCursor) };
  },
  // The offline engine has no prescription-order lifecycle: no offline source.
});

type LabLike = { id: string; patientName: string; testName: string; specimenStatus: string; status: string; verifiedBy?: string | null;
  requestedAt: string; completedAt?: string | null; hasCriticalResult?: boolean; results?: Array<{ flag?: string }> | unknown };
const isCritical = (o: LabLike) => o.hasCriticalResult === true
  || (Array.isArray(o.results) && (o.results as Array<{ flag?: string }>).some((r) => r?.flag === 'critical'));
const labItem = (o: LabLike) => ({ id: o.id, label: `${o.patientName} · ${o.testName}`, tone: isCritical(o) ? 'critical' as const : undefined });
const labSpec = (pick: (o: LabLike) => boolean, critical = false): WidgetSpec => ({
  module: 'diagnostics',
  server: async (c) => {
    const p = await createDiagnosticsApi(c).listLabOrders({ limit: PAGE });
    return { ...listCount((p.items as LabLike[]).filter(pick), labItem, critical ? 'critical' : undefined), more: !!p.nextCursor };
  },
  offline: () => listCount((offlineDb.getLabOrders() as LabLike[]).filter(pick), labItem, critical ? 'critical' : undefined),
});
const toReview = (o: LabLike) => o.status === 'completed' && !o.verifiedBy;
const critOpen = (o: LabLike) => isCritical(o) && o.status !== 'cancelled' && !o.verifiedBy;

// ---- Nurse ----
export const NurseDashboard: React.FC<DashboardProps> = (p) => {
  const now = Date.now();
  const emar = (overdue: boolean): WidgetSpec => ({
    module: 'emar',
    server: async (c) => {
      const due = new Date(now + (overdue ? 0 : 3_600_000)).toISOString();
      const xs = (await createEmarApi(c).listAdministrations({ status: 'scheduled', dueBefore: due, limit: PAGE }))
        .filter((t) => (Date.parse(t.scheduledAt) < now) === overdue);
      return listCount(xs, (t) => ({ id: t.id, label: t.patientId, detail: new Date(t.scheduledAt).toLocaleTimeString(), tone: overdue ? 'critical' : undefined }), overdue ? 'critical' : 'warn');
    },
  });
  return (
    <DashboardShell title={dt(p.language, 'Nurse dashboard')} language={p.language} testId="dash-nurse">
      {render([
        { key: 'triage', title: 'Patients waiting triage', spec: queueSpec(false), tab: 'triage' },
        { key: 'emar-overdue', title: 'eMAR doses overdue', spec: emar(true), tab: 'ipd' },
        { key: 'emar-due', title: 'eMAR doses due (next hour)', spec: emar(false), tab: 'ipd' },
        { key: 'vitals', title: 'Vitals due', spec: {}, tab: 'ipd' },
        { key: 'clinical-alerts', title: 'Clinical alerts', spec: {} },
        { key: 'ph-alerts', title: 'Public health alerts', spec: alertsSpec, tab: 'alerts' },
      ], p)}
    </DashboardShell>
  );
};

// ---- Clinician ----
export const ClinicianDashboard: React.FC<DashboardProps> = (p) => {
  const today = todayIso();
  const followUps: WidgetSpec = {
    module: 'outpatient_clinical',
    server: async (c) => {
      const pg = await createOutpatientApi(c).listFollowUps({ status: 'pending', limit: PAGE });
      const xs = pg.items.filter((f) => f.dueDate.slice(0, 10) <= today);
      return { ...listCount(xs, (f) => ({ id: f.id, label: f.patientName, detail: f.dueDate.slice(0, 10) })), more: !!pg.nextCursor };
    },
    offline: () => listCount(offlineDb.getFollowUps().filter((f) => f.status === 'pending' && f.dueDate.slice(0, 10) <= today),
      (f) => ({ id: f.id, label: f.patientName, detail: f.dueDate.slice(0, 10) })),
  };
  const referrals: WidgetSpec = {
    module: 'referrals',
    server: async (c) => listCount(await createReferralsApi(c).list({ workflowStatus: 'requested', limit: PAGE }),
      (r) => ({ id: r.id, label: r.recipientName ?? r.reason, detail: r.priority, tone: r.priority === 'routine' ? undefined : 'warn' })),
  };
  return (
    <DashboardShell title={dt(p.language, 'Clinician dashboard')} language={p.language} testId="dash-clinician">
      {render([
        { key: 'queue', title: 'My queue (triaged, waiting consult)', spec: queueSpec(true), tab: 'consult' },
        { key: 'critical', title: 'Critical results', spec: labSpec(critOpen, true), tab: 'lab' },
        { key: 'results', title: 'Results to review', spec: labSpec(toReview), tab: 'lab' },
        { key: 'orders', title: 'Pending prescription orders', spec: rxState(['ordered']), tab: 'ordering-desk' },
        { key: 'referrals', title: 'Referrals awaiting decision', spec: referrals, tab: 'consult' },
        { key: 'followups', title: 'Follow-ups due', spec: followUps, tab: 'followups' },
      ], p)}
    </DashboardShell>
  );
};

// ---- Pharmacist ----
/** Pharmacist widgets (also used by the pharmacy facility dashboard). */
export function pharmacistWidgets(): W[] {
  const low: WidgetSpec = {
    module: 'orders_medication',
    server: async (c) => pageCount(await createPharmacyStockApi(c).listStockLots({ lowOnly: true, limit: PAGE }),
      (l) => ({ id: l.id, label: l.name, detail: String(l.stockQuantity) }), 'warn'),
    offline: () => listCount(offlineDb.getInventory().filter((i) => i.stockQuantity <= i.minThreshold),
      (i) => ({ id: i.id, label: i.name, detail: String(i.stockQuantity) }), 'warn'),
  };
  const soon = (d: string | null | undefined) => { const n = daysUntil(d); return n !== null && n <= 90; };
  const expiring: WidgetSpec = {
    module: 'orders_medication',
    server: async (c) => {
      const pg = await createPharmacyStockApi(c).listStockLots({ limit: PAGE });
      const xs = pg.items.filter((l) => l.stockQuantity > 0 && soon(l.expiryDate));
      return { ...listCount(xs, (l) => ({ id: l.id, label: `${l.name} (${l.batchNumber})`, detail: l.expiryDate ?? '' }), 'warn'), more: !!pg.nextCursor };
    },
    offline: () => listCount(offlineDb.getInventory().filter((i) => i.stockQuantity > 0 && soon(i.expiryDate)),
      (i) => ({ id: i.id, label: `${i.name} (${i.batchNumber})`, detail: i.expiryDate }), 'warn'),
  };
  return [
    { key: 'verify', title: 'Prescriptions to verify', spec: rxState(['ordered']), tab: 'desk-pharmacy' },
    { key: 'dispense', title: 'Prescriptions to dispense', spec: rxState(['pharmacist_verified', 'partially_dispensed']), tab: 'desk-pharmacy' },
    { key: 'low', title: 'Low stock', spec: low, tab: 'pharmacy' },
    { key: 'expiring', title: 'Lots expiring within 90 days', spec: expiring, tab: 'pharmacy' },
  ];
}
export const PharmacistDashboard: React.FC<DashboardProps> = (p) => (
  <DashboardShell title={dt(p.language, 'Pharmacist dashboard')} language={p.language} testId="dash-pharmacist">
    {render(pharmacistWidgets(), p)}
  </DashboardShell>
);

// ---- Laboratory ----
/** Median hours from request to completion over completed orders; computed from recorded timestamps only. */
export function medianTatHours(xs: LabLike[]): WidgetValue {
  const hrs = xs.filter((o) => o.status === 'completed' && o.completedAt)
    .map((o) => (Date.parse(o.completedAt as string) - Date.parse(o.requestedAt)) / 3_600_000)
    .filter((h) => Number.isFinite(h) && h >= 0).sort((a, b) => a - b);
  if (!hrs.length) return { count: 0 };
  const m = hrs.length % 2 ? hrs[(hrs.length - 1) / 2] : (hrs[hrs.length / 2 - 1] + hrs[hrs.length / 2]) / 2;
  return { count: hrs.length, display: m.toFixed(1), sub: `n=${hrs.length}` };
}
/** Laboratory widgets (also used by the laboratory facility dashboard). */
export function labWidgets(): W[] {
  const tat: WidgetSpec = {
    module: 'diagnostics',
    server: async (c) => medianTatHours((await createDiagnosticsApi(c).listLabOrders({ status: 'completed', limit: PAGE })).items as LabLike[]),
    offline: () => medianTatHours(offlineDb.getLabOrders() as LabLike[]),
  };
  return [
    { key: 'critical', title: 'Critical results', spec: labSpec(critOpen, true), tab: 'desk-lab' },
    { key: 'collect', title: 'To collect', spec: labSpec((o) => o.status !== 'cancelled' && o.specimenStatus === 'pending_collection'), tab: 'desk-lab' },
    { key: 'run', title: 'To run', spec: labSpec((o) => o.status !== 'cancelled' && ['collected', 'received', 'processing'].includes(o.specimenStatus)), tab: 'desk-lab' },
    { key: 'validate', title: 'To validate / release', spec: labSpec(toReview), tab: 'lab' },
    { key: 'tat', title: 'Median turnaround (hours)', spec: tat, tab: 'lab' },
  ];
}
export const LabDashboard: React.FC<DashboardProps> = (p) => (
  <DashboardShell title={dt(p.language, 'Laboratory dashboard')} language={p.language} testId="dash-lab">
    {render(labWidgets(), p)}
  </DashboardShell>
);
