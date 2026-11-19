/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Approvals inbox: one read-only list of items waiting for a decision, gathered from the server screens enabled for the clinic:
 * refund requests (api.revenue_cycle), payments to reconcile (api.revenue_cycle, admin), verbal orders to co-sign (api.orders_medication)
 * and rule-policy families with pending proposals (API runtime). A source whose flag is OFF is not called. A failed source is named, the
 * others still show. Deciding happens on the source screen (dual-control rules are enforced there by the server).
 */
import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { useModuleApi } from '../api/moduleSource';
import { createMoneyControlsApi } from '../api/moneyControlsApi';
import { createOrderingApi } from '../api/orderingApi';
import { createRulePoliciesApi } from '../api/rulePoliciesApi';
import { wpT, type WpLanguage } from '../i18n/wiringScreens';
import { Banner, btnCls, errText, useRuntimeClient } from './wiring/wiringUi.tsx';
import { anyRole, effectiveRoles } from '../auth/effectiveRoles';

export interface InboxItem { key: string; source: string; title: string; detail: string; target: string }

export const ApprovalsInbox: React.FC<{ role?: string; roles?: readonly string[]; language?: WpLanguage; onOpen?: (target: string) => void }> = ({ role = 'admin', roles, language = 'en', onOpen }) => {
  const rolesKey = effectiveRoles(role, roles).join(',');
  const isAdmin = rolesKey.split(',').includes('admin');
  const isRuleChecker = anyRole(rolesKey.split(','), ['admin', 'saas_admin']);
  const t = wpT(language);
  const money = useModuleApi('revenue_cycle', createMoneyControlsApi);
  const ordering = useModuleApi('orders_medication', createOrderingApi);
  const client = useRuntimeClient();
  const rules = useMemo(() => (client && isRuleChecker ? createRulePoliciesApi(client) : null), [client, isRuleChecker]);
  const [items, setItems] = useState<InboxItem[]>([]);
  const [failed, setFailed] = useState<string[]>([]);
  const [loading, setLoading] = useState(false);
  const any = !!(money || ordering || rules);

  const load = useCallback(async () => {
    setLoading(true);
    const out: InboxItem[] = []; const bad: string[] = [];
    const src = async (name: string, fn: () => Promise<InboxItem[]>) => { try { out.push(...(await fn())); } catch (e) { bad.push(`${t(name)} (${errText(e, t)})`); } };
    await Promise.all([
      money && src('Source: refunds', async () => (await money.listRefunds({ status: 'requested', limit: 50 })).items.map((r) => ({ key: `refund-${r.id}`, source: 'refunds', title: t('Refund request'), detail: `${r.paymentId} · ${r.amount} XAF · ${r.requestedBy} · ${r.reason}`, target: 'money-controls' }))),
      money && isAdmin && src('Source: payment reconciliation', async () => (await money.listPendingReconciliations({ limit: 50 })).items.map((p) => ({ key: `recon-${p.id}`, source: 'reconciliation', title: t('Payment to reconcile'), detail: `${p.paymentNumber} · ${p.amount} XAF · ${p.method}`, target: 'money-controls' }))),
      ordering && src('Source: verbal orders', async () => (await ordering.listVerbalOrders({ state: 'recorded', limit: 50 })).items.map((o) => ({ key: `verbal-${o.id}`, source: 'verbal', title: t('Verbal order to co-sign'), detail: `${o.patientId} · ${o.orderText}${o.overdue ? ` · ${t('Overdue')}` : ''}`, target: 'ordering' }))),
      rules && src('Source: rule policies', async () => (await rules.listFamilies()).items.filter((f) => f.pendingProposals > 0).map((f) => ({ key: `rule-${f.family}`, source: 'rules', title: t('Rule change proposal'), detail: `${f.family} · ${f.rule} · ${f.pendingProposals}`, target: 'rule-policies' }))),
    ]);
    setItems(out); setFailed(bad); setLoading(false);
  }, [money, ordering, rules, isAdmin, t]);
  useEffect(() => { if (any) void load(); }, [any, load]);

  if (!any) return <Banner kind="info">{t('No approval source is enabled for your clinic.')}</Banner>;
  return (
    <section aria-labelledby="inbox-h" className="space-y-3" aria-busy={loading}>
      <div className="flex items-center justify-between"><h2 id="inbox-h" className="text-lg font-bold">{t('Approvals inbox')}</h2><button className={btnCls} onClick={() => void load()}>{t('Refresh')}</button></div>
      <p className="text-sm">{t('Items waiting for a decision from you or a colleague, gathered from the screens enabled for your clinic.')}</p>
      {failed.length > 0 && <Banner kind="error">{t('Some sources could not be loaded:')} {failed.join('; ')}</Banner>}
      {!loading && items.length === 0 && failed.length === 0 ? <p className="text-sm" role="status">{t('Nothing is waiting for approval.')}</p> : (
        <ul className="space-y-2">{items.map((i) => (
          <li key={i.key} className="border rounded-xl p-3 flex flex-wrap items-center justify-between gap-2" data-testid="inbox-item">
            <div><p className="font-semibold text-sm">{i.title}</p><p className="text-sm">{i.detail}</p></div>
            {onOpen && <button className={btnCls} onClick={() => onOpen(i.target)}>{t('Review')}</button>}
          </li>))}</ul>)}
    </section>
  );
};
