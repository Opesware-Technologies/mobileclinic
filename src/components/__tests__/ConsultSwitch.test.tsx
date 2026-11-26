/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DoctorConsultation lab-order switch (api.diagnostics, D154) and RemoteConsult switch (api.outpatient_clinical, D156):
 * (a) OFF => offline engine, (b) ON => typed client with Idempotency-Key reused on retry, (c) write error visible, no offline fallback.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';

vi.mock('../../context/AuthContext.tsx', () => ({ useAuth: () => ({ currentUser: { fullName: 'Synthetic Clinician' } }) }));

import { DoctorConsultation } from '../DoctorConsultation.tsx';
import { RemoteConsult } from '../RemoteConsult.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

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
const posts = (reqs: Req[], p: string) => reqs.filter((r) => r.method === 'POST' && r.path.startsWith(p));
const fail = { status: 503, body: { title: 'ERR', status: 503, detail: 'server down' } };

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); Element.prototype.scrollIntoView = vi.fn(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('DoctorConsultation: Send to Central LIS (api.diagnostics)', () => {
  const renderIt = () => {
    const patient = offlineDb.getPatients()[0];
    render(<DoctorConsultation language="en" selectedPatientId={patient.id} onSelectPatient={vi.fn()} onOpenEncounterSlip={vi.fn()} onDataMutated={vi.fn()} />);
    return patient;
  };
  // The indication is required (no canned "Ordered from Doctor Consultation" text).
  const send = () => {
    fireEvent.change(screen.getByLabelText(/^Indication/), { target: { value: 'Fever, rule out malaria' } });
    fireEvent.click(screen.getByText('Send to laboratory'));
  };

  it('(a) OFF: offline createLabOrder, no diagnostics request', async () => {
    const reqs = installApi([], () => undefined);
    const spy = vi.spyOn(offlineDb, 'createLabOrder');
    renderIt();
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    send();
    expect(spy).toHaveBeenCalledTimes(1);
    expect(posts(reqs, '/api/v1/diagnostics')).toHaveLength(0);
  });

  it('(b) ON: typed client creates the lab order with an Idempotency-Key', async () => {
    const reqs = installApi(['diagnostics'], (r) => (r.method === 'POST' ? { status: 201, body: { id: 'lo1', testName: r.body.testName, accessionNumber: 'ACC-SRV-1' } } : undefined));
    const spy = vi.spyOn(offlineDb, 'createLabOrder');
    const patient = renderIt();
    await waitFor(() => expect(reqs.some((r) => r.path.startsWith('/api/v1/platform'))).toBe(true));
    await new Promise((r) => setTimeout(r, 0));
    send();
    expect(await screen.findByText(/ACC-SRV-1/)).toBeInTheDocument();
    const p = posts(reqs, '/api/v1/diagnostics/lab-orders');
    expect(p).toHaveLength(1);
    expect(p[0].body.patientId).toBe(patient.id);
    expect(p[0].headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) ON + write error: visible, no offline fallback, retry reuses the key', async () => {
    const reqs = installApi(['diagnostics'], (r) => (r.method === 'POST' ? fail : undefined));
    const spy = vi.spyOn(offlineDb, 'createLabOrder');
    renderIt();
    await waitFor(() => expect(reqs.some((r) => r.path.startsWith('/api/v1/platform'))).toBe(true));
    await new Promise((r) => setTimeout(r, 0));
    send();
    expect(await screen.findByText(/Lab order not created/)).toBeInTheDocument();
    send();
    await waitFor(() => expect(posts(reqs, '/api/v1/diagnostics/lab-orders')).toHaveLength(2));
    const [a, b] = posts(reqs, '/api/v1/diagnostics/lab-orders');
    expect(a.headers['Idempotency-Key']).toBe(b.headers['Idempotency-Key']);
    expect(spy).not.toHaveBeenCalled();
  });
});

describe('RemoteConsult (api.outpatient_clinical)', () => {
  const RC = '/api/v1/outpatient-clinical/remote-consults';
  const srv = { id: 'rc-srv', patientId: 'p1', patientName: 'Server Consult Patient', requestingClinician: 'actor', priority: 'urgent', status: 'queued', reason: 'server reason', requestedAt: '2026-11-14T10:00:00Z', version: 1 };
  // Device mode picks from the device patients; server mode uses the server patient picker (here api.patient_access is OFF, so the ID is typed).
  const create = (patientId: string, server = false) => {
    fireEvent.click(screen.getAllByRole('button', { name: /Request specialist consult/ })[0]);
    if (server) {
      fireEvent.change(screen.getByLabelText('Patient: Patient ID'), { target: { value: patientId } });
      fireEvent.click(screen.getByRole('button', { name: 'Use this patient' }));
    }
    const reason = screen.getByPlaceholderText(/28 weeks gestational/);
    const form = reason.closest('form')!;
    if (!server) fireEvent.change(form.querySelector('select')!, { target: { value: patientId } });
    fireEvent.change(reason, { target: { value: 'Synthetic reason' } });
    fireEvent.submit(form);
  };

  it('(a) OFF: offline consults, offline create', async () => {
    const reqs = installApi([], () => undefined);
    const spy = vi.spyOn(offlineDb, 'createRemoteConsultRequest');
    render(<RemoteConsult language="en" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    create(offlineDb.getPatients()[0].id);
    expect(spy).toHaveBeenCalledTimes(1);
    expect(reqs.filter((r) => r.path.startsWith(RC))).toHaveLength(0);
  });

  it('(b) ON: list + create through the typed client, no invented meeting URL', async () => {
    const reqs = installApi(['outpatient_clinical'], (r) => {
      if (r.method === 'POST') return { status: 201, body: { ...srv, id: 'rc-new' } };
      if (r.path.startsWith(RC)) return { status: 200, body: { items: [srv], nextCursor: null } };
    });
    const spy = vi.spyOn(offlineDb, 'createRemoteConsultRequest');
    render(<RemoteConsult language="en" />);
    expect((await screen.findAllByText(/Server Consult Patient/)).length).toBeGreaterThan(0);
    create('srv-patient-1', true);
    await waitFor(() => expect(posts(reqs, RC)).toHaveLength(1));
    const p = posts(reqs, RC)[0];
    expect(p.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(p.body).not.toHaveProperty('meetingUrl');
    expect(p.body).not.toHaveProperty('requestingClinician');
    expect(p.body.patientId).toBe('srv-patient-1');
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) ON + write error: visible, no offline fallback', async () => {
    installApi(['outpatient_clinical'], (r) => (r.method === 'POST' ? fail : undefined));
    const spy = vi.spyOn(offlineDb, 'createRemoteConsultRequest');
    render(<RemoteConsult language="en" />);
    await new Promise((r) => setTimeout(r, 20));
    create('srv-patient-1', true);
    expect(await screen.findByText(/Remote consult not created/)).toBeInTheDocument();
    expect(spy).not.toHaveBeenCalled();
  });
});
