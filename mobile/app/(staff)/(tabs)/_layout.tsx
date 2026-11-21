import { useQuery } from '@tanstack/react-query';
import { Tabs } from 'expo-router/js-tabs';
import { useApp } from '../../../src/AppProvider';
import { canOpen, staffTabsFor } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { icon, useTabOptions } from '../../../src/ui/nav';
import { colors } from '../../../src/ui/theme';
import { messagingApi, MESSAGING_ROLES } from '../../../src/messaging/api';
import { msgText } from '../../../src/messaging/strings';

export default function StaffTabs() {
  const { t, lang } = useI18n();
  const { user, ep, api } = useApp();
  const canMessage = !!user && user.roles.some((r) => MESSAGING_ROLES.includes(r));
  const msgs = useQuery({ queryKey: ['messaging', 'conversations'], queryFn: () => messagingApi(api).conversations(), enabled: canMessage, refetchInterval: 30_000, retry: false });
  const msgBadge = msgs.data?.totalUnread ? (msgs.data.totalUnread > 99 ? '99+' : msgs.data.totalUnread) : undefined;
  const unread = useQuery({ queryKey: ['myNotifications', 'unread'], queryFn: () => ep.myNotifications(true), enabled: !!user && canOpen(user.roles, 'myNotifications'), refetchInterval: 60_000, retry: false });
  const badge = unread.data?.unread ? (unread.data.unread > 99 ? '99+' : unread.data.unread) : undefined;
  const tabOptions = useTabOptions();
  if (!user) return null; // roles decide which tabs exist; wait for them so deep links resolve
  const allowed = staffTabsFor(user.roles);
  const hide = (k: Parameters<typeof allowed.includes>[0]) => (allowed.includes(k) ? {} : { href: null });
  return (
    <Tabs screenOptions={tabOptions}>
      <Tabs.Screen name="index" options={{ title: t('home'), tabBarIcon: icon('home-outline') }} />
      <Tabs.Screen name="patients" options={{ title: t('patients'), tabBarIcon: icon('people-outline'), ...hide('patients') }} />
      <Tabs.Screen name="tasks" options={{ title: t('tasks'), tabBarIcon: icon('checkbox-outline'), ...hide('tasks') }} />
      <Tabs.Screen name="messages" options={{ title: msgText(lang, 'messages'), tabBarIcon: icon('chatbubbles-outline'), tabBarBadge: msgBadge, tabBarBadgeStyle: { backgroundColor: colors.danger, fontSize: 13 }, ...(canMessage ? {} : { href: null }) }} />
      <Tabs.Screen name="inbox" options={{ title: t('inbox'), tabBarIcon: icon('mail-outline'), tabBarBadge: badge, tabBarBadgeStyle: { backgroundColor: colors.danger, fontSize: 13 }, ...hide('inbox') }} />
      <Tabs.Screen name="more" options={{ title: t('me'), tabBarIcon: icon('person-circle-outline') }} />
    </Tabs>
  );
}
