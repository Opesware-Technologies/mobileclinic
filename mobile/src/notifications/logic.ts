/** Pure helpers of the header bell and the patient notification feed (no React, unit-tested). */
import type { Appointment, ImagingResult, Invoice, LabResult, Message } from '../patient/types';

/** Badge text: nothing at 0, the count up to 9, then "9+". */
export function badgeText(n: number | null | undefined): string | null {
  if (!n || n < 1) return null;
  return n > 9 ? '9+' : String(n);
}

export interface PortalNote { id: string; type: string; channel: string; message: string; status: string; createdAt: string }

export type PatientFeedKind = 'message' | 'result' | 'imaging' | 'visit' | 'bill' | 'sent';
export interface PatientFeedItem { key: string; kind: PatientFeedKind; at: string; unread: boolean; title: string; subtitle?: string; route: string | null }

/**
 * The patient's in-app notifications. The portal has no per-user inbox with read state, so the feed is built from the
 * existing feeds: unread care-team messages, results not yet opened, visits in the next 48 h, unpaid bills, and the
 * reminders the clinic sent (SMS / push log: informational, never "unread").
 */
export function patientFeed(src: {
  messages?: Message[]; results?: LabResult[]; imaging?: ImagingResult[]; appointments?: Appointment[]; invoices?: Invoice[]; sent?: PortalNote[];
}, label: { newResult: string; newImaging: string; visitSoon: string; billDue: string; sentReminder: string }, now = Date.now()): PatientFeedItem[] {
  const out: PatientFeedItem[] = [];
  for (const m of src.messages ?? []) if (!m.read && !m.outgoing) out.push({ key: `m-${m.id}`, kind: 'message', at: m.sentAt, unread: true, title: m.subject, subtitle: m.from, route: `/(patient)/message/${m.id}` });
  for (const r of src.results ?? []) if (r.seen === false) out.push({ key: `r-${r.id}`, kind: 'result', at: r.releasedAt, unread: true, title: label.newResult, subtitle: r.testName, route: `/(patient)/result/${r.id}` });
  for (const r of src.imaging ?? []) if (r.seen === false) out.push({ key: `i-${r.id}`, kind: 'imaging', at: r.signedAt, unread: true, title: label.newImaging, subtitle: r.studyType, route: '/(patient)/(tabs)/records' });
  for (const a of src.appointments ?? []) {
    const t = new Date(a.startsAt).getTime();
    if ((a.status === 'booked' || a.status === 'requested') && t > now && t - now < 48 * 3600_000) out.push({ key: `a-${a.id}`, kind: 'visit', at: a.startsAt, unread: false, title: label.visitSoon, subtitle: a.visitType, route: `/(patient)/appointment/${a.id}` });
  }
  for (const b of src.invoices ?? []) if (b.balanceDue > 0 && b.status !== 'void' && b.status !== 'paid') out.push({ key: `b-${b.id}`, kind: 'bill', at: b.dueAt ?? b.issuedAt, unread: false, title: label.billDue, subtitle: b.invoiceNumber, route: `/(patient)/bill/${b.id}` });
  for (const n of src.sent ?? []) out.push({ key: `s-${n.id}`, kind: 'sent', at: n.createdAt, unread: false, title: n.message || label.sentReminder, subtitle: undefined, route: null });
  return out.sort((a, b) => Number(b.unread) - Number(a.unread) || b.at.localeCompare(a.at));
}

/** Unread count of the patient bell: unread messages + results not yet opened. */
export const patientUnread = (items: readonly PatientFeedItem[]) => items.filter((x) => x.unread).length;
