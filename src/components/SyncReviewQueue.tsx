/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Offline-sync human review queue (D714) on /api/v1/platform/sync-review (tenant admin; server route exists only with opes.sync.enabled=true).
 * Lists parked conflicts, shows the client change verbatim as TEXT (never interpreted), resolves once with accept_server / reapply_client / reject.
 * Failures (403, 404 when sync is off, 409 already resolved) are shown readably; nothing falls back.
 */
import React, { useState } from 'react';
import { GitMerge } from 'lucide-react';
import { adminT, type AdminLanguage } from '../i18n/adminScreens';
import { useApiRead } from '../api/moduleSource';
import { describeProblem, useRuntimeApi } from '../api/kernelSource';
import { createSyncReviewApi, type SyncReviewDecision, type SyncReviewItem } from '../api/syncReviewApi';

const DECISIONS: { id: SyncReviewDecision; label: string }[] = [
  { id: 'accept_server', label: 'Keep the server version' },
  { id: 'reapply_client', label: 'Re-apply the client change' },
  { id: 'reject', label: 'Reject the client change' },
];

export const SyncReviewQueue: React.FC<{ language?: AdminLanguage }> = ({ language = 'en' }) => {
  const t = adminT(language);
  const lang = language === 'fr' ? 'fr' : 'en';
  const api = useRuntimeApi(createSyncReviewApi);
  const [status, setStatus] = useState<'pending' | 'resolved' | ''>('pending');
  const list = useApiRead(api, async (a) => (await a.list({ status: status || undefined, limit: 100 })).items);
  const [sel, setSel] = useState<SyncReviewItem | null>(null);
  const [decision, setDecision] = useState<SyncReviewDecision>('accept_server');
  const [note, setNote] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  if (!api) {
    return (
      <div className="max-w-5xl mx-auto p-6" lang={language}>
        <div role="status" aria-live="polite" className="p-4 rounded-xl border border-slate-200 bg-slate-50 text-sm text-slate-700">
          {t('Sync review needs the server API (VITE_OPES_API_BASE_URL). There is no offline version of this screen.')}
        </div>
      </div>
    );
  }
  const resolve = () => {
    if (!sel) return;
    setError(null);
    api.resolve(sel.reviewId, decision, note.trim() || undefined).then(
      (r) => { setSel(null); setNote(''); setNotice(`${t('Item resolved')}: ${r.resolution?.resultStatus ?? r.status}`); list.reload(); },
      (e) => { setNotice(null); setError(`${t('Item not resolved')}: ${describeProblem(e, lang)}`); },
    );
  };

  return (
    <div className="max-w-6xl mx-auto p-4 md:p-6 space-y-4 text-xs" lang={language}>
      <h2 className="text-base font-bold flex items-center gap-2"><GitMerge className="w-4 h-4 text-teal-700" aria-hidden="true" />{t('Sync review queue')}</h2>
      {error && <div role="alert" aria-live="assertive" className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-rose-900">{error}</div>}
      {notice && !error && <div role="status" aria-live="polite" className="p-3 rounded-xl bg-emerald-50 border border-emerald-200 text-emerald-900">{notice}</div>}
      {list.loadError && <div role="alert" className="p-2 rounded bg-amber-50 text-amber-900">{t('Review items could not be loaded')}: {list.loadError}</div>}
      <label className="flex items-center gap-2"><span className="font-bold">{t('Filter by status')}</span>
        <select aria-label={t('Filter by status')} value={status} className="border rounded px-2 py-1"
          onChange={(e) => { setStatus(e.target.value as typeof status); list.reload(); }}>
          <option value="pending">{t('Pending')}</option><option value="resolved">{t('Resolved')}</option><option value="">{t('All')}</option>
        </select>
      </label>
      <div className="bg-white dark:bg-slate-900 rounded-xl border overflow-x-auto">
        <table className="w-full text-left">
          <caption className="sr-only">{t('Sync review queue')}</caption>
          <thead><tr><th scope="col" className="p-2">{t('Entity')}</th><th scope="col" className="p-2">{t('Record')}</th><th scope="col" className="p-2">{t('Client version')}</th><th scope="col" className="p-2">{t('Server version')}</th><th scope="col" className="p-2">{t('Reason')}</th><th scope="col" className="p-2">{t('Status')}</th><th scope="col" className="p-2">{t('Actions')}</th></tr></thead>
          <tbody>
            {(list.items ?? []).map((i) => (
              <tr key={i.reviewId} className="border-t">
                <td className="p-2">{i.entity}</td><td className="p-2 font-mono">{i.recordId}</td><td className="p-2">{i.clientVersion}</td><td className="p-2">{i.serverVersion}</td><td className="p-2">{i.reason}</td>
                <td className="p-2">{i.status === 'pending' ? t('Pending') : t('Resolved')}</td>
                <td className="p-2"><button type="button" aria-label={`${t('Review')} ${i.entity} ${i.recordId}`} className="px-2 py-1 border rounded" onClick={() => { setSel(i); setError(null); setNotice(null); }}>{t('Review')}</button></td>
              </tr>
            ))}
            {(list.items ?? []).length === 0 && !list.loading && <tr><td colSpan={7} className="p-3 text-slate-500">{t('Nothing to review.')}</td></tr>}
          </tbody>
        </table>
      </div>
      {sel && (
        <section role="region" aria-label={`${t('Review')} ${sel.entity} ${sel.recordId}`} className="bg-white dark:bg-slate-900 rounded-xl border p-4 space-y-3">
          <h3 className="font-bold">{sel.entity} / {sel.recordId}</h3>
          <p className="font-bold">{t('Parked client change (verbatim)')}</p>
          <pre data-testid="parked-payload" className="p-2 rounded bg-slate-100 dark:bg-slate-800 overflow-x-auto whitespace-pre-wrap break-all">{sel.payloadJson}</pre>
          {sel.status === 'resolved' && sel.resolution && <p>{t('Result')}: {sel.resolution.resultStatus} {sel.resolution.resultDetail ?? ''}</p>}
          {sel.status === 'pending' && (
            <div className="space-y-2">
              <select aria-label={t('Decision')} value={decision} onChange={(e) => setDecision(e.target.value as SyncReviewDecision)} className="border rounded px-2 py-1">
                {DECISIONS.map((d) => <option key={d.id} value={d.id}>{t(d.label)}</option>)}
              </select>
              <input aria-label={t('Note (optional)')} placeholder={t('Note (optional)')} value={note} onChange={(e) => setNote(e.target.value)} maxLength={500} className="border rounded-lg px-2 py-1 w-full" />
              <button type="button" className="px-3 py-1.5 rounded-lg bg-teal-700 text-white font-bold" onClick={resolve}>{t('Resolve')}</button>
            </div>
          )}
          <button type="button" className="px-2 py-1 border rounded" onClick={() => setSel(null)}>{t('Close')}</button>
        </section>
      )}
    </div>
  );
};
