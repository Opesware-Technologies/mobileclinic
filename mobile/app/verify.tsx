import * as WebBrowser from 'expo-web-browser';
import { useState } from 'react';
import { verifyUrl } from '../src/config';
import { useI18n } from '../src/i18n';
import { Button, Card, Field, Screen } from '../src/ui/components';

/** Opens the public verification page that the QR on every Medicabria document points to (/verify/<code>). */
export default function Verify() {
  const { t } = useI18n();
  const [code, setCode] = useState('');
  return (
    <Screen>
      <Card title={t('verifyDocument')}>
        <Field label={t('verifyDocument')} hint={t('verifyHint')} value={code} onChangeText={setCode} autoCapitalize="none" autoCorrect={false} />
        <Button title={t('verify')} disabled={!code.trim()} onPress={() => WebBrowser.openBrowserAsync(verifyUrl(code))} />
      </Card>
    </Screen>
  );
}
