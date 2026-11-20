import Ionicons from '@expo/vector-icons/Ionicons';
import { router } from 'expo-router';
import { Pressable } from 'react-native';
import { useApp, useQueueState } from '../AppProvider';
import { useI18n } from '../i18n';
import { T } from './components';
import { colors, radius, space } from './theme';

/** Slim status bar: "Offline · N changes waiting" / items needing attention. Hidden when online and all is sent. */
export function SyncBanner() {
  const { t } = useI18n();
  const { online } = useApp();
  const items = useQueueState();
  const pending = items.filter((i) => i.status === 'pending').length;
  const failed = items.filter((i) => i.status === 'failed').length;
  const review = items.filter((i) => i.status === 'resolved').length;
  if (online && pending === 0 && failed === 0 && review === 0) return null;
  const danger = failed > 0;
  const parts = [online ? t('online') : t('offline')];
  if (pending) parts.push(`${pending} ${t('syncPending')}`);
  if (failed) parts.push(`${failed} ${t('syncFailed')}`);
  if (review) parts.push(`${review} ${t('needsReview').toLowerCase()}`);
  const text = parts.join(' · ');
  return (
    <Pressable accessibilityRole="button" onPress={() => router.push('/sync')} accessibilityLabel={`${t('sync')}: ${text}`}
      style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, minHeight: 44, paddingHorizontal: space.m, borderRadius: radius.m,
        backgroundColor: colors.white, borderWidth: 1, borderColor: danger ? colors.danger : colors.warning }}>
      <Ionicons name={danger ? 'alert-circle' : online ? 'cloud-upload-outline' : 'cloud-offline-outline'} size={18} color={danger ? colors.danger : colors.warning} />
      <T variant="label" style={{ color: danger ? colors.danger : colors.warning, flex: 1 }}>{text}</T>
      <Ionicons name="chevron-forward" size={16} color={danger ? colors.danger : colors.warning} />
    </Pressable>
  );
}
