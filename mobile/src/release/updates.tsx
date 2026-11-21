/**
 * OTA updates (expo-updates) wired to the policy in updatePolicy.ts:
 *  - checks on launch and on every return to the foreground, throttled to CHECK_THROTTLE_MS (forced from About > Check for updates);
 *  - downloads in the background (fetchUpdateAsync); nothing reloads by itself (app.config.ts updates.checkAutomatically = NEVER);
 *  - offers "Update ready — Restart to update" with the notes of the downloaded update; restart is held while a form is unsaved or offline
 *    writes are syncing; "Later" snoozes the banner;
 *  - after an update applied, "What's new" opens once (last seen update id in AsyncStorage; not sensitive).
 */
import AsyncStorage from '@react-native-async-storage/async-storage';
import * as Updates from 'expo-updates';
import { router } from 'expo-router';
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, useSyncExternalStore, type ReactNode } from 'react';
import { AppState } from 'react-native';
import { useApp, writeQueue } from '../AppProvider';
import { DEMO } from '../demo/demo';
import { releaseFromManifest, restartBlock, shouldCheck, shouldShowWhatsNew, showBanner, SNOOZE_MS, type ManifestRelease, type RestartBlock, type UpdatePhase } from './updatePolicy';
import { useUnsavedCount } from './unsaved';

export const K_WHATS_NEW_SEEN = 'medicabria.whatsNew.seenUpdateId';
const EMBEDDED = 'embedded';

export interface UpdatesState {
  enabled: boolean;
  phase: UpdatePhase;
  /** Notes of the downloaded update (from its manifest), when ready. */
  pending: ManifestRelease | null;
  block: RestartBlock;
  bannerVisible: boolean;
  lastResult: 'upToDate' | 'ready' | 'error' | null;
  check: (force?: boolean) => Promise<void>;
  restart: () => Promise<void>;
  snooze: () => void;
}

const Ctx = createContext<UpdatesState | null>(null);
export const useUpdates = () => {
  const c = useContext(Ctx);
  if (!c) throw new Error('useUpdates outside UpdatesProvider');
  return c;
};

/** Demo/screenshots only (`?demoUpdate=ready`, read once at load: later redirects drop the query string). */
const DEMO_UPDATE_READY = (() => {
  try { return DEMO && /demoUpdate=ready/.test((globalThis as { location?: { search?: string } }).location?.search ?? ''); } catch { return false; }
})();
const demoReady = () => DEMO_UPDATE_READY;

export function UpdatesProvider({ children }: { children: ReactNode }) {
  const { online } = useApp();
  const unsaved = useUnsavedCount();
  const queue = useSyncExternalStore(writeQueue.subscribe, writeQueue.list, writeQueue.list);
  const pendingWrites = queue.filter((i) => i.status === 'pending').length;
  const [replayFlag, setReplayFlag] = useState(false);
  const replaying = pendingWrites > 0 && replayFlag;
  const enabled = Updates.isEnabled || demoReady();
  const [phase, setPhase] = useState<UpdatePhase>(demoReady() ? 'ready' : 'idle');
  const [pending, setPending] = useState<ManifestRelease | null>(demoReady() ? { version: '1.0.1', en: ['Faster patient search.'], fr: ['Recherche de patients plus rapide.'] } : null);
  const [snoozed, setSnoozed] = useState(false);
  const [lastResult, setLastResult] = useState<UpdatesState['lastResult']>(null);
  const lastCheckAt = useRef<number | null>(null);
  const phaseRef = useRef(phase);
  const onlineRef = useRef(online);
  useEffect(() => { phaseRef.current = phase; onlineRef.current = online; }, [phase, online]);

  // the replay flag is not part of the queue snapshot: poll it cheaply while there are pending writes
  useEffect(() => {
    if (pendingWrites === 0) return;
    const iv = setInterval(() => setReplayFlag(writeQueue.isReplaying()), 500);
    return () => clearInterval(iv);
  }, [pendingWrites]);

  const check = useCallback(async (force?: boolean) => {
    if (!shouldCheck({ now: Date.now(), lastCheckAt: lastCheckAt.current, phase: phaseRef.current, enabled: Updates.isEnabled, online: onlineRef.current, force })) {
      if (force && phaseRef.current === 'ready') setLastResult('ready');
      return;
    }
    lastCheckAt.current = Date.now();
    setPhase('checking');
    try {
      const res = await Updates.checkForUpdateAsync();
      if (!res.isAvailable) { setPhase('idle'); setLastResult('upToDate'); return; }
      setPhase('downloading');
      const got = await Updates.fetchUpdateAsync();
      if (!got.isNew) { setPhase('idle'); setLastResult('upToDate'); return; }
      setPending(releaseFromManifest(got.manifest ?? res.manifest));
      setSnoozed(false);
      setPhase('ready');
      setLastResult('ready');
    } catch {
      setPhase('error');
      setLastResult('error');
      setTimeout(() => setPhase((p) => (p === 'error' ? 'idle' : p)), 0);
    }
  }, []);

  // launch + foreground (throttled inside check)
  useEffect(() => {
    if (!Updates.isEnabled) return;
    const first = setTimeout(() => { check(); }, 0);
    const sub = AppState.addEventListener('change', (s) => { if (s === 'active') check(); });
    return () => { clearTimeout(first); sub.remove(); };
  }, [check]);

  // What's new once after an update applied
  useEffect(() => {
    if (!Updates.isEnabled) return;
    let live = true;
    (async () => {
      const seen = await AsyncStorage.getItem(K_WHATS_NEW_SEEN).catch(() => null);
      const current = Updates.isEmbeddedLaunch ? EMBEDDED : Updates.updateId;
      if (live && shouldShowWhatsNew(Updates.updateId, seen, Updates.isEmbeddedLaunch)) setTimeout(() => router.push('/whats-new'), 600);
      if (current) await AsyncStorage.setItem(K_WHATS_NEW_SEEN, current).catch(() => undefined);
    })();
    return () => { live = false; };
  }, []);

  const block = restartBlock({ phase, unsavedForms: unsaved, replaying, pendingWrites, online });
  const restart = useCallback(async () => {
    if (block !== null) return;
    if (DEMO) { setPhase('idle'); return; }
    await Updates.reloadAsync().catch(() => setPhase('ready'));
  }, [block]);
  const snooze = useCallback(() => setSnoozed(true), []);
  useEffect(() => {
    if (!snoozed) return;
    const h = setTimeout(() => setSnoozed(false), SNOOZE_MS);
    return () => clearTimeout(h);
  }, [snoozed]);

  // snoozedUntil is modelled as a boolean flag that a timer clears (no clock read during render)
  const bannerVisible = enabled && showBanner({ phase, unsavedForms: unsaved, replaying, pendingWrites, online, snoozedUntil: snoozed ? 1 : null, now: 0 });
  const value = useMemo<UpdatesState>(() => ({ enabled, phase, pending, block, bannerVisible, lastResult, check, restart, snooze }),
    [enabled, phase, pending, block, bannerVisible, lastResult, check, restart, snooze]);
  return <Ctx.Provider value={value}>{children}</Ctx.Provider>;
}

/** Values for Settings > About. */
export function runningUpdateInfo() {
  return {
    runtimeVersion: Updates.runtimeVersion ?? null,
    channel: Updates.channel ?? null,
    updateId: Updates.isEmbeddedLaunch ? null : Updates.updateId ?? null,
    createdAt: Updates.createdAt ?? null,
  };
}
