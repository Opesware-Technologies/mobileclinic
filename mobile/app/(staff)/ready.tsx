import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { useApp } from '../../src/AppProvider';
import { canOpen } from '../../src/auth/roles';
import { isConsultPoint, pointName, refetchAll } from '../../src/flow/logic';
import { useFt } from '../../src/flow/strings';
import { ReadyListView, useFocused, useReady } from '../../src/flow/ui';
import { Avatar, Badge, Row, Screen, Section, Segmented, T } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';

/** Doctor: triaged patients waiting for consultation (acuity, then longest wait), critical results pinned above, optional room filter. */
export default function Ready() {
  const { f, lang } = useFt();
  const { ep, user } = useApp();
  const roles = user?.roles ?? [];
  const [room, setRoom] = useState<string>('');
  const points = useQuery({ queryKey: ['servicePoints'], queryFn: () => ep.servicePoints(), retry: false, staleTime: 5 * 60_000, enabled: canOpen(roles, 'queue') });
  const lab = useQuery({ queryKey: ['lab', 'open'], queryFn: () => ep.labOrders(), enabled: canOpen(roles, 'labWorklist') });
  const focused = useFocused();
  const ready = useReady(room || null, { focused });
  // the spinner follows the pull itself (not the 30 s background poll) and stops once the work, ticket, point and lab queries have settled
  const [pulling, setPulling] = useState(false);
  const onRefresh = () => {
    setPulling(true);
    Promise.all([ready.refetch(), refetchAll([canOpen(roles, 'queue') && points, canOpen(roles, 'labWorklist') && lab])]).finally(() => setPulling(false));
  };
  const critical = lab.data?.items.filter((o) => o.hasCriticalResult).length ?? 0;
  const rooms = (points.data ?? []).filter((p) => p.active !== false && isConsultPoint(p)).slice(0, 3);
  return (
    <RequireScreen id="worklist">
      <Screen onRefresh={onRefresh} refreshing={pulling}>
        {critical ? (
          <Section>
            <Row last priority="critical" leading={<Avatar icon="alert-circle-outline" />} title={f('criticalPinned')} right={<Badge text={String(critical)} tone="danger" />}
              accessibilityLabel={`${f('criticalPinned')}: ${critical}`} onPress={() => router.push('/(staff)/lab')} />
          </Section>
        ) : null}
        <T variant="secondary" muted>{f('readyHint')} {f('autoRefresh')}.</T>
        {rooms.length ? <Segmented label={f('room')} value={room} onChange={setRoom}
          options={[{ value: '', label: f('anyRoom') }, ...rooms.map((p) => ({ value: p.code, label: pointName(p, lang) }))]} /> : null}
        <ReadyListView data={ready} />
      </Screen>
    </RequireScreen>
  );
}
