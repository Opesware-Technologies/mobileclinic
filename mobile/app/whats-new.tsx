import { router, useLocalSearchParams } from 'expo-router';
import { View } from 'react-native';
import Constants from 'expo-constants';
import { RELEASE_NOTES } from '../src/release/notes';
import { useRT } from '../src/release/strings';
import { Button, Card, Empty, Screen, T } from '../src/ui/components';
import { colors, space } from '../src/ui/theme';

/** What's new: the release notes of the running version (opened once after an update applied, and from About). `?all=1` lists every release. */
export default function WhatsNew() {
  const { t, lang } = useRT();
  const { all } = useLocalSearchParams<{ all?: string }>();
  const running = Constants.expoConfig?.version ?? RELEASE_NOTES[0]?.version ?? null;
  const list = all === '1' ? RELEASE_NOTES : RELEASE_NOTES.filter((n) => n.version === running).concat(RELEASE_NOTES.some((n) => n.version === running) ? [] : RELEASE_NOTES.slice(0, 1));
  return (
    <Screen title={running ? t('whatsNewIn', { v: running }) : t('whatsNew')} actionBar={<Button title={t('done')} onPress={() => (router.canGoBack() ? router.back() : router.replace('/'))} />}>
      {list.length === 0 ? <Empty text={t('whatsNewEmpty')} /> : list.map((n) => (
        <Card key={n.version} title={`${n.version}${n.date ? ` · ${n.date}` : ''}`}>
          {(n[lang].length ? n[lang] : n.en).map((g) => (
            <View key={g.title} style={{ marginBottom: space.m }}>
              {g.title ? <T variant="label" style={{ color: colors.tealText, marginBottom: space.s }}>{g.title}</T> : null}
              {g.items.map((it) => (
                <View key={it} style={{ flexDirection: 'row', gap: space.s, marginBottom: space.s }}>
                  <T muted>•</T><T style={{ flex: 1 }}>{it}</T>
                </View>
              ))}
            </View>
          ))}
        </Card>
      ))}
    </Screen>
  );
}
