import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Stack, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../../../../src/AppProvider';
import { Avatar, Button, Card, Empty, Field, ProblemView, Row, Screen, Section, Skeleton, T } from '../../../../src/ui/components';
import { colors, radius, space } from '../../../../src/ui/theme';
import { usePid, useResults } from '../../../../src/patient/hooks';
import { carePlanEndpoints } from '../../../../src/careplans/api';
import { useCp } from '../../../../src/careplans/strings';
import { NonEmergencyBanner } from '../../../../src/careplans/ui';

/** Health Chat with the care team of THIS plan only: data sharing and follow-up, not emergencies (banner always shown). Staff-internal chats are never visible here. */
export default function CarePlanChat() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { api } = useApp();
  const { s, locale } = useCp();
  const pid = usePid();
  const qc = useQueryClient();
  const cp = carePlanEndpoints(api);
  const [text, setText] = useState('');
  const q = useQuery({ queryKey: ['carePlans', 'chat', id], queryFn: () => cp.chat(pid!, id!), enabled: !!pid, refetchInterval: 30_000 });
  const plans = useQuery({ queryKey: ['carePlans', 'mine', pid], queryFn: () => cp.myPlans(pid!), enabled: !!pid });
  const mayOpen = plans.data?.items.find((p) => p.enrolment.id === id)?.patientMayOpenChat ?? false;
  const results = useResults();
  const share = useMutation({ mutationFn: (r: { id: string; name: string }) => cp.post(pid!, id!, text.trim() || r.name, { kind: 'lab_result', id: r.id }), onSuccess: () => { setText(''); qc.invalidateQueries({ queryKey: ['carePlans', 'chat', id] }); } });
  const send = useMutation({ mutationFn: () => cp.post(pid!, id!, text.trim()), onSuccess: () => { setText(''); qc.invalidateQueries({ queryKey: ['carePlans', 'chat', id] }); } });
  const open = useMutation({ mutationFn: () => cp.openChat(pid!, id!), onSuccess: () => qc.invalidateQueries({ queryKey: ['carePlans', 'chat', id] }) });
  const msgs = [...(q.data?.messages.items ?? [])].sort((a, b) => a.sentAt.localeCompare(b.sentAt));
  return (
    <>
      <Stack.Screen options={{ title: s('chat') }} />
      <Screen onRefresh={() => q.refetch()} refreshing={false}>
        <NonEmergencyBanner view={q.data} />
        {q.isPending ? <Skeleton rows={3} /> : q.error ? <ProblemView error={q.error} onRetry={() => q.refetch()} /> : (
          <Card>
            {msgs.length === 0 ? <Empty text={q.data?.open ? '—' : s('chatClosed')} icon="chatbubbles-outline" /> : msgs.map((m) => {
              const mine = m.direction === 'patient_to_clinic';
              return (
                <View key={m.id} style={{ alignSelf: mine ? 'flex-end' : 'flex-start', maxWidth: '85%', backgroundColor: mine ? colors.tealTint : colors.navyTint, borderRadius: radius.l, padding: space.m, marginVertical: space.xs }}
                  accessible accessibilityLabel={`${m.body}, ${new Date(m.sentAt).toLocaleString(locale)}`}>
                  <T>{m.body}</T>
                  {m.shareKind ? <T variant="small" muted>{s('shared', { kind: m.shareKind })}</T> : null}
                  <T variant="small" muted>{new Date(m.sentAt).toLocaleString(locale, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}</T>
                </View>
              );
            })}
          </Card>
        )}
        {q.data?.open ? <>
          <Field label={s('message')} value={text} onChangeText={setText} multiline maxLength={4000} />
          <Button title={s('send')} icon="send-outline" disabled={!text.trim()} busy={send.isPending} onPress={() => send.mutate()} />
          {send.error ? <ProblemView error={send.error} /> : share.error ? <ProblemView error={share.error} /> : null}
          {results.data?.items.length ? <Section title={s('shareResult')}>{results.data.items.slice(0, 5).map((r, i, all) => (
            <Row key={r.id} last={i === all.length - 1} leading={<Avatar icon="share-outline" />} title={r.testName} subtitle={r.releasedAt ? new Date(r.releasedAt).toLocaleDateString(locale) : undefined}
              onPress={() => share.mutate({ id: r.id, name: r.testName })} />
          ))}</Section> : null}
        </> : q.data && mayOpen ? <Button title={s('openChat')} busy={open.isPending} onPress={() => open.mutate()} /> : null}
      </Screen>
    </>
  );
}
