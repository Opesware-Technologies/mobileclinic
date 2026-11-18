/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * InsuranceVerifier: patient_access ON => per-patient policies, verify and verification log via the typed client; OFF => no policy request.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { InsuranceVerifier } from '../InsuranceVerifier.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
const patient = { id: 'srv-1', clinicNumber: 'MC-0900', fullName: 'Synthetic Patient', age: 30, gender: 'female', phone: '+237600000000', village: 'Testville', registeredAt: '2026-11-01T10:00:00Z', version: 1 };
const policy = { id: 'pol-1', patientId: 'srv-1', provider: 'CNPS', policyNumber: 'SYN-0001', expiryDate: '2027-12-31', coverageLevel: 'Standard', status: 'pending_verification', version: 1 };

function install(flags: string[]) {
  const reqs: { path: string; method: string }[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const path = url.replace(BASE, ''); const method = init.method ?? 'GET';
    reqs.push({ path, method });
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flags.map((m) => [m, true])) });
    if (path.startsWith('/api/v1/patient-access/patients')) return reply(200, { items: [patient], nextCursor: null });
    if (path.includes('/insurance-policies/pol-1/verify')) return reply(200, { id: 'v1', policyId: 'pol-1', timestamp: '2026-11-15T10:00:00Z', status: 'error', message: 'no insurer integration', verifiedBy: 'u', isOfflineOverride: false });
    if (path.includes('/insurance-policies/pol-1/verifications')) return reply(200, { items: [{ id: 'v1', policyId: 'pol-1', timestamp: '2026-11-15T10:00:00Z', status: 'error', message: 'no insurer integration', verifiedBy: 'u', isOfflineOverride: false }], nextCursor: null });
    if (path.includes('/insurance-policies/pol-1')) return reply(200, policy);
    if (path.includes('/insurance-policies')) return reply(200, { items: [policy], nextCursor: null });
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => configureApiRuntime(null));

describe('InsuranceVerifier (api.patient_access)', () => {
  it('OFF: no insurance-policies request', async () => {
    const reqs = install([]);
    render(<InsuranceVerifier />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    await new Promise((r) => setTimeout(r, 20));
    expect(reqs.some((r) => r.path.includes('insurance-policies'))).toBe(false);
  });
  it('ON: lists per patient, verify posts, server error status is shown not invented', async () => {
    const reqs = install(['patient_access', 'revenue_cycle']);
    render(<InsuranceVerifier />);
    await waitFor(() => expect(reqs.some((r) => r.path.includes('insurance-policies?patientId=srv-1'))).toBe(true));
    await waitFor(() => expect(reqs.some((r) => r.path.includes('/pol-1/verifications'))).toBe(true));
    fireEvent.click(await screen.findByRole('button', { name: /verify/i }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path.endsWith('/pol-1/verify'))).toBe(true));
    expect((await screen.findAllByText(/no insurer integration/)).length).toBeGreaterThan(0);
  });
});
