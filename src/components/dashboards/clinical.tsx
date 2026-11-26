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
  ArrowRightLeft,
  CalendarDays,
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
} from 'lucide-react';
import { offlineDb } from '../../db/offlineSqlEngine';
import { createOutpatientApi } from '../../api/outpatientApi';
import { createDiagnosticsApi } from '../../api/diagnosticsApi';
import { createOrderingApi } from '../../api/orderingApi';
import { createEmarApi, createReferralsApi } from '../../api/clinicalWiringApi';
import { createPharmacyStockApi } from '../../api/pharmacyStockApi';
import { createInpatientApi } from '../../api/inpatientApi';
import { createPatientAccessApi } from '../../api/patientAccessApi';
import { createResultAcknowledgementApi } from '../../api/resultAcknowledgementApi';
import { useModuleApi } from '../../api/moduleSource';
import { useApiFlag } from '../../api/apiFlags';
import { qs, toProblemInfo, type Client } from '../../api/apiCommon';
import { dt } from '../../i18n/dashboards';
import type { QuickViewKind } from '../ui/QuickViewDrawer';
import { StatGrid, StatTile } from '../ui/StatGrid';
import { Button, FormField, controlCls } from '../ui';
import { Dialog } from '../ui/dialog';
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
  type WidgetItem,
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
            // The quick view opens a patient: use the patient id, not the preconsult id.
            id: e.preconsult.patientId || e.preconsult.id,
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
// One source of truth: the KPI tiles, gauge, acuity bars and 7-day chart read the SAME queue as the "Patients waiting triage" widget
// (server preconsults when api.outpatient_clinical is ON, else the device queue), and bed occupancy reads the same source as the
// ward widget (api.inpatient_acute). No number on this page comes from a different store than the list beside it.

type Acuity = 'emergency' | 'urgent' | 'routine';
export interface NurseQueueRow {
  acuity: Acuity;
  triaged: boolean;
  /** When the vitals were taken (server), else the arrival time (device queue has no per-row vitals time). */
  triagedAt: string | null;
  createdAt: string;
}
export interface NurseSnapshot {
  source: 'server' | 'offline';
  loading: boolean;
  error: string | null;
  queue: NurseQueueRow[];
  more: boolean;
  beds: { occupied: number; total: number; more: boolean } | null;
  bedsError: string | null;
}

const asAcuity = (s: unknown): Acuity => (s === 'emergency' || s === 'urgent' ? s : 'routine');

/** Device copy of the triage queue, normalised like the server rows. */
export function offlineNurseQueue(): NurseQueueRow[] {
  return offlineDb.getPreconsultQueue().map((q) => ({
    acuity: asAcuity(q.triageAcuity),
    triaged: q.vitals != null,
    triagedAt: q.vitals != null ? q.createdAt : null,
    createdAt: q.createdAt,
  }));
}

export function useNurseSnapshot(): NurseSnapshot {
  const opd = useModuleApi('outpatient_clinical', createOutpatientApi);
  const ipd = useModuleApi('inpatient_acute', createInpatientApi);
  const [queueState, setQueueState] = React.useState<{ rows: NurseQueueRow[]; more: boolean; loading: boolean; error: string | null }>(
    () => ({ rows: [], more: false, loading: !!opd, error: null }),
  );
  const [bedState, setBedState] = React.useState<{ beds: NurseSnapshot['beds']; error: string | null }>({ beds: null, error: null });

  React.useEffect(() => {
    if (!opd) {
      setQueueState({ rows: offlineNurseQueue(), more: false, loading: false, error: null });
      return;
    }
    let on = true;
    setQueueState((s) => ({ ...s, loading: true, error: null }));
    opd.listWaitingPreconsults({ limit: PAGE }).then(
      (pg) => {
        if (!on) return;
        setQueueState({
          rows: pg.items.map((e) => ({
            acuity: asAcuity(e.latestVitals?.acuity ?? e.preconsult.triageAcuity),
            triaged: e.latestVitals != null,
            triagedAt: e.latestVitals ? e.latestVitals.recordedAt ?? e.preconsult.createdAt : null,
            createdAt: e.preconsult.createdAt,
          })),
          more: !!pg.nextCursor,
          loading: false,
          error: null,
        });
      },
      (e) => {
        if (on) setQueueState({ rows: [], more: false, loading: false, error: toProblemInfo(e).message });
      },
    );
    return () => {
      on = false;
    };
  }, [opd]);

  React.useEffect(() => {
    if (!ipd) {
      const beds = offlineDb.getBeds();
      setBedState({ beds: { occupied: beds.filter((b) => b.status === 'occupied').length, total: beds.length, more: false }, error: null });
      return;
    }
    let on = true;
    setBedState({ beds: null, error: null });
    ipd.listBeds({ limit: PAGE }).then(
      (pg) => {
        if (on)
          setBedState({
            beds: { occupied: pg.items.filter((b) => b.status === 'occupied').length, total: pg.items.length, more: !!pg.nextCursor },
            error: null,
          });
      },
      (e) => {
        if (on) setBedState({ beds: null, error: toProblemInfo(e).message });
      },
    );
    return () => {
      on = false;
    };
  }, [ipd]);

  return {
    source: opd ? 'server' : 'offline',
    loading: queueState.loading,
    error: queueState.error,
    queue: queueState.rows,
    more: queueState.more,
    beds: bedState.beds,
    bedsError: bedState.error,
  };
}

/** Patient names for server rows that carry only a patientId: device copy, then admissions, then (a few) patient reads. */
async function resolvePatientNames(c: Client, ids: string[]): Promise<Map<string, string>> {
  const names = new Map<string, string>();
  const wanted = [...new Set(ids.filter(Boolean))];
  for (const pt of offlineDb.getPatients()) if (wanted.includes(pt.id)) names.set(pt.id, pt.fullName);
  let missing = wanted.filter((id) => !names.has(id));
  if (missing.length) {
    const adm = await createInpatientApi(c)
      .listAdmissions({ status: 'admitted', limit: PAGE })
      .catch(() => ({ items: [] as Array<{ patientId: string; patientName?: string }>, nextCursor: null }));
    for (const a of adm.items) if (a.patientName && missing.includes(a.patientId)) names.set(a.patientId, a.patientName);
    missing = missing.filter((id) => !names.has(id));
  }
  if (missing.length) {
    const api = createPatientAccessApi(c);
    const got = await Promise.all(missing.slice(0, 10).map((id) => api.getPatient(id).catch(() => null)));
    for (const pt of got) if (pt) names.set(pt.id, pt.fullName);
  }
  return names;
}

const hhmm = (iso: string, language?: string) =>
  new Date(iso).toLocaleTimeString(language === 'fr' ? 'fr-FR' : 'en-GB', { hour: '2-digit', minute: '2-digit' });

/** Doses due within the next hour and overdue doses, from the server eMAR (api.emar). The device has no medication schedule. */
export const medicationDosesSpec = (language?: string): WidgetSpec => ({
  module: 'emar',
  server: async (c) => {
    const now = Date.now();
    const api = createEmarApi(c);
    const [tasks, orders] = await Promise.all([
      api.listAdministrations({ status: 'scheduled', dueBefore: new Date(now + 3_600_000).toISOString(), limit: PAGE }),
      api.listOrders(undefined, PAGE).catch(() => [] as Awaited<ReturnType<typeof api.listOrders>>),
    ]);
    const names = await resolvePatientNames(c, tasks.map((t) => t.patientId));
    const drugs = new Map(orders.map((o) => [o.id, o.drugName || o.drugCode]));
    const sorted = [...tasks].sort((a, b) => Date.parse(a.scheduledAt) - Date.parse(b.scheduledAt));
    const overdue = sorted.filter((t) => Date.parse(t.scheduledAt) < now).length;
    // One row per patient (their earliest dose); the count stays the number of doses.
    const byPatient = new Map<string, { first: (typeof sorted)[number]; n: number; late: boolean }>();
    for (const t of sorted) {
      const row = byPatient.get(t.patientId);
      const late = Date.parse(t.scheduledAt) < now;
      if (row) { row.n += 1; row.late = row.late || late; } else byPatient.set(t.patientId, { first: t, n: 1, late });
    }
    const items: WidgetItem[] = [...byPatient.values()].map(({ first, n, late }) => {
      const drug = drugs.get(first.orderId);
      return {
        id: first.patientId,
        label: names.get(first.patientId) ?? dt(language, 'Unknown patient'),
        detail: [
          drug,
          `${late ? `${dt(language, 'Overdue')} ` : ''}${hhmm(first.scheduledAt, language)}`,
          n > 1 ? dt(language, '{n} doses', n) : '',
        ].filter(Boolean).join(' · '),
        tone: late ? 'critical' : 'warn',
        quickViewKind: 'patient',
      };
    });
    return {
      count: sorted.length,
      items,
      tone: sorted.length ? (overdue > 0 ? 'critical' : 'warn') : undefined,
      sub: dt(language, '{n} overdue', overdue),
    };
  },
  offline: () => ({ count: null, display: '—', sub: dt(language, 'Available when the eMAR module is on.') }),
});

/** Open SBAR handovers waiting for the incoming nurse (GET /outpatient-clinical/handovers?status=open). */
export const handoverSpec = (language?: string): WidgetSpec => ({
  module: 'mobile_practitioner',
  server: async (c) => {
    try {
      const pg = await c.call<{ items: Array<{ id: string; patientId: string; patientName: string; clinicNumber?: string | null; writtenBy: string; writtenAt: string }>; nextCursor?: string | null }>(
        'GET',
        `/api/v1/outpatient-clinical/handovers${qs({ status: 'open', limit: PAGE })}`,
      );
      const seen = new Set<string>();
      const latest = pg.items.filter((h) => (seen.has(h.patientId) ? false : (seen.add(h.patientId), true)));
      return {
        count: pg.items.length,
        more: !!pg.nextCursor,
        tone: pg.items.length ? 'warn' : undefined,
        items: latest.map((h) => ({
          id: h.patientId,
          label: h.patientName,
          detail: `${h.writtenBy} · ${hhmm(h.writtenAt, language)}`,
          tone: 'warn' as const,
          quickViewKind: 'patient' as const,
        })),
      };
    } catch (e) {
      // The handover routes answer 404 while the tenant has not switched them on: say so instead of an error.
      if (toProblemInfo(e).status === 404) return { count: null, display: '—', sub: dt(language, 'Shift handover is not switched on for this facility.') };
      throw e;
    }
  },
  offline: () => ({ count: null, display: '—', sub: dt(language, 'Available when connected to the server.') }),
});

const SHIFT_STATUS: Record<string, [string, string]> = {
  scheduled: ['Scheduled', 'Prévue'],
  active: ['On duty', 'En service'],
  completed: ['Completed', 'Terminée'],
  absent: ['Absent', 'Absent'],
  reassigned: ['Reassigned', 'Réaffectée'],
};

/** The signed-in nurse's shift today (GET /workforce/my-shifts/today, own records only). */
export const myShiftSpec = (language?: string): WidgetSpec => ({
  module: 'workforce',
  server: async (c) => {
    const start = new Date();
    start.setHours(0, 0, 0, 0);
    const end = new Date(start.getTime() + 86_400_000);
    const r = await c.call<{ shift?: { shift: { id: string; startTime: string; endTime: string; assignedArea: string; status: string }; colleagues: string[] } | null }>(
      'GET',
      `/api/v1/workforce/my-shifts/today${qs({ from: start.toISOString(), to: end.toISOString() })}`,
    );
    const s = r.shift;
    if (!s) return { count: null, display: '—', sub: dt(language, 'No shift scheduled today.') };
    return {
      count: 1,
      display: `${hhmm(s.shift.startTime, language)}–${hhmm(s.shift.endTime, language)}`,
      sub: [s.shift.assignedArea, SHIFT_STATUS[s.shift.status] ? tr(language, ...SHIFT_STATUS[s.shift.status]) : s.shift.status].filter(Boolean).join(' · '),
      items: s.colleagues.slice(0, 5).map((name, i) => ({ id: `col-${i}`, label: name, detail: dt(language, 'Colleague on shift') })),
    };
  },
  offline: () => ({ count: null, display: '—', sub: dt(language, 'Available when the workforce module is on.') }),
});

/** Admitted patients for the ward round (ward and bed shown). Server admissions when api.inpatient_acute is ON. */
export const wardRoundSpec = (language?: string): WidgetSpec => ({
  module: 'inpatient_acute',
  server: async (c) => {
    const api = createInpatientApi(c);
    const [adm, wards, beds] = await Promise.all([
      api.listAdmissions({ status: 'admitted', limit: PAGE }),
      api.listWards({ limit: PAGE }).catch(() => ({ items: [] as Array<{ id: string; name: string }>, nextCursor: null })),
      api.listBeds({ limit: PAGE }).catch(() => ({ items: [] as Array<{ id: string; label: string }>, nextCursor: null })),
    ]);
    const wardName = new Map(wards.items.map((w) => [w.id, w.name]));
    const bedLabel = new Map(beds.items.map((b) => [b.id, b.label]));
    return {
      ...listCount(adm.items, (a) => ({
        id: a.patientId,
        label: a.patientName || dt(language, 'Unknown patient'),
        detail: [wardName.get(a.wardId) ?? a.wardId, bedLabel.get(a.bedId) ?? a.bedId].filter(Boolean).join(' · '),
        quickViewKind: 'patient',
      })),
      more: !!adm.nextCursor,
    };
  },
  offline: () => {
    const wardName = new Map(offlineDb.getWards().map((w) => [w.id, w.name]));
    const bedLabel = new Map(offlineDb.getBeds().map((b) => [b.id, b.label]));
    return listCount(
      offlineDb.getAdmissions().filter((a) => a.status === 'admitted'),
      (a) => ({
        id: a.patientId || a.id,
        label: a.patientName,
        detail: [wardName.get(a.wardId) ?? a.wardId, bedLabel.get(a.bedId) ?? a.bedId].filter(Boolean).join(' · '),
        quickViewKind: 'patient',
      }),
    );
  },
});

export const NurseDashboard: React.FC<DashboardProps> = (p) => {
  const L = p.language;
  const snap = useNurseSnapshot();
  const emarOn = useApiFlag('emar');
  const handoverOn = useApiFlag('mobile_practitioner');
  const queue = snap.queue;
  const pendingTriageCount = queue.filter((q) => !q.triaged).length;
  const triagedCount = queue.length - pendingTriageCount;
  const triagePct = queue.length > 0 ? Math.round((triagedCount / queue.length) * 100) : 100;
  const emergencyCnt = queue.filter((q) => q.acuity === 'emergency').length;
  const urgentCnt = queue.filter((q) => q.acuity === 'urgent').length;
  const routineCnt = queue.length - emergencyCnt - urgentCnt;
  const arrivedToday = queue.filter((q) => isToday(q.createdAt)).length;
  const triagedToday = queue.filter((q) => q.triaged && isToday(q.triagedAt)).length;
  const beds = snap.beds;
  const bedPct = beds && beds.total > 0 ? Math.round((beds.occupied / beds.total) * 100) : 0;
  const plus = snap.more ? '+' : '';
  // While loading or after an error the tiles show a dash, never a number from another store.
  const v = (n: number | string) => (snap.loading ? '…' : snap.error ? '—' : `${n}${typeof n === 'number' ? plus : ''}`);
  const sourceHint = snap.error
    ? `${dt(L, 'Could not load this item.')} ${snap.error}`
    : dt(L, snap.source === 'server' ? 'Server data' : 'Offline data');

  return (
    <DashboardShell
      title={dt(L, 'Nurse dashboard')}
      subtitle={tr(L, 'Triage queue, medication rounds, handovers and ward beds.', 'File de triage, tournées de médicaments, relèves et lits.')}
      badge={tr(L, 'Triage & Ward Care', 'Triage et soins')}
      language={L}
      testId="dash-nurse"
      kpiBar={
        <StatGrid columns={4} className="lg:grid-cols-4" testId="kpi-nurse-grid">
          <StatTile
            testId="kpi-nurse-triage"
            label={tr(L, 'Waiting for triage', 'En attente de triage')}
            value={v(pendingTriageCount)}
            hint={snap.loading || snap.error ? sourceHint : tr(L, `${triagedCount} triaged · ${queue.length}${plus} in queue`, `${triagedCount} triés · ${queue.length}${plus} en file`)}
            icon={ClipboardList}
            tone={pendingTriageCount > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('triage')}
          />
          <StatTile
            testId="kpi-nurse-acuity"
            label={tr(L, 'Emergency & urgent', 'Urgences vitales & prioritaires')}
            value={v(emergencyCnt + urgentCnt)}
            hint={snap.loading || snap.error ? sourceHint : tr(L, `${emergencyCnt} emergency · ${urgentCnt} urgent`, `${emergencyCnt} vitales · ${urgentCnt} urgents`)}
            icon={Siren}
            tone={emergencyCnt > 0 ? 'danger' : urgentCnt > 0 ? 'warn' : 'ok'}
            onClick={() => p.onNavigate?.('triage')}
          />
          <StatTile
            testId="kpi-nurse-encounters"
            label={tr(L, 'Triaged today', "Triés aujourd'hui")}
            value={v(triagedToday)}
            hint={snap.loading || snap.error ? sourceHint : tr(L, `${arrivedToday} arrived today`, `${arrivedToday} arrivés aujourd'hui`)}
            icon={HeartPulse}
            tone="info"
            onClick={() => p.onNavigate?.('triage')}
          />
          <StatTile
            testId="kpi-nurse-beds"
            label={tr(L, 'Bed occupancy', 'Occupation des lits')}
            value={beds ? `${bedPct}%` : snap.loading || !snap.bedsError ? '…' : '—'}
            hint={
              beds
                ? tr(L, `${beds.occupied} of ${beds.total}${beds.more ? '+' : ''} beds occupied`, `${beds.occupied} sur ${beds.total}${beds.more ? '+' : ''} lits occupés`)
                : snap.bedsError
                  ? `${dt(L, 'Could not load this item.')} ${snap.bedsError}`
                  : dt(L, 'Loading…')
            }
            icon={BedDouble}
            tone={bedPct > 90 ? 'danger' : bedPct > 75 ? 'warn' : 'info'}
            onClick={() => p.onNavigate?.('ipd')}
          />
        </StatGrid>
      }
      quickActions={
        <QuickActionStrip
          onNavigate={p.onNavigate}
          actions={[
            { id: 'qa-triage', label: tr(L, 'Record triage & vitals', 'Triage et constantes'), tab: 'triage', icon: HeartPulse, primary: true },
            ...(emarOn ? [{ id: 'qa-emar', label: tr(L, 'Medication rounds', 'Tournée des médicaments'), tab: 'emar', icon: Syringe }] : []),
            ...(handoverOn ? [{ id: 'qa-handover', label: tr(L, 'Shift handover', 'Relève de service'), tab: 'handover', icon: ArrowRightLeft }] : []),
            { id: 'qa-ipd', label: tr(L, 'Wards & beds', 'Services et lits'), tab: 'ipd', icon: BedDouble },
          ]}
        />
      }
      analytics={
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
          <div className="lg:col-span-4">
            <RadialGaugeCard
              title={tr(L, 'Triage completion rate', 'Taux de triage complété')}
              subtitle={tr(L, 'Waiting patients with vitals recorded', 'Patients en file avec constantes')}
              valuePct={snap.loading || snap.error ? 0 : triagePct}
              caption={snap.loading || snap.error ? sourceHint : tr(L, `${triagedCount} of ${queue.length}${plus} triaged`, `${triagedCount} sur ${queue.length}${plus} triés`)}
              tone={triagePct < 60 ? 'warn' : 'ok'}
              icon={HeartPulse}
              language={L}
              onClick={() => p.onNavigate?.('triage')}
            />
          </div>
          <div className="lg:col-span-4">
            <DistributionBarCard
              title={tr(L, 'Acuity distribution', 'Répartition de gravité')}
              subtitle={tr(L, 'Patients in the triage queue', 'Patients dans la file de triage')}
              icon={Activity}
              segments={[
                { label: tr(L, 'Emergency', 'Urgence vitale'), count: emergencyCnt, tone: 'danger' },
                { label: tr(L, 'Urgent', 'Urgent'), count: urgentCnt, tone: 'warn' },
                { label: tr(L, 'Routine', 'Routine'), count: routineCnt, tone: 'blue' },
              ]}
            />
          </div>
          <div className="lg:col-span-4">
            <TrendChartCard
              title={tr(L, 'Queue arrivals (7 days)', 'Arrivées en file (7 jours)')}
              subtitle={tr(L, 'Patients in the triage queue, by arrival day', 'Patients de la file de triage, par jour d’arrivée')}
              data={buildSevenDayTrend(queue.map((q) => q.createdAt), L)}
              primaryName={tr(L, 'Arrivals', 'Arrivées')}
              icon={TrendingUp}
            />
          </div>
        </div>
      }
    >
      {render(
        [
          { key: 'triage', title: 'Patients waiting triage', spec: queueSpec(false), tab: 'triage', icon: ClipboardList, quickViewKind: 'patient' },
          { key: 'triaged', title: 'Triaged, waiting for the doctor', spec: queueSpec(true), tab: 'triage', icon: Stethoscope, quickViewKind: 'patient' },
          { key: 'meds', title: 'Medication doses due / overdue', spec: medicationDosesSpec(L), tab: 'emar', icon: Syringe, quickViewKind: 'patient' },
          { key: 'handover', title: 'Handovers to acknowledge', spec: handoverSpec(L), tab: 'handover', icon: ArrowRightLeft, quickViewKind: 'patient' },
          { key: 'my-shift', title: 'My shift today', spec: myShiftSpec(L), tab: 'my-shifts', icon: CalendarDays },
          { key: 'ward', title: 'Admitted patients (ward round)', spec: wardRoundSpec(L), tab: 'ipd', icon: BedDouble, quickViewKind: 'patient' },
        ],
        p,
      )}
    </DashboardShell>
  );
};

// ---- Clinician ----
// One source of truth, as for the nurse: the KPI tiles, gauge and chart read the SAME stores as the widgets beside them. The waiting room
// comes from the server preconsults when api.outpatient_clinical is ON (else the device queue), beds from api.inpatient_acute, results
// from api.diagnostics (completed orders, filtered by the server). No tile ever mixes the device copy with server widgets.

export interface ClinicianQueueRow {
  patientId: string;
  patientName: string;
  clinicNumber: string;
  acuity: Acuity;
  triaged: boolean;
  createdAt: string;
}
export interface ClinicianSnapshot {
  source: 'server' | 'offline';
  loading: boolean;
  error: string | null;
  queue: ClinicianQueueRow[];
  more: boolean;
  beds: { occupied: number; total: number; more: boolean } | null;
  bedsError: string | null;
  labs: { critical: number; review: number; more: boolean } | null;
  labsError: string | null;
}

/** Device copy of the waiting room, normalised like the server rows. */
export function offlineClinicianQueue(): ClinicianQueueRow[] {
  return offlineDb.getPreconsultQueue().map((q) => ({
    patientId: q.patientId,
    patientName: q.patientName,
    clinicNumber: q.clinicNumber,
    acuity: asAcuity(q.triageAcuity),
    triaged: q.vitals != null,
    createdAt: q.createdAt,
  }));
}

const ACUITY_RANK: Record<Acuity, number> = { emergency: 0, urgent: 1, routine: 2 };
/** The next patient for the doctor: the most acute triaged patient, then the longest waiting. Never an arbitrary patient. */
export function nextClinicianPatient(rows: ClinicianQueueRow[]): ClinicianQueueRow | null {
  const ready = rows.filter((r) => r.triaged && r.patientId);
  if (!ready.length) return null;
  return [...ready].sort((a, b) => ACUITY_RANK[a.acuity] - ACUITY_RANK[b.acuity] || a.createdAt.localeCompare(b.createdAt))[0];
}

/** Completed lab results only (the server filters on status): critical not yet verified, and completed awaiting review. */
const clinicianLabFigures = (xs: LabLike[]) => ({ critical: xs.filter(critOpen).length, review: xs.filter(toReview).length });

export function useClinicianSnapshot(): ClinicianSnapshot {
  const opd = useModuleApi('outpatient_clinical', createOutpatientApi);
  const ipd = useModuleApi('inpatient_acute', createInpatientApi);
  const diag = useModuleApi('diagnostics', createDiagnosticsApi);
  const [queueState, setQueueState] = React.useState<{ rows: ClinicianQueueRow[]; more: boolean; loading: boolean; error: string | null }>(
    () => ({ rows: [], more: false, loading: !!opd, error: null }),
  );
  const [bedState, setBedState] = React.useState<{ beds: ClinicianSnapshot['beds']; error: string | null }>({ beds: null, error: null });
  const [labState, setLabState] = React.useState<{ labs: ClinicianSnapshot['labs']; error: string | null }>({ labs: null, error: null });

  React.useEffect(() => {
    if (!opd) {
      setQueueState({ rows: offlineClinicianQueue(), more: false, loading: false, error: null });
      return;
    }
    let on = true;
    setQueueState((s) => ({ ...s, loading: true, error: null }));
    opd.listWaitingPreconsults({ limit: PAGE }).then(
      (pg) => {
        if (!on) return;
        setQueueState({
          rows: pg.items.map((e) => ({
            patientId: e.preconsult.patientId,
            patientName: e.preconsult.patientName,
            clinicNumber: e.preconsult.clinicNumber,
            acuity: asAcuity(e.latestVitals?.acuity ?? e.preconsult.triageAcuity),
            triaged: e.latestVitals != null,
            createdAt: e.preconsult.createdAt,
          })),
          more: !!pg.nextCursor,
          loading: false,
          error: null,
        });
      },
      (e) => {
        if (on) setQueueState({ rows: [], more: false, loading: false, error: toProblemInfo(e).message });
      },
    );
    return () => {
      on = false;
    };
  }, [opd]);

  React.useEffect(() => {
    if (!ipd) {
      const beds = offlineDb.getBeds();
      setBedState({ beds: { occupied: beds.filter((b) => b.status === 'occupied').length, total: beds.length, more: false }, error: null });
      return;
    }
    let on = true;
    setBedState({ beds: null, error: null });
    ipd.listBeds({ limit: PAGE }).then(
      (pg) => {
        if (on)
          setBedState({
            beds: { occupied: pg.items.filter((b) => b.status === 'occupied').length, total: pg.items.length, more: !!pg.nextCursor },
            error: null,
          });
      },
      (e) => {
        if (on) setBedState({ beds: null, error: toProblemInfo(e).message });
      },
    );
    return () => {
      on = false;
    };
  }, [ipd]);

  React.useEffect(() => {
    if (!diag) {
      setLabState({ labs: { ...clinicianLabFigures(offlineDb.getLabOrders() as LabLike[]), more: false }, error: null });
      return;
    }
    let on = true;
    setLabState({ labs: null, error: null });
    diag.listLabOrders({ status: 'completed', limit: PAGE }).then(
      (pg) => {
        if (on) setLabState({ labs: { ...clinicianLabFigures(pg.items as LabLike[]), more: !!pg.nextCursor }, error: null });
      },
      (e) => {
        if (on) setLabState({ labs: null, error: toProblemInfo(e).message });
      },
    );
    return () => {
      on = false;
    };
  }, [diag]);

  return {
    source: opd ? 'server' : 'offline',
    loading: queueState.loading,
    error: queueState.error,
    queue: queueState.rows,
    more: queueState.more,
    beds: bedState.beds,
    bedsError: bedState.error,
    labs: labState.labs,
    labsError: labState.error,
  };
}

/** Lab widgets of the doctor: completed results, filtered by the server (status=completed), not page 1 of every order. */
export const clinicianLabSpec = (pick: (o: LabLike) => boolean, critical = false): WidgetSpec => ({
  module: 'diagnostics',
  server: async (c) => {
    const p = await createDiagnosticsApi(c).listLabOrders({ status: 'completed', limit: PAGE });
    return {
      ...listCount((p.items as LabLike[]).filter(pick), labItem, critical ? 'critical' : undefined),
      more: !!p.nextCursor,
    };
  },
  offline: () =>
    listCount((offlineDb.getLabOrders() as LabLike[]).filter((o) => o.status === 'completed' && pick(o)), labItem, critical ? 'critical' : undefined),
});

/** Most results checked against the acknowledgement loop in one refresh (one GET each). */
export const CRITICAL_ACK_CHECK_LIMIT = 20;

/**
 * Critical results still waiting for a clinician's acknowledgement (closed loop, api.mobile_practitioner). Completed critical results come
 * from the server (status=completed); each one's loop says whether it is acknowledged at its current version and whether this doctor may.
 */
export const criticalAckSpec = (language?: string): WidgetSpec => ({
  module: 'mobile_practitioner',
  server: async (c) => {
    let page: Awaited<ReturnType<ReturnType<typeof createDiagnosticsApi>['listLabOrders']>>;
    try {
      page = await createDiagnosticsApi(c).listLabOrders({ status: 'completed', limit: PAGE });
    } catch (e) {
      if (toProblemInfo(e).status === 404) return { count: null, display: '—', sub: tr(language, 'The laboratory module is not switched on.', 'Le module laboratoire n’est pas activé.') };
      throw e;
    }
    const crit = page.items.filter((o) => isCritical(o as LabLike) && o.status !== 'cancelled');
    const checked = crit.slice(0, CRITICAL_ACK_CHECK_LIMIT);
    const ack = createResultAcknowledgementApi(c);
    let featureOff = false;
    const loops = await Promise.all(
      checked.map((o) =>
        ack.loop(o.id).catch((e) => {
          if (toProblemInfo(e).status === 404) featureOff = true;
          return null; // unknown: kept in the list, never counted as acknowledged
        }),
      ),
    );
    if (featureOff && loops.every((l) => l === null)) {
      return { count: null, display: '—', sub: tr(language, 'Result acknowledgement is not switched on for this facility.', 'L’accusé de réception des résultats n’est pas activé pour cet établissement.') };
    }
    const pending = checked.filter((_, i) => !loops[i]?.acknowledged);
    return {
      ...listCount(
        pending,
        (o) => {
          const loop = loops[checked.indexOf(o)];
          return {
            id: o.id,
            label: `${o.patientName || dt(language, 'Unknown patient')} · ${o.testName}`,
            detail: loop?.canAcknowledge
              ? tr(language, 'You can acknowledge', 'Vous pouvez accuser réception')
              : loop
                ? `${tr(language, 'Ordered by', 'Demandé par')} ${loop.orderingClinician}`
                : tr(language, 'Acknowledgement status unknown', 'État de l’accusé inconnu'),
            tone: 'critical' as const,
            quickViewKind: 'lab' as const,
          };
        },
        'critical',
      ),
      more: !!page.nextCursor || crit.length > checked.length,
    };
  },
  offline: () => ({ count: null, display: '—', sub: tr(language, 'Available when connected to the server.', 'Disponible une fois connecté au serveur.') }),
});

const RX_STATE: Record<string, [string, string]> = {
  ordered: ['Awaiting pharmacist verification', 'En attente de vérification'],
  pharmacist_verified: ['Verified', 'Vérifiée'],
  partially_dispensed: ['Partly dispensed', 'Partiellement délivrée'],
};

/** Prescription orders not yet verified, with the patient's name (never a raw id) and the drugs; a row opens the patient. */
export const clinicianRxSpec = (language?: string): WidgetSpec => ({
  module: 'orders_medication',
  server: async (c) => {
    const p = await createOrderingApi(c).listPrescriptionOrders({ state: 'ordered', limit: PAGE });
    const names = await resolvePatientNames(c, p.items.map((o) => o.patientId));
    return {
      ...listCount(p.items, (o) => {
        const lines = o.lines ?? [];
        const drugs = lines.slice(0, 2).map((l) => l.medicationName).join(', ') + (lines.length > 2 ? ` +${lines.length - 2}` : '');
        return {
          id: o.patientId,
          label: names.get(o.patientId) ?? dt(language, 'Unknown patient'),
          detail: [drugs, RX_STATE[o.state] ? tr(language, ...RX_STATE[o.state]) : o.state].filter(Boolean).join(' · '),
          quickViewKind: 'patient',
        };
      }),
      more: !!p.nextCursor,
    };
  },
  offline: () => {
    const patientsById = new Map(offlineDb.getPatients().map((pt) => [pt.id, pt.fullName]));
    const rows = offlineDb.getEncounters().flatMap((enc) =>
      (enc.prescriptions || [])
        .filter((rx) => !rx.quantityDispensed)
        .map((rx, idx) => ({
          id: enc.patientId || `${enc.id}-rx-${idx}`,
          label: `${patientsById.get(enc.patientId) ?? enc.patientName ?? dt(language, 'Unknown patient')} · ${rx.medicationName}`,
          detail: [rx.dosage, rx.frequency].filter(Boolean).join(' · '),
          tone: 'warn' as const,
          quickViewKind: 'patient' as const,
        })),
    );
    return listCount(rows, (x) => x, 'warn');
  },
});

const REFERRAL_PRIORITY: Record<string, [string, string]> = {
  routine: ['Routine', 'Routine'],
  urgent: ['Urgent', 'Urgent'],
  asap: ['As soon as possible', 'Dès que possible'],
  stat: ['Immediate', 'Immédiat'],
};

/** Referrals waiting for a decision (server only). The device keeps no referral list, and remote consults are not referrals. */
export const clinicianReferralsSpec = (language?: string): WidgetSpec => ({
  module: 'referrals',
  server: async (c) => {
    const xs = await createReferralsApi(c).list({ workflowStatus: 'requested', limit: PAGE });
    const names = await resolvePatientNames(c, xs.map((r) => r.patientId));
    return listCount(
      xs,
      (r) => ({
        id: r.patientId || r.id,
        label: `${names.get(r.patientId) ?? dt(language, 'Unknown patient')} · ${r.recipientName ?? r.targetService ?? r.reason}`,
        detail: REFERRAL_PRIORITY[r.priority] ? tr(language, ...REFERRAL_PRIORITY[r.priority]) : r.priority,
        tone: r.priority === 'stat' ? 'critical' : r.priority === 'routine' ? undefined : 'warn',
        quickViewKind: 'patient',
      }),
      xs.some((r) => r.priority === 'stat') ? 'critical' : xs.some((r) => r.priority !== 'routine') ? 'warn' : undefined,
    );
  },
  offline: () => ({
    count: null,
    display: '—',
    sub: tr(language, 'Referrals are kept on the server: available when the referrals module is on.', 'Les références sont conservées sur le serveur : disponibles quand le module des références est activé.'),
  }),
});

interface QrPatient {
  id: string;
  fullName: string;
  clinicNumber: string;
}

export const ClinicianDashboard: React.FC<DashboardProps> = (p) => {
  const L = p.language;
  const [qrOpen, setQrOpen] = React.useState(false);
  const [qrInput, setQrInput] = React.useState('');
  const [qrError, setQrError] = React.useState<string | null>(null);
  const [qrBusy, setQrBusy] = React.useState(false);
  const [qrMatches, setQrMatches] = React.useState<QrPatient[] | null>(null);
  const patientsApi = useModuleApi('patient_access', createPatientAccessApi);
  const snap = useClinicianSnapshot();
  const today = todayIso();
  const followUps: WidgetSpec = {
    module: 'outpatient_clinical',
    server: async (c) => {
      const pg = await createOutpatientApi(c).listFollowUps({ status: 'pending', limit: PAGE });
      const xs = pg.items.filter((f) => f.dueDate.slice(0, 10) <= today);
      return {
        ...listCount(xs, (f) => ({ id: f.patientId || f.id, label: f.patientName, detail: f.dueDate.slice(0, 10), quickViewKind: 'patient' })),
        more: !!pg.nextCursor,
      };
    },
    offline: () =>
      listCount(
        offlineDb.getFollowUps().filter((f) => f.status === 'pending' && f.dueDate.slice(0, 10) <= today),
        (f) => ({ id: f.patientId || f.id, label: f.patientName, detail: f.dueDate.slice(0, 10), quickViewKind: 'patient' }),
      ),
  };

  const queue = snap.queue;
  const readyForDoctor = queue.filter((q) => q.triaged).length;
  const pendingTriage = queue.length - readyForDoctor;
  const readyEmergency = queue.filter((q) => q.triaged && q.acuity === 'emergency').length;
  const readyUrgent = queue.filter((q) => q.triaged && q.acuity === 'urgent').length;
  const readyPct = queue.length > 0 ? Math.round((readyForDoctor / queue.length) * 100) : 0;
  const plus = snap.more ? '+' : '';
  const v = (n: number) => (snap.loading ? '…' : snap.error ? '—' : `${n}${plus}`);
  const sourceHint = snap.error
    ? `${dt(L, 'Could not load this item.')} ${snap.error}`
    : dt(L, snap.source === 'server' ? 'Server data' : 'Offline data');
  const queueHint = (text: string) => (snap.loading || snap.error ? sourceHint : text);
  const beds = snap.beds;
  const bedPct = beds && beds.total > 0 ? Math.round((beds.occupied / beds.total) * 100) : 0;
  const labs = snap.labs;
  const labPlus = labs?.more ? '+' : '';
  const nextPatient = snap.loading || snap.error ? null : nextClinicianPatient(queue);
  const quickPick = queue.filter((q) => q.triaged && q.patientId).slice(0, 4);

  const openPatient = (pt: QrPatient) => {
    setQrError(null);
    setQrMatches(null);
    setQrOpen(false);
    setQrInput('');
    if (p.onQuickView) {
      p.onQuickView({ kind: 'patient', id: pt.id, title: pt.fullName, subtitle: pt.clinicNumber, targetTab: 'consult' });
    } else {
      p.onNavigate?.('consult');
    }
  };

  const handleQrSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const raw = qrInput.trim();
    const needle = raw.toLowerCase();
    if (!needle) return;
    setQrError(null);
    setQrMatches(null);
    let list: QrPatient[];
    if (patientsApi) {
      // Server mode: the patient registry on the server, never the device copy.
      setQrBusy(true);
      try {
        const pg = await patientsApi.listPatients({ q: raw, limit: 10 });
        list = pg.items.map((pt) => ({ id: pt.id, fullName: pt.fullName, clinicNumber: pt.clinicNumber }));
      } catch (err) {
        setQrError(`${tr(L, 'Patient search failed.', 'La recherche de patient a échoué.')} ${toProblemInfo(err).message}`);
        return;
      } finally {
        setQrBusy(false);
      }
    } else {
      list = offlineDb
        .getPatients()
        .filter((pt) => pt.clinicNumber.toLowerCase() === needle || pt.id.toLowerCase() === needle || pt.fullName.toLowerCase().includes(needle))
        .map((pt) => ({ id: pt.id, fullName: pt.fullName, clinicNumber: pt.clinicNumber }));
    }
    const exact = list.find((pt) => pt.clinicNumber.toLowerCase() === needle || pt.id.toLowerCase() === needle);
    const hit = exact ?? (list.length === 1 ? list[0] : null);
    if (hit) {
      openPatient(hit);
      return;
    }
    if (list.length > 1) {
      setQrMatches(list.slice(0, 10));
      return;
    }
    setQrError(tr(L, 'No patient matched that QR code or clinic number.', 'Aucun patient trouvé pour ce code QR ou numéro de dossier.'));
  };

  const closeQr = () => {
    setQrOpen(false);
    setQrMatches(null);
    setQrError(null);
  };

  return (
    <>
      <DashboardShell
        title={dt(L, 'Clinician dashboard')}
        subtitle={tr(L, 'Triaged consultation queue, critical laboratory escalations, prescriptions, and clinical follow-ups.', 'File de consultation triée, alertes labo critiques, ordonnances et suivis cliniques.')}
        badge={tr(L, 'Clinical Practice', 'Pratique clinique')}
        language={L}
        testId="dash-clinician"
        kpiBar={
          <StatGrid className="xl:grid-cols-4" testId="kpi-clinician-grid">
            <StatTile
              testId="kpi-clinician-encounters"
              label={tr(L, 'Ready for consultation', 'Prêts pour la consultation')}
              value={v(readyForDoctor)}
              hint={queueHint(tr(L, `${readyEmergency} emergency · ${readyUrgent} urgent`, `${readyEmergency} vitales · ${readyUrgent} urgents`))}
              icon={Stethoscope}
              tone={readyEmergency > 0 ? 'danger' : readyUrgent > 0 ? 'warn' : 'info'}
              onClick={() => p.onNavigate?.('consult')}
            />
            <StatTile
              testId="kpi-clinician-triage"
              label={tr(L, 'Waiting for triage', 'En attente de triage')}
              value={v(pendingTriage)}
              hint={queueHint(tr(L, `${queue.length}${plus} in the waiting room`, `${queue.length}${plus} en salle d’attente`))}
              icon={ClipboardList}
              tone={pendingTriage > 0 ? 'warn' : 'ok'}
              onClick={() => p.onNavigate?.('triage')}
            />
            <StatTile
              testId="kpi-clinician-beds"
              label={tr(L, 'Bed occupancy', 'Occupation des lits')}
              value={beds ? `${bedPct}%` : snap.bedsError ? '—' : '…'}
              hint={
                beds
                  ? tr(L, `${beds.occupied} of ${beds.total}${beds.more ? '+' : ''} beds occupied`, `${beds.occupied} sur ${beds.total}${beds.more ? '+' : ''} lits occupés`)
                  : snap.bedsError
                    ? `${dt(L, 'Could not load this item.')} ${snap.bedsError}`
                    : dt(L, 'Loading…')
              }
              icon={BedDouble}
              tone={bedPct > 90 ? 'danger' : bedPct > 75 ? 'warn' : 'info'}
              onClick={() => p.onNavigate?.('ipd')}
            />
            <StatTile
              testId="kpi-clinician-critical-labs"
              label={tr(L, 'Critical lab results', 'Résultats labo critiques')}
              value={labs ? `${labs.critical}${labPlus}` : snap.labsError ? '—' : '…'}
              hint={
                labs
                  ? tr(L, `${labs.review}${labPlus} completed awaiting review`, `${labs.review}${labPlus} terminés à revoir`)
                  : snap.labsError
                    ? `${dt(L, 'Could not load this item.')} ${snap.labsError}`
                    : dt(L, 'Loading…')
              }
              icon={AlertTriangle}
              tone={labs && labs.critical > 0 ? 'danger' : labs && labs.review > 0 ? 'warn' : 'ok'}
              onClick={() => p.onNavigate?.('lab')}
            />
          </StatGrid>
        }
        quickActions={
          <QuickActionStrip
            onNavigate={p.onNavigate}
            actions={[
              { id: 'qa-consult', label: tr(L, 'Open Consultation', 'Ouvrir consultation'), tab: 'consult', icon: Stethoscope, primary: true },
              ...(nextPatient && p.onQuickView
                ? [
                    {
                      id: 'qa-patient-qv',
                      label: tr(L, `Next patient: ${nextPatient.patientName}`, `Patient suivant : ${nextPatient.patientName}`),
                      icon: UserRound,
                      onClick: () =>
                        p.onQuickView?.({
                          kind: 'patient',
                          id: nextPatient.patientId,
                          title: nextPatient.patientName,
                          subtitle: nextPatient.clinicNumber,
                          targetTab: 'consult',
                        }),
                    },
                  ]
                : []),
              { id: 'qa-lab', label: tr(L, 'Lab & Imaging', 'Labo & Imagerie'), tab: 'lab', icon: TestTube2 },
              { id: 'qa-dir', label: tr(L, 'Register Patient', 'Nouveau patient'), tab: 'directory', icon: UserPlus },
            ]}
          />
        }
        analytics={
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
            <div className="lg:col-span-4">
              <RadialGaugeCard
                title={tr(L, 'Waiting room readiness', 'Préparation de la salle d’attente')}
                subtitle={tr(L, 'Waiting patients already triaged', 'Patients en attente déjà triés')}
                valuePct={snap.loading || snap.error ? 0 : readyPct}
                caption={snap.loading || snap.error ? sourceHint : tr(L, `${readyForDoctor} of ${queue.length}${plus} waiting for the doctor`, `${readyForDoctor} sur ${queue.length}${plus} attendent le médecin`)}
                tone={readyForDoctor > 8 ? 'warn' : 'blue'}
                icon={Stethoscope}
                language={L}
                onClick={() => p.onNavigate?.('consult')}
              />
            </div>
            <div className="lg:col-span-8">
              <TrendChartCard
                title={tr(L, 'Waiting room arrivals (7 days)', 'Arrivées en salle d’attente (7 jours)')}
                subtitle={tr(L, 'Patients still waiting, by arrival day', 'Patients encore en attente, par jour d’arrivée')}
                data={buildSevenDayTrend(queue.map((q) => q.createdAt), L)}
                primaryName={tr(L, 'Arrivals', 'Arrivées')}
                icon={TrendingUp}
              />
            </div>
          </div>
        }
      >
        {render(
          [
            { key: 'queue', title: 'My queue (triaged, waiting consult)', spec: queueSpec(true), tab: 'consult', icon: Stethoscope, quickViewKind: 'patient' },
            { key: 'critical-ack', title: tr(L, 'Critical results to acknowledge', 'Résultats critiques à accuser'), spec: criticalAckSpec(L), tab: 'lab', icon: Siren, quickViewKind: 'lab' },
            { key: 'critical', title: 'Critical results', spec: clinicianLabSpec(critOpen, true), tab: 'lab', icon: AlertTriangle, quickViewKind: 'lab' },
            { key: 'results', title: 'Results to review', spec: clinicianLabSpec(toReview), tab: 'lab', icon: TestTube2, quickViewKind: 'lab' },
            { key: 'orders', title: 'Pending prescription orders', spec: clinicianRxSpec(L), tab: 'ordering-desk', icon: ScrollText, quickViewKind: 'patient' },
            { key: 'referrals', title: 'Referrals awaiting decision', spec: clinicianReferralsSpec(L), tab: 'scheduling-desk', icon: Activity, quickViewKind: 'patient' },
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
          setQrMatches(null);
          setQrOpen(true);
        }}
        className="no-print fixed bottom-20 lg:bottom-6 right-5 z-30 inline-flex items-center gap-2 h-12 px-4 rounded-2xl bg-[#1d4f91] text-white text-sm font-semibold shadow-lg hover:bg-[#173f75] transition-colors cursor-pointer"
      >
        <QrCode className="w-4 h-4 shrink-0" aria-hidden="true" />
        <span>{tr(L, 'Scan QR', 'Scanner QR')}</span>
      </button>

      {qrOpen && (
        <Dialog
          title={tr(L, 'Scan Patient QR / Clinic ID', 'Scanner QR / N° Dossier')}
          subtitle={tr(L, 'Scan the card, type a clinic number or name, or pick a patient waiting for you.', 'Scannez la carte, saisissez un numéro de dossier ou un nom, ou choisissez un patient qui vous attend.')}
          icon={QrCode}
          size="max-w-md"
          closeLabel={tr(L, 'Close', 'Fermer')}
          onClose={closeQr}
          testId="clinician-qr-dialog"
        >
          <form onSubmit={handleQrSubmit} className="space-y-3">
            <FormField label={tr(L, 'QR code, clinic number or name', 'Code QR, numéro de dossier ou nom')}>
              {(fp) => (
                <input
                  {...fp}
                  type="text"
                  autoFocus
                  value={qrInput}
                  onChange={(e) => setQrInput(e.target.value)}
                  placeholder={tr(L, 'e.g. MC-2026-001 or patient name…', 'ex. MC-2026-001 ou nom du patient…')}
                  className={`${controlCls} h-10`}
                />
              )}
            </FormField>
            {qrError && <p role="alert" className="text-xs text-red-700">{qrError}</p>}
            {qrMatches && (
              <div className="space-y-1.5" data-testid="clinician-qr-matches">
                <p className="text-xs font-medium text-slate-600">{tr(L, 'Several patients match: choose one.', 'Plusieurs patients correspondent : choisissez-en un.')}</p>
                <ul className="divide-y divide-slate-100 rounded-xl border border-slate-200">
                  {qrMatches.map((pt) => (
                    <li key={pt.id}>
                      <button type="button" onClick={() => openPatient(pt)} className="w-full px-3 py-2 text-left text-sm hover:bg-slate-50 cursor-pointer">
                        <span className="font-medium text-slate-900">{pt.fullName}</span> <span className="text-xs text-slate-500">{pt.clinicNumber}</span>
                      </button>
                    </li>
                  ))}
                </ul>
              </div>
            )}
            {quickPick.length > 0 && (
              <div className="space-y-1.5">
                <p className="text-xs font-medium text-slate-500">{tr(L, 'Waiting for you', 'Vous attendent')}</p>
                <div className="flex flex-wrap gap-1.5">
                  {quickPick.map((q) => (
                    <button
                      key={q.patientId}
                      type="button"
                      onClick={() => openPatient({ id: q.patientId, fullName: q.patientName, clinicNumber: q.clinicNumber })}
                      className="px-2.5 py-1 rounded-lg border border-slate-200 bg-slate-50 hover:border-[#1d4f91]/50 text-xs font-medium text-slate-700 cursor-pointer"
                    >
                      {q.clinicNumber} · {q.patientName}
                    </button>
                  ))}
                </div>
              </div>
            )}
            <div className="flex justify-end gap-2 pt-1">
              <Button tone="plain" size="sm" onClick={closeQr}>{tr(L, 'Cancel', 'Annuler')}</Button>
              <Button type="submit" size="sm" disabled={qrBusy}>{qrBusy ? tr(L, 'Searching…', 'Recherche…') : tr(L, 'Open Patient', 'Ouvrir patient')}</Button>
            </div>
          </form>
        </Dialog>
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
