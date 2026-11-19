/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * SaasPlatformAdmin -> control plane (api.platform_admin, D191): (a) OFF => offline console; (b) ON => server tenants, status change
 * and reason-required, time-boxed impersonation (no token stored); (c) refusal/write error visible, no offline fallback.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { SaasPlatformAdmin } from '../SaasPlatformAdmin.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { setDemoSeedOverride } from '../../db/demoMode';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
interface Req { path: string; method: string; body?: any }
function installApi(flagsOn: string[], handler: (r: Req) => { status: number; body: unknown } | undefined) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    const h = handler(r);
    return h ? reply(h.status, h.body) : reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const CP = '/api/v1/platform/control-plane';
const tenant = { tenantId: 'srv-tenant', displayName: 'Server Tenant Clinic', demo: false, facilityIds: ['main'], status: 'active', planId: 'district', monthlyFeeXaf: 1000, activeModules: [] };
const metrics = { totalHospitals: 1, activeHospitals: 1, trialHospitals: 0, pastDueHospitals: 0, totalBeds: 10, totalMrrXaf: 1000 };
const cpHandler = (writes: (r: Req) => { status: number; body: unknown }) => (r: Req) => {
  if (r.method !== 'GET' && r.path.startsWith(CP)) return writes(r);
  if (r.path.startsWith(`${CP}/tenants`)) return { status: 200, body: { items: [tenant], nextCursor: null } };
  if (r.path.startsWith(`${CP}/metrics`)) return { status: 200, body: metrics };
  if (r.path.startsWith(`${CP}/plans`)) return { status: 200, body: [] };
};
const view = () => render(<SaasPlatformAdmin language="en" onSelectTab={() => {}} onDataMutated={() => {}} />);
const openRegistry = () => fireEvent.click(screen.getByRole('tab', { name: /^Hospitals/ }));

beforeEach(() => { window.localStorage.clear(); setDemoSeedOverride(true); offlineDb.resetToDefault(); });
afterEach(() => { setDemoSeedOverride(null); configureApiRuntime(null); vi.restoreAllMocks(); });

describe('SaasPlatformAdmin -> control plane', () => {
  it('(a) OFF: offline tenants and offline status toggle, no control-plane request', async () => {
    const reqs = installApi([], () => undefined);
    const spy = vi.spyOn(offlineDb, 'toggleFacilityStatus');
    view();
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    openRegistry();
    fireEvent.click(screen.getAllByRole('button', { name: /^Suspend / })[0]);
    expect(spy).toHaveBeenCalledTimes(1);
    expect(reqs.filter((r) => r.path.startsWith(CP))).toHaveLength(0);
  });

  it('ON: exactly one Subscription payments panel on the platform admin screen', async () => {
    installApi(['platform_admin'], cpHandler(() => ({ status: 200, body: {} })));
    view();
    fireEvent.click(screen.getByRole('tab', { name: 'Subscriptions' }));
    await waitFor(() => expect(screen.getAllByTestId('subscription-payments-panel')).toHaveLength(1));
  });

  it('(b) ON: server tenants, subscription PUT, reason-required time-boxed impersonation', async () => {
    const reqs = installApi(['platform_admin'], cpHandler((r) => {
      if (r.path.endsWith('/impersonations')) return { status: 201, body: { sessionId: 'imp-1', tenantId: 'srv-tenant', startedAt: '2026-11-14T10:00:00Z', expiresAt: '2026-11-14T10:30:00Z', grantedRoles: ['admin'] } };
      if (r.path.includes('/impersonations/')) return { status: 204, body: null };
      return { status: 200, body: { ...tenant, status: 'suspended' } };
    }));
    const spy = vi.spyOn(offlineDb, 'toggleFacilityStatus');
    const imp = vi.spyOn(offlineDb, 'impersonateTenant');
    view();
    openRegistry();
    expect((await screen.findAllByText('Server Tenant Clinic')).length).toBeGreaterThan(0);
    fireEvent.click(screen.getByRole('button', { name: 'Suspend Server Tenant Clinic' }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'PUT' && r.path === `${CP}/tenants/srv-tenant/subscription`)).toBe(true));
    expect(reqs.find((r) => r.method === 'PUT')!.body).toEqual({ status: 'suspended' });

    fireEvent.click(screen.getByRole('button', { name: 'Open Server Tenant Clinic' }));
    const start = screen.getByRole('button', { name: 'Start session' });
    expect(start).toBeDisabled();
    fireEvent.change(screen.getByLabelText('Impersonation reason'), { target: { value: 'Support ticket 42: verify ward setup' } });
    fireEvent.click(start);
    expect(await screen.findByText(/session imp-1/)).toBeInTheDocument();
    expect(reqs.find((r) => r.path.endsWith('/impersonations'))!.body).toEqual({ reason: 'Support ticket 42: verify ward setup' });
    fireEvent.click(screen.getByRole('button', { name: 'End session' }));
    await waitFor(() => expect(reqs.some((r) => r.path === `${CP}/impersonations/imp-1/end`)).toBe(true));
    expect(spy).not.toHaveBeenCalled();
    expect(imp).not.toHaveBeenCalled();
    expect(JSON.stringify(window.localStorage)).not.toContain('imp-1');
  });

  it('(c) ON: server refusal visible, nothing written offline', async () => {
    installApi(['platform_admin'], cpHandler(() => ({ status: 409, body: { title: 'Conflict', status: 409, detail: 'tenant is deprovisioned' } })));
    const spy = vi.spyOn(offlineDb, 'toggleFacilityStatus');
    view();
    openRegistry();
    await screen.findAllByText('Server Tenant Clinic');
    fireEvent.click(screen.getByRole('button', { name: 'Suspend Server Tenant Clinic' }));
    expect(await screen.findByText(/Status not changed/)).toBeInTheDocument();
    expect(spy).not.toHaveBeenCalled();
  });
});
