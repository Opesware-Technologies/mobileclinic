import { useEffect, useState } from 'react';
import { Image, View } from 'react-native';
import { useApp } from '../src/AppProvider';
import { biometricLabel } from '../src/auth/platform';
import { useI18n } from '../src/i18n';
import { Button, Card, Screen, T } from '../src/ui/components';
import { colors, space } from '../src/ui/theme';

export default function Lock() {
  const { t } = useI18n();
  const { session, signOut } = useApp();
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState<string | null>(null);
  const [kind, setKind] = useState<'face' | 'fingerprint' | 'generic'>('generic');
  const name = session.getPrefs().lastUserName;

  useEffect(() => { biometricLabel().then(setKind); }, []);

  async function unlock() {
    setBusy(true); setMsg(null);
    const r = await session.unlock();
    setBusy(false);
    if (r === 'expired') setMsg(t('sessionExpired'));
  }
  useEffect(() => { const h = setTimeout(unlock, 0); return () => clearTimeout(h); }, []); // eslint-disable-line react-hooks/exhaustive-deps

  return (
    <Screen>
      <View style={{ alignItems: 'center', marginTop: space.xxl * 2, marginBottom: space.xl }}>
        <Image source={require('../assets/icon.png')} style={{ width: 80, height: 80, borderRadius: 18 }} accessibilityLabel="Medicabria" />
        <T variant="title" style={{ marginTop: space.l }}>{t('locked')}</T>
        {name ? <T variant="secondary" muted>{t('signedInAs')} {name}</T> : null}
      </View>
      <Card style={{ maxWidth: 480, width: '100%', alignSelf: 'center', gap: space.m }}>
        {msg ? <T style={{ color: colors.danger }} accessibilityRole="alert">{msg}</T> : null}
        <Button icon={kind === 'face' ? 'scan-outline' : 'finger-print-outline'} title={kind === 'face' ? 'Face ID' : t('unlockBiometric')} onPress={unlock} busy={busy} haptic />
        <Button kind="secondary" title={t('switchUser')} onPress={signOut} accessibilityHint={t('switchUserHint')} />
      </Card>
    </Screen>
  );
}
