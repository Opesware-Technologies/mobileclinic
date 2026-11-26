/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Revenue analytics: totals, service-line and payer breakdowns, ageing buckets, daily trend, the server-first read, EN/FR labels,
 * and that the dashboard block only renders for a role that may open the screen.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, within, fireEvent } from '@testing-library/react';
import type { BillingInvoice, PaymentTransaction } from '../../../types/index';
import { computeRevenueAnalytics, agingBucket, RevenueAnalyticsDashboard, RevenueAnalyticsDashboardBlock } from '../RevenueAnalyticsDashboard';
import { offlineDb } from '../../../db/offlineSqlEngine';
import { setDemoSeedOverride } from '../../../db/demoMode';
import { configureApiRuntime } from '../../../api/apiRuntime';
import { installMockApi, page } from '../../__tests__/apiMock';

const auth = vi.hoisted(() => ({ roles: ['accountant'] as string[] }));
vi.mock('../../../context/AuthContext', () => ({ useAuth: () => ({ roles: auth.roles, role: auth.roles[0] }) }));

const NOW = Date.parse('2026-11-26T12:00:00Z');
const inv = (over: Partial<BillingInvoice>): BillingInvoice => ({
  id: 'i', patientId: 'p', patientName: 'P', issuedAt: '2026-11-20T08:00:00Z', dueDate: '2026-11-27', status: 'unpaid',
  lines: [{ id: 'l', description: 'Consult', quantity: 1, unitPrice: 10000, total: 10000, category: 'consultation' }],
  subtotal: 10000, tax: 0, discount: 0, totalAmount: 10000, balanceDue: 10000, ...over,
});
const pay = (over: Partial<PaymentTransaction>): PaymentTransaction => ({ id: 'y', invoiceId: 'i', amount: 0, method: 'cash', reference: '', timestamp: '2026-11-25T09:00:00Z', recordedBy: '', ...over });

const INVOICES: BillingInvoice[] = [
  inv({ id: 'a', status: 'paid', balanceDue: 0, lines: [
    { id: '1', description: 'Consult', quantity: 1, unitPrice: 6000, total: 6000, category: 'consultation' },
    { id: '2', description: 'FBC', quantity: 1, unitPrice: 4000, total: 4000, category: 'lab' },
  ] }),
  inv({ id: 'b', status: 'partial', balanceDue: 5000, insurancePolicyId: 'pol-x', dueDate: '2026-10-01', issuedAt: '2026-09-20T08:00:00Z' }),
  inv({ id: 'c', status: 'unpaid', dueDate: '2026-12-10', issuedAt: '2026-11-25T08:00:00Z' }),
  inv({ id: 'v', status: 'void', totalAmount: 99999, balanceDue: 99999 }),
];
const PAYMENTS: PaymentTransaction[] = [
  pay({ id: 'p1', invoiceId: 'a', amount: 10000 }),
  pay({ id: 'p2', invoiceId: 'b', amount: 5000, method: 'insurance', provider: 'CNPS', timestamp: '2026-10-02T09:00:00Z' }),
];

describe('computeRevenueAnalytics', () => {
  it('adds billed, collected and outstanding, leaving void invoices out', () => {
    const a = computeRevenueAnalytics({ invoices: INVOICES, payments: PAYMENTS, now: NOW, periodDays: null, trendDays: 30, language: 'en' });
    expect(a).toMatchObject({ billed: 30000, collected: 15000, outstanding: 15000, collectionRate: 50, invoiceCount: 3, openCount: 2 });
  });

  it('breaks down by service line (pro rata) and by payer', () => {
    const a = computeRevenueAnalytics({ invoices: INVOICES, payments: PAYMENTS, now: NOW, periodDays: null, trendDays: 30, language: 'en' });
    const lab = a.byService.find((r) => r.key === 'lab')!;
    expect(lab).toMatchObject({ billed: 4000, collected: 4000 });
    expect(a.byService.find((r) => r.key === 'consultation')).toMatchObject({ billed: 26000, collected: 11000 });
    expect(a.byPayer.map((r) => [r.label, r.billed, r.collected])).toEqual([['Self-pay', 20000, 10000], ['CNPS', 10000, 5000]]);
  });

  it('puts open balances in ageing buckets by days past due date', () => {
    expect(agingBucket(inv({ dueDate: '2026-12-01' }), NOW)).toBe('current');
    expect(agingBucket(inv({ dueDate: '2026-11-10' }), NOW)).toBe('d1_30');
    expect(agingBucket(inv({ dueDate: '2026-10-01' }), NOW)).toBe('d31_60');
    expect(agingBucket(inv({ dueDate: '2026-08-01' }), NOW)).toBe('d90_plus');
    const a = computeRevenueAnalytics({ invoices: INVOICES, payments: PAYMENTS, now: NOW, periodDays: 30, trendDays: 30, language: 'en' });
    expect(a.aging.find((b) => b.key === 'd31_60')).toMatchObject({ amount: 5000, invoices: 1 });
    expect(a.aging.find((b) => b.key === 'current')).toMatchObject({ amount: 10000, invoices: 1 });
    // the period limits the totals, not the ageing
    expect(a.invoiceCount).toBe(2);
  });

  it('builds a daily trend: billed by invoice date, collected by payment date', () => {
    const a = computeRevenueAnalytics({ invoices: INVOICES, payments: PAYMENTS, now: NOW, periodDays: null, trendDays: 7, language: 'en' });
    expect(a.trend).toHaveLength(7);
    expect(a.trend.find((t) => t.day === '2026-11-20')).toMatchObject({ billed: 10000 });
    expect(a.trend.find((t) => t.day === '2026-11-25')).toMatchObject({ billed: 10000, collected: 10000 });
  });
});

describe('RevenueAnalyticsDashboard', () => {
  beforeEach(() => { window.localStorage.clear(); auth.roles = ['accountant']; });
  afterEach(() => { setDemoSeedOverride(null); configureApiRuntime(null); });

  it('renders the full screen from the lists it is given, in English and French', () => {
    const { unmount } = render(<RevenueAnalyticsDashboard language="en" invoices={INVOICES} payments={PAYMENTS} now={NOW} />);
    expect(screen.getByRole('heading', { name: 'Revenue analytics' })).toBeInTheDocument();
    fireAll();
    expect(within(screen.getByTestId('ra-billed')).getByText('30 000')).toBeInTheDocument();
    expect(within(screen.getByTestId('ra-by-payer')).getByText('CNPS')).toBeInTheDocument();
    expect(within(screen.getByTestId('ra-aging')).getByText('31–60 days overdue')).toBeInTheDocument();
    unmount();
    render(<RevenueAnalyticsDashboard language="fr" invoices={INVOICES} payments={PAYMENTS} now={NOW} />);
    expect(screen.getByRole('heading', { name: 'Analyse des recettes' })).toBeInTheDocument();
    expect(screen.getByText('Par payeur')).toBeInTheDocument();
    expect(screen.getAllByText('Paiement direct').length).toBeGreaterThan(0);
  });

  it('reads invoices and payments from the server when api.revenue_cycle is ON', async () => {
    setDemoSeedOverride(false);
    offlineDb.resetToDefault();
    installMockApi({ revenue_cycle: true }, {
      'GET /api/v1/revenue-cycle/invoices': () => page([{ ...INVOICES[0], id: 'srv', totalAmount: 42000, lines: [{ description: 'x', quantity: 1, unitPrice: 42000, total: 42000, category: 'procedure' }], version: 1 }]),
      'GET /api/v1/revenue-cycle/payments': () => page([{ id: 'sp', invoiceId: 'srv', amount: 42000, method: 'cash', paidAt: '2026-11-25T09:00:00Z' }]),
      'GET /api/v1/revenue-cycle/cashier-shifts': () => page([]),
    });
    render(<RevenueAnalyticsDashboard language="en" now={NOW} />);
    fireAll();
    expect(await within(screen.getByTestId('ra-billed')).findByText('42 000')).toBeInTheDocument();
  });

  it('dashboard block: shown to the accountant and admin, hidden from other roles', () => {
    setDemoSeedOverride(true);
    offlineDb.resetToDefault();
    const { unmount } = render(<RevenueAnalyticsDashboardBlock language="en" invoices={INVOICES} payments={PAYMENTS} now={NOW} />);
    expect(screen.getByTestId('revenue-analytics')).toBeInTheDocument();
    unmount();
    auth.roles = ['cashier'];
    render(<RevenueAnalyticsDashboardBlock language="en" invoices={INVOICES} payments={PAYMENTS} now={NOW} />);
    expect(screen.queryByTestId('revenue-analytics')).toBeNull();
  });
});

/** Switch the period to "All time" so the fixed sample dates are all counted. */
function fireAll() {
  const tab = screen.getByRole('tab', { name: /All time|Depuis le début/ });
  fireEvent.click(tab);
}
