/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the offline-sync human review queue (/api/v1/platform/sync-review, D260; tenant admin only, facility scoped).
 * The route exists only when the server runs with opes.sync.enabled=true (otherwise 404, shown to the user as such).
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type SyncReviewItem = S['SyncReviewItem'];
export type SyncReviewPage = S['SyncReviewPage'];
export type SyncReviewDecision = S['SyncReviewResolveRequest']['decision'];

export function createSyncReviewApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/platform/sync-review');
  return {
    list: (o: ListOptions & { status?: 'pending' | 'resolved'; entity?: string } = {}) => m.get<SyncReviewPage>('', o),
    get: (id: string) => m.get<SyncReviewItem>(`/${enc(id)}`),
    /** Resolves once; a second resolution answers 409. */
    resolve: (id: string, decision: SyncReviewDecision, note?: string) =>
      m.post<SyncReviewItem>(`/${enc(id)}/resolution`, { decision, ...(note ? { note } : {}) }),
  };
}
