import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Stack, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../../../../src/AppProvider';
import { Button, Card, Empty, Field, ProblemView, Screen, Skeleton, T } from '../../../../src/ui/components';
import { colors, radius, space } from '../../../../src/ui/theme';
import { carePlanEndpoints } from '../../../../src/careplans/api';
import { useCp } from '../../../../src/careplans/strings';
import { NonEmergencyBanner } from '../../../../src/careplans/ui';

/** Care-team side of the enrolment's Health Chat (care-team members only; reading stamps the disclosure log's first view). */
export default function StaffCarePlanChat() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { api } = useApp();
  const { s, locale } = useCp();
  const qc = useQueryClient();
  const cp = carePlanEndpoints(api);
  const [text, setText] = useState('');
  const q = useQuery({ queryKey: ['carePlans', 'staffChat', id], queryFn: () => cp.staffChat(id!), refetchInterval: 30_000 });
  const send = useMutation({ mutationFn: () => cp.staffPost(id!, text.trim()), onSuccess: () => { setText(''); qc.invalidateQueries({ queryKey: ['carePlans', 'staffChat', id] }); } });
  const open = useMutation({ mutationFn: () => cp.staffOpenChat(id!), onSuccess: () => qc.invalidateQueries({ queryKey: ['carePlans', 'staffChat', id] }) });
  const msgs = [...(q.data?.messages.items ?? [])].sort((a, b) => a.sentAt.localeCompare(b.sentAt));
  return (
    <>
      <Stack.Screen options={{ title: s('chat') }} />
      <Screen onRefresh={() => q.refetch()} refreshing={false}>
        <NonEmergencyBanner view={q.data} />
        {q.isPending ? <Skeleton rows={3} /> : q.error ? <ProblemView error={q.error} onRetry={() => q.refetch()} /> : (
          <Card>{msgs.length === 0 ? <Empty text={q.data?.open ? '—' : s('chatClosed')} icon="chatbubbles-outline" /> : msgs.map((m) => {
            const team = m.direction === 'clinic_to_patient';
            return (
              <View key={m.id} style={{ alignSelf: team ? 'flex-end' : 'flex-start', maxWidth: '85%', backgroundColor: team ? colors.tealTint : colors.navyTint, borderRadius: radius.l, padding: space.m, marginVertical: space.xs }}
                accessible accessibilityLabel={`${m.body}, ${new Date(m.sentAt).toLocaleString(locale)}`}>
                <T>{m.body}</T>
                {m.shareKind ? <T variant="small" muted>{s('shared', { kind: `${m.shareKind} ${m.shareRef ?? ''}` })}</T> : null}
                <T variant="small" muted>{new Date(m.sentAt).toLocaleString(locale, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}</T>
              </View>
            );
          })}</Card>
        )}
        {q.data?.open ? <>
          <Field label={s('message')} value={text} onChangeText={setText} multiline maxLength={4000} />
          <Button title={s('send')} icon="send-outline" disabled={!text.trim()} busy={send.isPending} onPress={() => send.mutate()} />
          {send.error ? <ProblemView error={send.error} /> : null}
        </> : q.data ? <><Button title={s('openChat')} busy={open.isPending} onPress={() => open.mutate()} />{open.error ? <ProblemView error={open.error} /> : null}</> : null}
      </Screen>
    </>
  );
}
