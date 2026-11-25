import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useApp } from '../../src/AppProvider';
import { useI18n } from '../../src/i18n';
import { Empty, QueryView, Row, Screen, Section, T } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';
import { useNt } from '../../src/notifications/strings';

/** Administrator view of GET /patient-engagement/notifications (SMS / push sent to patients). Reached from the Notifications screen. */
export default function NotificationsSent() {
  const { t } = useI18n();
  const { n } = useNt();
  const { ep } = useApp();
  const q = useQuery({ queryKey: ['notifications'], queryFn: ep.notifications });
  return (
    <RequireScreen id="notifications">
      <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
        <T variant="secondary" muted>{n('sentToPatientsHint')}</T>
        <Section title={n('sentToPatients')}>
          <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} icon="paper-plane-outline" /> : <>{d.items.map((x, i) => (
            <Row key={String(x.id ?? i)} last={i === d.items.length - 1} title={String(x.subject ?? x.templateCode ?? x.channel ?? x.id)} subtitle={String(x.status ?? '')}
              onPress={x.id != null ? () => router.push(`/(staff)/notification-admin/${String(x.id)}`) : undefined} />
          ))}</>}</QueryView>
        </Section>
      </Screen>
    </RequireScreen>
  );
}
