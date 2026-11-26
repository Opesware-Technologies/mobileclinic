import { describe, it, expect } from 'vitest';
import { describeClient, mockClient, headers, BASE, type Row } from '../../__tests__/apiHarness';
import { toProblemInfo } from '../apiCommon';
import { createHandoverApi } from '../handoverApi';
import { createNotificationsApi } from '../notificationsApi';
import { createWorkforceSelfApi } from '../workforceSelfApi';

type H = ReturnType<typeof createHandoverApi>;
const OC = '/api/v1/outpatient-clinical';
const sbar = { patientId: 'p1', situation: 's', background: 'b', assessment: 'a', recommendation: 'r' };
const handoverRows: Row<H>[] = [
  { name: 'list', call: (a) => a.list({ status: 'open', limit: 50 }), method: 'GET', path: `${OC}/handovers?status=open&limit=50`, idem: false },
  { name: 'get', call: (a) => a.get('h 1'), method: 'GET', path: `${OC}/handovers/h%201`, idem: false },
  { name: 'write', call: (a) => a.write(sbar), method: 'POST', path: `${OC}/handovers`, idem: true, body: sbar },
  { name: 'acknowledge', call: (a) => a.acknowledge('h1', 4), method: 'POST', path: `${OC}/handovers/h1/acknowledge`, idem: false, ifMatch: '4' },
];
describeClient('handover', (c) => createHandoverApi(c), handoverRows, { idemRetry: (a, k) => a.write(sbar, k) });

const P = '/api/v1/platform';
describe('notifications client', () => {
  it('lists the own feed (unread filter, limit) without an Idempotency-Key', async () => {
    const { client, calls } = mockClient(() => ({ body: { items: [], unread: 0 } }));
    const api = createNotificationsApi(client);
    await api.list({ unread: true, limit: 20 });
    expect(calls[0].url).toBe(`${BASE}${P}/my-notifications?unread=true&limit=20`);
    expect(calls[0].init.method).toBe('GET');
    expect(headers(calls[0]).Authorization).toBe('Bearer tok');
    expect(headers(calls[0])['Idempotency-Key']).toBeUndefined();
  });
  it('marks one read, with If-Match only when a version is given', async () => {
    const { client, calls } = mockClient();
    const api = createNotificationsApi(client);
    await api.markRead('n 1', 2);
    await api.markRead('n1');
    expect(calls[0].url).toBe(`${BASE}${P}/my-notifications/n%201/read`);
    expect(calls[0].init.method).toBe('POST');
    expect(headers(calls[0])['If-Match']).toBe('2');
    expect(headers(calls[1])['If-Match']).toBeUndefined();
    expect(calls[1].init.body).toBeUndefined();
  });
  it('flag OFF (404) maps to not_found', async () => {
    const { client } = mockClient(() => ({ status: 404, body: { detail: 'module API not enabled for this tenant' } }));
    const e = await createNotificationsApi(client).list().catch((x) => x);
    expect(toProblemInfo(e).kind).toBe('not_found');
  });
});

type W = ReturnType<typeof createWorkforceSelfApi>;
const B = '/api/v1/workforce';
const at = new Date('2026-11-26T07:00:00.000Z');
const sh = { id: 's1', version: 3 };
const wRows: Row<W>[] = [
  { name: 'listMyShifts', call: (a) => a.listMyShifts({ when: 'upcoming', limit: 30 }), method: 'GET', path: `${B}/my-shifts?when=upcoming&limit=30`, idem: false },
  { name: 'today', call: (a) => a.today('2026-11-26T00:00:00Z', '2026-11-27T00:00:00Z'), method: 'GET', path: `${B}/my-shifts/today?from=2026-11-26T00%3A00%3A00Z&to=2026-11-27T00%3A00%3A00Z`, idem: false },
  { name: 'hours', call: (a) => a.hours('a', 'b'), method: 'GET', path: `${B}/my-shifts/hours?from=a&to=b`, idem: false },
  { name: 'getMyShift', call: (a) => a.getMyShift('s1'), method: 'GET', path: `${B}/my-shifts/s1`, idem: false },
  { name: 'clockIn', call: (a) => a.clockIn(sh), method: 'POST', path: `${B}/my-shifts/s1/clock-in`, idem: true, ifMatch: '3', body: { deviceTime: at.toISOString() } },
  { name: 'clockOut', call: (a) => a.clockOut(sh), method: 'POST', path: `${B}/my-shifts/s1/clock-out`, idem: true, ifMatch: '3', body: { deviceTime: at.toISOString() } },
  { name: 'swapOptions', call: (a) => a.swapOptions('s1'), method: 'GET', path: `${B}/my-shifts/s1/swap-options`, idem: false },
  { name: 'requestSwap', call: (a) => a.requestSwap('s1', { kind: 'cover', targetUserId: 'u2' }), method: 'POST', path: `${B}/my-shifts/s1/swap-requests`, idem: true, body: { kind: 'cover', targetUserId: 'u2' } },
  { name: 'listMyTimeOff', call: (a) => a.listMyTimeOff({ limit: 50 }), method: 'GET', path: `${B}/my-time-off?limit=50`, idem: false },
  { name: 'requestTimeOff', call: (a) => a.requestTimeOff({ startDate: '2026-12-01', endDate: '2026-12-03' }), method: 'POST', path: `${B}/my-time-off`, idem: true, body: { startDate: '2026-12-01', endDate: '2026-12-03' } },
  { name: 'cancelTimeOff', call: (a) => a.cancelTimeOff({ id: 't1', version: 1 }), method: 'POST', path: `${B}/my-time-off/t1/cancellation`, idem: true, ifMatch: '1' },
  { name: 'listMyUnavailability', call: (a) => a.listMyUnavailability('2026-11-26', '2027-02-24'), method: 'GET', path: `${B}/my-unavailability?from=2026-11-26&to=2027-02-24`, idem: false },
  { name: 'markUnavailable', call: (a) => a.markUnavailable({ day: '2026-12-24' }), method: 'POST', path: `${B}/my-unavailability`, idem: true, body: { day: '2026-12-24' } },
  { name: 'withdrawUnavailable', call: (a) => a.withdrawUnavailable({ id: 'u1', version: 2 }), method: 'POST', path: `${B}/my-unavailability/u1/withdrawal`, idem: true, ifMatch: '2' },
];
describeClient('workforce self-service', (c) => createWorkforceSelfApi(c, () => at), wRows, { idemRetry: (a, k) => a.requestTimeOff({ startDate: '2026-12-01', endDate: '2026-12-02' }, k) });
