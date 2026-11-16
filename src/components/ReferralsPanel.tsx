/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Referrals (flag api.referrals; renders nothing and sends nothing when OFF): request, accept, decline, cancel, complete. Creates carry an
 * Idempotency-Key; every state change carries If-Match = the referral version shown, so a stale screen gets a visible 412 instead of overwriting.
 */
import React, { useState } from 'react';
import { useModuleApi } from '../api/moduleSource';
import { createReferralsApi, type ReferralCreateRequest, type ReferralView } from '../api/clinicalWiringApi';
import { tr } from '../i18n/wiringScreens';
import { Btn, Feedback, Field, Shell, nonEmpty, useAction, type PanelProps, useList } from './wiring/kit.tsx';

const PRIORITIES: NonNullable<ReferralCreateRequest['priority']>[] = ['routine', 'urgent', 'asap', 'stat'];

/** Remounted per patient: the list and the form are patient-scoped, so a new patient must never see or inherit the previous patient's state. */
export const ReferralsPanel: React.FC<PanelProps & { patientId?: string }> = (props) => <ReferralsPanelInner key={props.patientId ?? ''} {...props} />;

const ReferralsPanelInner: React.FC<PanelProps & { patientId?: string }> = ({ language, patientId }) => {
  const api = useModuleApi('referrals', createReferralsApi);
  const list = useList(api, async (x) => await x.list({ patientId: patientId || undefined, limit: 100 }));
  const dir = useList(api, async (x) => await x.listDirectory({ active: true, limit: 200 }));
  const [pid, setPid] = useState(patientId ?? '');
  const [reason, setReason] = useState('');
  const [priority, setPriority] = useState('routine');
  const [directoryId, setDirectoryId] = useState('');
  const [recipient, setRecipient] = useState('');
  const [why, setWhy] = useState('');
  const a = useAction(language);
  if (!api) return null;
  const t = tr(language);

  const create = async () => {
    if (!nonEmpty(pid) || !nonEmpty(reason)) { a.setNotice(null); a.setError(t('Patient ID and reason are required.', 'L’ID du patient et le motif sont obligatoires.')); return; }
    const body: ReferralCreateRequest = { patientId: pid.trim(), intent: 'order', reason: reason.trim(), priority: priority as ReferralCreateRequest['priority'],
      directoryId: nonEmpty(directoryId) ?? null, recipientName: nonEmpty(recipient) ?? null };
    const out = await a.run(t('Referral not saved', 'Orientation non enregistrée'), body, (key) => api.create(body, key), t('Referral requested.', 'Orientation demandée.'));
    if (out) { setReason(''); setRecipient(''); list.reload(); }
  };
  const act = (r: ReferralView, verb: 'accept' | 'decline' | 'cancel' | 'complete', done: string) => async () => {
    const note = nonEmpty(why);
    const out = await a.run(t('Referral not updated', 'Orientation non mise à jour'), { id: r.id, verb, v: r.version, note }, () => api[verb](r.id, r.version, ...(verb === 'accept' ? [] : [note] as [string | undefined])), done);
    if (out) list.reload();
  };

  return (
    <Shell testId="referrals-panel" language={language} title={t('Referrals (server)', 'Orientations (serveur)')}>
      {list.loadError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900">{t('Could not load referrals', 'Impossible de charger les orientations')}: {list.loadError}</div>}
      <table className="w-full text-left">
        <caption className="sr-only">{t('Referrals', 'Orientations')}</caption>
        <thead><tr><th scope="col">{t('Patient', 'Patient')}</th><th scope="col">{t('Reason', 'Motif')}</th><th scope="col">{t('Priority', 'Priorité')}</th><th scope="col">{t('Status', 'Statut')}</th><th scope="col">{t('Actions', 'Actions')}</th></tr></thead>
        <tbody>
          {(list.items ?? []).map((r) => (
            <tr key={r.id}>
              <td>{r.patientId}</td><td>{r.reason}{r.recipientName ? ` → ${r.recipientName}` : ''}</td><td>{r.priority}</td><td>{r.workflowStatus}</td>
              <td className="space-x-1">
                {r.workflowStatus === 'requested' && <>
                  <Btn tone="plain" busy={a.busy} onClick={act(r, 'accept', t('Referral accepted.', 'Orientation acceptée.'))}>{t('Accept', 'Accepter')}<span className="sr-only"> {r.id}</span></Btn>
                  <Btn tone="plain" busy={a.busy} onClick={act(r, 'decline', t('Referral declined.', 'Orientation refusée.'))}>{t('Decline', 'Refuser')}<span className="sr-only"> {r.id}</span></Btn>
                </>}
                {r.workflowStatus === 'accepted' && <Btn tone="plain" busy={a.busy} onClick={act(r, 'complete', t('Referral completed.', 'Orientation terminée.'))}>{t('Complete', 'Terminer')}<span className="sr-only"> {r.id}</span></Btn>}
                {(r.workflowStatus === 'requested' || r.workflowStatus === 'accepted') && <Btn tone="plain" busy={a.busy} onClick={act(r, 'cancel', t('Referral cancelled.', 'Orientation annulée.'))}>{t('Cancel', 'Annuler')}<span className="sr-only"> {r.id}</span></Btn>}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <Field label={t('Note for decline, cancel or complete (optional)', 'Note pour refus, annulation ou clôture (facultatif)')} value={why} onChange={setWhy} />
      <fieldset className="border rounded p-2 grid gap-2 sm:grid-cols-3">
        <legend className="font-medium">{t('Request a referral', 'Demander une orientation')}</legend>
        <Field label={t('Patient ID', 'ID du patient')} value={pid} onChange={setPid} required />
        <Field label={t('Reason', 'Motif')} value={reason} onChange={setReason} required />
        <Field label={t('Priority', 'Priorité')} value={priority} onChange={setPriority} options={PRIORITIES} />
        <Field label={t('Directory entry', 'Annuaire')} value={directoryId} onChange={setDirectoryId} options={(dir.items ?? []).map((d) => d.id)} hint={(dir.items ?? []).map((d) => `${d.id}: ${d.name}`).join(' · ')} />
        <Field label={t('Recipient name (if not in the directory)', 'Nom du destinataire (hors annuaire)')} value={recipient} onChange={setRecipient} />
        <div className="self-end"><Btn onClick={create} busy={a.busy}>{t('Request referral', 'Demander l’orientation')}</Btn></div>
      </fieldset>
      <Feedback error={a.error} notice={a.notice} />
    </Shell>
  );
};
