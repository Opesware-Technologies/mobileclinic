/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * "What is not priced yet" checklist (D613), computed client-side from the clinic's own catalogue and tariffs. When the backend readiness
 * endpoint is on main, replace computeReadiness's input loading (see PricesAndSetup) and keep this shape.
 */
import { PRICE_CATEGORIES, type PriceBook, type PriceCategory } from './priceBook.ts';

export type ReadinessKey = 'consultations' | 'procedures' | 'lab_tests' | 'imaging' | 'drugs' | 'bed_days' | 'packages' | 'insurance_price_lists';

export interface CatalogueLike { kind: string; code: string; name: string; tariffCode?: string | null; active?: boolean }
export interface ReadinessInput { book: PriceBook; catalogue: CatalogueLike[]; wardCount: number }

export interface ReadinessItem {
  key: ReadinessKey;
  /** 'ok' = nothing missing, 'missing' = something is not priced, 'not_tracked' = no data source yet. */
  status: 'ok' | 'missing' | 'not_tracked';
  total: number;
  unpriced: number;
  /** Which editor fixes it. */
  fix: { tab: 'prices-setup' | 'catalogue'; category?: PriceCategory };
}

const pricedCodes = (book: PriceBook) => new Set(book.entries.map((e) => e.code.toLowerCase()));

function fromCatalogue(kind: string, input: ReadinessInput): { total: number; unpriced: number } {
  const codes = pricedCodes(input.book);
  const items = input.catalogue.filter((c) => c.kind === kind && c.active !== false);
  return { total: items.length, unpriced: items.filter((c) => !c.tariffCode || !codes.has(String(c.tariffCode).toLowerCase())).length };
}

export function computeReadiness(input: ReadinessInput): ReadinessItem[] {
  const count = (c: PriceCategory) => input.book.entries.filter((e) => e.category === c).length;
  const tariffOnly = (key: ReadinessKey, c: PriceCategory): ReadinessItem => ({ key, status: count(c) > 0 ? 'ok' : 'missing', total: count(c), unpriced: count(c) > 0 ? 0 : 1, fix: { tab: 'prices-setup', category: c } });
  const viaCatalogue = (key: ReadinessKey, kind: string, c: PriceCategory): ReadinessItem => {
    const { total, unpriced } = fromCatalogue(kind, input);
    // Catalogue items drive the count when the clinic keeps a catalogue; otherwise fall back to "is there any tariff of this kind".
    if (total === 0) return tariffOnly(key, c);
    return { key, status: unpriced ? 'missing' : 'ok', total, unpriced, fix: { tab: 'catalogue', category: c } };
  };
  const beds = count('inpatient_bed');
  return [
    tariffOnly('consultations', 'consultation'),
    tariffOnly('procedures', 'procedure'),
    viaCatalogue('lab_tests', 'lab_test', 'laboratory'),
    { ...viaCatalogue('imaging', 'imaging', 'procedure') },
    viaCatalogue('drugs', 'medication', 'pharmacy'),
    { key: 'bed_days', status: input.wardCount === 0 || beds > 0 ? 'ok' : 'missing', total: input.wardCount, unpriced: input.wardCount > 0 && beds === 0 ? input.wardCount : 0, fix: { tab: 'prices-setup', category: 'inpatient_bed' } },
    { key: 'packages', status: 'not_tracked', total: 0, unpriced: 0, fix: { tab: 'prices-setup' } },
    { key: 'insurance_price_lists', status: 'not_tracked', total: 0, unpriced: 0, fix: { tab: 'prices-setup' } },
  ];
}

export const readinessMissingCount = (items: ReadinessItem[]): number => items.filter((i) => i.status === 'missing').length;
export const ALL_CATEGORIES = PRICE_CATEGORIES;
