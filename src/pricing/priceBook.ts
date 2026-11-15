/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * The clinic's price book (D610-D619). NO PRICE LIVES IN THIS FILE OR ANYWHERE IN THE UI CODE: every price is read from the clinic's own
 * tariff list (server: GET /tariff-prices; offline: the local tariff store) which the clinic maintains on the "Prices and setup" screen
 * or in the Clinic catalogue. If an item has no configured price the lookup answers UNPRICED and callers must show that, never a default.
 */
import type { InvoiceLine } from '../types/index.ts';

export const PRICE_CATEGORIES = ['consultation', 'laboratory', 'pharmacy', 'inpatient_bed', 'procedure'] as const;
export type PriceCategory = (typeof PRICE_CATEGORIES)[number];

export interface PriceEntry {
  id: string;
  code: string;
  name: string;
  category: PriceCategory;
  /** Whole XAF. */
  priceXaf: number;
}

export interface PriceBook {
  entries: PriceEntry[];
  source: 'server' | 'local';
}

export const EMPTY_PRICE_BOOK: PriceBook = { entries: [], source: 'local' };

/** Minimal shape shared by the server TariffPrice and the local TariffPriceItem. */
export interface TariffLike {
  id: string;
  category: string;
  minsanteTariffCode: string;
  name: string;
  standardPriceXaf: number | null | undefined;
}

const isCategory = (c: string): c is PriceCategory => (PRICE_CATEGORIES as readonly string[]).includes(c);
export const isWholeXaf = (n: unknown): n is number => typeof n === 'number' && Number.isInteger(n) && n >= 0;

/** Tariffs without a valid whole price, or of an unknown category, are NOT priced and are left out. Sorted by code for a stable choice. */
export function buildPriceBook(tariffs: TariffLike[], source: PriceBook['source']): PriceBook {
  const entries: PriceEntry[] = [];
  for (const t of tariffs) {
    if (!isCategory(t.category) || !isWholeXaf(t.standardPriceXaf)) continue;
    entries.push({ id: t.id, code: t.minsanteTariffCode, name: t.name, category: t.category, priceXaf: t.standardPriceXaf });
  }
  entries.sort((a, b) => a.code.localeCompare(b.code));
  return { entries, source };
}

export type PriceLookup =
  | { status: 'priced'; entry: PriceEntry; priceXaf: number }
  | { status: 'unpriced'; category: PriceCategory; reason: 'no_tariff' | 'unknown_code' };

export const entriesIn = (book: PriceBook, category: PriceCategory): PriceEntry[] => book.entries.filter((e) => e.category === category);

/**
 * Price for a category, or for one specific tariff (by id or code) when the caller knows which one. Without a specific tariff the first
 * configured tariff of the category (by code) is used and the caller must show its name so the choice is visible.
 */
export function lookupPrice(book: PriceBook, category: PriceCategory, pick?: { id?: string; code?: string }): PriceLookup {
  const list = entriesIn(book, category);
  if (pick?.id || pick?.code) {
    const hit = list.find((e) => (pick.id && e.id === pick.id) || (pick.code && e.code === pick.code));
    return hit ? { status: 'priced', entry: hit, priceXaf: hit.priceXaf } : { status: 'unpriced', category, reason: 'unknown_code' };
  }
  return list.length ? { status: 'priced', entry: list[0], priceXaf: list[0].priceXaf } : { status: 'unpriced', category, reason: 'no_tariff' };
}

/**
 * Price for a named item (a lab test, a drug) in a category: the tariff whose name contains / is contained in the item name, else the ONLY tariff
 * of the category (a flat clinic tariff). Several tariffs and no name match is ambiguous and answers UNPRICED: a price is never picked at random.
 */
export function lookupItemPrice(book: PriceBook, category: PriceCategory, itemName: string): PriceLookup {
  const list = entriesIn(book, category);
  const n = itemName.trim().toLowerCase();
  const hit = n ? list.find((e) => { const en = e.name.toLowerCase(); return en === n || en.includes(n) || n.includes(en); }) : undefined;
  if (hit) return { status: 'priced', entry: hit, priceXaf: hit.priceXaf };
  if (list.length === 1) return { status: 'priced', entry: list[0], priceXaf: list[0].priceXaf };
  return { status: 'unpriced', category, reason: list.length ? 'unknown_code' : 'no_tariff' };
}

export function findEntry(book: PriceBook, id: string): PriceEntry | undefined { return book.entries.find((e) => e.id === id); }

/** Billing line category used by invoices for a tariff category. */
export function billingCategory(c: PriceCategory): InvoiceLine['category'] {
  return c === 'laboratory' ? 'lab' : c === 'inpatient_bed' ? 'bed' : c;
}

/** An invoice line that carries no price yet: unitPrice null. Callers must block issuing until a price exists. */
export interface DraftLine extends Omit<InvoiceLine, 'unitPrice' | 'total'> {
  unitPrice: number | null;
  total: number;
  tariffId?: string;
}

export const lineIsPriced = (l: { unitPrice: number | null }): boolean => isWholeXaf(l.unitPrice);
export const lineTotal = (quantity: number, unitPrice: number | null): number => (isWholeXaf(unitPrice) ? Number(quantity) * unitPrice : 0);

export function lineFromEntry(entry: PriceEntry, id: string, quantity = 1, description?: string): DraftLine {
  return { id, description: description ?? entry.name, quantity, unitPrice: entry.priceXaf, total: quantity * entry.priceXaf, category: billingCategory(entry.category), tariffId: entry.id };
}

export const formatXaf = (n: number): string => `${n.toLocaleString('en-US')} XAF`;
