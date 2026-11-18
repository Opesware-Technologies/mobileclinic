/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Tenant admin's own subscription + billing standing (api.platform_subscription). Read only. Flag OFF: renders nothing and
 * makes no request. Failures are shown as RFC 9457 messages, never replaced by invented values.
 */
import React from 'react';
import { useModuleApi, useApiRead } from '../api/moduleSource';
import { createMySubscriptionApi } from '../api/platformBillingApi';
import { PanelShell, ErrorBanner, usePt } from './platformWiringUi';

export const MySubscriptionPanel: React.FC<{ language?: string }> = ({ language }) => {
  const t = usePt(language);
  const api = useModuleApi('platform_subscription', createMySubscriptionApi);
  const sub = useApiRead(api, async (a) => [await a.getMySubscription()]);
  const standing = useApiRead(api, async (a) => [await a.getBillingStanding()]);
  if (!api) return null;
  const s = sub.items?.[0];
  const b = standing.items?.[0];
  const fmt = (v: unknown) => (v === null || v === undefined || v === '' ? t('Not set') : String(v));
  return (
    <PanelShell title={t('My subscription')} testId="my-subscription-panel" language={language}>
      <p className="text-slate-500">{t('Read only: values are exactly what the platform administrator configured.')}</p>
      {sub.loadError && <ErrorBanner>{t('Subscription could not be loaded')}: {sub.loadError}</ErrorBanner>}
      {standing.loadError && <ErrorBanner>{t('Billing standing could not be loaded')}: {standing.loadError}</ErrorBanner>}
      {sub.loading && <p role="status">{t('Loading...')}</p>}
      {s && (
        <dl className="grid grid-cols-2 gap-x-4 gap-y-1">
          <dt>{t('Plan')}</dt><dd>{s.planName}</dd>
          <dt>{t('Status')}</dt><dd>{s.status}</dd>
          <dt>{t('Billing cycle')}</dt><dd>{s.billingCycle}</dd>
          <dt>{t('Monthly fee')}</dt><dd>{s.monthlyFeeXaf == null ? t('Not set') : `${s.monthlyFeeXaf} ${s.currency}`}</dd>
          <dt>{t('Trial started')}</dt><dd>{fmt(s.trialStartedAt)}</dd>
          <dt>{t('Trial ends')}</dt><dd>{fmt(s.trialEndsAt)}</dd>
          <dt>{t('Max beds')}</dt><dd>{fmt(s.entitlements.maxBeds)}</dd>
          <dt>{t('Max active staff users')}</dt><dd>{fmt(s.entitlements.maxActiveStaffUsers)}</dd>
          <dt>{t('Max facilities')}</dt><dd>{fmt(s.entitlements.maxFacilities)}</dd>
          <dt>{t('API modules included')}</dt><dd>{(s.entitlements.apiModules ?? []).join(', ') || t('none')}</dd>
        </dl>
      )}
      {s && s.unconfigured.length > 0 && <p>{t('Not yet configured by the platform administrator')}: {s.unconfigured.join(', ')}</p>}
      {b && (
        <div data-testid="billing-standing" className="p-2 rounded border">
          <strong>{t('Billing standing')}: {t(b.state)}</strong>
          {b.graceEndsAt && <div>{t('Grace period ends')}: {b.graceEndsAt}</div>}
          {b.overdueSince && <div>{t('Overdue since')}: {b.overdueSince}</div>}
          {b.restrictsWrites && <div role="alert">{t('Writes are currently restricted because of billing standing.')}</div>}
        </div>
      )}
    </PanelShell>
  );
};
