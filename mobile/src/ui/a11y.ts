/**
 * Display accessibility: in-app text size (multiplied with the OS font scale, capped at MAX_FONT_SCALE overall) and high
 * contrast (7:1 token set, chips with borders; follows the OS "increase contrast" when the user has not chosen).
 * Module store (no provider needed) seeded from session prefs by AppProvider and changed from Settings.
 */
import { useEffect, useSyncExternalStore } from 'react';
import { AccessibilityInfo, useWindowDimensions } from 'react-native';
import { colors, highContrastColors, MAX_FONT_SCALE } from './theme';

export type TextSize = 'small' | 'default' | 'large' | 'xl';
export const TEXT_SIZES: Record<TextSize, number> = { small: 0.9, default: 1.0, large: 1.15, xl: 1.3 };

/** Cap for the OS multiplier so that app factor x OS scale never exceeds MAX_FONT_SCALE. */
export const osCap = (appScale: number, cap = MAX_FONT_SCALE) => Math.max(1, cap / appScale);
/** Effective scale on screen (what layouts must survive). */
export const effectiveScale = (appScale: number, osScale: number, cap = MAX_FONT_SCALE) => Math.min(cap, appScale * (osScale > 0 ? osScale : 1));
/** Layout switches to a single column / stacked rows from this effective scale. */
export const LARGE_TEXT = 1.6;

/** 7:1 on white/bg for text; darker hairlines and borders so edges and chips stay visible. */
export const HIGH_CONTRAST = highContrastColors;
const BASE = Object.fromEntries(Object.keys(HIGH_CONTRAST).map((k) => [k, (colors as Record<string, string>)[k]])) as typeof HIGH_CONTRAST;

type State = { textSize: TextSize; highContrast: boolean | null; osHighContrast: boolean };
let state: State = { textSize: 'default', highContrast: null, osHighContrast: false };
const subs = new Set<() => void>();
const emit = () => { Object.assign(colors, contrastOn() ? HIGH_CONTRAST : BASE); subs.forEach((f) => f()); };
export const contrastOn = (s: State = state) => (s.highContrast ?? s.osHighContrast);
export function setDisplay(p: Partial<State>) { state = { ...state, ...p }; emit(); }
export const getDisplay = () => state;
const subscribe = (f: () => void) => { subs.add(f); return () => { subs.delete(f); }; };

export function useDisplay() {
  const s = useSyncExternalStore(subscribe, getDisplay, getDisplay);
  const { fontScale } = useWindowDimensions();
  const app = TEXT_SIZES[s.textSize];
  return { ...s, appScale: app, osScale: fontScale, effective: effectiveScale(app, fontScale), large: effectiveScale(app, fontScale) >= LARGE_TEXT, contrast: contrastOn(s) };
}

/** Follows the OS contrast setting (Android high-text-contrast, iOS darker system colours) while the user has not chosen. */
export function useOsContrast() {
  useEffect(() => {
    const A = AccessibilityInfo as unknown as Record<string, ((...a: unknown[]) => unknown) | undefined>;
    const probe = A.isHighTextContrastEnabled ?? A.isDarkerSystemColorsEnabled;
    let alive = true;
    (probe?.() as Promise<boolean> | undefined)?.then((v) => { if (alive) setDisplay({ osHighContrast: !!v }); }).catch(() => undefined);
    const sub = (A.addEventListener?.('highTextContrastChanged', (v: unknown) => setDisplay({ osHighContrast: !!v })) ?? A.addEventListener?.('darkerSystemColorsChanged', (v: unknown) => setDisplay({ osHighContrast: !!v }))) as { remove?: () => void } | undefined;
    return () => { alive = false; sub?.remove?.(); };
  }, []);
}
