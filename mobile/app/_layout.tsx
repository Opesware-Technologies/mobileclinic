import { Stack, useRootNavigationState, useRouter, useSegments } from 'expo-router';
import * as ScreenCapture from 'expo-screen-capture';
import * as SplashScreen from 'expo-splash-screen';
import { StatusBar } from 'expo-status-bar';
import { useEffect } from 'react';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { AppProvider, useApp, useSessionStatus } from '../src/AppProvider';
import { applyCapturePolicy } from '../src/auth/privacy';
import { experienceFor } from '../src/auth/roles';
import { stackOptions } from '../src/ui/nav';
import { useI18n } from '../src/i18n';
import { SnackbarProvider } from '../src/ui/Snackbar';

SplashScreen.preventAutoHideAsync().catch(() => undefined);

function Gate() {
  const status = useSessionStatus();
  const { user } = useApp();
  const segments = useSegments();
  const router = useRouter();
  const { t } = useI18n();
  const navReady = !!useRootNavigationState()?.key;

  // S-04: screenshots / recording blocked everywhere except the allow-listed routes without patient data
  const top0 = segments[0] as string | undefined;
  useEffect(() => { applyCapturePolicy(ScreenCapture, top0 ? [top0] : []); }, [top0]);

  useEffect(() => {
    if (status === 'loading' || !navReady) return;
    SplashScreen.hideAsync().catch(() => undefined);
    const top = segments[0] as string | undefined;
    const publicRoutes = ['about'];
    if (status === 'signedOut') { if (top !== 'login' && !publicRoutes.includes(top ?? '')) router.replace('/login'); return; }
    if (status === 'locked') { if (top !== 'lock') router.replace('/lock'); return; }
    const exp = user ? experienceFor(user.roles) : 'unsupported';
    // only leave the entry/auth routes or the other experience's group; deep links inside the right group stay put
    const entry = top === undefined || top === 'index' || top === 'login' || top === 'lock';
    if (exp === 'practitioner' && (entry || top === '(patient)')) router.replace('/(staff)/(tabs)');
    if (exp === 'patient' && (entry || top === '(staff)' || top === 'sync')) router.replace('/(patient)/(tabs)');
    if (exp === 'unsupported' && top !== 'login') router.replace('/login');
  }, [status, user, segments, router, navReady]);

  return (
    <Stack screenOptions={stackOptions}>
      <Stack.Screen name="index" options={{ headerShown: false }} />
      <Stack.Screen name="login" options={{ headerShown: false }} />
      <Stack.Screen name="lock" options={{ headerShown: false, gestureEnabled: false }} />
      <Stack.Screen name="(staff)" options={{ headerShown: false }} />
      <Stack.Screen name="(patient)" options={{ headerShown: false }} />
      <Stack.Screen name="settings" options={{ title: t('settings') }} />
      <Stack.Screen name="about" options={{ title: t('about') }} />
      <Stack.Screen name="sync" options={{ title: t('sync') }} />
      <Stack.Screen name="verify" options={{ title: t('verifyDocument') }} />
    </Stack>
  );
}

export default function RootLayout() {
  return (
    <SafeAreaProvider>
      <AppProvider>
        {/* light-only app (D-09): dark status bar text on the light chrome */}
        <StatusBar style="dark" />
        <SnackbarProvider>
          <Gate />
        </SnackbarProvider>
      </AppProvider>
    </SafeAreaProvider>
  );
}
