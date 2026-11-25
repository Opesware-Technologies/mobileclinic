import { Stack } from 'expo-router';
import { PatientSelectionProvider } from '../../src/patient/hooks';
import { usePT } from '../../src/patient/strings';
import { notifText } from '../../src/notifications/strings';
import { stackOptions } from '../../src/ui/nav';

export default function PatientLayout() {
  const { t, lang } = usePT();
  return (
    <PatientSelectionProvider>
      <Stack screenOptions={stackOptions}>
        <Stack.Screen name="(tabs)" options={{ headerShown: false }} />
        <Stack.Screen name="appointment/[id]" options={{ title: t('appointment') }} />
        <Stack.Screen name="appointment/request" options={{ title: t('requestTitle'), presentation: 'modal' }} />
        <Stack.Screen name="result/[id]" options={{ title: t('results') }} />
        <Stack.Screen name="document/[id]" options={{ title: t('documents') }} />
        <Stack.Screen name="bill/[id]" options={{ title: t('invoice') }} />
        <Stack.Screen name="receipt/[id]" options={{ title: t('receipt') }} />
        <Stack.Screen name="messages" options={{ title: t('inbox') }} />
        <Stack.Screen name="message/[id]" options={{ title: t('message') }} />
        <Stack.Screen name="quoted-item" options={{ title: t('message') }} />
        <Stack.Screen name="compose" options={{ title: t('compose'), presentation: 'modal' }} />
        <Stack.Screen name="preferences" options={{ title: t('settings') }} />
        <Stack.Screen name="notifications" options={{ title: notifText(lang, 'notifications') }} />
      </Stack>
    </PatientSelectionProvider>
  );
}
