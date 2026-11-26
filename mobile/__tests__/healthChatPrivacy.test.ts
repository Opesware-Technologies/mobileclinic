import { createApiClient } from '../src/api/client';
import { messagingApi, messagingPaths, BUILT_IN_PURPOSES } from '../src/messaging/api';
import { messagingDemoRoutes } from '../src/messaging/demo';
import { activePurposes, isSharedMessage, needsPurpose, purposeListFor, purposeOk } from '../src/messaging/logic';
import { CHAT_CAPTURE_TAG, detectScreenshots, holdChatCaptureLock, screenshotReport } from '../src/messaging/privacy';
import { msgEn, msgFr, msgText, purposeLabel } from '../src/messaging/strings';
import { createPushOpenedReporter, postTelemetry, pushKey, screenName, shouldReportOta, telemetryBody, TELEMETRY_PATH } from '../src/lib/telemetry';
import type { ChatMessage } from '../src/messaging/api';


type Call = [string, RequestInit];
const client = (status: number, body: unknown, calls: Call[] = []) => createApiClient({ baseUrl: '', getAccessToken: async () => 'AT', refreshAccessToken: async () => null,
  fetchImpl: (async (u: string, i: RequestInit) => { calls.push([u, i]); return new Response(body === null ? null : JSON.stringify(body), { status }); }) as unknown as typeof fetch });

const msg = (o: Partial<ChatMessage>): ChatMessage => ({
  id: 'm', conversationId: 'c', seq: 1, senderActor: 'a', senderName: 'A (synthetic)', kind: 'user', body: 'x', priority: 'routine', template: null, fields: null,
  requiresAck: false, sentAt: '2026-11-20T10:00:00Z', mine: false, readCount: 0, acks: [], myReadAt: null, myAckAt: null, escalated: false, chartedNoteId: null, chartedAt: null, items: [], ...o,
});

describe('Health Chat capture lock and screenshot detection', () => {
  it('takes and releases its own capture tag', async () => {
    const sc = { preventScreenCaptureAsync: jest.fn(async () => undefined), allowScreenCaptureAsync: jest.fn(async () => undefined) };
    const release = holdChatCaptureLock(sc);
    expect(sc.preventScreenCaptureAsync).toHaveBeenCalledWith(CHAT_CAPTURE_TAG);
    release();
    expect(sc.allowScreenCaptureAsync).toHaveBeenCalledWith(CHAT_CAPTURE_TAG);
  });

  it('detects on iOS protected routes only', () => {
    expect(detectScreenshots('ios', ['(staff)', 'conversation', '[id]'])).toBe(true);
    expect(detectScreenshots('ios', ['(patient)', '(tabs)'])).toBe(true);
    expect(detectScreenshots('ios', ['settings'])).toBe(false);
    expect(detectScreenshots('android', ['(staff)', 'conversation', '[id]'])).toBe(false);
    expect(detectScreenshots('ios', [])).toBe(false);
  });

  it('reports a sanitised screen and the conversation id on a chat', () => {
    expect(screenshotReport(['(staff)', 'conversation', '[id]'], { id: 'cv1' })).toEqual({ eventType: 'screenshot_detected', screen: 'staff/conversation/id', conversationId: 'cv1' });
    expect(screenshotReport(['(staff)', 'patient', '[id]'], { id: 'p1' }).conversationId).toBeNull();
    expect(screenshotReport(['(staff)', 'conversation', 'new'], { id: 'new' }).conversationId).toBeNull();
    expect(screenName(['(staff)', '(tabs)', 'Messages'])).toMatch(/^[a-z0-9_./-]{1,80}$/);
  });
});

describe('client telemetry', () => {
  it('posts with an Idempotency-Key and only allowed, well-formed fields', async () => {
    const calls: Call[] = [];
    const r = await postTelemetry(client(201, { id: 't1' }, calls), { eventType: 'screenshot_detected', screen: 'staff/conversation/id', conversationId: 'bad id!' },
      { deviceId: 'dev-1', appVersion: '2.4.0', platform: 'ios' }, 'idem-1');
    expect(r).toBe('sent');
    expect(calls[0]![0]).toBe(TELEMETRY_PATH);
    expect((calls[0]![1].headers as Record<string, string>)['Idempotency-Key']).toBe('idem-1');
    expect(JSON.parse(String(calls[0]![1].body))).toEqual({ eventType: 'screenshot_detected', screen: 'staff/conversation/id', deviceId: 'dev-1', appVersion: '2.4.0', platform: 'ios' });
  });

  it('ignores 404 (server not deployed) and any other failure', async () => {
    expect(await postTelemetry(client(404, { status: 404 }), { eventType: 'push_opened', messageKey: 'message.new' }, {})).toBe('skipped');
    expect(await postTelemetry(client(429, { status: 429 }), { eventType: 'push_opened' }, {})).toBe('skipped');
  });

  it('builds push_opened and ota_applied bodies', () => {
    expect(telemetryBody({ eventType: 'push_opened', messageKey: 'message.urgent' }, {})).toEqual({ eventType: 'push_opened', messageKey: 'message.urgent' });
    expect(telemetryBody({ eventType: 'push_opened', messageKey: 'Patient X' }, {})).toEqual({ eventType: 'push_opened' });
    expect(telemetryBody({ eventType: 'ota_applied', updateId: 'u1', runtimeVersion: '58', channel: 'production' }, {})).toEqual({ eventType: 'ota_applied', updateId: 'u1', runtimeVersion: '58', channel: 'production' });
    expect(pushKey({ key: 'message.stat' })).toBe('message.stat');
    expect(pushKey(undefined)).toBeNull();
  });

  it('reports an OTA update once per update id', () => {
    expect(shouldReportOta('u2', false, 'u1')).toBe(true);
    expect(shouldReportOta('u2', false, 'u2')).toBe(false);
    expect(shouldReportOta('u2', true, null)).toBe(false);
    expect(shouldReportOta(null, false, null)).toBe(false);
  });
});

describe('disclosure purposes', () => {
  it('loads the tenant list and falls back to the built-in list on 404', async () => {
    const tenant = { version: 3, configured: true, purposes: [{ code: 'handover', label: 'Shift handover', requiresText: false, active: true, position: 0 }] };
    expect((await messagingApi(client(200, tenant)).purposes()).purposes[0]!.label).toBe('Shift handover');
    const fb = await messagingApi(client(404, { status: 404 })).purposes();
    expect(fb.builtIn).toBe(true);
    expect(fb.purposes.map((p) => p.code)).toEqual(['consult', 'second_opinion', 'handover', 'referral', 'medication_query', 'result_review', 'other']);
    await expect(messagingApi(client(500, { status: 500 })).purposes()).rejects.toBeTruthy();
  });

  it('asks for a purpose when the chat has a patient or an item is quoted', () => {
    expect(needsPurpose('p1', 0)).toBe(true);
    expect(needsPurpose(null, 1)).toBe(true);
    expect(needsPurpose(null, 0)).toBe(false);
    const list = activePurposes(BUILT_IN_PURPOSES);
    expect(purposeOk(false, null, list, '')).toBe(true);
    expect(purposeOk(true, null, list, '')).toBe(false);
    expect(purposeOk(true, 'consult', list, '')).toBe(true);
    expect(purposeOk(true, 'other', list, ' ')).toBe(false);
    expect(purposeOk(true, 'other', list, 'Synthetic: bed planning')).toBe(true);
    expect(purposeOk(true, 'unknown', list, '')).toBe(false);
  });

  it('marks a share resolved / not needed with an Idempotency-Key and surfaces 409', async () => {
    const calls: Call[] = [];
    await messagingApi(client(200, { items: [] }, calls)).resolveDisclosure('cm1', 'not_needed');
    expect(calls[0]![0]).toBe(messagingPaths.resolution('cm1'));
    expect(JSON.parse(String(calls[0]![1].body))).toEqual({ status: 'not_needed', note: null });
    expect((calls[0]![1].headers as Record<string, string>)['Idempotency-Key']).toBeTruthy();
    await expect(messagingApi(client(409, { status: 409, title: 'Conflict' })).resolveDisclosure('cm1', 'resolved')).rejects.toMatchObject({ status: 409 });
  });

  it('offers resolution on shared user messages only', () => {
    expect(isSharedMessage(msg({}), 'p1')).toBe(true);
    expect(isSharedMessage(msg({ items: [{ position: 0, label: 'Lab result' }] }), null)).toBe(true);
    expect(isSharedMessage(msg({}), null)).toBe(false);
    expect(isSharedMessage(msg({ kind: 'system' }), 'p1')).toBe(false);
  });

  it('has EN and FR strings, localised built-in labels and demo fixtures', () => {
    for (const k of Object.keys(msgEn) as (keyof typeof msgEn)[]) expect(msgFr[k]).toBeTruthy();
    expect(purposeLabel('fr', 'handover')).toBe('Relève');
    expect(purposeLabel('en', 'audit_review', 'Audit review')).toBe('Audit review');
    expect(msgText('fr', 'screenshotTitle')).toContain('Capture');
    const hit = messagingDemoRoutes.find(([re]) => re.test('/api/v1/patient-engagement/clinical-messaging/disclosure-purposes'));
    expect((hit![1]() as { purposes: unknown[] }).purposes).toHaveLength(7);
  });
});

describe('push_opened after unlock', () => {
  const resp = (id: string, key = 'message.urgent') => ({ notification: { request: { identifier: id, content: { data: { key } } } } });
  const memStore = () => { let v: string | null = null; return { get: async () => v, set: async (x: string) => { v = x; } }; };
  it('reports a tap made while locked once, from the last response after unlock, even if the live listener also sees it', async () => {
    const sent: (string | null)[] = [];
    const store = memStore();
    const report = createPushOpenedReporter(async (k) => { sent.push(k); }, store);
    expect(await report(resp('n1'))).toBe(true);           // last response read after unlock
    expect(await report(resp('n1'))).toBe(false);          // same tap via the live listener
    expect(await report(null)).toBe(false);                // no last response
    expect(await report(resp('n2', 'message.stat'))).toBe(true);
    expect(sent).toEqual(['message.urgent', 'message.stat']);
    // a later unlock (new reporter, same storage) does not re-report the same last response
    const again = createPushOpenedReporter(async (k) => { sent.push(k); }, store);
    expect(await again(resp('n2'))).toBe(false);
    expect(sent).toHaveLength(2);
  });
  it('concurrent listener + last-response calls for the same id report once', async () => {
    const sent: (string | null)[] = [];
    const report = createPushOpenedReporter(async (k) => { sent.push(k); }, memStore());
    const r = await Promise.all([report(resp('n3')), report(resp('n3'))]);
    expect(r.filter(Boolean)).toHaveLength(1);
    expect(sent).toHaveLength(1);
  });
});

describe('disclosure purposes: built-in fallback only on a confirmed 404', () => {
  const tenant = [{ code: 'tumour_board', label: 'Tumour board', active: true, requiresText: false }] as never;
  it('network error / 5xx with nothing cached -> error state, no purposes (send blocked), never the built-in list', () => {
    const r = purposeListFor({ data: undefined, isError: true });
    expect(r).toEqual({ state: 'error', purposes: [], configured: false });
  });
  it('still loading -> loading, no purposes', () => {
    expect(purposeListFor({ data: undefined, isError: false }).state).toBe('loading');
  });
  it('a failed refetch keeps the previously fetched tenant list', () => {
    const r = purposeListFor({ data: { purposes: tenant, configured: true }, isError: true });
    expect(r.state).toBe('ready'); expect(r.purposes).toBe(tenant); expect(r.configured).toBe(true);
  });
  it('404 (older server) -> the API helper returns the built-in list', async () => {
    const err = Object.assign(new Error('nf'), { status: 404 });
    const fail500 = Object.assign(new Error('boom'), { status: 500 });
    const mk = (e: Error) => messagingApi({ get: async () => { throw e; } } as never);
    expect((await mk(err).purposes()).purposes).toBe(BUILT_IN_PURPOSES);
    await expect(mk(fail500).purposes()).rejects.toBe(fail500);
  });
});
