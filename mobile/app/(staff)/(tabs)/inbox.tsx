import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useApp } from '../../../src/AppProvider';
import type { StaffNotification } from '../../../src/api/endpoints';
import { canOpen } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { messageTitle } from '../../../src/ui/notifications';
import { flowLabel } from '../../../src/flows/strings';
import { Avatar, Badge, Empty, QueryView, Row, Screen, Section } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';
import { formatDate } from '../../../src/ui/format';

const ICON: Record<string, 'flask-outline' | 'medkit-outline' | 'clipboard-outline' | 'people-outline' | 'notifications-outline'> = {
  result: 'flask-outline', medication: 'medkit-outline', task: 'clipboard-outline', queue: 'people-outline', system: 'notifications-outline',
};

/** Inbox: the caller's notification feed (GET /platform/my-notifications, unread first) and, for clinicians, inbox tasks to sign. */
export default function Inbox() {
  const { t, lang } = useI18n();
  const { ep, user } = useApp();
  const roles = user?.roles ?? [];
  const feed = useQuery({ queryKey: ['myNotifications'], queryFn: () => ep.myNotifications(), enabled: canOpen(roles, 'myNotifications'), retry: false });
  const tasks = useQuery({ queryKey: ['inbox', 'tasks'], queryFn: ep.inboxTasks, enabled: canOpen(roles, 'inbox') });
  // D-15: every row opens its own detail page (which marks the notification read — reversible via the W9 snackbar Undo, D-18 — and links on to the record);
  // clinical tasks are signed (W4, with a confirmation sheet) from their detail page.
  const open = (n: StaffNotification) => router.push(`/(staff)/notification/${n.id}`);
  return (
    <RequireScreen id={['inbox', 'myNotifications']}>
      <Screen title={t('inbox')} onRefresh={() => { feed.refetch(); tasks.refetch(); }} refreshing={feed.isRefetching || tasks.isRefetching}>
        {canOpen(roles, 'myNotifications') ? (
          <Section title={`${t('staffFeed')}${feed.data?.unread ? ` · ${feed.data.unread} ${t('unread')}` : ''}`}>
            <QueryView q={feed}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} icon="notifications-outline" /> : <>{d.items.map((n, i) => (
              <Row key={n.id} last={i === d.items.length - 1} leading={<Avatar icon={ICON[n.category] ?? 'notifications-outline'} tone={n.readAt ? 'navy' : 'teal'} />}
                title={messageTitle(n.messageKey, t)}
                subtitle={`${flowLabel(lang, 'cat_', n.category)} · ${formatDate(n.createdAt, lang, 'relative')}`}
                right={n.readAt ? undefined : <Badge text={t('unread')} tone="info" />}
                accessibilityLabel={`${n.readAt ? '' : `${t('unread')}, `}${messageTitle(n.messageKey, t)}`}
                onPress={() => open(n)} />
            ))}</>}</QueryView>
          </Section>
        ) : null}
        {canOpen(roles, 'inbox') ? (
          <Section title={t('clinicalTasks')}>
            <QueryView q={tasks}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} icon="mail-open-outline" /> : <>{d.items.map((x, i) => (
              <Row key={x.id} last={i === d.items.length - 1} leading={<Avatar icon="document-text-outline" />}
                priority={x.priority === 'critical' ? 'critical' : undefined}
                title={(lang === 'fr' ? x.summaryFr : x.summaryEn) || flowLabel(lang, 'task_', x.taskType)} subtitle={`${flowLabel(lang, 'task_', x.taskType)} · ${formatDate(x.createdAt, lang, 'relative')}`}
                right={<Badge text={flowLabel(lang, 'prio_', x.priority)} tone={x.priority === 'critical' ? 'danger' : 'neutral'} />}
                onPress={() => router.push(`/(staff)/inbox-task/${x.id}`)} />
            ))}</>}</QueryView>
          </Section>
        ) : null}
      </Screen>
    </RequireScreen>
  );
}
