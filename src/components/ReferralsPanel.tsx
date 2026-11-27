/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Referrals (flag api.referrals; renders nothing and sends nothing when OFF): request, accept, decline, cancel, complete. Creates carry an
 * Idempotency-Key; every state change carries If-Match = the referral version shown, so a stale screen gets a visible 412 instead of overwriting.
 * Also: the incoming worklist (referrals targeted at my facilities) and the counter-referral reply (receiving side, after accept; the server enforces who may reply).
 */
import React, { useEffect, useState } from 'react';
import { useModuleApi } from '../api/moduleSource';
import { createPatientAccessApi } from '../api/patientAccessApi';
import { ClinicalPatientPicker, type PickedPatient } from './ClinicalPatientPicker.tsx';
import { controlCls } from './ui/index.tsx';
import { createReferralsApi, type CounterReferralRequest, type ReferralCreateRequest, type ReferralView } from '../api/clinicalWiringApi';
import { tr } from '../i18n/wiringScreens';
import { Btn, Feedback, Field, Shell, nonEmpty, useAction, type PanelProps, useList } from './wiring/kit.tsx';

const NOTE_TYPES: CounterReferralRequest['noteType'][] = ['consultation_findings', 'treatment_plan', 'follow_up_instructions', 'discharge_summary'];
const PRIORITIES: NonNullable<ReferralCreateRequest['priority']>[] = ['routine', 'urgent', 'asap', 'stat'];

/** Patient names for the rows (the referral carries only the id): read from the server registry when api.patient_access is ON. */
function usePatientNames(ids: readonly string[], known: Record<string, string>): (id: string) => string {
  const api = useModuleApi('patient_access', createPatientAccessApi);
  const [names, setNames] = useState<Record<string, string>>({});
  const key = Array.from(new Set(ids)).sort().join('|');
  useEffect(() => {
    if (!api || !key) return;
    let live = true;
    for (const id of key.split('|').slice(0, 50)) {
      if (known[id] || names[id]) continue;
      api.getPatient(id).then((p) => { if (live && p?.fullName) setNames((m) => ({ ...m, [id]: p.fullName })); }, () => undefined);
    }
    return () => { live = false; };
  }, [api, key]); // eslint-disable-line react-hooks/exhaustive-deps
  return (id) => known[id] ?? names[id] ?? id;
}

const PICKER_FR: Record<string, string> = {
  'Search by name or clinic number': 'Rechercher par nom ou numéro de dossier', 'Search patients': 'Rechercher des patients', 'Patient ID': 'ID patient',
  'Use this patient': 'Utiliser ce patient', 'Clear patient': 'Effacer le patient', 'No patient found.': 'Aucun patient trouvé.', 'Search results': 'Résultats',
  'Patient search is not enabled for your clinic: type the patient ID.': "La recherche de patients n'est pas activée pour votre clinique : saisissez l'ID du patient.", 'Facility': 'Établissement',
};

/** Remounted per patient: the list and the form are patient-scoped, so a new patient must never see or inherit the previous patient's state. */
export const ReferralsPanel: React.FC<PanelProps & { patientId?: string }> = (props) => <ReferralsPanelInner key={props.patientId ?? ''} {...props} />;

const ReferralsPanelInner: React.FC<PanelProps & { patientId?: string }> = ({ language, patientId }) => {
  const api = useModuleApi('referrals', createReferralsApi);
  const list = useList(api, async (x) => await x.list({ patientId: patientId || undefined, limit: 100 }));
  const dir = useList(api, async (x) => await x.listDirectory({ active: true, limit: 200 }));
  const work = useList(api, async (x) => (await x.worklist({ workflowStatus: 'requested', limit: 50 }))?.items);
  const [noteType, setNoteType] = useState<string>('consultation_findings');
  // The consultation passes its patient; otherwise the doctor picks one (server registry search, or the typed ID when search is off).
  const [picked, setPicked] = useState<PickedPatient | null>(patientId ? { id: patientId } : null);
  const pid = picked?.id ?? '';
  const [reason, setReason] = useState('');
  const [priority, setPriority] = useState('routine');
  const [directoryId, setDirectoryId] = useState('');
  const [recipient, setRecipient] = useState('');
  const [why, setWhy] = useState('');
  const a = useAction(language);
  const nameOf = usePatientNames([...(list.items ?? []).map((r) => r.patientId), ...(work.items ?? []).map((r) => r.patientId)],
    picked?.fullName ? { [picked.id]: picked.fullName } : {});
  if (!api) return null;
  const t = tr(language);

  const create = async () => {
    if (!nonEmpty(pid) || !nonEmpty(reason)) { a.setNotice(null); a.setError(t('Patient and reason are required.', 'Le patient et le motif sont obligatoires.')); return; }
    const body: ReferralCreateRequest = { patientId: pid.trim(), intent: 'order', reason: reason.trim(), priority: priority as ReferralCreateRequest['priority'],
      directoryId: nonEmpty(directoryId) ?? null, recipientName: nonEmpty(recipient) ?? null };
    const out = await a.run(t('Referral not saved', 'Orientation non enregistrée'), body, (key) => api.create(body, key), t('Referral requested.', 'Orientation demandée.'));
    if (out) { setReason(''); setRecipient(''); list.reload(); }
  };
  const act = (r: ReferralView, verb: 'accept' | 'decline' | 'cancel' | 'complete', done: string) => async () => {
    const note = nonEmpty(why);
    const out = await a.run(t('Referral not updated', 'Orientation non mise à jour'), { id: r.id, verb, v: r.version, note }, () => api[verb](r.id, r.version, ...(verb === 'accept' ? [] : [note] as [string | undefined])), done);
    if (out) { list.reload(); work.reload(); }
  };
  const reply = (r: ReferralView) => async () => {
    const note = nonEmpty(why);
    if (!note) { a.setNotice(null); a.setError(t('Write the counter-referral in the note field first.', 'Rédigez d’abord la contre-référence dans le champ note.')); return; }
    const body: CounterReferralRequest = { noteType: noteType as CounterReferralRequest['noteType'], body: note };
    const out = await a.run(t('Counter-referral not saved', 'Contre-référence non enregistrée'), { id: r.id, ...body }, (key) => api.addCounterReferral(r.id, body, key), t('Counter-referral sent to the referrer.', 'Contre-référence envoyée au demandeur.'));
    if (out) setWhy('');
  };
  const incoming = work.items ?? [];

  return (
    <Shell testId="referrals-panel" language={language} title={t('Referrals (server)', 'Orientations (serveur)')}>
      {list.loadError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900">{t('Could not load referrals', 'Impossible de charger les orientations')}: {list.loadError}</div>}
      <table className="w-full text-left">
        <caption className="sr-only">{t('Referrals', 'Orientations')}</caption>
        <thead><tr><th scope="col">{t('Patient', 'Patient')}</th><th scope="col">{t('Reason', 'Motif')}</th><th scope="col">{t('Priority', 'Priorité')}</th><th scope="col">{t('Status', 'Statut')}</th><th scope="col">{t('Actions', 'Actions')}</th></tr></thead>
        <tbody>
          {(list.items ?? []).map((r) => (
            <tr key={r.id}>
              <td>{nameOf(r.patientId)}</td><td>{r.reason}{r.recipientName ? ` → ${r.recipientName}` : ''}</td><td>{r.priority}</td><td>{r.workflowStatus}</td>
              <td className="space-x-1">
                {r.workflowStatus === 'requested' && <>
                  <Btn tone="plain" busy={a.busy} onClick={act(r, 'accept', t('Referral accepted.', 'Orientation acceptée.'))}>{t('Accept', 'Accepter')}<span className="sr-only"> {r.id}</span></Btn>
                  <Btn tone="plain" busy={a.busy} onClick={act(r, 'decline', t('Referral declined.', 'Orientation refusée.'))}>{t('Decline', 'Refuser')}<span className="sr-only"> {r.id}</span></Btn>
                </>}
                {r.workflowStatus === 'accepted' && <Btn tone="plain" busy={a.busy} onClick={act(r, 'complete', t('Referral completed.', 'Orientation terminée.'))}>{t('Complete', 'Terminer')}<span className="sr-only"> {r.id}</span></Btn>}
                {(r.workflowStatus === 'accepted' || r.workflowStatus === 'completed') && <Btn tone="plain" busy={a.busy} onClick={reply(r)}>{t('Counter-referral', 'Contre-référence')}<span className="sr-only"> {r.id}</span></Btn>}
                {(r.workflowStatus === 'requested' || r.workflowStatus === 'accepted') && <Btn tone="plain" busy={a.busy} onClick={act(r, 'cancel', t('Referral cancelled.', 'Orientation annulée.'))}>{t('Cancel', 'Annuler')}<span className="sr-only"> {r.id}</span></Btn>}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <Field label={t('Note for decline, cancel, complete or counter-referral', 'Note pour refus, annulation, clôture ou contre-référence')} value={why} onChange={setWhy} />
      <Field label={t('Counter-referral type', 'Type de contre-référence')} value={noteType} onChange={setNoteType} options={NOTE_TYPES} />
      {incoming.length > 0 && (
        <table className="w-full text-left" data-testid="referrals-worklist">
          <caption className="text-left font-medium">{t('Incoming referrals (my facilities)', 'Orientations reçues (mes établissements)')}</caption>
          <thead><tr><th scope="col">{t('Patient', 'Patient')}</th><th scope="col">{t('Service', 'Service')}</th><th scope="col">{t('Priority', 'Priorité')}</th><th scope="col">{t('Actions', 'Actions')}</th></tr></thead>
          <tbody>
            {incoming.map((r) => (
              <tr key={`w-${r.id}`}>
                <td>{nameOf(r.patientId)}</td><td>{r.targetService ?? ''}</td><td>{r.priority}</td>
                <td><Btn tone="plain" busy={a.busy} onClick={act(r, 'accept', t('Referral accepted.', 'Orientation acceptée.'))}>{t('Accept incoming', 'Accepter (reçue)')}<span className="sr-only"> {r.id}</span></Btn></td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      <fieldset className="border rounded p-2 grid gap-2 sm:grid-cols-3">
        <legend className="font-medium">{t('Request a referral', 'Demander une orientation')}</legend>
        {!patientId && (
          <div className="sm:col-span-3">
            <ClinicalPatientPicker idPrefix="ref-patient" label={t('Patient', 'Patient')} value={picked} onChange={setPicked} t={(x) => (language === 'fr' ? PICKER_FR[x] ?? x : x)} />
          </div>
        )}
        <Field label={t('Reason', 'Motif')} value={reason} onChange={setReason} required />
        <Field label={t('Priority', 'Priorité')} value={priority} onChange={setPriority} options={PRIORITIES} />
        <div className="flex flex-col gap-1 min-w-0">
          <label htmlFor="ref-directory" className="text-sm font-medium text-slate-800">{t('Directory entry', 'Annuaire')}</label>
          <select id="ref-directory" value={directoryId} onChange={(e) => setDirectoryId(e.target.value)} className={controlCls}>
            <option value="">{t('None', 'Aucune')}</option>
            {(dir.items ?? []).map((d) => <option key={d.id} value={d.id}>{d.name}{d.specialty ? ` (${d.specialty})` : ''}</option>)}
          </select>
        </div>
        <Field label={t('Recipient name (if not in the directory)', 'Nom du destinataire (hors annuaire)')} value={recipient} onChange={setRecipient} />
        <div className="self-end"><Btn onClick={create} busy={a.busy}>{t('Request referral', 'Demander l’orientation')}</Btn></div>
      </fieldset>
      <Feedback error={a.error} notice={a.notice} />
    </Shell>
  );
};
