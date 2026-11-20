import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { router } from 'expo-router';
import { useApp } from '../../../src/AppProvider';
import type { StaffNotification } from '../../../src/api/endpoints';
import type { ClinicianInboxTask } from '../../../src/api/types';
import { ConfirmSheet } from '../../../src/ui/ConfirmSheet';
import { canOpen } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { messageTitle, routeFor } from '../../../src/ui/notifications';
import { Avatar, Badge, Empty, ProblemView, QueryView, Row, Screen, Section } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';
import { formatDate } from '../../../src/ui/format';
import { useSnackbar } from '../../../src/ui/Snackbar';

const ICON: Record<string, 'flask-outline' | 'medkit-outline' | 'clipboard-outline' | 'people-outline' | 'notifications-outline'> = {
  result: 'flask-outline', medication: 'medkit-outline', task: 'clipboard-outline', queue: 'people-outline', system: 'notifications-outline',
};

/** Inbox: the caller's notification feed (GET /platform/my-notifications, unread first) and, for clinicians, inbox tasks to sign. */
export default function Inbox() {
  const { t, lang } = useI18n();
  const { ep, user } = useApp();
  const qc = useQueryClient();
  const snack = useSnackbar();
  const roles = user?.roles ?? [];
  const feed = useQuery({ queryKey: ['myNotifications'], queryFn: () => ep.myNotifications(), enabled: canOpen(roles, 'myNotifications'), retry: false });
  const tasks = useQuery({ queryKey: ['inbox', 'tasks'], queryFn: ep.inboxTasks, enabled: canOpen(roles, 'inbox') });
  const read = useMutation({
    mutationFn: (n: StaffNotification) => ep.markNotificationRead(n.id, n.version),
    onSettled: () => qc.invalidateQueries({ queryKey: ['myNotifications'] }),
  });
  const [signing, setSigning] = useState<ClinicianInboxTask | null>(null);
  const sign = useMutation({
    mutationFn: (x: ClinicianInboxTask) => ep.signInboxTask(x.id, Number(x.version)),
    onSuccess: () => { setSigning(null); qc.invalidateQueries({ queryKey: ['inbox'] }); qc.invalidateQueries({ queryKey: ['practitionerDashboard'] }); },
  });
  const open = (n: StaffNotification) => {
    // marking read is reversible: committed when the snackbar closes, cancelled by Undo (D-18)
    if (!n.readAt) snack.withUndo(t('markedRead'), () => read.mutate(n));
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
                title={messageTitle(n.messageKey, t)}
                subtitle={`${n.category} · ${formatDate(n.createdAt, lang, 'relative')}`}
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
                title={(lang === 'fr' ? x.summaryFr : x.summaryEn) || x.taskType} subtitle={`${x.taskType.replace(/_/g, ' ')} · ${formatDate(x.createdAt, lang, 'relative')}`}
                right={<Badge text={x.priority} tone={x.priority === 'critical' ? 'danger' : 'neutral'} />}
                accessibilityLabel={`${t('signTask')}: ${(lang === 'fr' ? x.summaryFr : x.summaryEn) || x.taskType}`}
                onPress={() => { sign.reset(); setSigning(x); }} />
            ))}</>}</QueryView>
            {sign.error ? <ProblemView error={sign.error} onRetry={() => tasks.refetch()} /> : null}
            <ConfirmSheet visible={!!signing} title={t('signTask')} message={signing ? `${t('confirmSign')} ${(lang === 'fr' ? signing.summaryFr : signing.summaryEn) ?? ''}` : ''}
              confirmLabel={t('signTask')} busy={sign.isPending} onConfirm={() => signing && sign.mutate(signing)} onCancel={() => setSigning(null)} />
          </Section>
        ) : null}
      </Screen>
    </RequireScreen>
  );
}
