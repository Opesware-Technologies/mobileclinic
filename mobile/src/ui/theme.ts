/**
 * "Medicabria Clinical" design tokens (binding plan: scratchpad MOBILE_DESIGN_PLAN.md).
 *
 * Appearance stance (D-09): the app is LIGHT ONLY in this release. app.config.ts sets `userInterfaceStyle: 'light'`, the root layout
 * forces a dark status bar, and every colour on screen comes from these tokens (`npm run audit:ui` and src/ui/__tests__/tokens.test.ts
 * reject raw hex/rgba literals in src/ui). Dark mode = a second `colors` object with the same keys; nothing else has to change.
 * Navy = authority, teal = action; status colours only for meaning and always paired with an icon + label.
 */
import { Platform } from 'react-native';

export const colors = {
  navy: '#10345F',
  teal: '#008F8C',
  tealText: '#00706E', // AA for teal text on white
  tealTint: '#E6F4F3',
  navyTint: '#E9EEF5',
  white: '#FFFFFF',
  bg: '#F7F8FA',
  surface: '#FFFFFF',
  surfaceSolid: '#FFFFFF',
  hairline: '#E4E8EE',
  text: '#101828',
  textMuted: '#475467', // AA on white and on bg
  danger: '#B42318', dangerBg: '#FEF3F2',
  warning: '#93370D', warningBg: '#FFFAEB',
  success: '#067647', successBg: '#ECFDF3',
  info: '#175CD3', infoBg: '#EFF8FF',
  /** control borders (inputs, secondary buttons, chips) */
  border: '#D0D5DD',
  /** neutral fill: segmented track, skeletons, neutral chip */
  fill: '#EEF1F4',
  neutralBg: '#F2F4F7',
  /** non-critical priority edge (urgent, amber) */
  urgent: '#DC6803',
  /** decorative glyphs on empty states, sheet grabber */
  iconMuted: '#98A2B3',
  grabber: '#C4CBD6',
  /** modal backdrop */
  scrim: 'rgba(16,24,40,0.4)',
  /** disabled filled buttons */
  navyDisabled: 'rgba(16,52,95,0.4)',
  dangerDisabled: 'rgba(180,35,24,0.4)',
  /** text and hairlines on the navy hero / detail header */
  onNavy: '#FFFFFF',
  onNavyMuted: '#DCE5F1',
  onNavyBorder: 'rgba(255,255,255,0.6)',
  /** Android fallback for glass chrome */
  glassFallback: 'rgba(255,255,255,0.97)',
};

/** High contrast token overrides (>= 7:1 text on white and bg; darker hairlines / borders so chips and cards keep visible edges). */
export const highContrastColors = {
  text: '#000000', textMuted: '#1D2939', tealText: '#004A48', hairline: '#667085', border: '#344054', iconMuted: '#344054',
  danger: '#7A1A11', warning: '#5C2006', success: '#03482B', info: '#0B3A86',
};

const family = Platform.select({ ios: 'System', android: 'sans-serif', default: undefined });
const familyMedium = Platform.select({ ios: 'System', android: 'sans-serif-medium', default: undefined });

/** 34 large title · 22 title · 17 body · 15 secondary · 13 caption (minimum). */
export const type = {
  largeTitle: { fontFamily: family, fontSize: 34, lineHeight: 41, fontWeight: '700' as const, letterSpacing: 0.2 },
  title: { fontFamily: family, fontSize: 22, lineHeight: 28, fontWeight: '700' as const },
  heading: { fontFamily: familyMedium, fontSize: 17, lineHeight: 22, fontWeight: '600' as const },
  body: { fontFamily: family, fontSize: 17, lineHeight: 22, fontWeight: '400' as const },
  label: { fontFamily: familyMedium, fontSize: 15, lineHeight: 20, fontWeight: '600' as const },
  secondary: { fontFamily: family, fontSize: 15, lineHeight: 20, fontWeight: '400' as const },
  small: { fontFamily: family, fontSize: 13, lineHeight: 18, fontWeight: '400' as const },
};
export const tabular = { fontVariant: ['tabular-nums' as const] };

/** 8-pt grid; margins 16 phone / 24 iPad. */
export const space = { xs: 4, s: 8, m: 12, l: 16, xl: 24, xxl: 32 };
/** card 16 · button/input 12 · small 8 · pill. */
export const radius = { s: 8, m: 12, l: 16, pill: 999, button: 12, input: 12, card: 16 };
export const MIN_TOUCH = 44;
export const BUTTON_HEIGHT = 50;
export const MAX_FONT_SCALE = 2.0; // OS text size x in-app Text size, honoured up to 2.0x overall; layouts stack / go single-column from 1.6x (src/ui/a11y.ts)
export const COMPACT_BREAKPOINT = 360;
export const WIDE_BREAKPOINT = 768;
export const XWIDE_BREAKPOINT = 1100;

/** ONE subtle neutral shadow level for cards. No glow: black only, small radius, Android elevation <= 2. */
export const shadow = {
  card: Platform.select({
    ios: { shadowColor: '#000000', shadowOpacity: 0.05, shadowRadius: 2, shadowOffset: { width: 0, height: 1 } },
    android: { elevation: 1 },
    default: { boxShadow: '0 1px 2px rgba(0,0,0,0.05)' } as object,
  }),
  /** second level: sheets and popovers only (still neutral, blur <= 4 px). */
  elevated: Platform.select({
    ios: { shadowColor: '#000000', shadowOpacity: 0.08, shadowRadius: 4, shadowOffset: { width: 0, height: 2 } },
    android: { elevation: 2 },
    default: { boxShadow: '0 2px 4px rgba(0,0,0,0.08)' } as object,
  }),
};
/** Motion: 200–300 ms, no bounce; replaced by a fade/none when the OS asks to reduce motion (see src/ui/motion.ts). */
export const motion = { short: 200, medium: 250, long: 300 };
