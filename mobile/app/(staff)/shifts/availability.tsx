import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Stack } from 'expo-router';
import { useState } from 'react';
import { useApp } from '../../../src/AppProvider';
import { Button, Empty, Field, FormSection, ProblemView, QueryView, Row, Screen, Section } from '../../../src/ui/components';
import { shiftEndpoints } from '../../../src/shifts/api';
import { ymd } from '../../../src/shifts/logic';
import { useSt, validDate } from '../../../src/shifts/strings';

/** Unavailable days (next 92 days) for HR planning. */
export default function Availability() {
  const { api } = useApp();
  const { s, locale } = useSt();
  const qc = useQueryClient();
  const se = shiftEndpoints(api);
  const [range] = useState(() => { const f = new Date(); const t = new Date(); t.setDate(t.getDate() + 92); return { from: ymd(f), to: ymd(t) }; });
  const [day, setDay] = useState('');
  const [note, setNote] = useState('');
  const q = useQuery({ queryKey: ['myUnavailability', range.from], queryFn: () => se.myUnavailability(range.from, range.to) });
  const add = useMutation({ mutationFn: () => se.markUnavailable(day, note.trim() || null), onSuccess: () => { setDay(''); setNote(''); qc.invalidateQueries({ queryKey: ['myUnavailability'] }); } });
  const del = useMutation({ mutationFn: se.withdrawUnavailable, onSuccess: () => qc.invalidateQueries({ queryKey: ['myUnavailability'] }) });
  return (
    <>
      <Stack.Screen options={{ title: s('availability') }} />
      <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
        <FormSection title={s('markUnavailable')} footer={s('availabilityHint')}>
          <Field label={s('day')} value={day} onChangeText={setDay} autoCapitalize="none" error={day && !validDate(day) ? s('dateInvalid') : undefined} />
          <Field label={s('reason')} value={note} onChangeText={setNote} maxLength={300} />
          <Button title={s('markUnavailable')} disabled={!validDate(day)} busy={add.isPending} onPress={() => add.mutate()} />
          {add.error ? <ProblemView error={add.error} /> : null}
        </FormSection>
        <Section title={s('unavailableDays')}>
          <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={s('noUnavailable')} icon="calendar-outline" /> : <>{d.items.map((u, i) => (
            <Row key={u.id} last={i === d.items.length - 1} title={new Date(`${u.day}T12:00:00`).toLocaleDateString(locale, { weekday: 'long', day: 'numeric', month: 'long' })} subtitle={u.note ?? undefined}
              right={<Button compact kind="ghost" title={s('withdraw')} onPress={() => del.mutate(u)} />} />
          ))}</>}</QueryView>
        </Section>
      </Screen>
    </>
  );
}
