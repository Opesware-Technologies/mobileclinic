/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR Clinician Communication Hub (Messaging, Tele-Consult, SMS)
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo, useEffect, useRef } from 'react';
import {
  MessageSquare,
  Video,
  Phone,
  Send,
  User,
  Users,
  Search,
  Smartphone,
  CheckCircle2,
  Clock,
  AlertCircle,
  MoreVertical,
  Mic,
  Paperclip,
  Smile,
  ShieldCheck,
  Globe2,
  History,
  Mail,
} from 'lucide-react';
import { 
  Language, 
  ChatMessage, 
  SmsLog, 
  UserAccount 
} from '../types/index.ts';
import { offlineDb, INITIAL_USERS } from '../db/offlineSqlEngine.ts';

interface ClinicianCommunicationProps {
  language: Language;
}

export const ClinicianCommunication: React.FC<ClinicianCommunicationProps> = ({ language }) => {
  const [activeTab, setActiveTab] = useState<'chat' | 'sms' | 'teleconsult'>('chat');
  const [activeChannel, setActiveChannel] = useState('general');
  const [messageText, setMessageText] = useState('');
  
  const messages = offlineDb.getMessages(activeChannel);
  const smsLogs = offlineDb.getSmsLogs();
  const chatEndRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    chatEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages]);

  const handleSendMessage = (e: React.FormEvent) => {
    e.preventDefault();
    if (!messageText.trim()) return;
    
    offlineDb.sendMessage({
      senderId: 'u-1', // Mock current user
      senderName: 'Dr. Kwame',
      text: messageText,
      channelId: activeChannel,
    });
    setMessageText('');
  };

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 h-[calc(100vh-140px)] flex flex-col gap-6">
      {/* Navigation Tabs */}
      <div className="flex items-center gap-4 border-b border-slate-200 dark:border-slate-800 shrink-0">
         <button 
           onClick={() => setActiveTab('chat')}
           className={`px-4 py-3 text-xs font-black uppercase tracking-widest transition-all flex items-center gap-2 border-b-2 ${
             activeTab === 'chat' ? 'border-teal-600 text-teal-600' : 'border-transparent text-slate-400 hover:text-slate-600'
           }`}
         >
           <MessageSquare className="w-4 h-4" />
           Secure Messaging
         </button>
         <button 
           onClick={() => setActiveTab('sms')}
           className={`px-4 py-3 text-xs font-black uppercase tracking-widest transition-all flex items-center gap-2 border-b-2 ${
             activeTab === 'sms' ? 'border-teal-600 text-teal-600' : 'border-transparent text-slate-400 hover:text-slate-600'
           }`}
         >
           <Smartphone className="w-4 h-4" />
           Patient SMS Gateway
         </button>
         <button 
           onClick={() => setActiveTab('teleconsult')}
           className={`px-4 py-3 text-xs font-black uppercase tracking-widest transition-all flex items-center gap-2 border-b-2 ${
             activeTab === 'teleconsult' ? 'border-teal-600 text-teal-600' : 'border-transparent text-slate-400 hover:text-slate-600'
           }`}
         >
           <Video className="w-4 h-4" />
           Tele-Consultation
         </button>
      </div>

      <div className="flex-1 min-h-0 flex gap-6">
        {activeTab === 'chat' && (
          <>
            {/* Chat Sidebar */}
            <div className="hidden lg:flex w-72 flex-col gap-4 shrink-0">
               <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-4 space-y-4">
                  <div className="relative">
                    <Search className="w-3.5 h-3.5 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                    <input type="text" placeholder="Search chats..." className="w-full pl-9 pr-4 py-1.5 rounded-lg bg-slate-50 dark:bg-slate-800 text-xs outline-none" />
                  </div>
                  <div className="space-y-1">
                    <h4 className="text-[10px] font-bold text-slate-400 uppercase tracking-widest px-2 mb-2">Facility Channels</h4>
                    <button className="w-full text-left px-3 py-2 rounded-xl bg-teal-50 dark:bg-teal-950 text-teal-700 font-bold text-xs flex items-center gap-2">
                       <Globe2 className="w-3.5 h-3.5" />
                       General Outreach
                    </button>
                    <button className="w-full text-left px-3 py-2 rounded-xl text-slate-500 font-bold text-xs flex items-center gap-2 hover:bg-slate-50">
                       <ShieldCheck className="w-3.5 h-3.5" />
                       Incident Reports
                    </button>
                  </div>
               </div>

               <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 flex-1 overflow-y-auto p-4 space-y-4">
                  <h4 className="text-[10px] font-bold text-slate-400 uppercase tracking-widest px-2">Active Clinicians</h4>
                  {INITIAL_USERS.map(user => (
                    <div key={user.id} className="flex items-center gap-3 px-2 cursor-pointer hover:bg-slate-50 dark:hover:bg-slate-800 rounded-lg py-1 transition-colors">
                       <div className="relative">
                          <div className="w-8 h-8 rounded-full bg-slate-100 dark:bg-slate-800 flex items-center justify-center text-slate-500 font-bold text-[10px]">
                            {user.fullName.charAt(0)}
                          </div>
                          <div className="absolute -bottom-0.5 -right-0.5 w-2.5 h-2.5 rounded-full bg-emerald-500 border-2 border-white dark:border-slate-900"></div>
                       </div>
                       <div className="min-w-0">
                          <div className="text-xs font-bold text-slate-900 dark:text-white truncate uppercase tracking-tight">{user.fullName.split(',')[0]}</div>
                          <div className="text-[9px] text-slate-400 uppercase font-medium">{user.clinicianRole || user.role}</div>
                       </div>
                    </div>
                  ))}
               </div>
            </div>

            {/* Chat Main Area */}
            <div className="flex-1 bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 flex flex-col overflow-hidden shadow-sm">
               <div className="px-6 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between">
                  <div className="flex items-center gap-3">
                    <div className="w-10 h-10 rounded-xl bg-teal-600 flex items-center justify-center text-white">
                       <Globe2 className="w-5 h-5" />
                    </div>
                    <div>
                       <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight">General Outreach Channel</h3>
                       <span className="text-[10px] font-bold text-emerald-500 uppercase tracking-widest">Facility Wide · Secure Encrypted</span>
                    </div>
                  </div>
                  <div className="flex items-center gap-2">
                     <button className="p-2 rounded-xl border border-slate-200 text-slate-400 hover:bg-slate-50 transition"><Phone className="w-4 h-4" /></button>
                     <button className="p-2 rounded-xl border border-slate-200 text-slate-400 hover:bg-slate-50 transition"><Video className="w-4 h-4" /></button>
                  </div>
               </div>

               {/* Messages List */}
               <div className="flex-1 overflow-y-auto p-6 space-y-6">
                  {messages.map((msg, idx) => {
                    const isMe = msg.senderId === 'u-1';
                    return (
                      <div key={idx} className={`flex ${isMe ? 'justify-end' : 'justify-start'}`}>
                         <div className={`max-w-[80%] flex gap-3 ${isMe ? 'flex-row-reverse' : ''}`}>
                            <div className="w-8 h-8 rounded-full bg-slate-100 dark:bg-slate-800 shrink-0 flex items-center justify-center text-[10px] font-bold text-slate-400">
                               {msg.senderName.charAt(0)}
                            </div>
                            <div className="space-y-1">
                               <div className={`text-[10px] font-bold text-slate-400 uppercase tracking-tight ${isMe ? 'text-right' : ''}`}>
                                  {msg.senderName} · {msg.timestamp.split('T')[1].substring(0, 5)}
                               </div>
                               <div className={`px-4 py-2.5 rounded-2xl text-xs font-medium ${
                                 isMe ? 'bg-teal-600 text-white rounded-tr-none' : 'bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 rounded-tl-none'
                               }`}>
                                  {msg.text}
                               </div>
                            </div>
                         </div>
                      </div>
                    );
                  })}
                  <div ref={chatEndRef} />
               </div>

               {/* Message Input */}
               <div className="p-4 border-t border-slate-100 dark:border-slate-800">
                  <form onSubmit={handleSendMessage} className="bg-slate-50 dark:bg-slate-800 rounded-2xl p-2 flex items-center gap-2 border border-slate-200 dark:border-slate-700">
                     <button type="button" className="p-2 text-slate-400 hover:text-teal-600 transition"><Paperclip className="w-4 h-4" /></button>
                     <input 
                       type="text" 
                       value={messageText}
                       onChange={(e) => setMessageText(e.target.value)}
                       placeholder="Type your secure clinical message..." 
                       className="flex-1 bg-transparent outline-none text-xs px-2" 
                     />
                     <button type="button" className="p-2 text-slate-400 hover:text-teal-600 transition"><Smile className="w-4 h-4" /></button>
                     <button type="submit" className="bg-teal-600 text-white p-2 rounded-xl hover:bg-teal-700 transition shadow-sm">
                        <Send className="w-4 h-4" />
                     </button>
                  </form>
               </div>
            </div>
          </>
        )}

        {activeTab === 'sms' && (
          <div className="flex-1 space-y-6 overflow-y-auto pb-6">
             <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-sm space-y-6">
                <div className="flex items-center justify-between">
                   <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight flex items-center gap-2">
                     <Smartphone className="w-4 h-4 text-teal-600" />
                     Automated Patient SMS Logs
                   </h3>
                   <button className="px-4 py-2 rounded-xl bg-slate-900 text-white text-[10px] font-black uppercase tracking-tight">New Broadcast Campaign</button>
                </div>

                <div className="divide-y divide-slate-100 dark:divide-slate-800">
                   {smsLogs.map(log => (
                     <div key={log.id} className="py-4 flex items-center justify-between">
                        <div className="flex items-center gap-4">
                           <div className={`w-9 h-9 rounded-xl flex items-center justify-center ${
                             log.status === 'delivered' ? 'bg-emerald-50 dark:bg-emerald-950 text-emerald-600' : 'bg-rose-50 text-rose-600'
                           }`}>
                              <Mail className="w-4 h-4" />
                           </div>
                           <div className="min-w-0">
                              <div className="text-xs font-bold text-slate-900 dark:text-white uppercase tracking-tight">{log.phone}</div>
                              <p className="text-[11px] text-slate-500 truncate max-w-md">{log.message}</p>
                           </div>
                        </div>
                        <div className="text-right">
                           <span className="text-[9px] font-black uppercase tracking-wider px-2 py-0.5 rounded-full bg-slate-100 dark:bg-slate-800 text-slate-500">{log.status}</span>
                           <div className="text-[10px] text-slate-400 font-mono mt-1">{log.timestamp.split('T')[0]}</div>
                        </div>
                     </div>
                   ))}
                </div>
             </div>
          </div>
        )}
      </div>
    </div>
  );
};
