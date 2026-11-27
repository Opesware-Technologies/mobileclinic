import type { ExpoConfig } from 'expo/config';

const API_BASE_URL = process.env.EXPO_PUBLIC_API_BASE_URL ?? 'https://medicabria.com';
const ISSUER = process.env.EXPO_PUBLIC_KEYCLOAK_ISSUER ?? 'https://medicabria.com/auth/realms/opes';
/** S-05: host of the claimed https OAuth redirect (App Links / Universal Links). */
const APP_LINK_HOST = new URL(API_BASE_URL).host;
const CLIENT_ID = process.env.EXPO_PUBLIC_KEYCLOAK_CLIENT_ID ?? 'medicabria-mobile';
/** Expo project @opesware/medicabria (not a secret); EAS_PROJECT_ID overrides for other accounts. */
const PROJECT_ID = process.env.EAS_PROJECT_ID ?? '4a2c1465-7ca7-4316-b589-3906dae8156e';
/**
 * Semantic app version (marketing version). `npm run release:update` bumps the PATCH for JS-only OTA releases; a native change needs a
 * minor/major bump and a store build. Build numbers (iOS buildNumber / Android versionCode) are NOT here: EAS keeps them remotely
 * (eas.json appVersionSource "remote", autoIncrement on store profiles).
 */
const APP_VERSION = '1.1.1';

// Latest CHANGELOG entry, embedded in the update manifest (extra.release) so the "Update ready" banner can show the notes of an update
// before it runs. `extra` is excluded from the runtime fingerprint (fingerprint.config.js), so this never changes the runtime version.
// eslint-disable-next-line @typescript-eslint/no-require-imports
const { parseChangelog, flatNotes } = require('./scripts/changelog.cjs') as typeof import('./scripts/changelog.cjs');
const latest = parseChangelog(require('node:fs').readFileSync(require('node:path').join(__dirname, 'CHANGELOG.md'), 'utf8'))[0]; // eslint-disable-line @typescript-eslint/no-require-imports
const RELEASE = latest ? { version: latest.version, en: flatNotes(latest, 'en'), fr: flatNotes(latest, 'fr') } : null;

const config: ExpoConfig = {
  name: 'Medicabria',
  slug: 'medicabria',
  // in-app deep links only; OAuth uses the claimed https redirect below (the unused reverse-DNS auth scheme was removed, S-05)
  scheme: 'medicabria',
  version: APP_VERSION,
  // OTA updates (expo-updates): the runtime version is the fingerprint of the native project, so an update is only offered to builds
  // whose native code matches exactly (policy chosen over appVersion: it cannot be forgotten when a native module changes).
  runtimeVersion: { policy: 'fingerprint' },
  updates: {
    url: `https://u.expo.dev/${PROJECT_ID}`,
    // the app itself checks on launch/foreground (src/release/updates.tsx) and never reloads by itself
    checkAutomatically: 'NEVER',
    fallbackToCacheTimeout: 0,
    // updates are signed (RSA-SHA256); the app rejects any update not signed by the owner-held key matching this public certificate
  },
  orientation: 'default',
  icon: './assets/icon.png',
  userInterfaceStyle: 'light',
  ios: {
    bundleIdentifier: 'com.opeshealth.medicabria',
    supportsTablet: true,
    icon: './assets/icon.png',
    requireFullScreen: false,
    // webcredentials: passkeys (react-native-passkeys) for the same host; apple-app-site-association lists the app (deploy/mobile-app-links)
    associatedDomains: [`applinks:${APP_LINK_HOST}`, `webcredentials:${APP_LINK_HOST}`],
    infoPlist: {
      NSCameraUsageDescription: 'Medicabria uses the camera to scan patient wristbands and document QR codes.',
      NFCReaderUsageDescription: 'Medicabria reads and writes patient health ID cards (NFC) to identify patients.',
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
    // ACCESS_NOTIFICATION_POLICY: lists the app on Android's "Do Not Disturb access" page so the user can let the "emergency" channel
    // (bypassDnd in src/push.ts) sound through Do Not Disturb; the app never asks for it by itself (app/dnd-access.tsx)
    permissions: [
      'android.permission.USE_BIOMETRIC', 'android.permission.USE_FINGERPRINT', 'android.permission.NFC',
      'android.permission.ACCESS_NOTIFICATION_POLICY',
    ],
    blockedPermissions: ['android.permission.RECORD_AUDIO'],
    allowBackup: false,
    intentFilters: [{
      action: 'VIEW', autoVerify: true, category: ['BROWSABLE', 'DEFAULT'],
      data: [{ scheme: 'https', host: APP_LINK_HOST, pathPrefix: '/app/auth' }],
    }],
  },
  web: { bundler: 'metro', output: 'single', favicon: './assets/icon.png' },
  plugins: [
    'expo-router',
    'expo-updates',
    'expo-secure-store',
    'expo-localization',
    'expo-web-browser',
    ['expo-notifications', { color: '#10345F' }],
    ['expo-camera', { cameraPermission: 'Medicabria uses the camera to scan patient wristbands and document QR codes.', recordAudioAndroid: false }],
    ['expo-local-authentication', { faceIDPermission: 'Medicabria uses Face ID to unlock your signed-in session on this device.' }],
    // NFC patient health ID cards (NDEF only): adds the iOS NFC tag-reading entitlement (com.apple.developer.nfc.readersession.formats NDEF) and Android NFC permission
    ['react-native-nfc-manager', { nfcPermission: 'Medicabria reads and writes patient health ID cards (NFC) to identify patients.', includeNdefEntitlement: true }],
    ['expo-splash-screen', { image: './assets/splash-icon.png', imageWidth: 180, resizeMode: 'contain', backgroundColor: '#FFFFFF' }],
  ],
  owner: 'opesware',
  experiments: { typedRoutes: false },
  extra: {
    apiBaseUrl: API_BASE_URL, keycloakIssuer: ISSUER, keycloakClientId: CLIENT_ID,
    eas: { projectId: PROJECT_ID },
    release: RELEASE,
  },
};

export default config;
