/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * D158: there is no typed API for mobile-money gateway configuration, gateway logs or real gateway collection. When
 * api.revenue_cycle is ON for the tenant, gateway actions in PaymentGatewayManager and PatientPortal are REFUSED visibly
 * instead of writing offline payments that the server-side ledger would never see. Flag OFF => old behaviour untouched.
 */
import { useModuleApi } from './moduleSource';

export const GATEWAY_REFUSED =
  'Mobile-money gateway actions are not connected to the server API (no gateway API exists yet). Nothing was changed and no payment was recorded. Record payments at the cashier (Revenue hub).';

/** true when the revenue ledger lives on the server for this tenant (gateway actions must then be refused). */
export function useServerLedger(): boolean {
  return useModuleApi('revenue_cycle', (c) => c) !== null;
}
