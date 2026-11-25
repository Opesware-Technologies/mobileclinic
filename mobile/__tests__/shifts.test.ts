import { createApiClient } from '../src/api/client';
import { shiftEndpoints, type MyShift, type MyShiftDetail } from '../src/shifts/api';
import { calendarDays, dayWindow, formatMinutes, monthWindow, weekWindow } from '../src/shifts/logic';
import { shiftEn, shiftFr, shiftText, validDate } from '../src/shifts/strings';
import { ensureNotificationChannels } from '../src/push';
import { routeFor } from '../src/ui/notifications';
import { canOpen } from '../src/auth/roles';
import { en, fr } from '../src/i18n/strings';

jest.mock('../src/shifts/ui', () => ({}));

function recorder(body: unknown = {}) {
  const calls: { url: string; method: string; headers: Record<string, string>; body?: string }[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    calls.push({ url, method: String(init.method), headers: init.headers as Record<string, string>, body: init.body as string | undefined });
    return new Response(JSON.stringify(body), { status: 200 });
  }) as unknown as typeof fetch;
  let n = 0;
  return { calls, se: shiftEndpoints(createApiClient({ baseUrl: 'https://h', getAccessToken: async () => 't', refreshAccessToken: async () => null, fetchImpl }), () => `k${++n}`) };
}
const shift: MyShift = { id: 's 1', facilityId: 'F1', startTime: '2031-03-01T08:00:00Z', endTime: '2031-03-01T16:00:00Z', role: 'nurse', assignedArea: 'Ward 3', status: 'scheduled', version: 4 };

describe('my shifts API wiring', () => {
  it('reads own shifts and sends Idempotency-Key + If-Match on writes', async () => {
    const { calls, se } = recorder({ items: [] });
    await se.myShifts({ when: 'upcoming' });
    await se.today('2031-03-01T00:00:00.000Z', '2031-03-02T00:00:00.000Z');
    await se.clockIn(shift);
    await se.requestSwap('s 1', { kind: 'cover', targetUserId: 'u2' });
    await se.requestTimeOff({ startDate: '2031-04-01', endDate: '2031-04-02' });
    expect(calls.map((c) => `${c.method} ${c.url}`)).toEqual([
      'GET https://h/api/v1/workforce/my-shifts?when=upcoming&limit=30',
      'GET https://h/api/v1/workforce/my-shifts/today?from=2031-03-01T00%3A00%3A00.000Z&to=2031-03-02T00%3A00%3A00.000Z',
      'POST https://h/api/v1/workforce/my-shifts/s%201/clock-in',
      'POST https://h/api/v1/workforce/my-shifts/s%201/swap-requests',
      'POST https://h/api/v1/workforce/my-time-off',
    ]);
    expect(calls[2]!.headers['If-Match']).toBe('4');
    expect(calls[2]!.headers['Idempotency-Key']).toBe('k1');
    expect(JSON.parse(calls[2]!.body!).deviceTime).toMatch(/^\d{4}-/);
    expect(calls.slice(2).every((c) => !!c.headers['Idempotency-Key'])).toBe(true);
  });
});

describe('my shifts logic', () => {
  it('builds local windows and formats hours', () => {
    const now = new Date(2031, 2, 5, 14, 0); // Wednesday
    const w = weekWindow(now);
    expect(w.from.getDay()).toBe(1);
    expect((w.to.getTime() - w.from.getTime()) / 86400000).toBeCloseTo(7, 0);
    expect(monthWindow(now).from.getDate()).toBe(1);
    const d = dayWindow(now);
    expect(new Date(d.from).getHours()).toBe(0);
    expect(formatMinutes(480)).toBe('8 h');
    expect(formatMinutes(455)).toBe('7 h 35');
    const days = calendarDays(w.from, w.to, [{ ...shift, startTime: new Date(2031, 2, 5, 8).toISOString() }]);
    expect(days).toHaveLength(7);
    expect(days.filter((x) => x.shifts.length)).toHaveLength(1);
  });
  it('validates dates', () => {
    expect(validDate('2031-02-28')).toBe(true);
    expect(validDate('2031-02-30')).toBe(false);
    expect(validDate('31-02-01')).toBe(false);
  });
});

describe('strings, routes and roles', () => {
  it('has every string in EN and FR', () => {
    expect(Object.keys(shiftFr).sort()).toEqual(Object.keys(shiftEn).sort());
    expect(shiftText('fr', 'late', { n: 12 })).toBe('En retard de 12 min');
    for (const k of ['msg_shift_reminder', 'msg_shift_swap_requested', 'msg_shift_clock_in_reminder', 'msg_time_off_approved'] as const) { expect(en[k]).toBeTruthy(); expect(fr[k]).toBeTruthy(); }
  });
  it('routes shift notifications to the shift screens', () => {
    expect(routeFor({ refType: 'shift', refId: 'a', messageKey: 'shift.reminder' })).toBe('/(staff)/shifts/a');
    expect(routeFor({ refType: 'shift_swap_request', refId: 'x', messageKey: 'shift.swap_requested' })).toBe('/(staff)/shifts/swaps');
  });
  it('lets every mobile staff role register for push (shift notifications reach cashier and radiographer too)', () => {
    expect(canOpen(['cashier'], 'pushDevices')).toBe(true);
    expect(canOpen(['radiographer'], 'pushDevices')).toBe(true);
  });
});

describe('notification channels', () => {
  it('creates a "shifts" channel with sound and high importance on Android, never bypassing Do Not Disturb', async () => {
    const calls: [string, Record<string, unknown>][] = [];
    const n = { AndroidImportance: { DEFAULT: 3, HIGH: 4 }, setNotificationChannelAsync: async (id: string, c: Record<string, unknown>) => { calls.push([id, c]); } };
    await ensureNotificationChannels(n, 'android');
    const shifts = calls.find(([id]) => id === 'shifts')![1];
    expect(shifts).toMatchObject({ importance: 4, sound: 'default', bypassDnd: false });
    calls.length = 0;
    await ensureNotificationChannels(n, 'ios');
    expect(calls).toHaveLength(0);
  });
});

export type _Unused = MyShiftDetail;

import { formatIn, shiftChip } from '../src/shifts/logic';
describe('home shift card chip', () => {
  const now = Date.parse('2026-11-20T10:00:00Z');
  const sh = (a: string, b: string, status: 'scheduled' | 'active' | 'completed' = 'scheduled') => ({ startTime: a, endTime: b, status });
  it('on shift / starts in / ended / off today', () => {
    expect(shiftChip(sh('2026-11-20T07:00:00Z', '2026-11-20T15:00:00Z'), now).key).toBe('onShiftNow');
    expect(shiftChip(sh('2026-11-20T12:00:00Z', '2026-11-20T20:00:00Z'), now)).toMatchObject({ key: 'startsIn', minutes: 120 });
    expect(shiftChip(sh('2026-11-20T01:00:00Z', '2026-11-20T09:00:00Z'), now).key).toBe('shiftEnded');
    expect(shiftChip(null, now).key).toBe('offToday');
  });
  it('formats the countdown in both languages', () => {
    expect(formatIn(45, 'en')).toBe('45 min');
    expect(formatIn(130, 'fr')).toBe('2 h');
    expect(formatIn(3000, 'fr')).toBe('2 j');
  });
});
