/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * One-click "set price" (D615): any screen that finds an item unpriced calls requestSetPrice(); App opens the Prices and setup screen
 * focused on that category. A DOM event keeps the three billing screens free of prop drilling.
 */
import type { PriceCategory } from './priceBook.ts';

export const SET_PRICE_EVENT = 'mc:set-price';
let focus: PriceCategory | null = null;

export function requestSetPrice(category?: PriceCategory): void {
  focus = category ?? null;
  if (typeof window !== 'undefined') window.dispatchEvent(new CustomEvent(SET_PRICE_EVENT, { detail: { category: category ?? null } }));
}
export function consumePriceFocus(): PriceCategory | null { const f = focus; focus = null; return f; }
