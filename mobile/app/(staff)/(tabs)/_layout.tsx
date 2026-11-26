import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { Tabs } from 'expo-router/js-tabs';
import { useApp } from '../../../src/AppProvider';
import { canOpen, staffTabsFor } from '../../../src/auth/roles';
import { useWorkspace } from '../../../src/workspace/hooks';
import { useI18n } from '../../../src/i18n';
import { HeaderAccessory, NotificationBell } from '../../../src/notifications/Bell';
import { icon, useTabOptions } from '../../../src/ui/nav';

import { colors } from '../../../src/ui/theme';
import { messagingApi, MESSAGING_ROLES } from '../../../src/messaging/api';
import { msgText } from '../../../src/messaging/strings';
import { featureOn } from '../../../src/api/capabilities';

/** Header bell (single entry point to notifications) on every staff tab root; unread count from GET /platform/my-notifications?unread=true. */
function StaffBell({ onNavy }: { onNavy: boolean }) {
  const { user, ep } = useApp();
  const roles = user?.roles ?? [];
  const unread = useQuery({ queryKey: ['myNotifications', 'unread'], queryFn: () => ep.myNotifications(true), enabled: canOpen(roles, 'myNotifications'), refetchInterval: 60_000, retry: false });
  return <NotificationBell onNavy={onNavy} count={unread.data?.unread ?? 0} onPress={() => router.push('/(staff)/notifications')} />;
}

export default function StaffTabs() {
  const { t, lang } = useI18n();
  const { user, api } = useApp();
  const canMessage = !!user && user.roles.some((r) => MESSAGING_ROLES.includes(r)) && featureOn('messaging');
  const msgs = useQuery({ queryKey: ['messaging', 'conversations'], queryFn: () => messagingApi(api).conversations(), enabled: canMessage, refetchInterval: 30_000, retry: false });
  const msgBadge = msgs.data?.totalUnread ? (msgs.data.totalUnread > 99 ? '99+' : msgs.data.totalUnread) : undefined;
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
        <Tabs.Screen name="messages" options={{ title: msgText(lang, 'messages'), tabBarIcon: icon('chatbubbles-outline'), tabBarBadge: msgBadge, tabBarBadgeStyle: { backgroundColor: colors.danger, fontSize: 13 }, ...(canMessage ? {} : { href: null }) }} />
        <Tabs.Screen name="inbox" options={{ title: t('inbox'), tabBarIcon: icon('mail-outline'), ...hide('inbox') }} />
        <Tabs.Screen name="more" options={{ title: t('me'), tabBarIcon: icon('person-circle-outline') }} />
      </Tabs>
    </HeaderAccessory>
  );
}
