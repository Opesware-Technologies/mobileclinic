import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MoneyControlsPanel } from '../MoneyControlsPanel.tsx';
import { installApi, off } from './wiringTestApi';
import { wpT, WP_FR_KEYS } from '../../i18n/wiringScreens';

afterEach(off);
const RC = '/api/v1/revenue-cycle';
const refund = (o = {}) => ({ id: 'r1', paymentId: 'pay-1', invoiceId: 'inv-1', amount: 5000, reason: 'synthetic duplicate', status: 'requested', requestedBy: 'cashier-1', requestedAt: '2026-01-01T00:00:00Z', ...o });

describe('MoneyControlsPanel', () => {
  it('flag OFF: note only, no revenue-cycle request', async () => {
    const reqs = installApi([]);
    render(<MoneyControlsPanel />);
    expect(await screen.findByText(/not enabled for your clinic/)).toBeInTheDocument();
    await new Promise((r) => setTimeout(r, 20));
    expect(reqs.filter((r) => r.path.startsWith(RC))).toHaveLength(0);
  });
  it('rules: shows state and needs a written reason, then PUTs with an Idempotency-Key', async () => {
    const reqs = installApi(['revenue_cycle'], { [`GET ${RC}/money-rules`]: () => ({ enforced: false, tenantSet: false }), [`PUT ${RC}/money-rules`]: (r) => ({ enforced: r.body.enforce, tenantSet: true, updatedBy: 'a' }) });
    render(<MoneyControlsPanel role="admin" />);
    expect((await screen.findByTestId('money-rules-state')).textContent).toMatch(/Not enforced/);
    fireEvent.click(screen.getByLabelText('Enforce the rules'));
    fireEvent.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('A written reason is required.');
    fireEvent.change(screen.getByLabelText('Written reason for this change'), { target: { value: 'synthetic policy' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText('Money rules saved.')).toBeInTheDocument();
    const put = reqs.find((r) => r.method === 'PUT')!;
    expect(put.body).toEqual({ enforce: true, reason: 'synthetic policy' });
    expect(put.headers['Idempotency-Key']).toBeTruthy();
  });
  it('refunds: rejects a non-whole amount locally, requests with a key, and decides with a reason', async () => {
    const reqs = installApi(['revenue_cycle'], {
      [`GET ${RC}/money-rules`]: () => ({ enforced: true, tenantSet: true }),
      [`GET ${RC}/refunds`]: () => ({ items: [refund()], nextCursor: null }),
      [`POST ${RC}/refunds`]: () => ({ status: 201, body: refund({ id: 'r2' }) }),
      [`POST ${RC}/refunds/r1/decision`]: () => refund({ status: 'approved' }),
    });
    render(<MoneyControlsPanel role="admin" />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Refunds' }));
    await screen.findByTestId('refund-row');
    fireEvent.change(screen.getByLabelText('Payment ID'), { target: { value: 'pay-9' } });
    fireEvent.change(screen.getByLabelText('Amount (whole XAF)'), { target: { value: '12.5' } });
    fireEvent.change(screen.getByLabelText('Reason'), { target: { value: 'synthetic' } });
    fireEvent.click(screen.getByRole('button', { name: 'Request refund' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('whole number of XAF');
    fireEvent.change(screen.getByLabelText('Amount (whole XAF)'), { target: { value: '1250' } });
    fireEvent.click(screen.getByRole('button', { name: 'Request refund' }));
    await screen.findByText(/different supervisor must decide/);
    const post = reqs.find((r) => r.method === 'POST' && r.path === `${RC}/refunds`)!;
    expect(post.body).toEqual({ paymentId: 'pay-9', amount: 1250, reason: 'synthetic', reasonCategory: 'other' });
    expect(post.headers['Idempotency-Key']).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: 'Approve' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('A written reason is required.');
    fireEvent.change(screen.getByLabelText('Decision reason'), { target: { value: 'checked' } });
    fireEvent.click(screen.getByRole('button', { name: 'Approve' }));
    await screen.findByText('Refund approved.');
    expect(reqs.find((r) => r.path.endsWith('/decision'))!.body).toEqual({ decision: 'approve', reason: 'checked' });
  });
  it('refunds: a 403 (same person) is shown verbatim and nothing is claimed', async () => {
    installApi(['revenue_cycle'], {
      [`GET ${RC}/money-rules`]: () => ({ enforced: true, tenantSet: true }),
      [`GET ${RC}/refunds`]: () => ({ items: [refund()] }),
      [`POST ${RC}/refunds/r1/decision`]: () => ({ status: 403, body: { status: 403, detail: 'requester cannot decide' } }),
    });
    render(<MoneyControlsPanel role="admin" />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Refunds' }));
    await screen.findByTestId('refund-row');
    fireEvent.change(screen.getByLabelText('Decision reason'), { target: { value: 'x' } });
    fireEvent.click(screen.getByRole('button', { name: 'Reject' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('requester cannot decide');
    expect(screen.queryByText('Refund rejected.')).toBeNull();
  });
  it('reconciliation: needs a statement reference, then posts it', async () => {
    const reqs = installApi(['revenue_cycle'], {
      [`GET ${RC}/money-rules`]: () => ({ enforced: true, tenantSet: true }),
      [`GET ${RC}/reconciliations/pending`]: () => ({ items: [{ id: 'p1', paymentNumber: 'PAY-1', invoiceId: 'i1', amount: 2000, method: 'mobile_money', reference: 'r', paidAt: '2026-01-01T00:00:00Z' }] }),
      [`POST ${RC}/payments/p1/reconciliation`]: () => ({ paymentId: 'p1', statementReference: 'S1', reconciledBy: 'f', reconciledAt: 'x' }),
    });
    render(<MoneyControlsPanel role="admin" />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Reconciliation' }));
    await screen.findByTestId('recon-row');
    fireEvent.click(screen.getByRole('button', { name: 'Mark reconciled' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Statement reference is required.');
    fireEvent.change(screen.getByLabelText('Statement reference'), { target: { value: 'S1' } });
    fireEvent.click(screen.getByRole('button', { name: 'Mark reconciled' }));
    await waitFor(() => expect(screen.getByText('Payment reconciled.')).toBeInTheDocument());
    expect(reqs.find((r) => r.path.endsWith('/reconciliation'))!.body).toEqual({ statementReference: 'S1', note: null });
  });
  it('French labels exist for the tab names', () => {
    expect(wpT('fr')('Refunds')).toBe('Remboursements');
    expect(WP_FR_KEYS.length).toBeGreaterThan(100);
  });
});
