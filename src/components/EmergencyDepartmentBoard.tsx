/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Emergency department tracking board (tab `ed-board`): every patient currently in the ED with triage colour, time since arrival,
 * location, assigned clinician and where they are in the visit (waiting / in treatment / awaiting results / disposition).
 *
 * Data, server first (nothing is invented; a value the record does not carry is shown as "Not recorded"):
 *  - api.emergency ON and the role may read ED visits (admin, clinician, triage nurse): GET /outpatient-clinical/emergency/visits. The status
 *    is the server's (arrival, triage, bay, treatment, disposition); triage colour, bay, clinician and arrival time come from the visit answers.
 *  - a role that may not read ED visits with api.outpatient_clinical ON: the patient-queue tickets of the ED service points. A queue ticket
 *    carries no triage field, so those rows show "Not triaged" (the colour is only ever read from an ED visit).
 *  - Rows open the patient quick view when the screen is given onQuickView.
 *  - Actions (clinician only, as the server allows; the triage nurse reads): open a visit, set the triage colour, assign the clinician, move
 *    the visit one step on the server's flow and record the disposition (src/api/emergencyApi.ts, dialogs in ./ed). An "admitted"
 *    disposition calls onRequestAdmission(patientId) when the screen is given it.
 *  - otherwise (offline / sandbox): the offline engine's waiting triage queue, the patients' pending lab orders and, in the sandbox only,
 *    the sample ED bays.
 * Developed by Opes Health Systems
 */
import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { ArrowRight, BedDouble, Clock, LogOut, Palette, Plus, RefreshCw, Siren, Timer, UserCheck, Users } from 'lucide-react';
import type { AppRole, LabOrderRequest, TriageAcuity } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { isDemoSeedEnabled } from '../db/demoMode.ts';
import { INITIAL_EMERGENCY_BAYS, type EmergencyBayRecord } from '../db/wave2SeedData.ts';
import { collectAll } from '../api/apiCommon';
import type { ClinicalRow } from '../api/clinicalApi';
import {
  ARRIVAL_MODE_KEYS, ARRIVED_KEYS, CLINICIAN_READ_KEYS, COMPLAINT_KEYS, ED_READ_ROLES, ED_VISITS, LOCATION_KEYS, PATIENT_NAME_KEYS, TRIAGE_KEYS,
  canStepEd, canWriteEd, createEmergencyApi, nextEdStep, stepIsDisposition,
} from '../api/emergencyApi';
import { createSchedulingApi, type QueueTicket } from '../api/schedulingApi';
import { useApiLoad, useModuleApi } from '../api/dataSourceCommon';
import { Badge, Button, EmptyState, PageHeader, Table, controlCls, type BadgeTone } from './ui/index.tsx';
import { Page, Panel, Segmented, StatGrid, StatTile, Toolbar } from './ui/page.tsx';
import type { QuickViewPayload } from './ui/QuickViewDrawer.tsx';
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list.tsx';
import { ACUITY_META, ARRIVAL_LABEL, DISPOSITION_LABEL, ED_STEP_LABEL, labelOf, targetText, type Acuity } from './ed/edModel';
import { AssignDialog, DispositionDialog, NewEdVisitDialog, NextStepDialog, TriageDialog } from './ed/EdVisitDialogs';
import { tr, useSignedInUser, type Lang, type SignedInUser } from './ed/boardShared';

export { ACUITY_META, type Acuity };

// ---------- model ----------

export type EdStatus = 'waiting' | 'in_treatment' | 'awaiting_results' | 'disposition';
export const ED_STATUSES: EdStatus[] = ['waiting', 'in_treatment', 'awaiting_results', 'disposition'];

export interface EdPatient {
  id: string;
  patientId: string | null;
  patientName: string;
  acuity: Acuity;
  arrivedAt: string | null;
  location: string | null;
  clinician: string | null;
  status: EdStatus;
  complaint: string | null;
  outcome: string | null;
  /** The server's own step (arrival, triage, bay, treatment, disposition); ED visits only. */
  step?: string | null;
  arrivalMode?: string | null;
}
const ACUITY_ORDER: Acuity[] = [1, 2, 3, 4, 5, 0];

const STATUS_LABEL: Record<EdStatus, { en: string; fr: string; tone: BadgeTone }> = {
  waiting: { en: 'Waiting', fr: 'En attente', tone: 'warn' },
  in_treatment: { en: 'In treatment', fr: 'En soins', tone: 'info' },
  awaiting_results: { en: 'Awaiting results', fr: 'Attente de résultats', tone: 'neutral' },
  disposition: { en: 'Disposition', fr: 'Orientation', tone: 'ok' },
};

/** Reads the first present, non-empty answer among several spellings (the visit answers are free JSON). */
function answer(a: Record<string, unknown>, keys: string[]): unknown {
  for (const k of keys) {
    const v = a[k];
    if (v !== undefined && v !== null && v !== '') return v;
  }
  return undefined;
}
const str = (v: unknown): string | null => (typeof v === 'string' && v.trim() ? v.trim() : typeof v === 'number' ? String(v) : null);
const truthy = (v: unknown) => v === true || v === 'true' || v === 'yes' || v === 1;

/** Maps a recorded triage value (colour, 1-5 level, or the 3-level pre-consult acuity) onto the board scale; unknown = 0. */
export function toAcuity(v: unknown): Acuity {
  if (typeof v === 'number' && Number.isInteger(v) && v >= 1 && v <= 5) return v as Acuity;
  const s = typeof v === 'string' ? v.trim().toLowerCase().replace(/[\s-]+/g, '_') : '';
  if (!s) return 0;
  if (/^[1-5]$/.test(s)) return Number(s) as Acuity;
  if (['red', 'rouge', 'immediate', 'resuscitation', 'emergency', 'esi_1', 'p1'].includes(s)) return 1;
  if (['orange', 'very_urgent', 'tres_urgent', 'esi_2', 'p2'].includes(s)) return 2;
  if (['yellow', 'jaune', 'urgent', 'esi_3', 'p3'].includes(s)) return 3;
  if (['green', 'vert', 'standard', 'routine', 'less_urgent', 'esi_4', 'p4'].includes(s)) return 4;
  if (['blue', 'bleu', 'non_urgent', 'esi_5', 'p5'].includes(s)) return 5;
  return 0;
}

/** Pre-consult acuity (3 levels) onto the 5-level board scale. */
export const preconsultAcuity = (a: TriageAcuity): Acuity => (a === 'emergency' ? 1 : a === 'urgent' ? 3 : 4);

/** One ED visit from the server. The status is the server's; nothing else is computed. */
export function fromVisit(row: ClinicalRow): EdPatient {
  const a = row.answers ?? {};
  let status: EdStatus;
  if (row.status === 'disposition') status = 'disposition';
  else if (row.status === 'bay' || row.status === 'treatment') {
    status = row.status === 'treatment' && truthy(answer(a, ['awaitingResults', 'awaiting_results', 'resultsPending', 'results_pending'])) ? 'awaiting_results' : 'in_treatment';
  } else status = 'waiting';
  return {
    id: row.id,
    patientId: row.patientId,
    patientName: str(answer(a, PATIENT_NAME_KEYS)) ?? row.reference ?? row.patientId ?? row.id,
    acuity: toAcuity(answer(a, TRIAGE_KEYS)),
    arrivedAt: str(answer(a, ARRIVED_KEYS)),
    location: str(answer(a, LOCATION_KEYS)),
    clinician: str(answer(a, CLINICIAN_READ_KEYS)),
    status,
    complaint: str(answer(a, COMPLAINT_KEYS)),
    outcome: row.outcome ?? null,
    step: row.status,
    arrivalMode: str(answer(a, ARRIVAL_MODE_KEYS)),
  };
}

/** Queue tickets of the ED service points (codes containing ED / EMERG / URG). Waiting time is the server's. */
export const isEdServicePoint = (code: string | undefined) => !!code && /(^|[^a-z])(ed|er|ae)([^a-z]|$)|emerg|urgen|urg/i.test(code);
export function fromTicket(t: QueueTicket, now: number): EdPatient | null {
  const s = (t.status ?? '').toLowerCase();
  if (['exited', 'exit', 'done', 'served_out', 'cancelled', 'closed', 'completed', 'no_show'].includes(s)) return null;
  const status: EdStatus = s === 'waiting' || s === 'queued' || s === 'checked_in' ? 'waiting' : s === 'routed' ? 'disposition' : 'in_treatment';
  const wait = typeof t.waitMinutes === 'number' ? t.waitMinutes : null;
  return {
    id: t.id,
    patientId: t.patientId ?? null,
    patientName: t.label ?? t.token ?? t.patientId ?? t.id,
    // QueueTicket has no triage field: the colour is read from ED visits only, never guessed from a ticket.
    acuity: 0,
    arrivedAt: wait !== null ? new Date(now - wait * 60_000).toISOString() : null,
    location: t.servicePointCode ?? null,
    clinician: null,
    status,
    complaint: null,
    outcome: null,
  };
}

const pendingLab = (orders: LabOrderRequest[], patientId: string, since: string | null) =>
  orders.some((o) => o.patientId === patientId && (o.status === 'pending' || o.status === 'in_progress') && (!since || o.requestedAt >= since));

/**
 * Offline board: the waiting triage queue (a saved consultation removes a patient from it) and, in the sandbox only, the sample ED bays.
 * A patient in a bay with a pending lab order is "awaiting results".
 */
export function offlineBoard(input: {
  queue: Array<{ id: string; patientId: string; patientName: string; triageAcuity: TriageAcuity; createdAt: string; reasonForVisit: string }>;
  bays: EmergencyBayRecord[];
  labOrders: LabOrderRequest[];
}): EdPatient[] {
  const out: EdPatient[] = [];
  const inBay = new Set(input.bays.map((b) => b.patientId));
  for (const b of input.bays) {
    const status: EdStatus = b.status === 'ready_for_transfer' ? 'disposition' : pendingLab(input.labOrders, b.patientId, null) ? 'awaiting_results' : 'in_treatment';
    out.push({
      id: b.id, patientId: b.patientId, patientName: b.patientName, acuity: toAcuity(b.acuityLevel), arrivedAt: b.updatedAt,
      location: b.bayCode, clinician: b.assignedNurse || null, status, complaint: b.chiefComplaint, outcome: null,
    });
  }
  for (const q of input.queue) {
    if (inBay.has(q.patientId)) continue;
    out.push({
      id: q.id, patientId: q.patientId, patientName: q.patientName, acuity: preconsultAcuity(q.triageAcuity), arrivedAt: q.createdAt,
      location: null, clinician: null, status: 'waiting', complaint: q.reasonForVisit || null, outcome: null,
    });
  }
  return out;
}

export const minutesSince = (iso: string | null, now: number): number | null => {
  if (!iso) return null;
  const t = Date.parse(iso);
  return Number.isFinite(t) ? Math.max(0, Math.floor((now - t) / 60_000)) : null;
};

export function formatDuration(min: number | null, l: Lang): string {
  if (min === null) return tr(l, 'Not recorded', 'Non renseigné');
  if (min < 60) return `${min} min`;
  if (min < 24 * 60) return `${Math.floor(min / 60)} h ${String(min % 60).padStart(2, '0')}`;
  const d = Math.floor(min / (24 * 60));
  return `${d} ${tr(l, 'd', 'j')} ${Math.floor((min % (24 * 60)) / 60)} h`;
}

/** Waiting longer than the colour's target time to be seen. */
export const overTarget = (p: EdPatient, now: number) => {
  const target = ACUITY_META[p.acuity].targetMin;
  const m = minutesSince(p.arrivedAt, now);
  return p.status === 'waiting' && target !== null && m !== null && m > target;
};

/** Sicker first, then longest wait first. */
export const boardOrder = (a: EdPatient, b: EdPatient) =>
  (a.acuity || 9) - (b.acuity || 9) || (a.arrivedAt ?? '9').localeCompare(b.arrivedAt ?? '9');

// ---------- screen ----------

export interface EmergencyDepartmentBoardProps {
  language: Lang;
  roles: readonly AppRole[];
  /** Fixed clock for tests. */
  now?: number;
  /** Opens the patient quick view (App passes its drawer opener); rows are not clickable without it. */
  onQuickView?: (item: QuickViewPayload) => void;
  /** Called with the patient id after an "admitted" disposition (and from the row of an admitted visit): App opens the admission request. */
  onRequestAdmission?: (patientId: string) => void;
  /** The signed-in user for "assign to me"; default: the AuthProvider's user (none without a provider). */
  currentUser?: SignedInUser | null;
}

const VISITS = ED_VISITS;
/**
 * Roles the server lets read ED visits: the generated list plus the triage nurse, whom GET /outpatient-clinical/emergency/visits now admits
 * (src/test/resources/authz/expected-roles.json); the union is harmless once the generated registry lists the nurse too.
 */
export const ED_VISIT_READ_ROLES: readonly string[] = ED_READ_ROLES;

type EdDialog =
  | { kind: 'new' }
  | { kind: 'triage' | 'assign' | 'disposition'; row: ClinicalRow; name: string }
  | { kind: 'next'; row: ClinicalRow; name: string; to: string };

export const AcuitySwatch: React.FC<{ acuity: Acuity; language: Lang; withLabel?: boolean }> = ({ acuity, language, withLabel = true }) => {
  const m = ACUITY_META[acuity];
  return (
    <span className="inline-flex items-center gap-2 whitespace-nowrap" data-testid={`acuity-${acuity}`}>
      <span aria-hidden="true" className={`w-3 h-3 rounded-full shrink-0 ${m.swatch}`} />
      {withLabel ? <span className="text-sm text-slate-800">{tr(language, m.en, m.fr)}</span> : <span className="sr-only">{tr(language, m.en, m.fr)}</span>}
    </span>
  );
};

export const EmergencyDepartmentBoard: React.FC<EmergencyDepartmentBoardProps> = ({ language, roles, now: fixedNow, onQuickView, onRequestAdmission, currentUser }) => {
  const L = (en: string, fr: string) => tr(language, en, fr);
  const [tick, setTick] = useState(0);
  const [clock, setClock] = useState(() => fixedNow ?? Date.now());
  useEffect(() => {
    if (fixedNow !== undefined) return;
    const t = setInterval(() => setClock(Date.now()), 30_000);
    return () => clearInterval(t);
  }, [fixedNow]);
  const now = fixedNow ?? clock;

  const canReadVisits = !!VISITS && roles.some((r) => ED_VISIT_READ_ROLES.includes(r));
  const edApi = useModuleApi('emergency', (c) => (VISITS ? createEmergencyApi(c) : null));
  const queueApi = useModuleApi('outpatient_clinical', createSchedulingApi);
  const visitsApi = canReadVisits ? edApi : null;
  // A role that may not read ED visits gets the ED queue tickets instead.
  const ticketsApi = !canReadVisits ? queueApi : null;

  const visits = useApiLoad<ClinicalRow[]>(visitsApi, visitsApi ? () => collectAll((cursor) => visitsApi.list('visits', { cursor, limit: 200 })) : null, tick);
  const tickets = useApiLoad<QueueTicket[]>(ticketsApi, ticketsApi ? () => collectAll((cursor) => ticketsApi.listTickets({ cursor, limit: 200 })) : null, tick);

  const mode: 'visits' | 'tickets' | 'offline' = visitsApi ? 'visits' : ticketsApi ? 'tickets' : 'offline';
  // Writes: clinician only (expected-roles.json); the triage nurse and admin read. Only on server visits, never on the device copy.
  const writeApi = mode === 'visits' && canWriteEd(roles) ? visitsApi : null;
  const mayStep = !!writeApi && canStepEd(roles);
  const me = useSignedInUser(currentUser);
  const [dialog, setDialog] = useState<EdDialog | null>(null);
  const reload = useCallback(() => { setTick((n) => n + 1); if (fixedNow === undefined) setClock(Date.now()); }, [fixedNow]);
  const closeAndReload = useCallback(() => { setDialog(null); reload(); }, [reload]);
  const rowsById = useMemo(() => new Map((visits.data ?? []).map((r) => [r.id, r] as [string, ClinicalRow])), [visits.data]);
  const knownClinicians = useMemo(() => [...new Set((visits.data ?? []).map((r) => fromVisit(r).clinician).filter((n): n is string => !!n))].sort(), [visits.data]);
  const loadError = mode === 'visits' ? visits.loadError : mode === 'tickets' ? tickets.loadError : null;
  const loading = (mode === 'visits' && !visits.data && !visits.loadError) || (mode === 'tickets' && !tickets.data && !tickets.loadError);

  const patients = useMemo<EdPatient[]>(() => {
    if (mode === 'visits' && visits.data) {
      // A disposed visit stays on the board for 24 hours (boarding, transfer), then leaves it.
      return visits.data.map(fromVisit).filter((p, i) => {
        const row = visits.data![i];
        if (p.status !== 'disposition' || !row.outcomeAt) return true;
        const m = minutesSince(row.outcomeAt, now);
        return m === null || m < 24 * 60;
      });
    }
    if (mode === 'tickets' && tickets.data) {
      return tickets.data.filter((t) => isEdServicePoint(t.servicePointCode)).map((t) => fromTicket(t, now)).filter((p): p is EdPatient => !!p);
    }
    return offlineBoard({
      queue: offlineDb.getPreconsultQueue(),
      bays: isDemoSeedEnabled() ? INITIAL_EMERGENCY_BAYS : [],
      labOrders: offlineDb.getLabOrders(),
    });
    // `tick` reloads the offline copy too.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [mode, visits.data, tickets.data, now, tick]);

  const [search, setSearch] = useState('');
  const q = useDebouncedValue(search).trim().toLowerCase();
  const [statusFilter, setStatusFilter] = useState<'all' | EdStatus>('all');
  const [acuityFilter, setAcuityFilter] = useState<'all' | Acuity>('all');

  const byAcuity = useMemo(() => {
    const m = new Map<Acuity, number>(ACUITY_ORDER.map((a) => [a, 0]));
    for (const p of patients) m.set(p.acuity, (m.get(p.acuity) ?? 0) + 1);
    return m;
  }, [patients]);
  const statusCount = (s: EdStatus) => patients.filter((p) => p.status === s).length;
  const waitingOver = patients.filter((p) => overTarget(p, now)).length;
  const longestWait = patients.filter((p) => p.status === 'waiting').reduce<number | null>((mx, p) => {
    const m = minutesSince(p.arrivedAt, now);
    return m === null ? mx : Math.max(mx ?? 0, m);
  }, null);

  const shown = useMemo(() => patients
    .filter((p) => statusFilter === 'all' || p.status === statusFilter)
    .filter((p) => acuityFilter === 'all' || p.acuity === acuityFilter)
    .filter((p) => !q || [p.patientName, p.complaint, p.location, p.clinician].some((v) => v?.toLowerCase().includes(q)))
    .sort(boardOrder), [patients, statusFilter, acuityFilter, q]);
  const pg = usePagination(shown, { pageSize: 20, resetKey: `${statusFilter}|${acuityFilter}|${q}` });

  const sourceNote = mode === 'visits'
    ? L('Emergency department visits from the server.', 'Passages aux urgences depuis le serveur.')
    : mode === 'tickets'
      ? L('Queue tickets of the emergency service points. Triage colour and clinician are recorded on the ED visit, which your role does not open.', 'Tickets de file des points de service des urgences. La couleur de triage et le soignant figurent sur le passage aux urgences, que votre rôle n’ouvre pas.')
      : L('Saved copy on this device: the waiting triage queue and patients in ED bays.', 'Copie enregistrée sur cet appareil : file de triage en attente et patients en box d’urgence.');

  return (
    <Page data-testid="ed-board">
      <PageHeader
        title={L('Emergency department', 'Service des urgences')}
        subtitle={sourceNote}
        actions={(
          <div className="flex flex-wrap gap-2">
            <Button tone="plain" onClick={reload}><RefreshCw className="w-4 h-4" aria-hidden="true" />{L('Refresh', 'Actualiser')}</Button>
            {writeApi && <Button onClick={() => setDialog({ kind: 'new' })} data-testid="ed-new"><Plus className="w-4 h-4" aria-hidden="true" />{L('New ED visit', 'Nouveau passage')}</Button>}
          </div>
        )}
      />

      {loadError && (
        <div role="alert" className="p-3 rounded-xl border text-sm bg-amber-50 border-amber-200 text-amber-900">
          {L('Could not load the emergency board from the server', 'Impossible de charger le tableau des urgences depuis le serveur')} ({loadError}). {L('Showing the saved copy, which may be out of date.', 'La copie enregistrée est affichée et peut ne pas être à jour.')}
        </div>
      )}

      <StatGrid columns={4} ariaLabel={L('Emergency department summary', 'Synthèse des urgences')}>
        <StatTile testId="ed-total" label={L('Patients in the ED', 'Patients aux urgences')} value={patients.length} icon={Users} />
        <StatTile testId="ed-waiting" label={L('Waiting to be seen', 'En attente de prise en charge')} value={statusCount('waiting')} icon={Clock} tone={statusCount('waiting') ? 'warn' : 'neutral'} onClick={() => setStatusFilter('waiting')} />
        <StatTile testId="ed-over-target" label={L('Over target wait', 'Attente au-delà de la cible')} value={waitingOver} icon={Siren} tone={waitingOver ? 'danger' : 'ok'}
          hint={L('Red now, orange 10 min, yellow 1 h, green and blue 4 h', 'Rouge immédiat, orange 10 min, jaune 1 h, vert et bleu 4 h')} />
        <StatTile testId="ed-longest" label={L('Longest wait', 'Attente la plus longue')} value={longestWait === null ? '—' : formatDuration(longestWait, language)} icon={Timer} />
      </StatGrid>

      <Panel title={L('By triage colour', 'Par couleur de triage')}>
        <Segmented
          label={L('Patients by triage colour', 'Patients par couleur de triage')}
          value={String(acuityFilter) as 'all' | `${Acuity}`}
          onChange={(v) => setAcuityFilter(v === 'all' ? 'all' : (Number(v) as Acuity))}
          options={[
            { value: 'all' as const, label: L('All colours', 'Toutes les couleurs'), count: patients.length },
            ...ACUITY_ORDER.map((a) => ({ value: String(a) as `${Acuity}`, label: L(ACUITY_META[a].en, ACUITY_META[a].fr), count: byAcuity.get(a) ?? 0 })),
          ]}
        />
      </Panel>

      <Segmented
        label={L('Visit stage', 'Étape du passage')}
        value={statusFilter}
        onChange={setStatusFilter}
        options={[
          { value: 'all', label: L('All', 'Tous'), count: patients.length },
          ...ED_STATUSES.map((s) => ({ value: s, label: L(STATUS_LABEL[s].en, STATUS_LABEL[s].fr), count: statusCount(s) })),
        ]}
      />

      <Panel>
        <Toolbar>
          <SearchInput value={search} onChange={setSearch} label={L('Search patient, complaint, bay or clinician', 'Rechercher patient, motif, box ou soignant')} />
          <select aria-label={L('Triage colour', 'Couleur de triage')} className={`${controlCls} w-auto`} value={String(acuityFilter)}
            onChange={(e) => setAcuityFilter(e.target.value === 'all' ? 'all' : (Number(e.target.value) as Acuity))}>
            <option value="all">{L('All colours', 'Toutes les couleurs')}</option>
            {ACUITY_ORDER.map((a) => <option key={a} value={a}>{L(ACUITY_META[a].en, ACUITY_META[a].fr)}</option>)}
          </select>
        </Toolbar>

        {loading ? (
          <p className="text-sm text-slate-600 py-6" aria-busy="true">{L('Loading the board…', 'Chargement du tableau…')}</p>
        ) : shown.length === 0 ? (
          <EmptyState
            icon={<Siren className="w-6 h-6" />}
            title={patients.length ? L('No patient matches these filters', 'Aucun patient ne correspond à ces filtres') : L('No patient in the emergency department', 'Aucun patient aux urgences')}
            body={patients.length ? undefined : L('Patients appear here when they are triaged or an ED visit is opened.', 'Les patients apparaissent ici dès qu’ils sont triés ou qu’un passage aux urgences est ouvert.')}
            action={patients.length ? <Button tone="plain" size="sm" onClick={() => { setStatusFilter('all'); setAcuityFilter('all'); setSearch(''); }}>{L('Clear filters', 'Effacer les filtres')}</Button> : undefined}
          />
        ) : (
          <>
            <Table label={L('Emergency department patients', 'Patients des urgences')} data-testid="ed-table">
              <thead>
                <tr>
                  <th scope="col">{L('Triage', 'Triage')}</th>
                  <th scope="col">{L('Patient', 'Patient')}</th>
                  <th scope="col">{L('Since arrival', 'Depuis l’arrivée')}</th>
                  <th scope="col">{L('Location', 'Emplacement')}</th>
                  <th scope="col">{L('Clinician', 'Soignant')}</th>
                  <th scope="col">{L('Status', 'Statut')}</th>
                  {writeApi && <th scope="col">{L('Actions', 'Actions')}</th>}
                </tr>
              </thead>
              <tbody>
                {pg.pageItems.map((p) => {
                  const m = minutesSince(p.arrivedAt, now);
                  const late = overTarget(p, now);
                  const row = mode === 'visits' ? rowsById.get(p.id) : undefined;
                  const next = row ? nextEdStep(row) : null;
                  const target = ACUITY_META[p.acuity].targetMin;
                  return (
                    <tr key={p.id} data-testid="ed-row" className={p.acuity === 1 ? 'bg-red-50/60' : undefined}>
                      <td><AcuitySwatch acuity={p.acuity} language={language} /></td>
                      <td className="min-w-48">
                        {onQuickView && p.patientId ? (
                          <button type="button" data-testid="ed-row-open"
                            onClick={() => onQuickView({
                              kind: 'patient', id: p.patientId!, title: p.patientName,
                              subtitle: p.complaint ?? undefined,
                              badge: { label: L(ACUITY_META[p.acuity].en, ACUITY_META[p.acuity].fr), tone: p.acuity === 1 ? 'danger' : p.acuity === 2 || p.acuity === 3 ? 'warn' : 'info' },
                              meta: [
                                { label: L('Status', 'Statut'), value: L(STATUS_LABEL[p.status].en, STATUS_LABEL[p.status].fr) },
                                ...(p.step ? [{ label: L('Step', 'Étape'), value: labelOf(ED_STEP_LABEL, p.step, language === 'fr') }] : []),
                                { label: L('Since arrival', 'Depuis l’arrivée'), value: formatDuration(m, language) },
                                ...(p.arrivalMode ? [{ label: L('Arrival mode', 'Mode d’arrivée'), value: labelOf(ARRIVAL_LABEL, p.arrivalMode, language === 'fr') }] : []),
                                ...(p.location ? [{ label: L('Location', 'Emplacement'), value: p.location }] : []),
                                ...(p.clinician ? [{ label: L('Clinician', 'Soignant'), value: p.clinician }] : []),
                                ...(p.outcome ? [{ label: L('Disposition', 'Orientation'), value: labelOf(DISPOSITION_LABEL, p.outcome, language === 'fr') }] : []),
                              ],
                            })}
                            className="font-medium text-[#1d4f91] hover:underline text-left cursor-pointer">
                            {p.patientName}
                          </button>
                        ) : <div className="font-medium text-slate-900">{p.patientName}</div>}
                        {p.complaint && <div className="text-xs text-slate-600 line-clamp-2">{p.complaint}</div>}
                      </td>
                      <td className="whitespace-nowrap tabular-nums">
                        <span className={late ? 'text-red-700 font-semibold' : 'text-slate-800'}>{formatDuration(m, language)}</span>
                        {late && <span className="ml-2"><Badge tone="danger">{L('Over target', 'Hors délai')}</Badge></span>}
                        {p.status === 'waiting' && target !== null && !late && <div className="text-xs text-slate-500">{L('Target', 'Cible')}: {targetText(p.acuity, language === 'fr')}</div>}
                      </td>
                      <td>{p.location ?? <span className="text-slate-500">{p.status === 'waiting' ? L('Waiting area', 'Salle d’attente') : L('Not recorded', 'Non renseigné')}</span>}</td>
                      <td>{p.clinician ?? <span className="text-slate-500">{L('Not assigned', 'Non attribué')}</span>}</td>
                      <td>
                        <Badge tone={STATUS_LABEL[p.status].tone}>{L(STATUS_LABEL[p.status].en, STATUS_LABEL[p.status].fr)}</Badge>
                        {p.step && p.step !== 'disposition' && <div className="text-xs text-slate-500 mt-0.5" data-testid="ed-step">{labelOf(ED_STEP_LABEL, p.step, language === 'fr')}</div>}
                        {p.outcome && <span className="ml-2 text-xs text-slate-600" data-testid="ed-outcome">{labelOf(DISPOSITION_LABEL, p.outcome, language === 'fr')}</span>}
                      </td>
                      {writeApi && (
                        <td className="min-w-56">
                          {row ? (
                            <div className="flex flex-wrap gap-1.5" data-testid="ed-actions">
                              {row.status !== 'disposition' && (
                                <>
                                  <Button size="sm" tone="plain" onClick={() => setDialog({ kind: 'triage', row, name: p.patientName })} aria-label={`${L('Triage colour', 'Couleur de triage')}: ${p.patientName}`}>
                                    <Palette className="w-3.5 h-3.5" aria-hidden="true" />{L('Triage', 'Triage')}
                                  </Button>
                                  <Button size="sm" tone="plain" onClick={() => setDialog({ kind: 'assign', row, name: p.patientName })} aria-label={`${L('Assign clinician', 'Attribuer un soignant')}: ${p.patientName}`}>
                                    <UserCheck className="w-3.5 h-3.5" aria-hidden="true" />{L('Assign', 'Attribuer')}
                                  </Button>
                                </>
                              )}
                              {mayStep && next && (stepIsDisposition(next) ? (
                                <Button size="sm" onClick={() => setDialog({ kind: 'disposition', row, name: p.patientName })} aria-label={`${L('Record disposition', 'Enregistrer l’orientation')}: ${p.patientName}`}>
                                  <LogOut className="w-3.5 h-3.5" aria-hidden="true" />{L('Disposition', 'Orientation')}
                                </Button>
                              ) : (
                                <Button size="sm" onClick={() => setDialog({ kind: 'next', row, name: p.patientName, to: next })} aria-label={`${L('Next step', 'Étape suivante')}: ${p.patientName}`}>
                                  <ArrowRight className="w-3.5 h-3.5" aria-hidden="true" />{labelOf(ED_STEP_LABEL, next, language === 'fr')}
                                </Button>
                              ))}
                              {row.status === 'disposition' && row.outcome === 'admit' && row.patientId && onRequestAdmission && (
                                <Button size="sm" tone="plain" onClick={() => onRequestAdmission(row.patientId!)}>
                                  <BedDouble className="w-3.5 h-3.5" aria-hidden="true" />{L('Request admission', 'Demander l’hospitalisation')}
                                </Button>
                              )}
                            </div>
                          ) : <span className="text-xs text-slate-500">{L('Saved copy: read only', 'Copie enregistrée : lecture seule')}</span>}
                        </td>
                      )}
                    </tr>
                  );
                })}
              </tbody>
            </Table>
            <Pagination {...pg.bar} language={language} />
          </>
        )}
      </Panel>

      {writeApi && dialog?.kind === 'new' && <NewEdVisitDialog language={language} api={writeApi} me={me} now={now} onClose={() => setDialog(null)} onSaved={closeAndReload} onStale={reload} />}
      {writeApi && dialog?.kind === 'triage' && <TriageDialog language={language} api={writeApi} row={rowsById.get(dialog.row.id) ?? dialog.row} patientName={dialog.name} onClose={() => setDialog(null)} onSaved={closeAndReload} onStale={reload} />}
      {writeApi && dialog?.kind === 'assign' && <AssignDialog language={language} api={writeApi} row={rowsById.get(dialog.row.id) ?? dialog.row} patientName={dialog.name} me={me} known={knownClinicians} onClose={() => setDialog(null)} onSaved={closeAndReload} onStale={reload} />}
      {writeApi && dialog?.kind === 'next' && <NextStepDialog language={language} api={writeApi} row={rowsById.get(dialog.row.id) ?? dialog.row} to={dialog.to} patientName={dialog.name} onClose={() => setDialog(null)} onSaved={closeAndReload} onStale={reload} />}
      {writeApi && dialog?.kind === 'disposition' && <DispositionDialog language={language} api={writeApi} row={rowsById.get(dialog.row.id) ?? dialog.row} patientName={dialog.name} onClose={() => setDialog(null)} onSaved={closeAndReload} onStale={reload} onRequestAdmission={onRequestAdmission} />}
    </Page>
  );
};

export default EmergencyDepartmentBoard;
