/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Patient lookups in server mode (api.patient_access ON): the quick view reads GET /patient-access/patients/{id} and the top-bar search
 * reads GET /patient-access/patients?q=, never only the device copy. Device mode is unchanged. Synthetic data only.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { configureApiRuntime } from '../../api/apiRuntime';
import { offlineDb } from '../../db/offlineSqlEngine';
import { QuickViewDrawer } from '../ui/QuickViewDrawer';
import { TopBar } from '../TopBar';
import { AuthProvider } from '../../context/AuthContext';

const BASE = 'https://api.test';
const srv = { id: 'srv-77', fullName: 'Synthetic Server Patient', clinicNumber: 'C-SRV-77', age: 41, gender: 'female', phone: '', village: 'Synthetic Village', registeredAt: '2026-01-01T00:00:00Z' };

function install(flags: string[], status = 200) {
  const reqs: string[] = [];
  const fetchImpl = (async (url: string) => {
    const path = url.replace(BASE, '');
    reqs.push(path);
    const reply = (s: number, body: unknown) => ({ ok: s < 300, status: s, json: async () => body, headers: new Headers({ 'content-type': 'application/json' }) }) as unknown as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flags.map((f) => [f, true])) });
    if (status >= 400) return reply(status, { title: 'ERR', status, detail: 'synthetic failure' });
    if (path === '/api/v1/patient-access/patients/srv-77') return reply(200, srv);
    if (path.startsWith('/api/v1/patient-access/patients?')) return reply(200, { items: [srv], nextCursor: null });
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => configureApiRuntime(null));

const drawer = (id: string) => (
  <QuickViewDrawer item={{ kind: 'patient', id, title: 'Row title', targetTab: 'consult' }} language="en" onClose={() => {}} onNavigate={() => {}} onOpenConsult={() => {}} roles={['clinician']} />
);

describe('QuickViewDrawer patient', () => {
  it('server mode: reads the patient from the server (a patient the device does not know opens)', async () => {
    const reqs = install(['patient_access']);
    render(drawer('srv-77'));
    expect(await screen.findByText('C-SRV-77')).toBeInTheDocument();
    expect(reqs).toContain('/api/v1/patient-access/patients/srv-77');
    expect(screen.getByRole('button', { name: /Open Consultation/ })).toBeInTheDocument();
  });

  it('server mode: a failed read is shown, never the device copy', async () => {
    install(['patient_access'], 500);
    const device = offlineDb.getPatients()[0];
    render(drawer(device.id));
    expect(await screen.findByTestId('quick-view-load-error')).toHaveTextContent('synthetic failure');
    expect(screen.queryByText(device.clinicNumber)).not.toBeInTheDocument();
  });

  it('device mode: unchanged, the device copy and no request', async () => {
    const reqs = install([]);
    const device = offlineDb.getPatients()[0];
    render(drawer(device.id));
    expect(screen.getByText(device.clinicNumber)).toBeInTheDocument();
    await new Promise((r) => setTimeout(r, 20));
    expect(reqs.filter((r) => !r.startsWith('/api/v1/platform/api-flags'))).toHaveLength(0);
  });
});

describe('TopBar patient search', () => {
  const topbar = () => (
    <AuthProvider>
      <TopBar currentTab="dash-clinician" onSelectTab={() => {}} language="en" onLanguageChange={() => {}} role="clinician" onRoleChange={() => {}} onDataMutated={() => {}} onQuickView={() => {}} />
    </AuthProvider>
  );

  it('server mode: searches the server registry', async () => {
    render(topbar());
    // AuthProvider configures the runtime on mount (none in tests): install the synthetic server after it.
    const reqs = install(['patient_access']);
    fireEvent.keyDown(window, { key: 'k', ctrlKey: true });
    fireEvent.change(await screen.findByLabelText('Search patients or screens'), { target: { value: 'Synthetic Server' } });
    await waitFor(() => expect(reqs.some((r) => r.startsWith('/api/v1/patient-access/patients?') && r.includes('q=Synthetic'))).toBe(true), { timeout: 2000 });
    expect(await screen.findByText('Synthetic Server Patient')).toBeInTheDocument();
  });

  it('device mode: searches the device copy without a request', async () => {
    const device = offlineDb.getPatients()[0];
    render(topbar());
    const reqs = install([]);
    fireEvent.keyDown(window, { key: 'k', ctrlKey: true });
    fireEvent.change(await screen.findByLabelText('Search patients or screens'), { target: { value: device.fullName } });
    expect((await screen.findAllByText(device.fullName)).length).toBeGreaterThan(0);
    expect(reqs.some((r) => r.includes('/patient-access/'))).toBe(false);
  });
});
