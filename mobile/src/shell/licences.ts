/** Open-source licences of the libraries shipped in the app (direct dependencies; kept in sync with package.json by __tests__/shell.test.ts). */
export interface Licence { name: string; licence: string }

export const LICENCES: Licence[] = [
  { name: '@expo/vector-icons', licence: 'MIT' },
  { name: '@noble/ciphers', licence: 'MIT' },
  { name: '@react-native-async-storage/async-storage', licence: 'MIT' },
  { name: '@react-native-community/netinfo', licence: 'MIT' },
  { name: '@tanstack/query-async-storage-persister', licence: 'MIT' },
  { name: '@tanstack/react-query', licence: 'MIT' },
  { name: '@tanstack/react-query-persist-client', licence: 'MIT' },
  { name: 'expo', licence: 'MIT' },
  { name: 'expo-application', licence: 'MIT' },
  { name: 'expo-auth-session', licence: 'MIT' },
  { name: 'expo-blur', licence: 'MIT' },
  { name: 'expo-camera', licence: 'MIT' },
  { name: 'expo-clipboard', licence: 'MIT' },
  { name: 'expo-constants', licence: 'MIT' },
  { name: 'expo-crypto', licence: 'MIT' },
  { name: 'expo-dev-client', licence: 'MIT' },
  { name: 'expo-device', licence: 'MIT' },
  { name: 'expo-document-picker', licence: 'MIT' },
  { name: 'expo-font', licence: 'MIT' },
  { name: 'expo-haptics', licence: 'MIT' },
  { name: 'expo-image-picker', licence: 'MIT' },
  { name: 'expo-linking', licence: 'MIT' },
  { name: 'expo-local-authentication', licence: 'MIT' },
  { name: 'expo-localization', licence: 'MIT' },
  { name: 'expo-network', licence: 'MIT' },
  { name: 'expo-notifications', licence: 'MIT' },
  { name: 'expo-router', licence: 'MIT' },
  { name: 'expo-screen-capture', licence: 'MIT' },
  { name: 'expo-secure-store', licence: 'MIT' },
  { name: 'expo-sharing', licence: 'MIT' },
  { name: 'expo-splash-screen', licence: 'MIT' },
  { name: 'expo-status-bar', licence: 'MIT' },
  { name: 'expo-system-ui', licence: 'MIT' },
  { name: 'expo-updates', licence: 'MIT' },
  { name: 'expo-web-browser', licence: 'MIT' },
  { name: 'react', licence: 'MIT' },
  { name: 'react-dom', licence: 'MIT' },
  { name: 'react-native', licence: 'MIT' },
  { name: 'react-native-nfc-manager', licence: 'MIT' },
  { name: 'react-native-passkeys', licence: 'MIT' },
  { name: 'react-native-safe-area-context', licence: 'MIT' },
  { name: 'react-native-screens', licence: 'MIT' },
  { name: 'react-native-svg', licence: 'MIT' },
  { name: 'react-native-view-shot', licence: 'MIT' },
  { name: 'react-native-web', licence: 'MIT' },
  { name: 'toqr', licence: 'MIT' },
];

/** Full text of the MIT licence (each library carries its own copyright line in its package). */
export const MIT_TEXT = `Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.`;
