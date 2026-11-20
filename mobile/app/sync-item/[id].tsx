import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { View } from 'react-native';
import { useApp, useQueueState } from '../../src/AppProvider';
import { newIdempotencyKey } from '../../src/api/client';
import { isConflict } from '../../src/offline/queue';
import { ResolveSheet } from '../../src/offline/ResolveSheet';
import { useI18n } from '../../src/i18n';
import { Badge, Button, Empty, KeyValue, Screen, Section, T } from '../../src/ui/components';
import { colors, space } from '../../src/ui/theme';
import { flowLabel, useFt } from '../../src/flows/strings';
import { formatDateTime } from '../../src/flows/display';

/** D-15: one queued offline change: what it is, when it was queued, attempts and the server's answer; retry a failed one or resolve it (C-06: a refused record is never silently discarded; 409/412 conflicts are resolved, not retried). The body (clinical data) is not shown. */
export default function SyncItem() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { t, lang } = useI18n();
  const ft = useFt();
  const { queue, online, syncNow } = useApp();
  const [resolving, setResolving] = useState(false);
  const i = useQueueState().find((x) => x.id === id);
  if (!i) return <Screen><Stack.Screen options={{ title: ft('syncItem') }} /><Empty text={ft('notFound')} icon="checkmark-done-outline" /></Screen>;
  const failed = i.status === 'failed';
  return (
    <Screen actionBar={failed ? (
      <>
        {i.kind !== 'emar_offline_review' ? <Button kind="danger" title={t('resolve')} onPress={() => setResolving(true)} style={{ flexGrow: 0 }} /> : null}
        {!isConflict(i) ? <Button title={t('retry')} onPress={() => queue.retry(i.id)} /> : <Button title={t('openEmar')} onPress={() => router.push('/(staff)/emar')} />}
      </>
    ) : undefined}>
      <Stack.Screen options={{ title: ft('syncItem') }} />
      <Section title={i.label} right={<Badge text={failed ? t('syncFailed') : t('syncPending')} tone={failed ? 'danger' : 'warning'} />}>
        <KeyValue k={ft('kind')} v={flowLabel(lang, 'kind_', i.kind)} />
        <KeyValue k={ft('queuedAt')} v={formatDateTime(new Date(i.createdAt).toISOString(), lang)} />
        <KeyValue k={ft('attempts')} v={String(i.attempts)} num last={!i.error} />
        {i.error ? <KeyValue k={ft('lastError')} v={`${i.errorStatus ? `HTTP ${i.errorStatus}: ` : ''}${i.error}`} last /> : null}
      </Section>
      {failed ? <View style={{ paddingHorizontal: space.xs }}><T variant="small" style={{ color: colors.danger }}>{isConflict(i) ? t('syncConflictMessage') : t('syncFailed')}</T></View> : null}
      <ResolveSheet visible={resolving} label={i.label} onCancel={() => setResolving(false)}
        onConfirm={async (r, note) => { await queue.resolve(i.id, r, note, newIdempotencyKey()); setResolving(false); if (online) syncNow(); router.back(); }} />
    </Screen>
  );
}
