/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Go-live admin dashboard (D260-D261): the current tenant's api.<module> flags (GET /api/v1/platform/api-flags, read-only)
 * next to the open launch blockers from docs/LAUNCH_BLOCKERS.md (generated at build time). Nothing here changes a flag or
 * decides a blocker; it only shows what is ON/OFF and which written blockers apply. Unknown/failed flag read = all OFF, shown.
 */
import React, { useEffect, useMemo, useState } from 'react';
import { Rocket, AlertTriangle } from 'lucide-react';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from '../api/apiRuntime';
import type { ApiModule, ModuleFlags } from '../api/opesClient';
import { LAUNCH_BLOCKERS } from '../goLive/launchBlockers.generated';

export const GO_LIVE_MODULES: ApiModule[] = [
  'patient_access', 'outpatient_clinical', 'orders_medication', 'diagnostics', 'inpatient_acute', 'specialties', 'public_health',
  'patient_engagement', 'revenue_cycle', 'hospital_operations', 'workforce', 'governance', 'research_ctms', 'analytics_ai',
  'platform_admin', 'keys', 'webhooks',
  /*MODC*/
  'linen_laundry', 'housekeeping', 'cssd', 'budgeting_treasury_assets', 'charity_donor_grants', 'clinical_coding_cdi', 'contact_centre', 'chw_mobile', 'immunisation_cold_chain', 'dermatology_wound_care', 'sports_pain_integrative', 'occupational_health', 'fertility_ivf', 'forensic_medico_legal', 'transplant_management', 'clinical_nutrition', 'home_health_palliative', 'dietary_food_services',
  /*MODC-END*/
  'data_master', 'clinical_media', 'health_information_mgmt', 'long_term_care',
  'school_health', 'correctional_health', 'committees_policies', 'patient_relations',
  'infection_control', 'medico_legal_roi', 'document_services', 'vigilance',
  'analytics_bi',
  'linen_laundry', 'housekeeping', 'cssd', 'budgeting_treasury_assets',
  /*REGISTERS*/
  'medical_waste', 'facility_preparedness', 'staff_learning', 'medical_education', 'mortuary', 'patient_transport', 'ambulance_fleet', 'visitor_security', 'quality_incidents', 'clinical_comms', 'ctms_studies', 'ai_services',
  'secure_comms',
  /*REGISTERS-END*/
  /*CLINICAL*/
  'consent', 'clinician_inbox', 'anatomic_pathology', 'procedure_diagnostics', 'blood_bank', 'emergency', 'theatre', 'neonatal',
  'dental', 'ophthalmology', 'ent', 'oncology', 'nephrology', 'cardiology', 'neurology', 'behavioural_health', 'rehabilitation',
  /*CLINICAL-END*/
];

export const GoLiveDashboard: React.FC<{ language?: 'en' | 'fr' }> = ({ language = 'en' }) => {
  const fr = language === 'fr';
  const [rtVersion, setRtVersion] = useState(getApiRuntimeVersion());
  useEffect(() => subscribeApiRuntime(() => setRtVersion(getApiRuntimeVersion())), []);
  const rt = useMemo(() => getApiRuntime(), [rtVersion]);
  const [flags, setFlags] = useState<ModuleFlags | null>(null);
  useEffect(() => {
    let live = true;
    if (rt) void rt.flags.get().then((f) => { if (live) setFlags(f); });
    return () => { live = false; };
  }, [rt]);

  const always = LAUNCH_BLOCKERS.filter((b) => b.level === 'LC');
  const t = (en: string, frText: string) => (fr ? frText : en);

  return (
    <div className="max-w-6xl mx-auto p-4 md:p-6 space-y-6 text-xs" lang={language}>
      <h1 className="text-lg font-bold flex items-center gap-2"><Rocket className="w-5 h-5 text-teal-700" aria-hidden="true" />{t('Go-live status', 'État de mise en service')}</h1>
      {!rt && (
        <div role="status" className="p-3 rounded-xl border bg-slate-50">
          {t('The server API is not configured in this app: every module runs on the offline engine.', "L'API serveur n'est pas configurée dans cette application : tous les modules utilisent le moteur hors ligne.")}
        </div>
      )}

      <section aria-labelledby="golive-flags">
        <h2 id="golive-flags" className="text-sm font-bold mb-2">{t('Modules for this tenant', 'Modules pour ce locataire')}</h2>
        <table className="w-full border" data-testid="golive-flags">
          <thead><tr className="bg-slate-50 text-left">
            <th scope="col" className="p-1.5">{t('Module flag', 'Indicateur du module')}</th>
            <th scope="col" className="p-1.5">{t('State', 'État')}</th>
            <th scope="col" className="p-1.5">{t('Blockers that apply when ON', 'Blocages applicables si activé')}</th>
          </tr></thead>
          <tbody>
            {GO_LIVE_MODULES.map((m) => {
              const on = flags?.[m] === true;
              const blockers = LAUNCH_BLOCKERS.filter((b) => b.flags.includes(m));
              return (
                <tr key={m} className="border-t align-top">
                  <th scope="row" className="p-1.5 font-mono font-normal text-left">api.{m}</th>
                  <td className="p-1.5"><span className={`px-2 py-0.5 rounded font-bold ${on ? 'bg-emerald-100 text-emerald-900' : 'bg-slate-100 text-slate-700'}`}>{on ? t('ON', 'ACTIVÉ') : t('OFF', 'DÉSACTIVÉ')}</span></td>
                  <td className="p-1.5">
                    {blockers.length === 0 ? '—' : (
                      <ul className="space-y-0.5">
                        {blockers.map((b) => (
                          <li key={b.key} className={on ? 'text-rose-800 font-semibold' : 'text-slate-600'}>
                            {on && <AlertTriangle className="inline w-3 h-3 mr-1" aria-label={t('open blocker on an active module', 'blocage ouvert sur un module actif')} />}
                            <span className="font-mono">{b.key}</span> · {b.owner}: {b.decision}
                          </li>
                        ))}
                      </ul>
                    )}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </section>

      <section aria-labelledby="golive-lc">
        <h2 id="golive-lc" className="text-sm font-bold mb-2">{t('Launch-critical for every tenant', 'Critiques pour tout lancement')} ({always.length})</h2>
        <ul className="divide-y border rounded" data-testid="golive-lc">
          {always.map((b) => (
            <li key={b.key} className="p-2"><span className="font-mono font-bold">{b.key}</span> · {b.section} · <em>{b.owner}</em><div>{b.why}</div><div className="text-slate-600">{t('Minimal decision', 'Décision minimale')}: {b.decision}</div></li>
          ))}
        </ul>
        <p className="mt-2 text-slate-500">{t('Source: docs/LAUNCH_BLOCKERS.md (generated at build time). Decisions belong to the named owners.', 'Source : docs/LAUNCH_BLOCKERS.md (généré à la compilation). Les décisions appartiennent aux responsables nommés.')}</p>
      </section>
    </div>
  );
};
