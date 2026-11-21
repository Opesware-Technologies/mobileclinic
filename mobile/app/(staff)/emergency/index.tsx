import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { View } from 'react-native';
import { useApp } from '../../../src/AppProvider';
import { canOpen } from '../../../src/auth/roles';
import { isFeatureOff, raisableCodes } from '../../../src/emergency/logic';
import { useEm } from '../../../src/emergency/strings';
import { BroadcastCard, useAckBroadcast, useActiveBroadcasts } from '../../../src/emergency/ui';
import { facilityLabel } from '../../../src/shell/api';
import { useFacilityNames } from '../../../src/shell/hooks';
import { Button, Empty, NotAvailable, ProblemView, Screen, Skeleton } from '../../../src/ui/components';
import { space } from '../../../src/ui/theme';

/** Active emergency broadcasts with Acknowledge and acknowledgement status; "Raise emergency code" for the codes' trigger roles. */
export default function EmergencyCodes() {
  const { e } = useEm();
  const { ep, user } = useApp();
  const roles = user?.roles ?? [];
  const names = useFacilityNames();
  const { q, off, items } = useActiveBroadcasts();
  const ack = useAckBroadcast();
  const codes = useQuery({ queryKey: ['emergencyCodes'], queryFn: ep.emergencyCodes, enabled: canOpen(roles, 'emergencyCodes'), retry: false });
  const canRaise = !isFeatureOff(codes.error) && raisableCodes(codes.data?.items, roles).length > 0;

  if (off) return <Screen><NotAvailable what={e('title')} /></Screen>;
  return (
    <Screen title={e('active')} onRefresh={() => { q.refetch(); codes.refetch(); }} refreshing={false}
      actionBar={canRaise ? <Button kind="danger" icon="megaphone-outline" title={e('raise')} onPress={() => router.push('/(staff)/emergency/raise' as never)} /> : undefined}>
      {q.isPending && q.fetchStatus !== 'idle' ? <Skeleton rows={2} />
        : q.error ? <ProblemView error={q.error} onRetry={() => q.refetch()} />
          : items.length ? (
            <View style={{ gap: space.m }}>
              {items.map((b) => (
                <BroadcastCard key={b.id} b={b} showResponse facilityName={facilityLabel(b.facilityId, names.data, '')}
                  acking={ack.isPending && ack.variables === b.id} onAck={() => ack.mutate(b.id)} />
              ))}
            </View>
          ) : <Empty text={e('noneActive')} icon="shield-checkmark-outline" />}
    </Screen>
  );
}
