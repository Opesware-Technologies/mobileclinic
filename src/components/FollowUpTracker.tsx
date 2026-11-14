/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Follow-Up Suite (Queue & Route Calendar)
 * Opes Health Systems
 */

import React, { useState } from 'react';
import {
  CalendarCheck,
  Phone,
  MessageSquare,
  Send,
  CheckCircle2,
  AlertCircle,
  Clock,
  User,
  MapPin,
  Calendar,
  Filter,
  Video,
} from 'lucide-react';
import { Language, FollowUpRecord, FollowUpStatus } from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useFollowUpSource } from '../api/outpatientDataSource';
import { toProblemInfo } from '../api/apiCommon';

interface FollowUpTrackerProps {
  language: Language;
  onDataMutated: () => void;
}

export const FollowUpTracker: React.FC<FollowUpTrackerProps> = ({
  language,
  onDataMutated,
}) => {
  const t = translations[language];
  const [activeTab, setActiveTab] = useState<'queue' | 'calendar'>('queue');
  const [statusFilter, setStatusFilter] = useState<'all' | FollowUpStatus>('all');
  const [newNote, setNewNote] = useState<{ [id: string]: string }>({});
  const [outreachNotice, setOutreachNotice] = useState<string | null>(null);

  const source = useFollowUpSource();
  const [apiWriteError, setApiWriteError] = useState<string | null>(null);
  // Flag OFF (or API read failed): the offline list, exactly as before.
  const followups = source.followUps ?? offlineDb.getFollowUps();

  const filteredFollowUps = followups.filter((f) => {
    if (statusFilter === 'all') return true;
    return f.status === statusFilter;
  });

  const handleStatusChange = async (id: string, status: FollowUpStatus) => {
    const note = newNote[id]?.trim();
    if (source.mode === 'api') {
      setApiWriteError(null);
      try {
        await source.updateStatus(id, status, note || undefined);
        setNewNote({ ...newNote, [id]: '' });
        onDataMutated();
      } catch (err) {
        setApiWriteError(`Follow-up status was not saved: ${toProblemInfo(err).message}`);
      }
      return;
    }
    offlineDb.updateFollowUpStatus(id, status, note);
    setNewNote({ ...newNote, [id]: '' });
    onDataMutated();
  };

  const handleDispatchSmsReminder = (record: FollowUpRecord) => {
    if (source.mode === 'api') {
      setApiWriteError('SMS reminders are not yet connected to the server API (patient engagement module); nothing was sent or saved.');
      return;
    }
    const msg =
      language === 'fr'
        ? `Bonjour ${record.patientName}, rappel Clinique Mobile Opes Health: suivi prévu le ${record.dueDate} (${record.reason}).`
        : `Hello ${record.patientName}, Opes Health Mobile Clinic reminder: follow-up due ${record.dueDate} (${record.reason}).`;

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
    setOutreachNotice(`SMPP SMS reminder delivered to ${record.patientName} (${record.patientPhone}).`);
    setTimeout(() => setOutreachNotice(null), 4000);
  };

  const handleEscalateTeleConsult = (record: FollowUpRecord) => {
    if (source.mode === 'api') {
      setApiWriteError('Tele-consultation requests are not yet connected to the server API; nothing was created.');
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
    setOutreachNotice(`Tele-Consultation queued for ${record.patientName} with Regional Specialist.`);
    setTimeout(() => setOutreachNotice(null), 4000);
  };

  // Calendar groupings by date
  const calendarGroups = followups.reduce<{ [date: string]: FollowUpRecord[] }>((acc, item) => {
    acc[item.dueDate] = acc[item.dueDate] || [];
    acc[item.dueDate].push(item);
    return acc;
  }, {});

  const sortedDates = Object.keys(calendarGroups).sort();

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 pb-5">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
            {t.followUpTitle}
          </h1>
          <p className="text-sm text-slate-500 dark:text-slate-400 mt-1">
            {t.followUpSubtitle}
          </p>
        </div>

        {/* View Switcher: Action Queue vs Route Calendar */}
        <div className="flex items-center bg-slate-100 dark:bg-slate-800 p-1 rounded-xl text-xs font-semibold self-start sm:self-auto">
          <button
            onClick={() => setActiveTab('queue')}
            className={`flex items-center gap-2 px-3 py-1.5 rounded-lg transition-colors ${
              activeTab === 'queue'
                ? 'bg-white dark:bg-slate-700 text-teal-700 dark:text-teal-300 shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <Clock className="w-3.5 h-3.5" />
            <span>{t.queueTab}</span>
          </button>
          <button
            onClick={() => setActiveTab('calendar')}
            className={`flex items-center gap-2 px-3 py-1.5 rounded-lg transition-colors ${
              activeTab === 'calendar'
                ? 'bg-white dark:bg-slate-700 text-teal-700 dark:text-teal-300 shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <Calendar className="w-3.5 h-3.5" />
            <span>{t.calendarTab}</span>
          </button>
        </div>
      </div>

      {apiWriteError && (
        <div role="alert" className="p-3.5 rounded-xl bg-rose-50 border border-rose-200 text-rose-800 text-xs flex items-start justify-between gap-3">
          <span>{apiWriteError}</span>
          <button type="button" onClick={() => setApiWriteError(null)} className="font-semibold underline">Dismiss</button>
        </div>
      )}
      {source.mode === 'api' && source.loadError && (
        <div role="alert" className="p-3.5 rounded-xl bg-amber-50 border border-amber-300 text-amber-900 text-xs">
          Could not load follow-ups from the server ({source.loadError}). Showing the offline copy on this device.
        </div>
      )}
      {outreachNotice && (
        <div className="p-3.5 rounded-xl bg-teal-50 dark:bg-teal-950/60 border border-teal-200 dark:border-teal-800 text-teal-900 dark:text-teal-200 text-xs font-bold flex items-center justify-between">
          <div className="flex items-center gap-2">
            <CheckCircle2 className="w-4 h-4 text-teal-600 shrink-0" />
            <span>{outreachNotice}</span>
          </div>
          <button
            type="button"
            onClick={() => setOutreachNotice(null)}
            className="text-[11px] underline cursor-pointer"
          >
            Dismiss
          </button>
        </div>
      )}

      {activeTab === 'queue' ? (
        <div className="space-y-6">
          {/* Status Filter Bar */}
          <div className="flex flex-wrap items-center gap-2 text-xs font-medium">
            <span className="text-slate-500 flex items-center gap-1 mr-2">
              <Filter className="w-3.5 h-3.5" />
              <span>Status:</span>
            </span>

            <button
              onClick={() => setStatusFilter('all')}
              className={`px-3 py-1.5 rounded-lg border transition-colors ${
                statusFilter === 'all'
                  ? 'bg-slate-900 text-white dark:bg-white dark:text-slate-900 border-transparent font-semibold shadow-xs'
                  : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400'
              }`}
            >
              All ({followups.length})
            </button>

            <button
              onClick={() => setStatusFilter('pending')}
              className={`px-3 py-1.5 rounded-lg border transition-colors ${
                statusFilter === 'pending'
                  ? 'bg-amber-600 text-white border-transparent font-semibold shadow-xs'
                  : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-800 text-amber-700 dark:text-amber-400'
              }`}
            >
              {t.statusPending}
            </button>

            <button
              onClick={() => setStatusFilter('contacted')}
              className={`px-3 py-1.5 rounded-lg border transition-colors ${
                statusFilter === 'contacted'
                  ? 'bg-blue-600 text-white border-transparent font-semibold shadow-xs'
                  : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-800 text-blue-700 dark:text-blue-400'
              }`}
            >
              {t.statusContacted}
            </button>

            <button
              onClick={() => setStatusFilter('resolved')}
              className={`px-3 py-1.5 rounded-lg border transition-colors ${
                statusFilter === 'resolved'
                  ? 'bg-emerald-600 text-white border-transparent font-semibold shadow-xs'
                  : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-800 text-emerald-700 dark:text-emerald-400'
              }`}
            >
              {t.statusResolved}
            </button>

            <button
              onClick={() => setStatusFilter('requires_visit')}
              className={`px-3 py-1.5 rounded-lg border transition-colors ${
                statusFilter === 'requires_visit'
                  ? 'bg-rose-600 text-white border-transparent font-semibold shadow-xs'
                  : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-800 text-rose-700 dark:text-rose-400'
              }`}
            >
              {t.statusRequiresVisit}
            </button>
          </div>

          {/* Follow-Up Records List */}
          <div className="space-y-4">
            {filteredFollowUps.length === 0 ? (
              <div className="py-12 text-center bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-8 text-xs text-slate-500">
                No follow-ups matching this filter.
              </div>
            ) : (
              filteredFollowUps.map((record) => {
                return (
                  <div
                    key={record.id}
                    className="bg-white dark:bg-slate-900 rounded-2xl p-5 border border-slate-200 dark:border-slate-800 shadow-xs space-y-4"
                  >
                    <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                      <div>
                        <div className="flex items-center gap-2.5">
                          <h3 className="text-base font-bold text-slate-900 dark:text-white">
                            {record.patientName}
                          </h3>
                          <span className="text-xs font-mono px-2 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300">
                            {record.patientPhone}
                          </span>
                        </div>
                        <div className="text-xs text-slate-500 dark:text-slate-400 mt-1 flex items-center gap-2">
                          <span className="font-semibold text-teal-600 dark:text-teal-400">
                            Due: {record.dueDate}
                          </span>
                          <span>·</span>
                          <span>Assigned: {record.assignedStaff}</span>
                          {record.lastContactedAt && (
                            <>
                              <span>·</span>
                              <span>Last contacted: {new Date(record.lastContactedAt).toLocaleDateString()}</span>
                            </>
                          )}
                        </div>
                      </div>

                      {/* Direct In-App Patient Outreach Triggers (SMPP SMS & Tele-Consult) */}
                      <div className="flex flex-wrap items-center gap-2 shrink-0">
                        <button
                          type="button"
                          onClick={() => handleDispatchSmsReminder(record)}
                          className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-teal-50 dark:bg-teal-950/60 border border-teal-200 dark:border-teal-800 hover:bg-teal-100 text-teal-800 dark:text-teal-300 text-xs font-bold transition-colors cursor-pointer"
                        >
                          <MessageSquare className="w-3.5 h-3.5 text-teal-600" />
                          <span>Send SMPP SMS</span>
                        </button>

                        <button
                          type="button"
                          onClick={() => handleEscalateTeleConsult(record)}
                          className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-slate-100 dark:bg-slate-800 hover:bg-slate-200 dark:hover:bg-slate-700 text-slate-800 dark:text-slate-200 text-xs font-bold transition-colors cursor-pointer"
                        >
                          <Video className="w-3.5 h-3.5 text-teal-600" />
                          <span>Queue Tele-Consult</span>
                        </button>
                      </div>
                    </div>

                    {/* Reason Box */}
                    <div className="text-xs bg-slate-50 dark:bg-slate-800/40 p-3 rounded-xl border border-slate-100 dark:border-slate-800">
                      <span className="font-semibold text-slate-700 dark:text-slate-300">Clinical Focus: </span>
                      <span className="text-slate-900 dark:text-white font-medium">{record.reason}</span>
                    </div>

                    {/* Contact History Notes */}
                    {record.contactNotes.length > 0 && (
                      <div className="text-[11px] text-slate-500 space-y-0.5">
                        <span className="font-semibold text-slate-600 dark:text-slate-400">History Notes:</span>
                        {record.contactNotes.map((note, i) => (
                          <div key={i} className="pl-2 border-l border-slate-200 dark:border-slate-700">
                            {note}
                          </div>
                        ))}
                      </div>
                    )}

                    {/* Update Status Controls */}
                    <div className="pt-2 border-t border-slate-100 dark:border-slate-800 flex flex-col sm:flex-row items-center justify-between gap-3 text-xs">
                      <div className="flex-1 w-full">
                        <input
                          type="text"
                          placeholder="Log check-in note (e.g. fever resolved, taking pills without issue)..."
                          value={newNote[record.id] || ''}
                          onChange={(e) => setNewNote({ ...newNote, [record.id]: e.target.value })}
                          className="w-full px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/40 text-slate-900 dark:text-white text-xs"
                        />
                      </div>

                      <div className="flex items-center gap-1.5 shrink-0 self-end sm:self-auto">
                        <span className="text-[11px] text-slate-400 mr-1">Mark as:</span>
                        <button
                          onClick={() => handleStatusChange(record.id, 'contacted')}
                          className="px-2.5 py-1 rounded bg-blue-50 dark:bg-blue-950 text-blue-700 dark:text-blue-300 hover:bg-blue-100 text-[11px] font-semibold transition-colors"
                        >
                          Contacted
                        </button>
                        <button
                          onClick={() => handleStatusChange(record.id, 'resolved')}
                          className="px-2.5 py-1 rounded bg-emerald-50 dark:bg-emerald-950 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-100 text-[11px] font-semibold transition-colors"
                        >
                          Resolved
                        </button>
                        <button
                          onClick={() => handleStatusChange(record.id, 'requires_visit')}
                          className="px-2.5 py-1 rounded bg-rose-50 dark:bg-rose-950 text-rose-700 dark:text-rose-300 hover:bg-rose-100 text-[11px] font-semibold transition-colors"
                        >
                          Needs Van Revisit
                        </button>
                      </div>
                    </div>
                  </div>
                );
              })
            )}
          </div>
        </div>
      ) : (
        /* Calendar View: Dates aligned with Mobile Van Tour */
        <div className="space-y-6">
          <div className="bg-white dark:bg-slate-900 rounded-2xl p-6 border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
            <h2 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
              <Calendar className="w-5 h-5 text-teal-600" />
              <span>Mobile Clinic Route Revisit Schedule</span>
            </h2>
            <p className="text-xs text-slate-500">
              Patients scheduled for review mapped across clinic itinerary dates.
            </p>

            <div className="space-y-6 pt-2">
              {sortedDates.length === 0 ? (
                <div className="py-8 text-center text-xs text-slate-500">
                  No upcoming follow-up appointments scheduled.
                </div>
              ) : (
                sortedDates.map((dateStr) => {
                  const items = calendarGroups[dateStr];
                  return (
                    <div
                      key={dateStr}
                      className="border border-slate-200 dark:border-slate-800 rounded-xl overflow-hidden"
                    >
                      <div className="bg-slate-50 dark:bg-slate-800/60 px-4 py-2.5 flex items-center justify-between border-b border-slate-200 dark:border-slate-800">
                        <div className="flex items-center gap-2">
                          <span className="font-bold text-slate-900 dark:text-white text-sm font-mono">
                            {dateStr}
                          </span>
                          <span className="text-xs text-slate-500">
                            ({items.length} {items.length === 1 ? 'patient' : 'patients'} due)
                          </span>
                        </div>
                        <span className="text-xs font-semibold text-teal-600 dark:text-teal-400">
                          Route Stop Check
                        </span>
                      </div>

                      <div className="divide-y divide-slate-100 dark:divide-slate-800 p-2">
                        {items.map((item) => (
                          <div
                            key={item.id}
                            className="px-3 py-2 flex items-center justify-between text-xs"
                          >
                            <div>
                              <div className="font-semibold text-slate-900 dark:text-white">
                                {item.patientName} — <span className="font-normal text-slate-500">{item.patientPhone}</span>
                              </div>
                              <div className="text-[11px] text-slate-600 dark:text-slate-400 mt-0.5">
                                {item.reason}
                              </div>
                            </div>
                            <span
                              className={`text-[11px] font-semibold px-2 py-0.5 rounded capitalize ${
                                item.status === 'resolved'
                                  ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300'
                                  : item.status === 'requires_visit'
                                  ? 'bg-rose-100 text-rose-800 dark:bg-rose-950 dark:text-rose-300'
                                  : 'bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300'
                              }`}
                            >
                              {item.status.replace('_', ' ')}
                            </span>
                          </div>
                        ))}
                      </div>
                    </div>
                  );
                })
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
