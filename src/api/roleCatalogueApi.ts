/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the tenant role catalogue (/api/v1/platform/roles): admin-only, default deny, no privilege escalation
 * (the server refuses a change to a role the caller neither holds nor fully covers). Types come from the generated contract.
 */
import type { components } from './generated/opes-v1';
import { type Client, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type RoleView = S['RoleView'];
export type RoleList = S['RoleList'];
export type RolePermissionChange = S['RolePermissionChange'];
export type RolePermissionEvent = S['RolePermissionEvent'];
export type RolePermissionEventList = S['RolePermissionEventList'];
export type RoleAssignments = S['RoleAssignments'];
export type RoleAssignmentChange = S['RoleAssignmentChange'];
export type RoleAssignmentEventList = S['RoleAssignmentEventList'];

export function createRoleCatalogueApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/platform/roles');
  return {
    listRoles: () => m.get<RoleList>(''),
    /** Sends an EXPLICIT target value (never a blind toggle), so a retry cannot flip the permission twice. */
    setRolePermission: (roleKey: string, code: string, input: RolePermissionChange) =>
      m.put<RoleView>(`/${enc(roleKey)}/permissions/${enc(code)}`, input),
    listPermissionHistory: (o: { roleKey?: string; limit?: number } = {}) => m.get<RolePermissionEventList>('/permission-history', o),
    getAssignments: (subjectId: string) => m.get<RoleAssignments>('/assignments', { subjectId }),
    grantRole: (input: RoleAssignmentChange) => m.post<RoleAssignments>('/assignments/grant', input),
    revokeRole: (input: RoleAssignmentChange) => m.post<RoleAssignments>('/assignments/revoke', input),
    listAssignmentHistory: (o: { subjectId?: string; roleKey?: string; limit?: number } = {}) => m.get<RoleAssignmentEventList>('/assignment-history', o),
  };
}
