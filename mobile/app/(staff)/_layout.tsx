import { Stack } from 'expo-router';
import { useI18n } from '../../src/i18n';
import { emText } from '../../src/emergency/strings';
import { notifText } from '../../src/notifications/strings';
import { flowT } from '../../src/flow/strings';
import { stackOptions } from '../../src/ui/nav';
import { IncomingTransfers } from '../../src/handoff/ui';
import { hoText } from '../../src/handoff/strings';
import { msgText } from '../../src/messaging/strings';

export default function StaffLayout() {
  const { t, lang } = useI18n();
  return (
    <>
    <IncomingTransfers />
    <Stack screenOptions={stackOptions}>
      <Stack.Screen name="(tabs)" options={{ headerShown: false }} />
      <Stack.Screen name="patient/[id]" options={{ title: t('patients') }} />
      <Stack.Screen name="register" options={{ title: t('registerPatient') }} />
      <Stack.Screen name="triage" options={{ title: t('triageTitle') }} />
      <Stack.Screen name="encounter/[id]" options={{ title: t('encounter') }} />
      <Stack.Screen name="emar" options={{ title: t('emar') }} />
      <Stack.Screen name="lab" options={{ title: t('lab') }} />
      <Stack.Screen name="pharmacy/index" options={{ title: t('pharmacy') }} />
      <Stack.Screen name="pharmacy/[id]" options={{ title: t('dispense') }} />
      <Stack.Screen name="pharmacy/scan" options={{ title: t('dispense'), presentation: 'modal' }} />
      <Stack.Screen name="result/[id]" options={{ title: t('resultDetail') }} />
      <Stack.Screen name="worklist/[queue]" options={{ title: t('worklist') }} />
      <Stack.Screen name="scan" options={{ title: t('scanWristband'), presentation: 'modal' }} />
      <Stack.Screen name="nfc" options={{ title: t('nfcTap') }} />
      <Stack.Screen name="queue" options={{ title: t('queueTitle') }} />
      <Stack.Screen name="ready" options={{ title: flowT(lang, 'readyTitle') }} />
      <Stack.Screen name="conversation/[id]" options={{ title: msgText(lang, 'messages') }} />
      <Stack.Screen name="conversation/new" options={{ title: msgText(lang, 'newConversation') }} />
      <Stack.Screen name="quoted-item" options={{ title: msgText(lang, 'itemDetail') }} />
      <Stack.Screen name="notifications" options={{ title: t('notifications') }} />
      <Stack.Screen name="linked-devices" options={{ title: hoText(lang, 'linkedDevices') }} />
      <Stack.Screen name="emergency/index" options={{ title: emText(lang, 'title') }} />
      <Stack.Screen name="emergency/raise" options={{ title: emText(lang, 'raiseTitle') }} />
      <Stack.Screen name="notifications-sent" options={{ title: notifText(lang, 'sentToPatients') }} />
    </Stack>
    </>
  );
}
