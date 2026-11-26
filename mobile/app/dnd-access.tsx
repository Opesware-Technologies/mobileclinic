import { useState } from 'react';
import { Linking, Platform } from 'react-native';
import { dndText, openDndSettings, type DndKey } from '../src/emergency/dnd';
import { useI18n } from '../src/i18n';
import { Button, Card, Screen, T } from '../src/ui/components';
import { colors } from '../src/ui/theme';

/** Explains why emergency codes may need Do Not Disturb access, and opens the system page only when the user asks. */
export default function DndAccess() {
  const { lang } = useI18n();
  const d = (k: DndKey) => dndText(lang, k);
  const [result, setResult] = useState<'dnd' | 'app' | 'failed' | null>(null);
  const android = Platform.OS === 'android';
  return (
    <Screen footer>
      <Card title={d('title')}>
        <T>{android ? d('body') : d('ios')}</T>
        {android ? <T muted>{d('without')}</T> : null}
      </Card>
      {android ? <Button icon="settings-outline" title={d('open')} onPress={async () => setResult(await openDndSettings(Linking as never, Platform.OS))} /> : null}
      {result === 'dnd' || result === 'app' ? <T variant="small" muted>{d('notListed')}</T> : null}
      {result === 'failed' ? <T variant="small" style={{ color: colors.danger }}>{d('failed')}</T> : null}
    </Screen>
  );
}
