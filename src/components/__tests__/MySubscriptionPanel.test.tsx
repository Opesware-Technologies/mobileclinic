import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { MySubscriptionPanel } from '../MySubscriptionPanel.tsx';
import { installApi, noModuleRequests, reset } from './platformWiringHarness';

afterEach(reset);
const responder = (r: { path: string }) => {
  if (r.path === '/api/v1/platform/my-subscription') return { status: 200, body: { planId: 'p1', planName: 'Synthetic Plan', status: 'trial', billingCycle: 'monthly', monthlyFeeXaf: null, currency: 'XAF', entitlements: { maxBeds: 10, maxActiveStaffUsers: null, maxFacilities: 1, apiModules: ['patient_access'] }, unconfigured: ['monthlyFeeXaf'] } };
  if (r.path === '/api/v1/platform/billing-standing') return { status: 200, body: { state: 'GRACE', graceEndsAt: '2030-01-01T00:00:00Z', restrictsWrites: false } };
  return undefined;
};

describe('MySubscriptionPanel', () => {
  it('OFF: renders nothing and makes zero module requests', async () => {
    const reqs = installApi([], responder);
    render(<MySubscriptionPanel />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(screen.queryByTestId('my-subscription-panel')).toBeNull();
    expect(noModuleRequests(reqs)).toHaveLength(0);
  });
  it('ON: reads my-subscription and billing-standing (FR labels)', async () => {
    const reqs = installApi(['platform_subscription'], responder);
    render(<MySubscriptionPanel language="fr" />);
    expect(await screen.findByText('Synthetic Plan')).toBeTruthy();
    expect(screen.getByText('Mon abonnement')).toBeTruthy();
    expect(await screen.findByText(/DÉLAI DE GRÂCE/)).toBeTruthy();
    const paths = noModuleRequests(reqs).map((r) => `${r.method} ${r.path}`);
    expect(paths).toContain('GET /api/v1/platform/my-subscription');
    expect(paths).toContain('GET /api/v1/platform/billing-standing');
  });
  it('ON: a refusal is shown as an alert', async () => {
    installApi(['platform_subscription'], (r) => r.path.includes('my-subscription') ? { status: 403, body: { status: 403, detail: 'admin role required' } } : { status: 200, body: { state: 'CURRENT', restrictsWrites: false } });
    render(<MySubscriptionPanel />);
    expect(await screen.findByText(/admin role required/)).toBeTruthy();
    expect(screen.getAllByRole('alert').length).toBeGreaterThan(0);
  });
});
