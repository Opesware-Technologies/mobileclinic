/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Tenant subscription (api.platform_subscription) and the platform-operator billing endpoints (api.platform_admin):
 * my-subscription, billing standing, billing terms (If-Match), overdue marker and subscription payment records.
 * Used ONLY when the tenant flag is ON. Nothing here charges or collects money: payments are insert-only records.
 */
import type { components } from './generated/opes-v1';
import { type Client, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type MySubscription = S['MySubscription'];
export type BillingStanding = S['BillingStanding'];
export type BillingTerms = S['BillingTerms'];
export type BillingTermsRequest = S['BillingTermsRequest'];
export type BillingOverdueRequest = S['BillingOverdueRequest'];
export type CpSubscriptionPayment = S['CpSubscriptionPayment'];
export type CpSubscriptionPaymentRequest = S['CpSubscriptionPaymentRequest'];

export function createMySubscriptionApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/platform');
  return {
    getMySubscription: () => m.get<MySubscription>('/my-subscription'),
    getBillingStanding: () => m.get<BillingStanding>('/billing-standing'),
  };
}

export function createBillingAdminApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/platform/control-plane');
  return {
    getBillingTerms: (tenantId: string) => m.get<BillingTerms>(`/tenants/${enc(tenantId)}/billing-terms`),
    /** If-Match carries the BillingTerms.version the screen last read. */
    setBillingTerms: (tenantId: string, version: number, input: BillingTermsRequest) =>
      m.put<BillingTerms>(`/tenants/${enc(tenantId)}/billing-terms`, input, version),
    setBillingOverdue: (tenantId: string, input: BillingOverdueRequest) => m.put<BillingTerms>(`/tenants/${enc(tenantId)}/billing-overdue`, input),
    listPayments: (limit = 100) => m.get<CpSubscriptionPayment[]>('/subscription-payments', { limit }),
    listTenantPayments: (tenantId: string, limit = 100) => m.get<CpSubscriptionPayment[]>(`/tenants/${enc(tenantId)}/subscription-payments`, { limit }),
    recordPayment: (tenantId: string, input: CpSubscriptionPaymentRequest, key?: string) =>
      m.create<CpSubscriptionPayment>(`/tenants/${enc(tenantId)}/subscription-payments`, input, key),
  };
}
