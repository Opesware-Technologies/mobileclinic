/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * D618: platform pricing screen. Plan fees and settings go through the control-plane client; other charges are browser-local until an endpoint exists.
 * Every number is made up by the test.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { PlatformPricing } from '../PlatformPricing.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';
import { installMockApi } from './apiMock';

const CP = '/api/v1/platform/control-plane';
const plans = [{ id: 'p1', name: 'plan-a', monthlyFeeXaf: null }, { id: 'p2', name: 'plan-b', monthlyFeeXaf: 4321 }];
const settings = { settings: { minMonthlyFeeXaf: 1, maxMonthlyFeeXaf: 99, quarterlyDiscountPct: 0, annualDiscountPct: 0, trialMonths: 3 } };

describe('PlatformPricing', () => {
  beforeEach(() => window.localStorage.clear());
  afterEach(() => configureApiRuntime(null));

  it('shows plans exactly as configured (unset stays unset) and saves a plan fee through the API', async () => {
    const reqs = installMockApi({ platform_admin: true }, {
      [`GET ${CP}/plans`]: () => ({ status: 200, body: plans }),
      [`GET ${CP}/pricing-settings`]: () => ({ status: 200, body: settings }),
      [`GET ${CP}/price-catalogue`]: () => ({ status: 200, body: { items: [] } }),
      [`PUT ${CP}/plans/p1/price`]: () => ({ status: 200, body: { ...plans[0], monthlyFeeXaf: 77 } }),
    });
    render(<PlatformPricing role="saas_admin" />);
    await screen.findByText('plan-a');
    expect(screen.getByText('(Not configured)')).toBeInTheDocument();
    expect(screen.getByLabelText('Monthly fee (XAF) plan-b')).toHaveValue('4321');
    fireEvent.change(screen.getByLabelText('Monthly fee (XAF) plan-a'), { target: { value: '7.5' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save plan-a' }));
    expect(screen.getByRole('alert')).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText('Monthly fee (XAF) plan-a'), { target: { value: '77' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save plan-a' }));
    await waitFor(() => expect(reqs.find((r) => r.method === 'PUT' && r.path.endsWith('/plans/p1/price'))?.body).toEqual({ monthlyFeeXaf: 77 }));
  });

  it('edits the band, discounts and trial length', async () => {
    const reqs = installMockApi({ platform_admin: true }, {
      [`GET ${CP}/plans`]: () => ({ status: 200, body: [] }),
      [`GET ${CP}/pricing-settings`]: () => ({ status: 200, body: settings }),
      [`GET ${CP}/price-catalogue`]: () => ({ status: 200, body: { items: [] } }),
      [`PUT ${CP}/pricing-settings`]: () => ({ status: 200, body: settings }),
    });
    render(<PlatformPricing role="saas_admin" />);
    const trial = await screen.findByLabelText('Trial length (months)');
    fireEvent.change(trial, { target: { value: '2' } });
    fireEvent.click(screen.getByRole('button', { name: /Save Price band/ }));
    await waitFor(() => expect(reqs.find((r) => r.method === 'PUT' && r.path.endsWith('/pricing-settings'))?.body).toMatchObject({ trialMonths: 2, minMonthlyFeeXaf: 1 }));
  });

  it('other charges: validated, listed, persisted and removable; no default amount', () => {
    render(<PlatformPricing role="saas_admin" />);
    expect(screen.getByText('The platform pricing service is not enabled for this account.')).toBeInTheDocument();
    expect(screen.queryAllByTestId('charge-row')).toHaveLength(0);
    fireEvent.click(screen.getByRole('button', { name: 'Add charge' }));
    expect(screen.getByRole('alert')).toHaveTextContent(/name is required/);
    fireEvent.change(screen.getByLabelText('Name'), { target: { value: 'Extra storage' } });
    fireEvent.change(screen.getByLabelText('Unit'), { target: { value: 'per GB' } });
    fireEvent.change(screen.getByLabelText('Amount (XAF)'), { target: { value: '9' } });
    fireEvent.click(screen.getByRole('button', { name: 'Add charge' }));
    expect(screen.getAllByTestId('charge-row')).toHaveLength(1);
    expect(JSON.parse(window.localStorage.getItem('mc_platform_charges_v1')!).charges[0]).toMatchObject({ name: 'Extra storage', amountXaf: 9 });
    fireEvent.click(screen.getByRole('button', { name: 'Remove' }));
    expect(screen.queryAllByTestId('charge-row')).toHaveLength(0);
  });

  it('is read-only for anyone but a platform administrator', () => {
    render(<PlatformPricing role="admin" />);
    expect(screen.queryByRole('button', { name: 'Add charge' })).toBeNull();
    expect(screen.getByText('Platform administrators only.')).toBeInTheDocument();
  });
});
