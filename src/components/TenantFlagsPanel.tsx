/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Tenant flags panel for the SaaS console (D273-D274): read one tenant's api.<module> flags and set / clear ONE flag after an
 * explicit confirmation. The change is audited by the server (platform chain); the screen shows the returned old -> new state.
 * 403 / 404 and every other refusal are shown, never retried silently, and nothing is changed locally on failure.
 */
import React, { useEffect, useState } from 'react';
import { ToggleRight } from 'lucide-react';
import { newIdempotencyKey, toProblemInfo } from '../api/apiCommon';
import type { CpFlagResult, CpFlagState, createControlPlaneApi } from '../api/controlPlaneApi';

type Cp = ReturnType<typeof createControlPlaneApi>;
type Pending = { module: string; action: 'on' | 'off' | 'clear'; key: string };

export const TenantFlagsPanel: React.FC<{ cp: Cp; tenants: { id: string; name: string }[] }> = ({ cp, tenants }) => {
  const [tenantId, setTenantId] = useState(tenants[0]?.id ?? '');
  const [flags, setFlags] = useState<CpFlagState[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [pending, setPending] = useState<Pending | null>(null);
  const [result, setResult] = useState<CpFlagResult | null>(null);
  const [tick, setTick] = useState(0);

  useEffect(() => { if (!tenantId && tenants[0]) setTenantId(tenants[0].id); }, [tenants, tenantId]);
  useEffect(() => {
    if (!tenantId) return;
    let live = true;
    setFlags(null);
    cp.getTenantFlags(tenantId).then((r) => { if (live) { setFlags(r.flags); setError(null); } },
      (e) => { if (live) setError(`Flags not loaded: ${refusal(e)}`); });
    return () => { live = false; };
  }, [cp, tenantId, tick]);

  const ask = (module: string, action: Pending['action']) => {
    // One key per confirmed intent; a retry of the same confirmation reuses it.
    setPending((p) => (p && p.module === module && p.action === action ? p : { module, action, key: newIdempotencyKey() }));
    setResult(null); setError(null);
  };
  const confirm = () => {
    if (!pending) return;
    const call = pending.action === 'clear'
      ? cp.clearTenantFlag(tenantId, pending.module, pending.key)
      : cp.setTenantFlag(tenantId, pending.module, pending.action === 'on', pending.key);
    call.then((r) => { setResult(r); setPending(null); setTick((n) => n + 1); }, (e) => setError(`Flag not changed: ${refusal(e)}`));
  };

  const state = (f: CpFlagState) => (f.explicit ? (f.enabled ? 'ON' : 'OFF (set)') : 'OFF (default)');
  return (
    <section aria-labelledby="tenant-flags" data-testid="tenant-flags-panel" className="p-4 rounded-xl border bg-white dark:bg-slate-900 space-y-3 text-xs">
      <h2 id="tenant-flags" className="text-sm font-bold flex items-center gap-2"><ToggleRight className="w-4 h-4 text-teal-700" aria-hidden="true" />Tenant module flags</h2>
      <label className="flex items-center gap-2">Tenant
        <select aria-label="Tenant for flags" value={tenantId} onChange={(e) => { setTenantId(e.target.value); setPending(null); setResult(null); }} className="border rounded px-2 py-1">
          {tenants.map((t) => <option key={t.id} value={t.id}>{t.name} ({t.id})</option>)}
        </select>
      </label>
      {error && <div role="alert" aria-live="assertive" className="p-2 rounded bg-rose-50 border border-rose-200 text-rose-900">{error}</div>}
      {result && (
        <div role="status" aria-live="polite" className="p-2 rounded bg-emerald-50 border border-emerald-200">
          {result.replayed ? 'Already applied (idempotent replay): ' : 'Recorded in the platform audit trail: '}
          api.{result.flag.module} {result.previous ? `${state(result.previous)} → ` : ''}{state(result.flag)} for {result.tenantId}
        </div>
      )}
      {pending && (
        <div role="dialog" aria-label="Confirm flag change" className="p-3 rounded border border-amber-300 bg-amber-50 space-y-2">
          <p>Confirm: {pending.action === 'clear' ? 'clear (back to default OFF)' : `turn ${pending.action.toUpperCase()}`} <strong>api.{pending.module}</strong> for tenant <strong>{tenantId}</strong>? This changes what every user of that tenant sees.</p>
          <div className="flex gap-2">
            <button type="button" onClick={confirm} className="px-3 py-1 rounded bg-teal-700 text-white font-bold">Confirm change</button>
            <button type="button" onClick={() => setPending(null)} className="px-3 py-1 rounded border">Cancel</button>
          </div>
        </div>
      )}
      {flags === null && !error && <p>Loading flags…</p>}
      {flags && (
        <table className="w-full border">
          <thead><tr className="bg-slate-50 text-left"><th scope="col" className="p-1">Module</th><th scope="col" className="p-1">State</th><th scope="col" className="p-1">Change</th></tr></thead>
          <tbody>
            {flags.map((f) => (
              <tr key={f.module} className="border-t">
                <th scope="row" className="p-1 font-mono font-normal text-left">api.{f.module}</th>
                <td className="p-1">{state(f)}</td>
                <td className="p-1 flex gap-1">
                  {!(f.explicit && f.enabled) && <button type="button" className="px-2 py-0.5 border rounded" aria-label={`Turn on api.${f.module}`} onClick={() => ask(f.module, 'on')}>Turn on</button>}
                  {!(f.explicit && !f.enabled) && <button type="button" className="px-2 py-0.5 border rounded" aria-label={`Turn off api.${f.module}`} onClick={() => ask(f.module, 'off')}>Turn off</button>}
                  {f.explicit && <button type="button" className="px-2 py-0.5 border rounded" aria-label={`Clear api.${f.module}`} onClick={() => ask(f.module, 'clear')}>Clear</button>}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
};

function refusal(e: unknown): string {
  const p = toProblemInfo(e);
  if (p.status === 403) return `refused (403): platform_admin role required. ${p.message}`;
  if (p.status === 404) return `not found (404): the control plane is off or the tenant/module does not exist. ${p.message}`;
  return p.message;
}
