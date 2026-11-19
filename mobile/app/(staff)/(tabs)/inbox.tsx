import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useApp } from '../../../src/AppProvider';
import type { StaffNotification } from '../../../src/api/endpoints';
import { canOpen } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { Avatar, Badge, Empty, ProblemView, QueryView, Row, Screen, Section } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';

/** Where a staff notification leads (generic refType from the server; the app fetches the details itself). */
function routeFor(n: StaffNotification): string | null {
  if (n.refType === 'lab_order') return '/(staff)/lab';
  if (n.refType === 'patient' && n.refId) return `/(staff)/patient/${n.refId}`;
  if (n.refType === 'emar_task') return '/(staff)/emar';
  if (n.refType === 'worklist_item') return '/(staff)/(tabs)/tasks';
  return null;
}
const ICON: Record<string, 'flask-outline' | 'medkit-outline' | 'alert-circle-outline' | 'notifications-outline'> = {
  result: 'flask-outline', medication: 'medkit-outline', alert: 'alert-circle-outline',
};

/** Inbox: the caller's notification feed (GET /platform/my-notifications, unread first) and, for clinicians, inbox tasks to sign. */
export default function Inbox() {
  const { t, lang } = useI18n();
  const { ep, user } = useApp();
  const qc = useQueryClient();
  const roles = user?.roles ?? [];
  const feed = useQuery({ queryKey: ['myNotifications'], queryFn: () => ep.myNotifications(), enabled: canOpen(roles, 'myNotifications'), retry: false });
  const tasks = useQuery({ queryKey: ['inbox', 'tasks'], queryFn: ep.inboxTasks, enabled: canOpen(roles, 'inbox') });
  const read = useMutation({
    mutationFn: (n: StaffNotification) => ep.markNotificationRead(n.id, n.version),
    onSettled: () => qc.invalidateQueries({ queryKey: ['myNotifications'] }),
  });
  const open = (n: StaffNotification) => {
    if (!n.readAt) read.mutate(n);
    const r = routeFor(n);
    if (r) router.push(r as never);
  };
  return (
    <RequireScreen id={['inbox', 'myNotifications']}>
      <Screen title={t('inbox')} onRefresh={() => { feed.refetch(); tasks.refetch(); }} refreshing={feed.isRefetching || tasks.isRefetching}>
        {canOpen(roles, 'myNotifications') ? (
          <Section title={`${t('staffFeed')}${feed.data?.unread ? ` · ${feed.data.unread} ${t('unread')}` : ''}`}>
            {read.error ? <ProblemView error={read.error} /> : null}
            <QueryView q={feed}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} icon="notifications-outline" /> : <>{d.items.map((n, i) => (
              <Row key={n.id} last={i === d.items.length - 1} leading={<Avatar icon={ICON[n.category] ?? 'notifications-outline'} tone={n.readAt ? 'navy' : 'teal'} />}
                title={n.messageKey.replace(/[._]/g, ' ').replace(/^\w/, (c) => c.toUpperCase())}
                subtitle={`${n.category} · ${new Date(n.createdAt).toLocaleString()}`}
                right={n.readAt ? undefined : <Badge text={t('unread')} tone="info" />}
                accessibilityLabel={`${n.readAt ? '' : `${t('unread')}, `}${n.messageKey}`}
                onPress={() => open(n)} />
            ))}</>}</QueryView>
          </Section>
        ) : null}
        {canOpen(roles, 'inbox') ? (
          <Section title={t('clinicalTasks')}>
            <QueryView q={tasks}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} icon="mail-open-outline" /> : <>{d.items.map((x, i) => (
              <Row key={x.id} last={i === d.items.length - 1} leading={<Avatar icon="document-text-outline" />}
                priority={x.priority === 'critical' ? 'critical' : undefined}
                title={(lang === 'fr' ? x.summaryFr : x.summaryEn) || x.taskType} subtitle={`${x.taskType.replace(/_/g, ' ')} · ${new Date(x.createdAt).toLocaleString()}`}
                right={<Badge text={x.priority} tone={x.priority === 'critical' ? 'danger' : 'neutral'} />} />
            ))}</>}</QueryView>
          </Section>
        ) : null}
      </Screen>
    </RequireScreen>
  );
}
