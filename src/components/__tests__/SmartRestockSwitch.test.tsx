/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Smart Dashboard quick restock (api.orders_medication, D225): (a) OFF => offline restockInventory, no stock request;
 * (b) ON => server receive (POST stock-lots) with an Idempotency-Key, reused on retry; (c) receive error visible, no offline write.
 * Quantity rule max(100, 2 x threshold) is the existing TypeScript rule, unchanged.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { PharmacyInventory } from '../PharmacyInventory.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
const LOTS = '/api/v1/orders-medication/stock-lots';
const lot = {
  id: 'lot-1', facilityId: 'fac-1', name: 'Server Amoxicillin', genericName: 'Amoxicillin', category: 'antibiotic', form: 'tablet', unit: 'strips',
  minThreshold: 10, batchNumber: 'SRV-1', expiryDate: '2028-01-01', stockQuantity: 5, lowStock: true, expired: false, version: 1,
};
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
function installApi(flagOn: boolean, postStatus = 201) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: { orders_medication: flagOn } });
    if (r.path === LOTS && r.method === 'POST') return postStatus >= 400 ? reply(postStatus, { title: 'ERR', status: postStatus, detail: 'receipt refused' }) : reply(201, { ...lot, stockQuantity: 105 });
    if (r.path.startsWith(LOTS)) return reply(200, { items: [lot], nextCursor: null });
    if (r.path.startsWith('/api/v1/orders-medication/stock-summaries/')) return reply(200, { lots: 1, totalUnits: 5, lowStockLots: 1 });
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const openDashboard = () => fireEvent.click(screen.getByRole('tab', { name: 'Dashboard' }));
const posts = (reqs: Req[]) => reqs.filter((r) => r.method === 'POST' && r.path === LOTS);

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('Smart Dashboard quick restock', () => {
  it('(a) OFF: offline restock, no stock request', async () => {
    const reqs = installApi(false);
    const spy = vi.spyOn(offlineDb, 'restockInventory');
    render(<PharmacyInventory language="en" onDataMutated={vi.fn()} />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    openDashboard();
    fireEvent.click(screen.getAllByText('+ Restock CENAME Lot')[0]);
    expect(spy).toHaveBeenCalledTimes(1);
    expect(reqs.filter((r) => r.path.startsWith('/api/v1/orders-medication'))).toHaveLength(0);
  });

  it('(b) ON: server receive with Idempotency-Key and the existing quantity rule', async () => {
    const reqs = installApi(true);
    const spy = vi.spyOn(offlineDb, 'restockInventory');
    render(<PharmacyInventory language="en" onDataMutated={vi.fn()} />);
    expect(await screen.findByText('Server Amoxicillin')).toBeInTheDocument();
    openDashboard();
    fireEvent.click(screen.getByText('+ Restock CENAME Lot'));
    await waitFor(() => expect(posts(reqs)).toHaveLength(1));
    expect(posts(reqs)[0].headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(posts(reqs)[0].body).toMatchObject({ facilityId: 'fac-1', batchNumber: 'SRV-1', quantity: 100 });
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) ON + receive error: visible, no offline write, retry reuses the key', async () => {
    const reqs = installApi(true, 503);
    const spy = vi.spyOn(offlineDb, 'restockInventory');
    render(<PharmacyInventory language="en" onDataMutated={vi.fn()} />);
    expect(await screen.findByText('Server Amoxicillin')).toBeInTheDocument();
    openDashboard();
    fireEvent.click(screen.getByText('+ Restock CENAME Lot'));
    expect(await screen.findByText(/Stock was not received/)).toBeInTheDocument();
    fireEvent.click(screen.getByText('+ Restock CENAME Lot'));
    await waitFor(() => expect(posts(reqs)).toHaveLength(2));
    expect(posts(reqs)[0].headers['Idempotency-Key']).toBe(posts(reqs)[1].headers['Idempotency-Key']);
    expect(spy).not.toHaveBeenCalled();
  });
});
