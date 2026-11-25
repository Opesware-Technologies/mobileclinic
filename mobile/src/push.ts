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

/**
 * Every Android channel id the server can send. MUST match the channelId values in ExpoPushNotificationSender.java
 * (server): on Android 8+ a push addressed to a channel that does not exist on the device is never shown.
 * Default sounds only; custom sounds and Do Not Disturb bypass need a native build (bypassDnd false).
 */
export const PUSH_CHANNELS = ['default', 'shifts', 'stat', 'urgent', 'messages'] as const;
export type PushChannel = (typeof PUSH_CHANNELS)[number];
/** Channel names shown in Android settings (EN / FR; channels are created once, so both languages are in the name). */
export const CHANNEL_NAMES: Record<PushChannel, { en: string; fr: string }> = {
  default: { en: 'Medicabria', fr: 'Medicabria' },
  shifts: { en: 'Shifts', fr: 'Gardes' },
  stat: { en: 'Critical alerts', fr: 'Alertes critiques' },
  urgent: { en: 'Urgent', fr: 'Urgent' },
  messages: { en: 'Health Chats', fr: 'Discussions santé' },
};
const channelName = (c: PushChannel) => (CHANNEL_NAMES[c].en === CHANNEL_NAMES[c].fr ? CHANNEL_NAMES[c].en : `${CHANNEL_NAMES[c].en} / ${CHANNEL_NAMES[c].fr}`);

/** Android channels, created at app start and before registering (iOS uses sound "default" from the payload). */
export async function ensureNotificationChannels(n: ChannelApi, os: string): Promise<void> {
  if (os !== 'android') return;
  const I = n.AndroidImportance;
  const cfg: Record<PushChannel, Record<string, unknown>> = {
    default: { importance: I.DEFAULT },
    // roster: reaches staff who are off shift; OS Do Not Disturb respected
    shifts: { importance: I.HIGH, sound: 'default', enableVibrate: true, bypassDnd: false },
    // critical results / STAT: highest importance, vibration, red light; private on the lock screen (payloads carry no PHI anyway)
    stat: { importance: I.MAX ?? I.HIGH, sound: 'default', enableVibrate: true, vibrationPattern: [0, 500, 250, 500, 250, 500], enableLights: true, lightColor: '#D92D20',
      lockscreenVisibility: n.AndroidNotificationVisibility?.PRIVATE ?? 0, bypassDnd: false },
    urgent: { importance: I.HIGH, sound: 'default', enableVibrate: true, bypassDnd: false },
    messages: { importance: I.HIGH, sound: 'default', enableVibrate: true, bypassDnd: false },
  };
  for (const id of PUSH_CHANNELS) await n.setNotificationChannelAsync(id, { name: channelName(id), ...cfg[id] });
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
