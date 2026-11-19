import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { FinanceReportsPanel } from '../finance/FinanceReportsPanel';
import { PayrollRunPanel } from '../finance/PayrollRunPanel';
import { RefundNote } from '../finance/RefundNote';
import { csvCell, toCsv } from '../finance/financeUi';
import { installApi, off } from './wiringTestApi';

afterEach(off);
const R = '/api/v1/revenue-cycle/reports';
const W = '/api/v1/workforce';
const row = (payer: string, b: number[]) => ({ payer, buckets: b, total: b.reduce((a, x) => a + x, 0), invoices: b.filter(Boolean).length });

describe('finance screens (synthetic data)', () => {
  it('flag OFF: the reports and payroll panels render nothing and send no report request', async () => {
    const reqs = installApi([]);
    const { container } = render(<><FinanceReportsPanel /><PayrollRunPanel /></>);
    await new Promise((r) => setTimeout(r, 20));
    expect(container.textContent).toBe('');
    expect(reqs.filter((r) => r.path.startsWith(R) || r.path.startsWith(W))).toHaveLength(0);
  });

  it('AR ageing: shows buckets per payer with a totals row and the export actions', async () => {
    const reqs = installApi(['revenue_cycle'], { [`GET ${R}/ar-ageing`]: () => ({ asOf: '2026-06-30', total: row('ALL', [1000, 2000, 0, 0, 5000]), byPayer: [row('Self-pay', [1000, 0, 0, 0, 5000]), row('Synthetic Insurer', [0, 2000, 0, 0, 0])] }) });
    render(<FinanceReportsPanel />);
    fireEvent.change(await screen.findByLabelText('As of'), { target: { value: '2026-06-30' } });
    fireEvent.click(screen.getByRole('button', { name: 'Run report' }));
    expect(await screen.findByText('Synthetic Insurer')).toBeInTheDocument();
    expect(screen.getByText('All payers')).toBeInTheDocument();
    expect(screen.getAllByText('8 000 XAF').length).toBeGreaterThan(0);
    expect(screen.getByRole('button', { name: 'Export CSV' })).toBeEnabled();
    expect(screen.getByRole('button', { name: 'Print / PDF' })).toBeEnabled();
    expect(reqs.find((r) => r.path.startsWith(`${R}/ar-ageing`))!.path).toContain('asOf=2026-06-30');
  });

  it('trial balance in French and a server refusal shown as is', async () => {
    installApi(['revenue_cycle'], { [`GET ${R}/trial-balance`]: () => ({ status: 403, body: { title: 'Forbidden', status: 403, detail: 'role not permitted' } }) });
    render(<FinanceReportsPanel language="fr" />);
    fireEvent.change(await screen.findByLabelText('Rapport'), { target: { value: 'trial-balance' } });
    fireEvent.click(screen.getByRole('button', { name: 'Afficher le rapport' }));
    expect(await screen.findByRole('alert')).toBeInTheDocument();
  });

  it('CSV cells are RFC 4180 and formula-safe', () => {
    expect(csvCell('=SUM(A1)')).toBe(`"'=SUM(A1)"`);
    expect(csvCell('a,b')).toBe('"a,b"');
    expect(csvCell(-500)).toBe('-500');
    expect(toCsv([{ key: 'a', label: 'A' }], [{ a: 'x' }])).toBe('A\r\nx\r\n');
  });

  it('payroll run: computes one payslip per active employee with a stable key, then submits for approval', async () => {
    let slips = [] as Record<string, unknown>[];
    const reqs = installApi(['workforce'], {
      [`GET ${W}/staff-employees`]: () => ({ items: [{ id: 'e1', fullName: 'Synthetic One' }, { id: 'e2', fullName: 'Synthetic Two' }], nextCursor: null }),
      [`POST ${W}/payslips`]: (r) => { const s = { id: `p-${r.body.employeeId}`, payslipNumber: `PAIE-${r.body.employeeId}`, employeeId: r.body.employeeId, employeeName: r.body.employeeId, periodMonth: r.body.periodMonth, netPayableXaf: 100000, grossSalaryXaf: 120000, totalEmployeeDeductionsXaf: 20000, status: 'draft', dipeDeclared: false, version: 1 }; slips.push(s); return { status: 201, body: s }; },
      [`GET ${W}/payslips`]: () => ({ items: slips, nextCursor: null }),
      [`POST ${W}/payslips/p-e1/submission`]: () => { slips = slips.map((s) => (s.id === 'p-e1' ? { ...s, status: 'submitted', version: 2 } : s)); return slips[0]; },
      [`GET ${W}/payroll-summary`]: () => ({ fromMonth: '2026-05', toMonth: '2026-05', rows: [{ periodMonth: '2026-05', status: 'draft', payslips: 2, gross: 240000, employeeDeductions: 40000, employerCnps: 0, netPayable: 200000, dipeDeclared: 0 }], total: { periodMonth: 'ALL', status: 'all', payslips: 2, gross: 240000, employeeDeductions: 40000, employerCnps: 0, netPayable: 200000, dipeDeclared: 0 } }),
    });
    render(<PayrollRunPanel />);
    fireEvent.change(await screen.findByLabelText('Pay period (YYYY-MM)'), { target: { value: '2026-05' } });
    fireEvent.click(screen.getByRole('button', { name: 'Compute payslips' }));
    expect(await screen.findByText('PAIE-e1')).toBeInTheDocument();
    const posts = reqs.filter((r) => r.method === 'POST' && r.path === `${W}/payslips`);
    expect(posts.map((p) => p.headers['Idempotency-Key'])).toEqual(['payroll-run:e1:2026-05', 'payroll-run:e2:2026-05']);
    expect(await screen.findByText('Payroll summary')).toBeInTheDocument();
    fireEvent.click(screen.getAllByRole('button', { name: 'Submit for approval' })[0]);
    await waitFor(() => expect(reqs.some((r) => r.path === `${W}/payslips/p-e1/submission`)).toBe(true));
    const sub = reqs.find((r) => r.path === `${W}/payslips/p-e1/submission`)!;
    expect(sub.headers['If-Match']).toBe('"1"');
    expect(sub.headers['Idempotency-Key']).toBe('payslip-submit:p-e1:1');
  });

  const slip = (id: string, status: string, preparedBy: string) => ({ id, payslipNumber: `PAIE-${id}`, employeeId: 'e1', employeeName: 'Synthetic One', periodMonth: '2026-05', netPayableXaf: 100000, grossSalaryXaf: 120000, totalEmployeeDeductionsXaf: 20000, status, dipeDeclared: false, version: 3, preparedBy });

  it('payroll approval: the accountant approves, rejects with a reason and pays, but cannot prepare', async () => {
    const reqs = installApi(['workforce'], {
      ['GET /api/v1/platform/identity/me']: () => ({ tenantId: 't', actorId: 'u-acc', roles: ['accountant'], facilityIds: ['*'] }),
      [`GET ${W}/payslips`]: () => ({ items: [slip('s1', 'submitted', 'u-hr'), slip('s2', 'approved', 'u-hr')], nextCursor: null }),
      [`POST ${W}/payslips/s1/rejection`]: () => slip('s1', 'draft', 'u-hr'),
    });
    render(<PayrollRunPanel />);
    fireEvent.change(await screen.findByLabelText('Pay period (YYYY-MM)'), { target: { value: '2026-05' } });
    expect(await screen.findByTestId('payroll-checker-note')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Show period' }));
    expect(await screen.findByText('PAIE-s1')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Compute payslips' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Submit for approval' })).toBeNull();
    expect(screen.getByRole('button', { name: 'Approve' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Release payment' })).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Reject' }));
    fireEvent.change(screen.getByLabelText('Reason for rejection'), { target: { value: 'wrong allowance' } });
    fireEvent.click(screen.getByRole('button', { name: 'Send back' }));
    await waitFor(() => expect(reqs.some((r) => r.path === `${W}/payslips/s1/rejection`)).toBe(true));
    const rej = reqs.find((r) => r.path === `${W}/payslips/s1/rejection`)!;
    expect(rej.body).toEqual({ reason: 'wrong allowance' });
    expect(rej.headers['If-Match']).toBe('"3"');
  });

  it('payroll approval: the preparer never sees approve or pay on their own payslip and is told why', async () => {
    installApi(['workforce'], {
      ['GET /api/v1/platform/identity/me']: () => ({ tenantId: 't', actorId: 'u-boss', roles: ['admin'], facilityIds: ['*'] }),
      [`GET ${W}/payslips`]: () => ({ items: [slip('s1', 'submitted', 'u-boss'), slip('s2', 'approved', 'u-boss')], nextCursor: null }),
    });
    render(<PayrollRunPanel language="fr" />);
    fireEvent.click(await screen.findByRole('button', { name: 'Afficher la période' }));
    expect(await screen.findByText('PAIE-s1')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Approuver' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Libérer le paiement' })).toBeNull();
    expect(screen.getByTestId('sod-note-s1')).toHaveTextContent('une autre personne doit l’approuver');
  });

  it('refund note shows requester and approver', () => {
    render(<RefundNote refund={{ id: 'rf1', paymentId: 'p1', invoiceId: 'i1', amount: 5000, reason: 'synthetic', status: 'approved', requestedBy: 'u1', requestedAt: '2026-01-01T00:00:00Z', decidedBy: 'u2', decidedAt: '2026-01-02T00:00:00Z', decisionReason: 'ok' } as never} onClose={() => {}} />);
    expect(screen.getByTestId('refund-note')).toHaveTextContent('u2');
    expect(screen.getByText('Refund note')).toBeInTheDocument();
  });
});
