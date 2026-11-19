import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Alert, Platform, Switch, View } from 'react-native';
import { useApp, useQueueState } from '../src/AppProvider';
import { useI18n } from '../src/i18n';
import { Button, Card, Row, Screen, Section, Segmented, T } from '../src/ui/components';
import { colors, space } from '../src/ui/theme';
import { useSyncExternalStore } from 'react';

const LOCK_OPTIONS = [1, 2, 5, 10, 15];

export default function Settings() {
  const { t } = useI18n();
  const { session, signOut, ep, user, facilityId, setFacilityId } = useApp();
  const prefs = useSyncExternalStore(session.subscribe, session.getPrefs, session.getPrefs);
  const queue = useQueueState();
  const [bioMsg, setBioMsg] = useState<string | null>(null);
  const me = useQuery({ queryKey: ['me'], queryFn: ep.me });
  const facilities = me.data?.facilityIds ?? user?.facilityIds ?? [];

  async function toggleBio(v: boolean) {
    setBioMsg(null);
    const ok = await session.setBiometric(v);
    if (!ok && v) setBioMsg(t('biometricUnavailable'));
  }
  function confirmSignOut() {
    if (queue.length === 0) { signOut(); return; }
    if (Platform.OS === 'web') { signOut(); return; }
    Alert.alert(t('signOut'), t('signOutPending'), [{ text: t('cancel'), style: 'cancel' }, { text: t('signOut'), style: 'destructive', onPress: () => signOut() }]);
  }

  return (
    <Screen footer>
      <Card title={t('language')}>
        <Segmented label={t('language')} value={prefs.language ?? 'en'} onChange={(l) => session.setLanguage(l)} options={[{ value: 'en', label: 'English' }, { value: 'fr', label: 'Français' }]} />
      </Card>
      <Card title={t('biometric')}>
        <View style={{ flexDirection: 'row', alignItems: 'center', minHeight: 44 }}>
          <T style={{ flex: 1 }}>{t('unlockBiometric')}</T>
          <Switch value={prefs.biometricEnabled} onValueChange={toggleBio} accessibilityLabel={t('biometric')} trackColor={{ true: colors.teal }} />
        </View>
        <T variant="small" muted>{t('biometricHint')}</T>
        {bioMsg ? <T variant="small" style={{ color: colors.danger, marginTop: space.s }}>{bioMsg}</T> : null}
      </Card>
      <Card title={t('autoLock')}>
        <Segmented label={t('autoLock')} value={String(prefs.autoLockMinutes)} onChange={(v) => session.setAutoLockMinutes(Number(v))}
          options={LOCK_OPTIONS.map((m) => ({ value: String(m), label: `${m} ${t('minutes')}` }))} />
      </Card>
      {facilities.length > 1 || facilities.includes('*') ? (
        <Section title={t('facility')}>
          <Row title={t('allFacilities')} right={facilityId === null ? <T style={{ color: colors.tealText }}>✓</T> : undefined} onPress={() => setFacilityId(null)} />
          {facilities.filter((f) => f !== '*').map((f) => (
            <Row key={f} title={f} right={facilityId === f ? <T style={{ color: colors.tealText }}>✓</T> : undefined} onPress={() => setFacilityId(f)} />
          ))}
        </Section>
      ) : null}
      <View style={{ gap: space.s }}>
        <Button kind="secondary" icon="swap-horizontal-outline" title={t('switchUser')} onPress={confirmSignOut} accessibilityHint={t('switchUserHint')} />
        <T variant="small" muted>{t('switchUserHint')}</T>
        <Button kind="danger" icon="log-out-outline" title={t('signOut')} onPress={confirmSignOut} />
      </View>
    </Screen>
  );
}
