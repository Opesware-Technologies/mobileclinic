import type { ApiClient } from '../api/client';
import type { ConfirmedLine, ProductIdentifier, RxDispenseOutcome, RxOrder, RxReview } from './types';

const e = encodeURIComponent;
const base = '/api/v1/orders-medication/prescription-orders';

/** Pharmacy-owned endpoints (C-14). Every write carries If-Match (order version) and, where it moves stock or money, an Idempotency-Key. */
export const pharmacyPaths = {
  orders: base,
  review: (id: string) => `${base}/${e(id)}/dispense-review`,
  verify: (id: string) => `${base}/${e(id)}/verification`,
  confirmed: (id: string) => `${base}/${e(id)}/confirmed-dispensings`,
  void: (id: string, dispensingId: string) => `${base}/${e(id)}/dispensings/${e(dispensingId)}/void`,
  barcode: (code: string) => `/api/v1/orders-medication/product-identifiers/barcodes/${e(code)}`,
  closeWorkItem: (id: string) => `/api/v1/hospital-operations/worklist-items/${e(id)}/dispense`,
};

export function pharmacyApi(c: ApiClient) {
  return {
    ordersForEncounter: (encounterId: string) => c.get<{ items: RxOrder[]; nextCursor: string | null }>(pharmacyPaths.orders, { encounterId, limit: 50 }),
    review: (id: string) => c.get<RxReview>(pharmacyPaths.review(id)),
    verify: (id: string, version: number, overrides: { alertKey: string; reason: string }[]) => c.post<RxOrder>(pharmacyPaths.verify(id), { overrides }, { ifMatch: version }),
    dispense: (id: string, version: number, items: ConfirmedLine[], key: string) =>
      c.request<RxDispenseOutcome>('POST', pharmacyPaths.confirmed(id), { body: { items }, ifMatch: version, idempotencyKey: key }),
    voidDispensing: (id: string, dispensingId: string, version: number, reason: string, key: string) =>
      c.request<RxDispenseOutcome>('POST', pharmacyPaths.void(id, dispensingId), { body: { reason }, ifMatch: version, idempotencyKey: key }),
    barcode: (code: string) => c.get<ProductIdentifier>(pharmacyPaths.barcode(code)),
    /** Closes the worklist item once the order line has nothing left to supply (the server re-checks; it never deducts twice). */
    closeWorkItem: (id: string) => c.post<unknown>(pharmacyPaths.closeWorkItem(id)),
  };
}
export type PharmacyApi = ReturnType<typeof pharmacyApi>;
