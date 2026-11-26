/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DEMO_SEED (D611): the sample data in initialHospitalData.ts / enterpriseFacilityData.ts (tariffs, invoices, payments, subscriptions,
 * journal) is DEMO DATA with made-up prices. It is loaded only in demo/sandbox mode and never for a real clinic tenant.
 *
 * Demo/sandbox mode is ON when VITE_DEMO_SEED is "true", or when it is unset and no API runtime is configured (the stand-alone sandbox build).
 * It is OFF when VITE_DEMO_SEED is "false", or when an API runtime is configured (a tenant connected to a real server). The decision is read
 * when the data is first needed, so wiring the API runtime before the first read is enough.
 */
import { getApiRuntime } from '../api/apiRuntime';

export const DEMO_SEED_ENV = 'VITE_DEMO_SEED';

let override: boolean | null = null;
/** Tests and the sandbox launcher may force the mode. Pass null to go back to the rule above. */
export function setDemoSeedOverride(v: boolean | null): void { override = v; }

/**
 * Live-site demo logins (VITE_DEMO_LOGINS=true, owner decision 2026-11-26): the one-click demo roles stay on the live sign-in page.
 * Choosing one starts a demo session for THIS TAB only (sessionStorage): the page reloads into the offline sandbox (sample data,
 * no API runtime, no server token), so a demo user never reaches the server or any real tenant. Logout ends it.
 */
const LIVE_DEMO_KEY = 'opes.demo.session';
const LIVE_DEMO_PENDING = 'opes.demo.pending';
function ss(): Storage | null { try { return window.sessionStorage; } catch { return null; } }
export function liveDemoLoginsEnabled(): boolean {
  try { return (import.meta as { env?: Record<string, string | undefined> }).env?.VITE_DEMO_LOGINS === 'true'; } catch { return false; }
}
/** Server test accounts behind the live role buttons: username = prefix + role with '_' as '.', e.g. test.triage.nurse. Roles without one stay sandbox. */
const SERVER_TEST_ROLES = new Set(['admin', 'clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'radiographer', 'cashier', 'accountant', 'hr_payroll']);
export function liveDemoAccountFor(role: string): string | null {
  let prefix: string | undefined;
  try { prefix = (import.meta as { env?: Record<string, string | undefined> }).env?.VITE_DEMO_ACCOUNT_PREFIX?.trim(); } catch { prefix = undefined; }
  if (!prefix || !SERVER_TEST_ROLES.has(role)) return null;
  return prefix + role.replace(/_/g, '.');
}
export function isLiveDemoSession(): boolean { try { return ss()?.getItem(LIVE_DEMO_KEY) === '1'; } catch { return false; } }
/** Marks this tab as a demo session, remembers which demo entry to open, and reloads into the sandbox. */
export function beginLiveDemoSession(entryKey: string, path: string): void {
  try { ss()?.setItem(LIVE_DEMO_KEY, '1'); ss()?.setItem(LIVE_DEMO_PENDING, entryKey); } catch { return; }
  window.location.assign(path);
}
/** The demo entry chosen before the reload (read once). */
export function takePendingDemoEntry(): string | null {
  try { const v = ss()?.getItem(LIVE_DEMO_PENDING) ?? null; ss()?.removeItem(LIVE_DEMO_PENDING); return v; } catch { return null; }
}
export function endLiveDemoSession(): void { try { ss()?.removeItem(LIVE_DEMO_KEY); ss()?.removeItem(LIVE_DEMO_PENDING); } catch { /* ignore */ } }

export function isDemoSeedEnabled(): boolean {
  if (override !== null) return override;
  if (isLiveDemoSession()) return true;
  let env: string | undefined;
  try { env = (import.meta as { env?: Record<string, string | undefined> }).env?.[DEMO_SEED_ENV]; } catch { env = undefined; }
  if (env === 'true') return true;
  if (env === 'false') return false;
  return getApiRuntime() === null;
}

/** Returns the demo rows in demo mode, an empty list otherwise. */
export function demoOnly<T>(rows: readonly T[]): T[] { return isDemoSeedEnabled() ? [...rows] : []; }
