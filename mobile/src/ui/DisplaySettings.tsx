/** Settings › Display: in-app Text size (x OS size, capped at 2.0) and High contrast. Shared by staff and patient settings. */
import { useSyncExternalStore } from 'react';
import { Switch, View } from 'react-native';
import { useApp } from '../AppProvider';
import { useI18n, type Lang } from '../i18n';
import { Card, Segmented, T } from './components';
import { colors, space } from './theme';
import { contrastOn, getDisplay, type TextSize } from './a11y';

const S = {
  en: { display: 'Display', textSize: 'Text size', small: 'Small', default: 'Default', large: 'Large', xl: 'Extra large', textSizeHint: 'Multiplied with your phone’s text size, up to twice the normal size.',
    highContrast: 'High contrast', highContrastHint: 'Darker text and borders (7:1). Follows your phone’s “increase contrast” setting until you change it here.', preview: 'Amina Test · 09:30–17:00' },
  fr: { display: 'Affichage', textSize: 'Taille du texte', small: 'Petite', default: 'Normale', large: 'Grande', xl: 'Très grande', textSizeHint: 'Multipliée par la taille du texte du téléphone, jusqu’à deux fois la taille normale.',
    highContrast: 'Contraste élevé', highContrastHint: 'Texte et bordures plus foncés (7:1). Suit le réglage « augmenter le contraste » du téléphone tant que vous ne le changez pas ici.', preview: 'Amina Test · 09:30–17:00' },
} satisfies Record<Lang, Record<string, string>>;
export const displayText = (lang: Lang) => S[lang];

export function DisplaySettings() {
  const { lang } = useI18n();
  const s = S[lang];
  const { session } = useApp();
  const prefs = useSyncExternalStore(session.subscribe, session.getPrefs, session.getPrefs);
  const hc = contrastOn({ ...getDisplay(), highContrast: prefs.highContrast ?? null });
  const set = (p: { textSize?: TextSize; highContrast?: boolean | null }) => session.setDisplayPrefs({ textSize: prefs.textSize ?? 'default', highContrast: prefs.highContrast ?? null, ...p });
  return (
    <Card title={s.display}>
      <T variant="label" style={{ marginBottom: space.s }}>{s.textSize}</T>
      <Segmented label={s.textSize} value={prefs.textSize ?? 'default'} onChange={(v) => set({ textSize: v })}
        options={(['small', 'default', 'large', 'xl'] as const).map((v) => ({ value: v, label: s[v] }))} />
      <T variant="small" muted style={{ marginTop: space.s }}>{s.textSizeHint}</T>
      <T style={{ marginTop: space.s }}>{s.preview}</T>
      <View style={{ flexDirection: 'row', alignItems: 'center', minHeight: 56, marginTop: space.m, gap: space.m, flexWrap: 'wrap' }}>
        <T style={{ flex: 1, minWidth: 160 }}>{s.highContrast}</T>
        <Switch value={hc} onValueChange={(v) => set({ highContrast: v })} accessibilityLabel={s.highContrast} trackColor={{ true: colors.teal }} />
      </View>
      <T variant="small" muted>{s.highContrastHint}</T>
    </Card>
  );
}
