/**
 * "My achievements" (Me/More tab): period segmented control, headline counts with the previous-period comparison, per-role metric cards, a subtle
 * milestone celebration (static when Reduce Motion is on), the share composer with live preview, and the caller's shared cards (revocable).
 * iPad: summary and share composer side by side.
 */
import Ionicons from '@expo/vector-icons/Ionicons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { Animated, Alert, View } from 'react-native';
import { useApp } from '../AppProvider';
import { Badge, Button, Card, Empty, QueryView, Row, Screen, Section, Segmented, T, useWide } from '../ui/components';
import { useReduceMotion } from '../ui/motion';
import { colors, space } from '../ui/theme';
import { achievementEndpoints, PERIODS, type AchievementSummary, type Milestone, type Period } from './api';
import { delta } from './format';
import { ShareComposer } from './ShareComposer';
import { metricLabel, useAch, type AchKey } from './strings';

function Celebration({ m }: { m: Milestone }) {
  const { lang, a } = useAch();
  const reduce = useReduceMotion();
  const scale = useRef(new Animated.Value(reduce ? 1 : 0.96)).current;
  useEffect(() => {
    if (reduce) { scale.setValue(1); return; }
    Animated.spring(scale, { toValue: 1, friction: 6, useNativeDriver: true }).start();
  }, [reduce, scale]);
  return (
    <Animated.View style={{ transform: [{ scale }] }} testID="milestone-celebration" accessibilityLiveRegion="polite">
      <Card>
        <View style={{ flexDirection: 'row', gap: space.m, alignItems: 'flex-start' }}>
          <Ionicons name="ribbon-outline" size={28} color={colors.teal} accessibilityElementsHidden />
          <View style={{ flex: 1 }}>
            <T variant="label" style={{ color: colors.tealText }}>{a('milestoneReached')}</T>
            <T style={{ marginTop: space.xs }}>{lang === 'fr' ? m.message.fr : m.message.en}</T>
          </View>
        </View>
      </Card>
    </Animated.View>
  );
}

export function Summary({ s }: { s: AchievementSummary }) {
  const { lang, a } = useAch();
  const prev = a(`prev_${s.period.key}` as AchKey);
  const reached = s.milestones.filter((m) => m.reachedInPeriod);
  return (
    <View style={{ gap: space.l }}>
      {reached.map((m) => <Celebration key={`${m.kind}-${m.threshold}`} m={m} />)}
      <Card>
        <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.l }}>
          {[{ label: a('patientsAttended'), v: s.distinctPatients, p: s.previousDistinctPatients }, { label: a('tasksRecorded'), v: s.tasks, p: s.previousTasks }].map((x) => (
            <View key={x.label} style={{ flexGrow: 1, flexBasis: 140 }} accessible accessibilityLabel={`${x.label}: ${x.v}. ${a('vsPrevious', { period: prev, value: delta(lang, x.v, x.p) })}`}>
              <T variant="small" muted>{x.label}</T>
              <T variant="largeTitle" num style={{ color: colors.navy }}>{x.v}</T>
              <T variant="small" muted>{a('vsPrevious', { period: prev, value: delta(lang, x.v, x.p) })}</T>
            </View>
          ))}
        </View>
        <T variant="small" style={{ marginTop: space.m, color: colors.tealText }}>
          {s.streak.currentDays > 0 ? a('streakDays', { n: s.streak.currentDays }) : a('noStreak')} · {a('activeDays')}: {s.streak.activeDaysInPeriod}
        </T>
      </Card>
      {s.roles.map((role) => {
        const ms = s.metrics.filter((m) => m.roles[0] === role);
        if (ms.length === 0) return null;
        return (
          <Section key={role} title={a(`group_${role}` as AchKey)}>
            {ms.map((m, i) => (
              <Row key={m.key} last={i === ms.length - 1} title={metricLabel(lang, m.key)} subtitle={a('vsPrevious', { period: prev, value: delta(lang, m.count, m.previousCount) })}
                right={<T variant="heading" num style={{ color: colors.navy }}>{m.count}</T>} />
            ))}
          </Section>
        );
      })}
      <Card title={a('thankYou')}><T>{lang === 'fr' ? s.thankYou.fr : s.thankYou.en}</T></Card>
      {s.milestones.length === 0 ? <T variant="small" muted>{a('noMilestones')}</T> : null}
    </View>
  );
}

function MyCards() {
  const { api } = useApp();
  const { a, lang } = useAch();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['achievement-shares'], queryFn: () => achievementEndpoints(api).shares() });
  const revoke = useMutation({ mutationFn: (x: { id: string; version: number }) => achievementEndpoints(api).revoke(x.id, x.version),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['achievement-shares'] }) });
  return (
    <Section title={a('myCards')}>
      <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={a('noCards')} icon="share-social-outline" /> : <>{d.items.map((c, i) => (
        <Row key={c.id} last={i === d.items.length - 1} title={`${a(c.period)} · ${c.metrics.map((m) => `${m.count} ${metricLabel(lang, m.key).toLowerCase()}`).slice(0, 2).join(', ')}`}
          subtitle={new Date(c.createdAt).toLocaleDateString(lang === 'fr' ? 'fr-FR' : 'en-GB')}
          right={c.status === 'revoked' ? <Badge text={a('revoked')} tone="neutral" />
            : <Button compact kind="secondary" title={a('revoke')} onPress={() => Alert.alert(a('revoke'), a('revokeConfirm'), [{ text: 'OK', style: 'destructive', onPress: () => revoke.mutate({ id: c.id, version: c.version }) }, { text: '×', style: 'cancel' }])} />} />
      ))}</>}</QueryView>
    </Section>
  );
}

export function AchievementsScreen() {
  const { api, user } = useApp();
  const { a } = useAch();
  const wide = useWide();
  const [period, setPeriod] = useState<Period>('month');
  const [sharing, setSharing] = useState(false);
  const q = useQuery({ queryKey: ['my-achievements', period], queryFn: () => achievementEndpoints(api).summary(period) });
  const periodControl = <Segmented label={a('period')} value={period} onChange={(p) => { setPeriod(p); setSharing(false); }}
    options={PERIODS.map((p) => ({ value: p, label: a(`${p}Short` as AchKey) }))} />;
  return (
    <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching} subtitle={a('subtitle')}>
      {periodControl}
      <QueryView q={q}>{(s) => wide ? (
        <View style={{ flexDirection: 'row', gap: space.l, alignItems: 'flex-start' }}>
          <View style={{ flex: 1, gap: space.l }}><Summary s={s} /><MyCards /></View>
          <View style={{ flex: 1 }}><ShareComposer key={period} summary={s} fallbackName={user?.name ?? ''} width={420} /></View>
        </View>
      ) : (
        <View style={{ gap: space.l }}>
          <Summary s={s} />
          {sharing ? <ShareComposer key={period} summary={s} fallbackName={user?.name ?? ''} />
            : <Button title={a('share')} icon="share-social-outline" kind="secondary" onPress={() => setSharing(true)} />}
          <MyCards />
        </View>
      )}</QueryView>
    </Screen>
  );
}
