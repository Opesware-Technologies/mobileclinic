/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Platform-admin tenant onboarding wizard (D710-D711) on /api/v1/platform/control-plane (flag api.platform_admin):
 *   1 provision (plan, fee inside the configured band, trial)  2 api.<module> flags from the plan's entitlements
 *   3 first administrator  4 invoice preview.
 * Flag OFF: only an explanation (no offline version; the older offline wizard in SaaS Platform Admin is unchanged).
 * Every write is shown on failure (403/409/422 readably) and never falls back; creates reuse ONE Idempotency-Key per identical input.
 * No token, password or secret is entered, stored or logged here: the first admin is an identity-provider subject id.
 */
import React, { useRef, useState } from 'react';
import { Rocket } from 'lucide-react';
import { adminT, type AdminLanguage } from '../i18n/adminScreens';
import { useModuleApi, useApiRead, useIdempotentWrite } from '../api/moduleSource';
import { newIdempotencyKey } from '../api/apiCommon';
import { describeProblem } from '../api/kernelSource';
import { createControlPlaneApi, type CpTenant, type CpPlan, type CpInvoicePreview, type CpProvisionRequest } from '../api/controlPlaneApi';

const CATEGORIES: CpProvisionRequest['category'][] = ['National Referral', 'Regional Hospital', 'District Hospital', 'Sub-Divisional (CMA)', 'Integrated Health Centre (CSI)', 'Mobile Outreach Fleet', 'Faith-Based Mission'];
const CYCLES = ['monthly', 'quarterly', 'annual'] as const;
const TENANT_ID = /^[a-z0-9][a-z0-9_-]{2,62}$/;
const xaf = (n: number | null | undefined) => (n === null || n === undefined ? '-' : `${n.toLocaleString('en-US')} XAF`);

const inputCls = 'border rounded-lg px-2 py-1 text-xs w-full';
const btnCls = 'px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-bold disabled:opacity-50';

export const TenantOnboardingWizard: React.FC<{ language?: AdminLanguage }> = ({ language = 'en' }) => {
  const t = adminT(language);
  const lang = language === 'fr' ? 'fr' : 'en';
  const cp = useModuleApi('platform_admin', createControlPlaneApi);
  const plans = useApiRead(cp, async (a) => (await a.listPlans()) as CpPlan[]);
  const pricing = useApiRead(cp, async (a) => [(await a.getPricingSettings()).settings]);
  const band = pricing.items?.[0];
  const provisionWrite = useIdempotentWrite();
  const flagKeys = useRef(new Map<string, string>());

  const [step, setStep] = useState(1);
  const [tenant, setTenant] = useState<CpTenant | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [resumeId, setResumeId] = useState('');
  const [f, setF] = useState({
    tenantId: '', displayName: '', minsanteCode: '', category: CATEGORIES[2] as string, region: '', district: '', address: '',
    adminName: '', adminEmail: '', bedCapacity: '0', planId: '', status: 'trial', billingCycle: '', fee: '',
  });
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) => setF({ ...f, [k]: e.target.value });
  const [flags, setFlags] = useState<{ module: string; enabled: boolean; explicit: boolean }[] | null>(null);
  const [flagErrors, setFlagErrors] = useState<string[]>([]);
  const [admin, setAdmin] = useState({ subjectId: '', displayName: '', facilityIds: '', reason: '' });
  const [adminDone, setAdminDone] = useState<string | null>(null);
  const [cycle, setCycle] = useState<(typeof CYCLES)[number]>('monthly');
  const [invoice, setInvoice] = useState<CpInvoicePreview | null>(null);
  const [problems, setProblems] = useState<string[]>([]);

  if (!cp) {
    return (
      <div className="max-w-5xl mx-auto p-6" lang={language}>
        <div role="status" aria-live="polite" className="p-4 rounded-xl border border-slate-200 bg-slate-50 text-sm text-slate-700">
          {t('The control plane is OFF for this tenant (api.platform_admin). The onboarding wizard has no offline version.')}
        </div>
      </div>
    );
  }

  const fail = (what: string) => (e: unknown) => { setNotice(null); setError(`${t(what)}: ${describeProblem(e, lang)}`); };
  const plan = (plans.items ?? []).find((p) => p.id === f.planId);
  const tenantPlan = (plans.items ?? []).find((p) => p.id === (tenant?.planId ?? f.planId));

  const loadFlags = (id: string) => cp.getTenantFlags(id).then((r) => { setFlags(r.flags); setFlagErrors([]); }, fail('Flags could not be loaded'));
  const adopt = (tn: CpTenant, message: string) => {
    setTenant(tn); setError(null); setNotice(message); setStep(2); setCycle((tn.billingCycle as (typeof CYCLES)[number]) ?? 'monthly');
    setAdmin((a) => ({ ...a, facilityIds: tn.facilityIds.join(', ') }));
    void loadFlags(tn.tenantId);
  };

  const validate = (): string[] => {
    const problems: string[] = [];
    if (!TENANT_ID.test(f.tenantId)) problems.push(t('Tenant ID must be 3 to 63 characters: lowercase letters, digits, - or _.'));
    if (![f.displayName, f.minsanteCode, f.region, f.district, f.address, f.adminName, f.adminEmail].every((v) => v.trim())) problems.push(t('All identity fields are required.'));
    const feeGiven = f.fee.trim() !== '';
    const fee = Number(f.fee);
    if (feeGiven && (!Number.isInteger(fee) || fee < 0 || (band && band.minMonthlyFeeXaf != null && band.maxMonthlyFeeXaf != null && (fee < band.minMonthlyFeeXaf || fee > band.maxMonthlyFeeXaf)))) problems.push(t('The monthly fee is outside the allowed band.'));
    if (!feeGiven && plan && plan.monthlyFeeXaf == null) problems.push(t('This plan has no configured price: enter the monthly fee explicitly.'));
    if (!f.planId) problems.push(t('Choose a plan'));
    if (!f.billingCycle) problems.push(t('Choose the billing cycle from the signed contract.'));
    return problems;
  };

  const provision = (e: React.FormEvent) => {
    e.preventDefault();
    const p = validate();
    setProblems(p);
    if (p.length) return;
    const input: CpProvisionRequest = {
      tenantId: f.tenantId.trim(), displayName: f.displayName.trim(), minsanteCode: f.minsanteCode.trim(), category: f.category as CpProvisionRequest['category'],
      region: f.region.trim(), district: f.district.trim(), address: f.address.trim(), adminEmail: f.adminEmail.trim(), adminName: f.adminName.trim(),
      bedCapacity: Math.max(0, Math.floor(Number(f.bedCapacity) || 0)), planId: f.planId,
      status: f.status as 'trial' | 'active' | 'pending', billingCycle: f.billingCycle as CpProvisionRequest['billingCycle'],
      ...(f.fee.trim() ? { monthlyFeeXaf: Number(f.fee) } : {}),
    };
    setError(null);
    provisionWrite(input, (key) => cp.provisionTenant(input, key)).then((tn) => adopt(tn, t('Tenant provisioned')), fail('Tenant not provisioned'));
  };

  const flagKey = (module: string, enabled: boolean) => {
    const k = `${tenant?.tenantId}:${module}:${enabled}`;
    if (!flagKeys.current.has(k)) flagKeys.current.set(k, newIdempotencyKey());
    return { k, key: flagKeys.current.get(k) as string };
  };
  const setFlag = async (module: string, enabled: boolean): Promise<string | null> => {
    if (!tenant) return null;
    const { k, key } = flagKey(module, enabled);
    try {
      await cp.setTenantFlag(tenant.tenantId, module, enabled, key);
      flagKeys.current.delete(k);
      return null;
    } catch (e) { return `${module}: ${describeProblem(e, lang)}`; }
  };
  const toggle = async (module: string, enabled: boolean) => {
    const err = await setFlag(module, enabled);
    setFlagErrors(err ? [err] : []);
    if (tenant) await loadFlags(tenant.tenantId);
  };
  const applyEntitlements = async () => {
    if (!tenant || !tenantPlan) return;
    const errs: string[] = [];
    for (const m of tenantPlan.apiModules ?? []) {
      if (flags?.find((x) => x.module === m)?.enabled) continue;
      const err = await setFlag(m, true);
      if (err) errs.push(err);
    }
    setFlagErrors(errs);
    await loadFlags(tenant.tenantId);
  };

  const createAdmin = (e: React.FormEvent) => {
    e.preventDefault();
    if (!tenant) return;
    if (!admin.subjectId.trim() || !admin.reason.trim()) { setError(t('Subject and reason are required.')); return; }
    setError(null);
    cp.createFirstAdmin(tenant.tenantId, {
      subjectId: admin.subjectId.trim(), displayName: admin.displayName.trim() || null, reason: admin.reason.trim(),
      facilityIds: admin.facilityIds.split(',').map((x) => x.trim()).filter(Boolean),
    }).then((r) => { setAdminDone(`${r.subjectId} (${r.loginRoles.join(', ')})`); setNotice(t('First administrator created')); }, fail('First administrator not created'));
  };

  const showInvoice = () => {
    if (!tenant) return;
    setError(null);
    cp.previewInvoice(tenant.tenantId, cycle).then((r) => setInvoice(r), fail('Invoice preview not available'));
  };

  const steps = ['1. Provision tenant', '2. Module flags', '3. First administrator', '4. Invoice preview'];
  const disabledStep = (n: number) => n > 1 && !tenant;

  return (
    <div className="max-w-5xl mx-auto p-4 md:p-6 space-y-5 text-xs" lang={language}>
      <h2 className="text-base font-bold flex items-center gap-2"><Rocket className="w-4 h-4 text-teal-700" aria-hidden="true" />{t('Tenant onboarding (platform administrators)')}</h2>
      {error && <div role="alert" aria-live="assertive" className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-rose-900">{error}</div>}
      {notice && !error && <div role="status" aria-live="polite" className="p-3 rounded-xl bg-emerald-50 border border-emerald-200 text-emerald-900">{notice}{tenant ? `: ${tenant.tenantId}` : ''}</div>}

      <nav aria-label={t('Steps')}>
        <ol className="flex flex-wrap gap-2">
          {steps.map((s, i) => (
            <li key={s}>
              <button type="button" disabled={disabledStep(i + 1)} aria-current={step === i + 1 ? 'step' : undefined} onClick={() => setStep(i + 1)}
                className={`px-3 py-1.5 rounded-lg border font-bold ${step === i + 1 ? 'bg-teal-700 text-white' : 'bg-white dark:bg-slate-900'} disabled:opacity-40`}>{t(s)}</button>
            </li>
          ))}
        </ol>
      </nav>

      {step === 1 && (
        <section aria-label={t('1. Provision tenant')} className="bg-white dark:bg-slate-900 rounded-xl border p-5 space-y-4">
          {plans.loadError && <div role="alert" className="p-2 rounded bg-amber-50 text-amber-900">{plans.loadError}</div>}
          {pricing.loadError && <div role="alert" className="p-2 rounded bg-amber-50 text-amber-900">{t('Pricing settings could not be loaded; the price band is unknown.')} {pricing.loadError}</div>}
          {band && (
            <p data-testid="price-band">
              {t('Allowed price band')}: <strong>{band.minMonthlyFeeXaf == null || band.maxMonthlyFeeXaf == null ? t('UNCONFIGURED') : `${xaf(band.minMonthlyFeeXaf)} ${t('to')} ${xaf(band.maxMonthlyFeeXaf)}`}</strong>. {t('Trial length')}: <strong>{band.trialMonths == null ? t('UNCONFIGURED') : `${band.trialMonths} ${t('months')}`}</strong>.
            </p>
          )}
          <form className="grid md:grid-cols-2 gap-2" onSubmit={provision} noValidate>
            <input aria-label={t('Tenant ID (lowercase letters, digits, - _)')} placeholder={t('Tenant ID (lowercase letters, digits, - _)')} value={f.tenantId} onChange={set('tenantId')} className={inputCls} />
            <input aria-label={t('Display name')} placeholder={t('Display name')} value={f.displayName} onChange={set('displayName')} className={inputCls} />
            <input aria-label={t('MINSANTE code')} placeholder={t('MINSANTE code')} value={f.minsanteCode} onChange={set('minsanteCode')} className={inputCls} />
            <select aria-label={t('Category')} value={f.category} onChange={set('category')} className={inputCls}>{CATEGORIES.map((c) => <option key={c} value={c}>{c}</option>)}</select>
            <input aria-label={t('Region')} placeholder={t('Region')} value={f.region} onChange={set('region')} className={inputCls} />
            <input aria-label={t('District')} placeholder={t('District')} value={f.district} onChange={set('district')} className={inputCls} />
            <input aria-label={t('Address')} placeholder={t('Address')} value={f.address} onChange={set('address')} className={inputCls} />
            <input aria-label={t('Bed capacity')} type="number" min={0} value={f.bedCapacity} onChange={set('bedCapacity')} className={inputCls} />
            <input aria-label={t('Administrator name')} placeholder={t('Administrator name')} value={f.adminName} onChange={set('adminName')} className={inputCls} />
            <input aria-label={t('Administrator email')} placeholder={t('Administrator email')} value={f.adminEmail} onChange={set('adminEmail')} className={inputCls} />
            <select aria-label={t('Plan')} value={f.planId} onChange={set('planId')} className={inputCls}>
              <option value="">{t('Choose a plan')}</option>
              {(plans.items ?? []).map((p) => <option key={p.id} value={p.id}>{p.name}{p.monthlyFeeXaf != null ? ` (${xaf(p.monthlyFeeXaf)})` : ''}</option>)}
            </select>
            <select aria-label={t('Status at creation')} value={f.status} onChange={set('status')} className={inputCls}>
              <option value="trial">{t('Trial')}</option><option value="active">{t('Active')}</option><option value="pending">{t('Pending')}</option>
            </select>
            <select aria-label={t('Billing cycle')} value={f.billingCycle} onChange={set('billingCycle')} className={inputCls}><option value="">{t('Billing cycle (from the contract)')}</option>{CYCLES.map((c) => <option key={c} value={c}>{c}</option>)}</select>
            <input aria-label={t('Monthly fee in XAF')} type="number" min={0} placeholder={plan?.monthlyFeeXaf != null ? `${t('Plan price')}: ${plan.monthlyFeeXaf}` : t('Monthly fee (XAF)')} value={f.fee} onChange={set('fee')} className={inputCls} />
            {problems.length > 0 && (
              <div role="alert" className="md:col-span-2 p-2 rounded bg-amber-50 text-amber-900">
                <strong>{t('Fix these fields first')}</strong><ul className="list-disc ml-4">{problems.map((p) => <li key={p}>{p}</li>)}</ul>
              </div>
            )}
            <div className="md:col-span-2"><button type="submit" className={btnCls}>{t('Provision tenant')}</button></div>
          </form>
          <form className="flex gap-2 items-center border-t pt-3" onSubmit={(e) => { e.preventDefault(); if (resumeId.trim()) cp.getTenant(resumeId.trim()).then((tn) => adopt(tn, t('Load tenant')), fail('Tenant not provisioned')); }}>
            <input aria-label={t('Existing tenant ID')} placeholder={t('Resume with an existing tenant')} value={resumeId} onChange={(e) => setResumeId(e.target.value)} className={inputCls} />
            <button type="submit" className="px-3 py-1.5 border rounded-lg font-bold whitespace-nowrap">{t('Load tenant')}</button>
          </form>
        </section>
      )}

      {step === 2 && tenant && (
        <section aria-label={t('2. Module flags')} className="bg-white dark:bg-slate-900 rounded-xl border p-5 space-y-3">
          <p>{t('Flags start OFF. Entitled modules for this plan')}: <strong data-testid="entitled">{(tenantPlan?.apiModules ?? []).join(', ') || '-'}</strong></p>
          <button type="button" className={btnCls} onClick={() => void applyEntitlements()}>{t('Apply plan entitlements')}</button>
          {tenantPlan?.apiModules?.length === 0 && <p>{t('The plan includes no modules: nothing to apply.')}</p>}
          {flagErrors.length > 0 && <div role="alert" aria-live="assertive" className="p-2 rounded bg-rose-50 text-rose-900"><strong>{t('Flag not changed')}</strong><ul>{flagErrors.map((x) => <li key={x}>{x}</li>)}</ul></div>}
          <ul className="grid md:grid-cols-2 gap-1" aria-label={t('Module flags')}>
            {(flags ?? []).map((fl) => (
              <li key={fl.module} className="flex items-center justify-between gap-2 border rounded px-2 py-1">
                <span className="font-mono">api.{fl.module}</span>
                <span className="flex items-center gap-2">
                  <span>{fl.enabled ? t('ON') : t('OFF')}</span>
                  <button type="button" aria-label={`${fl.enabled ? t('Switch OFF') : t('Switch ON')} api.${fl.module}`} className="px-2 py-0.5 border rounded" onClick={() => void toggle(fl.module, !fl.enabled)}>{fl.enabled ? t('Switch OFF') : t('Switch ON')}</button>
                </span>
              </li>
            ))}
          </ul>
          <button type="button" className="px-3 py-1.5 border rounded-lg font-bold" onClick={() => setStep(3)}>{t('Next')}</button>
        </section>
      )}

      {step === 3 && tenant && (
        <section aria-label={t('3. First administrator')} className="bg-white dark:bg-slate-900 rounded-xl border p-5 space-y-3">
          <p className="text-slate-600">{t('The administrator account must already exist in the identity provider. No password or token is entered or stored here.')}</p>
          <form className="grid md:grid-cols-2 gap-2" onSubmit={createAdmin}>
            <input aria-label={t('Identity provider subject (uid)')} placeholder={t('Identity provider subject (uid)')} value={admin.subjectId} onChange={(e) => setAdmin({ ...admin, subjectId: e.target.value })} className={inputCls} maxLength={120} />
            <input aria-label={t('Display name (optional)')} placeholder={t('Display name (optional)')} value={admin.displayName} onChange={(e) => setAdmin({ ...admin, displayName: e.target.value })} className={inputCls} maxLength={160} />
            <input aria-label={t('Facility IDs (comma separated, empty = all of the tenant)')} placeholder={t('Facility IDs (comma separated, empty = all of the tenant)')} value={admin.facilityIds} onChange={(e) => setAdmin({ ...admin, facilityIds: e.target.value })} className={inputCls} />
            <input aria-label={t('Reason (recorded in the audit trail)')} placeholder={t('Reason (recorded in the audit trail)')} value={admin.reason} onChange={(e) => setAdmin({ ...admin, reason: e.target.value })} className={inputCls} maxLength={500} />
            <div className="md:col-span-2"><button type="submit" className={btnCls} disabled={!!adminDone}>{t('Create first administrator')}</button></div>
          </form>
          {adminDone && <p role="status" data-testid="first-admin-done">{t('First administrator created')}: {adminDone}</p>}
          <button type="button" className="px-3 py-1.5 border rounded-lg font-bold" onClick={() => setStep(4)}>{t('Next')}</button>
        </section>
      )}

      {step === 4 && tenant && (
        <section aria-label={t('4. Invoice preview')} className="bg-white dark:bg-slate-900 rounded-xl border p-5 space-y-3">
          <div className="flex gap-2 items-center">
            <select aria-label={t('Invoice cycle')} value={cycle} onChange={(e) => setCycle(e.target.value as (typeof CYCLES)[number])} className="border rounded px-2 py-1">{CYCLES.map((c) => <option key={c} value={c}>{c}</option>)}</select>
            <button type="button" className={btnCls} onClick={showInvoice}>{t('Show invoice preview')}</button>
          </div>
          <p className="text-slate-600">{t('Preview only: nothing is stored or invoiced.')}</p>
          {invoice && (
            <dl data-testid="invoice" className="grid grid-cols-2 gap-1 max-w-md">
              <dt>{t('Period (months)')}</dt><dd>{invoice.invoice.periodMonths}</dd>
              <dt>{t('Monthly fee (XAF)')}</dt><dd>{xaf(invoice.invoice.monthlyFeeXaf)}</dd>
              <dt>{t('Gross')}</dt><dd>{xaf(invoice.invoice.grossXaf)}</dd>
              <dt>{t('Discount')}</dt><dd>{invoice.invoice.discountPct}% ({xaf(invoice.invoice.discountXaf)})</dd>
              <dt className="font-bold">{t('Amount due')}</dt><dd className="font-bold">{xaf(invoice.invoice.amountDueXaf)}</dd>
              <dt>{t('Trial state')}</dt><dd>{invoice.trial.state}</dd>
              {invoice.trial.daysRemaining != null && (<><dt>{t('Days remaining')}</dt><dd>{invoice.trial.daysRemaining}</dd></>)}
              {invoice.trial.daysOverdue != null && (<><dt>{t('Days overdue')}</dt><dd>{invoice.trial.daysOverdue}</dd></>)}
            </dl>
          )}
          {invoice?.note && <p className="text-slate-600">{invoice.note}</p>}
        </section>
      )}
    </div>
  );
};
