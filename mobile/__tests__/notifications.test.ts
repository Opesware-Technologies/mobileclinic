/** Header bell: badge cap, screen-reader label (EN/FR), and the patient feed built from existing portal feeds. */
import { badgeText, patientFeed, patientUnread } from '../src/notifications/logic';
import { bellLabel, notifEn, notifFr } from '../src/notifications/strings';
import { staffTabsFor } from '../src/auth/roles';

const L = { newResult: 'New result', newImaging: 'New imaging result', visitSoon: 'Upcoming visit', billDue: 'Bill to pay', sentReminder: 'Reminder' };
const now = Date.parse('2026-11-20T10:00:00Z');

describe('bell badge', () => {
  it('hides at zero, counts to 9, then caps at 9+', () => {
    expect(badgeText(0)).toBeNull();
    expect(badgeText(undefined)).toBeNull();
    expect(badgeText(3)).toBe('3');
    expect(badgeText(9)).toBe('9');
    expect(badgeText(10)).toBe('9+');
    expect(badgeText(250)).toBe('9+');
  });
  it('announces the unread count in both languages', () => {
    expect(bellLabel('en', 3)).toBe('Notifications, 3 unread');
    expect(bellLabel('fr', 3)).toBe('Notifications, 3 non lues');
    expect(bellLabel('en', 0)).toBe('Notifications');
  });
  it('has EN/FR parity', () => {
    expect(Object.keys(notifFr).sort()).toEqual(Object.keys(notifEn).sort());
    for (const v of Object.values(notifFr)) expect(v.trim()).not.toBe('');
  });
});

describe('patient feed (no portal inbox: built from existing feeds)', () => {
  const items = patientFeed({
    messages: [{ id: 'm1', subject: 'Your visit', from: 'Care team', sentAt: '2026-11-19T10:00:00Z', body: '', read: false }, { id: 'm2', subject: 'Old', from: 'x', sentAt: '2026-11-01T10:00:00Z', body: '', read: true }],
    results: [{ id: 'r1', testName: 'FBC', releasedAt: '2026-11-18T10:00:00Z', observations: [], seen: false }, { id: 'r2', testName: 'CRP', releasedAt: '2026-11-18T10:00:00Z', observations: [], seen: true }],
    appointments: [{ id: 'a1', startsAt: '2026-11-21T09:00:00Z', visitType: 'Follow-up', status: 'booked' }, { id: 'a2', startsAt: '2026-12-21T09:00:00Z', visitType: 'Later', status: 'booked' }],
    invoices: [{ id: 'b1', invoiceNumber: 'INV-1', status: 'issued', totalAmount: 10, paidAmount: 0, balanceDue: 10, currency: 'XAF', issuedAt: '2026-11-10T00:00:00Z', lines: [], payments: [] }],
    sent: [{ id: 's1', type: 'appointment_reminder', channel: 'sms', message: 'Reminder: visit tomorrow', status: 'sent', createdAt: '2026-11-19T08:00:00Z' }],
  }, L, now);
  it('lists unread first, then visits within 48 h, bills due and sent reminders', () => {
    expect(items.map((x) => x.key)).toEqual(['m-m1', 'r-r1', 'a-a1', 's-s1', 'b-b1']);
    expect(items.find((x) => x.kind === 'sent')!.route).toBeNull();
  });
  it('counts only unread messages and unopened results', () => expect(patientUnread(items)).toBe(2));
});

describe('bell is the single entry point', () => {
  it('no role gets an Inbox tab just for notifications', () => {
    for (const r of ['triage_nurse', 'pharmacist', 'cashier', 'lab_technician', 'radiographer'] as const) expect(staffTabsFor([r])).not.toContain('inbox');
    expect(staffTabsFor(['clinician'])).toContain('inbox');
  });
});

import { en as enS, fr as frS } from '../src/i18n/strings';
import { pen, pfr } from '../src/patient/strings';
describe('Health Chats naming', () => {
  it('patient sees Health Chats / Discussions santé, never "Messages"', () => {
    expect(pen.messages).toBe('Health Chats'); expect(pfr.messages).toBe('Discussions santé');
    expect(pen.inbox).toBe('Health Chats'); expect(pen.compose).toBe('New health chat'); expect(pfr.compose).toBe('Nouvelle discussion santé');
  });
  it('has the message.* notification titles in EN and FR', () => {
    for (const k of ['msg_message_new', 'msg_message_urgent', 'msg_message_stat', 'msg_message_consult', 'msg_message_break_glass'] as const) { expect(enS[k]).toBeTruthy(); expect(frS[k]).toBeTruthy(); }
  });
});
