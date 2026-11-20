import { createApiClient } from '../src/api/client';
import { ApiProblem, NetworkError } from '../src/api/problem';
import { canOpen } from '../src/auth/roles';
import { demoFetch } from '../src/demo/demo';
import { handoffEndpoints, handoffPaths } from '../src/handoff/api';
import { defaultLink, formatCode, leaseState, normalizeCode, parsePairLink, saveDraftOnce, transferRoute } from '../src/handoff/logic';
import { hoEn, hoFr, hoText } from '../src/handoff/strings';

function recorder(body: unknown = {}) {
  const calls: { url: string; method: string; headers: Record<string, string>; body?: string }[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    calls.push({ url, method: String(init.method), headers: init.headers as Record<string, string>, body: init.body as string | undefined });
    return new Response(JSON.stringify(body), { status: 200 });
  }) as unknown as typeof fetch;
  return { calls, ho: handoffEndpoints(createApiClient({ baseUrl: 'https://h', getAccessToken: async () => 't', refreshAccessToken: async () => null, fetchImpl }), () => 'idem-1') };
}

const PID = '6f1d2c3b-4a59-4e6f-8a7b-9c0d1e2f3a4b';

describe('handoff API wiring', () => {
  it('calls the platform handoff and draft endpoints with Idempotency-Key and If-Match', async () => {
    const { calls, ho } = recorder({ items: [] });
    await ho.claim('ABCD2345', 'Pixel 8');
    await ho.approve(PID, 42);
    await ho.deny(PID);
    await ho.links();
    await ho.revoke('l 1');
    await ho.revokeAll();
    await ho.send({ linkId: 'l1', target: 'pc', resource: { type: 'progress_note', id: 'n1', version: 3 }, step: null });
    await ho.pending('phone');
    await ho.accept('t1');
    await ho.getDraft('progress_note', 'n1');
    await ho.putDraft('encounter', 'd1', { patientId: 'p1', step: 'history', form: { a: 1 } });
    await ho.putDraft('treatment', 'd2', { step: null, form: {} }, 4);
    await ho.lease('progress_note', 'n1', 'l1', true);
    expect(calls.map((c) => `${c.method} ${c.url}`)).toEqual([
      'POST https://h/api/v1/platform/handoff/pairings/claim',
      `POST https://h/api/v1/platform/handoff/pairings/${PID}/approve`,
      `POST https://h/api/v1/platform/handoff/pairings/${PID}/deny`,
      'GET https://h/api/v1/platform/handoff/links',
      'POST https://h/api/v1/platform/handoff/links/l%201/revocation',
      'POST https://h/api/v1/platform/handoff/links/revocation-all',
      'POST https://h/api/v1/platform/handoff/transfers',
      'GET https://h/api/v1/platform/handoff/transfers/pending?target=phone',
      'POST https://h/api/v1/platform/handoff/transfers/t1/acceptance',
      'GET https://h/api/v1/outpatient-clinical/progress-notes/n1/draft',
      'PUT https://h/api/v1/outpatient-clinical/encounters/d1/draft',
      'PUT https://h/api/v1/outpatient-clinical/treatments/d2/draft',
      'POST https://h/api/v1/outpatient-clinical/progress-notes/n1/draft/lease',
    ]);
    expect(JSON.parse(calls[0]!.body!)).toEqual({ code: 'ABCD2345', deviceLabel: 'Pixel 8' });
    expect(JSON.parse(calls[1]!.body!)).toEqual({ number: 42 });
    expect(calls[6]!.headers['Idempotency-Key']).toBe('idem-1');
    expect(JSON.parse(calls[6]!.body!)).toEqual({ linkId: 'l1', target: 'pc', resource: { type: 'progress_note', id: 'n1', version: 3 }, step: null });
    expect(calls[10]!.headers['If-Match']).toBeUndefined();   // starting a draft
    expect(calls[11]!.headers['If-Match']).toBe('4');
    expect(JSON.parse(calls[12]!.body!)).toEqual({ deviceLinkId: 'l1', device: 'phone', takeOver: true });
    expect(handoffPaths.draft('treatment', 'x')).toBe('/api/v1/outpatient-clinical/treatments/x/draft');
  });
});

describe('pairing codes and deep links', () => {
  it('reads Crockford codes the way the server does', () => {
    expect(normalizeCode('abcd-2345')).toBe('ABCD2345');
    expect(normalizeCode(' 0oIl 1234 ')).toBe('00111234');
    expect(normalizeCode('ABCD234U')).toBeNull();
    expect(normalizeCode('ABC')).toBeNull();
    expect(normalizeCode(null)).toBeNull();
    expect(formatCode('ABCD2345')).toBe('ABCD-2345');
  });

  it('accepts only medicabria://pair links or a bare code', () => {
    expect(parsePairLink(`medicabria://pair?p=${PID}&c=abcd2345`)).toEqual({ pairingId: PID, code: 'ABCD2345' });
    expect(parsePairLink('medicabria:///pair?c=ABCD2345')).toEqual({ pairingId: null, code: 'ABCD2345' });
    expect(parsePairLink('medicabria://pair?p=not-a-uuid&c=ABCD2345')).toEqual({ pairingId: null, code: 'ABCD2345' });
    expect(parsePairLink('ABCD-2345')).toEqual({ pairingId: null, code: 'ABCD2345' });
    expect(parsePairLink('medicabria://pair?p=' + PID)).toBeNull();
    expect(parsePairLink('https://evil.example/pair?c=ABCD2345')).toBeNull();
    expect(parsePairLink('WB-ABCDEFGHIJKLMNOPQRSTUVWXYZ')).toBeNull();   // a wristband is never sent as a pairing code
    expect(parsePairLink('medicabria://pair?c=%E0%A4%A')).toBeNull();
    expect(parsePairLink('')).toBeNull();
  });
});

describe('lease, routing, autosave', () => {
  const now = Date.parse('2026-11-20T10:00:00Z');
  const lease = (device: 'pc' | 'phone', linkId: string, inSec: number) => ({ deviceLinkId: linkId, device, deviceLabel: 'Chrome · Windows', expiresAt: new Date(now + inSec * 1000).toISOString() });

  it('knows whose turn it is to edit', () => {
    expect(leaseState(null, 'l1', now)).toBe('none');
    expect(leaseState(lease('pc', 'l1', 30), 'l1', now)).toBe('other');
    expect(leaseState(lease('phone', 'l1', 30), 'l1', now)).toBe('mine');
    expect(leaseState(lease('phone', 'l2', 30), 'l1', now)).toBe('other');
    expect(leaseState(lease('pc', 'l1', -1), 'l1', now)).toBe('none');   // lapsed
  });

  it('opens transfers on the right screen and refuses what mobile cannot edit', () => {
    expect(transferRoute({ resource: { type: 'progress_note', id: 'n1', version: 2 }, step: 'plan' })).toEqual({ pathname: '/(staff)/progress-note', params: { noteId: 'n1', step: 'plan' } });
    expect(transferRoute({ resource: { type: 'encounter', id: 'e1', version: 1 }, step: null })).toEqual({ pathname: '/(staff)/encounter/[id]', params: { id: 'e1' } });
    expect(transferRoute({ resource: { type: 'treatment', id: 't1', version: 1 }, step: null })).toBeNull();
  });

  it('picks the most recent active link', () => {
    const l = (id: string, created: number, expires: number, revoked: string | null = null) => ({ linkId: id, createdAt: new Date(now - created).toISOString(), expiresAt: new Date(now + expires).toISOString(), revokedAt: revoked });
    expect(defaultLink([l('old', 5000, 1000), l('new', 1000, 1000), l('gone', 10, 1000, 'x'), l('expired', 1, -1)], now)?.linkId).toBe('new');
    expect(defaultLink([], now)).toBeNull();
  });

  it('maps a save to saved / conflict (412) / offline / error', async () => {
    const draft = { kind: 'progress_note' as const, id: 'n1', patientId: 'p1', facilityId: null, step: null, form: {}, status: 'open' as const, updatedAt: null, version: 5, lease: null };
    const seen: (number | undefined)[] = [];
    expect(await saveDraftOnce(async (v) => { seen.push(v); return draft; }, 4)).toEqual({ kind: 'saved', draft });
    expect(seen).toEqual([4]);
    expect((await saveDraftOnce(async () => { throw new ApiProblem(412, { status: 412 }); }, 4)).kind).toBe('conflict');
    expect((await saveDraftOnce(async () => { throw new NetworkError(); }, 4)).kind).toBe('offline');
    expect((await saveDraftOnce(async () => { throw new ApiProblem(500, { status: 500 }); }, 4)).kind).toBe('error');
  });
});

describe('roles, strings, demo', () => {
  it('offers handoff to the staff roles the server allows', () => {
    for (const r of ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'radiographer'] as const) expect(canOpen([r], 'handoff')).toBe(true);
    for (const r of ['cashier', 'patient', 'accountant'] as const) expect(canOpen([r], 'handoff')).toBe(false);
  });

  it('has every string in EN and FR', () => {
    expect(Object.keys(hoFr).sort()).toEqual(Object.keys(hoEn).sort());
    for (const k of Object.keys(hoEn) as (keyof typeof hoEn)[]) { expect(hoEn[k].trim()).not.toBe(''); expect(hoFr[k].trim()).not.toBe(''); }
    expect(hoText('fr', 'sendTo', { pc: 'Chrome · Windows' })).toBe('Envoyer vers Chrome · Windows');
  });

  it('demo mode answers the handoff screens with synthetic data', async () => {
    const links = await (await demoFetch('https://demo/api/v1/platform/handoff/links')).json();
    expect(links.items[0].pcLabel).toBe('Chrome · Windows');
    const claim = await (await demoFetch('https://demo/api/v1/platform/handoff/pairings/claim', { method: 'POST' })).json();
    expect(claim.choices).toHaveLength(3);
    const draft = await (await demoFetch('https://demo/api/v1/outpatient-clinical/progress-notes/pn1/draft')).json();
    expect(draft.lease.device).toBe('pc');
    expect((await (await demoFetch('https://demo/api/v1/platform/handoff/links/revocation-all', { method: 'POST' })).json()).revoked).toBe(1);
  });
});
