import { useQuery } from '@tanstack/react-query';
import { useState , useSyncExternalStore } from 'react';
import { Alert, Platform, Switch, View } from 'react-native';
import { useApp, useQueueState } from '../src/AppProvider';
import { DisplaySettings } from '../src/ui/DisplaySettings';
import { useI18n } from '../src/i18n';
import { Button, Card, Row, Screen, Section, Segmented, T } from '../src/ui/components';
import { colors, space } from '../src/ui/theme';
import { router } from 'expo-router';
import { facilityLabel } from '../src/shell/api';
import { useFacilityNames } from '../src/shell/hooks';
import { dndText } from '../src/emergency/dnd';

const LOCK_OPTIONS = [1, 2, 5, 10, 15];

export default function Settings() {
  const { t, lang } = useI18n();
  const { session, signOut, ep, user, facilityId } = useApp();
  const names = useFacilityNames(user?.roles.includes('patient') !== true);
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
      <DisplaySettings />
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
      {user && !user.roles.includes('patient') ? (
        <Section>
          <Row last title={dndText(lang, 'row')} onPress={() => router.push('/dnd-access' as never)} />
        </Section>
      ) : null}
      {facilities.length > 1 || facilities.includes('*') ? (
        <Section title={t('facility')}>
          <Row last title={facilityLabel(facilityId, names.data, t('allFacilities'))} onPress={() => router.push('/facility')} />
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
