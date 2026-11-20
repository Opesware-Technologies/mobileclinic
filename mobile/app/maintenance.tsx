import { router } from 'expo-router';
import { Button } from '../src/ui/components';
import { useAppConfig } from '../src/shell/hooks';
import { useST } from '../src/shell/strings';
import { StatusPage } from '../src/shell/ui';

/** Shown while the server reports maintenance (GET /platform/app-config/mobile). The root gate leaves this screen once maintenance ends. */
export default function Maintenance() {
  const { t, lang } = useST();
  const { config, query } = useAppConfig();
  const custom = config?.maintenanceMessage?.[lang]?.trim();
  return (
    <StatusPage icon="construct-outline" title={t('maintenanceTitle')} body={custom || t('maintenanceBody')}>
      <Button title={t('tryAgain')} busy={query.isFetching} onPress={() => query.refetch()} />
      <Button kind="secondary" icon="help-circle-outline" title={t('help')} onPress={() => router.push('/help')} />
    </StatusPage>
  );
}
