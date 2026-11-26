import { NfcTap } from '../../src/nfc/NfcTap';
import { RequireScreen } from '../../src/ui/nav';

/** "Tap patient card": NFC health ID card -> patient banner (src/nfc/NfcTap.tsx). */
export default function NfcScreen() {
  return (
    <RequireScreen id="nfcTap">
      <NfcTap />
    </RequireScreen>
  );
}
