/** Native adapters for the session manager: expo-secure-store and expo-local-authentication. */
import * as LocalAuthentication from 'expo-local-authentication';
import * as SecureStore from 'expo-secure-store';
import { Platform } from 'react-native';
import type { BiometricLike, SecureStoreLike } from './session';

const memory = new Map<string, string>();
/** Web (export/preview only) has no secure enclave: keep everything in memory, never in localStorage. */
const memoryStore: SecureStoreLike = {
  getItemAsync: async (k) => memory.get(k) ?? null,
  setItemAsync: async (k, v) => { memory.set(k, v); },
  deleteItemAsync: async (k) => { memory.delete(k); },
  canUseBiometricAuthentication: () => false,
};

export const secureStore: SecureStoreLike = Platform.OS === 'web' ? memoryStore : {
  getItemAsync: (k, o) => SecureStore.getItemAsync(k, { ...o, keychainAccessible: SecureStore.WHEN_UNLOCKED_THIS_DEVICE_ONLY }),
  setItemAsync: (k, v, o) => SecureStore.setItemAsync(k, v, { ...o, keychainAccessible: SecureStore.WHEN_UNLOCKED_THIS_DEVICE_ONLY }),
  deleteItemAsync: (k) => SecureStore.deleteItemAsync(k),
  canUseBiometricAuthentication: () => {
    try { return SecureStore.canUseBiometricAuthentication(); } catch { return false; }
  },
};

export const biometric: BiometricLike = {
  async available() {
    if (Platform.OS === 'web') return false;
    return (await LocalAuthentication.hasHardwareAsync()) && (await LocalAuthentication.isEnrolledAsync());
  },
  async authenticate(prompt) {
    if (Platform.OS === 'web') return false;
    const r = await LocalAuthentication.authenticateAsync({ promptMessage: prompt, disableDeviceFallback: false, cancelLabel: 'Cancel' });
    return r.success;
  },
};

export async function biometricLabel(): Promise<'face' | 'fingerprint' | 'generic'> {
  if (Platform.OS === 'web') return 'generic';
  const types: LocalAuthentication.AuthenticationType[] = await LocalAuthentication.supportedAuthenticationTypesAsync().catch(() => []);
  if (types.includes(LocalAuthentication.AuthenticationType.FACIAL_RECOGNITION)) return 'face';
  if (types.includes(LocalAuthentication.AuthenticationType.FINGERPRINT)) return 'fingerprint';
  return 'generic';
}
