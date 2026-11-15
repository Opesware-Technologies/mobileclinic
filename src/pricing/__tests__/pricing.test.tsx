/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * D610-D616: no hardcoded prices. Price lookup, unpriced rendering, the readiness checklist, CSV preview, the Prices and setup screen
 * (offline path) and the demo-seed gate. Every price below is made up by the test itself.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { buildPriceBook, lookupPrice, lookupItemPrice, lineFromEntry, lineTotal, lineIsPriced, type TariffLike } from '../priceBook.ts';
import { computeReadiness } from '../pricingReadiness.ts';
import { previewPricesCsv, exportPricesCsv } from '../priceCsv.ts';
import { UnpricedNotice } from '../UnpricedNotice.tsx';
import { SET_PRICE_EVENT, consumePriceFocus } from '../setPriceNavigation.ts';
import { PricesAndSetup } from '../../components/PricesAndSetup.tsx';
import { HospitalRevenueHub } from '../../components/HospitalRevenueHub.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { setDemoSeedOverride, isDemoSeedEnabled } from '../../db/demoMode.ts';

const t = (id: string, category: string, code: string, name: string, price: number | null): TariffLike => ({ id, category, minsanteTariffCode: code, name, standardPriceXaf: price });
const sample = () => buildPriceBook([
  t('1', 'consultation', 'C-1', 'Test Consultation', 111),
  t('2', 'laboratory', 'L-1', 'Test Malaria RDT', 222),
  t('3', 'laboratory', 'L-2', 'Test Blood Count', 333),
  t('4', 'pharmacy', 'P-1', 'Flat Dispensing', 444),
  t('5', 'procedure', 'X-1', 'Unpriced thing', null),
  t('6', 'weird', 'W-1', 'Unknown category', 5),
], 'local');

describe('price lookup', () => {
  it('leaves out tariffs with no valid price or an unknown category', () => {
    expect(sample().entries.map((e) => e.code)).toEqual(['C-1', 'L-1', 'L-2', 'P-1']);
  });
  it('answers unpriced, never a number, when a category has no tariff', () => {
    const r = lookupPrice(sample(), 'inpatient_bed');
    expect(r).toEqual({ status: 'unpriced', category: 'inpatient_bed', reason: 'no_tariff' });
    expect(lookupPrice(buildPriceBook([], 'local'), 'consultation').status).toBe('unpriced');
  });
  it('finds a price by category, by code and by item name', () => {
    expect(lookupPrice(sample(), 'consultation')).toMatchObject({ status: 'priced', priceXaf: 111 });
    expect(lookupPrice(sample(), 'laboratory', { code: 'L-2' })).toMatchObject({ priceXaf: 333 });
    expect(lookupPrice(sample(), 'laboratory', { code: 'NOPE' }).status).toBe('unpriced');
    expect(lookupItemPrice(sample(), 'laboratory', 'malaria rdt')).toMatchObject({ priceXaf: 222 });
    expect(lookupItemPrice(sample(), 'pharmacy', 'Anything')).toMatchObject({ priceXaf: 444 }); // single flat tariff
  });
  it('refuses to guess when several tariffs exist and none matches the name', () => {
    expect(lookupItemPrice(sample(), 'laboratory', 'Hemoglobin').status).toBe('unpriced');
  });
  it('draft lines without a price are unpriced and total zero', () => {
    expect(lineIsPriced({ unitPrice: null })).toBe(false);
    expect(lineTotal(3, null)).toBe(0);
    const line = lineFromEntry(sample().entries[0], 'x', 2);
    expect(line).toMatchObject({ unitPrice: 111, total: 222, category: 'consultation' });
  });
});

describe('readiness checklist', () => {
  it('flags every missing group and counts unpriced catalogue items', () => {
    const items = computeReadiness({
      book: sample(),
      catalogue: [
        { kind: 'lab_test', code: 'a', name: 'A', tariffCode: 'L-1' },
        { kind: 'lab_test', code: 'b', name: 'B', tariffCode: null },
        { kind: 'medication', code: 'm', name: 'M', tariffCode: 'ZZZ' },
      ],
      wardCount: 2,
    });
    const by = Object.fromEntries(items.map((i) => [i.key, i]));
    expect(by.consultations.status).toBe('ok');
    expect(by.procedures.status).toBe('missing');
    expect(by.lab_tests).toMatchObject({ status: 'missing', total: 2, unpriced: 1 });
    expect(by.drugs).toMatchObject({ status: 'missing', total: 1, unpriced: 1 });
    expect(by.bed_days).toMatchObject({ status: 'missing', unpriced: 2 });
    expect(by.packages.status).toBe('not_tracked');
    expect(by.insurance_price_lists.status).toBe('not_tracked');
  });
});

describe('CSV preview', () => {
  const book = sample();
  it('accepts, classifies and rejects rows with reasons', () => {
    const csv = ['category,code,name,priceXaf', 'consultation,C-1,Test Consultation,111', 'consultation,C-1,Dup,5', 'laboratory,L-1,Test Malaria RDT,999',
      'pharmacy,P-9,New Drug,12', 'pharmacy,P-8,No price,', 'pharmacy,P-7,Decimal,1.5', 'bogus,P-6,Bad cat,1'].join('\n');
    const p = previewPricesCsv(csv, book);
    expect(p.counts).toEqual({ create: 1, update: 1, unchanged: 1, rejected: 4 });
    expect(p.rejected.map((r) => r.reason).join('|')).toMatch(/duplicate code C-1/);
    expect(p.rejected.map((r) => r.reason).join('|')).toMatch(/never guessed/);
    expect(p.accepted.find((r) => r.code === 'L-1')).toMatchObject({ action: 'update', previousPriceXaf: 222 });
  });
  it('rejects a bad header and server-side new rows without a ledger account', () => {
    expect(previewPricesCsv('a,b\n1,2', book).rejected[0].reason).toMatch(/Header/);
    const p = previewPricesCsv('category,code,name,priceXaf\npharmacy,P-9,New,12', book, { requireLedgerForNew: true });
    expect(p.counts.rejected).toBe(1);
  });
  it('export then import round-trips as unchanged', () => {
    const p = previewPricesCsv(exportPricesCsv(book), book);
    expect(p.counts).toEqual({ create: 0, update: 0, unchanged: 4, rejected: 0 });
  });
});

describe('UnpricedNotice', () => {
  it('shows UNPRICED and a one-click set price that requests the right category', () => {
    const seen: unknown[] = [];
    const h = (e: Event) => seen.push((e as CustomEvent).detail);
    window.addEventListener(SET_PRICE_EVENT, h);
    render(<UnpricedNotice item="the bed-day" category="inpatient_bed" />);
    expect(screen.getByText('UNPRICED')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Set price' }));
    window.removeEventListener(SET_PRICE_EVENT, h);
    expect(seen).toEqual([{ category: 'inpatient_bed' }]);
    expect(consumePriceFocus()).toBe('inpatient_bed');
  });
});

describe('demo seed gate and the offline Prices and setup screen', () => {
  beforeEach(() => { window.localStorage.clear(); });
  afterEach(() => { setDemoSeedOverride(null); vi.restoreAllMocks(); });

  it('a real tenant (demo seed off) starts with NO tariffs, invoices or payments', () => {
    setDemoSeedOverride(false);
    expect(isDemoSeedEnabled()).toBe(false);
    offlineDb.resetToDefault();
    expect(offlineDb.getTariffPricing()).toEqual([]);
    expect(offlineDb.getInvoices()).toEqual([]);
    expect(offlineDb.getPayments()).toEqual([]);
  });

  it('demo mode still loads the sample tariffs', () => {
    setDemoSeedOverride(true);
    offlineDb.resetToDefault();
    expect(offlineDb.getTariffPricing().length).toBeGreaterThan(0);
  });

  it('screen: checklist shows missing, a saved price clears it', async () => {
    setDemoSeedOverride(false);
    offlineDb.resetToDefault();
    render(<PricesAndSetup role="admin" />);
    expect(screen.getByTestId('check-consultations')).toHaveAttribute('data-status', 'missing');
    fireEvent.click(screen.getByRole('button', { name: 'Add a row' }));
    fireEvent.change(screen.getByLabelText('Code'), { target: { value: 'MY-CONS' } });
    fireEvent.change(screen.getByLabelText('Name'), { target: { value: 'My consultation' } });
    fireEvent.change(screen.getByLabelText('Price (XAF) MY-CONS'), { target: { value: '777' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save all prices' }));
    await waitFor(() => expect(screen.getByTestId('check-consultations')).toHaveAttribute('data-status', 'ok'));
    expect(offlineDb.getTariffPricing()[0]).toMatchObject({ minsanteTariffCode: 'MY-CONS', standardPriceXaf: 777 });
  });

  it('screen: rejects a decimal price and French labels render', () => {
    setDemoSeedOverride(false);
    offlineDb.resetToDefault();
    render(<PricesAndSetup role="admin" language="fr" />);
    expect(screen.getByText('Tarifs et configuration')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Ajouter une ligne' }));
    fireEvent.change(screen.getByLabelText('Code'), { target: { value: 'X' } });
    fireEvent.change(screen.getByLabelText('Nom'), { target: { value: 'X' } });
    fireEvent.change(screen.getByLabelText(/Prix \(XAF\) X/), { target: { value: '1.5' } });
    fireEvent.click(screen.getByRole('button', { name: 'Enregistrer tous les prix' }));
    expect(screen.getByRole('alert')).toBeInTheDocument();
    expect(offlineDb.getTariffPricing()).toEqual([]);
  });

  it('screen: CSV preview lists accepted and rejected rows and apply is gated on a preview', async () => {
    setDemoSeedOverride(false);
    offlineDb.resetToDefault();
    render(<PricesAndSetup role="admin" />);
    const apply = screen.getByRole('button', { name: 'Apply accepted rows' });
    expect(apply).toBeDisabled();
    fireEvent.change(screen.getByLabelText(/Paste CSV/), { target: { value: 'category,code,name,priceXaf\nconsultation,Q-1,Q one,50\nconsultation,Q-2,Q two,' } });
    fireEvent.click(screen.getByRole('button', { name: 'Preview' }));
    expect(screen.getByTestId('csv-preview')).toHaveTextContent('Accepted: 1');
    expect(screen.getAllByTestId('csv-rejected')).toHaveLength(1);
    fireEvent.click(screen.getByRole('button', { name: 'Apply accepted rows' }));
    await waitFor(() => expect(offlineDb.getTariffPricing().map((x) => x.minsanteTariffCode)).toEqual(['Q-1']));
  });

  it('screen: a non-admin cannot edit', () => {
    setDemoSeedOverride(false);
    offlineDb.resetToDefault();
    render(<PricesAndSetup role="clinician" />);
    expect(screen.queryByRole('button', { name: 'Save all prices' })).toBeNull();
  });

  it('invoice builder: with no clinic price the screen says UNPRICED and issues nothing; no number is pre-filled', () => {
    setDemoSeedOverride(false);
    offlineDb.resetToDefault();
    render(<HospitalRevenueHub language="en" />);
    fireEvent.click(screen.getByRole('button', { name: /Create Itemized Invoice/ }));
    expect(screen.getAllByTestId('unpriced-notice').length).toBeGreaterThan(0);
    expect(screen.getByRole('button', { name: /Issue Itemized Invoice/ })).toBeDisabled();
    fireEvent.click(screen.getByRole('button', { name: 'Add a blank line' }));
    expect(screen.getByRole('alert')).toHaveTextContent(/no price/);
    expect(screen.getByRole('button', { name: /Issue Itemized Invoice/ })).toBeDisabled();
  });

  it('SaaS tab: no plan price is shown unless the platform administrator configured one', () => {
    setDemoSeedOverride(false);
    offlineDb.resetToDefault();
    render(<HospitalRevenueHub language="en" />);
    fireEvent.click(screen.getByRole('button', { name: /SaaS|Platform/i }));
    expect(screen.getAllByTestId('plan-price-unset').length).toBe(3);
  });
});
