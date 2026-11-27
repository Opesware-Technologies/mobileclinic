/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataSource switches (specialties, patient_engagement chat): (a) flag OFF => old behaviour, (b) flag ON => typed client,
 * (c) write error visible, no offline fallback, retry reuses the Idempotency-Key.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
// The device-mode chat signs messages with the signed-in user (never a fixed name), so a signed-in user is provided.
vi.mock('../../context/AuthContext.tsx', () => ({ useAuth: () => ({ currentUser: { id: 'u-test', fullName: 'Synthetic Clinician', role: 'clinician' }, roles: ['clinician'] }) }));
import { SpecializedClinics } from '../SpecializedClinics.tsx';
import { ClinicianCommunication } from '../ClinicianCommunication.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
type Handler = (r: Req) => { status: number; body: unknown } | undefined;

function installApi(flagsOn: string[], handler: Handler) {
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
const moduleReqs = (reqs: Req[], prefix: string) => reqs.filter((r) => r.path.startsWith(prefix));
const posts = (reqs: Req[]) => reqs.filter((r) => r.method === 'POST' || r.method === 'PUT');
const err = (status: number, detail: string) => ({ status, body: { title: 'ERR', status, detail } });
const readFail = { status: 500, body: { title: 'x', detail: 'list failed' } };

beforeEach(() => {
  window.localStorage.clear();
  offlineDb.resetToDefault();
  Element.prototype.scrollIntoView = vi.fn(); // jsdom does not implement it
});
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('SpecializedClinics switch', () => {
  const preg = { id: 'pr-srv', patientId: 'p-101', expectedDeliveryDate: '2027-01-01', gravidity: 1, parity: 0, status: 'active', riskFactors: [], version: 1 };
  // No pre-filled clinical values any more: the test fills the required enrolment fields.
  const enrol = (label: string) => {
    fireEvent.click(screen.getByText(label));
    const sel = document.getElementById('enrol-patient') as HTMLSelectElement;
    fireEvent.change(sel, { target: { value: sel.options[1].value } });
    if (label.endsWith('ANC')) {
      fireEvent.change(document.getElementById('enrol-edd')!, { target: { value: '2099-05-15' } });
      fireEvent.change(document.getElementById('enrol-g')!, { target: { value: '2' } });
      fireEvent.change(document.getElementById('enrol-p')!, { target: { value: '1' } });
    } else if (label.endsWith('HIV')) {
      const r = document.getElementById('enrol-regimen') as HTMLSelectElement;
      fireEvent.change(r, { target: { value: r.options[1].value } });
    }
    fireEvent.click(screen.getByText('Confirm Enrollment'));
  };

  it('(a) flag OFF: offline enrolment, no specialties request', async () => {
    const reqs = installApi([], () => undefined);
    const spy = vi.spyOn(offlineDb, 'enrollPregnancy');
    render(<SpecializedClinics language="en" onSelectPatientForConsult={vi.fn()} />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    enrol('Enroll Patient in ANC');
    expect(spy).toHaveBeenCalledTimes(1);
    expect(moduleReqs(reqs, '/api/v1/specialties')).toHaveLength(0);
  });

  it('(b) flag ON: pregnancy list and enrolment use the typed client with an Idempotency-Key', async () => {
    const reqs = installApi(['specialties'], (r) => {
      if (r.method === 'POST') return { status: 201, body: { ...preg, id: 'pr-new' } };
      if (r.path.startsWith('/api/v1/specialties/pregnancy-records')) return { status: 200, body: { items: [preg], nextCursor: null } };
    });
    const spy = vi.spyOn(offlineDb, 'enrollPregnancy');
    render(<SpecializedClinics language="en" onSelectPatientForConsult={vi.fn()} />);
    await waitFor(() => expect(moduleReqs(reqs, '/api/v1/specialties/pregnancy-records').length).toBeGreaterThan(0));
    enrol('Enroll Patient in ANC');
    await waitFor(() => expect(posts(reqs)).toHaveLength(1));
    expect(posts(reqs)[0].path).toBe('/api/v1/specialties/pregnancy-records');
    expect(posts(reqs)[0].headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) enrolment error visible, no offline write, retry reuses the key', async () => {
    const reqs = installApi(['specialties'], (r) => (r.method === 'POST' ? err(403, 'role not allowed') : undefined));
    const spy = vi.spyOn(offlineDb, 'enrollPregnancy');
    render(<SpecializedClinics language="en" onSelectPatientForConsult={vi.fn()} />);
    await waitFor(() => expect(moduleReqs(reqs, '/api/v1/specialties').length).toBeGreaterThan(0));
    enrol('Enroll Patient in ANC');
    expect(await screen.findByText('role not allowed')).toBeInTheDocument();
    fireEvent.click(screen.getByText('Confirm Enrollment'));
    await waitFor(() => expect(posts(reqs)).toHaveLength(2));
    expect(posts(reqs)[0].headers['Idempotency-Key']).toBe(posts(reqs)[1].headers['Idempotency-Key']);
    expect(spy).not.toHaveBeenCalled();
  });

  it('HIV: a failed server read shows the error and NO offline HIV data; enrolment goes to the HIV endpoint; nothing is logged', async () => {
    const reqs = installApi(['specialties'], (r) => {
      if (r.path.startsWith('/api/v1/specialties/hiv-program-records')) return r.method === 'POST' ? { status: 201, body: {} } : err(403, 'hiv read forbidden');
    });
    const offlineSpy = vi.spyOn(offlineDb, 'enrollHivProgram');
    const consoleSpy = vi.spyOn(console, 'log');
    render(<SpecializedClinics language="en" onSelectPatientForConsult={vi.fn()} />);
    fireEvent.click(screen.getByText(/HIV \/ ART Program/));
    expect(await screen.findByText(/hiv read forbidden/)).toBeInTheDocument();
    expect(screen.getByText('HIV / ART Program (0)')).toBeInTheDocument();
    enrol('Enroll Patient in HIV');
    await waitFor(() => expect(posts(reqs)).toHaveLength(1));
    expect(posts(reqs)[0].path).toBe('/api/v1/specialties/hiv-program-records');
    expect(offlineSpy).not.toHaveBeenCalled();
    expect(consoleSpy).not.toHaveBeenCalled();
  });
});

describe('ClinicianCommunication switch', () => {
  const sendMsg = (text: string) => {
    fireEvent.change(screen.getByPlaceholderText(/Message #general/), { target: { value: text } });
    fireEvent.click(screen.getByText('Send'));
  };

  it('(a) flag OFF: offline message, no engagement request', async () => {
    const reqs = installApi([], () => undefined);
    const spy = vi.spyOn(offlineDb, 'sendMessage');
    render(<ClinicianCommunication language="en" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    sendMsg('hello offline');
    expect(spy).toHaveBeenCalledTimes(1);
    expect(spy.mock.calls[0][0]).toMatchObject({ senderId: 'u-test', senderName: 'Synthetic Clinician' });
    expect(moduleReqs(reqs, '/api/v1/patient-engagement')).toHaveLength(0);
  });

  it('(b) flag ON: messages are read and sent through the typed client (server stamps the sender)', async () => {
    const msg = { id: 'm1', channelId: 'general', senderId: 's', senderName: 'Server Nurse', text: 'from server', timestamp: '2026-11-01T10:00:00Z' };
    const reqs = installApi(['patient_engagement'], (r) => {
      if (r.method === 'POST') return { status: 201, body: { ...msg, id: 'm2', text: r.body.text } };
      if (r.path.startsWith('/api/v1/patient-engagement/messages')) return { status: 200, body: { items: [msg], nextCursor: null } };
    });
    const spy = vi.spyOn(offlineDb, 'sendMessage');
    render(<ClinicianCommunication language="en" />);
    expect(await screen.findByText('from server')).toBeInTheDocument();
    sendMsg('hello api');
    await waitFor(() => expect(posts(reqs)).toHaveLength(1));
    expect(posts(reqs)[0].body).toEqual({ channelId: 'general', text: 'hello api' });
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) send error visible and kept in the box, no offline fallback; read error banner', async () => {
    installApi(['patient_engagement'], (r) => (r.method === 'POST' ? err(403, 'chat forbidden') : readFail));
    const spy = vi.spyOn(offlineDb, 'sendMessage');
    render(<ClinicianCommunication language="en" />);
    expect(await screen.findByText(/Could not load messages from the server/)).toBeInTheDocument();
    sendMsg('will fail');
    expect(await screen.findByText('chat forbidden')).toBeInTheDocument();
    expect(screen.getByPlaceholderText(/Message #general/)).toHaveValue('will fail');
    expect(spy).not.toHaveBeenCalled();
  });
});
