/** The typed client against the real portal paths, using the demo server (server-shaped DTOs) and a recording client. */
import type { ApiClient } from '../../api/client';
import { createPatientApi, parseRange, patientPaths, slot } from '../api';
import { demoClient } from '../demo';

function recorder() {
  const calls: { m: string; path: string; body?: unknown; extra?: unknown }[] = [];
  const pages: Record<string, { items: unknown[]; nextCursor: string | null }[]> = {};
  const c = {
    get: async (path: string, q?: { cursor?: string }) => { calls.push({ m: 'GET', path, extra: q }); const p = pages[path]; return p ? p[q?.cursor ? Number(q.cursor) : 0] : { items: [], nextCursor: null }; },
    create: async (path: string, body: unknown) => { calls.push({ m: 'CREATE', path, body }); return { id: 'x', status: 'requested', startsAt: new Date().toISOString() }; },
    post: async (path: string, body?: unknown, extra?: unknown) => { calls.push({ m: 'POST', path, body, extra }); return { id: 'x', status: 'cancelled', startsAt: new Date().toISOString() }; },
    put: async (path: string, body: unknown, v?: number) => { calls.push({ m: 'PUT', path, body, extra: v }); return body; },
  };
  return { c: c as unknown as ApiClient, calls, pages };
}

describe('patient portal client', () => {
  it('binds to the portal-backend paths', () => {
    expect(patientPaths.appointments('p 1')).toBe('/api/v1/outpatient-clinical/portal/patients/p%201/appointments');
    expect(patientPaths.labResults('p')).toBe('/api/v1/diagnostics/portal/patients/p/lab-results');
    expect(patientPaths.imagingResults('p')).toBe('/api/v1/diagnostics/portal/patients/p/imaging-results');
    expect(patientPaths.prescriptions('p')).toBe('/api/v1/orders-medication/portal/patients/p/prescriptions');
    expect(patientPaths.invoice('p', 'v')).toBe('/api/v1/revenue-cycle/portal/patients/p/invoices/v');
    expect(patientPaths.mobileMoney('p', 'v')).toBe('/api/v1/revenue-cycle/portal/patients/p/invoices/v/mobile-money-payments');
    expect(patientPaths.documents('p')).toBe('/api/v1/governance/portal/patients/p/documents');
    expect(patientPaths.messages('p')).toBe('/api/v1/patient-engagement/portal/patients/p/messages');
    expect(patientPaths.markRead('p', 'm')).toBe('/api/v1/patient-engagement/portal/patients/p/messages/m/read');
    expect(patientPaths.contact('p')).toBe('/api/v1/patient-access/portal/patients/p/contact');
  });
  it('follows nextCursor across pages', async () => {
    const r = recorder();
    r.pages[patientPaths.documents('p')] = [{ items: [{ id: 'd1', title: 'A', verificationCode: 'X' }], nextCursor: '1' }, { items: [{ id: 'd2', title: 'B', verificationCode: 'Y' }], nextCursor: null }];
    const d = await createPatientApi(r.c).documents('p');
    expect(d.items.map((x) => x.id)).toEqual(['d1', 'd2']);
  });
  it('sends If-Match on cancel/reschedule, a slot on request, and version on contact PUT', async () => {
    const r = recorder(); const api = createPatientApi(r.c);
    await api.cancelAppointment('p', { id: 'a1', version: 4 }, 'Travelling');
    expect(r.calls.at(-1)).toEqual({ m: 'POST', path: patientPaths.cancelAppointment('p', 'a1'), body: { reason: 'Travelling' }, extra: { ifMatch: 4 } });
    await api.rescheduleAppointment('p', { id: 'a1', version: 5 }, { preferredDate: '2099-02-03', reason: 'Work' });
    expect(r.calls.at(-1)).toMatchObject({ path: patientPaths.rescheduleAppointment('p', 'a1'), body: { ...slot('2099-02-03', 'any'), reason: 'Work' }, extra: { ifMatch: 5 } });
    await api.requestAppointment('p', { facilityId: 'F', visitTypeCode: 'FOLLOW_UP', preferredDate: '2099-02-03', period: 'morning' });
    expect(r.calls.at(-1)).toMatchObject({ m: 'CREATE', body: { facilityId: 'F', visitTypeCode: 'FOLLOW_UP', ...slot('2099-02-03', 'morning') } });
    await api.updateContact('p', { phone: '+237677000000', version: 3 });
    expect(r.calls.at(-1)).toEqual({ m: 'PUT', path: patientPaths.contact('p'), body: { phone: '+237677000000' }, extra: 3 });
    await api.pay('p', { invoiceId: 'v1', amount: 500, provider: 'MTN MoMo', payerPhone: '+237677000000' });
    expect(r.calls.at(-1)).toMatchObject({ m: 'CREATE', path: patientPaths.mobileMoney('p', 'v1'), body: { amount: 500, provider: 'MTN MoMo', payerPhone: '+237677000000' } });
  });
  it('normalises server DTOs (demo server)', async () => {
    const api = createPatientApi(demoClient());
    const a = (await api.appointments('pp1')).items;
    expect(a.find((x) => x.id === 'a1')).toMatchObject({ status: 'booked', visitType: 'Follow up', canCancel: true, version: 1 });
    expect(a.find((x) => x.id === 'a4')).toMatchObject({ status: 'cancelled', canCancel: false, reason: 'Travelling' });
    const r = (await api.labResults('pp1')).items.find((x) => x.id === 'r1')!;
    expect(r.observations[0]).toMatchObject({ name: 'Haemoglobin', refLow: 12, refHigh: 16, flag: 'L' });
    expect(r.seen).toBe(false);
    const rx = (await api.prescriptions('pp1')).items;
    expect(rx.map((x) => x.status)).toEqual(['dispensed', 'active']);
    const inv = (await api.invoices('pp1')).items.find((x) => x.id === 'v1')!;
    expect(inv.payments[0]).toMatchObject({ receiptNumber: 'RCT-DEMO-0911', method: 'Cash' });
    expect((await api.invoice('pp1', 'v1')).lines).toHaveLength(4);
    expect((await api.documents('pp1')).items[0]).toMatchObject({ kind: 'Clinical summary', verificationCode: 'MB7Q-K2DX-49TA' });
    const m = (await api.messages('pp1')).items;
    expect(m.find((x) => x.id === 'm3')).toMatchObject({ outgoing: true, read: true });
    expect(m.find((x) => x.id === 'm1')).toMatchObject({ outgoing: false, read: false, from: 'Care team' });
    expect(await api.contact('pp1')).toMatchObject({ village: 'Sampleville', version: 3 });
    const before = inv.balanceDue;
    await api.pay('pp1', { invoiceId: 'v1', amount: 5000, provider: 'Orange Money', payerPhone: '+237699000000' });
    expect((await api.invoice('pp1', 'v1')).balanceDue).toBe(before - 5000);
  });
  it('parses reference ranges', () => {
    expect(parseRange('3.9-5.6')).toEqual({ refLow: 3.9, refHigh: 5.6 });
    expect(parseRange('< 5')).toEqual({ refHigh: 5 });
    expect(parseRange('Negative')).toEqual({ refText: 'Negative' });
  });
});
