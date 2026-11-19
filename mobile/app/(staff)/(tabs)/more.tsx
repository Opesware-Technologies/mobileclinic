import { router } from 'expo-router';
import { View } from 'react-native';
import { useApp } from '../../../src/AppProvider';
import { canOpen } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { Card, Row, Screen, T } from '../../../src/ui/components';
import { space } from '../../../src/ui/theme';

export default function More() {
  const { t } = useI18n();
  const { user } = useApp();
  const roles = user?.roles ?? [];
  return (
    <Screen footer>
      <View style={{ height: space.xl }} />
      <T variant="title" accessibilityRole="header">{t('more')}</T>
      <Card>
        {canOpen(roles, 'inbox') ? <Row title={t('inbox')} onPress={() => router.push('/(staff)/inbox')} /> : null}
        <Row title={t('notifications')} onPress={() => router.push('/(staff)/notifications')} />
        {canOpen(roles, 'verifyDocument') ? <Row title={t('verifyDocument')} onPress={() => router.push('/verify')} /> : null}
        <Row title={t('sync')} onPress={() => router.push('/sync')} />
      </Card>
      <Card>
        <Row title={t('settings')} onPress={() => router.push('/settings')} />
        <Row title={t('about')} onPress={() => router.push('/about')} />
      </Card>
    </Screen>
  );
}
