/**
 * "Medicabria Clinical" component library. Glass (blur) only on chrome (nav bar, tab bar, sheets); content sits on
 * solid white cards with soft neutral shadows. Colour carries meaning only, always with an icon and a label.
 */
import Ionicons from '@expo/vector-icons/Ionicons';
import { BlurView } from 'expo-blur';
import * as Haptics from 'expo-haptics';
import { useEffect, useState, type ReactNode } from 'react';
import {
  ActivityIndicator, Platform, Pressable, RefreshControl, ScrollView, StyleSheet, Text, TextInput, useWindowDimensions, View,
  type StyleProp, type TextInputProps, type TextProps, type TextStyle, type ViewStyle,
} from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { useI18n } from '../i18n';
import { ApiProblem, toProblemInfo } from '../api/problem';
import { isFeatureOff } from '../api/capabilities';
import { BUTTON_HEIGHT, colors, COMPACT_BREAKPOINT, MAX_FONT_SCALE, MIN_TOUCH, radius, shadow, space, tabular, type, WIDE_BREAKPOINT } from './theme';
import { BRAND_FOOTER } from '../config';
import { formatDate, formatTime } from './format';
import { FreshnessNote } from '../offline/FreshnessNote';
import { useHeaderAccessory } from './headerAccessory';
import { KeyboardFrame, useBottomBarPadding } from './keyboard';
import { osCap, useDisplay } from './a11y';

export const useWide = () => useWindowDimensions().width >= WIDE_BREAKPOINT;
/** < 360 compact · 360–767 phone · >= 768 tablet. */
export function useBreakpoint(): 'compact' | 'phone' | 'tablet' {
  const w = useWindowDimensions().width;
  return w >= WIDE_BREAKPOINT ? 'tablet' : w < COMPACT_BREAKPOINT ? 'compact' : 'phone';
}
type IconName = keyof typeof Ionicons.glyphMap;

type Variant = keyof typeof type;
/** Text: type scale x in-app Text size; the OS multiplier is capped so the product never exceeds MAX_FONT_SCALE (decorative glyphs pass a lower cap). */
export function T({ variant = 'body', muted, num, style, maxFontSizeMultiplier, ...rest }: TextProps & { variant?: Variant; muted?: boolean; num?: boolean }) {
  const d = useDisplay();
  const flat = StyleSheet.flatten([type[variant], style]) as TextStyle;
  const scaled = d.appScale === 1 ? null : { fontSize: (flat.fontSize ?? 17) * d.appScale, lineHeight: flat.lineHeight ? flat.lineHeight * d.appScale : undefined };
  return (
    <Text allowFontScaling {...rest} maxFontSizeMultiplier={Math.min(maxFontSizeMultiplier ?? MAX_FONT_SCALE, osCap(d.appScale))}
      style={[type[variant], { color: muted ? colors.textMuted : colors.text }, num && tabular, style, scaled]} />
  );
}

export function Screen({ children, onRefresh, refreshing, footer, title, subtitle, actionBar, hero, stickyHeader }: {
  children: ReactNode; onRefresh?: () => void; refreshing?: boolean; scroll?: boolean; footer?: boolean;
  /** Large title at the top of tab roots (34 pt). */
  title?: string; subtitle?: string;
  /** Sticky bottom action bar (one primary action, thumb zone). */
  actionBar?: ReactNode;
  /** Full-bleed navy hero band at the top of home pages; the first children overlap its bottom edge. */
  hero?: ReactNode;
  /** Pinned above the scroll area (patient banner + section tabs). */
  stickyHeader?: ReactNode;
}) {
  const insets = useSafeAreaInsets();
  const bp = useBreakpoint();
  const wide = bp === 'tablet';
  const pad = bp === 'compact' ? space.m : wide ? space.xl : space.l;
  const accessory = useHeaderAccessory();
  const barPad = useBottomBarPadding();
  return (
    <KeyboardFrame style={styles.screen}>
      {stickyHeader ? <View style={[wide && styles.innerWide, { width: '100%', alignSelf: 'center', paddingHorizontal: pad, paddingTop: space.m }]}>{stickyHeader}</View> : null}
      <ScrollView
        style={styles.screen}
        contentInsetAdjustmentBehavior="automatic"
        contentContainerStyle={{ paddingBottom: (actionBar ? 96 + barPad : insets.bottom) + space.xxl }}
        keyboardShouldPersistTaps="handled"
        refreshControl={onRefresh ? <RefreshControl refreshing={!!refreshing} onRefresh={onRefresh} tintColor={colors.navy} /> : undefined}
      >
        {hero}
        <View style={[styles.inner, wide && styles.innerWide, { paddingHorizontal: pad }, hero ? { marginTop: -56 } : null]}>
          {title ? (
            <View style={{ marginTop: space.l, marginBottom: space.xs, flexDirection: 'row', alignItems: 'flex-start', gap: space.s }}>
              <View style={{ flex: 1 }}>
                <T variant="largeTitle" accessibilityRole="header">{title}</T>
                {subtitle ? <T variant="secondary" muted>{subtitle}</T> : null}
              </View>
              {accessory && !hero ? accessory(false) : null}
            </View>
          ) : null}
          {children}
          {footer ? <T variant="small" muted style={styles.footer}>{BRAND_FOOTER}</T> : null}
        </View>
      </ScrollView>
      {actionBar ? <ActionBar>{actionBar}</ActionBar> : null}
    </KeyboardFrame>
  );
}

/** Sticky bottom bar on glass chrome. */
export function ActionBar({ children }: { children: ReactNode }) {
  const pad = useBottomBarPadding();
  return (
    <View style={[styles.actionBar, { paddingBottom: pad }]} testID="action-bar">
      <GlassBackground />
      <View style={{ width: '100%', maxWidth: 720, alignSelf: 'center', flexDirection: 'row', flexWrap: 'wrap', gap: space.s }}>{children}</View>
    </View>
  );
}

/** Solid white card, 16 radius, hairline + soft shadow. */
export function Card({ children, style, title, right, flush }: { children?: ReactNode; style?: StyleProp<ViewStyle>; title?: string; right?: ReactNode; flush?: boolean }) {
  return (
    <View style={[styles.card, flush && { paddingVertical: space.xs }, style]}>
      {title ? (
        <View style={[styles.cardHead, flush && { paddingTop: space.m }]}>
          <T variant="heading" style={{ flex: 1 }} accessibilityRole="header">{title}</T>
          {right}
        </View>
      ) : null}
      {children}
    </View>
  );
}

/** Grouped section with a small caps-free caption above a flush card (iOS grouped list style). */
export function Section({ title, children, right }: { title?: string; children: ReactNode; right?: ReactNode }) {
  return (
    <View style={{ gap: space.s }}>
      {title ? (
        <View style={{ flexDirection: 'row', alignItems: 'flex-end', paddingHorizontal: space.xs }}>
          <T variant="small" muted style={styles.overline} accessibilityRole="header">{title.toUpperCase()}</T>
          {right}
        </View>
      ) : null}
      <View style={[styles.card, { paddingVertical: 0 }]}>{children}</View>
    </View>
  );
}

export function GlassBackground() {
  return Platform.OS === 'android'
    ? <View style={[StyleSheet.absoluteFill, { backgroundColor: colors.glassFallback }]} />
    : <BlurView tint="systemChromeMaterialLight" intensity={80} style={StyleSheet.absoluteFill} />;
}

/** primary filled navy · secondary tinted · tertiary text · destructive red. 50 pt (44 compact), spinner keeps width. */
export function Button({ title, onPress, kind = 'primary', disabled, busy, haptic, style, accessibilityHint, accessibilityLabel, compact, icon }: {
  title: string; accessibilityLabel?: string; onPress: () => void; kind?: 'primary' | 'secondary' | 'tertiary' | 'danger' | 'ghost'; disabled?: boolean; busy?: boolean;
  haptic?: boolean; style?: StyleProp<ViewStyle>; accessibilityHint?: string; compact?: boolean; icon?: IconName;
}) {
  const k = kind === 'ghost' ? 'tertiary' : kind;
  const off = !!disabled && (k === 'primary' || k === 'danger');
  const filled = k === 'primary' || k === 'danger';
  const bg = off ? (k === 'danger' ? colors.dangerDisabled : colors.navyDisabled) : k === 'primary' ? colors.navy : k === 'danger' ? colors.danger : k === 'secondary' ? colors.white : 'transparent';
  const fg = k === 'primary' || k === 'danger' ? colors.white : colors.navy;
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel ?? title}
      accessibilityState={{ disabled: !!disabled || !!busy, busy: !!busy }}
      accessibilityHint={accessibilityHint}
      disabled={disabled || busy}
      hitSlop={undefined}
      onPress={() => { if (haptic) Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Light).catch(() => undefined); onPress(); }}
      style={({ pressed }) => [
        styles.button, { minHeight: compact ? MIN_TOUCH : BUTTON_HEIGHT, paddingVertical: space.xs, backgroundColor: bg, opacity: disabled && !off ? 0.4 : pressed ? 0.85 : 1 },
        compact && { flexGrow: 0, paddingHorizontal: space.l, borderRadius: radius.button },
        k === 'secondary' && { borderWidth: 1, borderColor: colors.border },
        k === 'tertiary' && { paddingHorizontal: space.s }, style,
      ]}
    >
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, opacity: busy ? 0 : 1 }}>
        {icon && !filled ? <Ionicons name={icon} size={20} color={fg} /> : null}
        <T variant={compact ? 'label' : 'heading'} style={{ color: fg, textAlign: 'center', flexShrink: 1 }}>{title}</T>
      </View>
      {busy ? <ActivityIndicator color={fg} style={StyleSheet.absoluteFill} /> : null}
    </Pressable>
  );
}

/** Label above, unit inside the field, inline error with icon shown after blur (or when `forceError`). */
export function Field({ label, error, hint, unit, style, forceError, onBlur, required, requiredText = 'required', ...input }: TextInputProps & {
  label: string; error?: string | null; hint?: string; unit?: string; style?: StyleProp<TextStyle>; forceError?: boolean;
  /** Shows "*" after the label and says the field is required to screen readers (requiredText = the localised word). */
  required?: boolean; requiredText?: string;
}) {
  const [touched, setTouched] = useState(false);
  const display = useDisplay();
  const [focused, setFocused] = useState(false);
  const showError = !!error && (touched || forceError);
  return (
    <View style={{ marginBottom: space.l }}>
      <T variant="label" style={{ marginBottom: space.s }}>{required ? `${label} *` : label}</T>
      <View style={[styles.inputWrap, focused && { borderColor: colors.teal, borderWidth: 2 }, showError && { borderColor: colors.danger, borderWidth: 2 }]}>
        <TextInput
          allowFontScaling maxFontSizeMultiplier={osCap(display.appScale)} placeholderTextColor={colors.textMuted}
          accessibilityLabel={`${unit ? `${label} (${unit})` : label}${required ? `, ${requiredText}` : ''}`} accessibilityHint={showError ? error ?? undefined : hint}
          {...input}
          onFocus={(e) => { setFocused(true); input.onFocus?.(e); }}
          onBlur={(e) => { setFocused(false); setTouched(true); onBlur?.(e); }}
          style={[styles.input, unit ? tabular : null, style, display.appScale !== 1 ? { fontSize: 17 * display.appScale } : null]}
        />
        {unit ? <T variant="secondary" muted style={{ paddingRight: space.m }}>{unit}</T> : null}
      </View>
      {showError ? (
        <View style={styles.errorRow} accessibilityLiveRegion="polite">
          <Ionicons name="alert-circle" size={16} color={colors.danger} />
          <T variant="small" style={{ color: colors.danger, flex: 1 }}>{error}</T>
        </View>
      ) : hint ? <T variant="small" muted style={{ marginTop: space.xs }}>{hint}</T> : null}
    </View>
  );
}

/** Circle with initials (or an icon) used as the leading element of list rows and the patient banner. */
/** Leading element of rows: a plain stroke icon (no fill behind it) or initials in a hairline circle. */
export function Avatar({ name, icon, size = 40 }: { name?: string; icon?: IconName; size?: number; tone?: 'navy' | 'teal' }) {
  const initials = (name ?? '').split(/\s+/).filter(Boolean).slice(0, 2).map((p) => p[0]!.toUpperCase()).join('');
  if (icon) {
    return (
      <View style={{ width: size, height: size, alignItems: 'center', justifyContent: 'center' }} accessibilityElementsHidden importantForAccessibility="no">
        <Ionicons name={icon} size={Math.round(size * 0.6)} color={colors.navy} />
      </View>
    );
  }
  return (
    <View style={{ width: size, height: size, borderRadius: size / 2, alignItems: 'center', justifyContent: 'center', borderWidth: 1, borderColor: colors.border, backgroundColor: colors.white }}
      accessibilityElementsHidden importantForAccessibility="no">
      {/* initials scale with Dynamic Type but are clamped so they always fit the circle (D-11) */}
      <T variant="label" maxFontSizeMultiplier={1.3} numberOfLines={1} style={{ color: colors.navy, fontSize: Math.round(size * 0.36), lineHeight: Math.round(size * 0.5) }}>{initials || '?'}</T>
    </View>
  );
}

/** 56–72 pt list row: leading avatar/icon, title + subtitle, trailing chip + chevron. */
export function Row({ title, subtitle, right, onPress, accessibilityLabel, leading, last, priority }: {
  title: string; subtitle?: string; right?: ReactNode; onPress?: () => void; accessibilityLabel?: string; leading?: ReactNode; last?: boolean;
  /** 3 pt left edge bar: critical red / urgent amber (also announced). */
  priority?: 'critical' | 'urgent';
}) {
  const { t } = useI18n();
  const { large } = useDisplay();
  const body = (
    <View style={[styles.row, last && { borderBottomWidth: 0 }, large && right ? { flexWrap: 'wrap' } : null]}>
      {priority ? <View style={{ position: 'absolute', left: -space.l, top: 8, bottom: 8, width: 3, borderRadius: radius.pill, backgroundColor: priority === 'critical' ? colors.danger : colors.urgent }} /> : null}
      {leading ? <View style={{ marginRight: space.m }}>{leading}</View> : null}
      <View style={{ flex: 1, minWidth: large ? '70%' : undefined, paddingVertical: space.m }}>
        <T variant="body" style={{ fontWeight: '600' }}>{title}</T>
        {subtitle ? <T variant="secondary" muted style={{ marginTop: 2 }}>{subtitle}</T> : null}
      </View>
      {right ? <View style={large ? { flexBasis: '100%', paddingBottom: space.m } : { marginLeft: space.s }}>{right}</View> : null}
      {onPress ? <Ionicons name="chevron-forward" size={18} color={colors.textMuted} style={{ marginLeft: space.s }} /> : null}
    </View>
  );
  return onPress
    ? <Pressable accessibilityRole="button" accessibilityLabel={accessibilityLabel ?? `${priority ? `${t(priority)}, ` : ''}${title}${subtitle ? `, ${subtitle}` : ''}`} onPress={onPress}
        style={({ pressed }) => [pressed && { backgroundColor: colors.bg }]}>{body}</Pressable>
    : body;
}

export function KeyValue({ k, v, num, last }: { k: string; v?: string | number | null; num?: boolean; last?: boolean }) {
  const { large } = useDisplay();
  return (
    <View style={[styles.kv, last && { borderBottomWidth: 0 }, large && { flexDirection: 'column', alignItems: 'flex-start' }]} accessible accessibilityLabel={`${k}: ${v ?? '—'}`}>
      <T variant="secondary" muted style={large ? undefined : { flex: 1 }}>{k}</T>
      <T variant="body" num={num} style={large ? undefined : { flex: 1.4, textAlign: 'right' }}>{v === null || v === undefined || v === '' ? '—' : String(v)}</T>
    </View>
  );
}

export type Tone = 'neutral' | 'danger' | 'warning' | 'success' | 'info';
const TONE: Record<Tone, { bg: string; fg: string; icon: IconName }> = {
  neutral: { bg: colors.neutralBg, fg: colors.textMuted, icon: 'ellipse-outline' },
  danger: { bg: colors.dangerBg, fg: colors.danger, icon: 'alert-circle' },
  warning: { bg: colors.warningBg, fg: colors.warning, icon: 'warning' },
  success: { bg: colors.successBg, fg: colors.success, icon: 'checkmark-circle' },
  info: { bg: colors.infoBg, fg: colors.info, icon: 'information-circle' },
};
/** Status chip: colour always paired with an icon and a label. */
/** Announced as "Status: <text>" so the meaning does not depend on the (decorative) icon colour (D-12). */
export function Badge({ text, tone = 'neutral' }: { text: string; tone?: Tone }) {
  const s = TONE[tone];
  const { t } = useI18n();
  return (
    <View style={[styles.badge, { backgroundColor: colors.white, borderColor: tone === 'neutral' ? colors.border : s.fg }]} accessible accessibilityRole="text" accessibilityLabel={`${t('statusPrefix')}: ${text}`}>
      {tone !== 'neutral' ? <Ionicons name={s.icon} size={14} color={s.fg} /> : null}
      <T variant="small" style={{ color: s.fg, fontWeight: '600' }}>{text}</T>
    </View>
  );
}

/** Segmented control for 2–4 in-page views. */
export function Segmented<V extends string>({ value, options, onChange, label }: { value: V; options: { value: V; label: string }[]; onChange: (v: V) => void; label: string }) {
  // more than 3 options on a phone: two per row so labels never squeeze into each other
  const width = useWindowDimensions().width;
  const twoRows = options.length > 3 && width < WIDE_BREAKPOINT;
  return (
    <View accessibilityRole="radiogroup" accessibilityLabel={label} style={[styles.segment, twoRows && { flexWrap: 'wrap', rowGap: 3 }]}>
      {options.map((o) => {
        const on = o.value === value;
        return (
          <Pressable key={o.value} accessibilityRole="radio" accessibilityState={{ selected: on }} accessibilityLabel={o.label}
            onPress={() => { Haptics.selectionAsync().catch(() => undefined); onChange(o.value); }} style={[styles.segmentItem, twoRows && { flexBasis: '48%' }, on && styles.segmentOn]}>
            <T variant="label" style={{ color: on ? colors.navy : colors.textMuted, textAlign: 'center' }}>{o.label}</T>
          </Pressable>
        );
      })}
    </View>
  );
}

/** Scrollable tab strip with underline indicator (beyond 4 views, e.g. the patient chart sections). */
export function TabStrip<V extends string>({ value, options, onChange, label }: { value: V; options: { value: V; label: string }[]; onChange: (v: V) => void; label: string }) {
  return (
    <ScrollView horizontal showsHorizontalScrollIndicator={false} accessibilityRole="tablist" accessibilityLabel={label}
      contentContainerStyle={{ gap: space.l, paddingHorizontal: space.xs }} style={{ borderBottomWidth: 1, borderBottomColor: colors.hairline, flexGrow: 0 }}>
      {options.map((o) => {
        const on = o.value === value;
        return (
          <Pressable key={o.value} accessibilityRole="tab" accessibilityState={{ selected: on }} accessibilityLabel={o.label} onPress={() => onChange(o.value)}
            style={{ minHeight: MIN_TOUCH, justifyContent: 'center', borderBottomWidth: 3, borderBottomColor: on ? colors.teal : 'transparent' }}>
            <T variant="label" style={{ color: on ? colors.navy : colors.textMuted }}>{o.label}</T>
          </Pressable>
        );
      })}
    </ScrollView>
  );
}

/** Instructive empty state. */
export function Empty({ text, title, icon = 'file-tray-outline' }: { text: string; title?: string; icon?: IconName }) {
  const { t } = useI18n();
  return (
    <View style={{ alignItems: 'center', paddingVertical: space.xxl, paddingHorizontal: space.l, gap: space.s }}>
      <Ionicons name={icon} size={48} color={colors.iconMuted} />
      <T variant="heading" style={{ textAlign: 'center' }}>{title ?? t('emptyTitle')}</T>
      <T variant="secondary" muted style={{ textAlign: 'center' }}>{text}</T>
    </View>
  );
}

/** Calm state for a feature the clinic has not switched on (server answers 404 "module API not enabled"), or that the server does not offer. */
export function NotAvailable({ what }: { what?: string }) {
  const { t } = useI18n();
  return (
    <Card>
      <View testID="feature-off" style={{ flexDirection: 'row', gap: space.m, alignItems: 'flex-start' }}>
        <Ionicons name="time-outline" size={22} color={colors.textMuted} />
        <View style={{ flex: 1 }}>
          <T variant="heading">{what ? `${what} · ` : ''}{t('featureOffTitle')}</T>
          <T variant="secondary" muted style={{ marginTop: space.xs }}>{t('featureOffBody')}</T>
        </View>
      </View>
    </Card>
  );
}

/**
 * Any error as a calm, specific message. Switched-off features get the calm "not switched on for your clinic" state (never an error);
 * server errors and unknown failures get a friendly retry state (raw server text is never shown for those); validation / conflict keep
 * the server's RFC 9457 detail because it tells the user what to fix.
 */
export function ProblemView({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  const { t } = useI18n();
  if (isFeatureOff(error)) return <NotAvailable />;
  const info = toProblemInfo(error);
  let title = info.title;
  let body = info.message;
  let icon: IconName = 'alert-circle';
  let tone: string = colors.danger;
  let retry = !!onRetry;
  if (info.kind === 'forbidden') { title = t('forbiddenTitle'); body = t('forbiddenBody'); icon = 'lock-closed'; tone = colors.navy; retry = false; }
  else if (info.kind === 'conflict' || info.kind === 'precondition_failed') { title = t('conflictTitle'); body = info.message || t('conflictBody'); icon = 'git-compare'; }
  else if (info.kind === 'network') { title = t('offline'); body = t('offlineCached'); icon = 'cloud-offline'; tone = colors.textMuted; }
  else if (info.kind === 'not_found') { title = t('notFoundTitle'); body = t('notFoundBody'); icon = 'search-outline'; tone = colors.textMuted; retry = false; }
  else if (info.kind === 'server' || info.kind === 'rate_limited') { title = t('serverErrorTitle'); body = t('serverErrorBody'); icon = 'refresh-circle-outline'; tone = colors.textMuted; }
  else if (info.kind === 'validation') { title = info.message; body = ''; icon = 'alert-circle-outline'; }
  else if (info.kind === 'unauthorized') { title = t('sessionExpiredTitle'); body = t('sessionExpiredBody'); icon = 'time-outline'; tone = colors.navy; retry = false; }
  else if (info.kind === 'unknown') {
    // A plain Error thrown by the app itself carries a translated message (e.g. "No bills"); anything else gets the generic text.
    const own = !(error instanceof ApiProblem) && error instanceof Error && !!error.message && !/^(HTTP|TypeError|undefined|null|Cannot|Network request)/.test(error.message);
    title = own ? error.message : t('genericErrorTitle'); body = own ? '' : t('genericErrorBody'); icon = 'alert-circle-outline'; tone = colors.textMuted;
  }
  return (
    <Card>
      <View testID={`problem-${info.kind}`} style={{ flexDirection: 'row', gap: space.m, alignItems: 'flex-start' }}>
        <Ionicons name={icon} size={22} color={tone} />
        <View style={{ flex: 1 }}>
          <T variant="heading" accessibilityRole="alert">{title}</T>
          {body ? <T variant="secondary" muted style={{ marginTop: space.xs }}>{body}</T> : null}
          {retry && onRetry ? <Button kind="secondary" compact title={t('retry')} onPress={onRetry} style={{ marginTop: space.m, alignSelf: 'flex-start' }} /> : null}
        </View>
      </View>
    </Card>
  );
}

/** Skeleton rows while loading (no spinners in content). */
export function Skeleton({ rows = 3 }: { rows?: number }) {
  const { t } = useI18n();
  return (
    <View accessibilityLabel={t('loading')} accessibilityRole="progressbar" style={{ paddingVertical: space.s }}>
      {Array.from({ length: rows }).map((_, i) => (
        <View key={i} style={{ flexDirection: 'row', alignItems: 'center', gap: space.m, paddingVertical: space.m }}>
          <View style={[styles.skel, { width: 40, height: 40, borderRadius: radius.pill }]} />
          <View style={{ flex: 1, gap: space.s }}>
            <View style={[styles.skel, { width: '60%', height: 14 }]} />
            <View style={[styles.skel, { width: '40%', height: 12 }]} />
          </View>
        </View>
      ))}
    </View>
  );
}

/** Loading / error / data for a TanStack query result. Cached data stays visible offline. */
export function QueryView<D>({ q, children }: { q: { data: D | undefined; error: unknown; isPending: boolean; refetch: () => unknown; dataUpdatedAt?: number; fetchStatus?: string }; children: (d: D) => ReactNode }) {
  if (q.data !== undefined) return <>{q.dataUpdatedAt ? <FreshnessNote updatedAt={q.dataUpdatedAt} /> : null}{q.error ? <OfflineNote /> : null}{children(q.data)}</>;
  // a disabled query (e.g. a search that waits for 2 letters) is "pending" forever: show nothing rather than an endless skeleton
  if (q.isPending && !q.error && q.fetchStatus === 'idle') return null;
  if (q.isPending && !q.error) return <Skeleton />;
  return <ProblemView error={q.error} onRetry={() => q.refetch()} />;
}

export function OfflineNote() {
  const { t } = useI18n();
  return (
    <View style={[styles.note, { backgroundColor: colors.white, borderColor: colors.warning }]}>
      <Ionicons name="cloud-offline-outline" size={16} color={colors.warning} />
      <T variant="small" style={{ color: colors.warning, flex: 1 }}>{t('offlineCached')}</T>
    </View>
  );
}

/** Inline toast-style confirmation (announced to screen readers). */
export function Toast({ text, tone = 'success' }: { text: string; tone?: Tone }) {
  const s = TONE[tone];
  return (
    <View style={[styles.toast, { backgroundColor: colors.white, borderColor: s.fg }]} accessibilityLiveRegion="polite" accessibilityRole="alert">
      <Ionicons name={s.icon} size={20} color={s.fg} />
      <T variant="body" style={{ color: s.fg, flex: 1 }}>{text}</T>
    </View>
  );
}

/** Home metric tile: big tabular number, label, optional status chip. */
/** The status line shows only when there is something to say (D-05): an off-nominal `chip`, or an explicit `okText`. */
export function Stat({ label, value, tone = 'neutral', onPress, icon, chip, okText }: { label: string; value: string; tone?: Tone; onPress?: () => void; icon?: IconName; chip?: string; okText?: string }) {
  const bp = useBreakpoint();
  const { large } = useDisplay();
  const line = chip ?? okText;
  return (
    <Pressable accessibilityRole={onPress ? 'button' : 'summary'} accessibilityLabel={`${label}: ${value}${chip ? `, ${chip}` : ''}`} onPress={onPress} disabled={!onPress}
      style={({ pressed }) => [styles.card, styles.stat, bp === 'tablet' && { flexBasis: '22%' }, (bp === 'compact' || large) && { flexBasis: '100%' }, pressed && { opacity: 0.85 }]}>
      <T variant="small" muted style={styles.overline}>{label.toUpperCase()}</T>
      <T variant="largeTitle" num style={{ marginTop: space.xs, color: colors.navy }}>{value}</T>
      {line ? (
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.xs, marginTop: space.xs }}>
          <Ionicons name={chip ? TONE[tone].icon : icon ?? 'checkmark-circle-outline'} size={16} color={chip ? TONE[tone].fg : colors.textMuted} />
          <T variant="small" style={{ color: chip ? TONE[tone].fg : colors.textMuted, fontWeight: chip ? '600' : '400', flexShrink: 1 }}>{line}</T>
        </View>
      ) : null}
    </Pressable>
  );
}

export function Grid({ children }: { children: ReactNode }) {
  return <View style={styles.grid}>{children}</View>;
}

export const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.bg },
  inner: { padding: space.l, gap: space.l, width: '100%', alignSelf: 'center' },
  innerWide: { maxWidth: 1180, paddingHorizontal: space.xl },
  footer: { textAlign: 'center', marginTop: space.xl },
  card: {
    backgroundColor: colors.surface, borderColor: colors.hairline, borderWidth: 1,
    borderRadius: radius.l, paddingHorizontal: space.l, paddingVertical: space.l, ...shadow.card,
  },
  cardHead: { flexDirection: 'row', alignItems: 'center', marginBottom: space.s },
  button: { borderRadius: radius.m, paddingHorizontal: space.xl, alignItems: 'center', justifyContent: 'center', flexGrow: 1 },
  inputWrap: {
    minHeight: 52, flexDirection: 'row', alignItems: 'center', borderWidth: 1, borderColor: colors.border,
    borderRadius: radius.m, backgroundColor: colors.surfaceSolid,
  },
  input: { flex: 1, minHeight: 50, paddingHorizontal: space.m, color: colors.text, fontSize: 17 },
  errorRow: { flexDirection: 'row', alignItems: 'center', gap: space.xs, marginTop: space.s },
  overline: { fontSize: 13, letterSpacing: 0.8, fontWeight: '600' },
  row: { flexDirection: 'row', alignItems: 'center', minHeight: 64, borderBottomColor: colors.hairline, borderBottomWidth: StyleSheet.hairlineWidth },
  kv: { flexDirection: 'row', alignItems: 'center', minHeight: 48, paddingVertical: space.s, borderBottomColor: colors.hairline, borderBottomWidth: StyleSheet.hairlineWidth },
  badge: { borderRadius: radius.pill, borderWidth: 1, paddingHorizontal: space.s, paddingVertical: 2, alignSelf: 'flex-start', flexDirection: 'row', alignItems: 'center', gap: 4 },
  segment: { flexDirection: 'row', borderRadius: radius.m, padding: 3, backgroundColor: colors.fill },
  segmentItem: { flex: 1, flexBasis: 0, minHeight: MIN_TOUCH - 4, paddingVertical: space.xs, alignItems: 'center', justifyContent: 'center', paddingHorizontal: space.s, borderRadius: radius.s },
  segmentOn: { backgroundColor: colors.white, borderWidth: 1, borderColor: colors.border },
  note: { flexDirection: 'row', alignItems: 'center', gap: space.s, borderWidth: 1, borderRadius: radius.m, padding: space.m },
  toast: { flexDirection: 'row', alignItems: 'center', gap: space.m, borderRadius: radius.m, borderWidth: 1, borderLeftWidth: 4, padding: space.l },
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: space.m },
  stat: { flexGrow: 1, flexBasis: '40%' },
  skel: { backgroundColor: colors.fill, borderRadius: radius.s },
  actionBar: {
    position: 'absolute', left: 0, right: 0, bottom: 0, paddingTop: space.m, paddingHorizontal: space.l,
    borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.hairline, overflow: 'hidden',
  },
});

/** Navy hero band for home pages: greeting, context line, live clock and sync state in white. */
export function Hero({ title, subtitle, right }: { title: string; subtitle?: string; right?: ReactNode }) {
  const insets = useSafeAreaInsets();
  const wide = useWide();
  const { lang } = useI18n();
  const accessory = useHeaderAccessory();
  const [now, setNow] = useState(() => new Date());
  useEffect(() => { const h = setInterval(() => setNow(new Date()), 30_000); return () => clearInterval(h); }, []);
  return (
    <View style={{ backgroundColor: colors.navy, paddingTop: insets.top + space.xl, paddingBottom: 56 + space.xl }}>
      <View style={[{ paddingHorizontal: wide ? space.xl : space.l, width: '100%', alignSelf: 'center' }, wide && styles.innerWide]}>
        <View style={{ flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: space.s }}>
          {/* sentence case at full white, 15 pt (D-13); app language, no seconds (D-08) */}
          <T variant="secondary" style={{ color: colors.onNavy, fontWeight: '600' }} num>
            {formatDate(now, lang, 'long')} · {formatTime(now, lang)}
          </T>
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, flexWrap: 'wrap', marginLeft: 'auto' }}>
            {right}
            {accessory ? accessory(true) : null}
          </View>
        </View>
        <T variant="largeTitle" style={{ color: colors.white, marginTop: space.s }} accessibilityRole="header">{title}</T>
        {subtitle ? <T variant="secondary" style={{ color: colors.onNavy }}>{subtitle}</T> : null}
      </View>
    </View>
  );
}

/** White pill on the hero: connection / sync state. */
export function HeroPill({ text, icon }: { text: string; icon: IconName }) {
  return (
    <View style={{ flexDirection: 'row', alignItems: 'center', gap: 6, paddingHorizontal: space.s, paddingVertical: 4, borderRadius: radius.pill, borderWidth: 1, borderColor: colors.onNavyBorder }}
      accessible accessibilityLabel={text}>
      <Ionicons name={icon} size={14} color={colors.white} />
      <T variant="small" style={{ color: colors.white, fontWeight: '600' }}>{text}</T>
    </View>
  );
}

/** Titled group of fields inside a card, rows separated by 1px dividers. */
export function FormSection({ title, children, footer }: { title: string; children: ReactNode; footer?: string }) {
  return (
    <View style={{ gap: space.s }}>
      <T variant="small" muted style={[styles.overline, { paddingHorizontal: space.xs }]} accessibilityRole="header">{title.toUpperCase()}</T>
      <View style={[styles.card, { paddingBottom: space.xs }]}>{children}</View>
      {footer ? <T variant="small" muted style={{ paddingHorizontal: space.xs }}>{footer}</T> : null}
    </View>
  );
}

/** Step progress for multi-step forms. */
export function Stepper({ steps, current }: { steps: string[]; current: number }) {
  return (
    <View accessibilityRole="progressbar" accessibilityLabel={`${current + 1} / ${steps.length}: ${steps[current]}`} style={{ gap: space.s }}>
      <View style={{ flexDirection: 'row', gap: space.xs }}>
        {steps.map((s, i) => <View key={s} style={{ flex: 1, height: 4, borderRadius: radius.pill, backgroundColor: i <= current ? colors.teal : colors.hairline }} />)}
      </View>
      <T variant="small" muted style={styles.overline}>{`${current + 1} / ${steps.length} · ${steps[current]!.toUpperCase()}`}</T>
    </View>
  );
}
