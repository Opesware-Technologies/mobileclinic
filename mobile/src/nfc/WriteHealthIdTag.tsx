import { useMutation } from '@tanstack/react-query';
import { useRef } from 'react';
import { View } from 'react-native';
import { useApp } from '../AppProvider';
import { newIdempotencyKey } from '../api/client';
import { useI18n } from '../i18n';
import { Button, ProblemView, Section, T, Toast } from '../ui/components';
import { space } from '../ui/theme';
import { messageFor } from './NfcTap';
import { writeHealthIdTag } from './nfc';

class WriteFailed extends Error { constructor(public kind: string) { super(kind); } }

/**
 * "Write NFC card" on the patient chart (admin|clinician|triage_nurse): POST /patient-access/health-id-tags (Idempotency-Key) then write the
 * returned single NDEF record to a blank card. Issuing revokes the patient's previous card server-side.
 */
export function WriteHealthIdTag({ patientId }: { patientId: string }) {
  const { t } = useI18n();
  const { ep } = useApp();
  const key = useRef(newIdempotencyKey());
  const m = useMutation({
    mutationFn: async () => {
      const issued = await ep.issueHealthIdTag(patientId, key.current);
      const w = await writeHealthIdTag(issued.ndef, { alertMessage: t('nfcWriteHint') });
      if (w.kind !== 'ok') throw new WriteFailed(w.kind);
      return issued.tag;
    },
  });
  const failed = m.error instanceof WriteFailed ? m.error.kind : null;
  return (
    <Section title={t('nfcWriteTag')}>
      <View style={{ paddingVertical: space.m, gap: space.m }} testID="nfc-write">
        {m.data ? <Toast text={t('nfcWritten')} /> : <T variant="secondary" muted>{t('nfcWriteHint')}</T>}
        {failed ? <Toast tone="warning" text={failed === 'unsupported' || failed === 'disabled' || failed === 'timeout' ? t(messageFor(failed)) : t('nfcWriteFailed')} />
          : m.error ? <ProblemView error={m.error} /> : null}
        {!m.data ? <Button kind="secondary" icon="radio-outline" title={t('nfcWriteTag')} onPress={() => m.mutate()} busy={m.isPending} haptic /> : null}
      </View>
    </Section>
  );
}
