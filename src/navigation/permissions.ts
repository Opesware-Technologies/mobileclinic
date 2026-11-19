/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * The single screen-permission check used by the sidebar, the bottom bar and the screen switch in App.tsx.
 * Developed by Opes Health Systems
 */
import type { AppRole } from '../types/index.ts';
import { TAB_BY_ID, DYNAMIC_PREFIXES, canonicalTab } from './tabs';

export type TabStatus = 'ok' | 'forbidden' | 'not-found';

function asList(roles: AppRole | readonly AppRole[] | undefined | null): readonly AppRole[] {
  if (!roles) return [];
  return typeof roles === 'string' ? [roles] : roles;
}

/** Whether the screen id (or one of its aliases / dynamic module ids) exists. */
export function isKnownTab(tab: string): boolean {
  const id = canonicalTab(tab);
  return !!TAB_BY_ID[id] || DYNAMIC_PREFIXES.some((p) => id.startsWith(p.prefix) && id.length > p.prefix.length);
}

/** True when any of the given roles may open the screen. Unknown screens are never visible. */
export function canSeeTab(roles: AppRole | readonly AppRole[] | undefined | null, tab: string): boolean {
  const list = asList(roles);
  const id = canonicalTab(tab);
  const def = TAB_BY_ID[id];
  if (def) return def.roles.some((r) => list.includes(r));
  const dyn = DYNAMIC_PREFIXES.find((p) => id.startsWith(p.prefix) && id.length > p.prefix.length);
  return !!dyn && dyn.roles.some((r) => list.includes(r));
}

export function tabStatus(roles: AppRole | readonly AppRole[] | undefined | null, tab: string): TabStatus {
  if (!isKnownTab(tab)) return 'not-found';
  return canSeeTab(roles, tab) ? 'ok' : 'forbidden';
}
