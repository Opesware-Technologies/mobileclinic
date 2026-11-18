/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Integration gateway (api.integration_gateway): node registry (metadata only), operator-recorded test runs and the LOCAL
 * MPI search / import-check. The server never calls a node endpoint; nothing is dispatched.
 */
import type { components } from './generated/opes-v1';
import { type Client, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type GatewayNode = S['GatewayNode'];
export type GatewayNodeInput = S['GatewayNodeInput'];
export type InteropTestRun = S['InteropTestRun'];
export type InteropTestRunInput = S['InteropTestRunInput'];
export type MpiQuery = S['MpiQuery'];
export type MpiMatch = S['MpiMatch'];
export type MpiImportCheck = S['MpiImportCheck'];

export function createIntegrationGatewayApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/patient-access/gateway');
  return {
    listNodes: () => m.get<GatewayNode[]>('/nodes'),
    createNode: (input: GatewayNodeInput, key?: string) => m.create<GatewayNode>('/nodes', input, key),
    updateNode: (id: string, version: number, input: GatewayNodeInput) => m.put<GatewayNode>(`/nodes/${enc(id)}`, input, version),
    listTestRuns: (id: string) => m.get<InteropTestRun[]>(`/nodes/${enc(id)}/test-runs`),
    recordTestRun: (id: string, input: InteropTestRunInput, key?: string) => m.create<InteropTestRun>(`/nodes/${enc(id)}/test-runs`, input, key),
    mpiSearch: (q: MpiQuery) => m.post<MpiMatch[]>('/mpi/search', q),
    mpiImportCheck: (q: MpiQuery) => m.post<MpiImportCheck>('/mpi/import-check', q),
  };
}
