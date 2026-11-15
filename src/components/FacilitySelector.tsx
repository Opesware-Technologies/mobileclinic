/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Facility selector (D713) from GET /api/v1/platform/identity/me, behind the build flag VITE_OPES_FACILITY_SELECTOR=on (default OFF: renders nothing).
 * Shows the server facility ids the caller may use ('*' = whole tenant), the tenant status and any server warnings when the server supplies them
 * (those two fields are read defensively: the contract on this build does not list them yet). A failed read is shown, never hidden, and no facility
 * is guessed. Only the chosen id is kept (sessionStorage convenience); no token is read or stored here.
 */
import React, { useEffect, useState } from 'react';
import { adminT, type AdminLanguage } from '../i18n/adminScreens';
import { useRuntimeApi, describeProblem } from '../api/kernelSource';
import { createIdentityApi, type IdentityMe } from '../api/identityApi';
import { facilitySelectorEnabled, getActiveFacility, setActiveFacility } from '../api/activeFacility';

type MeExtra = IdentityMe & { tenantStatus?: string | null; warnings?: string[] | null };

export const FacilitySelector: React.FC<{ language?: AdminLanguage; enabled?: boolean }> = ({ language = 'en', enabled }) => {
  const on = enabled ?? facilitySelectorEnabled();
  const t = adminT(language);
  const api = useRuntimeApi(createIdentityApi);
  const [me, setMe] = useState<MeExtra | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [chosen, setChosen] = useState<string>(getActiveFacility() ?? '');

  useEffect(() => {
    if (!on || !api) return;
    let live = true;
    api.me().then(
      (r) => { if (!live) return; setMe(r as MeExtra); setError(null);
        const ids = r.facilityIds ?? [];
        const keep = getActiveFacility();
        if (keep && !ids.includes(keep)) { setActiveFacility(null); setChosen(''); }
        else if (!keep && ids.length === 1) { setActiveFacility(ids[0]); setChosen(ids[0]); } },
      (e) => { if (live) { setMe(null); setError(describeProblem(e, language === 'fr' ? 'fr' : 'en')); } },
    );
    return () => { live = false; };
  }, [on, api, language]);

  if (!on || !api) return null;
  const ids = me?.facilityIds ?? [];
  const label = (id: string) => (id === '*' ? t('Whole tenant') : id);
  return (
    <div className="px-4 py-2 border-b bg-white dark:bg-slate-900 text-xs flex flex-wrap items-center gap-3" lang={language} role="region" aria-label={t('Facility selector')}>
      {error && <span role="alert" className="text-rose-800">{t('Facility list not available')}: {error}</span>}
      {me && (
        <>
          <label className="flex items-center gap-2">
            <span className="font-bold">{t('Active facility')}</span>
            <select aria-label={t('Active facility')} value={chosen} className="border rounded px-2 py-1"
              onChange={(e) => { setChosen(e.target.value); setActiveFacility(e.target.value || null); }}>
              <option value="">-</option>
              {ids.map((id) => <option key={id} value={id}>{label(id)}</option>)}
            </select>
          </label>
          {me.tenantStatus && <span>{t('Tenant status')}: <strong>{me.tenantStatus}</strong></span>}
          {me.mfaVerified && <span>{t('Signed in with multi-factor')}</span>}
          {(me.warnings ?? []).length > 0 && (
            <ul role="alert" aria-label={t('Warnings')} className="text-amber-900 bg-amber-50 border border-amber-300 rounded px-2 py-1">
              {(me.warnings ?? []).map((w) => <li key={w}>{w}</li>)}
            </ul>
          )}
        </>
      )}
    </div>
  );
};
