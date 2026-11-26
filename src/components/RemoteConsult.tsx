/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Telehealth: specialist consult requests and video sessions.
 *  - Consult requests: server remote consults when api.outpatient_clinical is ON (patients from the server picker), else the device copy.
 *  - Video sessions: server only (api.video_consultation): session record, roster, consent before start, single-use join tokens.
 *    The device cannot hold a video call, so in device mode the screen says so and records the request only.
 * Nothing is invented: no specialist roster, no meeting link, no default notes or vitals. The consultant is named by the clinician.
 */
import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { Plus, Video } from 'lucide-react';
import type { Language, RemoteConsultRequest } from '../types/index.ts';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createRemoteConsultApi, toUiRemoteConsult } from '../api/remoteConsultApi';
import { useTelehealthApi, listOf, type TelehealthApi, type VideoSession, type VideoParticipant, type VideoParticipantRequest, type VideoConsent, type VideoJoinToken } from '../api/telehealthApi';
import { useStaffDirectory, staffNames } from '../api/schedulingApi';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useAuth } from '../context/AuthContext.tsx';
import { ClinicalPatientPicker, type PickedPatient } from './ClinicalPatientPicker.tsx';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls, type BadgeTone } from './ui/index.tsx';
import { Page, Panel, StatGrid, StatTile, Toolbar } from './ui/page.tsx';
import { Dialog, DialogActions } from './ui/dialog.tsx';

interface RemoteConsultProps {
  language: Language;
  onDataMutated?: () => void;
}

const FR: Record<string, string> = {
  'Telehealth': 'Télésanté',
  'Specialist consult requests and video sessions.': 'Demandes d’avis spécialisé et séances vidéo.',
  'Request specialist consult': 'Demander un avis spécialisé',
  'Video calls need the server. On this device the request is recorded only: hold the call by phone or another channel.':
    "Les appels vidéo nécessitent le serveur. Sur cet appareil, la demande est seulement enregistrée : faites l'appel par téléphone ou un autre moyen.",
  'Video sessions are not enabled for your clinic. Consult requests still work.': 'Les séances vidéo ne sont pas activées pour votre clinique. Les demandes d’avis fonctionnent.',
  'Could not load consult requests from the server': 'Impossible de charger les demandes depuis le serveur',
  'Awaiting specialist': 'En attente du spécialiste', 'In progress': 'En cours', 'Completed': 'Terminées', 'Emergencies open': 'Urgences ouvertes',
  'Consult requests': 'Demandes d’avis', 'Search': 'Rechercher', 'Patient, reason or consultant': 'Patient, motif ou consultant',
  'Status': 'Statut', 'All': 'Tous', 'queued': 'en attente', 'active': 'en cours', 'completed': 'terminée', 'canceled': 'annulée',
  'routine': 'routine', 'urgent': 'urgent', 'emergency': 'urgence', 'video': 'vidéo', 'audio': 'audio',
  'Patient': 'Patient', 'Consultant': 'Consultant', 'Priority': 'Priorité', 'Type': 'Type', 'Requested': 'Demandé', 'Actions': 'Actions',
  'No consult requests yet.': 'Aucune demande pour le moment.', 'No request matches these filters.': 'Aucune demande ne correspond à ces filtres.',
  'Start': 'Démarrer', 'Complete': 'Terminer', 'Cancel request': 'Annuler la demande', 'Open video session': 'Ouvrir une séance vidéo', 'Notes': 'Notes',
  'Not named': 'Non désigné', 'Reason': 'Motif', 'Consultation type': 'Type de consultation', 'Send request': 'Envoyer la demande', 'Cancel': 'Annuler', 'Close': 'Fermer',
  'Choose a patient': 'Choisir un patient', 'Patient and reason are required.': 'Le patient et le motif sont requis.',
  'e.g. 28 weeks gestational, BP 150/100, headache: advice on management': 'ex. 28 semaines de grossesse, TA 150/100, céphalées : avis sur la prise en charge',
  'Name of the specialist (optional)': 'Nom du spécialiste (facultatif)',
  'Remote consult not created': 'Demande non créée', 'Remote consult not updated': 'Demande non mise à jour',
  'Request sent.': 'Demande envoyée.', 'Consult started.': 'Avis démarré.', 'Consult completed.': 'Avis terminé.', 'Request canceled.': 'Demande annulée.',
  'Complete consult': 'Terminer l’avis', 'Specialist advice and plan': 'Avis du spécialiste et conduite à tenir', 'Duration (minutes, optional)': 'Durée (minutes, facultatif)',
  'Write the specialist advice before completing.': 'Saisissez l’avis du spécialiste avant de terminer.',
  'Cancel this request?': 'Annuler cette demande ?', 'Yes, cancel': 'Oui, annuler', 'Keep': 'Garder', 'Canceled by clinician.': 'Annulée par le clinicien.',
  'Video sessions': 'Séances vidéo', 'No video sessions yet.': 'Aucune séance vidéo pour le moment.',
  'This screen manages the session, consent and single-use join tokens. Video is not built into this screen yet: give the token to the participant’s video client.':
    'Cet écran gère la séance, le consentement et les jetons d’accès à usage unique. La vidéo n’est pas encore intégrée : remettez le jeton au client vidéo du participant.',
  'Scheduled': 'Prévue', 'SCHEDULED': 'prévue', 'ACTIVE': 'en cours', 'ENDED': 'terminée', 'CANCELLED': 'annulée',
  'Session': 'Séance', 'Details': 'Détails', 'Video session opened.': 'Séance vidéo ouverte.', 'Video session not opened': 'Séance vidéo non ouverte',
  'Participants': 'Participants', 'No participants yet.': 'Aucun participant.', 'Add participant': 'Ajouter un participant', 'Role': 'Rôle', 'Display name': 'Nom affiché',
  'CLINICIAN': 'clinicien', 'PATIENT': 'patient', 'INTERPRETER': 'interprète', 'OBSERVER': 'observateur', 'Joined': 'Connecté', 'Not joined': 'Non connecté',
  'Issue join token': 'Émettre un jeton d’accès', 'Join token (shown once, expires': 'Jeton d’accès (affiché une seule fois, expire',
  'Consent': 'Consentement', 'No consent recorded.': 'Aucun consentement enregistré.', 'Record consent': 'Enregistrer le consentement',
  'The patient consents to video': 'Le patient consent à la vidéo', 'Given by': 'Donné par', 'Relationship': 'Lien',
  'self': 'lui-même', 'parent': 'parent', 'guardian': 'tuteur', 'representative': 'représentant', 'Consent wording version': 'Version du texte de consentement',
  'Consent to video must be ticked, with who gave it and the wording version.': 'Le consentement à la vidéo doit être coché, avec qui l’a donné et la version du texte.',
  'Start session': 'Démarrer la séance', 'End session': 'Terminer la séance', 'Cancel session': 'Annuler la séance',
  'Role and display name are required.': 'Le rôle et le nom affiché sont requis.', 'Action failed': 'Échec de l’action', 'Loading…': 'Chargement…',
  'Saved.': 'Enregistré.', 'Dismiss': 'Fermer', 'The staff list could not be loaded': "La liste du personnel n'a pas pu être chargée",
  'Search by name or clinic number': 'Rechercher par nom ou numéro de dossier', 'Search patients': 'Rechercher des patients', 'Patient ID': 'ID patient',
  'Use this patient': 'Utiliser ce patient', 'Clear patient': 'Effacer le patient', 'No patient found.': 'Aucun patient trouvé.', 'Search results': 'Résultats',
  'Patient search is not enabled for your clinic: type the patient ID.': "La recherche de patients n'est pas activée pour votre clinique : saisissez l'ID du patient.",
  'Facility': 'Établissement',
};

const PRIORITY_TONE: Record<string, BadgeTone> = { routine: 'neutral', urgent: 'warn', emergency: 'danger' };
const STATUS_TONE: Record<string, BadgeTone> = { queued: 'warn', active: 'info', completed: 'ok', canceled: 'neutral', SCHEDULED: 'warn', ACTIVE: 'info', ENDED: 'ok', CANCELLED: 'neutral' };

export const RemoteConsult: React.FC<RemoteConsultProps> = ({ language, onDataMutated }) => {
  const fr = language === 'fr';
  const t = useCallback((s: string) => (fr ? FR[s] ?? s : s), [fr]);
  let auth: ReturnType<typeof useAuth> | null = null;
  try { auth = useAuth(); } catch { auth = null; }
  const signedInName = auth?.currentUser?.fullName ?? '';

  // Consult requests: server (api.outpatient_clinical) or the device copy.
  const rcApi = useModuleApi('outpatient_clinical', createRemoteConsultApi);
  const remote = useApiRead(rcApi, async (a) => (await a.listRemoteConsults({ limit: 200 })).items.map(toUiRemoteConsult));
  const [offlineRequests, setOfflineRequests] = useState<RemoteConsultRequest[]>(() => offlineDb.getRemoteConsults());
  // Server mode never shows the device copy: a failed read shows the error and an empty list.
  const requests = rcApi ? remote.items ?? [] : offlineRequests;
  const tele = useTelehealthApi();
  const staffDir = useStaffDirectory();
  const consultantOptions = staffNames(null, staffDir);

  const rcWrite = useIdempotentWrite();
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const refresh = () => { if (rcApi) remote.reload(); else setOfflineRequests(offlineDb.getRemoteConsults()); onDataMutated?.(); };

  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<'all' | RemoteConsultRequest['status']>('all');
  const stats = useMemo(() => ({
    queued: requests.filter((r) => r.status === 'queued').length,
    active: requests.filter((r) => r.status === 'active').length,
    completed: requests.filter((r) => r.status === 'completed').length,
    emergencies: requests.filter((r) => (r.status === 'queued' || r.status === 'active') && r.priority === 'emergency').length,
  }), [requests]);
  const q = search.trim().toLowerCase();
  const shown = requests.filter((r) => (statusFilter === 'all' || r.status === statusFilter)
    && (!q || [r.patientName, r.reason, r.clinicNumber, r.consultantName].some((v) => (v ? v.toLowerCase().includes(q) : false))));

  // ---- new request ----
  const devicePatients = useMemo(() => (rcApi ? [] : offlineDb.getPatients()), [rcApi]);
  const [newOpen, setNewOpen] = useState(false);
  const [picked, setPicked] = useState<PickedPatient | null>(null);
  const [devicePatientId, setDevicePatientId] = useState('');
  const [form, setForm] = useState({ consultantName: '', priority: 'urgent' as RemoteConsultRequest['priority'], consultationType: 'video' as 'video' | 'audio', reason: '' });
  const [formError, setFormError] = useState<string | null>(null);
  const openNew = () => { setFormError(null); setPicked(null); setDevicePatientId(''); setForm({ consultantName: '', priority: 'urgent', consultationType: 'video', reason: '' }); setNewOpen(true); };

  const submitNew = async (e: React.FormEvent) => {
    e.preventDefault();
    setFormError(null);
    const reason = form.reason.trim();
    const consultantName = form.consultantName.trim();
    if (rcApi) {
      if (!picked || !reason) { setFormError(t('Patient and reason are required.')); return; }
      // Server mode: the requesting clinician is the authenticated actor (server side); no meeting link is invented.
      const input = { patientId: picked.id, priority: form.priority, consultationType: form.consultationType, reason, ...(consultantName ? { consultantName } : {}) };
      try { await rcWrite(input, (key) => rcApi.createRemoteConsult(input, key)); }
      catch (err) { setFormError(`${t('Remote consult not created')}: ${problemMessage(err)}`); return; }
    } else {
      const pat = devicePatients.find((p) => p.id === devicePatientId);
      if (!pat || !reason) { setFormError(t('Patient and reason are required.')); return; }
      offlineDb.createRemoteConsultRequest({
        patientId: pat.id, patientName: pat.fullName, clinicNumber: pat.clinicNumber, requestingClinician: signedInName,
        priority: form.priority, consultationType: form.consultationType, reason, ...(consultantName ? { consultantName } : {}),
      });
    }
    setNewOpen(false);
    refresh();
    setNotice(t('Request sent.'));
  };

  // ---- status changes ----
  const [completing, setCompleting] = useState<{ req: RemoteConsultRequest; notes: string; minutes: string } | null>(null);
  const [confirmCancel, setConfirmCancel] = useState<string | null>(null);
  const changeStatus = async (req: RemoteConsultRequest, status: 'active' | 'completed' | 'canceled', notes?: string, minutes?: number) => {
    setError(null);
    if (rcApi) {
      try { await rcApi.updateRemoteConsultStatus(req.id, { status, notes: notes ?? null, durationMinutes: minutes ?? null }); }
      catch (err) { setError(`${t('Remote consult not updated')}: ${problemMessage(err)}`); return false; }
    } else {
      offlineDb.updateRemoteConsultStatus(req.id, status, notes, minutes);
    }
    refresh();
    setNotice(t(status === 'active' ? 'Consult started.' : status === 'completed' ? 'Consult completed.' : 'Request canceled.'));
    return true;
  };
  const submitComplete = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!completing) return;
    const notes = completing.notes.trim();
    if (!notes) { setError(t('Write the specialist advice before completing.')); return; }
    const mins = /^[1-9]\d*$/.test(completing.minutes.trim()) ? Number(completing.minutes) : undefined;
    if (await changeStatus(completing.req, 'completed', notes, mins)) setCompleting(null);
  };

  // ---- video sessions (server only) ----
  const sessionWrite = useIdempotentWrite();
  const sessions = useApiRead(tele, async (a) => (await a.listSessions({ limit: 100 })).items);
  const openVideo = async (req: RemoteConsultRequest) => {
    if (!tele) return;
    setError(null);
    const input = { patientId: req.patientId, consultRef: req.id, recordingRequested: false };
    try { await sessionWrite(input, (key) => tele.createSession(input, key)); }
    catch (err) { setError(`${t('Video session not opened')}: ${problemMessage(err)}`); return; }
    sessions.reload();
    setNotice(t('Video session opened.'));
  };
  const patientNameOf = (patientId: string) => requests.find((r) => r.patientId === patientId)?.patientName ?? patientId;

  const fmt = (iso?: string | null) => (iso ? new Date(iso).toLocaleString(fr ? 'fr-FR' : 'en-GB', { dateStyle: 'short', timeStyle: 'short' }) : '—');

  return (
    <Page>
      <PageHeader
        title={t('Telehealth')}
        subtitle={t('Specialist consult requests and video sessions.')}
        actions={<Button onClick={openNew}><Plus className="w-4 h-4" aria-hidden="true" />{t('Request specialist consult')}</Button>}
      />

      {!rcApi && (
        <div role="note" className="rounded-xl border border-slate-200 bg-slate-50 px-4 py-3 text-sm text-slate-800">
          {t('Video calls need the server. On this device the request is recorded only: hold the call by phone or another channel.')}
        </div>
      )}
      {rcApi && !tele && (
        <div role="note" className="rounded-xl border border-slate-200 bg-slate-50 px-4 py-3 text-sm text-slate-800">
          {t('Video sessions are not enabled for your clinic. Consult requests still work.')}
        </div>
      )}
      {rcApi && remote.loadError && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900">
          {t('Could not load consult requests from the server')}: {remote.loadError}
        </div>
      )}
      {error && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900 flex items-start justify-between gap-3">
          <span className="min-w-0">{error}</span>
          <Button size="sm" tone="ghost" onClick={() => setError(null)}>{t('Dismiss')}</Button>
        </div>
      )}
      {notice && (
        <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-900 flex items-start justify-between gap-3">
          <span className="min-w-0">{notice}</span>
          <Button size="sm" tone="ghost" onClick={() => setNotice(null)}>{t('Dismiss')}</Button>
        </div>
      )}

      <StatGrid className="xl:grid-cols-4">
        <StatTile label={t('Awaiting specialist')} value={stats.queued} tone={stats.queued > 0 ? 'warn' : 'neutral'} />
        <StatTile label={t('In progress')} value={stats.active} />
        <StatTile label={t('Completed')} value={stats.completed} />
        <StatTile label={t('Emergencies open')} value={stats.emergencies} tone={stats.emergencies > 0 ? 'danger' : 'neutral'} />
      </StatGrid>

      <Panel title={t('Consult requests')}>
        <Toolbar>
          <input aria-label={t('Search')} placeholder={t('Patient, reason or consultant')} value={search} onChange={(e) => setSearch(e.target.value)} className={`${controlCls} max-w-sm`} />
          <select aria-label={t('Status')} value={statusFilter} onChange={(e) => setStatusFilter(e.target.value as typeof statusFilter)} className={`${controlCls} max-w-[12rem]`}>
            <option value="all">{t('All')}</option>
            {(['queued', 'active', 'completed', 'canceled'] as const).map((s) => <option key={s} value={s}>{t(s)}</option>)}
          </select>
        </Toolbar>
        {rcApi && remote.loading ? <p role="status" className="text-sm text-slate-600">{t('Loading…')}</p> : shown.length === 0 ? (
          <EmptyState title={requests.length === 0 ? t('No consult requests yet.') : t('No request matches these filters.')} />
        ) : (
          <Table label={t('Consult requests')}>
            <thead><tr>
              <th>{t('Patient')}</th><th>{t('Consultant')}</th><th>{t('Priority')}</th><th>{t('Type')}</th><th>{t('Status')}</th><th>{t('Requested')}</th><th><span className="sr-only">{t('Actions')}</span></th>
            </tr></thead>
            <tbody>
              {shown.map((r) => (
                <tr key={r.id} className="align-top" data-testid="consult-row">
                  <td className="min-w-40"><div className="font-medium text-slate-900">{r.patientName}</div><div className="text-xs text-slate-600">{r.reason}</div></td>
                  <td>{r.consultantName || <span className="text-slate-500">{t('Not named')}</span>}</td>
                  <td><Badge tone={PRIORITY_TONE[r.priority] ?? 'neutral'}>{t(r.priority)}</Badge></td>
                  <td>{t(r.consultationType ?? 'video')}</td>
                  <td><Badge tone={STATUS_TONE[r.status] ?? 'neutral'}>{t(r.status)}</Badge></td>
                  <td className="whitespace-nowrap tabular-nums">{fmt(r.requestedAt)}</td>
                  <td>
                    <div className="flex flex-wrap justify-end gap-2">
                      {r.status === 'queued' && <Button size="sm" tone="plain" onClick={() => void changeStatus(r, 'active')}>{t('Start')}</Button>}
                      {r.status === 'active' && <Button size="sm" tone="plain" onClick={() => setCompleting({ req: r, notes: r.consultationNotes ?? '', minutes: '' })}>{t('Complete')}</Button>}
                      {tele && (r.status === 'queued' || r.status === 'active') && r.consultationType !== 'audio' && (
                        <Button size="sm" tone="plain" onClick={() => void openVideo(r)}><Video className="w-4 h-4" aria-hidden="true" />{t('Open video session')}</Button>
                      )}
                      {(r.status === 'queued' || r.status === 'active') && (confirmCancel === r.id ? (
                        <span className="flex flex-wrap items-center gap-2 text-sm">{t('Cancel this request?')}
                          <Button size="sm" tone="danger" onClick={() => void changeStatus(r, 'canceled', t('Canceled by clinician.')).then((ok) => ok && setConfirmCancel(null))}>{t('Yes, cancel')}</Button>
                          <Button size="sm" tone="ghost" onClick={() => setConfirmCancel(null)}>{t('Keep')}</Button>
                        </span>
                      ) : <Button size="sm" tone="ghost" onClick={() => setConfirmCancel(r.id)}>{t('Cancel request')}</Button>)}
                    </div>
                    {r.status === 'completed' && r.consultationNotes && <p className="mt-1 text-xs text-slate-600 max-w-xs">{t('Notes')}: {r.consultationNotes}</p>}
                  </td>
                </tr>
              ))}
            </tbody>
          </Table>
        )}
      </Panel>

      {tele && (
        <Panel title={t('Video sessions')}>
          <p className="text-sm text-slate-600 mb-3">{t('This screen manages the session, consent and single-use join tokens. Video is not built into this screen yet: give the token to the participant’s video client.')}</p>
          {sessions.loadError && <div role="alert" className="mb-3 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900">{sessions.loadError}</div>}
          {sessions.loading ? <p role="status" className="text-sm text-slate-600">{t('Loading…')}</p> : (sessions.items ?? []).length === 0 ? (
            <EmptyState title={t('No video sessions yet.')} />
          ) : (
            <ul className="space-y-3">
              {(sessions.items ?? []).map((s) => (
                <SessionCard key={s.id} api={tele} session={s} patientName={patientNameOf(s.patientId)} signedInName={signedInName} t={t} fmt={fmt} onChanged={sessions.reload} />
              ))}
            </ul>
          )}
        </Panel>
      )}

      {newOpen && (
        <Dialog title={t('Request specialist consult')} onClose={() => setNewOpen(false)} closeLabel={t('Close')} size="md">
          {rcApi && <ClinicalPatientPicker idPrefix="rc-patient" label={t('Patient')} value={picked} onChange={setPicked} t={t} />}
          <form onSubmit={submitNew} className="space-y-4 mt-3" aria-label={t('Request specialist consult')}>
            {formError && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900">{formError}</div>}
            {!rcApi && (
              <FormField label={t('Patient')} required>{(p) => (
                <select {...p} value={devicePatientId} onChange={(e) => setDevicePatientId(e.target.value)} className={controlCls}>
                  <option value="">{t('Choose a patient')}</option>
                  {devicePatients.map((pt) => <option key={pt.id} value={pt.id}>{pt.fullName} ({pt.clinicNumber})</option>)}
                </select>
              )}</FormField>
            )}
            <FormField label={t('Consultant')} hint={staffDir.loadError ? `${t('The staff list could not be loaded')}: ${staffDir.loadError}` : undefined}>{(p) => (
              <>
                <input {...p} list="rc-consultants" value={form.consultantName} placeholder={t('Name of the specialist (optional)')} onChange={(e) => setForm({ ...form, consultantName: e.target.value })} className={controlCls} />
                <datalist id="rc-consultants">{consultantOptions.map((n) => <option key={n} value={n} />)}</datalist>
              </>
            )}</FormField>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <FormField label={t('Priority')}>{(p) => (
                <select {...p} value={form.priority} onChange={(e) => setForm({ ...form, priority: e.target.value as RemoteConsultRequest['priority'] })} className={controlCls}>
                  {(['routine', 'urgent', 'emergency'] as const).map((v) => <option key={v} value={v}>{t(v)}</option>)}
                </select>
              )}</FormField>
              <FormField label={t('Consultation type')}>{(p) => (
                <select {...p} value={form.consultationType} onChange={(e) => setForm({ ...form, consultationType: e.target.value as 'video' | 'audio' })} className={controlCls}>
                  <option value="video">{t('video')}</option><option value="audio">{t('audio')}</option>
                </select>
              )}</FormField>
            </div>
            <FormField label={t('Reason')} required>{(p) => (
              <textarea {...p} rows={3} value={form.reason} placeholder={t('e.g. 28 weeks gestational, BP 150/100, headache: advice on management')} onChange={(e) => setForm({ ...form, reason: e.target.value })} className={controlCls} />
            )}</FormField>
            <DialogActions>
              <Button tone="plain" onClick={() => setNewOpen(false)}>{t('Cancel')}</Button>
              <Button type="submit">{t('Send request')}</Button>
            </DialogActions>
          </form>
        </Dialog>
      )}

      {completing && (
        <Dialog title={t('Complete consult')} subtitle={completing.req.patientName} onClose={() => setCompleting(null)} closeLabel={t('Close')} size="md">
          <form onSubmit={submitComplete} className="space-y-4">
            <FormField label={t('Specialist advice and plan')} required>{(p) => (
              <textarea {...p} rows={5} value={completing.notes} onChange={(e) => setCompleting({ ...completing, notes: e.target.value })} className={controlCls} />
            )}</FormField>
            <FormField label={t('Duration (minutes, optional)')}>{(p) => (
              <input {...p} inputMode="numeric" value={completing.minutes} onChange={(e) => setCompleting({ ...completing, minutes: e.target.value })} className={`${controlCls} max-w-[10rem]`} />
            )}</FormField>
            <DialogActions>
              <Button tone="plain" onClick={() => setCompleting(null)}>{t('Cancel')}</Button>
              <Button type="submit">{t('Complete')}</Button>
            </DialogActions>
          </form>
        </Dialog>
      )}
    </Page>
  );
};

type T = (s: string) => string;

/** One server video session: roster, consent, join tokens and the start / end / cancel transitions (If-Match = version). */
function SessionCard({ api, session, patientName, signedInName, t, fmt, onChanged }: {
  api: TelehealthApi; session: VideoSession; patientName: string; signedInName: string; t: T; fmt: (iso?: string | null) => string; onChanged: () => void;
}) {
  const [open, setOpen] = useState(false);
  const [participants, setParticipants] = useState<VideoParticipant[] | null>(null);
  const [consents, setConsents] = useState<VideoConsent[] | null>(null);
  const [err, setErr] = useState<string | null>(null);
  const [token, setToken] = useState<(VideoJoinToken & { name: string }) | null>(null);
  const [pForm, setPForm] = useState({ role: 'CLINICIAN' as VideoParticipantRequest['role'], displayName: signedInName });
  const [cForm, setCForm] = useState({ consentToVideo: false, givenBy: '', relationship: 'self', statementVersion: '' });
  const write = useIdempotentWrite();
  const load = useCallback(async () => {
    try {
      const [p, c] = await Promise.all([api.listParticipants(session.id), api.listConsents(session.id)]);
      setParticipants(listOf(p)); setConsents(listOf(c)); setErr(null);
    } catch (e) { setErr(problemMessage(e)); }
  }, [api, session.id]);
  useEffect(() => { if (open) void load(); }, [open, load]);
  const run = async (fn: () => Promise<unknown>, reloadList = false) => {
    setErr(null);
    try { await fn(); await load(); if (reloadList) onChanged(); } catch (e) { setErr(`${t('Action failed')}: ${problemMessage(e)}`); }
  };
  const addParticipant = (e: React.FormEvent) => {
    e.preventDefault();
    const displayName = pForm.displayName.trim();
    if (!displayName) { setErr(t('Role and display name are required.')); return; }
    const input = { role: pForm.role, displayName };
    void run(() => write(input, (key) => api.addParticipant(session.id, input, key)));
  };
  const recordConsent = (e: React.FormEvent) => {
    e.preventDefault();
    if (!cForm.consentToVideo || !cForm.givenBy.trim() || !cForm.statementVersion.trim()) { setErr(t('Consent to video must be ticked, with who gave it and the wording version.')); return; }
    const input = { consentToVideo: true, consentToRecording: false, givenBy: cForm.givenBy.trim(), relationship: cForm.relationship, statementVersion: cForm.statementVersion.trim() };
    void run(() => write(input, (key) => api.captureConsent(session.id, input, key)));
  };
  const issue = (p: VideoParticipant) => void run(async () => { const tk = await api.issueJoinToken(session.id, p.id); setToken({ ...tk, name: p.displayName }); });
  const editable = session.status === 'SCHEDULED' || session.status === 'ACTIVE';

  return (
    <li className="border border-slate-200 rounded-xl p-3 bg-white" data-testid="video-session">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="min-w-0">
          <div className="font-medium text-slate-900">{t('Session')} · {patientName}</div>
          <div className="text-xs text-slate-600">{t('Scheduled')}: {fmt(session.scheduledFor ?? session.createdAt)}</div>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Badge tone={STATUS_TONE[session.status] ?? 'neutral'}>{t(session.status)}</Badge>
          {session.status === 'SCHEDULED' && <Button size="sm" tone="plain" onClick={() => void run(() => api.startSession(session.id, session.version), true)}>{t('Start session')}</Button>}
          {session.status === 'ACTIVE' && <Button size="sm" tone="plain" onClick={() => void run(() => api.endSession(session.id, session.version), true)}>{t('End session')}</Button>}
          {session.status === 'SCHEDULED' && <Button size="sm" tone="ghost" onClick={() => void run(() => api.cancelSession(session.id, session.version), true)}>{t('Cancel session')}</Button>}
          <Button size="sm" tone="ghost" aria-expanded={open} onClick={() => setOpen(!open)}>{open ? t('Close') : t('Details')}</Button>
        </div>
      </div>
      {err && <div role="alert" className="mt-2 rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-900">{err}</div>}
      {token && (
        <div role="status" className="mt-2 rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-900 break-all">
          {token.name} · {t('Join token (shown once, expires')} {fmt(token.expiresAt)}): <code className="font-mono">{token.token}</code>
          <Button size="sm" tone="ghost" className="ml-2" onClick={() => setToken(null)}>{t('Dismiss')}</Button>
        </div>
      )}
      {open && (
        <div className="mt-3 grid gap-4 lg:grid-cols-2">
          <section aria-label={t('Participants')} className="space-y-2">
            <h3 className="text-sm font-semibold">{t('Participants')}</h3>
            {participants === null ? <p className="text-sm text-slate-600">{t('Loading…')}</p> : participants.length === 0 ? <p className="text-sm text-slate-600">{t('No participants yet.')}</p> : (
              <ul className="divide-y divide-slate-100 text-sm">
                {participants.map((p) => (
                  <li key={p.id} className="py-1.5 flex flex-wrap items-center justify-between gap-2">
                    <span>{p.displayName} · {t(p.role)} · {p.joined ? t('Joined') : t('Not joined')}</span>
                    {session.status === 'ACTIVE' && <Button size="sm" tone="plain" onClick={() => issue(p)}>{t('Issue join token')}</Button>}
                  </li>
                ))}
              </ul>
            )}
            {editable && (
              <form onSubmit={addParticipant} className="flex flex-wrap items-end gap-2" aria-label={t('Add participant')}>
                <FormField label={t('Role')}>{(p) => (
                  <select {...p} value={pForm.role} onChange={(e) => setPForm({ ...pForm, role: e.target.value as VideoParticipantRequest['role'] })} className={controlCls}>
                    {(['CLINICIAN', 'PATIENT', 'INTERPRETER', 'OBSERVER'] as const).map((r) => <option key={r} value={r}>{t(r)}</option>)}
                  </select>
                )}</FormField>
                <FormField label={t('Display name')}>{(p) => <input {...p} value={pForm.displayName} onChange={(e) => setPForm({ ...pForm, displayName: e.target.value })} className={controlCls} />}</FormField>
                <Button type="submit" size="sm">{t('Add participant')}</Button>
              </form>
            )}
          </section>
          <section aria-label={t('Consent')} className="space-y-2">
            <h3 className="text-sm font-semibold">{t('Consent')}</h3>
            {consents === null ? <p className="text-sm text-slate-600">{t('Loading…')}</p> : consents.length === 0 ? <p className="text-sm text-slate-600">{t('No consent recorded.')}</p> : (
              <ul className="text-sm">{consents.map((c) => <li key={c.id}>{c.givenBy}{c.relationship ? ` (${t(c.relationship)})` : ''} · {fmt(c.capturedAt)}</li>)}</ul>
            )}
            {session.status === 'SCHEDULED' && (
              <form onSubmit={recordConsent} className="space-y-2" aria-label={t('Record consent')}>
                <label className="flex items-center gap-2 text-sm"><input type="checkbox" className="w-4 h-4" checked={cForm.consentToVideo} onChange={(e) => setCForm({ ...cForm, consentToVideo: e.target.checked })} />{t('The patient consents to video')}</label>
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
                  <FormField label={t('Given by')}>{(p) => <input {...p} value={cForm.givenBy} onChange={(e) => setCForm({ ...cForm, givenBy: e.target.value })} className={controlCls} />}</FormField>
                  <FormField label={t('Relationship')}>{(p) => (
                    <select {...p} value={cForm.relationship} onChange={(e) => setCForm({ ...cForm, relationship: e.target.value })} className={controlCls}>
                      {['self', 'parent', 'guardian', 'representative'].map((r) => <option key={r} value={r}>{t(r)}</option>)}
                    </select>
                  )}</FormField>
                  <FormField label={t('Consent wording version')}>{(p) => <input {...p} value={cForm.statementVersion} onChange={(e) => setCForm({ ...cForm, statementVersion: e.target.value })} className={controlCls} />}</FormField>
                </div>
                <Button type="submit" size="sm">{t('Record consent')}</Button>
              </form>
            )}
          </section>
        </div>
      )}
    </li>
  );
}
