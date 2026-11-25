/**
 * App-side wiring of client telemetry (all best effort, JS only):
 *  - screenshot_detected on iOS protected routes + an EN/FR warning (Health Chats and every screen with patient data, see src/messaging/privacy.ts)
 *  - push_opened when a notification is tapped (data.key is the generic message key, never PHI)
 *  - ota_applied once per OTA update id the app is running
 */
import AsyncStorage from '@react-native-async-storage/async-storage';
import * as Application from 'expo-application';
import * as Notifications from 'expo-notifications';
import * as ScreenCapture from 'expo-screen-capture';
import * as Updates from 'expo-updates';
import { useGlobalSearchParams, useSegments } from 'expo-router';
import { useEffect, useRef } from 'react';
import { Alert, Platform } from 'react-native';
import { useApp, useSessionStatus } from '../AppProvider';
import { detectScreenshots, screenshotReport } from '../messaging/privacy';
import { msgText } from '../messaging/strings';
import { createPushOpenedReporter, postTelemetry, shouldReportOta, type TelemetryCommon } from './telemetry';

export const K_OTA_REPORTED = 'telemetry.otaReported';
export const K_PUSH_OPENED = 'telemetry.pushOpenedIds';

export function useClientTelemetry() {
  const { api, deviceId, lang } = useApp();
  const status = useSessionStatus();
  const segments = useSegments() as string[];
  const params = useGlobalSearchParams() as Record<string, string | string[] | undefined>;
  const common = (): TelemetryCommon => ({ deviceId: deviceId(), appVersion: Application.nativeApplicationVersion ?? null, platform: Platform.OS });
  const route = useRef({ segments, params });
  useEffect(() => { route.current = { segments, params }; }, [segments, params]);
  const signedIn = status === 'signedIn';

  // iOS: screenshot on a protected route -> report + warn
  useEffect(() => {
    if (Platform.OS !== 'ios' || !signedIn) return;
    const sub = ScreenCapture.addScreenshotListener(() => {
      const { segments: s, params: p } = route.current;
      if (!detectScreenshots(Platform.OS, s)) return;
      postTelemetry(api, screenshotReport(s, p), common()).catch(() => undefined);
      Alert.alert(msgText(lang, 'screenshotTitle'), msgText(lang, 'screenshotBody'));
    });
    return () => sub.remove();
  }, [api, lang, signedIn]); // eslint-disable-line react-hooks/exhaustive-deps

  // push tapped: live listener while signed in, plus the last response after unlock (a tap while locked had no listener); deduped by id
  const reportOpen = useRef<ReturnType<typeof createPushOpenedReporter> | null>(null);
  useEffect(() => {
    if (!signedIn) return;
    const report = (reportOpen.current ??= createPushOpenedReporter(
      (messageKey) => postTelemetry(api, { eventType: 'push_opened', messageKey }, common()),
      { get: () => AsyncStorage.getItem(K_PUSH_OPENED), set: (v) => AsyncStorage.setItem(K_PUSH_OPENED, v) }));
    const sub = Notifications.addNotificationResponseReceivedListener((r) => { report(r).catch(() => undefined); });
    Notifications.getLastNotificationResponseAsync().then((r) => report(r)).catch(() => undefined);
    return () => sub.remove();
  }, [api, signedIn]); // eslint-disable-line react-hooks/exhaustive-deps

  // OTA update applied (once per update id)
  useEffect(() => {
    if (!signedIn || !Updates.isEnabled) return;
    let live = true;
    (async () => {
      const last = await AsyncStorage.getItem(K_OTA_REPORTED).catch(() => null);
      if (!live || !shouldReportOta(Updates.updateId, Updates.isEmbeddedLaunch, last)) return;
      const r = await postTelemetry(api, { eventType: 'ota_applied', updateId: Updates.updateId, runtimeVersion: Updates.runtimeVersion ?? null, channel: Updates.channel ?? null }, common());
      if (r === 'sent' && Updates.updateId) await AsyncStorage.setItem(K_OTA_REPORTED, Updates.updateId).catch(() => undefined);
    })();
    return () => { live = false; };
  }, [api, signedIn]); // eslint-disable-line react-hooks/exhaustive-deps
}
