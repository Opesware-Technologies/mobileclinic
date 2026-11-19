import { useLocalSearchParams } from 'expo-router';
import { RequireScreen } from '../../../src/ui/nav';
import { PatientDetail } from '../../../src/ui/PatientDetail';

export default function PatientScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return <RequireScreen id={['patientDetail', 'patientBanner']}><PatientDetail id={String(id)} page /></RequireScreen>;
}
