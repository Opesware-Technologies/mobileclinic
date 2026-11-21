import { useLocalSearchParams } from 'expo-router';
import { StaffQuotedItemScreen } from '../../src/messaging/screens';

export default function Page() {
  const { message, position } = useLocalSearchParams<{ message: string; position: string }>();
  return <StaffQuotedItemScreen messageId={String(message)} position={Number(position ?? 0)} />;
}
