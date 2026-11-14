/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataSource switch of the patient directory: flag OFF keeps the offline engine, flag ON uses the typed patient_access client,
 * and an API error with the flag ON is shown to the user and never falls back to the offline engine for writes.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { PatientDirectory } from '../PatientDirectory.tsx';
import { ClinicNumberSettings } from '../ClinicNumberSettings.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { translations } from '../../i18n/translations.ts';
import { configureApiRuntime } from '../../api/apiRuntime';
import { createOpesApiClient } from '../../api/opesClient';
import { createPatientAccessApi } from '../../api/patientAccessApi';

const t = translations.en;
const BASE = 'https://api.test';

const apiPatient = {
  id: 'srv-1', clinicNumber: 'MC-0900', registeredAt: '2026-11-01T10:00:00Z', version: 1, facilityId: null,
  fullName: 'Server Only Patient', age: 40, gender: 'female', phone: '+237 600', village: 'Bafoussam',
  knownAllergies: [], chronicConditions: [],
};

interface Req { url: string; method: string; headers: Record<string, string>; body?: unknown }

/** Mock fetch: flags + patient endpoints. `patientsPost` controls the registration answer. */
function installApi(opts: { flagOn: boolean; flagsStatus?: number; postStatus?: number; getStatus?: number }) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { url, method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const path = url.replace(BASE, '');
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(opts.flagsStatus ?? 200, { flags: { patient_access: opts.flagOn } });
    if (path.startsWith('/api/v1/patient-access/patients') && r.method === 'GET') {
      return opts.getStatus && opts.getStatus >= 400 ? reply(opts.getStatus, { title: 'ERR', detail: 'list failed' }) : reply(200, { items: [apiPatient], nextCursor: null });
    }
    if (path === '/api/v1/patient-access/patients' && r.method === 'POST') {
      return (opts.postStatus ?? 201) >= 400
        ? reply(opts.postStatus!, { title: 'ERR', status: opts.postStatus, detail: 'server refused the registration' })
        : reply(201, { ...apiPatient, id: 'srv-2', clinicNumber: 'MC-0901', fullName: (r.body as { fullName: string }).fullName });
    }
    return reply(404, {});
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}

function renderDirectory() {
  return render(
    <PatientDirectory language="en" onSelectPatientForConsult={vi.fn()} onOpenEncounterSlip={vi.fn()} onDataMutated={vi.fn()} />
  );
}

async function registerPatient(name: string) {
  fireEvent.click(screen.getByText(t.newPatientButton));
  fireEvent.change(screen.getByPlaceholderText('e.g. Fatima Diallo'), { target: { value: name } });
  fireEvent.click(screen.getByText('Save to SQLite Registry'));
}

describe('PatientDirectory DataSource switch', () => {
  beforeEach(() => {
    window.localStorage.clear();
    offlineDb.resetToDefault();
  });
  afterEach(() => {
    configureApiRuntime(null);
    vi.restoreAllMocks();
  });

  it('(a) runtime not configured: exactly the old behaviour, offline registration, no network', async () => {
    const spy = vi.spyOn(offlineDb, 'createPatient');
    const fetchSpy = vi.spyOn(globalThis, 'fetch');
    renderDirectory();
    const offlineCount = offlineDb.getPatients().length;
    expect(screen.getByText(`All Patients (${offlineCount})`)).toBeInTheDocument();
    await registerPatient('Offline Newcomer');
    expect(spy).toHaveBeenCalledTimes(1);
    expect(spy.mock.calls[0][0].fullName).toBe('Offline Newcomer');
    expect(await screen.findByText(/Patient registered: Offline Newcomer/)).toBeInTheDocument();
    expect(fetchSpy).not.toHaveBeenCalled();
  });

  it('(a) flag OFF: same offline behaviour; the server patient endpoints are never called', async () => {
    const reqs = installApi({ flagOn: false });
    const spy = vi.spyOn(offlineDb, 'createPatient');
    renderDirectory();
    await waitFor(() => expect(reqs.some((r) => r.url.endsWith('/api/v1/platform/api-flags'))).toBe(true));
    expect(screen.queryByText('Server Only Patient')).not.toBeInTheDocument();
    await registerPatient('Offline Newcomer 2');
    expect(spy).toHaveBeenCalledTimes(1);
    expect(reqs.filter((r) => r.url.includes('/patient-access/'))).toHaveLength(0);
  });

  it('(a) flag endpoint failing (404) defaults to OFF and the offline path', async () => {
    const reqs = installApi({ flagOn: true, flagsStatus: 404 });
    const spy = vi.spyOn(offlineDb, 'createPatient');
    renderDirectory();
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    await registerPatient('Offline Newcomer 3');
    expect(spy).toHaveBeenCalledTimes(1);
    expect(reqs.filter((r) => r.url.includes('/patient-access/'))).toHaveLength(0);
  });

  it('(b) flag ON: the list comes from the typed client and registration uses POST with an Idempotency-Key, not the offline engine', async () => {
    const reqs = installApi({ flagOn: true });
    const spy = vi.spyOn(offlineDb, 'createPatient');
    renderDirectory();
    expect((await screen.findAllByText('Server Only Patient')).length).toBeGreaterThan(0);
    expect(screen.getByText('All Patients (1)')).toBeInTheDocument();
    const list = reqs.find((r) => r.url.startsWith(`${BASE}/api/v1/patient-access/patients`) && r.method === 'GET')!;
    expect(list.headers.Authorization).toBe('Bearer tok');

    await registerPatient('Api Newcomer');
    expect(await screen.findByText(/Patient registered: Api Newcomer \(MC-0901\)/)).toBeInTheDocument();
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.url).toBe(`${BASE}/api/v1/patient-access/patients`);
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect((post.body as { fullName: string }).fullName).toBe('Api Newcomer');
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) flag ON + API error on registration: visible error, no offline write, and a retry reuses the same Idempotency-Key', async () => {
    const reqs = installApi({ flagOn: true, postStatus: 500 });
    const spy = vi.spyOn(offlineDb, 'createPatient');
    const before = offlineDb.getPatients().length;
    renderDirectory();
    await screen.findAllByText('Server Only Patient');
    await registerPatient('Will Fail');
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('server refused the registration');
    expect(spy).not.toHaveBeenCalled();
    expect(offlineDb.getPatients().length).toBe(before);
    expect(screen.queryByText(/Patient registered/)).not.toBeInTheDocument();

    fireEvent.click(screen.getByText('Save to SQLite Registry'));
    await waitFor(() => expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(2));
    const keys = reqs.filter((r) => r.method === 'POST').map((r) => r.headers['Idempotency-Key']);
    expect(keys[0]).toBe(keys[1]);
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) flag ON + API read error: visible banner and the offline copy is shown (reads only)', async () => {
    installApi({ flagOn: true, getStatus: 500 });
    renderDirectory();
    expect(await screen.findByRole('alert')).toHaveTextContent(/Could not load patients from the server/);
    expect(screen.getByText(`All Patients (${offlineDb.getPatients().length})`)).toBeInTheDocument();
  });

  it('flag ON: bulk delete is refused with a visible message and never touches the offline store', async () => {
    installApi({ flagOn: true });
    const spy = vi.spyOn(offlineDb, 'deletePatients');
    renderDirectory();
    await screen.findAllByText('Server Only Patient');
    fireEvent.click(screen.getByLabelText('Select all patients'));
    fireEvent.click(screen.getByTitle('Bulk delete selected patients'));
    fireEvent.click(await screen.findByText(t.bulkDeleteConfirmBtn.replace('{count}', '1')));
    expect(await screen.findByRole('alert')).toHaveTextContent(/Deleting patients is not available/);
    expect(spy).not.toHaveBeenCalled();
  });
});

describe('ClinicNumberSettings (API mode only)', () => {
  function api(handler: (url: string, init: RequestInit) => { status: number; body: unknown }) {
    const calls: { url: string; init: RequestInit }[] = [];
    const fetchImpl = (async (url: string, init: RequestInit) => {
      calls.push({ url, init });
      const r = handler(url, init);
      return { ok: r.status < 300, status: r.status, json: async () => r.body } as Response;
    }) as unknown as typeof fetch;
    return { client: createPatientAccessApi(createOpesApiClient({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl })), calls };
  }

  it('loads, saves via PUT and shows the new prefix', async () => {
    const { client, calls } = api((_u, init) => (init.method === 'PUT' ? { status: 200, body: { prefix: 'HDB', start: 120 } } : { status: 200, body: { prefix: 'MC', start: 85 } }));
    render(<ClinicNumberSettings api={client} />);
    await waitFor(() => expect(screen.getByLabelText('Clinic number prefix')).toHaveValue('MC'));
    fireEvent.change(screen.getByLabelText('Clinic number prefix'), { target: { value: 'HDB' } });
    fireEvent.click(screen.getByText('Save'));
    expect(await screen.findByRole('status')).toHaveTextContent('HDB');
    const put = calls.find((c) => c.init.method === 'PUT')!;
    expect(put.url).toBe(`${BASE}/api/v1/patient-access/numbering/default`);
    expect(JSON.parse(put.init.body as string)).toEqual({ prefix: 'HDB', start: 85 });
  });

  it('shows the server error (e.g. 403 for non-admins) and keeps nothing applied', async () => {
    const { client } = api((_u, init) => (init.method === 'PUT' ? { status: 403, body: { title: 'FORBIDDEN', detail: 'admin role required' } } : { status: 200, body: { prefix: 'MC', start: 85 } }));
    render(<ClinicNumberSettings api={client} />);
    await waitFor(() => expect(screen.getByLabelText('Clinic number prefix')).toHaveValue('MC'));
    fireEvent.change(screen.getByLabelText('Clinic number prefix'), { target: { value: 'XX' } });
    fireEvent.click(screen.getByText('Save'));
    expect(await screen.findByRole('alert')).toHaveTextContent('admin role required');
    expect(screen.queryByRole('status')).not.toBeInTheDocument();
  });

  it('a failing load is shown and Save stays disabled', async () => {
    const { client } = api(() => ({ status: 500, body: { title: 'x', detail: 'boom' } }));
    render(<ClinicNumberSettings api={client} />);
    expect(await screen.findByRole('alert')).toHaveTextContent('boom');
    expect(screen.getByText('Save')).toBeDisabled();
  });
});
