/** Light-only design tokens. Navy/teal brand; colour carries status only. All text colours pass WCAG AA on the surfaces. */
export const colors = {
  navy: '#10345F',
  teal: '#008F8C',
  tealText: '#00706E', // AA on white/near-white for small text
  white: '#FFFFFF',
  bg: '#EEF1F5',
  surface: 'rgba(255,255,255,0.72)',
  surfaceSolid: '#FFFFFF',
  hairline: 'rgba(16,52,95,0.14)',
  text: '#13202E',
  textMuted: '#4A5868',
  danger: '#B42318',
  warning: '#8A5300',
  success: '#106B3C',
  info: '#10345F',
  dangerBg: '#FDECEA',
  warningBg: '#FFF4E0',
  successBg: '#E7F5EC',
  infoBg: '#E8EEF6',
};

export const type = {
  title: { fontSize: 24, lineHeight: 30, fontWeight: '700' as const },
  heading: { fontSize: 19, lineHeight: 25, fontWeight: '600' as const },
  body: { fontSize: 16, lineHeight: 22, fontWeight: '400' as const },
  label: { fontSize: 15, lineHeight: 20, fontWeight: '600' as const },
  small: { fontSize: 13, lineHeight: 18, fontWeight: '400' as const },
};

export const space = { xs: 4, s: 8, m: 12, l: 16, xl: 24, xxl: 32 };
export const radius = { s: 8, m: 12, l: 16 };
export const MIN_TOUCH = 44;
export const MAX_FONT_SCALE = 1.4;
export const WIDE_BREAKPOINT = 768;
