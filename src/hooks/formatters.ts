/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Language-aware display formatting. FR dates are dd/mm/yyyy; EN uses en-GB (dd/mm/yyyy too, unambiguous for the clinics
 * we serve). Numbers go through Intl.NumberFormat (FR: comma decimal, narrow no-break space thousands).
 */
export const localeFor = (language?: string) => (language === 'fr' ? 'fr-FR' : 'en-GB');

function toDate(v: string | number | Date | null | undefined): Date | null {
  if (v === null || v === undefined || v === '') return null;
  // A bare yyyy-mm-dd is a calendar date: read it as local midnight, never shifted by the UTC offset.
  if (typeof v === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(v)) {
    const [y, m, d] = v.split('-').map(Number);
    return new Date(y, m - 1, d);
  }
  const d = v instanceof Date ? v : new Date(v);
  return Number.isNaN(d.getTime()) ? null : d;
}

export function formatDate(v: string | number | Date | null | undefined, language?: string): string {
  const d = toDate(v);
  if (!d) return typeof v === 'string' ? v : '';
  return new Intl.DateTimeFormat(localeFor(language), { day: '2-digit', month: '2-digit', year: 'numeric' }).format(d);
}

export function formatDateTime(v: string | number | Date | null | undefined, language?: string): string {
  const d = toDate(v);
  if (!d) return typeof v === 'string' ? v : '';
  return new Intl.DateTimeFormat(localeFor(language), { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' }).format(d);
}

export function formatNumber(n: number | null | undefined, language?: string, options?: Intl.NumberFormatOptions): string {
  if (n === null || n === undefined || Number.isNaN(n)) return '';
  return new Intl.NumberFormat(localeFor(language), options).format(n);
}

/** Value for <input type="datetime-local"> from a Date, in local time (yyyy-MM-ddTHH:mm). */
export function toDateTimeLocalValue(d: Date = new Date()): string {
  const p = (x: number) => String(x).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}`;
}

/** Today as yyyy-MM-dd in local time (for date inputs' max). */
export function todayIso(d: Date = new Date()): string { return toDateTimeLocalValue(d).slice(0, 10); }
