import * as Application from 'expo-application';
import * as Device from 'expo-device';
import { useState } from 'react';
import { Linking, Platform } from 'react-native';
import { Button, Card, Field, KeyValue, Screen, T } from '../../src/ui/components';
import { colors, space } from '../../src/ui/theme';
import { useST } from '../../src/shell/strings';
import { problemReport, SUPPORT_EMAIL, type Diagnostics } from '../../src/shell/support';

/** Report a problem: the user's description (scrubbed of numbers/e-mails/tokens) plus app version and device model, sent through the mail app. */
export default function Report() {
  const { t, lang } = useST();
  const [text, setText] = useState('');
  const [msg, setMsg] = useState<string | null>(null);
  const d: Diagnostics = {
    appVersion: Application.nativeApplicationVersion ?? '1.0.0', build: Application.nativeBuildVersion ?? 'dev', platform: Platform.OS,
    osVersion: String(Device.osVersion ?? Platform.Version ?? ''), device: [Device.manufacturer, Device.modelName].filter(Boolean).join(' ') || 'unknown', locale: lang,
  };
  const ok = text.trim().length >= 10;
  const send = async () => {
    const r = problemReport(text, d, 'Medicabria mobile: problem report');
    try { await Linking.openURL(r.mailto); } catch { setMsg(t('mailUnavailable', { email: SUPPORT_EMAIL })); }
  };
  return (
    <Screen footer actionBar={<Button title={t('openMail')} disabled={!ok} onPress={send} />}>
      <T variant="secondary" muted style={{ marginTop: space.l }}>{t('reportIntro')}</T>
      <Card>
        <Field label={t('whatHappened')} value={text} onChangeText={setText} multiline maxLength={2000} error={ok ? null : t('describeRequired')} style={{ minHeight: 120, textAlignVertical: 'top' }} />
      </Card>
      <Card title={t('diagnostics')}>
        <KeyValue k="App" v={`${d.appVersion} (${d.build})`} />
        <KeyValue k="OS" v={`${d.platform} ${d.osVersion}`} />
        <KeyValue k="Device" v={d.device} last />
      </Card>
      {msg ? <T style={{ color: colors.danger }} accessibilityRole="alert">{msg}</T> : null}
    </Screen>
  );
}
