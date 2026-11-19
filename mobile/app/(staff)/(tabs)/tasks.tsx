import { router } from 'expo-router';
import { View } from 'react-native';
import { useApp } from '../../../src/AppProvider';
import { canOpen, workQueuesFor } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { Card, Row, Screen, T } from '../../../src/ui/components';
import { SyncBanner } from '../../../src/ui/SyncBanner';
import { space } from '../../../src/ui/theme';

export default function Tasks() {
  const { t } = useI18n();
  const { user } = useApp();
  const roles = user?.roles ?? [];
  return (
    <Screen>
      <View style={{ height: space.xl }} />
      <T variant="title" accessibilityRole="header">{t('tasks')}</T>
      <SyncBanner />
      <Card>
        {canOpen(roles, 'emar') ? <Row title={t('emar')} subtitle={t('emarDue')} onPress={() => router.push('/(staff)/emar')} /> : null}
        {canOpen(roles, 'labWorklist') ? <Row title={t('lab')} onPress={() => router.push('/(staff)/lab')} /> : null}
        {canOpen(roles, 'pharmacyQueue') ? <Row title={t('pharmacy')} onPress={() => router.push('/(staff)/pharmacy')} /> : null}
        {workQueuesFor(roles).filter((q) => q !== 'pharmacy').map((q) => (
          <Row key={q} title={`${t('worklist')} · ${q}`} onPress={() => router.push(`/(staff)/worklist/${q}`)} />
        ))}
      </Card>
    </Screen>
  );
}
