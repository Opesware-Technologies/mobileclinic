/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Minimal admin screen for API clients/keys (api.keys) and webhook subscriptions (api.webhooks), D193-D194.
 * There is no offline equivalent: with both flags OFF the screen only explains that the server API is off.
 * Secrets: the full API key and the webhook signing secret are shown ONCE in a copy dialog held in component state only;
 * they are never logged, never written to storage, and are discarded when the dialog closes. Errors are always shown.
 */
import React, { useState } from 'react';
import { adminT, type AdminLanguage } from '../i18n/adminScreens';
import { KeyRound, Webhook, Copy, ShieldAlert } from 'lucide-react';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createApiKeysApi, createWebhooksApi, type ApiKeyScope } from '../api/apiAccessApi';

const PRODUCTS: ApiKeyScope['product'][] = [
  'analytics-ai', 'billing-claims', 'billing-payments', 'clinical-records', 'e-prescribing-pharmacy', 'hr-payroll',
  'inpatient-ward-management', 'lab-imaging-results', 'patient-health-id', 'patient-messaging', 'platform-governance',
  'public-health-surveillance', 'resource-scheduling', 'specialty-programs',
];

/** One-time secret dialog: the value lives only here and is dropped on close. */
const OneTimeSecret: React.FC<{ title: string; value: string; onClose: () => void; t: (en: string) => string }> = ({ title, value, onClose, t }) => {
  const [copied, setCopied] = useState(false);
  return (
    <div role="dialog" aria-label={title} className="fixed inset-0 z-50 bg-black/50 flex items-center justify-center p-4">
      <div className="bg-white dark:bg-slate-900 rounded-xl p-6 max-w-lg w-full space-y-3">
        <h3 className="text-base font-bold flex items-center gap-2"><ShieldAlert className="w-4 h-4 text-amber-600" aria-hidden="true" />{title}</h3>
        <p className="text-xs text-rose-700">{t('This is shown ONCE. Copy it now: it cannot be displayed again (only a hash is stored).')}</p>
        <code data-testid="one-time-secret" className="block break-all p-2 rounded bg-slate-100 dark:bg-slate-800 text-xs">{value}</code>
        <div className="flex justify-end gap-2">
          <button type="button" onClick={() => { void navigator.clipboard?.writeText(value); setCopied(true); }} className="px-3 py-2 text-xs border rounded-lg inline-flex items-center gap-1">
            <Copy className="w-3 h-3" aria-hidden="true" />{copied ? t('Copied') : t('Copy')}
          </button>
          <button type="button" onClick={onClose} className="px-3 py-2 text-xs rounded-lg bg-teal-700 text-white font-bold">{t('I have stored it')}</button>
        </div>
      </div>
    </div>
  );
};

export const ApiAccessAdmin: React.FC<{ language?: AdminLanguage }> = ({ language = 'en' }) => {
  const t = adminT(language);
  const keys = useModuleApi('keys', createApiKeysApi);
  const hooks = useModuleApi('webhooks', createWebhooksApi);
  const clients = useApiRead(keys, async (a) => (await a.listClients({ limit: 200 })).items);
  const subs = useApiRead(hooks, async (a) => (await a.listSubscriptions({ limit: 200 })).items);
  const eventTypes = useApiRead(hooks, async (a) => (await a.listEventTypes()).eventTypes);
  const deliveries = useApiRead(hooks, async (a) => (await a.listDeliveries({ limit: 50 })).items);
  const subWrite = useIdempotentWrite();

  const [error, setError] = useState<string | null>(null);
  const [secret, setSecret] = useState<{ title: string; value: string } | null>(null);
  const [clientName, setClientName] = useState('');
  const [selectedClient, setSelectedClient] = useState<string | null>(null);
  const [product, setProduct] = useState<ApiKeyScope['product']>(PRODUCTS[0]);
  const [access, setAccess] = useState<ApiKeyScope['access']>('read');
  const [hookUrl, setHookUrl] = useState('');
  const [hookEvents, setHookEvents] = useState<string[]>([]);
  const clientKeys = useApiRead(keys && selectedClient ? keys : null, async (a) => (selectedClient ? (await a.listKeys(selectedClient, { limit: 200 })).items : []));

  const fail = (what: string) => (e: unknown) => setError(`${what}: ${problemMessage(e)}`);
  const run = <T,>(p: Promise<T>, what: string, ok: (v: T) => void) => { setError(null); p.then(ok, fail(what)); };

  if (!keys && !hooks) {
    return (
      <div className="max-w-5xl mx-auto p-6">
        <div role="status" aria-live="polite" className="p-4 rounded-xl border border-slate-200 bg-slate-50 text-sm text-slate-700">
          API clients, keys and webhooks are managed only by the server API, which is OFF for this tenant (api.keys / api.webhooks).
          There is no offline version of this screen.
        </div>
      </div>
    );
  }

  return (
    <div className="max-w-6xl mx-auto p-4 md:p-6 space-y-6" lang={language}>
      {error && <div role="alert" aria-live="assertive" className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-xs text-rose-900">{error}</div>}
      {secret && <OneTimeSecret title={secret.title} value={secret.value} onClose={() => setSecret(null)} t={t} />}

      {keys && (
        <section className="bg-white dark:bg-slate-900 rounded-xl border p-5 space-y-4">
          <h2 className="text-base font-bold flex items-center gap-2"><KeyRound className="w-4 h-4 text-teal-700" aria-hidden="true" />{t('API clients & keys')}</h2>
          {clients.loadError && <div role="alert" aria-live="assertive" className="p-2 rounded bg-amber-50 text-xs text-amber-900">API clients could not be loaded: {clients.loadError}</div>}
          <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); if (!clientName.trim()) return;
            run(keys.createClient({ name: clientName.trim() }), 'Client not created', () => { setClientName(''); clients.reload(); }); }}>
            <input aria-label={t('New client name')} value={clientName} onChange={(e) => setClientName(e.target.value)} className="border rounded-lg px-2 py-1 text-xs flex-1" placeholder={t('Integration name')} />
            <button type="submit" className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-bold">{t('Create client')}</button>
          </form>
          <ul className="divide-y text-xs">
            {(clients.items ?? []).map((c) => (
              <li key={c.id} className="py-2 flex items-center justify-between gap-2">
                <button type="button" className="text-left" onClick={() => setSelectedClient(c.id)}>
                  <strong>{c.name}</strong> <span className="text-slate-500">({c.status})</span>
                </button>
                {c.status !== 'revoked' && (
                  <button type="button" className="px-2 py-1 border rounded text-rose-700" onClick={() => run(keys.revokeClient(c.id), 'Client not revoked', () => clients.reload())}>{t('Revoke client')}</button>
                )}
              </li>
            ))}
          </ul>
          {selectedClient && (
            <div className="border-t pt-3 space-y-2 text-xs">
              <div className="flex flex-wrap gap-2 items-center">
                <select aria-label={t('Key product')} value={product} onChange={(e) => setProduct(e.target.value as ApiKeyScope['product'])} className="border rounded px-2 py-1">
                  {PRODUCTS.map((p) => <option key={p} value={p}>{p}</option>)}
                </select>
                <select aria-label={t('Key access')} value={access} onChange={(e) => setAccess(e.target.value as ApiKeyScope['access'])} className="border rounded px-2 py-1">
                  <option value="read">read</option><option value="write">write</option>
                </select>
                <button type="button" className="px-3 py-1.5 rounded-lg bg-teal-700 text-white font-bold"
                  onClick={() => run(keys.issueKey(selectedClient, { scopes: [{ product, access }] }), 'Key not issued',
                    (k) => { setSecret({ title: `API key ${k.key.prefix}`, value: k.apiKey }); clientKeys.reload(); })}>{t('Issue key')}</button>
              </div>
              <ul className="divide-y">
                {(clientKeys.items ?? []).map((k) => (
                  <li key={k.id} className="py-1.5 flex items-center justify-between gap-2 font-mono">
                    <span>{k.prefix} · {k.scopes.map((s) => `${s.product}:${s.access}`).join(', ')} · {k.status} · expires {k.expiresAt}</span>
                    {k.status === 'active' && (
                      <span className="flex gap-1">
                        <button type="button" className="px-2 py-0.5 border rounded" onClick={() => run(keys.rotateKey(k.id), 'Key not rotated',
                          (r) => { setSecret({ title: `Rotated API key ${r.key.prefix}`, value: r.apiKey }); clientKeys.reload(); })}>{t('Rotate')}</button>
                        <button type="button" className="px-2 py-0.5 border rounded text-rose-700" onClick={() => run(keys.revokeKey(k.id), 'Key not revoked', () => clientKeys.reload())}>{t('Revoke')}</button>
                      </span>
                    )}
                  </li>
                ))}
              </ul>
            </div>
          )}
        </section>
      )}

      {hooks && (
        <section className="bg-white dark:bg-slate-900 rounded-xl border p-5 space-y-4">
          <h2 className="text-base font-bold flex items-center gap-2"><Webhook className="w-4 h-4 text-teal-700" aria-hidden="true" />{t('Webhooks')}</h2>
          {(subs.loadError || eventTypes.loadError) && <div role="alert" aria-live="assertive" className="p-2 rounded bg-amber-50 text-xs text-amber-900">Webhooks could not be loaded: {subs.loadError || eventTypes.loadError}</div>}
          <form className="space-y-2 text-xs" onSubmit={(e) => { e.preventDefault();
            const input = { url: hookUrl.trim(), eventTypes: hookEvents };
            run(subWrite(input, (k) => hooks.createSubscription(input, k)), 'Webhook not created', (c) => {
              if (c.secret) setSecret({ title: 'Webhook signing secret', value: c.secret });
              setHookUrl(''); setHookEvents([]); subs.reload();
            }); }}>
            <input aria-label={t('Webhook URL')} value={hookUrl} onChange={(e) => setHookUrl(e.target.value)} className="border rounded-lg px-2 py-1 w-full" placeholder="https://..." />
            <div className="flex flex-wrap gap-2">
              {(eventTypes.items ?? []).map((t) => (
                <label key={t} className="inline-flex items-center gap-1">
                  <input type="checkbox" checked={hookEvents.includes(t)} onChange={(e) => setHookEvents(e.target.checked ? [...hookEvents, t] : hookEvents.filter((x) => x !== t))} />{t}
                </label>
              ))}
            </div>
            <button type="submit" disabled={!hookUrl.trim() || hookEvents.length === 0} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white font-bold disabled:opacity-50">{t('Create webhook')}</button>
          </form>
          <ul className="divide-y text-xs">
            {(subs.items ?? []).map((w) => (
              <li key={w.id} className="py-2 flex items-center justify-between gap-2">
                <span><strong>{w.url}</strong> · {w.eventTypes.join(', ')} · {w.status} · secret {w.secretFingerprint}</span>
                <button type="button" className="px-2 py-1 border rounded" onClick={() => run(hooks.rotateSecret(w.id), 'Secret not rotated',
                  (c) => { if (c.secret) setSecret({ title: 'Webhook signing secret', value: c.secret }); subs.reload(); })}>{t('Rotate secret')}</button>
              </li>
            ))}
          </ul>
          <h3 className="text-xs font-bold">{t('Recent deliveries')}</h3>
          <ul className="divide-y text-xs font-mono">
            {(deliveries.items ?? []).map((d) => (
              <li key={d.id} className="py-1 flex items-center justify-between gap-2">
                <span>{d.eventType} · {d.status} · attempts {d.attemptCount}{d.lastStatusCode ? ` · HTTP ${d.lastStatusCode}` : ''}</span>
                {d.status !== 'delivered' && (
                  <button type="button" className="px-2 py-0.5 border rounded" onClick={() => run(hooks.redeliver(d.id), 'Not redelivered', () => deliveries.reload())}>{t('Redeliver')}</button>
                )}
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
};
