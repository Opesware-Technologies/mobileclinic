import { router } from 'expo-router';
import { Pressable, View } from 'react-native';
import { useApp, useQueueState } from '../AppProvider';
import { useI18n } from '../i18n';
import { T } from './components';
import { colors, radius, space } from './theme';

/** Connection + offline-write status. Hidden when online and nothing is waiting. */
export function SyncBanner() {
  const { t } = useI18n();
  const { online } = useApp();
  const items = useQueueState();
  const pending = items.filter((i) => i.status === 'pending').length;
  const failed = items.filter((i) => i.status === 'failed').length;
  if (online && pending === 0 && failed === 0) return null;
  const tone = failed ? colors.danger : colors.warning;
  const parts = [online ? t('online') : t('offline')];
  if (pending) parts.push(`${pending} ${t('syncPending')}`);
  if (failed) parts.push(`${failed} ${t('syncFailed')}`);
  return (
    <Pressable accessibilityRole="button" onPress={() => router.push('/sync')} accessibilityLabel={`${t('sync')}: ${parts.join(', ')}`}>
      <View style={{ borderWidth: 1, borderColor: tone, borderRadius: radius.m, padding: space.m, backgroundColor: colors.surfaceSolid }}>
        <T variant="label" style={{ color: tone }}>{parts.join(' · ')}</T>
      </View>
    </Pressable>
  );
}
