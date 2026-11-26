import { useLocalSearchParams } from 'expo-router';
import { ConversationScreen } from '../../../src/messaging/screens';

export default function Page() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return <ConversationScreen id={String(id)} />;
}
