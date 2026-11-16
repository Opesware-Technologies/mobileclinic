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
export type CpChange = S['CpChange'];
export type CpPlanPriceRequest = S['CpPlanPriceRequest'];
export type CpMetrics = S['CpMetrics'];
export type CpImpersonationRequest = S['CpImpersonationRequest'];
export type CpImpersonationGrant = S['CpImpersonationGrant'];
export type CpTenantFlags = S['CpTenantFlags'];
export type CpFlagState = S['CpFlagState'];
export type CpFlagResult = S['CpFlagResult'];
export type CpFirstAdminRequest = S['CpFirstAdminRequest'];
export type CpFirstAdmin = S['CpFirstAdmin'];
export type CpPricingView = S['CpPricingView'];
export type CpPricingSettings = S['CpPricingSettings'];
export type CpPricingRequest = S['CpPricingRequest'];
export type CpInvoicePreview = S['CpInvoicePreview'];

export function createControlPlaneApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/platform/control-plane');
  return {
    listTenants: (o: ListOptions = {}) => m.get<CpTenantPage>('/tenants', o),
    provisionTenant: (input: CpProvisionRequest, key?: string) => m.create<CpTenant>('/tenants', input, key),
    getTenant: (id: string) => m.get<CpTenant>(`/tenants/${enc(id)}`),
    changeSubscription: (id: string, input: CpSubscriptionRequest) => m.put<CpTenant>(`/tenants/${enc(id)}/subscription`, input),
    listPlans: () => m.get<CpPlan[]>('/plans'),
    setPlanPrice: (id: string, input: CpPlanPriceRequest) => m.put<CpChange>(`/plans/${enc(id)}/price`, input),
    getMetrics: () => m.get<CpMetrics>('/metrics'),
    startImpersonation: (tenantId: string, input: CpImpersonationRequest) => m.post<CpImpersonationGrant>(`/tenants/${enc(tenantId)}/impersonations`, input),
    endImpersonation: (sessionId: string) => m.post<unknown>(`/impersonations/${enc(sessionId)}/end`),
    /** D273: one tenant's api.<module> flags (fixed module list). */
    getTenantFlags: (tenantId: string) => m.get<CpTenantFlags>(`/tenants/${enc(tenantId)}/api-flags`),
    /** Sets a flag; audited server-side. Idempotency-Key required (reuse it on retry). */
    setTenantFlag: (tenantId: string, module: string, enabled: boolean, key: string) =>
      client.call<CpFlagResult>('PUT', `/api/v1/platform/control-plane/tenants/${enc(tenantId)}/api-flags/${enc(module)}`, { enabled }, { 'Idempotency-Key': key }),
    /** D710: the configured price band, cycle discounts and trial length (platform_admin only). */
    getPricingSettings: () => m.get<CpPricingView>('/pricing-settings'),
    /** docs/PRICING.md: PUT /pricing-settings (band, cycle discounts, trial months). Null/absent fields keep the current value. */
    setPricingSettings: (input: CpPricingRequest) => m.put<CpPricingView>('/pricing-settings', input),
    /** D710: creates the FIRST administrator membership (the identity must already exist in the identity provider; no credential is accepted). */
    createFirstAdmin: (tenantId: string, input: CpFirstAdminRequest) => m.post<CpFirstAdmin>(`/tenants/${enc(tenantId)}/first-admin`, input),
    /** D710: read-only invoice preview of one billing period (optional what-if cycle). Nothing is stored. */
    previewInvoice: (tenantId: string, cycle?: 'monthly' | 'quarterly' | 'annual') => m.get<CpInvoicePreview>(`/tenants/${enc(tenantId)}/invoice-preview`, { cycle }),
    /** Clears the flag back to the default OFF; audited. Idempotency-Key required. */
    clearTenantFlag: (tenantId: string, module: string, key: string) =>
      client.call<CpFlagResult>('DELETE', `/api/v1/platform/control-plane/tenants/${enc(tenantId)}/api-flags/${enc(module)}`, undefined, { 'Idempotency-Key': key }),
  };
}
