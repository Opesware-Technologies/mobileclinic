/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Operating theatre board (tab `operating-theatre`): the day's theatre list, grouped by room, with case, patient, procedure, surgeon,
 * anaesthetist, case status and the WHO surgical safety checklist (sign in, time out, sign out).
 *
 * Data, server first (nothing is invented; what a record does not carry is shown as "Not recorded"):
 *  - api.theatre ON (admin, clinician): GET /inpatient-acute/theatre/cases and the `who_surgical_safety_checklist` form records of
 *    GET /inpatient-acute/theatre/form-records. The case status is the server's (booked, pre_op, safety_checklist, operation, pacu,
 *    transferred); room, procedure, team and start time come from the case answers; the checklist phases from the checklist answers.
 *  - otherwise (offline / sandbox): theatre-room bookings of the resource planner and, in the sandbox only, the sample theatre cases.
 * Developed by Opes Health Systems
 */
import React, { useMemo, useState } from 'react';
import { CalendarDays, CheckCircle2, ClipboardCheck, DoorOpen, RefreshCw, Scissors } from 'lucide-react';
import type { AppRole, HospitalResource, ResourceBooking } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { isDemoSeedEnabled } from '../db/demoMode.ts';
import { INITIAL_SURGICAL_THEATRE_CASES, type SurgicalTheatreCaseRecord } from '../db/wave2SeedData.ts';
import { collectAll } from '../api/apiCommon';
import { createClinicalApi, getClinicalModule, type ClinicalRow } from '../api/clinicalApi';
import { useApiLoad, useModuleApi } from '../api/dataSourceCommon';
import { Badge, Button, EmptyState, PageHeader, Table, controlCls, type BadgeTone } from './ui/index.tsx';
import { Page, Panel, Segmented, StatGrid, StatTile, Toolbar } from './ui/page.tsx';
import { SearchInput, useDebouncedValue } from './ui/list.tsx';

type Lang = 'en' | 'fr';
const tr = (l: Lang, en: string, fr: string) => (l === 'fr' ? fr : en);

// ---------- model ----------

export type CaseStatus = 'scheduled' | 'pre_op' | 'in_theatre' | 'recovery' | 'done' | 'cancelled';
export const CASE_STATUSES: CaseStatus[] = ['scheduled', 'pre_op', 'in_theatre', 'recovery', 'done', 'cancelled'];
/** A checklist phase: true = recorded as done, false = recorded as not done, null = nothing recorded. */
export type Phase = boolean | null;
export interface WhoChecklist { signIn: Phase; timeOut: Phase; signOut: Phase }

export interface TheatreCase {
  id: string;
  caseCode: string | null;
  room: string | null;
  patientId: string | null;
  patientName: string;
  procedure: string | null;
  surgeon: string | null;
  anaesthetist: string | null;
  status: CaseStatus;
  scheduledAt: string | null;
  checklist: WhoChecklist;
}

const STATUS_META: Record<CaseStatus, { en: string; fr: string; tone: BadgeTone }> = {
  scheduled: { en: 'Scheduled', fr: 'Programmé', tone: 'neutral' },
  pre_op: { en: 'In pre-op', fr: 'En préopératoire', tone: 'warn' },
  in_theatre: { en: 'In theatre', fr: 'Au bloc', tone: 'danger' },
  recovery: { en: 'Recovery', fr: 'Salle de réveil', tone: 'info' },
  done: { en: 'Done', fr: 'Terminé', tone: 'ok' },
  cancelled: { en: 'Cancelled', fr: 'Annulé', tone: 'neutral' },
};

function answer(a: Record<string, unknown>, keys: string[]): unknown {
  for (const k of keys) {
    const v = a[k];
    if (v !== undefined && v !== null && v !== '') return v;
  }
  return undefined;
}
const str = (v: unknown): string | null => (typeof v === 'string' && v.trim() ? v.trim() : typeof v === 'number' ? String(v) : null);
/** A recorded phase: booleans, yes/no, or a completion time (a time means done). Anything else = not recorded. */
export function phase(v: unknown): Phase {
  if (v === true || v === 'true' || v === 'yes' || v === 'done' || v === 'completed') return true;
  if (v === false || v === 'false' || v === 'no') return false;
  if (typeof v === 'string' && !Number.isNaN(Date.parse(v))) return true;
  if (v && typeof v === 'object') {
    const o = v as Record<string, unknown>;
    if ('completed' in o || 'done' in o) return phase(o.completed ?? o.done);
    if (o.completedAt || o.at) return true;
  }
  return null;
}
const SIGN_IN = ['signIn', 'sign_in', 'signInCompleted', 'signInDone', 'whoSignIn', 'whoSignInVerified'];
const TIME_OUT = ['timeOut', 'time_out', 'timeOutCompleted', 'timeOutDone', 'whoTimeOut', 'whoTimeOutVerified'];
const SIGN_OUT = ['signOut', 'sign_out', 'signOutCompleted', 'signOutDone', 'whoSignOut', 'whoSignOutVerified'];
export const checklistFrom = (a: Record<string, unknown>): WhoChecklist => ({
  signIn: phase(answer(a, SIGN_IN)), timeOut: phase(answer(a, TIME_OUT)), signOut: phase(answer(a, SIGN_OUT)),
});
const mergePhase = (a: Phase, b: Phase): Phase => (a === true || b === true ? true : a === false || b === false ? false : null);

/** Server case status onto the board's status; a case the answers mark as cancelled is cancelled. */
export function serverCaseStatus(row: ClinicalRow): CaseStatus {
  const a = row.answers ?? {};
  if (a.cancelled === true || a.status === 'cancelled' || row.outcome === 'cancelled') return 'cancelled';
  switch (row.status) {
    case 'pre_op': return 'pre_op';
    case 'safety_checklist':
    case 'operation': return 'in_theatre';
    case 'pacu': return 'recovery';
    case 'transferred': return 'done';
    default: return 'scheduled';
  }
}

/**
 * Server cases with their WHO checklist: the checklist record of the same case (its reference is the case id or code), else the
 * patient's checklist recorded on the same day; checklist values on the case answers count too.
 */
export function fromServer(cases: ClinicalRow[], forms: ClinicalRow[], names: Map<string, string>): TheatreCase[] {
  const checklists = forms.filter((f) => f.kind === 'who_surgical_safety_checklist');
  return cases.map((row) => {
    const a = row.answers ?? {};
    const caseCode = row.reference ?? str(answer(a, ['caseCode', 'case_code', 'caseNumber']));
    const scheduledAt = str(answer(a, ['scheduledAt', 'scheduled_at', 'scheduledStart', 'startTime', 'start_time', 'plannedStart', 'date']));
    const day = (scheduledAt ?? row.updatedAt ?? '').slice(0, 10);
    const own = checklists.filter((f) => f.reference && (f.reference === row.id || (caseCode && f.reference === caseCode)));
    const linked = own.length ? own : checklists.filter((f) => f.patientId && f.patientId === row.patientId && (f.updatedAt ?? '').slice(0, 10) === day);
    let checklist = checklistFrom(a);
    for (const f of linked) {
      const c = checklistFrom(f.answers ?? {});
      checklist = { signIn: mergePhase(checklist.signIn, c.signIn), timeOut: mergePhase(checklist.timeOut, c.timeOut), signOut: mergePhase(checklist.signOut, c.signOut) };
    }
    return {
      id: row.id,
      caseCode,
      room: str(answer(a, ['room', 'theatreRoom', 'theatre_room', 'theatre', 'operatingRoom', 'orRoom'])),
      patientId: row.patientId,
      patientName: str(answer(a, ['patientName', 'patient_name'])) ?? (row.patientId ? names.get(row.patientId) : undefined) ?? row.patientId ?? '—',
      procedure: str(answer(a, ['procedure', 'procedureName', 'procedure_name', 'operation', 'plannedProcedure'])),
      surgeon: str(answer(a, ['surgeon', 'leadSurgeon', 'lead_surgeon', 'primarySurgeon'])),
      anaesthetist: str(answer(a, ['anaesthetist', 'anesthetist', 'anaesthesiologist', 'anesthesiologist'])),
      status: serverCaseStatus(row),
      scheduledAt,
      checklist,
    };
  });
}

/** Sandbox sample cases. */
export function fromSampleCase(c: SurgicalTheatreCaseRecord): TheatreCase {
  const status: CaseStatus = c.status === 'intra_op' ? 'in_theatre' : c.status === 'pacu_recovery' ? 'recovery' : c.status === 'completed' ? 'done' : 'pre_op';
  return {
    id: c.id, caseCode: c.caseCode, room: c.theatreRoom, patientId: c.patientId, patientName: c.patientName, procedure: c.procedureName,
    surgeon: c.leadSurgeon, anaesthetist: c.anaesthetist, status, scheduledAt: c.scheduledAt,
    checklist: { signIn: c.whoSignInVerified, timeOut: c.whoTimeOutVerified, signOut: c.whoSignOutVerified },
  };
}

export const isTheatreRoom = (r: Pick<HospitalResource, 'name' | 'category' | 'location'>) =>
  r.category === 'room' && /theat|bloc|op[ée]rat|surg|chirurg|\bOR\b|\bOT\b/i.test(`${r.name} ${r.location}`);

/** Resource-planner bookings of theatre rooms: a scheduled (or cancelled) slot; team and checklist are not part of a booking. */
export function fromBookings(resources: HospitalResource[], bookings: ResourceBooking[], names: Map<string, string>): TheatreCase[] {
  const rooms = new Map(resources.filter(isTheatreRoom).map((r) => [r.id, r]));
  return bookings.filter((b) => rooms.has(b.resourceId)).map((b) => ({
    id: b.id, caseCode: null, room: rooms.get(b.resourceId)!.name, patientId: b.patientId ?? null,
    patientName: (b.patientId && names.get(b.patientId)) || b.patientId || '—', procedure: b.purpose || null,
    surgeon: b.bookedBy || null, anaesthetist: null, status: b.status === 'cancelled' ? 'cancelled' : 'scheduled',
    scheduledAt: b.startTime, checklist: { signIn: null, timeOut: null, signOut: null },
  }));
}

export const localDay = (iso: string | null): string | null => {
  if (!iso) return null;
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso.slice(0, 10) || null;
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
};
export const todayLocal = (now = Date.now()) => localDay(new Date(now).toISOString())!;

const timeOf = (iso: string | null, l: Lang) => {
  if (!iso) return null;
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? null : d.toLocaleTimeString(l === 'fr' ? 'fr-FR' : 'en-GB', { hour: '2-digit', minute: '2-digit' });
};

/** Room groups in name order (cases without a room last), each sorted by start time. */
export function groupByRoom(cases: TheatreCase[]): Array<{ room: string | null; cases: TheatreCase[] }> {
  const m = new Map<string | null, TheatreCase[]>();
  for (const c of cases) m.set(c.room, [...(m.get(c.room) ?? []), c]);
  return [...m.entries()]
    .sort(([a], [b]) => (a === null ? 1 : b === null ? -1 : a.localeCompare(b)))
    .map(([room, list]) => ({ room, cases: list.sort((x, y) => (x.scheduledAt ?? '9').localeCompare(y.scheduledAt ?? '9')) }));
}

/** The checklist is complete once all three phases are recorded as done. */
export const checklistComplete = (c: WhoChecklist) => c.signIn === true && c.timeOut === true && c.signOut === true;
/** A case past sign in / time out without that phase recorded as done. */
export function checklistGap(c: TheatreCase): boolean {
  if (c.status === 'in_theatre') return c.checklist.signIn !== true;
  if (c.status === 'recovery' || c.status === 'done') return !checklistComplete(c.checklist);
  return false;
}

// ---------- screen ----------

export interface OperatingTheatreBoardProps {
  language: Lang;
  roles: readonly AppRole[];
  /** Fixed clock for tests. */
  now?: number;
}

const theatreDef = getClinicalModule('theatre');
const CASES = theatreDef?.collections.find((c) => c.id === 'cases');

const PhaseMark: React.FC<{ value: Phase; label: string; language: Lang }> = ({ value, label, language }) => {
  const state = value === true ? tr(language, 'done', 'fait') : value === false ? tr(language, 'not done', 'non fait') : tr(language, 'not recorded', 'non renseigné');
  const cls = value === true ? 'bg-emerald-50 text-emerald-800 border-emerald-200' : value === false ? 'bg-red-50 text-red-800 border-red-200' : 'bg-white text-slate-500 border-slate-200 border-dashed';
  return (
    <span className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-md border text-xs font-medium whitespace-nowrap ${cls}`} title={`${label}: ${state}`}>
      {value === true && <CheckCircle2 className="w-3.5 h-3.5" aria-hidden="true" />}
      {label}<span className="sr-only">: {state}</span>
    </span>
  );
};

export const WhoChecklistMarks: React.FC<{ checklist: WhoChecklist; language: Lang }> = ({ checklist, language }) => (
  <span className="inline-flex flex-wrap gap-1" data-testid="who-checklist">
    <PhaseMark value={checklist.signIn} label={tr(language, 'Sign in', 'Accueil')} language={language} />
    <PhaseMark value={checklist.timeOut} label={tr(language, 'Time out', 'Pause')} language={language} />
    <PhaseMark value={checklist.signOut} label={tr(language, 'Sign out', 'Sortie')} language={language} />
  </span>
);

export const OperatingTheatreBoard: React.FC<OperatingTheatreBoardProps> = ({ language, roles, now }) => {
  const L = (en: string, fr: string) => tr(language, en, fr);
  const [tick, setTick] = useState(0);
  const canRead = !!CASES && roles.some((r) => CASES.read.includes(r));
  const api = useModuleApi('theatre', (c) => (theatreDef ? createClinicalApi(c, theatreDef) : null));
  const readApi = canRead ? api : null;
  const server = useApiLoad<{ cases: ClinicalRow[]; forms: ClinicalRow[] }>(readApi, readApi ? async () => {
    const [cases, forms] = await Promise.all([
      collectAll((cursor) => readApi.list('cases', { cursor, limit: 200 })),
      collectAll((cursor) => readApi.list('forms', { kind: 'who_surgical_safety_checklist', cursor, limit: 200 })),
    ]);
    return { cases, forms };
  } : null, tick);
  const apiMode = !!readApi;
  const loading = apiMode && !server.data && !server.loadError;

  const allCases = useMemo<TheatreCase[]>(() => {
    const names = new Map(offlineDb.getPatients().map((p) => [p.id, p.fullName] as [string, string]));
    if (apiMode && server.data) return fromServer(server.data.cases, server.data.forms, names);
    return [
      ...(isDemoSeedEnabled() ? INITIAL_SURGICAL_THEATRE_CASES.map(fromSampleCase) : []),
      ...fromBookings(offlineDb.getResources(), offlineDb.getBookings(), names),
    ];
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [apiMode, server.data, tick]);

  const [day, setDay] = useState(() => todayLocal(now));
  const [statusFilter, setStatusFilter] = useState<'all' | CaseStatus>('all');
  const [search, setSearch] = useState('');
  const q = useDebouncedValue(search).trim().toLowerCase();

  const dayCases = useMemo(() => allCases.filter((c) => localDay(c.scheduledAt) === day), [allCases, day]);
  const otherDays = useMemo(() => [...new Set(allCases.map((c) => localDay(c.scheduledAt)).filter((d): d is string => !!d && d !== day))].sort(), [allCases, day]);
  const nearestDay = otherDays.find((d) => d > day) ?? otherDays[otherDays.length - 1];
  const count = (s: CaseStatus) => dayCases.filter((c) => c.status === s).length;
  const active = dayCases.filter((c) => c.status !== 'cancelled');
  const completeLists = active.filter((c) => checklistComplete(c.checklist)).length;
  const gaps = dayCases.filter(checklistGap).length;
  const rooms = new Set(active.map((c) => c.room ?? '')).size;

  const shown = useMemo(() => dayCases
    .filter((c) => statusFilter === 'all' || c.status === statusFilter)
    .filter((c) => !q || [c.patientName, c.procedure, c.surgeon, c.anaesthetist, c.caseCode, c.room].some((v) => v?.toLowerCase().includes(q))),
  [dayCases, statusFilter, q]);
  const groups = groupByRoom(shown);
  const nr = <span className="text-slate-500">{L('Not recorded', 'Non renseigné')}</span>;

  return (
    <Page data-testid="operating-theatre">
      <PageHeader
        title={L('Operating theatre', 'Bloc opératoire')}
        subtitle={apiMode
          ? L('Theatre cases and WHO surgical safety checklists from the server.', 'Interventions et check-lists de sécurité chirurgicale OMS depuis le serveur.')
          : L('Saved copy on this device: theatre-room bookings and recorded theatre cases.', 'Copie enregistrée sur cet appareil : réservations de salles d’opération et interventions enregistrées.')}
        actions={<Button tone="plain" onClick={() => setTick((n) => n + 1)}><RefreshCw className="w-4 h-4" aria-hidden="true" />{L('Refresh', 'Actualiser')}</Button>}
      />

      {server.loadError && (
        <div role="alert" className="p-3 rounded-xl border text-sm bg-amber-50 border-amber-200 text-amber-900">
          {L('Could not load the theatre list from the server', 'Impossible de charger le programme opératoire depuis le serveur')} ({server.loadError}). {L('Showing the saved copy, which may be out of date.', 'La copie enregistrée est affichée et peut ne pas être à jour.')}
        </div>
      )}

      <StatGrid columns={4} ariaLabel={L('Theatre list summary', 'Synthèse du programme opératoire')}>
        <StatTile testId="ot-cases" label={L('Cases on the list', 'Interventions au programme')} value={active.length} icon={Scissors}
          hint={count('cancelled') ? L(`${count('cancelled')} cancelled`, `${count('cancelled')} annulée(s)`) : undefined} />
        <StatTile testId="ot-in-theatre" label={L('In theatre now', 'Au bloc maintenant')} value={count('in_theatre')} icon={DoorOpen} tone={count('in_theatre') ? 'info' : 'neutral'} onClick={() => setStatusFilter('in_theatre')} />
        <StatTile testId="ot-checklists" label={L('WHO checklists complete', 'Check-lists OMS complètes')} value={`${completeLists}/${active.length}`} icon={ClipboardCheck}
          tone={gaps ? 'danger' : 'ok'} hint={gaps ? L(`${gaps} case(s) past a step without it recorded`, `${gaps} intervention(s) sans étape enregistrée`) : undefined} />
        <StatTile testId="ot-rooms" label={L('Rooms in use', 'Salles utilisées')} value={rooms} icon={CalendarDays} />
      </StatGrid>

      <Segmented
        label={L('Case status', 'Statut de l’intervention')}
        value={statusFilter}
        onChange={setStatusFilter}
        options={[
          { value: 'all', label: L('All', 'Toutes'), count: dayCases.length },
          ...CASE_STATUSES.map((s) => ({ value: s, label: L(STATUS_META[s].en, STATUS_META[s].fr), count: count(s) })),
        ]}
      />

      <Panel>
        <Toolbar>
          <SearchInput value={search} onChange={setSearch} label={L('Search patient, procedure, surgeon or room', 'Rechercher patient, intervention, chirurgien ou salle')} />
          <input type="date" aria-label={L('List date', 'Date du programme')} className={`${controlCls} w-auto h-10`} value={day} onChange={(e) => e.target.value && setDay(e.target.value)} />
          {day !== todayLocal(now) && <Button tone="plain" onClick={() => setDay(todayLocal(now))}>{L('Today', 'Aujourd’hui')}</Button>}
        </Toolbar>

        {loading ? (
          <p className="text-sm text-slate-600 py-6" aria-busy="true">{L('Loading the theatre list…', 'Chargement du programme…')}</p>
        ) : groups.length === 0 ? (
          <EmptyState
            icon={<Scissors className="w-6 h-6" />}
            title={dayCases.length ? L('No case matches these filters', 'Aucune intervention ne correspond à ces filtres') : L('No case on the list for this day', 'Aucune intervention au programme ce jour')}
            body={!dayCases.length && nearestDay ? L(`Cases are recorded on ${otherDays.length} other day(s).`, `Des interventions sont enregistrées sur ${otherDays.length} autre(s) jour(s).`) : undefined}
            action={!dayCases.length && nearestDay
              ? <Button tone="plain" size="sm" onClick={() => setDay(nearestDay)}>{L(`Open ${nearestDay}`, `Ouvrir le ${nearestDay}`)}</Button>
              : dayCases.length ? <Button tone="plain" size="sm" onClick={() => { setStatusFilter('all'); setSearch(''); }}>{L('Clear filters', 'Effacer les filtres')}</Button> : undefined}
          />
        ) : (
          <div className="space-y-5">
            {groups.map((g) => (
              <section key={g.room ?? '—'} aria-label={g.room ?? L('Room not recorded', 'Salle non renseignée')} data-testid="ot-room">
                <h3 className="text-sm font-semibold text-slate-900 mb-2 flex items-center gap-2">
                  <DoorOpen className="w-4 h-4 text-[#1d4f91]" aria-hidden="true" />
                  {g.room ?? L('Room not recorded', 'Salle non renseignée')}
                  <span className="text-xs font-normal text-slate-500">{g.cases.length} {L('case(s)', 'intervention(s)')}</span>
                </h3>
                <Table label={g.room ?? L('Room not recorded', 'Salle non renseignée')}>
                  <thead>
                    <tr>
                      <th scope="col">{L('Time', 'Heure')}</th>
                      <th scope="col">{L('Case', 'Intervention')}</th>
                      <th scope="col">{L('Patient', 'Patient')}</th>
                      <th scope="col">{L('Procedure', 'Acte')}</th>
                      <th scope="col">{L('Surgeon', 'Chirurgien')}</th>
                      <th scope="col">{L('Anaesthetist', 'Anesthésiste')}</th>
                      <th scope="col">{L('Status', 'Statut')}</th>
                      <th scope="col">{L('WHO checklist', 'Check-list OMS')}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {g.cases.map((c) => (
                      <tr key={c.id} data-testid="ot-row" className={c.status === 'cancelled' ? 'opacity-60' : undefined}>
                        <td className="whitespace-nowrap tabular-nums">{timeOf(c.scheduledAt, language) ?? nr}</td>
                        <td className="whitespace-nowrap">{c.caseCode ?? nr}</td>
                        <td className="font-medium text-slate-900">{c.patientName}</td>
                        <td className="min-w-48">{c.procedure ?? nr}</td>
                        <td>{c.surgeon ?? nr}</td>
                        <td>{c.anaesthetist ?? nr}</td>
                        <td><Badge tone={STATUS_META[c.status].tone}>{L(STATUS_META[c.status].en, STATUS_META[c.status].fr)}</Badge></td>
                        <td>
                          <WhoChecklistMarks checklist={c.checklist} language={language} />
                          {checklistGap(c) && <div className="mt-1"><Badge tone="danger">{L('Step missing', 'Étape manquante')}</Badge></div>}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </Table>
              </section>
            ))}
          </div>
        )}
      </Panel>
    </Page>
  );
};

export default OperatingTheatreBoard;
