import { useQuery } from '@tanstack/react-query';
import type { ReactNode } from 'react';
import { View } from 'react-native';
import type { WorkItem } from '../api/types';
import { useApp } from '../AppProvider';
import type { WorkQueue } from '../auth/roles';
import { useI18n } from '../i18n';
import { Avatar, Badge, Empty, QueryView, Row, Section, T } from './components';
import { space } from './theme';

/**
 * Open items of one hospital-operations work queue. Generic: it performs no clinical action itself. A feature screen may make rows
 * open a detail page ({@code onOpen}) or render its own action under a row ({@code renderAction}); the pharmacy queue opens the
 * pharmacist's verification page (app/(staff)/pharmacy).
 */
export function Worklist({ queue, title, onOpen, renderAction }: { queue: WorkQueue; title: string; onOpen?: (w: WorkItem) => void; renderAction?: (w: WorkItem) => ReactNode }) {
  const { t } = useI18n();
  const { ep } = useApp();
  const q = useQuery({ queryKey: ['work', queue], queryFn: () => ep.workQueue(queue) });
  return (
    <Section title={title}>
      <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} /> : <>{d.items.map((w) => (
        <View key={w.id} style={{ paddingBottom: space.s }}>
          <Row priority={w.priority === 'stat' ? 'critical' : w.priority === 'urgent' ? 'urgent' : undefined} leading={<Avatar name={w.patientName ?? w.title} />} title={w.title}
            subtitle={`${w.patientName ?? ''}${w.quantity ? ` · ×${w.quantity}` : ''}`} onPress={onOpen ? () => onOpen(w) : undefined}
            right={w.priority && w.priority !== 'routine' ? <Badge text={String(w.priority)} tone="warning" /> : undefined} />
          {w.detail ? <T variant="small" muted>{typeof w.detail === 'string' ? w.detail : ''}</T> : null}
          {renderAction ? renderAction(w) : null}
        </View>
      ))}</>}</QueryView>
    </Section>
  );
}
