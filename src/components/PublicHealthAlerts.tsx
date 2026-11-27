/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Public-health alerts (surveillance advisories, vaccination campaigns, ministry notices).
 *  - Server alerts when api.public_health is ON; the device copy otherwise. In server mode the device copy is never shown.
 *  - Publishing is offered only to roles the server allows (POST public-health-alerts = admin only).
 * Nothing is invented: no sample campaigns, reference lab or default protocol text.
 */
import React, { useCallback, useMemo, useState } from 'react';
import { Megaphone, Plus, MapPin } from 'lucide-react';
import type { Language, PublicHealthAlert } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createPublicHealthApi } from '../api/publicHealthApi';
import { collectAll } from '../api/apiCommon';
import { useAuth } from '../context/AuthContext.tsx';
import { anyRole } from '../auth/effectiveRoles';
import { Badge, Button, EmptyState, FormField, PageHeader, controlCls, type BadgeTone } from './ui/index.tsx';
import { Page, Panel, Segmented } from './ui/page.tsx';
import { Dialog, DialogActions } from './ui/dialog.tsx';

interface PublicHealthAlertsProps {
  language: Language;
  onDataMutated?: () => void;
}

/** Roles the server lets publish an alert (expected-roles: POST /public-health/public-health-alerts). */
export const PUBLIC_HEALTH_PUBLISH_ROLES = ['admin'] as const;

const FR: Record<string, string> = {
  'Public-health alerts': 'Alertes de santé publique',
  'Surveillance advisories, vaccination campaigns and ministry notices.': 'Avis de surveillance, campagnes de vaccination et notes du ministère.',
  'Publish an alert': 'Publier une alerte', 'Category': 'Catégorie', 'All': 'Toutes', 'epidemic': 'épidémie', 'vaccination': 'vaccination', 'ministry_notice': 'note du ministère',
  'critical': 'critique', 'high': 'élevée', 'medium': 'moyenne', 'low': 'faible', 'Severity': 'Gravité', 'Region': 'Région', 'National': 'National',
  'Action required': 'Action requise', 'Details': 'Détails', 'Close': 'Fermer', 'Cancel': 'Annuler', 'Acknowledged': 'Pris en compte',
  'Acknowledge': 'Prendre en compte', 'Mandatory response': 'Réponse obligatoire', 'No alerts.': 'Aucune alerte.',
  'Could not load alerts from the server': 'Impossible de charger les alertes depuis le serveur',
  '{n} critical alerts open': '{n} alertes critiques en cours', 'No critical alert open': 'Aucune alerte critique en cours',
  'Title': 'Titre', 'e.g. Cholera cluster alert - health district': 'ex. Alerte groupe de cas de choléra - district de santé',
  'Situation and case definition': 'Situation et définition de cas', 'Describe clinical presentation, transmission and surveillance thresholds…': 'Décrivez la présentation clinique, la transmission et les seuils de surveillance…',
  'Target region (optional)': 'Région ciblée (facultatif)', 'Clinical action required (optional)': 'Action clinique requise (facultatif)',
  'Publish': 'Publier', 'Publish to the server': 'Publier sur le serveur', 'Save on this device': 'Enregistrer sur cet appareil',
  'Title and description are required.': 'Le titre et la description sont requis.',
  'Alert published on the server.': 'Alerte publiée sur le serveur.', 'Alert saved on this device only.': 'Alerte enregistrée sur cet appareil uniquement.',
  'Acknowledgement is recorded on this device only.': 'La prise en compte est enregistrée sur cet appareil uniquement.',
  'Acknowledging an alert is not available on the server yet.': "La prise en compte d'une alerte n'est pas encore disponible sur le serveur.",
  'Published': 'Publiée', 'Dismiss': 'Fermer', 'Situation': 'Situation',
};

const SEVERITY_TONE: Record<string, BadgeTone> = { critical: 'danger', high: 'warn', medium: 'info', low: 'neutral' };
type Category = 'epidemic' | 'vaccination' | 'ministry_notice';

export const PublicHealthAlerts: React.FC<PublicHealthAlertsProps> = ({ language, onDataMutated }) => {
  const fr = language === 'fr';
  const t = useCallback((s: string) => (fr ? FR[s] ?? s : s), [fr]);
  let auth: ReturnType<typeof useAuth> | null = null;
  try { auth = useAuth(); } catch { auth = null; }
  const roles: readonly string[] = auth?.roles ?? auth?.currentUser?.roles ?? (auth?.currentUser?.role ? [auth.currentUser.role] : []);
  const mayPublish = anyRole(roles, PUBLIC_HEALTH_PUBLISH_ROLES);

  const [offlineAlerts, setAlerts] = useState<PublicHealthAlert[]>(() => offlineDb.getPublicHealthAlerts());
  // api.public_health ON => typed client; OFF => the device copy.
  const api = useModuleApi('public_health', createPublicHealthApi);
  const read = useApiRead(api, async (a) =>
    (await collectAll((cursor) => a.listPublicHealthAlerts({ cursor, limit: 200 }))).map((x): PublicHealthAlert => ({
      id: x.id, title: x.title, category: x.category, severity: x.severity, publishedDate: x.publishedDate,
      description: x.description, region: x.region ?? undefined, actionRequired: x.actionRequired ?? undefined,
    })));
  const alerts = api ? read.items ?? [] : offlineAlerts;
  const idemWrite = useIdempotentWrite();
  const [writeError, setWriteError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [categoryFilter, setCategoryFilter] = useState<'all' | Category>('all');
  const [selected, setSelected] = useState<PublicHealthAlert | null>(null);
  const [publishOpen, setPublishOpen] = useState(false);
  const [acknowledgedIds, setAcknowledgedIds] = useState<string[]>([]);
  const [form, setForm] = useState({ title: '', category: 'epidemic' as Category, severity: 'high' as PublicHealthAlert['severity'], region: '', description: '', actionRequired: '' });

  const sorted = useMemo(() => {
    const filtered = categoryFilter === 'all' ? alerts : alerts.filter((a) => a.category === categoryFilter);
    return [...filtered].sort((a, b) => new Date(b.publishedDate).getTime() - new Date(a.publishedDate).getTime());
  }, [alerts, categoryFilter]);
  const criticalCount = alerts.filter((a) => a.severity === 'critical').length;

  const handlePublish = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!mayPublish) return;
    const title = form.title.trim();
    const description = form.description.trim();
    if (!title || !description) { setWriteError(t('Title and description are required.')); return; }
    const region = form.region.trim() || 'National';
    const actionRequired = form.actionRequired.trim();
    if (api) {
      const input = { title, category: form.category, severity: form.severity, region, description, actionRequired: actionRequired || null };
      try {
        setWriteError(null);
        await idemWrite(input, (key) => api.createPublicHealthAlert(input, key));
      } catch (err) {
        setWriteError(problemMessage(err)); // visible; never falls back to the device store
        return;
      }
      read.reload();
      setNotice(t('Alert published on the server.'));
    } else {
      offlineDb.createPublicHealthAlert({ title, category: form.category, severity: form.severity, region, description, ...(actionRequired ? { actionRequired } : {}) });
      setAlerts(offlineDb.getPublicHealthAlerts());
      setNotice(t('Alert saved on this device only.'));
    }
    setPublishOpen(false);
    setForm({ title: '', category: 'epidemic', severity: 'high', region: '', description: '', actionRequired: '' });
    onDataMutated?.();
  };

  const acknowledge = (alert: PublicHealthAlert) => {
    setSelected(null);
    if (api) { setWriteError(t('Acknowledging an alert is not available on the server yet.')); return; }
    if (!acknowledgedIds.includes(alert.id)) setAcknowledgedIds((prev) => [...prev, alert.id]);
    offlineDb.logActivity('UPDATE_SYSTEM_CONFIG', `Clinician acknowledged public-health alert: ${alert.title}`, alert.id);
    setNotice(t('Acknowledgement is recorded on this device only.'));
  };

  const count = (c: Category) => alerts.filter((a) => a.category === c).length;

  return (
    <Page>
      <PageHeader
        title={t('Public-health alerts')}
        subtitle={criticalCount > 0 ? t('{n} critical alerts open').replace('{n}', String(criticalCount)) : t('No critical alert open')}
        actions={mayPublish ? <Button onClick={() => { setWriteError(null); setPublishOpen(true); }}><Plus className="w-4 h-4" aria-hidden="true" />{t('Publish an alert')}</Button> : undefined}
      />
      <p className="text-sm text-slate-600 -mt-3">{t('Surveillance advisories, vaccination campaigns and ministry notices.')}</p>

      {api && read.loadError && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900">{t('Could not load alerts from the server')}: {read.loadError}</div>
      )}
      {writeError && !publishOpen && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900 flex items-start justify-between gap-3">
          <span className="min-w-0">{writeError}</span>
          <Button size="sm" tone="ghost" onClick={() => setWriteError(null)}>{t('Dismiss')}</Button>
        </div>
      )}
      {notice && (
        <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-900 flex items-start justify-between gap-3">
          <span className="min-w-0">{notice}</span>
          <Button size="sm" tone="ghost" onClick={() => setNotice(null)}>{t('Dismiss')}</Button>
        </div>
      )}

      <Segmented
        label={t('Category')}
        value={categoryFilter}
        onChange={setCategoryFilter}
        options={[
          { value: 'all', label: t('All'), count: alerts.length },
          { value: 'epidemic', label: t('epidemic'), count: count('epidemic') },
          { value: 'vaccination', label: t('vaccination'), count: count('vaccination') },
          { value: 'ministry_notice', label: t('ministry_notice'), count: count('ministry_notice') },
        ]}
      />

      {sorted.length === 0 ? <EmptyState title={t('No alerts.')} icon={<Megaphone className="w-6 h-6" />} /> : (
        <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-4">
          {sorted.map((alert) => {
            const isAck = acknowledgedIds.includes(alert.id);
            return (
              <Panel key={alert.id} className="flex flex-col gap-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-1.5">
                    <Badge tone={SEVERITY_TONE[alert.severity] ?? 'neutral'}>{t(alert.severity)}</Badge>
                    <Badge>{t(alert.category)}</Badge>
                  </div>
                  <span className="text-xs text-slate-500 tabular-nums">{alert.publishedDate}</span>
                </div>
                <h3 className="text-sm font-semibold text-slate-900">{alert.title}</h3>
                <p className="text-xs text-slate-600 flex items-center gap-1"><MapPin className="w-3 h-3" aria-hidden="true" />{t('Region')}: {alert.region || t('National')}</p>
                <p className="text-sm text-slate-700">{alert.description}</p>
                {alert.actionRequired && (
                  <div className="p-3 bg-slate-50 rounded-xl border border-slate-200/70 text-sm">
                    <span className="block text-xs font-semibold text-slate-600">{t('Action required')}</span>{alert.actionRequired}
                  </div>
                )}
                <div className="mt-auto flex items-center justify-between gap-2 pt-2 border-t border-slate-100">
                  <Button size="sm" tone="ghost" onClick={() => setSelected(alert)}>{t('Details')}</Button>
                  {isAck ? <Badge tone="ok">{t('Acknowledged')}</Badge> : alert.severity === 'critical' ? <Badge tone="danger">{t('Mandatory response')}</Badge> : null}
                </div>
              </Panel>
            );
          })}
        </div>
      )}

      {selected && (
        <Dialog
          title={selected.title}
          subtitle={`${t('Published')} ${selected.publishedDate} · ${t('Region')}: ${selected.region || t('National')}`}
          onClose={() => setSelected(null)}
          closeLabel={t('Close')}
          size="lg"
        >
          <div className="space-y-3 text-sm">
            <div className="flex items-center gap-2"><Badge tone={SEVERITY_TONE[selected.severity] ?? 'neutral'}>{t(selected.severity)}</Badge><Badge>{t(selected.category)}</Badge></div>
            <div><strong className="block text-xs text-slate-600">{t('Situation')}</strong><p className="text-slate-800">{selected.description}</p></div>
            {selected.actionRequired && <div><strong className="block text-xs text-slate-600">{t('Action required')}</strong><p className="text-slate-800">{selected.actionRequired}</p></div>}
          </div>
          <DialogActions>
            <Button tone="plain" onClick={() => setSelected(null)}>{t('Close')}</Button>
            {!api && <Button onClick={() => acknowledge(selected)}>{t('Acknowledge')}</Button>}
          </DialogActions>
        </Dialog>
      )}

      {publishOpen && mayPublish && (
        <Dialog title={t('Publish an alert')} onClose={() => setPublishOpen(false)} closeLabel={t('Close')} size="lg">
          <form onSubmit={handlePublish} className="space-y-3" aria-label={t('Publish an alert')}>
            {writeError && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900">{writeError}</div>}
            <FormField label={t('Title')} required>{(p) => (
              <input {...p} value={form.title} placeholder={t('e.g. Cholera cluster alert - health district')} onChange={(e) => setForm({ ...form, title: e.target.value })} className={controlCls} />
            )}</FormField>
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <FormField label={t('Category')}>{(p) => (
                <select {...p} value={form.category} onChange={(e) => setForm({ ...form, category: e.target.value as Category })} className={controlCls}>
                  {(['epidemic', 'vaccination', 'ministry_notice'] as const).map((c) => <option key={c} value={c}>{t(c)}</option>)}
                </select>
              )}</FormField>
              <FormField label={t('Severity')}>{(p) => (
                <select {...p} value={form.severity} onChange={(e) => setForm({ ...form, severity: e.target.value as PublicHealthAlert['severity'] })} className={controlCls}>
                  {(['critical', 'high', 'medium', 'low'] as const).map((c) => <option key={c} value={c}>{t(c)}</option>)}
                </select>
              )}</FormField>
              <FormField label={t('Target region (optional)')}>{(p) => (
                <input {...p} value={form.region} onChange={(e) => setForm({ ...form, region: e.target.value })} className={controlCls} />
              )}</FormField>
            </div>
            <FormField label={t('Situation and case definition')} required>{(p) => (
              <textarea {...p} rows={3} value={form.description} placeholder={t('Describe clinical presentation, transmission and surveillance thresholds…')} onChange={(e) => setForm({ ...form, description: e.target.value })} className={controlCls} />
            )}</FormField>
            <FormField label={t('Clinical action required (optional)')}>{(p) => (
              <input {...p} value={form.actionRequired} onChange={(e) => setForm({ ...form, actionRequired: e.target.value })} className={controlCls} />
            )}</FormField>
            <DialogActions>
              <Button tone="plain" onClick={() => setPublishOpen(false)}>{t('Cancel')}</Button>
              <Button type="submit">{api ? t('Publish to the server') : t('Save on this device')}</Button>
            </DialogActions>
          </form>
        </Dialog>
      )}
    </Page>
  );
};
