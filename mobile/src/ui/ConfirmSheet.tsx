import { View } from 'react-native';
import { useI18n } from '../i18n';
import { Button } from './components';
import { Sheet } from './patterns';
import { space } from './theme';

/** Bottom confirm sheet stating the consequence. Built on the shared Sheet (glass chrome, scrim token, Reduce Motion aware). */
export function ConfirmSheet({ visible, title, message, confirmLabel, destructive, busy, onConfirm, onCancel }: {
  visible: boolean; title: string; message: string; confirmLabel: string; destructive?: boolean; busy?: boolean; onConfirm: () => void; onCancel: () => void;
}) {
  const { t } = useI18n();
  return (
    <Sheet visible={visible} onClose={onCancel} title={title} body={message}>
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s, marginTop: space.s }}>
        <Button kind="secondary" title={t('cancel')} onPress={onCancel} />
        <Button kind={destructive ? 'danger' : 'primary'} title={confirmLabel} onPress={onConfirm} busy={busy} haptic />
      </View>
    </Sheet>
  );
}
