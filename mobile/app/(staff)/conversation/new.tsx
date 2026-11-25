import { useLocalSearchParams } from 'expo-router';
import type { ConversationKind } from '../../../src/messaging/api';
import { NewConversationScreen } from '../../../src/messaging/screens';

export default function Page() {
  const { kind } = useLocalSearchParams<{ kind?: ConversationKind }>();
  return <NewConversationScreen initialKind={kind} />;
}
