import { useLocalSearchParams } from 'expo-router';
import { BillDetail } from '../../../src/patient/screens/Bills';

export default function Page() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return <BillDetail id={id} mode="page" />;
}
