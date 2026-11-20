import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { Tabs } from 'expo-router/js-tabs';
import { useApp } from '../../../src/AppProvider';
import { canOpen, staffTabsFor } from '../../../src/auth/roles';
import { useWorkspace } from '../../../src/workspace/hooks';
import { useI18n } from '../../../src/i18n';
import { HeaderAccessory, NotificationBell } from '../../../src/notifications/Bell';
import { icon, useTabOptions } from '../../../src/ui/nav';

/** Header bell (single entry point to notifications) on every staff tab root; unread count from GET /platform/my-notifications?unread=true. */
function StaffBell({ onNavy }: { onNavy: boolean }) {
  const { user, ep } = useApp();
  const roles = user?.roles ?? [];
  const unread = useQuery({ queryKey: ['myNotifications', 'unread'], queryFn: () => ep.myNotifications(true), enabled: canOpen(roles, 'myNotifications'), refetchInterval: 60_000, retry: false });
  return <NotificationBell onNavy={onNavy} count={unread.data?.unread ?? 0} onPress={() => router.push('/(staff)/notifications')} />;
}

export default function StaffTabs() {
  const { t } = useI18n();
  const { user } = useApp();
  const tabOptions = useTabOptions();
  const { ws } = useWorkspace();
  if (!user) return null; // roles decide which tabs exist; wait for them so deep links resolve
  const allowed = staffTabsFor(user.roles, ws);   // role tabs, narrowed by the facility's services
  const hide = (k: Parameters<typeof allowed.includes>[0]) => (allowed.includes(k) ? {} : { href: null });
  const bell = canOpen(user.roles, 'myNotifications') || canOpen(user.roles, 'notifications');
  return (
    <HeaderAccessory render={(onNavy) => (bell ? <StaffBell onNavy={onNavy} /> : null)}>
      <Tabs screenOptions={tabOptions}>
        <Tabs.Screen name="index" options={{ title: t('home'), tabBarIcon: icon('home-outline') }} />
        <Tabs.Screen name="patients" options={{ title: t('patients'), tabBarIcon: icon('people-outline'), ...hide('patients') }} />
        <Tabs.Screen name="tasks" options={{ title: t('tasks'), tabBarIcon: icon('checkbox-outline'), ...hide('tasks') }} />
        <Tabs.Screen name="inbox" options={{ title: t('inbox'), tabBarIcon: icon('mail-outline'), ...hide('inbox') }} />
        <Tabs.Screen name="more" options={{ title: t('me'), tabBarIcon: icon('person-circle-outline') }} />
      </Tabs>
    </HeaderAccessory>
  );
}
