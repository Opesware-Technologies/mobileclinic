/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * FacilityManagementHub RBAC tab -> role catalogue API (D190, switched with api.workforce):
 * (a) OFF => offline toggle; (b) ON => explicit allowed value PUT + history shown; (c) escalation refusal visible, no offline fallback.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { FacilityManagementHub } from '../FacilityManagementHub.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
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
const ROLES = '/api/v1/platform/roles';
const role = { roleKey: 'nurse', name: 'Server Nurse Role', badge: 'N', description: 'srv', permissions: [{ code: 'view_billing', label: 'View Billing', allowed: false }] };
const event = { eventId: 'e1', roleKey: 'nurse', permissionCode: 'view_billing', allowed: true, actorId: 'admin-1', occurredAt: '2026-11-14T10:00:00Z' };
const roleHandler = (put: { status: number; body: unknown }) => (r: Req) => {
  if (r.method === 'PUT') return put;
  if (r.path.startsWith(`${ROLES}/permission-history`)) return { status: 200, body: { items: [event] } };
  if (r.path === ROLES) return { status: 200, body: { items: [role] } };
};

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('FacilityManagementHub RBAC -> role catalogue', () => {
  it('(a) OFF: offline toggle, no roles request', async () => {
    const reqs = installApi([], () => undefined);
    const spy = vi.spyOn(offlineDb, 'toggleRbacPermission');
    render(<FacilityManagementHub language="en" initialTab="rbac" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    fireEvent.click(screen.getAllByTitle(/^Toggle /)[0]);
    expect(spy).toHaveBeenCalledTimes(1);
    expect(reqs.filter((r) => r.path.startsWith(ROLES))).toHaveLength(0);
  });

  it('(b) ON: server roles, explicit allowed=true PUT, history shown', async () => {
    const reqs = installApi(['workforce'], roleHandler({ status: 200, body: { ...role, permissions: [{ ...role.permissions[0], allowed: true }] } }));
    const spy = vi.spyOn(offlineDb, 'toggleRbacPermission');
    render(<FacilityManagementHub language="en" initialTab="rbac" />);
    expect(await screen.findByText('Server Nurse Role')).toBeInTheDocument();
    expect(await screen.findByTestId('rbac-history')).toHaveTextContent('admin-1');
    fireEvent.click(screen.getByTitle('Toggle View Billing for Server Nurse Role'));
    await waitFor(() => expect(reqs.filter((r) => r.method === 'PUT')).toHaveLength(1));
    const put = reqs.find((r) => r.method === 'PUT')!;
    expect(put.path).toBe(`${ROLES}/nurse/permissions/view_billing`);
    expect(put.body).toEqual({ allowed: true });
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) ON: escalation refusal is shown, nothing written offline', async () => {
    installApi(['workforce'], roleHandler({ status: 403, body: { title: 'Forbidden', status: 403, detail: 'cannot grant a permission you do not hold' } }));
    const spy = vi.spyOn(offlineDb, 'toggleRbacPermission');
    render(<FacilityManagementHub language="en" initialTab="rbac" />);
    fireEvent.click(await screen.findByTitle('Toggle View Billing for Server Nurse Role'));
    expect(await screen.findByText(/Permission not changed/)).toBeInTheDocument();
    expect(spy).not.toHaveBeenCalled();
  });
});
