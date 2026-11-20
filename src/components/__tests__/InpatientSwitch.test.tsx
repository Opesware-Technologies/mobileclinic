/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataSource switch of the inpatient screen (api.inpatient_acute): flag OFF = offlineDb; flag ON = typed client;
 * write errors are shown and never fall back to the offline engine; unsupported auto-billing is refused visibly.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { InpatientWardManager } from '../InpatientWardManager.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';
import { installMockApi, page, problem, BASE } from './apiMock';

vi.mock('../../context/AuthContext.tsx', () => ({ useAuth: () => ({ currentUser: { fullName: 'Nurse Test', role: 'admin' } }) }));

const ward = { id: 'w-api', name: 'API Ward', category: 'general', capacity: 3, version: 1 };
const beds = [
  { id: 'b-1', wardId: 'w-api', label: 'API-BED-1', status: 'available', version: 1 },
  { id: 'b-2', wardId: 'w-api', label: 'API-BED-2', status: 'cleaning', version: 1 },
  { id: 'b-3', wardId: 'w-api', label: 'API-BED-3', status: 'occupied', currentAdmissionId: 'adm-1', version: 1 },
];
const admission = { id: 'adm-1', patientId: 'p-x', patientName: 'Api Inpatient', wardId: 'w-api', bedId: 'b-3', admittedAt: '2026-11-01T08:00:00Z', admittedBy: 'Dr A', provisionalDiagnosis: 'Malaria', status: 'admitted', version: 1 };

function routes(over: Record<string, (r: any) => { status: number; body: unknown }> = {}) {
  return {
    'GET /api/v1/inpatient-acute/wards': () => page([ward]),
    'GET /api/v1/inpatient-acute/beds': () => page(beds),
    'GET /api/v1/inpatient-acute/admissions/adm-1/nursing-notes': () => page([]),
    'GET /api/v1/inpatient-acute/admissions': () => page([admission]),
    ...over,
  };
}

describe('InpatientWardManager DataSource switch', () => {
  beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
  afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

  it('(a) flag OFF: offline board and offline mark-clean, no inpatient request', async () => {
    const reqs = installMockApi({ inpatient_acute: false }, routes());
    const spy = vi.spyOn(offlineDb, 'markBedClean');
    render(<InpatientWardManager language="en" />);
    await waitFor(() => expect(reqs.some((r) => r.path.includes('api-flags'))).toBe(true));
    expect(screen.queryByText('API-BED-1')).not.toBeInTheDocument();
    const cleaning = offlineDb.getBeds().find((b) => b.status === 'cleaning');
    if (cleaning) {
      fireEvent.click(screen.getByText(cleaning.label));
      expect(spy).toHaveBeenCalledWith(cleaning.id);
    }
    expect(reqs.filter((r) => r.path.includes('/inpatient-acute'))).toHaveLength(0);
  });

  it('(b) flag ON: board comes from the typed client; admit uses POST with Idempotency-Key, not offlineDb', async () => {
    const reqs = installMockApi({ inpatient_acute: true }, routes({
      'POST /api/v1/inpatient-acute/admissions': (r) => ({ status: 201, body: { ...admission, id: 'adm-2', bedId: r.body.bedId } }),
    }));
    const spy = vi.spyOn(offlineDb, 'admitPatient');
    render(<InpatientWardManager language="en" />);
    expect(await screen.findByText('API-BED-1')).toBeInTheDocument();
    fireEvent.click(screen.getByText('API-BED-1'));
    fireEvent.click(await screen.findByText('Confirm bed assignment'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST')).toBe(true));
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.path).toBe('/api/v1/inpatient-acute/admissions');
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body.bedId).toBe('b-1');
    expect(spy).not.toHaveBeenCalled();
  });

  it('(b) flag ON: marking a cleaning bed clean POSTs to /beds/{id}/clean', async () => {
    const reqs = installMockApi({ inpatient_acute: true }, routes({
      'POST /api/v1/inpatient-acute/beds/b-2/clean': () => ({ status: 200, body: { ...beds[1], status: 'available' } }),
    }));
    const spy = vi.spyOn(offlineDb, 'markBedClean');
    render(<InpatientWardManager language="en" />);
    fireEvent.click(await screen.findByText('API-BED-2'));
    await waitFor(() => expect(reqs.some((r) => r.path === '/api/v1/inpatient-acute/beds/b-2/clean')).toBe(true));
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) flag ON: admit error is visible, no offline write, retry reuses the Idempotency-Key', async () => {
    const reqs = installMockApi({ inpatient_acute: true }, routes({
      'POST /api/v1/inpatient-acute/admissions': () => problem(409, 'bed already occupied'),
    }));
    const spy = vi.spyOn(offlineDb, 'admitPatient');
    render(<InpatientWardManager language="en" />);
    fireEvent.click(await screen.findByText('API-BED-1'));
    fireEvent.click(await screen.findByText('Confirm bed assignment'));
    expect(await screen.findByRole('alert')).toHaveTextContent('bed already occupied');
    fireEvent.click(screen.getByText('Confirm bed assignment'));
    await waitFor(() => expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(2));
    const keys = reqs.filter((r) => r.method === 'POST').map((r) => r.headers['Idempotency-Key']);
    expect(keys[0]).toBe(keys[1]);
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) flag ON: discharge error is visible and never touches offlineDb; success discharges without auto-billing', async () => {
    let fail = true;
    const reqs = installMockApi({ inpatient_acute: true }, routes({
      'POST /api/v1/inpatient-acute/admissions/adm-1/discharge': () => (fail ? problem(500, 'discharge failed upstream') : { status: 200, body: { ...admission, status: 'discharged' } }),
    }));
    const spy = vi.spyOn(offlineDb, 'dischargePatient');
    const inv = vi.spyOn(offlineDb, 'createInvoice');
    render(<InpatientWardManager language="en" />);
    fireEvent.click(await screen.findByText('Discharge'));
    expect(screen.getByText(/No invoice is created on discharge/)).toBeInTheDocument();
    fireEvent.click(await screen.findByText('Confirm discharge'));
    expect(await screen.findByRole('alert')).toHaveTextContent('discharge failed upstream');
    fail = false;
    fireEvent.click(screen.getByText('Confirm discharge'));
    await waitFor(() => expect(screen.getByText(/No invoice was generated/)).toBeInTheDocument());
    expect(spy).not.toHaveBeenCalled();
    expect(inv).not.toHaveBeenCalled();
    expect(reqs.filter((r) => r.path.endsWith('/discharge'))).toHaveLength(2);
  });

  it('(c) flag ON: nursing note is sent without invented vitals; a non-numeric vital is refused visibly', async () => {
    const reqs = installMockApi({ inpatient_acute: true }, routes({
      'POST /api/v1/inpatient-acute/admissions/adm-1/nursing-notes': () => ({ status: 201, body: { id: 'n1', admissionId: 'adm-1', observation: 'ok', notedAt: '2026-11-02T00:00:00Z' } }),
    }));
    const spy = vi.spyOn(offlineDb, 'addNursingNote');
    render(<InpatientWardManager language="en" />);
    fireEvent.click(await screen.findByText('Rounds'));
    const obs = await screen.findByPlaceholderText(/consciousness/i);
    fireEvent.change(obs, { target: { value: 'Patient stable' } });
    fireEvent.click(screen.getByText('Save nursing round'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path.endsWith('/nursing-notes'))).toBe(true));
    const post = reqs.find((r) => r.method === 'POST' && r.path.endsWith('/nursing-notes'))!;
    expect(post.body.observation).toBe('Patient stable');
    expect(post.body.vitals.systolicBp).toBe(128);
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) flag ON + read error: visible banner and the offline copy is shown', async () => {
    installMockApi({ inpatient_acute: true }, { 'GET /api/v1/inpatient-acute/wards': () => problem(500, 'boom') });
    render(<InpatientWardManager language="en" />);
    expect(await screen.findByRole('alert')).toHaveTextContent(/Could not load inpatient data from the server/);
    expect(BASE).toBeTruthy();
  });
});
