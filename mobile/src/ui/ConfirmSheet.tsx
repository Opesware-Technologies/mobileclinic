import { Modal, Pressable, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { useI18n } from '../i18n';
import { Button, GlassBackground, T } from './components';
import { colors, radius, space } from './theme';

/** Bottom confirm sheet stating the consequence. Glass only on this chrome; the dimmed backdrop is neutral. */
export function ConfirmSheet({ visible, title, message, confirmLabel, destructive, busy, onConfirm, onCancel }: {
  visible: boolean; title: string; message: string; confirmLabel: string; destructive?: boolean; busy?: boolean; onConfirm: () => void; onCancel: () => void;
}) {
  const { t } = useI18n();
  const insets = useSafeAreaInsets();
  return (
    <Modal visible={visible} transparent animationType="slide" onRequestClose={onCancel} accessibilityViewIsModal>
      <Pressable style={{ flex: 1, backgroundColor: 'rgba(0,0,0,0.3)' }} onPress={onCancel} accessibilityLabel={t('cancel')} />
      <View style={{ borderTopLeftRadius: radius.l, borderTopRightRadius: radius.l, overflow: 'hidden', paddingHorizontal: space.l, paddingTop: space.xl, paddingBottom: Math.max(insets.bottom, space.l), borderTopWidth: 1, borderColor: colors.hairline }}>
        <GlassBackground />
        <View style={{ width: '100%', maxWidth: 560, alignSelf: 'center', gap: space.m }}>
          <T variant="title" accessibilityRole="header">{title}</T>
          <T variant="body" muted>{message}</T>
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s, marginTop: space.s }}>
            <Button kind="secondary" title={t('cancel')} onPress={onCancel} />
            <Button kind={destructive ? 'danger' : 'primary'} title={confirmLabel} onPress={onConfirm} busy={busy} haptic />
          </View>
        </View>
      </View>
    </Modal>
  );
}
