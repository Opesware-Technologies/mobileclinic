/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * D713: the facility the user chose in the facility selector (a SERVER facility id from GET /api/v1/platform/identity/me, or '*' = whole tenant).
 * Facility ids are not secrets; the choice is kept in sessionStorage only as a per-tab convenience (wrapped: storage may be blocked).
 * No screen is rewired to read it yet: it replaces the typed "Facility ID" boxes screen by screen in later PRs (blocker I2).
 */
const KEY = 'opes_active_facility';
let current: string | null = null;
const listeners = new Set<() => void>();

export function getActiveFacility(): string | null {
  if (current !== null) return current;
  try { current = window.sessionStorage.getItem(KEY); } catch { /* storage blocked */ }
  return current;
}
export function setActiveFacility(id: string | null): void {
  current = id;
  try { if (id === null) window.sessionStorage.removeItem(KEY); else window.sessionStorage.setItem(KEY, id); } catch { /* storage blocked */ }
  listeners.forEach((l) => l());
}
export function subscribeActiveFacility(fn: () => void): () => void { listeners.add(fn); return () => { listeners.delete(fn); }; }

/** Facility selector flag: build-time VITE_OPES_FACILITY_SELECTOR=on, default OFF. */
export function facilitySelectorEnabled(): boolean {
  try { return (import.meta as { env?: Record<string, string | undefined> }).env?.VITE_OPES_FACILITY_SELECTOR === 'on'; } catch { return false; }
}
