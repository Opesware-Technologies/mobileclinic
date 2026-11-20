import { useState } from 'react';
import { Modal, Pressable, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import type { StringKey } from '../i18n/strings';
import { useI18n } from '../i18n';
import { Button, Field, GlassBackground, T } from '../ui/components';
import { colors, radius, space } from '../ui/theme';
import { RESOLUTIONS, type Resolution } from './queue';

/** C-06: a refused offline record is only removed from the active list after an explicit resolution (+ note for "other") is confirmed. */
export function ResolveSheet({ visible, label, onConfirm, onCancel }: { visible: boolean; label: string; onConfirm: (r: Resolution, note: string) => Promise<void> | void; onCancel: () => void }) {
  const { t } = useI18n();
  const insets = useSafeAreaInsets();
  const [choice, setChoice] = useState<Resolution | null>(null);
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);
  const needsNote = choice === 'other' && !note.trim();
  const close = () => { setChoice(null); setNote(''); onCancel(); };
  return (
    <Modal visible={visible} transparent animationType="slide" onRequestClose={close} accessibilityViewIsModal>
      <Pressable style={{ flex: 1, backgroundColor: 'rgba(0,0,0,0.3)' }} onPress={close} accessibilityLabel={t('cancel')} />
      <View style={{ borderTopLeftRadius: radius.l, borderTopRightRadius: radius.l, overflow: 'hidden', paddingHorizontal: space.l, paddingTop: space.xl, paddingBottom: Math.max(insets.bottom, space.l), borderTopWidth: 1, borderColor: colors.hairline }}>
        <GlassBackground />
        <View style={{ width: '100%', maxWidth: 560, alignSelf: 'center', gap: space.m }}>
          <T variant="title" accessibilityRole="header">{t('resolveTitle')}</T>
          <T variant="body">{label}</T>
          <T variant="body" muted>{t('resolveMessage')}</T>
          <View style={{ gap: space.xs }} accessibilityRole="radiogroup">
            {RESOLUTIONS.map((r) => (
              <Button key={r} compact kind={choice === r ? 'primary' : 'secondary'} title={t(`resolution_${r}` as StringKey)} onPress={() => setChoice(r)} />
            ))}
          </View>
          <Field label={t('notes')} value={note} onChangeText={setNote} error={choice === 'other' && needsNote ? t('resolutionNoteRequired') : null} />
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s, marginTop: space.s }}>
            <Button kind="secondary" title={t('cancel')} onPress={close} />
            <Button kind="danger" title={t('confirm')} disabled={!choice || needsNote} busy={busy} haptic
              onPress={async () => { if (!choice) return; setBusy(true); try { await onConfirm(choice, note); setChoice(null); setNote(''); } finally { setBusy(false); } }} />
          </View>
        </View>
      </View>
    </Modal>
  );
}
