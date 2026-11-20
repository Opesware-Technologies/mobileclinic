import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Stack, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { useApp } from '../../../src/AppProvider';
import { useI18n } from '../../../src/i18n';
import { Badge, Button, KeyValue, ProblemView, QueryView, Screen, Section, T } from '../../../src/ui/components';
import { ConfirmSheet } from '../../../src/ui/ConfirmSheet';
import { RequireScreen } from '../../../src/ui/nav';
import { flowEndpoints } from '../../../src/flows/api';
import { formatDateTime, patientLabel } from '../../../src/flows/display';
import { useFt } from '../../../src/flows/strings';

/** C-16: one SBAR handover; the incoming nurse or doctor acknowledges it (If-Match), the writer cannot. */
export default function HandoverDetail() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { lang } = useI18n();
  const ft = useFt();
  const { api, user } = useApp();
  const fe = flowEndpoints(api);
  const qc = useQueryClient();
  const [confirm, setConfirm] = useState(false);
  const q = useQuery({ queryKey: ['handover', id], queryFn: () => fe.handover(id) });
  const ack = useMutation({
    mutationFn: () => fe.acknowledgeHandover(id, q.data!.version),
    onSuccess: (h) => { setConfirm(false); qc.setQueryData(['handover', id], h); qc.invalidateQueries({ queryKey: ['handovers'] }); },
    onError: () => setConfirm(false),
  });
  const h = q.data;
  const own = !!h && !!user?.subject && h.writtenBy === user.subject;
  return (
    <RequireScreen id="handover">
      <Stack.Screen options={{ title: ft('handover') }} />
      <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching}
        actionBar={h && h.status === 'open' && !own ? <Button title={ft('acknowledge')} icon="checkmark-done-outline" onPress={() => setConfirm(true)} busy={ack.isPending} /> : undefined}>
        <QueryView q={q}>{(x) => (
          <>
            <Section title={patientLabel(x.patientName, x.clinicNumber)} right={<Badge text={x.status === 'open' ? ft('open') : ft('acknowledged')} tone={x.status === 'open' ? 'warning' : 'success'} />}>
              <KeyValue k={ft('writtenBy')} v={`${x.writtenBy} · ${formatDateTime(x.writtenAt, lang)}`} last={!x.acknowledgedAt} />
              {x.acknowledgedAt ? <KeyValue k={ft('acknowledgedBy')} v={`${x.acknowledgedBy ?? ''} · ${formatDateTime(x.acknowledgedAt, lang)}`} last /> : null}
            </Section>
            <Section title={`S · ${ft('sbarS')}`}><T>{x.situation}</T></Section>
            <Section title={`B · ${ft('sbarB')}`}><T>{x.background}</T></Section>
            <Section title={`A · ${ft('sbarA')}`}><T>{x.assessment}</T></Section>
            <Section title={`R · ${ft('sbarR')}`}><T>{x.recommendation}</T></Section>
            {own && x.status === 'open' ? <T variant="small" muted>{ft('ownHandover')}</T> : null}
            {ack.error ? <ProblemView error={ack.error} onRetry={() => q.refetch()} /> : null}
          </>
        )}</QueryView>
        <ConfirmSheet visible={confirm} title={ft('acknowledge')} message={ft('acknowledgeConfirm')} confirmLabel={ft('acknowledge')} busy={ack.isPending}
          onConfirm={() => ack.mutate()} onCancel={() => setConfirm(false)} />
      </Screen>
    </RequireScreen>
  );
}
