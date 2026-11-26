/**
 * Shared screen patterns (D-06/D-24): the single source for bottom sheets, list states, iPad split view, detail frames, leading icons
 * and status badges. Staff and patient screens both use these; src/patient/ui.tsx re-exports them for compatibility.
 * Tokens only: no raw colours or radii here (see src/ui/__tests__/tokens.test.ts).
 */
import Ionicons from '@expo/vector-icons/Ionicons';
import { toQR } from 'toqr';
import { useMemo, type ReactNode } from 'react';
import { KAV_BEHAVIOR, useKeyboardVisible } from './keyboard';
import { KeyboardAvoidingView, Modal, Pressable, ScrollView, StyleSheet, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { isFeatureOff } from '../api/capabilities';
import { useI18n } from '../i18n';
import { Badge, Card, Empty, GlassBackground, NotAvailable, OfflineNote, ProblemView, Screen, Skeleton, T, useWide, type Tone } from './components';
import { sheetAnimation, useReduceMotion } from './motion';
import { colors, MAX_FONT_SCALE, radius, shadow, space } from './theme';

type IconName = keyof typeof Ionicons.glyphMap;

/** The feature is switched off for this clinic (module gate 404), or the server does not offer the endpoint (bare 404 / 501). */
export const isUnavailable = (e: unknown) => isFeatureOff(e);

/** Loading skeleton · instructive empty · error with retry · "not available yet" · data. Cached data stays visible offline. */
export function ListState<I>({ q, empty, emptyIcon, what, children, rows }: {
  q: { data?: { items: I[] }; error: unknown; isPending: boolean; refetch: () => unknown; fetchStatus?: string }; empty: string; emptyIcon?: IconName; what?: string;
  children: (items: I[]) => ReactNode; rows?: number;
}) {
  if (q.data) return q.data.items.length === 0 ? <>{q.error ? <OfflineNote /> : null}<Card><Empty text={empty} icon={emptyIcon} /></Card></> : <>{q.error ? <OfflineNote /> : null}{children(q.data.items)}</>;
  if (q.error) return isUnavailable(q.error) ? <NotAvailable what={what} /> : <ProblemView error={q.error} onRetry={() => q.refetch()} />;
  if (q.fetchStatus === 'idle') return null; // disabled query: nothing to wait for
  return <Card><Skeleton rows={rows ?? 3} /></Card>;
}

/** iPad (>= 768 pt): list column + detail column side by side (the tab bar is the sidebar). Phone: list only (detail is pushed). */
export function SplitView({ list, detail, ratio = [5, 7] }: { list: ReactNode; detail: ReactNode; ratio?: [number, number] }) {
  const wide = useWide();
  if (!wide) return <>{list}</>;
  return (
    <View style={{ flexDirection: 'row', gap: space.xl, alignItems: 'flex-start' }}>
      <View style={{ flex: ratio[0], gap: space.l, minWidth: 0 }}>{list}</View>
      <View style={{ flex: ratio[1], gap: space.l, minWidth: 0 }}>{detail}</View>
    </View>
  );
}
export function SelectPrompt({ text }: { text?: string }) {
  const { t } = useI18n();
  return <Card><Empty icon="reader-outline" text={text ?? t('selectItem')} /></Card>;
}

/** Bottom sheet: glass chrome, grabber, title, consequence text, then the form/actions. Closes on backdrop tap. Fades under Reduce Motion. */
export function Sheet({ visible, onClose, title, body, children }: { visible: boolean; onClose: () => void; title: string; body?: string; children: ReactNode }) {
  const insets = useSafeAreaInsets();
  const kb = useKeyboardVisible();
  const wide = useWide();
  const reduce = useReduceMotion();
  const { t } = useI18n();
  return (
    <Modal visible={visible} transparent animationType={sheetAnimation(reduce)} onRequestClose={onClose} statusBarTranslucent>
      <KeyboardAvoidingView behavior={KAV_BEHAVIOR} style={{ flex: 1, justifyContent: wide ? 'center' : 'flex-end' }}>
        <Pressable style={[StyleSheet.absoluteFill, { backgroundColor: colors.scrim }]} onPress={onClose} accessibilityRole="button" accessibilityLabel={t('close')} />
        <View accessibilityViewIsModal style={[s.sheet, wide && s.sheetWide, { paddingBottom: kb ? space.l : Math.max(insets.bottom, space.l) }]}>
          <GlassBackground />
          {!wide ? <View style={s.grabber} /> : null}
          <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={{ padding: space.l, gap: space.m }}>
            <T variant="title" accessibilityRole="header">{title}</T>
            {body ? <T variant="body" muted>{body}</T> : null}
            {children}
          </ScrollView>
        </View>
      </KeyboardAvoidingView>
    </Modal>
  );
}

/** QR code rendered with plain Views (no SVG dependency); quiet zone of 4 modules. */
export function QRCode({ value, size = 184, label }: { value: string; size?: number; label: string }) {
  const { n, rows } = useMemo(() => {
    const bits = toQR(value);
    const n = Math.round(Math.sqrt(bits.length));
    const rows: boolean[][] = [];
    for (let y = 0; y < n; y++) { const r: boolean[] = []; for (let x = 0; x < n; x++) r.push(bits[y * n + x] === 1); rows.push(r); }
    return { n, rows };
  }, [value]);
  const cell = Math.max(2, Math.floor(size / (n + 8)));
  return (
    <View accessible accessibilityRole="image" accessibilityLabel={label} style={{ padding: cell * 4, backgroundColor: colors.white, alignSelf: 'center', borderRadius: radius.m, borderWidth: 1, borderColor: colors.hairline }}>
      {rows.map((r, y) => (
        <View key={y} style={{ flexDirection: 'row' }}>
          {r.map((on, x) => <View key={x} style={{ width: cell, height: cell, backgroundColor: on ? colors.text : colors.white }} />)}
        </View>
      ))}
    </View>
  );
}

/** Status chip with a tone looked up from a status → tone map; unknown statuses are neutral. Announced as "Status: …". */
export function StatusBadge<S extends string>({ status, text, tones }: { status: S; text: string; tones: Partial<Record<S, Tone>> }) {
  return <Badge text={text} tone={tones[status] ?? 'neutral'} />;
}

/** Leading list element: plain stroke glyph, no tinted backdrop (navy for meaning-neutral, slate when muted). Same as Avatar icon. */
export function LeadIcon({ name, muted, size = 22 }: { name: IconName; muted?: boolean; size?: number }) {
  return (
    <View style={{ minWidth: size + 6, alignItems: 'center' }} importantForAccessibility="no" accessibilityElementsHidden>
      <Ionicons name={name} size={size} color={muted ? colors.textMuted : colors.navy} />
    </View>
  );
}

/** Calendar leaf used as the leading element of appointment rows. */
export function DateLeaf({ day, month, muted }: { day: string; month: string; muted?: boolean }) {
  return (
    <View style={s.leaf} importantForAccessibility="no" accessibilityElementsHidden>
      <T variant="small" maxFontSizeMultiplier={1.2} style={{ color: colors.textMuted, fontWeight: '700', letterSpacing: 0.5 }}>{month}</T>
      <T variant="title" num maxFontSizeMultiplier={1.2} style={{ color: muted ? colors.textMuted : colors.navy }}>{day}</T>
    </View>
  );
}

/** Navy summary header for detail pages (title, subtitle, trailing chip). `icon` is accepted for call-site symmetry but not drawn. */
export function DetailHeader({ overline, title, subtitle, chip }: { overline?: string; title: string; subtitle?: string; chip?: ReactNode; icon?: IconName }) {
  return (
    <View style={s.header}>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.m }}>
        <View style={{ flex: 1 }}>
          {overline ? <T variant="small" style={{ color: colors.onNavyMuted, fontWeight: '600' }}>{overline}</T> : null}
          <T variant="title" style={{ color: colors.onNavy }} accessibilityRole="header">{title}</T>
          {subtitle ? <T variant="secondary" style={{ color: colors.onNavyMuted }}>{subtitle}</T> : null}
        </View>
      </View>
      {chip ? <View style={{ marginTop: space.m, alignSelf: 'flex-start' }}>{chip}</View> : null}
    </View>
  );
}

export type Mode = 'page' | 'inline';
/** Detail pages: content + sticky bottom action bar on phone; inside the iPad detail column the actions sit at the end. */
export function DetailFrame({ mode, actions, children, onRefresh }: { mode: Mode; actions?: ReactNode; children: ReactNode; onRefresh?: () => void }) {
  if (mode === 'page') return <Screen actionBar={actions || undefined} onRefresh={onRefresh}>{children}</Screen>;
  return <>{children}{actions ? <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.m }}>{actions}</View> : null}</>;
}

/** Fixed-column grid: every row has `per` equal-width, equal-height cells; a short last row is padded with spacers, never stretched. */
export function EqualRows({ per, children }: { per: number; children: ReactNode[] }) {
  const rows: ReactNode[][] = [];
  for (let i = 0; i < children.length; i += per) rows.push(children.slice(i, i + per));
  return (
    <View style={{ gap: space.m }}>
      {rows.map((r, i) => (
        <View key={i} style={{ flexDirection: 'row', gap: space.m, alignItems: 'stretch' }}>
          {r.map((c, j) => <View key={j} style={{ flex: 1, minWidth: 0, flexDirection: 'row' }}>{c}</View>)}
          {Array.from({ length: per - r.length }).map((_, j) => <View key={`s${j}`} style={{ flex: 1 }} />)}
        </View>
      ))}
    </View>
  );
}

/** Compact amount-due summary (no fixed min-height, so no empty band under the number). */
export function AmountDue({ label, value, paidText, owing, onPress }: { label: string; value: string; paidText: string; owing: boolean; onPress?: () => void }) {
  return (
    <Pressable onPress={onPress} disabled={!onPress} accessibilityRole={onPress ? 'button' : 'summary'} accessibilityLabel={`${label}: ${value}`}
      style={({ pressed }) => [s.amount, pressed && { backgroundColor: colors.bg }]}>
      <T variant="small" muted style={{ fontWeight: '600', letterSpacing: 0.6 }}>{label.toUpperCase()}</T>
      <T variant="largeTitle" num maxFontSizeMultiplier={MAX_FONT_SCALE} style={{ color: colors.navy }}>{value}</T>
      {owing ? null : <Badge text={paidText} tone="success" />}
    </Pressable>
  );
}

const s = StyleSheet.create({
  sheet: { borderTopLeftRadius: radius.l, borderTopRightRadius: radius.l, overflow: 'hidden', maxHeight: '90%', ...shadow.elevated },
  sheetWide: { alignSelf: 'center', width: '100%', maxWidth: 560, borderRadius: radius.l },
  grabber: { width: 36, height: 5, borderRadius: radius.pill, backgroundColor: colors.grabber, alignSelf: 'center', marginTop: space.s },
  leaf: { minWidth: 48, paddingVertical: space.xs, paddingHorizontal: space.xs, borderRadius: radius.m, borderWidth: 1, borderColor: colors.hairline, backgroundColor: colors.surface, alignItems: 'center', justifyContent: 'center' },
  amount: { backgroundColor: colors.surface, borderRadius: radius.l, borderWidth: 1, borderColor: colors.hairline, padding: space.l, gap: space.xs },
  header: { backgroundColor: colors.navy, borderRadius: radius.l, padding: space.l },
});
