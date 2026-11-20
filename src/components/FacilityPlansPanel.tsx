/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * "Plans per facility type" on the console's Plans and pricing page: price per facility per month (XAF), the free trial and what each
 * plan includes. Defaults live in src/platform/pricing.ts. A plan that exists on the control plane (same name) is priced through the
 * existing PUT /plans/{id}/price; otherwise the edit is kept in this browser (offline / demo).
 * Developed by Opes Health Systems
 */
import React, { useState } from 'react';
import { Badge, Button, Table, controlCls } from './ui';
import { Panel } from './ui/page';
import type { CpPlan } from '../api/controlPlaneApi';
import { facilityTypeLabel } from '../platform/facilityTypes';
import { TRIAL_DAYS, facilityPlans, fcfa, savePlanPrice, startingPriceXaf, type FacilityPlan } from '../platform/pricing';
import { planPriceFor } from '../pricing/usePlanPrices';

export interface FacilityPlansPanelProps {
  language?: string;
  mayEdit: boolean;
  /** Control-plane plans (server mode); empty offline. */
  serverPlans?: CpPlan[];
  /** Saves a server plan's price (PUT /plans/{id}/price). */
  onSaveServerPrice?: (plan: CpPlan, monthlyFeeXaf: number) => Promise<void>;
}

export const FacilityPlansPanel: React.FC<FacilityPlansPanelProps> = ({ language, mayEdit, serverPlans = [], onSaveServerPrice }) => {
  const fr = language === 'fr';
  const L = (en: string, frs: string) => (fr ? frs : en);
  const priceFor = (n: string) => planPriceFor(serverPlans, n);
  const [plans, setPlans] = useState<FacilityPlan[]>(() => facilityPlans(priceFor));
  const [draft, setDraft] = useState<Record<string, string>>(() => Object.fromEntries(plans.map((p) => [p.id, String(p.monthlyFeeXaf)])));
  const [msg, setMsg] = useState<{ ok: boolean; text: string } | null>(null);

  const save = async (p: FacilityPlan) => {
    const raw = (draft[p.id] ?? '').trim();
    if (!/^\d+$/.test(raw)) { setMsg({ ok: false, text: L(`${p.name}: whole XAF only.`, `${p.nameFr} : XAF entiers uniquement.`) }); return; }
    const value = Number(raw);
    const server = serverPlans.find((s) => s.name.toLowerCase() === p.name.toLowerCase());
    try {
      if (server && onSaveServerPrice) await onSaveServerPrice(server, value);
      else { const err = savePlanPrice(p.id, value); if (err) throw new Error(err); }
      const next = facilityPlans(priceFor).map((x) => (x.id === p.id ? { ...x, monthlyFeeXaf: value } : x));
      setPlans(next);
      setMsg({ ok: true, text: L('Saved.', 'Enregistré.') });
    } catch (e) { setMsg({ ok: false, text: e instanceof Error ? e.message : String(e) }); }
  };

  return (
    <Panel title={L('Plans per facility type', 'Formules par type d’établissement')} data-testid="facility-plans">
      <p className="text-sm text-slate-600 mb-3">
        {L(`From ${fcfa(startingPriceXaf(priceFor))} per facility per month. Every new subscription starts with ${TRIAL_DAYS} days (3 months) free, then the plan's monthly price applies.`,
          `À partir de ${fcfa(startingPriceXaf(priceFor))} par établissement et par mois. Chaque nouvel abonnement commence par ${TRIAL_DAYS} jours (3 mois) gratuits, puis le prix mensuel de la formule s’applique.`)}
      </p>
      {msg && <p role={msg.ok ? 'status' : 'alert'} className={`text-sm mb-2 ${msg.ok ? 'text-emerald-800' : 'text-red-700'}`}>{msg.text}</p>}
      <Table label={L('Plans per facility type', 'Formules par type d’établissement')}>
        <thead>
          <tr>
            <th scope="col">{L('Facility type', 'Type d’établissement')}</th>
            <th scope="col">{L('Plan', 'Formule')}</th>
            <th scope="col">{L('Price per month (XAF)', 'Prix mensuel (XAF)')}</th>
            <th scope="col">{L('Free trial', 'Essai gratuit')}</th>
            <th scope="col">{L('What is included', 'Ce qui est inclus')}</th>
            <th scope="col" className="text-right"><span className="sr-only">{L('Actions', 'Actions')}</span></th>
          </tr>
        </thead>
        <tbody>
          {plans.map((p) => (
            <tr key={p.id} data-testid="facility-plan-row">
              <td className="whitespace-nowrap">{facilityTypeLabel(p.facilityType, language)}</td>
              <td className="whitespace-nowrap font-medium text-slate-900">{fr ? p.nameFr : p.name}</td>
              <td className="min-w-32">
                {mayEdit
                  ? <input className={controlCls} inputMode="numeric" aria-label={`${L('Price per month (XAF)', 'Prix mensuel (XAF)')} ${p.name}`} value={draft[p.id] ?? ''} onChange={(e) => setDraft({ ...draft, [p.id]: e.target.value })} />
                  : <span className="tabular-nums">{fcfa(p.monthlyFeeXaf)}</span>}
              </td>
              <td><Badge tone="info">{L(`${TRIAL_DAYS} days`, `${TRIAL_DAYS} jours`)}</Badge></td>
              <td className="text-slate-700">{fr ? p.includes.fr : p.includes.en}</td>
              <td className="text-right">{mayEdit && <Button size="sm" tone="plain" onClick={() => void save(p)} aria-label={`${L('Save', 'Enregistrer')} ${p.name}`}>{L('Save', 'Enregistrer')}</Button>}</td>
            </tr>
          ))}
        </tbody>
      </Table>
    </Panel>
  );
};
