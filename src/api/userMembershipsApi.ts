/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for tenant user memberships (/api/v1/platform/user-memberships, D232; tenant admin only). The tenant comes from the
 * verified token, never from the request. Status/facility/login-role changes carry the membership `version` (optimistic lock; stale = 409).
 * Memberships are never deleted. No token or credential is accepted or returned by any of these routes.
 */
import type { components } from './generated/opes-v1';
import { type Client, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type UserMembership = S['UserMembership'];
export type UserMembershipCreate = S['UserMembershipCreate'];
export type UserMembershipStatusChange = S['UserMembershipStatusChange'];
export type UserMembershipFacilitiesChange = S['UserMembershipFacilitiesChange'];

export function createUserMembershipsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/platform/user-memberships');
  return {
    list: (limit = 200) => m.get<S['UserMembershipList']>('', { limit }),
    /** Idempotency-Key is not required by the contract; a repeat answers 409 (identity already provisioned). */
    create: (input: UserMembershipCreate) => m.post<UserMembership>('', input),
    suspend: (subjectId: string, input: UserMembershipStatusChange) => m.post<UserMembership>(`/${enc(subjectId)}/suspension`, input),
    reactivate: (subjectId: string, input: UserMembershipStatusChange) => m.post<UserMembership>(`/${enc(subjectId)}/reactivation`, input),
    setFacilities: (subjectId: string, input: UserMembershipFacilitiesChange) => m.put<UserMembership>(`/${enc(subjectId)}/facilities`, input),
  };
}
