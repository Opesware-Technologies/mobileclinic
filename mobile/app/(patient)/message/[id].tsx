import { useLocalSearchParams } from 'expo-router';
import { MessageDetail } from '../../../src/patient/screens/Messages';

export default function Page() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return <MessageDetail id={id} mode="page" />;
}
