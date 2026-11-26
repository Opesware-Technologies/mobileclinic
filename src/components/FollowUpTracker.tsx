/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Follow-up care: patients to contact or see again, as a list and grouped by due date.
 */

import React, { useState } from 'react';
import { Language, FollowUpRecord, FollowUpStatus } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useFollowUpSource } from '../api/outpatientDataSource';
import { collectAll, toProblemInfo } from '../api/apiCommon';
import { useApiRead, useIdempotentWrite, useModuleApi } from '../api/moduleSource';
import { createRemoteConsultApi } from '../api/remoteConsultApi';
import { createEngagementApi } from '../api/engagementApi';
import { useAuth } from '../context/AuthContext.tsx';
import { anyRole } from '../auth/effectiveRoles';
import { todayIso } from '../hooks';
import { Badge, Button, EmptyState, PageHeader, Table, controlCls, type BadgeTone } from './ui/index.tsx';
import { Page, Panel, Segmented, StatGrid, StatTile, Toolbar } from './ui/page.tsx';
import { useDebouncedValue, usePagination, Pagination, SearchInput } from './ui/list.tsx';

interface FollowUpTrackerProps {
  language: Language;
  onDataMutated: () => void;
}

const STATUS_TONE: Record<FollowUpStatus, BadgeTone> = {
  pending: 'warn',
  contacted: 'info',
  resolved: 'ok',
  requires_visit: 'danger',
};

export const FollowUpTracker: React.FC<FollowUpTrackerProps> = ({
  language,
  onDataMutated,
}) => {
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const [activeTab, setActiveTab] = useState<'queue' | 'calendar'>('queue');
  const [statusFilter, setStatusFilter] = useState<'all' | FollowUpStatus>('all');
  const [searchQuery, setSearchQuery] = useState('');
  const debouncedSearch = useDebouncedValue(searchQuery);
  const [newNote, setNewNote] = useState<{ [id: string]: string }>({});
  const [outreachNotice, setOutreachNotice] = useState<string | null>(null);
  const [openId, setOpenId] = useState<string | null>(null);

  const source = useFollowUpSource();
  const consultApi = useModuleApi('outpatient_clinical', createRemoteConsultApi);
  const engagementApi = useModuleApi('patient_engagement', createEngagementApi);
  let auth: ReturnType<typeof useAuth> | null = null;
  try { auth = useAuth(); } catch { auth = null; }
  // The signed-in user only (no demo fallback); roles decide which server actions are offered.
  const signedIn = auth?.currentUser ?? null;
  const roles: readonly string[] = auth?.roles ?? signedIn?.roles ?? (signedIn?.role ? [signedIn.role] : []);
  const [apiWriteError, setApiWriteError] = useState<string | null>(null);
  // Flag OFF (or API read failed): the offline list, exactly as before.
  const followups = source.followUps ?? offlineDb.getFollowUps();

  const statusLabel: Record<FollowUpStatus, string> = {
    pending: tr('To contact', 'À contacter'),
    contacted: tr('Contacted', 'Contacté'),
    resolved: tr('Completed', 'Terminé'),
    requires_visit: tr('Needs a visit', 'Visite nécessaire'),
  };

  const searchQ = debouncedSearch.toLowerCase().trim();
  const filteredFollowUps = followups.filter((f) => {
    if (statusFilter !== 'all' && f.status !== statusFilter) return false;
    if (!searchQ) return true;
    return [f.patientName, f.patientPhone, f.patientId, f.reason, f.assignedStaff, f.dueDate, f.status, f.status.replace('_', ' ')]
      .some((v) => (v ? String(v).toLowerCase().includes(searchQ) : false));
  });
  const queuePg = usePagination(filteredFollowUps, { pageSize: 20, resetKey: `${statusFilter}|${debouncedSearch}` });

  // Key numbers, always from the full list.
  const today = todayIso();
  const open = followups.filter((f) => f.status !== 'resolved');
  const dueTodayCount = open.filter((f) => f.dueDate === today).length;
  const overdueCount = open.filter((f) => f.dueDate < today).length;
  const toContactCount = followups.filter((f) => f.status === 'pending').length;
  const completedCount = followups.filter((f) => f.status === 'resolved').length;
  const isOverdue = (f: FollowUpRecord) => f.status !== 'resolved' && f.dueDate < today;

  const handleStatusChange = async (id: string, status: FollowUpStatus) => {
    const note = newNote[id]?.trim();
    if (source.mode === 'api') {
      setApiWriteError(null);
      try {
        await source.updateStatus(id, status, note || undefined);
        setNewNote({ ...newNote, [id]: '' });
        onDataMutated();
      } catch (err) {
        setApiWriteError(`${tr('Follow-up status was not saved', "Le statut du suivi n'a pas été enregistré")}: ${toProblemInfo(err).message}`);
      }
      return;
    }
    offlineDb.updateFollowUpStatus(id, status, note);
    setNewNote({ ...newNote, [id]: '' });
    onDataMutated();
  };

  // SMS: only through the server notification route (patient_engagement), which QUEUES the message for the clinic's gateway.
  // On the device nothing can be sent, so the action is not offered (no fake "delivered" log).
  const smsAllowed = !!engagementApi && anyRole(roles, ['clinician', 'admin']);
  const smsTemplates = useApiRead(smsAllowed ? engagementApi : null, async (a) =>
    (await collectAll((cursor) => a.listNotificationTemplates({ cursor, limit: 200, active: true })))
      .filter((tp) => tp.isActive && tp.channels.includes('sms')));
  const [smsTemplateId, setSmsTemplateId] = useState('');
  const smsWrite = useIdempotentWrite();
  const handleQueueSmsReminder = async (record: FollowUpRecord) => {
    if (!engagementApi) return;
    setApiWriteError(null);
    if (!smsTemplateId) { setApiWriteError(tr('Choose a message template first.', "Choisissez d'abord un modèle de message.")); return; }
    const facilityName = (signedIn?.facilityName ?? '').trim();
    if (!facilityName) { setApiWriteError(tr('Your account has no facility name, so the message cannot be addressed. Nothing was sent.', "Votre compte n'a pas de nom d'établissement : le message ne peut pas être adressé. Rien n'a été envoyé.")); return; }
    const input = { templateId: smsTemplateId, patientId: record.patientId, channel: 'sms' as const, facilityName };
    try {
      const log = await smsWrite(input, (key) => engagementApi.dispatchNotification(input, key));
      setOutreachNotice(tr(
        `SMS reminder for ${record.patientName} queued (status: ${log.status}). It is sent only when the clinic's messaging gateway delivers it.`,
        `Rappel SMS pour ${record.patientName} mis en file d'attente (statut : ${log.status}). Il n'est envoyé que lorsque la passerelle de messagerie de la clinique le transmet.`,
      ));
    } catch (err) {
      setApiWriteError(`${tr('SMS reminder was not queued', "Le rappel SMS n'a pas été mis en file d'attente")}: ${toProblemInfo(err).message}`);
    }
  };

  // Escalation to a video remote consult: the consultant is named by the clinician (never invented); no meeting link is made up.
  const [escalation, setEscalation] = useState<{ id: string; consultantName: string; meetingUrl: string } | null>(null);
  const escalateWrite = useIdempotentWrite();
  const handleEscalateTeleConsult = async (record: FollowUpRecord) => {
    if (!escalation || escalation.id !== record.id) return;
    const consultantName = escalation.consultantName.trim();
    const meetingUrl = escalation.meetingUrl.trim();
    setApiWriteError(null);
    if (!consultantName) { setApiWriteError(tr('Name the consultant before requesting the consultation.', 'Indiquez le consultant avant de demander la consultation.')); return; }
    if (meetingUrl && !/^https:\/\//i.test(meetingUrl)) { setApiWriteError(tr('The meeting link must start with https://', 'Le lien de réunion doit commencer par https://')); return; }
    if (source.mode === 'api') {
      if (!consultApi) { setApiWriteError(tr('Video consultations are not enabled for your clinic. Nothing was created.', "Les consultations vidéo ne sont pas activées pour votre clinique. Rien n'a été créé.")); return; }
      const input = { consultantName, meetingUrl: meetingUrl || null };
      try {
        await escalateWrite(input, (key) => consultApi.escalateFollowUp(record.id, input, key));
      } catch (err) {
        setApiWriteError(`${tr('Video consultation was not requested', "La consultation vidéo n'a pas été demandée")}: ${toProblemInfo(err).message}`);
        return;
      }
      setEscalation(null);
      source.reload();
      onDataMutated();
      setOutreachNotice(tr(`Video consultation requested for ${record.patientName}.`, `Consultation vidéo demandée pour ${record.patientName}.`));
      return;
    }
    const pat = offlineDb.getPatients().find((p) => p.id === record.patientId);
    offlineDb.createRemoteConsultRequest({
      patientId: record.patientId,
      patientName: record.patientName,
      clinicNumber: pat?.clinicNumber ?? '',
      requestingClinician: signedIn?.fullName || record.assignedStaff || '',
      consultantName,
      priority: record.status === 'requires_visit' ? 'urgent' : 'routine',
      consultationType: 'video',
      reason: `Follow-Up Review (${record.dueDate}): ${record.reason}`,
      ...(meetingUrl ? { meetingUrl } : {}),
    });
    offlineDb.updateFollowUpStatus(
      record.id,
      'contacted',
      `Scheduled remote specialist tele-consultation for ${record.reason}`
    );
    setEscalation(null);
    onDataMutated();
    setOutreachNotice(tr(`Video consultation requested for ${record.patientName}.`, `Consultation vidéo demandée pour ${record.patientName}.`));
  };

  // Calendar groupings by date
  const calendarGroups = followups.reduce<{ [date: string]: FollowUpRecord[] }>((acc, item) => {
    acc[item.dueDate] = acc[item.dueDate] || [];
    acc[item.dueDate].push(item);
    return acc;
  }, {});

  const sortedDates = Object.keys(calendarGroups).sort();
  const calendarPg = usePagination(sortedDates, { pageSize: 10 });

  const filtersActive = statusFilter !== 'all' || searchQuery.trim() !== '';

  return (
    <Page>
      <PageHeader
        title={tr('Follow-up care', 'Suivi des patients')}
        subtitle={tr('Patients to contact or see again.', 'Patients à recontacter ou à revoir.')}
      />

      {apiWriteError && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900 flex items-start justify-between gap-3">
          <span className="min-w-0">{apiWriteError}</span>
          <button type="button" onClick={() => setApiWriteError(null)} className="shrink-0 font-medium underline cursor-pointer">{tr('Dismiss', 'Fermer')}</button>
        </div>
      )}
      {source.mode === 'api' && source.loadError && (
        <div role="alert" className="rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">
          {tr(
            `Could not load follow-ups from the server (${source.loadError}). Showing the copy saved on this device.`,
            `Impossible de charger les suivis depuis le serveur (${source.loadError}). Affichage de la copie enregistrée sur cet appareil.`,
          )}
        </div>
      )}
      {outreachNotice && (
        <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-900 flex items-start justify-between gap-3">
          <span className="min-w-0">{outreachNotice}</span>
          <button type="button" onClick={() => setOutreachNotice(null)} className="shrink-0 font-medium underline cursor-pointer">{tr('Dismiss', 'Fermer')}</button>
        </div>
      )}

      <StatGrid className="xl:grid-cols-4">
        <StatTile label={tr('Due today', "À faire aujourd'hui")} value={dueTodayCount} />
        <StatTile label={tr('Overdue', 'En retard')} value={overdueCount} tone={overdueCount > 0 ? 'danger' : 'neutral'} />
        <StatTile label={tr('To contact', 'À contacter')} value={toContactCount} tone={toContactCount > 0 ? 'warn' : 'neutral'} />
        <StatTile label={tr('Completed', 'Terminés')} value={completedCount} hint={tr(`of ${followups.length} follow-ups`, `sur ${followups.length} suivis`)} />
      </StatGrid>

      <Segmented
        label={tr('View', 'Vue')}
        value={activeTab}
        onChange={setActiveTab}
        options={[
          { value: 'queue', label: tr('List', 'Liste'), count: followups.length },
          { value: 'calendar', label: tr('By date', 'Par date') },
        ]}
      />

      {activeTab === 'queue' ? (
        <Panel>
          <Toolbar>
            <SearchInput
              value={searchQuery}
              onChange={setSearchQuery}
              label={tr('Search follow-ups', 'Rechercher un suivi')}
              placeholder={tr('Name, phone, reason or status', 'Nom, téléphone, motif ou statut')}
            />
            <select
              aria-label={tr('Status', 'Statut')}
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value as 'all' | FollowUpStatus)}
              className="max-w-full border border-slate-300 bg-white text-slate-900"
            >
              <option value="all">{tr(`All statuses (${followups.length})`, `Tous les statuts (${followups.length})`)}</option>
              <option value="pending">{statusLabel.pending}</option>
              <option value="contacted">{statusLabel.contacted}</option>
              <option value="resolved">{statusLabel.resolved}</option>
              <option value="requires_visit">{statusLabel.requires_visit}</option>
            </select>
          </Toolbar>

          {filteredFollowUps.length === 0 ? (
            <EmptyState
              title={filtersActive ? tr('No follow-up matches these filters.', 'Aucun suivi ne correspond à ces filtres.') : tr('No follow-ups yet.', 'Aucun suivi pour le moment.')}
              action={filtersActive ? (
                <Button tone="plain" onClick={() => { setSearchQuery(''); setStatusFilter('all'); }}>{tr('Clear filters', 'Effacer les filtres')}</Button>
              ) : undefined}
            />
          ) : (
            <Table label={tr('Follow-ups', 'Suivis')}>
              <thead>
                <tr>
                  <th>{tr('Patient', 'Patient')}</th>
                  <th>{tr('Due', 'Échéance')}</th>
                  <th>{tr('Reason', 'Motif')}</th>
                  <th>{tr('Status', 'Statut')}</th>
                  <th><span className="sr-only">{tr('Actions', 'Actions')}</span></th>
                </tr>
              </thead>
              <tbody>
                {queuePg.pageItems.map((record) => {
                  const expanded = openId === record.id;
                  return (
                    <React.Fragment key={record.id}>
                      <tr className="align-top">
                        <td className="min-w-40">
                          <div className="font-medium text-slate-900">{record.patientName}</div>
                          <div className="text-xs text-slate-500 tabular-nums">{record.patientPhone}</div>
                        </td>
                        <td className="whitespace-nowrap tabular-nums">
                          <div className="text-slate-800">{record.dueDate}</div>
                          {isOverdue(record) && <Badge tone="danger" className="mt-1">{tr('Overdue', 'En retard')}</Badge>}
                        </td>
                        <td className="min-w-48 text-slate-700">{record.reason}</td>
                        <td><Badge tone={STATUS_TONE[record.status]}>{statusLabel[record.status]}</Badge></td>
                        <td>
                          <div className="flex items-center justify-end gap-2">
                            <Button size="sm" tone="plain" onClick={() => handleStatusChange(record.id, 'resolved')}>{tr('Resolved', 'Résolu')}</Button>
                            <Button size="sm" tone="ghost" aria-expanded={expanded} onClick={() => setOpenId(expanded ? null : record.id)}>
                              {expanded ? tr('Close', 'Fermer') : tr('Details', 'Détails')}
                            </Button>
                          </div>
                        </td>
                      </tr>
                      {expanded && (
                        <tr>
                          <td colSpan={5}>
                            <div className="py-2 space-y-4">
                              <p className="text-sm text-slate-600">
                                {tr('Assigned to', 'Confié à')} {record.assignedStaff || '—'}
                                {record.lastContactedAt && <> · {tr('Last contact', 'Dernier contact')} {new Date(record.lastContactedAt).toLocaleDateString()}</>}
                              </p>
                              {record.contactNotes.length > 0 && (
                                <div>
                                  <p className="text-sm font-medium text-slate-800">{tr('Notes', 'Notes')}</p>
                                  <ul className="mt-1 space-y-1 text-sm text-slate-600 list-disc pl-5">
                                    {record.contactNotes.map((note, i) => <li key={i}>{note}</li>)}
                                  </ul>
                                </div>
                              )}
                              <div className="flex flex-wrap items-center gap-2">
                                <input
                                  type="text"
                                  aria-label={tr('Note', 'Note')}
                                  placeholder={tr('Add a note (optional)', 'Ajouter une note (facultatif)')}
                                  value={newNote[record.id] || ''}
                                  onChange={(e) => setNewNote({ ...newNote, [record.id]: e.target.value })}
                                  className={`${controlCls} min-h-10 flex-1 basis-56`}
                                />
                                <Button tone="plain" onClick={() => handleStatusChange(record.id, 'contacted')}>{tr('Contacted', 'Contacté')}</Button>
                                <Button tone="plain" onClick={() => handleStatusChange(record.id, 'requires_visit')}>{tr('Needs a visit', 'Visite nécessaire')}</Button>
                              </div>
                              {smsAllowed && (
                                <div className="flex flex-wrap items-center gap-2">
                                  {smsTemplates.loadError ? (
                                    <span className="text-sm text-amber-800">{tr('Message templates could not be loaded', "Les modèles de message n'ont pas pu être chargés")}: {smsTemplates.loadError}</span>
                                  ) : (smsTemplates.items ?? []).length === 0 ? (
                                    <span className="text-sm text-slate-600">{tr('No active SMS template is set up for your clinic, so no SMS can be queued.', "Aucun modèle SMS actif n'est configuré pour votre clinique : aucun SMS ne peut être mis en file d'attente.")}</span>
                                  ) : (
                                    <>
                                      <select aria-label={tr('SMS template', 'Modèle SMS')} value={smsTemplateId} onChange={(e) => setSmsTemplateId(e.target.value)} className={`${controlCls} min-h-10 max-w-xs`}>
                                        <option value="">{tr('Choose a template', 'Choisir un modèle')}</option>
                                        {(smsTemplates.items ?? []).map((tp) => <option key={tp.id} value={tp.id}>{(language === 'fr' ? tp.nameFr : tp.nameEn) || tp.templateCode}</option>)}
                                      </select>
                                      <Button tone="plain" onClick={() => void handleQueueSmsReminder(record)}>{tr('Queue SMS reminder', 'Mettre un rappel SMS en file')}</Button>
                                    </>
                                  )}
                                </div>
                              )}
                              {escalation?.id === record.id ? (
                                <form className="flex flex-wrap items-end gap-2" aria-label={tr('Request video consultation', 'Demander une consultation vidéo')}
                                  onSubmit={(e) => { e.preventDefault(); void handleEscalateTeleConsult(record); }}>
                                  <label className="text-sm flex flex-col gap-1 flex-1 basis-48">{tr('Consultant', 'Consultant')}
                                    <input required value={escalation.consultantName} onChange={(e) => setEscalation({ ...escalation, consultantName: e.target.value })} className={`${controlCls} min-h-10`} />
                                  </label>
                                  <label className="text-sm flex flex-col gap-1 flex-1 basis-48">{tr('Meeting link (optional)', 'Lien de réunion (facultatif)')}
                                    <input type="url" placeholder="https://" value={escalation.meetingUrl} onChange={(e) => setEscalation({ ...escalation, meetingUrl: e.target.value })} className={`${controlCls} min-h-10`} />
                                  </label>
                                  <Button type="submit" tone="primary">{tr('Request', 'Demander')}</Button>
                                  <Button tone="ghost" onClick={() => setEscalation(null)}>{tr('Cancel', 'Annuler')}</Button>
                                </form>
                              ) : (
                                <div className="flex flex-wrap items-center gap-2">
                                  <Button tone="plain" onClick={() => setEscalation({ id: record.id, consultantName: '', meetingUrl: '' })}>{tr('Request video consultation', 'Demander une consultation vidéo')}</Button>
                                </div>
                              )}
                            </div>
                          </td>
                        </tr>
                      )}
                    </React.Fragment>
                  );
                })}
              </tbody>
            </Table>
          )}
          <Pagination {...queuePg.bar} language={language} />
        </Panel>
      ) : (
        <Panel title={tr('Follow-ups by due date', "Suivis par date d'échéance")}>
          {sortedDates.length === 0 ? (
            <EmptyState title={tr('No follow-ups scheduled.', 'Aucun suivi prévu.')} />
          ) : (
            <div className="space-y-5">
              {calendarPg.pageItems.map((dateStr) => {
                const items = calendarGroups[dateStr];
                return (
                  <section key={dateStr} aria-label={dateStr}>
                    <div className="flex items-baseline justify-between gap-3 border-b border-slate-200/70 pb-2">
                      <h3 className="text-sm font-semibold text-slate-900 tabular-nums">{dateStr}</h3>
                      <span className="text-xs text-slate-500">
                        {items.length} {items.length === 1 ? tr('patient', 'patient') : tr('patients', 'patients')}
                      </span>
                    </div>
                    <ul className="divide-y divide-slate-100">
                      {items.map((item) => (
                        <li key={item.id} className="py-2.5 min-h-11 flex items-start justify-between gap-3 text-sm">
                          <div className="min-w-0">
                            <div className="font-medium text-slate-900">
                              {item.patientName} <span className="font-normal text-slate-500 tabular-nums">· {item.patientPhone}</span>
                            </div>
                            <div className="text-slate-600">{item.reason}</div>
                          </div>
                          <Badge tone={STATUS_TONE[item.status]}>{statusLabel[item.status]}</Badge>
                        </li>
                      ))}
                    </ul>
                  </section>
                );
              })}
            </div>
          )}
          <Pagination {...calendarPg.bar} language={language} />
        </Panel>
      )}
    </Page>
  );
};
