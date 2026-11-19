/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed dispensing client (orders_medication /prescription-orders): pharmacist verifies, rejects, dispenses (partial allowed) and takes returns.
 * Stock is deducted ONLY by the server (FEFO, through the stock ledger) for the quantity actually supplied; the client never computes stock.
 * Every state change sends If-Match (the order version); dispense and return also send an Idempotency-Key that the caller reuses on retry.
 * The pharmacy desk worklist "Dispense" (hospital_operations) runs through the SAME server path (RxService.dispenseForConsultation -> supply),
 * so both write the same dispensing records and stock ledger.
 * Used only when api.orders_medication is ON for the tenant; flag OFF keeps the offline screens.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls, newIdempotencyKey } from './apiCommon';

type S = components['schemas'];
export type PrescriptionOrder = S['PrescriptionOrder'];
export type PrescriptionOrderLine = S['PrescriptionOrderLine'];
export type PrescriptionOrderPage = S['PrescriptionOrderPage'];
export type PrescriptionDispensing = S['PrescriptionDispensing'];
export type PrescriptionDispensingPage = S['PrescriptionDispensingPage'];
export type PrescriptionDispenseRequest = S['PrescriptionDispenseRequest'];
export type PrescriptionReturnRequest = S['PrescriptionReturnRequest'];
export type PrescriptionDispenseOutcome = S['PrescriptionDispenseOutcome'];
export type StockFefoRecommendation = S['StockFefoRecommendation'];
export type PrescriptionOrderState = PrescriptionOrder['state'];

const BASE = '/api/v1/orders-medication';

export function createDispensingApi(client: Client) {
  const m = moduleCalls(client, BASE);
  const c = client.call;
  const path = (id: string, tail = '') => `${BASE}/prescription-orders/${enc(id)}${tail}`;
  const match = (version: number) => ({ 'If-Match': String(version) });
  return {
    listOrders: (o: ListOptions & { patientId?: string; encounterId?: string; state?: PrescriptionOrderState } = {}) =>
      m.get<PrescriptionOrderPage>('/prescription-orders', o),
    getOrder: (id: string) => m.get<PrescriptionOrder>(`/prescription-orders/${enc(id)}`),
    verify: (id: string, version: number) => c<PrescriptionOrder>('POST', path(id, '/verification'), undefined, match(version)),
    reject: (id: string, version: number, reason: string) => c<PrescriptionOrder>('POST', path(id, '/rejection'), { reason }, match(version)),
    /** Partial dispensing: each line asks for at most what is left. The server supplies what stock allows (FEFO) and reports `missing`. */
    dispense: (id: string, version: number, input: PrescriptionDispenseRequest, key: string = newIdempotencyKey()) =>
      c<PrescriptionDispenseOutcome>('POST', path(id, '/dispensings'), input, { ...match(version), 'Idempotency-Key': key }),
    returns: (id: string, version: number, input: PrescriptionReturnRequest, key: string = newIdempotencyKey()) =>
      c<PrescriptionDispenseOutcome>('POST', path(id, '/returns'), input, { ...match(version), 'Idempotency-Key': key }),
    listDispensings: (id: string, o: ListOptions = {}) => m.get<PrescriptionDispensingPage>(`/prescription-orders/${enc(id)}/dispensings`, o),
    /** The lot the server would pick (first-expiring valid lot). `lotRef` is any lot of the item (the order line's medicationId). */
    fefoRecommendation: (lotRef: string) => m.get<StockFefoRecommendation>(`/stock-lots/${enc(lotRef)}/fefo-recommendation`),
  };
}

export type DispensingApi = ReturnType<typeof createDispensingApi>;

/** Units still to supply on a line (server projection; never below 0). */
export const remainingOf = (l: PrescriptionOrderLine) => Math.max(0, l.quantityOrdered - l.quantityDispensed);
/** Units that may still be returned on a line. */
export const returnableOf = (l: PrescriptionOrderLine) => Math.max(0, l.quantityDispensed - l.quantityReturned);
export const canVerify = (o: PrescriptionOrder) => o.state === 'ordered';
export const canDispense = (o: PrescriptionOrder) => o.state === 'pharmacist_verified' || o.state === 'partially_dispensed';
