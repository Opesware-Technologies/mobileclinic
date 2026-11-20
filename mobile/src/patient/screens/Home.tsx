import { useState } from 'react';
import Ionicons from '@expo/vector-icons/Ionicons';
import { router } from 'expo-router';
import { Pressable, View } from 'react-native';
import { useWide, Card, Grid, Hero, HeroPill, ProblemView, Screen, Segmented, Skeleton, Stat, T } from '../../ui/components';
import { colors, radius, space } from '../../ui/theme';
import { dateTime, dayParts, money } from '../format';
import { useAppointments, useInvoices, useMessages, useResults, useSelection, useVisitTypeName } from '../hooks';
import { usePT, type PKey } from '../strings';
import { AmountDue, ApptBadge, DateLeaf, EqualRows, LeadIcon } from '../ui';
import { totalDue } from './Bills';
import { CarePlansHomeCard } from '../../careplans/ui';

function greeting(): PKey {
  const h = new Date().getHours();
  return h < 12 ? 'greetingMorning' : h < 18 ? 'greetingAfternoon' : 'greetingEvening';
}

function Quick({ icon, label, onPress }: { icon: keyof typeof Ionicons.glyphMap; label: string; onPress: () => void }) {
  return (
    <Pressable onPress={onPress} accessibilityRole="button" accessibilityLabel={label}
      style={({ pressed }) => [{ flex: 1, minHeight: 88, backgroundColor: colors.surface, borderRadius: radius.l, borderWidth: 1, borderColor: colors.hairline, padding: space.l, gap: space.s }, pressed && { backgroundColor: colors.bg }]}>
      <Ionicons name={icon} size={24} color={colors.navy} />
      <T variant="label">{label}</T>
    </Pressable>
  );
}

export function HomeScreen() {
  const [now] = useState(() => Date.now()); // render must stay pure: the clock is read once per mount
  const { t, lang } = usePT();
  const wide = useWide();
  const sel = useSelection();
  const appts = useAppointments();
  const results = useResults();
  const bills = useInvoices();
  const msgs = useMessages();
  const vtName = useVisitTypeName();
  const refresh = () => { sel.q.refetch(); appts.refetch(); results.refetch(); bills.refetch(); msgs.refetch(); };
  const p = sel.patient;
  const first = p?.fullName.split(' ')[0];

  if (!p) {
    return (
      <Screen hero={<Hero title={t(greeting())} />}>
        {sel.q.error ? <ProblemView error={sel.q.error} onRetry={() => sel.q.refetch()} /> : sel.q.isPending ? <Card><Skeleton rows={4} /></Card> : <Card><T muted>{t('noUpcoming')}</T></Card>}
      </Screen>
    );
  }
  const next = appts.data?.items.filter((a) => (a.status === 'booked' || a.status === 'requested' || a.status === 'checked_in') && new Date(a.startsAt).getTime() > now - 3600_000)
    .sort((a, b) => a.startsAt.localeCompare(b.startsAt))[0];
  const newResults = results.data?.items.filter((r) => r.seen === false).length;
  const due = bills.data ? totalDue(bills.data.items) : undefined;
  const unread = msgs.data?.items.filter((m) => !m.read).length;

  return (
    <Screen hero={<Hero title={`${t(greeting())}${first ? `, ${first}` : ''}`} subtitle={`${p.fullName} · ${t('clinicNumber')} ${p.clinicNumber}`}
      right={unread ? <HeroPill icon="mail-unread-outline" text={`${unread} ${t('unread')}`} /> : undefined} />} onRefresh={refresh} refreshing={appts.isRefetching} footer>
      {sel.patients.length > 1 ? <Segmented label={t('patientFor')} value={p.id} onChange={sel.select} options={sel.patients.map((x) => ({ value: x.id, label: x.fullName.split(' ')[0]! }))} /> : null}

      <Card title={t('nextVisit')} right={<T variant="label" style={{ color: colors.tealText }} onPress={() => router.push('/(patient)/(tabs)/appointments')} accessibilityRole="link">{t('viewAll')}</T>}>
        {appts.isPending && !appts.data ? <Skeleton rows={1} /> : appts.error && !appts.data ? <ProblemView error={appts.error} onRetry={() => appts.refetch()} /> : next ? (
          <Pressable accessibilityRole="button" accessibilityLabel={`${t('nextVisit')}: ${vtName(next)}, ${dateTime(next.startsAt, lang)}, ${next.providerName ?? ''}`}
            onPress={() => router.push(`/(patient)/appointment/${next.id}`)} style={{ flexDirection: 'row', gap: space.m, alignItems: 'center' }}>
            <DateLeaf {...dayParts(next.startsAt, lang)} />
            <View style={{ flex: 1, minWidth: 0 }}>
              <T variant="heading">{vtName(next)}</T>
              <T variant="secondary" muted>{dateTime(next.startsAt, lang)}</T>
              {next.providerName ? <T variant="secondary" muted>{next.providerName}{next.location ? ` · ${next.location}` : ''}</T> : null}
              <View style={{ marginTop: space.xs }}><ApptBadge status={next.status} /></View>
            </View>
          </Pressable>
        ) : <T muted>{t('noUpcoming')}</T>}
      </Card>

      <CarePlansHomeCard patientId={p.id} />

      {!wide ? <AmountDue label={t('amountDue')} value={due === undefined ? '—' : money(due, lang)} owing={!!due} paidText={t('allPaid')} onPress={() => router.push('/(patient)/(tabs)/bills')} /> : null}
      <EqualRows per={wide ? 3 : 2}>{wide ? [
        <Stat key="res" icon="flask-outline" label={t('newResults')} value={newResults === undefined ? '—' : String(newResults)} tone={newResults ? 'info' : 'neutral'}
          chip={newResults ? t('newBadge') : undefined} okText={t('released')} onPress={() => router.push({ pathname: '/(patient)/(tabs)/records', params: { tab: 'results' } })} />,
        <Stat key="due" icon="wallet-outline" label={t('amountDue')} value={due === undefined ? '—' : money(due, lang)} tone={due ? 'warning' : 'success'}
          chip={due ? t('balance') : undefined} okText={t('allPaid')} onPress={() => router.push('/(patient)/(tabs)/bills')} />,
        <Stat key="msg" icon="mail-outline" label={t('messages')} value={unread === undefined ? '—' : String(unread)} chip={unread ? t('unread') : undefined} okText={t('inbox')} tone="info"
          onPress={() => router.push('/(patient)/messages')} />,
      ] : [
        <Stat key="res" icon="flask-outline" label={t('newResults')} value={newResults === undefined ? '—' : String(newResults)} tone={newResults ? 'info' : 'neutral'}
          chip={newResults ? t('newBadge') : undefined} okText={t('released')} onPress={() => router.push({ pathname: '/(patient)/(tabs)/records', params: { tab: 'results' } })} />,
        <Stat key="msg" icon="mail-outline" label={t('messages')} value={unread === undefined ? '—' : String(unread)} chip={unread ? t('unread') : undefined} okText={t('inbox')} tone="info"
          onPress={() => router.push('/(patient)/messages')} />,
      ]}</EqualRows>

      <View style={{ gap: space.s }}>
        <T variant="label" muted accessibilityRole="header" style={{ paddingHorizontal: space.xs }}>{t('quickActions')}</T>
        <EqualRows per={wide ? 4 : 2}>{[
          <Quick key="r" icon="calendar-outline" label={t('requestVisit')} onPress={() => router.push('/(patient)/appointment/request')} />,
          <Quick key="p" icon="card-outline" label={t('payBill')} onPress={() => router.push('/(patient)/(tabs)/bills')} />,
          <Quick key="m" icon="flask-outline" label={t('myResults')} onPress={() => router.push({ pathname: '/(patient)/(tabs)/records', params: { tab: 'results' } })} />,
          <Quick key="d" icon="qr-code-outline" label={t('myDocuments')} onPress={() => router.push({ pathname: '/(patient)/(tabs)/records', params: { tab: 'documents' } })} />,
        ]}</EqualRows>
      </View>
      <View style={{ flexDirection: 'row', gap: space.s, alignItems: 'center', paddingHorizontal: space.xs }}>
        <LeadIcon name="lock-closed-outline" />
        <T variant="small" muted style={{ flex: 1 }}>{t('privacy')}</T>
      </View>
    </Screen>
  );
}
