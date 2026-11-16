/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the workforce pay scales / pay configurations (flag api.workforce) and the platform price catalogue
 * (flag api.platform_admin). Types come from the generated contract; only endpoints that exist on main are used.
 * TODO(after PR #188 / #195 merge): those PRs turn the writes into draft + approve (HTTP 202). Until the generated types carry the 202
 * body, `isDraftResult` recognises a draft by shape so the UI says "submitted for approval" instead of "saved".
 */
import type { components } from './generated/opes-v1';
import { type Client, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type PayScale = S['PayScale'];
export type PayScaleList = S['PayScaleList'];
export type PayScaleRequest = S['PayScaleRequest'];
export type PayScaleUpsert = S['PayScaleUpsert'];
export type EmployeePayList = S['EmployeePayList'];
export type PayConfigRequest = S['PayConfigRequest'];
export type CpCatalogue = S['CpCatalogue'];
export type CpCatalogueItem = S['CpCatalogueItem'];
export type CpPriceRequest = S['CpPriceRequest'];
export type CpPriceVersion = S['CpPriceVersion'];

export function createPayApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/workforce');
  return {
    listPayScales: () => m.get<PayScaleList>('/pay-scales'),
    putPayScale: (gradeCode: string, input: PayScaleRequest) => m.put<PayScaleUpsert | DraftBody>(`/pay-scales/${enc(gradeCode)}`, input),
    listPayConfigurations: () => m.get<EmployeePayList>('/pay-configurations'),
  };
}
export type PayApi = ReturnType<typeof createPayApi>;

export function createPriceCatalogueApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/platform/control-plane');
  return {
    getCatalogue: () => m.get<CpCatalogue>('/price-catalogue'),
    addPrice: (input: CpPriceRequest) => m.post<CpPriceVersion | DraftBody>('/price-catalogue/items', input),
  };
}
export type PriceCatalogueApi = ReturnType<typeof createPriceCatalogueApi>;

/** Shape of an accepted-for-approval answer (HTTP 202); exact fields are fixed by PR #188 / #195. */
export interface DraftBody { draftId?: string; id?: string; status?: string }

/** True when a write answered "accepted as a draft" rather than "saved". `savedKey` is a key only the saved body has. */
export function isDraftResult(body: unknown, savedKey: string): boolean {
  if (!body || typeof body !== 'object') return false;
  const b = body as Record<string, unknown>;
  if (typeof b.draftId === 'string') return true;
  if (typeof b.status === 'string' && /pending|draft/i.test(b.status)) return true;
  return !(savedKey in b);
}
