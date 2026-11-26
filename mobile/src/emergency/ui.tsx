/**
 * Emergency broadcast card: red, full width, with an icon AND the word "EMERGENCY" plus the code name (never colour alone).
 * The icon pulses to draw the eye; the pulse is off under Reduce Motion. Acknowledge is a 44pt button with a spoken label.
 */
import Ionicons from '@expo/vector-icons/Ionicons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { Animated, View } from 'react-native';
import { useApp } from '../AppProvider';
import type { EmergencyBroadcast } from '../api/endpoints';
import { useFacilityNames } from '../shell/hooks';
import { canOpen } from '../auth/roles';
import { Button, T } from '../ui/components';
import { formatTime } from '../ui/format';
import { useReduceMotion } from '../ui/motion';
import { colors, radius, space } from '../ui/theme';
import { activeBroadcastsQuery, broadcastFacilityName, codeLabel, codeResponse, EM_ACTIVE_KEY, isFeatureOff, sortBroadcasts } from './logic';
import { useEm } from './strings';

export { broadcastFacilityName, EM_ACTIVE_KEY };

function Pulse({ children }: { children: React.ReactNode }) {
  const reduce = useReduceMotion();
  const [v] = useState(() => new Animated.Value(1));
  useEffect(() => {
    if (reduce) { v.setValue(1); return; }
    const loop = Animated.loop(Animated.sequence([
      Animated.timing(v, { toValue: 0.35, duration: 600, useNativeDriver: true }),
      Animated.timing(v, { toValue: 1, duration: 600, useNativeDriver: true }),
    ]));
    loop.start();
    return () => loop.stop();
  }, [reduce, v]);
  return <Animated.View testID={reduce ? 'pulse-off' : 'pulse-on'} style={{ opacity: v }}>{children}</Animated.View>;
}

export function BroadcastCard({ b, facilityName, onAck, acking, showResponse }: {
  b: EmergencyBroadcast; facilityName?: string; onAck: () => void; acking?: boolean; showResponse?: boolean;
}) {
  const { e, lang } = useEm();
  const label = codeLabel(b, lang);
  const response = codeResponse(b, lang);
  const ackText = e('ackCount', { n: b.acknowledgements, total: b.recipients });
  return (
    <View accessibilityRole="alert" testID={`broadcast-${b.id}`}
      accessibilityLabel={`${e('emergency')}: ${b.code} ${label}. ${e('location')}: ${b.locationText}. ${b.acknowledgedByMe ? e('acknowledged') : e('notAcknowledged')}. ${ackText}`}
      style={{ width: '100%', backgroundColor: colors.danger, borderRadius: radius.card, padding: space.m, gap: space.s }}>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, flexWrap: 'wrap' }}>
        <Pulse><Ionicons name="alert-circle" size={28} color={colors.white} /></Pulse>
        <T variant="label" style={{ color: colors.white, fontWeight: '800' }}>{e('emergency')}</T>
        <T variant="label" style={{ color: colors.white }}>{b.code}</T>
      </View>
      <T variant="heading" style={{ color: colors.white }}>{label}</T>
      <T style={{ color: colors.white }}>{`${e('location')}: ${b.locationText}${facilityName ? ` · ${facilityName}` : ''}`}</T>
      <T variant="small" style={{ color: colors.white }}>{e('raisedAt', { time: formatTime(b.raisedAt, lang) })}</T>
      {showResponse && response ? <T style={{ color: colors.white }}>{`${e('response')}: ${response}`}</T> : null}
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, flexWrap: 'wrap' }}>
        <Ionicons name={b.acknowledgedByMe ? 'checkmark-circle' : 'ellipse-outline'} size={20} color={colors.white} />
        <T variant="small" style={{ color: colors.white, flexShrink: 1 }}>{`${b.acknowledgedByMe ? e('acknowledged') : e('notAcknowledged')} · ${ackText}`}</T>
      </View>
      {!b.acknowledgedByMe ? (
        <Button kind="secondary" icon="checkmark-outline" title={e('acknowledge')} haptic busy={acking} accessibilityLabel={`${e('acknowledge')}: ${b.code} ${label}`} onPress={onAck} />
      ) : null}
    </View>
  );
}

/** Active broadcasts for the caller (hidden when the feature is off: 404). */
export function useActiveBroadcasts() {
  const { ep, user } = useApp();
  const roles = user?.roles ?? [];
  const q = useQuery({ ...activeBroadcastsQuery(ep), enabled: canOpen(roles, 'emergencyCodes'), retry: false, refetchInterval: 30_000 });
  const off = !canOpen(roles, 'emergencyCodes') || isFeatureOff(q.error);
  return { q, off, items: sortBroadcasts(q.data?.items) };
}

export function useAckBroadcast() {
  const { ep } = useApp();
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => ep.acknowledgeEmergency(id),
    onSettled: () => { qc.invalidateQueries({ queryKey: [EM_ACTIVE_KEY] }); qc.invalidateQueries({ queryKey: ['practitionerDashboard'] }); },
  });
}

/** Home: active emergency codes pinned at the very top (nothing rendered when none or the feature is off). */
export function ActiveEmergencies() {
  const { off, items } = useActiveBroadcasts();
  const ack = useAckBroadcast();
  const names = useFacilityNames();
  const { e } = useEm();
  if (off || !items.length) return null;
  return (
    <View style={{ gap: space.s }} testID="active-emergencies">
      {items.map((b) => <BroadcastCard key={b.id} b={b} facilityName={broadcastFacilityName(b, names.data)} acking={ack.isPending && ack.variables === b.id} onAck={() => ack.mutate(b.id)} />)}
      <Button compact kind="secondary" title={e('open')} onPress={() => router.push('/(staff)/emergency' as never)} />
    </View>
  );
}
