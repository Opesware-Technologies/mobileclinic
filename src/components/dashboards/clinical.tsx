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
  X,
} from 'lucide-react';
import { offlineDb } from '../../db/offlineSqlEngine';
import { createOutpatientApi } from '../../api/outpatientApi';
import { createDiagnosticsApi } from '../../api/diagnosticsApi';
import { createOrderingApi } from '../../api/orderingApi';
import { createEmarApi, createReferralsApi } from '../../api/clinicalWiringApi';
import { createPharmacyStockApi } from '../../api/pharmacyStockApi';
import { createInpatientApi } from '../../api/inpatientApi';
import { createPatientAccessApi } from '../../api/patientAccessApi';
import { useModuleApi } from '../../api/moduleSource';
import { useApiFlag } from '../../api/apiFlags';
import { qs, toProblemInfo, type Client } from '../../api/apiCommon';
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
