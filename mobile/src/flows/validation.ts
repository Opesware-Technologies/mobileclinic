/** Form validation that returns translated messages with the unit in the message (never a bare "0–130"). */
import type { Lang } from '../i18n';
import { flowText } from './strings';

export interface IntRange { min: number; max: number; unitKey?: 'yearsShort' }

/** null when empty (the required check is separate) or valid; otherwise the localised range message. */
export function intRangeError(raw: string, r: IntRange, lang: Lang): string | null {
  const v = raw.trim();
  if (v === '') return null;
  const n = Number(v);
  if (!/^\d+$/.test(v) || !Number.isInteger(n) || n < r.min || n > r.max) {
    return flowText(lang, 'rangeError', { min: r.min, max: r.max, unit: r.unitKey ? flowText(lang, r.unitKey) : '' });
  }
  return null;
}

export function lengthError(raw: string, max: number, lang: Lang): string | null {
  return raw.length > max ? flowText(lang, 'tooLong', { max }) : null;
}

/** Field label with the required marker; the accessible label says "required" in words. */
export function requiredLabel(label: string, lang: Lang): { label: string; a11y: string } {
  return { label: `${label} *`, a11y: `${label}, ${flowText(lang, 'required').toLowerCase()}` };
}

/** Exact date of birth: a real calendar date, not in the future, at most 130 years ago. */
export function dobError(raw: string, lang: Lang, today: Date = new Date()): string | null {
  const v = raw.trim();
  if (v === '') return null;
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(v);
  const d = m ? new Date(Date.UTC(+m[1]!, +m[2]! - 1, +m[3]!)) : null;
  const real = !!d && d.getUTCFullYear() === +m![1]! && d.getUTCMonth() === +m![2]! - 1 && d.getUTCDate() === +m![3]!;
  if (!real || d!.getTime() > today.getTime() || today.getUTCFullYear() - d!.getUTCFullYear() > 130) return flowText(lang, 'dobInvalid');
  return null;
}

/** Estimated year of birth (approximate DOB). */
export function yearError(raw: string, lang: Lang, today: Date = new Date()): string | null {
  const v = raw.trim();
  if (v === '') return null;
  const max = today.getUTCFullYear();
  const min = max - 130;
  return /^\d{4}$/.test(v) && +v >= min && +v <= max ? null : flowText(lang, 'yearInvalid', { min, max });
}

/** Whole years between a YYYY-MM-DD date and today (UTC). */
export function ageFrom(dob: string, today: Date = new Date()): number {
  const [y, m, d] = dob.split('-').map(Number) as [number, number, number];
  let a = today.getUTCFullYear() - y;
  if (today.getUTCMonth() + 1 < m || (today.getUTCMonth() + 1 === m && today.getUTCDate() < d)) a -= 1;
  return Math.max(0, a);
}

export const phoneOk = (v: string) => /^\+?[0-9][0-9 ()-]{5,28}$/.test(v.trim());
