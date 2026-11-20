import { createApiClient } from '../src/api/client';
import { carePlanEndpoints, type Enrolment, type Trend, type Visit } from '../src/careplans/api';
import { band, pick, sparkline, xaf, yourDay } from '../src/careplans/logic';
import { cpEn, cpFr, cpText } from '../src/careplans/strings';
import { carePlanDemoClient, carePlanDemoData } from '../src/careplans/demo';

function recorder(body: unknown = {}) {
  const calls: { url: string; method: string; headers: Record<string, string>; body?: string }[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    calls.push({ url, method: String(init.method), headers: init.headers as Record<string, string>, body: init.body as string | undefined });
    return new Response(JSON.stringify(body), { status: 200 });
  }) as unknown as typeof fetch;
  let n = 0;
  return { calls, cp: carePlanEndpoints(createApiClient({ baseUrl: 'https://h', getAccessToken: async () => 't', refreshAccessToken: async () => null, fetchImpl }), () => `k${++n}`) };
}
const enrolment = { id: 'e 1', version: 3 } as Enrolment;
const visit = { id: 'v1', enrolmentId: 'e 1', version: 2 } as Visit;
const trend = (verificationRequired: boolean): Trend => ({ code: 'x', labelEn: 'X', labelFr: 'X', kind: 'numeric', unit: null, targetLow: 1, targetHigh: 2, targetNote: null, verificationRequired,
  points: [{ at: '2031-01-01T00:00:00Z', valueNum: 1, valueText: null, source: 'manual' }, { at: '2031-01-08T00:00:00Z', valueNum: 3, valueText: null, source: 'manual' }] });

describe('care plans API wiring', () => {
  it('uses the portal paths of the own patient and sends Idempotency-Key / If-Match', async () => {
    const { calls, cp } = recorder({ items: [] });
    await cp.myPlans('p 1');
    await cp.subscribe('p 1', 'off-1');
    await cp.unsubscribe('p 1', enrolment);
    await cp.pay('p 1', 's1', 'mtn_momo', '+237600000000', 'pay-key');
    await cp.post('p 1', 'e 1', 'hello', { kind: 'lab_result', id: 'l1' });
    await cp.visitTransition(visit, 'attended');
    expect(calls.map((c) => `${c.method} ${c.url}`)).toEqual([
      'GET https://h/api/v1/care-plans/portal/patients/p%201',
      'POST https://h/api/v1/care-plans/portal/patients/p%201/subscriptions',
      'POST https://h/api/v1/care-plans/portal/patients/p%201/enrolments/e%201/unsubscribe',
      'POST https://h/api/v1/care-plans/portal/patients/p%201/subscriptions/s1/payments',
      'POST https://h/api/v1/care-plans/portal/patients/p%201/enrolments/e%201/chat/messages',
      'POST https://h/api/v1/care-plans/enrolments/e%201/visits/v1/transitions',
    ]);
    expect(calls[1]!.headers['Idempotency-Key']).toBe('k1');
    expect(calls[2]!.headers['If-Match']).toBe('3');
    expect(calls[3]!.headers['Idempotency-Key']).toBe('pay-key');   // a retry of the same payment reuses its key
    expect(JSON.parse(calls[4]!.body!).share).toEqual({ kind: 'lab_result', id: 'l1' });
    expect(calls[5]!.headers['If-Match']).toBe('2');
  });
});

describe('care plans logic', () => {
  it('describes their day in EN and FR', () => {
    expect(yourDay({ weekday: 'TUESDAY', monthDay: null, time: '09:00', timeZone: 'Africa/Douala' }, 'en')).toBe('Every Tuesday at 09:00');
    expect(yourDay({ weekday: null, monthDay: 12, time: '08:30', timeZone: 'UTC' }, 'fr')).toBe('Le 12 de chaque mois à 08:30');
    expect(yourDay(null, 'en')).toBeNull();
  });
  it('never draws a target band before clinician verification', () => {
    expect(band(trend(true))).toBeNull();
    expect(band(trend(false))).toEqual({ low: 1, high: 2 });
    expect(sparkline(trend(true))).toHaveLength(2);
  });
  it('formats money and picks the facility banner language', () => {
    expect(xaf(null, 'en')).toBeNull();
    expect(xaf(5000, 'en')).toContain('XAF');
    expect(pick(null, 'fr text', 'en')).toBe('fr text');
    expect(pick(null, null, 'fr')).toBeNull();
  });
});

describe('care plans strings and demo', () => {
  it('has every string in EN and FR', () => {
    expect(Object.keys(cpFr).sort()).toEqual(Object.keys(cpEn).sort());
    for (const k of Object.keys(cpEn) as (keyof typeof cpEn)[]) expect(cpFr[k].length).toBeGreaterThan(0);
    expect(cpText('fr', 'emergencyNumber', { n: '112' })).toContain('112');
    expect(cpText('en', 'notEmergency')).toMatch(/not for emergencies/);
  });
  it('demo data is synthetic and shows no verified target', async () => {
    const d = carePlanDemoData();
    expect(d.progress.trends.every((t) => t.verificationRequired && t.targetLow === null)).toBe(true);
    const c = carePlanDemoClient();
    const sum = await c.get<{ dueToday: number }>('/api/v1/care-plans/caseload/summary');
    expect(sum.dueToday).toBeGreaterThanOrEqual(0);
    const mine = await c.get<{ items: unknown[] }>('/api/v1/care-plans/portal/patients/pp1');
    expect(mine.items.length).toBe(1);
  });
});
