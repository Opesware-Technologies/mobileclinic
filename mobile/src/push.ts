/**
 * Expo push registration for staff (PUT /platform/push-devices/{deviceId}) after sign-in / unlock, and removal on sign-out.
 * The device id is a CSPRNG (expo-crypto) per-install UUID in SecureStore (not a hardware identifier). Payloads carry only a generic message key:
 * the server never pushes patient data, and the app fetches details after the user opens it.
 */
import Constants from 'expo-constants';
import * as Device from 'expo-device';
import * as Notifications from 'expo-notifications';
import { Platform } from 'react-native';
import type { Endpoints } from './api/endpoints';
import { canOpen, type AppRole } from './auth/roles';
import type { SecureStoreLike } from './auth/session';

export const K_DEVICE_ID = 'mb.deviceid';

export async function deviceId(store: SecureStoreLike, random: () => string): Promise<string> {
  const existing = await store.getItemAsync(K_DEVICE_ID);
  if (existing) return existing;
  const id = random();
  await store.setItemAsync(K_DEVICE_ID, id);
  return id;
}

export interface PushDeps {
  ep: Pick<Endpoints, 'registerPushDevice' | 'removePushDevice'>;
  store: SecureStoreLike;
  random: () => string;
  /** Returns the Expo push token, or null when not permitted / not a device / no EAS project id. */
  getToken: () => Promise<string | null>;
  platform: string;
  appVersion: string | null;
}

/** Registers this device for the signed-in staff member; quietly does nothing for roles without push or when no token. */
export async function registerPush(d: PushDeps, roles: readonly AppRole[]): Promise<'registered' | 'skipped'> {
  if (!canOpen(roles, 'pushDevices') || (d.platform !== 'ios' && d.platform !== 'android')) return 'skipped';
  const token = await d.getToken().catch(() => null);
  if (!token) return 'skipped';
  await d.ep.registerPushDevice(await deviceId(d.store, d.random), { platform: d.platform, pushToken: token, appVersion: d.appVersion });
  return 'registered';
}

/**
 * Called on EVERY sign-out / switch user (S-02), including from the lock screen. With a session (`server`), the registration is removed
 * on the server first; in all cases the OS push token of this install is invalidated locally (`local`), so the provider reports
 * DeviceNotRegistered for the old token and the server drops it (StaffNotificationService). The next user's registration gets a
 * fresh token and the server moves the device to that user (S-10).
 */
export async function unregisterPush(d: Pick<PushDeps, 'ep' | 'store'> & { server?: boolean; local?: () => Promise<void> }): Promise<void> {
  const id = await d.store.getItemAsync(K_DEVICE_ID);
  if (id && d.server !== false) await d.ep.removePushDevice(id).catch(() => undefined);
  if (d.local) await d.local().catch(() => undefined);
}

/** Invalidates this install's push token at the OS / provider (no network call to our API, works without a session). */
export async function unregisterLocalPush(): Promise<void> {
  if (Platform.OS === 'web' || !Device.isDevice) return;
  await Notifications.unregisterForNotificationsAsync();
}

type ChannelApi = {
  setNotificationChannelAsync: (id: string, c: Record<string, unknown>) => Promise<unknown>;
  AndroidImportance: { DEFAULT: number; HIGH: number; MAX?: number };
  AndroidNotificationVisibility?: { PRIVATE: number };
};

export type ChannelImportance = 'MAX' | 'HIGH' | 'DEFAULT';
export interface AndroidChannelDef { id: string; importance: ChannelImportance; sound: 'default' | null; bypassDnd: boolean; en: string; fr: string }
/**
 * THE Android channel list. MUST stay identical to the server's PushNotificationSender.ANDROID_CHANNELS
 * (docs/ALERTING_STANDARD.md, also served at GET /platform/push-alert-settings `androidChannels`): on Android 8+ a push addressed to a
 * channel that does not exist on the device is never shown. Channel ids never change (only names may be updated on existing installs).
 * bypassDnd on "emergency" takes effect only where the user granted Do Not Disturb access (see app/dnd-access.tsx); otherwise Android
 * ignores it and the channel still alerts at MAX importance.
 */
export const ANDROID_CHANNELS = [
  { id: 'emergency', importance: 'MAX', sound: 'default', bypassDnd: true, en: 'Emergency codes', fr: "Codes d'urgence" },
  { id: 'stat', importance: 'MAX', sound: 'default', bypassDnd: false, en: 'Critical results', fr: 'Résultats critiques' },
  { id: 'urgent', importance: 'HIGH', sound: 'default', bypassDnd: false, en: 'Urgent alerts', fr: 'Alertes urgentes' },
  { id: 'important', importance: 'HIGH', sound: 'default', bypassDnd: false, en: 'Important', fr: 'Important' },
  { id: 'messages', importance: 'HIGH', sound: 'default', bypassDnd: false, en: 'Health Chats', fr: 'Discussions santé' },
  { id: 'shifts', importance: 'HIGH', sound: 'default', bypassDnd: false, en: 'Shifts', fr: 'Gardes' },
  { id: 'default', importance: 'DEFAULT', sound: null, bypassDnd: false, en: 'Medicabria', fr: 'Medicabria' },
] as const satisfies readonly AndroidChannelDef[];
export type PushChannel = (typeof ANDROID_CHANNELS)[number]['id'];
export const PUSH_CHANNELS: readonly PushChannel[] = ANDROID_CHANNELS.map((c) => c.id);
/** Channel names shown in Android settings (EN / FR; channels are created once, so both languages are in the name). */
export const CHANNEL_NAMES = Object.fromEntries(ANDROID_CHANNELS.map((c) => [c.id, { en: c.en, fr: c.fr }])) as Record<PushChannel, { en: string; fr: string }>;
const channelName = (c: AndroidChannelDef) => (c.en === c.fr ? c.en : `${c.en} / ${c.fr}`);

/** Android channels, created at app start and before registering (iOS uses sound / interruptionLevel from the payload). */
export async function ensureNotificationChannels(n: ChannelApi, os: string): Promise<void> {
  if (os !== 'android') return;
  const I = n.AndroidImportance;
  const imp = (x: ChannelImportance) => (x === 'MAX' ? I.MAX ?? I.HIGH : x === 'HIGH' ? I.HIGH : I.DEFAULT);
  const loud = { enableVibrate: true, vibrationPattern: [0, 500, 250, 500, 250, 500], enableLights: true, lightColor: '#D92D20', lockscreenVisibility: n.AndroidNotificationVisibility?.PRIVATE ?? 0 };
  for (const c of ANDROID_CHANNELS as readonly AndroidChannelDef[]) {
    const cfg: Record<string, unknown> = { name: channelName(c), importance: imp(c.importance), bypassDnd: c.bypassDnd };
    if (c.sound) { cfg.sound = c.sound; cfg.enableVibrate = true; } else cfg.sound = null;
    // MAX channels (emergency codes, critical results): long vibration, red light, private on the lock screen (payloads carry no PHI anyway)
    if (c.importance === 'MAX') Object.assign(cfg, loud);
    await n.setNotificationChannelAsync(c.id, cfg);
  }
}

/**
 * Where a push opens, from its data ({ key, severity }; never patient data). `emergency.*` opens the active emergency broadcasts screen;
 * anything else is left to the notification feed (null).
 */
export function pushTarget(data: unknown): string | null {
  const key = (data as { key?: unknown } | null | undefined)?.key;
  return typeof key === 'string' && key.startsWith('emergency.') ? '/(staff)/emergency' : null;
}

export async function expoPushToken(): Promise<string | null> {
  if (Platform.OS === 'web' || !Device.isDevice) return null;
  const projectId = (Constants.expoConfig?.extra as { eas?: { projectId?: string } } | undefined)?.eas?.projectId;
  if (!projectId) return null; // set by `eas build:configure`
  let { status } = await Notifications.getPermissionsAsync();
  if (status !== 'granted') status = (await Notifications.requestPermissionsAsync()).status;
  if (status !== 'granted') return null;
  await ensureNotificationChannels(Notifications as never, Platform.OS);
  return (await Notifications.getExpoPushTokenAsync({ projectId })).data;
}
