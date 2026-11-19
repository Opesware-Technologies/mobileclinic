import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../../src/AppProvider';
import { useI18n } from '../../src/i18n';
import { Avatar, Badge, Empty, KeyValue, QueryView, Row, Screen, Section, T } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';
import { ResultAck } from '../../src/ui/ResultAck';
import { space } from '../../src/ui/theme';

export default function Lab() {
  const { t } = useI18n();
  const { ep } = useApp();
  const q = useQuery({ queryKey: ['lab', 'open'], queryFn: () => ep.labOrders() });
  const [open, setOpen] = useState<string | null>(null);
  return (
    <RequireScreen id="labWorklist">
      <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
        <Section title={t('lab')}>
          <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} /> : <>{d.items.map((o) => (
            <View key={o.id}>
              <Row priority={o.hasCriticalResult ? 'critical' : o.urgency !== 'routine' ? 'urgent' : undefined} leading={<Avatar name={o.patientName} />} title={`${o.testName} · ${o.patientName}`} subtitle={`${o.accessionNumber ?? ''} · ${o.status}${o.urgency !== 'routine' ? ` · ${o.urgency}` : ''}`}
                right={o.hasCriticalResult ? <Badge text={t('critical')} tone="danger" /> : <Badge text={String(o.specimenStatus ?? o.status)} />}
                onPress={() => setOpen(open === o.id ? null : o.id)} />
              {open === o.id ? (
                <View style={{ padding: space.m, gap: space.xs }}>
                  <T variant="label">{t('results')}</T>
                  {Array.isArray(o.results) && o.results.length ? o.results.map((r, i) => (
                    <KeyValue key={i} k={`${r.parameter}${r.referenceRange ? ` (${r.referenceRange})` : ''}`} v={`${r.value}${r.unit ? ` ${r.unit}` : ''}${r.flag && r.flag !== 'normal' ? ` · ${String(r.flag).toUpperCase()}` : ''}`} num last={i === o.results!.length - 1} />
                  )) : <T>{typeof o.results === 'string' ? o.results : '—'}</T>}
                  {o.interpretation ? <T muted>{String(o.interpretation)}</T> : null}
                  <ResultAck order={o} />
                </View>
              ) : null}
            </View>
          ))}</>}</QueryView>
        </Section>
      </Screen>
    </RequireScreen>
  );
}
