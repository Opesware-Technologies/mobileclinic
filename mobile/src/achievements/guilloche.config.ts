/**
 * Medicabria guilloché pattern system for the achievement share card: ALL tunable parameters in one place (owner may iterate on the look).
 * Ported from the reference generator (scratchpad guilloche/gen.py). Card units: story 1080×1920, square 1080×1080; captured at 2× (2160×3840 / 2160×2160).
 * Colours here are the card's own print palette (not app chrome tokens).
 */
export const CARD_COLORS = {
  navy: '#0E2F55',
  navyPanel: 'rgba(14,47,85,0.82)',
  teal: '#14A3A0',
  mint: '#8FE3DF',
  white: '#FFFFFF',
  photoFill: '#24507F',
  textSoft: '#C9D8EA',
  textBody: '#E6EFF8',
  textFoot: '#A9BCD3',
  panelBorder: 'rgba(143,227,223,0.3)',
  pillBorder: 'rgba(143,227,223,0.55)',
  photoHalo: 'rgba(20,163,160,0.55)',
} as const;

/** Which pattern layers are drawn (current direction: no border/frame, fine rosette behind the photo). */
export const LAYERS = { dna: false, rosette: true, ecgBorder: false, microText: false, hex: false } as const;
/** Classic serif for name and numbers (Cormorant Garamond when bundled; platform serif otherwise). */
export const CARD_FONTS = { serif: 'serif', sans: undefined as string | undefined } as const;

export const GUILLOCHE = {
  /** 1. DNA helix field (diagonal double helices with rungs). */
  dna: { strands: 26, spacing: 90, startY: -200, slope: 0.32, amplitude: 38, wavelength: 62, phaseStep: 0.4, step: 4, rungStep: 22, strandWidth: 1.1, strandOpacity: 0.24, rungWidth: 0.6, rungOpacity: 0.13 },
  /**
   * 2. Hypotrochoid rosette seal behind the photo. Each layer [R, r, d, opacity, colour]; the per-card seed perturbs r and d within ±jitter so every
   * card's seal is unique (and the parameters cannot be read back off a screenshot to forge another member's seal).
   */
  rosette: {
    layers: [[210, 47, 120, 0.55, 'teal'], [200, 31, 96, 0.4, 'mint'], [180, 53, 70, 0.35, 'white'], [230, 59, 40, 0.28, 'teal']] as const,
    jitterR: 6, jitterD: 14, samplesPerTurn: 0.1, strokeWidth: 0.8,
    ellipses: 72, ellipseRx: 250, ellipseRy: 96, ellipseOpacity: 0.07, ellipseWidth: 0.5,
  },
  /** 3. ECG border with MEDICABRIA microtext inside it. */
  ecg: {
    margin: 46, scale: 0.6, width: 1.6, opacity: 0.9,
    beat: [[0, 0], [30, 0], [6, -6], [6, 6], [4, 0], [5, -34], [5, 52], [5, -18], [8, 0], [14, -9], [14, 9], [30, 0]] as const,
    microText: 'MEDICABRIA·', microSize: 6.5, microSpacing: 1.2, microOpacity: 0.55, microInset: 14,
  },
  /** 4. Hex lattice under the stats. */
  hex: { rows: 9, cols: 12, x0: 110, y0: 1150, dx: 78, dy: 45, radius: 26, width: 0.6, opacity: 0.06 },
} as const;

/** Story layout (1080×1920 units), spacing from the reference card.html. Square layout is derived in ShareCard. */
export const STORY = { w: 1080, h: 1920, side: 96, topY: 110, photoCx: 540, photoCy: 500, photo: 300, whoY: 700, bigY: 930, gridY: 1170, msgY: 1530, footBottom: 100 } as const;
export const SQUARE = { w: 1080, h: 1080, side: 84, topY: 84, photoCx: 230, photoCy: 360, photo: 220 } as const;
/** Output pixels (highest resolution the share sheets accept well). */
export const CAPTURE = { story: { width: 2160, height: 3840 }, square: { width: 2160, height: 2160 } } as const;
