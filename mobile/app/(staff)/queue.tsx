import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import * as Haptics from 'expo-haptics';
import { router } from 'expo-router';
import { useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../../src/AppProvider';
import { canOpen } from '../../src/auth/roles';
import type { QueueTicket, TicketAction } from '../../src/api/types';
import { useI18n } from '../../src/i18n';
import { Avatar, Badge, Button, Empty, ProblemView, QueryView, Row, Screen, Section, Segmented, T } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';
import { SyncBanner } from '../../src/ui/SyncBanner';
import { colors, space } from '../../src/ui/theme';

export default function Queue() {
  const { t } = useI18n();
  const { ep, user, facilityId } = useApp();
  const qc = useQueryClient();
  const [status, setStatus] = useState<'waiting' | 'called' | 'serving'>('waiting');
  const q = useQuery({ queryKey: ['tickets', status, facilityId], queryFn: () => ep.tickets({ status, facilityId: facilityId ?? undefined }) });
  const move = useMutation({
    mutationFn: ({ tk, action }: { tk: QueueTicket; action: TicketAction }) => ep.transitionTicket(tk.id, action, tk.version ?? 0),
    onSuccess: () => { Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success).catch(() => undefined); qc.invalidateQueries({ queryKey: ['tickets'] }); },
  });
  const canTriage = canOpen(user?.roles ?? [], 'triage');

  return (
    <RequireScreen id="queue">
      <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
        <SyncBanner />
        <Segmented label={t('status')} value={status} onChange={setStatus}
          options={[{ value: 'waiting', label: t('waiting') }, { value: 'called', label: t('called') }, { value: 'serving', label: t('serving') }]} />
        {move.error ? <ProblemView error={move.error} onRetry={() => q.refetch()} /> : null}
        <Section>
          <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} icon="people-outline" /> : <>{d.items.map((tk, i) => (
            <View key={tk.id} style={{ borderBottomWidth: i === d.items.length - 1 ? 0 : 1, borderBottomColor: colors.hairline, paddingBottom: space.m }}>
              <Row last priority={tk.targetState === 'EXCEEDED' ? 'urgent' : undefined} leading={<Avatar name={tk.patientName ?? tk.token} />} title={tk.patientName ?? tk.token ?? ''}
                subtitle={`${tk.token ?? ''} · ${tk.servicePointCode ?? ''}`}
                right={tk.targetState === 'EXCEEDED' ? <Badge text={`${tk.waitMinutes ?? ''} min`} tone="warning" /> : <T variant="secondary" muted num>{tk.waitMinutes != null ? `${tk.waitMinutes} min` : ''}</T>} />
              <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s, paddingLeft: '13%' }}>
                {status === 'waiting' ? <Button compact kind="secondary" title={t('call')} onPress={() => move.mutate({ tk, action: 'call' })} busy={move.isPending && move.variables?.tk.id === tk.id} /> : null}
                {status === 'called' ? <Button compact kind="secondary" title={t('serve')} onPress={() => move.mutate({ tk, action: 'serve' })} /> : null}
                {canTriage && tk.patientId ? <Button compact kind="secondary" icon="pulse-outline" title={t('vitals')} onPress={() => router.push({ pathname: '/(staff)/triage', params: { patientId: tk.patientId!, label: `${tk.token ?? ''} ${tk.patientName ?? ''}`.trim() } })} /> : null}
              </View>
            </View>
          ))}</>}</QueryView>
        </Section>
      </Screen>
    </RequireScreen>
  );
}
