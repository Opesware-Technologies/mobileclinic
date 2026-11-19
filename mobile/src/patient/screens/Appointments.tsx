import { router } from 'expo-router';
import { useState } from 'react';
import { View } from 'react-native';
import { Button, Card, Field, KeyValue, NotAvailable, ProblemView, Screen, Section, Segmented, Row, Skeleton, T, Toast, useWide, FormSection } from '../../ui/components';
import { space } from '../../ui/theme';
import { dateTime, dayParts, isFutureDate } from '../format';
import { VISIT_TYPES } from '../api';
import { useAppointments, useCancelAppointment, useItem, useRequestAppointment, useRequestFacility, useRescheduleAppointment } from '../hooks';
import { usePT, type PKey } from '../strings';
import type { Appointment } from '../types';
import { ApptBadge, DateLeaf, DetailFrame, DetailHeader, isUnavailable, ListState, SelectPrompt, Sheet, SplitView, type Mode } from '../ui';

const isUpcoming = (a: Appointment) => new Date(a.startsAt).getTime() >= Date.now() - 3600_000 && !['cancelled', 'completed', 'rescheduled', 'no_show'].includes(a.status);

export function AppointmentRow({ a, onPress, last }: { a: Appointment; onPress: () => void; last?: boolean }) {
  const { lang } = usePT();
  const p = dayParts(a.startsAt, lang);
  return (
    <Row title={a.visitType} subtitle={`${dateTime(a.startsAt, lang)}${a.providerName ? ` · ${a.providerName}` : ''}`} onPress={onPress} last={last}
      leading={<DateLeaf day={p.day} month={p.month} muted={!isUpcoming(a)} />} right={<ApptBadge status={a.status} />} />
  );
}

export function AppointmentsScreen() {
  const { t } = usePT();
  const q = useAppointments();
  const wide = useWide();
  const [sel, setSel] = useState<string | null>(null);
  const open = (id: string) => (wide ? setSel(id) : router.push(`/(patient)/appointment/${id}`));
  const list = (
    <ListState q={q} empty={t('noAppointments')} emptyIcon="calendar-outline" what={t('visits')}>{(items) => {
      const up = items.filter(isUpcoming).sort((a, b) => a.startsAt.localeCompare(b.startsAt));
      const past = items.filter((a) => !isUpcoming(a)).sort((a, b) => b.startsAt.localeCompare(a.startsAt));
      return (
        <>
          {up.length ? <Section title={t('upcoming')}>{up.map((a, i) => <AppointmentRow key={a.id} a={a} onPress={() => open(a.id)} last={i === up.length - 1} />)}</Section> : <Card><T muted>{t('noUpcoming')}</T></Card>}
          {past.length ? <Section title={t('past')}>{past.map((a, i) => <AppointmentRow key={a.id} a={a} onPress={() => open(a.id)} last={i === past.length - 1} />)}</Section> : null}
        </>
      );
    }}</ListState>
  );
  const firstUp = q.data?.items.find(isUpcoming)?.id ?? q.data?.items[0]?.id;
  return (
    <Screen title={t('visits')} onRefresh={() => q.refetch()} refreshing={q.isRefetching}
      actionBar={wide ? undefined : <Button title={t('requestVisit')} icon="add" onPress={() => router.push('/(patient)/appointment/request')} />}>
      {wide ? <Button title={t('requestVisit')} icon="add" onPress={() => router.push('/(patient)/appointment/request')} style={{ alignSelf: 'flex-start', flexGrow: 0 }} /> : null}
      <SplitView list={list} detail={(sel ?? firstUp) ? <AppointmentDetail id={(sel ?? firstUp)!} mode="inline" /> : <SelectPrompt />} />
    </Screen>
  );
}

export function AppointmentDetail({ id, mode }: { id: string; mode: Mode }) {
  const { t, lang } = usePT();
  const q = useItem(useAppointments(), id);
  const [sheet, setSheet] = useState<'cancel' | 'reschedule' | null>(null);
  const [reason, setReason] = useState('');
  const [date, setDate] = useState('');
  const [done, setDone] = useState<string | null>(null);
  const cancel = useCancelAppointment();
  const resched = useRescheduleAppointment();
  const a = q.data;
  if (!a) {
    if (q.isPending) return <DetailFrame mode={mode}><Card><Skeleton rows={4} /></Card></DetailFrame>;
    return <DetailFrame mode={mode}><ProblemView error={q.error ?? new Error(t('noAppointments'))} onRetry={() => q.refetch()} /></DetailFrame>;
  }
  const reasonOk = reason.trim().length >= 3;
  const m = sheet === 'cancel' ? cancel : resched;
  const close = () => { setSheet(null); setReason(''); setDate(''); m.reset(); };
  const submit = () => {
    if (sheet === 'cancel') cancel.mutate({ appt: a, reason: reason.trim() }, { onSuccess: () => { close(); setDone(t('cancelled')); } });
    else resched.mutate({ appt: a, preferredDate: date, reason: reason.trim() }, { onSuccess: () => { close(); setDone(t('requestSent')); } });
  };
  const live = a.status === 'booked' || a.status === 'requested';
  const actions = live && (a.canReschedule || a.canCancel) ? (
    <>
      {a.canReschedule ? <Button kind="secondary" title={t('reschedule')} onPress={() => setSheet('reschedule')} style={{ flex: 1 }} /> : null}
      {a.canCancel ? <Button kind="danger" title={t('cancelVisit')} onPress={() => setSheet('cancel')} style={{ flex: 1 }} /> : null}
    </>
  ) : null;
  return (
    <DetailFrame mode={mode} actions={actions} onRefresh={() => q.refetch()}>
      {done ? <Toast text={done} /> : null}
      <DetailHeader overline={t('appointment')} title={a.visitType} subtitle={dateTime(a.startsAt, lang)} icon="calendar" chip={<ApptBadge status={a.status} />} />
      <Section>
        <KeyValue k={t('when')} v={dateTime(a.startsAt, lang)} />
        {a.providerName ? <KeyValue k={t('clinician')} v={a.providerName} /> : null}
        {a.location ? <KeyValue k={t('location')} v={a.location} /> : null}
        {a.reason ? <KeyValue k={t('reason')} v={a.reason} /> : null}
        <KeyValue k={t('status')} v={t(`st_${a.status}` as PKey)} last />
      </Section>
      <Sheet visible={sheet !== null} onClose={close} title={sheet === 'cancel' ? t('cancelTitle') : t('rescheduleTitle')} body={sheet === 'cancel' ? t('cancelBody') : t('rescheduleBody')}>
        {sheet === 'reschedule' ? <Field label={t('preferredDate')} hint={t('preferredDateHint')} value={date} onChangeText={setDate} error={isFutureDate(date) ? null : t('dateInvalid')} keyboardType="numbers-and-punctuation" autoCorrect={false} /> : null}
        <Field label={t('reason')} value={reason} onChangeText={setReason} multiline error={reasonOk ? null : t('reasonRequired')} style={{ minHeight: 88, textAlignVertical: 'top', paddingTop: space.m }} />
        {m.error ? (isUnavailable(m.error) ? <NotAvailable /> : <ProblemView error={m.error} />) : null}
        <View style={{ gap: space.s }}>
          <Button kind={sheet === 'cancel' ? 'danger' : 'primary'} haptic busy={m.isPending} disabled={!reasonOk || (sheet === 'reschedule' && !isFutureDate(date))}
            title={sheet === 'cancel' ? t('cancelVisit') : t('sendRequest')} onPress={submit} />
          <Button kind="tertiary" title={sheet === 'cancel' ? t('keepVisit') : t('cancel')} onPress={close} />
        </View>
      </Sheet>
    </DetailFrame>
  );
}

const TYPE_LABEL: Record<(typeof VISIT_TYPES)[number], PKey> = { GENERAL_CONSULTATION: 'generalConsultation', FOLLOW_UP: 'followUp', ANTENATAL: 'antenatal', VACCINATION: 'vaccination' };
const TYPES = VISIT_TYPES;
export function RequestAppointmentScreen() {
  const { t } = usePT();
  const [type, setType] = useState<(typeof VISIT_TYPES)[number]>('GENERAL_CONSULTATION');
  const facilityId = useRequestFacility();
  const [period, setPeriod] = useState<'morning' | 'afternoon' | 'any'>('any');
  const [date, setDate] = useState('');
  const [confirm, setConfirm] = useState(false);
  const m = useRequestAppointment();
  const valid = isFutureDate(date);
  if (m.isSuccess) {
    return <Screen actionBar={<Button title={t('visits')} onPress={() => router.back()} />}><Toast text={t('requestSent')} /></Screen>;
  }
  return (
    <Screen actionBar={<Button title={t('sendRequest')} disabled={!valid} onPress={() => setConfirm(true)} />}>
      <T variant="secondary" muted>{t('requestIntro')}</T>
      <FormSection title={t('visitType')}>
        {TYPES.map((k, i) => <Row key={k} title={t(TYPE_LABEL[k])} onPress={() => setType(k)} last={i === TYPES.length - 1}
          accessibilityLabel={`${t(TYPE_LABEL[k])}${type === k ? ', ✓' : ''}`} right={type === k ? <T style={{ color: '#00706E', fontWeight: '700' }}>✓</T> : undefined} />)}
      </FormSection>
      <FormSection title={t('when')}>
        <Field label={t('preferredDate')} hint={t('preferredDateHint')} value={date} onChangeText={setDate} error={isFutureDate(date) ? null : t('dateInvalid')} keyboardType="numbers-and-punctuation" autoCorrect={false} />
        <T variant="label" style={{ marginBottom: space.s }}>{t('period')}</T>
        <Segmented label={t('period')} value={period} onChange={setPeriod} options={[{ value: 'morning', label: t('morning') }, { value: 'afternoon', label: t('afternoon') }, { value: 'any', label: t('any') }]} />
        <View style={{ height: space.l }} />
      </FormSection>
      <Sheet visible={confirm} onClose={() => setConfirm(false)} title={t('requestTitle')} body={`${t(TYPE_LABEL[type])} · ${date} · ${t(period)}`}>
        {!facilityId ? <T style={{ color: '#B42318' }}>{t('noFacility')}</T> : null}
        {m.error ? (isUnavailable(m.error) ? <NotAvailable /> : <ProblemView error={m.error} />) : null}
        <Button title={t('sendRequest')} haptic busy={m.isPending} disabled={!facilityId} onPress={() => m.mutate({ facilityId: facilityId!, visitTypeCode: type, preferredDate: date, period }, { onSuccess: () => setConfirm(false) })} />
        <Button kind="tertiary" title={t('cancel')} onPress={() => setConfirm(false)} />
      </Sheet>
    </Screen>
  );
}
