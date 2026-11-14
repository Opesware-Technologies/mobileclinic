/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Duplicates panel (api.patient_access, D220-D221): (a) OFF => nothing rendered, no request; (b) ON => merge request with
 * Idempotency-Key, approval recorded with the explicit "not merged" notice; (c) server refusal (separation of duties) visible.
 */
import React from 'react';
import { describe, it, expect, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { PatientDuplicatesPanel } from '../PatientDuplicatesPanel.tsx';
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
    return h ? reply(h.status, h.body) : reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const PA = '/api/v1/patient-access';
const a = { patientId: 'p1', clinicNumber: 'MC-1', fullName: 'Synthetic Ada' };
const b = { patientId: 'p2', clinicNumber: 'MC-2', fullName: 'Synthetic Ada B' };
const pending = { id: 'mr1', a, b, matchedFields: ['phone'], reason: 'same phone', requestedBy: 'u1', requestedAt: 'x', status: 'pending_review' };
const handler = (decision: { status: number; body: unknown }) => (r: Req) => {
  if (r.method === 'POST' && r.path.endsWith('/decision')) return decision;
  if (r.method === 'POST') return { status: 201, body: pending };
  if (r.path.startsWith(`${PA}/duplicate-candidates`)) return { status: 200, body: { items: [{ a, b, matchedFields: ['phone'] }], nextCursor: null } };
  if (r.path.startsWith(`${PA}/merge-requests`)) return { status: 200, body: { items: [pending], nextCursor: null } };
};

afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('PatientDuplicatesPanel', () => {
  it('(a) OFF: renders nothing, no patient-access request', async () => {
    const reqs = installApi([], () => undefined);
    render(<PatientDuplicatesPanel />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(screen.queryByTestId('duplicates-panel')).toBeNull();
    expect(reqs.filter((r) => r.path.startsWith(PA))).toHaveLength(0);
  });

  it('(b) ON: merge request with Idempotency-Key; approval says nothing was merged', async () => {
    const reqs = installApi(['patient_access'], handler({ status: 200, body: { ...pending, status: 'approved' } }));
    render(<PatientDuplicatesPanel />);
    fireEvent.change(await screen.findByLabelText('Reason MC-1 MC-2'), { target: { value: 'same phone number' } });
    fireEvent.click(screen.getByText('Request merge review'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path === `${PA}/merge-requests`)).toBe(true));
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toEqual({ patientIdA: 'p1', patientIdB: 'p2', reason: 'same phone number' });
    fireEvent.change(screen.getByLabelText('Decision note mr1'), { target: { value: 'verified ID card' } });
    fireEvent.click(screen.getByText('Approve (record only)'));
    expect(await screen.findByText(/Decision recorded\. Approving records the decision only/)).toBeInTheDocument();
    expect(reqs.find((r) => r.path.endsWith('/decision'))!.body).toEqual({ decision: 'approved', note: 'verified ID card' });
  });

  it('(c) ON: separation-of-duties refusal is shown', async () => {
    installApi(['patient_access'], handler({ status: 403, body: { title: 'Forbidden', status: 403, detail: 'the requester cannot decide' } }));
    render(<PatientDuplicatesPanel />);
    fireEvent.change(await screen.findByLabelText('Decision note mr1'), { target: { value: 'ok' } });
    fireEvent.click(screen.getByText('Reject'));
    expect(await screen.findByText(/Decision not recorded/)).toBeInTheDocument();
  });
});
