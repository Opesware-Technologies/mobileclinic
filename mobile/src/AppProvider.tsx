/**
 * Wires the session, API client, offline write queue, connectivity, query cache (persisted, read-only offline),
 * auto-lock and language into React context.
 */
import AsyncStorage from '@react-native-async-storage/async-storage';
import NetInfo from '@react-native-community/netinfo';
import { createAsyncStoragePersister } from '@tanstack/query-async-storage-persister';
import { onlineManager, QueryClient } from '@tanstack/react-query';
import { PersistQueryClientProvider } from '@tanstack/react-query-persist-client';
import { getRandomBytes } from 'expo-crypto';
import { getLocales } from 'expo-localization';
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, useSyncExternalStore, type ReactNode } from 'react';
import { AppState, View , Platform } from 'react-native';
import { createApiClient, type ApiClient } from './api/client';
import { endpoints, type Endpoints } from './api/endpoints';
import { toProblemInfo } from './api/problem';
import { biometric, secureStore } from './auth/platform';
import { createSession, type Session, type SessionUser } from './auth/session';
import { createTokenEndpoint, keycloakEndpoints } from './auth/oidc';
import { API_BASE_URL, KEYCLOAK_CLIENT_ID, KEYCLOAK_ISSUER } from './config';
import { DEMO, demoFetch, demoRole, demoTokens } from './demo/demo';
import { I18nProvider, translate, type Lang } from './i18n';
import { createEncryptedStorage } from './offline/encryptedStorage';
import { createWriteQueue, type WriteQueue } from './offline/queue';
import { expoPushToken, registerPush, unregisterPush } from './push';
import * as Application from 'expo-application';
import { newIdempotencyKey } from './api/client';

const fetchImpl: typeof fetch = DEMO ? demoFetch : (...a) => fetch(...a);

export const session: Session = createSession({
  store: secureStore,
  biometric,
  tokens: DEMO
    ? { refresh: async () => demoTokens(), revoke: async () => undefined }
    : createTokenEndpoint(keycloakEndpoints(KEYCLOAK_ISSUER), KEYCLOAK_CLIENT_ID, fetchImpl),
  prompts: { unlock: 'Medicabria' },
});

/** Everything written to AsyncStorage (query cache, write queue) is AES-256-GCM encrypted with a per-install key in SecureStore. */
export const encrypted = createEncryptedStorage(AsyncStorage, secureStore, getRandomBytes);

export const writeQueue: WriteQueue = createWriteQueue(encrypted.storage);

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      gcTime: 24 * 60 * 60 * 1000,
      staleTime: 30_000,
      networkMode: 'offlineFirst',
      retry: (n, e) => { const k = toProblemInfo(e).kind; return n < 2 && (k === 'network' || k === 'server' || k === 'rate_limited'); },
    },
    mutations: { networkMode: 'always', retry: false },
  },
});
/** Patient data cached for offline reading expires after 24 h and is wiped on sign-out / user switch. */
const persister = createAsyncStoragePersister({ storage: encrypted.storage, key: 'mb.cache' });

interface AppCtx {
  session: Session;
  user: SessionUser | null;
  api: ApiClient;
  ep: Endpoints;
  queue: WriteQueue;
  online: boolean;
  lang: Lang;
  facilityId: string | null;
  setFacilityId: (id: string | null) => void;
  signOut: () => Promise<void>;
  syncNow: () => Promise<void>;
  touch: () => void;
  /** Set while the login browser is open so backgrounding does not lock. */
  setAuthInProgress: (v: boolean) => void;
}
const Ctx = createContext<AppCtx | null>(null);
export function useApp(): AppCtx {
  const c = useContext(Ctx);
  if (!c) throw new Error('useApp outside AppProvider');
  return c;
}

export function useSessionStatus() {
  return useSyncExternalStore(session.subscribe, session.getStatus, session.getStatus);
}

export function AppProvider({ children }: { children: ReactNode }) {
  const status = useSessionStatus();
  const user = useSyncExternalStore(session.subscribe, session.getUser, session.getUser);
  const prefs = useSyncExternalStore(session.subscribe, session.getPrefs, session.getPrefs);
  const [online, setOnline] = useState(true);
  const [facilityId, setFacilityId] = useState<string | null>(null);
  const lastActive = useRef(0);
  const authInProgress = useRef(false);

  const deviceLang: Lang = getLocales()[0]?.languageCode === 'fr' ? 'fr' : 'en';
  const lang: Lang = prefs.language ?? deviceLang;

  const api = useMemo(() => createApiClient({
    baseUrl: API_BASE_URL,
    getAccessToken: () => session.getAccessToken(),
    refreshAccessToken: () => session.refresh(),
    fetchImpl,
    acceptLanguage: () => lang,
  }), [lang]);
  const ep = useMemo(() => endpoints(api), [api]);

  useEffect(() => {
    if (DEMO && demoRole() !== 'signedout') { session.completeLogin(demoTokens()); return; }
    session.init();
  }, []);

  // connectivity -> TanStack onlineManager
  useEffect(() => NetInfo.addEventListener((s) => {
    const on = s.isConnected !== false && s.isInternetReachable !== false;
    setOnline(on);
    onlineManager.setOnline(on);
  }), []);

  // queue belongs to the signed-in user; detach on lock / sign-out
  useEffect(() => { writeQueue.setOwner(status === 'signedIn' && user ? user.subject : null); }, [status, user?.subject]); // eslint-disable-line react-hooks/exhaustive-deps

  const syncNow = useCallback(async () => {
    if (session.getStatus() !== 'signedIn') return;
    await writeQueue.replay((path, body, key) => api.create(path, body, key));
    queryClient.invalidateQueries();
  }, [api]);

  // push registration once per sign-in (staff roles only; skipped without an EAS project id or permission)
  useEffect(() => {
    if (status !== 'signedIn' || !user || DEMO) return;
    registerPush({ ep, store: secureStore, random: newIdempotencyKey, getToken: expoPushToken, platform: Platform.OS, appVersion: Application.nativeApplicationVersion }, user.roles)
      .catch(() => undefined);
  }, [status, user?.subject]); // eslint-disable-line react-hooks/exhaustive-deps

  // replay when back online / signed in
  useEffect(() => { if (online && status === 'signedIn') syncNow(); }, [online, status, syncNow]);

  // auto-lock: inactivity timer + background
  const touch = useCallback(() => { lastActive.current = Date.now(); }, []);
  useEffect(() => {
    touch();
    const iv = setInterval(() => {
      if (session.getStatus() === 'signedIn' && !DEMO && Date.now() - lastActive.current > session.getPrefs().autoLockMinutes * 60_000) session.lock();
    }, 15_000);
    const sub = AppState.addEventListener('change', (s) => {
      if (s === 'background' && !authInProgress.current && !DEMO) session.lock();
      if (s === 'active') touch();
    });
    return () => { clearInterval(iv); sub.remove(); };
  }, [touch]);

  const signOut = useCallback(async () => {
    if (session.getStatus() === 'signedIn') await unregisterPush({ ep, store: secureStore }); // needs the token: before revoke
    await session.logout();
    queryClient.clear();
    await persister.removeClient();
    await writeQueue.setOwner(null);
    await encrypted.wipe(); // destroys the data key and every cached / queued entry on this device
    setFacilityId(null);
  }, [ep]);

  const value: AppCtx = {
    session, user, api, ep, queue: writeQueue, online, lang, facilityId, setFacilityId, signOut, syncNow, touch,
    setAuthInProgress: (v) => { authInProgress.current = v; },
  };

  return (
    <PersistQueryClientProvider client={queryClient} persistOptions={{ persister, maxAge: 24 * 60 * 60 * 1000, buster: user?.subject ?? 'anon' }}>
      <I18nProvider lang={lang}>
        <Ctx.Provider value={value}>
          <View style={{ flex: 1 }} onStartShouldSetResponderCapture={() => { touch(); return false; }}>
            {children}
          </View>
        </Ctx.Provider>
      </I18nProvider>
    </PersistQueryClientProvider>
  );
}

export function useQueueState() {
  const get = () => writeQueue.list();
  return useSyncExternalStore(writeQueue.subscribe, get, get);
}

export const t0 = translate;
