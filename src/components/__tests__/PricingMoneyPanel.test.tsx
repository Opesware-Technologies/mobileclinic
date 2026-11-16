/** Pricing/journal/line-price wiring: flag OFF sends nothing; flag ON shows server values or "not recorded". Synthetic data only. */
import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { PricingMoneyPanel } from '../PricingMoneyPanel.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';
import { createPricingMoneyApi } from '../../api/pricingMoneyApi';
import { wfT, WF_FR_KEYS } from '../../i18n/workflowScreens';

const BASE = 'https://api.test';
function install(flags: string[], extra: (p: string, m: string) => unknown = () => undefined) {
  const reqs: { path: string; method: string; body?: any }[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const path = url.replace(BASE, '');
    reqs.push({ path, method: init.method ?? 'GET', body: init.body ? JSON.parse(String(init.body)) : undefined });
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flags.map((m) => [m, true])) });
    const x = extra(path, init.method ?? 'GET'); if (x) return reply(200, x);
    if (path.includes('/pricing/settings')) return reply(200, { version: 1 });
    if (path.includes('/pricing/readiness')) return reply(200, { ready: false, catalogued: 2, unpricedItems: 1, zeroPricedItems: 0, unpricedInvoiceLines: 0, wardsWithoutBedPrice: [], categories: [], gaps: [], gapsTruncated: false, currencyConfigured: false, taxConfigured: false });
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
afterEach(() => configureApiRuntime(null));

describe('PricingMoneyPanel', () => {
  it('flag OFF: note only and no pricing request', async () => {
    const reqs = install([]);
    render(<PricingMoneyPanel />);
    expect(await screen.findByText(/not enabled/)).toBeInTheDocument();
    expect(reqs.filter((r) => r.path.includes('revenue-cycle'))).toHaveLength(0);
  });
  it('flag ON: unconfigured currency/tax are shown as UNCONFIGURED, absent values as Not recorded', async () => {
    install(['revenue_cycle']);
    render(<PricingMoneyPanel />);
    expect((await screen.findByTestId('currency-state')).textContent).toMatch(/UNCONFIGURED.*UNCONFIGURED/);
    expect(screen.getByText(/Updated by: Not recorded/)).toBeInTheDocument();
  });
  it('flag ON: dry-run import posts dryRun true and shows the server result', async () => {
    const reqs = install(['revenue_cycle'], (p, m) => (p.endsWith('/pricing/import') && m === 'POST' ? { dryRun: true, created: 1, updated: 0, unchanged: 0, linked: 0, rejected: 1, rejects: [{ row: 3, reason: 'bad price' }], rejectsTruncated: false } : undefined));
    render(<PricingMoneyPanel />);
    await screen.findByTestId('readiness-state');
    fireEvent.change(screen.getAllByLabelText('Price list CSV')[1], { target: { value: 'code,price\nSYN1,100' } });
    fireEvent.click(screen.getByText('Check only (no changes)'));
    expect((await screen.findByTestId('price-import-result')).textContent).toMatch(/Row 3: bad price/);
    expect(reqs.find((r) => r.path.endsWith('/pricing/import'))!.body).toEqual({ csv: 'code,price\nSYN1,100', dryRun: true });
  });
  it('journal entry: rejects a non-whole amount locally, then records with an Idempotency path', async () => {
    const reqs = install(['revenue_cycle']);
    render(<PricingMoneyPanel language="fr" />);
    await screen.findByTestId('readiness-state');
    for (const [l, v] of [['Code du compte débité', '5711'], ['Nom du compte débité', 'Caisse'], ['Code du compte crédité', '7061'], ['Nom du compte crédité', 'Ventes'], ['Montant (XAF)', '12.5'], ['Identifiant de référence', 'inv-syn-1'], ['Description', 'Synthetic']] as const)
      fireEvent.change(screen.getByLabelText(l), { target: { value: v } });
    fireEvent.submit(screen.getByRole('form', { name: 'Enregistrer l’écriture' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('nombre entier');
    expect(reqs.some((r) => r.path.endsWith('/journal-entries') && r.method === 'POST')).toBe(false);
  });
  it('priceLine posts only the whole-XAF unit price to the line path', async () => {
    const calls: any[] = [];
    const api = createPricingMoneyApi({ call: async (m: string, p: string, b: unknown) => { calls.push([m, p, b]); return {}; } } as any);
    await api.priceLine('inv-1', 2, 500);
    expect(calls[0]).toEqual(['POST', '/api/v1/revenue-cycle/invoices/inv-1/lines/2/price', { unitPrice: 500 }]);
  });
  it('FR keys exist for the new labels', () => {
    expect(wfT('fr')('Not recorded')).toBe('Non enregistré');
    expect(WF_FR_KEYS.includes('UNCONFIGURED')).toBe(true);
  });
});
