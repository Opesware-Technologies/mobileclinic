/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Tenant flags panel (D273-D274): (a) control plane OFF => no panel, no flag calls; (b) ON => read flags, a change needs a
 * confirmation, sends PUT with an Idempotency-Key and shows the audited old -> new result; (c) 403 refusal visible, retry reuses key.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { SaasPlatformAdmin } from '../SaasPlatformAdmin.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
const CP = '/api/v1/platform/control-plane';
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
function installApi(flagsOn: string[], write: (r: Req) => { status: number; body: unknown }) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    if (r.path.includes('/api-flags/')) { const w = write(r); return reply(w.status, w.body); }
    if (r.path.endsWith('/api-flags')) return reply(200, { tenantId: 'ten-1', flags: [{ module: 'diagnostics', enabled: false, explicit: false }, { module: 'revenue_cycle', enabled: true, explicit: true }] });
    if (r.path.startsWith(`${CP}/tenants`)) return reply(200, { items: [{ tenantId: 'ten-1', displayName: 'Synthetic Tenant', demo: false, facilityIds: [] }], nextCursor: null });
    if (r.path.startsWith(`${CP}/metrics`)) return reply(200, { totalHospitals: 1, activeHospitals: 1, trialHospitals: 0, pastDueHospitals: 0, totalBeds: 0, totalMrrXaf: 0 });
    if (r.path.startsWith(`${CP}/plans`)) return reply(200, []);
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const view = () => render(<SaasPlatformAdmin language="en" onSelectTab={() => {}} onDataMutated={() => {}} />);
const writes = (reqs: Req[]) => reqs.filter((r) => r.method === 'PUT' || r.method === 'DELETE');

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('TenantFlagsPanel', () => {
  it('(a) control plane OFF: no panel, no tenant-flag call', async () => {
    const reqs = installApi([], () => ({ status: 500, body: {} }));
    view();
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(screen.queryByTestId('tenant-flags-panel')).toBeNull();
    expect(reqs.filter((r) => r.path.includes('/api-flags/') || r.path.endsWith(`${CP}/tenants/ten-1/api-flags`))).toHaveLength(0);
  });

  it('(b) ON: confirmation required, PUT with Idempotency-Key, audited result shown', async () => {
    const reqs = installApi(['platform_admin'], (r) => ({ status: 200, body: { tenantId: 'ten-1', flag: { module: 'diagnostics', enabled: r.body.enabled, explicit: true }, previous: { module: 'diagnostics', enabled: false, explicit: false }, replayed: false } }));
    view();
    fireEvent.click(await screen.findByRole('tab', { name: 'Features' }));
    fireEvent.click(await screen.findByLabelText('Turn on api.diagnostics'));
    expect(writes(reqs)).toHaveLength(0);
    fireEvent.click(screen.getByText('Confirm change'));
    expect(await screen.findByText(/Recorded in the platform audit trail: api.diagnostics OFF \(default\) → ON for ten-1/)).toBeInTheDocument();
    const put = writes(reqs)[0];
    expect(put.method).toBe('PUT');
    expect(put.path).toBe(`${CP}/tenants/ten-1/api-flags/diagnostics`);
    expect(put.body).toEqual({ enabled: true });
    expect(put.headers['Idempotency-Key']).toMatch(/\S{8,}/);
  });

  it('(c) ON: 403 refusal visible; retrying the same confirmation reuses the key; clear uses DELETE', async () => {
    const reqs = installApi(['platform_admin'], () => ({ status: 403, body: { title: 'Forbidden', status: 403, detail: 'not a platform admin' } }));
    view();
    fireEvent.click(await screen.findByRole('tab', { name: 'Features' }));
    fireEvent.click(await screen.findByLabelText('Clear api.revenue_cycle'));
    fireEvent.click(screen.getByText('Confirm change'));
    expect(await screen.findByText(/Flag not changed: refused \(403\)/)).toBeInTheDocument();
    fireEvent.click(screen.getByText('Confirm change'));
    await waitFor(() => expect(writes(reqs)).toHaveLength(2));
    expect(writes(reqs)[0].method).toBe('DELETE');
    expect(writes(reqs)[0].headers['Idempotency-Key']).toBe(writes(reqs)[1].headers['Idempotency-Key']);
  });
});
