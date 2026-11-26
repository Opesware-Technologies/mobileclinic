import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useApp } from '../../src/AppProvider';
import type { StaffNotification } from '../../src/api/endpoints';
import { canOpen } from '../../src/auth/roles';
import { useI18n } from '../../src/i18n';
import { flowLabel } from '../../src/flows/strings';
import { useNt } from '../../src/notifications/strings';
import { Avatar, Badge, Empty, QueryView, Row, Screen, Section } from '../../src/ui/components';
import { formatDate } from '../../src/ui/format';
import { RequireScreen } from '../../src/ui/nav';
import { messageTitle } from '../../src/ui/notifications';

type IconName = 'flask-outline' | 'medkit-outline' | 'clipboard-outline' | 'people-outline' | 'notifications-outline' | 'calendar-outline' | 'chatbubbles-outline';
const ICON: Record<string, IconName> = {
  result: 'flask-outline', medication: 'medkit-outline', task: 'clipboard-outline', queue: 'people-outline', system: 'notifications-outline', shift: 'calendar-outline', workforce: 'calendar-outline', message: 'chatbubbles-outline',
};
const iconFor = (n: StaffNotification): IconName => ICON[n.category] ?? (/^(shift|time_off)/.test(n.messageKey) ? 'calendar-outline' : 'notifications-outline');

/**
 * Notifications (opened from the header bell, the single entry point): the caller's feed GET /platform/my-notifications —
 * shift alerts, results, medication, tasks, swap / time-off decisions — unread first. Each row opens its detail page (marks read, links to the record).
 * Administrators also reach the patient-notification log from here.
 */
export default function Notifications() {
  const { t, lang } = useI18n();
  const { n } = useNt();
  const { ep, user } = useApp();
  const roles = user?.roles ?? [];
  const mine = canOpen(roles, 'myNotifications');
  const feed = useQuery({ queryKey: ['myNotifications'], queryFn: () => ep.myNotifications(), enabled: mine, retry: false });
  const row = (x: StaffNotification, last: boolean) => (
    <Row key={x.id} last={last} leading={<Avatar icon={iconFor(x)} />}
      title={messageTitle(x.messageKey, t)}
      subtitle={`${flowLabel(lang, 'cat_', x.category)} · ${formatDate(x.createdAt, lang, 'relative')}`}
      right={x.readAt ? undefined : <Badge text={n('unreadBadge')} tone="info" />}
      accessibilityLabel={`${x.readAt ? '' : `${t('unread')}, `}${messageTitle(x.messageKey, t)}, ${formatDate(x.createdAt, lang, 'relative')}`}
      onPress={() => router.push(`/(staff)/notification/${x.id}`)} />
  );
  return (
    <RequireScreen id={['myNotifications', 'notifications']}>
      <Screen onRefresh={mine ? () => feed.refetch() : undefined} refreshing={feed.isRefetching}>
        {mine ? (
          <QueryView q={feed}>{(d) => {
            if (d.items.length === 0) return <Empty title={n('allCaughtUp')} text={n('allCaughtUpBody')} icon="notifications-outline" />;
            const unread = d.items.filter((x) => !x.readAt);
            const read = d.items.filter((x) => x.readAt);
            return <>
              {unread.length ? <Section title={`${n('unread')} · ${unread.length}`}>{unread.map((x, i) => row(x, i === unread.length - 1))}</Section> : null}
              {read.length ? <Section title={n('earlier')}>{read.map((x, i) => row(x, i === read.length - 1))}</Section> : null}
            </>;
          }}</QueryView>
        ) : null}
        {canOpen(roles, 'notifications') ? (
          <Section>
            <Row last leading={<Avatar icon="paper-plane-outline" />} title={n('sentToPatients')} subtitle={n('sentToPatientsHint')} onPress={() => router.push('/(staff)/notifications-sent')} />
          </Section>
        ) : null}
      </Screen>
    </RequireScreen>
  );
}
