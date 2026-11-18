/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for money rules, refunds (dual control) and payment reconciliation (/api/v1/revenue-cycle).
 * Used only when the tenant flag api.revenue_cycle is ON. The server enforces who may decide a refund or reconcile a payment
 * (never the requester / the recorder); the client never computes an amount.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type MoneyRules = S['MoneyRules'];
export type MoneyRulesRequest = S['MoneyRulesRequest'];
export type Refund = S['Refund'];
export type RefundPage = S['RefundPage'];
export type RefundRequest = S['RefundRequest'];
export type RefundDecisionRequest = S['RefundDecisionRequest'];
export type PaymentReconciliation = S['PaymentReconciliation'];
export type ReconcileRequest = S['ReconcileRequest'];
export type PendingReconciliations = S['PendingReconciliations'];
export type RefundStatus = Refund['status'];

export function createMoneyControlsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/revenue-cycle');
  return {
    getMoneyRules: () => m.get<MoneyRules>('/money-rules'),
    setMoneyRules: (input: MoneyRulesRequest, key?: string) => client.call<MoneyRules>('PUT', '/api/v1/revenue-cycle/money-rules', input, { 'Idempotency-Key': key ?? crypto.randomUUID() }),
    listRefunds: (o: ListOptions & { status?: RefundStatus } = {}) => m.get<RefundPage>('/refunds', o),
    requestRefund: (input: RefundRequest, key?: string) => m.create<Refund>('/refunds', input, key),
    getRefund: (id: string) => m.get<Refund>(`/refunds/${enc(id)}`),
    decideRefund: (id: string, input: RefundDecisionRequest, key?: string) => m.create<Refund>(`/refunds/${enc(id)}/decision`, input, key),
    listPendingReconciliations: (o: { limit?: number } = {}) => m.get<PendingReconciliations>('/reconciliations/pending', o),
    reconcilePayment: (paymentId: string, input: ReconcileRequest, key?: string) => m.create<PaymentReconciliation>(`/payments/${enc(paymentId)}/reconciliation`, input, key),
  };
}
export type MoneyControlsApi = ReturnType<typeof createMoneyControlsApi>;
