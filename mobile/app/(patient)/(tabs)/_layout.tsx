import { router } from 'expo-router';
import { Tabs } from 'expo-router/js-tabs';
import { HeaderAccessory, NotificationBell } from '../../../src/notifications/Bell';
import { patientUnread } from '../../../src/notifications/logic';
import { usePatientFeed } from '../../../src/patient/screens/Notifications';
import { usePT } from '../../../src/patient/strings';
import { icon, useTabOptions } from '../../../src/ui/nav';

/** Header bell on every patient tab root: unread = unread care-team messages + results not yet opened. */
function PatientBell({ onNavy }: { onNavy: boolean }) {
  const f = usePatientFeed();
  return <NotificationBell onNavy={onNavy} count={patientUnread(f.items)} onPress={() => router.push('/(patient)/notifications')} />;
}

export default function PatientTabs() {
  const { t } = usePT();
  const tabOptions = useTabOptions();
  return (
    <HeaderAccessory render={(onNavy) => <PatientBell onNavy={onNavy} />}>
      <Tabs screenOptions={tabOptions}>
        <Tabs.Screen name="index" options={{ title: t('home'), tabBarIcon: icon('home-outline') }} />
        <Tabs.Screen name="appointments" options={{ title: t('visits'), tabBarIcon: icon('calendar-outline') }} />
        <Tabs.Screen name="records" options={{ title: t('records'), tabBarIcon: icon('document-text-outline') }} />
        <Tabs.Screen name="bills" options={{ title: t('bills'), tabBarIcon: icon('card-outline') }} />
        <Tabs.Screen name="profile" options={{ title: t('me'), tabBarIcon: icon('person-circle-outline') }} />
      </Tabs>
    </HeaderAccessory>
  );
}
