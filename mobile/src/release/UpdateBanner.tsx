/** Non-blocking "Update ready — Restart to update" card above the tab bar, with the update's release notes. */
import Ionicons from '@expo/vector-icons/Ionicons';
import { usePathname } from 'expo-router';
import { StyleSheet, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { isChatRoute } from '../messaging/chatLayout';
import { Button, T } from '../ui/components';
import { colors, radius, shadow, space } from '../ui/theme';
import { useRT } from './strings';
import { useUpdates } from './updates';

export function UpdateBanner() {
  const u = useUpdates();
  const { t, lang } = useRT();
  const insets = useSafeAreaInsets();
  const path = usePathname();
  // never float over a chat composer (it sits exactly where the composer is); the banner shows again on any other screen
  if (!u.bannerVisible || isChatRoute(path)) return null;
  const notes = (u.pending ? (lang === 'fr' && u.pending.fr.length ? u.pending.fr : u.pending.en) : []).slice(0, 3);
  const syncing = u.block === 'syncing';
  return (
    <View pointerEvents="box-none" style={[s.wrap, { bottom: insets.bottom + 64 }]}>
      <View style={s.card} accessibilityRole="alert" accessibilityLiveRegion="polite" testID="update-banner">
        <View style={s.head}>
          <Ionicons name="arrow-down-circle-outline" size={24} color={colors.teal} />
          <View style={{ flex: 1 }}>
            <T variant="heading">{u.pending?.version ? `${t('updateReady')} · ${u.pending.version}` : t('updateReady')}</T>
            <T variant="secondary" muted>{syncing ? t('waitingForSync') : t('updateReadyBody')}</T>
          </View>
        </View>
        {notes.length ? (
          <View style={{ gap: space.xs, marginTop: space.s }} accessibilityLabel={`${t('releaseNotes')}: ${notes.join('. ')}`}>
            {notes.map((n) => (
              <View key={n} style={{ flexDirection: 'row', gap: space.s }}>
                <T variant="secondary" muted>•</T>
                <T variant="secondary" style={{ flex: 1 }} numberOfLines={2}>{n}</T>
              </View>
            ))}
          </View>
        ) : null}
        <View style={s.actions}>
          <Button kind="tertiary" compact title={t('later')} onPress={u.snooze} />
          <Button compact title={t('restartNow')} disabled={u.block !== null} onPress={() => { u.restart(); }} haptic />
        </View>
      </View>
    </View>
  );
}

const s = StyleSheet.create({
  wrap: { position: 'absolute', left: 0, right: 0, alignItems: 'center', paddingHorizontal: space.l },
  card: { width: '100%', maxWidth: 520, backgroundColor: colors.surface, borderRadius: radius.card, padding: space.l, borderWidth: StyleSheet.hairlineWidth, borderColor: colors.hairline, ...shadow.elevated },
  head: { flexDirection: 'row', gap: space.m, alignItems: 'flex-start' },
  actions: { flexDirection: 'row', justifyContent: 'flex-end', gap: space.s, marginTop: space.m },
});
