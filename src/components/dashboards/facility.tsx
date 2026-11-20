/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Landing dashboards of the facility types that are not hospitals (src/platform/facilityTypes.ts): pharmacy, imaging centre and
 * laboratory. Each reuses the role dashboards' widgets (same data sources: server when api.<module> is ON, offline otherwise, "Not
 * available yet" when there is none) and shows the facility's own subscription (plan, price, free trial days left).
 * Developed by Opes Health Systems
 */
import React from 'react';
import { offlineDb } from '../../db/offlineSqlEngine';
import { createDiagnosticsApi } from '../../api/diagnosticsApi';
import { useAuth } from '../../context/AuthContext';
import { Badge } from '../ui';
import { Panel } from '../ui/page';
import { DashboardShell, PAGE, listCount, isToday, type DashboardProps, type WidgetSpec } from './kit';
import { pharmacistWidgets, labWidgets, render, type W } from './clinical';
import { takingsWidgets } from './business';
import { facilityTypeLabel, normalizeFacilityType } from '../../platform/facilityTypes';
import { fcfa, planForFacilityType, trialLabel } from '../../platform/pricing';
import type { FacilityType, TenantHospital } from '../../types/index';

const L = (language: string | undefined, en: string, fr: string) => (language === 'fr' ? fr : en);

/** The facility's own subscription: its tenant record when one matches the signed-in facility, else the plan for its type. */
export const FacilitySubscriptionPanel: React.FC<{ language?: string; facilityType: FacilityType }> = ({ language, facilityType }) => {
  let facilityName = '';
  try { facilityName = useAuth().currentUser?.facilityName ?? ''; } catch { facilityName = ''; /* outside the auth provider (tests) */ }
  let tenant: TenantHospital | undefined;
  try { tenant = facilityName ? offlineDb.getTenantHospitals().find((t) => t.name === facilityName) : undefined; } catch { tenant = undefined; }
  const plan = planForFacilityType(facilityType);
  const trial = tenant ? trialLabel(tenant, language) : null;
  const fr = language === 'fr';
  return (
    <Panel title={L(language, 'Subscription', 'Abonnement')} data-testid="facility-subscription" className="md:col-span-2 xl:col-span-3">
      <dl className="grid grid-cols-1 sm:grid-cols-3 gap-3 text-sm">
        <div><dt className="text-slate-500">{L(language, 'Plan', 'Formule')}</dt><dd className="text-slate-900 font-medium">{tenant?.subscriptionPlan || (fr ? plan.nameFr : plan.name)}</dd></div>
        <div><dt className="text-slate-500">{L(language, 'Price', 'Prix')}</dt><dd className="text-slate-900 tabular-nums">{fcfa(tenant?.monthlyFeeXaf ?? plan.monthlyFeeXaf)} {L(language, 'per month', 'par mois')}</dd></div>
        <div>
          <dt className="text-slate-500">{L(language, 'Status', 'Statut')}</dt>
          <dd>{tenant ? (trial ? <Badge tone="info">{trial}</Badge> : <Badge tone={tenant.subscriptionStatus === 'active' ? 'ok' : 'warn'}>{tenant.subscriptionStatus}</Badge>)
            : <span className="text-slate-500">{L(language, 'Not available yet', 'Pas encore disponible')}</span>}</dd>
        </div>
      </dl>
    </Panel>
  );
};

const radiology = (pick: (s: { status: string; orderedAt?: string | null }) => boolean): WidgetSpec => ({
  module: 'diagnostics',
  server: async (c) => {
    const pg = await createDiagnosticsApi(c).listRadiologyStudies({ limit: PAGE });
    const xs = pg.items.filter(pick);
    return { ...listCount(xs, (s) => ({ id: s.id, label: s.bodyPart, detail: s.status })), more: !!pg.nextCursor };
  },
  offline: () => listCount(offlineDb.getRadiologyStudies().filter(pick), (s) => ({ id: s.id, label: `${s.type} · ${s.bodyPart}`, detail: s.status })),
});

export function imagingWidgets(): W[] {
  return [
    { key: 'to-perform', title: 'Studies to perform', spec: radiology((s) => s.status === 'ordered'), tab: 'desk-imaging' },
    { key: 'to-report', title: 'Studies to report', spec: radiology((s) => s.status === 'performed'), tab: 'radiology' },
    { key: 'ordered-today', title: 'Studies ordered today', spec: radiology((s) => isToday(s.orderedAt)), tab: 'radiology' },
  ];
}

const Shell: React.FC<DashboardProps & { type: FacilityType; testId: string; widgets: W[] }> = ({ type, testId, widgets, ...p }) => (
  <DashboardShell title={`${facilityTypeLabel(normalizeFacilityType(type), p.language)} — ${L(p.language, 'dashboard', 'tableau de bord')}`} language={p.language} testId={testId}>
    <FacilitySubscriptionPanel language={p.language} facilityType={type} />
    {render([...widgets, ...takingsWidgets(p.language)], p)}
  </DashboardShell>
);

/** Pharmacy owner / admin: prescriptions waiting, stock alerts, expiring lots, takings today. */
export const PharmacyAdminDashboard: React.FC<DashboardProps> = (p) => <Shell {...p} type="pharmacy" testId="dash-pharmacy" widgets={pharmacistWidgets()} />;
/** Imaging centre admin: studies to perform / report, takings today. */
export const ImagingAdminDashboard: React.FC<DashboardProps> = (p) => <Shell {...p} type="imaging_centre" testId="dash-imaging" widgets={imagingWidgets()} />;
/** Laboratory admin: samples to collect / run / validate, critical results, turnaround, takings today. */
export const LaboratoryAdminDashboard: React.FC<DashboardProps> = (p) => <Shell {...p} type="laboratory" testId="dash-laboratory" widgets={labWidgets()} />;

