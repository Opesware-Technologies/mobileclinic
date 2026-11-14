/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobile App Smartphone Outreach Mode / Simulator
 * Designed for Android/iOS Field Outreach Clinicians in Mobile Clinic Vans
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import {
  Smartphone,
  QrCode,
  Search,
  Activity,
  Stethoscope,
  Users,
  CheckCircle2,
  AlertCircle,
  Wifi,
  WifiOff,
  BatteryCharging,
  Maximize2,
  Minimize2,
  Plus,
  Shield,
  Heart,
  Calendar,
  Sparkles,
} from 'lucide-react';
import { Language, Patient, PreconsultRecord } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useTriageQueueSource } from '../api/outpatientDataSource';
import { toProblemInfo } from '../api/apiCommon';
import type { VitalSigns } from '../types/index.ts';

/** Only values the user typed and that parse as finite numbers (nothing defaulted), D226. */
function enteredVitals(v: Record<string, string>, ints: string[]): VitalSigns {
  const out: Record<string, number> = {};
  for (const [k, raw] of Object.entries(v)) {
    if (!raw.trim()) continue;
    const n = ints.includes(k) ? parseInt(raw, 10) : parseFloat(raw);
    if (Number.isFinite(n)) out[k] = n;
  }
  return out as VitalSigns;
}

interface MobileAppSimulatorProps {
  language: Language;
  onSelectPatientForConsult?: (patientId: string) => void;
  onDataMutated?: () => void;
}

export const MobileAppSimulator: React.FC<MobileAppSimulatorProps> = ({
  onSelectPatientForConsult,
  onDataMutated,
}) => {
  const [mobileTab, setMobileTab] = useState<'home' | 'triage' | 'consult' | 'patients' | 'scanner'>(
    'home'
  );
  const [isFullScreen, setIsFullScreen] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [scannerActive, setScannerActive] = useState(false);
  const [scannedFeedback, setScannedFeedback] = useState<string | null>(null);

  // Quick triage state
  const [selectedPatientId, setSelectedPatientId] = useState<string>('p-101');
  const [quickTemp, setQuickTemp] = useState<string>('37.2');
  const [quickBpSys, setQuickBpSys] = useState<string>('120');
  const [quickBpDia, setQuickBpDia] = useState<string>('80');
  const [quickHr, setQuickHr] = useState<string>('72');
  const [quickSpo2, setQuickSpo2] = useState<string>('98');
  const [chiefComplaint, setChiefComplaint] = useState<string>('Fever & body pain');
  const [triageSaved, setTriageSaved] = useState(false);

  const patients = useMemo(() => offlineDb.getPatients(), []);
  const pendingSyncCount = offlineDb.getPendingSyncCount();
  // D226: api.outpatient_clinical ON => triage goes to the server; the queue count comes from the server queue.
  const triage = useTriageQueueSource();
  const queueRecords = triage.queue ?? offlineDb.getPreconsultQueue();
  const [apiDurationValue, setApiDurationValue] = useState('');
  const [apiDurationUnit, setApiDurationUnit] = useState<'hours' | 'days' | 'weeks' | 'months'>('days');
  const [apiPainScore, setApiPainScore] = useState('');
  const [apiPriorMeds, setApiPriorMeds] = useState(false);
  const [triageError, setTriageError] = useState<string | null>(null);

  const activePatient = useMemo(
    () => patients.find((p) => p.id === selectedPatientId) || patients[0],
    [patients, selectedPatientId]
  );

  const filteredPatients = useMemo(() => {
    if (!searchQuery.trim()) return patients.slice(0, 10);
    const q = searchQuery.toLowerCase();
    return patients.filter(
      (p) =>
        p.fullName.toLowerCase().includes(q) ||
        p.clinicNumber.toLowerCase().includes(q) ||
        p.village.toLowerCase().includes(q)
    );
  }, [patients, searchQuery]);

  const handleQuickTriageSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!activePatient) return;

    if (triage.mode === 'api') {
      // No invented values: duration, pain score and prior-medication answer must be entered; vitals only as typed.
      const durationValue = parseInt(apiDurationValue, 10);
      const painScore = parseInt(apiPainScore, 10);
      if (!Number.isInteger(durationValue) || durationValue < 0 || !Number.isInteger(painScore) || painScore < 0 || painScore > 10) {
        setTriageError('Enter the symptom duration and a pain score from 0 to 10.');
        return;
      }
      setTriageError(null);
      triage.recordTriage({
        patientId: activePatient.id, reasonForVisit: chiefComplaint, symptoms: [chiefComplaint], durationValue, durationUnit: apiDurationUnit,
        tookPriorMedication: apiPriorMeds, painScore,
        vitals: enteredVitals({ systolicBp: quickBpSys, diastolicBp: quickBpDia, heartRate: quickHr, temperatureC: quickTemp, spO2Percent: quickSpo2 },
          ['systolicBp', 'diastolicBp', 'heartRate', 'spO2Percent']),
      }).then(() => {
        setTriageSaved(true);
        setTimeout(() => { setTriageSaved(false); setMobileTab('home'); }, 2000);
        if (onDataMutated) onDataMutated();
      }, (err) => setTriageError(`Triage was not saved: ${toProblemInfo(err).message}`));
      return;
    }

    offlineDb.createPreconsult(
      {
        patientId: activePatient.id,
        patientName: activePatient.fullName,
        clinicNumber: activePatient.clinicNumber,
        reasonForVisit: chiefComplaint,
        symptoms: [chiefComplaint, 'Headache'],
        durationValue: 2,
        durationUnit: 'days',
        tookPriorMedication: false,
        painScore: parseFloat(quickTemp) > 38.5 ? 6 : 2,
      },
      {
        systolicBp: parseInt(quickBpSys, 10) || 120,
        diastolicBp: parseInt(quickBpDia, 10) || 80,
        heartRate: parseInt(quickHr, 10) || 72,
        temperatureC: parseFloat(quickTemp) || 37.0,
        respiratoryRate: 18,
        spO2Percent: parseInt(quickSpo2, 10) || 98,
        weightKg: 65,
      },
      'Nurse Beatrice (Field Van)'
    );

    setTriageSaved(true);
    setTimeout(() => {
      setTriageSaved(false);
      setMobileTab('home');
    }, 2000);

    if (onDataMutated) onDataMutated();
  };

  const handleSimulateQrScan = (pat: Patient) => {
    setSelectedPatientId(pat.id);
    setScannedFeedback(`Scanned National Health Card for ${pat.fullName} (${pat.clinicNumber})`);
    setTimeout(() => {
      setScannedFeedback(null);
      setScannerActive(false);
      setMobileTab('triage');
    }, 1500);
  };

  return (
    <div className="p-4 md:p-6 flex flex-col items-center justify-center min-h-[calc(100vh-80px)]">
      {/* Outer Description Bar */}
      <div className="w-full max-w-xl mb-4 flex items-center justify-between">
        <div>
          <h2 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
            <Smartphone className="w-4 h-4 text-teal-700" />
            Field Outreach Mobile Smartphone App
          </h2>
          <p className="text-xs text-slate-500">
            MINSANTE High-Density Touch Interface for Vibrating Mobile Clinic Vans & Offline Tablets
          </p>
        </div>
        <button
          onClick={() => setIsFullScreen((v) => !v)}
          className="px-2.5 py-1.5 text-xs font-medium rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-300 flex items-center gap-1.5 shadow-xs"
        >
          {isFullScreen ? (
            <>
              <Minimize2 className="w-3.5 h-3.5" /> Normal View
            </>
          ) : (
            <>
              <Maximize2 className="w-3.5 h-3.5" /> Full Width
            </>
          )}
        </button>
      </div>

      {/* Simulated Smartphone Frame (375px standard iPhone / Android viewport) */}
      <div
        className={`bg-slate-950 p-3 rounded-[40px] shadow-2xl border-4 border-slate-800 transition-all ${
          isFullScreen ? 'w-full max-w-md' : 'w-[375px]'
        }`}
      >
        {/* Phone Speaker Notch & Front Camera */}
        <div className="relative bg-slate-950 h-5 rounded-t-[32px] flex items-center justify-center">
          <div className="w-20 h-4 bg-slate-900 rounded-b-xl flex items-center justify-center gap-2">
            <div className="w-2 h-2 rounded-full bg-slate-950" />
            <div className="w-8 h-1 rounded-full bg-slate-800" />
          </div>
        </div>

        {/* Screen Display Area (375px × 680px viewport) */}
        <div className="bg-slate-50 dark:bg-slate-900 h-[680px] rounded-[30px] overflow-hidden flex flex-col relative text-slate-900 dark:text-slate-100 font-sans border border-slate-800">
          {/* Mobile Status Bar */}
          <div className="h-6 px-4 bg-teal-900 text-teal-100 flex items-center justify-between text-[11px] font-mono select-none">
            <span>09:41</span>
            <div className="flex items-center gap-2">
              <span className="flex items-center gap-1 text-[10px]">
                <WifiOff className="w-3 h-3 text-amber-300" /> Offline Edge
              </span>
              <span className="flex items-center gap-0.5">
                98% <BatteryCharging className="w-3 h-3 text-emerald-300" />
              </span>
            </div>
          </div>

          {/* Mobile App Header */}
          <div className="p-3.5 bg-teal-800 text-white flex items-center justify-between border-b border-teal-700 shadow-xs">
            <div>
              <div className="text-[10px] text-teal-200 uppercase tracking-wider font-semibold">
                Mobileclinic &bull; Opes Health
              </div>
              <h1 className="text-sm font-bold">Unité Mobile N°4 (Centre)</h1>
            </div>
            <div className="flex items-center gap-1.5">
              <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-teal-950 text-teal-300 border border-teal-700 font-mono">
                {pendingSyncCount} QUEUED
              </span>
              <button
                onClick={() => setMobileTab('scanner')}
                className="p-1.5 rounded-lg bg-teal-700 hover:bg-teal-600 text-white"
                title="Scan Patient QR"
              >
                <QrCode className="w-4 h-4" />
              </button>
            </div>
          </div>

          {/* Screen Content Scroll Area */}
          <div className="flex-1 overflow-y-auto p-3.5 space-y-3.5 pb-20">
            {/* TAB: HOME */}
            {mobileTab === 'home' && (
              <div className="space-y-3">
                {/* Status Hero Card */}
                <div className="p-3.5 rounded-xl bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 shadow-xs space-y-2">
                  <div className="flex items-center justify-between">
                    <span className="text-[11px] font-semibold text-slate-500 uppercase">
                      Village Outreach Stop
                    </span>
                    <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-emerald-100 text-emerald-800">
                      Active
                    </span>
                  </div>
                  <div className="text-sm font-bold text-slate-900 dark:text-white">
                    Highland Valley Village Square
                  </div>
                  <div className="grid grid-cols-3 gap-2 pt-1 text-center font-mono">
                    <div className="p-2 rounded-lg bg-slate-50 dark:bg-slate-900 border border-slate-200 dark:border-slate-800">
                      <div className="text-xs font-bold text-teal-700 dark:text-teal-400">
                        {patients.length}
                      </div>
                      <div className="text-[9px] text-slate-500">Registry</div>
                    </div>
                    <div className="p-2 rounded-lg bg-slate-50 dark:bg-slate-900 border border-slate-200 dark:border-slate-800">
                      <div className="text-xs font-bold text-amber-600">
                        {queueRecords.length}
                      </div>
                      <div className="text-[9px] text-slate-500">In Queue</div>
                    </div>
                    <div className="p-2 rounded-lg bg-slate-50 dark:bg-slate-900 border border-slate-200 dark:border-slate-800">
                      <div className="text-xs font-bold text-emerald-600">0</div>
                      <div className="text-[9px] text-slate-500">Conflicts</div>
                    </div>
                  </div>
                </div>

                {/* Quick Touch Actions */}
                <div className="grid grid-cols-2 gap-2.5">
                  <button
                    onClick={() => setMobileTab('triage')}
                    className="p-3.5 rounded-xl bg-teal-800 text-white font-bold text-left flex flex-col justify-between h-24 hover:bg-teal-900 transition-colors shadow-xs"
                  >
                    <Activity className="w-5 h-5 text-teal-300" />
                    <div>
                      <div className="text-xs">Quick Triage</div>
                      <div className="text-[10px] font-normal text-teal-200">Record Vitals</div>
                    </div>
                  </button>

                  <button
                    onClick={() => setMobileTab('scanner')}
                    className="p-3.5 rounded-xl bg-slate-800 text-white font-bold text-left flex flex-col justify-between h-24 hover:bg-slate-900 transition-colors shadow-xs"
                  >
                    <QrCode className="w-5 h-5 text-teal-400" />
                    <div>
                      <div className="text-xs">QR Scanner</div>
                      <div className="text-[10px] font-normal text-slate-300">National Card</div>
                    </div>
                  </button>

                  <button
                    onClick={() => setMobileTab('patients')}
                    className="p-3.5 rounded-xl bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-slate-900 dark:text-white font-bold text-left flex flex-col justify-between h-24 hover:border-teal-700 transition-colors shadow-xs"
                  >
                    <Users className="w-5 h-5 text-teal-700 dark:text-teal-400" />
                    <div>
                      <div className="text-xs">Patient Search</div>
                      <div className="text-[10px] font-normal text-slate-500">MPI Registry</div>
                    </div>
                  </button>

                  <button
                    onClick={() => setMobileTab('consult')}
                    className="p-3.5 rounded-xl bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-slate-900 dark:text-white font-bold text-left flex flex-col justify-between h-24 hover:border-teal-700 transition-colors shadow-xs"
                  >
                    <Stethoscope className="w-5 h-5 text-teal-700 dark:text-teal-400" />
                    <div>
                      <div className="text-xs">Consultation</div>
                      <div className="text-[10px] font-normal text-slate-500">Doctor Queue</div>
                    </div>
                  </button>
                </div>

                {/* Queue Strip */}
                <div className="p-3 bg-white dark:bg-slate-800 rounded-xl border border-slate-200 dark:border-slate-700 shadow-xs space-y-2">
                  <div className="text-xs font-bold text-slate-900 dark:text-white flex items-center justify-between">
                    <span>Waiting in Outreach Van</span>
                    <span className="text-[10px] text-teal-700 dark:text-teal-400 font-mono">
                      {queueRecords.length} patients
                    </span>
                  </div>
                  <div className="space-y-1.5 max-h-48 overflow-y-auto">
                    {queueRecords.slice(0, 4).map((rec: PreconsultRecord) => (
                      <div
                        key={rec.id}
                        className="p-2 rounded-lg bg-slate-50 dark:bg-slate-900 border border-slate-100 dark:border-slate-800 flex items-center justify-between text-xs"
                      >
                        <div>
                          <div className="font-semibold text-slate-900 dark:text-white">
                            {rec.patientName}
                          </div>
                          <div className="text-[10px] text-slate-500 truncate max-w-[170px]">
                            {rec.reasonForVisit}
                          </div>
                        </div>
                        <span className="px-1.5 py-0.5 rounded text-[9px] font-bold bg-amber-100 text-amber-800 uppercase">
                          {rec.triageAcuity}
                        </span>
                      </div>
                    ))}
                  </div>
                </div>
              </div>
            )}

            {/* TAB: QUICK TRIAGE */}
            {mobileTab === 'triage' && (
              <form onSubmit={handleQuickTriageSubmit} className="space-y-3">
                <div className="flex items-center justify-between border-b border-slate-200 dark:border-slate-700 pb-2">
                  <h3 className="text-xs font-bold text-slate-900 dark:text-white">
                    Touch Intake & Vitals
                  </h3>
                  <button
                    type="button"
                    onClick={() => setMobileTab('home')}
                    className="text-[11px] text-teal-700 dark:text-teal-400 font-semibold"
                  >
                    Back
                  </button>
                </div>

                {triageSaved && (
                  <div className="p-2.5 rounded-lg bg-emerald-100 text-emerald-800 text-xs font-semibold flex items-center gap-2">
                    <CheckCircle2 className="w-4 h-4 shrink-0" />
                    Intake Recorded & Queued for Doctor
                  </div>
                )}

                {/* Patient selection */}
                <div>
                  <label className="block text-[11px] font-semibold text-slate-600 dark:text-slate-400 mb-1">
                    Select Patient
                  </label>
                  <select
                    value={selectedPatientId}
                    onChange={(e) => setSelectedPatientId(e.target.value)}
                    className="w-full px-2.5 py-2 text-xs rounded-lg"
                  >
                    {patients.map((p) => (
                      <option key={p.id} value={p.id}>
                        {p.fullName} ({p.clinicNumber})
                      </option>
                    ))}
                  </select>
                </div>

                {/* Chief Complaint */}
                <div>
                  <label className="block text-[11px] font-semibold text-slate-600 dark:text-slate-400 mb-1">
                    Chief Complaint
                  </label>
                  <input
                    type="text"
                    value={chiefComplaint}
                    onChange={(e) => setChiefComplaint(e.target.value)}
                    className="w-full px-2.5 py-2 text-xs rounded-lg"
                    placeholder="e.g. High fever, chills, cough"
                    required
                  />
                </div>

                {/* Vitals Grid with Oversized Touch Inputs */}
                <div className="grid grid-cols-2 gap-2 text-xs">
                  <div className="bg-white dark:bg-slate-800 p-2.5 rounded-xl border border-slate-200 dark:border-slate-700">
                    <label className="block text-[10px] font-semibold text-slate-500 mb-1">
                      Temp (&deg;C)
                    </label>
                    <input
                      type="number"
                      step="0.1"
                      value={quickTemp}
                      onChange={(e) => setQuickTemp(e.target.value)}
                      className="w-full px-2 py-1.5 text-base font-bold font-mono rounded"
                    />
                  </div>

                  <div className="bg-white dark:bg-slate-800 p-2.5 rounded-xl border border-slate-200 dark:border-slate-700">
                    <label className="block text-[10px] font-semibold text-slate-500 mb-1">
                      Heart Rate (BPM)
                    </label>
                    <input
                      type="number"
                      value={quickHr}
                      onChange={(e) => setQuickHr(e.target.value)}
                      className="w-full px-2 py-1.5 text-base font-bold font-mono rounded"
                    />
                  </div>

                  <div className="bg-white dark:bg-slate-800 p-2.5 rounded-xl border border-slate-200 dark:border-slate-700">
                    <label className="block text-[10px] font-semibold text-slate-500 mb-1">
                      BP Systolic
                    </label>
                    <input
                      type="number"
                      value={quickBpSys}
                      onChange={(e) => setQuickBpSys(e.target.value)}
                      className="w-full px-2 py-1.5 text-base font-bold font-mono rounded"
                    />
                  </div>

                  <div className="bg-white dark:bg-slate-800 p-2.5 rounded-xl border border-slate-200 dark:border-slate-700">
                    <label className="block text-[10px] font-semibold text-slate-500 mb-1">
                      SpO2 (%)
                    </label>
                    <input
                      type="number"
                      value={quickSpo2}
                      onChange={(e) => setQuickSpo2(e.target.value)}
                      className="w-full px-2 py-1.5 text-base font-bold font-mono rounded"
                    />
                  </div>
                </div>

                {triage.mode === 'api' && (
                  <div className="grid grid-cols-2 gap-2 text-[11px]">
                    <input aria-label="Symptom duration" inputMode="numeric" value={apiDurationValue} onChange={(e) => setApiDurationValue(e.target.value)} placeholder="Duration" className="px-2 py-1.5 rounded border" />
                    <select aria-label="Duration unit" value={apiDurationUnit} onChange={(e) => setApiDurationUnit(e.target.value as typeof apiDurationUnit)} className="px-2 py-1.5 rounded border">
                      <option value="hours">hours</option><option value="days">days</option><option value="weeks">weeks</option><option value="months">months</option>
                    </select>
                    <input aria-label="Pain score (0-10)" inputMode="numeric" value={apiPainScore} onChange={(e) => setApiPainScore(e.target.value)} placeholder="Pain 0-10" className="px-2 py-1.5 rounded border" />
                    <label className="flex items-center gap-1"><input type="checkbox" checked={apiPriorMeds} onChange={(e) => setApiPriorMeds(e.target.checked)} />Took medication</label>
                  </div>
                )}
                {triageError && <div role="alert" className="p-2 rounded bg-rose-50 border border-rose-200 text-[11px] text-rose-900">{triageError}</div>}
                {triage.loadError && <div role="status" className="p-2 rounded bg-amber-50 border border-amber-200 text-[11px]">Server queue unavailable ({triage.loadError}); queue count shows the offline copy.</div>}
                <button
                  type="submit"
                  className="w-full py-3 bg-teal-800 hover:bg-teal-900 text-white rounded-xl font-bold text-xs flex items-center justify-center gap-1.5 shadow-xs"
                >
                  <Activity className="w-4 h-4" /> Save Vitals & Queue Patient
                </button>
              </form>
            )}

            {/* TAB: PATIENT SEARCH */}
            {mobileTab === 'patients' && (
              <div className="space-y-3">
                <div className="relative">
                  <Search className="w-3.5 h-3.5 absolute left-3 top-3 text-slate-400" />
                  <input
                    type="search"
                    placeholder="Search name, clinic ID, village..."
                    value={searchQuery}
                    onChange={(e) => setSearchQuery(e.target.value)}
                    className="w-full pl-8 pr-3 py-2 text-xs rounded-xl"
                  />
                </div>

                <div className="space-y-2">
                  {filteredPatients.map((pat) => (
                    <div
                      key={pat.id}
                      onClick={() => {
                        setSelectedPatientId(pat.id);
                        setMobileTab('triage');
                      }}
                      className="p-3 bg-white dark:bg-slate-800 rounded-xl border border-slate-200 dark:border-slate-700 flex items-center justify-between text-xs cursor-pointer hover:border-teal-700"
                    >
                      <div>
                        <div className="font-bold text-slate-900 dark:text-white">
                          {pat.fullName}
                        </div>
                        <div className="text-[10px] text-slate-500">
                          {pat.age}y &bull; {pat.gender} &bull; {pat.village}
                        </div>
                        <div className="text-[9px] font-mono text-teal-700 dark:text-teal-400">
                          {pat.clinicNumber}
                        </div>
                      </div>
                      <span className="text-[10px] px-2 py-1 bg-slate-100 dark:bg-slate-900 rounded font-semibold text-teal-800 dark:text-teal-400">
                        Intake &rarr;
                      </span>
                    </div>
                  ))}
                </div>
              </div>
            )}

            {/* TAB: QR SCANNER */}
            {mobileTab === 'scanner' && (
              <div className="space-y-4 text-center">
                <div className="border-b border-slate-200 dark:border-slate-700 pb-2 flex items-center justify-between">
                  <h3 className="text-xs font-bold text-slate-900 dark:text-white">
                    Optical QR Code Scanner
                  </h3>
                  <button
                    onClick={() => setMobileTab('home')}
                    className="text-[11px] text-teal-700 font-semibold"
                  >
                    Back
                  </button>
                </div>

                {scannedFeedback ? (
                  <div className="p-3 rounded-xl bg-emerald-100 text-emerald-800 text-xs font-semibold">
                    {scannedFeedback}
                  </div>
                ) : (
                  <div className="relative w-48 h-48 mx-auto bg-slate-900 rounded-2xl flex flex-col items-center justify-center border-2 border-dashed border-teal-500 p-4">
                    <QrCode className="w-16 h-16 text-teal-400 opacity-60" />
                    <div className="text-[10px] text-teal-200 mt-2 font-mono">
                      Align Card Inside Frame
                    </div>
                  </div>
                )}

                <div className="text-left space-y-1.5 pt-2">
                  <div className="text-[11px] font-semibold text-slate-500">
                    Or Tap Demo Cards to Simulate Scan:
                  </div>
                  {patients.slice(0, 3).map((pat) => (
                    <button
                      key={pat.id}
                      onClick={() => handleSimulateQrScan(pat)}
                      className="w-full p-2 rounded-lg bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-left text-xs flex items-center justify-between hover:border-teal-700"
                    >
                      <span className="font-semibold">{pat.fullName}</span>
                      <span className="text-[10px] font-mono text-slate-500">
                        {pat.clinicNumber}
                      </span>
                    </button>
                  ))}
                </div>
              </div>
            )}

            {/* TAB: CONSULT */}
            {mobileTab === 'consult' && (
              <div className="space-y-3">
                <div className="border-b border-slate-200 dark:border-slate-700 pb-2 flex items-center justify-between">
                  <h3 className="text-xs font-bold text-slate-900 dark:text-white">
                    Mobile Consultation
                  </h3>
                  <button
                    onClick={() => setMobileTab('home')}
                    className="text-[11px] text-teal-700 font-semibold"
                  >
                    Back
                  </button>
                </div>

                <div className="p-3 bg-white dark:bg-slate-800 rounded-xl border border-slate-200 dark:border-slate-700 space-y-2">
                  <div className="font-bold text-sm text-slate-900 dark:text-white">
                    {activePatient.fullName}
                  </div>
                  <div className="text-xs text-slate-500">
                    {activePatient.clinicNumber} &bull; {activePatient.age}y &bull;{' '}
                    {activePatient.village}
                  </div>
                  <div className="pt-2 border-t border-slate-100 dark:border-slate-700 flex items-center justify-between">
                    <span className="text-[11px] text-slate-600 dark:text-slate-400">
                      Offline Clinical Record
                    </span>
                    <button
                      onClick={() => {
                        if (onSelectPatientForConsult) {
                          onSelectPatientForConsult(activePatient.id);
                        }
                      }}
                      className="px-3 py-1.5 bg-teal-800 text-white rounded-lg text-xs font-semibold"
                    >
                      Open Full Consultation &rarr;
                    </button>
                  </div>
                </div>
              </div>
            )}
          </div>

          {/* Sticky Mobile Bottom Navigation Bar */}
          <div className="absolute bottom-0 left-0 right-0 h-16 bg-white dark:bg-slate-900 border-t border-slate-200 dark:border-slate-800 grid grid-cols-4 items-center text-center">
            <button
              onClick={() => setMobileTab('home')}
              className={`flex flex-col items-center justify-center py-1 ${
                mobileTab === 'home'
                  ? 'text-teal-800 dark:text-teal-400 font-bold'
                  : 'text-slate-400 hover:text-slate-600'
              }`}
            >
              <Smartphone className="w-4 h-4" />
              <span className="text-[10px] mt-0.5">Home</span>
            </button>
            <button
              onClick={() => setMobileTab('triage')}
              className={`flex flex-col items-center justify-center py-1 ${
                mobileTab === 'triage'
                  ? 'text-teal-800 dark:text-teal-400 font-bold'
                  : 'text-slate-400 hover:text-slate-600'
              }`}
            >
              <Activity className="w-4 h-4" />
              <span className="text-[10px] mt-0.5">Triage</span>
            </button>
            <button
              onClick={() => setMobileTab('patients')}
              className={`flex flex-col items-center justify-center py-1 ${
                mobileTab === 'patients'
                  ? 'text-teal-800 dark:text-teal-400 font-bold'
                  : 'text-slate-400 hover:text-slate-600'
              }`}
            >
              <Users className="w-4 h-4" />
              <span className="text-[10px] mt-0.5">Patients</span>
            </button>
            <button
              onClick={() => setMobileTab('scanner')}
              className={`flex flex-col items-center justify-center py-1 ${
                mobileTab === 'scanner'
                  ? 'text-teal-800 dark:text-teal-400 font-bold'
                  : 'text-slate-400 hover:text-slate-600'
              }`}
            >
              <QrCode className="w-4 h-4" />
              <span className="text-[10px] mt-0.5">QR Scan</span>
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
