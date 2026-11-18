/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for module 86 interop partner registry + FHIR dry-run (/api/v1/research-ctms/interop-partners, flag api.interop_partners).
 * Registry only: nothing is called on a partner. Used ONLY when the tenant flag is ON.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type InteropPartnerView = S['InteropPartnerView'];
export type InteropPartnerPage = S['InteropPartnerPage'];
export type InteropPartnerCreateRequest = S['InteropPartnerCreateRequest'];
export type InteropPartnerUpdateRequest = S['InteropPartnerUpdateRequest'];
export type FhirDryRunResult = S['FhirDryRunResult'];

export function createInteropPartnersApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/research-ctms/interop-partners');
  return {
    listPartners: (o: ListOptions = {}) => m.get<InteropPartnerPage>('', o),
    createPartner: (input: InteropPartnerCreateRequest, key?: string) => m.create<InteropPartnerView>('', input, key),
    getPartner: (id: string) => m.get<InteropPartnerView>(`/${enc(id)}`),
    updatePartner: (id: string, version: number, input: InteropPartnerUpdateRequest) => m.put<InteropPartnerView>(`/${enc(id)}`, input, version),
    fhirDryRun: (bundle: Record<string, unknown>) => m.post<FhirDryRunResult>('/fhir-dry-run', bundle),
  };
}
