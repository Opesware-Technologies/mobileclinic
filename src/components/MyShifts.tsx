/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * "My shifts and leave": staff self-service on the roster (server only, /api/v1/workforce/my-*, flag api.workforce). Today's shift with
 * clock in / out (only when the organisation uses it), upcoming shifts with swap or cover requests, hours worked, time-off requests
 * and unavailable days. Own records only; nothing is stored on the device. Same rules and wording as the mobile app (mobile/src/shifts).
 */
import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { CalendarDays, Clock, LogIn, LogOut, RefreshCw, Timer } from 'lucide-react';
import type { AppRole } from '../types/index';
import { useApiRead, useIdempotentWrite, useModuleApi } from '../api/moduleSource';
import { getApiRuntime } from '../api/apiRuntime';
import { newIdempotencyKey, toProblemInfo, type ProblemInfo } from '../api/apiCommon';
import {
  createWorkforceSelfApi, type MyShift, type MyShiftDetail, type MyShiftHours, type SwapOptions, type TimeOffRequest, type Unavailability,
} from '../api/workforceSelfApi';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls, type BadgeTone } from './ui';
import { Dialog, Page, Panel, Segmented, StatGrid } from './ui/page';

type Lang = 'en' | 'fr';
type View = 'shifts' | 'timeoff' | 'availability';
type Api = ReturnType<typeof createWorkforceSelfApi>;

const EN = {
  title: 'My shifts and leave', subtitle: 'Your roster, clock in and out, swaps, time off and the days you cannot work.',
  refresh: 'Refresh', shifts: 'Shifts', timeOff: 'Time off', availability: 'Availability',
  todayShift: "Today's shift", noShiftToday: 'No shift today', upcoming: 'Upcoming shifts', noShifts: 'No upcoming shifts.',
  date: 'Date', time: 'Time', ward: 'Ward / unit', role: 'Role', status: 'Status', actions: 'Actions',
  colleagues: 'On shift with you', noColleagues: 'Nobody else on this shift.',
  clockIn: 'Clock in', clockOut: 'Clock out', clockedIn: 'Clocked in', clockedOut: 'Clocked out', clockOff: 'Clock in / out is not used by your organisation.',
  late: 'Late by {n} min', earlyLeave: 'Left {n} min early',
  st_scheduled: 'Scheduled', st_active: 'In progress', st_completed: 'Completed', st_absent: 'Cancelled', st_reassigned: 'Reassigned',
  onShiftNow: 'On shift now', startsIn: 'Starts in {t}', shiftEnded: 'Shift ended',
  hoursWeek: 'This week', hoursMonth: 'This month', scheduled: 'Scheduled', worked: 'Worked', shiftCount: 'Shifts', hours: 'Hours',
  swap: 'Swap or cover', swapTitle: 'Ask a colleague to swap or cover', swapWith: 'Swap with {name}: {when}', coverBy: 'Ask {name} to cover this shift',
  noColleaguesSameRole: 'No colleague with the same role is on the roster.', reason: 'Reason (optional)', send: 'Send request', requestSent: 'Request sent. Your colleague is notified.',
  chooseOption: 'Choose a colleague.', cancel: 'Cancel', close: 'Close', loading: 'Loading…',
  requestTimeOff: 'Request time off', from: 'From', to: 'To', submit: 'Send request', timeOffList: 'My time-off requests', noTimeOff: 'No time-off requests.',
  dateInvalid: 'Enter both dates, the end not before the start.', timeOffSent: 'Time-off request sent to HR.', cancelRequest: 'Cancel request', cancelled: 'Request cancelled.',
  to_pending: 'Pending', to_approved: 'Approved', to_rejected: 'Not approved', to_cancelled: 'Cancelled', decisionNote: 'HR note',
  markUnavailable: 'Mark a day unavailable', day: 'Day', note: 'Note (optional)', mark: 'Mark unavailable', unavailableDays: 'Days I am unavailable (next 3 months)',
  noUnavailable: 'No unavailable days marked.', availabilityHint: 'HR sees these days when planning the roster.', withdraw: 'Withdraw', withdrawn: 'Day withdrawn.', marked: 'Day marked unavailable.',
  dayRequired: 'Choose a day.',
  offTitle: 'My shifts is not switched on', offBody: 'Your roster comes from the hospital server. An administrator switches on the workforce module for your clinic; until then nothing is sent.',
  noServerTitle: 'My shifts needs the hospital server', noServerBody: 'This device is working on its own copy, so your roster and leave requests are not available here.',
  e403: 'Your role cannot use staff self-service on the server.', e404: 'Not available: the workforce module is not switched on for your clinic, or this record no longer exists.',
  e409: 'The server refused this: ', e412: 'This record changed in the meantime. Refresh and try again.', network: 'The server cannot be reached. Nothing was saved; pressing the button again is safe.',
};
type Key = keyof typeof EN;
const FR: Record<Key, string> = {
  title: 'Mes gardes et congés', subtitle: 'Votre planning, le pointage, les échanges, les congés et les jours où vous ne pouvez pas travailler.',
  refresh: 'Actualiser', shifts: 'Gardes', timeOff: 'Congés', availability: 'Disponibilités',
  todayShift: 'Garde du jour', noShiftToday: 'Pas de garde aujourd’hui', upcoming: 'Gardes à venir', noShifts: 'Aucune garde à venir.',
  date: 'Date', time: 'Horaire', ward: 'Service / unité', role: 'Rôle', status: 'Statut', actions: 'Actions',
  colleagues: 'De garde avec vous', noColleagues: 'Personne d’autre sur cette garde.',
  clockIn: 'Pointer l’arrivée', clockOut: 'Pointer le départ', clockedIn: 'Arrivée pointée', clockedOut: 'Départ pointé', clockOff: 'Le pointage n’est pas utilisé par votre organisation.',
  late: 'En retard de {n} min', earlyLeave: 'Parti(e) {n} min plus tôt',
  st_scheduled: 'Prévue', st_active: 'En cours', st_completed: 'Terminée', st_absent: 'Annulée', st_reassigned: 'Réattribuée',
  onShiftNow: 'En garde', startsIn: 'Commence dans {t}', shiftEnded: 'Garde terminée',
  hoursWeek: 'Cette semaine', hoursMonth: 'Ce mois-ci', scheduled: 'Prévu', worked: 'Effectué', shiftCount: 'Gardes', hours: 'Heures',
  swap: 'Échange ou remplacement', swapTitle: 'Demander un échange ou un remplacement', swapWith: 'Échanger avec {name} : {when}', coverBy: 'Demander à {name} de vous remplacer',
  noColleaguesSameRole: 'Aucun collègue du même rôle au planning.', reason: 'Motif (facultatif)', send: 'Envoyer la demande', requestSent: 'Demande envoyée. Votre collègue est prévenu(e).',
  chooseOption: 'Choisissez un collègue.', cancel: 'Annuler', close: 'Fermer', loading: 'Chargement…',
  requestTimeOff: 'Demander un congé', from: 'Du', to: 'Au', submit: 'Envoyer la demande', timeOffList: 'Mes demandes de congé', noTimeOff: 'Aucune demande de congé.',
  dateInvalid: 'Saisissez les deux dates, la fin pas avant le début.', timeOffSent: 'Demande de congé envoyée aux RH.', cancelRequest: 'Annuler la demande', cancelled: 'Demande annulée.',
  to_pending: 'En attente', to_approved: 'Approuvé', to_rejected: 'Refusé', to_cancelled: 'Annulé', decisionNote: 'Note des RH',
  markUnavailable: 'Marquer un jour indisponible', day: 'Jour', note: 'Note (facultatif)', mark: 'Marquer indisponible', unavailableDays: 'Jours où je suis indisponible (3 prochains mois)',
  noUnavailable: 'Aucun jour d’indisponibilité.', availabilityHint: 'Les RH voient ces jours lors de la planification.', withdraw: 'Retirer', withdrawn: 'Jour retiré.', marked: 'Jour marqué indisponible.',
  dayRequired: 'Choisissez un jour.',
  offTitle: 'Mes gardes n’est pas activé', offBody: 'Votre planning vient du serveur de l’hôpital. Un administrateur active le module ressources humaines pour votre clinique ; d’ici là, rien n’est envoyé.',
  noServerTitle: 'Mes gardes nécessite le serveur de l’hôpital', noServerBody: 'Cet appareil travaille sur sa propre copie : votre planning et vos demandes de congé ne sont pas disponibles ici.',
  e403: 'Votre rôle ne peut pas utiliser le libre-service du personnel sur le serveur.', e404: 'Indisponible : le module ressources humaines n’est pas activé pour votre clinique, ou cet élément n’existe plus.',
  e409: 'Le serveur a refusé : ', e412: 'Cet élément a changé entre-temps. Actualisez puis réessayez.', network: 'Le serveur est injoignable. Rien n’a été enregistré ; vous pouvez réappuyer sans risque.',
};

export function shiftsText(lang: Lang) {
  const d = lang === 'fr' ? FR : EN;
  return (k: Key, vars?: Record<string, string | number>) => {
    let s = d[k];
    if (vars) for (const [a, v] of Object.entries(vars)) s = s.replace(`{${a}}`, String(v));
    return s;
  };
}
type T = ReturnType<typeof shiftsText>;

function problemText(p: ProblemInfo, t: T): string {
  if (p.kind === 'network') return t('network');
  if (p.status === 403) return t('e403');
  if (p.status === 404) return t('e404');
  if (p.status === 412) return t('e412');
  if (p.status === 409 || p.status === 400 || p.status === 422) return `${t('e409')}${p.message}`;
  return p.message;
}

// ---- pure helpers (local time; same rules as mobile/src/shifts/logic.ts) ----
const day0 = (d: Date) => new Date(d.getFullYear(), d.getMonth(), d.getDate());
export const ymd = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
export function dayWindow(now: Date) { const s = day0(now); const e = new Date(s); e.setDate(e.getDate() + 1); return { from: s.toISOString(), to: e.toISOString() }; }
export function weekWindow(now: Date) { const s = day0(now); s.setDate(s.getDate() - ((s.getDay() + 6) % 7)); const e = new Date(s); e.setDate(e.getDate() + 7); return { from: s.toISOString(), to: e.toISOString() }; }
export function monthWindow(now: Date) { return { from: new Date(now.getFullYear(), now.getMonth(), 1).toISOString(), to: new Date(now.getFullYear(), now.getMonth() + 1, 1).toISOString() }; }
/** 450 -> "7 h 30"; 480 -> "8 h". */
export function formatMinutes(m: number): string { const h = Math.floor(m / 60), r = m % 60; return r ? `${h} h ${String(r).padStart(2, '0')}` : `${h} h`; }
function formatIn(min: number, lang: Lang) { if (min < 60) return `${min} min`; if (min < 48 * 60) return `${Math.round(min / 60)} h`; return `${Math.round(min / 1440)} ${lang === 'fr' ? 'j' : 'd'}`; }
const locale = (lang: Lang) => (lang === 'fr' ? 'fr-FR' : 'en-GB');
const timeRange = (s: Pick<MyShift, 'startTime' | 'endTime'>, lang: Lang) => {
  const f = (iso: string) => new Date(iso).toLocaleTimeString(locale(lang), { hour: '2-digit', minute: '2-digit' });
  return `${f(s.startTime)}–${f(s.endTime)}`;
};
const dateLabel = (iso: string, lang: Lang) => new Date(iso).toLocaleDateString(locale(lang), { weekday: 'short', day: 'numeric', month: 'short' });
const dayLabel = (d: string, lang: Lang) => { const [y, m, dd] = d.split('-').map(Number); return new Date(y, (m || 1) - 1, dd || 1).toLocaleDateString(locale(lang), { weekday: 'short', day: 'numeric', month: 'short', year: 'numeric' }); };
const ROLE_LABELS: Record<string, [string, string]> = {
  clinician: ['Clinician', 'Clinicien'], triage_nurse: ['Nurse', 'Infirmier(ère)'], pharmacist: ['Pharmacist', 'Pharmacien'], cashier: ['Cashier', 'Caissier'],
  lab_technician: ['Lab technician', 'Technicien de laboratoire'], radiographer: ['Radiographer', 'Radiographe'], hr_payroll: ['HR and payroll', 'RH et paie'],
  accountant: ['Accountant', 'Comptable'], admin: ['Administrator', 'Administrateur'], research_officer: ['Research officer', 'Chargé de recherche'],
};
const roleLabel = (r: string, lang: Lang) => ROLE_LABELS[r]?.[lang === 'fr' ? 1 : 0] ?? r;
const STATUS_TONE: Record<MyShift['status'], BadgeTone> = { scheduled: 'info', active: 'ok', completed: 'neutral', absent: 'danger', reassigned: 'neutral' };
const TIMEOFF_TONE: Record<TimeOffRequest['status'], BadgeTone> = { pending: 'warn', approved: 'ok', rejected: 'danger', cancelled: 'neutral' };

/** Loads one value when the API is available; exposes loading / error / reload. */
function useLoad<V>(api: Api | null, load: (a: Api) => Promise<V>, t: T) {
  const [state, setState] = useState<{ data: V | null; error: string | null; loading: boolean }>({ data: null, error: null, loading: !!api });
  const [tick, setTick] = useState(0);
  const ref = useRef(load); ref.current = load;
  useEffect(() => {
    if (!api) return;
    let live = true;
    setState((s) => ({ ...s, loading: true }));
    ref.current(api).then((data) => { if (live) setState({ data, error: null, loading: false }); }, (e) => { if (live) setState({ data: null, error: problemText(toProblemInfo(e), t), loading: false }); });
    return () => { live = false; };
  }, [api, tick]); // eslint-disable-line react-hooks/exhaustive-deps
  return { ...state, reload: useCallback(() => setTick((n) => n + 1), []) };
}

const ErrorLine: React.FC<{ text: string; onRetry?: () => void; t: T }> = ({ text, onRetry, t }) => (
  <div role="alert" className="text-sm text-red-800 bg-red-50 border border-red-200 rounded-lg px-3 py-2 flex flex-wrap items-center gap-3">
    <span>{text}</span>
    {onRetry && <Button size="sm" tone="plain" onClick={onRetry}>{t('refresh')}</Button>}
  </div>
);

export const MyShifts: React.FC<{ language: Lang; roles: AppRole[]; now?: () => Date }> = ({ language, now = () => new Date() }) => {
  const lang: Lang = language === 'fr' ? 'fr' : 'en';
  const t = useMemo(() => shiftsText(lang), [lang]);
  const api = useModuleApi('workforce', (c) => createWorkforceSelfApi(c));
  const hasServer = !!getApiRuntime();
  const [view, setView] = useState<View>('shifts');
  const [notice, setNotice] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);

  if (!api) {
    return (
      <Page narrow>
        <PageHeader title={t('title')} subtitle={t('subtitle')} />
        <EmptyState icon={<CalendarDays className="w-6 h-6" />} title={hasServer ? t('offTitle') : t('noServerTitle')} body={hasServer ? t('offBody') : t('noServerBody')} />
      </Page>
    );
  }
  const done = (msg: string) => { setNotice(msg); };
  return (
    <Page>
      <PageHeader title={t('title')} subtitle={t('subtitle')}
        actions={<Button tone="plain" onClick={() => { setNotice(null); setReloadKey((n) => n + 1); }}><RefreshCw className="w-4 h-4" aria-hidden="true" />{t('refresh')}</Button>} />
      <Segmented<View> label={t('title')} value={view} onChange={(v) => { setNotice(null); setView(v); }}
        options={[{ value: 'shifts', label: t('shifts') }, { value: 'timeoff', label: t('timeOff') }, { value: 'availability', label: t('availability') }]} />
      {notice && <p role="status" className="text-sm text-emerald-800 bg-emerald-50 border border-emerald-200 rounded-lg px-3 py-2">{notice}</p>}
      <div key={reloadKey} className="space-y-6">
        {view === 'shifts' && <ShiftsView api={api} t={t} lang={lang} now={now} onDone={done} />}
        {view === 'timeoff' && <TimeOffView api={api} t={t} lang={lang} onDone={done} />}
        {view === 'availability' && <AvailabilityView api={api} t={t} lang={lang} now={now} onDone={done} />}
      </div>
    </Page>
  );
};

// ---------------------------------------------------------------- shifts
const ShiftsView: React.FC<{ api: Api; t: T; lang: Lang; now: () => Date; onDone: (m: string) => void }> = ({ api, t, lang, now, onDone }) => {
  const today = useLoad(api, (a) => { const w = dayWindow(now()); return a.today(w.from, w.to); }, t);
  const week = useLoad(api, (a) => { const w = weekWindow(now()); return a.hours(w.from, w.to); }, t);
  const month = useLoad(api, (a) => { const w = monthWindow(now()); return a.hours(w.from, w.to); }, t);
  const upcoming = useApiRead(api, useCallback(async (a: Api) => (await a.listMyShifts({ when: 'upcoming', limit: 30 })).items ?? [], []));
  const [swapFor, setSwapFor] = useState<MyShift | null>(null);
  const hoursTile = (label: string, h: { data: MyShiftHours | null; error: string | null }, id: string) => ({
    id, label, testId: id,
    value: h.data ? formatMinutes(h.data.workedMinutes) : '–',
    hint: h.data ? `${t('scheduled')} ${formatMinutes(h.data.scheduledMinutes)} · ${t('shiftCount')} ${h.data.shiftCount}` : h.error ?? undefined,
    icon: Timer,
  });
  const nowMs = now().getTime();
  return (
    <>
      <TodayCard api={api} t={t} lang={lang} state={today} nowMs={nowMs} onChanged={(m) => { onDone(m); today.reload(); week.reload(); month.reload(); upcoming.reload(); }} />
      <StatGrid columns={2} ariaLabel={t('hours')} items={[hoursTile(`${t('worked')} · ${t('hoursWeek')}`, week, 'hours-week'), hoursTile(`${t('worked')} · ${t('hoursMonth')}`, month, 'hours-month')]} />
      <Panel title={t('upcoming')}>
        {upcoming.loadError ? <ErrorLine text={upcoming.loadError} onRetry={upcoming.reload} t={t} />
          : upcoming.loading ? <p role="status" className="text-sm text-slate-600">{t('loading')}</p>
          : (upcoming.items ?? []).length === 0 ? <EmptyState title={t('noShifts')} />
          : (
            <Table label={t('upcoming')}>
              <thead><tr><th scope="col">{t('date')}</th><th scope="col">{t('time')}</th><th scope="col" className="hidden sm:table-cell">{t('ward')}</th><th scope="col">{t('status')}</th><th scope="col">{t('actions')}</th></tr></thead>
              <tbody>
                {(upcoming.items ?? []).map((s) => (
                  <tr key={s.id} data-testid="upcoming-shift">
                    <td className="whitespace-nowrap">{dateLabel(s.startTime, lang)}</td>
                    <td className="whitespace-nowrap tabular-nums">{timeRange(s, lang)}</td>
                    <td className="hidden sm:table-cell">{s.assignedArea}</td>
                    <td><Badge tone={STATUS_TONE[s.status]}>{t(`st_${s.status}` as Key)}</Badge></td>
                    <td>{s.status === 'scheduled' && Date.parse(s.startTime) > nowMs && <Button size="sm" tone="plain" onClick={() => setSwapFor(s)}>{t('swap')}</Button>}</td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
      </Panel>
      {swapFor && <SwapDialog api={api} shift={swapFor} t={t} lang={lang} onClose={() => setSwapFor(null)} onSent={() => { setSwapFor(null); onDone(t('requestSent')); }} />}
    </>
  );
};

const TodayCard: React.FC<{
  api: Api; t: T; lang: Lang; nowMs: number;
  state: { data: { shift?: MyShiftDetail | null } | null; error: string | null; loading: boolean; reload: () => void };
  onChanged: (msg: string) => void;
}> = ({ api, t, lang, nowMs, state, onChanged }) => {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const keyRef = useRef<{ op: string; key: string } | null>(null);
  const d = state.data?.shift ?? null;
  const clock = async (op: 'in' | 'out') => {
    if (!d) return;
    setBusy(true); setError(null);
    const id = `${op}:${d.shift.id}:${d.shift.version}`;
    if (!keyRef.current || keyRef.current.op !== id) keyRef.current = { op: id, key: newIdempotencyKey() };
    try {
      if (op === 'in') await api.clockIn(d.shift, keyRef.current.key); else await api.clockOut(d.shift, keyRef.current.key);
      keyRef.current = null;
      onChanged(op === 'in' ? t('clockedIn') : t('clockedOut'));
    } catch (e) { setError(problemText(toProblemInfo(e), t)); } finally { setBusy(false); }
  };
  let chip: { label: string; tone: BadgeTone } | null = null;
  if (d) {
    const a = Date.parse(d.shift.startTime), b = Date.parse(d.shift.endTime);
    if (d.shift.status === 'active' || (d.shift.status === 'scheduled' && nowMs >= a && nowMs < b)) chip = { label: t('onShiftNow'), tone: 'ok' };
    else if (d.shift.status === 'completed' || nowMs >= b) chip = { label: t('shiftEnded'), tone: 'neutral' };
    else chip = { label: t('startsIn', { t: formatIn(Math.max(1, Math.round((a - nowMs) / 60_000)), lang) }), tone: 'info' };
  }
  const at = (iso: string | null | undefined) => (iso ? new Date(iso).toLocaleTimeString(locale(lang), { hour: '2-digit', minute: '2-digit' }) : null);
  return (
    <Panel title={t('todayShift')} data-testid="today-shift">
      {state.error ? <ErrorLine text={state.error} onRetry={state.reload} t={t} />
        : state.loading && !state.data ? <p role="status" className="text-sm text-slate-600">{t('loading')}</p>
        : !d ? <p className="text-sm text-slate-600">{t('noShiftToday')}</p>
        : (
          <div className="flex flex-col md:flex-row md:items-start md:justify-between gap-4">
            <div className="space-y-2 min-w-0">
              <div className="flex flex-wrap items-center gap-2">
                <span className="text-2xl font-semibold tabular-nums text-slate-900">{timeRange(d.shift, lang)}</span>
                {chip && <Badge tone={chip.tone}>{chip.label}</Badge>}
                <Badge tone={STATUS_TONE[d.shift.status]}>{t(`st_${d.shift.status}` as Key)}</Badge>
              </div>
              <p className="text-sm text-slate-700">{dateLabel(d.shift.startTime, lang)} · {d.shift.assignedArea} · {roleLabel(d.shift.role, lang)}</p>
              {d.attendance?.clockInServerAt && <p className="text-sm text-slate-700"><Clock className="inline w-4 h-4 mr-1" aria-hidden="true" />{t('clockedIn')} {at(d.attendance.clockInServerAt)}{d.flags.late && d.flags.lateMinutes ? ` · ${t('late', { n: d.flags.lateMinutes })}` : ''}</p>}
              {d.attendance?.clockOutServerAt && <p className="text-sm text-slate-700"><Clock className="inline w-4 h-4 mr-1" aria-hidden="true" />{t('clockedOut')} {at(d.attendance.clockOutServerAt)}{d.flags.earlyLeave && d.flags.earlyLeaveMinutes ? ` · ${t('earlyLeave', { n: d.flags.earlyLeaveMinutes })}` : ''}</p>}
              <p className="text-sm text-slate-600"><span className="font-medium text-slate-800">{t('colleagues')}:</span> {d.colleagues.length ? d.colleagues.join(', ') : t('noColleagues')}</p>
            </div>
            <div className="flex flex-wrap gap-2 shrink-0">
              {!d.clockEnabled ? <p className="text-sm text-slate-600 max-w-xs">{t('clockOff')}</p> : <>
                {d.canClockIn && <Button onClick={() => void clock('in')} busy={busy}><LogIn className="w-4 h-4" aria-hidden="true" />{t('clockIn')}</Button>}
                {d.canClockOut && <Button onClick={() => void clock('out')} busy={busy}><LogOut className="w-4 h-4" aria-hidden="true" />{t('clockOut')}</Button>}
              </>}
            </div>
          </div>
        )}
      {error && <div className="mt-3"><ErrorLine text={error} t={t} /></div>}
    </Panel>
  );
};

const SwapDialog: React.FC<{ api: Api; shift: MyShift; t: T; lang: Lang; onClose: () => void; onSent: () => void }> = ({ api, shift, t, lang, onClose, onSent }) => {
  const opts = useLoad<SwapOptions>(api, (a) => a.swapOptions(shift.id), t);
  const [choice, setChoice] = useState<string>('');
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const write = useIdempotentWrite();
  const options = (opts.data?.colleagues ?? []).flatMap((c) => [
    { id: `cover:${c.userId}`, label: t('coverBy', { name: c.name }), body: { kind: 'cover' as const, targetUserId: c.userId } },
    ...c.shifts.filter((s) => s.id).map((s) => ({
      id: `swap:${c.userId}:${s.id}`,
      label: t('swapWith', { name: c.name, when: `${s.startTime ? dateLabel(s.startTime, lang) : ''} ${s.startTime && s.endTime ? timeRange({ startTime: s.startTime, endTime: s.endTime }, lang) : ''}${s.assignedArea ? ` · ${s.assignedArea}` : ''}`.trim() }),
      body: { kind: 'swap' as const, targetUserId: c.userId, targetShiftId: s.id! },
    })),
  ]);
  const send = async () => {
    const o = options.find((x) => x.id === choice);
    if (!o) { setError(t('chooseOption')); return; }
    const body = { ...o.body, ...(reason.trim() ? { reason: reason.trim() } : {}) };
    setBusy(true); setError(null);
    try { await write({ shift: shift.id, body }, (key) => api.requestSwap(shift.id, body, key)); onSent(); } catch (e) { setError(problemText(toProblemInfo(e), t)); } finally { setBusy(false); }
  };
  return (
    <Dialog title={t('swapTitle')} subtitle={`${dateLabel(shift.startTime, lang)} · ${timeRange(shift, lang)} · ${shift.assignedArea}`} onClose={onClose} closeLabel={t('close')} size="lg"
      footer={<><Button tone="plain" onClick={onClose}>{t('cancel')}</Button><Button onClick={() => void send()} busy={busy} disabled={!options.length}>{t('send')}</Button></>}>
      {opts.error ? <ErrorLine text={opts.error} onRetry={opts.reload} t={t} />
        : opts.loading ? <p role="status" className="text-sm text-slate-600">{t('loading')}</p>
        : options.length === 0 ? <p className="text-sm text-slate-600">{t('noColleaguesSameRole')}</p>
        : (
          <fieldset className="space-y-2">
            <legend className="text-sm font-medium text-slate-800 mb-1">{t('swap')}</legend>
            {options.map((o) => (
              <label key={o.id} className="flex items-start gap-2 text-sm text-slate-800 min-h-10 py-1.5 cursor-pointer">
                <input type="radio" name="swap-option" value={o.id} checked={choice === o.id} onChange={() => setChoice(o.id)} className="mt-0.5" />
                <span>{o.label}</span>
              </label>
            ))}
          </fieldset>
        )}
      <FormField label={t('reason')}>{(p) => <textarea {...p} rows={2} className={controlCls} value={reason} onChange={(e) => setReason(e.target.value)} />}</FormField>
      {error && <p role="alert" className="text-sm text-red-700">{error}</p>}
    </Dialog>
  );
};

// ---------------------------------------------------------------- time off
const TimeOffView: React.FC<{ api: Api; t: T; lang: Lang; onDone: (m: string) => void }> = ({ api, t, lang, onDone }) => {
  const list = useApiRead(api, useCallback(async (a: Api) => (await a.listMyTimeOff({ limit: 50 })).items ?? [], []));
  const [f, setF] = useState({ startDate: '', endDate: '', reason: '' });
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const write = useIdempotentWrite();
  const submit = async (e: React.FormEvent) => {
    e.preventDefault(); setError(null);
    if (!f.startDate || !f.endDate || f.endDate < f.startDate) { setError(t('dateInvalid')); return; }
    const body = { startDate: f.startDate, endDate: f.endDate, ...(f.reason.trim() ? { reason: f.reason.trim() } : {}) };
    setBusy('new');
    try { await write(body, (key) => api.requestTimeOff(body, key)); setF({ startDate: '', endDate: '', reason: '' }); onDone(t('timeOffSent')); list.reload(); }
    catch (x) { setError(problemText(toProblemInfo(x), t)); } finally { setBusy(null); }
  };
  const cancel = async (r: TimeOffRequest) => {
    setBusy(r.id); setError(null);
    try { await api.cancelTimeOff(r); onDone(t('cancelled')); list.reload(); } catch (x) { setError(problemText(toProblemInfo(x), t)); } finally { setBusy(null); }
  };
  return (
    <>
      <Panel title={t('requestTimeOff')}>
        <form onSubmit={(e) => void submit(e)} className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4 items-end" aria-label={t('requestTimeOff')}>
          <FormField label={t('from')} required>{(p) => <input {...p} type="date" className={controlCls} value={f.startDate} onChange={(e) => setF({ ...f, startDate: e.target.value })} />}</FormField>
          <FormField label={t('to')} required>{(p) => <input {...p} type="date" className={controlCls} value={f.endDate} onChange={(e) => setF({ ...f, endDate: e.target.value })} />}</FormField>
          <FormField label={t('reason')}>{(p) => <input {...p} className={controlCls} value={f.reason} onChange={(e) => setF({ ...f, reason: e.target.value })} />}</FormField>
          <Button type="submit" busy={busy === 'new'}>{t('submit')}</Button>
        </form>
        {error && <div className="mt-3"><ErrorLine text={error} t={t} /></div>}
      </Panel>
      <Panel title={t('timeOffList')}>
        {list.loadError ? <ErrorLine text={list.loadError} onRetry={list.reload} t={t} />
          : list.loading ? <p role="status" className="text-sm text-slate-600">{t('loading')}</p>
          : (list.items ?? []).length === 0 ? <EmptyState title={t('noTimeOff')} />
          : (
            <Table label={t('timeOffList')}>
              <thead><tr><th scope="col">{t('from')}</th><th scope="col">{t('to')}</th><th scope="col" className="hidden sm:table-cell">{t('reason')}</th><th scope="col">{t('status')}</th><th scope="col">{t('actions')}</th></tr></thead>
              <tbody>
                {(list.items ?? []).map((r) => (
                  <tr key={r.id} data-testid="timeoff-row">
                    <td className="whitespace-nowrap">{dayLabel(r.startDate, lang)}</td>
                    <td className="whitespace-nowrap">{dayLabel(r.endDate, lang)}</td>
                    <td className="hidden sm:table-cell">{r.reason}{r.decisionNote && <span className="block text-xs text-slate-500">{t('decisionNote')}: {r.decisionNote}</span>}</td>
                    <td><Badge tone={TIMEOFF_TONE[r.status]}>{t(`to_${r.status}` as Key)}</Badge></td>
                    <td>{r.status === 'pending' && <Button size="sm" tone="danger" busy={busy === r.id} onClick={() => void cancel(r)}>{t('cancelRequest')}</Button>}</td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
      </Panel>
    </>
  );
};

// ---------------------------------------------------------------- availability
const AvailabilityView: React.FC<{ api: Api; t: T; lang: Lang; now: () => Date; onDone: (m: string) => void }> = ({ api, t, lang, now, onDone }) => {
  const range = useMemo(() => { const s = day0(now()); const e = new Date(s); e.setDate(e.getDate() + 91); return { from: ymd(s), to: ymd(e) }; }, []); // eslint-disable-line react-hooks/exhaustive-deps
  const list = useApiRead(api, useCallback(async (a: Api) => (await a.listMyUnavailability(range.from, range.to)).items ?? [], [range]));
  const [f, setF] = useState({ day: '', note: '' });
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const write = useIdempotentWrite();
  const submit = async (e: React.FormEvent) => {
    e.preventDefault(); setError(null);
    if (!f.day) { setError(t('dayRequired')); return; }
    const body = { day: f.day, ...(f.note.trim() ? { note: f.note.trim() } : {}) };
    setBusy('new');
    try { await write(body, (key) => api.markUnavailable(body, key)); setF({ day: '', note: '' }); onDone(t('marked')); list.reload(); }
    catch (x) { setError(problemText(toProblemInfo(x), t)); } finally { setBusy(null); }
  };
  const withdraw = async (u: Unavailability) => {
    setBusy(u.id); setError(null);
    try { await api.withdrawUnavailable(u); onDone(t('withdrawn')); list.reload(); } catch (x) { setError(problemText(toProblemInfo(x), t)); } finally { setBusy(null); }
  };
  const active = (list.items ?? []).filter((u) => u.status === 'active');
  return (
    <>
      <Panel title={t('markUnavailable')}>
        <form onSubmit={(e) => void submit(e)} className="grid grid-cols-1 sm:grid-cols-3 gap-4 items-end" aria-label={t('markUnavailable')}>
          <FormField label={t('day')} required hint={t('availabilityHint')}>{(p) => <input {...p} type="date" className={controlCls} value={f.day} onChange={(e) => setF({ ...f, day: e.target.value })} />}</FormField>
          <FormField label={t('note')}>{(p) => <input {...p} className={controlCls} value={f.note} onChange={(e) => setF({ ...f, note: e.target.value })} />}</FormField>
          <Button type="submit" busy={busy === 'new'}>{t('mark')}</Button>
        </form>
        {error && <div className="mt-3"><ErrorLine text={error} t={t} /></div>}
      </Panel>
      <Panel title={t('unavailableDays')}>
        {list.loadError ? <ErrorLine text={list.loadError} onRetry={list.reload} t={t} />
          : list.loading ? <p role="status" className="text-sm text-slate-600">{t('loading')}</p>
          : active.length === 0 ? <EmptyState title={t('noUnavailable')} body={t('availabilityHint')} />
          : (
            <Table label={t('unavailableDays')}>
              <thead><tr><th scope="col">{t('day')}</th><th scope="col">{t('note')}</th><th scope="col">{t('actions')}</th></tr></thead>
              <tbody>
                {active.map((u) => (
                  <tr key={u.id} data-testid="unavailable-row">
                    <td className="whitespace-nowrap">{dayLabel(u.day, lang)}</td>
                    <td>{u.note}</td>
                    <td><Button size="sm" tone="plain" busy={busy === u.id} onClick={() => void withdraw(u)}>{t('withdraw')}</Button></td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
      </Panel>
    </>
  );
};
