import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { RulePoliciesPanel } from '../RulePoliciesPanel.tsx';
import { ApprovalsInbox } from '../ApprovalsInbox.tsx';
import { installApi, off } from './wiringTestApi';

afterEach(off);
const RP = '/api/v1/platform/rule-policies';
const fam = { family: 'news2', rule: 'NEWS2 bands', activeVersionNo: 1, activeLabel: 'default', latestVersionNo: 1, pendingProposals: 1 };
const pol = { family: 'news2', rule: 'NEWS2 bands', activeVersionNo: 1, activeLabel: 'default', activeIsDefault: true, activeParams: { a: 1 }, defaultParams: { a: 1 }, defaultLabel: 'default', latestVersionNo: 1 };
const ver = { id: 'v2', family: 'news2', versionNo: 2, label: 'draft', signoffReference: 's', effectiveFrom: 'x', appliesFrom: 'x', params: { a: 2 }, status: 'draft', maker: 'adminA', proposedAt: 'x' };

describe('RulePoliciesPanel', () => {
  it('runtime not configured: note, no request', async () => {
    off();
    render(<RulePoliciesPanel />);
    expect(await screen.findByText(/not enabled for your clinic/)).toBeInTheDocument();
  });
  it('read, propose (If-Match = latest version, key) and approve a draft (If-Match = its version)', async () => {
    const reqs = installApi([], {
      [`GET ${RP}`]: () => ({ items: [fam] }), [`GET ${RP}/news2`]: () => pol, [`GET ${RP}/news2/versions`]: () => ({ items: [ver] }),
      [`POST ${RP}/news2/versions`]: () => ver, [`POST ${RP}/news2/versions/v2/approve`]: () => ({ ...ver, status: 'approved' }),
    });
    render(<RulePoliciesPanel role="admin" />);
    fireEvent.click(await screen.findByRole('button', { name: 'Open' }));
    await screen.findByTestId('policy-detail');
    fireEvent.click(screen.getByRole('button', { name: 'Propose (draft)' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('sign-off reference are required');
    fireEvent.change(screen.getByLabelText('Label'), { target: { value: 'Q1' } });
    fireEvent.change(screen.getByLabelText('Sign-off reference'), { target: { value: 'SO-1' } });
    fireEvent.change(screen.getByLabelText('Parameters (JSON object)'), { target: { value: '[1]' } });
    fireEvent.click(screen.getByRole('button', { name: 'Propose (draft)' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('JSON object');
    fireEvent.change(screen.getByLabelText('Parameters (JSON object)'), { target: { value: '{"a":3}' } });
    fireEvent.click(screen.getByRole('button', { name: 'Propose (draft)' }));
    await screen.findByText(/different admin must approve/);
    const p = reqs.find((r) => r.method === 'POST' && r.path.endsWith('/news2/versions'))!;
    expect(p.headers['If-Match']).toBe('1'); expect(p.headers['Idempotency-Key']).toBeTruthy();
    expect(p.body).toEqual({ label: 'Q1', signoffReference: 'SO-1', params: { a: 3 } });
    fireEvent.click(screen.getByRole('button', { name: 'Approve' }));
    await screen.findByText('Version approved.');
    expect(reqs.find((r) => r.path.endsWith('/v2/approve'))!.headers['If-Match']).toBe('2');
  });
  it('offers edit only to the roles the server accepts (admin, platform_admin)', async () => {
    const routes = { [`GET ${RP}`]: () => ({ items: [fam] }), [`GET ${RP}/news2`]: () => pol, [`GET ${RP}/news2/versions`]: () => ({ items: [ver] }) };
    for (const [role, acts] of [['saas_admin', false], ['clinician', false], ['platform_admin', true]] as const) {
      installApi([], routes);
      const { unmount } = render(<RulePoliciesPanel role={role} />);
      fireEvent.click(await screen.findByRole('button', { name: 'Open' }));
      await screen.findByTestId('policy-detail');
      expect(!!screen.queryByRole('button', { name: 'Propose (draft)' }), role).toBe(acts);
      expect(!!screen.queryByText(/Read-only: your role/), role).toBe(!acts);
      unmount();
    }
  });
  it('a multi-role user gets the union: primary role clinician plus admin may act', async () => {
    const routes = { [`GET ${RP}`]: () => ({ items: [fam] }), [`GET ${RP}/news2`]: () => pol, [`GET ${RP}/news2/versions`]: () => ({ items: [ver] }) };
    installApi([], routes);
    render(<RulePoliciesPanel role="clinician" roles={['clinician', 'admin']} />);
    fireEvent.click(await screen.findByRole('button', { name: 'Open' }));
    await screen.findByTestId('policy-detail');
    expect(screen.queryByRole('button', { name: 'Propose (draft)' })).not.toBeNull();
    expect(screen.queryByText(/Read-only: your role/)).toBeNull();
  });
  it('a 403 on approve is shown', async () => {
    installApi([], { [`GET ${RP}`]: () => ({ items: [fam] }), [`GET ${RP}/news2`]: () => pol, [`GET ${RP}/news2/versions`]: () => ({ items: [ver] }), [`POST ${RP}/news2/versions/v2/approve`]: () => ({ status: 403, body: { status: 403, detail: 'maker cannot approve' } }) });
    render(<RulePoliciesPanel role="admin" />);
    fireEvent.click(await screen.findByRole('button', { name: 'Open' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Approve' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('maker cannot approve');
  });
});

describe('ApprovalsInbox', () => {
  it('no source enabled: says so, sends no request', async () => {
    const reqs = installApi([]);
    render(<ApprovalsInbox role="clinician" />);
    expect(await screen.findByText(/No approval source is enabled/)).toBeInTheDocument();
    expect(reqs.filter((r) => !r.path.includes('api-flags'))).toHaveLength(0);
  });
  it('gathers items from enabled sources, names a failed source, and does not call a disabled one', async () => {
    const reqs = installApi(['revenue_cycle', 'orders_medication'], {
      '$GET': () => null,
      ['GET /api/v1/revenue-cycle/refunds']: () => ({ items: [{ id: 'r1', paymentId: 'pay-1', amount: 900, requestedBy: 'c', reason: 'syn', status: 'requested' }] }),
      ['GET /api/v1/revenue-cycle/reconciliations/pending']: () => ({ status: 500, body: { status: 500, detail: 'down' } }),
      ['GET /api/v1/orders-medication/verbal-orders']: () => ({ items: [{ id: 'v1', patientId: 'p1', orderText: 'syn', state: 'recorded', version: 1 }] }),
    });
    render(<ApprovalsInbox role="admin" onOpen={() => {}} />);
    await waitFor(() => expect(screen.getAllByTestId('inbox-item')).toHaveLength(2));
    expect(screen.getByRole('alert')).toHaveTextContent('Source: payment reconciliation');
    expect(reqs.some((r) => r.path.includes('/refunds') && r.path.includes('status=requested'))).toBe(true);
  });
});
