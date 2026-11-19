import { useQuery } from '@tanstack/react-query';
import { useApp } from '../../src/AppProvider';
import { useI18n } from '../../src/i18n';
import { Badge, Card, Empty, QueryView, Row, Screen } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';

export default function Inbox() {
  const { t, lang } = useI18n();
  const { ep } = useApp();
  const q = useQuery({ queryKey: ['inbox', 'tasks'], queryFn: ep.inboxTasks });
  return (
    <RequireScreen id="inbox">
      <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
        <Card title={t('inbox')}>
          <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} /> : <>{d.items.map((x) => (
            <Row key={x.id} title={(lang === 'fr' ? x.summaryFr : x.summaryEn) || x.taskType} subtitle={`${x.taskType.replace(/_/g, ' ')} · ${new Date(x.createdAt).toLocaleString()}`}
              right={<Badge text={x.priority} tone={x.priority === 'critical' ? 'warning' : 'neutral'} />} />
          ))}</>}</QueryView>
        </Card>
      </Screen>
    </RequireScreen>
  );
}
