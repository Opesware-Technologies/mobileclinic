import { createApiClient } from '../src/api/client';
import { endpoints } from '../src/api/endpoints';
import { canOpen, staffTabsFor } from '../src/auth/roles';
import { registerPush, unregisterPush, K_DEVICE_ID } from '../src/push';
import type { SecureStoreLike } from '../src/auth/session';

jest.mock('expo-constants', () => ({ __esModule: true, default: { expoConfig: {} } }));
jest.mock('expo-device', () => ({ isDevice: false }));
jest.mock('expo-notifications', () => ({}));

function recorder(body: unknown = {}, status = 200) {
  const calls: { url: string; method: string; headers: Record<string, string>; body?: string }[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    calls.push({ url, method: String(init.method), headers: init.headers as Record<string, string>, body: init.body as string | undefined });
    return new Response(status === 204 ? null : JSON.stringify(body), { status });
  }) as unknown as typeof fetch;
  const ep = endpoints(createApiClient({ baseUrl: 'https://h', getAccessToken: async () => 't', refreshAccessToken: async () => null, fetchImpl }));
  return { calls, ep };
}

describe('mobile practitioner backend wiring', () => {
  it('calls the dashboard, banner, lookup and wristband endpoints', async () => {
    const { calls, ep } = recorder({ items: [] });
    await ep.practitionerDashboard();
    await ep.banner('p 1');
    await ep.lookupPatients('ami', 'c1');
    await ep.scanWristband('WB-1');
    expect(calls.map((c) => `${c.method} ${c.url}`)).toEqual([
      'GET https://h/api/v1/outpatient-clinical/practitioner-dashboard',
      'GET https://h/api/v1/patient-access/patients/p%201/banner',
      'GET https://h/api/v1/patient-access/patient-lookup?q=ami&cursor=c1&limit=25',
      'GET https://h/api/v1/patient-access/wristbands/WB-1',
    ]);
  });

  it('issues a wristband with an Idempotency-Key', async () => {
    const { calls, ep } = recorder({ code: 'WB' }, 201);
    await ep.issueWristband('p1', 'key-1');
    expect(calls[0]).toMatchObject({ method: 'POST', url: 'https://h/api/v1/patient-access/patients/p1/wristbands' });
    expect(calls[0]!.headers['Idempotency-Key']).toBe('key-1');
  });

  it('acknowledges a result with If-Match (order version) and Idempotency-Key', async () => {
    const { calls, ep } = recorder({}, 201);
    await ep.acknowledgeResult('L1', 4, 'k', 'seen');
    expect(calls[0]!.url).toBe('https://h/api/v1/outpatient-clinical/lab-results/L1/acknowledgements');
    expect(calls[0]!.headers).toMatchObject({ 'If-Match': '4', 'Idempotency-Key': 'k' });
    expect(JSON.parse(calls[0]!.body!)).toEqual({ note: 'seen' });
  });

  it('reads the notification feed and marks one read with If-Match', async () => {
    const { calls, ep } = recorder({ items: [], unread: 0, nextCursor: null });
    await ep.myNotifications(true);
    await ep.markNotificationRead('n1', 2);
    expect(calls[0]!.url).toBe('https://h/api/v1/platform/my-notifications?unread=true&limit=50');
    expect(calls[1]).toMatchObject({ method: 'POST', url: 'https://h/api/v1/platform/my-notifications/n1/read' });
    expect(calls[1]!.headers['If-Match']).toBe('2');
  });

  it('role sets follow the server (lookup for nurses, ack for clinicians only)', () => {
    expect(canOpen(['triage_nurse'], 'patientLookup')).toBe(true);
    expect(canOpen(['triage_nurse'], 'patients')).toBe(false);
    expect(canOpen(['radiographer'], 'patientBanner')).toBe(false);
    expect(canOpen(['clinician'], 'resultAck')).toBe(true);
    expect(canOpen(['admin'], 'resultAck')).toBe(false);
    expect(canOpen(['triage_nurse'], 'wristbandIssue')).toBe(true);
    expect(canOpen(['pharmacist'], 'wristbandIssue')).toBe(false);
    expect(staffTabsFor(['triage_nurse'])).toEqual(['home', 'patients', 'tasks', 'inbox', 'more']);
  });
});

describe('push device registration', () => {
  const store = () => {
    const m = new Map<string, string>();
    const s: SecureStoreLike = { getItemAsync: async (k) => m.get(k) ?? null, setItemAsync: async (k, v) => { m.set(k, v); }, deleteItemAsync: async (k) => { m.delete(k); } };
    return { m, s };
  };

  it('registers the Expo token under a stable per-install device id', async () => {
    const { m, s } = store();
    const ep = { registerPushDevice: jest.fn(async () => ({}) as never), removePushDevice: jest.fn(async () => undefined) };
    const deps = { ep, store: s, random: () => 'dev-1', getToken: async () => 'ExponentPushToken[x]', platform: 'ios', appVersion: '1.0.0' };
    expect(await registerPush(deps, ['triage_nurse'])).toBe('registered');
    await registerPush({ ...deps, random: () => 'dev-2' }, ['triage_nurse']);
    expect(ep.registerPushDevice).toHaveBeenNthCalledWith(1, 'dev-1', { platform: 'ios', pushToken: 'ExponentPushToken[x]', appVersion: '1.0.0' });
    expect(ep.registerPushDevice).toHaveBeenNthCalledWith(2, 'dev-1', expect.anything());
    expect(m.get(K_DEVICE_ID)).toBe('dev-1');
  });

  it('skips roles without push, web, and devices without a token', async () => {
    const { s } = store();
    const ep = { registerPushDevice: jest.fn(), removePushDevice: jest.fn() };
    const base = { ep, store: s, random: () => 'd', getToken: async () => 'tok', platform: 'android', appVersion: null };
    expect(await registerPush(base, ['cashier'])).toBe('skipped');
    expect(await registerPush({ ...base, platform: 'web' }, ['clinician'])).toBe('skipped');
    expect(await registerPush({ ...base, getToken: async () => null }, ['clinician'])).toBe('skipped');
    expect(ep.registerPushDevice).not.toHaveBeenCalled();
  });

  it('removes the device registration on sign-out', async () => {
    const { m, s } = store();
    m.set(K_DEVICE_ID, 'dev-9');
    const ep = { registerPushDevice: jest.fn(), removePushDevice: jest.fn(async () => undefined) };
    await unregisterPush({ ep, store: s });
    expect(ep.removePushDevice).toHaveBeenCalledWith('dev-9');
  });
});
