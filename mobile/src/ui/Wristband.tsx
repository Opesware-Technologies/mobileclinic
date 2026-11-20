import { useMutation } from '@tanstack/react-query';
import { useRef } from 'react';
import { useApp } from '../AppProvider';
import { newIdempotencyKey } from '../api/client';
import { useI18n } from '../i18n';
import { Button, ProblemView, Section, Toast } from './components';
import { space } from './theme';
import { View } from 'react-native';

/** Issue a QR wristband (POST /patient-access/patients/{id}/wristbands, Idempotency-Key). Printing stays on the web/desktop printer. */
export function Wristband({ patientId }: { patientId: string }) {
  const { t } = useI18n();
  const { ep } = useApp();
  const key = useRef(newIdempotencyKey());
  const m = useMutation({ mutationFn: () => ep.issueWristband(patientId, key.current) });
  return (
    <Section title={t('issueWristband')}>
      <View style={{ paddingVertical: space.m, gap: space.m }}>
        {m.data ? <Toast text={`${t('wristbandIssued')}: ${m.data.code}`} /> : null}
        {m.error ? <ProblemView error={m.error} /> : null}
        {!m.data ? <Button kind="secondary" icon="qr-code-outline" title={t('issueWristband')} onPress={() => m.mutate()} busy={m.isPending} haptic /> : null}
      </View>
    </Section>
  );
}
