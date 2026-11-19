import { useQuery } from '@tanstack/react-query';
import { useApp } from '../../../src/AppProvider';
import { useI18n } from '../../../src/i18n';
import { Avatar, Badge, Empty, QueryView, Row, Screen, Section } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';

export default function Inbox() {
  const { t, lang } = useI18n();
  const { ep } = useApp();
  const q = useQuery({ queryKey: ['inbox', 'tasks'], queryFn: ep.inboxTasks });
  return (
    <RequireScreen id="inbox">
      <Screen title={t('inbox')} onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
        <Section>
          <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} icon="mail-open-outline" /> : <>{d.items.map((x, i) => (
            <Row key={x.id} last={i === d.items.length - 1} leading={<Avatar icon="document-text-outline" />}
              title={(lang === 'fr' ? x.summaryFr : x.summaryEn) || x.taskType} subtitle={`${x.taskType.replace(/_/g, ' ')} · ${new Date(x.createdAt).toLocaleString()}`}
              right={<Badge text={x.priority} tone={x.priority === 'critical' ? 'danger' : 'neutral'} />} />
          ))}</>}</QueryView>
        </Section>
      </Screen>
    </RequireScreen>
  );
}
