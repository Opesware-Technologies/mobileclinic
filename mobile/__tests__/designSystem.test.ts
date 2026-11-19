/** Design-system guards: one locale-aware formatter (D-08) and tokens-only styling in the shared library (D-07). */
import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { formatDate, formatMoney, formatNumber, formatTime, relative } from '../src/ui/format';
import { money } from '../src/patient/format';

const at = new Date(2026, 10, 19, 14, 5, 37); // Thu 19 Nov 2026 14:05:37 local

describe('formatDate / formatTime follow the app language, never show seconds', () => {
  it('time has no seconds in either language', () => {
    expect(formatTime(at, 'en')).toBe('14:05');
    expect(formatTime(at, 'fr')).toBe('14:05');
  });
  it('date and dateTime are localised by app language, not the device', () => {
    expect(formatDate(at, 'en', 'date')).toMatch(/19 Nov 2026/);
    expect(formatDate(at, 'fr', 'date')).toMatch(/19 nov/);
    expect(formatDate(at, 'fr', 'dateTime')).toMatch(/^Jeu.*19.*nov.* · 14:05$/);
    expect(formatDate(at, 'en', 'dateTime')).not.toMatch(/:37/);
  });
  it('long form is sentence case (no all-caps hero)', () => {
    expect(formatDate(at, 'en', 'long')).toBe('Thursday 19 November');
    expect(formatDate(at, 'fr', 'long')).toBe('Jeudi 19 novembre');
  });
  it('relative under 24 h, then falls back to day + time', () => {
    const now = at.getTime();
    expect(relative(new Date(now - 30_000), 'en', now)).toBe('just now');
    expect(relative(new Date(now - 5 * 60_000), 'fr', now)).toBe('il y a 5 min');
    expect(relative(new Date(now - 3 * 3600_000), 'en', now)).toBe('3 h ago');
    expect(formatDate(new Date(now - 3 * 86_400_000), 'en', 'relative', now)).toMatch(/ · \d\d:\d\d$/);
  });
  it('bad or missing input renders an em dash, never "Invalid Date"', () => {
    expect(formatDate(undefined, 'en')).toBe('—');
    expect(formatDate('nope', 'fr', 'dateTime')).toBe('—');
  });
});

describe('numbers and FCFA', () => {
  it('groups thousands and adds FCFA (no minor unit)', () => {
    expect(formatMoney(15000, 'en')).toBe('15\u202F000\u00A0FCFA');
    expect(formatMoney(1234567.6, 'fr')).toBe('1\u202F234\u202F568\u00A0FCFA');
    expect(money(5000, 'en')).toBe(formatMoney(5000, 'en'));
    expect(formatMoney(10, 'en', 'EUR')).toBe('10\u00A0EUR');
  });
  it('decimal separator follows the language', () => {
    expect(formatNumber(36.6, 'fr', 1)).toBe('36,6');
    expect(formatNumber(36.6, 'en', 1)).toBe('36.6');
  });
});

describe('tokens only in src/ui (D-07)', () => {
  const dir = join(__dirname, '../src/ui');
  const files = readdirSync(dir).filter((f) => /\.tsx?$/.test(f) && f !== 'theme.ts');
  it.each(files)('%s has no raw colour literals or ad-hoc radii', (f) => {
    const src = readFileSync(join(dir, f), 'utf8').replace(/\/\*[\s\S]*?\*\/|\/\/.*$/gm, '');
    expect(src.match(/['"]#[0-9a-fA-F]{3,8}['"]|rgba?\(/g) ?? []).toEqual([]);
    expect(src.match(/borderRadius: \d+/g) ?? []).toEqual([]);
    expect(src).not.toMatch(/allowFontScaling=\{false\}/);
  });
  it('the patient building blocks are re-exports of the shared library (one source)', () => {
    const ui = readFileSync(join(__dirname, '../src/patient/ui.tsx'), 'utf8');
    expect(ui).toMatch(/from '\.\.\/ui\/patterns'/);
    expect(ui).not.toMatch(/function (Sheet|SplitView|ListState|DetailFrame|LeadIcon)\b/);
  });
});
