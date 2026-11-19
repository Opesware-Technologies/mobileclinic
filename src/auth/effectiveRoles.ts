/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * A signed-in user may hold several roles (useAuth().roles). Screens decide what to show from the UNION of those roles: an action is offered when ANY held
 * role allows it. The server still checks every request; this only decides what the screen offers.
 */

/** All roles to consider: the full list when known, otherwise the single primary role. */
export function effectiveRoles<R extends string>(role: R | undefined | null, roles?: readonly R[] | null): R[] {
  if (roles && roles.length) return [...roles];
  return role ? [role] : [];
}

/** True when any of the user's roles passes the check. */
export function anyRole<R extends string>(rs: readonly R[], allowed: ((r: R) => boolean) | readonly string[]): boolean {
  return typeof allowed === 'function' ? rs.some(allowed) : rs.some((r) => allowed.includes(r));
}
