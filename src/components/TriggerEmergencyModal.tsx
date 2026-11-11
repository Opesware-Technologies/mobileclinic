/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR Trigger Emergency Broadcast Modal
 * Developed by Opes Health Systems
 */

import React, { useState } from 'react';
import {
  AlertTriangle,
  X,
  Radio,
  Siren,
  Flame,
  HeartPulse,
  Baby,
  ShieldAlert,
  MapPin,
  User,
  Activity,
  Zap,
} from 'lucide-react';
import { EmergencyCode, Language } from '../types/index.ts';
import { emergencyBroadcastService } from '../services/emergencyBroadcastService.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useAuth } from '../context/AuthContext.tsx';

interface TriggerEmergencyModalProps {
  onClose: () => void;
  language: Language;
}

export const TriggerEmergencyModal: React.FC<TriggerEmergencyModalProps> = ({ onClose, language }) => {
  const { currentUser } = useAuth();
  const [selectedCode, setSelectedCode] = useState<EmergencyCode>('code_blue');
  const [location, setLocation] = useState('ICU - Resuscitation Bay 1');
  const [patientId, setPatientId] = useState('');
  const [customNotes, setCustomNotes] = useState('');
  const [isTransmitting, setIsTransmitting] = useState(false);

  const patients = offlineDb.getPatients();
  const wards = offlineDb.getWards();

  const codeDefinitions: Array<{
    code: EmergencyCode;
    label: string;
    subtitle: string;
    icon: React.ComponentType<{ className?: string }>;
    bgClass: string;
    borderClass: string;
    textClass: string;
    ringClass: string;
  }> = [
    {
      code: 'code_blue',
      label: 'CODE BLUE',
      subtitle: 'Cardiac or Respiratory Arrest',
      icon: HeartPulse,
      bgClass: 'bg-blue-600',
      borderClass: 'border-blue-500',
      textClass: 'text-blue-600 dark:text-blue-400',
      ringClass: 'ring-blue-500',
    },
    {
      code: 'trauma',
      label: 'TRAUMA STAT',
      subtitle: 'Mass Casualty / Major Hemorrhage',
      icon: Siren,
      bgClass: 'bg-rose-600',
      borderClass: 'border-rose-500',
      textClass: 'text-rose-600 dark:text-rose-400',
      ringClass: 'ring-rose-500',
    },
    {
      code: 'code_pink',
      label: 'CODE PINK',
      subtitle: 'Pediatric / Neonatal Crisis',
      icon: Baby,
      bgClass: 'bg-pink-600',
      borderClass: 'border-pink-500',
      textClass: 'text-pink-600 dark:text-pink-400',
      ringClass: 'ring-pink-500',
    },
    {
      code: 'code_red',
      label: 'CODE RED',
      subtitle: 'Fire / Evacuation Hazard',
      icon: Flame,
      bgClass: 'bg-amber-600',
      borderClass: 'border-amber-500',
      textClass: 'text-amber-600 dark:text-amber-400',
      ringClass: 'ring-amber-500',
    },
    {
      code: 'code_black',
      label: 'CODE BLACK',
      subtitle: 'Severe Security Threat / Lockdown',
      icon: ShieldAlert,
      bgClass: 'bg-slate-900',
      borderClass: 'border-slate-700',
      textClass: 'text-slate-900 dark:text-slate-300',
      ringClass: 'ring-slate-700',
    },
    {
      code: 'code_yellow',
      label: 'CODE YELLOW',
      subtitle: 'Missing Vulnerable Patient',
      icon: AlertTriangle,
      bgClass: 'bg-yellow-500',
      borderClass: 'border-yellow-400',
      textClass: 'text-yellow-600 dark:text-yellow-400',
      ringClass: 'ring-yellow-400',
    },
  ];

  const quickLocations = [
    'ICU - Resuscitation Bay 1',
    'Emergency Ward - Triage Area',
    'Maternity Operating Theater 1',
    'Pediatric Inpatient Bay',
    'Outpatient Consultation Rm 2',
    'Mobile Van Surgical Pod',
  ];

  const handleTransmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!location.trim()) return;

    setIsTransmitting(true);
    const selectedPat = patients.find((p) => p.id === patientId);

    const activeCodeDef = codeDefinitions.find((c) => c.code === selectedCode);
    const title = `${activeCodeDef?.label || 'EMERGENCY'}: ${activeCodeDef?.subtitle || 'Clinical Event'}`;

    emergencyBroadcastService.triggerBroadcast({
      codeType: selectedCode,
      title,
      location: location.trim(),
      patientId: selectedPat?.id,
      patientName: selectedPat ? `${selectedPat.fullName} (${selectedPat.clinicNumber})` : undefined,
      initiatorName: currentUser?.fullName || 'Duty Officer',
      initiatorRole: currentUser?.role === 'admin' ? 'Hospital Admin' : (currentUser?.clinicianRole === 'doctor' ? 'Dr. Attending' : 'Charge Nurse'),
      notes: customNotes.trim() || undefined,
    });

    offlineDb.logActivity(
      'UPDATE_SYSTEM_CONFIG',
      `Transmitted emergency broadcast: ${title} at ${location.trim()}`,
      selectedPat?.id
    );

    setIsTransmitting(false);
    onClose();
  };

  const currentCodeDef = codeDefinitions.find((c) => c.code === selectedCode);

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/70 backdrop-blur-xs animate-in fade-in duration-200">
      <div className="bg-white dark:bg-slate-900 rounded-3xl max-w-2xl w-full p-6 shadow-2xl border border-slate-200 dark:border-slate-800 flex flex-col space-y-6">
        {/* Header */}
        <div className="flex items-center justify-between pb-4 border-b border-slate-100 dark:border-slate-800">
          <div className="flex items-center gap-3">
            <div className="p-2.5 rounded-2xl bg-rose-100 dark:bg-rose-950/60 text-rose-600 dark:text-rose-400 border border-rose-200 dark:border-rose-900 animate-pulse">
              <Radio className="w-6 h-6" />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <h3 className="text-base font-black text-slate-900 dark:text-white uppercase tracking-tight font-display">
                  Emergency Broadcast Transmitter
                </h3>
                <span className="px-2 py-0.5 rounded-full text-[10px] font-black uppercase tracking-wider bg-rose-500 text-white animate-pulse">
                  Local Network Bus
                </span>
              </div>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
                Instantly activates high-priority audio-visual alarms across all connected clinician stations.
              </p>
            </div>
          </div>
          <button
            onClick={onClose}
            className="p-1.5 rounded-xl text-slate-400 hover:text-slate-700 dark:hover:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Code Selector Grid */}
        <div className="space-y-2">
          <label className="text-[10px] font-black text-slate-400 uppercase tracking-widest block">
            1. Select Emergency Code Protocol
          </label>
          <div className="grid grid-cols-2 sm:grid-cols-3 gap-2.5">
            {codeDefinitions.map((cd) => {
              const isSelected = selectedCode === cd.code;
              const IconComp = cd.icon;
              return (
                <button
                  key={cd.code}
                  type="button"
                  onClick={() => setSelectedCode(cd.code)}
                  className={`p-3 rounded-2xl border text-left transition-all cursor-pointer flex flex-col justify-between ${
                    isSelected
                      ? `border-transparent ${cd.bgClass} text-white shadow-lg ring-2 ${cd.ringClass} scale-[1.02]`
                      : 'border-slate-200 dark:border-slate-800 hover:bg-slate-50 dark:hover:bg-slate-800/60 text-slate-700 dark:text-slate-300'
                  }`}
                >
                  <div className="flex items-center justify-between mb-2">
                    <IconComp className={`w-5 h-5 ${isSelected ? 'text-white' : cd.textClass}`} />
                    {isSelected && <span className="w-2 h-2 rounded-full bg-white animate-ping" />}
                  </div>
                  <div>
                    <span className="block text-xs font-black uppercase tracking-tight">{cd.label}</span>
                    <span className={`block text-[10px] mt-0.5 line-clamp-1 ${isSelected ? 'text-white/80' : 'text-slate-400'}`}>
                      {cd.subtitle}
                    </span>
                  </div>
                </button>
              );
            })}
          </div>
        </div>

        {/* Form Body */}
        <form onSubmit={handleTransmit} className="space-y-4 text-xs">
          {/* Location with Quick Chips */}
          <div className="space-y-1.5">
            <div className="flex items-center justify-between">
              <label className="font-black text-slate-700 dark:text-slate-300 uppercase tracking-widest text-[10px] flex items-center gap-1.5">
                <MapPin className="w-3.5 h-3.5 text-teal-600" />
                2. Hospital Location / Zone / Bed *
              </label>
              <span className="text-[10px] text-slate-400">Where responders must report</span>
            </div>
            <input
              type="text"
              required
              value={location}
              onChange={(e) => setLocation(e.target.value)}
              placeholder="e.g. ICU Bay 2, Emergency Room 1, Ward B Bed 4"
              className="w-full px-3.5 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white font-bold text-xs focus:outline-none focus:ring-2 focus:ring-rose-500 shadow-2xs"
            />
            <div className="flex flex-wrap gap-1.5 pt-1">
              {quickLocations.map((loc) => (
                <button
                  key={loc}
                  type="button"
                  onClick={() => setLocation(loc)}
                  className={`px-2 py-1 rounded-lg text-[10px] font-bold uppercase transition ${
                    location === loc
                      ? 'bg-slate-900 text-white dark:bg-white dark:text-slate-900'
                      : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400 hover:text-slate-900'
                  }`}
                >
                  {loc}
                </button>
              ))}
            </div>
          </div>

          {/* Patient Association (Optional) */}
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div className="space-y-1">
              <label className="font-bold text-slate-700 dark:text-slate-300 text-[10px] uppercase tracking-wider flex items-center gap-1.5">
                <User className="w-3.5 h-3.5 text-slate-400" />
                Patient Involved (Optional)
              </label>
              <select
                value={patientId}
                onChange={(e) => setPatientId(e.target.value)}
                className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white text-xs font-medium focus:outline-none focus:ring-2 focus:ring-teal-500"
              >
                <option value="">-- No specific patient / Ward-wide --</option>
                {patients.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.fullName} ({p.clinicNumber}) - Age {p.age}
                  </option>
                ))}
              </select>
            </div>

            <div className="space-y-1">
              <label className="font-bold text-slate-700 dark:text-slate-300 text-[10px] uppercase tracking-wider flex items-center gap-1.5">
                <Activity className="w-3.5 h-3.5 text-slate-400" />
                Clinical Notes / Directives
              </label>
              <input
                type="text"
                value={customNotes}
                onChange={(e) => setCustomNotes(e.target.value)}
                placeholder="e.g. V-Fib on telemetry, Crash Cart needed"
                className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white text-xs focus:outline-none focus:ring-2 focus:ring-teal-500"
              />
            </div>
          </div>

          {/* Action Warning Strip */}
          <div className="p-3 rounded-2xl bg-rose-50 dark:bg-rose-950/30 border border-rose-200 dark:border-rose-900/50 flex items-start gap-2.5">
            <AlertTriangle className="w-4 h-4 text-rose-600 dark:text-rose-400 mt-0.5 shrink-0" />
            <p className="text-[11px] text-rose-800 dark:text-rose-300 leading-relaxed font-medium">
              Transmitting will trigger an urgent dual-tone hospital alert across <strong>all logged-in devices</strong> via local WebAuthn and network channels. Use for genuine clinical crises only.
            </p>
          </div>

          {/* Footer Actions */}
          <div className="pt-2 border-t border-slate-100 dark:border-slate-800 flex items-center justify-end gap-3">
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 text-slate-600 dark:text-slate-300 font-bold text-xs hover:bg-slate-100 dark:hover:bg-slate-800 transition cursor-pointer"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={isTransmitting}
              className={`px-6 py-2.5 rounded-xl font-black text-xs text-white uppercase tracking-wider shadow-lg flex items-center gap-2 cursor-pointer transition active:scale-98 ${currentCodeDef?.bgClass || 'bg-rose-600'} hover:opacity-95 disabled:opacity-50`}
            >
              <Zap className="w-4 h-4 fill-current animate-bounce" />
              <span>Broadcast {currentCodeDef?.label} Now</span>
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
