/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataSource switch of the lab and radiology screens: flag OFF keeps the offline engine, flag ON uses the typed diagnosticsApi client,
 * and an API error with the flag ON is shown and never falls back to the offline engine for writes. Critical results stay flagged.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, within, fireEvent, waitFor } from '@testing-library/react';
import { LabManagementDashboard } from '../LabManagementDashboard.tsx';
import { LabImagingWorkflow } from '../LabImagingWorkflow.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

// The bench actions follow the server role lists, so the signed-in user carries a role (the doctor unless a test changes it).
const auth = vi.hoisted(() => ({ user: { fullName: 'Test Clinician', role: 'clinician', roles: ['clinician'] } as { fullName: string; role: string; roles: string[]; facilityName?: string } }));
vi.mock('../../context/AuthContext.tsx', () => ({
  useAuth: () => ({ currentUser: auth.user }),
}));

const BASE = 'https://api.test';

const labOrder = {
  id: 'lab-1', accessionNumber: 'ACC-9001', patientId: 'srv-p1', patientName: 'Server Patient', clinicNumber: 'MC-0900',
  testCategory: 'hematology', testName: 'Server CBC', specimenType: 'blood', specimenStatus: 'pending_collection', urgency: 'routine',
  status: 'pending', results: [], hasCriticalResult: false, version: 1, requestedAt: '2026-11-01T10:00:00Z', requestedBy: 'Dr X',
};
const criticalOrder = {
  ...labOrder, id: 'lab-2', accessionNumber: 'ACC-9002', testName: 'Server Potassium', specimenStatus: 'completed', status: 'completed',
  results: [{ parameter: 'K+', value: '7.1', unit: 'mmol/L', referenceRange: '3.5-5.0', flag: 'critical' }], hasCriticalResult: true,
};
const study = {
  id: 'rad-1', studyNumber: 'RAD-1', patientId: 'srv-p1', patientName: 'Server Patient', studyType: 'xray', bodyPart: 'Server Chest',
  orderedAt: '2026-11-01T10:00:00Z', status: 'ordered', version: 1,
};

interface Req { url: string; method: string; headers: Record<string, string>; body?: unknown }

function installApi(opts: { flagOn: boolean; writeStatus?: number; getStatus?: number }) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { url, method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const path = url.replace(BASE, '');
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: { diagnostics: opts.flagOn } });
    if (r.method === 'GET') {
      if (opts.getStatus && opts.getStatus >= 400) return reply(opts.getStatus, { title: 'ERR', detail: 'diagnostics read failed' });
      if (path.endsWith('/workflow')) return reply(200, path.includes('lab-2') ? { releaseState: 'awaiting_release', resultVersion: 0, hasCriticalResult: true, criticalAcknowledged: false, accessionLegacy: false } : { releaseState: 'no_results', resultVersion: 0, hasCriticalResult: false, criticalAcknowledged: false, accessionLegacy: false });
      if (path.endsWith('/critical-escalations')) return reply(200, { items: [] });
      if (/\/lab-orders\/lab-2$/.test(path)) return reply(200, { ...criticalOrder, version: 4 });
      if (path.startsWith('/api/v1/diagnostics/lab-orders')) return reply(200, { items: [labOrder, criticalOrder], nextCursor: null });
      if (path.startsWith('/api/v1/diagnostics/radiology-studies')) return reply(200, { items: [study], nextCursor: null });
    }
    if (r.method === 'POST' && path.startsWith('/api/v1/diagnostics/')) {
      if ((opts.writeStatus ?? 200) >= 400) return reply(opts.writeStatus!, { title: 'ERR', status: opts.writeStatus, detail: 'server refused the write' });
      if (path.endsWith('/release')) return reply(200, criticalOrder);
      if (path.endsWith('/critical-escalations')) return reply(201, { id: 'esc-1', resultVersionNo: 1, recordedBy: 'u', calledPersonName: 'Dr Y', calledPersonRole: 'ward doctor', method: 'telephone', calledAt: '2026-11-01T10:00:00Z', readBackConfirmed: true, recordedAt: '2026-11-01T10:01:00Z' });
      if (path.endsWith('/lab-orders')) return reply(201, { ...labOrder, id: 'lab-3', accessionNumber: 'ACC-9003' });
      if (path.endsWith('/radiology-studies')) return reply(201, { ...study, id: 'rad-2' });
      if (path.endsWith('/specimen')) return reply(200, { ...labOrder, specimenStatus: (r.body as { specimenStatus: string }).specimenStatus });
      if (path.endsWith('/cancel')) return reply(200, { ...labOrder, status: 'cancelled' });
      if (path.endsWith('/complete')) return reply(200, { ...study, status: 'completed' });
      return reply(200, labOrder);
    }
    return reply(404, {});
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}

/** Server mode with patient search off: the shared patient picker takes a typed server patient ID. */
function pickPatientById(id: string) {
  fireEvent.change(screen.getByLabelText('Patient: Patient ID'), { target: { value: id } });
  fireEvent.click(screen.getByText('Use this patient'));
}

/** Status tab of the lab list; its text is the label followed by the count over the full list. */
const statusTab = (label: string) => screen.getByRole('tab', { name: new RegExp(`^${label}`) });
const renderLab = () => render(<LabManagementDashboard language="en" onDataMutated={vi.fn()} />);

describe('LabManagementDashboard DataSource switch', () => {
  beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
  afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

  it('(a) runtime not configured: offline orders, no network', () => {
    const fetchSpy = vi.spyOn(globalThis, 'fetch');
    renderLab();
    expect(statusTab('All')).toHaveTextContent(new RegExp(`^All\\s*${offlineDb.getLabOrders().length}$`));
    expect(fetchSpy).not.toHaveBeenCalled();
  });

  it('(a) flag OFF: collecting a specimen uses offlineDb and no diagnostics endpoint is called', async () => {
    const reqs = installApi({ flagOn: false });
    const spy = vi.spyOn(offlineDb, 'updateSpecimenStatus');
    renderLab();
    await waitFor(() => expect(reqs.some((r) => r.url.endsWith('/api/v1/platform/api-flags'))).toBe(true));
    expect(screen.queryByText('Server CBC')).not.toBeInTheDocument();
    fireEvent.click(screen.getAllByText('Collect')[0]);
    fireEvent.click(await screen.findByText(/Confirm Collection|Confirm & Mark Collected|Confirm/));
    expect(spy).toHaveBeenCalled();
    expect(reqs.filter((r) => r.url.includes('/diagnostics/'))).toHaveLength(0);
  });

  it('(b) flag ON: orders and radiology come from the typed client; critical results stay prominently flagged', async () => {
    const reqs = installApi({ flagOn: true });
    renderLab();
    expect(await screen.findByText('Server CBC')).toBeInTheDocument();
    expect(statusTab('All')).toHaveTextContent(/^All\s*2$/);
    expect(statusTab('Critical')).toHaveTextContent(/^Critical\s*1$/);
    expect(reqs.find((r) => r.url.includes('/diagnostics/lab-orders'))!.headers.Authorization).toBe('Bearer tok');
    fireEvent.click(statusTab('Critical'));
    expect(await screen.findByText('Server Potassium')).toBeInTheDocument();
    expect(screen.queryByText('Server CBC')).not.toBeInTheDocument();
  });

  it('(b) flag ON: collect posts the specimen step to the server, not the offline engine', async () => {
    const reqs = installApi({ flagOn: true });
    const spy = vi.spyOn(offlineDb, 'updateSpecimenStatus');
    renderLab();
    await screen.findByText('Server CBC');
    fireEvent.click(screen.getByText('Collect'));
    fireEvent.click(await screen.findByText(/Confirm/));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.url.endsWith('/lab-orders/lab-1/specimen'))).toBe(true));
    expect((reqs.find((r) => r.url.endsWith('/specimen'))!.body as { specimenStatus: string }).specimenStatus).toBe('collected');
    expect(spy).not.toHaveBeenCalled();
  });

  it('(b) flag ON: ordering a lab test sends an Idempotency-Key and never writes offline', async () => {
    const reqs = installApi({ flagOn: true });
    const spy = vi.spyOn(offlineDb, 'createLabOrder');
    renderLab();
    await screen.findByText('Server CBC');
    fireEvent.click(screen.getByText('Walk-in lab order'));
    pickPatientById('srv-p1');
    fireEvent.click(screen.getByText('Place order'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.url.endsWith('/diagnostics/lab-orders'))).toBe(true));
    const post = reqs.find((r) => r.url.endsWith('/diagnostics/lab-orders') && r.method === 'POST')!;
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect((post.body as { patientId: string }).patientId).toBe('srv-p1');
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) flag ON + order error: visible error, no offline write, retry reuses the Idempotency-Key', async () => {
    const reqs = installApi({ flagOn: true, writeStatus: 500 });
    const spy = vi.spyOn(offlineDb, 'createLabOrder');
    renderLab();
    await screen.findByText('Server CBC');
    fireEvent.click(screen.getByText('Walk-in lab order'));
    pickPatientById('srv-p1');
    fireEvent.click(screen.getByText('Place order'));
    expect(await screen.findByRole('alert')).toHaveTextContent('server refused the write');
    expect(spy).not.toHaveBeenCalled();
    fireEvent.click(screen.getByText('Place order'));
    await waitFor(() => expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(2));
    const keys = reqs.filter((r) => r.method === 'POST').map((r) => r.headers['Idempotency-Key']);
    expect(keys[0]).toBe(keys[1]);
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) flag ON + specimen step error is shown and the offline engine is untouched', async () => {
    installApi({ flagOn: true, writeStatus: 409 });
    const spy = vi.spyOn(offlineDb, 'updateSpecimenStatus');
    renderLab();
    await screen.findByText('Server CBC');
    fireEvent.click(screen.getByText('Collect'));
    fireEvent.click(await screen.findByText(/Confirm/));
    expect(await screen.findByRole('alert')).toHaveTextContent('server refused the write');
    expect(spy).not.toHaveBeenCalled();
  });

  it('imaging is not on the lab screen: it points to the radiology worklist', async () => {
    installApi({ flagOn: true });
    renderLab();
    await screen.findByText('Server CBC');
    expect(screen.queryByText(/Radiology \(/)).not.toBeInTheDocument();
    expect(screen.getByTestId('imaging-redirect')).toHaveTextContent(/radiology worklist/);
  });

  it('flag ON: specimen rejection needs a reason and sends status rejected with it', async () => {
    const reqs = installApi({ flagOn: true });
    renderLab();
    await screen.findByText('Server CBC');
    fireEvent.click(screen.getAllByText('Reject')[0]);
    const form = await screen.findByTestId('specimen-reject-form');
    fireEvent.click(within(form).getByText('Reject specimen', { selector: 'button' }));
    expect(await within(form).findByRole('alert')).toHaveTextContent(/reason is required/);
    fireEvent.change(within(form).getByLabelText('Rejection reason'), { target: { value: 'haemolysed' } });
    fireEvent.click(within(form).getByText('Reject specimen', { selector: 'button' }));
    await waitFor(() => expect(reqs.some((r) => r.url.endsWith('/specimen') && (r.body as { specimenStatus: string }).specimenStatus === 'rejected'
      && String((r.body as { note: string }).note).includes('haemolysed'))).toBe(true));
  });

  it('flag ON: a result awaiting validation is released with If-Match + Idempotency-Key; a critical call is logged', async () => {
    const reqs = installApi({ flagOn: true });
    renderLab();
    fireEvent.click(await screen.findByText('Validate & release'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.url.endsWith('/lab-2/release'))).toBe(true));
    const rel = reqs.find((r) => r.url.endsWith('/lab-2/release'))!;
    expect(rel.headers['If-Match']).toBe('4');
    expect(rel.headers['Idempotency-Key']).toBeTruthy();
    expect(screen.getByTestId('critical-flag')).toHaveTextContent(/call not yet logged/);
    fireEvent.click(screen.getByText('Log critical call'));
    const form = await screen.findByTestId('critical-call-form');
    fireEvent.change(within(form).getByLabelText('Person called'), { target: { value: 'Dr Y' } });
    fireEvent.change(within(form).getByLabelText('Their role'), { target: { value: 'ward doctor' } });
    fireEvent.click(within(form).getByLabelText('Result read back and confirmed'));
    fireEvent.click(within(form).getByText('Save call'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.url.endsWith('/lab-2/critical-escalations')
      && (r.body as { readBackConfirmed: boolean }).readBackConfirmed === true && !!r.headers['Idempotency-Key'])).toBe(true));
  });

  it('(c) flag ON + read error: banner and the offline copy (reads only)', async () => {
    installApi({ flagOn: true, getStatus: 500 });
    renderLab();
    expect(await screen.findByRole('alert')).toHaveTextContent(/Could not load lab data from the server/);
    expect(statusTab('All')).toHaveTextContent(new RegExp(`^All\\s*${offlineDb.getLabOrders().length}$`));
  });
});

describe('LabImagingWorkflow DataSource switch (radiology read)', () => {
  beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
  afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

  it('(a) flag OFF shows offline studies; (b) flag ON shows server studies', async () => {
    installApi({ flagOn: false });
    const { unmount } = render(<LabImagingWorkflow language="en" />);
    expect(screen.getByTestId('radiology-worklist')).toBeInTheDocument();
    expect(screen.queryByText(/Server Chest/)).not.toBeInTheDocument();
    unmount();
    configureApiRuntime(null);
    installApi({ flagOn: true });
    render(<LabImagingWorkflow language="en" />);
    expect(await screen.findByText(/Server Chest/)).toBeInTheDocument();
  });

  it('flag ON: radiology order uses the client and nothing is written offline', async () => {
    const reqs = installApi({ flagOn: true });
    const spy = vi.spyOn(offlineDb, 'orderRadiology');
    render(<LabImagingWorkflow language="en" />);
    expect(await screen.findByText(/Server Chest/)).toBeInTheDocument();
    fireEvent.click(screen.getByText('Order imaging study'));
    pickPatientById('srv-p1');
    fireEvent.change(screen.getByLabelText(/Body region/), { target: { value: 'Chest PA' } });
    fireEvent.click(screen.getByText('Place order'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.url.endsWith('/radiology-studies'))).toBe(true));
    expect(spy).not.toHaveBeenCalled();
  });
});
