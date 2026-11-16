/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Appointments, patient queue and referrals (server mode only, flag api.outpatient_clinical). Flag OFF: a note and NO request.
 * Capacity, overbooking and wait targets are decided by the server; an unset target is shown as UNSET, never guessed.
 * Row actions send the row's version in If-Match, so a stale row is refused (412) instead of overwritten.
 */
import React, { useCallback, useEffect, useState } from 'react';
import { useModuleApi, useIdempotentWrite } from '../api/moduleSource';
import { createSchedulingApi, type Appointment, type AppointmentAction, type QueueTicket, type Referral, type ReferralAction, type TicketAction } from '../api/schedulingApi';
import { wpT, type WpLanguage } from '../i18n/wiringScreens';
import { Banner, Field, Msgs, TabPanel, Tabs, btnCls, dash, errText, inputCls, primaryBtnCls, useAction } from './wiring/wiringUi.tsx';

type Tab = 'appointments' | 'queue' | 'referrals';
type Api = NonNullable<ReturnType<typeof createSchedulingApi>>;
type T = (s: string) => string;

export const SchedulingDeskPanel: React.FC<{ role?: string; facilityId?: string; language?: WpLanguage }> = ({ role = 'clinician', facilityId = '', language = 'en' }) => {
  const t = wpT(language);
  const api = useModuleApi('outpatient_clinical', createSchedulingApi);
  const [tab, setTab] = useState<Tab>('appointments');
  const mayAct = role === 'admin' || role === 'clinician' || role === 'triage_nurse';
  if (!api) return <Banner kind="info">{t('This server screen is not enabled for your clinic. The existing screens of the app keep working.')}</Banner>;
  return (
    <section aria-labelledby="sched-h" className="space-y-3">
      <h2 id="sched-h" className="text-lg font-bold">{t('Appointments, queue and referrals')}</h2>
      {!mayAct && <Banner kind="info">{t('Read-only: your role can view this screen but cannot act on it.')}</Banner>}
      <Tabs label={t('Appointments, queue and referrals')} active={tab} onChange={(i) => setTab(i as Tab)}
        tabs={[{ id: 'appointments', label: t('Appointments') }, { id: 'queue', label: t('Queue') }, { id: 'referrals', label: t('Referrals') }]} />
      <TabPanel id={tab}>
        {tab === 'appointments' && <AppointmentsTab api={api} t={t} mayAct={mayAct} facilityId={facilityId} />}
        {tab === 'queue' && <QueueTab api={api} t={t} mayAct={mayAct} facilityId={facilityId} />}
        {tab === 'referrals' && <ReferralsTab api={api} t={t} mayAct={mayAct} />}
      </TabPanel>
    </section>
  );
};

function useList<I>(load: () => Promise<I[]>, t: T) {
  const [items, setItems] = useState<I[]>([]);
  const [err, setErr] = useState<string | null>(null);
  const reload = useCallback(async () => { try { setItems(await load()); setErr(null); } catch (e) { setErr(errText(e, t)); } }, [load, t]);
  useEffect(() => { void reload(); }, [reload]);
  return { items, err, reload };
}

function AppointmentsTab({ api, t, mayAct, facilityId }: { api: Api; t: T; mayAct: boolean; facilityId: string }) {
  const list = useList<Appointment>(useCallback(async () => (await api.listAppointments({ limit: 50 })).items, [api]), t);
  const [f, setF] = useState({ facilityId, patientId: '', visitTypeCode: '', providerId: '', roomId: '', startsAt: '', endsAt: '', channel: 'desk' as 'desk' | 'phone' | 'portal' });
  const [reasons, setReasons] = useState<Record<string, string>>({});
  const act = useAction(t);
  const write = useIdempotentWrite();
  const book = (e: React.FormEvent) => {
    e.preventDefault();
    if (!f.patientId.trim() || !f.facilityId.trim() || !f.visitTypeCode.trim()) return act.setError(t('Patient ID, facility and visit type are required.'));
    if (!f.startsAt || !f.endsAt || new Date(f.endsAt) <= new Date(f.startsAt)) return act.setError(t('Start and end time are required and the end must be after the start.'));
    void act.run(async () => {
      const input = { facilityId: f.facilityId.trim(), patientId: f.patientId.trim(), visitTypeCode: f.visitTypeCode.trim(), ...(f.providerId.trim() ? { providerId: f.providerId.trim() } : {}), ...(f.roomId.trim() ? { roomId: f.roomId.trim() } : {}), startsAt: new Date(f.startsAt).toISOString(), endsAt: new Date(f.endsAt).toISOString(), channel: f.channel };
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
        <form onSubmit={book} className="grid sm:grid-cols-3 gap-3 items-end" aria-label={t('Book an appointment')}>
          <Field label={t('Patient ID')}>{(id) => <input id={id} className={inputCls} value={f.patientId} onChange={set('patientId')} />}</Field>
          <Field label={t('Facility ID')}>{(id) => <input id={id} className={inputCls} value={f.facilityId} onChange={set('facilityId')} />}</Field>
          <Field label={t('Visit type code')}>{(id) => <input id={id} className={inputCls} value={f.visitTypeCode} onChange={set('visitTypeCode')} />}</Field>
          <Field label={t('Provider ID (optional)')}>{(id) => <input id={id} className={inputCls} value={f.providerId} onChange={set('providerId')} />}</Field>
          <Field label={t('Room ID (optional)')}>{(id) => <input id={id} className={inputCls} value={f.roomId} onChange={set('roomId')} />}</Field>
          <Field label={t('Channel')}>{(id) => <select id={id} className={inputCls} value={f.channel} onChange={set('channel')}><option value="desk">desk</option><option value="phone">phone</option><option value="portal">portal</option></select>}</Field>
          <Field label={t('Starts at')}>{(id) => <input id={id} type="datetime-local" className={inputCls} value={f.startsAt} onChange={set('startsAt')} />}</Field>
          <Field label={t('Ends at')}>{(id) => <input id={id} type="datetime-local" className={inputCls} value={f.endsAt} onChange={set('endsAt')} />}</Field>
          <button type="submit" className={primaryBtnCls} disabled={act.busy}>{t('Book')}</button>
        </form>
      )}
      <Msgs error={act.error} ok={act.ok} />
      {list.err && <Banner kind="error">{list.err}</Banner>}
      {list.items.length === 0 && !list.err ? <p className="text-sm">{t('No appointments.')}</p> : (
        <div className="overflow-x-auto"><table className="w-full text-sm">
          <caption className="sr-only">{t('Appointments')}</caption>
          <thead><tr className="text-left"><th scope="col">{t('Patient')}</th><th scope="col">{t('Starts')}</th><th scope="col">{t('Provider')}</th><th scope="col">{t('Status')}</th>{mayAct && <th scope="col">{t('Actions')}</th>}</tr></thead>
          <tbody>{list.items.map((a) => (
            <tr key={a.id} className="border-t align-top" data-testid="appt-row">
              <td>{dash(a.patientId, t)}</td><td>{dash(a.startsAt, t)}</td><td>{dash(a.providerId, t)}</td><td>{a.status}</td>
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

function QueueTab({ api, t, mayAct, facilityId }: { api: Api; t: T; mayAct: boolean; facilityId: string }) {
  const list = useList<QueueTicket>(useCallback(async () => (await api.listTickets({ limit: 100 })).items, [api]), t);
  const [f, setF] = useState({ facilityId, patientId: '', servicePointCode: '' });
  const act = useAction(t);
  const write = useIdempotentWrite();
  const checkIn = (e: React.FormEvent) => {
    e.preventDefault();
    if (!f.patientId.trim() || !f.facilityId.trim() || !f.servicePointCode.trim()) return act.setError(t('Patient ID, facility and visit type are required.'));
    void act.run(async () => {
      const input = { facilityId: f.facilityId.trim(), patientId: f.patientId.trim(), servicePointCode: f.servicePointCode.trim() };
      await write(input, (key) => api.checkIn(input, key)); await list.reload(); return t('Patient checked in to the queue.');
    });
  };
  const move = (q: QueueTicket, action: TicketAction) => void act.run(async () => { await api.transitionTicket(q.id, { action }, q.version ?? 0); await list.reload(); return undefined; });
  return (
    <div className="space-y-4">
      {mayAct && (
        <form onSubmit={checkIn} className="grid sm:grid-cols-4 gap-3 items-end" aria-label={t('Check a patient in to the queue')}>
          <Field label={t('Patient ID')}>{(id) => <input id={id} className={inputCls} value={f.patientId} onChange={(e) => setF({ ...f, patientId: e.target.value })} />}</Field>
          <Field label={t('Facility ID')}>{(id) => <input id={id} className={inputCls} value={f.facilityId} onChange={(e) => setF({ ...f, facilityId: e.target.value })} />}</Field>
          <Field label={t('Service point code')}>{(id) => <input id={id} className={inputCls} value={f.servicePointCode} onChange={(e) => setF({ ...f, servicePointCode: e.target.value })} />}</Field>
          <button type="submit" className={primaryBtnCls} disabled={act.busy}>{t('Add to queue')}</button>
        </form>
      )}
      <Msgs error={act.error} ok={act.ok} />
      {list.err && <Banner kind="error">{list.err}</Banner>}
      {list.items.length === 0 && !list.err ? <p className="text-sm">{t('Nobody is in the queue.')}</p> : (
        <div className="overflow-x-auto"><table className="w-full text-sm">
          <caption className="sr-only">{t('Queue')}</caption>
          <thead><tr className="text-left"><th scope="col">{t('Ticket')}</th><th scope="col">{t('Service point')}</th><th scope="col">{t('Status')}</th><th scope="col">{t('Waiting (min)')}</th><th scope="col">{t('Wait target')}</th>{mayAct && <th scope="col">{t('Actions')}</th>}</tr></thead>
          <tbody>{list.items.map((q) => (
            <tr key={q.id} className="border-t" data-testid="ticket-row">
              <td>{dash(q.label ?? q.token, t)}</td><td>{dash(q.servicePointCode, t)}</td><td>{q.status}</td><td>{dash(q.waitMinutes, t)}</td>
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
  created: { action: 'send', label: 'Send' }, sent: { action: 'accept', label: 'Accept' }, accepted: { action: 'seen', label: 'Mark seen' }, seen: { action: 'close', label: 'Close' }, counter_referred: { action: 'close', label: 'Close' },
};

function ReferralsTab({ api, t, mayAct }: { api: Api; t: T; mayAct: boolean }) {
  const list = useList<Referral>(useCallback(async () => (await api.referralWorklist(100)).items, [api]), t);
  const [f, setF] = useState({ patientId: '', destinationFacilityName: '', careLevel: '', reasonText: '', transportRequired: false });
  const act = useAction(t);
  const write = useIdempotentWrite();
  const create = (e: React.FormEvent) => {
    e.preventDefault();
    if (!f.patientId.trim() || !f.destinationFacilityName.trim() || !f.careLevel.trim() || !f.reasonText.trim()) return act.setError(t('Patient, destination facility, care level and reason are required.'));
    void act.run(async () => {
      const input = { patientId: f.patientId.trim(), destinationFacilityName: f.destinationFacilityName.trim(), careLevel: f.careLevel.trim(), reasonText: f.reasonText.trim(), transportRequired: f.transportRequired };
      await write(input, (key) => api.createReferral(input, key)); await list.reload(); return t('Referral created.');
    });
  };
  return (
    <div className="space-y-4">
      {mayAct && (
        <form onSubmit={create} className="grid sm:grid-cols-2 gap-3 items-end" aria-label={t('Refer a patient')}>
          <Field label={t('Patient ID')}>{(id) => <input id={id} className={inputCls} value={f.patientId} onChange={(e) => setF({ ...f, patientId: e.target.value })} />}</Field>
          <Field label={t('Destination facility')}>{(id) => <input id={id} className={inputCls} value={f.destinationFacilityName} onChange={(e) => setF({ ...f, destinationFacilityName: e.target.value })} />}</Field>
          <Field label={t('Care level')}>{(id) => <input id={id} className={inputCls} value={f.careLevel} onChange={(e) => setF({ ...f, careLevel: e.target.value })} />}</Field>
          <Field label={t('Reason for referral')}>{(id) => <input id={id} className={inputCls} value={f.reasonText} onChange={(e) => setF({ ...f, reasonText: e.target.value })} />}</Field>
          <label className="flex items-center gap-2 text-sm min-h-[32px]"><input type="checkbox" className="w-5 h-5" checked={f.transportRequired} onChange={(e) => setF({ ...f, transportRequired: e.target.checked })} />{t('Transport required')}</label>
          <button type="submit" className={primaryBtnCls} disabled={act.busy}>{t('Create referral')}</button>
        </form>
      )}
      <Msgs error={act.error} ok={act.ok} />
      <h3 className="font-semibold text-sm">{t('Open referrals (not yet closed)')}</h3>
      {list.err && <Banner kind="error">{list.err}</Banner>}
      {list.items.length === 0 && !list.err ? <p className="text-sm">{t('No open referrals.')}</p> : (
        <div className="overflow-x-auto"><table className="w-full text-sm">
          <caption className="sr-only">{t('Referrals')}</caption>
          <thead><tr className="text-left"><th scope="col">{t('Patient')}</th><th scope="col">{t('Destination facility')}</th><th scope="col">{t('Reason for referral')}</th><th scope="col">{t('Status')}</th>{mayAct && <th scope="col">{t('Actions')}</th>}</tr></thead>
          <tbody>{list.items.map((r) => {
            const nx = NEXT[r.status];
            return (
              <tr key={r.id} className="border-t" data-testid="referral-row">
                <td>{dash(r.patientId, t)}</td><td>{dash(r.destinationFacilityName, t)}</td><td>{dash(r.reasonText, t)}</td><td>{r.status}</td>
                {mayAct && <td>{nx && <button className={btnCls} disabled={act.busy} onClick={() => void act.run(async () => { await api.transitionReferral(r.id, nx.action, r.version ?? 0); await list.reload(); return undefined; })}>{t(nx.label)}</button>}</td>}
              </tr>);
          })}</tbody>
        </table></div>
      )}
    </div>
  );
}
