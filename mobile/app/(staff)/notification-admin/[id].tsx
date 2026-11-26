import { useQuery } from '@tanstack/react-query';
import { Stack, useLocalSearchParams } from 'expo-router';
import { useApp } from '../../../src/AppProvider';
import { canOpen } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { Empty, KeyValue, QueryView, Screen, Section } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';
import { flowLabel, useFt } from '../../../src/flows/strings';
import { formatDateTime } from '../../../src/flows/display';

const FIELDS = ['channel', 'templateCode', 'status', 'createdAt', 'sentAt', 'failureReason'] as const;

/** D-15: an outbound patient notification (admin list) opens its own page with its delivery fields. Message bodies and recipient contact details are not shown. */
export default function AdminNotificationDetail() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { t, lang } = useI18n();
  const ft = useFt();
  const { ep, user } = useApp();
  const admin = canOpen(user?.roles ?? [], 'notifications');
  const q = useQuery({ queryKey: ['notifications'], queryFn: ep.notifications, enabled: admin });
  const n = q.data?.items.find((x) => String(x.id) === id);
  return (
    <RequireScreen id="notifications">
    <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
      <Stack.Screen options={{ title: ft('notificationDetail') }} />
      <QueryView q={q}>{() => !n ? <Empty text={ft('notFound')} /> : (
        <Section title={String(n.subject ?? n.templateCode ?? n.channel ?? id)}>
          {FIELDS.filter((f) => n[f] != null).map((f, i, a) => (
            <KeyValue key={f} k={flowLabel(lang, 'f_', f)} v={/At$/.test(f) ? formatDateTime(String(n[f]), lang) : String(n[f])} last={i === a.length - 1} />
          ))}
        </Section>
      )}</QueryView>
    </Screen>
    </RequireScreen>
  );
}
