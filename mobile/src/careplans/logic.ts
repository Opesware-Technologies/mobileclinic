/** Pure care-plan helpers (unit tested). No clinical threshold lives here: bands come only from verified template targets. */
import type { DayRule, Enrolment, Point, Trend, VisitStatus } from './api';

export const WEEKDAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'] as const;

/** "Every Tuesday at 09:00" / "Le 12 de chaque mois à 09:00" from the day rule (null rule = not set yet). */
export function yourDay(rule: DayRule | null, lang: 'en' | 'fr'): string | null {
  if (!rule) return null;
  if (rule.monthDay) return lang === 'fr' ? `Le ${rule.monthDay} de chaque mois à ${rule.time}` : `Day ${rule.monthDay} of every month at ${rule.time}`;
  if (!rule.weekday) return null;
  const i = WEEKDAYS.indexOf(rule.weekday as (typeof WEEKDAYS)[number]);
  if (i < 0) return null;
  const en = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'][i]!;
  const fr = ['lundi', 'mardi', 'mercredi', 'jeudi', 'vendredi', 'samedi', 'dimanche'][i]!;
  return lang === 'fr' ? `Chaque ${fr} à ${rule.time}` : `Every ${en} at ${rule.time}`;
}

/** Band only when the server says the targets are verified; otherwise the UI shows "verification required" and no band. */
export function band(t: Trend): { low: number; high: number } | null {
  if (t.verificationRequired || t.targetLow === null || t.targetHigh === null) return null;
  return { low: t.targetLow, high: t.targetHigh };
}

export function numericPoints(t: Trend): Point[] { return t.points.filter((p) => typeof p.valueNum === 'number'); }

/** Sparkline geometry (0..1) for the numeric points; empty when fewer than two values. */
export function sparkline(t: Trend): { x: number; y: number }[] {
  const pts = numericPoints(t);
  if (pts.length < 2) return [];
  const vs = pts.map((p) => p.valueNum as number);
  const b = band(t);
  const lo = Math.min(...vs, ...(b ? [b.low] : [])), hi = Math.max(...vs, ...(b ? [b.high] : []));
  const span = hi - lo || 1;
  return pts.map((p, i) => ({ x: i / (pts.length - 1), y: 1 - ((p.valueNum as number) - lo) / span }));
}

export const OPEN: Enrolment['status'][] = ['pending_acceptance', 'pending_payment', 'active', 'paused'];
export const isOpen = (e: Enrolment) => OPEN.includes(e.status);

export const VISIT_TONE: Record<VisitStatus, 'info' | 'success' | 'warning' | 'danger' | 'neutral'> = {
  planned: 'neutral', booked: 'info', attended: 'success', missed: 'danger', excused: 'neutral', cancelled: 'neutral',
};

/** XAF, no decimals. */
export function xaf(n: number | null, lang: 'en' | 'fr'): string | null {
  if (n === null || n === undefined) return null;
  return `${new Intl.NumberFormat(lang === 'fr' ? 'fr-FR' : 'en-GB', { maximumFractionDigits: 0 }).format(n)} XAF`;
}

/** The facility banner text in the user's language, falling back to the other language, else null (the app shows its own non-emergency notice). */
export function pick(en: string | null, fr: string | null, lang: 'en' | 'fr'): string | null { return (lang === 'fr' ? fr ?? en : en ?? fr) || null; }
