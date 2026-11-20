/** Pure helpers for "My shifts": local day / week / month windows, hour formatting and the calendar grid. */
import type { MyShift } from './api';

const day0 = (d: Date) => new Date(d.getFullYear(), d.getMonth(), d.getDate());
/** [start, end) of the device's local day. */
export function dayWindow(now: Date): { from: string; to: string } {
  const s = day0(now);
  const e = new Date(s); e.setDate(e.getDate() + 1);
  return { from: s.toISOString(), to: e.toISOString() };
}
/** ISO week (Monday first) containing `now`, local time. */
export function weekWindow(now: Date): { from: Date; to: Date } {
  const s = day0(now);
  s.setDate(s.getDate() - ((s.getDay() + 6) % 7));
  const e = new Date(s); e.setDate(e.getDate() + 7);
  return { from: s, to: e };
}
export function monthWindow(now: Date): { from: Date; to: Date } {
  return { from: new Date(now.getFullYear(), now.getMonth(), 1), to: new Date(now.getFullYear(), now.getMonth() + 1, 1) };
}
/** 450 -> "7 h 30" ; 480 -> "8 h". */
export function formatMinutes(m: number): string {
  const h = Math.floor(m / 60), r = m % 60;
  return r ? `${h} h ${String(r).padStart(2, '0')}` : `${h} h`;
}
export const ymd = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
/** The days of a window, each with the shifts that START on it (local date). */
export function calendarDays(from: Date, to: Date, shifts: readonly MyShift[]): { date: Date; key: string; shifts: MyShift[] }[] {
  const out: { date: Date; key: string; shifts: MyShift[] }[] = [];
  for (const d = new Date(from); d < to; d.setDate(d.getDate() + 1)) {
    const key = ymd(d);
    out.push({ date: new Date(d), key, shifts: shifts.filter((s) => ymd(new Date(s.startTime)) === key) });
  }
  return out;
}
export function timeRange(s: Pick<MyShift, 'startTime' | 'endTime'>, locale: string): string {
  const f = (iso: string) => new Date(iso).toLocaleTimeString(locale, { hour: '2-digit', minute: '2-digit' });
  return `${f(s.startTime)}–${f(s.endTime)}`;
}
export function dateLabel(iso: string, locale: string): string {
  return new Date(iso).toLocaleDateString(locale, { weekday: 'short', day: 'numeric', month: 'short' });
}

export type ShiftChip = { key: 'onShiftNow' | 'startsIn' | 'offToday' | 'shiftEnded'; tone: 'success' | 'info' | 'neutral'; minutes?: number };
/** Status chip of the home shift card: on shift now / starts in 2 h / shift ended / off today (no shift). */
export function shiftChip(s: Pick<MyShift, 'startTime' | 'endTime' | 'status'> | null | undefined, now: number): ShiftChip {
  if (!s) return { key: 'offToday', tone: 'neutral' };
  const a = Date.parse(s.startTime), b = Date.parse(s.endTime);
  if (s.status === 'active' || (s.status === 'scheduled' && now >= a && now < b)) return { key: 'onShiftNow', tone: 'success' };
  if (s.status === 'completed' || now >= b) return { key: 'shiftEnded', tone: 'neutral' };
  const min = Math.max(1, Math.round((a - now) / 60_000));
  return { key: 'startsIn', tone: 'info', minutes: min };
}
/** 45 -> "45 min", 130 -> "2 h", 3000 -> "2 d" / "2 j". */
export function formatIn(min: number, lang: 'en' | 'fr'): string {
  if (min < 60) return `${min} min`;
  if (min < 48 * 60) return `${Math.round(min / 60)} h`;
  return `${Math.round(min / 1440)} ${lang === 'fr' ? 'j' : 'd'}`;
}
