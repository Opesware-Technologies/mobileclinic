/**
 * Expo push registration for staff (PUT /platform/push-devices/{deviceId}) after sign-in / unlock, and removal on sign-out.
 * The device id is a random per-install id in SecureStore (not a hardware identifier). Payloads carry only a generic message key:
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

/** Called on sign-out / switch user BEFORE tokens are revoked, so the next user never gets this user's alerts. */
export async function unregisterPush(d: Pick<PushDeps, 'ep' | 'store'>): Promise<void> {
  const id = await d.store.getItemAsync(K_DEVICE_ID);
  if (id) await d.ep.removePushDevice(id).catch(() => undefined);
}

export async function expoPushToken(): Promise<string | null> {
  if (Platform.OS === 'web' || !Device.isDevice) return null;
  const projectId = (Constants.expoConfig?.extra as { eas?: { projectId?: string } } | undefined)?.eas?.projectId;
  if (!projectId) return null; // set by `eas build:configure`
  let { status } = await Notifications.getPermissionsAsync();
  if (status !== 'granted') status = (await Notifications.requestPermissionsAsync()).status;
  if (status !== 'granted') return null;
  if (Platform.OS === 'android') {
    // eslint-disable-next-line import/namespace -- AndroidImportance is re-exported via export *, which the plugin cannot follow
    await Notifications.setNotificationChannelAsync('default', { name: 'Medicabria', importance: Notifications.AndroidImportance.DEFAULT });
  }
  return (await Notifications.getExpoPushTokenAsync({ projectId })).data;
}
