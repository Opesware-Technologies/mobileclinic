/**
 * Pure workspace filters. Rule: role check AND (no workspace => today's role-only behaviour; workspace => it must list the item).
 * Hide, never block: deep links still open, the server still answers per RBAC.
 */
import type { Workspace } from './types';

export const screenInWorkspace = (ws: Workspace | null | undefined, screen: string) => !ws || ws.mobile.screens.includes(screen);
export const queueInWorkspace = (ws: Workspace | null | undefined, queue: string) => !ws || ws.mobile.queues.includes(queue);
export const quickActionInWorkspace = (ws: Workspace | null | undefined, id: string) => !ws || ws.quickActions.some((a) => a.id === id);

/** Home sections: without a workspace, the role plan as is; with one, only the listed ids, in the server's order. */
export function orderHome<T extends { id: string }>(defs: T[], ws: Workspace | null | undefined): T[] {
  if (!ws) return defs;
  const order = ws.home.map((h) => h.id);
  return defs.filter((d) => order.includes(d.id)).sort((a, b) => order.indexOf(a.id) - order.indexOf(b.id));
}

/** The facility the workspace is fetched for: the switcher's choice, else the only/first allowed facility, else the first named one. */
export function workspaceFacility(selected: string | null, allowed: readonly string[], named?: readonly { facilityId: string }[]): string | null {
  if (selected) return selected;
  const own = allowed.filter((f) => f !== '*');
  return own[0] ?? named?.[0]?.facilityId ?? null;
}
