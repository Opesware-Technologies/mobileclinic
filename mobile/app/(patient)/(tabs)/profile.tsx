import { router } from 'expo-router';
import { View } from 'react-native';
import { useI18n } from '../../../src/i18n';
import { Card, Row, Screen } from '../../../src/ui/components';
import { PortalPatientPicker } from '../../../src/ui/portal';
import { space } from '../../../src/ui/theme';

export default function Profile() {
  const { t } = useI18n();
  return (
    <Screen footer>
      <View style={{ height: space.xl }} />
      <PortalPatientPicker>{(p) => (
        <Card title={p.fullName}>
          <Row title={t('clinicNumber')} subtitle={p.clinicNumber} />
          <Row title={t('age')} subtitle={String(p.ageYears)} />
          <Row title={t('gender')} subtitle={p.gender} />
          <Row title={t('language')} subtitle={p.preferredLanguage ?? '—'} />
        </Card>
      )}</PortalPatientPicker>
      <Card>
        <Row title={t('settings')} onPress={() => router.push('/settings')} />
        <Row title={t('about')} onPress={() => router.push('/about')} />
      </Card>
    </Screen>
  );
}
