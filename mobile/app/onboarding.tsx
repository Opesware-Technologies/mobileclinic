import Ionicons from '@expo/vector-icons/Ionicons';
import { router } from 'expo-router';
import { useState } from 'react';
import { View } from 'react-native';
import { Button, Screen, T } from '../src/ui/components';
import { colors, space } from '../src/ui/theme';
import { finishOnboarding, useAudience } from '../src/shell/hooks';
import { SLIDES } from '../src/shell/onboarding';
import { useST } from '../src/shell/strings';

/** First run: three short screens for the user's audience (staff or patient). Skippable; shown once per audience on this device. */
export default function Onboarding() {
  const { t } = useST();
  const audience = useAudience() ?? 'staff';
  const slides = SLIDES[audience];
  const [i, setI] = useState(0);
  const s = slides[i]!;
  const last = i === slides.length - 1;
  const done = () => { finishOnboarding(audience).finally(() => router.replace('/')); };
  return (
    <Screen footer actionBar={<View style={{ flexDirection: 'row', gap: space.s }}>
      {!last ? <Button kind="tertiary" title={t('skip')} onPress={done} /> : null}
      <Button title={last ? t('getStarted') : t('next')} haptic onPress={() => (last ? done() : setI(i + 1))} />
    </View>}>
      <View style={{ alignItems: 'center', marginTop: space.xxl * 2, gap: space.l, maxWidth: 480, alignSelf: 'center' }}>
        <Ionicons name={s.icon} size={72} color={colors.navy} accessibilityElementsHidden importantForAccessibility="no" />
        <T variant="title" accessibilityRole="header" style={{ textAlign: 'center' }}>{t(s.title)}</T>
        <T variant="body" muted style={{ textAlign: 'center' }}>{t(s.body)}</T>
        <View style={{ flexDirection: 'row', gap: space.s, marginTop: space.l }} accessible accessibilityLabel={t('stepOf', { n: i + 1, total: slides.length })}>
          {slides.map((_, k) => <View key={k} style={{ width: 8, height: 8, borderRadius: 4, backgroundColor: k === i ? colors.navy : colors.hairline }} />)}
        </View>
      </View>
    </Screen>
  );
}
