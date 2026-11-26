/**
 * Deterministic guilloché generator (TypeScript port of the reference gen.py). Pure: returns SVG path data only, so it is unit-testable and renders
 * the same on every device. Seeded per staff member + period + share code: the rosette seal differs on every card.
 */
import { CARD_COLORS, GUILLOCHE, LAYERS } from './guilloche.config';

export interface Stroke { d: string; stroke: string; width: number; opacity: number }
export interface Pattern { strokes: Stroke[]; microPath: string; microText: string; rosetteCenter: { x: number; y: number } }

/** FNV-1a 32-bit hash of the seed text. */
export function hashSeed(s: string): number {
  let h = 0x811c9dc5;
  for (let i = 0; i < s.length; i++) { h ^= s.charCodeAt(i); h = Math.imul(h, 0x01000193) >>> 0; }
  return h >>> 0;
}

/** mulberry32 PRNG: deterministic floats in [0, 1). */
export function rng(seed: number): () => number {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

const f = (n: number) => n.toFixed(1);
function poly(pts: [number, number][]): string { return 'M' + pts.map(([x, y]) => `${f(x)},${f(y)}`).join(' L'); }
const colour = (c: 'teal' | 'mint' | 'white') => (c === 'white' ? CARD_COLORS.white : c === 'teal' ? CARD_COLORS.teal : CARD_COLORS.mint);

function ecgLine(length: number): [number, number][] {
  const pts: [number, number][] = [];
  let x = 0;
  while (x < length) for (const [dx, dy] of GUILLOCHE.ecg.beat) { x += dx; pts.push([x, dy]); }
  return pts.filter(([px]) => px <= length);
}

/** The whole background pattern for a card of w×h units; the rosette is centred at (cx, cy). */
export function generatePattern(seedText: string, w: number, h: number, cx: number, cy: number, opts: { hexY0?: number } = {}): Pattern {
  const r = rng(hashSeed(seedText));
  const strokes: Stroke[] = [];
  // 1 DNA field
  const D = GUILLOCHE.dna;
  const strands = Math.ceil((h + 400) / D.spacing);
  if (LAYERS.dna) for (let k = 0; k < Math.max(strands, D.strands * h / 1920); k++) {
    const y0 = D.startY + k * D.spacing;
    for (const ph of [0, Math.PI]) {
      const pts: [number, number][] = [];
      for (let i = 0; i <= w + 220; i += D.step) { const x = i - 100; pts.push([x, y0 + x * D.slope + D.amplitude * Math.sin(x / D.wavelength + ph + k * D.phaseStep)]); }
      strokes.push({ d: poly(pts), stroke: ph === 0 ? CARD_COLORS.teal : CARD_COLORS.mint, width: D.strandWidth, opacity: D.strandOpacity });
    }
    let rungs = '';
    for (let i = 0; i <= w + 220; i += D.rungStep) {
      const x = i - 100, a = x / D.wavelength + k * D.phaseStep;
      rungs += `M${f(x)},${f(y0 + x * D.slope + D.amplitude * Math.sin(a))} L${f(x)},${f(y0 + x * D.slope + D.amplitude * Math.sin(a + Math.PI))} `;
    }
    strokes.push({ d: rungs.trim(), stroke: CARD_COLORS.mint, width: D.rungWidth, opacity: D.rungOpacity });
  }
  // 2 rosette seal (hypotrochoids, seeded)
  const R = GUILLOCHE.rosette;
  if (LAYERS.rosette) for (const [RR, r0, d0, op, col] of R.layers) {
    const rr = Math.max(17, Math.round(r0 + (r() * 2 - 1) * R.jitterR));
    const dd = d0 + (r() * 2 - 1) * R.jitterD;
    const rot = r() * Math.PI * 2;
    const pts: [number, number][] = [];
    const n = Math.floor(2 * Math.PI * rr * 12);
    for (let t = 0; t <= n; t++) {
      const a = t * R.samplesPerTurn / 12 * 1.2;
      const x = (RR - rr) * Math.cos(a) + dd * Math.cos(((RR - rr) / rr) * a);
      const y = (RR - rr) * Math.sin(a) - dd * Math.sin(((RR - rr) / rr) * a);
      pts.push([cx + x * Math.cos(rot) - y * Math.sin(rot), cy + x * Math.sin(rot) + y * Math.cos(rot)]);
    }
    strokes.push({ d: poly(pts), stroke: colour(col), width: R.strokeWidth, opacity: op });
  }
  let ell = '';
  for (let i = 0; i < R.ellipses; i++) {
    const a = (i * Math.PI) / (R.ellipses / 2);
    const pts: [number, number][] = [];
    for (let s = 0; s <= 48; s++) {
      const u = (s / 48) * Math.PI * 2, x = R.ellipseRx * Math.cos(u), y = R.ellipseRy * Math.sin(u);
      pts.push([cx + x * Math.cos(a) - y * Math.sin(a), cy + x * Math.sin(a) + y * Math.cos(a)]);
    }
    ell += poly(pts) + ' ';
  }
  if (LAYERS.rosette) strokes.push({ d: ell.trim(), stroke: CARD_COLORS.mint, width: R.ellipseWidth, opacity: R.ellipseOpacity });
  // 3 ECG border
  const E = GUILLOCHE.ecg, m = E.margin;
  if (LAYERS.ecgBorder) {
  strokes.push({ d: poly(ecgLine(w - 2 * m).map(([x, dy]) => [x + m, m + dy * E.scale])), stroke: CARD_COLORS.teal, width: E.width, opacity: E.opacity });
  strokes.push({ d: poly(ecgLine(w - 2 * m).map(([x, dy]) => [x + m, h - m - dy * E.scale])), stroke: CARD_COLORS.teal, width: E.width, opacity: E.opacity });
  strokes.push({ d: poly(ecgLine(h - 2 * m).map(([y, dy]) => [m + dy * E.scale, y + m])), stroke: CARD_COLORS.teal, width: E.width, opacity: E.opacity });
  strokes.push({ d: poly(ecgLine(h - 2 * m).map(([y, dy]) => [w - m - dy * E.scale, y + m])), stroke: CARD_COLORS.teal, width: E.width, opacity: E.opacity });
  }
  // 4 hex lattice
  const X = GUILLOCHE.hex;
  let hex = '';
  const y0 = opts.hexY0 ?? X.y0;
  if (LAYERS.hex) for (let row = 0; row < X.rows; row++) for (let col = 0; col < X.cols; col++) {
    const hx = X.x0 + col * X.dx + (row % 2) * (X.dx / 2), hy = y0 + row * X.dy;
    if (hx > w - X.x0 + X.dx || hy > h) continue;
    const pts: [number, number][] = [];
    for (let i = 0; i < 7; i++) pts.push([hx + X.radius * Math.cos((Math.PI / 3) * i + Math.PI / 6), hy + X.radius * Math.sin((Math.PI / 3) * i + Math.PI / 6)]);
    hex += poly(pts) + ' ';
  }
  if (hex) strokes.push({ d: hex.trim(), stroke: CARD_COLORS.mint, width: X.width, opacity: X.opacity });
  const i = E.microInset;
  const perimeter = 2 * (w + h - 4 * (m + i));
  const micro = E.microText.repeat(Math.ceil(perimeter / (E.microText.length * (E.microSize * 0.62 + E.microSpacing))) + 2);
  return { strokes, microPath: `M${m + i},${m + i} H${w - m - i} V${h - m - i} H${m + i} Z`, microText: micro, rosetteCenter: { x: cx, y: cy } };
}
