/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Thin layer for the platform charges that have NO backend endpoint on main yet (D618): per-module prices, add-ons, data / storage charges,
 * usage and API rates, support tiers, research-data licensing, messaging pass-through, tax and currency. Until the endpoint exists these are
 * kept in THIS browser only and the screen says so. Replace load/save with the real client; nothing else changes. No default amount exists.
 */
export const CHARGE_KINDS = ['module', 'add_on', 'data_storage', 'usage_api', 'support_tier', 'research_licence', 'messaging', 'other'] as const;
export type ChargeKind = (typeof CHARGE_KINDS)[number];

export interface PlatformCharge { id: string; kind: ChargeKind; name: string; unit: string; amountXaf: number }
export interface PlatformChargeSettings { currency: string; taxPct: number | null }
export interface PlatformChargesData { charges: PlatformCharge[]; settings: PlatformChargeSettings }

const KEY = 'mc_platform_charges_v1';
export const EMPTY_CHARGES: PlatformChargesData = { charges: [], settings: { currency: '', taxPct: null } };

export function loadPlatformCharges(): PlatformChargesData {
  try {
    const raw = window.localStorage.getItem(KEY);
    if (!raw) return EMPTY_CHARGES;
    const j = JSON.parse(raw);
    return { charges: Array.isArray(j.charges) ? j.charges : [], settings: { currency: String(j.settings?.currency ?? ''), taxPct: typeof j.settings?.taxPct === 'number' ? j.settings.taxPct : null } };
  } catch { return EMPTY_CHARGES; }
}
export function savePlatformCharges(d: PlatformChargesData): boolean {
  try { window.localStorage.setItem(KEY, JSON.stringify(d)); return true; } catch { return false; }
}

/** Validates a draft charge; returns an error text or null. Amounts are whole XAF; nothing is defaulted. */
export function validateCharge(c: { name: string; unit: string; amount: string }): string | null {
  if (!c.name.trim()) return 'name is required';
  if (!c.unit.trim()) return 'unit is required (for example per month, per GB, per SMS)';
  if (!/^\d+$/.test(c.amount.trim())) return 'amount must be a whole number of XAF';
  return null;
}
