/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the typed stock part of orders_medication (/api/v1/orders-medication: stock lots, movements, summaries, shortfalls).
 * Medication orders, prescriptions and dispensations are still generic placeholders in the spec and have no typed client yet.
 * NOT wired into any screen: components keep using the offline store until api.orders_medication is ON for the tenant (default OFF).
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type StockLot = S['StockLot'];
export type StockLotPage = S['StockLotPage'];
export type StockReceiveRequest = S['StockReceiveRequest'];
export type StockMovementPage = S['StockMovementPage'];
export type StockSummary = S['StockSummary'];
export type StockShortfall = S['StockShortfall'];
export type StockShortfallPage = S['StockShortfallPage'];
export type StockShortfallResolveRequest = S['StockShortfallResolveRequest'];

export function createPharmacyStockApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/orders-medication');
  return {
    listStockLots: (o: ListOptions & { q?: string; category?: string; sort?: string; lowOnly?: boolean } = {}) =>
      m.get<StockLotPage>('/stock-lots', { ...o, lowOnly: o.lowOnly || undefined }),
    /** Receives a lot into stock. Pass the same key on retry so stock is never counted twice. */
    receiveStock: (input: StockReceiveRequest, key?: string) => m.create<StockLot>('/stock-lots', input, key),
    getStockLot: (id: string) => m.get<StockLot>(`/stock-lots/${enc(id)}`),
    listStockMovements: (id: string, o: ListOptions = {}) => m.get<StockMovementPage>(`/stock-lots/${enc(id)}/movements`, o),
    /** `id` is the stock item id (see the spec). */
    getStockSummary: (id: string) => m.get<StockSummary>(`/stock-summaries/${enc(id)}`),
    listStockShortfalls: (o: ListOptions & { status?: string } = {}) => m.get<StockShortfallPage>('/stock-shortfalls', o),
    resolveStockShortfall: (id: string, input: StockShortfallResolveRequest) => m.post<StockShortfall>(`/stock-shortfalls/${enc(id)}/resolve`, input),
  };
}
