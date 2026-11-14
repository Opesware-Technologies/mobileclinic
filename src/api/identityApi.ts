/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the identity bridge: who the server says the caller is (tenant, server facility ids, roles, permissions) and the
 * login roles of a user membership (admin only). The tenant is never sent: the server takes it from the verified token.
 */
import type { components } from './generated/opes-v1';
import { type Client, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type IdentityMe = S['IdentityMe'];
export type MembershipLoginRoles = S['MembershipLoginRoles'];
export type MembershipLoginRolesChange = S['MembershipLoginRolesChange'];

export function createIdentityApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/platform');
  return {
    /** The caller's server-side identity: use `facilityIds` instead of guessing a facility id in the browser (blocker I2). */
    me: () => m.get<IdentityMe>('/identity/me'),
    /** Login roles of a membership (admin only). Creation, status and facilities are the user-membership routes (D232). */
    getLoginRoles: (subjectId: string) => m.get<MembershipLoginRoles>(`/user-memberships/${enc(subjectId)}/login-roles`),
    /** Sends the COMPLETE new set; `version` is the membership's optimistic lock (a stale value answers 409). */
    setLoginRoles: (subjectId: string, input: MembershipLoginRolesChange) => m.put<MembershipLoginRoles>(`/user-memberships/${enc(subjectId)}/login-roles`, input),
  };
}
