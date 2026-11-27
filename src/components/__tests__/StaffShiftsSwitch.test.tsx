/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Staff shifts (api.workforce): OFF => offline createShift, no workforce call; ON => staff picked from the server list (real userId),
 * typed POST with Idempotency-Key; write error visible, no offline fallback. Synthetic data only.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
// Roster editing is admin/HR only on the server; the screen reads the signed-in roles.
const authRoles = vi.hoisted(() => ({ roles: ['hr_payroll'] as string[] }));
vi.mock('../../context/AuthContext.tsx', () => ({ useAuth: () => ({ currentUser: { id: 'u', fullName: 'Synthetic HR', role: authRoles.roles[0] }, roles: authRoles.roles }) }));
import { ResourcePlanner } from '../ResourcePlanner.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
const W = '/api/v1/workforce';
const staff = { id: 'emp-1', employeeNumber: 'EMP-2026-001', fullName: 'Synthetic Nurse', role: 'Triage Nurse', status: 'active', version: 1, annualLeaveDaysRemaining: 10 };
const shift = { id: 'sh-1', userId: 'emp-1', userName: 'Synthetic Nurse', startTime: '2026-11-15T08:00:00Z', endTime: '2026-11-15T16:00:00Z', role: 'Triage Nurse', assignedArea: 'OPD', status: 'scheduled', version: 1 };
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
function installApi(flagOn: boolean, writeStatus = 201) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: { workforce: flagOn } });
    if (r.path.startsWith(`${W}/staff-employees`)) return reply(200, { items: [staff], nextCursor: null });
    if (r.path.startsWith(`${W}/staff-shifts`)) {
      if (r.method === 'POST') return writeStatus < 300 ? reply(201, shift) : reply(writeStatus, { title: 'ERR', status: writeStatus, detail: 'shift refused' });
      return reply(200, { items: [shift], nextCursor: null });
    }
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); authRoles.roles = ['hr_payroll']; });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });
const open = async (reqs: Req[]) => {
  await waitFor(() => expect(reqs.some((r) => r.path.startsWith('/api/v1/platform'))).toBe(true));
  fireEvent.click(screen.getByText('Schedule Staff Shift'));
};

describe('Staff shifts switch', () => {
  it('flag OFF: offline createShift, no workforce call', async () => {
    const reqs = installApi(false);
    const spy = vi.spyOn(offlineDb, 'createShift');
    render(<ResourcePlanner />);
    await open(reqs);
    fireEvent.change(screen.getByPlaceholderText('Full name'), { target: { value: 'Synthetic Staff' } });
    fireEvent.click(screen.getByRole('button', { name: /Publish Shift to Roster/i }));
    expect(spy).toHaveBeenCalledTimes(1);
    expect(reqs.some((r) => r.path.startsWith(W))).toBe(false);
  });

  it('flag ON: staff from server list, POST carries the real userId and an Idempotency-Key', async () => {
    const reqs = installApi(true);
    const spy = vi.spyOn(offlineDb, 'createShift');
    render(<ResourcePlanner />);
    await new Promise((r) => setTimeout(r, 30));
    await open(reqs);
    fireEvent.change(await screen.findByLabelText('Staff member'), { target: { value: 'emp-1' } });
    fireEvent.click(screen.getByRole('button', { name: /Publish Shift to Roster/i }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path === `${W}/staff-shifts`)).toBe(true));
    const p = reqs.find((r) => r.method === 'POST')!;
    expect(p.body.userId).toBe('emp-1');
    expect(p.body.userName).toBe('Synthetic Nurse');
    expect(p.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(spy).not.toHaveBeenCalled();
  });

  it('flag ON + write error: visible, no offline fallback (FR)', async () => {
    const reqs = installApi(true, 500);
    const spy = vi.spyOn(offlineDb, 'createShift');
    render(<ResourcePlanner language="fr" />);
    await new Promise((r) => setTimeout(r, 30));
    await open(reqs);
    fireEvent.change(await screen.findByLabelText('Personnel'), { target: { value: 'emp-1' } });
    fireEvent.click(screen.getByRole('button', { name: /Publish Shift to Roster/i }));
    expect(await screen.findByText(/Garde non enregistrée/)).toBeInTheDocument();
    expect(spy).not.toHaveBeenCalled();
  });

  it('clinician: roster is read-only, no staff-employees request (the server refuses it)', async () => {
    authRoles.roles = ['clinician'];
    const reqs = installApi(true);
    render(<ResourcePlanner />);
    await new Promise((r) => setTimeout(r, 30));
    expect(screen.queryByText('Schedule Staff Shift')).toBeNull();
    expect(reqs.some((r) => r.path.startsWith(`${W}/staff-employees`))).toBe(false);
  });
});
