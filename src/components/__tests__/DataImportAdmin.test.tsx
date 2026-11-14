/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataImportAdmin (D195-D197): flag OFF notice; dry run mandatory (and invalidated by any change); rejections shown with reasons;
 * real run reuses one Idempotency-Key on retry; write error visible.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { DataImportAdmin } from '../DataImportAdmin.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
function installApi(flagsOn: string[], handler: (r: Req) => { status: number; body: unknown } | undefined) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    const h = handler(r);
    return h ? reply(h.status, h.body) : reply(404, { title: 'Not Found', status: 404 });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const PATH = '/api/v1/patient-access/migrations';
const report = (dryRun: boolean) => ({
  runId: dryRun ? 'dry-1' : 'real-1', dryRun, facilityId: 'fac-1', reconciled: true,
  entities: [{ entity: 'patients', source: 3, imported: 2, skippedExisting: 0, rejected: 1, rejections: [{ id: 'p-bad', reason: 'missing date of birth' }],
    sourceChecksum: 'abcdef1234567890', targetChecksum: 'abcdef1234567890', checksumMatch: true }],
});
const fill = (data = '{"patients":[]}') => {
  fireEvent.change(screen.getByLabelText('Facility ID'), { target: { value: 'fac-1' } });
  fireEvent.change(screen.getByLabelText('Export JSON'), { target: { value: data } });
};
const ready = () => waitFor(() => expect(screen.getByTestId('flag-states')).toHaveTextContent('api.patient_access: ON'));

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('DataImportAdmin', () => {
  it('flag OFF: notice shown, both buttons disabled, nothing posted', async () => {
    const reqs = installApi([], () => undefined);
    render(<DataImportAdmin />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(await screen.findByText(/api.patient_access is OFF/)).toBeInTheDocument();
    expect(screen.getByText('Dry run')).toBeDisabled();
    expect(screen.getByText('Import for real')).toBeDisabled();
    expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(0);
  });

  it('dry run is required before the real run, and any change invalidates it; rejections are listed with reasons', async () => {
    const reqs = installApi(['patient_access'], (r) => (r.path === PATH ? { status: 200, body: report(r.body.dryRun) } : undefined));
    render(<DataImportAdmin />);
    await ready();
    fill();
    expect(screen.getByText('Import for real')).toBeDisabled();
    fireEvent.click(screen.getByText('Dry run'));
    expect(await screen.findByText(/missing date of birth/)).toBeInTheDocument();
    expect(screen.getByText(/1 rejected patients/)).toBeInTheDocument();
    expect(reqs.find((r) => r.method === 'POST')!.body).toMatchObject({ dryRun: true, facilityId: 'fac-1', data: { patients: [] } });
    await waitFor(() => expect(screen.getByText('Import for real')).toBeEnabled());
    fireEvent.change(screen.getByLabelText('Export JSON'), { target: { value: '{"patients":[{}]}' } });
    expect(screen.getByText('Import for real')).toBeDisabled();
  });

  it('real-run error is visible; retry reuses the same Idempotency-Key', async () => {
    let realCalls = 0;
    const reqs = installApi(['patient_access'], (r) => {
      if (r.path !== PATH) return undefined;
      if (r.body.dryRun) return { status: 200, body: report(true) };
      realCalls++;
      return realCalls === 1 ? { status: 503, body: { title: 'ERR', status: 503, detail: 'database unavailable' } } : { status: 200, body: report(false) };
    });
    render(<DataImportAdmin />);
    await ready();
    fill();
    fireEvent.click(screen.getByText('Dry run'));
    await waitFor(() => expect(screen.getByText('Import for real')).toBeEnabled());
    fireEvent.click(screen.getByText('Import for real'));
    expect(await screen.findByText(/Import failed/)).toBeInTheDocument();
    fireEvent.click(screen.getByText('Import for real'));
    expect(await screen.findByText(/REAL RUN/)).toBeInTheDocument();
    const reals = reqs.filter((r) => r.method === 'POST' && r.body.dryRun === false);
    expect(reals).toHaveLength(2);
    expect(reals[0].headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(reals[0].headers['Idempotency-Key']).toBe(reals[1].headers['Idempotency-Key']);
  });
});
