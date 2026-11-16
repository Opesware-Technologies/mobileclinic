/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for CPOE order entry, verbal orders (read-back + co-signature) and medication reconciliation
 * (/api/v1/orders-medication, flag api.orders_medication). The platform runs NO dose/allergy/interaction check on a prescription order
 * (PrescribingGuard NOT_CONFIGURED) and suggests nothing on a reconciliation: the clinician decides every line.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type PrescriptionOrder = S['PrescriptionOrder'];
export type PrescriptionOrderPage = S['PrescriptionOrderPage'];
export type PrescriptionOrderRequest = S['PrescriptionOrderRequest'];
export type PrescriptionOrderLineRequest = S['PrescriptionOrderLineRequest'];
export type OrderSet = S['OrderSet'];
export type OrderSetPage = S['OrderSetPage'];
export type VerbalOrder = S['VerbalOrder'];
export type VerbalOrderPage = S['VerbalOrderPage'];
export type VerbalOrderRequest = S['VerbalOrderRequest'];
export type MedicationReconciliation = S['MedicationReconciliation'];
export type MedicationReconciliationPage = S['MedicationReconciliationPage'];
export type MedicationReconciliationRequest = S['MedicationReconciliationRequest'];
export type ReconciliationLine = S['ReconciliationLineInput'];

export function createOrderingApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/orders-medication');
  const ifm = <T>(path: string, body: unknown, version: number, method: 'POST' | 'PUT' = 'POST') =>
    client.call<T>(method, `/api/v1/orders-medication${path}`, body, { 'If-Match': String(version) });
  return {
    listPrescriptionOrders: (o: ListOptions & { patientId?: string; encounterId?: string; state?: string } = {}) => m.get<PrescriptionOrderPage>('/prescription-orders', o),
    createPrescriptionOrder: (input: PrescriptionOrderRequest, key?: string) => m.create<PrescriptionOrder>('/prescription-orders', input, key),
    listOrderSets: (o: ListOptions & { status?: string } = {}) => m.get<OrderSetPage>('/order-sets', o),
    listVerbalOrders: (o: ListOptions & { patientId?: string; state?: string } = {}) => m.get<VerbalOrderPage>('/verbal-orders', o),
    recordVerbalOrder: (input: VerbalOrderRequest, key?: string) => m.create<VerbalOrder>('/verbal-orders', input, key),
    /** Only the prescriber named on the order may co-sign (never the recorder): the server decides. */
    cosignVerbalOrder: (id: string, version: number) => ifm<VerbalOrder>(`/verbal-orders/${enc(id)}/cosignature`, undefined, version),
    rejectVerbalOrder: (id: string, reason: string, version: number) => ifm<VerbalOrder>(`/verbal-orders/${enc(id)}/rejection`, { reason }, version),
    listReconciliations: (o: ListOptions & { patientId?: string; state?: string } = {}) => m.get<MedicationReconciliationPage>('/medication-reconciliations', o),
    startReconciliation: (input: MedicationReconciliationRequest, key?: string) => m.create<MedicationReconciliation>('/medication-reconciliations', input, key),
    saveReconciliationLines: (id: string, lines: ReconciliationLine[], version: number) => ifm<MedicationReconciliation>(`/medication-reconciliations/${enc(id)}`, { lines }, version, 'PUT'),
    completeReconciliation: (id: string, version: number) => ifm<MedicationReconciliation>(`/medication-reconciliations/${enc(id)}/completion`, undefined, version),
  };
}
export type OrderingApi = ReturnType<typeof createOrderingApi>;
