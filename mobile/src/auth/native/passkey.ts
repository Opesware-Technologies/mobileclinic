/** Platform passkeys (react-native-passkeys: iOS ASAuthorization / Android Credential Manager). Web export: not supported. */
import { Platform } from 'react-native';
import type { PasskeyLike } from './loginMachine';

export const platformPasskey: PasskeyLike = {
  isSupported() {
    if (Platform.OS === 'web') return false;
    try {
      // eslint-disable-next-line @typescript-eslint/no-require-imports
      return (require('react-native-passkeys') as typeof import('react-native-passkeys')).isSupported();
    } catch { return false; }
  },
  async get(publicKey) {
    // eslint-disable-next-line @typescript-eslint/no-require-imports
    const P = require('react-native-passkeys') as typeof import('react-native-passkeys');
    const res = await P.get(publicKey as unknown as Parameters<typeof P.get>[0]);
    return res ?? null;
  },
};
