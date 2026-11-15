/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Tenant onboarding wizard (D710-D711), synthetic data only: (a) render (flag OFF notice, flag ON price band + plans, French, labelled controls);
 * (b) behaviour (provision with Idempotency-Key, plan entitlements as flags, first admin, invoice preview, no secret stored);
 * (c) refusal paths (fee outside band blocked before any request, 403/409/422 shown readably).
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { TenantOnboardingWizard } from '../TenantOnboardingWizard.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';
import { installMockApi, page, problem, type Req, type Handler } from './apiMock';

const CP = '/api/v1/platform/control-plane';
const plan = { id: 'district', name: 'District', monthlyFeeXaf: 20000, apiModules: ['patient_access', 'keys'] };
const settings = { settings: { minMonthlyFeeXaf: 5000, maxMonthlyFeeXaf: 55000, quarterlyDiscountPct: 5, annualDiscountPct: 10, trialMonths: 3 } };
const tenant = { tenantId: 'synth-clinic', displayName: 'Synthetic Clinic', demo: false, facilityIds: ['main'], status: 'trial', planId: 'district', monthlyFeeXaf: 20000, billingCycle: 'monthly', activeModules: [] };
const flagList = (on: string[]) => ({ tenantId: 'synth-clinic', flags: ['patient_access', 'keys', 'webhooks'].map((module) => ({ module, enabled: on.includes(module), explicit: on.includes(module) })) });

function routes(over: Record<string, Handler> = {}): Record<string, Handler> {
  return {
    [`GET ${CP}/plans`]: () => ({ status: 200, body: [plan] }),
    [`GET ${CP}/pricing-settings`]: () => ({ status: 200, body: settings }),
    [`POST ${CP}/tenants`]: () => ({ status: 201, body: tenant }),
    [`GET ${CP}/tenants/synth-clinic`]: () => ({ status: 200, body: tenant }),
    [`GET ${CP}/tenants/synth-clinic/api-flags`]: () => ({ status: 200, body: flagList([]) }),
    [`PUT ${CP}/tenants/synth-clinic/api-flags/`]: () => ({ status: 200, body: { tenantId: 'synth-clinic', module: 'x', enabled: true, explicit: true } }),
    [`POST ${CP}/tenants/synth-clinic/first-admin`]: () => ({ status: 201, body: { tenantId: 'synth-clinic', subjectId: 'uid-synth-1', loginRoles: ['admin'], facilityIds: ['main'], status: 'active' } }),
    [`GET ${CP}/tenants/synth-clinic/invoice-preview`]: () => ({ status: 200, body: { tenantId: 'synth-clinic', planId: 'district', invoice: { billingCycle: 'quarterly', periodMonths: 3, monthlyFeeXaf: 20000, grossXaf: 60000, discountPct: 5, discountXaf: 3000, amountDueXaf: 57000, currency: 'XAF' }, trial: { state: 'ACTIVE', daysRemaining: 80 } } }),
    ...over,
  };
}
const fill = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });
async function fillTenant(fee = '') {
  await screen.findByTestId('price-band');
  await screen.findByRole('option', { name: /^District \(/ });
  fill('Tenant ID (lowercase letters, digits, - _)', 'synth-clinic'); fill('Display name', 'Synthetic Clinic'); fill('MINSANTE code', 'SYN-001');
  fill('Region', 'Synthetic Region'); fill('District', 'Synthetic District'); fill('Address', '1 Synthetic Road');
  fill('Administrator name', 'Synthetic Admin'); fill('Administrator email', 'admin@synthetic.invalid');
  fill('Plan', 'district'); fill('Billing cycle', 'monthly'); if (fee) fill('Monthly fee in XAF', fee);
}

beforeEach(() => { window.localStorage.clear(); window.sessionStorage.clear(); });
afterEach(() => configureApiRuntime(null));

describe('TenantOnboardingWizard', () => {
  it('(a) renders: flag OFF explains, flag ON shows the configured band, plans and labelled controls (also in French)', async () => {
    const reqs = installMockApi({}, routes());
    const off = render(<TenantOnboardingWizard />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(screen.getByText(/control plane is OFF/)).toBeInTheDocument();
    expect(reqs.filter((r) => r.path.startsWith(CP))).toHaveLength(0);
    off.unmount();

    installMockApi({ platform_admin: true }, routes());
    const { container, unmount } = render(<TenantOnboardingWizard />);
    expect(await screen.findByTestId('price-band')).toHaveTextContent(/5,000 XAF to 55,000 XAF.*3 months/);
    expect(await screen.findByRole('option', { name: /^District \(/ })).toBeInTheDocument();
    for (const c of Array.from(container.querySelectorAll('input, select'))) expect(c.getAttribute('aria-label') || c.closest('label')).toBeTruthy();
    expect(screen.getByRole('navigation', { name: 'Steps' })).toBeInTheDocument();
    unmount();

    render(<TenantOnboardingWizard language="fr" />);
    expect(await screen.findByText('1. Créer le locataire', { selector: 'button' })).toBeInTheDocument();
    expect(await screen.findByTestId('price-band')).toHaveTextContent('Fourchette de prix autorisée');
  });

  it('(b) behaviour: provision, apply plan flags, first admin, invoice preview; no secret stored', async () => {
    const reqs = installMockApi({ platform_admin: true }, routes());
    render(<TenantOnboardingWizard />);
    await fillTenant('21000');
    fireEvent.click(screen.getByRole('button', { name: 'Provision tenant' }));
    const post = await waitFor(() => { const r = reqs.find((x) => x.method === 'POST' && x.path === `${CP}/tenants`); expect(r).toBeTruthy(); return r as Req; });
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toMatchObject({ tenantId: 'synth-clinic', planId: 'district', status: 'trial', monthlyFeeXaf: 21000, bedCapacity: 0 });

    expect(await screen.findByTestId('entitled')).toHaveTextContent('patient_access, keys');
    fireEvent.click(screen.getByRole('button', { name: 'Apply plan entitlements' }));
    await waitFor(() => expect(reqs.filter((r) => r.method === 'PUT' && r.path.includes('/api-flags/')).map((r) => r.path.split('/').pop()).sort()).toEqual(['keys', 'patient_access']));
    for (const r of reqs.filter((x) => x.method === 'PUT')) { expect(r.body).toEqual({ enabled: true }); expect(r.headers['Idempotency-Key']).toBeTruthy(); }

    fireEvent.click(screen.getByRole('button', { name: 'Next' }));
    fill('Identity provider subject (uid)', 'uid-synth-1'); fill('Reason (recorded in the audit trail)', 'synthetic onboarding');
    fireEvent.click(screen.getByRole('button', { name: 'Create first administrator' }));
    expect(await screen.findByTestId('first-admin-done')).toHaveTextContent('uid-synth-1 (admin)');
    const adminReq = reqs.find((r) => r.path === `${CP}/tenants/synth-clinic/first-admin`) as Req;
    expect(adminReq.body).toEqual({ subjectId: 'uid-synth-1', displayName: null, reason: 'synthetic onboarding', facilityIds: ['main'] });
    expect(JSON.stringify(adminReq.body)).not.toMatch(/password|token/i);

    fireEvent.click(screen.getByRole('button', { name: 'Next' }));
    fill('Invoice cycle', 'quarterly');
    fireEvent.click(screen.getByRole('button', { name: 'Show invoice preview' }));
    expect(await screen.findByTestId('invoice')).toHaveTextContent('57,000 XAF');
    expect(reqs.find((r) => r.path.includes('/invoice-preview'))?.url).toContain('cycle=quarterly');
    expect(JSON.stringify({ ...window.localStorage }) + JSON.stringify({ ...window.sessionStorage })).not.toContain('tok');
  });

  it('(c) refusals: fee outside the band is blocked before any request; 403 is shown with the role hint and server detail', async () => {
    const reqs = installMockApi({ platform_admin: true }, routes({ [`POST ${CP}/tenants`]: () => problem(403, 'platform_admin role required') }));
    render(<TenantOnboardingWizard />);
    await fillTenant('999999');
    fireEvent.click(screen.getByRole('button', { name: 'Provision tenant' }));
    expect(await screen.findByText('The monthly fee is outside the allowed band.')).toBeInTheDocument();
    expect(reqs.some((r) => r.method === 'POST')).toBe(false);

    fill('Monthly fee in XAF', '21000');
    fireEvent.click(screen.getByRole('button', { name: 'Provision tenant' }));
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(/Tenant not provisioned.*role does not allow this action.*platform_admin role required.*HTTP 403/));
  });

  it('(c2) 422 on provision and 409 on first admin are shown with the server detail', async () => {
    installMockApi({ platform_admin: true }, routes({
      [`POST ${CP}/tenants`]: () => problem(422, 'minsante code already used'),
    }));
    render(<TenantOnboardingWizard />);
    await fillTenant('21000');
    fireEvent.click(screen.getByRole('button', { name: 'Provision tenant' }));
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(/Tenant not provisioned.*refused the data.*minsante code already used.*HTTP 422/));

    installMockApi({ platform_admin: true }, routes({ [`POST ${CP}/tenants/synth-clinic/first-admin`]: () => problem(409, 'tenant already has an active admin') }));
    fill('Existing tenant ID', 'synth-clinic');
    fireEvent.submit(screen.getByLabelText('Existing tenant ID').closest('form') as HTMLFormElement);
    await screen.findByRole('navigation', { name: 'Steps' });
    fireEvent.click(await screen.findByRole('button', { name: 'Next' }));
    fill('Identity provider subject (uid)', 'uid-synth-1'); fill('Reason (recorded in the audit trail)', 'synthetic');
    fireEvent.click(screen.getByRole('button', { name: 'Create first administrator' }));
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(/First administrator not created.*Conflict.*already has an active admin.*HTTP 409/));
    expect(screen.queryByTestId('first-admin-done')).toBeNull();
  });
});
