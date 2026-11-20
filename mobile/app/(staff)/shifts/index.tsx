import { useInfiniteQuery, useQuery } from '@tanstack/react-query';
import { router, Stack } from 'expo-router';
import { useMemo, useState } from 'react';
import { useApp } from '../../../src/AppProvider';
import { Avatar, Badge, Button, Empty, Grid, ProblemView, Row, Screen, Section, Segmented, Skeleton, Stat, TabStrip, useWide } from '../../../src/ui/components';
import { SelectPrompt, SplitView } from '../../../src/ui/patterns';
import { shiftEndpoints, type MyShift } from '../../../src/shifts/api';
import { calendarDays, dateLabel, formatMinutes, monthWindow, timeRange, weekWindow } from '../../../src/shifts/logic';
import { ShiftDetailPanel, STATUS_TONE } from '../../../src/shifts/ui';
import { useSt } from '../../../src/shifts/strings';

type Tab = 'upcoming' | 'past' | 'calendar';

/** "My shifts": upcoming / past (cursor), week or month calendar, hours this week and month; iPad: list left, detail right. Every staff role, own shifts only. */
export default function MyShifts() {
  const { api } = useApp();
  const { s, locale } = useSt();
  const wide = useWide();
  const se = shiftEndpoints(api);
  const [tab, setTab] = useState<Tab>('upcoming');
  const [span, setSpan] = useState<'week' | 'month'>('week');
  const [selected, setSelected] = useState<string | null>(null);
  const [now] = useState(() => new Date());
  const wk = useMemo(() => weekWindow(now), [now]);
  const mo = useMemo(() => monthWindow(now), [now]);
  const win = span === 'week' ? wk : mo;
  const weekH = useQuery({ queryKey: ['myShifts', 'hours', 'week', wk.from.toISOString()], queryFn: () => se.hours(wk.from.toISOString(), wk.to.toISOString()) });
  const monthH = useQuery({ queryKey: ['myShifts', 'hours', 'month', mo.from.toISOString()], queryFn: () => se.hours(mo.from.toISOString(), mo.to.toISOString()) });
  const list = useInfiniteQuery({
    queryKey: ['myShifts', 'list', tab], enabled: tab !== 'calendar', initialPageParam: undefined as string | undefined,
    queryFn: ({ pageParam }) => se.myShifts({ when: tab === 'past' ? 'past' : 'upcoming', cursor: pageParam }), getNextPageParam: (p) => p.nextCursor ?? undefined,
  });
  const cal = useQuery({ queryKey: ['myShifts', 'range', win.from.toISOString()], enabled: tab === 'calendar', queryFn: () => se.myShifts({ when: 'range', from: win.from.toISOString(), to: win.to.toISOString() }) });
  const open = (sh: MyShift) => (wide ? setSelected(sh.id) : router.push(`/(staff)/shifts/${sh.id}`));
  const row = (sh: MyShift, last: boolean) => (
    <Row key={sh.id} last={last} leading={<Avatar icon="time-outline" />} title={`${dateLabel(sh.startTime, locale)} · ${timeRange(sh, locale)}`} subtitle={`${sh.assignedArea} · ${sh.role}`}
      right={<Badge text={s(`st_${sh.status}`)} tone={STATUS_TONE[sh.status]} />} onPress={() => open(sh)} />
  );
  const h = (q: typeof weekH) => (q.data ? formatMinutes(q.data.scheduledMinutes) : '–');
  const items = list.data?.pages.flatMap((p) => p.items) ?? [];

  const left = (
    <>
      <Grid>
        <Stat icon="calendar-outline" label={`${s('thisWeek')} · ${s('scheduled')}`} value={h(weekH)} chip={weekH.data?.workedMinutes ? `${s('worked')} ${formatMinutes(weekH.data.workedMinutes)}` : undefined} />
        <Stat icon="calendar-number-outline" label={`${s('thisMonth')} · ${s('scheduled')}`} value={h(monthH)} chip={monthH.data ? s('shiftsCount', { n: monthH.data.shiftCount }) : undefined} />
      </Grid>
      <TabStrip label={s('myShifts')} value={tab} onChange={setTab} options={[{ value: 'upcoming', label: s('upcoming') }, { value: 'past', label: s('past') }, { value: 'calendar', label: s('calendar') }]} />
      {tab === 'calendar' ? <>
        <Segmented label={s('calendar')} value={span} onChange={setSpan} options={[{ value: 'week', label: s('week') }, { value: 'month', label: s('month') }]} />
        {cal.isPending ? <Skeleton rows={4} /> : cal.error ? <ProblemView error={cal.error} onRetry={() => cal.refetch()} /> : (
          <Section>
            {calendarDays(win.from, win.to, cal.data?.items ?? []).filter((d) => span === 'week' || d.shifts.length > 0).map((d, i, all) => d.shifts.length === 0
              ? <Row key={d.key} last={i === all.length - 1} title={d.date.toLocaleDateString(locale, { weekday: 'long', day: 'numeric', month: 'short' })} subtitle="–" />
              : d.shifts.map((sh, j) => row(sh, i === all.length - 1 && j === d.shifts.length - 1)))}
            {span === 'month' && (cal.data?.items.length ?? 0) === 0 ? <Empty text={s('noShifts')} icon="calendar-outline" /> : null}
          </Section>
        )}
      </> : list.isPending ? <Skeleton rows={4} /> : list.error ? <ProblemView error={list.error} onRetry={() => list.refetch()} /> : (
        <Section>
          {items.length === 0 ? <Empty text={s('noShifts')} icon="calendar-outline" /> : items.map((sh, i) => row(sh, i === items.length - 1))}
          {list.hasNextPage ? <Button kind="ghost" title="…" busy={list.isFetchingNextPage} onPress={() => list.fetchNextPage()} /> : null}
        </Section>
      )}
      <Section>
        <Row leading={<Avatar icon="swap-horizontal-outline" />} title={s('swaps')} onPress={() => router.push('/(staff)/shifts/swaps')} />
        <Row leading={<Avatar icon="airplane-outline" />} title={s('timeOff')} onPress={() => router.push('/(staff)/shifts/time-off')} />
        <Row last leading={<Avatar icon="close-circle-outline" />} title={s('availability')} onPress={() => router.push('/(staff)/shifts/availability')} />
      </Section>
    </>
  );
  return (
    <>
      <Stack.Screen options={{ title: s('myShifts') }} />
      <Screen onRefresh={() => { list.refetch(); cal.refetch(); weekH.refetch(); monthH.refetch(); }} refreshing={false}>
        <SplitView list={left} detail={selected ? <ShiftDetailPanel key={selected} id={selected} /> : <SelectPrompt text={s('selectShift')} />} />
      </Screen>
    </>
  );
}
