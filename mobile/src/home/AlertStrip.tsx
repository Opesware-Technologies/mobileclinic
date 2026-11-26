/** Pinned Emergency / Urgent alert strip at the top of the staff home: Acknowledge (marks the notification read) or Open the record. */
import Ionicons from '@expo/vector-icons/Ionicons';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { View } from 'react-native';
import { useApp } from '../AppProvider';
import { useI18n } from '../i18n';
import { Button, T } from '../ui/components';
import { messageTitle, routeFor } from '../ui/notifications';
import { colors, radius, space } from '../ui/theme';
import { alertRoute, type ServerAlert } from './plan';
import { homeEn, useHt, type HomeKey } from './strings';

export function AlertStrip({ alerts }: { alerts: ServerAlert[] }) {
  const { t } = useI18n();
  const { h } = useHt();
  const { ep } = useApp();
  const qc = useQueryClient();
  const ack = useMutation({
    mutationFn: async (a: ServerAlert): Promise<unknown> => (a.kind === 'emergency_code' && a.refId ? ep.acknowledgeEmergency(a.refId) : ep.markNotificationRead(a.notificationId!, a.version ?? 1)),
    onSettled: () => { qc.invalidateQueries({ queryKey: ['myNotifications'] }); qc.invalidateQueries({ queryKey: ['practitionerDashboard'] }); qc.invalidateQueries({ queryKey: ['emergencyActive'] }); },
  });
  if (!alerts.length) return null;
  return (
    <View accessibilityRole="alert" accessibilityLabel={`${h('alerts')}: ${alerts.length}`} style={{ gap: space.s }} testID="alert-strip">
      {alerts.map((a) => {
        const em = a.severity === 'emergency';
        const fg = em ? colors.danger : colors.warning;
        const kindKey = a.kind ? (`k_${a.kind}` as HomeKey) : null;
        const title = a.title ?? (a.messageKey ? messageTitle(a.messageKey, t) : kindKey && kindKey in homeEn ? h(kindKey) : h(em ? 'emergency' : 'urgent'));
        const to = a.messageKey ? routeFor({ refType: a.refType ?? null, refId: a.refId ?? null, messageKey: a.messageKey }) : alertRoute(a, routeFor);
        const canAck = !!a.notificationId || (a.kind === 'emergency_code' && !!a.refId);
        return (
          <View key={a.id} style={{ backgroundColor: colors.white, borderRadius: radius.card, borderWidth: 2, borderColor: fg, borderLeftWidth: 6, padding: space.m, gap: space.s }}>
            <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, flexWrap: 'wrap' }}>
              <Ionicons name={em ? 'alert-circle' : 'warning'} size={20} color={fg} />
              <T variant="label" style={{ color: fg }}>{h(em ? 'emergency' : 'urgent')}</T>
            </View>
            <T variant="heading">{title}</T>
            <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s }}>
              {canAck ? <Button compact title={h('acknowledge')} haptic busy={ack.isPending && ack.variables?.id === a.id} accessibilityLabel={`${h('acknowledge')}: ${title}`} onPress={() => ack.mutate(a)} /> : null}
              {to ? <Button compact kind="secondary" title={h('open')} accessibilityLabel={`${h('open')}: ${title}`} onPress={() => router.push(to as never)} /> : null}
            </View>
          </View>
        );
      })}
    </View>
  );
}
