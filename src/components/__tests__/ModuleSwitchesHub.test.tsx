/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataSource switches (governance, patient_engagement dispatch, hospital_operations, workforce staff directory):
 * (a) flag OFF => old behaviour, (b) flag ON => typed client, (c) write error visible, no offline fallback.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { PlatformMultipliersHub } from '../PlatformMultipliersHub.tsx';
import { ResourcePlanner } from '../ResourcePlanner.tsx';
import { FacilityManagementHub } from '../FacilityManagementHub.tsx';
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

beforeEach(() => {
  window.localStorage.clear();
  offlineDb.resetToDefault();
  Element.prototype.scrollIntoView = vi.fn();
});
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('PlatformMultipliersHub: governance (change requests, workflow rules)', () => {
  const rule = { id: 'r-srv', ruleCode: 'RULE-SRV', nameEn: 'Server Rule', nameFr: 'Regle Serveur', moduleNumber: 91, triggerEvent: 'evt', isEnabled: true, triggerCount: 0, version: 1 };
  const logCr = () => {
    fireEvent.click(screen.getByText('Log Change Request (2.37)'));
    fireEvent.change(screen.getByPlaceholderText(/EnableNEWS2/), { target: { value: 'My CR' } });
    fireEvent.click(screen.getByText('Commit Change Request'));
  };

  it('(a) flag OFF: offline change request, no governance request', async () => {
    const reqs = installApi([], () => undefined);
    const spy = vi.spyOn(offlineDb, 'createChangeRequest');
    render(<PlatformMultipliersHub language="en" initialSection="governance" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    logCr();
    expect(spy).toHaveBeenCalledTimes(1);
    expect(moduleReqs(reqs, '/api/v1/governance')).toHaveLength(0);
  });

  it('(b) flag ON: workflow rules are read and toggled through the typed client', async () => {
    const reqs = installApi(['governance'], (r) => {
      if (r.method === 'POST' && r.path.endsWith('/toggle')) return { status: 200, body: { ...rule, isEnabled: false } };
      if (r.path.startsWith('/api/v1/governance/workflow-rules')) return { status: 200, body: { items: [rule], nextCursor: null } };
    });
    const toggleSpy = vi.spyOn(offlineDb, 'toggleWorkflowRule');
    render(<PlatformMultipliersHub language="en" initialSection="forms" />);
    expect(await screen.findByText('Server Rule')).toBeInTheDocument();
    fireEvent.click(screen.getByText('Active'));
    await waitFor(() => expect(posts(reqs).some((r) => r.path === '/api/v1/governance/workflow-rules/r-srv/toggle')).toBe(true));
    expect(toggleSpy).not.toHaveBeenCalled();
  });

  it('(b) flag ON: change requests are created through the typed client without a fabricated approval', async () => {
    const reqs = installApi(['governance'], (r) =>
      r.method === 'POST' ? { status: 201, body: { id: 'c1', crNumber: 'CR-2026-W1-001', title: 'My CR', status: 'pending_approval', version: 1 } } : undefined);
    const crSpy = vi.spyOn(offlineDb, 'createChangeRequest');
    render(<PlatformMultipliersHub language="en" initialSection="governance" />);
    await waitFor(() => expect(moduleReqs(reqs, '/api/v1/governance').length).toBeGreaterThan(0));
    logCr();
    await waitFor(() => expect(posts(reqs)).toHaveLength(1));
    const cr = posts(reqs)[0];
    expect(cr.path).toBe('/api/v1/governance/change-requests');
    expect(cr.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(cr.body.submit).toBe(true);
    expect(cr.body.additiveOnlyVerified).toBe(false);
    expect(cr.body).not.toHaveProperty('approvedBy');
    expect(crSpy).not.toHaveBeenCalled();
  });

  it('(c) CR error visible, no offline write, retry reuses the key', async () => {
    const reqs = installApi(['governance'], (r) => (r.method === 'POST' ? err(403, 'admin role required') : undefined));
    const crSpy = vi.spyOn(offlineDb, 'createChangeRequest');
    render(<PlatformMultipliersHub language="en" initialSection="governance" />);
    await waitFor(() => expect(moduleReqs(reqs, '/api/v1/governance').length).toBeGreaterThan(0));
    logCr();
    expect(await screen.findByText('admin role required')).toBeInTheDocument();
    fireEvent.click(screen.getByText('Commit Change Request'));
    await waitFor(() => expect(posts(reqs)).toHaveLength(2));
    expect(posts(reqs)[0].headers['Idempotency-Key']).toBe(posts(reqs)[1].headers['Idempotency-Key']);
    expect(crSpy).not.toHaveBeenCalled();
  });
});

describe('PlatformMultipliersHub: notification dispatch', () => {
  const tpl = { id: 't-srv', templateCode: 'SRV-1', category: 'Appointments', nameEn: 'Server Template', nameFr: 'Modele', channels: ['sms'], bodyEn: 'b', bodyFr: 'b', isActive: true, version: 1 };
  const send = () => fireEvent.click(screen.getByText(/^Send \(/));

  it('(a) flag OFF: offline dispatch', async () => {
    const reqs = installApi([], () => undefined);
    const spy = vi.spyOn(offlineDb, 'dispatchNotificationFromTemplate');
    render(<PlatformMultipliersHub language="en" initialSection="notifications" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    fireEvent.click(screen.getAllByText(/^Send \(/)[0]);
    expect(spy).toHaveBeenCalledTimes(1);
    expect(moduleReqs(reqs, '/api/v1/patient-engagement')).toHaveLength(0);
  });

  it('(b) flag ON: dispatch is queued via the typed client and never reported as delivered', async () => {
    const reqs = installApi(['patient_engagement'], (r) => {
      if (r.method === 'POST') return { status: 201, body: { id: 'n1', patientId: 'x', message: 'Hello', type: 'appointment_reminder', channel: 'sms', status: 'queued', timestamp: '2026-11-01T10:00:00Z' } };
      if (r.path.startsWith('/api/v1/patient-engagement/notification-templates')) return { status: 200, body: { items: [tpl], nextCursor: null } };
    });
    const spy = vi.spyOn(offlineDb, 'dispatchNotificationFromTemplate');
    render(<PlatformMultipliersHub language="en" initialSection="notifications" />);
    expect(await screen.findByText(/Server Template/, {}, { timeout: 4000 })).toBeInTheDocument();
    send();
    expect(await screen.findByText(/queued \(not yet delivered\)/, {}, { timeout: 4000 })).toBeInTheDocument();
    expect(screen.queryByText(/Dispatched/)).not.toBeInTheDocument();
    expect(posts(reqs)[0].path).toBe('/api/v1/patient-engagement/notifications');
    expect(posts(reqs)[0].headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(posts(reqs)[0].body.templateId).toBe('t-srv');
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) dispatch error visible, no offline fallback', async () => {
    installApi(['patient_engagement'], (r) => {
      if (r.method === 'POST') return err(422, 'template inactive');
      if (r.path.startsWith('/api/v1/patient-engagement/notification-templates')) return { status: 200, body: { items: [tpl], nextCursor: null } };
    });
    const spy = vi.spyOn(offlineDb, 'dispatchNotificationFromTemplate');
    render(<PlatformMultipliersHub language="en" initialSection="notifications" />);
    await screen.findByText(/Server Template/, {}, { timeout: 4000 });
    send();
    expect(await screen.findByText('template inactive')).toBeInTheDocument();
    expect(spy).not.toHaveBeenCalled();
  });
});

describe('ResourcePlanner switch (hospital_operations)', () => {
  const room = { id: 'res-srv', name: 'Server Theatre', category: 'room', description: 'd', status: 'available', location: 'L1', version: 1 };
  const book = () => {
    fireEvent.click(screen.getByText('New Resource Booking'));
    fireEvent.click(screen.getByText('Confirm Reservation'));
  };
  const handler = (bookingResult?: { status: number; body: unknown }) => (r: Req) => {
    if (r.method === 'POST') return bookingResult;
    if (r.path.startsWith('/api/v1/hospital-operations/resources')) return { status: 200, body: { items: [room], nextCursor: null } };
  };

  it('(a) flag OFF: offline booking, no hospital-operations request', async () => {
    const reqs = installApi([], () => undefined);
    const spy = vi.spyOn(offlineDb, 'bookResource');
    render(<ResourcePlanner />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    book();
    expect(spy).toHaveBeenCalledTimes(1);
    expect(moduleReqs(reqs, '/api/v1/hospital-operations')).toHaveLength(0);
  });

  it('(b) flag ON: resources come from the server and booking uses the typed client with an Idempotency-Key', async () => {
    const reqs = installApi(['hospital_operations'], handler({ status: 201, body: { id: 'b1', resourceId: 'res-srv', purpose: 'p', startTime: 's', endTime: 'e', status: 'confirmed', version: 1 } }));
    const spy = vi.spyOn(offlineDb, 'bookResource');
    render(<ResourcePlanner />);
    expect(await screen.findByText('Server Theatre')).toBeInTheDocument();
    book();
    await waitFor(() => expect(posts(reqs)).toHaveLength(1));
    expect(posts(reqs)[0].path).toBe('/api/v1/hospital-operations/bookings');
    expect(posts(reqs)[0].headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(posts(reqs)[0].body.resourceId).toBe('res-srv');
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) a 409 double booking is shown, nothing is written offline, and the retry reuses key AND slot', async () => {
    const reqs = installApi(['hospital_operations'], handler(err(409, 'slot already booked')));
    const spy = vi.spyOn(offlineDb, 'bookResource');
    render(<ResourcePlanner />);
    await screen.findByText('Server Theatre');
    book();
    expect(await screen.findByText(/Double booking refused: slot already booked/)).toBeInTheDocument();
    fireEvent.click(screen.getByText('Confirm Reservation'));
    await waitFor(() => expect(posts(reqs)).toHaveLength(2));
    expect(posts(reqs)[0].headers['Idempotency-Key']).toBe(posts(reqs)[1].headers['Idempotency-Key']);
    expect(posts(reqs)[0].body.startTime).toBe(posts(reqs)[1].body.startTime);
    expect(spy).not.toHaveBeenCalled();
  });
});

describe('FacilityManagementHub staff directory switch (workforce)', () => {
  const emp = { id: 'e-srv', employeeNumber: 'EMP-2026-001', fullName: 'Server Employee', role: 'Triage Nurse', systemAppRole: 'clinician', department: 'Clinical OPD', status: 'active', annualLeaveDaysRemaining: 10, version: 1 };
  const fillName = (name: string) => fireEvent.change(screen.getAllByRole('textbox').find((e) => (e as HTMLInputElement).required)!, { target: { value: name } });
  const onboard = (name: string) => {
    fireEvent.click(screen.getByText('Onboard New Employee'));
    fillName(name);
    fireEvent.click(screen.getByText('Save Staff Record'));
  };
  const listOnly = (r: Req) => (r.method === 'GET' && r.path.startsWith('/api/v1/workforce/staff-employees') ? { status: 200, body: { items: [emp], nextCursor: null } } : undefined);

  it('(a) flag OFF: offline onboarding, no workforce request', async () => {
    const reqs = installApi([], () => undefined);
    const spy = vi.spyOn(offlineDb, 'createStaffEmployee');
    render(<FacilityManagementHub language="en" initialTab="hr" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    fireEvent.click(screen.getByText('Onboard New Employee'));
    fillName('Offline Hire');
    fireEvent.click(screen.getByText('Save Staff Record'));
    expect(spy).toHaveBeenCalledTimes(1);
    expect(moduleReqs(reqs, '/api/v1/workforce')).toHaveLength(0);
  });

  it('(b) flag ON: list and onboarding use the typed client with an Idempotency-Key', async () => {
    const reqs = installApi(['workforce'], (r) => (r.method === 'POST' ? { status: 201, body: { ...emp, id: 'e2' } } : listOnly(r)));
    const spy = vi.spyOn(offlineDb, 'createStaffEmployee');
    render(<FacilityManagementHub language="en" initialTab="hr" />);
    expect(await screen.findByText('Server Employee')).toBeInTheDocument();
    onboard('New Hire');
    await waitFor(() => expect(posts(reqs)).toHaveLength(1));
    expect(posts(reqs)[0].path).toBe('/api/v1/workforce/staff-employees');
    expect(posts(reqs)[0].headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(posts(reqs)[0].body.fullName).toBe('New Hire');
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) onboarding error visible in the modal, no offline write, retry reuses the key; read error banner', async () => {
    const reqs = installApi(['workforce'], (r) => (r.method === 'POST' ? err(400, 'licence number invalid') : { status: 500, body: { title: 'x', detail: 'staff list failed' } }));
    const spy = vi.spyOn(offlineDb, 'createStaffEmployee');
    render(<FacilityManagementHub language="en" initialTab="hr" />);
    expect(await screen.findByText(/Could not load staff from the server/)).toBeInTheDocument();
    fireEvent.click(screen.getByText('Onboard New Employee'));
    fillName('Will Fail');
    fireEvent.click(screen.getByText('Save Staff Record'));
    expect(await screen.findByText('licence number invalid')).toBeInTheDocument();
    fireEvent.click(screen.getByText('Save Staff Record'));
    await waitFor(() => expect(posts(reqs)).toHaveLength(2));
    expect(posts(reqs)[0].headers['Idempotency-Key']).toBe(posts(reqs)[1].headers['Idempotency-Key']);
    expect(spy).not.toHaveBeenCalled();
  });
});
