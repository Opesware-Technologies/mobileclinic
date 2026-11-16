/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Server-wired pay scales, price catalogue and approvals. All data below is made up by the test.
 */
import React from 'react';
import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { PayScalesPanel } from '../../components/PayScalesPanel.tsx';
import { PriceCataloguePanel } from '../../components/PriceCataloguePanel.tsx';
import { Approvals } from '../../components/Approvals.tsx';
import { ApiProblem } from '../../api/opesClient.ts';
import { isDraftResult, type PayApi, type PriceCatalogueApi } from '../../api/payPricingApi.ts';
import type { ApprovalSource } from '../approvalsCore.ts';

const payApi = (put: PayApi['putPayScale']): PayApi => ({
  listPayScales: async () => ({ asOf: '2026-01-01', items: [{ id: 's1', gradeCode: 'T1', effectiveFrom: '2026-01-01', baseSalaryXaf: 1234, version: 1 }] }),
  listPayConfigurations: async () => ({ asOf: '2026-01-01', items: [
    { employeeId: 'e1', employeeNumber: 'N1', fullName: 'Test One', current: { baseFromScale: true, resolvedBaseSalaryXaf: 1234 } },
    { employeeId: 'e2', employeeNumber: 'N2', fullName: 'Test Two', current: { baseFromScale: false, resolvedBaseSalaryXaf: null } },
  ] }),
  putPayScale: put,
});

describe('draft detection', () => {
  it('tells a saved body from a draft body', () => {
    expect(isDraftResult({ scale: {}, created: true }, 'scale')).toBe(false);
    expect(isDraftResult({ draftId: 'd1' }, 'scale')).toBe(true);
    expect(isDraftResult({ id: 'd1', status: 'PENDING_APPROVAL' }, 'scale')).toBe(true);
  });
});

describe('PayScalesPanel', () => {
  it('shows UNCONFIGURED where no base resolves and never a number', async () => {
    render(<PayScalesPanel api={payApi(vi.fn())} mayEdit />);
    await waitFor(() => expect(screen.getAllByTestId('emp-pay-row')).toHaveLength(2));
    expect(screen.getAllByTestId('emp-pay-row')[1]).toHaveTextContent('UNCONFIGURED');
    expect(screen.getAllByTestId('emp-pay-row')[0]).toHaveTextContent('1,234');
  });
  it('says "submitted for approval" on a draft answer, in French too', async () => {
    const put = vi.fn().mockResolvedValue({ draftId: 'd1' });
    render(<PayScalesPanel api={payApi(put)} mayEdit language="fr" />);
    await screen.findByTestId('scale-row');
    fireEvent.change(screen.getByLabelText('Code du grade'), { target: { value: 't2' } });
    fireEvent.change(screen.getByLabelText('Salaire de base (XAF)', { selector: 'input' }), { target: { value: '99' } });
    fireEvent.change(screen.getByLabelText('En vigueur depuis', { selector: 'input' }), { target: { value: '2026-02-01' } });
    fireEvent.click(screen.getByRole('button', { name: 'Enregistrer l’échelle' }));
    expect(await screen.findByRole('status')).toHaveTextContent('Soumis pour approbation');
    expect(put).toHaveBeenCalledWith('t2', { effectiveFrom: '2026-02-01', baseSalaryXaf: 99, expectedVersion: 0 });
  });
  it('refuses a decimal amount before calling the server', async () => {
    const put = vi.fn();
    render(<PayScalesPanel api={payApi(put)} mayEdit />);
    await screen.findByTestId('scale-row');
    fireEvent.change(screen.getByLabelText('Grade code'), { target: { value: 'x' } });
    fireEvent.change(screen.getByLabelText('Base salary (XAF)', { selector: 'input' }), { target: { value: '1.5' } });
    fireEvent.change(screen.getByLabelText('Effective from', { selector: 'input' }), { target: { value: '2026-02-01' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save scale' }));
    expect(screen.getByRole('alert')).toBeInTheDocument(); expect(put).not.toHaveBeenCalled();
  });
});

describe('PriceCataloguePanel', () => {
  const api = (add: PriceCatalogueApi['addPrice']): PriceCatalogueApi => ({
    getCatalogue: async () => ({ asOf: '2026-01-01', items: [
      { kind: 'module', code: 'm-test', state: 'in_force', unit: 'per_month', amount: 77, currency: 'XAF' },
      { kind: 'addon', code: 'a-test', state: 'scheduled', amount: null },
    ] }),
    addPrice: add,
  });
  it('shows UNCONFIGURED for an item without an amount', async () => {
    render(<PriceCataloguePanel api={api(vi.fn())} mayEdit={false} />);
    const rows = await screen.findAllByTestId('catalogue-row');
    expect(rows[0]).toHaveTextContent('77 XAF'); expect(rows[1]).toHaveTextContent('UNCONFIGURED');
  });
  it('reports a draft answer as submitted for approval', async () => {
    const add = vi.fn().mockResolvedValue({ draftId: 'd9' });
    render(<PriceCataloguePanel api={api(add)} mayEdit />);
    await screen.findAllByTestId('catalogue-row');
    fireEvent.change(screen.getByLabelText('Code'), { target: { value: 'm2' } });
    fireEvent.change(screen.getByLabelText('Amount', { selector: 'input' }), { target: { value: '5' } });
    fireEvent.change(screen.getByLabelText('Currency'), { target: { value: 'xaf' } });
    fireEvent.change(screen.getByLabelText('Effective from'), { target: { value: '2026-03-01' } });
    fireEvent.change(screen.getByLabelText('Reason'), { target: { value: 'test' } });
    fireEvent.click(screen.getByRole('button', { name: 'Add price version' }));
    expect(await screen.findByRole('status')).toHaveTextContent('Submitted for approval');
    expect(add).toHaveBeenCalledWith(expect.objectContaining({ code: 'm2', amount: 5, currency: 'XAF' }));
  });
});

describe('Approvals', () => {
  const src = (over: Partial<ApprovalSource> = {}): ApprovalSource => ({
    kind: 'pay', available: true,
    list: async () => [{ id: 'd1', kind: 'pay', subject: 'Grade T1', summary: 'Base 1 to 2', madeBy: 'maker-test' }],
    approve: vi.fn().mockResolvedValue(undefined), reject: vi.fn().mockResolvedValue(undefined), ...over,
  });
  it('says plainly when a list is not available', () => {
    render(<Approvals />);
    expect(screen.getAllByText('This list is not available yet for this account.')).toHaveLength(3);
  });
  it('shows the separation-of-duties refusal readably', async () => {
    const approve = vi.fn().mockRejectedValue(new ApiProblem(409, { title: 'Conflict', status: 409, code: 'SEPARATION_OF_DUTIES' } as never));
    render(<Approvals sources={[src({ approve })]} />);
    fireEvent.click(await screen.findByRole('button', { name: 'Approve Grade T1' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('you cannot approve it');
  });
  it('requires a reason to reject, then sends it', async () => {
    const reject = vi.fn().mockResolvedValue(undefined);
    render(<Approvals sources={[src({ reject })]} language="fr" />);
    fireEvent.click(await screen.findByRole('button', { name: 'Rejeter Grade T1' }));
    fireEvent.click(screen.getByRole('button', { name: 'Confirmer le rejet' }));
    expect(screen.getByRole('alert')).toHaveTextContent('motif est requis'); expect(reject).not.toHaveBeenCalled();
    fireEvent.change(screen.getByLabelText('Motif du rejet'), { target: { value: 'montant incorrect' } });
    fireEvent.click(screen.getByRole('button', { name: 'Confirmer le rejet' }));
    await waitFor(() => expect(reject).toHaveBeenCalledWith('d1', 'montant incorrect'));
  });
});
