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

  const runOf = (status: string, o = {}) => ({ id: 'run1', runNumber: 'RUN-2026-05-01', periodMonth: '2026-05', status, totals: { headcount: 2, grossXaf: 240000, employeeDeductionsXaf: 40000, employerContributionsXaf: 30000, netXaf: 200000 },
    totalsFrozen: status !== 'draft', preparedBy: 'u-hr', preparedAt: '2026-05-28T00:00:00Z', submittedBy: status === 'draft' ? null : 'u-hr', version: 4, ...o });
  const inRun = (id: string, status: string) => ({ ...slip(id, status, 'u-hr'), payrollRunId: 'run1' });

  it('payroll run: the accountant sees the frozen totals and approves the whole run, never a payslip of the run one by one', async () => {
    const reqs = installApi(['workforce'], {
      ['GET /api/v1/platform/identity/me']: () => ({ tenantId: 't', actorId: 'u-acc', roles: ['accountant'], facilityIds: ['*'] }),
      [`GET ${W}/payslips`]: () => ({ items: [inRun('s1', 'submitted'), inRun('s2', 'submitted')], nextCursor: null }),
      [`GET ${W}/payroll-runs`]: () => ({ items: [runOf('submitted')], nextCursor: null }),
      [`POST ${W}/payroll-runs/run1/approval`]: () => runOf('approved', { approvedBy: 'u-acc' }),
    });
    render(<PayrollRunPanel />);
    fireEvent.click(await screen.findByRole('button', { name: 'Show period' }));
    const card = await screen.findByTestId('payroll-run-card');
    expect(card).toHaveTextContent('RUN-2026-05-01');
    expect(screen.getByTestId('payroll-run-totals')).toHaveTextContent('200');
    expect(card).toHaveTextContent('Totals frozen at submission');
    expect(screen.queryByRole('button', { name: 'Approve' })).toBeNull();                                         // payslips of a run do not move alone
    expect(screen.queryByRole('button', { name: 'Adjustments' })).toBeNull();                                    // finance does not edit amounts
    fireEvent.click(screen.getByRole('button', { name: 'Approve run' }));
    await waitFor(() => expect(reqs.some((r) => r.path === `${W}/payroll-runs/run1/approval`)).toBe(true));
    const a = reqs.find((r) => r.path === `${W}/payroll-runs/run1/approval`)!;
    expect(a.headers['If-Match']).toBe('"4"');
    expect(a.headers['Idempotency-Key']).toBe('payroll-run-approve:run1:4');
  });

  it('payroll run: the preparer cannot approve or pay their own run and is told why; rejection needs a reason', async () => {
    const reqs = installApi(['workforce'], {
      ['GET /api/v1/platform/identity/me']: () => ({ tenantId: 't', actorId: 'u-hr', roles: ['admin'], facilityIds: ['*'] }),
      [`GET ${W}/payslips`]: () => ({ items: [inRun('s1', 'submitted')], nextCursor: null }),
      [`GET ${W}/payroll-runs`]: () => ({ items: [runOf('submitted')], nextCursor: null }),
    });
    render(<PayrollRunPanel language="fr" />);
    fireEvent.click(await screen.findByRole('button', { name: 'Afficher la période' }));
    expect(await screen.findByTestId('run-sod-note')).toHaveTextContent('une autre personne');
    expect(screen.queryByRole('button', { name: 'Approuver la paie' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Rejeter la paie' })).toBeNull();
    expect(reqs.some((r) => r.method === 'POST')).toBe(false);
  });

  it('payroll run: HR submits the draft run and edits adjustment lines of a draft payslip with a reason', async () => {
    let adjustments: Record<string, unknown>[] = [];
    const reqs = installApi(['workforce'], {
      ['GET /api/v1/platform/identity/me']: () => ({ tenantId: 't', actorId: 'u-hr', roles: ['hr_payroll'], facilityIds: ['*'] }),
      [`GET ${W}/payslips`]: () => ({ items: [inRun('s1', 'draft')], nextCursor: null }),
      [`GET ${W}/payroll-runs`]: () => ({ items: [runOf('draft', { version: 2 })], nextCursor: null }),
      [`GET ${W}/payslips/s1/adjustments`]: () => ({ items: adjustments }),
      [`POST ${W}/payslips/s1/adjustments`]: (r) => { const x = { id: 'a1', payslipId: 's1', ...r.body, createdBy: 'u-hr', createdAt: '2026-05-28T00:00:00Z', active: true }; adjustments = [x]; return { status: 201, body: x }; },
      [`POST ${W}/payslips/s1/adjustments/a1/removal`]: (r) => { adjustments = [{ ...adjustments[0], active: false, removedBy: 'u-hr', removalReason: r.body.reason }]; return adjustments[0]; },
      [`POST ${W}/payroll-runs/run1/submission`]: () => runOf('submitted'),
    });
    render(<PayrollRunPanel />);
    fireEvent.click(await screen.findByRole('button', { name: 'Show period' }));
    expect(await screen.findByTestId('payroll-run-card')).toHaveTextContent('Draft: totals are recomputed from the payslips and their adjustments.');
    fireEvent.click(screen.getByRole('button', { name: 'Adjustments' }));
    const editor = await screen.findByTestId('adjustments-s1');
    expect(editor).toHaveTextContent('No adjustment lines.');
    fireEvent.change(screen.getByLabelText('Type'), { target: { value: 'overtime' } });
    fireEvent.change(screen.getByLabelText('Amount (XAF)'), { target: { value: '15000' } });
    fireEvent.change(screen.getByLabelText('Reason'), { target: { value: 'synthetic night shifts' } });
    fireEvent.click(screen.getByRole('button', { name: 'Add adjustment' }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path === `${W}/payslips/s1/adjustments`)).toBe(true));
    const add = reqs.find((r) => r.method === 'POST' && r.path === `${W}/payslips/s1/adjustments`)!;
    expect(add.body).toEqual({ kind: 'earning', type: 'overtime', amountXaf: 15000, reason: 'synthetic night shifts', relatedPayslipId: null });
    expect(add.headers['If-Match']).toBe('"3"');
    fireEvent.click(await screen.findByRole('button', { name: 'Remove' }));
    fireEvent.change(screen.getByLabelText('Reason for removal'), { target: { value: 'entered twice' } });
    fireEvent.click(screen.getByRole('button', { name: 'Confirm removal' }));
    await waitFor(() => expect(reqs.some((r) => r.path === `${W}/payslips/s1/adjustments/a1/removal`)).toBe(true));
    expect(reqs.find((r) => r.path === `${W}/payslips/s1/adjustments/a1/removal`)!.body).toEqual({ reason: 'entered twice' });
    fireEvent.click(screen.getByRole('button', { name: 'Submit run for approval' }));
    await waitFor(() => expect(reqs.some((r) => r.path === `${W}/payroll-runs/run1/submission`)).toBe(true));
    expect(reqs.find((r) => r.path === `${W}/payroll-runs/run1/submission`)!.headers['If-Match']).toBe('"2"');
  });

  it('refund note for a finance-only reader shows the category, not the withheld free text', () => {
    render(<RefundNote refund={{ id: 'rf2', paymentId: 'p1', invoiceId: 'i1', amount: 5000, reason: null, reasonCategory: 'billing_error', redacted: true, status: 'approved', requestedBy: 'u1', requestedAt: '2026-01-01T00:00:00Z', decidedBy: 'u2', decidedAt: '2026-01-02T00:00:00Z', decisionReason: null } as never} onClose={() => {}} />);
    expect(screen.getByTestId('refund-note')).toHaveTextContent('billing_error');
    expect(screen.getByTestId('refund-note')).toHaveTextContent('withheld for finance');
  });

  it('refund note shows requester and approver', () => {
    render(<RefundNote refund={{ id: 'rf1', paymentId: 'p1', invoiceId: 'i1', amount: 5000, reason: 'synthetic', status: 'approved', requestedBy: 'u1', requestedAt: '2026-01-01T00:00:00Z', decidedBy: 'u2', decidedAt: '2026-01-02T00:00:00Z', decisionReason: 'ok' } as never} onClose={() => {}} />);
    expect(screen.getByTestId('refund-note')).toHaveTextContent('u2');
    expect(screen.getByText('Refund note')).toBeInTheDocument();
  });
});
