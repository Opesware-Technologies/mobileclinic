import { useLocalSearchParams } from 'expo-router';
import { ComposeScreen } from '../../src/patient/screens/Messages';

export default function Page() {
  const { subject } = useLocalSearchParams<{ subject?: string }>();
  return <ComposeScreen initialSubject={subject} />;
}
