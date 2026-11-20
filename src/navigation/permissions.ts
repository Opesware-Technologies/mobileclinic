/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * The single screen-permission check used by the sidebar, the bottom bar and the screen switch in App.tsx.
 * Developed by Opes Health Systems
 */
import type { AppRole } from '../types/index.ts';
import type { FacilityType } from '../types/index.ts';
import { TAB_BY_ID, DYNAMIC_PREFIXES, canonicalTab } from './tabs';
import { facilityIncludesTab, normalizeFacilityType, PLATFORM_ROLES } from '../platform/facilityTypes';

/**
 * Facility type of the signed-in account. App sets it from currentUser.facilityType on every render (before the sidebar,
 * the top bar and the screen switch read it); absent = 'hospital' (full scope).
 */
let activeFacilityType: FacilityType = 'hospital';
export function setActiveFacilityType(type: FacilityType | undefined | null): void { activeFacilityType = normalizeFacilityType(type); }
export function getActiveFacilityType(): FacilityType { return activeFacilityType; }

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

/**
 * True when any of the given roles may open the screen AND the account's facility type includes it (the platform console roles
 * are not limited by a facility type). Unknown screens are never visible. `facilityType` defaults to the signed-in account's.
 */
export function canSeeTab(roles: AppRole | readonly AppRole[] | undefined | null, tab: string, facilityType: FacilityType = activeFacilityType): boolean {
  const list = asList(roles);
  const id = canonicalTab(tab);
  if (!list.some((r) => PLATFORM_ROLES.includes(r)) && !facilityIncludesTab(facilityType, id)) return false;
  const def = TAB_BY_ID[id];
  if (def) return def.roles.some((r) => list.includes(r));
  const dyn = DYNAMIC_PREFIXES.find((p) => id.startsWith(p.prefix) && id.length > p.prefix.length);
  return !!dyn && dyn.roles.some((r) => list.includes(r));
}

export function tabStatus(roles: AppRole | readonly AppRole[] | undefined | null, tab: string, facilityType: FacilityType = activeFacilityType): TabStatus {
  if (!isKnownTab(tab)) return 'not-found';
  return canSeeTab(roles, tab, facilityType) ? 'ok' : 'forbidden';
}
