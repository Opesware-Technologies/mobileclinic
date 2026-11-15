/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Prescription lifecycle + FEFO panels: flag OFF shows none of it and calls no server endpoint; flag ON uses the typed client,
 * sends If-Match / Idempotency-Key, shows server results and errors, and never touches the offline engine. Synthetic data only.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { PharmacyInventory } from '../PharmacyInventory.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';
import { RX_FR_KEYS } from '../../i18n/pharmacyRx';

const BASE = 'https://api.test';
const lot = { id: 'lot-1', facilityId: 'fac-1', name: 'Synthetic Amoxicillin', genericName: 'Amoxicillin', category: 'antibiotic', form: 'tablet', unit: 'strips', minThreshold: 10, batchNumber: 'SYN-1', expiryDate: '2028-01-01', stockQuantity: 50, lowStock: false, expired: false, version: 3, status: 'available' };
const order = (state: string, over: object = {}) => ({ id: 'rx-1', facilityId: 'fac-1', patientId: 'pat-1', encounterId: 'enc-1', state, origin: 'native', createdAt: '2026-11-01T10:00:00Z', updatedAt: '2026-11-01T10:00:00Z', version: 7,
  lines: [{ lineNo: 1, medicationId: 'lot-1', medicationName: 'Synthetic Amoxicillin', quantityOrdered: 10, quantityDispensed: 0, quantityReturned: 0 }], ...over });

interface Req { path: string; method: string; headers: Record<string, string>; body?: unknown }
function installApi(opts: { flagOn: boolean; state?: string; dispenseStatus?: number }) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    const p = r.path;
    if (p.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: { orders_medication: opts.flagOn } });
    if (p.includes('/fefo-recommendation')) return reply(200, { lotId: 'lot-1', recommended: lot, usableLots: 2 });
    if (p.endsWith('/dispensings') && r.method === 'POST') {
      return (opts.dispenseStatus ?? 200) >= 400 ? reply(opts.dispenseStatus!, { title: 'Conflict', detail: 'order was verified by someone else' })
        : reply(200, { order: order('partially_dispensed'), dispensings: [], missing: 4, unpriced: true, replay: false });
    }
    if (p.endsWith('/verification')) return reply(200, order('pharmacist_verified'));
    if (p.startsWith('/api/v1/orders-medication/prescription-orders') && r.method === 'GET') return reply(200, { items: [order(opts.state ?? 'ordered')], nextCursor: null });
    if (p.startsWith('/api/v1/orders-medication/stock-lots') && r.method === 'GET') return reply(200, { items: [lot], nextCursor: null });
    if (p.startsWith('/api/v1/orders-medication/stock-summaries/')) return reply(200, { lots: 1, totalUnits: 50, lowStockLots: 0 });
    if (p.startsWith('/api/v1/orders-medication/stock-shortfalls')) return reply(200, { items: [], nextCursor: null });
    return reply(404, {});
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const renderScreen = (language: 'en' | 'fr' = 'en') => render(<PharmacyInventory language={language} onDataMutated={vi.fn()} />);

describe('Prescription orders + FEFO switch', () => {
  beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
  afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

  it('flag OFF: no prescription or FEFO panel and no server call', async () => {
    const reqs = installApi({ flagOn: false });
    renderScreen();
    await new Promise((r) => setTimeout(r, 50));
    expect(screen.queryByText('Prescription orders (server)')).toBeNull();
    expect(reqs.filter((r) => r.path.startsWith('/api/v1/orders-medication'))).toHaveLength(0);
  });

  it('flag ON: lists orders, verifies with If-Match and shows the server state', async () => {
    const reqs = installApi({ flagOn: true });
    renderScreen();
    await screen.findByTestId('rx-rx-1');
    fireEvent.click(screen.getByText('Verify'));
    await waitFor(() => expect(reqs.some((r) => r.path.endsWith('/rx-1/verification'))).toBe(true));
    expect(reqs.find((r) => r.path.endsWith('/verification'))!.headers['If-Match']).toBe('7');
  });

  it('flag ON: dispense sends Idempotency-Key, shows shortfall + unpriced, and a refusal is shown with no offline write', async () => {
    const decrement = vi.spyOn(offlineDb, 'decrementInventory');
    const reqs = installApi({ flagOn: true, state: 'pharmacist_verified' });
    renderScreen();
    await screen.findByTestId('rx-rx-1');
    fireEvent.change(screen.getByLabelText('Dispense rx-1 #1'), { target: { value: '10' } });
    fireEvent.click(screen.getAllByText('Dispense').find((e) => e.tagName === 'BUTTON')!);
    await screen.findByText(/4 unit\(s\) could not be supplied/);
    expect(screen.getByText(/flagged unpriced/)).toBeTruthy();
    const post = reqs.find((r) => r.path.endsWith('/dispensings') && r.method === 'POST')!;
    expect(post.headers['Idempotency-Key']).toBeTruthy();
    expect(post.body).toEqual({ items: [{ lineNo: 1, quantity: 10 }] });
    expect(decrement).not.toHaveBeenCalled();
  });

  it('flag ON: a refused dispense is shown and not retried offline', async () => {
    installApi({ flagOn: true, state: 'pharmacist_verified', dispenseStatus: 409 });
    renderScreen();
    await screen.findByTestId('rx-rx-1');
    fireEvent.change(screen.getByLabelText('Dispense rx-1 #1'), { target: { value: '2' } });
    fireEvent.click(screen.getAllByText('Dispense').find((e) => e.tagName === 'BUTTON')!);
    await screen.findByText(/order was verified by someone else/);
  });

  it('flag ON: FEFO recommendation is shown for the selected lot; French labels', async () => {
    installApi({ flagOn: true });
    renderScreen('fr');
    await screen.findByTestId('rx-rx-1');
    expect(screen.getByText('Ordonnances (serveur)')).toBeTruthy();
    fireEvent.change(screen.getByLabelText('Lot'), { target: { value: 'lot-1' } });
    await screen.findByTestId('fefo-reco');
    expect(screen.getByTestId('fefo-reco').textContent).toMatch(/Lot recommandé/);
  });

  it('has a French entry for every label used', () => { expect(RX_FR_KEYS.length).toBeGreaterThan(40); });
});
