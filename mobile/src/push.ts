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

type ChannelApi = { setNotificationChannelAsync: (id: string, c: Record<string, unknown>) => Promise<unknown>; AndroidImportance: { DEFAULT: number; HIGH: number } };
/**
 * Android channels (created at app start and before registering): "default", and "shifts" for roster notifications (upcoming shift, assignment,
 * cancellation, swap, clock-in reminder) with the default sound and HIGH importance so they reach staff who are off shift. The OS Do Not Disturb
 * is respected (bypassDnd false). The server sends channelId "shifts" for those keys; iOS uses sound "default" from the payload.
 */
export async function ensureNotificationChannels(n: ChannelApi, os: string): Promise<void> {
  if (os !== 'android') return;
  await n.setNotificationChannelAsync('default', { name: 'Medicabria', importance: n.AndroidImportance.DEFAULT });
  await n.setNotificationChannelAsync('shifts', { name: 'Shifts / Gardes', importance: n.AndroidImportance.HIGH, sound: 'default', enableVibrate: true, bypassDnd: false });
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
