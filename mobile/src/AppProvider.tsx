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
import { AppState, Image, View, Platform, type AppStateStatus } from 'react-native';
import { createApiClient, type ApiClient } from './api/client';
import { endpoints, type Endpoints } from './api/endpoints';
import { toProblemInfo } from './api/problem';
import { API_FLAGS_PATH, applyApiFlags, capabilitiesVersion, noteFeatureOff, resetCapabilities, snapshotCapabilities, subscribeCapabilities } from './api/capabilities';
import { biometric, secureStore } from './auth/platform';
import { createSession, type Session, type SessionUser } from './auth/session';
import { createTokenEndpoint, keycloakEndpoints } from './auth/oidc';
import { brokerTokenEndpoint, createNativeAuthApi } from './auth/native/api';
import { routingTokenEndpoint } from './auth/native/routing';
import { API_BASE_URL, KEYCLOAK_CLIENT_ID, KEYCLOAK_ISSUER } from './config';
import { DEMO, demoAwareFetch, demoAwareTokens, demoRole, demoTokens, endDemo, isDemo, startDemo, useDemoActive } from './demo/demo';
import { DemoBanner } from './demo/DemoBanner';
import { setDisplay, useOsContrast } from './ui/a11y';
import { I18nProvider, translate, type Lang } from './i18n';
import { createEncryptedStorage } from './offline/encryptedStorage';
import { createSessionGuard, queueEntry, queueKeyName } from './auth/sessionGuard';
import { privacyCover } from './auth/privacy';
import { createWriteQueue, type WriteQueue } from './offline/queue';
import { deviceId as loadDeviceId, expoPushToken, registerPush, unregisterLocalPush, unregisterPush } from './push';
import * as Application from 'expo-application';
import { newIdempotencyKey } from './api/client';
import { handoffEndpoints } from './handoff/api';
import { canOpen } from './auth/roles';

/** While a demo is active (build-time or started from the login screen) every request is answered on-device by demoFetch. */
export const fetchImpl: typeof fetch = demoAwareFetch((...a) => fetch(...a));

/** Native sign-in broker (POST /api/v1/auth/native/*); also refreshes/revokes the tokens it issued. */
export const nativeAuth = createNativeAuthApi(API_BASE_URL, fetchImpl);

/** Starts an on-device demo session as `role` (login screen "Try a demo"). Never contacts the server. */
export async function startDemoSession(role: string, type?: Parameters<typeof startDemo>[1]) {
  startDemo(role, type);
  await session.completeLogin(demoTokens());
}

export const session: Session = createSession({
  store: secureStore,
  biometric,
  tokens: demoAwareTokens(routingTokenEndpoint(brokerTokenEndpoint(nativeAuth), createTokenEndpoint(keycloakEndpoints(KEYCLOAK_ISSUER), KEYCLOAK_CLIENT_ID, fetchImpl), KEYCLOAK_CLIENT_ID)),
  prompts: { unlock: 'Medicabria' },
});

/**
 * Everything written to AsyncStorage is AES-256-GCM encrypted with keys in SecureStore:
 *  - read cache (mb.cache): one key, destroyed on every end of session (S-01, see auth/sessionGuard.ts);
 *  - offline write queue (mb.queue.<subject>): one key PER USER, kept across other users' sessions, destroyed only on explicit discard.
 */
export const encrypted = createEncryptedStorage(AsyncStorage, secureStore, getRandomBytes, { prefix: 'mb.cache' });
export const queueStore = createEncryptedStorage(AsyncStorage, secureStore, getRandomBytes, { prefix: 'mb.queue.', keyFor: queueKeyName });

export const writeQueue: WriteQueue = createWriteQueue(queueStore.storage);

/** One-time move of queues written by older builds under the shared data key to per-user keys (before the first wipe can destroy it). */
const K_QUEUE_V2 = 'mb.queue.v2';
const storageReady: Promise<void> = (async () => {
  if (DEMO || (await secureStore.getItemAsync(K_QUEUE_V2).catch(() => null))) return;
  const legacy = createEncryptedStorage(AsyncStorage, secureStore, getRandomBytes);
  for (const name of (await AsyncStorage.getAllKeys()).filter((k) => k.startsWith('mb.queue.'))) {
    const v = await legacy.storage.getItem(name).catch(() => null);
    if (v) await queueStore.storage.setItem(name, v);
  }
  await secureStore.setItemAsync(K_QUEUE_V2, '1');
})().catch(() => undefined);

/** Unsynced writes stored for a user (works while locked: no token needed). */
export async function unsyncedCount(subject: string | null): Promise<number> {
  if (!subject) return 0;
  try { return (JSON.parse((await queueStore.storage.getItem(queueEntry(subject))) ?? '[]') as unknown[]).length; } catch { return 0; }
}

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

/** S-01: wipe the read cache (memory + disk + key) on every transition out of signedIn, on cold start, and on user change. */
const guard = createSessionGuard({
  clearMemory: () => queryClient.clear(),
  wipeCache: async () => { await storageReady; await persister.removeClient(); await encrypted.wipe(); },
});
session.subscribe(() => { guard.onChange(session.getStatus(), session.getUser()?.subject ?? null); });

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
  /** Ends the session (also from the lock screen: revokes it server-side after biometrics, S-02). Unsynced writes are kept unless discardUnsynced. */
  signOut: (opts?: { discardUnsynced?: boolean }) => Promise<void>;
  /** Unsynced queued writes of the current (or locked) user. */
  unsynced: () => Promise<number>;
  syncNow: () => Promise<void>;
  touch: () => void;
  /** Set while the login browser is open so backgrounding does not lock. */
  setAuthInProgress: (v: boolean) => void;
  /** Per-install device id (null until loaded), for client telemetry. */
  deviceId: () => string | null;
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
  const [appState, setAppState] = useState<AppStateStatus>((AppState.currentState as AppStateStatus | null) ?? 'active');
  const lastActive = useRef(0);
  const authInProgress = useRef(false);
  const demoActive = useDemoActive();

  const deviceLang: Lang = getLocales()[0]?.languageCode === 'fr' ? 'fr' : 'en';
  const lang: Lang = prefs.language ?? deviceLang;

  // X-Device-Id / X-App-Version on every API call (W7 audit columns), from the W3 per-install secure device id
  const devId = useMemo(() => ({ current: null as string | null }), []);
  useEffect(() => { loadDeviceId(secureStore, newIdempotencyKey).then((id) => { devId.current = id; }).catch(() => undefined); }, [devId]);
  const api = useMemo(() => createApiClient({
    baseUrl: API_BASE_URL,
    getAccessToken: () => session.getAccessToken(),
    refreshAccessToken: () => session.refresh(),
    fetchImpl,
    acceptLanguage: () => lang,
    deviceId: () => devId.current,
    appVersion: Application.nativeApplicationVersion ?? null,
    // only an authenticated module-gate 404 hides a module (noteFeatureOff ignores every other status, 401 included)
    onProblem: (_m, path, e) => noteFeatureOff(path, e),
    // a 401 left after the refresh attempt ends the session: "Your session expired — sign in again", never "not switched on"
    onSessionRejected: () => { if (!isDemo()) session.expire().catch(() => undefined); },
  }), [lang, devId]);
  // re-render every consumer when the clinic's feature switches become known (canOpen() reads them)
  useSyncExternalStore(subscribeCapabilities, capabilitiesVersion, capabilitiesVersion);
  const ep = useMemo(() => endpoints(api), [api]);

  useEffect(() => {
    if (DEMO && demoRole() !== 'signedout') { session.completeLogin(demoTokens()); return; }
    session.init();
  }, []);
  // in-app Text size / high contrast follow the stored prefs (and the OS contrast setting until the user chooses)
  useOsContrast();
  useEffect(() => {
    const sync = () => { const p = session.getPrefs(); setDisplay({ textSize: p.textSize ?? 'default', highContrast: p.highContrast ?? null }); };
    sync();
    return session.subscribe(sync);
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
    await writeQueue.replay((path, body, key, extra) => (extra?.ifMatch === undefined ? api.create(path, body, key) : api.post(path, body, { idempotencyKey: key, ifMatch: extra.ifMatch })));
    queryClient.invalidateQueries();
  }, [api]);

  // push registration once per sign-in (staff roles only; skipped without an EAS project id or permission)
  useEffect(() => {
    if (status !== 'signedIn' || !user || isDemo()) return;
    registerPush({ ep, store: secureStore, random: newIdempotencyKey, getToken: expoPushToken, platform: Platform.OS, appVersion: Application.nativeApplicationVersion }, user.roles)
      .catch(() => undefined);
  }, [status, user?.subject]); // eslint-disable-line react-hooks/exhaustive-deps

  // Feature switches of this clinic: last known copy first (offline cold start), then GET /platform/api-flags once per sign-in / reconnect.
  useEffect(() => {
    if (status !== 'signedIn' || !user) { if (status === 'signedOut') resetCapabilities(); return; }
    let live = true;
    const key = `mb.caps.${user.subject}`;
    (async () => {
      try { await storageReady; const raw = await encrypted.storage.getItem(key); if (live && raw && snapshotCapabilities().source !== 'server') applyApiFlags(JSON.parse(raw)); } catch { /* no cached copy */ }
      if (!online) return;
      try {
        const body = await api.get<unknown>(API_FLAGS_PATH);
        if (live && applyApiFlags(body)) await encrypted.storage.setItem(key, JSON.stringify(body)).catch(() => undefined);
      } catch { /* endpoint missing or offline: features stay shown; flag-off 404s still hide them as they are met */ }
    })();
    return () => { live = false; };
  }, [status, user?.subject, online, api]); // eslint-disable-line react-hooks/exhaustive-deps

  // replay when back online / signed in
  useEffect(() => { if (online && status === 'signedIn') syncNow(); }, [online, status, syncNow]);

  // auto-lock: inactivity timer + background
  const touch = useCallback(() => { lastActive.current = Date.now(); }, []);
  useEffect(() => {
    touch();
    const iv = setInterval(() => {
      if (session.getStatus() === 'signedIn' && !isDemo() && Date.now() - lastActive.current > session.getPrefs().autoLockMinutes * 60_000) session.lock();
    }, 15_000);
    const sub = AppState.addEventListener('change', (s) => {
      setAppState(s);
      if (s === 'background' && !authInProgress.current && !isDemo()) session.lock();
      if (s === 'active') touch();
    });
    return () => { clearInterval(iv); sub.remove(); };
  }, [touch]);

  const signOut = useCallback(async (opts?: { discardUnsynced?: boolean }) => {
    const subject = session.getUser()?.subject ?? session.getPrefs().lastSubject;
    const st = session.getStatus();
    const demo = isDemo();
    const serverPush = () => unregisterPush({ ep, store: secureStore }); // needs a token: before revoke
    if (st === 'signedIn' && !demo) await serverPush();
    // "Continue on another device": signing out here also signs every linked PC out of handoff (best effort; flag off / role -> ignored)
    const u0 = session.getUser();
    if (st === 'signedIn' && !demo && u0 && canOpen(u0.roles, 'handoff')) await handoffEndpoints(api).revokeAll().catch(() => undefined);
    if (st === 'locked') await session.endLockedSession(demo ? undefined : serverPush);
    else await session.logout();
    if (!demo) await unregisterLocalPush().catch(() => undefined); // always: the old OS token stops delivering to this device
    await writeQueue.setOwner(null);
    // demo writes are synthetic: always dropped; real ones only on an explicit, confirmed discard
    if ((demo || opts?.discardUnsynced === true) && subject) await queueStore.forget(queueEntry(subject));
    endDemo();
    await guard.settled();
    queryClient.clear();
    await persister.removeClient();
    await encrypted.wipe();
    setFacilityId(null);
  }, [ep, api]);

  const unsynced = useCallback(
    () => (session.getStatus() === 'signedIn' ? Promise.resolve(writeQueue.list().length) : unsyncedCount(session.getPrefs().lastSubject)),
    [],
  );

  const value: AppCtx = {
    session, user, api, ep, queue: writeQueue, online, lang, facilityId, setFacilityId, signOut, unsynced, syncNow, touch, deviceId: () => devId.current,
    setAuthInProgress: (v) => { authInProgress.current = v; },
  };

  return (
    <PersistQueryClientProvider client={queryClient} persistOptions={{ persister, maxAge: 24 * 60 * 60 * 1000, buster: user?.subject ?? 'anon' }}>
      <I18nProvider lang={lang}>
        <Ctx.Provider value={value}>
          <View style={{ flex: 1 }} onStartShouldSetResponderCapture={() => { touch(); return false; }}>
            {demoActive ? <DemoBanner lang={lang}>{children}</DemoBanner> : children}
            {privacyCover(appState) && !demoActive ? (
              <View testID="privacy-cover" accessibilityLabel={translate(lang, 'privacyCover')}
                style={{ position: 'absolute', top: 0, left: 0, right: 0, bottom: 0, backgroundColor: '#FFFFFF', alignItems: 'center', justifyContent: 'center' }}>
                <Image source={require('../assets/icon.png')} style={{ width: 96, height: 96, borderRadius: 22 }} accessibilityIgnoresInvertColors />
              </View>
            ) : null}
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
