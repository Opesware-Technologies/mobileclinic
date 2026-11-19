import type { Lang } from '../i18n';
import type { Flag, Observation } from './types';

const loc = (l: Lang) => (l === 'fr' ? 'fr-CM' : 'en-GB');
/** XAF has no minor unit; tabular digits and a narrow no-break space group thousands in both languages. */
export function money(n: number, lang: Lang, currency = 'XAF') {
  const s = Math.round(n).toString().replace(/\B(?=(\d{3})+(?!\d))/g, ' ');
  return `${s} ${currency === 'XAF' ? 'FCFA' : currency}`;
}
export function date(iso: string, lang: Lang) {
  return new Date(iso).toLocaleDateString(loc(lang), { day: 'numeric', month: 'short', year: 'numeric' });
}
export function dateTime(iso: string, lang: Lang) {
  const d = new Date(iso);
  return `${d.toLocaleDateString(loc(lang), { weekday: 'short', day: 'numeric', month: 'short' })} · ${d.toLocaleTimeString(loc(lang), { hour: '2-digit', minute: '2-digit' })}`;
}
export function dayParts(iso: string, lang: Lang) {
  const d = new Date(iso);
  return { day: String(d.getDate()), month: d.toLocaleDateString(loc(lang), { month: 'short' }).replace('.', '').toUpperCase(), time: d.toLocaleTimeString(loc(lang), { hour: '2-digit', minute: '2-digit' }) };
}
/** Server flag wins; otherwise derived from the numeric reference range. */
export function flagOf(o: Observation): Flag {
  if (o.flag) return o.flag;
  const v = Number(String(o.value).replace(',', '.'));
  if (Number.isFinite(v)) {
    if (o.refHigh != null && v > o.refHigh) return 'H';
    if (o.refLow != null && v < o.refLow) return 'L';
  }
  return 'N';
}
export function rangeText(o: Observation) {
  if (o.refText) return o.refText;
  if (o.refLow != null && o.refHigh != null) return `${o.refLow}–${o.refHigh}${o.unit ? ` ${o.unit}` : ''}`;
  if (o.refHigh != null) return `≤ ${o.refHigh}${o.unit ? ` ${o.unit}` : ''}`;
  if (o.refLow != null) return `≥ ${o.refLow}${o.unit ? ` ${o.unit}` : ''}`;
  return '—';
}
export const VERIFY_BASE = 'https://medicabria.com/verify/';
export const verifyLink = (code: string) => `${VERIFY_BASE}${encodeURIComponent(code.trim())}`;
/** Cameroon mobile numbers: 9 digits starting with 6, optional +237 / 237 prefix. Returns E.164 or null. */
export function normaliseMsisdn(raw: string): string | null {
  const d = raw.replace(/[^\d]/g, '').replace(/^00/, '');
  const local = d.startsWith('237') && d.length === 12 ? d.slice(3) : d;
  return /^6\d{8}$/.test(local) ? `+237${local}` : null;
}
export function isFutureDate(s: string) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(s)) return false;
  const d = new Date(`${s}T23:59:59`);
  return !Number.isNaN(d.getTime()) && d.getTime() > Date.now();
}
