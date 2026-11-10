/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Doctor Consultation Workstation
 * Opes Health Systems
 */

import React, { useState } from 'react';
import {
  Stethoscope,
  Activity,
  Pill,
  TestTube2,
  CalendarPlus,
  FileCheck2,
  AlertTriangle,
  Plus,
  Trash2,
  CheckCircle,
  HelpCircle,
  Clock,
  Printer,
} from 'lucide-react';
import {
  Language,
  ClinicalEncounter,
  LabTestOrder,
  PrescribedItem,
  VitalSigns,
  Patient,
  PreconsultRecord,
} from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { PharmacyLabelModal } from './PharmacyLabelModal.tsx';
import { VitalsTrendChart } from './VitalsTrendChart.tsx';
import { TrendingUp } from 'lucide-react';

interface DoctorConsultationProps {
  language: Language;
  selectedPatientId: string;
  onSelectPatient: (id: string) => void;
  onOpenEncounterSlip: (encounter: ClinicalEncounter) => void;
  onDataMutated: () => void;
}

export const DoctorConsultation: React.FC<DoctorConsultationProps> = ({
  language,
  selectedPatientId,
  onSelectPatient,
  onOpenEncounterSlip,
  onDataMutated,
}) => {
  const t = translations[language];

  const patients = offlineDb.getPatients();
  const preconsultQueue = offlineDb.getPreconsultQueue();
  const inventory = offlineDb.getInventory();

  // Selected Patient Details
  const activePatient = patients.find((p) => p.id === selectedPatientId);
  const activePreconsult = preconsultQueue.find((pc) => pc.patientId === selectedPatientId);

  // Form State
  const [clinicianName, setClinicianName] = useState('Dr. Michael Chen');
  const [clinicianRole, setClinicianRole] = useState<'doctor' | 'nurse'>('doctor');
  const [examNotes, setExamNotes] = useState('');
  const [primaryDiagnosis, setPrimaryDiagnosis] = useState('');
  const [secondaryDiagnosis, setSecondaryDiagnosis] = useState('');

  // Lab Tests State
  const [labTests, setLabTests] = useState<LabTestOrder[]>([]);
  const [newTestName, setNewTestName] = useState('Malaria RDT (Ag/Pf)');
  const [newTestResult, setNewTestResult] = useState('Negative / Non-Reactive');

  // Prescriptions State
  const [prescriptions, setPrescriptions] = useState<PrescribedItem[]>([]);
  const [labelModalPrescription, setLabelModalPrescription] = useState<PrescribedItem | null>(null);
  const [selectedMedId, setSelectedMedId] = useState(inventory[0]?.id || '');
  const [dosage, setDosage] = useState('500mg');
  const [frequency, setFrequency] = useState(t.freqTDS);
  const [durationDays, setDurationDays] = useState<number>(5);
  const [quantityDispensed, setQuantityDispensed] = useState<number>(15);
  const [instructions, setInstructions] = useState('Take after meals with plenty of water.');

  // Follow-up State
  const [followUpRequired, setFollowUpRequired] = useState(true);
  const [followUpDate, setFollowUpDate] = useState(() => {
    const d = new Date();
    d.setDate(d.getDate() + 7);
    return d.toISOString().split('T')[0];
  });
  const [followUpReason, setFollowUpReason] = useState('Evaluate clinical response and vital signs stability');

  const [notification, setNotification] = useState<string | null>(null);
  const [showVitalsChart, setShowVitalsChart] = useState(false);

  const selectedInventoryItem = inventory.find((i) => i.id === selectedMedId);

  const commonDiagnoses = [
    'Malaria (Uncomplicated)',
    'Acute Bronchitis / URTI',
    'Hypertension (Stage 1-2)',
    'Type 2 Diabetes Mellitus',
    'Acute Gastroenteritis',
    'Bacterial Skin Infection / Impetigo',
    'Musculoskeletal Strain / Back Pain',
    'Urinary Tract Infection (UTI)',
  ];

  const handleAddLabTest = () => {
    const test: LabTestOrder = {
      id: `lt-${Date.now()}`,
      testName: newTestName,
      result: newTestResult,
      conductedAt: new Date().toISOString(),
    };
    setLabTests([...labTests, test]);
  };

  const handleRemoveLabTest = (id: string) => {
    setLabTests(labTests.filter((lt) => lt.id !== id));
  };

  const handleAddPrescription = () => {
    if (!selectedInventoryItem) return;
    const item: PrescribedItem = {
      medicationId: selectedInventoryItem.id,
      medicationName: selectedInventoryItem.name,
      dosage,
      frequency,
      durationDays: Number(durationDays) || 5,
      quantityDispensed: Number(quantityDispensed) || 10,
      instructions,
    };
    setPrescriptions([...prescriptions, item]);
  };

  const handleRemovePrescription = (index: number) => {
    setPrescriptions(prescriptions.filter((_, idx) => idx !== index));
  };

  const handleSaveEncounter = (e: React.FormEvent) => {
    e.preventDefault();
    if (!activePatient || !primaryDiagnosis.trim()) return;

    const vitalsToRecord: VitalSigns = activePreconsult?.vitals || {
      systolicBp: 120,
      diastolicBp: 80,
      heartRate: 72,
      temperatureC: 37.0,
    };

    const saved = offlineDb.createEncounter({
      patientId: activePatient.id,
      patientName: activePatient.fullName,
      clinicNumber: activePatient.clinicNumber,
      preconsultId: activePreconsult?.id,
      clinicianName,
      clinicianRole,
      chiefComplaint: activePreconsult?.reasonForVisit || 'Medical consultation',
      examinationNotes: examNotes || 'Patient examined, findings consistent with clinical diagnosis.',
      primaryDiagnosis: primaryDiagnosis.trim(),
      secondaryDiagnosis: secondaryDiagnosis.trim() || undefined,
      vitals: vitalsToRecord,
      labTests,
      prescriptions,
      followUpRequired,
      followUpDate: followUpRequired ? followUpDate : undefined,
      followUpReason: followUpRequired ? followUpReason : undefined,
    });

    onDataMutated();
    setNotification(t.encounterSaved);

    // Open printable slip
    onOpenEncounterSlip(saved);

    // Reset local fields
    setExamNotes('');
    setPrimaryDiagnosis('');
    setSecondaryDiagnosis('');
    setLabTests([]);
    setPrescriptions([]);

    setTimeout(() => {
      setNotification(null);
    }, 4000);
  };

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-8">
      {/* Header */}
      <div className="border-b border-slate-200 dark:border-slate-800 pb-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
            {t.consultTitle}
          </h1>
          <p className="text-sm text-slate-500 dark:text-slate-400 mt-1">
            {t.consultSubtitle}
          </p>
        </div>

        {/* Patient Switcher Dropdown */}
        <div className="flex items-center gap-3">
          <label className="text-xs font-semibold text-slate-700 dark:text-slate-300">
            Current Patient:
          </label>
          <select
            value={selectedPatientId}
            onChange={(e) => onSelectPatient(e.target.value)}
            className="px-3 py-2 text-xs font-medium rounded-lg border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-800 text-slate-900 dark:text-white shadow-xs focus:ring-2 focus:ring-teal-500"
          >
            <option value="">-- Choose from Waiting Queue --</option>
            {preconsultQueue.map((item) => (
              <option key={item.patientId} value={item.patientId}>
                {item.patientName} ({item.clinicNumber}) [{item.triageAcuity.toUpperCase()}]
              </option>
            ))}
            {patients
              .filter((p) => !preconsultQueue.some((q) => q.patientId === p.id))
              .map((p) => (
                <option key={p.id} value={p.id}>
                  {p.fullName} ({p.clinicNumber}) - [Direct Chart]
                </option>
              ))}
          </select>
        </div>
      </div>

      {notification && (
        <div className="p-4 rounded-xl bg-teal-50 dark:bg-teal-950/40 border border-teal-200 dark:border-teal-800 text-teal-800 dark:text-teal-200 flex items-center gap-3 text-sm">
          <CheckCircle className="w-5 h-5 text-teal-600 shrink-0" />
          <span>{notification}</span>
        </div>
      )}

      {!activePatient ? (
        <div className="py-16 text-center bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-8 space-y-3">
          <Stethoscope className="w-10 h-10 text-slate-300 dark:text-slate-600 mx-auto" />
          <h2 className="text-base font-semibold text-slate-900 dark:text-white">
            {t.selectPatientPrompt}
          </h2>
          <p className="text-xs text-slate-500 max-w-md mx-auto">
            Choose a waiting patient using the dropdown at the top right, or switch to the Triage & Pre-Consult tab to screen incoming patients.
          </p>
        </div>
      ) : (
        <div className="space-y-6">
          {/* Patient Overview & Pre-Consultation Summary Banner */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl p-6 border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-slate-100 dark:border-slate-800 pb-4">
              <div>
                <div className="flex items-center gap-2">
                  <h2 className="text-lg font-bold text-slate-900 dark:text-white">
                    {activePatient.fullName}
                  </h2>
                  <span className="font-mono text-xs px-2 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
                    {activePatient.clinicNumber}
                  </span>
                </div>
                <div className="text-xs text-slate-500 dark:text-slate-400 mt-1">
                  <span>{activePatient.age} years old</span>
                  <span className="mx-1.5">·</span>
                  <span className="capitalize">{activePatient.gender}</span>
                  <span className="mx-1.5">·</span>
                  <span>Village: {activePatient.village}</span>
                  <span className="mx-1.5">·</span>
                  <span>{activePatient.phone}</span>
                </div>
              </div>

              {/* Triage Acuity Badge */}
              {activePreconsult && (
                <div className="flex items-center gap-2">
                  <span className="text-xs text-slate-500 font-medium">Triage Acuity:</span>
                  <span
                    className={`font-semibold uppercase tracking-wider text-xs px-2.5 py-1 rounded-md ${
                      activePreconsult.triageAcuity === 'emergency'
                        ? 'bg-rose-100 text-rose-800 dark:bg-rose-950 dark:text-rose-300'
                        : activePreconsult.triageAcuity === 'urgent'
                        ? 'bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300'
                        : 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300'
                    }`}
                  >
                    {t[activePreconsult.triageAcuity]}
                  </span>
                </div>
              )}
            </div>

            {/* Structured Pre-Consult Highlights */}
            {activePreconsult ? (
              <div className="bg-slate-50 dark:bg-slate-800/50 rounded-xl p-4 border border-slate-200 dark:border-slate-800 space-y-3">
                <div className="flex items-center gap-2 text-xs font-bold text-slate-900 dark:text-white uppercase tracking-wider">
                  <Activity className="w-4 h-4 text-teal-600" />
                  <span>{t.preconsultSummary}</span>
                </div>

                <div className="grid grid-cols-1 md:grid-cols-3 gap-4 text-xs">
                  <div>
                    <span className="font-semibold text-slate-500 dark:text-slate-400 block mb-0.5">
                      Chief Complaint / Reason:
                    </span>
                    <span className="text-slate-900 dark:text-white font-medium">
                      {activePreconsult.reasonForVisit}
                    </span>
                  </div>

                  <div>
                    <span className="font-semibold text-slate-500 dark:text-slate-400 block mb-0.5">
                      Symptoms & Duration:
                    </span>
                    <span className="text-slate-900 dark:text-white font-medium">
                      {activePreconsult.symptoms.join(', ')} ({activePreconsult.durationValue} {activePreconsult.durationUnit})
                    </span>
                    {activePreconsult.symptomNotes && (
                      <p className="text-[11px] text-slate-500 mt-0.5 italic">
                        "{activePreconsult.symptomNotes}"
                      </p>
                    )}
                  </div>

                  <div>
                    <span className="font-semibold text-slate-500 dark:text-slate-400 block mb-0.5">
                      Prior Medication & Pain:
                    </span>
                    <div className="text-slate-900 dark:text-white font-medium">
                      {activePreconsult.tookPriorMedication ? (
                        <span className="text-amber-600 dark:text-amber-400">
                          Yes: {activePreconsult.priorMedicationDetails || 'Self-medicated'}
                        </span>
                      ) : (
                        <span>None taken before clinic</span>
                      )}
                      <span className="mx-1">·</span>
                      <span className="font-bold text-teal-600">Pain {activePreconsult.painScore}/10</span>
                    </div>
                  </div>
                </div>

                {/* Vitals Ribbon */}
                {activePreconsult.vitals && (
                  <div className="pt-2 border-t border-slate-200 dark:border-slate-700/60 flex flex-wrap gap-4 text-xs font-mono tabular-nums text-slate-700 dark:text-slate-300">
                    {activePreconsult.vitals.systolicBp && activePreconsult.vitals.diastolicBp && (
                      <span className="font-semibold">
                        BP: {activePreconsult.vitals.systolicBp}/{activePreconsult.vitals.diastolicBp} mmHg
                      </span>
                    )}
                    {activePreconsult.vitals.heartRate && (
                      <span>HR: {activePreconsult.vitals.heartRate} bpm</span>
                    )}
                    {activePreconsult.vitals.temperatureC && (
                      <span
                        className={
                          activePreconsult.vitals.temperatureC >= 38.3
                            ? 'font-bold text-rose-600 dark:text-rose-400'
                            : ''
                        }
                      >
                        Temp: {activePreconsult.vitals.temperatureC}°C
                      </span>
                    )}
                    {activePreconsult.vitals.spO2Percent && (
                      <span>SpO2: {activePreconsult.vitals.spO2Percent}%</span>
                    )}
                    {activePreconsult.vitals.bloodGlucoseMgDl && (
                      <span>Glucose: {activePreconsult.vitals.bloodGlucoseMgDl} mg/dL</span>
                    )}
                  </div>
                )}

                {/* Vitals Trends Line Chart Toggle */}
                <div className="pt-2 border-t border-slate-200 dark:border-slate-700/60 flex items-center justify-between">
                  <button
                    type="button"
                    onClick={() => setShowVitalsChart(!showVitalsChart)}
                    className="flex items-center gap-1.5 text-xs font-semibold text-teal-600 dark:text-teal-400 hover:underline"
                  >
                    <TrendingUp className="w-3.5 h-3.5" />
                    <span>{showVitalsChart ? 'Hide Historical Vitals Chart' : 'View Historical Vitals Trends (Recharts Line Chart)'}</span>
                  </button>
                  <span className="text-[11px] text-slate-400">BP, HR, Temp, Glucose</span>
                </div>

                {showVitalsChart && (
                  <div className="pt-2">
                    <VitalsTrendChart
                      patientId={activePatient.id}
                      patientName={activePatient.fullName}
                      language={language}
                    />
                  </div>
                )}
              </div>
            ) : (
              <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl text-xs text-slate-500">
                Direct chart consultation (Pre-consult questionnaire was skipped or not required).
              </div>
            )}
          </div>

          <form onSubmit={handleSaveEncounter} className="space-y-6">
            {/* 1. Clinical Examination & Diagnosis */}
            <div className="bg-white dark:bg-slate-900 rounded-2xl p-6 border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
              <h2 className="text-base font-semibold text-slate-900 dark:text-white flex items-center gap-2">
                <Stethoscope className="w-5 h-5 text-teal-600" />
                <span>Clinical Examination & Diagnosis</span>
              </h2>

              <div className="space-y-2">
                <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300">
                  {t.examNotesTitle}
                </label>
                <textarea
                  rows={3}
                  value={examNotes}
                  onChange={(e) => setExamNotes(e.target.value)}
                  placeholder={t.examNotesPlaceholder}
                  className="w-full px-3.5 py-2.5 text-sm rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500 leading-relaxed"
                />
              </div>

              {/* Diagnosis Inputs */}
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <div className="space-y-1.5">
                  <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300">
                    {t.primaryDiagnosis} *
                  </label>
                  <input
                    type="text"
                    required
                    value={primaryDiagnosis}
                    onChange={(e) => setPrimaryDiagnosis(e.target.value)}
                    placeholder="e.g. Malaria (Uncomplicated)"
                    className="w-full px-3.5 py-2 text-sm rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500"
                  />
                  {/* Quick Select Common Diagnoses */}
                  <div className="flex flex-wrap gap-1.5 pt-1">
                    {commonDiagnoses.map((diag) => (
                      <button
                        key={diag}
                        type="button"
                        onClick={() => setPrimaryDiagnosis(diag)}
                        className="text-[11px] px-2 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 hover:bg-teal-50 dark:hover:bg-teal-950 hover:text-teal-700 transition-colors"
                      >
                        + {diag}
                      </button>
                    ))}
                  </div>
                </div>

                <div className="space-y-1.5">
                  <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300">
                    {t.secondaryDiagnosis}
                  </label>
                  <input
                    type="text"
                    value={secondaryDiagnosis}
                    onChange={(e) => setSecondaryDiagnosis(e.target.value)}
                    placeholder="e.g. Mild dehydration, Nutritional deficiency"
                    className="w-full px-3.5 py-2 text-sm rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500"
                  />
                </div>
              </div>
            </div>

            {/* 2. Rapid Diagnostic Tests */}
            <div className="bg-white dark:bg-slate-900 rounded-2xl p-6 border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
              <div className="flex items-center justify-between border-b border-slate-100 dark:border-slate-800 pb-3">
                <h2 className="text-base font-semibold text-slate-900 dark:text-white flex items-center gap-2">
                  <TestTube2 className="w-5 h-5 text-teal-600" />
                  <span>{t.labTestsTitle}</span>
                </h2>
              </div>

              {/* Order Test Form */}
              <div className="flex flex-col sm:flex-row items-center gap-3 bg-slate-50 dark:bg-slate-800/40 p-3.5 rounded-xl border border-slate-200 dark:border-slate-800">
                <select
                  value={newTestName}
                  onChange={(e) => setNewTestName(e.target.value)}
                  className="w-full sm:w-1/2 px-3 py-2 text-xs rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white"
                >
                  <option value="Malaria RDT (Ag/Pf)">Malaria RDT (Ag/Pf)</option>
                  <option value="Blood Glucose (Strip)">Blood Glucose (Strip)</option>
                  <option value="Rapid HIV 1/2 Test">Rapid HIV 1/2 Test</option>
                  <option value="Urine Dipstick (Prot/Gluc)">Urine Dipstick (Prot/Gluc)</option>
                  <option value="Hemoglobin (Hb)">Hemoglobin (Hb)</option>
                  <option value="COVID-19 Rapid Ag">COVID-19 Rapid Ag</option>
                </select>

                <input
                  type="text"
                  value={newTestResult}
                  onChange={(e) => setNewTestResult(e.target.value)}
                  placeholder="Result (e.g. Positive, Negative, 142 mg/dL)"
                  className="w-full sm:w-1/3 px-3 py-2 text-xs rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white"
                />

                <button
                  type="button"
                  onClick={handleAddLabTest}
                  className="w-full sm:w-auto px-4 py-2 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold whitespace-nowrap transition-colors"
                >
                  + Add Test
                </button>
              </div>

              {/* Recorded Tests Table */}
              {labTests.length > 0 && (
                <div className="divide-y divide-slate-100 dark:divide-slate-800 border border-slate-100 dark:border-slate-800 rounded-xl overflow-hidden">
                  {labTests.map((lt) => (
                    <div
                      key={lt.id}
                      className="px-4 py-2.5 flex items-center justify-between text-xs bg-white dark:bg-slate-900"
                    >
                      <div className="flex items-center gap-3">
                        <span className="font-semibold text-slate-900 dark:text-white">
                          {lt.testName}
                        </span>
                        <span className="px-2 py-0.5 rounded font-mono text-[11px] bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
                          {lt.result}
                        </span>
                      </div>
                      <button
                        type="button"
                        onClick={() => handleRemoveLabTest(lt.id)}
                        className="text-slate-400 hover:text-rose-600 p-1"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    </div>
                  ))}
                </div>
              )}
            </div>

            {/* 3. Pharmacy Dispensing & Prescription */}
            <div className="bg-white dark:bg-slate-900 rounded-2xl p-6 border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
              <div className="flex items-center justify-between border-b border-slate-100 dark:border-slate-800 pb-3">
                <h2 className="text-base font-semibold text-slate-900 dark:text-white flex items-center gap-2">
                  <Pill className="w-5 h-5 text-teal-600" />
                  <span>{t.rxTitle}</span>
                </h2>
                <span className="text-xs text-slate-500">
                  Deducts automatically from onboard van inventory
                </span>
              </div>

              {/* Dispense Row Form */}
              <div className="bg-slate-50 dark:bg-slate-800/40 p-4 rounded-xl border border-slate-200 dark:border-slate-800 space-y-3">
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                  <div>
                    <label className="block text-[11px] font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      {t.selectMedication}
                    </label>
                    <select
                      value={selectedMedId}
                      onChange={(e) => setSelectedMedId(e.target.value)}
                      className="w-full px-3 py-2 text-xs rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white"
                    >
                      {inventory.map((item) => (
                        <option key={item.id} value={item.id}>
                          {item.name} ({item.stockQuantity} {item.unit} {t.stockAvailable})
                        </option>
                      ))}
                    </select>
                  </div>

                  <div>
                    <label className="block text-[11px] font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      {t.dosage}
                    </label>
                    <input
                      type="text"
                      value={dosage}
                      onChange={(e) => setDosage(e.target.value)}
                      placeholder="e.g. 500mg or 1 strip"
                      className="w-full px-3 py-2 text-xs rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white"
                    />
                  </div>

                  <div>
                    <label className="block text-[11px] font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      {t.frequency}
                    </label>
                    <select
                      value={frequency}
                      onChange={(e) => setFrequency(e.target.value)}
                      className="w-full px-3 py-2 text-xs rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white"
                    >
                      <option value={t.freqTDS}>{t.freqTDS}</option>
                      <option value={t.freqBD}>{t.freqBD}</option>
                      <option value={t.freqOD}>{t.freqOD}</option>
                      <option value={t.freqQDS}>{t.freqQDS}</option>
                      <option value={t.freqPRN}>{t.freqPRN}</option>
                    </select>
                  </div>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                  <div>
                    <label className="block text-[11px] font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      {t.durationDays}
                    </label>
                    <input
                      type="number"
                      min="1"
                      max="90"
                      value={durationDays}
                      onChange={(e) => setDurationDays(parseInt(e.target.value, 10))}
                      className="w-full px-3 py-2 text-xs rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white font-mono"
                    />
                  </div>

                  <div>
                    <label className="block text-[11px] font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      {t.quantity}
                    </label>
                    <input
                      type="number"
                      min="1"
                      max="200"
                      value={quantityDispensed}
                      onChange={(e) => setQuantityDispensed(parseInt(e.target.value, 10))}
                      className="w-full px-3 py-2 text-xs rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white font-mono"
                    />
                  </div>

                  <div>
                    <label className="block text-[11px] font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Patient Instructions
                    </label>
                    <input
                      type="text"
                      value={instructions}
                      onChange={(e) => setInstructions(e.target.value)}
                      placeholder="e.g. Take with food, finish course"
                      className="w-full px-3 py-2 text-xs rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white"
                    />
                  </div>
                </div>

                <div className="flex justify-end pt-1">
                  <button
                    type="button"
                    onClick={handleAddPrescription}
                    className="flex items-center gap-1.5 px-4 py-2 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold shadow-xs transition-colors"
                  >
                    <Plus className="w-3.5 h-3.5" />
                    <span>{t.addPrescription}</span>
                  </button>
                </div>
              </div>

              {/* Prescription Items Table */}
              {prescriptions.length > 0 && (
                <div className="divide-y divide-slate-100 dark:divide-slate-800 border border-slate-100 dark:border-slate-800 rounded-xl overflow-hidden">
                  {prescriptions.map((p, idx) => (
                    <div
                      key={idx}
                      className="px-4 py-3 flex items-center justify-between text-xs bg-white dark:bg-slate-900"
                    >
                      <div>
                        <div className="font-bold text-slate-900 dark:text-white">
                          {p.medicationName} — <span className="font-normal">{p.dosage}</span>
                        </div>
                        <div className="text-slate-500 dark:text-slate-400 mt-0.5">
                          <span>{p.frequency}</span>
                          <span className="mx-1.5">·</span>
                          <span>{p.durationDays} days</span>
                          <span className="mx-1.5">·</span>
                          <span className="font-mono font-medium">Qty: {p.quantityDispensed}</span>
                          <span className="mx-1.5">·</span>
                          <span className="italic">{p.instructions}</span>
                        </div>
                      </div>
                      <div className="flex items-center gap-2">
                        <button
                          type="button"
                          onClick={() => setLabelModalPrescription(p)}
                          className="flex items-center gap-1 px-2.5 py-1 rounded bg-teal-50 dark:bg-teal-950 text-teal-700 dark:text-teal-300 hover:bg-teal-100 dark:hover:bg-teal-900 text-[11px] font-semibold transition-colors"
                        >
                          <Printer className="w-3 h-3" />
                          <span>Packet Label</span>
                        </button>
                        <button
                          type="button"
                          onClick={() => handleRemovePrescription(idx)}
                          className="text-slate-400 hover:text-rose-600 p-1"
                        >
                          <Trash2 className="w-4 h-4" />
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>

            {/* 4. Follow-Up Revisit Scheduling */}
            <div className="bg-white dark:bg-slate-900 rounded-2xl p-6 border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
              <div className="flex items-center justify-between border-b border-slate-100 dark:border-slate-800 pb-3">
                <h2 className="text-base font-semibold text-slate-900 dark:text-white flex items-center gap-2">
                  <CalendarPlus className="w-5 h-5 text-teal-600" />
                  <span>{t.scheduleFollowUpPrompt}</span>
                </h2>
                <label className="flex items-center gap-2 text-xs font-medium cursor-pointer">
                  <input
                    type="checkbox"
                    checked={followUpRequired}
                    onChange={(e) => setFollowUpRequired(e.target.checked)}
                    className="w-4 h-4 rounded text-teal-600 focus:ring-teal-500"
                  />
                  <span>Require Follow-Up</span>
                </label>
              </div>

              {followUpRequired && (
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 text-xs">
                  <div>
                    <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      {t.followUpDate} *
                    </label>
                    <input
                      type="date"
                      required
                      value={followUpDate}
                      onChange={(e) => setFollowUpDate(e.target.value)}
                      className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white font-mono"
                    />
                  </div>

                  <div>
                    <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      {t.followUpReason}
                    </label>
                    <input
                      type="text"
                      value={followUpReason}
                      onChange={(e) => setFollowUpReason(e.target.value)}
                      placeholder="e.g. Check temperature and fever resolution, BP check"
                      className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white"
                    />
                  </div>
                </div>
              )}
            </div>

            {/* Complete Encounter Action Bar */}
            <div className="p-4 bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm flex flex-col sm:flex-row items-center justify-between gap-4">
              <div className="text-xs text-slate-500">
                <span>Clinician: <strong>{clinicianName}</strong></span>
                <span className="mx-2">·</span>
                <span>Date: {new Date().toLocaleDateString()}</span>
              </div>

              <button
                type="submit"
                className="w-full sm:w-auto px-6 py-3 rounded-xl bg-teal-600 hover:bg-teal-700 text-white font-bold text-sm shadow-md shadow-teal-600/20 transition-all flex items-center justify-center gap-2"
              >
                <Printer className="w-4 h-4" />
                <span>{t.completeEncounter}</span>
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Pharmacy Label Print Modal */}
      {labelModalPrescription && activePatient && (
        <PharmacyLabelModal
          prescription={labelModalPrescription}
          patientName={activePatient.fullName}
          clinicNumber={activePatient.clinicNumber}
          language={language}
          onClose={() => setLabelModalPrescription(null)}
        />
      )}
    </div>
  );
};
