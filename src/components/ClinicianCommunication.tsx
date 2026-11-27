/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Clinician communication: team channels, patient SMS (server templates only) and telehealth.
 *  - Channels: server chat when api.patient_engagement is ON (the server stamps the sender), else the device copy, signed by the signed-in user.
 *  - Patient SMS: only through the server notification route, which QUEUES a message from an approved template; nothing is "delivered" here.
 *    On the device no SMS can be sent, so none is offered. The dispatch log is admin-only on the server.
 *  - Colleagues: the server staff directory (api.workforce), never a demo user list.
 */
import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Smartphone, Send, Globe2, ShieldCheck } from 'lucide-react';
import type { Language, ChatMessage, SmsLog } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { RemoteConsult } from './RemoteConsult.tsx';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { SecureCommsPanel } from './SecureCommsPanel.tsx';
import { createEngagementApi } from '../api/engagementApi';
import { collectAll } from '../api/apiCommon';
import { useStaffDirectory } from '../api/schedulingApi';
import { useAuth } from '../context/AuthContext.tsx';
import { anyRole } from '../auth/effectiveRoles';
import { ClinicalPatientPicker, type PickedPatient } from './ClinicalPatientPicker.tsx';
import { Badge, Button, EmptyState, FormField, controlCls } from './ui/index.tsx';
import { Page, Panel, Segmented } from './ui/page.tsx';

interface ClinicianCommunicationProps {
  language: Language;
}

const FR: Record<string, string> = {
  'Team messages': "Messages d'équipe", 'Patient SMS': 'SMS patients', 'Telehealth': 'Télésanté', 'View': 'Vue',
  'Channels': 'Canaux', 'General': 'Général', 'Incidents and alerts': 'Incidents et alertes', 'Filter messages': 'Filtrer les messages',
  'Colleagues': 'Collègues', 'The colleague list needs the server staff directory.': 'La liste des collègues nécessite l’annuaire du personnel du serveur.',
  'The staff list could not be loaded': "La liste du personnel n'a pas pu être chargée", 'No colleagues listed.': 'Aucun collègue listé.',
  'No messages in this channel yet.': 'Aucun message dans ce canal pour le moment.', 'Send': 'Envoyer', 'Message': 'Message',
  'Could not load messages from the server': 'Impossible de charger les messages depuis le serveur',
  'No signed-in user: the message cannot be signed.': "Aucun utilisateur connecté : le message ne peut pas être signé.",
  'You': 'Vous', 'Saved on this device only.': 'Enregistré sur cet appareil uniquement.',
  'Patient SMS needs the server messaging gateway. Nothing can be sent from this device.':
    "Les SMS aux patients nécessitent la passerelle de messagerie du serveur. Rien ne peut être envoyé depuis cet appareil.",
  'Your role cannot send patient messages.': 'Votre rôle ne peut pas envoyer de messages aux patients.',
  'Queue an SMS from a template': 'Mettre un SMS en file depuis un modèle', 'Patient': 'Patient', 'Template': 'Modèle', 'Choose a template': 'Choisir un modèle',
  'No active SMS template is set up for your clinic.': "Aucun modèle SMS actif n'est configuré pour votre clinique.",
  'Message templates could not be loaded': "Les modèles de message n'ont pas pu être chargés", 'Queue SMS': 'Mettre en file',
  'Choose a patient and a template.': 'Choisissez un patient et un modèle.',
  'Your account has no facility name, so the message cannot be addressed.': "Votre compte n'a pas de nom d'établissement : le message ne peut pas être adressé.",
  'SMS queued (status: {s}). It is sent only when the clinic’s messaging gateway delivers it.': "SMS mis en file (statut : {s}). Il n'est envoyé que lorsque la passerelle de la clinique le transmet.",
  'SMS was not queued': "Le SMS n'a pas été mis en file", 'Dispatch log': "Journal d'envoi", 'No messages dispatched yet.': 'Aucun message envoyé.',
  'Could not load the dispatch log': "Impossible de charger le journal d'envoi",
  'queued': 'en file', 'sent': 'envoyé', 'delivered': 'remis', 'failed': 'échec', 'Dismiss': 'Fermer',
  'Search by name or clinic number': 'Rechercher par nom ou numéro de dossier', 'Search patients': 'Rechercher des patients', 'Patient ID': 'ID patient',
  'Use this patient': 'Utiliser ce patient', 'Clear patient': 'Effacer le patient', 'No patient found.': 'Aucun patient trouvé.', 'Search results': 'Résultats',
  'Patient search is not enabled for your clinic: type the patient ID.': "La recherche de patients n'est pas activée pour votre clinique : saisissez l'ID du patient.",
  'Facility': 'Établissement',
};

const STATUS_TONE: Record<string, 'neutral' | 'ok' | 'warn' | 'danger' | 'info'> = { queued: 'warn', sent: 'info', delivered: 'ok', failed: 'danger' };

export const ClinicianCommunication: React.FC<ClinicianCommunicationProps> = ({ language }) => {
  const fr = language === 'fr';
  const t = useCallback((s: string) => (fr ? FR[s] ?? s : s), [fr]);
  let auth: ReturnType<typeof useAuth> | null = null;
  try { auth = useAuth(); } catch { auth = null; }
  const me = auth?.currentUser ?? null;
  const roles: readonly string[] = auth?.roles ?? me?.roles ?? (me?.role ? [me.role] : []);

  const [activeTab, setActiveTab] = useState<'chat' | 'sms' | 'teleconsult'>('chat');
  const [activeChannel, setActiveChannel] = useState<'general' | 'incidents'>('general');
  const [messageText, setMessageText] = useState('');
  const [chatSearch, setChatSearch] = useState('');
  const [offlineMessages, setMessages] = useState<ChatMessage[]>(() => offlineDb.getMessages('general'));
  // api.patient_engagement ON => typed client; OFF => device copy.
  const api = useModuleApi('patient_engagement', createEngagementApi);
  const chatRead = useApiRead(api, async (a) =>
    (await collectAll((cursor) => a.listChatMessages({ channelId: activeChannel, cursor, limit: 200 }))).map((m): ChatMessage => ({
      id: m.id, senderId: m.senderId, senderName: m.senderName, text: m.text, timestamp: m.timestamp, channelId: m.channelId,
    })));
  useEffect(() => { chatRead.reload(); }, [activeChannel]); // eslint-disable-line react-hooks/exhaustive-deps
  // Server mode never shows the device copy.
  const messages = api ? chatRead.items ?? [] : offlineMessages;
  const [writeError, setWriteError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const staffDir = useStaffDirectory();
  const chatEndRef = useRef<HTMLDivElement>(null);

  useEffect(() => { setMessages(offlineDb.getMessages(activeChannel)); }, [activeChannel]);
  useEffect(() => { chatEndRef.current?.scrollIntoView?.({ behavior: 'smooth' }); }, [messages]);

  const handleSendMessage = async (e: React.FormEvent) => {
    e.preventDefault();
    const text = messageText.trim();
    if (!text) return;
    setWriteError(null);
    if (api) {
      try {
        // The server stamps the authenticated sender.
        await api.sendChatMessage({ channelId: activeChannel, text });
        setMessageText('');
        chatRead.reload();
      } catch (err) {
        setWriteError(problemMessage(err)); // text stays in the box; never written offline
      }
      return;
    }
    if (!me) { setWriteError(t('No signed-in user: the message cannot be signed.')); return; }
    offlineDb.sendMessage({ senderId: me.id, senderName: me.fullName, text, channelId: activeChannel });
    setMessageText('');
    setMessages(offlineDb.getMessages(activeChannel));
  };

  const q = chatSearch.trim().toLowerCase();
  const filteredMessages = messages.filter((m) => !q || m.text.toLowerCase().includes(q) || m.senderName.toLowerCase().includes(q));
  const isMine = (m: ChatMessage) => !!me && (m.senderId === me.id || (!api && m.senderName === me.fullName));

  return (
    <Page>
      {/* api.secure_comms ON only (renders nothing when OFF) */}
      <SecureCommsPanel />
      <Segmented
        label={t('View')}
        value={activeTab}
        onChange={setActiveTab}
        options={[
          { value: 'chat', label: t('Team messages') },
          { value: 'sms', label: t('Patient SMS') },
          { value: 'teleconsult', label: t('Telehealth') },
        ]}
      />

      {activeTab === 'chat' && api && chatRead.loadError && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900">
          {t('Could not load messages from the server')}: {chatRead.loadError}
        </div>
      )}
      {writeError && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900 flex items-start justify-between gap-3">
          <span className="min-w-0">{writeError}</span>
          <Button size="sm" tone="ghost" onClick={() => setWriteError(null)}>{t('Dismiss')}</Button>
        </div>
      )}
      {notice && (
        <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-900 flex items-start justify-between gap-3">
          <span className="min-w-0">{notice}</span>
          <Button size="sm" tone="ghost" onClick={() => setNotice(null)}>{t('Dismiss')}</Button>
        </div>
      )}

      {activeTab === 'teleconsult' && <RemoteConsult language={language} />}

      {activeTab === 'chat' && (
        <div className="grid gap-6 lg:grid-cols-[18rem_1fr]">
          <div className="space-y-4">
            <Panel title={t('Channels')}>
              <input aria-label={t('Filter messages')} placeholder={t('Filter messages')} value={chatSearch} onChange={(e) => setChatSearch(e.target.value)} className={`${controlCls} mb-3`} />
              <div className="space-y-1" role="group" aria-label={t('Channels')}>
                {([['general', t('General'), Globe2], ['incidents', t('Incidents and alerts'), ShieldCheck]] as const).map(([id, label, Icon]) => (
                  <button key={id} type="button" aria-pressed={activeChannel === id} onClick={() => setActiveChannel(id)}
                    className={`w-full text-left px-3 py-2 rounded-lg text-sm flex items-center gap-2 cursor-pointer ${activeChannel === id ? 'bg-teal-50 text-teal-800 border border-teal-200' : 'text-slate-700 hover:bg-slate-50'}`}>
                    <Icon className="w-4 h-4" aria-hidden="true" /><span>{label}</span>
                  </button>
                ))}
              </div>
            </Panel>
            <Panel title={t('Colleagues')}>
              {staffDir.staff === null ? <p className="text-sm text-slate-600">{t('The colleague list needs the server staff directory.')}</p>
                : staffDir.loadError ? <p className="text-sm text-amber-800">{t('The staff list could not be loaded')}: {staffDir.loadError}</p>
                : staffDir.staff.length === 0 ? <p className="text-sm text-slate-600">{t('No colleagues listed.')}</p> : (
                  <ul className="space-y-2 text-sm">
                    {staffDir.staff.map((s) => (
                      <li key={s.employeeId} className="min-w-0">
                        <div className="font-medium text-slate-900 truncate">{s.fullName}</div>
                        <div className="text-xs text-slate-600">{[s.title, s.department, s.specialty].filter(Boolean).join(' · ')}</div>
                      </li>
                    ))}
                  </ul>
                )}
            </Panel>
          </div>

          <Panel title={activeChannel === 'general' ? t('General') : t('Incidents and alerts')} className="flex flex-col min-h-[480px]">
            {!api && <p className="text-xs text-slate-500 mb-2">{t('Saved on this device only.')}</p>}
            <div className="flex-1 overflow-y-auto space-y-4 pb-4" aria-live="polite">
              {filteredMessages.length === 0 ? (
                <EmptyState title={t('No messages in this channel yet.')} />
              ) : filteredMessages.map((msg) => {
                const mine = isMine(msg);
                const time = msg.timestamp.includes('T') ? msg.timestamp.split('T')[1].substring(0, 5) : msg.timestamp;
                return (
                  <div key={msg.id} className={`flex ${mine ? 'justify-end' : 'justify-start'}`}>
                    <div className="max-w-[80%] space-y-1">
                      <div className={`text-xs text-slate-500 ${mine ? 'text-right' : ''}`}>{mine ? t('You') : msg.senderName} · {time}</div>
                      <div className={`px-4 py-2.5 rounded-2xl text-sm ${mine ? 'bg-teal-700 text-white rounded-tr-none' : 'bg-slate-100 text-slate-800 rounded-tl-none'}`}>{msg.text}</div>
                    </div>
                  </div>
                );
              })}
              <div ref={chatEndRef} />
            </div>
            <form onSubmit={handleSendMessage} className="flex items-center gap-2 border-t border-slate-100 pt-3">
              <input
                type="text"
                aria-label={t('Message')}
                value={messageText}
                onChange={(e) => setMessageText(e.target.value)}
                placeholder={`${t('Message')} #${activeChannel}`}
                className={controlCls}
              />
              <Button type="submit"><Send className="w-4 h-4" aria-hidden="true" /><span>{t('Send')}</span></Button>
            </form>
          </Panel>
        </div>
      )}

      {activeTab === 'sms' && (
        api
          ? <SmsPanel api={api} t={t} language={language} mayQueue={anyRole(roles, ['clinician', 'admin'])} mayReadLog={anyRole(roles, ['admin'])} facilityName={me?.facilityName ?? ''} onNotice={setNotice} />
          : (
            <Panel title={t('Patient SMS')}>
              <p className="text-sm text-slate-700 flex items-center gap-2"><Smartphone className="w-4 h-4" aria-hidden="true" />{t('Patient SMS needs the server messaging gateway. Nothing can be sent from this device.')}</p>
            </Panel>
          )
      )}
    </Page>
  );
};

type EngagementApi = ReturnType<typeof createEngagementApi>;

function SmsPanel({ api, t, language, mayQueue, mayReadLog, facilityName, onNotice }: {
  api: EngagementApi; t: (s: string) => string; language: Language; mayQueue: boolean; mayReadLog: boolean; facilityName: string; onNotice: (s: string) => void;
}) {
  const templates = useApiRead(mayQueue ? api : null, async (a) =>
    (await collectAll((cursor) => a.listNotificationTemplates({ cursor, limit: 200, active: true }))).filter((tp) => tp.isActive && tp.channels.includes('sms')));
  // The dispatch log is admin-only on the server: other roles do not request it.
  const log = useApiRead(mayReadLog ? api : null, async (a) =>
    (await collectAll((cursor) => a.listNotifications({ cursor, limit: 200 }))).map((n) => ({
      id: n.id, patientId: n.patientId, phone: n.phone ?? '', message: n.message, type: n.type, status: n.status, timestamp: n.timestamp,
    }) as unknown as SmsLog));
  const [patient, setPatient] = useState<PickedPatient | null>(null);
  const [templateId, setTemplateId] = useState('');
  const [error, setError] = useState<string | null>(null);
  const write = useIdempotentWrite();

  const queue = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    if (!patient || !templateId) { setError(t('Choose a patient and a template.')); return; }
    if (!facilityName.trim()) { setError(t('Your account has no facility name, so the message cannot be addressed.')); return; }
    const input = { templateId, patientId: patient.id, channel: 'sms' as const, facilityName: facilityName.trim() };
    try {
      const r = await write(input, (key) => api.dispatchNotification(input, key));
      onNotice(t('SMS queued (status: {s}). It is sent only when the clinic’s messaging gateway delivers it.').replace('{s}', t(r.status)));
      setPatient(null);
      log.reload();
    } catch (err) {
      setError(`${t('SMS was not queued')}: ${problemMessage(err)}`);
    }
  };

  return (
    <div className="space-y-6">
      <Panel title={t('Queue an SMS from a template')}>
        {!mayQueue ? <p className="text-sm text-slate-700">{t('Your role cannot send patient messages.')}</p> : (
          <div className="space-y-3">
            {error && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900">{error}</div>}
            <ClinicalPatientPicker idPrefix="sms-patient" label={t('Patient')} value={patient} onChange={setPatient} t={t} />
            {templates.loadError ? <p className="text-sm text-amber-800">{t('Message templates could not be loaded')}: {templates.loadError}</p>
              : (templates.items ?? []).length === 0 && !templates.loading ? <p className="text-sm text-slate-700">{t('No active SMS template is set up for your clinic.')}</p> : (
                <form onSubmit={queue} className="flex flex-wrap items-end gap-3" aria-label={t('Queue an SMS from a template')}>
                  <FormField label={t('Template')}>{(p) => (
                    <select {...p} value={templateId} onChange={(e) => setTemplateId(e.target.value)} className={`${controlCls} min-w-[16rem]`}>
                      <option value="">{t('Choose a template')}</option>
                      {(templates.items ?? []).map((tp) => <option key={tp.id} value={tp.id}>{(language === 'fr' ? tp.nameFr : tp.nameEn) || tp.templateCode}</option>)}
                    </select>
                  )}</FormField>
                  <Button type="submit"><Send className="w-4 h-4" aria-hidden="true" />{t('Queue SMS')}</Button>
                </form>
              )}
          </div>
        )}
      </Panel>
      {mayReadLog && (
        <Panel title={t('Dispatch log')}>
          {log.loadError ? <div role="alert" className="text-sm text-red-900">{t('Could not load the dispatch log')}: {log.loadError}</div>
            : (log.items ?? []).length === 0 ? <EmptyState title={t('No messages dispatched yet.')} /> : (
              <ul className="divide-y divide-slate-100">
                {(log.items ?? []).map((l) => (
                  <li key={l.id} className="py-3 flex items-start justify-between gap-4 text-sm">
                    <div className="min-w-0"><div className="font-mono text-xs text-slate-700">{l.phone}</div><p className="text-slate-700">{l.message}</p></div>
                    <div className="text-right shrink-0"><Badge tone={STATUS_TONE[l.status] ?? 'neutral'}>{t(l.status)}</Badge><div className="text-xs text-slate-500 mt-1">{l.timestamp.split('T')[0]}</div></div>
                  </li>
                ))}
              </ul>
            )}
        </Panel>
      )}
    </div>
  );
}

