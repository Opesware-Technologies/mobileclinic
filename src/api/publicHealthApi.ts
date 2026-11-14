/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the public_health module (/api/v1/public-health: public health alerts).
 * NOT wired into any screen: components keep using the offline store until api.public_health is ON for the tenant (default OFF).
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type PublicHealthAlert = S['PublicHealthAlert'];
export type PublicHealthAlertPage = S['PublicHealthAlertPage'];
export type PublicHealthAlertRequest = S['PublicHealthAlertRequest'];

export function createPublicHealthApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/public-health');
  return {
    listPublicHealthAlerts: (o: ListOptions & { category?: string; severity?: string; region?: string } = {}) =>
      m.get<PublicHealthAlertPage>('/public-health-alerts', o),
    createPublicHealthAlert: (input: PublicHealthAlertRequest, key?: string) => m.create<PublicHealthAlert>('/public-health-alerts', input, key),
    getPublicHealthAlert: (id: string) => m.get<PublicHealthAlert>(`/public-health-alerts/${enc(id)}`),
  };
}
