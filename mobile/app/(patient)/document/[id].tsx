import { useLocalSearchParams } from 'expo-router';
import { DocumentDetail } from '../../../src/patient/screens/Records';

export default function Page() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return <DocumentDetail id={id} mode="page" />;
}
