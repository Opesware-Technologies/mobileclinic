/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Approvals: pending drafts (clinic tariffs, pay changes, platform changes) with approve / reject. Reject needs a reason. The maker cannot
 * approve their own change: the server answers 409 SEPARATION_OF_DUTIES and the screen says so in plain words.
 * Sources default to "unavailable" (TODO after PRs #187, #188, #195 merge: wire their typed clients in src/approvals).
 */
import React, { useCallback, useEffect, useState } from 'react';
import { ClipboardCheck } from 'lucide-react';
import { describeApprovalError, unavailableSource, validateRejectReason, type ApprovalKind, type ApprovalSource, type PendingDraft } from '../approvals/approvalsCore.ts';

const FR: Record<string, string> = {
  'Approvals': 'Approbations', 'Pending changes': 'Modifications en attente', 'Clinic tariffs': 'Tarifs de la clinique', 'Pay changes': 'Modifications de paie', 'Platform changes': 'Modifications de la plateforme',
  'Nothing is waiting for approval.': 'Rien n’attend d’approbation.', 'Approve': 'Approuver', 'Reject': 'Rejeter', 'Reason for rejecting': 'Motif du rejet', 'Confirm reject': 'Confirmer le rejet',
  'Cancel': 'Annuler', 'Made by': 'Fait par', 'A reason is required to reject.': 'Un motif est requis pour rejeter.', 'Approved.': 'Approuvé.', 'Rejected.': 'Rejeté.',
  'You made this change, so you cannot approve it. Another authorised person must approve it.': 'Vous avez fait cette modification, vous ne pouvez donc pas l’approuver. Une autre personne autorisée doit l’approuver.',
  'This list is not available yet for this account.': 'Cette liste n’est pas encore disponible pour ce compte.',
};
const TITLES: Record<ApprovalKind, string> = { tariff: 'Clinic tariffs', pay: 'Pay changes', platform: 'Platform changes' };
const KINDS: ApprovalKind[] = ['tariff', 'pay', 'platform'];

export const Approvals: React.FC<{ sources?: ApprovalSource[]; language?: string }> = ({ sources, language = 'en' }) => {
  const t = (s: string) => (language === 'fr' ? FR[s] ?? s : s);
  const srcs = KINDS.map((k) => sources?.find((s) => s.kind === k) ?? unavailableSource(k));
  const [drafts, setDrafts] = useState<Record<string, PendingDraft[]>>({});
  const [rejecting, setRejecting] = useState<{ kind: ApprovalKind; id: string } | null>(null);
  const [reason, setReason] = useState('');
  const [msg, setMsg] = useState<{ kind: 'ok' | 'err'; text: string } | null>(null);
  const [tick, setTick] = useState(0);
  useEffect(() => {
    let live = true;
    Promise.all(srcs.map(async (s) => [s.kind, s.available ? await s.list().catch(() => []) : []] as const)).then((r) => { if (live) setDrafts(Object.fromEntries(r)); });
    return () => { live = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sources, tick]);
  const run = useCallback(async (fn: () => Promise<void>, ok: string) => {
    setMsg(null);
    try { await fn(); setMsg({ kind: 'ok', text: t(ok) }); setRejecting(null); setReason(''); setTick((x) => x + 1); }
    catch (e) { const d = describeApprovalError(e); setMsg({ kind: 'err', text: d.code === 'sod' ? t('You made this change, so you cannot approve it. Another authorised person must approve it.') : d.message }); }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [language]);
  const confirmReject = () => {
    if (!rejecting) return;
    if (validateRejectReason(reason)) return setMsg({ kind: 'err', text: t('A reason is required to reject.') });
    const s = srcs.find((x) => x.kind === rejecting.kind)!;
    void run(() => s.reject(rejecting.id, reason.trim()), 'Rejected.');
  };
  return (
    <section className="max-w-5xl mx-auto p-4 md:p-6 space-y-5 text-sm" lang={language} aria-labelledby="appr-title" data-testid="approvals">
      <h1 id="appr-title" className="text-lg font-bold flex items-center gap-2"><ClipboardCheck className="w-5 h-5 text-teal-700" aria-hidden="true" />{t('Approvals')}</h1>
      {msg && <div role={msg.kind === 'err' ? 'alert' : 'status'} className={`p-2 rounded border text-xs ${msg.kind === 'err' ? 'border-red-300 bg-red-50 text-red-900' : 'border-emerald-300 bg-emerald-50'}`}>{msg.text}</div>}
      {srcs.map((s) => (
        <div key={s.kind} className="space-y-2" data-testid={`approvals-${s.kind}`}>
          <h2 className="font-bold">{t(TITLES[s.kind])}</h2>
          {!s.available ? <p role="note" className="text-xs p-2 rounded border bg-slate-50">{t('This list is not available yet for this account.')}</p>
            : (drafts[s.kind] ?? []).length === 0 ? <p className="text-xs">{t('Nothing is waiting for approval.')}</p>
            : (
              <ul className="space-y-2">
                {(drafts[s.kind] ?? []).map((d) => (
                  <li key={d.id} className="border rounded p-2 space-y-1" data-testid="draft-row">
                    <div className="font-semibold">{d.subject}</div>
                    <div className="text-xs">{d.summary}</div>
                    <div className="text-xs text-slate-500">{t('Made by')} {d.madeBy}{d.madeAt ? ` · ${d.madeAt}` : ''}</div>
                    {rejecting?.id === d.id && rejecting.kind === s.kind ? (
                      <div className="flex flex-wrap gap-2 items-end">
                        <label className="text-xs font-semibold flex-1">{t('Reason for rejecting')}<input className="border rounded px-2 py-1 w-full text-xs" value={reason} onChange={(e) => setReason(e.target.value)} /></label>
                        <button type="button" onClick={confirmReject} className="px-2 py-1 rounded bg-red-700 text-white text-xs font-semibold cursor-pointer">{t('Confirm reject')}</button>
                        <button type="button" onClick={() => { setRejecting(null); setReason(''); }} className="px-2 py-1 rounded border text-xs cursor-pointer">{t('Cancel')}</button>
                      </div>
                    ) : (
                      <div className="flex gap-2">
                        <button type="button" onClick={() => void run(() => s.approve(d.id), 'Approved.')} aria-label={`${t('Approve')} ${d.subject}`} className="px-2 py-1 rounded bg-teal-700 text-white text-xs font-semibold cursor-pointer">{t('Approve')}</button>
                        <button type="button" onClick={() => setRejecting({ kind: s.kind, id: d.id })} aria-label={`${t('Reject')} ${d.subject}`} className="px-2 py-1 rounded border text-xs font-semibold cursor-pointer">{t('Reject')}</button>
                      </div>
                    )}
                  </li>
                ))}
              </ul>
            )}
        </div>
      ))}
    </section>
  );
};
