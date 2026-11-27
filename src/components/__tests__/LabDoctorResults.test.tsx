/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Doctor's results: closed-loop acknowledgement of completed lab results (critical ones highlighted), bench actions offered only to the
 * roles the server allows, no invented signer, imaging order with a patient picker and no default patient, and the signed radiology
 * final report. Synthetic data only.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { LabManagementDashboard, LAB_ROLES } from '../LabManagementDashboard.tsx';
import { LabImagingWorkflow, RADIOLOGY_ROLES } from '../LabImagingWorkflow.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';
import expectedRoles from '../../test/resources/authz/expected-roles.json';

const auth = vi.hoisted(() => ({ user: { fullName: 'Synthetic Doctor', role: 'clinician', roles: ['clinician'] } as { fullName: string; role: string; roles: string[] } }));
vi.mock('../../context/AuthContext.tsx', () => ({ useAuth: () => ({ currentUser: auth.user }) }));
const asRole = (role: string) => { auth.user = { fullName: `Synthetic ${role}`, role, roles: [role] }; };

const BASE = 'https://api.test';
const base = {
  patientId: 'srv-p1', patientName: 'Synthetic Patient', clinicNumber: 'C-001', testCategory: 'biochemistry', specimenType: 'serum',
  urgency: 'routine', requestedAt: '2026-11-20T08:00:00Z', requestedBy: 'Synthetic Doctor', version: 1,
};
const pending = { ...base, id: 'lab-1', accessionNumber: 'ACC-1', testName: 'Synthetic CBC', specimenStatus: 'pending_collection', status: 'pending', results: [], hasCriticalResult: false };
const received = { ...base, id: 'lab-3', accessionNumber: 'ACC-3', testName: 'Synthetic Urea', specimenStatus: 'received', status: 'in_progress', results: [], hasCriticalResult: false };
const critical = {
  ...base, id: 'lab-2', accessionNumber: 'ACC-2', testName: 'Synthetic Potassium', specimenStatus: 'completed', status: 'completed', version: 5,
  completedAt: '2026-11-20T09:00:00Z', verifiedBy: null, results: [{ parameter: 'K+', value: '7.1', unit: 'mmol/L', referenceRange: '3.5-5.0', flag: 'critical' }], hasCriticalResult: true,
};
const study = { id: 'rad-1', studyNumber: 'RAD-1', patientId: 'srv-p1', patientName: 'Synthetic Patient', studyType: 'xray', bodyPart: 'Synthetic chest', orderedAt: '2026-11-20T08:00:00Z', status: 'ordered', version: 3 };

interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
function install(flags: string[], opts: { acked?: boolean } = {}) {
  const reqs: Req[] = [];
  let acked = !!opts.acked;
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const path = url.replace(BASE, '');
    const r: Req = { path, method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(String(init.body)) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flags.map((f) => [f, true])) });
    if (path.endsWith('/lab-results/lab-2/loop')) {
      return reply(200, {
        labOrderId: 'lab-2', orderVersion: 5, status: 'completed', critical: true, orderingClinician: 'dr.synthetic', activeCovers: [],
        acknowledgements: acked ? [{ id: 'a1', labOrderId: 'lab-2', orderVersion: 5, patientId: 'srv-p1', acknowledgedBy: 'dr.synthetic', acknowledgedAt: '2026-11-20T10:00:00Z', actingAs: 'ordering' }] : [],
        acknowledged: acked, canAcknowledge: !acked, communications: [], communicated: false, escalation: { status: acked ? 'acknowledged' : 'pending' }, routings: [],
      });
    }
    if (r.method === 'POST' && path.endsWith('/lab-results/lab-2/acknowledgements')) { acked = true; return reply(201, { id: 'a1' }); }
    if (path.endsWith('/workflow')) return reply(200, { releaseState: 'released', resultVersion: 1, hasCriticalResult: false, criticalAcknowledged: false, accessionLegacy: false });
    if (path.endsWith('/critical-escalations')) return reply(200, { items: [] });
    if (path.startsWith('/api/v1/diagnostics/lab-orders')) return reply(200, { items: [pending, received, critical], nextCursor: null });
    if (path === '/api/v1/diagnostics/radiology-studies/rad-1') return reply(200, study);
    if (r.method === 'POST' && path.endsWith('/radiology-studies/rad-1/final-report')) return reply(200, { ...study, status: 'completed' });
    if (path.startsWith('/api/v1/diagnostics/radiology-studies')) return reply(200, { items: [study], nextCursor: null });
    return reply(404, {});
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); asRole('clinician'); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('role lists mirror the server', () => {
  const roles = expectedRoles as Record<string, string[]>;
  const sameSet = (a: readonly string[], b: string[]) => expect([...a].sort()).toEqual([...b].filter((r) => r !== 'saas_admin').sort());
  it('lab bench and acknowledgement', () => {
    sameSet(LAB_ROLES.order, roles['POST /api/v1/diagnostics/lab-orders']);
    sameSet(LAB_ROLES.specimen, roles['POST /api/v1/diagnostics/lab-orders/{id}/specimen']);
    sameSet(LAB_ROLES.results, roles['POST /api/v1/diagnostics/lab-orders/{id}/results']);
    sameSet(LAB_ROLES.release, roles['POST /api/v1/diagnostics/lab-orders/{id}/release']);
    sameSet(LAB_ROLES.cancel, roles['POST /api/v1/diagnostics/lab-orders/{id}/cancel']);
    sameSet(LAB_ROLES.acknowledge, roles['POST /api/v1/outpatient-clinical/lab-results/{labOrderId}/acknowledgements']);
  });
  it('radiology', () => {
    sameSet(RADIOLOGY_ROLES.order, roles['POST /api/v1/diagnostics/radiology-studies']);
    sameSet(RADIOLOGY_ROLES.report, roles['POST /api/v1/diagnostics/radiology-studies/{id}/complete']);
    sameSet(RADIOLOGY_ROLES.finalReport, roles['POST /api/v1/diagnostics/radiology-studies/{id}/final-report']);
  });
});

describe('lab result acknowledgement (closed loop)', () => {
  it('the doctor acknowledges a critical completed result with If-Match and an Idempotency-Key, then sees who acknowledged', async () => {
    const reqs = install(['diagnostics', 'mobile_practitioner']);
    render(<LabManagementDashboard language="en" />);
    const btn = await screen.findByRole('button', { name: 'Acknowledge critical result' });
    fireEvent.click(btn);
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path.endsWith('/lab-2/acknowledgements'))).toBe(true));
    const post = reqs.find((r) => r.method === 'POST' && r.path.endsWith('/lab-2/acknowledgements'))!;
    expect(post.headers['If-Match']).toBe('5');
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(await screen.findByTestId('lab-ack-by')).toHaveTextContent(/Acknowledged by dr\.synthetic \(ordering\)/);
    expect(screen.queryByRole('button', { name: 'Acknowledge critical result' })).not.toBeInTheDocument();
  });

  it('an admin reads the loop but is not offered Acknowledge (clinician only); FR labels', async () => {
    asRole('admin');
    install(['diagnostics', 'mobile_practitioner']);
    render(<LabManagementDashboard language="fr" />);
    expect(await screen.findByText(/En attente de l’accusé de dr\.synthetic/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Accuser réception/ })).not.toBeInTheDocument();
  });

  it('flag mobile_practitioner OFF: no acknowledgement request and no button', async () => {
    const reqs = install(['diagnostics']);
    render(<LabManagementDashboard language="en" />);
    await screen.findByText('Synthetic Potassium');
    expect(reqs.some((r) => r.path.includes('/lab-results/'))).toBe(false);
    expect(screen.queryByRole('button', { name: /Acknowledge/ })).not.toBeInTheDocument();
  });
});

describe('lab bench actions follow the server roles', () => {
  it('doctor: order, collect, enter results; lab technician: no ordering; radiographer: no lab bench action', async () => {
    install(['diagnostics']);
    const doc = render(<LabManagementDashboard language="en" />);
    await screen.findByText('Synthetic CBC');
    expect(screen.getByText('Walk-in lab order')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Collect' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Enter results' })).toBeInTheDocument();
    doc.unmount();

    asRole('lab_technician');
    const tech = render(<LabManagementDashboard language="en" />);
    await screen.findByText('Synthetic CBC');
    expect(screen.queryByText('Walk-in lab order')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Collect' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Enter results' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Cancel order' })).not.toBeInTheDocument();
    tech.unmount();

    asRole('radiographer');
    render(<LabManagementDashboard language="en" />);
    await screen.findByText('Synthetic CBC');
    for (const name of ['Collect', 'Enter results', 'Reject', 'Cancel order', 'Edit results']) expect(screen.queryByRole('button', { name })).not.toBeInTheDocument();
  });

  it('admin: no specimen steps, no cancel and never results entry (feat/rbac-tightening: lab orders are clinical content)', async () => {
    asRole('admin');
    install(['diagnostics']);
    render(<LabManagementDashboard language="en" />);
    await screen.findByText('Synthetic CBC');
    expect(screen.queryByRole('button', { name: 'Collect' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Enter results' })).not.toBeInTheDocument();
    expect(screen.queryByText('Walk-in lab order')).not.toBeInTheDocument();
  });
});

describe('no invented signer or demo values', () => {
  it('a report without a verifier says so, never a made-up doctor', async () => {
    install(['diagnostics']);
    render(<LabManagementDashboard language="en" />);
    await screen.findByText('Synthetic Potassium');
    fireEvent.click(screen.getByRole('button', { name: 'Report' }));
    expect(await screen.findByTestId('lab-report-verifier')).toHaveTextContent('Not yet validated');
    expect(document.body.textContent).not.toMatch(/Kwame|CM-ONMC|Roger Ndam|Fatima Zahra/);
  });

  it('results entry defaults "performed by" to the signed-in user, not a demo technician', async () => {
    install(['diagnostics']);
    render(<LabManagementDashboard language="en" />);
    fireEvent.click(await screen.findByRole('button', { name: 'Enter results' }));
    expect(screen.getByLabelText('Performed by')).toHaveValue('Synthetic clinician');
    expect(screen.getByLabelText('Validated by')).toHaveValue('Synthetic clinician');
  });
});

describe('radiology worklist', () => {
  it('device mode: no default patient id, no prefilled region, and the order saves no findings', () => {
    const spy = vi.spyOn(offlineDb, 'orderRadiology');
    render(<LabImagingWorkflow language="en" />);
    fireEvent.click(screen.getByText('Order imaging study'));
    const dlg = screen.getByRole('dialog');
    expect(within(dlg).getByLabelText(/Body region/)).toHaveValue('');
    expect(within(dlg).queryByLabelText(/Clinical indication/)).not.toBeInTheDocument();
    const patient = within(dlg).getByLabelText(/^Patient/) as HTMLSelectElement;
    expect(patient.value).toBe(offlineDb.getPatients()[0]?.id ?? '');
    fireEvent.change(within(dlg).getByLabelText(/Body region/), { target: { value: 'Synthetic knee' } });
    fireEvent.click(within(dlg).getByText('Place order'));
    expect(spy).toHaveBeenCalledWith({ patientId: patient.value, type: 'xray', bodyPart: 'Synthetic knee' });
  });

  it('server mode: the order needs a picked patient (no typed default)', async () => {
    const reqs = install(['diagnostics']);
    render(<LabImagingWorkflow language="en" />);
    await screen.findByText(/Synthetic chest/);
    fireEvent.click(screen.getByText('Order imaging study'));
    fireEvent.change(screen.getByLabelText(/Body region/), { target: { value: 'Synthetic knee' } });
    fireEvent.click(screen.getByText('Place order'));
    expect(await screen.findByRole('alert')).toHaveTextContent('Choose the patient first.');
    expect(reqs.some((r) => r.method === 'POST')).toBe(false);
  });

  it('radiographer: records reports but cannot order', async () => {
    asRole('radiographer');
    install(['diagnostics']);
    render(<LabImagingWorkflow language="en" />);
    await screen.findByText(/Synthetic chest/);
    expect(screen.queryByText('Order imaging study')).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Record report' }));
    expect(screen.queryByRole('button', { name: 'Sign final report' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Save report' })).toBeInTheDocument();
  });

  it('doctor signs the final report with the study version (If-Match) and an Idempotency-Key', async () => {
    const reqs = install(['diagnostics']);
    render(<LabImagingWorkflow language="en" />);
    await screen.findByText(/Synthetic chest/);
    fireEvent.click(screen.getByRole('button', { name: 'Record report' }));
    fireEvent.change(screen.getByLabelText(/Findings/), { target: { value: 'Synthetic findings' } });
    fireEvent.change(screen.getByLabelText(/Impression/), { target: { value: 'Synthetic impression' } });
    fireEvent.click(screen.getByRole('button', { name: 'Sign final report' }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path.endsWith('/rad-1/final-report'))).toBe(true));
    const post = reqs.find((r) => r.path.endsWith('/rad-1/final-report'))!;
    expect(post.headers['If-Match']).toBe('3');
    expect(post.headers['Idempotency-Key']).toBeTruthy();
    expect(post.body).toEqual({ findings: 'Synthetic findings', interpretation: 'Synthetic impression' });
  });
});
