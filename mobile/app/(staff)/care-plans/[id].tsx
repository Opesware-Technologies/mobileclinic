import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { useApp } from '../../../src/AppProvider';
import { Avatar, Badge, Button, Card, Field, KeyValue, ProblemView, Row, Screen, Section, Segmented, Skeleton, T } from '../../../src/ui/components';
import { useSnackbar } from '../../../src/ui/Snackbar';
import { carePlanEndpoints, type Visit } from '../../../src/careplans/api';
import { WEEKDAYS, yourDay } from '../../../src/careplans/logic';
import { useCp } from '../../../src/careplans/strings';
import { TrendCard, VisitRow } from '../../../src/careplans/ui';

/** Enrolment detail for the care team: your day, visits (mark attended / missed / excused), progress, accept a self-subscription, monthly review, Health Chat. */
export default function CarePlanEnrolment() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { api } = useApp();
  const { s, lang } = useCp();
  const qc = useQueryClient();
  const snack = useSnackbar();
  const cp = carePlanEndpoints(api);
  const q = useQuery({ queryKey: ['carePlans', 'enrolment', id], queryFn: () => cp.enrolment(id!) });
  const prog = useQuery({ queryKey: ['carePlans', 'progress', id], queryFn: () => cp.progress(id!), enabled: q.data?.enrolment.status === 'active' || q.data?.enrolment.status === 'paused' });
  const [sel, setSel] = useState<Visit | null>(null);
  const [weekday, setWeekday] = useState<string>('MONDAY');
  const [time, setTime] = useState('09:00');
  const done = () => { qc.invalidateQueries({ queryKey: ['carePlans'] }); snack.show({ text: s('done'), tone: 'success' }); setSel(null); };
  const mark = useMutation({ mutationFn: (a: 'attended' | 'missed' | 'excused') => cp.visitTransition(sel!, a), onSuccess: done });
  const accept = useMutation({ mutationFn: () => cp.accept(q.data!.enrolment, { weekday, monthDay: null, time, timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC' }), onSuccess: done });
  if (q.isPending) return <Screen><Skeleton rows={5} /></Screen>;
  if (q.error || !q.data) return <Screen><ProblemView error={q.error} onRetry={() => q.refetch()} /></Screen>;
  const e = q.data.enrolment;
  const timeOk = /^([01]\d|2[0-3]):[0-5]\d$/.test(time);
  return (
    <>
      <Stack.Screen options={{ title: e.patientId }} />
      <Screen onRefresh={() => { q.refetch(); prog.refetch(); }} refreshing={false} footer>
        <Card title={s('yourDay')} right={<Badge text={s(`st_${e.status}`)} tone={e.status === 'active' ? 'success' : 'info'} />}>
          <T variant="heading">{yourDay(e.dayRule, lang) ?? '—'}</T>
          {e.registryRef ? <KeyValue k={s('registry')} v={`${e.registryKind} · ${e.registryRef}`} last /> : null}
        </Card>
        {e.status === 'pending_acceptance' ? (
          <Card title={s('accept')}>
            <Segmented label={s('weekday')} value={weekday} onChange={setWeekday} options={WEEKDAYS.slice(0, 5).map((d) => ({ value: d, label: d.slice(0, 3) }))} />
            <Field label={s('time')} value={time} onChangeText={setTime} error={timeOk ? undefined : s('invalid')} />
            <Button title={s('accept')} disabled={!timeOk} busy={accept.isPending} onPress={() => accept.mutate()} />
            {accept.error ? <ProblemView error={accept.error} /> : null}
          </Card>
        ) : null}
        <Section title={s('visits')}>{q.data.visits.length === 0 ? <Row last title="—" /> : q.data.visits.slice(-10).map((v, i, all) => (
          <VisitRow key={v.id} v={v} last={i === all.length - 1} onPress={['planned', 'booked', 'missed'].includes(v.status) ? () => setSel(v) : undefined} />))}</Section>
        {sel ? (
          <Card title={s('seq', { n: sel.seq })}>
            <Button title={s('markAttended')} busy={mark.isPending && mark.variables === 'attended'} onPress={() => mark.mutate('attended')} />
            {sel.status !== 'missed' ? <Button kind="secondary" title={s('markMissed')} onPress={() => mark.mutate('missed')} /> : null}
            <Button kind="tertiary" title={s('markExcused')} onPress={() => mark.mutate('excused')} />
            {mark.error ? <ProblemView error={mark.error} /> : null}
          </Card>
        ) : null}
        {prog.data ? <>
          <Section title={s('progress')}>
            <KeyValue k={s('attendance')} v={prog.data.attendancePercent === null ? '—' : `${prog.data.attendancePercent}%`} num />
            <KeyValue k={s('refills')} v={prog.data.refillAdherencePercent === null ? '—' : `${prog.data.refillAdherencePercent}%`} num last />
          </Section>
          {prog.data.trends.map((t) => <TrendCard key={t.code} trend={t} />)}
        </> : null}
        <Section>
          <Row leading={<Avatar icon="clipboard-outline" />} title={s('review')} onPress={() => router.push(`/(staff)/care-plans/review/${e.id}`)} />
          <Row last leading={<Avatar icon="chatbubbles-outline" />} title={s('chat')} onPress={() => router.push(`/(staff)/care-plans/chat/${e.id}`)} />
        </Section>
      </Screen>
    </>
  );
}
