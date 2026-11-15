/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Tenant-admin user memberships (D712) on /api/v1/platform/user-memberships: list, create, suspend, reactivate, facilities, login roles.
 * Kernel routes (no api flag): available whenever the typed API runtime is configured; otherwise only an explanation (no offline version).
 * Always visible warning: the triage nurse, pharmacist and cashier roles have no login role yet (docs/SAAS_READINESS.md item 6).
 * Every change carries the membership `version` (stale = 409 shown readably); nothing is deleted; no token or password is handled.
 */
import React, { useState } from 'react';
import { Users, AlertTriangle } from 'lucide-react';
import { adminT, type AdminLanguage } from '../i18n/adminScreens';
import { useApiRead } from '../api/moduleSource';
import { describeProblem, useRuntimeApi } from '../api/kernelSource';
import { createUserMembershipsApi, type UserMembership } from '../api/userMembershipsApi';
import { createIdentityApi } from '../api/identityApi';

const inputCls = 'border rounded-lg px-2 py-1 text-xs w-full';
const btnCls = 'px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-bold';
const csv = (s: string) => s.split(',').map((x) => x.trim()).filter(Boolean);

export const UserMembershipsAdmin: React.FC<{ language?: AdminLanguage }> = ({ language = 'en' }) => {
  const t = adminT(language);
  const lang = language === 'fr' ? 'fr' : 'en';
  const api = useRuntimeApi(createUserMembershipsApi);
  const identity = useRuntimeApi(createIdentityApi);
  const list = useApiRead(api, async (a) => (await a.list(200)).items);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [form, setForm] = useState({ subjectId: '', displayName: '', facilityIds: '', reason: '' });
  const [sel, setSel] = useState<UserMembership | null>(null);
  const [facilities, setFacilities] = useState('');
  const [roles, setRoles] = useState<{ text: string; version: number } | null>(null);
  const [reason, setReason] = useState('');

  const warning = (
    <div role="alert" data-testid="role-gap-warning" className="p-3 rounded-xl bg-amber-50 border border-amber-300 text-amber-900 flex gap-2">
      <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
      <span>{t('Warning: the triage nurse, pharmacist and cashier roles have no login role yet. Users in those roles are denied by default and a tenant administrator cannot grant them (owner decision pending).')}</span>
    </div>
  );

  if (!api || !identity) {
    return (
      <div className="max-w-5xl mx-auto p-6 space-y-3" lang={language}>
        {warning}
        <div role="status" aria-live="polite" className="p-4 rounded-xl border border-slate-200 bg-slate-50 text-sm text-slate-700">
          {t('User memberships need the server API (VITE_OPES_API_BASE_URL). There is no offline version of this screen.')}
        </div>
      </div>
    );
  }

  const fail = (what: string) => (e: unknown) => { setNotice(null); setError(`${t(what)}: ${describeProblem(e, lang)}`); };
  const done = () => { setError(null); setNotice(t('Change saved')); list.reload(); };
  const open = (m: UserMembership) => { setSel(m); setFacilities(m.facilityIds.join(', ')); setRoles(null); setReason(''); setError(null); setNotice(null); };
  const after = (m: UserMembership) => { setSel(m); setFacilities(m.facilityIds.join(', ')); setRoles(null); done(); };

  const create = (e: React.FormEvent) => {
    e.preventDefault();
    if (!form.subjectId.trim()) return;
    setError(null);
    api.create({ subjectId: form.subjectId.trim(), displayName: form.displayName.trim() || null, facilityIds: csv(form.facilityIds), reason: form.reason.trim() || null })
      .then(() => { setForm({ subjectId: '', displayName: '', facilityIds: '', reason: '' }); done(); }, fail('Membership not created'));
  };

  return (
    <div className="max-w-6xl mx-auto p-4 md:p-6 space-y-5 text-xs" lang={language}>
      <h2 className="text-base font-bold flex items-center gap-2"><Users className="w-4 h-4 text-teal-700" aria-hidden="true" />{t('User memberships')}</h2>
      {warning}
      {error && <div role="alert" aria-live="assertive" className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-rose-900">{error}</div>}
      {notice && !error && <div role="status" aria-live="polite" className="p-3 rounded-xl bg-emerald-50 border border-emerald-200 text-emerald-900">{notice}</div>}
      {list.loadError && <div role="alert" className="p-2 rounded bg-amber-50 text-amber-900">{t('Memberships could not be loaded')}: {list.loadError}</div>}

      <form className="bg-white dark:bg-slate-900 rounded-xl border p-4 grid md:grid-cols-2 gap-2" onSubmit={create}>
        <input aria-label={t('Identity provider subject')} placeholder={t('Identity provider subject')} value={form.subjectId} onChange={(e) => setForm({ ...form, subjectId: e.target.value })} className={inputCls} maxLength={120} />
        <input aria-label={t('Display name (optional)')} placeholder={t('Display name (optional)')} value={form.displayName} onChange={(e) => setForm({ ...form, displayName: e.target.value })} className={inputCls} maxLength={160} />
        <input aria-label={t('Facility IDs (comma separated)')} placeholder={t('Facility IDs (comma separated)')} value={form.facilityIds} onChange={(e) => setForm({ ...form, facilityIds: e.target.value })} className={inputCls} />
        <input aria-label={t('Reason')} placeholder={t('Reason')} value={form.reason} onChange={(e) => setForm({ ...form, reason: e.target.value })} className={inputCls} maxLength={500} />
        <div className="md:col-span-2"><button type="submit" className={btnCls}>{t('Create membership')}</button></div>
      </form>

      <div className="bg-white dark:bg-slate-900 rounded-xl border overflow-x-auto">
        <table className="w-full text-left">
          <caption className="sr-only">{t('User memberships')}</caption>
          <thead><tr><th scope="col" className="p-2">{t('Subject')}</th><th scope="col" className="p-2">{t('Status')}</th><th scope="col" className="p-2">{t('Facilities')}</th><th scope="col" className="p-2">{t('Actions')}</th></tr></thead>
          <tbody>
            {(list.items ?? []).map((m) => (
              <tr key={m.subjectId} className="border-t">
                <td className="p-2"><strong>{m.displayName || m.subjectId}</strong>{m.displayName ? <span className="text-slate-500"> ({m.subjectId})</span> : null}</td>
                <td className="p-2">{t(m.status)}</td>
                <td className="p-2">{m.facilityIds.join(', ') || t('Whole tenant')}</td>
                <td className="p-2"><button type="button" aria-label={`${t('Manage')} ${m.subjectId}`} className="px-2 py-1 border rounded" onClick={() => open(m)}>{t('Manage')}</button></td>
              </tr>
            ))}
            {(list.items ?? []).length === 0 && !list.loading && <tr><td colSpan={4} className="p-3 text-slate-500">{t('No memberships.')}</td></tr>}
          </tbody>
        </table>
      </div>

      {sel && (
        <section role="region" aria-label={`${t('Manage')} ${sel.subjectId}`} className="bg-white dark:bg-slate-900 rounded-xl border p-4 space-y-3">
          <div className="flex justify-between"><h3 className="font-bold">{sel.subjectId} ({t(sel.status)})</h3><button type="button" className="px-2 py-1 border rounded" onClick={() => setSel(null)}>{t('Close')}</button></div>
          <input aria-label={t('Reason for this change')} placeholder={t('Reason for this change')} value={reason} onChange={(e) => setReason(e.target.value)} className={inputCls} maxLength={500} />
          <div className="flex flex-wrap gap-2">
            {sel.status === 'active'
              ? <button type="button" className="px-3 py-1.5 border rounded-lg text-rose-700 font-bold" onClick={() => api.suspend(sel.subjectId, { version: sel.version, reason: reason.trim() || null }).then(after, fail('Change not saved'))}>{t('Suspend')}</button>
              : <button type="button" className="px-3 py-1.5 border rounded-lg font-bold" onClick={() => api.reactivate(sel.subjectId, { version: sel.version, reason: reason.trim() || null }).then(after, fail('Change not saved'))}>{t('Reactivate')}</button>}
          </div>
          <div className="flex gap-2">
            <input aria-label={t('Facilities of this user (comma separated)')} value={facilities} onChange={(e) => setFacilities(e.target.value)} className={inputCls} />
            <button type="button" className={btnCls} onClick={() => api.setFacilities(sel.subjectId, { version: sel.version, facilityIds: csv(facilities), reason: reason.trim() || null }).then(after, fail('Change not saved'))}>{t('Save facilities')}</button>
          </div>
          <div className="space-y-2">
            <button type="button" className="px-3 py-1.5 border rounded-lg font-bold" onClick={() => identity.getLoginRoles(sel.subjectId).then((r) => setRoles({ text: r.roles.join(', '), version: r.version }), fail('Change not saved'))}>{t('Load login roles')}</button>
            {roles && (
              <div className="flex gap-2">
                <input aria-label={t('Login roles (comma separated, complete set)')} value={roles.text} onChange={(e) => setRoles({ ...roles, text: e.target.value })} className={inputCls} />
                <button type="button" className={btnCls} onClick={() => {
                  if (!reason.trim()) { setNotice(null); setError(t('A reason is required.')); return; }
                  identity.setLoginRoles(sel.subjectId, { roles: csv(roles.text), version: roles.version, reason: reason.trim() }).then(() => { setRoles(null); done(); }, fail('Change not saved'));
                }}>{t('Save login roles')}</button>
              </div>
            )}
          </div>
        </section>
      )}
    </div>
  );
};
