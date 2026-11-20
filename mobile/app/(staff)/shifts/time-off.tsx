import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Stack } from 'expo-router';
import { useState } from 'react';
import { useApp } from '../../../src/AppProvider';
import { Badge, Button, Empty, Field, FormSection, ProblemView, QueryView, Row, Screen, Section } from '../../../src/ui/components';
import { shiftEndpoints } from '../../../src/shifts/api';
import { useSt, validDate } from '../../../src/shifts/strings';

/** No leave module exists: "Request time off" is stored for HR approval (admin | hr_payroll decide; never the requester). */
export default function TimeOffScreen() {
  const { api } = useApp();
  const { s } = useSt();
  const qc = useQueryClient();
  const se = shiftEndpoints(api);
  const [start, setStart] = useState('');
  const [end, setEnd] = useState('');
  const [reason, setReason] = useState('');
  const q = useQuery({ queryKey: ['myTimeOff'], queryFn: se.myTimeOff });
  const ok = validDate(start) && validDate(end) && end >= start;
  const send = useMutation({ mutationFn: () => se.requestTimeOff({ startDate: start, endDate: end, reason: reason.trim() || null }), onSuccess: () => { setStart(''); setEnd(''); setReason(''); qc.invalidateQueries({ queryKey: ['myTimeOff'] }); } });
  const cancel = useMutation({ mutationFn: se.cancelTimeOff, onSuccess: () => qc.invalidateQueries({ queryKey: ['myTimeOff'] }) });
  return (
    <>
      <Stack.Screen options={{ title: s('timeOff') }} />
      <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
        <FormSection title={s('timeOff')}>
          <Field label={s('startDate')} value={start} onChangeText={setStart} autoCapitalize="none" error={start && !validDate(start) ? s('dateInvalid') : undefined} />
          <Field label={s('endDate')} value={end} onChangeText={setEnd} autoCapitalize="none" error={end && (!validDate(end) || end < start) ? s('dateInvalid') : undefined} />
          <Field label={s('reason')} value={reason} onChangeText={setReason} maxLength={500} />
          <Button title={s('send')} disabled={!ok} busy={send.isPending} onPress={() => send.mutate()} />
          {send.error ? <ProblemView error={send.error} /> : null}
        </FormSection>
        <Section title={s('timeOffList')}>
          <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={s('noTimeOff')} icon="airplane-outline" /> : <>{d.items.map((t, i) => (
            <Row key={t.id} last={i === d.items.length - 1} title={`${t.startDate} → ${t.endDate}`} subtitle={t.decisionNote ?? t.reason ?? undefined}
              right={t.status === 'pending' ? <Button compact kind="ghost" title={s('cancelRequest')} onPress={() => cancel.mutate(t)} /> : <Badge text={s(`to_${t.status}`)} tone={t.status === 'approved' ? 'success' : 'neutral'} />} />
          ))}</>}</QueryView>
        </Section>
      </Screen>
    </>
  );
}
