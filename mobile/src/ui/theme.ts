/**
 * "Medicabria Clinical" design tokens (binding plan: scratchpad MOBILE_DESIGN_PLAN.md). Light only.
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
export const radius = { s: 8, m: 12, l: 16 };
export const MIN_TOUCH = 44;
export const BUTTON_HEIGHT = 50;
export const MAX_FONT_SCALE = 2; // Dynamic Type up to accessibility sizes, capped so layouts never break
export const WIDE_BREAKPOINT = 768;
export const XWIDE_BREAKPOINT = 1100;

/** Two soft neutral elevation levels (no coloured glow). */
export const shadow = {
  card: Platform.select({
    ios: { shadowColor: '#101828', shadowOpacity: 0.06, shadowRadius: 6, shadowOffset: { width: 0, height: 1 } },
    android: { elevation: 1 },
    default: { boxShadow: '0 1px 3px rgba(16,24,40,0.08)' } as object,
  }),
  raised: Platform.select({
    ios: { shadowColor: '#101828', shadowOpacity: 0.1, shadowRadius: 16, shadowOffset: { width: 0, height: 4 } },
    android: { elevation: 4 },
    default: { boxShadow: '0 4px 16px rgba(16,24,40,0.10)' } as object,
  }),
};
