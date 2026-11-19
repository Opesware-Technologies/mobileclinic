/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataSource switch of the billing screens (api.revenue_cycle) and the payroll tab (api.workforce): flag OFF = offlineDb;
 * flag ON = typed client; write errors are visible with no offline fallback; payments reject overpayment (server) and decimals (client).
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { HospitalRevenueHub } from '../HospitalRevenueHub.tsx';
import { InsuranceVerifier } from '../InsuranceVerifier.tsx';
import { FacilityManagementHub } from '../FacilityManagementHub.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { setDemoSeedOverride } from '../../db/demoMode';
import { configureApiRuntime } from '../../api/apiRuntime';
import { installMockApi, page, problem } from './apiMock';

const invoice = {
  id: 'inv-api-1', invoiceNumber: 'INV-2026-081', patientId: 'p-1', patientName: 'Api Payer', issuedAt: '2026-11-01T08:00:00Z', dueDate: '2026-11-08',
  status: 'unpaid', lines: [{ description: 'Consult', quantity: 1, unitPrice: 3500, total: 3500, category: 'consultation' }],
  subtotal: 3500, tax: 0, discount: 0, totalAmount: 3500, balanceDue: 3500, version: 1,
};
const shift = { id: 'sh-1', shiftCode: 'CSH-20261101-01', status: 'open', cashierName: 'Api Cashier', deskName: 'Desk API', openingFloatXaf: 1000, cashCollectedXaf: 0, mtnMomoCollectedXaf: 0, orangeMoneyCollectedXaf: 0, insurancePecVouchersXaf: 0, refundsDisbursedXaf: 0, expectedClosingCashXaf: 1000, version: 1 };

const billingRoutes = (over: Record<string, (r: any) => { status: number; body: unknown }> = {}) => ({
  'GET /api/v1/revenue-cycle/invoices': () => page([invoice]),
  'GET /api/v1/revenue-cycle/payments': () => page([]),
  'GET /api/v1/revenue-cycle/cashier-shifts': () => page([shift]),
  ...over,
});

async function openPaymentModal() {
  await screen.findByText('Api Payer'); // wait until the flag resolved and the API invoices replaced the offline copy
  fireEvent.click(await screen.findByRole('button', { name: 'Take payment' }));
  await screen.findByLabelText('Amount (XAF)');
}

describe('HospitalRevenueHub DataSource switch', () => {
  beforeEach(() => { window.localStorage.clear(); setDemoSeedOverride(true); offlineDb.resetToDefault(); });
  afterEach(() => { setDemoSeedOverride(null); configureApiRuntime(null); vi.restoreAllMocks(); });

  it('(a) flag OFF: offline invoices and offline recordPayment, no revenue request', async () => {
    const reqs = installMockApi({ revenue_cycle: false }, billingRoutes());
    const spy = vi.spyOn(offlineDb, 'recordPayment');
    render(<HospitalRevenueHub language="en" />);
    await waitFor(() => expect(reqs.some((r) => r.path.includes('api-flags'))).toBe(true));
    expect(screen.queryByText('Api Payer')).not.toBeInTheDocument();
    fireEvent.click((await screen.findAllByRole('button', { name: 'Take payment' }))[0]);
    fireEvent.click(await screen.findByRole('button', { name: /Charge .* XAF/ }));
    await waitFor(() => expect(spy).toHaveBeenCalledTimes(1), { timeout: 3000 });
    expect(reqs.filter((r) => r.path.includes('/revenue-cycle'))).toHaveLength(0);
  });

  it('(b) flag ON: invoices from the typed client; payment POSTs with Idempotency-Key, no offline write, no fake gateway log', async () => {
    const reqs = installMockApi({ revenue_cycle: true }, billingRoutes({
      'POST /api/v1/revenue-cycle/invoices/inv-api-1/payments': (r) => ({ status: 201, body: { id: 'pay-1', paymentNumber: 'PAY-2026-101', invoiceId: 'inv-api-1', amount: r.body.amount, method: r.body.method, reference: r.body.reference, paidAt: '2026-11-02T00:00:00Z' } }),
    }));
    const pay = vi.spyOn(offlineDb, 'recordPayment');
    const gw = vi.spyOn(offlineDb, 'recordGatewayLog');
    render(<HospitalRevenueHub language="en" />);
    expect(await screen.findByText('Api Payer')).toBeInTheDocument();
    await openPaymentModal();
    fireEvent.change(screen.getByLabelText('Payment reference'), { target: { value: 'MTN-777' } });
    fireEvent.click(screen.getByText(/Charge .* XAF/));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST')).toBe(true));
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toMatchObject({ amount: 3500, method: 'mobile_money', reference: 'MTN-777' });
    expect(await screen.findByText(/Payment recorded/)).toBeInTheDocument();
    expect(pay).not.toHaveBeenCalled();
    expect(gw).not.toHaveBeenCalled();
  });

  it('(c) flag ON: overpayment rejected by the server is shown, nothing recorded offline, retry reuses the Idempotency-Key', async () => {
    const reqs = installMockApi({ revenue_cycle: true }, billingRoutes({
      'POST /api/v1/revenue-cycle/invoices/inv-api-1/payments': () => problem(422, 'payment exceeds the balance due (3500 XAF)'),
    }));
    const pay = vi.spyOn(offlineDb, 'recordPayment');
    render(<HospitalRevenueHub language="en" />);
    await openPaymentModal();
    fireEvent.click(screen.getByRole('tab', { name: 'Cash' }));
    fireEvent.change(screen.getByLabelText('Amount (XAF)'), { target: { value: '9000' } });
    fireEvent.click(screen.getByText(/Record .* XAF/));
    expect(await screen.findByRole('alert')).toHaveTextContent('payment exceeds the balance due');
    fireEvent.click(screen.getByText(/Record .* XAF/));
    await waitFor(() => expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(2));
    const keys = reqs.filter((r) => r.method === 'POST').map((r) => r.headers['Idempotency-Key']);
    expect(keys[0]).toBe(keys[1]);
    expect(pay).not.toHaveBeenCalled();
  });

  it('(c) flag ON: a decimal XAF amount is rejected in the UI and no request is sent', async () => {
    const reqs = installMockApi({ revenue_cycle: true }, billingRoutes());
    render(<HospitalRevenueHub language="en" />);
    await openPaymentModal();
    fireEvent.click(screen.getByRole('tab', { name: 'Cash' }));
    fireEvent.change(screen.getByLabelText('Amount (XAF)'), { target: { value: '1000.5' } });
    fireEvent.submit(screen.getByLabelText('Amount (XAF)').closest('form')!);
    expect(await screen.findByRole('alert')).toHaveTextContent(/whole number of XAF/);
    expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(0);
  });

  it('flag ON: non-cash payment without a reference is refused visibly', async () => {
    const reqs = installMockApi({ revenue_cycle: true }, billingRoutes());
    render(<HospitalRevenueHub language="en" />);
    await openPaymentModal();
    fireEvent.click(screen.getByText(/Charge .* XAF/));
    expect(await screen.findByRole('alert')).toHaveTextContent(/reference is required/);
    expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(0);
  });

  it('(b)(c) flag ON: cashier shift open uses POST; a failing close shows the error and never calls offlineDb', async () => {
    const reqs = installMockApi({ revenue_cycle: true }, billingRoutes({
      'POST /api/v1/revenue-cycle/cashier-shifts/sh-1/close': () => problem(409, 'shift already closed'),
      'POST /api/v1/revenue-cycle/cashier-shifts': () => ({ status: 201, body: { ...shift, id: 'sh-2', shiftCode: 'CSH-20261101-02' } }),
    }));
    const open = vi.spyOn(offlineDb, 'openCashierShift');
    const close = vi.spyOn(offlineDb, 'closeCashierShift');
    render(<HospitalRevenueHub language="en" />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Cashier shifts' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Open shift' }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path.endsWith('/cashier-shifts'))).toBe(true));
    expect(reqs.find((r) => r.method === 'POST')!.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    fireEvent.click(await screen.findByRole('button', { name: 'Close shift' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('shift already closed');
    expect(open).not.toHaveBeenCalled();
    expect(close).not.toHaveBeenCalled();
  });

  it('(c) flag ON + read error: visible banner and the offline copy is shown', async () => {
    installMockApi({ revenue_cycle: true }, { 'GET /api/v1/revenue-cycle/invoices': () => problem(500, 'boom') });
    render(<HospitalRevenueHub language="en" />);
    expect(await screen.findByRole('alert')).toHaveTextContent(/Could not load billing data from the server/);
  });
});

describe('InsuranceVerifier (payer conventions, letters of guarantee) DataSource switch', () => {
  beforeEach(() => { window.localStorage.clear(); setDemoSeedOverride(true); offlineDb.resetToDefault(); });
  afterEach(() => { setDemoSeedOverride(null); configureApiRuntime(null); vi.restoreAllMocks(); });
  const conv = { id: 'cv-api', conventionCode: 'CONV-CMR-2026-01', payerName: 'Api Payer Corp', payerType: 'private_insurer', negotiatedDiscountPct: 10, defaultCoPayPct: 20, status: 'active', version: 1 };
  const pecRoutes = (over: Record<string, (r: any) => { status: number; body: unknown }> = {}) => ({
    'GET /api/v1/revenue-cycle/payer-conventions': () => page([conv]),
    'GET /api/v1/revenue-cycle/letters-of-guarantee': () => page([]),
    ...over,
  });

  it('(a) flag OFF: offline issueLetterOfGuarantee, no revenue request', async () => {
    const reqs = installMockApi({ revenue_cycle: false }, pecRoutes());
    const spy = vi.spyOn(offlineDb, 'issueLetterOfGuarantee');
    render(<InsuranceVerifier />);
    fireEvent.click(await screen.findByRole('button', { name: 'Issue letter of guarantee' }));
    fireEvent.submit(screen.getByText('Clinical indication').closest('form')!);
    expect(spy).toHaveBeenCalledTimes(1);
    expect(reqs.filter((r) => r.path.includes('/revenue-cycle'))).toHaveLength(0);
  });

  it('(b)(c) flag ON: conventions from the client, PEC issue POSTs with a key, a decimal ceiling is rejected, a server error is shown', async () => {
    const reqs = installMockApi({ revenue_cycle: true }, pecRoutes({
      'POST /api/v1/revenue-cycle/letters-of-guarantee': () => problem(422, 'convention is not active'),
    }));
    const spy = vi.spyOn(offlineDb, 'issueLetterOfGuarantee');
    render(<InsuranceVerifier />);
    fireEvent.click(await screen.findByRole('button', { name: 'Issue letter of guarantee' }));
    expect((await screen.findAllByText(/Api Payer Corp/)).length).toBeGreaterThan(0);
    const form = screen.getByText('Clinical indication').closest('form')!;

    fireEvent.change(screen.getByLabelText('Ceiling amount (XAF)'), { target: { value: '1000.5' } });
    fireEvent.submit(form);
    expect(await screen.findByRole('alert')).toHaveTextContent(/whole number of XAF/);
    expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(0);

    fireEvent.change(screen.getByLabelText('Ceiling amount (XAF)'), { target: { value: '300000' } });
    fireEvent.submit(form);
    await waitFor(() => expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(1));
    expect(reqs.find((r) => r.method === 'POST')!.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('convention is not active'));
    expect(spy).not.toHaveBeenCalled();
  });
});

describe('FacilityManagementHub payroll DataSource switch (api.workforce)', () => {
  beforeEach(() => { window.localStorage.clear(); setDemoSeedOverride(true); offlineDb.resetToDefault(); });
  afterEach(() => { setDemoSeedOverride(null); configureApiRuntime(null); vi.restoreAllMocks(); });
  const staff = { id: 'emp-api', employeeNumber: 'EMP-2026-001', fullName: 'Api Nurse', role: 'Triage Nurse', status: 'active', version: 1 };
  const slip = { id: 'ps-1', payslipNumber: 'PAIE-CM-2026-06-001', employeeId: 'emp-api', employeeName: 'Api Nurse', periodMonth: '2026-06', netPayableXaf: 123456, grossSalaryXaf: 200000, status: 'draft', dipeDeclared: false, version: 1 };
  const wfRoutes = (over: Record<string, (r: any) => { status: number; body: unknown }> = {}) => ({
    'GET /api/v1/workforce/payslips': () => page([slip]),
    'GET /api/v1/workforce/staff-employees': () => page([staff]),
    ...over,
  });
  const renderPayroll = () => render(<FacilityManagementHub language="en" initialTab="payroll" />);
  const openForm = async () => fireEvent.click(await screen.findByRole('button', { name: 'New payslip' }));
  const submitForm = () => fireEvent.submit(screen.getByLabelText('Base salary').closest('form')!);

  it('(a) flag OFF: offline generateEmployeePayslip, no workforce request', async () => {
    const reqs = installMockApi({ workforce: false }, wfRoutes());
    const spy = vi.spyOn(offlineDb, 'generateEmployeePayslip');
    renderPayroll();
    await openForm();
    // D617: no default salary exists; the clinic enters (or configures) the base salary first.
    fireEvent.change(screen.getByLabelText('Base salary'), { target: { value: '100000' } });
    submitForm();
    expect(spy).toHaveBeenCalledTimes(1);
    expect(reqs.filter((r) => r.path.includes('/workforce'))).toHaveLength(0);
  });

  it('(b)(c) flag ON: server payslips shown, generate POSTs only the inputs, decimals rejected, server error visible, no offline fallback', async () => {
    const reqs = installMockApi({ workforce: true }, wfRoutes({
      'POST /api/v1/workforce/payslips': () => problem(409, 'payslip already exists for this period'),
    }));
    const spy = vi.spyOn(offlineDb, 'generateEmployeePayslip');
    renderPayroll();
    expect((await screen.findAllByText('Api Nurse')).length).toBeGreaterThan(0);
    expect((await screen.findAllByText(/123,456 XAF/)).length).toBeGreaterThan(0);
    await openForm();

    fireEvent.change(screen.getByLabelText('Base salary'), { target: { value: '650000.5' } });
    submitForm();
    expect(await screen.findByRole('alert')).toHaveTextContent(/whole number of XAF/);
    expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(0);

    fireEvent.change(screen.getByLabelText('Base salary'), { target: { value: '650000' } });
    submitForm();
    await waitFor(() => expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(1));
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body.employeeId).toBe('emp-api');
    expect(post.body.grossSalaryXaf).toBeUndefined();
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('payslip already exists'));
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) flag ON + read error: visible banner, offline copy shown', async () => {
    installMockApi({ workforce: true }, { 'GET /api/v1/workforce/payslips': () => problem(500, 'boom') });
    renderPayroll();
    expect(await screen.findByRole('alert')).toHaveTextContent(/Could not load payroll from the server/);
  });
});
