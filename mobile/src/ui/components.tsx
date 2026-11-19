import { BlurView } from 'expo-blur';
import * as Haptics from 'expo-haptics';
import type { ReactNode } from 'react';
import {
  ActivityIndicator, Platform, Pressable, RefreshControl, ScrollView, StyleSheet, Text, TextInput, useWindowDimensions, View,
  type StyleProp, type TextInputProps, type TextProps, type TextStyle, type ViewStyle,
} from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { useI18n } from '../i18n';
import { toProblemInfo } from '../api/problem';
import { colors, MAX_FONT_SCALE, MIN_TOUCH, radius, space, type, WIDE_BREAKPOINT } from './theme';
import { BRAND_FOOTER } from '../config';

export const useWide = () => useWindowDimensions().width >= WIDE_BREAKPOINT;

type Variant = keyof typeof type;
export function T({ variant = 'body', muted, style, ...rest }: TextProps & { variant?: Variant; muted?: boolean }) {
  return (
    <Text
      allowFontScaling
      maxFontSizeMultiplier={MAX_FONT_SCALE}
      {...rest}
      style={[type[variant], { color: muted ? colors.textMuted : colors.text }, style]}
    />
  );
}

export function Screen({ children, onRefresh, refreshing, scroll = true, footer }: {
  children: ReactNode; onRefresh?: () => void; refreshing?: boolean; scroll?: boolean; footer?: boolean;
}) {
  const insets = useSafeAreaInsets();
  const wide = useWide();
  const inner = (
    <View style={[styles.inner, wide && styles.innerWide]}>
      {children}
      {footer ? <T variant="small" muted style={styles.footer}>{BRAND_FOOTER}</T> : null}
    </View>
  );
  if (!scroll) return <View style={[styles.screen, { paddingBottom: insets.bottom }]}>{inner}</View>;
  return (
    <ScrollView
      style={styles.screen}
      contentContainerStyle={{ paddingBottom: insets.bottom + space.xxl }}
      keyboardShouldPersistTaps="handled"
      refreshControl={onRefresh ? <RefreshControl refreshing={!!refreshing} onRefresh={onRefresh} tintColor={colors.navy} /> : undefined}
    >
      {inner}
    </ScrollView>
  );
}

/** Translucent card with a 1px hairline. Blur is used sparingly (headers, tab bar); cards use a translucent fill. */
export function Card({ children, style, title, right }: { children?: ReactNode; style?: StyleProp<ViewStyle>; title?: string; right?: ReactNode }) {
  return (
    <View style={[styles.card, style]}>
      {title ? (
        <View style={styles.cardHead}>
          <T variant="heading" style={{ flex: 1 }} accessibilityRole="header">{title}</T>
          {right}
        </View>
      ) : null}
      {children}
    </View>
  );
}

export function GlassBackground() {
  return Platform.OS === 'android'
    ? <View style={[StyleSheet.absoluteFill, { backgroundColor: 'rgba(255,255,255,0.94)' }]} />
    : <BlurView tint="light" intensity={60} style={StyleSheet.absoluteFill} />;
}

export function Button({ title, onPress, kind = 'primary', disabled, busy, haptic, style, accessibilityHint }: {
  title: string; onPress: () => void; kind?: 'primary' | 'secondary' | 'danger' | 'ghost'; disabled?: boolean; busy?: boolean;
  haptic?: boolean; style?: StyleProp<ViewStyle>; accessibilityHint?: string;
}) {
  const bg = kind === 'primary' ? colors.navy : kind === 'danger' ? colors.danger : 'transparent';
  const fg = kind === 'primary' || kind === 'danger' ? colors.white : colors.navy;
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityState={{ disabled: !!disabled || !!busy, busy: !!busy }}
      accessibilityHint={accessibilityHint}
      disabled={disabled || busy}
      onPress={() => { if (haptic) Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Medium).catch(() => undefined); onPress(); }}
      style={({ pressed }) => [
        styles.button,
        { backgroundColor: bg, borderColor: kind === 'secondary' ? colors.hairline : 'transparent', opacity: disabled ? 0.45 : pressed ? 0.8 : 1 },
        kind === 'secondary' && { backgroundColor: colors.surfaceSolid },
        style,
      ]}
    >
      {busy ? <ActivityIndicator color={fg} /> : <T variant="label" style={{ color: fg }}>{title}</T>}
    </Pressable>
  );
}

export function Field({ label, error, hint, style, ...input }: TextInputProps & { label: string; error?: string | null; hint?: string; style?: StyleProp<TextStyle> }) {
  return (
    <View style={{ marginBottom: space.m }}>
      <T variant="label" style={{ marginBottom: space.xs }}>{label}</T>
      <TextInput
        allowFontScaling
        maxFontSizeMultiplier={MAX_FONT_SCALE}
        placeholderTextColor={colors.textMuted}
        accessibilityLabel={label}
        {...input}
        style={[styles.input, error ? { borderColor: colors.danger } : null, style]}
      />
      {error ? <T variant="small" style={{ color: colors.danger, marginTop: space.xs }} accessibilityLiveRegion="polite">{error}</T>
        : hint ? <T variant="small" muted style={{ marginTop: space.xs }}>{hint}</T> : null}
    </View>
  );
}

export function Row({ title, subtitle, right, onPress, accessibilityLabel }: {
  title: string; subtitle?: string; right?: ReactNode; onPress?: () => void; accessibilityLabel?: string;
}) {
  const body = (
    <View style={styles.row}>
      <View style={{ flex: 1 }}>
        <T variant="label">{title}</T>
        {subtitle ? <T variant="small" muted>{subtitle}</T> : null}
      </View>
      {right}
      {onPress ? <T muted style={{ marginLeft: space.s }}>›</T> : null}
    </View>
  );
  return onPress
    ? <Pressable accessibilityRole="button" accessibilityLabel={accessibilityLabel ?? title} onPress={onPress} style={({ pressed }) => [pressed && { opacity: 0.7 }]}>{body}</Pressable>
    : body;
}

export type Tone = 'neutral' | 'danger' | 'warning' | 'success' | 'info';
export function Badge({ text, tone = 'neutral' }: { text: string; tone?: Tone }) {
  const map: Record<Tone, [string, string]> = {
    neutral: ['#EEF1F5', colors.textMuted], danger: [colors.dangerBg, colors.danger], warning: [colors.warningBg, colors.warning],
    success: [colors.successBg, colors.success], info: [colors.infoBg, colors.info],
  };
  const [bg, fg] = map[tone];
  return <View style={[styles.badge, { backgroundColor: bg }]}><T variant="small" style={{ color: fg, fontWeight: '600' }}>{text}</T></View>;
}

export function Segmented<V extends string>({ value, options, onChange, label }: { value: V; options: { value: V; label: string }[]; onChange: (v: V) => void; label: string }) {
  return (
    <View accessibilityRole="radiogroup" accessibilityLabel={label} style={styles.segment}>
      {options.map((o) => (
        <Pressable
          key={o.value}
          accessibilityRole="radio"
          accessibilityState={{ selected: o.value === value }}
          onPress={() => onChange(o.value)}
          style={[styles.segmentItem, o.value === value && styles.segmentOn]}
        >
          <T variant="label" style={{ color: o.value === value ? colors.white : colors.navy }}>{o.label}</T>
        </Pressable>
      ))}
    </View>
  );
}

export function Empty({ text }: { text: string }) {
  return <T muted style={{ padding: space.l, textAlign: 'center' }}>{text}</T>;
}

export function NotAvailable({ what }: { what?: string }) {
  const { t } = useI18n();
  return (
    <Card title={t('notAvailable')}>
      {what ? <T variant="label" style={{ marginBottom: space.xs }}>{what}</T> : null}
      <T muted>{t('notAvailableBody')}</T>
    </Card>
  );
}

/** Renders any error as a calm, specific message (RFC 9457 detail when the server gave one). */
export function ProblemView({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  const { t } = useI18n();
  const info = toProblemInfo(error);
  let title = info.title;
  let body = info.message;
  if (info.kind === 'forbidden') { title = t('forbiddenTitle'); body = t('forbiddenBody'); }
  else if (info.kind === 'conflict' || info.kind === 'precondition_failed') { title = t('conflictTitle'); body = info.message || t('conflictBody'); }
  else if (info.kind === 'network') { title = t('offline'); body = t('offlineCached'); }
  return (
    <Card style={{ borderColor: info.kind === 'forbidden' ? colors.hairline : colors.dangerBg }}>
      <T variant="heading" accessibilityRole="alert">{title}</T>
      <T muted style={{ marginTop: space.xs }}>{body}</T>
      {onRetry && info.kind !== 'forbidden' ? <Button kind="secondary" title={t('retry')} onPress={onRetry} style={{ marginTop: space.m }} /> : null}
    </Card>
  );
}

/** Loading / error / data for a TanStack query result. Cached data stays visible offline. */
export function QueryView<D>({ q, children }: { q: { data: D | undefined; error: unknown; isPending: boolean; refetch: () => unknown }; children: (d: D) => ReactNode }) {
  const { t } = useI18n();
  if (q.data !== undefined) {
    return <>{q.error ? <OfflineNote /> : null}{children(q.data)}</>;
  }
  if (q.isPending) return <View style={{ padding: space.xl }}><ActivityIndicator color={colors.navy} accessibilityLabel={t('loading')} /></View>;
  return <ProblemView error={q.error} onRetry={() => q.refetch()} />;
}

export function OfflineNote() {
  const { t } = useI18n();
  return <View style={styles.note}><T variant="small" style={{ color: colors.warning }}>{t('offlineCached')}</T></View>;
}

export function Stat({ label, value, tone = 'neutral', onPress }: { label: string; value: string; tone?: Tone; onPress?: () => void }) {
  const color = tone === 'danger' ? colors.danger : tone === 'warning' ? colors.warning : colors.navy;
  return (
    <Pressable accessibilityRole={onPress ? 'button' : 'summary'} onPress={onPress} disabled={!onPress} style={({ pressed }) => [styles.card, styles.stat, pressed && { opacity: 0.8 }]}>
      <T variant="title" style={{ color }}>{value}</T>
      <T variant="small" muted>{label}</T>
    </Pressable>
  );
}

export function Grid({ children }: { children: ReactNode }) {
  return <View style={styles.grid}>{children}</View>;
}

export const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.bg },
  inner: { padding: space.l, gap: space.m, width: '100%', alignSelf: 'center' },
  innerWide: { maxWidth: 1100, paddingHorizontal: space.xl },
  footer: { textAlign: 'center', marginTop: space.xl },
  card: {
    backgroundColor: colors.surface, borderColor: colors.hairline, borderWidth: StyleSheet.hairlineWidth * 2,
    borderRadius: radius.l, padding: space.l,
  },
  cardHead: { flexDirection: 'row', alignItems: 'center', marginBottom: space.s },
  button: { minHeight: MIN_TOUCH, borderRadius: radius.m, paddingHorizontal: space.l, alignItems: 'center', justifyContent: 'center', borderWidth: 1 },
  input: {
    minHeight: MIN_TOUCH, borderWidth: 1, borderColor: colors.hairline, borderRadius: radius.m, paddingHorizontal: space.m,
    backgroundColor: colors.surfaceSolid, color: colors.text, fontSize: 16,
  },
  row: { flexDirection: 'row', alignItems: 'center', minHeight: MIN_TOUCH + 8, paddingVertical: space.s, borderBottomColor: colors.hairline, borderBottomWidth: StyleSheet.hairlineWidth },
  badge: { borderRadius: 999, paddingHorizontal: space.s, paddingVertical: 2, alignSelf: 'flex-start' },
  segment: { flexDirection: 'row', borderWidth: 1, borderColor: colors.hairline, borderRadius: radius.m, overflow: 'hidden', backgroundColor: colors.surfaceSolid },
  segmentItem: { flex: 1, minHeight: MIN_TOUCH, alignItems: 'center', justifyContent: 'center', paddingHorizontal: space.s },
  segmentOn: { backgroundColor: colors.navy },
  note: { backgroundColor: colors.warningBg, borderRadius: radius.m, padding: space.s },
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: space.m },
  stat: { flexGrow: 1, flexBasis: 150, minHeight: 96, justifyContent: 'space-between' },
});
