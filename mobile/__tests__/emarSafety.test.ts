import { administerBody, missingStep, type Bedside } from '../src/emar/administerBody';
import { createApiClient } from '../src/api/client';
import { endpoints } from '../src/api/endpoints';
import { en, fr } from '../src/i18n/strings';
import type { EmarOrder, EmarSafetyCheck } from '../src/api/types';

const order = { id: 'o1', patientId: 'p1', drugCode: 'amx', drugName: 'Amoxicillin', doseValue: 500, doseUnit: 'mg', route: 'oral' } as EmarOrder;
const base: Bedside = { bandCode: null, manualIdReason: '', idsConfirmed: false, productBarcode: null, manualMedReason: '', witnessToken: null, lateReason: '', allergyReason: '' };
const safe = (x: Partial<EmarSafetyCheck> = {}) => ({ taskId: 't', patientId: 'p1', highAlert: false, allergyLevel: 'none', allergyMatches: [], allergiesRecorded: true, ...x }) as EmarSafetyCheck;

describe('eMAR bedside evidence (C-01, C-02, C-04, C-07)', () => {
  it('sends the scanned wristband and barcode, never the order values as proof', () => {
    const b = administerBody(order, 'p1', { ...base, bandCode: 'WB-X', idsConfirmed: true, productBarcode: '0109506000134352' });
    expect(b).toMatchObject({ identificationMethod: 'wristband_scan', wristbandCode: 'WB-X', patientId: null, productBarcode: '0109506000134352', drugCode: null, identityConfirmed: true });
  });
  it('manual identification and manual product carry reasons', () => {
    const b = administerBody(order, 'p1', { ...base, manualIdReason: 'band damaged', manualMedReason: 'label torn', idsConfirmed: true });
    expect(b).toMatchObject({ identificationMethod: 'manual_override', patientId: 'p1', identificationOverrideReason: 'band damaged', productOverrideReason: 'label torn', drugCode: 'amx' });
  });
  it('blocks give until each step is done', () => {
    expect(missingStep(base, safe(), false)).toBe('patient');
    const ok = { ...base, bandCode: 'WB-X', idsConfirmed: true, productBarcode: '1' };
    expect(missingStep({ ...ok, idsConfirmed: false }, safe(), false)).toBe('identifiers');
    expect(missingStep({ ...ok, productBarcode: null }, safe(), false)).toBe('medication');
    expect(missingStep(ok, safe({ allergyLevel: 'stop' }), false)).toBe('allergy_stop');
    expect(missingStep({ ...ok, allergyReason: 'x' }, safe({ allergyLevel: 'stop' }), false)).toBe('allergy_stop');
    expect(missingStep(ok, safe({ allergyLevel: 'warning' }), false)).toBe('allergy');
    expect(missingStep(ok, safe({ highAlert: true }), false)).toBe('witness');
    expect(missingStep({ ...ok, witnessToken: 'tok' }, safe({ highAlert: true }), true)).toBe('late');
    expect(missingStep(ok, safe(), false)).toBeNull();
  });
  it('calls the safety-check and witness endpoints', async () => {
    const calls: string[] = [];
    const fetchImpl = (async (url: string, init: RequestInit) => { calls.push(`${init.method} ${url} ${init.body ?? ''}`); return new Response('{}', { status: 200 }); }) as unknown as typeof fetch;
    const ep = endpoints(createApiClient({ baseUrl: 'https://h', getAccessToken: async () => 't', refreshAccessToken: async () => null, fetchImpl }));
    await ep.emarSafety('t1');
    await ep.emarWitness('t1', 'w1', '730194', 'k');
    expect(calls[0]).toContain('GET https://h/api/v1/orders-medication/emar/administrations/t1/safety-check');
    expect(calls[1]).toContain('POST https://h/api/v1/orders-medication/emar/administrations/t1/witness');
  });
  it('has EN and FR strings', () => { for (const k of ['emarHighAlert', 'emarAllergyStop', 'dob', 'emarConfirmIds'] as const) { expect(en[k]).toBeTruthy(); expect(fr[k]).toBeTruthy(); } });
});

describe('offline high-alert double check (owner decision)', () => {
  it('offline, a typed witness PIN satisfies the double check and travels in the body', () => {
    const { wipeSecrets } = jest.requireActual('../src/offline/queue') as typeof import('../src/offline/queue');
    const ow = { witnessUserId: 'w1', pin: '604182', witnessedAt: '2026-11-19T10:00:00Z' };
    const ok = { ...base, bandCode: 'WB-X', idsConfirmed: true, productBarcode: '1', offlineWitness: ow };
    expect(missingStep(ok, safe({ highAlert: true }), false, false)).toBe('witness');   // online: token flow only
    expect(missingStep(ok, safe({ highAlert: true }), false, true)).toBeNull();
    expect(missingStep({ ...ok, offlineWitness: { ...ow, pin: '12' } }, safe({ highAlert: true }), false, true)).toBe('witness');
    const body = administerBody(order, 'p1', ok) as unknown as Record<string, unknown>;
    expect(body.offlineWitness).toEqual(ow);
    expect((wipeSecrets(body) as { offlineWitness: { pin: unknown } }).offlineWitness.pin).toBeNull();
  });
});

describe('queued offline witness PIN', () => {
  it('is wiped from the stored item when the server refuses it', async () => {
    const { createWriteQueue } = jest.requireActual('../src/offline/queue') as typeof import('../src/offline/queue');
    const { ApiProblem } = jest.requireActual('../src/api/problem') as typeof import('../src/api/problem');
    const mem = new Map<string, string>();
    const storage = { getItem: async (k: string) => mem.get(k) ?? null, setItem: async (k: string, v: string) => { mem.set(k, v); }, removeItem: async (k: string) => { mem.delete(k); } };
    const q = createWriteQueue(storage);
    await q.setOwner('nurse-a');
    await q.enqueue({ kind: 'emar_administer', path: '/x', idempotencyKey: 'k', label: 'KCl', refId: 't1', body: { offlineWitness: { witnessUserId: 'w1', pin: '604182', witnessedAt: 'z' } } });
    await q.replay(async () => { throw new ApiProblem(422, { status: 422, title: 'RESOLUTION_REFUSED', detail: 'wrong PIN' } as never); });
    expect(q.failedCount()).toBe(1);
    expect([...mem.values()].join('')).not.toContain('604182');
  });
});
