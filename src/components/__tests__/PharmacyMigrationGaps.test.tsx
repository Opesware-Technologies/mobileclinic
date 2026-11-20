/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Migration gaps of the pharmacy/research engine (owner decisions 2026-11-18): identified mode uses the IdP MFA (no Node step-up call),
 * "all facilities" asks for one facility before a Java call, and the server pharmacy-export panel uses the typed client.
 */
import React from 'react';
import { describe, it, expect, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor, within, cleanup } from '@testing-library/react';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { PharmacyDataEngineView } from '../PharmacyDataEngineView.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
const R = '/api/v1/research-ctms';
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }

function installApi(flagsOn: string[], handler: (r: Req) => { status: number; body: unknown } | undefined) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body, headers: { get: () => 'application/json' } }) as unknown as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    const h = handler(r);
    return h ? reply(h.status, h.body) : reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}

const FID = 'fac-synth-1';
const me = (mfaVerified: boolean) => ({ tenantId: 'synth', actorId: 'uid-a', roles: ['admin'], facilityIds: ['*', FID], mfaVerified, permissions: [] });
const withMe = (h: (r: Req) => { status: number; body: unknown } | undefined) => (r: Req) => (r.path.endsWith('/identity/me') ? { status: 200, body: me(true) } : h(r));

afterEach(() => { cleanup(); configureApiRuntime(null); vi.restoreAllMocks(); });

describe('identified-PHI mode relies on the identity provider MFA', () => {
  it('without MFA on the sign-in: asks to sign in again with two-factor; no OTP box, no Node step-up call', async () => {
    const globalFetch = vi.spyOn(globalThis, 'fetch').mockImplementation((async () => ({ ok: false, status: 500, json: async () => ({}) })) as unknown as typeof fetch);
    const reqs = installApi(['research_ctms'], (r) => (r.path.endsWith('/identity/me') ? { status: 200, body: me(false) } : undefined));
    offlineDb.login('superadmin@opeshealth.com', 'superadmin123');
    render(<PharmacyDataEngineView language="en" />);
    fireEvent.click(screen.getByTestId('mode-identified-btn'));
    const modal = await screen.findByTestId('stepup-mfa-modal');
    expect(within(modal).getByTestId('stepup-mfa-signin-again')).toHaveTextContent(/two-factor/);
    expect(within(modal).queryByTestId('stepup-mfa-input')).toBeNull();
    expect(within(modal).queryByTestId('submit-stepup-mfa-btn')).toBeNull();
    expect(reqs.some((r) => r.path.endsWith('/identity/me'))).toBe(true);
    expect(reqs.some((r) => r.path.includes('step-up'))).toBe(false);
    expect(globalFetch.mock.calls.some((c: unknown[]) => String(c[0]).includes('/api/auth/step-up'))).toBe(false);
    expect(screen.queryByTestId('stepup-mfa-verified-badge')).toBeNull();
  });

  it('with MFA on the sign-in (amr otp/mfa): identified mode opens without any code', async () => {
    installApi(['research_ctms'], (r) => (r.path.endsWith('/identity/me') ? { status: 200, body: me(true) } : undefined));
    offlineDb.login('superadmin@opeshealth.com', 'superadmin123');
    render(<PharmacyDataEngineView language="fr" />);
    fireEvent.click(screen.getByTestId('mode-identified-btn'));
    expect(await screen.findByTestId('stepup-mfa-verified-badge')).toBeInTheDocument();
    expect(screen.queryByTestId('stepup-mfa-modal')).toBeNull();
  });
});

describe('"all facilities" asks for one facility before a Java call', () => {
  it('privacy audit with scope "all" opens the picker (EN), then sends the chosen facility', async () => {
    const reqs = installApi(['research_ctms'], withMe((r) =>
      r.path === `${R}/pharmacy-exports/privacy-audit` ? { status: 200, body: { auditId: 'A1' } } : undefined));
    offlineDb.login('superadmin@opeshealth.com', 'superadmin123');
    render(<PharmacyDataEngineView language="en" />);
    fireEvent.click(screen.getByRole('tab', { name: 'Exports' }));
    await waitFor(() => expect(screen.getByTestId('pharmacy-exports-server-panel')).toBeInTheDocument());
    fireEvent.click(screen.getByTestId('privacy-audit-btn'));
    const picker = await screen.findByTestId('facility-pick-modal');
    expect(within(picker).getByText('Pick one facility')).toBeInTheDocument();
    expect(reqs.some((r) => r.path === `${R}/pharmacy-exports/privacy-audit`)).toBe(false);   // nothing sent before the pick
    const fid = FID;
    await within(picker).findByRole('option', { name: FID });
    fireEvent.change(within(picker).getByTestId('facility-pick-select'), { target: { value: fid } });
    fireEvent.click(within(picker).getByTestId('facility-pick-continue'));
    await waitFor(() => expect(reqs.find((r) => r.path === `${R}/pharmacy-exports/privacy-audit`)?.body.facilityIds).toEqual([fid]));
  });

  it('the picker is in French for a French user', async () => {
    installApi(['research_ctms'], withMe(() => undefined));
    offlineDb.login('superadmin@opeshealth.com', 'superadmin123');
    render(<PharmacyDataEngineView language="fr" />);
    fireEvent.click(screen.getByRole('tab', { name: 'Exports' }));
    await waitFor(() => expect(screen.getByTestId('pharmacy-exports-server-panel')).toBeInTheDocument());
    fireEvent.click(screen.getByTestId('privacy-audit-btn'));
    expect(await screen.findByText('Choisissez un établissement')).toBeInTheDocument();
  });

  it('flag OFF: no picker, offline behaviour unchanged', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation((async () => ({ ok: false, status: 500, json: async () => ({}) })) as unknown as typeof fetch);
    offlineDb.login('superadmin@opeshealth.com', 'superadmin123');
    render(<PharmacyDataEngineView language="en" />);
    fireEvent.click(screen.getByRole('tab', { name: 'Exports' }));
    fireEvent.click(screen.getByTestId('privacy-audit-btn'));
    expect(screen.queryByTestId('facility-pick-modal')).toBeNull();
    expect(screen.queryByTestId('pharmacy-exports-server-panel')).toBeNull();
  });
});

describe('server pharmacy export panel (api.research_ctms ON)', () => {
  it('loads the aggregate preview through the typed client and shows suppressed cells as suppressed', async () => {
    const reqs = installApi(['research_ctms'], withMe((r) =>
      r.path.startsWith(`${R}/pharmacy-exports/preview`)
        ? { status: 200, body: { recordCount: 12, kThreshold: 5, byDrugCategory: { antibiotic: 12 }, byAgeBand: { '30-34': 9, '90+': -1 }, byGender: { female: 12 } } }
        : undefined));
    offlineDb.login('superadmin@opeshealth.com', 'superadmin123');
    render(<PharmacyDataEngineView language="en" />);
    fireEvent.click(screen.getByRole('tab', { name: 'Exports' }));
    const panel = await screen.findByTestId('pharmacy-exports-server-panel');
    fireEvent.click(within(panel).getByTestId('pharmacy-server-preview'));
    expect(await within(panel).findByRole('alert')).toHaveTextContent(/Pick one facility/);
    const fid = FID;
    await within(panel).findByRole('option', { name: FID });
    fireEvent.change(within(panel).getByTestId('pharmacy-server-facility'), { target: { value: fid } });
    fireEvent.click(within(panel).getByTestId('pharmacy-server-preview'));
    const result = await within(panel).findByTestId('pharmacy-server-preview-result');
    expect(result).toHaveTextContent('90+: suppressed (<5)');
    expect(reqs.find((r) => r.path.startsWith(`${R}/pharmacy-exports/preview`))?.path).toContain(`facilityIds=${encodeURIComponent(fid)}`);
  });

  it('creates a dataset record (Idempotency-Key, user-entered k) and lists the records', async () => {
    const job = { id: 'PHX-JOB-1', status: 'completed', exportCategory: 'drug_betterment_pharmacology', recordCount: 6 };
    const reqs = installApi(['research_ctms'], withMe((r) =>
      r.method === 'POST' && r.path === `${R}/pharmacy-exports` ? { status: 201, body: job }
        : r.path.startsWith(`${R}/pharmacy-exports?`) ? { status: 200, body: { items: [job], nextCursor: null } } : undefined));
    offlineDb.login('superadmin@opeshealth.com', 'superadmin123');
    render(<PharmacyDataEngineView language="en" />);
    fireEvent.click(screen.getByRole('tab', { name: 'Exports' }));
    const panel = await screen.findByTestId('pharmacy-exports-server-panel');
    await within(panel).findByRole('option', { name: FID });
    fireEvent.change(within(panel).getByTestId('pharmacy-server-facility'), { target: { value: FID } });
    fireEvent.change(within(panel).getByTestId('pharmacy-server-k'), { target: { value: '7' } });
    fireEvent.click(within(panel).getByTestId('pharmacy-server-create'));
    expect(await within(panel).findByTestId('pharmacy-server-jobs')).toHaveTextContent('PHX-JOB-1');
    const post = reqs.find((r) => r.method === 'POST' && r.path === `${R}/pharmacy-exports`)!;
    expect(post.headers['Idempotency-Key']).toBeTruthy();
    expect(post.body.kAnonymityThreshold).toBe(7);
  });
});
