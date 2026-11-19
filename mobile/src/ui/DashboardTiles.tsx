import type { Href } from 'expo-router';
import type { DashboardTile } from '../api/endpoints';
import { useI18n, type StringKey } from '../i18n';
import { Stat } from './components';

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

/** A tile of GET /outpatient-clinical/practitioner-dashboard; not_configured / not_available show "—" with the server's note. */
export function TileStat({ tile, onPress }: { tile: DashboardTile; onPress?: () => void }) {
  const { t } = useI18n();
  const label = t(`tile_${tile.key}` as StringKey) ?? tile.key.replace(/_/g, ' ');
  if (tile.status !== 'ok') {
    return <Stat label={label} value="—" tone="neutral" icon="remove-circle-outline" okText={tile.status === 'not_configured' ? t('notConfigured') : t('notAvailableShort')} />;
  }
  const n = tile.count ?? 0;
  const attention = ATTENTION.has(tile.key) && n > 0;
  return <Stat label={label} value={String(n)} tone={attention ? (tile.key === 'critical_results_unacknowledged' || tile.key === 'lab_orders_stat_open' ? 'danger' : 'warning') : 'neutral'}
    chip={attention ? t(tile.key === 'emar_doses_overdue' ? 'overdue' : tile.key === 'critical_results_unacknowledged' || tile.key === 'lab_orders_stat_open' ? 'critical' : 'urgent') : undefined} onPress={onPress} />;
}
