import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { BillingTermsPanel, SubscriptionPaymentsPanel } from '../BillingAdminPanel.tsx';
import { installApi, noModuleRequests, reset, type Req } from './platformWiringHarness';

afterEach(reset);
const CP = '/api/v1/platform/control-plane/tenants/t1';
const terms = { tenantId: 't1', contractReference: 'C-1', graceDays: 14, afterGraceAction: 'notify_only', version: 7, state: 'CURRENT', unconfigured: false };
const tenants = [{ id: 't1', name: 'Synthetic Clinic' }];

describe('BillingTermsPanel', () => {
  it('OFF: nothing, zero requests', async () => {
    const reqs = installApi([], () => undefined);
    render(<BillingTermsPanel tenants={tenants} />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(screen.queryByTestId('billing-terms-panel')).toBeNull();
    expect(noModuleRequests(reqs)).toHaveLength(0);
  });
  it('ON: loads terms and saves with If-Match and a reason', async () => {
    const reqs = installApi(['platform_admin'], (r: Req) => r.path === `${CP}/billing-terms` ? { status: 200, body: terms } : undefined);
    render(<BillingTermsPanel tenants={tenants} />);
    await screen.findByDisplayValue('C-1');
    fireEvent.click(screen.getByText('Save terms'));
    expect(await screen.findByText('A reason is required.')).toBeTruthy();
    fireEvent.change(screen.getByLabelText('Reason (required, audited)'), { target: { value: 'contract amended' } });
    fireEvent.click(screen.getByText('Save terms'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'PUT')).toBe(true));
    const put = reqs.find((r) => r.method === 'PUT')!;
    expect(put.path).toBe(`${CP}/billing-terms`);
    expect(put.headers['If-Match']).toBe('7');
    expect(put.body).toMatchObject({ contractReference: 'C-1', graceDays: 14, reason: 'contract amended' });
  });
  it('ON: a 412 is shown as a precondition message', async () => {
    installApi(['platform_admin'], (r) => r.path.endsWith('/billing-terms') ? (r.method === 'PUT' ? { status: 412, body: { status: 412, title: 'Precondition Failed' } } : { status: 200, body: terms }) : undefined);
    render(<BillingTermsPanel tenants={tenants} />);
    await screen.findByDisplayValue('C-1');
    fireEvent.change(screen.getByLabelText('Reason (required, audited)'), { target: { value: 'x reason' } });
    fireEvent.click(screen.getByText('Save terms'));
    expect(await screen.findByText(/precondition failed/)).toBeTruthy();
  });
});

describe('SubscriptionPaymentsPanel', () => {
  it('OFF: nothing, zero requests', async () => {
    const reqs = installApi([], () => undefined);
    render(<SubscriptionPaymentsPanel tenants={tenants} />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(screen.queryByTestId('subscription-payments-panel')).toBeNull();
    expect(noModuleRequests(reqs)).toHaveLength(0);
  });
  it('ON: lists and records a payment with an Idempotency-Key (FR labels)', async () => {
    const reqs = installApi(['platform_admin'], (r) => {
      if (r.method === 'POST') return { status: 201, body: {} };
      if (r.path.startsWith(`${CP}/subscription-payments`)) return { status: 200, body: [{ id: 1, tenantId: 't1', hospitalName: 'Synthetic Clinic', planName: 'Basic', amount: 100, currency: 'XAF', provider: 'manual', idempotencyKey: 'k', recordedAt: '2030-01-01T00:00:00Z', recordedBy: 'op' }] };
      return undefined;
    });
    render(<SubscriptionPaymentsPanel tenants={tenants} language="fr" />);
    expect(await screen.findByText('Basic')).toBeTruthy();
    fireEvent.change(screen.getByLabelText('Nom de la formule'), { target: { value: 'Basic' } });
    fireEvent.change(screen.getByLabelText('Montant (unités entières)'), { target: { value: '100' } });
    fireEvent.change(screen.getByLabelText('Devise'), { target: { value: 'XAF' } });
    fireEvent.change(screen.getByLabelText('Prestataire'), { target: { value: 'manual' } });
    fireEvent.click(screen.getByText('Enregistrer le paiement'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST')).toBe(true));
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.path).toBe(`${CP}/subscription-payments`);
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toEqual({ planName: 'Basic', amount: 100, currency: 'XAF', provider: 'manual' });
  });
});
