import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { View } from 'react-native';
import { useApp } from '../../src/AppProvider';
import { useI18n } from '../../src/i18n';
import { Avatar, Badge, Empty, QueryView, Row, Screen, Section } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';

export default function Lab() {
  const { t } = useI18n();
  const { ep } = useApp();
  const q = useQuery({ queryKey: ['lab', 'open'], queryFn: () => ep.labOrders() });
  return (
    <RequireScreen id="labWorklist">
      <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
        <Section title={t('lab')}>
          <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} /> : <>{d.items.map((o) => (
            <View key={o.id}>
              <Row priority={o.hasCriticalResult ? 'critical' : o.urgency !== 'routine' ? 'urgent' : undefined} leading={<Avatar name={o.patientName} />} title={`${o.testName} · ${o.patientName}`} subtitle={`${o.accessionNumber ?? ''} · ${o.status}${o.urgency !== 'routine' ? ` · ${o.urgency}` : ''}`}
                right={o.hasCriticalResult ? <Badge text={t('critical')} tone="danger" /> : <Badge text={String(o.specimenStatus ?? o.status)} />}
                onPress={() => router.push(`/(staff)/result/${o.id}` as never)} />
            </View>
          ))}</>}</QueryView>
        </Section>
      </Screen>
    </RequireScreen>
  );
}
