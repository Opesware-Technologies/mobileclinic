import type { Href } from 'expo-router';
import type { DashboardTile } from '../api/endpoints';
import { useI18n, type StringKey } from '../i18n';
import Ionicons from '@expo/vector-icons/Ionicons';
import { View } from 'react-native';
import { Stat, T } from './components';
import { colors, space } from './theme';

/** Where tapping a server dashboard tile goes. */
export function tileRoute(key: string): Href | null {
  if (key === 'queue_waiting' || key === 'worklist_triage_open') return '/(staff)/queue';
  if (key.startsWith('emar_')) return '/(staff)/emar';
  if (key.startsWith('lab_orders_') || key === 'critical_results_unacknowledged') return '/(staff)/lab';
  if (key === 'worklist_lab_open') return '/(staff)/worklist/lab';
  if (key.startsWith('worklist_pharmacy')) return '/(staff)/pharmacy';
  if (key === 'worklist_doctor_open') return '/(staff)/worklist/doctor';
  if (key === 'inbox_unsigned_mine') return '/(staff)/(tabs)/inbox';
  return null;
}

const ATTENTION = new Set(['emar_doses_overdue', 'critical_results_unacknowledged', 'worklist_pharmacy_urgent', 'lab_orders_stat_open']);

const tileLabel = (t: (k: StringKey) => string, key: string) => t(`tile_${key}` as StringKey) ?? key.replace(/_/g, ' ');

/** A tile of GET /outpatient-clinical/practitioner-dashboard. Tiles the server cannot fill (not_configured / not_available) are NOT drawn
 *  as full-size KPI tiles (D-04): they are summarised in one muted line by <UnavailableTiles>. */
export function TileStat({ tile, onPress }: { tile: DashboardTile; onPress?: () => void }) {
  const { t } = useI18n();
  const label = tileLabel(t, tile.key);
  if (tile.status !== 'ok') return null;
  const n = tile.count ?? 0;
  const attention = ATTENTION.has(tile.key) && n > 0;
  return <Stat label={label} value={String(n)} tone={attention ? (tile.key === 'critical_results_unacknowledged' || tile.key === 'lab_orders_stat_open' ? 'danger' : 'warning') : 'neutral'}
    chip={attention ? t(tile.key === 'emar_doses_overdue' ? 'overdue' : tile.key === 'critical_results_unacknowledged' || tile.key === 'lab_orders_stat_open' ? 'critical' : 'urgent') : undefined} onPress={onPress} />;
}

/** One muted line naming the tiles this server does not offer; renders nothing when every tile is available. */
export function UnavailableTiles({ tiles }: { tiles: DashboardTile[] }) {
  const { t } = useI18n();
  const off = tiles.filter((x) => x.status !== 'ok');
  if (!off.length) return null;
  const text = `${t('tilesUnavailable')}: ${off.map((x) => tileLabel(t, x.key)).join(', ')}`;
  return (
    <View style={{ flexDirection: 'row', gap: space.s, alignItems: 'flex-start', paddingHorizontal: space.xs }} accessible accessibilityLabel={text}>
      <Ionicons name="remove-circle-outline" size={16} color={colors.textMuted} style={{ marginTop: 1 }} />
      <T variant="small" muted style={{ flex: 1 }}>{text}</T>
    </View>
  );
}
