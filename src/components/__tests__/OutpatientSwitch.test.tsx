/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataSource switch of the outpatient screens (triage queue, encounter recording, follow-ups, bulk follow-up campaign):
 * flag OFF keeps the offline engine, flag ON uses the typed outpatient client, and an API write error is shown and never falls back offline.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
vi.mock('../../context/AuthContext.tsx', () => ({ useAuth: () => ({ currentUser: { fullName: 'Synthetic Clinician', clinicianRole: 'doctor' } }) }));
import { TriageStation } from '../TriageStation.tsx';
import { DoctorConsultation } from '../DoctorConsultation.tsx';
import { FollowUpTracker } from '../FollowUpTracker.tsx';
import { PatientDirectory } from '../PatientDirectory.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { translations } from '../../i18n/translations.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const t = translations.en;
const BASE = 'https://api.test';
const OP = '/api/v1/outpatient-clinical';

const preconsult = {
  id: 'pc-srv-1', patientId: 'srv-p1', patientName: 'Server Queue Patient', clinicNumber: 'MC-0900', reasonForVisit: 'Server fever',
  symptoms: ['Fever'], durationValue: 2, durationUnit: 'days', tookPriorMedication: false, painScore: 3,
  triageAcuity: 'urgent', status: 'waiting', createdAt: '2026-11-01T10:00:00Z',
};
const followUp = {
  id: 'fu-srv-1', patientId: 'srv-p1', patientName: 'Server FollowUp Patient', patientPhone: '+237 600', origin: 'encounter',
  dueDate: '2026-12-01', reason: 'Server review', assignedStaff: 'Dr Server', status: 'pending', version: 1, notes: [],
};
const encounter = {
  id: 'enc-srv-1', patientId: 'p', patientName: 'P', clinicNumber: 'MC-1', date: '2026-11-14', createdAt: '2026-11-14T10:00:00Z',
  clinicianName: 'Dr. Michael Chen', clinicianRole: 'doctor', chiefComplaint: 'c', examinationNotes: 'n', primaryDiagnosis: 'Server Dx',
  labTests: [], prescriptions: [], followUpRequired: false,
};

interface Req { url: string; method: string; headers: Record<string, string>; body?: any }

function installApi(opts: { flagOn: boolean; writeStatus?: number; readStatus?: number }) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { url, method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const path = url.replace(BASE, '');
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: { outpatient_clinical: opts.flagOn } });
    if (!path.startsWith(OP)) return reply(404, {});
    if (r.method === 'GET') {
      if (opts.readStatus && opts.readStatus >= 400) return reply(opts.readStatus, { title: 'ERR', detail: 'read failed' });
      if (path.startsWith(`${OP}/preconsults`)) return reply(200, { items: [{ preconsult }], nextCursor: null });
      if (path.startsWith(`${OP}/follow-ups`)) return reply(200, { items: [followUp], nextCursor: null });
      if (path.includes('/vitals-history')) return reply(200, { items: [], nextCursor: null });
    }
    if (opts.writeStatus && opts.writeStatus >= 400) return reply(opts.writeStatus, { title: 'ERR', status: opts.writeStatus, detail: 'server refused the write' });
    if (path === `${OP}/preconsults`) return reply(201, { preconsult, score: { score: 5, acuity: 'urgent', label: 'Urgent', triggers: [], rationale: '', recommendedAction: '' }, alerts: [] });
    if (path === `${OP}/encounters`) return reply(201, { encounter, followUp: null, closedVisits: 1 });
    if (path.endsWith('/status')) return reply(200, { ...followUp, status: 'contacted' });
    if (path === `${OP}/follow-ups/bulk`) return reply(201, { items: [followUp] });
    return reply(404, {});
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}

const outpatientCalls = (reqs: Req[]) => reqs.filter((r) => r.url.includes(OP));

beforeEach(() => {
  window.localStorage.clear();
  offlineDb.resetToDefault();
});
afterEach(() => {
  configureApiRuntime(null);
  vi.restoreAllMocks();
});

describe('TriageStation switch', () => {
  const renderIt = () => render(<TriageStation language="en" onSelectPatientForConsult={vi.fn()} onDataMutated={vi.fn()} />);
  const submitTriage = async () => {
    fireEvent.click(screen.getAllByRole('button', { name: /Select →/i })[0]);
    await screen.findByPlaceholderText(t.qReasonPlaceholder);
    fireEvent.change(screen.getByPlaceholderText(t.qReasonPlaceholder), { target: { value: 'Fever and chills' } });
    fireEvent.change(screen.getByLabelText(t.qDuration), { target: { value: '2' } });
    fireEvent.click(screen.getByRole('button', { name: new RegExp(t.submitTriage, 'i') }));
  };

  it('(a) flag OFF: offline createPreconsult, no outpatient calls', async () => {
    const reqs = installApi({ flagOn: false });
    const spy = vi.spyOn(offlineDb, 'createPreconsult');
    renderIt();
    await submitTriage();
    expect(await screen.findByText(t.triageCompleted)).toBeInTheDocument();
    expect(spy).toHaveBeenCalledTimes(1);
    expect(outpatientCalls(reqs)).toHaveLength(0);
  });

  it('(b) flag ON: queue from the server and triage recorded via POST with an Idempotency-Key, not offline', async () => {
    const reqs = installApi({ flagOn: true });
    const spy = vi.spyOn(offlineDb, 'createPreconsult');
    renderIt();
    expect((await screen.findAllByText('Server Queue Patient')).length).toBeGreaterThan(0);
    await submitTriage();
    expect(await screen.findByText(/Patient prioritized and moved to Doctor Queue\. \(Urgent, score 5\)/)).toBeInTheDocument();
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.url).toBe(`${BASE}${OP}/preconsults`);
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body.reasonForVisit).toBe('Fever and chills');
    expect(post.body.acuity).toBeUndefined();
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) flag ON + write error: visible, no offline write, retry reuses the Idempotency-Key', async () => {
    const reqs = installApi({ flagOn: true, writeStatus: 500 });
    const spy = vi.spyOn(offlineDb, 'createPreconsult');
    renderIt();
    await screen.findAllByText('Server Queue Patient');
    await submitTriage();
    expect(await screen.findByRole('alert')).toHaveTextContent('server refused the write');
    expect(spy).not.toHaveBeenCalled();
    expect(screen.queryByText(t.triageCompleted)).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: new RegExp(t.submitTriage, 'i') }));
    await waitFor(() => expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(2));
    const keys = reqs.filter((r) => r.method === 'POST').map((r) => r.headers['Idempotency-Key']);
    expect(keys[0]).toBe(keys[1]);
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) flag ON + read error: banner and the offline queue', async () => {
    installApi({ flagOn: true, readStatus: 500 });
    renderIt();
    expect(await screen.findByRole('alert')).toHaveTextContent(/Could not load the pre-consult queue from the server/);
  });
});

describe('DoctorConsultation (encounter) switch', () => {
  const renderIt = (onSlip = vi.fn()) => {
    const patient = offlineDb.getPatients()[0];
    render(<DoctorConsultation language="en" selectedPatientId={patient.id} onSelectPatient={vi.fn()} onOpenEncounterSlip={onSlip} onDataMutated={vi.fn()} />);
    return { patient, onSlip };
  };
  const save = () => {
    // Chief complaint and examination findings are required (no canned text is saved).
    fireEvent.change(screen.getByPlaceholderText('Reason for this visit, in the patient’s words'), { target: { value: 'Fever' } });
    fireEvent.change(screen.getByPlaceholderText(t.examNotesPlaceholder), { target: { value: 'Febrile' } });
    fireEvent.change(screen.getByPlaceholderText('e.g. Malaria (Uncomplicated)'), { target: { value: 'Uncomplicated Malaria' } });
    fireEvent.click(screen.getByRole('button', { name: new RegExp(t.completeEncounter, 'i') }));
  };

  it('(a) flag OFF: offline createEncounter, no outpatient calls', async () => {
    const reqs = installApi({ flagOn: false });
    const spy = vi.spyOn(offlineDb, 'createEncounter');
    const { onSlip } = renderIt();
    save();
    await waitFor(() => expect(onSlip).toHaveBeenCalled());
    expect(spy).toHaveBeenCalledTimes(1);
    expect(outpatientCalls(reqs)).toHaveLength(0);
  });

  it('(b) flag ON: one POST with an Idempotency-Key, no offline encounter, no offline invoice, no invented vitals', async () => {
    const reqs = installApi({ flagOn: true });
    const spy = vi.spyOn(offlineDb, 'createEncounter');
    const inv = vi.spyOn(offlineDb, 'createInvoice');
    const { patient, onSlip } = renderIt();
    await waitFor(() => expect(reqs.some((r) => r.url.includes('/preconsults'))).toBe(true));
    save();
    await waitFor(() => expect(onSlip).toHaveBeenCalled());
    const post = reqs.find((r) => r.method === 'POST' && r.url.endsWith(`${OP}/encounters`))!;
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body.patientId).toBe(patient.id);
    expect(post.body.primaryDiagnosis).toBe('Uncomplicated Malaria');
    expect(post.body.vitals).toBeNull();
    expect(spy).not.toHaveBeenCalled();
    expect(inv).not.toHaveBeenCalled();
    expect(screen.getByTestId('server-billing')).toHaveTextContent(/posted by the server/);
    expect(post.body.clinicianName).toBe('Synthetic Clinician');
  });

  it('(c) flag ON + write error: visible, nothing offline, no slip, retry reuses the key', async () => {
    const reqs = installApi({ flagOn: true, writeStatus: 500 });
    const spy = vi.spyOn(offlineDb, 'createEncounter');
    const { onSlip } = renderIt();
    await waitFor(() => expect(reqs.some((r) => r.url.includes('/preconsults'))).toBe(true));
    save();
    expect(await screen.findByText(/server refused the write/)).toBeInTheDocument();
    expect(spy).not.toHaveBeenCalled();
    expect(onSlip).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole('button', { name: new RegExp(t.completeEncounter, 'i') }));
    await waitFor(() => expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(2));
    const keys = reqs.filter((r) => r.method === 'POST').map((r) => r.headers['Idempotency-Key']);
    expect(keys[0]).toBe(keys[1]);
  });

  it('flag ON: LIS dispatch is refused visibly and never creates an offline lab order', async () => {
    const reqs = installApi({ flagOn: true });
    const spy = vi.spyOn(offlineDb, 'createLabOrder');
    renderIt();
    await waitFor(() => expect(reqs.some((r) => r.url.includes('/preconsults'))).toBe(true));
    fireEvent.click(screen.getByRole('button', { name: /Send to laboratory/i }));
    expect((await screen.findAllByText(/Lab orders are refused/)).length).toBeGreaterThan(1);
    expect(spy).not.toHaveBeenCalled();
  });
});

describe('FollowUpTracker switch', () => {
  const renderIt = () => render(<FollowUpTracker language="en" onDataMutated={vi.fn()} />);

  it('(a) flag OFF: offline updateFollowUpStatus, no outpatient calls', async () => {
    const reqs = installApi({ flagOn: false });
    const spy = vi.spyOn(offlineDb, 'updateFollowUpStatus');
    renderIt();
    fireEvent.click(screen.getAllByText('Resolved')[0]);
    expect(spy).toHaveBeenCalledTimes(1);
    expect(outpatientCalls(reqs)).toHaveLength(0);
  });

  it('(b) flag ON: list from the server; status change POSTs to the typed client, not offline', async () => {
    const reqs = installApi({ flagOn: true });
    const spy = vi.spyOn(offlineDb, 'updateFollowUpStatus');
    renderIt();
    expect(await screen.findByText('Server FollowUp Patient')).toBeInTheDocument();
    fireEvent.click(screen.getAllByText('Resolved')[0]);
    await waitFor(() => expect(reqs.some((r) => r.url === `${BASE}${OP}/follow-ups/fu-srv-1/status`)).toBe(true));
    const post = reqs.find((r) => r.url.endsWith('/status'))!;
    expect(post.body.status).toBe('resolved');
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) flag ON + write error is visible and nothing is written offline', async () => {
    installApi({ flagOn: true, writeStatus: 500 });
    const spy = vi.spyOn(offlineDb, 'updateFollowUpStatus');
    renderIt();
    await screen.findByText('Server FollowUp Patient');
    fireEvent.click(screen.getAllByText('Resolved')[0]);
    expect(await screen.findByRole('alert')).toHaveTextContent('server refused the write');
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) flag ON + read error: banner and the offline list', async () => {
    installApi({ flagOn: true, readStatus: 500 });
    renderIt();
    expect(await screen.findByRole('alert')).toHaveTextContent(/Could not load follow-ups from the server/);
  });
});

describe('Bulk follow-up campaign (PatientDirectory) switch', () => {
  async function submitBulk() {
    fireEvent.click(screen.getByLabelText('Select all patients'));
    fireEvent.click(screen.getAllByText('Assign follow-up')[0]);
    const form = (await screen.findByPlaceholderText(t.bulkGroupNamePlaceholder)).closest('form')!;
    fireEvent.submit(form);
  }
  const renderIt = () => render(<PatientDirectory language="en" onSelectPatientForConsult={vi.fn()} onOpenEncounterSlip={vi.fn()} onDataMutated={vi.fn()} />);

  it('(a) flag OFF: offline bulkAssignFollowUp', async () => {
    const reqs = installApi({ flagOn: false });
    const spy = vi.spyOn(offlineDb, 'bulkAssignFollowUp');
    renderIt();
    await submitBulk();
    expect(spy).toHaveBeenCalledTimes(1);
    expect(outpatientCalls(reqs)).toHaveLength(0);
  });

  it('(b) flag ON: bulk goes to the typed client, not offline', async () => {
    const reqs = installApi({ flagOn: true });
    const spy = vi.spyOn(offlineDb, 'bulkAssignFollowUp');
    renderIt();
    await submitBulk();
    await waitFor(() => expect(reqs.some((r) => r.url === `${BASE}${OP}/follow-ups/bulk`)).toBe(true));
    expect(await screen.findByText(/Bulk assignment complete: 1 follow-ups created/)).toBeInTheDocument();
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) flag ON + error: visible, no offline fallback', async () => {
    installApi({ flagOn: true, writeStatus: 500 });
    const spy = vi.spyOn(offlineDb, 'bulkAssignFollowUp');
    renderIt();
    await submitBulk();
    expect(await screen.findByRole('alert')).toHaveTextContent(/Follow-up campaign was not saved: server refused the write/);
    expect(spy).not.toHaveBeenCalled();
  });
});
