import type { Lang } from '../i18n';
import type { Period } from './api';
import { achText } from './strings';

/** Card period text (e.g. "November 2026", "Q4 2026", "Week of 16 Nov 2026") in the clinic time zone. */
export function periodLabel(lang: Lang, period: Period, fromIso: string, zone: string): string {
  const d = new Date(fromIso);
  const loc = lang === 'fr' ? 'fr-FR' : 'en-GB';
  const part = (o: Intl.DateTimeFormatOptions) => { try { return new Intl.DateTimeFormat(loc, { timeZone: zone, ...o }).format(d); } catch { return new Intl.DateTimeFormat(loc, o).format(d); } };
  const year = part({ year: 'numeric' });
  if (period === 'month') { const s = part({ month: 'long', year: 'numeric' }); return s.charAt(0).toUpperCase() + s.slice(1); }
  if (period === 'quarter') return achText(lang, 'cardPeriod_quarter', { q: Math.floor((Number(part({ month: 'numeric' })) - 1) / 3) + 1, year });
  if (period === 'year') return achText(lang, 'cardPeriod_year', { year });
  return achText(lang, 'cardPeriod_week', { date: part({ day: 'numeric', month: 'short', year: 'numeric' }) });
}

export const heroLabel = (lang: Lang, period: Period) => achText(lang, `heroLabel_${period}`);

/** "+3", "−2" or "same" vs the previous period. */
export function delta(lang: Lang, now: number, prev: number): string {
  const d = now - prev;
  return d === 0 ? achText(lang, 'same') : d > 0 ? achText(lang, 'up', { n: d }) : achText(lang, 'down', { n: -d });
}
