/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR Inpatient Department (IPD) & Ward Management
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import {
  Bed,
  Users,
  Building2,
  Plus,
  Search,
  CheckCircle2,
  Clock,
  AlertCircle,
  Stethoscope,
  LogOut,
  ClipboardList,
  MoreVertical,
  Activity,
  History,
} from 'lucide-react';
import { 
  Language, 
  Ward, 
  Bed as BedType, 
  InpatientAdmission, 
  Patient 
} from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';

interface InpatientWardManagerProps {
  language: Language;
}

export const InpatientWardManager: React.FC<InpatientWardManagerProps> = ({ language }) => {
  const wards = offlineDb.getWards();
  const beds = offlineDb.getBeds();
  const admissions = offlineDb.getAdmissions();
  const patients = offlineDb.getPatients();

  const [selectedWardId, setSelectedWardId] = useState<string>(wards[0]?.id || 'all');
  const [searchQuery, setSearchQuery] = useState('');

  const activeAdmissions = useMemo(() => 
    admissions.filter(a => a.status === 'admitted'), [admissions]);

  const filteredWards = useMemo(() => {
    if (selectedWardId === 'all') return wards;
    return wards.filter(w => w.id === selectedWardId);
  }, [wards, selectedWardId]);

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {/* Ward Status Overview */}
      <div className="grid grid-cols-1 md:grid-cols-4 gap-4">
        <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm">
          <div className="flex items-center justify-between mb-2">
            <span className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">Total Inpatients</span>
            <Users className="w-4 h-4 text-teal-500" />
          </div>
          <span className="text-2xl font-black text-slate-900 dark:text-white">{activeAdmissions.length}</span>
        </div>

        <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm">
          <div className="flex items-center justify-between mb-2">
            <span className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">Available Beds</span>
            <Bed className="w-4 h-4 text-emerald-500" />
          </div>
          <span className="text-2xl font-black text-slate-900 dark:text-white">
            {beds.filter(b => b.status === 'available').length}
          </span>
        </div>

        <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm">
          <div className="flex items-center justify-between mb-2">
            <span className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">Critical / ICU</span>
            <AlertCircle className="w-4 h-4 text-rose-500" />
          </div>
          <span className="text-2xl font-black text-slate-900 dark:text-white">0</span>
        </div>

        <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm">
          <div className="flex items-center justify-between mb-2">
            <span className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">Waiting for Cleaning</span>
            <Clock className="w-4 h-4 text-amber-500" />
          </div>
          <span className="text-2xl font-black text-slate-900 dark:text-white">
            {beds.filter(b => b.status === 'cleaning').length}
          </span>
        </div>
      </div>

      {/* Ward Management Layout */}
      <div className="flex flex-col lg:flex-row gap-6">
        {/* Left: Ward Selection & Patient Search */}
        <div className="w-full lg:w-80 space-y-4 shrink-0">
          <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm space-y-4">
            <h3 className="text-xs font-bold text-slate-400 uppercase tracking-widest">Ward Directory</h3>
            <div className="space-y-1">
              <button 
                onClick={() => setSelectedWardId('all')}
                className={`w-full text-left px-3 py-2 rounded-xl text-xs font-bold transition flex items-center justify-between ${
                  selectedWardId === 'all' ? 'bg-teal-600 text-white shadow-md' : 'text-slate-600 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800'
                }`}
              >
                <span>All Wards</span>
                <Building2 className="w-3.5 h-3.5 opacity-60" />
              </button>
              {wards.map(w => (
                <button 
                  key={w.id}
                  onClick={() => setSelectedWardId(w.id)}
                  className={`w-full text-left px-3 py-2 rounded-xl text-xs font-bold transition flex items-center justify-between ${
                    selectedWardId === w.id ? 'bg-teal-600 text-white shadow-md' : 'text-slate-600 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800'
                  }`}
                >
                  <span className="truncate">{w.name}</span>
                  <span className="text-[9px] font-mono px-1.5 py-0.5 rounded-full bg-white/20 ml-2">
                    {beds.filter(b => b.wardId === w.id && b.status === 'occupied').length}/{w.capacity}
                  </span>
                </button>
              ))}
            </div>
          </div>

          <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm space-y-4">
            <h3 className="text-xs font-bold text-slate-400 uppercase tracking-widest">New Admission</h3>
            <p className="text-[11px] text-slate-500 italic">Select an available bed from the ward map to admit a patient.</p>
            <button className="w-full py-2 rounded-xl bg-slate-900 text-white dark:bg-white dark:text-slate-900 text-[10px] font-black uppercase tracking-tight shadow-sm hover:scale-[1.02] transition-transform">
              Quick Admit Workflow
            </button>
          </div>
        </div>

        {/* Right: Ward Map & Bed Grid */}
        <div className="flex-1 space-y-6">
          {filteredWards.map(ward => {
            const wardBeds = beds.filter(b => b.wardId === ward.id);
            return (
              <div key={ward.id} className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-sm">
                <div className="px-6 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between bg-slate-50/50 dark:bg-slate-800/30">
                  <div className="flex items-center gap-3">
                    <div className="w-8 h-8 rounded-xl bg-teal-600 flex items-center justify-center text-white">
                      <Building2 className="w-4 h-4" />
                    </div>
                    <div>
                      <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight">{ward.name}</h3>
                      <span className="text-[10px] text-slate-400 font-bold uppercase tracking-widest">{ward.category} · {ward.capacity} Beds</span>
                    </div>
                  </div>
                  <div className="flex items-center gap-2 text-[10px] font-bold text-slate-400 uppercase">
                    <div className="w-2 h-2 rounded-full bg-emerald-500"></div> 
                    <span>{wardBeds.filter(b => b.status === 'available').length} Free</span>
                  </div>
                </div>

                <div className="p-6 grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 gap-4">
                  {wardBeds.map(bed => {
                    const admission = admissions.find(a => a.id === bed.currentAdmissionId);
                    return (
                      <div 
                        key={bed.id}
                        className={`p-3 rounded-2xl border transition-all cursor-pointer group ${
                          bed.status === 'occupied' ? 'bg-teal-50 dark:bg-teal-950/40 border-teal-200 dark:border-teal-800 shadow-sm' :
                          bed.status === 'available' ? 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-800 hover:border-teal-400' :
                          'bg-amber-50 dark:bg-amber-950/40 border-amber-200 dark:border-amber-800 opacity-80'
                        }`}
                      >
                        <div className="flex items-center justify-between mb-3">
                          <span className={`text-[10px] font-mono font-bold uppercase ${bed.status === 'occupied' ? 'text-teal-600' : 'text-slate-400'}`}>
                            {bed.label}
                          </span>
                          <Bed className={`w-3.5 h-3.5 ${bed.status === 'occupied' ? 'text-teal-600' : 'text-slate-300'}`} />
                        </div>

                        {bed.status === 'occupied' && admission ? (
                          <div className="space-y-2">
                            <div className="text-[10px] font-black text-slate-900 dark:text-white uppercase truncate" title={admission.patientName}>
                              {admission.patientName}
                            </div>
                            <div className="flex items-center gap-1 text-[9px] text-slate-500 font-medium">
                              <Activity className="w-2.5 h-2.5" />
                              <span className="truncate">{admission.provisionalDiagnosis}</span>
                            </div>
                            <div className="pt-2 border-t border-teal-100 dark:border-teal-900 flex items-center justify-between">
                               <button className="p-1 rounded-md hover:bg-teal-100 dark:hover:bg-teal-900 text-teal-600 transition">
                                 <ClipboardList className="w-3 h-3" />
                               </button>
                               <button className="p-1 rounded-md hover:bg-teal-100 dark:hover:bg-teal-900 text-teal-600 transition">
                                 <Stethoscope className="w-3 h-3" />
                               </button>
                               <button className="p-1 rounded-md hover:bg-rose-100 text-rose-600 transition">
                                 <LogOut className="w-3 h-3" />
                               </button>
                            </div>
                          </div>
                        ) : (
                          <div className="py-4 text-center">
                            <span className="text-[9px] font-bold text-slate-400 uppercase tracking-widest group-hover:text-teal-600 transition-colors">
                              {bed.status === 'available' ? 'Assign Bed' : 'Cleaning...'}
                            </span>
                          </div>
                        )}
                      </div>
                    );
                  })}
                </div>
              </div>
            );
          })}
        </div>
      </div>
    </div>
  );
};
