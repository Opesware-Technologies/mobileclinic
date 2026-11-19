import * as Application from 'expo-application';
import { router } from 'expo-router';
import { Image, View } from 'react-native';
import { useST } from '../src/shell/strings';
import { API_BASE_URL, BRAND_FOOTER, KEYCLOAK_ISSUER } from '../src/config';
import { useI18n } from '../src/i18n';
import { Card, Row, Screen, T } from '../src/ui/components';
import { colors, space } from '../src/ui/theme';

export default function About() {
  const { t } = useI18n();
  const st = useST().t;
  return (
    <Screen>
      <View style={{ alignItems: 'center', marginVertical: space.xl }}>
        <Image source={require('../assets/icon.png')} style={{ width: 72, height: 72, borderRadius: 16 }} accessibilityLabel="Medicabria" />
        <T variant="title" style={{ color: colors.navy, marginTop: space.m }}>Medicabria</T>
        <T muted>{BRAND_FOOTER}</T>
      </View>
      <Card>
        <Row title={t('version')} subtitle={`${Application.nativeApplicationVersion ?? '1.0.0'} (${Application.nativeBuildVersion ?? 'dev'})`} />
        <Row title={t('server')} subtitle={API_BASE_URL} />
        <Row title="Identity" subtitle={KEYCLOAK_ISSUER} />
      </Card>
      <Card>
        <Row title={st('licences')} onPress={() => router.push('/help/licences')} />
        <Row last title={st('help')} onPress={() => router.push('/help')} />
      </Card>
    </Screen>
  );
}
