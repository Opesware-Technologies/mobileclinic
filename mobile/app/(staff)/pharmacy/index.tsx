import { router } from 'expo-router';
import { Screen } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';
import { Worklist } from '../../../src/ui/Worklist';
import { usePharmacyT } from '../../../src/pharmacy/strings';

/** Dispensing queue: a row opens the pharmacist's verification and dispense page (no one-tap dispense, C-14). */
export default function Pharmacy() {
  const p = usePharmacyT();
  return (
    <RequireScreen id="pharmacyQueue">
      <Screen>
        <Worklist queue="pharmacy" title={p('ph_title')} onOpen={(w) => router.push({ pathname: '/(staff)/pharmacy/[id]', params: { id: w.id } })} />
      </Screen>
    </RequireScreen>
  );
}
