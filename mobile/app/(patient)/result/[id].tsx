import { useLocalSearchParams } from 'expo-router';
import { ResultDetail } from '../../../src/patient/screens/Records';

export default function Page() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return <ResultDetail id={id} mode="page" />;
}
