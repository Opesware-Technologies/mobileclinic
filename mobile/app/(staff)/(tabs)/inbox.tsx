import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useApp } from '../../../src/AppProvider';
import { useI18n } from '../../../src/i18n';
import { flowLabel } from '../../../src/flows/strings';
import { Avatar, Badge, Empty, QueryView, Row, Screen, Section } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';
import { formatDate } from '../../../src/ui/format';

/** Inbox: clinical tasks to sign (GET /outpatient-clinical/clinician-inbox-tasks). Notifications open from the header bell. */
export default function Inbox() {
  const { t, lang } = useI18n();
  const { ep } = useApp();
  const tasks = useQuery({ queryKey: ['inbox', 'tasks'], queryFn: ep.inboxTasks });
  // clinical tasks are signed (W4, with a confirmation sheet) from their detail page
  return (
    <RequireScreen id="inbox">
      <Screen title={t('inbox')} onRefresh={() => tasks.refetch()} refreshing={tasks.isRefetching}>
        <Section title={t('clinicalTasks')}>
          <QueryView q={tasks}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} icon="mail-open-outline" /> : <>{d.items.map((x, i) => (
            <Row key={x.id} last={i === d.items.length - 1} leading={<Avatar icon="document-text-outline" />}
              priority={x.priority === 'critical' ? 'critical' : undefined}
              title={(lang === 'fr' ? x.summaryFr : x.summaryEn) || flowLabel(lang, 'task_', x.taskType)} subtitle={`${flowLabel(lang, 'task_', x.taskType)} · ${formatDate(x.createdAt, lang, 'relative')}`}
              right={<Badge text={flowLabel(lang, 'prio_', x.priority)} tone={x.priority === 'critical' ? 'danger' : 'neutral'} />}
              onPress={() => router.push(`/(staff)/inbox-task/${x.id}`)} />
          ))}</>}</QueryView>
        </Section>
      </Screen>
    </RequireScreen>
  );
}
