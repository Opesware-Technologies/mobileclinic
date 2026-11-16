/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Platform-operator billing screens (api.platform_admin): billing terms + overdue marker (If-Match, written reason, audited)
 * and subscription payment records (Idempotency-Key; insert-only; no money is collected here). Flag OFF: nothing, no request.
 */
import React, { useCallback, useEffect, useState } from 'react';
import { useModuleApi, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createBillingAdminApi, type BillingTerms, type CpSubscriptionPayment } from '../api/platformBillingApi';
import { toProblemInfo } from '../api/apiCommon';
import { PanelShell, ErrorBanner, OkBanner, Field, inputCls, btnCls, usePt } from './platformWiringUi';

interface Props { language?: string; tenants?: { id: string; name: string }[] }

function useTenantPick(tenants?: Props['tenants']) {
  const [tenantId, setTenantId] = useState('');
  useEffect(() => { if (!tenantId && tenants?.[0]) setTenantId(tenants[0].id); }, [tenants, tenantId]);
  return [tenantId, setTenantId] as const;
}

const TenantField: React.FC<{ t: (s: string) => string; tenants?: Props['tenants']; value: string; onChange: (v: string) => void }> = ({ t, tenants, value, onChange }) => (
  <Field label={t('Tenant ID')}>
    {(id) => tenants && tenants.length > 0
      ? <select id={id} value={value} onChange={(e) => onChange(e.target.value)} className={inputCls}>{tenants.map((x) => <option key={x.id} value={x.id}>{x.name} ({x.id})</option>)}</select>
      : <input id={id} value={value} onChange={(e) => onChange(e.target.value.trim())} className={inputCls} />}
  </Field>
);

export const BillingTermsPanel: React.FC<Props> = ({ language, tenants }) => {
  const t = usePt(language);
  const api = useModuleApi('platform_admin', createBillingAdminApi);
  const [tenantId, setTenantId] = useTenantPick(tenants);
  const [terms, setTerms] = useState<BillingTerms | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [ok, setOk] = useState<string | null>(null);
  const [contract, setContract] = useState('');
  const [grace, setGrace] = useState('');
  const [after, setAfter] = useState<'notify_only' | 'read_only'>('notify_only');
  const [reason, setReason] = useState('');
  const [overdue, setOverdue] = useState('');

  const apply = (r: BillingTerms) => { setTerms(r); setContract(r.contractReference ?? ''); setGrace(r.graceDays == null ? '' : String(r.graceDays)); setAfter(r.afterGraceAction ?? 'notify_only'); };
  const fail = (what: string) => (e: unknown) => setError(`${t(what)}: ${toProblemInfo(e).kind === 'precondition_failed' ? t('Another operator changed these terms (precondition failed). Reload and retry.') : problemMessage(e)}`);
  const load = useCallback(() => {
    if (!api || !tenantId) return;
    setError(null); setOk(null);
    api.getBillingTerms(tenantId).then(apply, (e) => { setTerms(null); setError(`${t('Terms not loaded')}: ${problemMessage(e)}`); });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [api, tenantId]);
  useEffect(load, [load]);
  if (!api) return null;

  const save = () => {
    if (!terms) return;
    if (!reason.trim()) { setError(t('A reason is required.')); return; }
    setError(null); setOk(null);
    api.setBillingTerms(tenantId, terms.version, { contractReference: contract.trim() || null, graceDays: grace === '' ? null : Number(grace), afterGraceAction: after, reason: reason.trim() })
      .then((r) => { apply(r); setOk(t('Terms saved and audited.')); }, fail('Terms not saved'));
  };
  const markOverdue = (clear: boolean) => {
    if (!reason.trim()) { setError(t('A reason is required.')); return; }
    setError(null); setOk(null);
    api.setBillingOverdue(tenantId, { overdueSince: clear || !overdue ? null : new Date(overdue).toISOString(), reason: reason.trim() })
      .then((r) => { apply(r); setOk(t('Overdue marker saved.')); }, fail('Overdue marker not saved'));
  };

  return (
    <PanelShell title={t('Billing terms (platform operator)')} testId="billing-terms-panel" language={language}>
      <TenantField t={t} tenants={tenants} value={tenantId} onChange={setTenantId} />
      <button type="button" onClick={load} className={btnCls}>{t('Load terms')}</button>
      {error && <ErrorBanner>{error}</ErrorBanner>}
      {ok && <OkBanner>{ok}</OkBanner>}
      {terms && (
        <div className="space-y-2">
          <div>{t('Computed standing')}: <strong>{t(terms.state)}</strong> · {t('Version')} {terms.version}{terms.overdueSince ? ` · ${t('Overdue since')} ${terms.overdueSince}` : ''}</div>
          <div className="flex flex-wrap gap-2">
            <Field label={t('Contract reference')}>{(id) => <input id={id} value={contract} onChange={(e) => setContract(e.target.value)} className={inputCls} />}</Field>
            <Field label={t('Grace days')}>{(id) => <input id={id} type="number" min={0} value={grace} onChange={(e) => setGrace(e.target.value)} className={inputCls} />}</Field>
            <Field label={t('Action after grace')}>{(id) => (
              <select id={id} value={after} onChange={(e) => setAfter(e.target.value as typeof after)} className={inputCls}>
                <option value="notify_only">{t('Notify only')}</option><option value="read_only">{t('Read only (restrict writes)')}</option>
              </select>)}</Field>
            <Field label={t('Overdue since (date)')}>{(id) => <input id={id} type="date" value={overdue} onChange={(e) => setOverdue(e.target.value)} className={inputCls} />}</Field>
          </div>
          <Field label={t('Reason (required, audited)')}>{(id) => <input id={id} value={reason} onChange={(e) => setReason(e.target.value)} className={`${inputCls} w-full`} />}</Field>
          <div className="flex flex-wrap gap-2">
            <button type="button" onClick={save} className={btnCls}>{t('Save terms')}</button>
            <button type="button" onClick={() => markOverdue(false)} className={btnCls}>{t('Mark overdue')}</button>
            <button type="button" onClick={() => markOverdue(true)} className={btnCls}>{t('Clear overdue')}</button>
          </div>
        </div>
      )}
    </PanelShell>
  );
};

export const SubscriptionPaymentsPanel: React.FC<Props> = ({ language, tenants }) => {
  const t = usePt(language);
  const api = useModuleApi('platform_admin', createBillingAdminApi);
  const write = useIdempotentWrite();
  const [tenantId, setTenantId] = useTenantPick(tenants);
  const [rows, setRows] = useState<CpSubscriptionPayment[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [ok, setOk] = useState<string | null>(null);
  const [plan, setPlan] = useState('');
  const [amount, setAmount] = useState('');
  const [currency, setCurrency] = useState('');
  const [provider, setProvider] = useState('');
  const [tick, setTick] = useState(0);

  useEffect(() => {
    if (!api) return;
    let live = true;
    (tenantId ? api.listTenantPayments(tenantId) : api.listPayments()).then(
      (r) => { if (live) { setRows(Array.isArray(r) ? r : []); setError(null); } },
      (e) => { if (live) { setRows(null); setError(`${t('Payments not loaded')}: ${problemMessage(e)}`); } });
    return () => { live = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [api, tenantId, tick]);
  if (!api) return null;

  const record = () => {
    const amt = Number(amount);
    if (!tenantId || !plan.trim() || !Number.isInteger(amt) || amt <= 0 || !currency.trim() || !provider.trim()) { setError(t('Plan, a positive whole amount, currency and provider are required.')); return; }
    const input = { planName: plan.trim(), amount: amt, currency: currency.trim(), provider: provider.trim() };
    setError(null); setOk(null);
    write({ tenantId, ...input }, (key) => api.recordPayment(tenantId, input, key)).then(
      () => { setOk(t('Payment recorded.')); setPlan(''); setAmount(''); setTick((n) => n + 1); },
      (e) => setError(`${t('Payment not recorded')}: ${problemMessage(e)}`));
  };

  return (
    <PanelShell title={t('Subscription payments')} testId="subscription-payments-panel" language={language}>
      <p className="text-slate-500">{t('Recorded payments are insert-only; this screen does not collect money.')}</p>
      <TenantField t={t} tenants={tenants} value={tenantId} onChange={setTenantId} />
      {error && <ErrorBanner>{error}</ErrorBanner>}
      {ok && <OkBanner>{ok}</OkBanner>}
      <div className="flex flex-wrap gap-2">
        <Field label={t('Plan name')}>{(id) => <input id={id} value={plan} onChange={(e) => setPlan(e.target.value)} className={inputCls} />}</Field>
        <Field label={t('Amount (whole units)')}>{(id) => <input id={id} inputMode="numeric" value={amount} onChange={(e) => setAmount(e.target.value)} className={inputCls} />}</Field>
        <Field label={t('Currency')}>{(id) => <input id={id} value={currency} onChange={(e) => setCurrency(e.target.value)} className={inputCls} />}</Field>
        <Field label={t('Provider')}>{(id) => <input id={id} value={provider} onChange={(e) => setProvider(e.target.value)} className={inputCls} />}</Field>
      </div>
      <button type="button" onClick={record} className={btnCls}>{t('Record payment')}</button>
      <table className="w-full text-left">
        <thead><tr><th scope="col">{t('Clinic')}</th><th scope="col">{t('Plan')}</th><th scope="col">{t('Amount')}</th><th scope="col">{t('Provider')}</th><th scope="col">{t('Recorded at')}</th><th scope="col">{t('Recorded by')}</th></tr></thead>
        <tbody>{(rows ?? []).map((p) => <tr key={p.id}><td>{p.hospitalName}</td><td>{p.planName}</td><td>{p.amount} {p.currency}</td><td>{p.provider}</td><td>{p.recordedAt}</td><td>{p.recordedBy}</td></tr>)}</tbody>
      </table>
    </PanelShell>
  );
};
