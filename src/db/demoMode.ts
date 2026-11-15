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

export function isDemoSeedEnabled(): boolean {
  if (override !== null) return override;
  let env: string | undefined;
  try { env = (import.meta as { env?: Record<string, string | undefined> }).env?.[DEMO_SEED_ENV]; } catch { env = undefined; }
  if (env === 'true') return true;
  if (env === 'false') return false;
  return getApiRuntime() === null;
}

/** Returns the demo rows in demo mode, an empty list otherwise. */
export function demoOnly<T>(rows: readonly T[]): T[] { return isDemoSeedEnabled() ? [...rows] : []; }
