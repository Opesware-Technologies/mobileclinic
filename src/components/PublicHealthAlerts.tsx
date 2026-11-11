/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR Public Health Alerts & National Surveillance Module
 * Developed by Opes Health Systems
 */

import React, { useMemo } from 'react';
import {
  BellRing,
  AlertTriangle,
  Info,
  Calendar,
  ShieldAlert,
  ArrowRight,
  Zap,
  Globe2,
  Syringe,
  Megaphone,
} from 'lucide-react';
import { Language, PublicHealthAlert } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';

interface PublicHealthAlertsProps {
  language: Language;
}

export const PublicHealthAlerts: React.FC<PublicHealthAlertsProps> = ({ language }) => {
  const alerts = offlineDb.getPublicHealthAlerts();

  const sortedAlerts = useMemo(() => {
    return [...alerts].sort((a, b) => 
      new Date(b.publishedDate).getTime() - new Date(a.publishedDate).getTime()
    );
  }, [alerts]);

  const criticalAlertsCount = alerts.filter(a => a.severity === 'critical').length;

  return (
    <div className="space-y-6">
      {/* Critical Status Header */}
      <div className={`p-5 rounded-2xl border flex items-center justify-between shadow-sm overflow-hidden relative ${
        criticalAlertsCount > 0 
          ? 'bg-rose-50 dark:bg-rose-950/20 border-rose-200 dark:border-rose-800 text-rose-900 dark:text-rose-100' 
          : 'bg-teal-50 dark:bg-teal-950/20 border-teal-200 dark:border-teal-800 text-teal-900 dark:text-teal-100'
      }`}>
        <div className="absolute top-0 right-0 w-32 h-32 opacity-10 pointer-events-none translate-x-10 -translate-y-10">
           <BellRing className="w-full h-full" />
        </div>
        
        <div className="flex items-center gap-4 relative z-10">
           <div className={`w-12 h-12 rounded-2xl flex items-center justify-center shadow-lg ${
             criticalAlertsCount > 0 ? 'bg-rose-600 text-white' : 'bg-teal-600 text-white'
           }`}>
             <Megaphone className="w-6 h-6" />
           </div>
           <div>
              <h2 className="text-lg font-black uppercase tracking-tight italic">National Health Surveillance Hub</h2>
              <p className="text-xs opacity-70 font-bold uppercase tracking-widest">
                {criticalAlertsCount > 0 
                  ? `${criticalAlertsCount} Critical Active Outbreak Alerts` 
                  : 'All Regional Surveillance Indicators Nominal'}
              </p>
           </div>
        </div>

        <div className="hidden md:flex items-center gap-2 px-4 py-1.5 rounded-full bg-white/50 dark:bg-black/20 border border-current/10 font-mono text-[10px] font-bold">
           <Globe2 className="w-3 h-3" />
           SYNCED WITH MINSANTE COUSP
        </div>
      </div>

      {/* Alerts Grid */}
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
        {sortedAlerts.map((alert) => {
          let categoryIcon = Info;
          let severityColor = 'bg-slate-100 text-slate-600';
          
          if (alert.category === 'epidemic') {
            categoryIcon = AlertTriangle;
          } else if (alert.category === 'vaccination') {
            categoryIcon = Syringe;
          }

          if (alert.severity === 'critical') severityColor = 'bg-rose-600 text-white shadow-rose-500/20';
          else if (alert.severity === 'high') severityColor = 'bg-amber-500 text-white shadow-amber-500/20';
          else if (alert.severity === 'medium') severityColor = 'bg-blue-600 text-white shadow-blue-500/20';
          else severityColor = 'bg-teal-600 text-white shadow-teal-500/20';

          return (
            <div key={alert.id} className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-sm flex flex-col group hover:border-teal-400 transition-colors">
              <div className="p-5 flex-1 space-y-4">
                 <div className="flex items-center justify-between">
                    <span className={`px-2 py-0.5 rounded-full text-[9px] font-black uppercase tracking-widest shadow-lg ${severityColor}`}>
                       {alert.severity}
                    </span>
                    <span className="text-[10px] font-mono font-bold text-slate-400 uppercase">{alert.publishedDate}</span>
                 </div>

                 <div className="flex items-start gap-3">
                    <div className={`p-2 rounded-xl shrink-0 ${
                      alert.severity === 'critical' ? 'bg-rose-50 dark:bg-rose-950 text-rose-600' : 'bg-slate-50 dark:bg-slate-800 text-slate-400'
                    }`}>
                       {React.createElement(categoryIcon, { className: "w-4 h-4" })}
                    </div>
                    <div>
                       <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight leading-tight">
                         {alert.title}
                       </h3>
                       <p className="text-[10px] text-teal-600 dark:text-teal-400 font-bold uppercase tracking-widest mt-1">
                          Region: {alert.region || 'National'}
                       </p>
                    </div>
                 </div>

                 <p className="text-xs text-slate-600 dark:text-slate-400 leading-relaxed italic">
                    "{alert.description}"
                 </p>

                 {alert.actionRequired && (
                   <div className="p-3 bg-slate-50 dark:bg-slate-800/50 rounded-xl border border-slate-100 dark:border-slate-800 space-y-1">
                      <span className="text-[9px] font-bold text-slate-400 uppercase tracking-widest flex items-center gap-1">
                         <Zap className="w-2.5 h-2.5 text-amber-500" />
                         Clinical Action Required:
                      </span>
                      <p className="text-[11px] font-medium text-slate-700 dark:text-slate-300 leading-tight">
                         {alert.actionRequired}
                      </p>
                   </div>
                 )}
              </div>
              
              <div className="px-5 py-3 border-t border-slate-50 dark:border-slate-800 bg-slate-50/30 dark:bg-slate-800/30 flex items-center justify-between">
                 <button className="text-[10px] font-black uppercase tracking-widest text-teal-600 hover:text-teal-700 transition-colors flex items-center gap-1">
                    Full Protocol Detail
                    <ArrowRight className="w-3 h-3" />
                 </button>
                 {alert.severity === 'critical' && (
                    <div className="flex items-center gap-1 text-rose-600 animate-pulse">
                       <ShieldAlert className="w-3 h-3" />
                       <span className="text-[9px] font-black uppercase">Mandatory Response</span>
                    </div>
                 )}
              </div>
            </div>
          );
        })}
      </div>

      {/* Calendar Strip Placeholder */}
      <div className="bg-slate-900 text-white rounded-2xl p-6 border border-slate-800 shadow-xl relative overflow-hidden">
         <div className="absolute bottom-0 right-0 w-64 h-64 opacity-5 pointer-events-none translate-x-20 translate-y-20">
            <Calendar className="w-full h-full" />
         </div>
         <div className="flex flex-col md:flex-row md:items-center justify-between gap-6 relative z-10">
            <div className="space-y-1">
               <h3 className="text-base font-black uppercase tracking-tight italic flex items-center gap-2">
                  <Calendar className="w-5 h-5 text-teal-400" />
                  Upcoming National Vaccination Campaigns
               </h3>
               <p className="text-xs text-slate-400 font-medium">Ensure your mobile unit inventory reflects these upcoming logistics requirements.</p>
            </div>
            <div className="flex gap-4 overflow-x-auto pb-2">
               {[
                 { date: 'NOV 15-20', title: 'Polio Phase 2', region: 'National' },
                 { date: 'DEC 05-10', title: 'Yellow Fever', region: 'Littoral/Centre' },
                 { date: 'JAN 12-18', title: 'Meningitis A', region: 'Far North' },
               ].map((camp, i) => (
                 <div key={i} className="p-3 rounded-xl bg-white/5 border border-white/10 shrink-0 w-40 space-y-1">
                    <span className="text-[10px] font-black text-teal-400 uppercase tracking-widest">{camp.date}</span>
                    <div className="text-xs font-bold uppercase truncate">{camp.title}</div>
                    <div className="text-[9px] text-slate-500 uppercase">{camp.region}</div>
                 </div>
               ))}
            </div>
         </div>
      </div>
    </div>
  );
};
