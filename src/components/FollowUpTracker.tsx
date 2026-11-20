/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Follow-up care: patients to contact or see again, as a list and grouped by due date.
 */

import React, { useState } from 'react';
import { Language, FollowUpRecord, FollowUpStatus } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useFollowUpSource } from '../api/outpatientDataSource';
import { toProblemInfo } from '../api/apiCommon';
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

  const handleDispatchSmsReminder = (record: FollowUpRecord) => {
    if (source.mode === 'api') {
      setApiWriteError(tr('SMS reminders are not available yet. Nothing was sent.', "Les rappels par SMS ne sont pas encore disponibles. Rien n'a été envoyé."));
      return;
    }
    const msg =
      language === 'fr'
        ? `Bonjour ${record.patientName}, rappel Medicabria : suivi prévu le ${record.dueDate} (${record.reason}).`
        : `Hello ${record.patientName}, Medicabria reminder: follow-up due ${record.dueDate} (${record.reason}).`;

    offlineDb.logSms({
      patientId: record.patientId,
      phone: record.patientPhone,
      message: msg,
      type: 'appointment_reminder',
      status: 'delivered',
    });
    offlineDb.updateFollowUpStatus(
      record.id,
      'contacted',
      `Automated SMPP SMS reminder dispatched to ${record.patientPhone}`
    );
    onDataMutated();
    setOutreachNotice(tr(`SMS reminder sent to ${record.patientName} (${record.patientPhone}).`, `Rappel SMS envoyé à ${record.patientName} (${record.patientPhone}).`));
    setTimeout(() => setOutreachNotice(null), 4000);
  };

  const handleEscalateTeleConsult = (record: FollowUpRecord) => {
    if (source.mode === 'api') {
      setApiWriteError(tr('Video consultations cannot be requested from here yet. Nothing was created.', "Les consultations vidéo ne peuvent pas encore être demandées ici. Rien n'a été créé."));
      return;
    }
    const pat = offlineDb.getPatients().find((p) => p.id === record.patientId);
    offlineDb.createRemoteConsultRequest({
      patientId: record.patientId,
      patientName: record.patientName,
      clinicNumber: pat?.clinicNumber || 'MC-FOLLOWUP',
      requestingClinician: record.assignedStaff || 'Dr. Kwame Mensah, MD',
      consultantName: 'Dr. André Mballa',
      priority: record.status === 'requires_visit' ? 'urgent' : 'routine',
      consultationType: 'video',
      reason: `Follow-Up Review (${record.dueDate}): ${record.reason}`,
      meetingUrl: `https://telehealth.mobileemr.cm/room/fu-${Date.now()}`,
    });
    offlineDb.updateFollowUpStatus(
      record.id,
      'contacted',
      `Scheduled remote specialist tele-consultation for ${record.reason}`
    );
    onDataMutated();
    setOutreachNotice(tr(`Video consultation requested for ${record.patientName}.`, `Consultation vidéo demandée pour ${record.patientName}.`));
    setTimeout(() => setOutreachNotice(null), 4000);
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
                              <div className="flex flex-wrap items-center gap-2">
                                <Button tone="plain" onClick={() => handleDispatchSmsReminder(record)}>{tr('Send SMS reminder', 'Envoyer un rappel SMS')}</Button>
                                <Button tone="plain" onClick={() => handleEscalateTeleConsult(record)}>{tr('Request video consultation', 'Demander une consultation vidéo')}</Button>
                              </div>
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
