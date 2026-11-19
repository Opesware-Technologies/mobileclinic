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
