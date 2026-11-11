/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR Audit & Compliance Log Module
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import {
  ShieldCheck,
  Search,
  Filter,
  Clock,
  User,
  Activity,
  AlertCircle,
  FileText,
  Download,
  Calendar,
  Lock,
} from 'lucide-react';
import { Language, AuditLogEntry, AuditAction } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';

interface AuditLogModuleProps {
  language: Language;
}

export const AuditLogModule: React.FC<AuditLogModuleProps> = ({ language }) => {
  const [searchQuery, setSearchQuery] = useState('');
  const [actionFilter, setActionFilter] = useState<AuditAction | 'ALL'>('all' as any);
  
  const logs = offlineDb.getSystemAuditLogs();

  const filteredLogs = useMemo(() => {
    return logs.filter(log => {
      const matchesSearch = 
        log.userName.toLowerCase().includes(searchQuery.toLowerCase()) ||
        log.details.toLowerCase().includes(searchQuery.toLowerCase()) ||
        (log.entityId && log.entityId.toLowerCase().includes(searchQuery.toLowerCase()));
      
      const matchesAction = actionFilter === 'ALL' || (actionFilter as string).toLowerCase() === 'all' || log.action === actionFilter;
      
      return matchesSearch && matchesAction;
    });
  }, [logs, searchQuery, actionFilter]);

  const getActionColor = (action: AuditAction) => {
    switch (action) {
      case 'LOGIN': return 'text-emerald-600 bg-emerald-50 dark:bg-emerald-950/30';
      case 'LOGOUT': return 'text-slate-600 bg-slate-50 dark:bg-slate-800';
      case 'DELETE_PATIENT': return 'text-rose-600 bg-rose-50 dark:bg-rose-950/30';
      case 'EXPORT_DATA':
      case 'IMPORT_DATA': return 'text-amber-600 bg-amber-50 dark:bg-amber-950/30';
      default: return 'text-blue-600 bg-blue-50 dark:bg-blue-950/30';
    }
  };

  return (
    <div className="space-y-6">
      {/* Header & Controls */}
      <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-sm">
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-6">
          <div className="flex items-center gap-4">
            <div className="w-12 h-12 rounded-2xl bg-teal-600 text-white flex items-center justify-center shadow-lg">
              <ShieldCheck className="w-6 h-6" />
            </div>
            <div>
              <h2 className="text-lg font-black text-slate-900 dark:text-white uppercase tracking-tight italic">
                System Audit Logs
              </h2>
              <p className="text-xs text-slate-500 dark:text-slate-400 font-bold uppercase tracking-widest mt-1">
                Compliance & Security Event Monitoring
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2">
             <button 
               onClick={() => {
                 const data = JSON.stringify(logs, null, 2);
                 const blob = new Blob([data], { type: 'application/json' });
                 const url = URL.createObjectURL(blob);
                 const a = document.createElement('a');
                 a.href = url;
                 a.download = `audit_logs_${new Date().toISOString()}.json`;
                 a.click();
               }}
               className="flex items-center gap-2 px-4 py-2 border border-slate-200 dark:border-slate-800 rounded-xl text-xs font-bold text-slate-600 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800 transition shadow-sm"
             >
                <Download className="w-3.5 h-3.5" />
                Export Audit Trail
             </button>
          </div>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 gap-4 mt-8">
           <div className="relative">
              <Search className="absolute left-4 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-400" />
              <input 
                type="text"
                placeholder="Search logs by user, detail, or ID..."
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                className="w-full pl-11 pr-4 py-2.5 bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-700 rounded-xl text-xs focus:ring-2 focus:ring-teal-500 outline-none"
              />
           </div>
           <div className="flex items-center gap-2">
              <Filter className="w-4 h-4 text-slate-400 ml-2" />
              <select 
                value={actionFilter}
                onChange={(e) => setActionFilter(e.target.value as any)}
                className="flex-1 bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-700 rounded-xl px-4 py-2.5 text-xs font-bold text-slate-600 dark:text-slate-300 outline-none focus:ring-2 focus:ring-teal-500"
              >
                <option value="ALL">All Event Types</option>
                <option value="LOGIN">Logins</option>
                <option value="LOGOUT">Logouts</option>
                <option value="CREATE_PATIENT">Patient Registration</option>
                <option value="CREATE_ENCOUNTER">Clinical Encounters</option>
                <option value="GENERATE_DOCUMENT">Document Generation</option>
                <option value="EXPORT_DATA">Data Exports</option>
                <option value="IMPORT_DATA">System Restores</option>
              </select>
           </div>
        </div>
      </div>

      {/* Log List */}
      <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-sm">
         <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse">
               <thead className="bg-slate-50 dark:bg-slate-800/50 border-b border-slate-100 dark:border-slate-800">
                  <tr>
                     <th className="px-6 py-4 text-[10px] font-black text-slate-400 uppercase tracking-widest">Timestamp</th>
                     <th className="px-6 py-4 text-[10px] font-black text-slate-400 uppercase tracking-widest">User</th>
                     <th className="px-6 py-4 text-[10px] font-black text-slate-400 uppercase tracking-widest">Action</th>
                     <th className="px-6 py-4 text-[10px] font-black text-slate-400 uppercase tracking-widest">Details</th>
                     <th className="px-6 py-4 text-[10px] font-black text-slate-400 uppercase tracking-widest text-right">Status</th>
                  </tr>
               </thead>
               <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                  {filteredLogs.map((log) => (
                    <tr key={log.id} className="hover:bg-slate-50/50 dark:hover:bg-slate-800/30 transition-colors">
                       <td className="px-6 py-4">
                          <div className="flex flex-col">
                             <span className="text-xs font-bold text-slate-700 dark:text-slate-300">
                                {new Date(log.timestamp).toLocaleDateString()}
                             </span>
                             <span className="text-[10px] font-mono text-slate-400">
                                {new Date(log.timestamp).toLocaleTimeString()}
                             </span>
                          </div>
                       </td>
                       <td className="px-6 py-4">
                          <div className="flex items-center gap-2">
                             <div className="w-6 h-6 rounded-lg bg-slate-100 dark:bg-slate-800 flex items-center justify-center text-slate-500">
                                <User className="w-3.5 h-3.5" />
                             </div>
                             <div className="flex flex-col">
                                <span className="text-xs font-bold text-slate-900 dark:text-white uppercase truncate max-w-[120px]">
                                   {log.userName}
                                </span>
                                <span className="text-[9px] font-bold text-teal-600 uppercase tracking-tight">
                                   {log.userRole}
                                </span>
                             </div>
                          </div>
                       </td>
                       <td className="px-6 py-4">
                          <span className={`px-2 py-1 rounded-lg text-[9px] font-black uppercase tracking-widest ${getActionColor(log.action)}`}>
                             {log.action.replace('_', ' ')}
                          </span>
                       </td>
                       <td className="px-6 py-4">
                          <p className="text-xs text-slate-600 dark:text-slate-400 line-clamp-1 italic max-w-xs">
                             "{log.details}"
                          </p>
                          {log.entityId && (
                            <span className="text-[9px] font-mono text-slate-400 block mt-0.5">Entity: {log.entityId}</span>
                          )}
                       </td>
                       <td className="px-6 py-4 text-right">
                          <span className={`inline-flex items-center gap-1 text-[9px] font-black uppercase tracking-widest ${log.status === 'success' ? 'text-emerald-600' : 'text-rose-600'}`}>
                             {log.status === 'success' ? 'Verified' : 'Failed'}
                             <Activity className="w-3 h-3" />
                          </span>
                       </td>
                    </tr>
                  ))}
               </tbody>
            </table>
         </div>

         {filteredLogs.length === 0 && (
           <div className="py-20 flex flex-col items-center justify-center text-center space-y-4">
              <div className="w-16 h-16 rounded-full bg-slate-50 dark:bg-slate-800 flex items-center justify-center text-slate-300">
                 <Lock className="w-8 h-8" />
              </div>
              <div className="space-y-1">
                 <p className="text-sm font-black text-slate-900 dark:text-white uppercase">No Audit Entries Found</p>
                 <p className="text-xs text-slate-500 uppercase tracking-widest">Adjust filters or check system configuration</p>
              </div>
           </div>
         )}
      </div>

      {/* Compliance Note */}
      <div className="p-4 rounded-xl bg-slate-950 text-white border border-slate-800 flex items-start gap-4">
         <div className="p-2 rounded-lg bg-teal-600 shrink-0">
            <AlertCircle className="w-4 h-4" />
         </div>
         <div className="space-y-1">
            <p className="text-xs font-black uppercase tracking-widest">MINSANTE Compliance Notice</p>
            <p className="text-[10px] text-slate-400 font-medium leading-relaxed">
               All audit logs are immutable and tamper-evident within the local SQLite engine. These logs are synchronized to the central health ministry database for periodic security review and clinical governance.
            </p>
         </div>
      </div>
    </div>
  );
};
