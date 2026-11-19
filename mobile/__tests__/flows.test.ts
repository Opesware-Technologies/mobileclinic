import { createApiClient } from '../src/api/client';
import { flowEndpoints, RELATIONSHIPS } from '../src/flows/api';
import { createDraftStore, draftKey } from '../src/flows/drafts';
import { medicationTimeline, prnStatuses, formatInterval, type MedOrder } from '../src/flows/meds';
import { patientLabel } from '../src/flows/display';
import { flowEn, flowFr, flowLabel, flowText } from '../src/flows/strings';
import { ageFrom, dobError, intRangeError, phoneOk, yearError } from '../src/flows/validation';
import { canOpen } from '../src/auth/roles';
import type { EmarTask } from '../src/api/types';

function recorder(body: unknown = {}) {
  const calls: { url: string; method: string; headers: Record<string, string>; body?: string }[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    calls.push({ url, method: String(init.method), headers: init.headers as Record<string, string>, body: init.body as string | undefined });
    return new Response(JSON.stringify(body), { status: 200 });
  }) as unknown as typeof fetch;
  return { calls, fe: flowEndpoints(createApiClient({ baseUrl: 'https://h', getAccessToken: async () => 't', refreshAccessToken: async () => null, fetchImpl })) };
}

describe('handover and progress-note wiring', () => {
  it('sends Idempotency-Key on writes and If-Match on acknowledge / sign', async () => {
    const { calls, fe } = recorder({ items: [] });
    await fe.handovers({ facilityId: 'f1', status: 'open' });
    await fe.writeHandover({ patientId: 'p1', situation: 's', background: 'b', assessment: 'a', recommendation: 'r' }, 'k1');
    await fe.acknowledgeHandover('h 1', 3);
    await fe.writeProgressNote({ patientId: 'p1', template: 'soap', subjective: 's', objective: null, assessment: null, plan: null }, 'k2');
    await fe.signProgressNote('n1', 1);
    await fe.progressNotes('p1');
    expect(calls.map((c) => `${c.method} ${c.url}`)).toEqual([
      'GET https://h/api/v1/outpatient-clinical/handovers?facilityId=f1&status=open&limit=50',
      'POST https://h/api/v1/outpatient-clinical/handovers',
      'POST https://h/api/v1/outpatient-clinical/handovers/h%201/acknowledge',
      'POST https://h/api/v1/outpatient-clinical/progress-notes',
      'POST https://h/api/v1/outpatient-clinical/progress-notes/n1/sign',
      'GET https://h/api/v1/outpatient-clinical/patients/p1/progress-notes',
    ]);
    expect(calls[1]!.headers['Idempotency-Key']).toBe('k1');
    expect(calls[2]!.headers['If-Match']).toBe('3');
    expect(calls[4]!.headers['If-Match']).toBe('1');
  });

  it('roles: handover clinician|nurse, note writing clinician only', () => {
    expect(canOpen(['triage_nurse'], 'handover')).toBe(true);
    expect(canOpen(['pharmacist'], 'handover')).toBe(false);
    expect(canOpen(['triage_nurse'], 'progressNotes')).toBe(true);
    expect(canOpen(['triage_nurse'], 'progressNoteWrite')).toBe(false);
    expect(canOpen(['clinician'], 'progressNoteWrite')).toBe(true);
  });
});

describe('forms', () => {
  it('range errors are translated and carry the unit', () => {
    const r = { min: 0, max: 130, unitKey: 'yearsShort' as const };
    expect(intRangeError('', r, 'en')).toBeNull();
    expect(intRangeError('42', r, 'en')).toBeNull();
    expect(intRangeError('131', r, 'en')).toBe('Enter a whole number from 0 to 130 y.');
    expect(intRangeError('4.5', r, 'fr')).toBe('Saisissez un nombre entier de 0 à 130 ans.');
  });
  it('EN and FR have the same keys', () => { expect(Object.keys(flowFr).sort()).toEqual(Object.keys(flowEn).sort()); });
  it('enum labels never show raw underscores', () => {
    expect(flowLabel('fr', 'task_', 'result_sign_off')).toBe('Validation de résultat');
    expect(flowLabel('en', 'task_', 'new_type')).toBe('new type');
    expect(flowText('en', 'stepOf', { n: 1, total: 2 })).toBe('Step 1 of 2');
  });
  it('patients show name + clinic number', () => {
    expect(patientLabel('Synthetic Name', 'MC-1')).toBe('Synthetic Name · MC-1');
    expect(patientLabel(null, null)).toBe('—');
  });
});

describe('encrypted drafts', () => {
  const mem = () => { const m = new Map<string, string>(); return { m, s: { getItem: async (k: string) => m.get(k) ?? null, setItem: async (k: string, v: string) => { m.set(k, v); }, removeItem: async (k: string) => { m.delete(k); } } }; };
  it('saves, restores, expires and clears under the mb. prefix (wiped on sign-out)', async () => {
    let now = 1000;
    const { m, s } = mem();
    const d = createDraftStore(s, () => now, 5000);
    await d.save('u1', 'reg', { fullName: 'Synthetic' });
    expect([...m.keys()]).toEqual([draftKey('u1', 'reg')]);
    expect(draftKey('u1', 'reg').startsWith('mb.')).toBe(true);
    expect(await d.load('u1', 'reg')).toEqual({ fullName: 'Synthetic' });
    expect(await d.load('u2', 'reg')).toBeNull();
    now = 7000;
    expect(await d.load('u1', 'reg')).toBeNull();
    expect(m.size).toBe(0);
  });
});

describe('medication history and PRN (read-only)', () => {
  const order = (id: string, extra: Partial<MedOrder> = {}): MedOrder => ({ id, patientId: 'p', drugCode: 'D', drugName: 'Drug ' + id, doseValue: 1, doseUnit: 'mg', route: 'oral', timeCritical: false, orderedBy: 'x', createdAt: '2026-01-01T00:00:00Z', facilityId: null, drugClass: null, ...extra } as MedOrder);
  const task = (id: string, orderId: string, status: EmarTask['status'], at: string): EmarTask => ({ id, orderId, patientId: 'p', scheduledAt: at, status, administeredAt: status === 'given' ? at : null } as EmarTask);
  const tasks = [task('t1', 'a', 'given', '2026-01-01T08:00:00Z'), task('t2', 'a', 'given', '2026-01-01T10:00:00Z'), task('t3', 'b', 'scheduled', '2026-01-01T12:00:00Z')];
  it('timeline is newest first and joins the order', () => {
    const tl = medicationTimeline(tasks, new Map([['a', order('a')]]));
    expect(tl.map((e) => e.task.id)).toEqual(['t3', 't2', 't1']);
    expect(tl[1]!.order?.drugName).toBe('Drug a');
  });
  it('PRN: next allowed = last given + the ORDER interval; no interval => nothing computed', () => {
    const [s] = prnStatuses([order('a', { prn: true, prnMinIntervalMinutes: 240 })], tasks, new Date('2026-01-01T12:00:00Z'));
    expect(s!.lastGivenAt).toBe('2026-01-01T10:00:00Z');
    expect(s!.nextAllowedAt).toBe('2026-01-01T14:00:00.000Z');
    expect(s!.allowedNow).toBe(false);
    const [n] = prnStatuses([order('a', { prn: true })], tasks);
    expect(n!.nextAllowedAt).toBeNull();
    expect(n!.allowedNow).toBeNull();
    expect(prnStatuses([order('b')], tasks)).toEqual([]);
    expect(formatInterval(90, { h: 'h', min: 'min' })).toBe('1 h 30 min');
  });
});

describe('date of birth and emergency contacts', () => {
  const today = new Date('2026-11-19T10:00:00Z');
  it('validates DOB and estimated year with translated messages', async () => {
    expect(dobError('1990-02-30', 'en', today)).toMatch(/real date/);
    expect(dobError('2030-01-01', 'fr', today)).toMatch(/futur/);
    expect(dobError('1990-02-28', 'en', today)).toBeNull();
    expect(yearError('1800', 'en', today)).toBe('Enter a year from 1896 to 2026.');
    expect(yearError('1980', 'en', today)).toBeNull();
    expect(ageFrom('1980-12-01', today)).toBe(45);
    expect(ageFrom('1980-11-19', today)).toBe(46);
    expect(phoneOk('+237 6000 00001')).toBe(true);
    expect(phoneOk('abc')).toBe(false);
  });
  it('relationship labels exist in EN and FR', async () => {
    for (const r of RELATIONSHIPS) { expect(flowLabel('en', 'rel_', r)).not.toContain('_'); expect(flowLabel('fr', 'rel_', r)).not.toContain('_'); }
  });
  it('registers with details through one call with an Idempotency-Key', async () => {
    const { calls, fe } = recorder({ patient: { id: 'p1' }, emergencyContacts: [] });
    await fe.registerWithDetails({ patient: {} as never, dateOfBirth: '1980-01-01', dateOfBirthApproximate: true, emergencyContacts: [{ fullName: 'S', phone: '+237600000001', relationship: 'parent', primary: true }] }, 'k9');
    await fe.portalEmergencyContacts('p1');
    expect(calls[0]).toMatchObject({ method: 'POST', url: 'https://h/api/v1/patient-access/registrations' });
    expect(calls[0]!.headers['Idempotency-Key']).toBe('k9');
    expect(calls[1]!.url).toBe('https://h/api/v1/patient-access/portal/patients/p1/emergency-contacts');
  });
});
