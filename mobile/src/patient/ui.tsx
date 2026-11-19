/**
 * Patient-only building blocks not in the shared library (src/ui): bottom Sheet on glass chrome, SplitView for
 * iPad list + detail, QR code, result flag chip, list state wrapper and a date block. Candidates to promote to src/ui.
 */
import Ionicons from '@expo/vector-icons/Ionicons';
import { toQR } from 'toqr';
import { useMemo, type ReactNode } from 'react';
import { KeyboardAvoidingView, Modal, Platform, Pressable, ScrollView, StyleSheet, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { ApiProblem } from '../api/problem';
import { Badge, Card, Empty, GlassBackground, NotAvailable, OfflineNote, ProblemView, Screen, Skeleton, T, useWide, type Tone } from '../ui/components';
import { colors, radius, space, shadow } from '../ui/theme';
import { usePT, type PKey } from './strings';
import type { AppointmentStatus, Flag, InvoiceStatus, Prescription } from './types';

/** 404 without a problem type, or 501: the server does not offer this endpoint yet. */
export const isUnavailable = (e: unknown) => e instanceof ApiProblem && (e.status === 501 || (e.status === 404 && !e.problem.type));

/** Loading skeleton · instructive empty · error with retry · "not available yet" · data. Cached data stays visible offline. */
export function ListState<T>({ q, empty, emptyIcon, what, children, rows }: {
  q: { data?: { items: T[] }; error: unknown; isPending: boolean; refetch: () => unknown }; empty: string; emptyIcon?: keyof typeof Ionicons.glyphMap; what?: string;
  children: (items: T[]) => ReactNode; rows?: number;
}) {
  if (q.data) return q.data.items.length === 0 ? <>{q.error ? <OfflineNote /> : null}<Card><Empty text={empty} icon={emptyIcon} /></Card></> : <>{q.error ? <OfflineNote /> : null}{children(q.data.items)}</>;
  if (q.error) return isUnavailable(q.error) ? <NotAvailable what={what} /> : <ProblemView error={q.error} onRetry={() => q.refetch()} />;
  return <Card><Skeleton rows={rows ?? 3} /></Card>;
}

/** iPad (>= 768 pt): list column + detail column side by side. Phone: list only (detail is pushed). */
export function SplitView({ list, detail }: { list: ReactNode; detail: ReactNode }) {
  const wide = useWide();
  if (!wide) return <>{list}</>;
  return (
    <View style={{ flexDirection: 'row', gap: space.xl, alignItems: 'flex-start' }}>
      <View style={{ flex: 5, gap: space.l, minWidth: 0 }}>{list}</View>
      <View style={{ flex: 7, gap: space.l, minWidth: 0 }}>{detail}</View>
    </View>
  );
}
export function SelectPrompt() {
  const { t } = usePT();
  return <Card><Empty icon="reader-outline" text={t('selectItem')} /></Card>;
}

/** Bottom sheet: glass chrome, grabber, title, consequence text, then the form/actions. Closes on backdrop tap. */
export function Sheet({ visible, onClose, title, body, children }: { visible: boolean; onClose: () => void; title: string; body?: string; children: ReactNode }) {
  const insets = useSafeAreaInsets();
  const wide = useWide();
  const { t } = usePT();
  return (
    <Modal visible={visible} transparent animationType="slide" onRequestClose={onClose} statusBarTranslucent>
      <KeyboardAvoidingView behavior={Platform.OS === 'ios' ? 'padding' : undefined} style={{ flex: 1, justifyContent: wide ? 'center' : 'flex-end' }}>
        <Pressable style={[StyleSheet.absoluteFill, { backgroundColor: 'rgba(16,24,40,0.4)' }]} onPress={onClose} accessibilityRole="button" accessibilityLabel={t('close')} />
        <View accessibilityViewIsModal style={[s.sheet, wide && s.sheetWide, { paddingBottom: Math.max(insets.bottom, space.l) }]}>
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

export function FlagBadge({ flag }: { flag: Flag }) {
  const { t } = usePT();
  const m: Record<Flag, [string, Tone]> = { H: [`H · ${t('high')}`, 'warning'], L: [`L · ${t('low')}`, 'warning'], HH: [`HH · ${t('critHigh')}`, 'danger'], LL: [`LL · ${t('critLow')}`, 'danger'], N: [t('normal'), 'success'] };
  const [text, tone] = m[flag];
  return <Badge text={text} tone={tone} />;
}

const APPT: Record<AppointmentStatus, Tone> = { requested: 'info', booked: 'success', checked_in: 'info', completed: 'neutral', cancelled: 'neutral', no_show: 'warning', rescheduled: 'neutral' };
export function ApptBadge({ status }: { status: AppointmentStatus }) {
  const { t } = usePT();
  return <Badge text={t(`st_${status}` as PKey)} tone={APPT[status] ?? 'neutral'} />;
}
const INV: Record<InvoiceStatus, Tone> = { issued: 'warning', partially_paid: 'warning', paid: 'success', void: 'neutral', overdue: 'danger' };
export function InvoiceBadge({ status }: { status: InvoiceStatus }) {
  const { t } = usePT();
  return <Badge text={t(`inv_${status}` as PKey)} tone={INV[status] ?? 'neutral'} />;
}
const RX: Record<Prescription['status'], Tone> = { active: 'success', dispensed: 'info', completed: 'neutral', stopped: 'neutral' };
export function RxBadge({ status }: { status: Prescription['status'] }) {
  const { t } = usePT();
  return <Badge text={t(`rx_${status}` as PKey)} tone={RX[status] ?? 'neutral'} />;
}

/** Leading list icon: plain stroke glyph, no tinted backdrop (navy for meaning-neutral, slate when muted). */
export function LeadIcon({ name, muted }: { name: keyof typeof Ionicons.glyphMap; muted?: boolean }) {
  return (
    <View style={{ width: 28, alignItems: 'center' }} importantForAccessibility="no" accessibilityElementsHidden>
      <Ionicons name={name} size={22} color={muted ? colors.textMuted : colors.navy} />
    </View>
  );
}

/** Calendar leaf used as the leading element of appointment rows. */
export function DateLeaf({ day, month, muted }: { day: string; month: string; muted?: boolean }) {
  return (
    <View style={s.leaf} importantForAccessibility="no" accessibilityElementsHidden>
      <T variant="small" style={{ color: colors.textMuted, fontWeight: '700', letterSpacing: 0.5 }}>{month}</T>
      <T variant="title" num style={{ color: muted ? colors.textMuted : colors.navy, lineHeight: 26 }}>{day}</T>
    </View>
  );
}

/** Navy summary header for detail pages (title, subtitle, trailing chip). */
/** `icon` is accepted for call-site symmetry but not drawn: no decorative glyphs on the header band. */
export function DetailHeader({ overline, title, subtitle, chip }: { overline?: string; title: string; subtitle?: string; chip?: ReactNode; icon?: keyof typeof Ionicons.glyphMap }) {
  return (
    <View style={s.header}>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.m }}>
        <View style={{ flex: 1 }}>
          {overline ? <T variant="small" style={{ color: '#C9D6E8', fontWeight: '600' }}>{overline}</T> : null}
          <T variant="title" style={{ color: colors.white }} accessibilityRole="header">{title}</T>
          {subtitle ? <T variant="secondary" style={{ color: '#DCE5F1' }}>{subtitle}</T> : null}
        </View>
      </View>
      {chip ? <View style={{ marginTop: space.m, alignSelf: 'flex-start' }}>{chip}</View> : null}
    </View>
  );
}

const s = StyleSheet.create({
  sheet: { borderTopLeftRadius: radius.l, borderTopRightRadius: radius.l, overflow: 'hidden', maxHeight: '90%', ...shadow.raised },
  sheetWide: { alignSelf: 'center', width: '100%', maxWidth: 560, borderRadius: radius.l },
  grabber: { width: 36, height: 5, borderRadius: 3, backgroundColor: '#C4CBD6', alignSelf: 'center', marginTop: space.s },
  leaf: { minWidth: 48, paddingVertical: space.xs, paddingHorizontal: space.xs, borderRadius: radius.m, borderWidth: 1, borderColor: colors.hairline, backgroundColor: colors.surface, alignItems: 'center', justifyContent: 'center' },
  amount: { backgroundColor: colors.surface, borderRadius: radius.l, borderWidth: 1, borderColor: colors.hairline, padding: space.l, gap: space.xs },
  header: { backgroundColor: colors.navy, borderRadius: radius.l, padding: space.l },
});

export type Mode = 'page' | 'inline';
/** Detail pages: content + sticky bottom action bar on phone; inside the iPad detail column the actions sit at the end. */
export function DetailFrame({ mode, actions, children, onRefresh }: { mode: Mode; actions?: ReactNode; children: ReactNode; onRefresh?: () => void }) {
  if (mode === 'page') return <Screen actionBar={actions || undefined} onRefresh={onRefresh}>{children}</Screen>;
  return <>{children}{actions ? <View style={{ flexDirection: 'row', gap: space.m }}>{actions}</View> : null}</>;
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
      <T variant="largeTitle" num style={{ color: colors.navy }}>{value}</T>
      {owing ? null : <Badge text={paidText} tone="success" />}
    </Pressable>
  );
}
