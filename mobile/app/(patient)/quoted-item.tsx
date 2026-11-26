import { useLocalSearchParams } from 'expo-router';
import { QuotedItemScreen } from '../../src/patient/screens/Messages';

export default function Page() {
  const { message, position } = useLocalSearchParams<{ message: string; position: string }>();
  return <QuotedItemScreen messageId={String(message)} position={Number(position ?? 0)} />;
}
