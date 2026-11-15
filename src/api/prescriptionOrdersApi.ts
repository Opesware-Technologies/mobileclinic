/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the prescription-order lifecycle of orders_medication (ordered -> pharmacist_verified -> partially_dispensed/dispensed,
 * rejected, cancelled; returns) and the FEFO stock endpoints (recommendation, dispense, lot status). Used only when api.orders_medication is ON.
 * Server-owned: state, quantities, billing reference, deducted/missing/unpriced. Nothing is recomputed here.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls, qs } from './apiCommon';

type S = components['schemas'];
export type PrescriptionOrder = S['PrescriptionOrder'];
export type PrescriptionOrderPage = S['PrescriptionOrderPage'];
export type PrescriptionOrderRequest = S['PrescriptionOrderRequest'];
export type PrescriptionDispenseRequest = S['PrescriptionDispenseRequest'];
export type PrescriptionReturnRequest = S['PrescriptionReturnRequest'];
export type PrescriptionDispenseOutcome = S['PrescriptionDispenseOutcome'];
export type PrescriptionDispensingPage = S['PrescriptionDispensingPage'];
export type StockFefoRecommendation = S['StockFefoRecommendation'];
export type StockDispenseRequest = S['StockDispenseRequest'];
export type StockDispense = S['StockDispense'];
export type StockLotStatusChangeRequest = S['StockLotStatusChangeRequest'];
export type StockLot = S['StockLot'];

const base = '/api/v1/orders-medication';

export function createPrescriptionOrdersApi(client: Client) {
  const m = moduleCalls(client, base);
  const ifMatch = (version: number) => ({ 'If-Match': String(version) });
  const act = <T>(path: string, version: number, body?: unknown, key?: string) =>
    client.call<T>('POST', `${base}${path}`, body, key ? { ...ifMatch(version), 'Idempotency-Key': key } : ifMatch(version));
  return {
    listOrders: (o: ListOptions & { patientId?: string; encounterId?: string; state?: string } = {}) =>
      client.call<PrescriptionOrderPage>('GET', `${base}/prescription-orders${qs(o)}`),
    getOrder: (id: string) => m.get<PrescriptionOrder>(`/prescription-orders/${enc(id)}`),
    createOrder: (input: PrescriptionOrderRequest, key?: string) => m.create<PrescriptionOrder>('/prescription-orders', input, key),
    /** Every transition sends the version the user saw (If-Match); a 412 means someone else changed the order. */
    verify: (o: PrescriptionOrder) => act<PrescriptionOrder>(`/prescription-orders/${enc(o.id)}/verification`, o.version),
    reject: (o: PrescriptionOrder, reason: string) => act<PrescriptionOrder>(`/prescription-orders/${enc(o.id)}/rejection`, o.version, { reason }),
    cancel: (o: PrescriptionOrder, reason: string) => act<PrescriptionOrder>(`/prescription-orders/${enc(o.id)}/cancellation`, o.version, { reason }),
    dispense: (o: PrescriptionOrder, input: PrescriptionDispenseRequest, key: string) =>
      act<PrescriptionDispenseOutcome>(`/prescription-orders/${enc(o.id)}/dispensings`, o.version, input, key),
    returnItems: (o: PrescriptionOrder, input: PrescriptionReturnRequest, key: string) =>
      act<PrescriptionDispenseOutcome>(`/prescription-orders/${enc(o.id)}/returns`, o.version, input, key),
    listDispensings: (id: string, o: ListOptions = {}) => m.get<PrescriptionDispensingPage>(`/prescription-orders/${enc(id)}/dispensings`, o),
    fefoRecommendation: (lotId: string) => m.get<StockFefoRecommendation>(`/stock-lots/${enc(lotId)}/fefo-recommendation`),
    dispenseStock: (input: StockDispenseRequest, key: string) => m.create<StockDispense>('/stock-dispenses', input, key),
    changeLotStatus: (lotId: string, input: StockLotStatusChangeRequest, key: string) => m.create<StockLot>(`/stock-lots/${enc(lotId)}/status-transitions`, input, key),
  };
}
export type PrescriptionOrdersApi = ReturnType<typeof createPrescriptionOrdersApi>;
