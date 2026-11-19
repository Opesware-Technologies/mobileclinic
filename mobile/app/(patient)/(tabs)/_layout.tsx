import { Tabs } from 'expo-router/js-tabs';
import { useI18n } from '../../../src/i18n';
import { icon, useTabOptions } from '../../../src/ui/nav';

export default function PatientTabs() {
  const { t } = useI18n();
  const tabOptions = useTabOptions();
  return (
    <Tabs screenOptions={tabOptions}>
      <Tabs.Screen name="index" options={{ title: t('home'), tabBarIcon: icon('home-outline') }} />
      <Tabs.Screen name="appointments" options={{ title: t('appointments'), tabBarIcon: icon('calendar-outline') }} />
      <Tabs.Screen name="records" options={{ title: t('records'), tabBarIcon: icon('document-text-outline') }} />
      <Tabs.Screen name="bills" options={{ title: t('bills'), tabBarIcon: icon('card-outline') }} />
      <Tabs.Screen name="profile" options={{ title: t('profile'), tabBarIcon: icon('person-circle-outline') }} />
    </Tabs>
  );
}
