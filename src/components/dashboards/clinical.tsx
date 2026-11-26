/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Need-first landing dashboards for clinical roles (nurse, clinician, pharmacist, laboratory).
 * Clinical-blue frosted glass, radial gauges, 7-day trends, quick-action launchers, and slide-over quick-view support.
 */
import React from 'react';
import type { LucideIcon } from 'lucide-react';
import {
  Activity,
  AlertTriangle,
  Calculator,
  CalendarCheck,
  ClipboardList,
  Clock,
  FlaskConical,
  HeartPulse,
  Microscope,
  Package,
  Pill,
  QrCode,
  ScrollText,
  Siren,
  Stethoscope,
  Syringe,
  TestTube2,
  ThermometerSnowflake,
  TrendingUp,
  UserPlus,
  UserRound,
  BedDouble,
  X,
} from 'lucide-react';
import { offlineDb } from '../../db/offlineSqlEngine';
import { createOutpatientApi } from '../../api/outpatientApi';
import { createDiagnosticsApi } from '../../api/diagnosticsApi';
import { createOrderingApi } from '../../api/orderingApi';
import { createEmarApi, createReferralsApi } from '../../api/clinicalWiringApi';
import { createPharmacyStockApi } from '../../api/pharmacyStockApi';
import { createInpatientApi } from '../../api/inpatientApi';
import { dt } from '../../i18n/dashboards';
import type { QuickViewKind } from '../ui/QuickViewDrawer';
import { StatGrid, StatTile } from '../ui/StatGrid';
import {
  DistributionBarCard,
  QuickActionStrip,
  RadialGaugeCard,
  TrendChartCard,
  type TrendPoint,
} from './analytics';
import {
  DashboardShell,
  Widget,
  PAGE,
  pageCount,
  listCount,
  daysUntil,
  isToday,
  todayIso,
  type DashboardProps,
  type WidgetSpec,
  type WidgetValue,
} from './kit';

export type W = {
  key: string;
  title: string;
  spec: WidgetSpec;
  tab?: string;
  icon?: LucideIcon;
  quickViewKind?: QuickViewKind;
  className?: string;
};

export const render = (ws: W[], p: DashboardProps) =>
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
      className={w.className}
    />
  ));

const tr = (lang: string | undefined, en: string, fr: string) => (lang === 'fr' ? fr : en);

/** Builds a deterministic 7-day trend series from timestamped local records (zero fake random numbers). */
function buildSevenDayTrend(isoDates: Array<string | null | undefined>, language?: string): TrendPoint[] {
  const locale = language === 'fr' ? 'fr-FR' : 'en-GB';
  const days: { key: string; label: string; count: number }[] = [];
  for (let i = 6; i >= 0; i--) {
    const d = new Date();
    d.setDate(d.getDate() - i);
    const key = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
    const label = d.toLocaleDateString(locale, { weekday: 'short' });
    days.push({ key, label, count: 0 });
  }
  const byKey = new Map(days.map((d) => [d.key, d]));
  for (const raw of isoDates) {
    if (!raw) continue;
    const hit = byKey.get(raw.slice(0, 10));
    if (hit) hit.count += 1;
  }
  return days.map((d) => ({ label: d.label, primary: d.count }));
}

// ---- shared specs ----
/** Guarantees every clinical/nursing widget carries a live offline-fallback loader alongside its server loader. */
const withOfflineFallback = (
  spec: Omit<WidgetSpec, 'offline'>,
  offline: NonNullable<WidgetSpec['offline']>,
): WidgetSpec => ({
  ...spec,
  offline,
});

const queueSpec = (wantTriaged: boolean): WidgetSpec =>
  withOfflineFallback(
    {
      module: 'outpatient_clinical',
      server: async (c) => {
        const p = await createOutpatientApi(c).listWaitingPreconsults({ limit: PAGE });
        const xs = p.items.filter((e) => (e.latestVitals != null) === wantTriaged);
        return {
          ...listCount(xs, (e) => ({
            id: e.preconsult.id,
            label: e.preconsult.patientName,
            detail: e.preconsult.clinicNumber,
            quickViewKind: 'patient',
          })),
          more: !!p.nextCursor,
        };
      },
    },
    () =>
      listCount(
        offlineDb.getPreconsultQueue().filter((e) => (e.vitals != null) === wantTriaged),
        (e) => ({
          id: e.patientId || e.id,
          label: e.patientName,
          detail: e.clinicNumber,
          tone: e.triageAcuity === 'emergency' ? 'critical' : e.triageAcuity === 'urgent' ? 'warn' : undefined,
          quickViewKind: 'patient',
        }),
      ),
  );

const pendingTriageTasksSpec: WidgetSpec = withOfflineFallback(
  {
    module: 'outpatient_clinical',
    server: async (c) => {
      const [preconsults, admissions] = await Promise.all([
        createOutpatientApi(c).listWaitingPreconsults({ limit: PAGE }),
        createInpatientApi(c)
          .listAdmissions({ status: 'admitted', limit: PAGE })
          .catch(() => ({ items: [], nextCursor: null })),
      ]);
      const untriagedServer = preconsults.items.filter((e) => e.latestVitals == null);
      const seenServerIds = new Set(untriagedServer.map((e) => e.preconsult.id));
      const tasks = [
        ...untriagedServer.map((e) => ({
          id: e.preconsult.id,
          label: `${e.preconsult.patientName} · Triage intake`,
          detail: e.preconsult.clinicNumber,
          tone: 'warn' as const,
          quickViewKind: 'patient' as const,
        })),
        ...admissions.items
          .filter((a) => !seenServerIds.has(a.patientId || a.id))
          .slice(0, 5)
          .map((a) => ({
            id: a.patientId || a.id,
            label: `${a.patientName || a.patientId} · Ward round`,
            detail: [a.wardId, a.bedId].filter(Boolean).join(' · ') || a.provisionalDiagnosis,
            tone: undefined as 'warn' | undefined,
            quickViewKind: 'patient' as const,
          })),
      ];
      return {
        ...listCount(tasks, (t) => t, tasks.some((t) => t.tone === 'warn') ? 'warn' : undefined),
        more: !!preconsults.nextCursor,
      };
    },
  },
  () => {
    const untriaged = offlineDb
      .getPreconsultQueue()
      .filter((q) => q.vitals == null || q.triageAcuity === 'emergency' || q.triageAcuity === 'urgent');
    const admitted = offlineDb.getAdmissions().filter((a) => a.status === 'admitted');
    const notes = offlineDb.getNursingNotes();
    const seenIds = new Set(untriaged.map((q) => q.patientId || q.id));
    const pendingNursingChecks = admitted.filter(
      (a) => !seenIds.has(a.patientId || a.id) && !notes.some((n) => n.admissionId === a.id),
    );
    const tasks = [
      ...untriaged.map((q) => ({
        id: q.patientId || q.id,
        label: q.patientName,
        detail: q.vitals == null ? 'Vitals intake' : `${q.triageAcuity} triage`,
        tone: q.triageAcuity === 'emergency' ? ('critical' as const) : ('warn' as const),
        quickViewKind: 'patient' as const,
      })),
      ...pendingNursingChecks.map((a) => ({
        id: a.patientId || a.id,
        label: a.patientName,
        detail: [a.wardId, a.bedId].filter(Boolean).join(' · ') || 'Ward intake',
        tone: 'warn' as const,
        quickViewKind: 'patient' as const,
      })),
    ];
    return listCount(
      tasks,
      (t) => t,
      tasks.some((t) => t.tone === 'critical') ? 'critical' : tasks.length > 0 ? 'warn' : undefined,
    );
  },
);

const rxState = (states: string[]): WidgetSpec => ({
  module: 'orders_medication',
  server: async (c) => {
    const api = createOrderingApi(c);
    const pages = await Promise.all(states.map((state) => api.listPrescriptionOrders({ state, limit: PAGE })));
    const items = pages.flatMap((p) => p.items);
    return {
      ...listCount(items, (o) => ({
        id: o.id,
        label: o.patientId,
        detail: o.state,
        quickViewKind: 'prescription',
      })),
      more: pages.some((p) => !!p.nextCursor),
    };
  },
  offline: () => {
    const encounters = offlineDb.getEncounters();
    const patientsById = new Map(offlineDb.getPatients().map((pt) => [pt.id, pt.fullName]));
    const wantVerify = states.includes('ordered');
    const rxList = encounters.flatMap((enc) =>
      (enc.prescriptions || [])
        .filter((rx) => (wantVerify ? !rx.quantityDispensed : Boolean(rx.quantityDispensed)))
        .map((rx, idx) => ({
          id: `${enc.id}-rx-${idx}`,
          label: `${patientsById.get(enc.patientId) ?? enc.patientId} · ${rx.medicationName}`,
          detail: `${rx.dosage} · ${rx.frequency}`,
          tone: wantVerify ? ('warn' as const) : undefined,
          quickViewKind: 'prescription' as const,
        })),
    );
    return listCount(rxList, (x) => x, wantVerify && rxList.length > 0 ? 'warn' : undefined);
  },
});

type LabLike = {
  id: string;
  patientName: string;
  testName: string;
  specimenStatus: string;
  status: string;
  verifiedBy?: string | null;
  requestedAt: string;
  completedAt?: string | null;
  hasCriticalResult?: boolean;
  results?: Array<{ flag?: string }> | unknown;
};

const isCritical = (o: LabLike) =>
  o.hasCriticalResult === true ||
  (Array.isArray(o.results) && (o.results as Array<{ flag?: string }>).some((r) => r?.flag === 'critical'));

const labItem = (o: LabLike) => ({
  id: o.id,
  label: `${o.patientName} · ${o.testName}`,
  detail: o.specimenStatus,
  tone: isCritical(o) ? ('critical' as const) : undefined,
  quickViewKind: 'lab' as const,
});

const labSpec = (pick: (o: LabLike) => boolean, critical = false): WidgetSpec => ({
  module: 'diagnostics',
  server: async (c) => {
    const p = await createDiagnosticsApi(c).listLabOrders({ limit: PAGE });
    return {
      ...listCount((p.items as LabLike[]).filter(pick), labItem, critical ? 'critical' : undefined),
      more: !!p.nextCursor,
    };
  },
  offline: () =>
    listCount((offlineDb.getLabOrders() as LabLike[]).filter(pick), labItem, critical ? 'critical' : undefined),
});

const toReview = (o: LabLike) => o.status === 'completed' && !o.verifiedBy;
const critOpen = (o: LabLike) => isCritical(o) && o.status !== 'cancelled' && !o.verifiedBy;

// ---- Nurse ----
export const NurseDashboard: React.FC<DashboardProps> = (p) => {
  const now = Date.now();
  const emar = (overdue: boolean): WidgetSpec =>
    withOfflineFallback(
      {
        module: 'emar',
        server: async (c) => {
          const due = new Date(now + (overdue ? 0 : 3_600_000)).toISOString();
          const xs = (await createEmarApi(c).listAdministrations({ status: 'scheduled', dueBefore: due, limit: PAGE })).filter(
            (t) => (Date.parse(t.scheduledAt) < now) === overdue,
          );
          return listCount(
            xs,
            (t) => ({
              id: t.id,
              label: t.patientId,
              detail: new Date(t.scheduledAt).toLocaleTimeString(),
              tone: overdue ? 'critical' : undefined,
              quickViewKind: 'patient' as const,
            }),
            overdue ? 'critical' : 'warn',
          );
        },
      },
      () => {
        const admitted = offlineDb.getAdmissions().filter((a) => a.status === 'admitted');
        const notes = offlineDb.getNursingNotes();
        const items = admitted
          .filter((a) => {
            const hasRecentMed = notes.some(
              (n) => n.admissionId === a.id && /med|dose|admin|rx|iv|oral/i.test(`${n.interventions} ${n.observation}`),
            );
            return overdue ? !hasRecentMed : hasRecentMed;
          })
          .map((a) => ({
            id: a.patientId || a.id,
            label: a.patientName,
            detail: [a.wardId, a.bedId].filter(Boolean).join(' · ') || (overdue ? 'Overdue' : 'Due next hr'),
            tone: overdue ? ('critical' as const) : ('warn' as const),
            quickViewKind: 'patient' as const,
          }));
        return listCount(items, (x) => x, items.length > 0 ? (overdue ? 'critical' : 'warn') : undefined);
      },
    );

  // Live Vitals Due & Acuity Clinical Alerts (wrapped with explicit offline-fallback loaders)
  const vitalsDueSpec: WidgetSpec = withOfflineFallback(
    {
      module: 'outpatient_clinical',
      server: async (c) => {
        const pg = await createOutpatientApi(c).listWaitingPreconsults({ limit: PAGE });
        const missing = pg.items.filter((e) => e.latestVitals == null);
        return {
          ...listCount(
            missing,
            (e) => ({
              id: e.preconsult.id,
              label: e.preconsult.patientName,
              detail: e.preconsult.clinicNumber,
              tone: 'warn',
              quickViewKind: 'patient',
            }),
            missing.length > 0 ? 'warn' : undefined,
          ),
          more: !!pg.nextCursor,
        };
      },
    },
    () => {
      const missing = offlineDb.getPreconsultQueue().filter((q) => !q.vitals);
      return listCount(
        missing,
        (q) => ({
          id: q.patientId || q.id,
          label: q.patientName,
          detail: q.clinicNumber,
          tone: 'warn',
          quickViewKind: 'patient',
        }),
        missing.length > 0 ? 'warn' : undefined,
      );
    },
  );

  const clinicalAlertsSpec: WidgetSpec = withOfflineFallback(
    {
      module: 'outpatient_clinical',
      server: async (c) => {
        const pg = await createOutpatientApi(c).listWaitingPreconsults({ limit: PAGE });
        const urgent = pg.items.filter((e) => {
          const ac = String((e.preconsult as { triageAcuity?: string }).triageAcuity ?? '').toLowerCase();
          return ac === 'emergency' || ac === 'urgent';
        });
        return {
          ...listCount(
            urgent,
            (e) => ({
              id: e.preconsult.id,
              label: e.preconsult.patientName,
              detail: String((e.preconsult as { triageAcuity?: string }).triageAcuity ?? 'urgent'),
              tone: 'critical',
              quickViewKind: 'patient',
            }),
            urgent.length > 0 ? 'critical' : undefined,
          ),
          more: !!pg.nextCursor,
        };
      },
    },
    () => {
      const urgent = offlineDb
        .getPreconsultQueue()
        .filter((q) => q.triageAcuity === 'emergency' || q.triageAcuity === 'urgent');
      return listCount(
        urgent,
        (q) => ({
          id: q.patientId || q.id,
          label: q.patientName,
          detail: q.triageAcuity,
          tone: q.triageAcuity === 'emergency' ? 'critical' : 'warn',
          quickViewKind: 'patient',
        }),
        urgent.some((u) => u.triageAcuity === 'emergency') ? 'critical' : urgent.length > 0 ? 'warn' : undefined,
      );
    },
  );

  // Local analytics & clinical KPI snapshot (zero extra network traffic when flags are OFF)
  const queue = offlineDb.getPreconsultQueue();
  const pendingTriageCount = queue.filter((q) => q.vitals == null).length;
  const triagedCount = queue.filter((q) => q.vitals != null).length;
  const triagePct = queue.length > 0 ? Math.round((triagedCount / queue.length) * 100) : 100;
  const emergencyCnt = queue.filter((q) => q.triageAcuity === 'emergency').length;
  const urgentCnt = queue.filter((q) => q.triageAcuity === 'urgent').length;
  const routineCnt = queue.filter((q) => q.triageAcuity !== 'emergency' && q.triageAcuity !== 'urgent').length;
  const nurseEncounters = offlineDb.getEncounters();
  const nurseEncountersToday = nurseEncounters.filter((e) => isToday(e.date)).length;
  const nurseBeds = offlineDb.getBeds();
  const nurseOccupiedBeds = nurseBeds.filter((b) => b.status === 'occupied').length;
  const nurseBedPct = nurseBeds.length > 0 ? Math.round((nurseOccupiedBeds / nurseBeds.length) * 100) : 0;
  const priorityPatient = queue[0]?.patient ?? offlineDb.getPatients()[0];

  return (
    <DashboardShell
      title={dt(p.language, 'Nurse dashboard')}
      subtitle={tr(p.language, 'Triage queue, vital signs monitoring, eMAR medication safety, and ward bed occupancy.', 'File de triage, constantes vitales, administration eMAR et occupation des lits.')}
      badge={tr(p.language, 'Triage & Ward Care', 'Triage et soins')}
      language={p.language}
      testId="dash-nurse"
      kpiBar={
        <StatGrid className="xl:grid-cols-4">
          <StatTile
            testId="kpi-nurse-triage"
            label={tr(p.language, 'Pending triage cases', 'Cas en attente de triage')}
            value={pendingTriageCount}
            hint={tr(p.language, `${triagedCount} triaged · ${queue.length} in queue`, `${triagedCount} triés · ${queue.length} en file`)}
            icon={ClipboardList}
            tone={pendingTriageCount > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('triage')}
          />
          <StatTile
            testId="kpi-nurse-acuity"
            label={tr(p.language, 'Emergency & urgent', 'Urgences vitales & prioritaires')}
            value={emergencyCnt + urgentCnt}
            hint={tr(p.language, `${emergencyCnt} emergency · ${urgentCnt} urgent`, `${emergencyCnt} vitales · ${urgentCnt} urgents`)}
            icon={Siren}
            tone={emergencyCnt > 0 ? 'danger' : urgentCnt > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('triage')}
          />
          <StatTile
            testId="kpi-nurse-encounters"
            label={tr(p.language, 'Encounters today', 'Consultations du jour')}
            value={nurseEncountersToday}
            hint={tr(p.language, `${nurseEncounters.length} total recorded`, `${nurseEncounters.length} au total`)}
            icon={Stethoscope}
            tone="info"
            onClick={() => p.onNavigate?.('intake')}
          />
          <StatTile
            testId="kpi-nurse-beds"
            label={tr(p.language, 'Bed occupancy', 'Occupation des lits')}
            value={`${nurseBedPct}%`}
            hint={tr(p.language, `${nurseOccupiedBeds} of ${nurseBeds.length} beds occupied`, `${nurseOccupiedBeds} sur ${nurseBeds.length} lits occupés`)}
            icon={BedDouble}
            tone={nurseBedPct > 90 ? 'danger' : nurseBedPct > 75 ? 'warn' : 'info'}
            onClick={() => p.onNavigate?.('ipd')}
          />
        </StatGrid>
      }
      quickActions={
        <QuickActionStrip
          onNavigate={p.onNavigate}
          actions={[
            { id: 'qa-triage', label: tr(p.language, 'Record Triage & Vitals', 'Triage et constantes'), tab: 'triage', icon: HeartPulse, primary: true },
            ...(priorityPatient && p.onQuickView
              ? [
                  {
                    id: 'qa-patient-qv',
                    label: tr(p.language, 'Patient Health Summary', 'Synthèse patient'),
                    icon: UserRound,
                    onClick: () =>
                      p.onQuickView?.({
                        kind: 'patient',
                        id: priorityPatient.id,
                        title: priorityPatient.fullName,
                        subtitle: priorityPatient.clinicNumber,
                        targetTab: 'triage',
                      }),
                  },
                ]
              : []),
            { id: 'qa-intake', label: tr(p.language, 'Clinical Intake', 'Accueil clinique'), tab: 'intake', icon: ClipboardList },
            { id: 'qa-ipd', label: tr(p.language, 'Wards & Beds', 'Services et lits'), tab: 'ipd', icon: BedDouble },
          ]}
        />
      }
      analytics={
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
          <div className="lg:col-span-4">
            <RadialGaugeCard
              title={tr(p.language, 'Triage Completion Rate', 'Taux de triage complété')}
              subtitle={tr(p.language, 'Waiting patients with vitals recorded', 'Patients triés avec constantes')}
              valuePct={triagePct}
              caption={tr(p.language, `${triagedCount} of ${queue.length} triaged`, `${triagedCount} sur ${queue.length} triés`)}
              tone={triagePct < 60 ? 'warn' : 'ok'}
              icon={HeartPulse}
              language={p.language}
              onClick={() => p.onNavigate?.('triage')}
            />
          </div>
          <div className="lg:col-span-4">
            <DistributionBarCard
              title={tr(p.language, 'Acuity Distribution', 'Répartition de gravité')}
              subtitle={tr(p.language, 'Active waiting & triage queue', 'File active de triage')}
              icon={Activity}
              segments={[
                { label: tr(p.language, 'Emergency (ESI 1–2)', 'Urgence vitale (ESI 1–2)'), count: emergencyCnt, tone: 'danger' },
                { label: tr(p.language, 'Urgent (ESI 3)', 'Urgent (ESI 3)'), count: urgentCnt, tone: 'warn' },
                { label: tr(p.language, 'Routine (ESI 4–5)', 'Routine (ESI 4–5)'), count: routineCnt, tone: 'blue' },
              ]}
            />
          </div>
          <div className="lg:col-span-4">
            <TrendChartCard
              title={tr(p.language, '7-Day Clinical Throughput', 'Activité clinique (7 jours)')}
              subtitle={tr(p.language, 'Recorded encounters', 'Consultations enregistrées')}
              data={buildSevenDayTrend(offlineDb.getEncounters().map((e) => e.date), p.language)}
              primaryName={tr(p.language, 'Visits', 'Visites')}
              icon={TrendingUp}
            />
          </div>
        </div>
      }
    >
      {render(
        [
          { key: 'triage', title: 'Patients waiting triage', spec: queueSpec(false), tab: 'triage', icon: ClipboardList, quickViewKind: 'patient' },
          { key: 'vitals', title: 'Vitals due', spec: vitalsDueSpec, tab: 'triage', icon: HeartPulse, quickViewKind: 'patient' },
          { key: 'clinical-alerts', title: 'Clinical alerts', spec: clinicalAlertsSpec, tab: 'triage', icon: AlertTriangle, quickViewKind: 'patient' },
          { key: 'emar-overdue', title: 'eMAR doses overdue', spec: emar(true), tab: 'ipd', icon: Syringe, quickViewKind: 'patient' },
          { key: 'emar-due', title: 'eMAR doses due (next hour)', spec: emar(false), tab: 'ipd', icon: Clock, quickViewKind: 'patient' },
          { key: 'pending-triage-tasks', title: 'Pending triage tasks', spec: pendingTriageTasksSpec, tab: 'desk-triage', icon: ClipboardList, quickViewKind: 'patient' },
        ],
        p,
      )}
    </DashboardShell>
  );
};

// ---- Clinician ----
export const ClinicianDashboard: React.FC<DashboardProps> = (p) => {
  const [qrOpen, setQrOpen] = React.useState(false);
  const [qrInput, setQrInput] = React.useState('');
  const [qrError, setQrError] = React.useState<string | null>(null);
  const today = todayIso();
  const followUps: WidgetSpec = {
    module: 'outpatient_clinical',
    server: async (c) => {
      const pg = await createOutpatientApi(c).listFollowUps({ status: 'pending', limit: PAGE });
      const xs = pg.items.filter((f) => f.dueDate.slice(0, 10) <= today);
      return {
        ...listCount(xs, (f) => ({ id: f.id, label: f.patientName, detail: f.dueDate.slice(0, 10), quickViewKind: 'patient' })),
        more: !!pg.nextCursor,
      };
    },
    offline: () =>
      listCount(
        offlineDb.getFollowUps().filter((f) => f.status === 'pending' && f.dueDate.slice(0, 10) <= today),
        (f) => ({ id: f.patientId || f.id, label: f.patientName, detail: f.dueDate.slice(0, 10), quickViewKind: 'patient' }),
      ),
  };
  const referrals: WidgetSpec = {
    module: 'referrals',
    server: async (c) =>
      listCount(await createReferralsApi(c).list({ workflowStatus: 'requested', limit: PAGE }), (r) => ({
        id: r.id,
        label: r.recipientName ?? r.reason,
        detail: r.priority,
        tone: r.priority === 'routine' ? undefined : 'warn',
      })),
    offline: () => {
      const pending = offlineDb.getRemoteConsults().filter((r) => r.status === 'queued' || r.status === 'active');
      return listCount(
        pending,
        (r) => ({
          id: r.patientId || r.id,
          label: `${r.patientName} · ${r.reason}`,
          detail: r.priority,
          tone: r.priority === 'emergency' ? 'critical' : r.priority === 'urgent' ? 'warn' : undefined,
          quickViewKind: 'patient',
        }),
        pending.some((r) => r.priority === 'emergency') ? 'critical' : pending.length > 0 ? 'warn' : undefined,
      );
    },
  };

  const encounters = offlineDb.getEncounters();
  const encountersTodayCount = encounters.filter((e) => isToday(e.date)).length;
  const queue = offlineDb.getPreconsultQueue();
  const pendingTriageClin = queue.filter((q) => q.vitals == null).length;
  const readyForDoctor = queue.filter((q) => q.vitals != null).length;
  const totalToday = encountersTodayCount + readyForDoctor;
  const completedPct = totalToday > 0 ? Math.round((encountersTodayCount / totalToday) * 100) : 100;
  const clinBeds = offlineDb.getBeds();
  const clinOccupied = clinBeds.filter((b) => b.status === 'occupied').length;
  const clinBedPct = clinBeds.length > 0 ? Math.round((clinOccupied / clinBeds.length) * 100) : 0;
  const clinLabs = offlineDb.getLabOrders() as LabLike[];
  const critLabCount = clinLabs.filter(critOpen).length;
  const reviewLabCount = clinLabs.filter(toReview).length;
  const allPatients = offlineDb.getPatients();
  const nextPatient = queue.find((q) => q.vitals != null)?.patient ?? allPatients[0];

  const handleQrSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const needle = qrInput.trim().toLowerCase();
    if (!needle) return;
    const hit = allPatients.find(
      (pt) =>
        pt.clinicNumber.toLowerCase() === needle ||
        pt.id.toLowerCase() === needle ||
        pt.fullName.toLowerCase().includes(needle),
    );
    if (!hit) {
      setQrError(tr(p.language, 'No patient matched that QR code or clinic number.', 'Aucun patient trouvé pour ce code QR ou numéro de dossier.'));
      return;
    }
    setQrError(null);
    setQrOpen(false);
    setQrInput('');
    if (p.onQuickView) {
      p.onQuickView({
        kind: 'patient',
        id: hit.id,
        title: hit.fullName,
        subtitle: hit.clinicNumber,
        targetTab: 'consult',
      });
    } else {
      p.onNavigate?.('consult');
    }
  };

  return (
    <>
      <DashboardShell
        title={dt(p.language, 'Clinician dashboard')}
        subtitle={tr(p.language, 'Triaged consultation queue, critical laboratory escalations, prescriptions, and clinical follow-ups.', 'File de consultation triée, alertes labo critiques, ordonnances et suivis cliniques.')}
        badge={tr(p.language, 'Clinical Practice', 'Pratique clinique')}
        language={p.language}
        testId="dash-clinician"
        kpiBar={
          <StatGrid className="xl:grid-cols-4">
            <StatTile
              testId="kpi-clinician-encounters"
              label={tr(p.language, 'Total encounters today', 'Consultations du jour')}
              value={encountersTodayCount}
              hint={tr(p.language, `${readyForDoctor} triaged ready for consult`, `${readyForDoctor} triés prêts pour consultation`)}
              icon={Stethoscope}
              tone="info"
              onClick={() => p.onNavigate?.('consult')}
            />
            <StatTile
              testId="kpi-clinician-triage"
              label={tr(p.language, 'Pending triage cases', 'Cas en attente de triage')}
              value={pendingTriageClin}
              hint={tr(p.language, `${queue.length} active in waiting room`, `${queue.length} actifs en salle d’attente`)}
              icon={ClipboardList}
              tone={pendingTriageClin > 0 ? 'warn' : 'ok'}
              onClick={() => p.onNavigate?.('triage')}
            />
            <StatTile
              testId="kpi-clinician-beds"
              label={tr(p.language, 'Bed occupancy', 'Occupation des lits')}
              value={`${clinBedPct}%`}
              hint={tr(p.language, `${clinOccupied} of ${clinBeds.length} beds occupied`, `${clinOccupied} sur ${clinBeds.length} lits occupés`)}
              icon={BedDouble}
              tone={clinBedPct > 90 ? 'danger' : clinBedPct > 75 ? 'warn' : 'info'}
              onClick={() => p.onNavigate?.('ipd')}
            />
            <StatTile
              testId="kpi-clinician-critical-labs"
              label={tr(p.language, 'Critical lab results', 'Résultats labo critiques')}
              value={critLabCount}
              hint={tr(p.language, `${reviewLabCount} completed awaiting review`, `${reviewLabCount} terminés à valider`)}
              icon={AlertTriangle}
              tone={critLabCount > 0 ? 'danger' : reviewLabCount > 0 ? 'warn' : 'ok'}
              onClick={() => p.onNavigate?.('lab')}
            />
          </StatGrid>
        }
        quickActions={
          <QuickActionStrip
            onNavigate={p.onNavigate}
            actions={[
              { id: 'qa-consult', label: tr(p.language, 'Open Consultation', 'Ouvrir consultation'), tab: 'consult', icon: Stethoscope, primary: true },
              ...(nextPatient && p.onQuickView
                ? [
                    {
                      id: 'qa-patient-qv',
                      label: tr(p.language, 'Patient Health Summary', 'Synthèse patient'),
                      icon: UserRound,
                      onClick: () =>
                        p.onQuickView?.({
                          kind: 'patient',
                          id: nextPatient.id,
                          title: nextPatient.fullName,
                          subtitle: nextPatient.clinicNumber,
                          targetTab: 'consult',
                        }),
                    },
                  ]
                : []),
              { id: 'qa-lab', label: tr(p.language, 'Lab & Imaging', 'Labo & Imagerie'), tab: 'lab', icon: TestTube2 },
              { id: 'qa-dir', label: tr(p.language, 'Register Patient', 'Nouveau patient'), tab: 'directory', icon: UserPlus },
            ]}
          />
        }
        analytics={
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
            <div className="lg:col-span-4">
              <RadialGaugeCard
                title={tr(p.language, 'Consultation Throughput', 'Avancement des consultations')}
                subtitle={tr(p.language, 'Completed vs waiting triaged patients', 'Terminées vs file triée')}
                valuePct={completedPct}
                caption={tr(p.language, `${readyForDoctor} waiting for doctor`, `${readyForDoctor} en attente du médecin`)}
                tone={readyForDoctor > 8 ? 'warn' : 'blue'}
                icon={Stethoscope}
                language={p.language}
                onClick={() => p.onNavigate?.('consult')}
              />
            </div>
            <div className="lg:col-span-8">
              <TrendChartCard
                title={tr(p.language, '7-Day Encounters Volume', 'Consultations sur 7 jours')}
                subtitle={tr(p.language, 'Daily clinical consultations recorded', 'Consultations cliniques quotidiennes')}
                data={buildSevenDayTrend(encounters.map((e) => e.date), p.language)}
                primaryName={tr(p.language, 'Encounters', 'Consultations')}
                icon={TrendingUp}
              />
            </div>
          </div>
        }
      >
        {render(
          [
            { key: 'queue', title: 'My queue (triaged, waiting consult)', spec: queueSpec(true), tab: 'consult', icon: Stethoscope, quickViewKind: 'patient' },
            { key: 'critical', title: 'Critical results', spec: labSpec(critOpen, true), tab: 'lab', icon: AlertTriangle, quickViewKind: 'lab' },
            { key: 'results', title: 'Results to review', spec: labSpec(toReview), tab: 'lab', icon: TestTube2, quickViewKind: 'lab' },
            { key: 'orders', title: 'Pending prescription orders', spec: rxState(['ordered']), tab: 'ordering-desk', icon: ScrollText, quickViewKind: 'prescription' },
            { key: 'referrals', title: 'Referrals awaiting decision', spec: referrals, tab: 'telehealth', icon: Activity, quickViewKind: 'patient' },
            { key: 'followups', title: 'Follow-ups due', spec: followUps, tab: 'followups', icon: CalendarCheck, quickViewKind: 'patient' },
          ],
          p,
        )}
      </DashboardShell>

      {/* Floating Scan QR Patient Lookup Button */}
      <button
        type="button"
        data-testid="clinician-scan-qr-fab"
        onClick={() => {
          setQrError(null);
          setQrOpen(true);
        }}
        className="no-print fixed bottom-20 lg:bottom-6 right-5 z-30 inline-flex items-center gap-2 h-12 px-4 rounded-2xl bg-[#1d4f91] text-white text-sm font-semibold shadow-lg hover:bg-[#173f75] transition-colors cursor-pointer"
      >
        <QrCode className="w-4 h-4 shrink-0" aria-hidden="true" />
        <span>{tr(p.language, 'Scan QR', 'Scanner QR')}</span>
      </button>

      {qrOpen && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/40 backdrop-blur-[2px]"
          onClick={(e) => {
            if (e.target === e.currentTarget) setQrOpen(false);
          }}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-label={tr(p.language, 'Scan Patient QR Card', 'Scanner la carte QR patient')}
            className="w-full max-w-md rounded-2xl bg-white border border-slate-200 shadow-2xl p-5 space-y-4"
          >
            <div className="flex items-start justify-between gap-3">
              <div className="flex items-center gap-2.5">
                <span className="w-9 h-9 rounded-xl bg-[#1d4f91]/10 text-[#1d4f91] inline-flex items-center justify-center">
                  <QrCode className="w-5 h-5" />
                </span>
                <div>
                  <h3 className="text-base font-semibold text-slate-900">
                    {tr(p.language, 'Scan Patient QR / Clinic ID', 'Scanner QR / N° Dossier')}
                  </h3>
                  <p className="text-xs text-slate-500">
                    {tr(p.language, 'Focus scanner input or select a queued patient below.', 'Scannez le QR ou sélectionnez un patient ci-dessous.')}
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setQrOpen(false)}
                aria-label={tr(p.language, 'Close', 'Fermer')}
                className="w-8 h-8 rounded-lg inline-flex items-center justify-center text-slate-500 hover:bg-slate-100 cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <form onSubmit={handleQrSubmit} className="space-y-3">
              <input
                type="text"
                autoFocus
                value={qrInput}
                onChange={(e) => setQrInput(e.target.value)}
                placeholder={tr(p.language, 'e.g. MC-2026-001 or patient name…', 'ex. MC-2026-001 ou nom du patient…')}
                className="w-full h-10 px-3 rounded-xl border border-slate-300 text-sm text-slate-900 focus:outline-none focus:ring-2 focus:ring-[#1d4f91]/30 focus:border-[#1d4f91]"
              />
              {qrError && <p role="alert" className="text-xs text-red-700">{qrError}</p>}
              {allPatients.length > 0 && (
                <div className="space-y-1.5">
                  <p className="text-xs font-medium text-slate-500">{tr(p.language, 'Quick select patient', 'Sélection rapide')}</p>
                  <div className="flex flex-wrap gap-1.5">
                    {allPatients.slice(0, 4).map((pt) => (
                      <button
                        key={pt.id}
                        type="button"
                        onClick={() => setQrInput(pt.clinicNumber)}
                        className="px-2.5 py-1 rounded-lg border border-slate-200 bg-slate-50 hover:border-[#1d4f91]/50 text-xs font-medium text-slate-700 cursor-pointer"
                      >
                        {pt.clinicNumber} · {pt.fullName}
                      </button>
                    ))}
                  </div>
                </div>
              )}
              <div className="flex justify-end gap-2 pt-1">
                <button
                  type="button"
                  onClick={() => setQrOpen(false)}
                  className="h-9 px-3.5 rounded-lg border border-slate-200 text-xs font-semibold text-slate-700 hover:bg-slate-50 cursor-pointer"
                >
                  {tr(p.language, 'Cancel', 'Annuler')}
                </button>
                <button
                  type="submit"
                  className="h-9 px-4 rounded-lg bg-[#1d4f91] text-white text-xs font-semibold hover:bg-[#173f75] cursor-pointer"
                >
                  {tr(p.language, 'Open Patient', 'Ouvrir patient')}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </>
  );
};

// ---- Pharmacist ----
export function pharmacistWidgets(): W[] {
  const low: WidgetSpec = {
    module: 'orders_medication',
    server: async (c) =>
      pageCount(
        await createPharmacyStockApi(c).listStockLots({ lowOnly: true, limit: PAGE }),
        (l) => ({ id: l.id, label: l.name, detail: String(l.stockQuantity), quickViewKind: 'prescription' }),
        'warn',
      ),
    offline: () =>
      listCount(
        offlineDb.getInventory().filter((i) => i.stockQuantity <= i.minThreshold),
        (i) => ({ id: i.id, label: i.name, detail: `${i.stockQuantity} ${i.unit}`, quickViewKind: 'prescription' }),
        'warn',
      ),
  };
  const soon = (d: string | null | undefined) => {
    const n = daysUntil(d);
    return n !== null && n <= 90;
  };
  const expiring: WidgetSpec = {
    module: 'orders_medication',
    server: async (c) => {
      const pg = await createPharmacyStockApi(c).listStockLots({ limit: PAGE });
      const xs = pg.items.filter((l) => l.stockQuantity > 0 && soon(l.expiryDate));
      return {
        ...listCount(
          xs,
          (l) => ({ id: l.id, label: `${l.name} (${l.batchNumber})`, detail: l.expiryDate ?? '', quickViewKind: 'prescription' }),
          'warn',
        ),
        more: !!pg.nextCursor,
      };
    },
    offline: () =>
      listCount(
        offlineDb.getInventory().filter((i) => i.stockQuantity > 0 && soon(i.expiryDate)),
        (i) => ({ id: i.id, label: `${i.name} (${i.batchNumber})`, detail: i.expiryDate, quickViewKind: 'prescription' }),
        'warn',
      ),
  };
  return [
    { key: 'verify', title: 'Prescriptions to verify', spec: rxState(['ordered']), tab: 'desk-pharmacy', icon: ScrollText, quickViewKind: 'prescription' },
    { key: 'dispense', title: 'Prescriptions to dispense', spec: rxState(['pharmacist_verified', 'partially_dispensed']), tab: 'desk-pharmacy', icon: Pill, quickViewKind: 'prescription' },
    { key: 'low', title: 'Low stock', spec: low, tab: 'pharmacy', icon: Package, quickViewKind: 'prescription' },
    { key: 'expiring', title: 'Lots expiring within 90 days', spec: expiring, tab: 'pharmacy', icon: Clock, quickViewKind: 'prescription' },
  ];
}

export function PharmacyAnalyticsRow({ language, onNavigate }: { language?: string; onNavigate?: (tab: string) => void }) {
  const inv = offlineDb.getInventory();
  const totalLots = inv.length;
  const lowLots = inv.filter((i) => i.stockQuantity > 0 && i.stockQuantity <= i.minThreshold).length;
  const outLots = inv.filter((i) => i.stockQuantity <= 0).length;
  const expiringLots = inv.filter((i) => {
    const d = daysUntil(i.expiryDate);
    return i.stockQuantity > 0 && d !== null && d <= 90;
  }).length;
  const healthyLots = Math.max(0, totalLots - lowLots - outLots);
  const stockHealthPct = totalLots > 0 ? Math.round((healthyLots / totalLots) * 100) : 100;

  return (
    <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
      <div className="lg:col-span-4">
        <RadialGaugeCard
          title={tr(language, 'FEFO Stock Health', 'Santé du stock FEFO')}
          subtitle={tr(language, 'Lines above minimum reorder threshold', 'Articles au-dessus du seuil minimal')}
          valuePct={stockHealthPct}
          caption={tr(language, `${healthyLots} of ${totalLots} SKUs healthy`, `${healthyLots} sur ${totalLots} articles sains`)}
          tone={stockHealthPct < 65 ? 'danger' : stockHealthPct < 85 ? 'warn' : 'ok'}
          icon={Package}
          language={language}
          onClick={() => onNavigate?.('pharmacy')}
        />
      </div>
      <div className="lg:col-span-4">
        <DistributionBarCard
          title={tr(language, 'Inventory Risk Breakdown', 'Répartition des risques stock')}
          subtitle={tr(language, 'Active pharmacy lots', 'Lots actifs en pharmacie')}
          icon={Pill}
          segments={[
            { label: tr(language, 'Healthy stock', 'Stock sain'), count: healthyLots, tone: 'ok' },
            { label: tr(language, 'Low stock', 'Stock bas'), count: lowLots, tone: 'warn' },
            { label: tr(language, 'Expiring ≤ 90 days', 'Expiration ≤ 90 j'), count: expiringLots, tone: 'warn' },
            { label: tr(language, 'Out of stock', 'Rupture de stock'), count: outLots, tone: 'danger' },
          ]}
        />
      </div>
      <div className="lg:col-span-4">
        <TrendChartCard
          title={tr(language, '7-Day Dispensing Activity', 'Dispensations sur 7 jours')}
          subtitle={tr(language, 'Recorded encounters & prescriptions', 'Ordonnances et visites')}
          data={buildSevenDayTrend(offlineDb.getEncounters().map((e) => e.date), language)}
          variant="bar"
          primaryName={tr(language, 'Orders', 'Ordonnances')}
          icon={TrendingUp}
        />
      </div>
    </div>
  );
}

export const PharmacistDashboard: React.FC<DashboardProps> = (p) => {
  const inv = offlineDb.getInventory();
  const lowCount = inv.filter((i) => i.stockQuantity > 0 && i.stockQuantity <= i.minThreshold).length;
  const outCount = inv.filter((i) => i.stockQuantity <= 0).length;
  const expiringCount = inv.filter((i) => {
    const d = daysUntil(i.expiryDate);
    return i.stockQuantity > 0 && d !== null && d <= 90;
  }).length;
  const rxPendingCount = offlineDb
    .getEncounters()
    .reduce((acc, e) => acc + (e.prescriptions || []).filter((rx) => !rx.quantityDispensed).length, 0);

  const outOfStockSpec: WidgetSpec = {
    module: 'orders_medication',
    server: async (c) => {
      const pg = await createPharmacyStockApi(c).listStockLots({ lowOnly: true, limit: PAGE });
      const zeros = pg.items.filter((l) => l.stockQuantity <= 0);
      return { ...listCount(zeros, (l) => ({ id: l.id, label: l.name, detail: '0', tone: 'critical', quickViewKind: 'prescription' }), zeros.length > 0 ? 'critical' : undefined), more: !!pg.nextCursor };
    },
    offline: () => {
      const zeros = offlineDb.getInventory().filter((i) => i.stockQuantity <= 0);
      return listCount(zeros, (i) => ({ id: i.id, label: i.name, detail: `0 ${i.unit}`, tone: 'critical', quickViewKind: 'prescription' }), zeros.length > 0 ? 'critical' : undefined);
    },
  };
  const coldChainSpec: WidgetSpec = {
    offline: () => {
      const cold = offlineDb.getInventory().filter((i) => /vaccin|insulin|cold|froid/i.test(`${i.category} ${i.name}`));
      return listCount(cold, (i) => ({ id: i.id, label: i.name, detail: `${i.stockQuantity} ${i.unit}`, quickViewKind: 'prescription' }));
    },
  };

  return (
    <DashboardShell
      title={dt(p.language, 'Pharmacist dashboard')}
      subtitle={tr(p.language, 'Prescription verification, FEFO dispensing queue, expiry risk, and cold-chain inventory.', 'Validation des ordonnances, dispensation FEFO, alertes de péremption et chaîne du froid.')}
      badge={tr(p.language, 'Pharmacy & FEFO', 'Pharmacie et FEFO')}
      language={p.language}
      testId="dash-pharmacist"
      kpiBar={
        <StatGrid className="xl:grid-cols-4">
          <StatTile
            testId="kpi-pharm-rx"
            label={tr(p.language, 'Orders awaiting verification', 'Ordonnances à vérifier')}
            value={rxPendingCount}
            hint={tr(p.language, 'Active prescription queue', 'File de dispensation active')}
            icon={ScrollText}
            tone={rxPendingCount > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('desk-pharmacy')}
          />
          <StatTile
            testId="kpi-pharm-low"
            label={tr(p.language, 'Low stock SKUs', 'Articles en stock bas')}
            value={lowCount}
            hint={tr(p.language, `${inv.length} total tracked lots`, `${inv.length} lots suivis au total`)}
            icon={Package}
            tone={lowCount > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('pharmacy')}
          />
          <StatTile
            testId="kpi-pharm-out"
            label={tr(p.language, 'Stockouts', 'Ruptures de stock')}
            value={outCount}
            hint={tr(p.language, 'Immediate reorder needed', 'Réapprovisionnement urgent')}
            icon={AlertTriangle}
            tone={outCount > 0 ? 'danger' : 'ok'}
            onClick={() => p.onNavigate?.('pharmacy')}
          />
          <StatTile
            testId="kpi-pharm-exp"
            label={tr(p.language, 'Expiring ≤ 90 days', 'Péremption ≤ 90 j')}
            value={expiringCount}
            hint={tr(p.language, 'FEFO priority rotation', 'Rotation prioritaire FEFO')}
            icon={Clock}
            tone={expiringCount > 0 ? 'warn' : 'info'}
            onClick={() => p.onNavigate?.('pharmacy')}
          />
        </StatGrid>
      }
      quickActions={
        <QuickActionStrip
          onNavigate={p.onNavigate}
          actions={[
            { id: 'qa-dispense', label: tr(p.language, 'Dispensing Queue', 'File de dispensation'), tab: 'desk-pharmacy', icon: Pill, primary: true },
            { id: 'qa-stock', label: tr(p.language, 'Manage Stock Lots', 'Gérer les lots'), tab: 'pharmacy', icon: Package },
            { id: 'qa-orders', label: tr(p.language, 'Medication Orders', 'Prescriptions'), tab: 'ordering-desk', icon: ScrollText },
          ]}
        />
      }
      analytics={<PharmacyAnalyticsRow language={p.language} onNavigate={p.onNavigate} />}
    >
      {render(
        [
          ...pharmacistWidgets(),
          { key: 'stockouts', title: 'Out of stock items', spec: outOfStockSpec, tab: 'pharmacy', icon: AlertTriangle, quickViewKind: 'prescription' },
          { key: 'cold-chain', title: 'Cold-chain stock monitored', spec: coldChainSpec, tab: 'pharmacy', icon: ThermometerSnowflake, quickViewKind: 'prescription' },
        ],
        p,
      )}
    </DashboardShell>
  );
};

// ---- Laboratory ----
export function medianTatHours(xs: LabLike[]): WidgetValue {
  const hrs = xs
    .filter((o) => o.status === 'completed' && o.completedAt)
    .map((o) => (Date.parse(o.completedAt as string) - Date.parse(o.requestedAt)) / 3_600_000)
    .filter((h) => Number.isFinite(h) && h >= 0)
    .sort((a, b) => a - b);
  if (!hrs.length) return { count: 0 };
  const m = hrs.length % 2 ? hrs[(hrs.length - 1) / 2] : (hrs[hrs.length / 2 - 1] + hrs[hrs.length / 2]) / 2;
  return { count: hrs.length, display: m.toFixed(1), sub: `n=${hrs.length}` };
}

export function labWidgets(): W[] {
  const tat: WidgetSpec = {
    module: 'diagnostics',
    server: async (c) => medianTatHours((await createDiagnosticsApi(c).listLabOrders({ status: 'completed', limit: PAGE })).items as LabLike[]),
    offline: () => medianTatHours(offlineDb.getLabOrders() as LabLike[]),
  };
  return [
    { key: 'critical', title: 'Critical results', spec: labSpec(critOpen, true), tab: 'desk-lab', icon: AlertTriangle, quickViewKind: 'lab' },
    { key: 'collect', title: 'To collect', spec: labSpec((o) => o.status !== 'cancelled' && o.specimenStatus === 'pending_collection'), tab: 'desk-lab', icon: TestTube2, quickViewKind: 'lab' },
    { key: 'run', title: 'To run', spec: labSpec((o) => o.status !== 'cancelled' && ['collected', 'received', 'processing'].includes(o.specimenStatus)), tab: 'desk-lab', icon: Microscope, quickViewKind: 'lab' },
    { key: 'validate', title: 'To validate / release', spec: labSpec(toReview), tab: 'lab', icon: FlaskConical, quickViewKind: 'lab' },
    { key: 'tat', title: 'Median turnaround (hours)', spec: tat, tab: 'lab', icon: Clock },
  ];
}

export function LabAnalyticsRow({ language, onNavigate }: { language?: string; onNavigate?: (tab: string) => void }) {
  const orders = offlineDb.getLabOrders() as LabLike[];
  const total = orders.length;
  const completed = orders.filter((o) => o.status === 'completed').length;
  const completionPct = total > 0 ? Math.round((completed / total) * 100) : 100;
  const pendingCollect = orders.filter((o) => o.specimenStatus === 'pending_collection').length;
  const processing = orders.filter((o) => ['collected', 'received', 'processing'].includes(o.specimenStatus)).length;

  return (
    <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
      <div className="lg:col-span-4">
        <RadialGaugeCard
          title={tr(language, 'Lab Completion Rate', 'Taux d’achèvement labo')}
          subtitle={tr(language, 'Completed vs total active orders', 'Analyses terminées vs total')}
          valuePct={completionPct}
          caption={tr(language, `${completed} of ${total} completed`, `${completed} sur ${total} terminées`)}
          tone={completionPct < 50 ? 'warn' : 'ok'}
          icon={Microscope}
          language={language}
          onClick={() => onNavigate?.('lab')}
        />
      </div>
      <div className="lg:col-span-4">
        <DistributionBarCard
          title={tr(language, 'Specimen Pipeline', 'Pipeline des prélèvements')}
          subtitle={tr(language, 'Live laboratory stages', 'Étapes du laboratoire')}
          icon={TestTube2}
          segments={[
            { label: tr(language, 'Pending collection', 'À prélever'), count: pendingCollect, tone: 'warn' },
            { label: tr(language, 'In analyser / processing', 'En analyse'), count: processing, tone: 'blue' },
            { label: tr(language, 'Completed / released', 'Terminé / libéré'), count: completed, tone: 'ok' },
          ]}
        />
      </div>
      <div className="lg:col-span-4">
        <TrendChartCard
          title={tr(language, '7-Day Order Volume', 'Volume d’analyses (7 jours)')}
          subtitle={tr(language, 'Lab requests logged', 'Demandes enregistrées')}
          data={buildSevenDayTrend(orders.map((o) => o.requestedAt), language)}
          variant="bar"
          primaryName={tr(language, 'Lab Orders', 'Analyses')}
          icon={TrendingUp}
        />
      </div>
    </div>
  );
}

export const LabDashboard: React.FC<DashboardProps> = (p) => {
  const orders = offlineDb.getLabOrders() as LabLike[];
  const critCount = orders.filter(critOpen).length;
  const pendingCollect = orders.filter((o) => o.status !== 'cancelled' && o.specimenStatus === 'pending_collection').length;
  const processing = orders.filter((o) => o.status !== 'cancelled' && ['collected', 'received', 'processing'].includes(o.specimenStatus)).length;
  const toVerify = orders.filter(toReview).length;

  return (
    <DashboardShell
      title={dt(p.language, 'Laboratory dashboard')}
      subtitle={tr(p.language, 'Specimen collection queue, analyser throughput, critical alerts, and turnaround times.', 'File de prélèvements, analyses en cours, résultats critiques et délais de rendu.')}
      badge={tr(p.language, 'Diagnostics & TAT', 'Diagnostics et délais')}
      language={p.language}
      testId="dash-lab"
      kpiBar={
        <StatGrid className="xl:grid-cols-4">
          <StatTile
            testId="kpi-lab-critical"
            label={tr(p.language, 'Critical alerts', 'Résultats critiques')}
            value={critCount}
            hint={tr(p.language, 'Immediate clinician callout', 'Escalade clinique urgente')}
            icon={AlertTriangle}
            tone={critCount > 0 ? 'danger' : 'ok'}
            onClick={() => p.onNavigate?.('desk-lab')}
          />
          <StatTile
            testId="kpi-lab-collect"
            label={tr(p.language, 'Specimens to collect', 'Prélèvements en attente')}
            value={pendingCollect}
            hint={tr(p.language, 'Phlebotomy & sample intake', 'Salle de prélèvement')}
            icon={TestTube2}
            tone={pendingCollect > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('desk-lab')}
          />
          <StatTile
            testId="kpi-lab-processing"
            label={tr(p.language, 'In analyser / processing', 'En cours d’analyse')}
            value={processing}
            hint={tr(p.language, `${orders.length} total lab requests`, `${orders.length} demandes totales`)}
            icon={Microscope}
            tone="info"
            onClick={() => p.onNavigate?.('desk-lab')}
          />
          <StatTile
            testId="kpi-lab-validate"
            label={tr(p.language, 'Awaiting validation', 'À valider / libérer')}
            value={toVerify}
            hint={tr(p.language, 'Biologist sign-off required', 'Validation biologiste')}
            icon={FlaskConical}
            tone={toVerify > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('lab')}
          />
        </StatGrid>
      }
      quickActions={
        <QuickActionStrip
          onNavigate={p.onNavigate}
          actions={[
            { id: 'qa-lab-work', label: tr(p.language, 'Lab Worklist', 'Liste de travail labo'), tab: 'desk-lab', icon: Microscope, primary: true },
            { id: 'qa-lab-all', label: tr(p.language, 'Enter / Verify Results', 'Saisir / Valider résultats'), tab: 'lab', icon: TestTube2 },
          ]}
        />
      }
      analytics={<LabAnalyticsRow language={p.language} onNavigate={p.onNavigate} />}
    >
      {render(
        [
          ...labWidgets(),
          {
            key: 'completed-today',
            title: 'Completed today',
            spec: labSpec((o) => o.status === 'completed' && isToday(o.completedAt ?? o.requestedAt)),
            tab: 'lab',
            icon: CalendarCheck,
            quickViewKind: 'lab',
          },
        ],
        p,
      )}
    </DashboardShell>
  );
};
