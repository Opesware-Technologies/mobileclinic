import { router } from 'expo-router';
import { useState } from 'react';
import Ionicons from '@expo/vector-icons/Ionicons';
import { Pressable, StyleSheet, View } from 'react-native';
import { Button, Card, Field, KeyValue, NotAvailable, ProblemView, Screen, Section, Segmented, Row, Skeleton, T, Toast, useWide, FormSection } from '../../ui/components';
import { colors, space } from '../../ui/theme';
import { dateTime, dayParts, isFutureDate } from '../format';
import { ApiProblem } from '../../api/problem';
import { useAppointments, useCancelAppointment, useItem, useRequestAppointment, useRequestFacility, useRescheduleAppointment, useVisitTypeName, useVisitTypes } from '../hooks';
import { usePT, type PKey } from '../strings';
import type { Appointment } from '../types';
import { ApptBadge, DateLeaf, DetailFrame, DetailHeader, isUnavailable, ListState, SelectPrompt, Sheet, SplitView, type Mode } from '../ui';

const isUpcoming = (a: Appointment) => new Date(a.startsAt).getTime() >= Date.now() - 3600_000 && !['cancelled', 'completed', 'rescheduled', 'no_show'].includes(a.status);

/** Visit row: date leaf · type / time / clinician · status chip on its own line so nothing squeezes at 320 pt or 1.4× text. */
export function AppointmentRow({ a, onPress, last }: { a: Appointment; onPress: () => void; last?: boolean }) {
  const { t, lang } = usePT();
  const vtName = useVisitTypeName();
  const p = dayParts(a.startsAt, lang);
  return (
    <Pressable onPress={onPress} accessibilityRole="button" accessibilityLabel={`${vtName(a)}, ${dateTime(a.startsAt, lang)}, ${t(`st_${a.status}` as PKey)}`}
      style={({ pressed }) => [{ flexDirection: 'row', alignItems: 'center', gap: space.m, paddingVertical: space.m, borderBottomWidth: last ? 0 : StyleSheet.hairlineWidth, borderBottomColor: colors.hairline }, pressed && { backgroundColor: colors.bg }]}>
      <DateLeaf day={p.day} month={p.month} muted={!isUpcoming(a)} />
      <View style={{ flex: 1, minWidth: 0, gap: 2 }}>
        <T style={{ fontWeight: '500' }}>{vtName(a)}</T>
        <T variant="secondary" muted>{dateTime(a.startsAt, lang)}</T>
        {a.providerName ? <T variant="secondary" muted>{a.providerName}</T> : null}
        <View style={{ marginTop: space.xs }}><ApptBadge status={a.status} /></View>
      </View>
      <Ionicons name="chevron-forward" size={18} color={colors.textMuted} />
    </Pressable>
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
  const vtName = useVisitTypeName();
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
      <DetailHeader overline={t('appointment')} title={vtName(a)} subtitle={dateTime(a.startsAt, lang)} icon="calendar" chip={<ApptBadge status={a.status} />} />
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

/** 422 FACILITY_NOT_ALLOWED → a plain explanation instead of the server's code. */
function RequestError({ error }: { error: unknown }) {
  const { t } = usePT();
  if (isUnavailable(error)) return <NotAvailable />;
  if (error instanceof ApiProblem && error.status === 422 && /FACILITY_NOT_ALLOWED/.test(`${error.problem.detail ?? ''} ${(error.problem as { code?: string }).code ?? ''}`)) {
    return <Card><T accessibilityRole="alert">{t('facilityNotAllowed')}</T></Card>;
  }
  return <ProblemView error={error} />;
}

export function RequestAppointmentScreen() {
  const { t, lang } = usePT();
  const types = useVisitTypes();
  const [code, setCode] = useState<string | null>(null);
  const facilityId = useRequestFacility();
  const [period, setPeriod] = useState<'morning' | 'afternoon' | 'any'>('any');
  const [date, setDate] = useState('');
  const [reason, setReason] = useState('');
  const [confirm, setConfirm] = useState(false);
  const m = useRequestAppointment();
  const list = types.data ?? [];
  const vt = list.find((x) => x.code === code) ?? list[0];
  const name = (x: { nameEn: string; nameFr: string }) => (lang === 'fr' ? x.nameFr || x.nameEn : x.nameEn || x.nameFr);
  const valid = !!vt && isFutureDate(date) && reason.length <= 300;
  if (m.isSuccess) {
    return <Screen actionBar={<Button title={t('visits')} onPress={() => router.back()} />}><Toast text={t('requestSent')} /></Screen>;
  }
  return (
    <Screen actionBar={<Button title={t('sendRequest')} disabled={!valid} onPress={() => setConfirm(true)} />}>
      <T variant="secondary" muted>{t('requestIntro')}</T>
      <FormSection title={t('visitType')}>
        {types.isPending ? <Skeleton rows={3} /> : types.error && !types.data ? (isUnavailable(types.error) ? <T muted>{t('noVisitTypes')}</T> : <ProblemView error={types.error} onRetry={() => types.refetch()} />)
          : list.length === 0 ? <T muted style={{ paddingVertical: space.m }}>{t('noVisitTypes')}</T>
          : list.map((x, i) => {
            const on = vt?.code === x.code;
            return <Row key={x.code} title={name(x)} subtitle={x.defaultMinutes ? `${x.defaultMinutes} min` : undefined} onPress={() => setCode(x.code)} last={i === list.length - 1}
              accessibilityLabel={`${name(x)}${on ? ', ✓' : ''}`} right={on ? <T style={{ color: '#00706E', fontWeight: '700' }}>✓</T> : undefined} />;
          })}
      </FormSection>
      <FormSection title={t('when')}>
        <Field label={t('preferredDate')} hint={t('preferredDateHint')} value={date} onChangeText={setDate} error={isFutureDate(date) ? null : t('dateInvalid')} keyboardType="numbers-and-punctuation" autoCorrect={false} />
        <T variant="label" style={{ marginBottom: space.s }}>{t('period')}</T>
        <Segmented label={t('period')} value={period} onChange={setPeriod} options={[{ value: 'morning', label: t('morning') }, { value: 'afternoon', label: t('afternoon') }, { value: 'any', label: t('any') }]} />
        <View style={{ height: space.l }} />
      </FormSection>
      <FormSection title={t('reasonOptional')}>
        <Field label={t('reasonOptional')} hint={`${t('reasonHint')} ${reason.length}/300`} value={reason} onChangeText={setReason} multiline maxLength={300}
          style={{ minHeight: 88, textAlignVertical: 'top', paddingTop: space.m }} />
      </FormSection>
      <Sheet visible={confirm} onClose={() => setConfirm(false)} title={t('requestTitle')} body={`${vt ? name(vt) : ''} · ${date} · ${t(period)}`}>
        {!facilityId ? <T style={{ color: '#B42318' }}>{t('noFacility')}</T> : null}
        {m.error ? <RequestError error={m.error} /> : null}
        <Button title={t('sendRequest')} haptic busy={m.isPending} disabled={!facilityId || !vt}
          onPress={() => m.mutate({ facilityId: facilityId!, visitTypeCode: vt!.code, preferredDate: date, period, minutes: vt!.defaultMinutes, reason }, { onSuccess: () => setConfirm(false) })} />
        <Button kind="tertiary" title={t('cancel')} onPress={() => setConfirm(false)} />
      </Sheet>
    </Screen>
  );
}
