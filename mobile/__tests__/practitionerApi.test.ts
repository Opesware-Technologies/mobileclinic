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
    expect(await registerPush(base, ['accountant'])).toBe('skipped');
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

describe('precautions and notification keys', () => {
  it('starts a precaution with an Idempotency-Key and ends it with If-Match', async () => {
    const { calls, ep } = recorder({}, 201);
    await ep.startPrecaution('p1', 'airborne', null, 'k1');
    await ep.endPrecaution('p1', 'pr 1', 3);
    await ep.precautions('p1');
    expect(calls[0]).toMatchObject({ method: 'POST', url: 'https://h/api/v1/patient-access/patients/p1/precautions' });
    expect(calls[0]!.headers['Idempotency-Key']).toBe('k1');
    expect(JSON.parse(calls[0]!.body!)).toEqual({ type: 'airborne', note: null });
    expect(calls[1]).toMatchObject({ method: 'POST', url: 'https://h/api/v1/patient-access/patients/p1/precautions/pr%201/end' });
    expect(calls[1]!.headers['If-Match']).toBe('3');
    expect(calls[2]).toMatchObject({ method: 'GET', url: 'https://h/api/v1/patient-access/patients/p1/precautions' });
    expect(canOpen(['triage_nurse'], 'precautionWrite')).toBe(true);
    expect(canOpen(['admin'], 'precautionWrite')).toBe(false);
  });

  it('localises every server message key (EN/FR) and routes by record type', () => {
    // eslint-disable-next-line @typescript-eslint/no-require-imports
    const { messageTitle, routeFor } = require('../src/ui/notifications') as typeof import('../src/ui/notifications');
    // eslint-disable-next-line @typescript-eslint/no-require-imports
    const { translate } = require('../src/i18n') as typeof import('../src/i18n');
    const keys = ['result.critical_available', 'result.available', 'imaging.result_available', 'task.assigned', 'referral.received', 'payroll.submitted', 'medication.dose_overdue', 'result.routed_to_cover', 'result.critical_unacknowledged'];
    for (const lang of ['en', 'fr'] as const) {
      for (const k of keys) {
        const title = messageTitle(k, (x) => translate(lang, x));
        expect(title).not.toContain('.');
        expect(title).not.toContain('_');
      }
    }
    expect(routeFor({ refType: 'lab_order', refId: 'l1', messageKey: 'result.available' })).toBe('/(staff)/result/l1');   // C-12: a result notification opens the result detail (ack there)
    expect(routeFor({ refType: 'lab_order', refId: null, messageKey: 'result.available' })).toBe('/(staff)/lab');
    expect(routeFor({ refType: 'radiology_study', refId: 's', messageKey: 'imaging.result_available' })).toBe('/(staff)/worklist/imaging');
    expect(routeFor({ refType: 'clinician_inbox_task', refId: 'i', messageKey: 'task.assigned' })).toBe('/(staff)/(tabs)/inbox');
    expect(routeFor({ refType: 'emar_administration', refId: 'm', messageKey: 'medication.dose_overdue' })).toBe('/(staff)/emar');
    expect(routeFor({ refType: 'referral', refId: 'r', messageKey: 'referral.received' })).toBeNull();
    expect(routeFor({ refType: 'payslip', refId: 'p', messageKey: 'payroll.submitted' })).toBeNull();
  });
});

describe('closed-loop results (C-12/C-13)', () => {
  it('builds the loop, specimen, release, critical-call and inbox-sign requests', async () => {
    const calls: { method: string; path: string; opts: unknown }[] = [];
    const fake = {
      get: async (path: string) => { calls.push({ method: 'GET', path, opts: undefined }); return {}; },
      post: async (path: string, body: unknown, opts: unknown) => { calls.push({ method: 'POST', path, opts: { body, ...(opts as object) } }); return {}; },
      request: async (method: string, path: string, opts: unknown) => { calls.push({ method, path, opts }); return {}; },
    };
    const { endpoints } = require('../src/api/endpoints') as typeof import('../src/api/endpoints');
    const ep = endpoints(fake as never);
    await ep.resultLoop('lo/1');
    await ep.labSpecimen('lo1', 'collected');
    await ep.labRelease('lo1', 3, 'k1');
    await ep.logCriticalCall('lo1', { calledPersonName: 'Synthetic Dr', calledPersonRole: 'clinician', method: 'telephone', calledAt: '2026-01-01T00:00:00Z', readBackConfirmed: true, note: null }, 'k2');
    await ep.signInboxTask('t1', 4);
    expect(calls[0]?.path).toBe('/api/v1/outpatient-clinical/lab-results/lo%2F1/loop');
    expect(calls[1]).toMatchObject({ path: '/api/v1/diagnostics/lab-orders/lo1/specimen', opts: { body: { specimenStatus: 'collected' } } });
    expect(calls[2]).toMatchObject({ method: 'POST', path: '/api/v1/diagnostics/lab-orders/lo1/release', opts: { ifMatch: 3, idempotencyKey: 'k1' } });
    expect(calls[3]).toMatchObject({ method: 'POST', path: '/api/v1/diagnostics/lab-orders/lo1/critical-escalations', opts: { idempotencyKey: 'k2', body: { readBackConfirmed: true } } });
    expect(calls[4]).toMatchObject({ path: '/api/v1/outpatient-clinical/clinician-inbox-tasks/t1/sign', opts: { ifMatch: 4 } });
  });
});
