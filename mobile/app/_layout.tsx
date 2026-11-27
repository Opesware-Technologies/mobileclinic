import { Stack, useRootNavigationState, useRouter, useSegments } from 'expo-router';
import * as ScreenCapture from 'expo-screen-capture';
import * as SplashScreen from 'expo-splash-screen';
import { StatusBar } from 'expo-status-bar';
import * as Notifications from 'expo-notifications';
import { Platform } from 'react-native';
import { ensureNotificationChannels, pushTarget } from '../src/push';
import { useEffect, useSyncExternalStore } from 'react';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { applyCapturePolicy } from '../src/auth/privacy';
import { useClientTelemetry } from '../src/lib/clientTelemetry';
import { experienceFor } from '../src/auth/roles';
import { stackOptions } from '../src/ui/nav';
import { useI18n } from '../src/i18n';
import { SnackbarProvider } from '../src/ui/Snackbar';
import { AppProvider, session, useApp, useSessionStatus } from '../src/AppProvider';
import { SHELL_PUBLIC, shellRoute } from '../src/shell/gate';
import { useAppConfig, useAudience, useOnboarded, usePolicy } from '../src/shell/hooks';
import { useST } from '../src/shell/strings';
import { UpdateBanner } from '../src/release/UpdateBanner';
import { UpdatesProvider } from '../src/release/updates';
import { useRT } from '../src/release/strings';
import { dndText } from '../src/emergency/dnd';

SplashScreen.preventAutoHideAsync().catch(() => undefined);
// Android notification channels (incl. "shifts": sound + high importance; Do Not Disturb respected) exist before the first push arrives.
ensureNotificationChannels(Notifications as never, Platform.OS).catch(() => undefined);

let handledColdStart: string | null = null;

function Gate() {
  const status = useSessionStatus();
  const { user } = useApp();
  const segments = useSegments();
  const router = useRouter();
  const { t, lang } = useI18n();
  const navReady = !!useRootNavigationState()?.key;
  const st = useST().t;
  const rt = useRT().t;
  const endReason = useSyncExternalStore(session.subscribe, session.getEndReason, session.getEndReason);
  const audience = useAudience();
  const appCfg = useAppConfig();
  const policy = usePolicy(status === 'signedIn' && audience !== null);
  const onboarded = useOnboarded(status === 'signedIn' ? audience : null);

  // S-04: screenshots / recording blocked everywhere except the allow-listed routes without patient data
  const top0 = segments[0] as string | undefined;
  useEffect(() => { applyCapturePolicy(ScreenCapture, top0 ? [top0] : []); }, [top0]);
  // iOS screenshot detection on protected routes, push_opened and ota_applied telemetry (best effort)
  useClientTelemetry();

  useEffect(() => {
    if (status === 'loading' || !navReady) return;
    SplashScreen.hideAsync().catch(() => undefined);
    const top = segments[0] as string | undefined;
    // app shell first: maintenance / required update / session expired / consent / first-run onboarding
    const shell = shellRoute({ status, top, appState: appCfg.state, endReason, consent: policy.consent, onboarded, supportedExperience: audience !== null });
    if (shell) { router.replace(shell as never); return; }
    if (appCfg.state === 'maintenance' || appCfg.state === 'updateRequired') return;
    const publicRoutes = SHELL_PUBLIC;
    if (status === 'signedOut') { if (top !== 'login' && !publicRoutes.includes(top ?? '')) router.replace('/login'); return; }
    if (status === 'locked') { if (top !== 'lock') router.replace('/lock'); return; }
    const exp = user ? experienceFor(user.roles) : 'unsupported';
    // only leave the entry/auth routes or the other experience's group; deep links inside the right group stay put
    const entry = top === undefined || top === 'index' || top === 'login' || top === 'lock' || top === 'session-expired';
    if (exp === 'practitioner' && (entry || top === '(patient)')) router.replace('/(staff)/(tabs)');
    if (exp === 'patient' && (entry || top === '(staff)' || top === 'sync')) router.replace('/(patient)/(tabs)');
    if (exp === 'unsupported' && top !== 'login') router.replace('/login');
  }, [status, user, segments, router, navReady, appCfg.state, endReason, policy.consent, onboarded, audience]);

  // Push: an `emergency.*` data key opens the active emergency broadcasts screen, when tapped and when it arrives in the foreground
  // (signed-in staff only; the payload carries no patient data and the screen fetches details itself).
  const staffReady = status === 'signedIn' && navReady && !!user && experienceFor(user.roles) === 'practitioner';
  useEffect(() => {
    if (!staffReady || Platform.OS === 'web') return;
    const go = (data: unknown) => { const to = pushTarget(data); if (to) router.push(to as never); };
    // cold start from a tap: handled once per notification (not again after every unlock)
    Notifications.getLastNotificationResponseAsync?.().then((r) => {
      if (!r || handledColdStart === r.notification.request.identifier) return;
      handledColdStart = r.notification.request.identifier; go(r.notification.request.content.data);
    }).catch(() => undefined);
    const tap = Notifications.addNotificationResponseReceivedListener((r) => go(r.notification.request.content.data));
    const recv = Notifications.addNotificationReceivedListener((n) => go(n.request.content.data));
    return () => { tap.remove(); recv.remove(); };
  }, [staffReady, router]);

  return (
    <Stack screenOptions={stackOptions}>
      <Stack.Screen name="index" options={{ headerShown: false }} />
      <Stack.Screen name="login" options={{ headerShown: false }} />
      <Stack.Screen name="lock" options={{ headerShown: false, gestureEnabled: false }} />
      <Stack.Screen name="(staff)" options={{ headerShown: false }} />
      <Stack.Screen name="(patient)" options={{ headerShown: false }} />
      <Stack.Screen name="settings" options={{ title: t('settings') }} />
      <Stack.Screen name="about" options={{ title: t('about') }} />
      <Stack.Screen name="dnd-access" options={{ title: dndText(lang, 'title') }} />
      <Stack.Screen name="whats-new" options={{ title: rt('whatsNew'), presentation: 'modal' }} />
      <Stack.Screen name="sync" options={{ title: t('sync') }} />
      <Stack.Screen name="verify" options={{ title: t('verifyDocument') }} />
      <Stack.Screen name="pair" options={{ title: '' }} />
      <Stack.Screen name="onboarding" options={{ headerShown: false, gestureEnabled: false }} />
      <Stack.Screen name="consent/index" options={{ title: st('consentTitle'), headerBackVisible: false, gestureEnabled: false }} />
      <Stack.Screen name="consent/rights" options={{ title: st('privacyRights') }} />
      <Stack.Screen name="facility" options={{ title: st('facilityTitle') }} />
      <Stack.Screen name="help/index" options={{ title: st('help') }} />
      <Stack.Screen name="help/report" options={{ title: st('reportProblem') }} />
      <Stack.Screen name="help/licences" options={{ title: st('licences') }} />
      <Stack.Screen name="maintenance" options={{ headerShown: false, gestureEnabled: false }} />
      <Stack.Screen name="update" options={{ headerShown: false, gestureEnabled: false }} />
      <Stack.Screen name="session-expired" options={{ headerShown: false, gestureEnabled: false }} />
    </Stack>
  );
}

export default function RootLayout() {
  return (
    <SafeAreaProvider>
      <AppProvider>
        {/* light-only app (D-09): dark status bar text on the light chrome */}
        <StatusBar style="dark" />
        <UpdatesProvider>
          <SnackbarProvider>
            <Gate />
            <UpdateBanner />
          </SnackbarProvider>
        </UpdatesProvider>
      </AppProvider>
    </SafeAreaProvider>
  );
}
