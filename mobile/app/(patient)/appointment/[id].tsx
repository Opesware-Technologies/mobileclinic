import { useLocalSearchParams } from 'expo-router';
import { AppointmentDetail } from '../../../src/patient/screens/Appointments';

export default function Page() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return <AppointmentDetail id={id} mode="page" />;
}
