import { Linking, Platform } from 'react-native';
import { router } from 'expo-router';
import { Button } from '../src/ui/components';
import { currentAppVersion, useAppConfig } from '../src/shell/hooks';
import { useST } from '../src/shell/strings';
import { StatusPage } from '../src/shell/ui';

/** Force-update: this build is older than the server's minimum supported version. */
export default function Update() {
  const { t } = useST();
  const { config, state, query } = useAppConfig();
  const store = Platform.OS === 'ios' ? config?.storeUrlIos : config?.storeUrlAndroid;
  const required = state === 'updateRequired';
  return (
    <StatusPage icon="arrow-up-circle-outline" title={required ? t('updateRequiredTitle') : t('updateAvailable', { v: config?.latestVersion ?? '' })}
      body={t('updateRequiredBody', { current: currentAppVersion(), min: config?.minVersion || config?.latestVersion || '' })}>
      {store ? <Button title={t('openStore')} onPress={() => { Linking.openURL(store).catch(() => undefined); }} /> : null}
      <Button kind="secondary" title={t('tryAgain')} busy={query.isFetching} onPress={() => { query.refetch(); if (!required) router.replace('/'); }} />
    </StatusPage>
  );
}
