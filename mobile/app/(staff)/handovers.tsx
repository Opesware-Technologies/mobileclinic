import { useQuery } from '@tanstack/react-query';
import { router, Stack } from 'expo-router';
import { useState } from 'react';
import { useApp } from '../../src/AppProvider';
import { useI18n } from '../../src/i18n';
import { Avatar, Badge, Button, Empty, QueryView, Row, Screen, Section, Segmented } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';
import { flowEndpoints } from '../../src/flows/api';
import { formatDateTime, patientLabel } from '../../src/flows/display';
import { useFt } from '../../src/flows/strings';

/** C-16: the ward / facility handover list (SBAR), open first; each row shows the patient by name + clinic number and opens the handover. */
export default function Handovers() {
  const { lang } = useI18n();
  const ft = useFt();
  const { api, facilityId } = useApp();
  const fe = flowEndpoints(api);
  const [status, setStatus] = useState<'open' | 'acknowledged'>('open');
  const q = useQuery({ queryKey: ['handovers', facilityId, status], queryFn: () => fe.handovers({ facilityId, status }) });
  return (
    <RequireScreen id="handover">
      <Stack.Screen options={{ title: ft('handovers') }} />
      <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching} actionBar={<Button title={ft('newHandover')} icon="create-outline" onPress={() => router.push('/(staff)/handover/new')} />}>
        <Segmented label={ft('status')} value={status} onChange={setStatus} options={[{ value: 'open', label: ft('open') }, { value: 'acknowledged', label: ft('acknowledged') }]} />
        <Section title={ft('handovers')}>
          <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={ft('noHandovers')} icon="swap-horizontal-outline" /> : <>{d.items.map((h, i) => (
            <Row key={h.id} last={i === d.items.length - 1} leading={<Avatar name={h.patientName} />} title={patientLabel(h.patientName, h.clinicNumber)}
              subtitle={`${h.situation.split('\n')[0]} · ${formatDateTime(h.writtenAt, lang)}`}
              right={<Badge text={h.status === 'open' ? ft('open') : ft('acknowledged')} tone={h.status === 'open' ? 'warning' : 'success'} />}
              onPress={() => router.push(`/(staff)/handover/${h.id}`)} />
          ))}</>}</QueryView>
        </Section>
      </Screen>
    </RequireScreen>
  );
}
