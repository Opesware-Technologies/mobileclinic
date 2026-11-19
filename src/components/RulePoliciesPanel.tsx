/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Rule-policy admin (read + versioned maker-checker edit) against /api/v1/platform/rule-policies.
 * The routes have no per-module tenant flag (only the platform API switch), so the screen shows only when the API runtime is configured;
 * a 404/403 is shown as such. No rule value is defined here: parameters are exactly what the server returned or the admin typed.
 */
import React, { useCallback, useEffect, useState } from 'react';
import { useIdempotentWrite } from '../api/moduleSource';
import { ApiProblem } from '../api/opesClient';
import { createRulePoliciesApi, type RulePolicy, type RulePolicyFamily, type RulePolicyVersion } from '../api/rulePoliciesApi';
import { wpT, type WpLanguage } from '../i18n/wiringScreens';
import { Banner, Field, Msgs, btnCls, dash, errText, inputCls, primaryBtnCls, useAction, useRuntimeClient } from './wiring/wiringUi.tsx';
import { useMemo } from 'react';
import { anyRole, effectiveRoles } from '../auth/effectiveRoles';

export const RulePoliciesPanel: React.FC<{ role?: string; roles?: readonly string[]; language?: WpLanguage }> = ({ role = 'admin', roles, language = 'en' }) => {
  const t = wpT(language);
  const client = useRuntimeClient();
  const api = useMemo(() => (client ? createRulePoliciesApi(client) : null), [client]);
  // Only the roles the server accepts for propose/approve/reject (expected-roles.json): admin and platform_admin.
  const mayAct = anyRole(effectiveRoles(role, roles), ['admin', 'platform_admin']);   // union of every role the user holds
  const [families, setFamilies] = useState<RulePolicyFamily[]>([]);
  const [loadErr, setLoadErr] = useState<string | null>(null);
  const [sel, setSel] = useState('');
  const [policy, setPolicy] = useState<RulePolicy | null>(null);
  const [versions, setVersions] = useState<RulePolicyVersion[]>([]);
  const [form, setForm] = useState({ label: '', signoffReference: '', effectiveFrom: '', params: '' });
  const [notes, setNotes] = useState<Record<string, string>>({});
  const act = useAction(t);
  const write = useIdempotentWrite();

  const loadFamilies = useCallback(async () => {
    if (!api) return;
    try { setFamilies((await api.listFamilies()).items); setLoadErr(null); } catch (e) { setLoadErr(errText(e, t)); }
  }, [api, t]);
  const loadFamily = useCallback(async (fam: string) => {
    if (!api || !fam) return;
    try {
      const [p, v] = await Promise.all([api.getPolicy(fam), api.listVersions(fam, { limit: 50 })]);
      setPolicy(p); setVersions(v.items); setForm((f) => ({ ...f, params: JSON.stringify(p.activeParams, null, 2) }));
    } catch (e) { setLoadErr(errText(e, t)); }
  }, [api, t]);
  useEffect(() => { void loadFamilies(); }, [loadFamilies]);
  useEffect(() => { setPolicy(null); setVersions([]); void loadFamily(sel); }, [sel, loadFamily]);

  if (!api) return <Banner kind="info">{t('This server screen is not enabled for your clinic. The existing screens of the app keep working.')}</Banner>;

  const stale = async (e: unknown) => { if (e instanceof ApiProblem && e.status === 412) { await loadFamily(sel); await loadFamilies(); } };
  const propose = (e: React.FormEvent) => {
    e.preventDefault();
    if (!sel || !policy) return act.setError(t('Select a rule family.'));
    if (!form.label.trim() || !form.signoffReference.trim()) return act.setError(t('Label and sign-off reference are required.'));
    let params: unknown;
    try { params = JSON.parse(form.params); } catch { params = null; }
    if (!params || typeof params !== 'object' || Array.isArray(params)) return act.setError(t('Parameters must be a JSON object.'));
    void act.run(async () => {
      const input = { label: form.label.trim(), signoffReference: form.signoffReference.trim(), params: params as Record<string, unknown>, ...(form.effectiveFrom ? { effectiveFrom: new Date(form.effectiveFrom).toISOString() } : {}) };
      try { await write({ sel, input, v: policy.latestVersionNo }, (key) => api.propose(sel, input, policy.latestVersionNo, key)); } catch (err) { await stale(err); throw err; }
      await loadFamily(sel); await loadFamilies(); return t('Draft proposed. A different admin must approve it before anything changes.');
    });
  };
  const decide = (v: RulePolicyVersion, d: 'approve' | 'reject') => void act.run(async () => {
    try { await write({ id: v.id, d }, (key) => (d === 'approve' ? api.approve : api.reject)(sel, v.id, v.versionNo, notes[v.id]?.trim() || null, key)); } catch (err) { await stale(err); throw err; }
    await loadFamily(sel); await loadFamilies(); return d === 'approve' ? t('Version approved.') : t('Version rejected.');
  });

  return (
    <section aria-labelledby="rp-h" className="space-y-3">
      <h2 id="rp-h" className="text-lg font-bold">{t('Rule policies')}</h2>
      {!mayAct && <Banner kind="info">{t('Read-only: your role can view this screen but cannot act on it.')}</Banner>}
      {loadErr && <Banner kind="error">{loadErr}</Banner>}
      <div className="overflow-x-auto"><table className="w-full text-sm"><caption className="sr-only">{t('Rule policies')}</caption>
        <thead><tr className="text-left"><th scope="col">{t('Rule family')}</th><th scope="col">{t('Rule')}</th><th scope="col">{t('Version in force')}</th><th scope="col">{t('Pending proposals')}</th><th scope="col">{t('Actions')}</th></tr></thead>
        <tbody>{families.map((f) => (
          <tr key={f.family} className="border-t" data-testid="family-row"><td>{f.family}</td><td>{f.rule}</td><td>{f.activeVersionNo} ({f.activeLabel})</td><td>{f.pendingProposals}</td>
            <td><button className={btnCls} aria-pressed={sel === f.family} onClick={() => setSel(f.family)}>{t('Open')}</button></td></tr>))}</tbody></table></div>
      {policy && (
        <div className="space-y-3" data-testid="policy-detail">
          <h3 className="font-semibold">{policy.family}: {policy.rule}</h3>
          <p className="text-sm">{t('Version in force')}: {policy.activeVersionNo} ({policy.activeLabel}){policy.activeIsDefault ? ` · ${t('Using the built-in default')}` : ''}</p>
          <div className="grid sm:grid-cols-2 gap-3">
            <div><h4 className="text-xs font-bold">{t('Parameters in force')}</h4><pre className="text-xs bg-slate-50 border rounded p-2 overflow-auto" tabIndex={0}>{JSON.stringify(policy.activeParams, null, 2)}</pre></div>
            <div><h4 className="text-xs font-bold">{t('Default parameters')} ({policy.defaultLabel})</h4><pre className="text-xs bg-slate-50 border rounded p-2 overflow-auto" tabIndex={0}>{JSON.stringify(policy.defaultParams, null, 2)}</pre></div>
          </div>
          <Msgs error={act.error} ok={act.ok} />
          {mayAct && (
            <form onSubmit={propose} className="grid sm:grid-cols-2 gap-3" aria-label={t('Propose a new version')}>
              <Field label={t('Label')}>{(id) => <input id={id} className={inputCls} value={form.label} onChange={(e) => setForm({ ...form, label: e.target.value })} />}</Field>
              <Field label={t('Sign-off reference')}>{(id) => <input id={id} className={inputCls} value={form.signoffReference} onChange={(e) => setForm({ ...form, signoffReference: e.target.value })} />}</Field>
              <Field label={t('Effective from (optional)')}>{(id) => <input id={id} type="datetime-local" className={inputCls} value={form.effectiveFrom} onChange={(e) => setForm({ ...form, effectiveFrom: e.target.value })} />}</Field>
              <div className="sm:col-span-2"><Field label={t('Parameters (JSON object)')}>{(id) => <textarea id={id} rows={8} className={inputCls + ' font-mono'} value={form.params} onChange={(e) => setForm({ ...form, params: e.target.value })} />}</Field></div>
              <button type="submit" className={primaryBtnCls + ' justify-self-start'} disabled={act.busy}>{t('Propose (draft)')}</button>
            </form>)}
          <h4 className="font-semibold text-sm">{t('Version history')}</h4>
          <p className="text-xs">{t('Approval is by a different admin than the proposer; the server refuses otherwise.')}</p>
          <div className="overflow-x-auto"><table className="w-full text-sm"><caption className="sr-only">{t('Version history')}</caption>
            <thead><tr className="text-left"><th scope="col">{t('Version')}</th><th scope="col">{t('Label')}</th><th scope="col">{t('Status')}</th><th scope="col">{t('Maker')}</th><th scope="col">{t('Checker')}</th>{mayAct && <th scope="col">{t('Actions')}</th>}</tr></thead>
            <tbody>{versions.map((v) => (
              <tr key={v.id} className="border-t align-top" data-testid="version-row"><td>{v.versionNo}</td><td>{v.label}</td><td>{v.status}</td><td>{v.maker}</td><td>{dash(v.checker, t)}</td>
                {mayAct && <td>{v.status === 'draft' && <div className="flex flex-wrap gap-2 items-center">
                  <label className="sr-only" htmlFor={`dn-${v.id}`}>{t('Decision note (optional)')}</label>
                  <input id={`dn-${v.id}`} className={inputCls + ' max-w-[12rem]'} placeholder={t('Decision note (optional)')} value={notes[v.id] ?? ''} onChange={(e) => setNotes((x) => ({ ...x, [v.id]: e.target.value }))} />
                  <button className={btnCls} disabled={act.busy} onClick={() => decide(v, 'approve')}>{t('Approve')}</button>
                  <button className={btnCls} disabled={act.busy} onClick={() => decide(v, 'reject')}>{t('Reject')}</button></div>}</td>}
              </tr>))}</tbody></table></div>
        </div>)}
    </section>
  );
};
