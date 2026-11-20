/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Tenant-admin user memberships (D712) on /api/v1/platform/user-memberships: list, create, suspend, reactivate, facilities, login roles.
 * Kernel routes (no api flag): available whenever the typed API runtime is configured; otherwise only an explanation (no offline version).
 * Always visible warning: the triage nurse, pharmacist and cashier roles have no login role yet (docs/SAAS_READINESS.md item 6).
 * Every change carries the membership `version` (stale = 409 shown readably); nothing is deleted; no token or password is handled.
 */
import React, { useMemo, useState } from 'react';
import { adminT, type AdminLanguage } from '../i18n/adminScreens';
import { useApiRead } from '../api/moduleSource';
import { describeProblem, useRuntimeApi } from '../api/kernelSource';
import { createUserMembershipsApi, type UserMembership } from '../api/userMembershipsApi';
import { createIdentityApi } from '../api/identityApi';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls, type BadgeTone } from './ui';
import { Page, Panel, Toolbar } from './ui/page';
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list';

const inputCls = `${controlCls} min-h-10`;
const csv = (s: string) => s.split(',').map((x) => x.trim()).filter(Boolean);
const statusTone = (s: string): BadgeTone => (s === 'active' ? 'ok' : s === 'suspended' ? 'warn' : 'neutral');
const cap = (s: string) => s.charAt(0).toUpperCase() + s.slice(1);
/** Status word from the dictionary (lower case there), shown with a capital first letter. */
const StatusBadge: React.FC<{ status: string; label: string }> = ({ status, label }) => (
  <Badge tone={statusTone(status)}><span className="inline-block first-letter:uppercase">{label}</span></Badge>
);

export const UserMembershipsAdmin: React.FC<{ language?: AdminLanguage }> = ({ language = 'en' }) => {
  const t = adminT(language);
  const lang = language === 'fr' ? 'fr' : 'en';
  /** Strings added with the redesign that the shared admin dictionary does not carry. */
  const L = (en: string, fr: string) => (lang === 'fr' ? fr : en);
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
  const [query, setQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState('all');
  const q = useDebouncedValue(query).trim().toLowerCase();

  const all = list.items ?? [];
  const rows = useMemo(
    () => all.filter((m) =>
      (statusFilter === 'all' || m.status === statusFilter) &&
      (!q || `${m.displayName ?? ''} ${m.subjectId} ${m.facilityIds.join(' ')}`.toLowerCase().includes(q))),
    [all, q, statusFilter],
  );
  const pg = usePagination(rows, { pageSize: 20, resetKey: `${q}|${statusFilter}` });

  const warning = (
    <div role="alert" data-testid="role-gap-warning" className="p-3 rounded-xl bg-amber-50 border border-amber-200 text-sm text-amber-900">
      {t('Warning: the triage nurse, pharmacist and cashier roles have no login role yet. Users in those roles are denied by default and a tenant administrator cannot grant them (owner decision pending).')}
    </div>
  );

  if (!api || !identity) {
    return (
      <Page narrow lang={language}>
        <PageHeader title={t('User memberships')} />
        {warning}
        <Panel>
          <p role="status" aria-live="polite" className="text-sm text-slate-700">
            {t('User memberships need the server API (VITE_OPES_API_BASE_URL). There is no offline version of this screen.')}
          </p>
        </Panel>
      </Page>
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
    <Page lang={language}>
      <PageHeader title={t('User memberships')} />
      {warning}
      {error && <div role="alert" aria-live="assertive" className="p-3 rounded-xl bg-red-50 border border-red-200 text-sm text-red-900">{error}</div>}
      {notice && !error && <div role="status" aria-live="polite" className="p-3 rounded-xl bg-emerald-50 border border-emerald-200 text-sm text-emerald-900">{notice}</div>}
      {list.loadError && <div role="alert" className="p-3 rounded-xl bg-amber-50 border border-amber-200 text-sm text-amber-900">{t('Memberships could not be loaded')}: {list.loadError}</div>}

      <Panel>
        <Toolbar>
          <SearchInput value={query} onChange={setQuery} label={L('Search users', 'Rechercher un utilisateur')} />
          <select aria-label={t('Status')} value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)} className="border border-slate-300 bg-white text-slate-900">
            <option value="all">{L('All statuses', 'Tous les statuts')}</option>
            <option value="active">{cap(t('active'))}</option>
            <option value="suspended">{cap(t('suspended'))}</option>
          </select>
        </Toolbar>
        {rows.length === 0 && !list.loading ? (
          <EmptyState
            title={t('No memberships.')}
            action={all.length > 0 ? <Button tone="plain" onClick={() => { setQuery(''); setStatusFilter('all'); }}>{L('Clear filters', 'Effacer les filtres')}</Button> : undefined}
          />
        ) : (
          <Table label={t('User memberships')}>
            <caption className="sr-only">{t('User memberships')}</caption>
            <thead>
              <tr>
                <th scope="col">{t('Subject')}</th>
                <th scope="col">{t('Status')}</th>
                <th scope="col">{t('Facilities')}</th>
                <th scope="col" className="text-right">{t('Actions')}</th>
              </tr>
            </thead>
            <tbody>
              {pg.pageItems.map((m) => (
                <tr key={m.subjectId} className="h-11">
                  <td>
                    <div className="font-medium text-slate-900">{m.displayName || m.subjectId}</div>
                    {m.displayName ? <div className="text-xs text-slate-500">{m.subjectId}</div> : null}
                  </td>
                  <td><StatusBadge status={m.status} label={t(m.status)} /></td>
                  <td className="text-slate-700">{m.facilityIds.join(', ') || t('Whole tenant')}</td>
                  <td className="text-right">
                    <Button size="sm" tone="plain" aria-label={`${t('Manage')} ${m.subjectId}`} onClick={() => open(m)}>{t('Manage')}</Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </Table>
        )}
        <Pagination {...pg.bar} language={lang} />
      </Panel>

      {sel && (
        <Panel role="region" aria-label={`${t('Manage')} ${sel.subjectId}`}>
          <div className="flex flex-wrap items-center justify-between gap-3 mb-4">
            <h2 className="text-base font-semibold text-slate-900 flex flex-wrap items-center gap-2 min-w-0">
              <span className="break-all">{sel.subjectId}</span>
              <StatusBadge status={sel.status} label={t(sel.status)} />
            </h2>
            <Button tone="plain" onClick={() => setSel(null)}>{t('Close')}</Button>
          </div>
          <div className="grid gap-4">
            <div className="flex flex-wrap items-end gap-2">
              <div className="flex-1 min-w-56">
                <FormField label={t('Reason for this change')}>
                  {(p) => <input {...p} aria-label={t('Reason for this change')} value={reason} onChange={(e) => setReason(e.target.value)} className={inputCls} maxLength={500} />}
                </FormField>
              </div>
              {sel.status === 'active'
                ? <Button tone="danger" onClick={() => api.suspend(sel.subjectId, { version: sel.version, reason: reason.trim() || null }).then(after, fail('Change not saved'))}>{t('Suspend')}</Button>
                : <Button tone="plain" onClick={() => api.reactivate(sel.subjectId, { version: sel.version, reason: reason.trim() || null }).then(after, fail('Change not saved'))}>{t('Reactivate')}</Button>}
            </div>
            <div className="flex flex-wrap items-end gap-2 pt-4 border-t border-slate-200/70">
              <div className="flex-1 min-w-56">
                <FormField label={t('Facilities of this user (comma separated)')}>
                  {(p) => <input {...p} aria-label={t('Facilities of this user (comma separated)')} value={facilities} onChange={(e) => setFacilities(e.target.value)} className={inputCls} />}
                </FormField>
              </div>
              <Button tone="plain" onClick={() => api.setFacilities(sel.subjectId, { version: sel.version, facilityIds: csv(facilities), reason: reason.trim() || null }).then(after, fail('Change not saved'))}>{t('Save facilities')}</Button>
            </div>
            <div className="flex flex-wrap items-end gap-2 pt-4 border-t border-slate-200/70">
              {roles ? (
                <>
                  <div className="flex-1 min-w-56">
                    <FormField label={t('Login roles (comma separated, complete set)')}>
                      {(p) => <input {...p} aria-label={t('Login roles (comma separated, complete set)')} value={roles.text} onChange={(e) => setRoles({ ...roles, text: e.target.value })} className={inputCls} />}
                    </FormField>
                    {csv(roles.text).length > 0 && (
                      <div className="flex flex-wrap gap-1.5 mt-2">{csv(roles.text).map((r) => <Badge key={r}>{r}</Badge>)}</div>
                    )}
                  </div>
                  <Button tone="plain" className="self-start mt-6" onClick={() => {
                    if (!reason.trim()) { setNotice(null); setError(t('A reason is required.')); return; }
                    identity.setLoginRoles(sel.subjectId, { roles: csv(roles.text), version: roles.version, reason: reason.trim() }).then(() => { setRoles(null); done(); }, fail('Change not saved'));
                  }}>{t('Save login roles')}</Button>
                </>
              ) : (
                <Button tone="plain" onClick={() => identity.getLoginRoles(sel.subjectId).then((r) => setRoles({ text: r.roles.join(', '), version: r.version }), fail('Change not saved'))}>{t('Load login roles')}</Button>
              )}
            </div>
          </div>
        </Panel>
      )}

      <Panel title={L('Add a user', 'Ajouter un utilisateur')}>
        <form className="grid gap-4" onSubmit={create}>
          <div className="grid gap-4 md:grid-cols-2">
            <FormField label={t('Identity provider subject')} required>
              {(p) => <input {...p} aria-label={t('Identity provider subject')} value={form.subjectId} onChange={(e) => setForm({ ...form, subjectId: e.target.value })} className={inputCls} maxLength={120} />}
            </FormField>
            <FormField label={t('Display name (optional)')}>
              {(p) => <input {...p} aria-label={t('Display name (optional)')} value={form.displayName} onChange={(e) => setForm({ ...form, displayName: e.target.value })} className={inputCls} maxLength={160} />}
            </FormField>
            <FormField label={t('Facility IDs (comma separated)')}>
              {(p) => <input {...p} aria-label={t('Facility IDs (comma separated)')} value={form.facilityIds} onChange={(e) => setForm({ ...form, facilityIds: e.target.value })} className={inputCls} />}
            </FormField>
            <FormField label={t('Reason')}>
              {(p) => <input {...p} aria-label={t('Reason')} value={form.reason} onChange={(e) => setForm({ ...form, reason: e.target.value })} className={inputCls} maxLength={500} />}
            </FormField>
          </div>
          <div className="flex justify-end"><Button type="submit">{t('Create membership')}</Button></div>
        </form>
      </Panel>
    </Page>
  );
};
