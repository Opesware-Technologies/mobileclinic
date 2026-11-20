import { router } from 'expo-router';
import { useState } from 'react';
import { View } from 'react-native';
import { useApp, useQueueState } from '../src/AppProvider';
import { newIdempotencyKey } from '../src/api/client';
import { useI18n } from '../src/i18n';
import type { StringKey } from '../src/i18n/strings';
import { isConflict, type QueuedWrite } from '../src/offline/queue';
import { ResolveSheet } from '../src/offline/ResolveSheet';
import { Badge, Button, Card, Empty, Row, Screen, T } from '../src/ui/components';
import { colors, space } from '../src/ui/theme';
import { formatDate } from '../src/ui/format';


/**
 * Sync status: waiting to send, refused by the server (retry / resolve; 409/412 conflicts get a resolution panel), and the needs-review list of
 * resolved refusals (C-06): nothing is ever silently discarded and a resolved item leaves only after the supervisor report was sent.
 */
export default function Sync() {
  const { t, lang } = useI18n();
  const time = (ms?: number) => (ms ? formatDate(ms, lang, 'dateTime') : '');
  const { queue, online, syncNow } = useApp();
  const items = useQueueState();
  const [resolving, setResolving] = useState<QueuedWrite | null>(null);
  const pending = items.filter((i) => i.status === 'pending' && i.kind !== 'emar_offline_review');
  const reports = items.filter((i) => i.kind === 'emar_offline_review' && i.status !== 'resolved');
  const failed = items.filter((i) => i.status === 'failed' && i.kind !== 'emar_offline_review');
  const review = items.filter((i) => i.status === 'resolved');
  const subtitle = (i: QueuedWrite) => (i.eventAt ? `${t('eventTime')}: ${time(i.eventAt)}` : time(i.createdAt));
  return (
    <Screen>
      <Card title={t('sync')} right={<Badge text={online ? t('online') : t('offline')} tone={online ? 'success' : 'warning'} />}>
        {items.length === 0 ? <Empty text={t('syncAllSent')} /> : null}
        {pending.map((i) => (
          <Row key={i.id} title={i.label} subtitle={subtitle(i)} onPress={() => router.push(`/sync-item/${i.id}`)} right={<Badge text={t('syncPending')} tone="warning" />} />
        ))}
        {pending.length + reports.length > 0 ? <Button title={t('syncNow')} onPress={syncNow} disabled={!online} style={{ marginTop: space.m }} /> : null}
      </Card>

      {failed.length || reports.some((r) => r.status === 'failed') ? (
        <Card title={t('refusedItems')}>
          {[...failed, ...reports.filter((r) => r.status === 'failed')].map((i) => (
            <View key={i.id} style={{ paddingBottom: space.m, gap: space.xs }} testID={`failed-${i.id}`}>
              <Row title={i.label} subtitle={subtitle(i)} onPress={() => router.push(`/sync-item/${i.id}`)} right={<Badge text={t('syncFailed')} tone="danger" />} />
              {isConflict(i) ? (
                <View accessibilityRole="alert" style={{ borderWidth: 1, borderColor: colors.danger, borderRadius: 8, padding: space.m, gap: space.xs }}>
                  <T variant="label" style={{ color: colors.danger }}>{t('syncConflictTitle')}</T>
                  <T variant="small">{t('syncConflictMessage')}</T>
                </View>
              ) : null}
              {i.error ? <T variant="small" style={{ color: colors.danger }}>{i.errorStatus ? `HTTP ${i.errorStatus}: ` : ''}{i.error}</T> : null}
              <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s, marginTop: space.s }}>
                {isConflict(i) && i.kind !== 'triage' ? <Button kind="primary" compact title={t('openEmar')} onPress={() => router.push('/(staff)/emar')} /> : null}
                {!isConflict(i) ? <Button kind="secondary" compact title={t('retry')} onPress={() => queue.retry(i.id)} /> : null}
                {i.kind !== 'emar_offline_review' ? <Button kind="danger" compact title={t('resolve')} onPress={() => setResolving(i)} /> : null}
              </View>
            </View>
          ))}
        </Card>
      ) : null}

      {review.length ? (
        <Card title={t('needsReview')}>
          {review.map((i) => {
            const reportOpen = items.some((r) => r.reviewOf === i.id);
            return (
              <View key={i.id} style={{ paddingBottom: space.m }}>
                <Row title={i.label} subtitle={`${t(`resolution_${i.resolution ?? 'other'}` as StringKey)}${i.resolutionNote ? ` · ${i.resolutionNote}` : ''} · ${time(i.resolvedAt)}`}
                  right={<Badge text={reportOpen ? t('reviewReportPending') : t('reviewReported')} tone={reportOpen ? 'warning' : 'success'} />} />
                {!reportOpen ? <Button kind="secondary" compact title={t('removeFromList')} onPress={() => queue.dismissReviewed(i.id)} style={{ alignSelf: 'flex-start' }} /> : null}
              </View>
            );
          })}
        </Card>
      ) : null}

      <ResolveSheet visible={!!resolving} label={resolving?.label ?? ''} onCancel={() => setResolving(null)}
        onConfirm={async (r, note) => { if (!resolving) return; await queue.resolve(resolving.id, r, note, newIdempotencyKey()); setResolving(null); if (online) syncNow(); }} />
    </Screen>
  );
}
