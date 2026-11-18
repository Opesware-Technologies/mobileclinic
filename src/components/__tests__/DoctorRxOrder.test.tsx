/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DoctorConsultation prescription-order lifecycle (api.orders_medication): ON => the order is created through the typed client
 * (encounter payload carries no prescriptions); OFF => encounter payload unchanged, no order call. Synthetic data only.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';

vi.mock('../../context/AuthContext.tsx', () => ({ useAuth: () => ({ currentUser: { fullName: 'Synthetic Clinician' } }) }));

import { DoctorConsultation } from '../DoctorConsultation.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';
import { translations } from '../../i18n/translations.ts';

const t = translations.en;
const BASE = 'https://api.test';
const OP = '/api/v1/outpatient-clinical';
const RX = '/api/v1/orders-medication/prescription-orders';
const encounter = {
  id: 'enc-srv-1', patientId: 'p', patientName: 'P', clinicNumber: 'MC-1', date: '2026-11-14', createdAt: '2026-11-14T10:00:00Z',
  clinicianName: 'Dr. Michael Chen', clinicianRole: 'doctor', chiefComplaint: 'c', examinationNotes: 'n', primaryDiagnosis: 'Dx',
  labTests: [], prescriptions: [], followUpRequired: false,
};
const lot = { id: 'lot-1', facilityId: 'fac-1', name: 'Synthetic Amoxicillin', genericName: 'Amoxicillin', category: 'antibiotic', form: 'tablet', unit: 'strips', minThreshold: 10, batchNumber: 'SYN-1', expiryDate: '2028-01-01', stockQuantity: 50, lowStock: false, expired: false, version: 3, status: 'available' };
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
function installApi(flags: string[], rxStatus = 201) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flags.map((f) => [f, true])) });
    if (r.path === `${OP}/encounters`) return reply(201, { encounter, followUp: null, closedVisits: 0 });
    if (r.path === RX && r.method === 'POST') return rxStatus < 300 ? reply(rxStatus, { id: 'rx-1', state: 'ordered', version: 1, lines: [] }) : reply(rxStatus, { title: 'ERR', status: rxStatus, detail: 'order refused' });
    if (r.path.startsWith('/api/v1/orders-medication/stock-lots')) return reply(200, { items: [lot], nextCursor: null });
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); Element.prototype.scrollIntoView = vi.fn(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

async function run(flags: string[], rxStatus?: number, fillSignoff = true) {
  const reqs = installApi(flags, rxStatus);
  const patient = offlineDb.getPatients()[0];
  render(<DoctorConsultation language="en" selectedPatientId={patient.id} onSelectPatient={vi.fn()} onOpenEncounterSlip={vi.fn()} onDataMutated={vi.fn()} />);
  await waitFor(() => expect(reqs.some((r) => r.path.startsWith('/api/v1/platform'))).toBe(true));
  await new Promise((r) => setTimeout(r, 20));
  if (flags.includes('orders_medication')) {
    await screen.findByRole('option', { name: /Synthetic Amoxicillin/ });
    fireEvent.change(screen.getByDisplayValue(/Synthetic Amoxicillin/).closest('select') ?? screen.getAllByRole('combobox')[0], { target: { value: 'lot-1' } });
  }
  fireEvent.click(screen.getByRole('button', { name: new RegExp(t.addPrescription, 'i') }));
  if (flags.includes('orders_medication') && fillSignoff) {
    fireEvent.change(await screen.findByLabelText('Prescriber licence number'), { target: { value: 'LIC-SYN-1' } });
    fireEvent.change(screen.getByLabelText('Signature reference'), { target: { value: 'SIG-SYN-1' } });
  }
  fireEvent.change(screen.getByPlaceholderText('e.g. Malaria (Uncomplicated)'), { target: { value: 'Uncomplicated Malaria' } });
  fireEvent.click(screen.getByRole('button', { name: new RegExp(t.completeEncounter, 'i') }));
  return reqs;
}

describe('DoctorConsultation prescription order lifecycle', { timeout: 30000 }, () => {
  it('flag OFF: prescriptions stay in the encounter payload, no order call', async () => {
    const reqs = await run(['outpatient_clinical']);
    await waitFor(() => expect(reqs.some((r) => r.path === `${OP}/encounters`)).toBe(true));
    const enc = reqs.find((r) => r.path === `${OP}/encounters`)!;
    expect(enc.body.prescriptions.length).toBe(1);
    expect(reqs.some((r) => r.path === RX)).toBe(false);
  });

  it('flag ON: order created via typed client with Idempotency-Key; encounter carries no prescriptions', async () => {
    const reqs = await run(['outpatient_clinical', 'orders_medication']);
    await waitFor(() => expect(reqs.some((r) => r.path === RX && r.method === 'POST')).toBe(true));
    const enc = reqs.find((r) => r.path === `${OP}/encounters`)!;
    expect(enc.body.prescriptions).toEqual([]);
    const rx = reqs.find((r) => r.path === RX && r.method === 'POST')!;
    expect(rx.body.encounterId).toBe('enc-srv-1');
    expect(rx.body.prescriberLicenceNumber).toBe('LIC-SYN-1');
    expect(rx.body.signatureRef).toBe('SIG-SYN-1');
    expect(rx.body.lines).toHaveLength(1);
    expect(rx.headers['Idempotency-Key']).toMatch(/\S{8,}/);
  });

  it('flag ON + order error: visible, says the encounter was saved', async () => {
    await run(['outpatient_clinical', 'orders_medication'], 500);
    expect(await screen.findByText(/Encounter saved, but the prescription order was not created/)).toBeInTheDocument();
  });

  it('switching patient clears the previous patient draft (diagnosis, prescriptions)', async () => {
    installApi([]);
    const [p1, p2] = offlineDb.getPatients();
    const props = { language: 'en' as const, onSelectPatient: vi.fn(), onOpenEncounterSlip: vi.fn(), onDataMutated: vi.fn() };
    const { rerender } = render(<DoctorConsultation {...props} selectedPatientId={p1.id} />);
    fireEvent.click(screen.getByRole('button', { name: new RegExp(t.addPrescription, 'i') }));
    fireEvent.change(screen.getByPlaceholderText('e.g. Malaria (Uncomplicated)'), { target: { value: 'Draft Dx for first patient' } });
    expect(screen.getByDisplayValue('Draft Dx for first patient')).toBeInTheDocument();
    rerender(<DoctorConsultation {...props} selectedPatientId={p2.id} />);
    await waitFor(() => expect(screen.queryByDisplayValue('Draft Dx for first patient')).toBeNull());
    expect((screen.getByPlaceholderText('e.g. Malaria (Uncomplicated)') as HTMLInputElement).value).toBe('');
  });
});
