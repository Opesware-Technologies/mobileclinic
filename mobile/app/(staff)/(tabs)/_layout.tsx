import { Tabs } from 'expo-router/js-tabs';
import { useApp } from '../../../src/AppProvider';
import { staffTabsFor } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { icon, useTabOptions } from '../../../src/ui/nav';

export default function StaffTabs() {
  const { t } = useI18n();
  const { user } = useApp();
  const tabOptions = useTabOptions();
  if (!user) return null; // roles decide which tabs exist; wait for them so deep links resolve
  const allowed = staffTabsFor(user.roles);
  const hide = (k: Parameters<typeof allowed.includes>[0]) => (allowed.includes(k) ? {} : { href: null });
  return (
    <Tabs screenOptions={tabOptions}>
      <Tabs.Screen name="index" options={{ title: t('home'), tabBarIcon: icon('home-outline') }} />
      <Tabs.Screen name="patients" options={{ title: t('patients'), tabBarIcon: icon('people-outline'), ...hide('patients') }} />
      <Tabs.Screen name="tasks" options={{ title: t('tasks'), tabBarIcon: icon('checkbox-outline'), ...hide('tasks') }} />
      <Tabs.Screen name="inbox" options={{ title: t('inbox'), tabBarIcon: icon('mail-outline'), ...hide('inbox') }} />
      <Tabs.Screen name="more" options={{ title: t('me'), tabBarIcon: icon('person-circle-outline') }} />
    </Tabs>
  );
}
