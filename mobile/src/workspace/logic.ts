/**
 * Pure workspace filters. Rule: role check AND (no workspace => today's role-only behaviour; workspace => it must list the item).
 * Hide, never block: deep links still open, the server still answers per RBAC.
 */
import { CATALOGUE_SCREENS } from './catalogue';
import type { Workspace } from './types';

/** Screens the workspace catalogue does not know (e.g. achievements, nfcTap: not in V60703 yet) stay role-only: never hidden by a workspace. */
export const screenInWorkspace = (ws: Workspace | null | undefined, screen: string) => !ws || !CATALOGUE_SCREENS.has(screen) || ws.mobile.screens.includes(screen);
export const queueInWorkspace = (ws: Workspace | null | undefined, queue: string) => !ws || ws.mobile.queues.includes(queue);
export const quickActionInWorkspace = (ws: Workspace | null | undefined, id: string) => !ws || ws.quickActions.some((a) => a.id === id);

/** Home sections: without a workspace, the role plan as is; with one, only the listed ids, in the server's order. */
export function orderHome<T extends { id: string }>(defs: T[], ws: Workspace | null | undefined): T[] {
  if (!ws) return defs;
  const order = ws.home.map((h) => h.id);
  return defs.filter((d) => order.includes(d.id)).sort((a, b) => order.indexOf(a.id) - order.indexOf(b.id));
}

/**
 * The facility the workspace is fetched for: the switcher's choice, else the user's ONLY facility. With several facilities in scope
 * and none chosen ("All facilities"), null: the role-only view, never an arbitrary first facility (whose type could hide sections).
 */
export function workspaceFacility(selected: string | null, allowed: readonly string[], named?: readonly { facilityId: string }[]): string | null {
  if (selected && selected !== '*') return selected;
  const own = allowed.filter((f) => f !== '*');
  if (own.length) return own.length === 1 && !allowed.includes('*') ? own[0]! : null;
  return named?.length === 1 ? named[0]!.facilityId : null;
}
