import { Stack } from 'expo-router';
import { stackOptions } from '../../src/ui/nav';

export default function PatientLayout() {
  return <Stack screenOptions={stackOptions}><Stack.Screen name="(tabs)" options={{ headerShown: false }} /></Stack>;
}
