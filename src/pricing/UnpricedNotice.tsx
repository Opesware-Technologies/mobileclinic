/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Inline UNPRICED marker with a one-click "Set price" (D615). Never shows a number.
 */
import React from 'react';
import { AlertTriangle } from 'lucide-react';
import { prT } from '../i18n/pricingScreens';
import { requestSetPrice } from './setPriceNavigation.ts';
import type { PriceCategory } from './priceBook.ts';

export const UnpricedNotice: React.FC<{ item: string; category?: PriceCategory; language?: string; compact?: boolean }> = ({ item, category, language, compact }) => {
  const t = prT(language);
  return (
    <span role="status" data-testid="unpriced-notice" className="inline-flex flex-wrap items-center gap-1.5 text-amber-800 dark:text-amber-300 text-[11px]">
      <AlertTriangle className="w-3 h-3" aria-hidden="true" />
      <strong>{t('UNPRICED')}</strong>
      {!compact && <span>{t('No price is set for {item}. Nothing is assumed: set the clinic price first.').replace('{item}', item)}</span>}
      <button type="button" onClick={() => requestSetPrice(category)} className="px-2 py-0.5 rounded border border-amber-400 font-semibold hover:bg-amber-50 dark:hover:bg-amber-950 cursor-pointer">{t('Set price')}</button>
    </span>
  );
};
