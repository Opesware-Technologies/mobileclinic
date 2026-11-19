import { useLocalSearchParams } from 'expo-router';
import { ReceiptScreen } from '../../../src/patient/screens/Bills';

export default function Page() {
  const { id, invoice } = useLocalSearchParams<{ id: string; invoice: string }>();
  return <ReceiptScreen paymentId={id} invoiceId={invoice} />;
}
