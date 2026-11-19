import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import * as Haptics from 'expo-haptics';
import { View } from 'react-native';
import { useApp } from '../AppProvider';
import type { WorkQueue } from '../auth/roles';
import { useI18n } from '../i18n';
import { Avatar, Badge, Button, Empty, ProblemView, QueryView, Row, Section, T } from './components';
import { space } from './theme';

/** Open items of one hospital-operations work queue; the pharmacy queue gets the Dispense action (pharmacist only). */
export function Worklist({ queue, title }: { queue: WorkQueue; title: string }) {
  const { t } = useI18n();
  const { ep, user } = useApp();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['work', queue], queryFn: () => ep.workQueue(queue) });
  const canDispense = queue === 'pharmacy' && !!user?.roles.includes('pharmacist');
  const dispense = useMutation({
    mutationFn: (id: string) => ep.dispense(id),
    onSuccess: () => { Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success).catch(() => undefined); qc.invalidateQueries({ queryKey: ['work', queue] }); },
  });
  return (
    <Section title={title}>
      {dispense.error ? <ProblemView error={dispense.error} /> : null}
      <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} /> : <>{d.items.map((w) => (
        <View key={w.id} style={{ paddingBottom: space.s }}>
          <Row last={!canDispense} priority={w.priority === 'stat' ? 'critical' : w.priority === 'urgent' ? 'urgent' : undefined} leading={<Avatar name={w.patientName ?? w.title} />} title={w.title} subtitle={`${w.patientName ?? ''}${w.quantity ? ` · ×${w.quantity}` : ''}`}
            right={w.priority && w.priority !== 'routine' ? <Badge text={String(w.priority)} tone="warning" /> : undefined} />
          {w.detail ? <T variant="small" muted>{String(w.detail)}</T> : null}
          {canDispense ? <Button kind="secondary" icon="checkmark-done-outline" title={t('dispense')} onPress={() => dispense.mutate(w.id)} busy={dispense.isPending && dispense.variables === w.id} haptic compact style={{ alignSelf: 'flex-start' }} /> : null}
        </View>
      ))}</>}</QueryView>
    </Section>
  );
}
