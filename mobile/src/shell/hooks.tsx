/** React wiring of the app shell: app config, policy acceptance, onboarding flag, facility names. */
import AsyncStorage from '@react-native-async-storage/async-storage';
import { useQuery } from '@tanstack/react-query';
import * as Application from 'expo-application';
import { useEffect, useMemo, useSyncExternalStore } from 'react';
import { AppState as RNAppState } from 'react-native';
import { useApp } from '../AppProvider';
import { toProblemInfo } from '../api/problem';
import { experienceFor } from '../auth/roles';
import { isDemo } from '../demo/demo';
import { shellApi } from './api';
import type { Consent } from './gate';
import { hasOnboarded, markOnboarded, type Audience } from './onboarding';
import { appStateFor } from './version';

export const currentAppVersion = () => Application.nativeApplicationVersion ?? '1.0.0';

export function useShellApi() {
  const { api } = useApp();
  return useMemo(() => shellApi(api), [api]);
}

export function useAudience(): Audience | null {
  const { user } = useApp();
  if (!user) return null;
  const e = experienceFor(user.roles);
  return e === 'patient' ? 'patient' : e === 'practitioner' ? 'staff' : null;
}

/** Public config, refreshed every 5 minutes and when the app returns to the foreground. Errors (offline, old server) never block. */
export function useAppConfig() {
  const s = useShellApi();
  const q = useQuery({ queryKey: ['shell', 'appConfig'], queryFn: s.appConfig, staleTime: 5 * 60_000, refetchInterval: 5 * 60_000, retry: false, gcTime: 60 * 60_000 });
  const { refetch } = q;
  useEffect(() => {
    const sub = RNAppState.addEventListener('change', (st) => { if (st === 'active') refetch(); });
    return () => sub.remove();
  }, [refetch]);
  return { config: q.data ?? null, state: appStateFor(q.data, currentAppVersion()), query: q };
}

/** 'needed' only when the server says the current version is not accepted; a server without the endpoint (404) or offline never blocks. */
export function usePolicy(enabled: boolean) {
  const s = useShellApi();
  const { user } = useApp();
  const q = useQuery({ queryKey: ['shell', 'policy', user?.subject], queryFn: s.policy, enabled: enabled && !!user, retry: 1, staleTime: 10 * 60_000 });
  let consent: Consent = 'unknown';
  if (q.data) consent = q.data.accepted ? 'ok' : 'needed';
  else if (q.error) consent = toProblemInfo(q.error).kind === 'network' ? 'unknown' : 'ok';
  return { consent, policy: q.data ?? null, query: q };
}

// onboarding flag: a tiny external store so the gate and the onboarding screen agree without a reload
const seen: Partial<Record<Audience, boolean>> = {};
const listeners = new Set<() => void>();
const emit = () => listeners.forEach((l) => l());
export async function finishOnboarding(a: Audience) { seen[a] = true; emit(); await markOnboarded(AsyncStorage, a); }

export function useOnboarded(a: Audience | null): boolean | null {
  const v = useSyncExternalStore((l) => { listeners.add(l); return () => { listeners.delete(l); }; }, () => (a ? seen[a] : undefined), () => (a ? seen[a] : undefined));
  useEffect(() => {
    if (!a || seen[a] !== undefined) return;
    // demo/UI audit builds start on the home screens
    (isDemo() ? Promise.resolve(true) : hasOnboarded(AsyncStorage, a)).then((x) => { if (seen[a] === undefined) { seen[a] = x; emit(); } });
  }, [a]);
  return a ? (v ?? null) : null;
}

export function useFacilityNames(enabled = true) {
  const s = useShellApi();
  const { user } = useApp();
  return useQuery({ queryKey: ['shell', 'facilities', user?.subject], queryFn: s.facilities, enabled: enabled && !!user, retry: false, staleTime: 60 * 60_000 });
}
