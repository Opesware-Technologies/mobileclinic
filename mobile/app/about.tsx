import * as Application from 'expo-application';
import Constants from 'expo-constants';
import { router } from 'expo-router';
import { View } from 'react-native';
import { useST } from '../src/shell/strings';
import { API_BASE_URL, DEVELOPED_BY, KEYCLOAK_ISSUER } from '../src/config';
import { useI18n } from '../src/i18n';
import { notifText } from '../src/notifications/strings';
import { BrandMark } from '../src/auth/native/ui';
import { useRT } from '../src/release/strings';
import { runningUpdateInfo, useUpdates } from '../src/release/updates';
import { Button, Card, KeyValue, Row, Screen, T } from '../src/ui/components';
import { colors, space } from '../src/ui/theme';

export default function About() {
  const { t, lang } = useI18n();
  const st = useST().t;
  const rt = useRT().t;
  const u = useUpdates();
  const info = runningUpdateInfo();
  const version = Constants.expoConfig?.version ?? Application.nativeApplicationVersion ?? '1.0.0';
  const status = u.phase === 'checking' ? rt('checking') : u.phase === 'downloading' ? rt('downloading')
    : u.lastResult === 'upToDate' ? rt('upToDate') : u.lastResult === 'error' ? rt('updateFailed') : u.lastResult === 'ready' ? rt('updateReady') : null;
  return (
    <Screen>
      <View style={{ alignItems: 'center', marginVertical: space.xl, gap: space.s }}>
        <BrandMark width={72} />
        <T variant="title" style={{ color: colors.navy, marginTop: space.s }}>Medicabria</T>
        <T muted>{DEVELOPED_BY}</T>
      </View>
      <Card title={rt('updatesSection')}>
        <KeyValue k={rt('versionLabel')} v={version} num />
        <KeyValue k={rt('buildLabel')} v={Application.nativeBuildVersion ?? 'dev'} num />
        <KeyValue k={rt('runtimeLabel')} v={info.runtimeVersion ? shortId(info.runtimeVersion) : rt('notAvailable')} num />
        <KeyValue k={rt('channelLabel')} v={info.channel ?? rt('notAvailable')} />
        <KeyValue k={rt('updateIdLabel')} v={info.updateId ? shortId(info.updateId) : rt('embedded')} num last />
        <View style={{ marginTop: space.l, gap: space.s }}>
          {status ? <T variant="secondary" muted accessibilityLiveRegion="polite">{status}</T> : null}
          {!u.enabled ? <T variant="secondary" muted>{rt('updatesDisabled')}</T> : null}
          {u.phase === 'ready'
            ? <Button title={rt('restartNow')} disabled={u.block !== null} onPress={() => { u.restart(); }} />
            : <Button kind="secondary" icon="refresh-outline" title={rt('checkForUpdates')} disabled={!u.enabled} busy={u.phase === 'checking' || u.phase === 'downloading'} onPress={() => { u.check(true); }} />}
          {u.phase === 'ready' && u.block === 'syncing' ? <T variant="secondary" muted>{rt('waitingForSync')}</T> : null}
        </View>
      </Card>
      <Card>
        <Row title={rt('whatsNew')} onPress={() => router.push('/whats-new?all=1')} />
        <Row title={t('server')} subtitle={API_BASE_URL} />
        <Row title={notifText(lang, 'identityServer')} subtitle={KEYCLOAK_ISSUER} />
        <Row title={st('licences')} onPress={() => router.push('/help/licences')} />
        <Row last title={st('help')} onPress={() => router.push('/help')} />
      </Card>
    </Screen>
  );
}

/** Long ids (fingerprint hashes, update UUIDs) shortened for display; screen readers get the same short form. */
const shortId = (s: string) => (s.length > 14 ? `${s.slice(0, 8)}…${s.slice(-4)}` : s);
