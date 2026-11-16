/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Two small read/record panels, each behind its own flag and rendering nothing (zero requests) when OFF:
 *  - SubscriptionPaymentsPanel (api.platform_admin, platform operator only): list and record subscription payments; recording carries an Idempotency-Key;
 *  - AgeBracketStatsPanel (api.patient_access): counts of patients by paediatric / adult / geriatric bracket (counts only, no patient data).
 */
import React, { useMemo, useState } from 'react';
import { useModuleApi } from '../api/moduleSource';
import { createSubscriptionPaymentsApi, createAgeBracketApi, type SubscriptionPaymentRequest } from '../api/financeGovernanceApi';
import { tr } from '../i18n/wiringScreens';
import { Btn, Feedback, Field, Shell, nonEmpty, num, useAction, type PanelProps, useList } from './wiring/kit.tsx';

export const SubscriptionPaymentsPanel: React.FC<PanelProps> = ({ language }) => {
  const api = useModuleApi('platform_admin', createSubscriptionPaymentsApi);
  const pays = useList(api, async (x) => await x.listAll(100));
  const [v, setV] = useState<Record<string, string>>({ currency: 'XAF' });
  const a = useAction(language);
  if (!api) return null;
  const t = tr(language);
  const set = (k: string) => (x: string) => setV((o) => ({ ...o, [k]: x }));
  const record = async () => {
    const amount = num(v.amount ?? '');
    if (!nonEmpty(v.tenantId ?? '') || !nonEmpty(v.planName ?? '') || amount === undefined || !Number.isInteger(amount) || amount < 0 || !/^[A-Z]{3}$/.test(v.currency ?? '') || !nonEmpty(v.provider ?? '')) {
      a.setNotice(null); a.setError(t('Tenant, plan, whole amount, 3-letter currency and provider are required.', 'Locataire, offre, montant entier, devise à 3 lettres et prestataire sont obligatoires.')); return;
    }
    const body: SubscriptionPaymentRequest = { planName: v.planName.trim(), amount, currency: v.currency, provider: v.provider.trim() };
    const out = await a.run(t('Payment not recorded', 'Paiement non enregistré'), { tenant: v.tenantId, body }, (key) => api.record(v.tenantId.trim(), body, key), t('Payment recorded.', 'Paiement enregistré.'));
    if (out) pays.reload();
  };
  return (
    <Shell testId="subscription-payments-panel" language={language} title={t('Subscription payments (platform)', 'Paiements d’abonnement (plateforme)')}>
      {pays.loadError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900">{t('Could not load payments', 'Impossible de charger les paiements')}: {pays.loadError}</div>}
      <table className="w-full text-left">
        <caption className="sr-only">{t('Subscription payments', 'Paiements d’abonnement')}</caption>
        <thead><tr><th scope="col">{t('Hospital', 'Hôpital')}</th><th scope="col">{t('Plan', 'Offre')}</th><th scope="col">{t('Amount', 'Montant')}</th><th scope="col">{t('Provider', 'Prestataire')}</th><th scope="col">{t('Recorded', 'Enregistré')}</th></tr></thead>
        <tbody>{(pays.items ?? []).map((p) => <tr key={p.id}><td>{p.hospitalName}</td><td>{p.planName}</td><td>{p.amount} {p.currency}</td><td>{p.provider}</td><td>{p.recordedAt}</td></tr>)}</tbody>
      </table>
      <fieldset className="border rounded p-2 grid gap-2 sm:grid-cols-3">
        <legend className="font-medium">{t('Record a payment', 'Enregistrer un paiement')}</legend>
        <Field label={t('Tenant ID', 'ID du locataire')} value={v.tenantId ?? ''} onChange={set('tenantId')} required />
        <Field label={t('Plan name', 'Nom de l’offre')} value={v.planName ?? ''} onChange={set('planName')} required />
        <Field type="number" label={t('Amount (whole units)', 'Montant (unités entières)')} value={v.amount ?? ''} onChange={set('amount')} required />
        <Field label={t('Currency (3 letters)', 'Devise (3 lettres)')} value={v.currency ?? ''} onChange={set('currency')} required />
        <Field label={t('Provider', 'Prestataire')} value={v.provider ?? ''} onChange={set('provider')} required />
        <div className="self-end"><Btn onClick={record} busy={a.busy}>{t('Record payment', 'Enregistrer le paiement')}</Btn></div>
      </fieldset>
      <Feedback error={a.error} notice={a.notice} />
    </Shell>
  );
};

export const AgeBracketStatsPanel: React.FC<PanelProps> = ({ language }) => {
  const api = useModuleApi('patient_access', createAgeBracketApi);
  const [archived, setArchived] = useState('false');
  const scoped = useMemo(() => (api ? { load: () => api.stats(archived === 'true') } : null), [api, archived]);
  const stats = useList(scoped, async (x) => [await x.load()]);
  if (!api) return null;
  const t = tr(language);
  const s = stats.items?.[0];
  return (
    <Shell testId="age-bracket-panel" language={language} title={t('Patients by age bracket (server)', 'Patients par tranche d’âge (serveur)')}>
      <Field type="checkbox" label={t('Include archived patients', 'Inclure les patients archivés')} value={archived} onChange={setArchived} />
      {stats.loadError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900">{t('Could not load the statistics', 'Impossible de charger les statistiques')}: {stats.loadError}</div>}
      <div role="status" aria-live="polite">
        {s && <dl className="grid grid-cols-[max-content_1fr] gap-x-3">
          <dt>{t('Total', 'Total')}</dt><dd>{s.total}</dd><dt>{t('Paediatric', 'Pédiatrie')}</dt><dd>{s.pediatric}</dd>
          <dt>{t('Adult', 'Adulte')}</dt><dd>{s.adult}</dd><dt>{t('Geriatric', 'Gériatrie')}</dt><dd>{s.geriatric}</dd>
        </dl>}
      </div>
    </Shell>
  );
};
