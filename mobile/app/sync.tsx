import { useApp, useQueueState } from '../src/AppProvider';
import { useI18n } from '../src/i18n';
import { Badge, Button, Card, Empty, Row, Screen, T } from '../src/ui/components';
import { colors, space } from '../src/ui/theme';
import { View } from 'react-native';
import { router } from 'expo-router';

export default function Sync() {
  const { t } = useI18n();
  const { queue, online, syncNow } = useApp();
  const items = useQueueState();
  return (
    <Screen>
      <Card title={t('sync')} right={<Badge text={online ? t('online') : t('offline')} tone={online ? 'success' : 'warning'} />}>
        {items.length === 0 ? <Empty text={t('syncAllSent')} /> : items.map((i) => (
          <View key={i.id} style={{ paddingBottom: space.s }}>
            <Row title={i.label} subtitle={new Date(i.createdAt).toLocaleString()} onPress={() => router.push(`/sync-item/${i.id}`)}
              right={<Badge text={i.status === 'failed' ? t('syncFailed') : t('syncPending')} tone={i.status === 'failed' ? 'danger' : 'warning'} />} />
            {i.error ? <T variant="small" style={{ color: colors.danger }}>{i.errorStatus ? `HTTP ${i.errorStatus}: ` : ''}{i.error}</T> : null}
            {i.status === 'failed' ? (
              <View style={{ flexDirection: 'row', gap: space.s, marginTop: space.s }}>
                <Button kind="secondary" title={t('retry')} onPress={() => queue.retry(i.id)} />
                <Button kind="danger" title={t('discard')} onPress={() => queue.discard(i.id)} />
              </View>
            ) : null}
          </View>
        ))}
        {items.some((i) => i.status === 'pending') ? <Button title={t('syncNow')} onPress={syncNow} disabled={!online} style={{ marginTop: space.m }} /> : null}
      </Card>
    </Screen>
  );
}
