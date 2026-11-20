/**
 * The ONE place that turns dates, times, numbers and money into text (D-08). Every formatter takes the APP language, never
 * the device locale, so a French UI never shows English dates. Times never show seconds.
 *   date      19 nov. 2026 / 19 Nov 2026
 *   dateTime  jeu. 19 nov. · 14:05 / Thu 19 Nov · 14:05
 *   time      14:05
 *   long      jeudi 19 novembre / Thursday 19 November (sentence case, for the home hero)
 *   relative  "il y a 5 min" / "5 min ago" under 24 h, then dateTime
 */
import type { Lang } from '../i18n';

export type DateStyle = 'date' | 'dateTime' | 'time' | 'long' | 'relative';

export const localeOf = (lang: Lang) => (lang === 'fr' ? 'fr-CM' : 'en-GB');

const toDate = (v: string | number | Date | null | undefined): Date | null => {
  if (v === null || v === undefined || v === '') return null;
  const d = v instanceof Date ? v : new Date(v);
  return Number.isNaN(d.getTime()) ? null : d;
};
const sentence = (s: string) => (s ? s[0]!.toUpperCase() + s.slice(1) : s);

export function formatTime(v: string | number | Date | null | undefined, lang: Lang): string {
  const d = toDate(v);
  if (!d) return '—';
  return d.toLocaleTimeString(localeOf(lang), { hour: '2-digit', minute: '2-digit', hour12: false });
}

/** "5 min ago" for the last 24 h (lists); older items fall back to day + time. */
export function relative(d: Date, lang: Lang, now = Date.now()): string | null {
  const s = Math.round((now - d.getTime()) / 1000);
  if (s < 0 || s >= 86_400) return null;
  if (s < 60) return lang === 'fr' ? "à l'instant" : 'just now';
  const m = Math.floor(s / 60);
  if (m < 60) return lang === 'fr' ? `il y a ${m} min` : `${m} min ago`;
  const h = Math.floor(m / 60);
  return lang === 'fr' ? `il y a ${h} h` : `${h} h ago`;
}

export function formatDate(v: string | number | Date | null | undefined, lang: Lang, style: DateStyle = 'date', now = Date.now()): string {
  const d = toDate(v);
  if (!d) return '—';
  const loc = localeOf(lang);
  switch (style) {
    case 'time': return formatTime(d, lang);
    case 'long': return sentence(d.toLocaleDateString(loc, { weekday: 'long', day: 'numeric', month: 'long' }));
    case 'dateTime': return `${sentence(d.toLocaleDateString(loc, { weekday: 'short', day: 'numeric', month: 'short' }))} · ${formatTime(d, lang)}`;
    case 'relative': return relative(d, lang, now) ?? formatDate(d, lang, 'dateTime');
    default: return d.toLocaleDateString(loc, { day: 'numeric', month: 'short', year: 'numeric' });
  }
}

/** Grouped integer/decimal with a narrow no-break space for thousands in both languages (FR convention, unambiguous in EN). */
export function formatNumber(n: number | null | undefined, lang: Lang, digits = 0): string {
  if (n === null || n === undefined || !Number.isFinite(n)) return '—';
  const fixed = Math.abs(n).toFixed(digits);
  const [int, dec] = fixed.split('.');
  const grouped = int!.replace(/\B(?=(\d{3})+(?!\d))/g, ' ');
  return `${n < 0 ? '-' : ''}${grouped}${dec ? (lang === 'fr' ? ',' : '.') + dec : ''}`;
}

/** XAF has no minor unit: "15 000 FCFA". Other currencies keep their ISO code. */
export function formatMoney(n: number | null | undefined, lang: Lang, currency = 'XAF'): string {
  if (n === null || n === undefined || !Number.isFinite(n)) return '—';
  return `${formatNumber(Math.round(n), lang)} ${currency === 'XAF' ? 'FCFA' : currency}`;
}
