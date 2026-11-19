import { router } from 'expo-router';
import { View } from 'react-native';
import { useApp } from '../../../src/AppProvider';
import { useI18n } from '../../../src/i18n';
import { Card, Row, Screen, T } from '../../../src/ui/components';
import { usePortalPatients } from '../../../src/ui/portal';
import { QueryView, Empty } from '../../../src/ui/components';
import { space } from '../../../src/ui/theme';

export default function PatientHome() {
  const { t } = useI18n();
  const { user } = useApp();
  const q = usePortalPatients();
  return (
    <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching} footer>
      <View style={{ marginTop: space.xl }}>
        <T variant="title" accessibilityRole="header">{t('hello')}, {user?.name}</T>
      </View>
      <Card title={t('myPatients')}>
        <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} /> : <>{d.items.map((p) => (
          <Row key={p.id} title={p.fullName} subtitle={`${t('clinicNumber')}: ${p.clinicNumber} · ${t('age')}: ${p.ageYears}`} onPress={() => router.push('/(patient)/(tabs)/profile')} />
        ))}</>}</QueryView>
      </Card>
      <Card>
        <Row title={t('appointments')} onPress={() => router.push('/(patient)/(tabs)/appointments')} />
        <Row title={`${t('records')} · ${t('results')} · ${t('prescriptions')} · ${t('documents')}`} onPress={() => router.push('/(patient)/(tabs)/records')} />
        <Row title={t('bills')} onPress={() => router.push('/(patient)/(tabs)/bills')} />
        <Row title={t('verifyDocument')} onPress={() => router.push('/verify')} />
      </Card>
    </Screen>
  );
}
