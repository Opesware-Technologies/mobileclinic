/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR Remote Consultation & Tele-Health Module
 * Developed by Opes Health Systems
 */

import React, { useState } from 'react';
import {
  Video,
  Phone,
  MessageSquare,
  Clock,
  User,
  ShieldCheck,
  ExternalLink,
  Plus,
  Search,
  Filter,
  MonitorPlay,
  ArrowUpRight,
  MoreVertical,
  Activity,
  AlertCircle
} from 'lucide-react';
import { Language, RemoteConsultRequest } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';

interface RemoteConsultProps {
  language: Language;
}

export const RemoteConsult: React.FC<RemoteConsultProps> = ({ language }) => {
  const [requests, setRequests] = useState<RemoteConsultRequest[]>(offlineDb.getRemoteConsults());
  const [searchQuery, setSearchQuery] = useState('');
  const [filter, setFilter] = useState<'all' | 'queued' | 'active' | 'completed'>('all');

  const filteredRequests = requests.filter(req => {
    const matchesSearch = req.patientName.toLowerCase().includes(searchQuery.toLowerCase()) ||
                         req.reason.toLowerCase().includes(searchQuery.toLowerCase());
    const matchesFilter = filter === 'all' || req.status === filter;
    return matchesSearch && matchesFilter;
  });

  const getPriorityBadge = (priority: string) => {
    switch (priority) {
      case 'emergency':
        return <span className="px-2 py-0.5 rounded-full bg-rose-600 text-white text-[9px] font-black uppercase tracking-widest shadow-lg shadow-rose-500/20">Emergency</span>;
      case 'urgent':
        return <span className="px-2 py-0.5 rounded-full bg-amber-500 text-white text-[9px] font-black uppercase tracking-widest shadow-lg shadow-amber-500/20">Urgent</span>;
      default:
        return <span className="px-2 py-0.5 rounded-full bg-teal-600 text-white text-[9px] font-black uppercase tracking-widest shadow-lg shadow-teal-500/20">Routine</span>;
    }
  };

  const getStatusIcon = (status: string) => {
    switch (status) {
      case 'active':
        return <div className="w-2 h-2 rounded-full bg-emerald-500 animate-pulse" />;
      case 'completed':
        return <ShieldCheck className="w-4 h-4 text-emerald-500" />;
      case 'canceled':
        return <AlertCircle className="w-4 h-4 text-slate-400" />;
      default:
        return <Clock className="w-4 h-4 text-amber-500" />;
    }
  };

  return (
    <div className="space-y-6">
      {/* Header & Stats */}
      <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-sm">
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-6">
          <div className="flex items-center gap-4">
            <div className="w-14 h-14 rounded-2xl bg-teal-600 text-white flex items-center justify-center shadow-xl">
              <Video className="w-7 h-7" />
            </div>
            <div>
              <h2 className="text-xl font-black text-slate-900 dark:text-white uppercase tracking-tight italic">
                Remote Consult Gateway
              </h2>
              <p className="text-xs text-slate-500 dark:text-slate-400 font-bold uppercase tracking-widest mt-1">
                Integrated Tele-Health Queue & Digital Triage
              </p>
            </div>
          </div>

          <div className="flex items-center gap-4">
             <div className="px-4 py-2 bg-emerald-50 dark:bg-emerald-950/20 border border-emerald-200 dark:border-emerald-800 rounded-xl">
                <div className="text-[10px] text-emerald-600 dark:text-emerald-400 font-black uppercase tracking-widest">Active Channels</div>
                <div className="text-xl font-black text-emerald-700 dark:text-emerald-300">02</div>
             </div>
             <div className="px-4 py-2 bg-amber-50 dark:bg-amber-950/20 border border-amber-200 dark:border-amber-800 rounded-xl">
                <div className="text-[10px] text-amber-600 dark:text-amber-400 font-black uppercase tracking-widest">In Queue</div>
                <div className="text-xl font-black text-amber-700 dark:text-amber-300">
                  {requests.filter(r => r.status === 'queued').length.toString().padStart(2, '0')}
                </div>
             </div>
             <button className="flex items-center gap-2 px-5 py-2.5 bg-slate-900 dark:bg-teal-600 text-white rounded-xl text-xs font-black uppercase tracking-widest hover:scale-105 transition-transform shadow-lg shadow-teal-500/20">
                <Plus className="w-4 h-4" />
                New Request
             </button>
          </div>
        </div>
      </div>

      {/* Filters & Search */}
      <div className="flex flex-col sm:flex-row items-center gap-4">
        <div className="relative flex-1 w-full">
          <Search className="absolute left-4 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-400" />
          <input
            type="text"
            placeholder="Search by patient name or reason..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            className="w-full pl-11 pr-4 py-3 bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-xl text-sm focus:ring-2 focus:ring-teal-500 outline-none"
          />
        </div>
        <div className="flex bg-white dark:bg-slate-900 p-1.5 rounded-xl border border-slate-200 dark:border-slate-800 shadow-sm shrink-0">
          {(['all', 'queued', 'active', 'completed'] as const).map((f) => (
            <button
              key={f}
              onClick={() => setFilter(f)}
              className={`px-4 py-1.5 rounded-lg text-[10px] font-black uppercase tracking-widest transition-all ${
                filter === f
                  ? 'bg-teal-600 text-white shadow-md'
                  : 'text-slate-500 hover:text-slate-900 dark:hover:text-white'
              }`}
            >
              {f}
            </button>
          ))}
        </div>
      </div>

      {/* Consultation Queue List */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        {filteredRequests.map((req) => (
          <div
            key={req.id}
            className="group bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 shadow-sm hover:border-teal-400 transition-colors flex items-start gap-4"
          >
            <div className="w-12 h-12 rounded-xl bg-slate-50 dark:bg-slate-800 flex items-center justify-center text-slate-400 group-hover:bg-teal-50 dark:group-hover:bg-teal-950 group-hover:text-teal-600 transition-colors">
              <User className="w-6 h-6" />
            </div>
            
            <div className="flex-1 space-y-3">
              <div className="flex items-center justify-between">
                <div className="space-y-0.5">
                  <h4 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight">
                    {req.patientName}
                  </h4>
                  <div className="flex items-center gap-2 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                    <span>{req.id}</span>
                    <span>•</span>
                    <span className="flex items-center gap-1">
                      <Clock className="w-3 h-3" />
                      {new Date(req.requestedAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                    </span>
                  </div>
                </div>
                {getPriorityBadge(req.priority)}
              </div>

              <p className="text-xs text-slate-600 dark:text-slate-400 font-medium line-clamp-1 italic">
                "{req.reason}"
              </p>

              <div className="flex items-center gap-4 pt-1">
                <div className="flex items-center gap-1.5">
                   <div className={`p-1 rounded-md ${req.status === 'active' ? 'bg-emerald-100 dark:bg-emerald-950 text-emerald-600' : 'bg-slate-100 dark:bg-slate-800 text-slate-400'}`}>
                      {getStatusIcon(req.status)}
                   </div>
                   <span className="text-[10px] font-black uppercase tracking-widest text-slate-500">
                     {req.status}
                   </span>
                </div>
                <div className="flex items-center gap-1.5">
                   <MonitorPlay className="w-3.5 h-3.5 text-slate-400" />
                   <span className="text-[10px] font-black uppercase tracking-widest text-slate-500">
                     {req.requestingClinician}
                   </span>
                </div>
              </div>

              <div className="flex items-center gap-2 pt-2">
                <button 
                  disabled={req.status === 'completed' || req.status === 'canceled'}
                  className="flex-1 flex items-center justify-center gap-2 py-2 bg-teal-600 hover:bg-teal-700 disabled:opacity-50 disabled:hover:bg-teal-600 text-white rounded-xl text-[10px] font-black uppercase tracking-widest transition-colors shadow-lg shadow-teal-500/10"
                >
                  <Video className="w-3.5 h-3.5" />
                  Join Consultation
                </button>
                <button className="p-2 rounded-xl border border-slate-200 dark:border-slate-800 hover:bg-slate-50 dark:hover:bg-slate-800 transition-colors text-slate-400">
                  <MoreVertical className="w-4 h-4" />
                </button>
              </div>
            </div>
          </div>
        ))}

        {filteredRequests.length === 0 && (
          <div className="lg:col-span-2 py-20 bg-slate-50 dark:bg-slate-800/30 rounded-3xl border border-dashed border-slate-200 dark:border-slate-800 flex flex-col items-center justify-center text-center space-y-4">
             <div className="w-16 h-16 rounded-full bg-white dark:bg-slate-900 flex items-center justify-center text-slate-300">
                <Search className="w-8 h-8" />
             </div>
             <div className="space-y-1">
                <p className="text-sm font-black text-slate-900 dark:text-white uppercase">No Consultations Found</p>
                <p className="text-xs text-slate-500 uppercase tracking-widest">Adjust your search or filter criteria</p>
             </div>
          </div>
        )}
      </div>

      {/* Security Banner */}
      <div className="bg-slate-950 text-white rounded-2xl p-5 border border-slate-800 shadow-xl flex items-center justify-between">
         <div className="flex items-center gap-4">
            <div className="w-10 h-10 rounded-xl bg-teal-600 flex items-center justify-center shadow-lg">
               <ShieldCheck className="w-5 h-5" />
            </div>
            <div>
               <div className="text-xs font-black uppercase tracking-widest flex items-center gap-2">
                  Encrypted Digital Gateway
                  <span className="w-2 h-2 rounded-full bg-emerald-500 animate-pulse" />
               </div>
               <p className="text-[10px] text-slate-400 font-medium">All remote consultations are end-to-end encrypted and comply with MINSANTE digital privacy standards.</p>
            </div>
         </div>
         <button className="hidden sm:flex items-center gap-1.5 text-[10px] font-black uppercase tracking-widest text-teal-400 hover:text-white transition-colors">
            Security Protocol
            <ArrowUpRight className="w-3.5 h-3.5" />
         </button>
      </div>
    </div>
  );
};
