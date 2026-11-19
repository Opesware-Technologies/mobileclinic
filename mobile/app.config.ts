import type { ExpoConfig } from 'expo/config';

const API_BASE_URL = process.env.EXPO_PUBLIC_API_BASE_URL ?? 'https://medicabria.com';
const ISSUER = process.env.EXPO_PUBLIC_KEYCLOAK_ISSUER ?? 'https://medicabria.com/auth/realms/opes';
const CLIENT_ID = process.env.EXPO_PUBLIC_KEYCLOAK_CLIENT_ID ?? 'medicabria-mobile';

const config: ExpoConfig = {
  name: 'Medicabria',
  slug: 'medicabria',
  scheme: ['medicabria', 'com.opeshealth.medicabria'],
  version: '1.0.0',
  orientation: 'default',
  icon: './assets/icon.png',
  userInterfaceStyle: 'light',
  ios: {
    bundleIdentifier: 'com.opeshealth.medicabria',
    supportsTablet: true,
    icon: './assets/icon.png',
    requireFullScreen: false,
    infoPlist: {
      NSCameraUsageDescription: 'Medicabria uses the camera to scan patient wristbands and document QR codes.',
      NSFaceIDUsageDescription: 'Medicabria uses Face ID to unlock your signed-in session on this device.',
      ITSAppUsesNonExemptEncryption: false,
    },
  },
  android: {
    package: 'com.opeshealth.medicabria',
    adaptiveIcon: {
      foregroundImage: './assets/adaptive_foreground_432.png',
      backgroundImage: './assets/adaptive_background_432.png',
      backgroundColor: '#FFFFFF',
      monochromeImage: './assets/adaptive_monochrome_432.png',
    },
    permissions: ['android.permission.USE_BIOMETRIC', 'android.permission.USE_FINGERPRINT'],
    blockedPermissions: ['android.permission.RECORD_AUDIO'],
    allowBackup: false,
  },
  web: { bundler: 'metro', output: 'single', favicon: './assets/icon.png' },
  plugins: [
    'expo-router',
    'expo-secure-store',
    'expo-localization',
    'expo-web-browser',
    ['expo-notifications', { color: '#10345F' }],
    ['expo-camera', { cameraPermission: 'Medicabria uses the camera to scan patient wristbands and document QR codes.', recordAudioAndroid: false }],
    ['expo-local-authentication', { faceIDPermission: 'Medicabria uses Face ID to unlock your signed-in session on this device.' }],
    ['expo-splash-screen', { image: './assets/splash-icon.png', imageWidth: 180, resizeMode: 'contain', backgroundColor: '#FFFFFF' }],
  ],
  experiments: { typedRoutes: false },
  extra: {
    apiBaseUrl: API_BASE_URL, keycloakIssuer: ISSUER, keycloakClientId: CLIENT_ID,
    ...(process.env.EAS_PROJECT_ID ? { eas: { projectId: process.env.EAS_PROJECT_ID } } : {}),
  },
};

export default config;
