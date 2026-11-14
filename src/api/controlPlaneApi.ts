/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the SaaS control plane (/api/v1/platform/control-plane), flag api.platform_admin (default OFF -> 404).
 * Platform staff only. Impersonation is reason-required and time-boxed by the server; the grant carries NO token and this
 * client never stores one. Types come from the generated contract.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type CpTenant = S['CpTenant'];
export type CpTenantPage = S['CpTenantPage'];
export type CpProvisionRequest = S['CpProvisionRequest'];
export type CpSubscriptionRequest = S['CpSubscriptionRequest'];
export type CpPlan = S['CpPlan'];
export type CpPlanPriceRequest = S['CpPlanPriceRequest'];
export type CpMetrics = S['CpMetrics'];
export type CpImpersonationRequest = S['CpImpersonationRequest'];
export type CpImpersonationGrant = S['CpImpersonationGrant'];

export function createControlPlaneApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/platform/control-plane');
  return {
    listTenants: (o: ListOptions = {}) => m.get<CpTenantPage>('/tenants', o),
    provisionTenant: (input: CpProvisionRequest, key?: string) => m.create<CpTenant>('/tenants', input, key),
    getTenant: (id: string) => m.get<CpTenant>(`/tenants/${enc(id)}`),
    changeSubscription: (id: string, input: CpSubscriptionRequest) => m.put<CpTenant>(`/tenants/${enc(id)}/subscription`, input),
    listPlans: () => m.get<CpPlan[]>('/plans'),
    setPlanPrice: (id: string, input: CpPlanPriceRequest) => m.put<CpPlan>(`/plans/${enc(id)}/price`, input),
    getMetrics: () => m.get<CpMetrics>('/metrics'),
    startImpersonation: (tenantId: string, input: CpImpersonationRequest) => m.post<CpImpersonationGrant>(`/tenants/${enc(tenantId)}/impersonations`, input),
    endImpersonation: (sessionId: string) => m.post<unknown>(`/impersonations/${enc(sessionId)}/end`),
  };
}
