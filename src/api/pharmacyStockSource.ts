/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataSource switch for the pharmacy STOCK screens (lots list, receive, movements, shortfalls, summary).
 *  - mode 'offline' (default: flag api.orders_medication OFF or runtime not configured): screens keep using offlineDb exactly as before.
 *  - mode 'api' (flag ON for the tenant): reads and receiving go through the typed pharmacyStockApi client.
 * Reads may show the offline copy with a visible banner if the API fails; WRITES NEVER fall back to the offline engine.
 * Stock DEDUCTION is not a screen action in API mode: the server deducts when the encounter dispensing event is consumed.
 */
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import type { InventoryItem } from '../types/index';
import { useApiFlag } from './apiFlags';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from './apiRuntime';
import { collectAll, toProblemInfo, newIdempotencyKey } from './apiCommon';
import { createPharmacyStockApi, type StockLot, type StockReceiveRequest } from './pharmacyStockApi';

export type PharmacyStockApi = ReturnType<typeof createPharmacyStockApi>;

/** Shown wherever the offline screen offered a client-side stock deduction. */
export const STOCK_DEDUCTION_REFUSED =
  'Stock deduction is not done from this screen when the server API is on: the server deducts stock automatically when the encounter dispensing event is processed.';

/** UI row = the offline InventoryItem shape plus the server-owned low/expired flags (never recomputed in the client). */
export type StockViewItem = InventoryItem & { facilityId?: string | null; lowStock?: boolean; expired?: boolean };

export function toInventoryItem(l: StockLot): StockViewItem {
  return {
    id: l.id,
    facilityId: l.facilityId ?? null,
    name: l.name,
    genericName: l.genericName ?? l.name,
    category: l.category,
    form: l.form,
    unit: l.unit ?? '',
    stockQuantity: l.stockQuantity,
    minThreshold: l.minThreshold ?? 0,
    batchNumber: l.batchNumber,
    expiryDate: l.expiryDate ?? '', // a lot received without an expiry date is quarantined: shown as not recorded, never as a default date
    lowStock: l.lowStock,
    expired: l.expired,
  };
}

export interface PharmacyStockSource {
  mode: 'offline' | 'api';
  /** API lots when mode is 'api' (empty while loading); null = use the offline list (flag OFF or the API read failed). */
  items: StockViewItem[] | null;
  loadError: string | null;
  api: PharmacyStockApi | null;
  /** Receives a lot. Rejects with the server problem; the caller MUST show it. Retrying the same form reuses the Idempotency-Key. */
  receive: (input: StockReceiveRequest) => Promise<StockViewItem>;
  reload: () => void;
  /** Bumps after every successful write so side panels can refetch. */
  version: number;
}

export function usePharmacyStockSource(): PharmacyStockSource {
  const flagOn = useApiFlag('orders_medication');
  const [rtVersion, setRtVersion] = useState(getApiRuntimeVersion());
  useEffect(() => subscribeApiRuntime(() => setRtVersion(getApiRuntimeVersion())), []);

  const api = useMemo<PharmacyStockApi | null>(() => {
    const rt = getApiRuntime();
    return flagOn && rt ? createPharmacyStockApi(rt.client) : null;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [flagOn, rtVersion]);

  const [items, setItems] = useState<StockViewItem[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [tick, setTick] = useState(0);
  const pending = useRef<{ fingerprint: string; key: string } | null>(null);

  useEffect(() => {
    if (!api) { setItems(null); setLoadError(null); return; }
    let live = true;
    collectAll((cursor) => api.listStockLots({ cursor, limit: 200 })).then(
      (list) => { if (live) { setItems(list.map(toInventoryItem)); setLoadError(null); } },
      (e) => { if (live) { setItems(null); setLoadError(toProblemInfo(e).message); } },
    );
    return () => { live = false; };
  }, [api, tick]);

  const reload = useCallback(() => setTick((n) => n + 1), []);

  const receive = useCallback(async (input: StockReceiveRequest): Promise<StockViewItem> => {
    if (!api) throw new Error('The pharmacy stock API is not enabled for this tenant.');
    const fingerprint = JSON.stringify(input);
    if (!pending.current || pending.current.fingerprint !== fingerprint) pending.current = { fingerprint, key: newIdempotencyKey() };
    const lot = await api.receiveStock(input, pending.current.key);
    pending.current = null;
    setTick((n) => n + 1);
    return toInventoryItem(lot);
  }, [api]);

  const shown = api && !loadError && items === null ? [] : items;
  return { mode: api ? 'api' : 'offline', items: shown, loadError, api, receive, reload, version: tick };
}
