/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR Specialized Clinics Hub (ANC, HIV/ART, TB)
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import {
  Baby,
  Activity,
  Calendar,
  History,
  ShieldAlert,
  Search,
  Filter,
  Plus,
  Stethoscope,
  Heart,
  Droplet,
  ChevronRight,
  TrendingUp,
  FileText,
  Clock,
  Dna,
} from 'lucide-react';
import { 
  Language, 
  PregnancyRecord, 
  HIVProgramRecord, 
  Patient 
} from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';

interface SpecializedClinicsProps {
  language: Language;
}

type ProgramType = 'anc' | 'hiv' | 'tb';

export const SpecializedClinics: React.FC<SpecializedClinicsProps> = ({ language }) => {
  const [activeProgram, setActiveProgram] = useState<ProgramType>('anc');
  const [searchQuery, setSearchQuery] = useState('');

  const pregnancies = offlineDb.getPregnancyRecords();
  const hivRecords = offlineDb.getHivRecords();
  const patients = offlineDb.getPatients();

  const currentProgramData = useMemo(() => {
    if (activeProgram === 'anc') return pregnancies;
    if (activeProgram === 'hiv') return hivRecords;
    return []; // TB mock
  }, [activeProgram, pregnancies, hivRecords]);

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {/* Program Navigation Header */}
      <div className="flex flex-wrap items-center gap-2 border-b border-slate-200 dark:border-slate-800 pb-px">
        {[
          { id: 'anc', label: 'Antenatal Care (ANC)', icon: Baby, color: 'text-rose-500' },
          { id: 'hiv', label: 'HIV/ART Program', icon: Dna, color: 'text-rose-600' },
          { id: 'tb', label: 'Tuberculosis (TB)', icon: Activity, color: 'text-amber-600' },
        ].map(prog => {
          const Icon = prog.icon;
          const isActive = activeProgram === prog.id;
          return (
            <button
              key={prog.id}
              onClick={() => setActiveProgram(prog.id as ProgramType)}
              className={`px-4 py-2 border-b-2 font-bold text-xs uppercase tracking-tight flex items-center gap-2 transition-all cursor-pointer ${
                isActive ? 'border-teal-600 text-teal-600' : 'border-transparent text-slate-500 hover:text-slate-800'
              }`}
            >
              <Icon className={`w-4 h-4 ${isActive ? 'text-teal-600' : prog.color}`} />
              {prog.label}
            </button>
          );
        })}
      </div>

      <div className="flex flex-col lg:flex-row gap-6">
        {/* Statistics Bar */}
        <div className="w-full lg:w-72 space-y-4">
           <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm space-y-4">
              <h3 className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">Program Metrics</h3>
              <div className="space-y-4">
                <div className="flex items-center justify-between">
                  <span className="text-xs text-slate-500 font-medium">Active Patients</span>
                  <span className="text-sm font-black text-slate-900 dark:text-white">{currentProgramData.length}</span>
                </div>
                <div className="flex items-center justify-between">
                  <span className="text-xs text-slate-500 font-medium">Monthly Intake</span>
                  <span className="text-sm font-black text-slate-900 dark:text-white">12</span>
                </div>
                <div className="flex items-center justify-between">
                  <span className="text-xs text-slate-500 font-medium">Missed Appts</span>
                  <span className="text-sm font-black text-rose-600">2</span>
                </div>
              </div>
              <button className="w-full py-2 bg-teal-600 hover:bg-teal-700 text-white rounded-xl text-[10px] font-black uppercase tracking-tight transition-colors flex items-center justify-center gap-2">
                 <Plus className="w-3.5 h-3.5" />
                 Enroll New Patient
              </button>
           </div>

           <div className="bg-slate-900 text-white p-5 rounded-2xl border border-slate-800 shadow-sm space-y-4">
              <h3 className="text-[10px] font-bold text-slate-500 uppercase tracking-widest">National Protocols</h3>
              <div className="space-y-2">
                <div className="p-2 rounded-lg bg-white/5 border border-white/10 flex items-center gap-2 cursor-pointer hover:bg-white/10 transition-colors">
                   <FileText className="w-3.5 h-3.5 text-teal-400" />
                   <span className="text-[10px] font-bold uppercase tracking-tight">MINSANTE ANC v2.4</span>
                </div>
                <div className="p-2 rounded-lg bg-white/5 border border-white/10 flex items-center gap-2 cursor-pointer hover:bg-white/10 transition-colors">
                   <FileText className="w-3.5 h-3.5 text-teal-400" />
                   <span className="text-[10px] font-bold uppercase tracking-tight">ART Eligibility Rules</span>
                </div>
              </div>
           </div>
        </div>

        {/* Main List Area */}
        <div className="flex-1 space-y-4">
           <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-sm">
             <div className="px-6 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between">
                <div className="flex items-center gap-2">
                   <div className="relative">
                      <Search className="w-3.5 h-3.5 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                      <input 
                        type="text"
                        placeholder="Search enrolled patients..."
                        className="pl-9 pr-4 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs focus:ring-1 focus:ring-teal-500 outline-none w-64"
                      />
                   </div>
                </div>
                <button className="flex items-center gap-1.5 text-xs font-bold text-slate-500 hover:text-slate-900 transition-colors">
                   <Filter className="w-3.5 h-3.5" />
                   Filter Registry
                </button>
             </div>

             <div className="divide-y divide-slate-100 dark:divide-slate-800">
                {currentProgramData.map((record: any) => {
                  const pat = patients.find(p => p.id === record.patientId);
                  return (
                    <div key={record.id} className="p-5 hover:bg-slate-50 dark:hover:bg-slate-800/40 transition-colors flex flex-col md:flex-row md:items-center justify-between gap-4">
                      <div className="flex items-center gap-4">
                        <div className="w-10 h-10 rounded-xl bg-teal-50 dark:bg-teal-950 flex items-center justify-center text-teal-600 font-black text-sm">
                           {pat?.fullName.charAt(0)}
                        </div>
                        <div>
                          <h4 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight">{pat?.fullName}</h4>
                          <div className="flex items-center gap-2 mt-0.5">
                             <span className="text-[10px] font-mono font-bold text-slate-400 uppercase tracking-widest">{pat?.clinicNumber}</span>
                             <span className="text-[10px] text-slate-300">·</span>
                             <span className="text-[10px] font-bold text-teal-600 uppercase">{activeProgram === 'anc' ? 'G2 P1' : record.regimen}</span>
                          </div>
                        </div>
                      </div>

                      <div className="grid grid-cols-2 md:grid-cols-3 gap-8">
                         {activeProgram === 'anc' ? (
                           <>
                             <div>
                               <span className="text-[9px] font-bold text-slate-400 uppercase block">EDD (Est. Delivery)</span>
                               <span className="text-xs font-bold text-slate-700 dark:text-slate-300">2027-04-15</span>
                             </div>
                             <div>
                               <span className="text-[9px] font-bold text-slate-400 uppercase block">Status</span>
                               <span className="text-[10px] font-black text-emerald-600 uppercase">Low Risk</span>
                             </div>
                           </>
                         ) : (
                           <>
                             <div>
                               <span className="text-[9px] font-bold text-slate-400 uppercase block">Viral Load</span>
                               <span className="text-xs font-bold text-slate-700 dark:text-slate-300">{record.latestViralLoad} c/ml</span>
                             </div>
                             <div>
                               <span className="text-[9px] font-bold text-slate-400 uppercase block">Adherence</span>
                               <span className="text-[10px] font-black text-emerald-600 uppercase">Good (98%)</span>
                             </div>
                           </>
                         )}
                         <div className="flex items-center justify-end">
                            <button className="flex items-center gap-1 px-3 py-1.5 rounded-xl border border-slate-200 dark:border-slate-700 text-[10px] font-black uppercase tracking-tight text-slate-600 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800 transition shadow-sm">
                               Patient Hub
                               <ChevronRight className="w-3 h-3" />
                            </button>
                         </div>
                      </div>
                    </div>
                  );
                })}
             </div>
           </div>

           {/* Program Timeline Summary */}
           <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-sm space-y-6">
              <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight flex items-center gap-2">
                 <History className="w-4 h-4 text-teal-600" />
                 Recent Program Activities
              </h3>
              <div className="space-y-6 relative">
                 <div className="absolute left-2.5 top-2 bottom-2 w-0.5 bg-slate-100 dark:bg-slate-800"></div>
                 {[
                   { date: '2026-11-10', title: 'Viral Load Result Logged', sub: 'Patient P-102 (Suppressed)', type: 'lab' },
                   { date: '2026-11-09', title: 'ANC Follow-up Visit', sub: 'Patient P-101 (Normal findings)', type: 'visit' },
                   { date: '2026-11-08', title: 'New Program Enrollment', sub: 'Patient P-104 enrolled in TB DOTS', type: 'enrol' },
                 ].map((act, i) => (
                   <div key={i} className="relative pl-10">
                      <div className="absolute left-0 top-1 w-5 h-5 rounded-full bg-teal-500 border-4 border-white dark:border-slate-900 shadow-sm"></div>
                      <div className="flex items-baseline justify-between gap-4">
                         <h5 className="text-xs font-bold text-slate-900 dark:text-white uppercase tracking-tight">{act.title}</h5>
                         <span className="text-[10px] font-mono text-slate-400 font-bold">{act.date}</span>
                      </div>
                      <p className="text-[11px] text-slate-500 mt-0.5">{act.sub}</p>
                   </div>
                 ))}
              </div>
           </div>
        </div>
      </div>
    </div>
  );
};
