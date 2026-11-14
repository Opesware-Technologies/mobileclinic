/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the identity bridge (/api/v1/platform/identity): who the server says the caller is (tenant, server facility ids,
 * roles, permissions) and admin-only membership management. The tenant is never sent: the server takes it from the verified token.
 */
import type { components } from './generated/opes-v1';
import { type Client, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type IdentityMe = S['IdentityMe'];
export type IdentityUser = S['IdentityUser'];
export type IdentityUserPage = S['IdentityUserPage'];
export type IdentityUserCreate = S['IdentityUserCreate'];
export type IdentityStatusChange = S['IdentityStatusChange'];
export type IdentityAccessChange = S['IdentityAccessChange'];
export type IdentityMembershipEventPage = S['IdentityMembershipEventPage'];

export function createIdentityApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/platform/identity');
  return {
    /** The caller's server-side identity: use `facilityIds` instead of guessing a facility id in the browser (blocker I2). */
    me: () => m.get<IdentityMe>('/me'),
    listUsers: (o: { status?: IdentityUser['status']; cursor?: string; limit?: number } = {}) => m.get<IdentityUserPage>('/users', o),
    getUser: (userId: string) => m.get<IdentityUser>(`/users/${enc(userId)}`),
    /** No Idempotency-Key needed: the subject is unique, a repeat answers 409. */
    createUser: (input: IdentityUserCreate) => m.post<IdentityUser>('/users', input),
    /** `version` is the optimistic lock: a stale value answers 409. */
    setStatus: (userId: string, input: IdentityStatusChange) => m.put<IdentityUser>(`/users/${enc(userId)}/status`, input),
    setAccess: (userId: string, input: IdentityAccessChange) => m.put<IdentityUser>(`/users/${enc(userId)}/access`, input),
    /** Append-only, newest first, cursor-paginated. */
    listHistory: (userId: string, o: { cursor?: string; limit?: number } = {}) => m.get<IdentityMembershipEventPage>(`/users/${enc(userId)}/history`, o),
  };
}
