/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Landing dashboards of scoped facility types (pharmacy, imaging centre, laboratory):
 * tailored Quick-Action bars, radial gauges, Recharts analytics, subscription status, and live worklists.
 * Developed by Opes Health Systems
 */
import React from 'react';
import {
  AlertTriangle,
  Banknote,
  Clock,
  HandCoins,
  Microscope,
  Package,
  Pill,
  ScanLine,
  ScanSearch,
  ScrollText,
  ShieldAlert,
  TestTube2,
  ThermometerSnowflake,
  TrendingUp,
  UserPlus,
} from 'lucide-react';
import { offlineDb } from '../../db/offlineSqlEngine';
import { createDiagnosticsApi } from '../../api/diagnosticsApi';
import { useAuth } from '../../context/AuthContext';
import { Badge } from '../ui';
import { Panel } from '../ui/page';
import { StatGrid, StatTile } from '../ui/StatGrid';
import { DashboardShell, PAGE, listCount, isToday, daysUntil, xaf, type DashboardProps, type WidgetSpec } from './kit';
import {
  pharmacistWidgets,
  labWidgets,
  PharmacyAnalyticsRow,
  LabAnalyticsRow,
  render,
  type W,
} from './clinical';
import { takingsWidgets } from './business';
import { DistributionBarCard, QuickActionStrip, RadialGaugeCard, TrendChartCard } from './analytics';
import { facilityTypeLabel, normalizeFacilityType } from '../../platform/facilityTypes';
import { fcfa, planForFacilityType, trialLabel } from '../../platform/pricing';
import type { FacilityType, TenantHospital } from '../../types/index';

const L = (language: string | undefined, en: string, fr: string) => (language === 'fr' ? fr : en);

/** Balances 3-column desktop grids by spanning the final card cleanly when count is 3n+1 (full row) or 3n+2 (two columns). */
const spanTrailing = (ws: W[]): W[] => {
  const rem = ws.length % 3;
  if (rem === 1) {
    return ws.map((w, idx) => (idx === ws.length - 1 ? { ...w, className: 'md:col-span-2 xl:col-span-3' } : w));
  }
  if (rem === 2) {
    return ws.map((w, idx) => (idx === ws.length - 1 ? { ...w, className: 'xl:col-span-2' } : w));
  }
  return ws;
};

/** The facility's own subscription: its tenant record when one matches the signed-in facility, else the plan for its type. */
export const FacilitySubscriptionPanel: React.FC<{ language?: string; facilityType: FacilityType }> = ({
  language,
  facilityType,
}) => {
  let facilityName = '';
  try {
    facilityName = useAuth().currentUser?.facilityName ?? '';
  } catch {
    facilityName = '';
  }
  let tenant: TenantHospital | undefined;
  try {
    tenant = facilityName ? offlineDb.getTenantHospitals().find((t) => t.name === facilityName) : undefined;
  } catch {
    tenant = undefined;
  }
  const plan = planForFacilityType(facilityType);
  const trial = tenant ? trialLabel(tenant, language) : null;
  const fr = language === 'fr';
  return (
    <Panel
      title={L(language, 'Facility Subscription', 'Abonnement de l’établissement')}
      data-testid="facility-subscription"
      className="md:col-span-2 xl:col-span-3"
    >
      <dl className="grid grid-cols-1 sm:grid-cols-3 gap-3 text-sm">
        <div>
          <dt className="text-xs text-slate-500">{L(language, 'Plan', 'Formule')}</dt>
          <dd className="text-slate-900 font-semibold mt-0.5">
            {tenant?.subscriptionPlan || (fr ? plan.nameFr : plan.name)}
          </dd>
        </div>
        <div>
          <dt className="text-xs text-slate-500">{L(language, 'Monthly Fee', 'Tarif mensuel')}</dt>
          <dd className="text-slate-900 font-semibold tabular-nums mt-0.5">
            {fcfa(tenant?.monthlyFeeXaf ?? plan.monthlyFeeXaf)} {L(language, '/ month', '/ mois')}
          </dd>
        </div>
        <div>
          <dt className="text-xs text-slate-500">{L(language, 'Status', 'Statut')}</dt>
          <dd className="mt-0.5">
            {tenant ? (
              trial ? (
                <Badge tone="info">{trial}</Badge>
              ) : (
                <Badge tone={tenant.subscriptionStatus === 'active' ? 'ok' : 'warn'}>{tenant.subscriptionStatus}</Badge>
              )
            ) : (
              <span className="text-slate-500">{L(language, 'Not available yet', 'Pas encore disponible')}</span>
            )}
          </dd>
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
    return {
      ...listCount(xs, (s) => ({ id: s.id, label: s.bodyPart, detail: s.status })),
      more: !!pg.nextCursor,
    };
  },
  offline: () =>
    listCount(
      offlineDb.getRadiologyStudies().filter(pick),
      (s) => ({ id: s.id, label: `${s.type} · ${s.bodyPart}`, detail: s.status }),
    ),
});

export function imagingWidgets(): W[] {
  return [
    { key: 'to-perform', title: 'Studies to perform', spec: radiology((s) => s.status === 'ordered'), tab: 'desk-imaging', icon: ScanLine },
    { key: 'to-report', title: 'Studies to report', spec: radiology((s) => s.status === 'performed'), tab: 'radiology', icon: ScanSearch },
    { key: 'ordered-today', title: 'Studies ordered today', spec: radiology((s) => isToday(s.orderedAt)), tab: 'radiology', icon: TrendingUp },
  ];
}

function ImagingAnalyticsRow({ language, onNavigate }: { language?: string; onNavigate?: (tab: string) => void }) {
  const studies = offlineDb.getRadiologyStudies();
  const total = studies.length;
  const reported = studies.filter((s) => s.status === 'completed' || s.status === 'interpreted').length;
  const performed = studies.filter((s) => s.status === 'performed').length;
  const ordered = studies.filter((s) => s.status === 'ordered').length;
  const reportPct = total > 0 ? Math.round((reported / total) * 100) : 100;

  const modalities = ['X-Ray', 'Ultrasound', 'CT', 'MRI'];
  const modalityTrend = modalities.map((m) => ({
    label: m,
    primary: studies.filter((s) => s.type.toLowerCase().includes(m.toLowerCase().replace('-', '')) || s.type.toLowerCase().includes(m.toLowerCase())).length,
  }));

  return (
    <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
      <div className="lg:col-span-4">
        <RadialGaugeCard
          title={L(language, 'Reporting Completion', 'Taux d’interprétation')}
          subtitle={L(language, 'Finalised radiology reports', 'Comptes-rendus validés')}
          valuePct={reportPct}
          caption={L(language, `${reported} of ${total} studies reported`, `${reported} sur ${total} interprétés`)}
          tone={reportPct < 60 ? 'warn' : 'ok'}
          icon={ScanSearch}
          language={language}
          onClick={() => onNavigate?.('radiology')}
        />
      </div>
      <div className="lg:col-span-4">
        <DistributionBarCard
          title={L(language, 'Study Workflow Queue', 'File d’imagerie')}
          subtitle={L(language, 'Active imaging pipeline', 'Étapes des examens')}
          icon={ScanLine}
          segments={[
            { label: L(language, 'Ordered / waiting', 'Prescrits'), count: ordered, tone: 'warn' },
            { label: L(language, 'Performed (to report)', 'Réalisés (à interpréter)'), count: performed, tone: 'blue' },
            { label: L(language, 'Reported / verified', 'Interprétés'), count: reported, tone: 'ok' },
          ]}
        />
      </div>
      <div className="lg:col-span-4">
        <TrendChartCard
          title={L(language, 'Volume by Modality', 'Volume par modalité')}
          subtitle={L(language, 'Active diagnostic studies', 'Examens enregistrés')}
          data={modalityTrend}
          variant="bar"
          primaryName={L(language, 'Studies', 'Examens')}
          icon={TrendingUp}
        />
      </div>
    </div>
  );
}

/** Pharmacy owner / admin: KPI strip, FEFO gauge, stock risk, dispensing queue, takings today. */
export const PharmacyAdminDashboard: React.FC<DashboardProps> = (p) => {
  const inv = offlineDb.getInventory();
  const lowCount = inv.filter((i) => i.stockQuantity <= i.minThreshold).length;
  const expiringCount = inv.filter((i) => {
    const d = daysUntil(i.expiryDate);
    return i.stockQuantity > 0 && d !== null && d <= 90;
  }).length;
  const rxCount = offlineDb
    .getEncounters()
    .reduce((acc, e) => acc + (e.prescriptions || []).filter((rx) => !rx.quantityDispensed).length, 0);
  const todaySales = offlineDb
    .getPayments()
    .filter((pay) => isToday(pay.timestamp))
    .reduce((s, pay) => s + pay.amount, 0);

  return (
    <DashboardShell
      title={`${facilityTypeLabel(normalizeFacilityType('pharmacy'), p.language)} — ${L(p.language, 'command dashboard', 'tableau de bord')}`}
      subtitle={L(p.language, 'FEFO inventory health, prescription dispensing, and daily pharmacy sales.', 'Santé FEFO, dispensation d’ordonnances et ventes du jour.')}
      badge={L(p.language, 'Pharmacy', 'Pharmacie')}
      language={p.language}
      testId="dash-pharmacy"
      kpiBar={
        <StatGrid className="xl:grid-cols-4">
          <StatTile
            testId="kpi-fac-pharm-rx"
            label={L(p.language, 'Prescriptions to verify', 'Ordonnances à vérifier')}
            value={rxCount}
            hint={L(p.language, 'Dispensing worklist', 'File de dispensation')}
            icon={ScrollText}
            tone={rxCount > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('desk-pharmacy')}
          />
          <StatTile
            testId="kpi-fac-pharm-low"
            label={L(p.language, 'Low / out of stock', 'Stock bas / rupture')}
            value={lowCount}
            hint={L(p.language, `${inv.length} active stock lots`, `${inv.length} lots suivis`)}
            icon={Package}
            tone={lowCount > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('pharmacy')}
          />
          <StatTile
            testId="kpi-fac-pharm-exp"
            label={L(p.language, 'Expiring ≤ 90 days', 'Expiration ≤ 90 j')}
            value={expiringCount}
            hint={L(p.language, 'FEFO priority rotation', 'Rotation FEFO prioritaire')}
            icon={Clock}
            tone={expiringCount > 0 ? 'warn' : 'info'}
            onClick={() => p.onNavigate?.('pharmacy')}
          />
          <StatTile
            testId="kpi-fac-pharm-sales"
            label={L(p.language, 'Payments today (XAF)', 'Recettes du jour (XAF)')}
            value={xaf(todaySales)}
            hint={L(p.language, 'Front-desk POS & billing', 'Caisse et facturation')}
            icon={Banknote}
            tone="ok"
            onClick={() => p.onNavigate?.('billing')}
          />
        </StatGrid>
      }
      quickActions={
        <QuickActionStrip
          onNavigate={p.onNavigate}
          actions={[
            { id: 'qa-disp', label: L(p.language, 'Dispense Prescription', 'Dispenser'), tab: 'desk-pharmacy', icon: Pill, primary: true },
            { id: 'qa-lot', label: L(p.language, 'Stock & FEFO Lots', 'Stock et lots FEFO'), tab: 'pharmacy', icon: Package },
            { id: 'qa-ord', label: L(p.language, 'Medication Orders', 'Ordonnances'), tab: 'ordering-desk', icon: ScrollText },
            { id: 'qa-cash', label: L(p.language, 'POS / Cashier', 'Caisse'), tab: 'desk-cashier', icon: HandCoins },
            { id: 'qa-pat', label: L(p.language, 'Register Customer', 'Nouveau patient'), tab: 'directory', icon: UserPlus },
            { id: 'qa-audit', label: L(p.language, 'Access Audit Log', 'Audit des accès'), tab: 'access-audit-log', icon: ShieldAlert },
          ]}
        />
      }
      analytics={<PharmacyAnalyticsRow language={p.language} onNavigate={p.onNavigate} />}
    >
      <FacilitySubscriptionPanel language={p.language} facilityType="pharmacy" />
      {render(spanTrailing([...pharmacistWidgets(), ...takingsWidgets(p.language)]), p)}
    </DashboardShell>
  );
};

/** Imaging centre admin: KPI strip, reporting gauge, modality breakdown, worklists, takings today. */
export const ImagingAdminDashboard: React.FC<DashboardProps> = (p) => {
  const studies = offlineDb.getRadiologyStudies();
  const toPerform = studies.filter((s) => s.status === 'ordered').length;
  const toReport = studies.filter((s) => s.status === 'performed').length;
  const reported = studies.filter((s) => s.status === 'completed' || s.status === 'interpreted').length;
  const reportPct = studies.length > 0 ? Math.round((reported / studies.length) * 100) : 100;
  const todaySales = offlineDb
    .getPayments()
    .filter((pay) => isToday(pay.timestamp))
    .reduce((s, pay) => s + pay.amount, 0);

  return (
    <DashboardShell
      title={`${facilityTypeLabel(normalizeFacilityType('imaging_centre'), p.language)} — ${L(p.language, 'command dashboard', 'tableau de bord')}`}
      subtitle={L(p.language, 'Modality throughput, radiologist reporting queue, and daily takings.', 'Flux d’imagerie, interprétations et recettes du jour.')}
      badge={L(p.language, 'Imaging Centre', 'Centre d’imagerie')}
      language={p.language}
      testId="dash-imaging"
      kpiBar={
        <StatGrid className="xl:grid-cols-4">
          <StatTile
            testId="kpi-fac-img-perform"
            label={L(p.language, 'Studies to perform', 'Examens à réaliser')}
            value={toPerform}
            hint={L(p.language, 'Acquisition worklist', 'File d’acquisition')}
            icon={ScanLine}
            tone={toPerform > 4 ? 'warn' : 'info'}
            onClick={() => p.onNavigate?.('desk-imaging')}
          />
          <StatTile
            testId="kpi-fac-img-report"
            label={L(p.language, 'Awaiting report', 'À interpréter')}
            value={toReport}
            hint={L(p.language, 'Radiologist reading queue', 'File radiologue')}
            icon={ScanSearch}
            tone={toReport > 3 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('radiology')}
          />
          <StatTile
            testId="kpi-fac-img-rate"
            label={L(p.language, 'Reporting completion', 'Taux d’interprétation')}
            value={`${reportPct}%`}
            hint={L(p.language, `${reported} of ${studies.length} finalized`, `${reported} sur ${studies.length} validés`)}
            icon={TrendingUp}
            tone={reportPct < 60 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('radiology')}
          />
          <StatTile
            testId="kpi-fac-img-sales"
            label={L(p.language, 'Payments today (XAF)', 'Recettes du jour (XAF)')}
            value={xaf(todaySales)}
            hint={L(p.language, 'Daily imaging takings', 'Recettes imagerie')}
            icon={Banknote}
            tone="ok"
            onClick={() => p.onNavigate?.('billing')}
          />
        </StatGrid>
      }
      quickActions={
        <QuickActionStrip
          onNavigate={p.onNavigate}
          actions={[
            { id: 'qa-rad', label: L(p.language, 'Radiology Worklist', 'Liste de radiologie'), tab: 'radiology', icon: ScanSearch, primary: true },
            { id: 'qa-desk', label: L(p.language, 'Imaging Desk', 'Bureau imagerie'), tab: 'desk-imaging', icon: ScanLine },
            { id: 'qa-cash', label: L(p.language, 'Cashier & Billing', 'Caisse et facturation'), tab: 'billing', icon: Banknote },
            { id: 'qa-pat', label: L(p.language, 'Patient Lookup', 'Patients'), tab: 'directory', icon: UserPlus },
            { id: 'qa-audit', label: L(p.language, 'Access Audit Log', 'Audit des accès'), tab: 'access-audit-log', icon: ShieldAlert },
          ]}
        />
      }
      analytics={<ImagingAnalyticsRow language={p.language} onNavigate={p.onNavigate} />}
    >
      <FacilitySubscriptionPanel language={p.language} facilityType="imaging_centre" />
      {render([...imagingWidgets(), ...takingsWidgets(p.language)], p)}
    </DashboardShell>
  );
};

/** Laboratory admin: KPI strip, TAT & completion gauge, specimen pipeline, worklists, takings today. */
export const LaboratoryAdminDashboard: React.FC<DashboardProps> = (p) => {
  const orders = offlineDb.getLabOrders();
  const criticalCount = orders.filter(
    (o) => o.status !== 'cancelled' && !o.verifiedBy && (o.results ?? []).some((r) => r.flag === 'critical'),
  ).length;
  const toCollect = orders.filter((o) => o.status !== 'cancelled' && o.specimenStatus === 'pending_collection').length;
  const toVerify = orders.filter((o) => o.status === 'completed' && !o.verifiedBy).length;
  const todaySales = offlineDb
    .getPayments()
    .filter((pay) => isToday(pay.timestamp))
    .reduce((s, pay) => s + pay.amount, 0);

  return (
    <DashboardShell
      title={`${facilityTypeLabel(normalizeFacilityType('laboratory'), p.language)} — ${L(p.language, 'command dashboard', 'tableau de bord')}`}
      subtitle={L(p.language, 'Specimen pipeline, critical escalations, turnaround SLA, and daily takings.', 'Pipeline prélèvements, résultats critiques, délais et recettes.')}
      badge={L(p.language, 'Laboratory', 'Laboratoire')}
      language={p.language}
      testId="dash-laboratory"
      kpiBar={
        <StatGrid className="xl:grid-cols-4">
          <StatTile
            testId="kpi-fac-lab-crit"
            label={L(p.language, 'Critical alerts', 'Résultats critiques')}
            value={criticalCount}
            hint={L(p.language, 'Immediate clinician callout', 'Escalade clinique')}
            icon={AlertTriangle}
            tone={criticalCount > 0 ? 'danger' : 'ok'}
            onClick={() => p.onNavigate?.('desk-lab')}
          />
          <StatTile
            testId="kpi-fac-lab-collect"
            label={L(p.language, 'Pending collection', 'À prélever')}
            value={toCollect}
            hint={L(p.language, `${orders.length} active lab orders`, `${orders.length} analyses actives`)}
            icon={TestTube2}
            tone={toCollect > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('desk-lab')}
          />
          <StatTile
            testId="kpi-fac-lab-verify"
            label={L(p.language, 'Awaiting validation', 'À valider / libérer')}
            value={toVerify}
            hint={L(p.language, 'Biologist release queue', 'Validation biologiste')}
            icon={Microscope}
            tone={toVerify > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('lab')}
          />
          <StatTile
            testId="kpi-fac-lab-sales"
            label={L(p.language, 'Payments today (XAF)', 'Recettes du jour (XAF)')}
            value={xaf(todaySales)}
            hint={L(p.language, 'Daily lab collections', 'Encaissements labo')}
            icon={Banknote}
            tone="ok"
            onClick={() => p.onNavigate?.('billing')}
          />
        </StatGrid>
      }
      quickActions={
        <QuickActionStrip
          onNavigate={p.onNavigate}
          actions={[
            { id: 'qa-desk', label: L(p.language, 'Specimen Worklist', 'Liste prélèvements'), tab: 'desk-lab', icon: Microscope, primary: true },
            { id: 'qa-lab', label: L(p.language, 'Results & Validation', 'Résultats et validation'), tab: 'lab', icon: TestTube2 },
            { id: 'qa-bill', label: L(p.language, 'Cashier & Billing', 'Facturation'), tab: 'billing', icon: Banknote },
            { id: 'qa-pat', label: L(p.language, 'Register Patient', 'Nouveau patient'), tab: 'directory', icon: UserPlus },
            { id: 'qa-audit', label: L(p.language, 'Access Audit Log', 'Audit des accès'), tab: 'access-audit-log', icon: ShieldAlert },
          ]}
        />
      }
      analytics={<LabAnalyticsRow language={p.language} onNavigate={p.onNavigate} />}
    >
      <FacilitySubscriptionPanel language={p.language} facilityType="laboratory" />
      {render(spanTrailing([...labWidgets(), ...takingsWidgets(p.language)]), p)}
    </DashboardShell>
  );
};
