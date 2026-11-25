/** Text size: app factor x OS scale capped at 2.0; from 1.6x rows stack, key/values stack, tiles go single-column; nothing clinical is clamped. */
import './mocks';
import { act } from 'react';
import { render, text } from './harness';
import { effectiveScale, osCap, setDisplay, TEXT_SIZES } from '../../ui/a11y';
import { colors, highContrastColors } from '../../ui/theme';
import { Grid, KeyValue, Row, Section, Stat } from '../../ui/components';
import { TodayShiftTile } from '../../shifts/ui';

let mockFontScale = 1;
jest.mock('react-native-web/dist/exports/useWindowDimensions', () => {
  const actual = jest.requireActual('react-native-web/dist/exports/useWindowDimensions').default;
  return { __esModule: true, default: () => ({ ...actual(), fontScale: mockFontScale }) };
});
jest.mock('../../shifts/api', () => ({ ...jest.requireActual('../../shifts/api'), shiftEndpoints: () => ({ today: async () => ({ shift: null }), myShifts: async () => ({ items: [], nextCursor: null }) }) }));

const Screenful = () => (
  <>
    <Section><Row title="Amina Test (demo patient with a long name)" subtitle="DEMO-0001 · 34 y" right={<span>Critical</span>} onPress={() => undefined} /></Section>
    <Section><KeyValue k="Ward / unit" v="Paediatric emergency and observation unit" /></Section>
    <Grid><Stat label="Queue waiting" value="12" /><Stat label="Doses due" value="4" /></Grid>
  </>
);
const style = (sel: string) => (document.querySelector(sel) as HTMLElement | null)?.getAttribute('style') ?? '';

describe('text scale', () => {
  afterEach(() => { mockFontScale = 1; act(() => setDisplay({ textSize: 'default', highContrast: null })); });
  it('caps app x OS at 2.0', () => {
    expect(effectiveScale(TEXT_SIZES.xl, 2)).toBe(2);
    expect(effectiveScale(TEXT_SIZES.large, 1)).toBeCloseTo(1.15);
    expect(osCap(TEXT_SIZES.xl)).toBeCloseTo(2 / 1.3);
    expect(osCap(TEXT_SIZES.small)).toBeCloseTo(2 / 0.9);
  });
  for (const scale of [1, 1.4, 2]) {
    it(`renders key content at OS scale ${scale} (390 pt), clinical names never clamped`, async () => {
      mockFontScale = scale;
      await render(<Screenful />, { width: 390 });
      expect(text()).toContain('Amina Test (demo patient with a long name)');
      expect(text()).toContain('Paediatric emergency and observation unit');
      expect(document.body.innerHTML).not.toMatch(/-webkit-line-clamp/);
      const stacked = scale >= 1.6;
      const stats = [...document.querySelectorAll('[aria-label^="Queue waiting"]')] as HTMLElement[];
      const st = stats[0]!.getAttribute('style') ?? '';
      if (stacked) expect(st).toMatch(/flex-basis: 100%/); else expect(st).not.toMatch(/flex-basis: 100%/);
    });
  }
  it('in-app Extra large enlarges text (17 -> 22.1 pt body)', async () => {
    act(() => setDisplay({ textSize: 'xl' }));
    await render(<Row title="Body text" />, { width: 390 });
    const el = [...document.querySelectorAll('div')].find((d) => d.textContent === 'Body text' && !d.children.length) as HTMLElement;
    const css = [...document.styleSheets].flatMap((sh) => [...sh.cssRules].map((r) => r.cssText)).join('\n') + (el.getAttribute('style') ?? '');
    expect(css).toMatch(/font-size: 22\.1px/);
  });
  it('high contrast swaps tokens to the 7:1 set and back', () => {
    const before = colors.textMuted;
    act(() => setDisplay({ highContrast: true }));
    expect(colors.textMuted).toBe(highContrastColors.textMuted);
    act(() => setDisplay({ highContrast: false }));
    expect(colors.textMuted).toBe(before);
  });
  it('home shift card still renders at 2.0', async () => {
    mockFontScale = 2;
    await render(<TodayShiftTile />, { width: 320 });
    expect(text()).toContain('Off today');
  });
});
