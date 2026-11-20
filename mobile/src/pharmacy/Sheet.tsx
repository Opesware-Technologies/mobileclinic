import type { ReactNode } from 'react';
import { Modal, Pressable, ScrollView, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { useI18n } from '../i18n';
import { Button, GlassBackground, T } from '../ui/components';
import { colors, radius, space } from '../ui/theme';

/** Bottom sheet with content (confirm dispensing, undo with reason). Same chrome as ConfirmSheet. */
export function Sheet({ visible, title, children, confirmLabel, destructive, busy, disabled, onConfirm, onCancel }: {
  visible: boolean; title: string; children: ReactNode; confirmLabel: string; destructive?: boolean; busy?: boolean; disabled?: boolean; onConfirm: () => void; onCancel: () => void;
}) {
  const { t } = useI18n();
  const insets = useSafeAreaInsets();
  return (
    <Modal visible={visible} transparent animationType="slide" onRequestClose={onCancel} accessibilityViewIsModal>
      <Pressable style={{ flex: 1, backgroundColor: 'rgba(0,0,0,0.3)' }} onPress={onCancel} accessibilityLabel={t('cancel')} />
      <View style={{ maxHeight: '85%', borderTopLeftRadius: radius.l, borderTopRightRadius: radius.l, overflow: 'hidden', paddingHorizontal: space.l, paddingTop: space.xl, paddingBottom: Math.max(insets.bottom, space.l), borderTopWidth: 1, borderColor: colors.hairline }}>
        <GlassBackground />
        <ScrollView contentContainerStyle={{ width: '100%', maxWidth: 560, alignSelf: 'center', gap: space.m }}>
          <T variant="title" accessibilityRole="header">{title}</T>
          {children}
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s, marginTop: space.s }}>
            <Button kind="secondary" title={t('cancel')} onPress={onCancel} />
            <Button kind={destructive ? 'danger' : 'primary'} title={confirmLabel} onPress={onConfirm} busy={busy} disabled={disabled} haptic />
          </View>
        </ScrollView>
      </View>
    </Modal>
  );
}
