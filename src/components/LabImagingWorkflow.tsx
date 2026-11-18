/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Lab (LIS) & Radiology (Imaging) Workflow
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import {
  TestTube2,
  Image as ImageIcon,
  Activity,
  History,
  Search,
  Filter,
  Plus,
  ArrowRight,
  CheckCircle2,
  Clock,
  AlertCircle,
  FileCode,
  Download,
  Eye,
  Maximize2,
  Droplet,
  Beaker,
} from 'lucide-react';
import { 
  Language, 
  LabSpecimen, 
  RadiologyStudy, 
  Patient 
} from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useDiagnosticsSource } from '../api/diagnosticsSource';

interface LabImagingWorkflowProps {
  language: Language;
}

export const LabImagingWorkflow: React.FC<LabImagingWorkflowProps> = ({ language }) => {
  const [activeTab, setActiveTab] = useState<'lab' | 'radiology'>('lab');
  
  // DataSource switch: flag api.diagnostics OFF => offline rows exactly as before; read errors show a banner and the offline copy.
  const source = useDiagnosticsSource();
  const radiologyStudies: Array<ReturnType<typeof offlineDb.getRadiologyStudies>[number] & { patientName?: string }> = source.radiologyStudies ?? offlineDb.getRadiologyStudies();
  const patients = source.mode === 'api' ? [] : offlineDb.getPatients();

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {source.loadError && (
        <div role="alert" className="p-3 rounded-lg bg-amber-50 text-amber-800 border border-amber-200 text-xs font-semibold">
          Could not load radiology data from the server ({source.loadError}). Showing the offline copy, which may be out of date.
        </div>
      )}
      {/* Tab Switcher */}
      <div className="flex items-center gap-4 border-b border-slate-200 dark:border-slate-800">
         <button 
           onClick={() => setActiveTab('lab')}
           className={`px-4 py-3 text-xs font-black uppercase tracking-widest transition-all flex items-center gap-2 border-b-2 ${
             activeTab === 'lab' ? 'border-teal-600 text-teal-600' : 'border-transparent text-slate-400 hover:text-slate-600'
           }`}
         >
           <Beaker className="w-4 h-4" />
           Laboratory (LIS)
         </button>
         <button 
           onClick={() => setActiveTab('radiology')}
           className={`px-4 py-3 text-xs font-black uppercase tracking-widest transition-all flex items-center gap-2 border-b-2 ${
             activeTab === 'radiology' ? 'border-teal-600 text-teal-600' : 'border-transparent text-slate-400 hover:text-slate-600'
           }`}
         >
           <ImageIcon className="w-4 h-4" />
           Radiology & Imaging
         </button>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        {/* Statistics & Orders Bar */}
        <div className="lg:col-span-1 space-y-6">
           <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm space-y-4">
              <h3 className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                {activeTab === 'lab' ? 'Lab Queue' : 'Radiology Queue'}
              </h3>
              <div className="space-y-4">
                <div className="flex items-center justify-between p-3 bg-amber-50 dark:bg-amber-950/30 border border-amber-100 dark:border-amber-900/50 rounded-xl">
                  <div className="flex items-center gap-3">
                    <Clock className="w-4 h-4 text-amber-600" />
                    <span className="text-xs font-bold text-amber-900 dark:text-amber-200">Pending Results</span>
                  </div>
                  <span className="text-sm font-black text-amber-900 dark:text-amber-200">4</span>
                </div>
                <div className="flex items-center justify-between p-3 bg-teal-50 dark:bg-teal-950/30 border border-teal-100 dark:border-teal-900/50 rounded-xl">
                  <div className="flex items-center gap-3">
                    <CheckCircle2 className="w-4 h-4 text-teal-600" />
                    <span className="text-xs font-bold text-teal-900 dark:text-teal-200">Completed Today</span>
                  </div>
                  <span className="text-sm font-black text-teal-900 dark:text-teal-200">12</span>
                </div>
              </div>
              <button className="w-full py-2.5 bg-slate-900 text-white dark:bg-white dark:text-slate-900 rounded-xl text-[10px] font-black uppercase tracking-tight transition-transform active:scale-95 flex items-center justify-center gap-2">
                 <Plus className="w-3.5 h-3.5" />
                 New {activeTab === 'lab' ? 'Specimen' : 'Imaging Order'}
              </button>
           </div>

           <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm space-y-4">
              <h3 className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">Facility Equipment</h3>
              <div className="space-y-2">
                <div className="flex items-center justify-between p-2 rounded-lg bg-slate-50 dark:bg-slate-800/50 border border-slate-100 dark:border-slate-800">
                   <span className="text-[10px] font-bold text-slate-700 dark:text-slate-300">GeneXpert System</span>
                   <span className="w-2 h-2 rounded-full bg-emerald-500"></span>
                </div>
                <div className="flex items-center justify-between p-2 rounded-lg bg-slate-50 dark:bg-slate-800/50 border border-slate-100 dark:border-slate-800">
                   <span className="text-[10px] font-bold text-slate-700 dark:text-slate-300">Portable Ultrasound</span>
                   <span className="w-2 h-2 rounded-full bg-emerald-500"></span>
                </div>
              </div>
           </div>
        </div>

        {/* Worklist Area */}
        <div className="lg:col-span-2 space-y-4">
           {activeTab === 'lab' ? (
             <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-sm">
                <div className="px-6 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between">
                   <h4 className="text-xs font-black text-slate-900 dark:text-white uppercase tracking-tight">Active Lab Worklist</h4>
                   <div className="flex items-center gap-2">
                      <Search className="w-3.5 h-3.5 text-slate-400" />
                      <input type="text" placeholder="Accession #" className="text-[10px] bg-transparent outline-none w-32 font-mono uppercase" />
                   </div>
                </div>
                <div className="divide-y divide-slate-100 dark:divide-slate-800">
                   {[
                     { id: 'LAB-221', pat: 'Suzanne Ngo', test: 'NFS / Hémogramme', status: 'processing', priority: 'routine' },
                     { id: 'LAB-222', pat: 'Jean-Paul Etoa', test: 'Glycémie HbA1c', status: 'received', priority: 'urgent' },
                     { id: 'LAB-223', pat: 'Aissatou Oumarou', test: 'Goutte Épaisse (TDR)', status: 'processing', priority: 'urgent' },
                   ].map(lab => (
                     <div key={lab.id} className="p-4 hover:bg-slate-50 dark:hover:bg-slate-800/40 transition-colors flex items-center justify-between">
                        <div className="flex items-center gap-4">
                           <div className="p-2 rounded-lg bg-slate-100 dark:bg-slate-800 text-slate-500">
                              <Droplet className={`w-4 h-4 ${lab.priority === 'urgent' ? 'text-rose-500' : 'text-blue-500'}`} />
                           </div>
                           <div>
                              <div className="text-xs font-black text-slate-900 dark:text-white uppercase tracking-tight">{lab.test}</div>
                              <div className="text-[10px] text-slate-500 flex items-center gap-1.5 uppercase font-medium">
                                 {lab.pat} <span className="text-slate-300">·</span> {lab.id}
                              </div>
                           </div>
                        </div>
                        <div className="flex items-center gap-4">
                           <span className={`text-[9px] font-black uppercase px-2 py-0.5 rounded-full ${
                             lab.status === 'processing' ? 'bg-blue-50 dark:bg-blue-950 text-blue-600' : 'bg-slate-100 dark:bg-slate-800 text-slate-500'
                           }`}>{lab.status}</span>
                           <button className="p-1.5 rounded-lg border border-slate-200 dark:border-slate-700 text-slate-400 hover:text-teal-600 transition">
                              <ArrowRight className="w-4 h-4" />
                           </button>
                        </div>
                     </div>
                   ))}
                </div>
             </div>
           ) : (
             <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                {radiologyStudies.map(study => {
                  const pat = patients.find(p => p.id === study.patientId);
                  return (
                    <div key={study.id} className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm space-y-4">
                       <div className="flex items-center justify-between">
                          <span className="text-[10px] font-mono font-bold text-slate-400 uppercase tracking-widest">{study.id}</span>
                          <span className={`text-[9px] font-black uppercase px-2 py-0.5 rounded-full ${
                            study.status === 'completed' ? 'bg-emerald-50 dark:bg-emerald-950 text-emerald-600' : 'bg-amber-50 text-amber-600'
                          }`}>{study.status}</span>
                       </div>
                       
                       <div className="flex items-center gap-3">
                          <div className="w-12 h-12 rounded-xl bg-slate-900 flex items-center justify-center text-slate-400 border border-slate-800 overflow-hidden">
                             {study.imageUrl ? <img src={study.imageUrl} className="w-full h-full object-cover opacity-60" /> : <ImageIcon className="w-6 h-6 opacity-40" />}
                          </div>
                          <div>
                             <h4 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight">{study.type.toUpperCase()} - {study.bodyPart}</h4>
                             <p className="text-[10px] font-bold text-teal-600 dark:text-teal-400 uppercase">{pat?.fullName}</p>
                          </div>
                       </div>

                       <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-100 dark:border-slate-800 text-[10px] text-slate-600 dark:text-slate-300">
                          <strong className="block text-slate-900 dark:text-white uppercase tracking-tight mb-1 font-black">Interpretation Snippet:</strong>
                          {study.interpretation || 'Awaiting Radiologist review...'}
                       </div>

                       <div className="flex items-center gap-2 pt-2">
                          <button className="flex-1 py-1.5 rounded-lg bg-teal-600 text-white text-[10px] font-bold uppercase tracking-tight flex items-center justify-center gap-1.5 shadow-sm">
                             <Eye className="w-3.5 h-3.5" />
                             View Study
                          </button>
                          <button className="p-1.5 rounded-lg border border-slate-200 dark:border-slate-700 text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800">
                             <Download className="w-3.5 h-3.5" />
                          </button>
                       </div>
                    </div>
                  );
                })}
             </div>
           )}
        </div>
      </div>
    </div>
  );
};
