import { Stack, useLocalSearchParams } from 'expo-router';
import { Screen } from '../../../src/ui/components';
import { ShiftDetailPanel } from '../../../src/shifts/ui';
import { useSt } from '../../../src/shifts/strings';

export default function ShiftDetail() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { s } = useSt();
  return (
    <>
      <Stack.Screen options={{ title: s('myShifts') }} />
      <Screen><ShiftDetailPanel id={String(id)} /></Screen>
    </>
  );
}
