import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useApp } from '../../../src/AppProvider';
import { canOpen } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { Badge, Button, Empty, KeyValue, ProblemView, QueryView, Screen, Section } from '../../../src/ui/components';
import { ConfirmSheet } from '../../../src/ui/ConfirmSheet';
import { RequireScreen } from '../../../src/ui/nav';
import { flowLabel, useFt } from '../../../src/flows/strings';
import { formatDateTime, patientLabel } from '../../../src/flows/display';

/** D-15: an inbox task opens its own page: type, priority, summary, the patient by name + clinic number (D-21, never a raw id), and a link to the chart. */
export default function InboxTaskDetail() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { t, lang } = useI18n();
  const ft = useFt();
  const { ep, user } = useApp();
  const roles = user?.roles ?? [];
  const tasks = useQuery({ queryKey: ['inbox', 'tasks'], queryFn: ep.inboxTasks });
  const x = tasks.data?.items.find((r) => r.id === id);
  const qc = useQueryClient();
  // W4: sign the clinical inbox task (If-Match = task version) behind a confirmation sheet
  const [signing, setSigning] = useState(false);
  const sign = useMutation({
    mutationFn: () => ep.signInboxTask(x!.id, Number(x!.version)),
    onSuccess: () => { setSigning(false); qc.invalidateQueries({ queryKey: ['inbox'] }); qc.invalidateQueries({ queryKey: ['practitionerDashboard'] }); },
  });
  const bn = useQuery({ queryKey: ['banner', x?.patientId], queryFn: () => ep.banner(x!.patientId), enabled: !!x?.patientId && canOpen(roles, 'patientBanner'), retry: false });
  return (
    <RequireScreen id="inbox">
      <Stack.Screen options={{ title: ft('taskDetail') }} />
      <Screen onRefresh={() => tasks.refetch()} refreshing={tasks.isRefetching}
        actionBar={x ? (
          <>
            {x.patientId && canOpen(roles, 'patientDetail') ? <Button kind="secondary" title={ft('openRecord')} onPress={() => router.push(`/(staff)/patient/${x.patientId}`)} /> : null}
            <Button title={t('signTask')} onPress={() => { sign.reset(); setSigning(true); }} />
          </>
        ) : undefined}>
        <QueryView q={tasks}>{() => !x ? <Empty text={ft('notFound')} icon="mail-open-outline" /> : (
          <Section title={(lang === 'fr' ? x.summaryFr : x.summaryEn) || flowLabel(lang, 'task_', x.taskType)}
            right={<Badge text={flowLabel(lang, 'prio_', x.priority)} tone={x.priority === 'critical' ? 'danger' : x.priority === 'high' ? 'warning' : 'neutral'} />}>
            <KeyValue k={ft('type')} v={flowLabel(lang, 'task_', x.taskType)} />
            <KeyValue k={ft('patient')} v={bn.data ? patientLabel(bn.data.fullName, bn.data.mrn) : '—'} />
            <KeyValue k={ft('status')} v={x.status} />
            <KeyValue k={ft('created')} v={formatDateTime(x.createdAt, lang)} last />
          </Section>
        )}</QueryView>
        {sign.error ? <ProblemView error={sign.error} onRetry={() => tasks.refetch()} /> : null}
        <ConfirmSheet visible={signing && !!x} title={t('signTask')} message={x ? `${t('confirmSign')} ${(lang === 'fr' ? x.summaryFr : x.summaryEn) ?? ''}` : ''}
          confirmLabel={t('signTask')} busy={sign.isPending} onConfirm={() => x && sign.mutate()} onCancel={() => setSigning(false)} />
      </Screen>
    </RequireScreen>
  );
}
