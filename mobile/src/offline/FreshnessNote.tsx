import Ionicons from '@expo/vector-icons/Ionicons';
import { onlineManager } from '@tanstack/react-query';
import { useEffect, useState, useSyncExternalStore } from 'react';
import { View } from 'react-native';
import { useI18n } from '../i18n';
import { T } from '../ui/components';
import { colors, radius, space } from '../ui/theme';
import { freshness } from './freshness';

const subscribeOnline = (fn: () => void) => onlineManager.subscribe(fn);
const isOnline = () => onlineManager.isOnline();

/** "Updated hh:mm" under a list header; a warning banner when offline or older than the stale threshold (C-17). */
export function FreshnessNote({ updatedAt }: { updatedAt: number }) {
  const { t } = useI18n();
  const online = useSyncExternalStore(subscribeOnline, isOnline, isOnline);
  const [nowMs, setNow] = useState(() => Date.now());
  useEffect(() => { const h = setInterval(() => setNow(Date.now()), 30_000); return () => clearInterval(h); }, []);
  const f = freshness(updatedAt, nowMs, online);
  if (!f) return null;
  const text = `${t('updatedAt')} ${f.label}`;
  if (!f.stale) return <T variant="small" muted accessibilityLabel={text} style={{ marginBottom: space.s }}>{text}</T>;
  const why = f.reason === 'offline' ? t('staleOffline') : `${t('staleOld')} (${f.ageMinutes} min)`;
  return (
    <View accessibilityRole="alert" style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, borderWidth: 1, borderRadius: radius.m, padding: space.m, marginBottom: space.s,
      backgroundColor: colors.warningBg, borderColor: colors.warning }}>
      <Ionicons name="time-outline" size={16} color={colors.warning} />
      <T variant="small" style={{ color: colors.warning, flex: 1 }}>{text} · {why}</T>
    </View>
  );
}
