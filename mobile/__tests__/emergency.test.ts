/** Emergency codes: gating (role + flag), raise validation (place only, no patient data), sorting, EN/FR, demo fixtures, API shape. */
import { ApiProblem } from '../src/api/problem';
import { endpoints, paths, type EmergencyBroadcast, type EmergencyCode } from '../src/api/endpoints';
import { canOpen, type AppRole } from '../src/auth/roles';
import { dndEn, dndFr, DND_INTENT, openDndSettings } from '../src/emergency/dnd';
import { codeLabel, codeResponse, isFeatureOff, raisableCodes, raiseBody, sortBroadcasts, validateRaise } from '../src/emergency/logic';
import { emEn, emFr, emText } from '../src/emergency/strings';
import { demoEmergency, demoFetch, startDemo, endDemo } from '../src/demo/demo';

const code = (id: string, triggerRoles: string[], enabled = true): EmergencyCode => ({ id, code: id.toUpperCase(), labelEn: `L ${id}`, labelFr: `F ${id}`, colourToken: 'danger', severity: 'emergency', audienceRoles: ['clinician'], triggerRoles, enabled, version: 1 });
const bc = (id: string, raisedAt: string, acknowledgedByMe = false, status: 'active' | 'ended' = 'active'): EmergencyBroadcast => ({ id, codeId: 'c', code: 'C', labelEn: 'E', labelFr: 'F', colourToken: 'danger', severity: 'emergency', facilityId: 'F1', locationText: 'Ward A', raisedBy: 'x', raisedAt, recipients: 5, status, acknowledgements: 1, acknowledgedByMe, version: 1 });

describe('gating', () => {
  it('every staff role can see emergency codes; patients cannot', () => {
    for (const r of ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'radiographer', 'cashier'] as AppRole[]) expect(canOpen([r], 'emergencyCodes')).toBe(true);
    expect(canOpen(['patient'] as AppRole[], 'emergencyCodes')).toBe(false);
  });
  it('404 (flag api.hospital_operations off) hides the feature; other errors do not', () => {
    expect(isFeatureOff(new ApiProblem(404, { status: 404, type: 'about:blank' }))).toBe(true);
    expect(isFeatureOff(new ApiProblem(403, { status: 403 }))).toBe(false);
    expect(isFeatureOff(new Error('x'))).toBe(false);
  });
  it('only enabled codes listing one of my roles as trigger role can be raised', () => {
    const codes = [code('a', ['clinician']), code('b', ['admin']), code('c', ['clinician'], false)];
    expect(raisableCodes(codes, ['clinician']).map((c) => c.id)).toEqual(['a']);
    expect(raisableCodes(codes, ['cashier'])).toEqual([]);
    expect(raisableCodes(undefined, ['admin'])).toEqual([]);
  });
});

describe('raise', () => {
  it('needs a code, a real facility and a location of 1..200 chars', () => {
    expect(validateRaise({ codeId: null, facilityId: 'F1', locationText: 'Ward A' })).toBe('code');
    expect(validateRaise({ codeId: 'a', facilityId: '*', locationText: 'Ward A' })).toBe('facility');
    expect(validateRaise({ codeId: 'a', facilityId: 'F1', locationText: '   ' })).toBe('location');
    expect(validateRaise({ codeId: 'a', facilityId: 'F1', locationText: 'x'.repeat(201) })).toBe('location');
    expect(validateRaise({ codeId: 'a', facilityId: 'F1', locationText: 'Ward A' })).toBeNull();
  });
  it('sends exactly { facilityId, locationText } with an Idempotency-Key', async () => {
    expect(raiseBody('F1', '  Ward A ')).toEqual({ facilityId: 'F1', locationText: 'Ward A' });
    const request = jest.fn().mockResolvedValue({});
    const ep = endpoints({ request, get: jest.fn(), post: jest.fn().mockResolvedValue({}), put: jest.fn(), create: jest.fn() } as never);
    await ep.raiseEmergency('c1', raiseBody('F1', 'Ward A'), 'k1');
    expect(request).toHaveBeenCalledWith('POST', '/api/v1/hospital-operations/emergency-codes/c1/broadcasts', { body: { facilityId: 'F1', locationText: 'Ward A' }, idempotencyKey: 'k1' });
    expect(paths.emergencyAck('b1')).toBe('/api/v1/hospital-operations/emergency-codes/broadcasts/b1/acknowledgements');
    expect(paths.emergencyActive).toBe('/api/v1/hospital-operations/emergency-codes/broadcasts/active');
  });
});

describe('display', () => {
  it('active only; not acknowledged by me first, then newest', () => {
    const list = sortBroadcasts([bc('old', '2026-11-20T09:00:00Z'), bc('acked', '2026-11-20T11:00:00Z', true), bc('new', '2026-11-20T10:00:00Z'), bc('ended', '2026-11-20T12:00:00Z', false, 'ended')]);
    expect(list.map((b) => b.id)).toEqual(['new', 'old', 'acked']);
  });
  it('labels and response text follow the language, with EN fallback', () => {
    expect(codeLabel({ labelEn: 'A', labelFr: 'B' }, 'fr')).toBe('B');
    expect(codeLabel({ labelEn: 'A', labelFr: '' }, 'fr')).toBe('A');
    expect(codeResponse({ responseEn: 'Go', responseFr: null }, 'fr')).toBe('Go');
  });
  it('EN/FR parity and interpolation', () => {
    expect(Object.keys(emFr).sort()).toEqual(Object.keys(emEn).sort());
    expect(Object.keys(dndFr).sort()).toEqual(Object.keys(dndEn).sort());
    expect(emText('en', 'ackCount', { n: 3, total: 9 })).toBe('3 of 9 acknowledged');
    expect(emText('fr', 'ackCount', { n: 3, total: 9 })).toBe('3 sur 9 ont accusé réception');
  });
});

describe('Do Not Disturb access', () => {
  it('opens the system DND page only on Android, falls back to app settings, never throws', async () => {
    const sendIntent = jest.fn().mockResolvedValue(undefined); const openSettings = jest.fn().mockResolvedValue(undefined);
    expect(await openDndSettings({ sendIntent, openSettings }, 'android')).toBe('dnd');
    expect(sendIntent).toHaveBeenCalledWith(DND_INTENT);
    expect(await openDndSettings({ sendIntent: jest.fn().mockRejectedValue(new Error('no')), openSettings }, 'android')).toBe('app');
    expect(await openDndSettings({ openSettings: jest.fn().mockRejectedValue(new Error('no')) }, 'android')).toBe('failed');
    expect(await openDndSettings({ sendIntent, openSettings }, 'ios')).toBe('failed');
  });
});

describe('demo fixtures', () => {
  afterEach(() => endDemo());
  it('synthetic catalogue is labelled as examples; one active broadcast; acknowledge flips acknowledgedByMe', async () => {
    startDemo('cashier');
    for (const c of demoEmergency.codes) expect(c.labelEn).toMatch(/^Example: .*\(demo\)$/);
    const get = async (p: string) => (await demoFetch(`https://x${p}`)).json();
    const active = await get(paths.emergencyActive) as { items: EmergencyBroadcast[] };
    expect(active.items).toHaveLength(1);
    expect(active.items[0]!.acknowledgedByMe).toBe(false);
    const res = await demoFetch(`https://x${paths.emergencyAck(active.items[0]!.id)}`, { method: 'POST' });
    expect(((await res.json()) as EmergencyBroadcast).acknowledgedByMe).toBe(true);
    const dash = await get(paths.practitionerDashboard) as { tiles: unknown[]; alerts: unknown[] };
    expect(Array.isArray(dash.alerts)).toBe(true);
    demoEmergency.acked.clear();
  });
  it('demo dashboard tiles carry order and severity', async () => {
    startDemo('clinician');
    const dash = await (await demoFetch(`https://x${paths.practitionerDashboard}`)).json() as { tiles: { order: number; severity: string }[]; alerts: { kind: string }[] };
    for (const t of dash.tiles) { expect(typeof t.order).toBe('number'); expect(['emergency', 'urgent', 'important', 'routine']).toContain(t.severity); }
    expect(dash.alerts.map((a) => a.kind)).toEqual(['emergency_code', 'critical_result_unacknowledged']);
  });
});
