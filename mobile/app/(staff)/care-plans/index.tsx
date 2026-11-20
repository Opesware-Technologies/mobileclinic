import { useQuery } from '@tanstack/react-query';
import { router, Stack } from 'expo-router';
import { useState } from 'react';
import { useApp } from '../../../src/AppProvider';
import { Avatar, Badge, Button, Empty, Grid, ProblemView, Row, Screen, Section, Skeleton, Stat, TabStrip } from '../../../src/ui/components';
import { carePlanEndpoints, type CaseloadItem } from '../../../src/careplans/api';
import { yourDay } from '../../../src/careplans/logic';
import { useCp } from '../../../src/careplans/strings';
import { VisitRow } from '../../../src/careplans/ui';

type Tab = 'due' | 'overdue' | 'reviews' | 'caseload';

/** "My care-plan patients": due today, overdue (missed), monthly reviews due, the caseload (incl. self-subscriptions to accept), enrol a patient. Care team or admin. */
export default function CarePlanCaseload() {
  const { api } = useApp();
  const { s, lang } = useCp();
  const cp = carePlanEndpoints(api);
  const [tab, setTab] = useState<Tab>('due');
  const sum = useQuery({ queryKey: ['carePlans', 'summary'], queryFn: cp.summary });
  const due = useQuery({ queryKey: ['carePlans', 'due'], queryFn: cp.due, enabled: tab === 'due' });
  const over = useQuery({ queryKey: ['carePlans', 'overdue'], queryFn: cp.overdue, enabled: tab === 'overdue' });
  const rev = useQuery({ queryKey: ['carePlans', 'reviewsDue'], queryFn: cp.reviewsDue, enabled: tab === 'reviews' });
  const load = useQuery({ queryKey: ['carePlans', 'caseload'], queryFn: () => cp.caseload(), enabled: tab === 'caseload' });
  const items = (q: typeof due, empty: string) => q.isPending ? <Skeleton rows={3} /> : q.error ? <ProblemView error={q.error} onRetry={() => q.refetch()} /> : (q.data?.items ?? []).length === 0
    ? <Empty text={empty} icon="checkmark-done-outline" /> : <Section>{q.data!.items.map((c: CaseloadItem, i, all) => (
      <VisitRow key={c.visit.id} v={c.visit} last={i === all.length - 1} onPress={() => router.push(`/(staff)/care-plans/${c.visit.enrolmentId}`)} />))}</Section>;
  return (
    <>
      <Stack.Screen options={{ title: s('myCarePlanPatients') }} />
      <Screen onRefresh={() => { sum.refetch(); due.refetch(); over.refetch(); rev.refetch(); load.refetch(); }} refreshing={false}>
        {sum.error ? <ProblemView error={sum.error} onRetry={() => sum.refetch()} /> : (
          <Grid>
            <Stat icon="calendar-outline" label={s('dueToday')} value={sum.data ? String(sum.data.dueToday) : '–'} onPress={() => setTab('due')} />
            <Stat icon="alert-circle-outline" label={s('overdue')} value={sum.data ? String(sum.data.overdue) : '–'} tone={sum.data?.overdue ? 'warning' : 'neutral'} onPress={() => setTab('overdue')} />
            <Stat icon="clipboard-outline" label={s('reviewsDue')} value={sum.data ? String(sum.data.reviewsDue) : '–'} onPress={() => setTab('reviews')} />
            <Stat icon="person-add-outline" label={s('pendingAcceptance')} value={sum.data ? String(sum.data.pendingAcceptance) : '–'} onPress={() => setTab('caseload')} />
          </Grid>
        )}
        <TabStrip label={s('caseload')} value={tab} onChange={setTab} options={[{ value: 'due', label: s('dueToday') }, { value: 'overdue', label: s('overdue') }, { value: 'reviews', label: s('reviewsDue') }, { value: 'caseload', label: s('caseload') }]} />
        {tab === 'due' ? items(due, s('noDue')) : tab === 'overdue' ? items(over, s('noOverdue')) : tab === 'reviews' ? (
          rev.isPending ? <Skeleton rows={2} /> : rev.error ? <ProblemView error={rev.error} onRetry={() => rev.refetch()} /> : (rev.data?.items ?? []).length === 0 ? <Empty text={s('noReviews')} icon="clipboard-outline" /> : (
            <Section>{rev.data!.items.map((r, i, all) => <Row key={r.id} last={i === all.length - 1} leading={<Avatar icon="clipboard-outline" />} title={`${s('review')} ${r.period}`}
              right={<Badge text={r.status === 'signed' ? s('signed') : s('reviewsDue')} tone={r.status === 'signed' ? 'success' : 'warning'} />} onPress={() => router.push(`/(staff)/care-plans/review/${r.enrolmentId}`)} />)}</Section>)
        ) : load.isPending ? <Skeleton rows={3} /> : load.error ? <ProblemView error={load.error} onRetry={() => load.refetch()} /> : (load.data?.items ?? []).length === 0 ? <Empty text={s('noCaseload')} icon="people-outline" /> : (
          <Section>{load.data!.items.map((e, i, all) => <Row key={e.id} last={i === all.length - 1} leading={<Avatar icon="person-outline" />} title={e.patientId}
            subtitle={[yourDay(e.dayRule, lang), e.missedCount ? s('missedCount', { n: e.missedCount }) : null].filter(Boolean).join(' · ') || undefined}
            right={<Badge text={s(`st_${e.status}`)} tone={e.status === 'active' ? 'success' : e.status === 'pending_acceptance' ? 'warning' : 'info'} />} onPress={() => router.push(`/(staff)/care-plans/${e.id}`)} />)}</Section>
        )}
        <Button kind="secondary" icon="person-add-outline" title={s('enrol')} onPress={() => router.push('/(staff)/care-plans/enrol')} />
      </Screen>
    </>
  );
}
