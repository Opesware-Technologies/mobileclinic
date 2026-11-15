/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Thin data layer for the price book (D612). Server mode (api.revenue_cycle ON): GET /tariff-prices through the existing workflow client.
 * Offline / flag OFF / server unreachable: the local tariff store. Swap the loaders here when the dedicated readiness endpoints land.
 */
import { useCallback, useEffect, useMemo, useState } from 'react';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useModuleApi } from '../api/moduleSource';
import { collectAll } from '../api/apiCommon';
import { createWorkflowApi, type WorkflowApi } from '../api/workflowApi';
import { buildPriceBook, EMPTY_PRICE_BOOK, type PriceBook } from './priceBook.ts';

export const loadLocalPriceBook = (): PriceBook => buildPriceBook(offlineDb.getTariffPricing(), 'local');

export async function loadServerPriceBook(api: WorkflowApi): Promise<PriceBook> {
  const rows = await collectAll((cursor) => api.listTariffs({ cursor, limit: 200 }));
  return buildPriceBook(rows, 'server');
}

export interface UsePriceBook { book: PriceBook; loading: boolean; error: string | null; api: WorkflowApi | null; refresh: () => void }

export function usePriceBook(version = 0): UsePriceBook {
  const api = useModuleApi('revenue_cycle', createWorkflowApi);
  const [tick, setTick] = useState(0);
  const [server, setServer] = useState<PriceBook | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    if (!api) { setServer(null); setError(null); setLoading(false); return; }
    let live = true; setLoading(true);
    loadServerPriceBook(api).then(
      (b) => { if (live) { setServer(b); setError(null); setLoading(false); } },
      (e) => { if (live) { setServer(null); setError(e instanceof Error ? e.message : 'The price list could not be loaded.'); setLoading(false); } },
    );
    return () => { live = false; };
  }, [api, tick]);
  const refresh = useCallback(() => setTick((n) => n + 1), []);
  // Offline copy: used when there is no API, and as a visible fallback when the server read failed.
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const local = useMemo(() => (api && !error ? EMPTY_PRICE_BOOK : loadLocalPriceBook()), [api, error, tick, version]);
  return { book: api && server ? server : local, loading, error, api, refresh };
}
