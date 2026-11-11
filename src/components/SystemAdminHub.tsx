/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR System Administration & SaaS Multi-Tenancy Hub
 * Developed by Opes Health Systems
 */

import React, { useState } from 'react';
import {
  ShieldCheck,
  Building2,
  Cpu,
  Users,
  Settings,
  Database,
  FileText,
  Lock,
  Zap,
  Globe2,
  Activity,
  History,
  AlertTriangle,
  Fingerprint,
  HardDrive,
  RefreshCw,
  MoreVertical,
} from 'lucide-react';
import { 
  Language, 
  UserAccount, 
} from '../types/index.ts';
import { offlineDb, INITIAL_USERS } from '../db/offlineSqlEngine.ts';
import { AuditLogModule } from './AuditLogModule.tsx';
import { Download, Upload, Trash2 } from 'lucide-react';

interface SystemAdminHubProps {
  language: Language;
}

export const SystemAdminHub: React.FC<SystemAdminHubProps> = ({ language }) => {
  const [activeTab, setActiveTab] = useState<'rbac' | 'tenancy' | 'ai' | 'audit' | 'backups'>('rbac');
  const [importStatus, setImportStatus] = useState<string | null>(null);

  const handleDownloadSql = () => {
    const sqlDump = offlineDb.exportSqlDump();
    const blob = new Blob([sqlDump], { type: 'application/sql' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `mobileclinic_database_${new Date().toISOString().split('T')[0]}.sql`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  };

  const handleDownloadJson = () => {
    const jsonDump = offlineDb.exportJson();
    const blob = new Blob([jsonDump], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `mobileclinic_backup_${new Date().toISOString().split('T')[0]}.json`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  };

  const handleFileUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = (event) => {
      const content = event.target?.result as string;
      const success = offlineDb.importJson(content);
      if (success) {
        setImportStatus('System restored successfully! Refreshing...');
        setTimeout(() => window.location.reload(), 1500);
      } else {
        setImportStatus('Failed to restore. Invalid JSON structure.');
      }
    };
    reader.readAsText(file);
  };

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {/* Tab Navigation */}
      <div className="flex items-center gap-4 border-b border-slate-200 dark:border-slate-800 overflow-x-auto whitespace-nowrap">
         {[
           { id: 'rbac', label: 'Fine-Grained RBAC', icon: ShieldCheck },
           { id: 'tenancy', label: 'Facility Multi-Tenancy', icon: Building2 },
           { id: 'ai', label: 'AI Disease Surveillance', icon: Cpu },
           { id: 'audit', label: 'Audit & Compliance', icon: History },
           { id: 'backups', label: 'System Backups', icon: Database },
         ].map(tab => (
           <button 
             key={tab.id}
             onClick={() => setActiveTab(tab.id as any)}
             className={`px-4 py-3 text-xs font-black uppercase tracking-widest transition-all flex items-center gap-2 border-b-2 shrink-0 ${
               activeTab === tab.id ? 'border-teal-600 text-teal-600' : 'border-transparent text-slate-400 hover:text-slate-600'
             }`}
           >
             <tab.icon className="w-4 h-4" />
             {tab.label}
           </button>
         ))}
      </div>

      {activeTab === 'rbac' && (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
           <div className="lg:col-span-2 space-y-4">
              <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-sm">
                 <div className="px-6 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between">
                    <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight">Active System Users</h3>
                    <button className="px-3 py-1.5 rounded-lg bg-teal-600 text-white text-[10px] font-bold uppercase">Invite User</button>
                 </div>
                 <div className="divide-y divide-slate-100 dark:divide-slate-800">
                    {INITIAL_USERS.map(user => (
                      <div key={user.id} className="p-4 flex items-center justify-between hover:bg-slate-50 dark:hover:bg-slate-800/40 transition-colors">
                         <div className="flex items-center gap-3">
                            <div className="w-9 h-9 rounded-xl bg-slate-100 dark:bg-slate-800 flex items-center justify-center text-slate-500">
                               <Fingerprint className="w-4 h-4" />
                            </div>
                            <div>
                               <div className="text-xs font-bold text-slate-900 dark:text-white uppercase tracking-tight">{user.fullName}</div>
                               <div className="text-[10px] text-slate-500 uppercase">{user.email} · <span className="font-bold text-teal-600">{user.role}</span></div>
                            </div>
                         </div>
                         <div className="flex items-center gap-4">
                            <div className="text-right hidden sm:block">
                               <div className="text-[9px] font-bold text-slate-400 uppercase tracking-widest">Permissions</div>
                               <div className="text-[10px] font-medium text-slate-600 dark:text-slate-300">Clinical, Billing, Admin</div>
                            </div>
                            <button className="p-1.5 rounded-lg border border-slate-200 text-slate-400 hover:text-teal-600 transition"><Settings className="w-4 h-4" /></button>
                         </div>
                      </div>
                    ))}
                 </div>
              </div>
           </div>
           <div className="space-y-4">
              <div className="bg-white dark:bg-slate-900 p-6 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm space-y-6">
                 <div className="flex items-center gap-3">
                    <div className="w-10 h-10 rounded-xl bg-teal-600 flex items-center justify-center text-white">
                       <Lock className="w-5 h-5" />
                    </div>
                    <div>
                       <h4 className="text-xs font-black text-slate-900 dark:text-white uppercase tracking-tight">Security Hardening</h4>
                       <p className="text-[10px] text-slate-500 uppercase font-bold tracking-widest">RBAC Policies</p>
                    </div>
                 </div>
                 <div className="space-y-3">
                    {[
                      { label: 'Patient Data Privacy', status: 'Enforced', color: 'text-emerald-600' },
                      { label: 'Financial Write Access', status: 'Admin Only', color: 'text-blue-600' },
                      { label: 'Clinical Note Erasure', status: 'Disabled', color: 'text-rose-600' },
                    ].map((pol, i) => (
                      <div key={i} className="flex items-center justify-between p-3 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-100 dark:border-slate-800">
                         <span className="text-[10px] font-bold text-slate-600 dark:text-slate-300 uppercase tracking-tight">{pol.label}</span>
                         <span className={`text-[9px] font-black uppercase ${pol.color}`}>{pol.status}</span>
                      </div>
                    ))}
                 </div>
              </div>
           </div>
        </div>
      )}

      {activeTab === 'audit' && (
        <AuditLogModule language={language} />
      )}

      {activeTab === 'backups' && (
        <div className="space-y-6">
           <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
              <div className="bg-white dark:bg-slate-900 p-6 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm space-y-6">
                 <div className="flex items-center gap-3">
                    <div className="w-10 h-10 rounded-xl bg-teal-600 flex items-center justify-center text-white shadow-lg">
                       <Download className="w-5 h-5" />
                    </div>
                    <div>
                       <h4 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight">Export System Data</h4>
                       <p className="text-[10px] text-slate-500 uppercase font-bold tracking-widest">Relational SQL & Snapshots</p>
                    </div>
                 </div>
                 
                 <div className="space-y-4">
                    <p className="text-xs text-slate-600 dark:text-slate-400 leading-relaxed">
                       Generate a complete, self-contained Relational SQL dump compatible with any SQLite 3 engine or PostgreSQL 14+ server. 
                    </p>
                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                       <button 
                         onClick={handleDownloadSql}
                         className="flex flex-col items-center justify-center p-4 rounded-xl border border-slate-200 dark:border-slate-800 hover:border-teal-500 bg-slate-50 dark:bg-slate-800/50 transition-all text-center group"
                       >
                          <Database className="w-5 h-5 text-teal-600 mb-2 group-hover:scale-110 transition-transform" />
                          <span className="text-[10px] font-black uppercase tracking-widest text-slate-900 dark:text-white">Relational SQL</span>
                          <span className="text-[8px] text-slate-400 mt-0.5">Full .sql script</span>
                       </button>
                       <button 
                         onClick={handleDownloadJson}
                         className="flex flex-col items-center justify-center p-4 rounded-xl border border-slate-200 dark:border-slate-800 hover:border-blue-500 bg-slate-50 dark:bg-slate-800/50 transition-all text-center group"
                       >
                          <FileText className="w-5 h-5 text-blue-600 mb-2 group-hover:scale-110 transition-transform" />
                          <span className="text-[10px] font-black uppercase tracking-widest text-slate-900 dark:text-white">Portable Snap</span>
                          <span className="text-[8px] text-slate-400 mt-0.5">Full .json backup</span>
                       </button>
                    </div>
                 </div>
              </div>

              <div className="bg-white dark:bg-slate-900 p-6 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm space-y-6">
                 <div className="flex items-center gap-3">
                    <div className="w-10 h-10 rounded-xl bg-amber-500 flex items-center justify-center text-white shadow-lg">
                       <Upload className="w-5 h-5" />
                    </div>
                    <div>
                       <h4 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight">System Restoration</h4>
                       <p className="text-[10px] text-slate-500 uppercase font-bold tracking-widest">Verified Backup Upload</p>
                    </div>
                 </div>

                 <div className="space-y-4">
                    <p className="text-xs text-slate-600 dark:text-slate-400 leading-relaxed italic">
                       WARNING: Restoring from a backup will overwrite ALL current local SQLite data. This action is irreversible.
                    </p>
                    
                    <label className="flex flex-col items-center justify-center p-6 border-2 border-dashed border-slate-200 dark:border-slate-800 rounded-2xl hover:border-amber-500 transition-colors cursor-pointer bg-slate-50/50 dark:bg-slate-800/30">
                       <Upload className="w-6 h-6 text-slate-400 mb-2" />
                       <span className="text-[10px] font-black uppercase tracking-widest text-slate-700 dark:text-slate-300">Upload Backup (.json)</span>
                       <input 
                         type="file" 
                         accept=".json" 
                         className="hidden" 
                         onChange={handleFileUpload}
                       />
                    </label>

                    {importStatus && (
                      <p className="text-[10px] font-bold text-amber-600 text-center animate-pulse">{importStatus}</p>
                    )}
                 </div>
              </div>
           </div>

           <div className="p-4 rounded-xl bg-rose-50 dark:bg-rose-950/20 border border-rose-200 dark:border-rose-800 flex items-center justify-between">
              <div className="flex items-center gap-3">
                 <Trash2 className="w-4 h-4 text-rose-600" />
                 <span className="text-[10px] font-bold text-rose-900 dark:text-rose-100 uppercase tracking-widest">Dangerous Area: Purge Local SQLite Engine</span>
              </div>
              <button 
                onClick={() => {
                  if (confirm('Irreversible Action: Are you sure you want to WIPE all local data?')) {
                    localStorage.clear();
                    window.location.reload();
                  }
                }}
                className="px-4 py-1.5 rounded-lg bg-rose-600 text-white text-[9px] font-black uppercase tracking-widest shadow-lg shadow-rose-500/20"
              >
                Factory Reset
              </button>
           </div>
        </div>
      )}

      {activeTab === 'ai' && (
        <div className="space-y-6">
           <div className="bg-slate-950 text-white rounded-2xl border border-slate-800 p-8 flex flex-col items-center text-center space-y-6 relative overflow-hidden">
              <div className="absolute top-0 left-0 w-full h-full opacity-10 pointer-events-none">
                 <Zap className="w-full h-full text-teal-400" />
              </div>
              <div className="w-20 h-20 rounded-3xl bg-teal-600 flex items-center justify-center shadow-2xl shadow-teal-500/20 animate-pulse">
                 <Cpu className="w-10 h-10 text-white" />
              </div>
              <div className="space-y-2">
                 <h2 className="text-2xl font-black uppercase tracking-tighter italic">AI-Driven Disease Surveillance</h2>
                 <p className="text-sm text-teal-100 max-w-xl mx-auto opacity-70">
                   Leveraging field coordinate density and clinical diagnoses to automatically detect emerging epidemic hotspots in real-time.
                 </p>
              </div>
              <div className="grid grid-cols-1 md:grid-cols-3 gap-8 w-full max-w-4xl pt-4">
                 <div className="space-y-1">
                    <span className="text-[10px] font-bold text-teal-400 uppercase tracking-widest">Model Status</span>
                    <div className="text-xl font-black uppercase">Operational</div>
                 </div>
                 <div className="space-y-1">
                    <span className="text-[10px] font-bold text-teal-400 uppercase tracking-widest">Hotspots Detected</span>
                    <div className="text-xl font-black uppercase text-amber-400">1 (Far North)</div>
                 </div>
                 <div className="space-y-1">
                    <span className="text-[10px] font-bold text-teal-400 uppercase tracking-widest">Confidence</span>
                    <div className="text-xl font-black uppercase">94.2%</div>
                 </div>
              </div>
              <button className="px-8 py-3 rounded-2xl bg-white text-slate-950 text-xs font-black uppercase tracking-tight shadow-xl hover:scale-105 transition-transform">
                 Generate Heatmap Analysis
              </button>
           </div>
        </div>
      )}

      {activeTab === 'tenancy' && (
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-8 text-center space-y-4">
           <div className="w-16 h-16 rounded-full bg-slate-100 dark:bg-slate-800 flex items-center justify-center mx-auto text-slate-400">
              <Building2 className="w-8 h-8" />
           </div>
           <h3 className="text-lg font-black text-slate-900 dark:text-white uppercase tracking-tight">Facility Partitioning (SaaS Mode)</h3>
           <p className="text-xs text-slate-500 max-w-md mx-auto">Configure individual facility boundaries (CSI, CMA, District) and manage bi-directional synchronization rules with the National Data Hub.</p>
           <div className="pt-4 flex items-center justify-center gap-4">
              <button className="px-6 py-2 rounded-xl border border-slate-200 text-[10px] font-bold uppercase tracking-tight">Manage Nodes</button>
              <button className="px-6 py-2 rounded-xl bg-slate-900 text-white dark:bg-white dark:text-slate-900 text-[10px] font-bold uppercase tracking-tight">Configuration</button>
           </div>
        </div>
      )}
    </div>
  );
};
