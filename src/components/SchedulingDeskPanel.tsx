/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Appointments, patient queue and referrals (server mode only, flag api.outpatient_clinical). Flag OFF: a note and NO request.
 * Capacity, overbooking and wait targets are decided by the server; an unset target is shown as UNSET, never guessed.
 * Row actions send the row's version in If-Match, so a stale row is refused (412) instead of overwritten.
 * The patient is picked from the patient registry (no raw IDs to type when patient search is on), the facility is the session's
 * (active facility, else the caller's only server facility, else a choice among the caller's facilities), and the visit types and
 * service points come from the server catalogues. Referrals are shown only to the roles the server lets use them (admin, clinician).
 */
import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { useModuleApi, useIdempotentWrite } from '../api/moduleSource';
import { createSchedulingApi, type Appointment, type AppointmentAction, type QueueTicket, type Referral, type ReferralAction, type TicketAction } from '../api/schedulingApi';
import { createIdentityApi } from '../api/identityApi';
import { getActiveFacility, subscribeActiveFacility } from '../api/activeFacility';
import { offlineDb } from '../db/offlineSqlEngine';
import { wpT, type WpLanguage } from '../i18n/wiringScreens';
import { Banner, Field, Msgs, TabPanel, Tabs, btnCls, dash, errText, inputCls, primaryBtnCls, useAction } from './wiring/wiringUi.tsx';
import { ClinicalPatientPicker, type PickedPatient } from './ClinicalPatientPicker.tsx';
import { PageHeader } from './ui/index.tsx';
import { anyRole, effectiveRoles } from '../auth/effectiveRoles';

type Tab = 'appointments' | 'queue' | 'referrals';
type Api = NonNullable<ReturnType<typeof createSchedulingApi>>;
type T = (s: string) => string;

/** Server roles for /outpatient-clinical/referrals* (the nurse is refused there). */
export const REFERRAL_ROLES = ['admin', 'clinician'] as const;

const FR_LOCAL: Record<string, string> = {
  'Appointments, queue and referrals': 'Rendez-vous, file et références', 'Appointments and queue': 'Rendez-vous et file',
  Patient: 'Patient', Facility: 'Établissement', 'Visit type': 'Type de visite', 'Service point': 'Point de service',
  'Choose…': 'Choisir…', 'Loading…': 'Chargement…', 'Search by name or clinic number': 'Rechercher par nom ou numéro de dossier',
  'Search patients': 'Rechercher des patients', 'No patient found.': 'Aucun patient trouvé.', 'Search results': 'Résultats de la recherche',
  'Clear patient': 'Effacer le patient', 'Use this patient': 'Utiliser ce patient', 'Patient ID': 'ID patient',
  'Patient search is not enabled for your clinic: type the patient ID.': 'La recherche de patients n’est pas activée pour votre clinique : saisissez l’ID du patient.',
  'Patient, facility and visit type are required.': 'Le patient, l’établissement et le type de visite sont obligatoires.',
  'Patient, facility and service point are required.': 'Le patient, l’établissement et le point de service sont obligatoires.',
  'Your facility could not be determined. Choose a facility in the facility selector.': 'Votre établissement n’a pas pu être déterminé. Choisissez-le dans le sélecteur d’établissement.',
  'No visit types are configured on the server.': 'Aucun type de visite n’est configuré sur le serveur.',
  'No service points are configured on the server.': 'Aucun point de service n’est configuré sur le serveur.',
  // Appointment statuses and channels.
  requested: 'Demandé', confirmed: 'Confirmé', checked_in: 'Arrivé', no_show: 'Absent', cancelled: 'Annulé', rescheduled: 'Reporté',
  desk: 'Accueil', phone: 'Téléphone', portal: 'Portail',
  // Ticket statuses.
  waiting: 'En attente', called: 'Appelé', serving: 'En cours', in_service: 'En cours', served: 'Servi', routed: 'Orienté', exited: 'Sorti', left: 'Parti',
  // Referral statuses.
  accepted: 'Acceptée', declined: 'Refusée', completed: 'Terminée',
};
const EN_LOCAL: Record<string, string> = {
  requested: 'Requested', confirmed: 'Confirmed', checked_in: 'Checked in', no_show: 'No-show', cancelled: 'Cancelled', rescheduled: 'Rescheduled',
  desk: 'Desk', phone: 'Phone', portal: 'Portal',
  waiting: 'Waiting', called: 'Called', serving: 'Being seen', in_service: 'Being seen', served: 'Served', routed: 'Routed', exited: 'Left the queue', left: 'Left',
  accepted: 'Accepted', declined: 'Declined', completed: 'Completed',
};
const localT = (language: WpLanguage): T => {
  const base = wpT(language);
  return (s: string) => (language === 'fr' ? FR_LOCAL[s] ?? base(s) : EN_LOCAL[s] ?? base(s));
};

export const SchedulingDeskPanel: React.FC<{ role?: string; roles?: readonly string[]; facilityId?: string; language?: WpLanguage }> = ({ role = 'clinician', roles, facilityId = '', language = 'en' }) => {
  const t = useMemo(() => localT(language), [language]);
  const api = useModuleApi('outpatient_clinical', createSchedulingApi);
  const [tab, setTab] = useState<Tab>('appointments');
  const mine = effectiveRoles(role, roles);
  const mayAct = anyRole(mine, ['admin', 'clinician', 'triage_nurse']);
  const mayRefer = anyRole(mine, REFERRAL_ROLES);
  const facility = useSessionFacility(facilityId);
  if (!api) return <Banner kind="info">{t('This server screen is not enabled for your clinic. The existing screens of the app keep working.')}</Banner>;
  const title = mayRefer ? t('Appointments, queue and referrals') : t('Appointments and queue');
  const tabs = [{ id: 'appointments', label: t('Appointments') }, { id: 'queue', label: t('Queue') }, ...(mayRefer ? [{ id: 'referrals', label: t('Referrals') }] : [])];
  return (
    <section aria-label={title} className="w-full max-w-[1600px] mx-auto p-4 sm:p-6 lg:p-8 space-y-4">
      <PageHeader title={title} />
      {!mayAct && <Banner kind="info">{t('Read-only: your role can view this screen but cannot act on it.')}</Banner>}
      <div className="glass rounded-2xl p-4 sm:p-5 space-y-3">
        <Tabs label={title} active={tab} onChange={(i) => setTab(i as Tab)} tabs={tabs} />
        <TabPanel id={tab}>
          {tab === 'appointments' && <AppointmentsTab api={api} t={t} fr={language === 'fr'} mayAct={mayAct} facility={facility} />}
          {tab === 'queue' && <QueueTab api={api} t={t} fr={language === 'fr'} mayAct={mayAct} facility={facility} />}
          {tab === 'referrals' && mayRefer && <ReferralsTab api={api} t={t} mayAct={mayAct} />}
        </TabPanel>
      </div>
    </section>
  );
};

interface SessionFacility { id: string; choices: string[]; setId: (id: string) => void; loading: boolean }

/** The facility the booking is for: the prop, else the active facility, else the caller's server facilities (one: used; several: a choice). */
function useSessionFacility(fromProp: string): SessionFacility {
  const identity = useModuleApi('outpatient_clinical', createIdentityApi);
  const readActive = () => { const a = getActiveFacility(); return a && a !== '*' ? a : ''; };
  const [active, setActive] = useState(readActive);
  useEffect(() => subscribeActiveFacility(() => setActive(readActive())), []);
  const [choices, setChoices] = useState<string[]>([]);
  const [picked, setPicked] = useState('');
  const [loading, setLoading] = useState(false);
  const known = fromProp || active;
  useEffect(() => {
    if (known || !identity) return;
    let live = true;
    setLoading(true);
    identity.me().then(
      (me) => { if (!live) return; const ids = (me.facilityIds ?? []).filter((x) => x && x !== '*'); setChoices(ids); if (ids.length === 1) setPicked(ids[0]); setLoading(false); },
      () => { if (live) { setChoices([]); setLoading(false); } },
    );
    return () => { live = false; };
  }, [known, identity]);
  return { id: known || picked, choices: known ? [] : choices, setId: setPicked, loading };
}

function FacilityField({ facility, t }: { facility: SessionFacility; t: T }) {
  if (facility.choices.length > 1) {
    return (
      <Field label={t('Facility')}>{(id) => (
        <select id={id} className={inputCls} value={facility.id} onChange={(e) => facility.setId(e.target.value)}>
          <option value="">{t('Choose…')}</option>
          {facility.choices.map((c) => <option key={c} value={c}>{c}</option>)}
        </select>
      )}</Field>
    );
  }
  return (
    <div className="space-y-1">
      <span className="block text-xs font-semibold text-slate-700">{t('Facility')}</span>
      <p className="text-sm min-h-[32px] flex items-center" data-testid="sched-facility">
        {facility.loading ? t('Loading…') : facility.id || t('Your facility could not be determined. Choose a facility in the facility selector.')}
      </p>
    </div>
  );
}

function useList<I>(load: () => Promise<I[]>, t: T) {
  const [items, setItems] = useState<I[]>([]);
  const [err, setErr] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const reload = useCallback(async () => {
    try { setItems(await load()); setErr(null); } catch (e) { setErr(errText(e, t)); } finally { setLoading(false); }
  }, [load, t]);
  useEffect(() => { void reload(); }, [reload]);
  return { items, err, loading, reload };
}

interface CatalogueEntry { code: string; nameEn?: string; nameFr?: string; name?: string; active?: boolean }
/** The visit-type and service-point catalogues answer a plain array (older stubs: { items }). Inactive entries are not offered. */
const entries = (r: unknown): CatalogueEntry[] => {
  const xs = (Array.isArray(r) ? r : (r as { items?: unknown[] } | null)?.items ?? []) as CatalogueEntry[];
  return xs.filter((x) => x && typeof x.code === 'string' && x.active !== false);
};
const entryLabel = (e: CatalogueEntry, fr: boolean) => (fr ? e.nameFr : e.nameEn) || e.name || e.nameEn || e.code;

function CatalogueSelect({ label, value, onChange, load, t, fr, empty }: { label: string; value: string; onChange: (v: string) => void; load: () => Promise<unknown>; t: T; fr: boolean; empty: string }) {
  const [opts, setOpts] = useState<CatalogueEntry[] | null>(null);
  const [err, setErr] = useState<string | null>(null);
  useEffect(() => {
    let live = true;
    load().then((r) => { if (live) setOpts(entries(r)); }, (e) => { if (live) { setOpts([]); setErr(errText(e, t)); } });
    return () => { live = false; };
  }, [load, t]);
  return (
    <Field label={label} hint={err ?? (opts && opts.length === 0 ? empty : undefined)}>{(id) => (
      <select id={id} className={inputCls} value={value} onChange={(e) => onChange(e.target.value)} disabled={opts === null}>
        <option value="">{opts === null ? t('Loading…') : t('Choose…')}</option>
        {(opts ?? []).map((o) => <option key={o.code} value={o.code}>{entryLabel(o, fr)}</option>)}
      </select>
    )}</Field>
  );
}

/** Device copy of names for server patient ids (the scheduling rows carry only the id). */
function usePatientNames(): (id: string | undefined) => string | undefined {
  const map = useMemo(() => new Map(offlineDb.getPatients().map((p) => [p.id, p.fullName])), []);
  return (id) => (id ? map.get(id) : undefined);
}

const fmtTime = (iso: unknown, t: T, fr: boolean) => {
  if (typeof iso !== 'string' || !iso) return dash(iso, t);
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleString(fr ? 'fr-FR' : 'en-GB', { dateStyle: 'medium', timeStyle: 'short' });
};

function AppointmentsTab({ api, t, fr, mayAct, facility }: { api: Api; t: T; fr: boolean; mayAct: boolean; facility: SessionFacility }) {
  const list = useList<Appointment>(useCallback(async () => (await api.listAppointments({ limit: 50 })).items, [api]), t);
  const [patient, setPatient] = useState<PickedPatient | null>(null);
  const [f, setF] = useState({ visitTypeCode: '', providerId: '', roomId: '', startsAt: '', endsAt: '', channel: 'desk' as 'desk' | 'phone' | 'portal' });
  const [reasons, setReasons] = useState<Record<string, string>>({});
  const act = useAction(t);
  const write = useIdempotentWrite();
  const nameOf = usePatientNames();
  const loadVisitTypes = useCallback(() => api.listVisitTypes(), [api]);
  const book = (e: React.FormEvent) => {
    e.preventDefault();
    if (!patient || !facility.id || !f.visitTypeCode) return act.setError(t('Patient, facility and visit type are required.'));
    if (!f.startsAt || !f.endsAt || new Date(f.endsAt) <= new Date(f.startsAt)) return act.setError(t('Start and end time are required and the end must be after the start.'));
    void act.run(async () => {
      const input = { facilityId: facility.id, patientId: patient.id, visitTypeCode: f.visitTypeCode, ...(f.providerId.trim() ? { providerId: f.providerId.trim() } : {}), ...(f.roomId.trim() ? { roomId: f.roomId.trim() } : {}), startsAt: new Date(f.startsAt).toISOString(), endsAt: new Date(f.endsAt).toISOString(), channel: f.channel };
      await write(input, (key) => api.bookAppointment(input, key));
      await list.reload(); return t('Appointment booked.');
    });
  };
  const move = (a: Appointment, action: AppointmentAction) => void act.run(async () => {
    await api.transitionAppointment(a.id, action, a.version ?? 0, reasons[a.id]?.trim() || undefined); await list.reload(); return undefined;
  });
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) => setF({ ...f, [k]: e.target.value });
  return (
    <div className="space-y-4">
      {mayAct && (
        <form onSubmit={book} className="space-y-3" aria-label={t('Book an appointment')}>
          <ClinicalPatientPicker idPrefix="appt-patient" label={t('Patient')} value={patient} onChange={setPatient} t={t} />
          <div className="grid sm:grid-cols-3 gap-3 items-end">
            <FacilityField facility={facility} t={t} />
            <CatalogueSelect label={t('Visit type')} value={f.visitTypeCode} onChange={(v) => setF({ ...f, visitTypeCode: v })} load={loadVisitTypes} t={t} fr={fr} empty={t('No visit types are configured on the server.')} />
            <Field label={t('Channel')}>{(id) => <select id={id} className={inputCls} value={f.channel} onChange={set('channel')}><option value="desk">{t('desk')}</option><option value="phone">{t('phone')}</option><option value="portal">{t('portal')}</option></select>}</Field>
            <Field label={t('Provider ID (optional)')}>{(id) => <input id={id} className={inputCls} value={f.providerId} onChange={set('providerId')} />}</Field>
            <Field label={t('Room ID (optional)')}>{(id) => <input id={id} className={inputCls} value={f.roomId} onChange={set('roomId')} />}</Field>
            <Field label={t('Starts at')}>{(id) => <input id={id} type="datetime-local" className={inputCls} value={f.startsAt} onChange={set('startsAt')} />}</Field>
            <Field label={t('Ends at')}>{(id) => <input id={id} type="datetime-local" className={inputCls} value={f.endsAt} onChange={set('endsAt')} />}</Field>
            <button type="submit" className={primaryBtnCls} disabled={act.busy}>{t('Book')}</button>
          </div>
        </form>
      )}
      <Msgs error={act.error} ok={act.ok} />
      {list.err && <Banner kind="error">{list.err}</Banner>}
      {list.loading ? <p role="status" className="text-sm text-slate-500">{t('Loading…')}</p>
        : list.items.length === 0 && !list.err ? <p className="text-sm">{t('No appointments.')}</p> : (
        <div className="overflow-x-auto"><table className="w-full text-sm">
          <caption className="sr-only">{t('Appointments')}</caption>
          <thead><tr className="text-left"><th scope="col">{t('Patient')}</th><th scope="col">{t('Starts')}</th><th scope="col">{t('Provider')}</th><th scope="col">{t('Channel')}</th><th scope="col">{t('Status')}</th>{mayAct && <th scope="col">{t('Actions')}</th>}</tr></thead>
          <tbody>{list.items.map((a) => (
            <tr key={a.id} className="border-t align-top" data-testid="appt-row">
              <td>{nameOf(a.patientId) ?? dash(a.patientId, t)}</td><td>{fmtTime(a.startsAt, t, fr)}</td><td>{dash(a.providerId, t)}</td><td>{a.channel ? t(String(a.channel)) : dash(a.channel, t)}</td><td>{t(String(a.status))}</td>
              {mayAct && <td><div className="flex flex-wrap gap-2 items-center">
                <label className="sr-only" htmlFor={`ar-${a.id}`}>{t('Reason (optional)')}</label>
                <input id={`ar-${a.id}`} className={inputCls + ' max-w-[10rem]'} placeholder={t('Reason (optional)')} value={reasons[a.id] ?? ''} onChange={(e) => setReasons((x) => ({ ...x, [a.id]: e.target.value }))} />
                {a.status === 'requested' && <button className={btnCls} disabled={act.busy} onClick={() => move(a, 'confirm')}>{t('Confirm')}</button>}
                {(a.status === 'requested' || a.status === 'confirmed') && <>
                  <button className={btnCls} disabled={act.busy} onClick={() => move(a, 'check_in')}>{t('Check in')}</button>
                  <button className={btnCls} disabled={act.busy} onClick={() => move(a, 'no_show')}>{t('No-show')}</button>
                  <button className={btnCls} disabled={act.busy} onClick={() => move(a, 'cancel')}>{t('Cancel appointment')}</button></>}
              </div></td>}
            </tr>))}</tbody>
        </table></div>
      )}
    </div>
  );
}

function QueueTab({ api, t, fr, mayAct, facility }: { api: Api; t: T; fr: boolean; mayAct: boolean; facility: SessionFacility }) {
  const list = useList<QueueTicket>(useCallback(async () => (await api.listTickets({ limit: 100 })).items, [api]), t);
  const [patient, setPatient] = useState<PickedPatient | null>(null);
  const [servicePointCode, setServicePoint] = useState('');
  const act = useAction(t);
  const write = useIdempotentWrite();
  const nameOf = usePatientNames();
  const loadServicePoints = useCallback(() => api.listServicePoints(), [api]);
  const checkIn = (e: React.FormEvent) => {
    e.preventDefault();
    if (!patient || !facility.id || !servicePointCode) return act.setError(t('Patient, facility and service point are required.'));
    void act.run(async () => {
      const input = { facilityId: facility.id, patientId: patient.id, servicePointCode };
      await write(input, (key) => api.checkIn(input, key)); await list.reload(); return t('Patient checked in to the queue.');
    });
  };
  const move = (q: QueueTicket, action: TicketAction) => void act.run(async () => { await api.transitionTicket(q.id, { action }, q.version ?? 0); await list.reload(); return undefined; });
  return (
    <div className="space-y-4">
      {mayAct && (
        <form onSubmit={checkIn} className="space-y-3" aria-label={t('Check a patient in to the queue')}>
          <ClinicalPatientPicker idPrefix="queue-patient" label={t('Patient')} value={patient} onChange={setPatient} t={t} />
          <div className="grid sm:grid-cols-3 gap-3 items-end">
            <FacilityField facility={facility} t={t} />
            <CatalogueSelect label={t('Service point')} value={servicePointCode} onChange={setServicePoint} load={loadServicePoints} t={t} fr={fr} empty={t('No service points are configured on the server.')} />
            <button type="submit" className={primaryBtnCls} disabled={act.busy}>{t('Add to queue')}</button>
          </div>
        </form>
      )}
      <Msgs error={act.error} ok={act.ok} />
      {list.err && <Banner kind="error">{list.err}</Banner>}
      {list.loading ? <p role="status" className="text-sm text-slate-500">{t('Loading…')}</p>
        : list.items.length === 0 && !list.err ? <p className="text-sm">{t('Nobody is in the queue.')}</p> : (
        <div className="overflow-x-auto"><table className="w-full text-sm">
          <caption className="sr-only">{t('Queue')}</caption>
          <thead><tr className="text-left"><th scope="col">{t('Ticket')}</th><th scope="col">{t('Patient')}</th><th scope="col">{t('Service point')}</th><th scope="col">{t('Status')}</th><th scope="col">{t('Waiting (min)')}</th><th scope="col">{t('Wait target')}</th>{mayAct && <th scope="col">{t('Actions')}</th>}</tr></thead>
          <tbody>{list.items.map((q) => (
            <tr key={q.id} className="border-t" data-testid="ticket-row">
              <td>{dash(q.label ?? q.token, t)}</td><td>{nameOf(q.patientId) ?? dash(q.patientId, t)}</td><td>{dash(q.servicePointCode, t)}</td><td>{t(String(q.status))}</td><td>{dash(q.waitMinutes, t)}</td>
              <td>{q.targetState === 'UNSET' || !q.targetState ? t('Wait target UNSET: the clinic has not configured one.') : q.targetState}</td>
              {mayAct && <td><div className="flex gap-2">
                <button className={btnCls} disabled={act.busy} onClick={() => move(q, 'call')}>{t('Call')}</button>
                <button className={btnCls} disabled={act.busy} onClick={() => move(q, 'serve')}>{t('Serve')}</button>
                <button className={btnCls} disabled={act.busy} onClick={() => move(q, 'exit')}>{t('Exit')}</button>
              </div></td>}
            </tr>))}</tbody>
        </table></div>
      )}
    </div>
  );
}

const NEXT: Record<string, { action: ReferralAction; label: string } | undefined> = {
  requested: { action: 'accept', label: 'Accept' }, accepted: { action: 'complete', label: 'Complete' },
};

function ReferralsTab({ api, t, mayAct }: { api: Api; t: T; mayAct: boolean }) {
  const list = useList<Referral>(useCallback(async () => (await api.listReferrals({ limit: 100 })).items.filter((r) => r.workflowStatus === 'requested' || r.workflowStatus === 'accepted'), [api]), t);
  const [patient, setPatient] = useState<PickedPatient | null>(null);
  const [f, setF] = useState({ recipientName: '', reason: '' });
  const act = useAction(t);
  const write = useIdempotentWrite();
  const nameOf = usePatientNames();
  const create = (e: React.FormEvent) => {
    e.preventDefault();
    if (!patient || !f.recipientName.trim() || !f.reason.trim()) return act.setError(t('Patient, recipient and reason are required.'));
    void act.run(async () => {
      const input = { patientId: patient.id, recipientName: f.recipientName.trim(), reason: f.reason.trim() };
      await write(input, (key) => api.createReferral(input, key)); await list.reload(); return t('Referral created.');
    });
  };
  return (
    <div className="space-y-4">
      {mayAct && (
        <form onSubmit={create} className="space-y-3" aria-label={t('Refer a patient')}>
          <ClinicalPatientPicker idPrefix="ref-patient" label={t('Patient')} value={patient} onChange={setPatient} t={t} />
          <div className="grid sm:grid-cols-3 gap-3 items-end">
            <Field label={t('Recipient')}>{(id) => <input id={id} className={inputCls} value={f.recipientName} onChange={(e) => setF({ ...f, recipientName: e.target.value })} />}</Field>
            <Field label={t('Reason for referral')}>{(id) => <input id={id} className={inputCls} value={f.reason} onChange={(e) => setF({ ...f, reason: e.target.value })} />}</Field>
            <button type="submit" className={primaryBtnCls} disabled={act.busy}>{t('Create referral')}</button>
          </div>
        </form>
      )}
      <Msgs error={act.error} ok={act.ok} />
      <h3 className="font-semibold text-sm">{t('Open referrals (not yet completed)')}</h3>
      {list.err && <Banner kind="error">{list.err}</Banner>}
      {list.loading ? <p role="status" className="text-sm text-slate-500">{t('Loading…')}</p>
        : list.items.length === 0 && !list.err ? <p className="text-sm">{t('No open referrals.')}</p> : (
        <div className="overflow-x-auto"><table className="w-full text-sm">
          <caption className="sr-only">{t('Referrals')}</caption>
          <thead><tr className="text-left"><th scope="col">{t('Patient')}</th><th scope="col">{t('Recipient')}</th><th scope="col">{t('Reason for referral')}</th><th scope="col">{t('Status')}</th>{mayAct && <th scope="col">{t('Actions')}</th>}</tr></thead>
          <tbody>{list.items.map((r) => {
            const nx = NEXT[r.workflowStatus];
            return (
              <tr key={r.id} className="border-t" data-testid="referral-row">
                <td>{nameOf(r.patientId) ?? dash(r.patientId, t)}</td><td>{dash(r.recipientName, t)}</td><td>{dash(r.reason, t)}</td><td>{t(String(r.workflowStatus))}</td>
                {mayAct && <td>{nx && <button className={btnCls} disabled={act.busy} onClick={() => void act.run(async () => { await api.transitionReferral(r.id, nx.action, r.version ?? 0); await list.reload(); return undefined; })}>{t(nx.label)}</button>}</td>}
              </tr>);
          })}</tbody>
        </table></div>
      )}
    </div>
  );
}
