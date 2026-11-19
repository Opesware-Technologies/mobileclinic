import { useQuery } from '@tanstack/react-query';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useApp } from '../../../src/AppProvider';
import { canOpen } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { Badge, Button, Empty, KeyValue, QueryView, Screen, Section } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';
import { flowLabel, useFt } from '../../../src/flows/strings';
import { formatDateTime, patientLabel } from '../../../src/flows/display';

/** D-15: an inbox task opens its own page: type, priority, summary, the patient by name + clinic number (D-21, never a raw id), and a link to the chart. */
export default function InboxTaskDetail() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { lang } = useI18n();
  const ft = useFt();
  const { ep, user } = useApp();
  const roles = user?.roles ?? [];
  const tasks = useQuery({ queryKey: ['inbox', 'tasks'], queryFn: ep.inboxTasks });
  const x = tasks.data?.items.find((r) => r.id === id);
  const bn = useQuery({ queryKey: ['banner', x?.patientId], queryFn: () => ep.banner(x!.patientId), enabled: !!x?.patientId && canOpen(roles, 'patientBanner'), retry: false });
  return (
    <RequireScreen id="inbox">
      <Stack.Screen options={{ title: ft('taskDetail') }} />
      <Screen onRefresh={() => tasks.refetch()} refreshing={tasks.isRefetching}
        actionBar={x?.patientId && canOpen(roles, 'patientDetail') ? <Button title={ft('openRecord')} onPress={() => router.push(`/(staff)/patient/${x.patientId}`)} /> : undefined}>
        <QueryView q={tasks}>{() => !x ? <Empty text={ft('notFound')} icon="mail-open-outline" /> : (
          <Section title={(lang === 'fr' ? x.summaryFr : x.summaryEn) || flowLabel(lang, 'task_', x.taskType)}
            right={<Badge text={flowLabel(lang, 'prio_', x.priority)} tone={x.priority === 'critical' ? 'danger' : x.priority === 'high' ? 'warning' : 'neutral'} />}>
            <KeyValue k={ft('type')} v={flowLabel(lang, 'task_', x.taskType)} />
            <KeyValue k={ft('patient')} v={bn.data ? patientLabel(bn.data.fullName, bn.data.mrn) : '—'} />
            <KeyValue k={ft('status')} v={x.status} />
            <KeyValue k={ft('created')} v={formatDateTime(x.createdAt, lang)} last />
          </Section>
        )}</QueryView>
      </Screen>
    </RequireScreen>
  );
}
