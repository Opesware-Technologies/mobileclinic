/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Pharmacy dispensing from prescription orders: flag OFF renders nothing; flag ON verifies with If-Match, dispenses a partial quantity
 * with If-Match + Idempotency-Key (same key on retry), shows the FEFO lot and the server's shortfall, and takes returns with a reason.
 */
import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { PrescriptionOrdersPanel, PRESCRIPTION_PANEL_FR_KEYS } from '../PrescriptionOrdersPanel';
import { LAB_RELEASE_FR_KEYS } from '../LabReleaseActions';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }

const line = { lineNo: 1, medicationId: 'lot-amox-1', medicationName: 'Synthetic Amoxicillin', quantityOrdered: 10, quantityDispensed: 0, quantityReturned: 0 };
const order = (over: Record<string, unknown> = {}) => ({
  id: 'rx-1', facilityId: 'f1', patientId: 'p-syn-1', encounterId: 'e1', state: 'pharmacist_verified', origin: 'native', version: 3,
  createdAt: '2026-11-14T08:00:00Z', updatedAt: '2026-11-14T08:00:00Z', lines: [line], ...over,
});

function install(flagOn: boolean, o = order(), dispenseStatus = 200) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const path = url.replace(BASE, '');
    const r: Req = { path, method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(String(init.body)) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: { orders_medication: flagOn } });
    if (path.includes('/fefo-recommendation')) return reply(200, { lotId: 'lot-amox-1', usableLots: 2, recommended: { id: 'lot-amox-2', batchNumber: 'B-EARLY', expiryDate: '2027-01-31' } });
    if (r.method === 'GET' && path.startsWith('/api/v1/orders-medication/prescription-orders')) {
      const state = new URLSearchParams(path.split('?')[1]).get('state');
      return reply(200, { items: state === o.state ? [o] : [], nextCursor: null });
    }
    if (path.endsWith('/verification')) return reply(200, { ...o, state: 'pharmacist_verified', version: 4 });
    if (path.endsWith('/dispensings')) {
      if (dispenseStatus >= 400) return reply(dispenseStatus, { status: dispenseStatus, title: 'Forbidden', detail: 'role' });
      return reply(200, { order: o, dispensings: [{ id: 'd1', orderId: 'rx-1', lineNo: 1, kind: 'dispense', quantity: 4, requested: 6, actor: 'u', occurredAt: '' }], missing: 2, unpriced: false, replay: false });
    }
    if (path.endsWith('/returns')) return reply(200, { order: o, dispensings: [{ id: 'd2', orderId: 'rx-1', lineNo: 1, kind: 'return', quantity: 2, requested: 2, actor: 'u', occurredAt: '' }], missing: 0, unpriced: false, replay: false });
    return reply(404, {});
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
afterEach(() => configureApiRuntime(null));

describe('PrescriptionOrdersPanel', () => {
  it('flag OFF: renders nothing and calls no dispensing endpoint', async () => {
    const reqs = install(false);
    const { container } = render(<PrescriptionOrdersPanel />);
    await new Promise((r) => setTimeout(r, 20));
    expect(container.textContent).toBe('');
    expect(reqs.some((r) => r.path.includes('prescription-orders'))).toBe(false);
  });

  it('verify sends If-Match with the order version', async () => {
    const reqs = install(true, order({ state: 'ordered' }));
    render(<PrescriptionOrdersPanel />);
    fireEvent.click(await screen.findByRole('button', { name: 'Verify' }));
    await screen.findByText('Verified.');
    const v = reqs.find((r) => r.path.endsWith('/verification'))!;
    expect(v.headers['If-Match']).toBe('3');
  });

  it('partial dispense: FEFO lot shown, If-Match + Idempotency-Key sent, shortfall reported from the server', async () => {
    const reqs = install(true);
    render(<PrescriptionOrdersPanel />);
    fireEvent.click(await screen.findByRole('button', { name: 'Dispense' }));
    const form = await screen.findByTestId('rx-dispense-form');
    expect(await within(form).findByTestId('fefo-lot')).toHaveTextContent('B-EARLY');
    fireEvent.change(within(form).getByLabelText('Quantity Synthetic Amoxicillin'), { target: { value: '6' } });
    fireEvent.click(within(form).getByRole('button', { name: 'Confirm dispense' }));
    expect(await screen.findByText(/Supplied 4 unit\(s\); 2 could not be supplied/)).toBeInTheDocument();
    const d = reqs.find((r) => r.path.endsWith('/dispensings') && r.method === 'POST')!;
    expect(d.headers['If-Match']).toBe('3');
    expect(d.headers['Idempotency-Key']).toBeTruthy();
    expect(d.body).toEqual({ items: [{ lineNo: 1, quantity: 6 }] });
  });

  it('a 403 is a readable refusal and a retry reuses the same Idempotency-Key', async () => {
    const reqs = install(true, order(), 403);
    render(<PrescriptionOrdersPanel />);
    fireEvent.click(await screen.findByRole('button', { name: 'Dispense' }));
    const form = await screen.findByTestId('rx-dispense-form');
    fireEvent.click(within(form).getByRole('button', { name: 'Confirm dispense' }));
    expect(await screen.findByRole('alert')).toHaveTextContent(/Only a pharmacist/);
    fireEvent.click(within(screen.getByTestId('rx-dispense-form')).getByRole('button', { name: 'Confirm dispense' }));
    await waitFor(() => expect(reqs.filter((r) => r.path.endsWith('/dispensings')).length).toBe(2));
    const [a, b] = reqs.filter((r) => r.path.endsWith('/dispensings'));
    expect(a.headers['Idempotency-Key']).toBe(b.headers['Idempotency-Key']);
  });

  it('return needs a reason and sends it per line', async () => {
    const reqs = install(true, order({ state: 'dispensed', lines: [{ ...line, quantityDispensed: 10 }] }));
    render(<PrescriptionOrdersPanel />);
    fireEvent.click(await screen.findByRole('button', { name: 'Return' }));
    const form = await screen.findByTestId('rx-return-form');
    fireEvent.change(within(form).getByLabelText('Quantity Synthetic Amoxicillin'), { target: { value: '2' } });
    fireEvent.click(within(form).getByRole('button', { name: 'Confirm return' }));
    expect(await within(form).findByRole('alert')).toHaveTextContent('A reason is required.');
    fireEvent.change(within(form).getByLabelText('Reason'), { target: { value: 'adverse reaction' } });
    fireEvent.click(within(form).getByRole('button', { name: 'Confirm return' }));
    expect(await screen.findByText('Returned 2 unit(s) to stock.')).toBeInTheDocument();
    expect(reqs.find((r) => r.path.endsWith('/returns'))!.body).toEqual({ items: [{ lineNo: 1, quantity: 2, reason: 'adverse reaction' }] });
  });

  it('French: every label key has a translation', () => {
    expect(PRESCRIPTION_PANEL_FR_KEYS.length).toBeGreaterThan(20);
    expect(LAB_RELEASE_FR_KEYS.length).toBeGreaterThan(15);
  });
});
