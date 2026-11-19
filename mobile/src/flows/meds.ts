/**
 * Read-only medication views for the chart Meds tab: a history timeline (orders joined to their administrations) and the PRN (as-needed) status.
 * The minimum interval comes ONLY from the order (`prnMinIntervalMinutes`); when the order does not carry one, nothing is computed and the screen says so.
 * Administering (PRN included) happens in the eMAR flow, which runs the five-rights checks.
 */
import type { EmarOrder, EmarTask } from '../api/types';

/** Order fields the server may add for PRN orders (optional until the eMAR order carries them). */
export type MedOrder = EmarOrder & { prn?: boolean | null; prnMinIntervalMinutes?: number | null; prnIndication?: string | null };

export interface TimelineEntry { task: EmarTask; order: MedOrder | undefined; at: string }

/** Newest first; given/held/refused/omitted use the time it happened, scheduled ones the scheduled time. */
export function medicationTimeline(tasks: readonly EmarTask[], orders: ReadonlyMap<string, MedOrder>): TimelineEntry[] {
  return tasks
    .map((task) => ({ task, order: orders.get(task.orderId), at: (task.status !== 'scheduled' && task.administeredAt) || task.scheduledAt }))
    .sort((a, b) => (a.at < b.at ? 1 : a.at > b.at ? -1 : a.task.id < b.task.id ? 1 : -1));
}

export interface PrnStatus { order: MedOrder; lastGivenAt: string | null; minIntervalMinutes: number | null; nextAllowedAt: string | null; allowedNow: boolean | null }

/** PRN status per PRN order: last given time from its administrations; next allowed = last given + the order's minimum interval. */
export function prnStatuses(orders: readonly MedOrder[], tasks: readonly EmarTask[], now: Date = new Date()): PrnStatus[] {
  return orders.filter((o) => o.prn === true).map((order) => {
    const given = tasks.filter((t) => t.orderId === order.id && t.status === 'given' && t.administeredAt).map((t) => t.administeredAt!).sort();
    const lastGivenAt = given.length ? given[given.length - 1]! : null;
    const iv = typeof order.prnMinIntervalMinutes === 'number' && order.prnMinIntervalMinutes > 0 ? order.prnMinIntervalMinutes : null;
    if (iv == null) return { order, lastGivenAt, minIntervalMinutes: null, nextAllowedAt: null, allowedNow: null };
    if (!lastGivenAt) return { order, lastGivenAt, minIntervalMinutes: iv, nextAllowedAt: null, allowedNow: true };
    const next = new Date(new Date(lastGivenAt).getTime() + iv * 60_000);
    return { order, lastGivenAt, minIntervalMinutes: iv, nextAllowedAt: next.toISOString(), allowedNow: now.getTime() >= next.getTime() };
  });
}

export function formatInterval(minutes: number, units: { h: string; min: string }): string {
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  return h && m ? `${h} ${units.h} ${m} ${units.min}` : h ? `${h} ${units.h}` : `${m} ${units.min}`;
}
