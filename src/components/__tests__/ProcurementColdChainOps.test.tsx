/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Procurement and equipment, cold chain and calculators, server operations:
 * RBAC of the three tabs, the local (device) flow, the server-register flow, the fridge excursion alert, a calculator,
 * and the read-only operations deck against a fake backend.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { ProcurementBiomedHub } from '../ProcurementBiomedHub.tsx';
import { ColdChainCalculatorsHub } from '../ColdChainCalculatorsHub.tsx';
import { SpringBootOperationsDeck } from '../SpringBootOperationsDeck.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';
import { canSeeTab } from '../../navigation/permissions';
import { ALL_ROLES } from '../../navigation/roles';
import { menuFor } from '../../navigation/menus';

const BASE = 'https://api.test';
interface Req { path: string; method: string; body?: any }
function installApi(handler: (r: Req) => { status: number; body: unknown } | undefined) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const h = handler(r) ?? { status: 200, body: { items: [], nextCursor: null } };
    return { ok: h.status < 300, status: h.status, headers: new Headers({ 'content-type': 'application/json' }), json: async () => h.body } as unknown as Response;
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}

beforeEach(() => window.localStorage.clear());
afterEach(() => configureApiRuntime(null));

describe('navigation', () => {
  it('only the intended roles may open the three screens, and menus never list them for anyone else', () => {
    const who = (tab: string) => ALL_ROLES.filter((r) => canSeeTab(r, tab)).sort();
    expect(who('procurement-biomed')).toEqual(['admin', 'pharmacist']);
    expect(who('cold-chain-calculators')).toEqual(['admin', 'clinician', 'pharmacist', 'triage_nurse']);
    expect(who('vps-operations')).toEqual(['platform_admin', 'saas_admin']);
    for (const role of ALL_ROLES) {
      const ids = menuFor(role, [role]).flatMap((s) => s.items.map((i) => i.id));
      for (const tab of ['procurement-biomed', 'cold-chain-calculators', 'vps-operations']) {
        if (ids.includes(tab)) expect(canSeeTab(role, tab), `${role} / ${tab}`).toBe(true);
      }
    }
    expect(menuFor('pharmacist', ['pharmacist']).flatMap((s) => s.items.map((i) => i.id))).toEqual(expect.arrayContaining(['procurement-biomed', 'cold-chain-calculators']));
    expect(menuFor('platform_admin', ['platform_admin']).flatMap((s) => s.items.map((i) => i.id))).toContain('vps-operations');
  });
});

const fill = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });

describe('ProcurementBiomedHub', () => {
  it('shows an unreadable device register and preserves the damaged record', async () => {
    const key = 'medicabria.ops.v1.inventory_procurement.default';
    window.localStorage.setItem(key, 'invalid JSON');
    render(<ProcurementBiomedHub roles={['admin']} />);
    expect(await screen.findByText(/The register could not be read/)).toBeInTheDocument();
    expect(window.localStorage.getItem(key)).toBe('invalid JSON');
  });

  it('admin (device store): raises a request, approves it; sees the equipment register', async () => {
    render(<ProcurementBiomedHub roles={['admin']} />);
    expect(screen.getByRole('tab', { name: 'Biomedical equipment' })).toBeInTheDocument();
    expect(screen.getByText(/kept on this device/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'New request' }));
    fill('Item', 'Examination gloves');
    fill('Quantity', '20');
    fireEvent.click(screen.getByRole('button', { name: 'Save' }));
    const row = await screen.findByText('Examination gloves');
    expect(within(row.closest('tr')!).getByText('Requested')).toBeInTheDocument();
    fireEvent.click(within(row.closest('tr')!).getByRole('button', { name: 'Approve' }));
    await waitFor(() => expect(within(screen.getByText('Examination gloves').closest('tr')!).getByText('Approved')).toBeInTheDocument());

    fireEvent.click(screen.getByRole('tab', { name: 'Biomedical equipment' }));
    expect(screen.getByText('Equipment register')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Add equipment' }));
    fill('Equipment', 'Patient monitor');
    fill('Asset tag', 'BME-001');
    fill('Location', 'Ward A');
    fill('Next preventive maintenance', '2000-01-01');
    fireEvent.click(screen.getByRole('button', { name: 'Save' }));
    const asset = await screen.findByText('BME-001');
    expect(within(asset.closest('tr')!).getByText('Overdue')).toBeInTheDocument();
  });

  it('pharmacist: procurement only, may raise but not approve', async () => {
    render(<ProcurementBiomedHub roles={['pharmacist']} language="fr" />);
    expect(screen.queryByRole('tab', { name: 'Équipements biomédicaux' })).toBeNull();
    expect(screen.queryByText('Registre des équipements')).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: 'Nouvelle demande' }));
    fill('Article', 'Seringues');
    fill('Quantité', '100');
    fireEvent.click(screen.getByRole('button', { name: 'Enregistrer' }));
    const row = await screen.findByText('Seringues');
    expect(within(row.closest('tr')!).getByText('Demandée')).toBeInTheDocument();
    expect(within(row.closest('tr')!).queryByRole('button')).toBeNull();
  });

  it('admin with api.inventory_procurement ON: reads the server register and approves through PATCH', async () => {
    const req = { id: 'r1', formKey: 'requisition', status: 'requested', title: 'Oxygen cylinders', data: { quantity: 4 }, version: 3 };
    const reqs = installApi((r) => {
      if (r.path.startsWith('/api/v1/platform/api-flags')) return { status: 200, body: { flags: { inventory_procurement: true } } };
      if (r.method === 'GET' && r.path.startsWith('/api/v1/inventory-procurement/records')) return { status: 200, body: { items: [req], nextCursor: null } };
      if (r.method === 'PATCH') return { status: 200, body: { ...req, status: 'approved', version: 4 } };
    });
    render(<ProcurementBiomedHub roles={['admin']} />);
    const row = await screen.findByText('Oxygen cylinders');
    expect(screen.queryByText(/kept on this device/)).toBeNull();
    fireEvent.click(within(row.closest('tr')!).getByRole('button', { name: 'Approve' }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'PATCH')).toBe(true));
    const patch = reqs.find((r) => r.method === 'PATCH')!;
    expect(patch.path).toBe('/api/v1/inventory-procurement/records/r1');
    expect(patch.body).toEqual({ expectedVersion: 3, status: 'approved' });
  });
});

describe('ColdChainCalculatorsHub', () => {
  it('triage nurse: a 9.5 °C reading is flagged as an excursion', async () => {
    render(<ColdChainCalculatorsHub roles={['triage_nurse']} />);
    fireEvent.click(screen.getByRole('button', { name: 'Record reading' }));
    fill('Fridge', 'EPI fridge');
    fill('Temperature (°C)', '9.5');
    fireEvent.click(screen.getByRole('button', { name: 'Save reading' }));
    const alert = await screen.findByTestId('cold-chain-alert');
    expect(alert).toHaveTextContent('EPI fridge 9.5 °C');
    expect(within(screen.getByTestId('fridge-log')).getByText('Too warm')).toBeInTheDocument();
  });

  it('refuses an impossible temperature', async () => {
    render(<ColdChainCalculatorsHub roles={['pharmacist']} />);
    fireEvent.click(screen.getByRole('button', { name: 'Record reading' }));
    fill('Fridge', 'Pharmacy');
    fill('Temperature (°C)', '90');
    fireEvent.click(screen.getByRole('button', { name: 'Save reading' }));
    expect(await screen.findByText(/between −40 and 50/)).toBeInTheDocument();
  });

  it('BMI and paediatric dose calculators show units and warnings', () => {
    render(<ColdChainCalculatorsHub roles={['clinician']} />);
    fireEvent.click(screen.getByRole('tab', { name: 'Clinical calculators' }));
    fill('Weight (kg)', '12');
    fill('Dose (mg/kg)', '15');
    fill('Doses per day (per 24 h)', '4');
    fill('Maximum single dose, optional (mg)', '150');
    expect(screen.getByTestId('calc-result')).toHaveTextContent('150 mg per dose');
    expect(screen.getByTestId('calc-result')).toHaveTextContent(/capped/);
    fireEvent.click(screen.getByRole('tab', { name: 'BMI' }));
    fill('Weight (kg)', '70');
    fill('Height (cm)', '175');
    expect(screen.getByTestId('calc-result')).toHaveTextContent('22.9 kg/m²');
  });
});

describe('SpringBootOperationsDeck', () => {
  it('no runtime: says there is no backend to check and that backups are not exposed', () => {
    render(<SpringBootOperationsDeck />);
    expect(screen.getByText(/not configured in this app/)).toBeInTheDocument();
    expect(screen.getByTestId('ops-backup')).toHaveTextContent(/no backup-status endpoint/);
  });

  it('reads liveness, readiness, build info and tenant flags; never writes', async () => {
    const CP = '/api/v1/platform/control-plane';
    const reqs = installApi((r) => {
      if (r.path === '/actuator/health/liveness') return { status: 200, body: { status: 'UP' } };
      if (r.path === '/actuator/health/readiness') return { status: 503, body: { status: 'DOWN' } };
      if (r.path === '/actuator/info') return { status: 200, body: { build: { version: '1.4.2', artifact: 'opes-api' } } };
      if (r.path.startsWith('/api/v1/platform/api-flags')) return { status: 200, body: { flags: { platform_admin: true } } };
      if (r.path.startsWith(`${CP}/metrics`)) return { status: 200, body: { totalHospitals: 3, activeHospitals: 2, trialHospitals: 1, pastDueHospitals: 0, totalBeds: 90, totalMrrXaf: 0 } };
      if (r.path.startsWith(`${CP}/tenants/t1/api-flags`)) return { status: 200, body: { tenantId: 't1', flags: [{ module: 'diagnostics', enabled: true, explicit: true }, { module: 'workforce', enabled: false, explicit: false }] } };
      if (r.path.startsWith(`${CP}/tenants`)) return { status: 200, body: { items: [{ tenantId: 't1', displayName: 'Deido District', demo: false, facilityIds: [] }], nextCursor: null } };
    });
    render(<SpringBootOperationsDeck language="en" />);
    await waitFor(() => expect(screen.getByTestId('ops-liveness')).toHaveTextContent('UP'));
    expect(screen.getByTestId('ops-readiness')).toHaveTextContent('DOWN');
    expect(await screen.findByText('build.version')).toBeInTheDocument();
    expect(screen.getByText('1.4.2')).toBeInTheDocument();
    expect(await screen.findByTestId('ops-flags-on')).toHaveTextContent('api.diagnostics');
    expect(screen.getByTestId('ops-flags-on')).not.toHaveTextContent('api.workforce');
    expect(screen.getByText('2 / 3')).toBeInTheDocument();
    expect(reqs.every((r) => r.method === 'GET')).toBe(true);
  });
});
