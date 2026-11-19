import { Tabs } from 'expo-router/js-tabs';
import { usePT } from '../../../src/patient/strings';
import { icon, useTabOptions } from '../../../src/ui/nav';

export default function PatientTabs() {
  const { t } = usePT();
  const tabOptions = useTabOptions();
  return (
    <Tabs screenOptions={tabOptions}>
      <Tabs.Screen name="index" options={{ title: t('home'), tabBarIcon: icon('home-outline') }} />
      <Tabs.Screen name="appointments" options={{ title: t('visits'), tabBarIcon: icon('calendar-outline') }} />
      <Tabs.Screen name="records" options={{ title: t('records'), tabBarIcon: icon('document-text-outline') }} />
      <Tabs.Screen name="bills" options={{ title: t('bills'), tabBarIcon: icon('card-outline') }} />
      <Tabs.Screen name="profile" options={{ title: t('me'), tabBarIcon: icon('person-circle-outline') }} />
    </Tabs>
  );
}
