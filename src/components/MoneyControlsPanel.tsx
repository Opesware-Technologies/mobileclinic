/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Money rules admin, refund request/decision (dual control) and payment reconciliation (server mode only, flag api.revenue_cycle).
 * Flag OFF: a note and NO request. Amounts are whole XAF exactly as typed/returned; nothing is computed here. The server refuses a
 * decision by the requester and a reconciliation by the recorder; those refusals are shown verbatim.
 */
import React, { useCallback, useEffect, useState } from 'react';
import { useModuleApi, useIdempotentWrite } from '../api/moduleSource';
import { createMoneyControlsApi, type MoneyRules, type Refund, type RefundStatus } from '../api/moneyControlsApi';
import type { Payment } from '../api/revenueCycleApi';
import { wpT, type WpLanguage } from '../i18n/wiringScreens';
import { RefundNote } from './finance/RefundNote';
import { Banner, Field, Msgs, TabPanel, Tabs, btnCls, dash, errText, inputCls, primaryBtnCls, useAction } from './wiring/wiringUi.tsx';
import { anyRole, effectiveRoles } from '../auth/effectiveRoles';

type Tab = 'rules' | 'refunds' | 'reconcile';
const xaf = (n: number) => `${n.toLocaleString('en-US')} XAF`;
export const REFUND_CATEGORIES = ['overpayment', 'duplicate_payment', 'service_not_rendered', 'billing_error', 'insurance_adjustment', 'patient_request', 'other'] as const;
type RefundCategory = (typeof REFUND_CATEGORIES)[number];
const CATEGORY_LABEL: Record<RefundCategory, string> = { overpayment: 'Overpayment', duplicate_payment: 'Duplicate payment', service_not_rendered: 'Service not rendered', billing_error: 'Billing error',
  insurance_adjustment: 'Insurance adjustment', patient_request: 'Patient request', other: 'Other' };

export const MoneyControlsPanel: React.FC<{ role?: string; roles?: readonly string[]; language?: WpLanguage }> = ({ role = 'admin', roles, language = 'en' }) => {
  const rs = effectiveRoles(role, roles);
  const isAdmin = anyRole(rs, ['admin']);
  const t = wpT(language);
  const api = useModuleApi('revenue_cycle', createMoneyControlsApi);
  const [tab, setTab] = useState<Tab>('rules');
  const mayAct = anyRole(rs, ['admin', 'cashier', 'clinician']);
  if (!api) return <Banner kind="info">{t('This server screen is not enabled for your clinic. The existing screens of the app keep working.')}</Banner>;
  return (
    <section aria-labelledby="money-h" className="space-y-3">
      <h2 id="money-h" className="text-lg font-bold">{t('Money controls')}</h2>
      {!mayAct && <Banner kind="info">{t('Read-only: your role can view this screen but cannot act on it.')}</Banner>}
      <Tabs label={t('Money controls')} active={tab} onChange={(i) => setTab(i as Tab)}
        tabs={[{ id: 'rules', label: t('Money rules') }, { id: 'refunds', label: t('Refunds') }, { id: 'reconcile', label: t('Reconciliation') }]} />
      <TabPanel id={tab}>
        {tab === 'rules' && <RulesTab api={api} t={t} mayAct={isAdmin} />}
        {tab === 'refunds' && <RefundsTab api={api} t={t} mayAct={mayAct} mayDecide={isAdmin} language={language} />}
        {tab === 'reconcile' && <ReconcileTab api={api} t={t} mayAct={isAdmin} />}
      </TabPanel>
    </section>
  );
};

type Api = NonNullable<ReturnType<typeof createMoneyControlsApi>>;
type T = (s: string) => string;

function RulesTab({ api, t, mayAct }: { api: Api; t: T; mayAct: boolean }) {
  const [rules, setRules] = useState<MoneyRules | null>(null);
  const [loadErr, setLoadErr] = useState<string | null>(null);
  const [enforce, setEnforce] = useState(false);
  const [reason, setReason] = useState('');
  const act = useAction(t);
  const write = useIdempotentWrite();
  const load = useCallback(async () => {
    try { const r = await api.getMoneyRules(); setRules(r); setEnforce(r.enforced); setLoadErr(null); } catch (e) { setLoadErr(errText(e, t)); }
  }, [api, t]);
  useEffect(() => { void load(); }, [load]);
  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!reason.trim()) { act.setOk(null); act.setError(t('A written reason is required.')); return; }
    void act.run(async () => {
      const input = { enforce, reason: reason.trim() };
      setRules(await write(input, (key) => api.setMoneyRules(input, key)));
      setReason('');
      return t('Money rules saved.');
    });
  };
  return (
    <div className="space-y-3">
      {loadErr && <Banner kind="error">{loadErr}</Banner>}
      {rules && (
        <dl className="text-sm grid grid-cols-[auto_1fr] gap-x-3 gap-y-1" data-testid="money-rules-state">
          <dt className="font-semibold">{t('Price list and mobile-money proof rules are enforced')}</dt><dd>{rules.enforced ? t('Enforced') : t('Not enforced')}</dd>
          <dt className="font-semibold">{t('Status')}</dt><dd>{rules.tenantSet ? t('Set by tenant') : t('Default (not set by the clinic)')}</dd>
          <dt className="font-semibold">{t('Last changed by')}</dt><dd>{dash(rules.updatedBy, t)}</dd>
        </dl>
      )}
      {mayAct && (
        <form onSubmit={submit} className="space-y-3 max-w-lg" aria-label={t('Money rules')}>
          <label className="flex items-center gap-2 text-sm min-h-[32px]"><input type="checkbox" checked={enforce} onChange={(e) => setEnforce(e.target.checked)} className="w-5 h-5" />{t('Enforce the rules')}</label>
          <Field label={t('Written reason for this change')}>{(id) => <textarea id={id} className={inputCls} value={reason} onChange={(e) => setReason(e.target.value)} aria-required="true" />}</Field>
          <button type="submit" className={primaryBtnCls} disabled={act.busy}>{t('Save')}</button>
        </form>
      )}
      <Msgs error={act.error} ok={act.ok} />
    </div>
  );
}

function RefundsTab({ api, t, mayAct, mayDecide, language }: { api: Api; t: T; mayAct: boolean; mayDecide: boolean; language?: string }) {
  const [note, setNote] = useState<Refund | null>(null);
  const [items, setItems] = useState<Refund[]>([]);
  const [cursor, setCursor] = useState<string | null>(null);
  const [filter, setFilter] = useState<'' | RefundStatus>('');
  const [loadErr, setLoadErr] = useState<string | null>(null);
  const [form, setForm] = useState<{ paymentId: string; amount: string; reason: string; reasonCategory: RefundCategory }>({ paymentId: '', amount: '', reason: '', reasonCategory: 'other' });
  const [decision, setDecision] = useState<Record<string, string>>({});
  const act = useAction(t);
  const write = useIdempotentWrite();
  const load = useCallback(async (more?: string | null) => {
    try {
      const p = await api.listRefunds({ status: filter || undefined, cursor: more ?? undefined, limit: 50 });
      setItems((cur) => (more ? [...cur, ...p.items] : p.items)); setCursor(p.nextCursor ?? null); setLoadErr(null);
    } catch (e) { setLoadErr(errText(e, t)); }
  }, [api, filter, t]);
  useEffect(() => { void load(); }, [load]);

  const request = (e: React.FormEvent) => {
    e.preventDefault();
    if (!form.paymentId.trim()) return act.setError(t('Payment ID is required.'));
    if (!/^[1-9]\d*$/.test(form.amount.trim())) return act.setError(t('Amount must be a whole number of XAF above zero.'));
    if (!form.reason.trim()) return act.setError(t('A written reason is required.'));
    void act.run(async () => {
      const input = { paymentId: form.paymentId.trim(), amount: Number(form.amount), reason: form.reason.trim(), reasonCategory: form.reasonCategory };
      await write(input, (key) => api.requestRefund(input, key));
      setForm({ paymentId: '', amount: '', reason: '', reasonCategory: 'other' }); await load();
      return t('Refund requested. A different supervisor must decide it before any money moves.');
    });
  };
  const decide = (r: Refund, d: 'approve' | 'reject') => {
    const reason = (decision[r.id] ?? '').trim();
    if (!reason) return act.setError(t('A written reason is required.'));
    void act.run(async () => {
      const input = { decision: d, reason };
      await write({ id: r.id, ...input }, (key) => api.decideRefund(r.id, input, key));
      setDecision((x) => ({ ...x, [r.id]: '' })); await load();
      return d === 'approve' ? t('Refund approved.') : t('Refund rejected.');
    });
  };
  return (
    <div className="space-y-4">
      <Banner kind="info">{t('Dual control: the person who requested a refund can never decide it.')}</Banner>
      {mayAct && (
        <form onSubmit={request} className="grid sm:grid-cols-3 gap-3 items-end" aria-label={t('Request a refund')}>
          <Field label={t('Payment ID')}>{(id) => <input id={id} className={inputCls} value={form.paymentId} onChange={(e) => setForm({ ...form, paymentId: e.target.value })} />}</Field>
          <Field label={t('Amount (whole XAF)')}>{(id) => <input id={id} inputMode="numeric" className={inputCls} value={form.amount} onChange={(e) => setForm({ ...form, amount: e.target.value })} />}</Field>
          <Field label={t('Reason category')}>{(id) => (
            <select id={id} className={inputCls} value={form.reasonCategory} onChange={(e) => setForm({ ...form, reasonCategory: e.target.value as RefundCategory })}>
              {REFUND_CATEGORIES.map((c) => <option key={c} value={c}>{t(CATEGORY_LABEL[c])}</option>)}</select>)}</Field>
          <Field label={t('Reason')}>{(id) => <input id={id} className={inputCls} value={form.reason} onChange={(e) => setForm({ ...form, reason: e.target.value })} />}</Field>
          <button type="submit" className={primaryBtnCls} disabled={act.busy}>{t('Request refund')}</button>
        </form>
      )}
      <Msgs error={act.error} ok={act.ok} />
      <div className="max-w-xs"><Field label={t('Status')}>{(id) => (
        <select id={id} className={inputCls} value={filter} onChange={(e) => setFilter(e.target.value as '' | RefundStatus)}>
          <option value="">{t('All')}</option>{(['requested', 'approved', 'rejected'] as RefundStatus[]).map((s) => <option key={s} value={s}>{t(s)}</option>)}
        </select>)}</Field></div>
      {loadErr && <Banner kind="error">{loadErr}</Banner>}
      {items.length === 0 && !loadErr ? <p className="text-sm">{t('None.')}</p> : (
        <div className="overflow-x-auto"><table className="w-full text-sm">
          <caption className="sr-only">{t('Refunds')}</caption>
          <thead><tr className="text-left"><th scope="col">{t('Payment')}</th><th scope="col">{t('Amount')}</th><th scope="col">{t('Reason')}</th><th scope="col">{t('Requested by')}</th><th scope="col">{t('Status')}</th><th scope="col">{t('Actions')}</th></tr></thead>
          <tbody>{items.map((r) => (
            <tr key={r.id} className="border-t align-top" data-testid="refund-row">
              <td>{r.paymentId}</td><td>{xaf(r.amount)}</td><td data-testid="refund-reason">{t(CATEGORY_LABEL[(r.reasonCategory ?? 'other') as RefundCategory] ?? 'Other')}{r.reason ? ` · ${r.reason}` : ''}{r.redacted ? ` (${t('free text withheld for finance')})` : ''}</td><td>{r.requestedBy}</td>
              <td>{t(r.status)}{r.decidedBy ? ` (${r.decidedBy}${r.decisionReason ? `: ${r.decisionReason}` : ''})` : ''}</td>
              <td>{r.status === 'requested' && mayDecide && (
                <div className="flex flex-wrap gap-2 items-center">
                  <label className="sr-only" htmlFor={`dr-${r.id}`}>{t('Decision reason')}</label>
                  <input id={`dr-${r.id}`} className={inputCls + ' max-w-[14rem]'} placeholder={t('Decision reason')} value={decision[r.id] ?? ''} onChange={(e) => setDecision((x) => ({ ...x, [r.id]: e.target.value }))} />
                  <button className={btnCls} disabled={act.busy} onClick={() => decide(r, 'approve')}>{t('Approve')}</button>
                  <button className={btnCls} disabled={act.busy} onClick={() => decide(r, 'reject')}>{t('Reject')}</button>
                </div>)}
                {r.status === 'approved' && <button type="button" className={btnCls} onClick={() => setNote(r)}>{language === 'fr' ? 'Note de remboursement' : 'Refund note'}</button>}</td>
            </tr>))}</tbody>
        </table></div>
      )}
      {cursor && <button className={btnCls} onClick={() => void load(cursor)}>{t('Load more')}</button>}
      {note && <RefundNote refund={note} language={language} onClose={() => setNote(null)} />}
    </div>
  );
}

function ReconcileTab({ api, t, mayAct }: { api: Api; t: T; mayAct: boolean }) {
  const [items, setItems] = useState<Payment[]>([]);
  const [loadErr, setLoadErr] = useState<string | null>(null);
  const [ref, setRef] = useState<Record<string, { s: string; n: string }>>({});
  const act = useAction(t);
  const write = useIdempotentWrite();
  const load = useCallback(async () => {
    try { setItems((await api.listPendingReconciliations({ limit: 100 })).items); setLoadErr(null); } catch (e) { setLoadErr(errText(e, t)); }
  }, [api, t]);
  useEffect(() => { void load(); }, [load]);
  const reconcile = (p: Payment) => {
    const v = ref[p.id] ?? { s: '', n: '' };
    if (!v.s.trim()) return act.setError(t('Statement reference is required.'));
    void act.run(async () => {
      const input = { statementReference: v.s.trim(), note: v.n.trim() || null };
      await write({ id: p.id, ...input }, (key) => api.reconcilePayment(p.id, input, key));
      await load(); return t('Payment reconciled.');
    });
  };
  return (
    <div className="space-y-3">
      <h3 className="font-semibold text-sm">{t('Payments waiting for reconciliation')}</h3>
      <Msgs error={act.error} ok={act.ok} />
      {loadErr && <Banner kind="error">{loadErr}</Banner>}
      {items.length === 0 && !loadErr ? <p className="text-sm">{t('Nothing is waiting for reconciliation.')}</p> : (
        <div className="overflow-x-auto"><table className="w-full text-sm">
          <caption className="sr-only">{t('Payments waiting for reconciliation')}</caption>
          <thead><tr className="text-left"><th scope="col">{t('Payment')}</th><th scope="col">{t('Invoice')}</th><th scope="col">{t('Amount')}</th><th scope="col">{t('Method')}</th><th scope="col">{t('Paid at')}</th>{mayAct && <th scope="col">{t('Actions')}</th>}</tr></thead>
          <tbody>{items.map((p) => (
            <tr key={p.id} className="border-t align-top" data-testid="recon-row">
              <td>{p.paymentNumber}</td><td>{p.invoiceId}</td><td>{xaf(p.amount)}</td><td>{p.method}{p.provider ? ` / ${p.provider}` : ''}</td><td>{p.paidAt}</td>
              {mayAct && <td><div className="flex flex-wrap gap-2 items-center">
                <label className="sr-only" htmlFor={`sr-${p.id}`}>{t('Statement reference')}</label>
                <input id={`sr-${p.id}`} className={inputCls + ' max-w-[12rem]'} placeholder={t('Statement reference')} value={ref[p.id]?.s ?? ''} onChange={(e) => setRef((x) => ({ ...x, [p.id]: { s: e.target.value, n: x[p.id]?.n ?? '' } }))} />
                <label className="sr-only" htmlFor={`nt-${p.id}`}>{t('Note (optional)')}</label>
                <input id={`nt-${p.id}`} className={inputCls + ' max-w-[12rem]'} placeholder={t('Note (optional)')} value={ref[p.id]?.n ?? ''} onChange={(e) => setRef((x) => ({ ...x, [p.id]: { s: x[p.id]?.s ?? '', n: e.target.value } }))} />
                <button className={btnCls} disabled={act.busy} onClick={() => reconcile(p)}>{t('Mark reconciled')}</button>
              </div></td>}
            </tr>))}</tbody>
        </table></div>
      )}
    </div>
  );
}
