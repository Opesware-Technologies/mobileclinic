/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Patient Overview Hub & Medical History Timeline
 * Opes Health Systems
 */

import React, { useMemo } from 'react';
import {
  User,
  Calendar,
  History,
  Pill,
  Activity,
  ArrowRight,
  Clock,
  MapPin,
  Phone,
  ShieldAlert,
  ChevronRight,
  FileText,
  Stethoscope,
  TestTube2,
  CheckCircle2,
  AlertTriangle,
  ArrowUpRight,
} from 'lucide-react';
import {
  Language,
  Patient,
  ClinicalEncounter,
  FollowUpRecord,
  PreconsultRecord,
} from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { useOutpatientReads } from '../api/overviewReadSource';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { PatientVitalsTrend } from './PatientVitalsTrend.tsx';
import { TelehealthHistory } from './TelehealthHistory.tsx';

interface PatientOverviewProps {
  patient: Patient;
  language: Language;
  onClose: () => void;
  onSelectEncounter: (encounter: ClinicalEncounter) => void;
}

export const PatientOverview: React.FC<PatientOverviewProps> = ({
  patient,
  language,
  onClose,
  onSelectEncounter,
}) => {
  const t = translations[language];

  // api.outpatient_clinical ON => server encounters/follow-ups (D151); OFF => SQLite engine exactly as before.
  const remote = useOutpatientReads(patient.id);
  const encounters = useMemo(() =>
    (remote.data?.encounters ?? offlineDb.getEncounters()).filter(e => e.patientId === patient.id).sort((a, b) =>
      new Date(b.date).getTime() - new Date(a.date).getTime()
    ), [patient.id, remote.data]);

  const followups = useMemo(() =>
    (remote.data?.followUps ?? offlineDb.getFollowUps()).filter(f => f.patientId === patient.id), [patient.id, remote.data]);

  // Triage history stays offline: the outpatient API exposes only the WAITING queue, not past triage (D151).
  const triageRecords = useMemo(() =>
    offlineDb.getPreconsultQueue().filter(p => p.patientId === patient.id), [patient.id]);

  // Extract unique medications from encounters
  const activeMedications = useMemo(() => {
    const meds = new Map<string, any>();
    // Look at last 3 months of encounters for "active" meds
    const threeMonthsAgo = new Date();
    threeMonthsAgo.setMonth(threeMonthsAgo.getMonth() - 3);

    encounters
      .filter(e => new Date(e.date) >= threeMonthsAgo)
      .forEach(e => {
        e.prescriptions.forEach(p => {
          meds.set(p.medicationName, {
            ...p,
            lastPrescribed: e.date
          });
        });
      });
    return Array.from(meds.values());
  }, [encounters]);

  const latestVitals = useMemo(() => {
    if (encounters.length > 0) return encounters[0].vitals;
    if (triageRecords.length > 0) return triageRecords[0].vitals;
    return null;
  }, [encounters, triageRecords]);

  // Timeline items consolidated
  const timelineItems = useMemo(() => {
    const items = [
      ...encounters.map(e => ({
        type: 'encounter' as const,
        date: e.date,
        title: e.primaryDiagnosis,
        subtitle: `Consultation with ${e.clinicianName}`,
        data: e
      })),
      ...followups.map(f => ({
        type: 'followup' as const,
        date: f.dueDate,
        title: f.reason,
        subtitle: `Scheduled revisit - ${f.status.toUpperCase()}`,
        data: f
      })),
      ...triageRecords.map(t => ({
        type: 'triage' as const,
        date: t.createdAt.split('T')[0],
        title: 'Triage Intake',
        subtitle: `Reason: ${t.reasonForVisit}`,
        data: t
      }))
    ].sort((a, b) => new Date(b.date).getTime() - new Date(a.date).getTime());
    return items;
  }, [encounters, followups, triageRecords]);

  return (
    <div className="bg-slate-50 dark:bg-slate-950 min-h-screen">
      {remote.loadError && (
        <div role="alert" className="mx-4 my-3 p-3 rounded-xl bg-amber-50 border border-amber-200 text-xs text-amber-900">
          Server patient history unavailable ({remote.loadError}). Showing the offline copy on this device.
        </div>
      )}
      {/* Patient Header Card */}
      <div className="bg-white dark:bg-slate-900 border-b border-slate-200 dark:border-slate-800 sticky top-0 z-30 px-4 sm:px-6 py-4 shadow-sm">
        <div className="max-w-7xl mx-auto flex flex-col md:flex-row md:items-center justify-between gap-4">
          <div className="flex items-center gap-4">
            <button 
              onClick={onClose}
              className="p-2 -ml-2 rounded-full hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-500 transition-colors"
            >
              <ArrowRight className="w-5 h-5 rotate-180" />
            </button>
            <div className="w-12 h-12 rounded-2xl bg-teal-600 flex items-center justify-center text-white text-xl font-bold">
              {patient.fullName.charAt(0)}
            </div>
            <div>
              <div className="flex items-center gap-2">
                <h1 className="text-xl font-black tracking-tight text-slate-900 dark:text-white uppercase">
                  {patient.fullName}
                </h1>
                <span className="text-[10px] font-bold px-2 py-0.5 rounded-full bg-slate-100 dark:bg-slate-800 text-slate-500">
                  {patient.clinicNumber}
                </span>
              </div>
              <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-slate-500 mt-0.5">
                <span className="flex items-center gap-1">
                  <User className="w-3.5 h-3.5" />
                  {patient.age} yrs · {patient.gender.toUpperCase()}
                </span>
                <span className="flex items-center gap-1 font-mono">
                  <ShieldAlert className="w-3.5 h-3.5" />
                  {patient.nationalHealthId || 'NO INS'}
                </span>
                <span className="flex items-center gap-1">
                  <MapPin className="w-3.5 h-3.5" />
                  {patient.village}
                </span>
              </div>
            </div>
          </div>

          <div className="flex items-center gap-2">
             <div className="hidden sm:flex flex-col items-end mr-4 text-right">
                <span className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">Last Visit</span>
                <span className="text-xs font-bold text-teal-600 dark:text-teal-400">
                   {encounters[0]?.date || 'No visits yet'}
                </span>
             </div>
             <button
               onClick={() => offlineDb.calculateAutomatedTriageScore(latestVitals || undefined, 0, patient.age)}
               className="flex items-center gap-1.5 px-4 py-2 rounded-xl bg-teal-600 hover:bg-teal-700 text-white text-xs font-bold transition shadow-sm"
             >
               <Stethoscope className="w-4 h-4" />
               <span>Start New Consultation</span>
             </button>
          </div>
        </div>
      </div>

      <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 lg:py-8 grid grid-cols-1 lg:grid-cols-12 gap-6 lg:gap-8">
        
        {/* Left Column: Summary Panels */}
        <div className="lg:col-span-4 space-y-6">
          
          {/* Quick Stats Grid */}
          <div className="grid grid-cols-2 gap-4">
            <div className="bg-white dark:bg-slate-900 p-4 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm">
              <span className="text-[10px] font-bold text-slate-400 uppercase tracking-wider block">Total Encounters</span>
              <span className="text-2xl font-black text-slate-900 dark:text-white mt-1 block tabular-nums">{encounters.length}</span>
            </div>
            <div className="bg-white dark:bg-slate-900 p-4 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm">
              <span className="text-[10px] font-bold text-slate-400 uppercase tracking-wider block">Follow-ups</span>
              <span className="text-2xl font-black text-blue-600 dark:text-blue-400 mt-1 block tabular-nums">
                {followups.filter(f => f.status === 'pending').length}
              </span>
            </div>
          </div>

          {/* Current Health Status / Latest Vitals */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-sm">
            <div className="px-5 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between">
              <h2 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <Activity className="w-4 h-4 text-teal-600" />
                Latest Vital Signs
              </h2>
              {encounters[0] && (
                <span className="text-[10px] font-mono text-slate-400">{encounters[0].date}</span>
              )}
            </div>
            <div className="p-5 grid grid-cols-2 gap-4">
              <div className="space-y-1">
                <span className="text-[10px] text-slate-500 uppercase font-bold">BP (Systolic/Diastolic)</span>
                <div className="text-lg font-black text-slate-900 dark:text-white">
                  {latestVitals?.systolicBp || '--'}/{latestVitals?.diastolicBp || '--'} <small className="text-[10px] font-normal text-slate-400">mmHg</small>
                </div>
              </div>
              <div className="space-y-1">
                <span className="text-[10px] text-slate-500 uppercase font-bold">Heart Rate</span>
                <div className="text-lg font-black text-slate-900 dark:text-white">
                  {latestVitals?.heartRate || '--'} <small className="text-[10px] font-normal text-slate-400">bpm</small>
                </div>
              </div>
              <div className="space-y-1">
                <span className="text-[10px] text-slate-500 uppercase font-bold">Temperature</span>
                <div className="text-lg font-black text-slate-900 dark:text-white">
                  {latestVitals?.temperatureC || '--'} <small className="text-[10px] font-normal text-slate-400">°C</small>
                </div>
              </div>
              <div className="space-y-1">
                <span className="text-[10px] text-slate-500 uppercase font-bold">SpO2</span>
                <div className="text-lg font-black text-slate-900 dark:text-white">
                  {latestVitals?.spO2Percent || '--'} <small className="text-[10px] font-normal text-slate-400">%</small>
                </div>
              </div>
            </div>
            {latestVitals && (
               <div className="px-5 py-3 bg-slate-50 dark:bg-slate-800/50 border-t border-slate-100 dark:border-slate-800 text-[10px] font-medium text-slate-500 flex items-center gap-1.5">
                  <Clock className="w-3 h-3" />
                  Last updated from clinical encounter
               </div>
            )}
          </div>

          {/* Known Conditions & Allergies */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 space-y-4 shadow-sm">
            <div>
              <h3 className="text-xs font-bold text-slate-400 uppercase tracking-widest flex items-center gap-2 mb-2">
                <ShieldAlert className="w-3.5 h-3.5 text-rose-500" />
                Chronic Conditions
              </h3>
              <div className="flex flex-wrap gap-1.5">
                {patient.chronicConditions.length > 0 ? (
                  patient.chronicConditions.map((c, idx) => (
                    <span key={idx} className="px-2.5 py-1 rounded-lg bg-rose-50 dark:bg-rose-950/40 text-rose-700 dark:text-rose-300 text-[10px] font-bold border border-rose-100 dark:border-rose-900/50 uppercase">
                      {c}
                    </span>
                  ))
                ) : (
                  <span className="text-xs text-slate-400 italic">No chronic conditions recorded</span>
                )}
              </div>
            </div>

            <div>
              <h3 className="text-xs font-bold text-slate-400 uppercase tracking-widest flex items-center gap-2 mb-2">
                <AlertTriangle className="w-3.5 h-3.5 text-amber-500" />
                Known Allergies
              </h3>
              <div className="flex flex-wrap gap-1.5">
                {patient.knownAllergies.length > 0 ? (
                  patient.knownAllergies.map((a, idx) => (
                    <span key={idx} className="px-2.5 py-1 rounded-lg bg-amber-50 dark:bg-amber-950/40 text-amber-700 dark:text-amber-300 text-[10px] font-bold border border-amber-100 dark:border-amber-900/50 uppercase">
                      {a}
                    </span>
                  ))
                ) : (
                  <span className="text-xs text-slate-400 italic">No allergies recorded</span>
                )}
              </div>
            </div>
          </div>

          {/* Active Medications */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-sm">
            <div className="px-5 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between">
              <h2 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <Pill className="w-4 h-4 text-teal-600" />
                Active Medications
              </h2>
              <span className="text-[10px] font-bold text-teal-600 dark:text-teal-400 px-1.5 py-0.5 rounded bg-teal-50 dark:bg-teal-950">
                {activeMedications.length}
              </span>
            </div>
            <div className="divide-y divide-slate-100 dark:divide-slate-800">
              {activeMedications.length > 0 ? (
                activeMedications.map((med, idx) => (
                  <div key={idx} className="p-4 hover:bg-slate-50 dark:hover:bg-slate-800/40 transition-colors">
                    <div className="flex justify-between items-start">
                      <strong className="text-xs font-bold text-slate-900 dark:text-white block uppercase">{med.medicationName}</strong>
                      <span className="text-[10px] text-slate-400 font-mono">{med.lastPrescribed}</span>
                    </div>
                    <p className="text-[11px] text-slate-500 mt-1">{med.dosage} · {med.frequency}</p>
                    <div className="flex items-center gap-1.5 mt-2">
                       <span className="text-[9px] font-bold text-slate-400 uppercase tracking-tighter">Instructions:</span>
                       <span className="text-[10px] text-slate-600 dark:text-slate-300 italic truncate">{med.instructions}</span>
                    </div>
                  </div>
                ))
              ) : (
                <div className="p-8 text-center text-xs text-slate-400 italic">No active prescriptions found in recent history.</div>
              )}
            </div>
          </div>

          {/* Telehealth History */}
          <TelehealthHistory patientId={patient.id} language={language} />
        </div>

        {/* Right Column: Timeline & Encounters */}
        <div className="lg:col-span-8 space-y-6">
          
          {/* Vitals Trend Chart */}
          <PatientVitalsTrend patientId={patient.id} language={language} />

          {/* Medical History Timeline */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-sm">
            <div className="flex items-center justify-between mb-8">
              <h2 className="text-base font-black text-slate-900 dark:text-white flex items-center gap-2 uppercase tracking-tight">
                <History className="w-5 h-5 text-teal-600" />
                Medical History Timeline
              </h2>
              <div className="flex items-center gap-2">
                 <span className="w-2 h-2 rounded-full bg-teal-500"></span>
                 <span className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">Field Outreach History</span>
              </div>
            </div>

            <div className="relative space-y-12">
              {/* Vertical line for the timeline */}
              <div className="absolute left-[15px] top-2 bottom-0 w-0.5 bg-slate-100 dark:bg-slate-800"></div>

              {timelineItems.length > 0 ? (
                timelineItems.map((item, idx) => {
                  let Icon = History;
                  let iconBg = 'bg-slate-100 dark:bg-slate-800 text-slate-500';
                  
                  if (item.type === 'encounter') {
                    Icon = Stethoscope;
                    iconBg = 'bg-teal-600 text-white';
                  } else if (item.type === 'followup') {
                    Icon = Calendar;
                    iconBg = 'bg-blue-600 text-white';
                  } else if (item.type === 'triage') {
                    Icon = Activity;
                    iconBg = 'bg-amber-500 text-white';
                  }

                  return (
                    <div key={idx} className="relative pl-12">
                      {/* Timeline dot/icon */}
                      <div className={`absolute left-0 top-0 w-8 h-8 rounded-xl ${iconBg} flex items-center justify-center z-10 shadow-sm ring-4 ring-white dark:ring-slate-900`}>
                        <Icon className="w-4 h-4" />
                      </div>

                      <div className="group cursor-pointer" onClick={() => item.type === 'encounter' && onSelectEncounter(item.data as ClinicalEncounter)}>
                        <div className="flex flex-col sm:flex-row sm:items-baseline justify-between gap-1 mb-1">
                          <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight flex items-center gap-2">
                            {item.title}
                            {item.type === 'encounter' && <ArrowUpRight className="w-3.5 h-3.5 text-teal-600 opacity-0 group-hover:opacity-100 transition-opacity" />}
                          </h3>
                          <time className="text-[11px] font-mono font-bold text-slate-400 shrink-0 uppercase">{item.date}</time>
                        </div>
                        <p className="text-xs text-slate-500 font-medium">{item.subtitle}</p>
                        
                        {/* Summary detail preview based on type */}
                        {item.type === 'encounter' && (
                          <div className="mt-3 p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-100 dark:border-slate-800 text-xs text-slate-600 dark:text-slate-300 space-y-2">
                            <p className="line-clamp-2 italic leading-relaxed">"{ (item.data as ClinicalEncounter).examinationNotes }"</p>
                            <div className="flex items-center gap-3">
                               <span className="flex items-center gap-1 text-[10px] font-bold text-teal-700 dark:text-teal-400 uppercase">
                                 <TestTube2 className="w-3 h-3" />
                                 { (item.data as ClinicalEncounter).labTests.length } Lab Tests
                               </span>
                               <span className="flex items-center gap-1 text-[10px] font-bold text-blue-700 dark:text-blue-400 uppercase">
                                 <Pill className="w-3 h-3" />
                                 { (item.data as ClinicalEncounter).prescriptions.length } Meds
                               </span>
                            </div>
                          </div>
                        )}

                        {item.type === 'followup' && (
                          <div className={`mt-2 inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-[10px] font-black uppercase tracking-wider ${
                            (item.data as FollowUpRecord).status === 'pending' 
                              ? 'bg-blue-50 dark:bg-blue-950/40 text-blue-700 dark:text-blue-300' 
                              : 'bg-emerald-50 dark:bg-emerald-950/40 text-emerald-700 dark:text-emerald-300'
                          }`}>
                            <CheckCircle2 className="w-3 h-3" />
                            Status: {(item.data as FollowUpRecord).status}
                          </div>
                        )}
                      </div>
                    </div>
                  );
                })
              ) : (
                <div className="py-20 text-center space-y-3">
                   <div className="w-16 h-16 rounded-full bg-slate-100 dark:bg-slate-800 flex items-center justify-center mx-auto text-slate-400">
                      <FileText className="w-8 h-8" />
                   </div>
                   <p className="text-sm font-bold text-slate-500 uppercase tracking-widest">No clinical events recorded</p>
                   <p className="text-xs text-slate-400 max-w-xs mx-auto">This patient has a clean registry with no past encounters, triage visits, or scheduled follow-ups in the mobile EMR.</p>
                </div>
              )}
            </div>
          </div>

          {/* Quick Action Cards Bottom */}
          <div className="grid grid-cols-1 md:grid-cols-2 gap-6 no-print">
             <div className="p-5 bg-teal-600 rounded-2xl text-white space-y-3 shadow-sm group cursor-pointer hover:bg-teal-700 transition-colors">
                <div className="flex items-center justify-between">
                   <div className="w-10 h-10 rounded-xl bg-white/20 flex items-center justify-center">
                      <FileText className="w-5 h-5" />
                   </div>
                   <ChevronRight className="w-5 h-5 opacity-50 group-hover:opacity-100 group-hover:translate-x-1 transition-all" />
                </div>
                <div>
                   <h3 className="text-sm font-black uppercase tracking-tight">Generate Summary Report</h3>
                   <p className="text-[11px] text-teal-100 mt-0.5">Export a full clinical history PDF for ministry reference or referral purposes.</p>
                </div>
             </div>

             <div className="p-5 bg-blue-600 rounded-2xl text-white space-y-3 shadow-sm group cursor-pointer hover:bg-blue-700 transition-colors">
                <div className="flex items-center justify-between">
                   <div className="w-10 h-10 rounded-xl bg-white/20 flex items-center justify-center">
                      <Calendar className="w-5 h-5" />
                   </div>
                   <ChevronRight className="w-5 h-5 opacity-50 group-hover:opacity-100 group-hover:translate-x-1 transition-all" />
                </div>
                <div>
                   <h3 className="text-sm font-black uppercase tracking-tight">Schedule New Revisit</h3>
                   <p className="text-[11px] text-blue-100 mt-0.5">Quickly book a follow-up appointment or field visit for monitoring.</p>
                </div>
             </div>
          </div>

        </div>
      </div>
    </div>
  );
};
