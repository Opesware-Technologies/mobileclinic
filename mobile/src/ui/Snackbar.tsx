/**
 * App-wide snackbar (D-18): one host mounted in the root layout, `useSnackbar()` anywhere below it.
 * Reversible actions use `withUndo(text, commit)`: the change is applied (committed) only when the snackbar times out or is dismissed,
 * and tapping Undo cancels it, so no "un-do" endpoint is needed. Announced to screen readers; fades instead of sliding under Reduce Motion.
 */
import Ionicons from '@expo/vector-icons/Ionicons';
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { AccessibilityInfo, Animated, Pressable, StyleSheet, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { useI18n } from '../i18n';
import { T, type Tone } from './components';
import { useReduceMotion } from './motion';
import { colors, motion, MIN_TOUCH, radius, shadow, space } from './theme';

export interface SnackOptions {
  text: string;
  tone?: Tone;
  /** e.g. t('undo'); shown as a text button. */
  actionLabel?: string;
  onAction?: () => void;
  /** Called once when the snackbar goes away without the action being tapped (timeout, dismiss, or replaced by another). */
  onExpire?: () => void;
  durationMs?: number;
}
interface Ctx { show: (o: SnackOptions) => void; withUndo: (text: string, commit: () => void) => void; dismiss: () => void }

const noop: Ctx = { show: () => undefined, withUndo: (_t, commit) => commit(), dismiss: () => undefined };
const SnackCtx = createContext<Ctx>(noop);
export const useSnackbar = () => useContext(SnackCtx);

export const SNACK_MS = 4000;
export const UNDO_MS = 6000;

const ICON: Record<Tone, keyof typeof Ionicons.glyphMap> = { neutral: 'information-circle', info: 'information-circle', success: 'checkmark-circle', warning: 'warning', danger: 'alert-circle' };

export function SnackbarProvider({ children }: { children: ReactNode }) {
  const { t } = useI18n();
  const [cur, setCur] = useState<(SnackOptions & { id: number }) | null>(null);
  const curRef = useRef<typeof cur>(null);
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const seq = useRef(0);

  const finish = useCallback((acted: boolean) => {
    const c = curRef.current;
    if (timer.current) { clearTimeout(timer.current); timer.current = null; }
    curRef.current = null;
    setCur(null);
    if (!c) return;
    if (acted) c.onAction?.(); else c.onExpire?.();
  }, []);

  const show = useCallback((o: SnackOptions) => {
    finish(false); // a new message commits the previous one
    const next = { ...o, id: ++seq.current };
    curRef.current = next;
    setCur(next);
    AccessibilityInfo.announceForAccessibility?.(o.actionLabel ? `${o.text}. ${o.actionLabel}` : o.text);
    timer.current = setTimeout(() => finish(false), o.durationMs ?? (o.actionLabel ? UNDO_MS : SNACK_MS));
  }, [finish]);

  const withUndo = useCallback((text: string, commit: () => void) => {
    show({ text, tone: 'success', actionLabel: t('undo'), onAction: () => undefined, onExpire: commit });
  }, [show, t]);

  useEffect(() => () => { if (timer.current) clearTimeout(timer.current); curRef.current?.onExpire?.(); }, []);

  const value = useMemo(() => ({ show, withUndo, dismiss: () => finish(false) }), [show, withUndo, finish]);
  return (
    <SnackCtx.Provider value={value}>
      {children}
      {cur ? <SnackView key={cur.id} o={cur} onAction={() => finish(true)} onDismiss={() => finish(false)} /> : null}
    </SnackCtx.Provider>
  );
}

function SnackView({ o, onAction, onDismiss }: { o: SnackOptions; onAction: () => void; onDismiss: () => void }) {
  const { t } = useI18n();
  const insets = useSafeAreaInsets();
  const reduce = useReduceMotion();
  const [anim] = useState(() => new Animated.Value(0));
  useEffect(() => { Animated.timing(anim, { toValue: 1, duration: reduce ? 0 : motion.short, useNativeDriver: false }).start(); }, [anim, reduce]);
  const tone = o.tone ?? 'neutral';
  const fg = tone === 'danger' ? colors.danger : tone === 'warning' ? colors.warning : tone === 'success' ? colors.success : colors.navy;
  const translateY = reduce ? 0 : anim.interpolate({ inputRange: [0, 1], outputRange: [16, 0] });
  return (
    <View pointerEvents="box-none" style={[StyleSheet.absoluteFill, { justifyContent: 'flex-end', paddingBottom: insets.bottom + 72, paddingHorizontal: space.l }]}>
      <Animated.View accessibilityLiveRegion="polite" accessibilityRole="alert" testID="snackbar"
        style={[s.bar, { opacity: anim, transform: [{ translateY }] }]}>
        <Ionicons name={ICON[tone]} size={20} color={fg} />
        <T variant="secondary" style={{ flex: 1, color: colors.text }}>{o.text}</T>
        {o.actionLabel ? (
          <Pressable onPress={onAction} accessibilityRole="button" accessibilityLabel={o.actionLabel} hitSlop={8} style={s.action}>
            <T variant="label" style={{ color: colors.tealText }}>{o.actionLabel}</T>
          </Pressable>
        ) : null}
        <Pressable onPress={onDismiss} accessibilityRole="button" accessibilityLabel={t('dismiss')} hitSlop={8} style={s.action}>
          <Ionicons name="close" size={20} color={colors.textMuted} />
        </Pressable>
      </Animated.View>
    </View>
  );
}

const s = StyleSheet.create({
  bar: {
    width: '100%', maxWidth: 560, alignSelf: 'center', flexDirection: 'row', alignItems: 'center', gap: space.m,
    backgroundColor: colors.surface, borderColor: colors.hairline, borderWidth: 1, borderRadius: radius.m, paddingLeft: space.l, paddingRight: space.xs,
    minHeight: MIN_TOUCH + space.s, ...shadow.elevated,
  },
  action: { minHeight: MIN_TOUCH, minWidth: MIN_TOUCH, alignItems: 'center', justifyContent: 'center', paddingHorizontal: space.s },
});
