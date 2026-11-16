/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR Clinician Communication Hub (Messaging, Tele-Consult, SMS)
 * Developed by Opes Health Systems
 */

import React, { useState, useEffect, useRef } from 'react';
import {
  MessageSquare,
  Video,
  Phone,
  Send,
  Search,
  Smartphone,
  CheckCircle2,
  Paperclip,
  Smile,
  ShieldCheck,
  Globe2,
  Mail,
  Plus,
  X,
} from 'lucide-react';
import {
  Language,
  ChatMessage,
  SmsLog,
} from '../types/index.ts';
import { offlineDb, INITIAL_USERS } from '../db/offlineSqlEngine.ts';
import { RemoteConsult } from './RemoteConsult.tsx';
import { useModuleApi, useApiRead, problemMessage } from '../api/moduleSource';
import { SecureCommsPanel } from './SecureCommsPanel.tsx';
import { createEngagementApi } from '../api/engagementApi';
import { collectAll } from '../api/apiCommon';

interface ClinicianCommunicationProps {
  language: Language;
}

export const ClinicianCommunication: React.FC<ClinicianCommunicationProps> = ({ language }) => {
  const [activeTab, setActiveTab] = useState<'chat' | 'sms' | 'teleconsult'>('chat');
  const [activeChannel, setActiveChannel] = useState<'general' | 'incidents'>('general');
  const [messageText, setMessageText] = useState('');
  const [chatSearch, setChatSearch] = useState('');
  const [offlineMessages, setMessages] = useState<ChatMessage[]>(() => offlineDb.getMessages('general'));
  const [offlineSmsLogs, setSmsLogs] = useState<SmsLog[]>(() => offlineDb.getSmsLogs());
  // api.patient_engagement ON => typed client; OFF => old offline path untouched.
  const api = useModuleApi('patient_engagement', createEngagementApi);
  const chatRead = useApiRead(api, async (a) =>
    (await collectAll((cursor) => a.listChatMessages({ channelId: activeChannel, cursor, limit: 200 }))).map((m): ChatMessage => ({
      id: m.id, senderId: m.senderId, senderName: m.senderName, text: m.text, timestamp: m.timestamp, channelId: m.channelId,
    })));
  const smsRead = useApiRead(api, async (a) =>
    (await collectAll((cursor) => a.listNotifications({ cursor, limit: 200 }))).map((n) => ({
      id: n.id, patientId: n.patientId, phone: n.phone ?? '', message: n.message, type: n.type, status: n.status, timestamp: n.timestamp,
    }) as unknown as SmsLog));
  const messages = chatRead.items ?? offlineMessages;
  const smsLogs = smsRead.items ?? offlineSmsLogs;
  const [writeError, setWriteError] = useState<string | null>(null);
  const readError = chatRead.loadError ?? smsRead.loadError;
  const [showSmsModal, setShowSmsModal] = useState(false);
  const [smsPatientId, setSmsPatientId] = useState('');
  const [smsPhone, setSmsPhone] = useState('+237 677-412-890');
  const [smsType, setSmsType] = useState<'appointment_reminder' | 'lab_ready' | 'medication_alert'>('appointment_reminder');
  const [smsMessage, setSmsMessage] = useState(
    'Bonjour! Reminder from Opes Health Mobile Clinic: Your follow-up consultation is scheduled for Tuesday at 08:30 AM.'
  );
  const [statusNotice, setStatusNotice] = useState<string | null>(null);

  const patients = offlineDb.getPatients();
  const chatEndRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    setMessages(offlineDb.getMessages(activeChannel));
  }, [activeChannel]);

  useEffect(() => {
    chatEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages]);

  const handleSendMessage = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!messageText.trim()) return;
    if (api) {
      try {
        setWriteError(null);
        // The server stamps the authenticated sender; no hard-coded user here.
        await api.sendChatMessage({ channelId: activeChannel, text: messageText.trim() });
        setMessageText('');
        chatRead.reload();
      } catch (err) {
        setWriteError(problemMessage(err)); // text stays in the box; never written offline
      }
      return;
    }

    offlineDb.sendMessage({
      senderId: 'u-1',
      senderName: 'Dr. Kwame Mensah',
      text: messageText.trim(),
      channelId: activeChannel,
    });
    setMessageText('');
    setMessages(offlineDb.getMessages(activeChannel));
  };

  const handleSendSms = (e: React.FormEvent) => {
    e.preventDefault();
    if (!smsPhone.trim() || !smsMessage.trim()) return;
    if (api) {
      // Free-text SMS has no server contract: dispatch goes through approved templates only (queued, never delivered).
      setWriteError('Free-text SMS is not available in server mode. Use a notification template (it is queued; delivery depends on the gateway).');
      setShowSmsModal(false);
      return;
    }

    const created = offlineDb.logSms({
      patientId: smsPatientId || (patients[0]?.id ?? 'pat-1'),
      phone: smsPhone.trim(),
      message: smsMessage.trim(),
      type: smsType,
      status: 'delivered',
    });

    setSmsLogs(offlineDb.getSmsLogs());
    setShowSmsModal(false);
    setStatusNotice(`SMS dispatched to ${created.phone} (${created.type.replace('_', ' ')}).`);
    setTimeout(() => setStatusNotice(null), 4000);
  };

  const filteredMessages = messages.filter(
    (m) =>
      !chatSearch.trim() ||
      m.text.toLowerCase().includes(chatSearch.toLowerCase()) ||
      m.senderName.toLowerCase().includes(chatSearch.toLowerCase())
  );

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 min-h-[calc(100vh-140px)] flex flex-col gap-6">
      {/* api.secure_comms ON only (renders nothing when OFF) */}
      <SecureCommsPanel />
      {/* Navigation Tabs */}
      <div className="flex flex-wrap items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 shrink-0">
        <div className="flex items-center gap-2 sm:gap-4 overflow-x-auto">
          <button
            type="button"
            onClick={() => setActiveTab('chat')}
            className={`px-4 py-3 text-xs font-black uppercase tracking-widest transition-all flex items-center gap-2 border-b-2 cursor-pointer whitespace-nowrap ${
              activeTab === 'chat'
                ? 'border-teal-600 text-teal-700 dark:text-teal-400'
                : 'border-transparent text-slate-500 hover:text-slate-800 dark:hover:text-slate-200'
            }`}
          >
            <MessageSquare className="w-4 h-4" />
            <span>Secure Messaging</span>
          </button>
          <button
            type="button"
            onClick={() => setActiveTab('sms')}
            className={`px-4 py-3 text-xs font-black uppercase tracking-widest transition-all flex items-center gap-2 border-b-2 cursor-pointer whitespace-nowrap ${
              activeTab === 'sms'
                ? 'border-teal-600 text-teal-700 dark:text-teal-400'
                : 'border-transparent text-slate-500 hover:text-slate-800 dark:hover:text-slate-200'
            }`}
          >
            <Smartphone className="w-4 h-4" />
            <span>Patient SMS Gateway ({smsLogs.length})</span>
          </button>
          <button
            type="button"
            onClick={() => setActiveTab('teleconsult')}
            className={`px-4 py-3 text-xs font-black uppercase tracking-widest transition-all flex items-center gap-2 border-b-2 cursor-pointer whitespace-nowrap ${
              activeTab === 'teleconsult'
                ? 'border-teal-600 text-teal-700 dark:text-teal-400'
                : 'border-transparent text-slate-500 hover:text-slate-800 dark:hover:text-slate-200'
            }`}
          >
            <Video className="w-4 h-4" />
            <span>Tele-Consultation Hub</span>
          </button>
        </div>

        {statusNotice && (
          <div className="px-3 py-1.5 rounded-lg bg-emerald-50 dark:bg-emerald-950/60 border border-emerald-200 dark:border-emerald-800 text-emerald-800 dark:text-emerald-300 text-xs font-semibold flex items-center gap-1.5">
            <CheckCircle2 className="w-3.5 h-3.5 text-emerald-600" />
            <span>{statusNotice}</span>
          </div>
        )}
      </div>

      {readError && (
        <div role="alert" className="p-3 rounded-xl border border-amber-300 bg-amber-50 text-amber-900 text-xs font-bold">
          Could not load messages from the server: {readError}. Showing the offline copy.
        </div>
      )}
      {writeError && (
        <div role="alert" className="p-3 rounded-xl border border-rose-300 bg-rose-50 text-rose-900 text-xs font-bold">{writeError}</div>
      )}

      {activeTab === 'teleconsult' ? (
        <div className="flex-1">
          <RemoteConsult language={language} />
        </div>
      ) : (
        <div className="flex-1 min-h-[540px] flex gap-6">
          {activeTab === 'chat' && (
            <>
              {/* Chat Sidebar */}
              <div className="hidden lg:flex w-72 flex-col gap-4 shrink-0">
                <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-4 space-y-4">
                  <div className="relative">
                    <Search className="w-3.5 h-3.5 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                    <input
                      type="text"
                      value={chatSearch}
                      onChange={(e) => setChatSearch(e.target.value)}
                      placeholder="Filter channel messages..."
                      className="w-full pl-9 pr-4 py-1.5 rounded-lg bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white text-xs outline-none border border-slate-200 dark:border-slate-700"
                    />
                  </div>
                  <div className="space-y-1">
                    <h4 className="text-[10px] font-bold text-slate-400 uppercase tracking-widest px-2 mb-2">
                      Facility Channels
                    </h4>
                    <button
                      type="button"
                      onClick={() => setActiveChannel('general')}
                      className={`w-full text-left px-3 py-2 rounded-xl font-bold text-xs flex items-center gap-2 cursor-pointer transition ${
                        activeChannel === 'general'
                          ? 'bg-teal-50 dark:bg-teal-950 text-teal-700 dark:text-teal-300 border border-teal-200 dark:border-teal-800'
                          : 'text-slate-600 dark:text-slate-400 hover:bg-slate-50 dark:hover:bg-slate-800'
                      }`}
                    >
                      <Globe2 className="w-3.5 h-3.5" />
                      <span>General Outreach</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => setActiveChannel('incidents')}
                      className={`w-full text-left px-3 py-2 rounded-xl font-bold text-xs flex items-center gap-2 cursor-pointer transition ${
                        activeChannel === 'incidents'
                          ? 'bg-teal-50 dark:bg-teal-950 text-teal-700 dark:text-teal-300 border border-teal-200 dark:border-teal-800'
                          : 'text-slate-600 dark:text-slate-400 hover:bg-slate-50 dark:hover:bg-slate-800'
                      }`}
                    >
                      <ShieldCheck className="w-3.5 h-3.5" />
                      <span>Incident Reports & Alerts</span>
                    </button>
                  </div>
                </div>

                <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 flex-1 overflow-y-auto p-4 space-y-3">
                  <h4 className="text-[10px] font-bold text-slate-400 uppercase tracking-widest px-2">
                    Active Clinicians ({INITIAL_USERS.length})
                  </h4>
                  {INITIAL_USERS.map((user) => (
                    <div
                      key={user.id}
                      className="flex items-center gap-3 px-2 hover:bg-slate-50 dark:hover:bg-slate-800 rounded-lg py-1.5 transition-colors"
                    >
                      <div className="relative">
                        <div className="w-8 h-8 rounded-lg bg-slate-100 dark:bg-slate-800 flex items-center justify-center text-slate-700 dark:text-slate-300 font-bold text-[10px]">
                          {user.fullName.charAt(0)}
                        </div>
                        <div className="absolute -bottom-0.5 -right-0.5 w-2.5 h-2.5 rounded-full bg-emerald-500 border-2 border-white dark:border-slate-900" />
                      </div>
                      <div className="min-w-0">
                        <div className="text-xs font-bold text-slate-900 dark:text-white truncate uppercase tracking-tight">
                          {user.fullName.split(',')[0]}
                        </div>
                        <div className="text-[9px] text-slate-500 dark:text-slate-400 uppercase font-medium">
                          {user.clinicianRole || user.role}
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              </div>

              {/* Chat Main Area */}
              <div className="flex-1 bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 flex flex-col overflow-hidden shadow-xs">
                <div className="px-6 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between">
                  <div className="flex items-center gap-3">
                    <div className="w-10 h-10 rounded-xl bg-teal-700 flex items-center justify-center text-white">
                      {activeChannel === 'general' ? (
                        <Globe2 className="w-5 h-5" />
                      ) : (
                        <ShieldCheck className="w-5 h-5" />
                      )}
                    </div>
                    <div>
                      <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight">
                        {activeChannel === 'general'
                          ? 'General Outreach Channel'
                          : 'Clinical Incident Reports & Cold-Chain Alerts'}
                      </h3>
                      <span className="text-[10px] font-bold text-emerald-600 dark:text-emerald-400 uppercase tracking-widest">
                        Facility Wide · End-to-End Encrypted SQLite Log
                      </span>
                    </div>
                  </div>
                  <div className="flex items-center gap-2">
                    <button
                      type="button"
                      onClick={() => setActiveTab('teleconsult')}
                      className="px-3 py-1.5 rounded-xl border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800 text-xs font-bold flex items-center gap-1.5 transition cursor-pointer"
                    >
                      <Video className="w-3.5 h-3.5 text-teal-600" />
                      <span>Escalate to Video Consult</span>
                    </button>
                  </div>
                </div>

                {/* Messages List */}
                <div className="flex-1 overflow-y-auto p-6 space-y-5">
                  {filteredMessages.length === 0 ? (
                    <div className="p-8 text-center text-xs text-slate-500">
                      No messages in #{activeChannel} yet. Start a clinical discussion below.
                    </div>
                  ) : (
                    filteredMessages.map((msg, idx) => {
                      const isMe = msg.senderId === 'u-1';
                      const timeStr = msg.timestamp.includes('T')
                        ? msg.timestamp.split('T')[1].substring(0, 5)
                        : msg.timestamp;
                      return (
                        <div key={idx} className={`flex ${isMe ? 'justify-end' : 'justify-start'}`}>
                          <div className={`max-w-[80%] flex gap-3 ${isMe ? 'flex-row-reverse' : ''}`}>
                            <div className="w-8 h-8 rounded-lg bg-slate-100 dark:bg-slate-800 shrink-0 flex items-center justify-center text-[10px] font-bold text-slate-600 dark:text-slate-300">
                              {msg.senderName.charAt(0)}
                            </div>
                            <div className="space-y-1">
                              <div
                                className={`text-[10px] font-bold text-slate-400 uppercase tracking-tight ${
                                  isMe ? 'text-right' : ''
                                }`}
                              >
                                {msg.senderName} · {timeStr}
                              </div>
                              <div
                                className={`px-4 py-2.5 rounded-2xl text-xs font-medium ${
                                  isMe
                                    ? 'bg-teal-700 text-white rounded-tr-none'
                                    : 'bg-slate-100 dark:bg-slate-800 text-slate-800 dark:text-slate-200 rounded-tl-none'
                                }`}
                              >
                                {msg.text}
                              </div>
                            </div>
                          </div>
                        </div>
                      );
                    })
                  )}
                  <div ref={chatEndRef} />
                </div>

                {/* Message Input */}
                <div className="p-4 border-t border-slate-100 dark:border-slate-800">
                  <form
                    onSubmit={handleSendMessage}
                    className="bg-slate-50 dark:bg-slate-800 rounded-2xl p-2 flex items-center gap-2 border border-slate-200 dark:border-slate-700"
                  >
                    <button
                      type="button"
                      className="p-2 text-slate-400 hover:text-teal-600 transition"
                    >
                      <Paperclip className="w-4 h-4" />
                    </button>
                    <input
                      type="text"
                      value={messageText}
                      onChange={(e) => setMessageText(e.target.value)}
                      placeholder={`Message #${activeChannel} clinical team...`}
                      className="flex-1 bg-transparent outline-none text-xs text-slate-900 dark:text-white px-2"
                    />
                    <button
                      type="button"
                      className="p-2 text-slate-400 hover:text-teal-600 transition"
                    >
                      <Smile className="w-4 h-4" />
                    </button>
                    <button
                      type="submit"
                      className="bg-teal-700 text-white px-3 py-2 rounded-xl hover:bg-teal-800 transition text-xs font-bold flex items-center gap-1.5 cursor-pointer"
                    >
                      <Send className="w-3.5 h-3.5" />
                      <span>Send</span>
                    </button>
                  </form>
                </div>
              </div>
            </>
          )}

          {activeTab === 'sms' && (
            <div className="flex-1 space-y-6 overflow-y-auto pb-6">
              <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-xs space-y-6">
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                  <div>
                    <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight flex items-center gap-2">
                      <Smartphone className="w-4 h-4 text-teal-600" />
                      <span>Automated Patient SMS Gateway (MTN / Orange Cameroon SMPP)</span>
                    </h3>
                    <p className="text-xs text-slate-500 mt-0.5">
                      Dispatch bilingual appointment reminders, critical lab notifications, and chronic refill alerts directly to patient feature phones.
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={() => {
                      if (patients.length > 0) {
                        setSmsPatientId(patients[0].id);
                        setSmsPhone(patients[0].phone);
                      }
                      setShowSmsModal(true);
                    }}
                    className="px-4 py-2.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold flex items-center gap-1.5 cursor-pointer shrink-0"
                  >
                    <Plus className="w-4 h-4" />
                    <span>New Patient SMS Broadcast</span>
                  </button>
                </div>

                <div className="divide-y divide-slate-100 dark:divide-slate-800">
                  {smsLogs.map((log) => (
                    <div key={log.id} className="py-4 flex items-center justify-between gap-4">
                      <div className="flex items-center gap-4 min-w-0">
                        <div
                          className={`w-9 h-9 rounded-xl flex items-center justify-center shrink-0 ${
                            log.status === 'delivered'
                              ? 'bg-emerald-50 dark:bg-emerald-950 text-emerald-600'
                              : 'bg-rose-50 dark:bg-rose-950 text-rose-600'
                          }`}
                        >
                          <Mail className="w-4 h-4" />
                        </div>
                        <div className="min-w-0">
                          <div className="flex items-center gap-2">
                            <span className="text-xs font-bold text-slate-900 dark:text-white font-mono">
                              {log.phone}
                            </span>
                            <span className="text-[10px] font-semibold uppercase px-2 py-0.5 rounded-md bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300">
                              {log.type.replace('_', ' ')}
                            </span>
                          </div>
                          <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
                            {log.message}
                          </p>
                        </div>
                      </div>
                      <div className="text-right shrink-0">
                        <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-md bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800">
                          {log.status}
                        </span>
                        <div className="text-[10px] text-slate-400 font-mono mt-1">
                          {log.timestamp.split('T')[0]}
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          )}
        </div>
      )}

      {/* New SMS Broadcast Modal */}
      {showSmsModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/70 p-4 backdrop-blur-xs">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-md w-full border border-slate-200 dark:border-slate-800 p-6 shadow-xl space-y-4">
            <div className="flex items-center justify-between border-b border-slate-100 dark:border-slate-800 pb-3">
              <div className="flex items-center gap-2">
                <Smartphone className="w-5 h-5 text-teal-600" />
                <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                  Dispatch Patient SMS Notification
                </h3>
              </div>
              <button
                type="button"
                onClick={() => setShowSmsModal(false)}
                className="text-slate-400 hover:text-slate-600 cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <form onSubmit={handleSendSms} className="space-y-4 text-xs">
              <div>
                <label className="block font-bold text-slate-700 dark:text-slate-300 mb-1">
                  Select Patient Recipient
                </label>
                <select
                  value={smsPatientId}
                  onChange={(e) => {
                    setSmsPatientId(e.target.value);
                    const found = patients.find((p) => p.id === e.target.value);
                    if (found) setSmsPhone(found.phone);
                  }}
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white font-semibold"
                >
                  {patients.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.fullName} ({p.clinicNumber}) — {p.phone}
                    </option>
                  ))}
                </select>
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-bold text-slate-700 dark:text-slate-300 mb-1">
                    Recipient Phone (Cameroon)
                  </label>
                  <input
                    type="text"
                    required
                    value={smsPhone}
                    onChange={(e) => setSmsPhone(e.target.value)}
                    className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white font-mono"
                  />
                </div>
                <div>
                  <label className="block font-bold text-slate-700 dark:text-slate-300 mb-1">
                    Template Category
                  </label>
                  <select
                    value={smsType}
                    onChange={(e) => setSmsType(e.target.value as any)}
                    className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white font-semibold"
                  >
                    <option value="appointment_reminder">Appointment Reminder</option>
                    <option value="lab_ready">Lab Results Ready</option>
                    <option value="medication_alert">Medication Refill Alert</option>
                  </select>
                </div>
              </div>

              <div>
                <label className="block font-bold text-slate-700 dark:text-slate-300 mb-1">
                  SMS Payload (160 chars GSM-7)
                </label>
                <textarea
                  rows={3}
                  required
                  value={smsMessage}
                  onChange={(e) => setSmsMessage(e.target.value)}
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white"
                />
              </div>

              <div className="flex justify-end gap-2 pt-2 border-t border-slate-100 dark:border-slate-800">
                <button
                  type="button"
                  onClick={() => setShowSmsModal(false)}
                  className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-slate-600 dark:text-slate-300 font-bold cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white font-bold flex items-center gap-1.5 cursor-pointer"
                >
                  <Send className="w-3.5 h-3.5" />
                  <span>Dispatch SMS</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};

