/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the Java remote-consult endpoints (/api/v1/outpatient-clinical/remote-consults), types from the generated
 * contract. Used by RemoteConsult.tsx only when api.outpatient_clinical is ON for the tenant (D156).
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type RemoteConsult = S['RemoteConsult'];
export type RemoteConsultPage = S['RemoteConsultPage'];
export type RemoteConsultCreate = S['RemoteConsultRequest'];
export type RemoteConsultStatusChange = S['RemoteConsultStatusRequest'];

export function createRemoteConsultApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/outpatient-clinical');
  return {
    listRemoteConsults: (o: ListOptions & { status?: string } = {}) => m.get<RemoteConsultPage>('/remote-consults', o),
    createRemoteConsult: (input: RemoteConsultCreate, key?: string) => m.create<RemoteConsult>('/remote-consults', input, key),
    getRemoteConsult: (id: string) => m.get<RemoteConsult>(`/remote-consults/${enc(id)}`),
    updateRemoteConsultStatus: (id: string, input: RemoteConsultStatusChange) => m.post<RemoteConsult>(`/remote-consults/${enc(id)}/status`, input),
  };
}
