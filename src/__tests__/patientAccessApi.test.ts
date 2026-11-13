import { describe, it, expect } from 'vitest';
import { createOpesApiClient, ApiProblem, isApiModuleEnabled } from '../api/opesClient';
import { createPatientAccessApi, newIdempotencyKey } from '../api/patientAccessApi';

type Call = { url: string; init: RequestInit };

function setup(responder: (c: Call) => { status?: number; body?: unknown } = () => ({ body: {} })) {
  const calls: Call[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const c = { url, init };
    calls.push(c);
    const r = responder(c);
    const status = r.status ?? 200;
    return { ok: status >= 200 && status < 300, status, json: async () => r.body } as Response;
  }) as unknown as typeof fetch;
  const api = createPatientAccessApi(createOpesApiClient({ baseUrl: 'https://api.test', getToken: async () => 'tok', fetchImpl }));
  return { api, calls };
}
const h = (c: Call) => c.init.headers as Record<string, string>;

describe('patient_access API client', () => {
  it('sends the bearer token and builds query strings (skips empty values)', async () => {
    const { api, calls } = setup();
    await api.listPatients({ q: 'zoé & co', ageBracket: 'pediatric', includeArchived: false, limit: 20 });
    expect(calls[0].url).toBe('https://api.test/api/v1/patient-access/patients?q=zo%C3%A9%20%26%20co&ageBracket=pediatric&limit=20');
    expect(h(calls[0]).Authorization).toBe('Bearer tok');
    await api.listPatients();
    expect(calls[1].url).toBe('https://api.test/api/v1/patient-access/patients');
  });

  it('registerPatient always carries an Idempotency-Key and a retry can reuse the same one', async () => {
    const { api, calls } = setup();
    const input = { facilityId: 'f1', fullName: 'A', age: 1, gender: 'male', phone: '1', village: 'v' } as const;
    await api.registerPatient(input);
    await api.registerPatient(input, 'retry-key');
    await api.registerPatient(input, 'retry-key');
    expect(h(calls[0])['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(h(calls[1])['Idempotency-Key']).toBe('retry-key');
    expect(h(calls[2])['Idempotency-Key']).toBe('retry-key');
    expect(calls[0].init.method).toBe('POST');
    expect(newIdempotencyKey()).not.toBe(newIdempotencyKey());
  });

  it('uses If-Match for updates and clinic-number edits; encodes ids', async () => {
    const { api, calls } = setup();
    await api.updatePatient('p/1', 3, { facilityId: 'f1', fullName: 'A', age: 1, gender: 'male', phone: '1', village: 'v' });
    expect(calls[0].url).toBe('https://api.test/api/v1/patient-access/patients/p%2F1');
    expect(h(calls[0])['If-Match']).toBe('3');
    await api.changeClinicNumber('p1', 4, 'MC-2026-0900', 'card');
    expect(calls[1].url).toMatch(/patients\/p1\/clinic-number$/);
    expect(h(calls[1])['If-Match']).toBe('4');
    expect(JSON.parse(calls[1].init.body as string)).toEqual({ clinicNumber: 'MC-2026-0900', reason: 'card' });
  });

  it('archive returns nothing on 204 and numbering uses the resource path', async () => {
    const { api, calls } = setup((c) => (c.url.endsWith('/archive') ? { status: 204 } : { body: { prefix: 'MC', start: 85 } }));
    await expect(api.archivePatient('p1', 'duplicate')).resolves.toBeUndefined();
    expect(JSON.parse(calls[0].init.body as string)).toEqual({ reason: 'duplicate' });
    await api.getNumbering();
    await api.updateNumbering('fac_1', 'HDB');
    await api.updateNumbering('fac_1', 'HDB', 500);
    expect(calls[1].url).toBe('https://api.test/api/v1/patient-access/numbering/default');
    expect(JSON.parse(calls[2].init.body as string)).toEqual({ prefix: 'HDB' });
    expect(JSON.parse(calls[3].init.body as string)).toEqual({ prefix: 'HDB', start: 500 });
  });

  it('insurance calls: enrol needs an idempotency key; verify distinguishes insurer vs manual override', async () => {
    const { api, calls } = setup();
    await api.enrollPolicy({ patientId: 'p1', provider: 'CNPS', policyNumber: 'X', expiryDate: '2027-01-01', coverageLevel: 'VIP', status: 'pending_verification' });
    expect(h(calls[0])['Idempotency-Key']).toBeTruthy();
    await api.verifyPolicy('pol1');
    await api.verifyPolicy('pol1', 'certificate 12');
    expect(JSON.parse(calls[1].init.body as string)).toEqual({});
    expect(JSON.parse(calls[2].init.body as string)).toEqual({ offlineOverrideReason: 'certificate 12' });
    await api.listPolicies('p1', { limit: 5 });
    expect(calls[3].url).toBe('https://api.test/api/v1/patient-access/insurance-policies?patientId=p1&limit=5');
    await api.listVerifications('pol1', { cursor: 'abc' });
    expect(calls[4].url).toMatch(/\/pol1\/verifications\?cursor=abc$/);
  });

  it('migration sends the parsed browser export and defaults to a dry run', async () => {
    const { api, calls } = setup();
    await api.migrateBrowserExport('fac_1', JSON.stringify({ patients: [], policies: [], inventory: [{ id: 'x' }] }));
    const body = JSON.parse(calls[0].init.body as string);
    expect(body.dryRun).toBe(true);
    expect(body.facilityId).toBe('fac_1');
    expect(body.data.inventory).toHaveLength(1);
    await api.migrateBrowserExport('fac_1', '{"patients":[]}', false);
    expect(JSON.parse(calls[1].init.body as string).dryRun).toBe(false);
  });

  it('surfaces RFC 9457 problems as ApiProblem and the module flag defaults to OFF', async () => {
    const { api } = setup(() => ({ status: 412, body: { title: 'VERSION_CONFLICT', status: 412, detail: 'version mismatch' } }));
    await expect(api.updatePatient('p1', 1, { facilityId: 'f', fullName: 'A', age: 1, gender: 'male', phone: '1', village: 'v' })).rejects.toMatchObject({ status: 412, message: 'version mismatch' });
    await expect(api.getPatient('p1')).rejects.toBeInstanceOf(ApiProblem);
    expect(isApiModuleEnabled(undefined, 'patient_access')).toBe(false);
    expect(isApiModuleEnabled({ patient_access: true }, 'patient_access')).toBe(true);
    expect(isApiModuleEnabled({ patient_access: false }, 'patient_access')).toBe(false);
  });
});
