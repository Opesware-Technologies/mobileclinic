import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useApp } from '../../src/AppProvider';
import { canOpen } from '../../src/auth/roles';
import { useI18n } from '../../src/i18n';
import { Card, Empty, NotAvailable, QueryView, Row, Screen } from '../../src/ui/components';

/** GET /patient-engagement/notifications is an admin endpoint; there is no per-user notification feed on the server yet. */
export default function Notifications() {
  const { t } = useI18n();
  const { ep, user } = useApp();
  const admin = canOpen(user?.roles ?? [], 'notifications');
  const q = useQuery({ queryKey: ['notifications'], queryFn: ep.notifications, enabled: admin });
  if (!admin) return <Screen><NotAvailable what={t('notifications')} /></Screen>;
  return (
    <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
      <Card title={t('notifications')}>
        <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} /> : <>{d.items.map((n, i) => (
          <Row key={String(n.id ?? i)} title={String(n.subject ?? n.templateCode ?? n.channel ?? n.id)} subtitle={String(n.status ?? '')}
            onPress={n.id != null ? () => router.push(`/(staff)/notification-admin/${String(n.id)}`) : undefined} />
        ))}</>}</QueryView>
      </Card>
    </Screen>
  );
}
