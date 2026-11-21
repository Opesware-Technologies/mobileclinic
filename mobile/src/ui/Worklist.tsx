import { useQuery } from '@tanstack/react-query';
import type { ReactNode } from 'react';
import { View } from 'react-native';
import type { WorkItem } from '../api/types';
import { useApp } from '../AppProvider';
import type { WorkQueue } from '../auth/roles';
import { useI18n } from '../i18n';
import { Avatar, Empty, QueryView, Row, Section, T } from './components';
import { formatAge, minutesSince, sortWork, toPriority } from '../flow/logic';
import { PriorityChip, refetchEvery, rowPriority, useFocused } from '../flow/ui';
import { space } from './theme';

/**
 * Open items of one hospital-operations work queue, STAT > urgent > routine then oldest, refreshed every 30 s while focused. Generic: it performs no clinical action itself. A feature screen may make rows
 * open a detail page ({@code onOpen}) or render its own action under a row ({@code renderAction}); the pharmacy queue opens the
 * pharmacist's verification page (app/(staff)/pharmacy).
 */
export function Worklist({ queue, title, onOpen, renderAction, limit }: { queue: WorkQueue; title: string; onOpen?: (w: WorkItem) => void; renderAction?: (w: WorkItem) => ReactNode; limit?: number }) {
  const { t } = useI18n();
  const { ep } = useApp();
  const focused = useFocused();
  const q = useQuery({ queryKey: ['work', queue], queryFn: () => ep.workQueue(queue), refetchInterval: refetchEvery(focused) });
  return (
    <Section title={title}>
      <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} /> : <>{sortWork(d.items).slice(0, limit ?? d.items.length).map((w) => (
        <View key={w.id} style={{ paddingBottom: space.s }}>
          <Row priority={rowPriority(toPriority(w.priority))} leading={<Avatar name={w.patientName ?? w.title} />} title={w.title}
            subtitle={[w.patientName, w.quantity ? `×${w.quantity}` : null, formatAge(minutesSince(w.createdAt))].filter(Boolean).join(' · ')} onPress={onOpen ? () => onOpen(w) : undefined}
            right={<PriorityChip p={toPriority(w.priority)} />} />
          {w.detail ? <T variant="small" muted>{typeof w.detail === 'string' ? w.detail : ''}</T> : null}
          {renderAction ? renderAction(w) : null}
        </View>
      ))}</>}</QueryView>
    </Section>
  );
}
