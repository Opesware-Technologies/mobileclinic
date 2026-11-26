/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Nurse dashboard: one source of truth (the KPI tiles read the same server queue as the widgets when api.outpatient_clinical is ON),
 * no duplicate widgets, eMAR doses with patient NAMES (server) and an honest offline state, handovers, my shift, ward round,
 * quick actions guarded by role and module flag, and ESI-free acuity labels.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, waitFor, within } from '@testing-library/react';
import type { AppRole } from '../../../types/index';

const auth = vi.hoisted(() => ({ roles: ['triage_nurse'] as AppRole[] }));
vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({
    currentUser: { id: 'u-n', email: 'n@example.test', fullName: 'Test Nurse', role: auth.roles[0], roles: auth.roles },
    isAuthenticated: true, role: auth.roles[0], roles: auth.roles, logout: () => {}, switchRole: () => {},
  }),
}));

import { configureApiRuntime } from '../../../api/apiRuntime';
import { offlineDb } from '../../../db/offlineSqlEngine';
import { NurseDashboard } from '../clinical';

const BASE = 'https://api.nurse.test';
const soon = new Date(Date.now() + 20 * 60_000).toISOString();
const late = new Date(Date.now() - 30 * 60_000).toISOString();

function installApi(flagsOn: string[], over: Record<string, (q: string) => { status: number; body: unknown }> = {}) {
  const reqs: string[] = [];
  const fetchImpl = (async (url: string) => {
    const full = url.replace(BASE, '');
    reqs.push(full);
    const [path, q = ''] = full.split('?');
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body, headers: new Headers({ 'content-type': 'application/json' }) }) as unknown as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    const key = Object.keys(over).find((k) => path === k);
    if (key) { const r = over[key](q); return reply(r.status, r.body); }
    if (path.endsWith('/outpatient-clinical/preconsults')) {
      return reply(200, { items: [
        { preconsult: { id: 'q1', patientId: 'sp-1', patientName: 'Server Waiting', clinicNumber: 'C-1', triageAcuity: 'routine', createdAt: new Date().toISOString() }, latestVitals: null },
        { preconsult: { id: 'q2', patientId: 'sp-2', patientName: 'Server Triaged', clinicNumber: 'C-2', triageAcuity: 'routine', createdAt: new Date().toISOString() },
          latestVitals: { acuity: 'urgent', recordedAt: new Date().toISOString() } },
      ], nextCursor: null });
    }
    if (path.endsWith('/emar/administrations')) {
      return reply(200, [
        { id: 'd1', orderId: 'o1', patientId: 'sp-9', scheduledAt: late, status: 'scheduled' },
        { id: 'd2', orderId: 'o1', patientId: 'sp-9', scheduledAt: soon, status: 'scheduled' },
      ]);
    }
    if (path.endsWith('/emar/orders')) return reply(200, [{ id: 'o1', patientId: 'sp-9', drugCode: 'AMOX', drugName: 'Amoxicillin', doseValue: 500, doseUnit: 'mg', route: 'oral' }]);
    if (path.endsWith('/patient-access/patients/sp-9')) return reply(200, { id: 'sp-9', fullName: 'Dose Patient', clinicNumber: 'C-9', registeredAt: '2026-01-01', version: 1 });
    if (path.endsWith('/outpatient-clinical/handovers')) {
      return reply(200, { items: [{ id: 'h1', patientId: 'sp-3', patientName: 'Handover Patient', writtenBy: 'Nurse Night', writtenAt: late, status: 'open', situation: 's', background: 'b', assessment: 'a', recommendation: 'r', version: 1 }], nextCursor: null });
    }
    if (path.endsWith('/workforce/my-shifts/today')) {
      return reply(200, { shift: { shift: { id: 's1', startTime: '2026-11-26T07:00:00Z', endTime: '2026-11-26T19:00:00Z', role: 'triage_nurse', assignedArea: 'Ward B', status: 'active', version: 1 }, colleagues: ['Colleague One'], flags: {}, clockEnabled: false, canClockIn: false, canClockOut: false } });
    }
    if (path.endsWith('/inpatient-acute/beds')) return reply(200, { items: [{ id: 'b1', wardId: 'w1', label: 'B-1', status: 'occupied' }, { id: 'b2', wardId: 'w1', label: 'B-2', status: 'available' }], nextCursor: null });
    if (path.endsWith('/inpatient-acute/wards')) return reply(200, { items: [{ id: 'w1', name: 'Ward B', category: 'general', capacity: 2 }], nextCursor: null });
    if (path.endsWith('/inpatient-acute/admissions')) return reply(200, { items: [{ id: 'a1', patientId: 'sp-4', patientName: 'Admitted Server', wardId: 'w1', bedId: 'b1', provisionalDiagnosis: 'x', status: 'admitted' }], nextCursor: null });
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); auth.roles = ['triage_nurse']; });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('NurseDashboard', () => {
  it('server mode: KPI tiles, gauge and acuity bars read the SAME server queue as the triage widget', async () => {
    installApi(['outpatient_clinical', 'inpatient_acute']);
    render(<NurseDashboard language="en" onNavigate={() => {}} />);
    await within(await screen.findByTestId('w-triage')).findByText('Server Waiting');
    await waitFor(() => expect(within(screen.getByTestId('kpi-nurse-triage')).getByText('1')).toBeInTheDocument());
    expect(within(screen.getByTestId('kpi-nurse-triage')).getByText(/1 triaged · 2 in queue/)).toBeInTheDocument();
    // acuity from the server vitals (urgent), not the device seed
    expect(within(screen.getByTestId('kpi-nurse-acuity')).getByText('0 emergency · 1 urgent')).toBeInTheDocument();
    expect(within(screen.getByTestId('kpi-nurse-encounters')).getByText('Triaged today')).toBeInTheDocument();
    expect(within(screen.getByTestId('kpi-nurse-encounters')).getByText('1')).toBeInTheDocument();
    await waitFor(() => expect(within(screen.getByTestId('kpi-nurse-beds')).getByText('50%')).toBeInTheDocument());
    // ESI is not used by the triage form: plain Emergency / Urgent / Routine
    expect(screen.queryByText(/ESI/)).toBeNull();
  });

  it('device mode: tiles and widgets both read the device queue (no request)', async () => {
    const reqs = installApi([]);
    render(<NurseDashboard language="en" />);
    const untriaged = offlineDb.getPreconsultQueue().filter((q) => q.vitals == null).length;
    await waitFor(() => expect(within(screen.getByTestId('w-triage')).getByTestId('widget-value').textContent).toBe(String(untriaged)));
    expect(within(screen.getByTestId('kpi-nurse-triage')).getByText(String(untriaged))).toBeInTheDocument();
    expect(reqs.filter((r) => !r.startsWith('/api/v1/platform/api-flags'))).toHaveLength(0);
  });

  it('eMAR: due/overdue doses show patient NAMES and the drug; offline says it needs the eMAR module', async () => {
    installApi(['emar', 'outpatient_clinical', 'workforce', 'inpatient_acute', 'patient_access', 'mobile_practitioner']);
    render(<NurseDashboard language="en" onNavigate={() => {}} />);
    const meds = await screen.findByTestId('w-meds');
    expect(await within(meds).findByText('Dose Patient')).toBeInTheDocument();
    expect(within(meds).getByTestId('widget-value').textContent).toBe('2');
    expect(within(meds).getByText(/Amoxicillin · Overdue/)).toBeInTheDocument();
    expect(within(meds).getByText('1 overdue')).toBeInTheDocument();
    expect(within(meds).queryByText('sp-9')).toBeNull();
    // handovers, my shift and ward round
    expect(await within(screen.getByTestId('w-handover')).findByText('Handover Patient')).toBeInTheDocument();
    expect(await within(screen.getByTestId('w-my-shift')).findByText(/Ward B · On duty/)).toBeInTheDocument();
    expect(await within(screen.getByTestId('w-ward')).findByText('Admitted Server')).toBeInTheDocument();
    expect(within(screen.getByTestId('w-ward')).getByText('Ward B · B-1')).toBeInTheDocument();
  });

  it('offline: eMAR, handover and shift widgets say what they need instead of guessing', async () => {
    installApi([]);
    render(<NurseDashboard language="fr" />);
    expect(await within(await screen.findByTestId('w-meds')).findByText('Disponible lorsque le module eMAR est activé.')).toBeInTheDocument();
    expect(within(screen.getByTestId('w-handover')).getByText('Disponible une fois connecté au serveur.')).toBeInTheDocument();
    expect(within(screen.getByTestId('w-my-shift')).getByText('Disponible lorsque le module RH est activé.')).toBeInTheDocument();
  });

  it('handovers switched off on the server (404): an explanation, not an error', async () => {
    installApi(['outpatient_clinical', 'mobile_practitioner'], { '/api/v1/outpatient-clinical/handovers': () => ({ status: 404, body: { status: 404, title: 'Not Found' } }) });
    render(<NurseDashboard language="en" />);
    const w = await screen.findByTestId('w-handover');
    expect(await within(w).findByText('Shift handover is not switched on for this facility.')).toBeInTheDocument();
    expect(within(w).queryByRole('alert')).toBeNull();
  });

  it('quick actions: no arbitrary patient, no clinical intake; medication rounds and handover only with their module (handover follows api.mobile_practitioner, as on the server)', async () => {
    installApi(['emar', 'mobile_practitioner']);
    render(<NurseDashboard language="en" onNavigate={() => {}} onQuickView={() => {}} />);
    await waitFor(() => expect(screen.getByRole('button', { name: 'Medication rounds' })).toBeInTheDocument());
    expect(screen.getByRole('button', { name: 'Shift handover' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Patient Health Summary/ })).toBeNull();
    expect(screen.queryByRole('button', { name: /Clinical Intake/i })).toBeNull();
  });

  it('quick actions hidden when the module is off', async () => {
    installApi([]);
    render(<NurseDashboard language="en" onNavigate={() => {}} />);
    await screen.findByTestId('w-triage');
    expect(screen.queryByRole('button', { name: 'Medication rounds' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Shift handover' })).toBeNull();
  });
});
