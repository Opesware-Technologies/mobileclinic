/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataSource switch of the pharmacy stock screen: flag OFF keeps the offline engine, flag ON uses the typed pharmacyStockApi client,
 * and an API error with the flag ON is shown and never falls back to the offline engine for writes.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { PharmacyInventory } from '../PharmacyInventory.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { translations } from '../../i18n/translations.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const t = translations.en;
const BASE = 'https://api.test';

const lot = {
  id: 'lot-1', facilityId: 'fac-1', name: 'Server Amoxicillin', genericName: 'Amoxicillin', category: 'antibiotic', form: 'tablet', unit: 'strips',
  minThreshold: 10, batchNumber: 'SRV-1', expiryDate: '2028-01-01', stockQuantity: 5, lowStock: true, expired: false, version: 1,
};

interface Req { url: string; method: string; headers: Record<string, string>; body?: unknown }

function installApi(opts: { flagOn: boolean; postStatus?: number; getStatus?: number }) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { url, method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const path = url.replace(BASE, '');
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: { orders_medication: opts.flagOn } });
    if (path.startsWith('/api/v1/orders-medication/prescription-orders')) return reply(200, { items: [], nextCursor: null });
    if (path.includes('/movements')) return reply(200, { items: [{ id: 1, lotId: 'lot-1', kind: 'receipt', quantity: 5, balanceAfter: 5, actor: 'u1', occurredAt: '2026-11-01T10:00:00Z' }], nextCursor: null });
    if (path.startsWith('/api/v1/orders-medication/stock-lots') && r.method === 'GET') {
      return opts.getStatus && opts.getStatus >= 400 ? reply(opts.getStatus, { title: 'ERR', detail: 'lots failed' }) : reply(200, { items: [lot], nextCursor: null });
    }
    if (path === '/api/v1/orders-medication/stock-lots' && r.method === 'POST') {
      return (opts.postStatus ?? 201) >= 400
        ? reply(opts.postStatus!, { title: 'ERR', status: opts.postStatus, detail: 'server refused the receipt' })
        : reply(201, { ...lot, id: 'lot-2', name: (r.body as { name: string }).name });
    }
    if (path.startsWith('/api/v1/orders-medication/stock-summaries/')) return reply(200, { lots: 1, totalUnits: 5, lowStockLots: 1 });
    if (path.startsWith('/api/v1/orders-medication/stock-shortfalls') && r.method === 'GET') {
      return reply(200, { items: [{ id: 'sf-1', medicationRef: 'MED-9', reference: 'DISP-1', requested: 4, deducted: 1, missing: 3, reason: 'insufficient stock', status: 'open', createdAt: '2026-11-01T10:00:00Z' }], nextCursor: null });
    }
    if (path.endsWith('/resolve')) return reply(opts.postStatus && opts.postStatus >= 400 ? opts.postStatus : 200, opts.postStatus && opts.postStatus >= 400 ? { title: 'ERR', detail: 'resolve refused' } : {});
    return reply(404, {});
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}

const renderScreen = () => render(<PharmacyInventory language="en" onDataMutated={vi.fn()} />);

function fillRestock(name: string, facility?: string) {
  fireEvent.click(screen.getByText(t.addStock));
  if (facility !== undefined) fireEvent.change(screen.getByLabelText(/Facility ID/), { target: { value: facility } });
  fireEvent.change(screen.getByPlaceholderText('e.g. Ciprofloxacin 500mg'), { target: { value: name } });
  const batch = document.querySelector('input[placeholder*="BATCH" i], input[placeholder*="Batch" i], input[placeholder*="LOT" i]') as HTMLInputElement | null;
  if (batch) fireEvent.change(batch, { target: { value: 'B-1' } });
}

describe('PharmacyInventory (stock) DataSource switch', () => {
  beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
  afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

  it('(a) flag OFF: offline inventory is shown, quick adjust uses offlineDb, server stock endpoints never called', async () => {
    const reqs = installApi({ flagOn: false });
    const restock = vi.spyOn(offlineDb, 'restockInventory');
    const decrement = vi.spyOn(offlineDb, 'decrementInventory');
    renderScreen();
    await waitFor(() => expect(reqs.some((r) => r.url.endsWith('/api/v1/platform/api-flags'))).toBe(true));
    expect(screen.queryByText('Server Amoxicillin')).not.toBeInTheDocument();
    fireEvent.click(screen.getAllByTitle('Dispense 1 unit')[0]);
    fireEvent.click(screen.getAllByTitle('Restock 5 units')[0]);
    expect(decrement).toHaveBeenCalledTimes(1);
    expect(restock).toHaveBeenCalledTimes(1);
    expect(reqs.filter((r) => r.url.includes('/orders-medication/'))).toHaveLength(0);
  });

  it('(a) runtime not configured: no network at all', () => {
    const fetchSpy = vi.spyOn(globalThis, 'fetch');
    renderScreen();
    expect(offlineDb.getInventory().length).toBeGreaterThan(0);
    expect(fetchSpy).not.toHaveBeenCalled();
  });

  it('(b) flag ON: lots, summary, shortfalls and movements come from the typed client; receive uses POST with an Idempotency-Key', async () => {
    const reqs = installApi({ flagOn: true });
    const restock = vi.spyOn(offlineDb, 'restockInventory');
    renderScreen();
    expect(await screen.findByText('Server Amoxicillin')).toBeInTheDocument();
    expect(screen.getByText('Low Stock')).toBeInTheDocument();
    expect(await screen.findByTestId('stock-summary')).toHaveTextContent('5');
    expect(await screen.findByText(/MED-9/)).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText('Lot for movements'), { target: { value: 'lot-1' } });
    expect(await screen.findByText('receipt')).toBeInTheDocument();

    fireEvent.click(screen.getByTitle('Restock 5 units'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST')).toBe(true));
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.url).toBe(`${BASE}/api/v1/orders-medication/stock-lots`);
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toMatchObject({ facilityId: 'fac-1', batchNumber: 'SRV-1', quantity: 5 });
    expect(restock).not.toHaveBeenCalled();
  });

  it('(b) flag ON: deduction is refused visibly and never touches the offline store or the server', async () => {
    const reqs = installApi({ flagOn: true });
    const decrement = vi.spyOn(offlineDb, 'decrementInventory');
    renderScreen();
    await screen.findByText('Server Amoxicillin');
    fireEvent.click(screen.getByTitle('Dispense 1 unit'));
    expect(await screen.findByRole('alert')).toHaveTextContent(/Stock deduction is not done from this screen/);
    expect(decrement).not.toHaveBeenCalled();
    expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(0);
  });

  it('(c) flag ON + receive error: visible error, no offline write, retry reuses the Idempotency-Key', async () => {
    const reqs = installApi({ flagOn: true, postStatus: 500 });
    const restock = vi.spyOn(offlineDb, 'restockInventory');
    renderScreen();
    await screen.findByText('Server Amoxicillin');
    fireEvent.click(screen.getByText(t.addStock));
    fireEvent.change(screen.getByLabelText(/Facility ID/), { target: { value: 'fac-1' } });
    fireEvent.change(screen.getByPlaceholderText('e.g. Ciprofloxacin 500mg'), { target: { value: 'Will Fail' } });
    const batchInput = Array.from(document.querySelectorAll('form input')).find((i) => (i as HTMLInputElement).required && (i as HTMLInputElement).value === '' ) as HTMLInputElement;
    fireEvent.change(batchInput, { target: { value: 'B-9' } });
    fireEvent.click(screen.getByText('Add to Van Stock'));
    expect(await screen.findByRole('alert')).toHaveTextContent('server refused the receipt');
    expect(restock).not.toHaveBeenCalled();
    fireEvent.click(screen.getByText('Add to Van Stock'));
    await waitFor(() => expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(2));
    const keys = reqs.filter((r) => r.method === 'POST').map((r) => r.headers['Idempotency-Key']);
    expect(keys[0]).toBe(keys[1]);
    expect(restock).not.toHaveBeenCalled();
  });

  it('(c) flag ON + lots read error: banner and the offline copy (reads only)', async () => {
    installApi({ flagOn: true, getStatus: 500 });
    renderScreen();
    expect((await screen.findAllByRole('alert'))[0]).toHaveTextContent(/Could not load stock from the server/);
    expect(screen.getAllByText(offlineDb.getInventory()[0].name).length).toBeGreaterThan(0);
  });
});
