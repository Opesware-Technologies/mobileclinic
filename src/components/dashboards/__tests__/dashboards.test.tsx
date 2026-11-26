/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Role dashboards: (a) flag OFF => offline engine, no module request; (b) flag ON => typed client data; (c) empty server lists => empty
 * state; (d) server error => visible alert with retry. Plus FR labels and navigation callbacks.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach } from 'vitest';
import { render, screen, waitFor, within, fireEvent } from '@testing-library/react';
import { configureApiRuntime } from '../../../api/apiRuntime';
import { offlineDb } from '../../../db/offlineSqlEngine';
import {
  NurseDashboard, ClinicianDashboard, PharmacistDashboard, LabDashboard, CashierDashboard, AccountantDashboard, HrDashboard, AdminDashboard,
} from '../index';
import { medianTatHours } from '../clinical';
import { arAgeing } from '../business';

const BASE = 'https://api.test';
const ALL = ['outpatient_clinical', 'diagnostics', 'orders_medication', 'emar', 'referrals', 'public_health', 'revenue_cycle', 'workforce',
  'inpatient_acute', 'claims_register', 'patient_access'];
const ARRAY_PATHS = ['/emar/administrations', '/outpatient-clinical/referrals', '/revenue-cycle/claims'];

type Mode = 'data' | 'empty' | 'error';
function installApi(flagsOn: string[], mode: Mode) {
  const reqs: string[] = [];
  const fetchImpl = (async (url: string) => {
    const path = url.replace(BASE, '');
    reqs.push(path);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body, headers: new Headers({ 'content-type': 'application/json' }) }) as unknown as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    if (mode === 'error') return reply(500, { type: 'about:blank', title: 'Server exploded', status: 500, detail: 'Server exploded' });
    const isArray = ARRAY_PATHS.some((p) => path.split('?')[0].endsWith(p));
    if (mode === 'empty') return reply(200, isArray ? [] : { items: [], nextCursor: null });
    return reply(200, isArray ? [] : { items: fixture(path), nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
/** One distinctive server row per list endpoint, enough to tell server data from the offline seed. */
function fixture(path: string): unknown[] {
  const p = path.split('?')[0];
  if (p.endsWith('/preconsults')) return [{ preconsult: { id: 'q1', patientName: 'Server Patient', clinicNumber: 'C-1' }, latestVitals: null }];
  if (p.endsWith('/lab-orders')) return [{ id: 'l1', patientName: 'Server Patient', testName: 'FBC', specimenStatus: 'pending_collection', status: 'pending', requestedAt: '2026-11-18T08:00:00Z' }];
  if (p.endsWith('/prescription-orders')) return [{ id: 'rx1', patientId: 'Server Patient', state: 'ordered' }];
  if (p.endsWith('/stock-lots')) return [{ id: 's1', name: 'Server Drug', batchNumber: 'B1', stockQuantity: 1, expiryDate: null }];
  if (p.endsWith('/cashier-shifts')) return [{ id: 'cs1', shiftCode: 'S-1', cashierName: 'Server Patient', status: 'open' }];
  if (p.endsWith('/invoices')) return [{ id: 'i1', patientName: 'Server Patient', status: 'unpaid', balanceDue: 5000, dueDate: '2026-11-01' }];
  if (p.endsWith('/staff-shifts')) return [{ id: 'sh1', userName: 'Server Patient', assignedArea: 'OPD', status: 'active', startTime: new Date().toISOString() }];
  if (p.endsWith('/staff-employees')) return [{ id: 'e1', fullName: 'Server Patient', department: 'OPD', status: 'leave', licenseExpiryDate: null }];
  if (p.endsWith('/beds')) return [{ id: 'b1', status: 'occupied' }, { id: 'b2', status: 'available' }];
  if (p.endsWith('/public-health-alerts')) return [{ id: 'a1', title: 'Server Patient alert', severity: 'high' }];
  return [];
}
const notApi = (reqs: string[]) => reqs.filter((r) => !r.startsWith('/api/v1/platform/api-flags'));

const CASES: Array<[string, React.FC<{ language?: string; onNavigate?: (t: string) => void }>, string, string]> = [
  ['nurse', NurseDashboard, 'dash-nurse', 'w-triage'],
  ['clinician', ClinicianDashboard, 'dash-clinician', 'w-results'],
  ['pharmacist', PharmacistDashboard, 'dash-pharmacist', 'w-low'],
  ['lab', LabDashboard, 'dash-lab', 'w-collect'],
  ['cashier', CashierDashboard, 'dash-cashier', 'w-shift'],
  ['accountant', AccountantDashboard, 'dash-accountant', 'w-ar'],
  ['hr', HrDashboard, 'dash-hr', 'w-on-duty'],
  ['admin', AdminDashboard, 'dash-admin', 'w-beds'],
];

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => { configureApiRuntime(null); });

describe.each(CASES)('%s dashboard', (_role, Dash, testId, widget) => {
  it('flag OFF: offline engine only, no module request', async () => {
    const reqs = installApi([], 'data');
    render(<Dash language="en" />);
    const w = await screen.findByTestId(widget);
    await waitFor(() => expect(within(w).getByText('Offline data')).toBeInTheDocument());
    expect(screen.getByTestId(testId)).toBeInTheDocument();
    expect(notApi(reqs)).toHaveLength(0);
  });

  it('flag ON: reads the typed client', async () => {
    const reqs = installApi(ALL, 'data');
    render(<Dash language="en" />);
    const w = await screen.findByTestId(widget);
    await waitFor(() => expect(within(w).getByText('Server data')).toBeInTheDocument());
    expect(notApi(reqs).length).toBeGreaterThan(0);
  });

  it('flag ON, empty lists: empty state, no invented numbers', async () => {
    installApi(ALL, 'empty');
    render(<Dash language="en" />);
    const w = await screen.findByTestId(widget);
    await waitFor(() => expect(within(w).getByText('Server data')).toBeInTheDocument());
    expect(within(w).getByTestId('widget-value').textContent).toMatch(/^0%?$/);
  });

  it('flag ON, server error: visible alert with retry', async () => {
    installApi(ALL, 'error');
    render(<Dash language="fr" />);
    const w = await screen.findByTestId(widget);
    const alert = await within(w).findByRole('alert');
    expect(within(alert).getByText('Réessayer')).toBeInTheDocument();
  });
});

describe('dashboard behaviour', () => {
  it('shows "Not available yet" for widgets without an endpoint, and navigates by tab id', async () => {
    installApi([], 'data');
    const tabs: string[] = [];
    render(<NurseDashboard language="en" onNavigate={(t) => tabs.push(t)} />);
    // Offline, the eMAR widget says honestly that it needs the eMAR module (no guessed doses), and shows no error.
    const meds = await screen.findByTestId('w-meds');
    expect(within(meds).queryByRole('alert')).toBeNull();
    expect(within(meds).getByText('Available when the eMAR module is on.')).toBeInTheDocument();
    fireEvent.click(within(screen.getByTestId('w-triage')).getByText('Open'));
    expect(tabs).toEqual(['triage']);
  });

  it('server rows are shown when the flag is ON', async () => {
    installApi(ALL, 'data');
    render(<NurseDashboard language="en" />);
    expect(await within(await screen.findByTestId('w-triage')).findByText('Server Patient')).toBeInTheDocument();
  });

  it('median turnaround uses recorded timestamps only', () => {
    expect(medianTatHours([]).count).toBe(0);
    const v = medianTatHours([
      { id: '1', patientName: '', testName: '', specimenStatus: 'completed', status: 'completed', requestedAt: '2026-01-01T00:00:00Z', completedAt: '2026-01-01T02:00:00Z' },
      { id: '2', patientName: '', testName: '', specimenStatus: 'completed', status: 'completed', requestedAt: '2026-01-01T00:00:00Z', completedAt: '2026-01-01T04:00:00Z' },
      { id: '3', patientName: '', testName: '', specimenStatus: 'pending_collection', status: 'pending', requestedAt: '2026-01-01T00:00:00Z' },
    ]);
    expect(v.display).toBe('3.0');
  });

  it('AR ageing buckets balances by days past due', () => {
    const v = arAgeing([{ id: 'a', status: 'unpaid', balanceDue: 100, dueDate: '2000-01-01' }, { id: 'b', status: 'partial', balanceDue: 50, dueDate: '2999-01-01' }]);
    expect(v.items?.map((i) => i.detail)).toEqual(['50', '0', '0', '100']);
  });
});
