/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Clinical workflow fixes: server lab orders/results in the consultation (F1), patient switch clears the draft (F2), server prescription-orders
 * linked to the encounter (F3), shared lab-order builder and point-of-care labelling (F4), signed-in clinician (F5), no client invoice in API mode (F6),
 * per-part modes and refused split combinations (F7), and the ordering desk's patient picker (F3).
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';

vi.mock('../../context/AuthContext.tsx', () => ({ useAuth: () => ({ currentUser: { fullName: 'Synthetic Clinician', clinicianRole: 'doctor', minSanteId: 'LIC-SYN-1' } }) }));

import { DoctorConsultation, consultationModes } from '../DoctorConsultation.tsx';
import { OrderingDeskPanel } from '../OrderingDeskPanel.tsx';
import { buildLabOrder, LAB_TEST_NAMES } from '../../api/diagnosticsLabOrder';
const esc = (s: string) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';
import { translations } from '../../i18n/translations.ts';

const BASE = 'https://api.test';
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
function installApi(flagsOn: string[], handler: (r: Req) => { status: number; body: unknown } | undefined) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    const h = handler(r);
    return h ? reply(h.status, h.body) : reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const flagsLoaded = async (reqs: Req[]) => { await waitFor(() => expect(reqs.some((r) => r.path.startsWith('/api/v1/platform'))).toBe(true)); await new Promise((r) => setTimeout(r, 0)); };

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); Element.prototype.scrollIntoView = vi.fn(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('buildLabOrder (shared with the lab dashboard)', () => {
  it('maps category, specimen and urgency, and needs a signed-in requester', () => {
    expect(buildLabOrder({ patientId: 'p', testName: 'Urine Dipstick (Prot/Gluc)', requestedBy: 'A' })).toMatchObject({ testCategory: 'urinalysis', specimenType: 'urine', urgency: 'urgent', requestedBy: 'A' });
    expect(buildLabOrder({ patientId: 'p', testName: 'Malaria RDT (Ag/Pf)', triageAcuity: 'emergency', requestedBy: 'A' }).urgency).toBe('stat_emergency');
    expect(buildLabOrder({ patientId: 'p', testName: 'Walk-in test', urgency: 'routine', category: 'serology', specimen: 'serum', requestedBy: 'A' })).toMatchObject({ testCategory: 'serology', urgency: 'routine' });
    expect(() => buildLabOrder({ patientId: 'p', testName: LAB_TEST_NAMES[0], requestedBy: ' ' })).toThrow();
  });
});

describe('consultationModes (mixed flags)', () => {
  it('shows each part and refuses the combinations that split a patient\'s orders', () => {
    expect(consultationModes(false, false, false)).toEqual({ encounter: 'offline', labs: 'offline', rx: 'offline' });
    expect(consultationModes(true, false, false)).toEqual({ encounter: 'server', labs: 'refused', rx: 'server' });
    expect(consultationModes(false, false, true).rx).toBe('refused');
    expect(consultationModes(true, true, true)).toEqual({ encounter: 'server', labs: 'server', rx: 'server-orders' });
  });
});

describe('DoctorConsultation', () => {
  const props = (id: string, onSelect = vi.fn()) => ({ language: 'en' as const, selectedPatientId: id, onSelectPatient: onSelect, onOpenEncounterSlip: vi.fn(), onDataMutated: vi.fn() });

  it('F2: switching patient clears the draft (with a confirm) so it can never be saved under another patient', async () => {
    const [a, b] = offlineDb.getPatients();
    const onSelect = vi.fn();
    const { rerender } = render(<DoctorConsultation {...props(a.id, onSelect)} />);
    const dx = screen.getByPlaceholderText('e.g. Malaria (Uncomplicated)') as HTMLInputElement;
    fireEvent.change(dx, { target: { value: 'Draft for A' } });
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
    const queue = offlineDb.getPreconsultQueue().find((q) => q.patientId !== a.id)!;
    fireEvent.click(screen.getAllByRole('button', { name: new RegExp(queue.patientName, 'i') })[0]);
    expect(confirm).toHaveBeenCalled();
    expect(onSelect).not.toHaveBeenCalled();
    rerender(<DoctorConsultation {...props(b.id, onSelect)} />);
    expect((screen.getByPlaceholderText('e.g. Malaria (Uncomplicated)') as HTMLInputElement).value).toBe('');
  });

  it('F4: a free-text result is a labelled point-of-care test', async () => {
    const p = offlineDb.getPatients()[0];
    render(<DoctorConsultation {...props(p.id)} />);
    fireEvent.click(screen.getByRole('button', { name: /Log point-of-care test/ }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Enter the bedside result first.');
    fireEvent.change(screen.getByLabelText(/Point-of-care test/), { target: { value: 'Negative' } });
    fireEvent.click(screen.getByRole('button', { name: /Log point-of-care test/ }));
    expect(screen.getAllByText('Point-of-care').length).toBe(1);
  });

  it('F1 + F5: API mode reads the patient\'s lab orders and results from diagnostics; requestedBy is the signed-in user', async () => {
    const p = offlineDb.getPatients()[0];
    const reqs = installApi(['diagnostics', 'outpatient_clinical'], (r) => {
      if (r.method === 'GET' && r.path.startsWith('/api/v1/diagnostics/lab-orders')) return { status: 200, body: { items: [{ id: 'lo1', accessionNumber: 'ACC-RES-9', patientId: p.id, testCategory: 'hematology', testName: 'Hemoglobin (Hb)', specimenType: 'blood', specimenStatus: 'completed', urgency: 'urgent', status: 'completed', results: [{ parameter: 'Hb', value: '11', unit: 'g/dL', referenceRange: 'x' }], hasCriticalResult: false }], nextCursor: null } };
      if (r.method === 'POST' && r.path === '/api/v1/diagnostics/lab-orders') return { status: 201, body: { id: 'lo2', testName: r.body.testName, accessionNumber: 'ACC-NEW' } };
      return undefined;
    });
    vi.spyOn(offlineDb, 'getLabOrders');
    render(<DoctorConsultation {...props(p.id)} />);
    expect(await screen.findByText('ACC-RES-9')).toBeInTheDocument();
    expect(screen.getByText(/Hb: 11 g\/dL/)).toBeInTheDocument();
    expect(reqs.some((r) => r.method === 'GET' && r.path.includes(`patientId=${p.id}`))).toBe(true);
    expect(screen.getByTestId('consult-modes')).toHaveTextContent(/Lab orders: server/);
    fireEvent.change(screen.getByLabelText(/^Indication/), { target: { value: 'Pallor' } });
    fireEvent.click(screen.getByText('Send to laboratory'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path === '/api/v1/diagnostics/lab-orders')).toBe(true));
    expect(reqs.find((r) => r.method === 'POST' && r.path === '/api/v1/diagnostics/lab-orders')!.body.requestedBy).toBe('Synthetic Clinician');
  });

  it('F3 + F6: orders ON => encounter carries no prescriptions, a prescription-order linked to the encounter is created, no client invoice', async () => {
    const p = offlineDb.getPatients()[0];
    const enc = { id: 'enc-77', patientId: p.id, patientName: p.fullName, clinicNumber: 'x', date: '2026-11-19', clinicianName: 'Synthetic Clinician', clinicianRole: 'doctor', chiefComplaint: 'c', examinationNotes: 'n', primaryDiagnosis: 'Dx', labTests: [], prescriptions: [], followUpRequired: false };
    const reqs = installApi(['outpatient_clinical', 'orders_medication', 'diagnostics'], (r) => {
      if (r.method === 'POST' && r.path.endsWith('/encounters')) return { status: 201, body: { encounter: enc, followUp: null, closedVisits: 0 } };
      if (r.method === 'POST' && r.path.endsWith('/prescription-orders')) return { status: 201, body: { id: 'po1' } };
      if (r.method === 'GET' && r.path.startsWith('/api/v1/orders-medication/stock-lots')) return { status: 200, body: { items: [{ id: 'lot-1', name: 'Synthetic drug', category: 'antimalarial', form: 'tablet', unit: 'tabs', stockQuantity: 50, batchNumber: 'B1' }], nextCursor: null } };
      if (r.method === 'GET' && r.path.startsWith('/api/v1/orders-medication/prescription-orders')) return { status: 200, body: { items: [{ id: 'po1', patientId: p.id, encounterId: 'enc-77', state: 'pending_verification', lines: [{ medicationName: 'Synthetic drug', quantityOrdered: 3 }] }], nextCursor: null } };
      return undefined;
    });
    const inv = vi.spyOn(offlineDb, 'createInvoice');
    render(<DoctorConsultation {...props(p.id)} />);
    await flagsLoaded(reqs);
    expect(await screen.findByTestId('rx-orders')).toBeInTheDocument();
    expect(await screen.findByTestId('rx-order-row')).toHaveTextContent('Synthetic drug x3');
    await waitFor(() => expect(reqs.some((r) => r.path.startsWith('/api/v1/orders-medication/stock-lots'))).toBe(true));
    await new Promise((r) => setTimeout(r, 20));
    // Nothing is pre-filled: the prescriber picks every field of the line.
    const t = translations.en;
    fireEvent.change(screen.getByLabelText(new RegExp(`^${esc(t.selectMedication)}`)), { target: { value: 'lot-1' } });
    fireEvent.change(screen.getByPlaceholderText('e.g. 500 mg or 1 tablet'), { target: { value: '1 tablet' } });
    fireEvent.change(screen.getByLabelText(new RegExp(`^${esc(t.frequency)}`)), { target: { value: t.freqBD } });
    fireEvent.change(screen.getByLabelText(new RegExp(`^${esc(t.rxDurationDays || t.durationDays)}`)), { target: { value: '3' } });
    fireEvent.change(screen.getByLabelText(new RegExp(`^${esc(t.quantity)}`)), { target: { value: '3' } });
    fireEvent.click(screen.getByRole('button', { name: new RegExp(translations.en.addPrescription, 'i') }));
    fireEvent.change(screen.getByPlaceholderText('Reason for this visit, in the patient’s words'), { target: { value: 'Fever' } });
    fireEvent.change(screen.getByPlaceholderText(t.examNotesPlaceholder), { target: { value: 'Febrile' } });
    fireEvent.change(screen.getByPlaceholderText('e.g. Malaria (Uncomplicated)'), { target: { value: 'Dx' } });
    fireEvent.change(screen.getByLabelText('Signature reference'), { target: { value: 'sig-1' } });
    fireEvent.click(screen.getByRole('button', { name: new RegExp(translations.en.completeEncounter, 'i') }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path.endsWith('/prescription-orders'))).toBe(true));
    const encPost = reqs.find((r) => r.method === 'POST' && r.path.endsWith('/encounters'))!;
    expect(encPost.body.prescriptions).toEqual([]);
    const rx = reqs.find((r) => r.method === 'POST' && r.path.endsWith('/prescription-orders'))!;
    expect(rx.body.encounterId).toBe('enc-77');
    expect(rx.body.prescriberLicenceNumber).toBe('LIC-SYN-1');
    expect(rx.body.lines).toHaveLength(1);
    expect(rx.body.lines[0].medicationId).toBe('lot-1');
    expect(rx.headers['Idempotency-Key']).toBeTruthy();
    expect(inv).not.toHaveBeenCalled();
    expect(screen.getByTestId('server-billing')).toBeInTheDocument();
  });

  it('F7: orders ON but encounter offline => prescribing is refused with a clear message', async () => {
    const p = offlineDb.getPatients()[0];
    const reqs = installApi(['orders_medication'], () => undefined);
    render(<DoctorConsultation {...props(p.id)} />);
    await flagsLoaded(reqs);
    await waitFor(() => expect(screen.getByTestId('consult-modes')).toHaveTextContent(/Prescriptions: refused/));
    fireEvent.click(screen.getByRole('button', { name: new RegExp(translations.en.addPrescription, 'i') }));
    expect((await screen.findAllByText(/Prescribing is refused/)).length).toBeGreaterThan(0);
  });
});

describe('OrderingDeskPanel review screen', () => {
  it('lists the picked patient\'s prescription-orders and validates verbal orders with the right message', async () => {
    const reqs = installApi(['orders_medication'], (r) => {
      if (r.method === 'GET' && r.path.startsWith('/api/v1/orders-medication/prescription-orders')) return { status: 200, body: { items: [{ id: 'po1', patientId: 'pp1', encounterId: 'enc-1', state: 'verified', lines: [{ medicationName: 'Synthetic drug', quantityOrdered: 2 }] }], nextCursor: null } };
      return undefined;
    });
    render(<OrderingDeskPanel role="clinician" facilityId="fac" />);
    expect(await screen.findByText('Pick a patient to see their prescription orders.')).toBeInTheDocument();
    fireEvent.change(await screen.findByLabelText(/Patient: Patient ID/), { target: { value: 'pp1' } });
    fireEvent.click(screen.getByRole('button', { name: 'Use this patient' }));
    expect(await screen.findByTestId('order-row')).toHaveTextContent('enc-1');
    expect(reqs.some((r) => r.path.includes('patientId=pp1'))).toBe(true);
    fireEvent.click(screen.getByRole('tab', { name: 'Verbal orders' }));
    fireEvent.click(await screen.findByRole('checkbox'));
    fireEvent.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Patient, order text and prescriber are required.');
  });
});
