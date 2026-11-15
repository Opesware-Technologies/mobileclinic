/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * SaaS plan prices are set by the platform administrator (docs/PRICING.md) and read from GET /plans of the control plane. The UI ships no plan
 * price: when the endpoint is unavailable or a plan has no configured fee, priceFor() answers null and the screen shows "not configured".
 */
import { useEffect, useMemo, useState } from 'react';
import { useModuleApi } from '../api/moduleSource';
import { createControlPlaneApi, type CpPlan } from '../api/controlPlaneApi';

const norm = (s: string) => s.toLowerCase().replace(/[^a-z0-9]/g, '');

export function planPriceFor(plans: CpPlan[], name: string): number | null {
  const hit = plans.find((p) => norm(p.name) === norm(name));
  return hit && typeof hit.monthlyFeeXaf === 'number' ? hit.monthlyFeeXaf : null;
}

export function usePlanPrices(): { plans: CpPlan[]; priceFor: (name: string) => number | null } {
  const api = useModuleApi('platform_admin', createControlPlaneApi);
  const [plans, setPlans] = useState<CpPlan[]>([]);
  useEffect(() => {
    if (!api) { setPlans([]); return; }
    let live = true;
    api.listPlans().then((p) => { if (live) setPlans(Array.isArray(p) ? p : []); }, () => { if (live) setPlans([]); });
    return () => { live = false; };
  }, [api]);
  return useMemo(() => ({ plans, priceFor: (n: string) => planPriceFor(plans, n) }), [plans]);
}
