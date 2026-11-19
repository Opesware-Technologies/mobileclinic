import { useLocalSearchParams } from 'expo-router';
import { RequireScreen } from '../../../src/ui/nav';
import { Screen } from '../../../src/ui/components';
import { PatientDetail } from '../../../src/ui/PatientDetail';

export default function PatientScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return <RequireScreen id="patientDetail"><Screen><PatientDetail id={String(id)} /></Screen></RequireScreen>;
}
