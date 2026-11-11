/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR Clinical Intake Wizard
 * Standardized 5-step patient admission, vital signs, assessment & initial diagnosis workflow
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { Patient, VitalSigns, TriageAcuity, ClinicalEncounter } from '../types/index.ts';
import {
  User,
  Activity,
  FileText,
  CheckCircle,
  Clipboard,
  AlertCircle,
  ChevronRight,
  ChevronLeft,
  Save,
  Search,
  RotateCcw,
} from 'lucide-react';

type Step = 'patient' | 'vitals' | 'assessment' | 'diagnosis' | 'summary';

export const ClinicalIntakeWizard: React.FC = () => {
  const [currentStep, setCurrentStep] = useState<Step>('patient');
  const [searchQuery, setSearchQuery] = useState('');
  const [selectedPatient, setSelectedPatient] = useState<Patient | null>(null);
  const [savedSuccess, setSavedSuccess] = useState<boolean>(false);

  const [vitals, setVitals] = useState<VitalSigns>({
    systolicBp: 120,
    diastolicBp: 80,
    heartRate: 76,
    temperatureC: 37.0,
    spO2Percent: 98,
    respiratoryRate: 16,
    weightKg: 68,
  });

  const [assessment, setAssessment] = useState({
    chiefComplaint: '',
    duration: '2 days',
    painScore: 2,
    acuity: 'routine' as TriageAcuity,
    examinationNotes: '',
  });

  const [diagnosis, setDiagnosis] = useState({
    primary: '',
    secondary: '',
    plan: '',
  });

  const allPatients = useMemo(() => offlineDb.getPatients(), [savedSuccess]);

  const filteredPatients = useMemo(() => {
    if (!searchQuery.trim()) return allPatients;
    return offlineDb.searchPatients(searchQuery);
  }, [allPatients, searchQuery]);

  const steps: { key: Step; label: string; icon: any }[] = [
    { key: 'patient', label: 'Patient', icon: User },
    { key: 'vitals', label: 'Vitals', icon: Activity },
    { key: 'assessment', label: 'Assessment', icon: Clipboard },
    { key: 'diagnosis', label: 'Diagnosis', icon: FileText },
    { key: 'summary', label: 'Summary', icon: CheckCircle },
  ];

  const handleNext = () => {
    const currentIndex = steps.findIndex((s) => s.key === currentStep);
    if (currentIndex < steps.length - 1) {
      setCurrentStep(steps[currentIndex + 1].key);
    }
  };

  const handleBack = () => {
    const currentIndex = steps.findIndex((s) => s.key === currentStep);
    if (currentIndex > 0) {
      setCurrentStep(steps[currentIndex - 1].key);
    }
  };

  const handleSave = () => {
    if (!selectedPatient) return;

    const currentUser = offlineDb.getCurrentUser();

    offlineDb.logActivity(
      'CREATE_ENCOUNTER',
      `Clinical Intake completed for ${selectedPatient.fullName}`,
      selectedPatient.id
    );

    const encounter: Omit<ClinicalEncounter, 'id'> = {
      patientId: selectedPatient.id,
      patientName: selectedPatient.fullName,
      clinicNumber: selectedPatient.clinicNumber,
      clinicianName: currentUser?.fullName || 'Dr. Kwame Mensah, MD',
      clinicianRole: currentUser?.clinicianRole || 'doctor',
      date: new Date().toISOString().split('T')[0],
      chiefComplaint: assessment.chiefComplaint || 'General outpatient evaluation',
      examinationNotes: assessment.examinationNotes || 'Alert, oriented, stable vital signs.',
      primaryDiagnosis: diagnosis.primary || 'Uncomplicated clinical presentation',
      secondaryDiagnosis: diagnosis.secondary,
      vitals: vitals,
      labTests: [],
      prescriptions: [],
      followUpRequired: false,
      encounterNotes: diagnosis.plan,
    };

    offlineDb.createEncounter(encounter);
    setSavedSuccess(true);
  };

  const handleReset = () => {
    setSavedSuccess(false);
    setCurrentStep('patient');
    setSelectedPatient(null);
    setAssessment({
      chiefComplaint: '',
      duration: '2 days',
      painScore: 2,
      acuity: 'routine',
      examinationNotes: '',
    });
    setDiagnosis({
      primary: '',
      secondary: '',
      plan: '',
    });
  };

  const renderStep = () => {
    switch (currentStep) {
      case 'patient':
        return (
          <div className="space-y-5">
            <div className="relative">
              <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 text-slate-400 h-4 w-4" />
              <input
                type="text"
                placeholder="Search patient by name, clinic number, or village..."
                className="w-full pl-10 pr-4 py-3 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm text-slate-900 dark:text-white focus:border-teal-600 focus:outline-none transition-colors"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
              />
            </div>

            {selectedPatient ? (
              <div className="p-5 bg-teal-50/70 dark:bg-teal-950/40 border border-teal-300 dark:border-teal-800 rounded-xl flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                <div className="flex items-center gap-3.5">
                  <div className="h-12 w-12 rounded-xl bg-teal-700 text-white flex items-center justify-center text-base font-bold shrink-0">
                    {selectedPatient.fullName[0]}
                  </div>
                  <div>
                    <div className="text-base font-bold text-slate-900 dark:text-white">
                      {selectedPatient.fullName}
                    </div>
                    <div className="text-xs text-slate-600 dark:text-slate-400 font-mono mt-0.5">
                      {selectedPatient.clinicNumber} · {selectedPatient.gender} · {selectedPatient.age} yrs · {selectedPatient.village}
                    </div>
                  </div>
                </div>
                <button
                  onClick={() => setSelectedPatient(null)}
                  className="px-3.5 py-2 text-xs font-semibold text-teal-700 dark:text-teal-300 bg-white dark:bg-slate-900 border border-teal-200 dark:border-teal-800 hover:bg-teal-100/50 rounded-lg transition-colors cursor-pointer self-start sm:self-auto"
                >
                  Change Patient
                </button>
              </div>
            ) : (
              <div className="space-y-2.5 max-h-80 overflow-y-auto pr-1">
                {filteredPatients.map((p) => (
                  <div
                    key={p.id}
                    onClick={() => setSelectedPatient(p)}
                    className="p-4 bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-xl hover:border-teal-600 dark:hover:border-teal-500 cursor-pointer transition-colors flex items-center justify-between group"
                  >
                    <div>
                      <div className="text-sm font-bold text-slate-900 dark:text-white">
                        {p.fullName}
                      </div>
                      <div className="text-xs text-slate-500 dark:text-slate-400 font-mono mt-0.5">
                        {p.clinicNumber} · {p.age}y {p.gender} · {p.village}
                      </div>
                    </div>
                    <ChevronRight className="h-4 w-4 text-slate-400 group-hover:text-teal-600 dark:group-hover:text-teal-400 transition-colors" />
                  </div>
                ))}
                {filteredPatients.length === 0 && (
                  <div className="text-center py-10 text-xs text-slate-500 dark:text-slate-400">
                    No matching patients found in local SQLite directory.
                  </div>
                )}
              </div>
            )}
          </div>
        );

      case 'vitals':
        return (
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-5">
            <div className="space-y-4">
              <label className="block">
                <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                  Blood Pressure (Systolic / Diastolic mmHg)
                </span>
                <div className="flex items-center gap-2 mt-1.5">
                  <input
                    type="number"
                    placeholder="Systolic"
                    className="w-full px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm font-mono text-slate-900 dark:text-white outline-none focus:border-teal-600"
                    value={vitals.systolicBp || ''}
                    onChange={(e) => setVitals({ ...vitals, systolicBp: Number(e.target.value) })}
                  />
                  <span className="text-slate-400 font-bold">/</span>
                  <input
                    type="number"
                    placeholder="Diastolic"
                    className="w-full px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm font-mono text-slate-900 dark:text-white outline-none focus:border-teal-600"
                    value={vitals.diastolicBp || ''}
                    onChange={(e) => setVitals({ ...vitals, diastolicBp: Number(e.target.value) })}
                  />
                </div>
              </label>

              <label className="block">
                <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                  Heart Rate (bpm)
                </span>
                <input
                  type="number"
                  className="w-full mt-1.5 px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm font-mono text-slate-900 dark:text-white outline-none focus:border-teal-600"
                  value={vitals.heartRate || ''}
                  onChange={(e) => setVitals({ ...vitals, heartRate: Number(e.target.value) })}
                />
              </label>

              <label className="block">
                <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                  Weight (kg)
                </span>
                <input
                  type="number"
                  step="0.5"
                  className="w-full mt-1.5 px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm font-mono text-slate-900 dark:text-white outline-none focus:border-teal-600"
                  value={vitals.weightKg || ''}
                  onChange={(e) => setVitals({ ...vitals, weightKg: Number(e.target.value) })}
                />
              </label>
            </div>

            <div className="space-y-4">
              <label className="block">
                <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                  Temperature (°C)
                </span>
                <input
                  type="number"
                  step="0.1"
                  className="w-full mt-1.5 px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm font-mono text-slate-900 dark:text-white outline-none focus:border-teal-600"
                  value={vitals.temperatureC || ''}
                  onChange={(e) => setVitals({ ...vitals, temperatureC: Number(e.target.value) })}
                />
              </label>

              <label className="block">
                <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                  Oxygen Saturation SpO2 (%)
                </span>
                <input
                  type="number"
                  className="w-full mt-1.5 px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm font-mono text-slate-900 dark:text-white outline-none focus:border-teal-600"
                  value={vitals.spO2Percent || ''}
                  onChange={(e) => setVitals({ ...vitals, spO2Percent: Number(e.target.value) })}
                />
              </label>

              <label className="block">
                <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                  Respiratory Rate (breaths/min)
                </span>
                <input
                  type="number"
                  className="w-full mt-1.5 px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm font-mono text-slate-900 dark:text-white outline-none focus:border-teal-600"
                  value={vitals.respiratoryRate || ''}
                  onChange={(e) => setVitals({ ...vitals, respiratoryRate: Number(e.target.value) })}
                />
              </label>
            </div>
          </div>
        );

      case 'assessment':
        return (
          <div className="space-y-5">
            <label className="block">
              <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                Chief Complaint
              </span>
              <textarea
                rows={2}
                className="w-full mt-1.5 px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm text-slate-900 dark:text-white outline-none focus:border-teal-600"
                placeholder="Primary reason for clinical presentation..."
                value={assessment.chiefComplaint}
                onChange={(e) => setAssessment({ ...assessment, chiefComplaint: e.target.value })}
              />
            </label>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <label className="block">
                <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                  Triage Acuity Level
                </span>
                <select
                  className="w-full mt-1.5 px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm font-semibold text-slate-900 dark:text-white outline-none focus:border-teal-600"
                  value={assessment.acuity}
                  onChange={(e) =>
                    setAssessment({ ...assessment, acuity: e.target.value as TriageAcuity })
                  }
                >
                  <option value="routine">Routine</option>
                  <option value="urgent">Urgent</option>
                  <option value="emergency">Emergency</option>
                </select>
              </label>

              <label className="block">
                <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                  Pain Score ({assessment.painScore} / 10)
                </span>
                <input
                  type="range"
                  min="0"
                  max="10"
                  className="w-full mt-3 accent-teal-600"
                  value={assessment.painScore}
                  onChange={(e) =>
                    setAssessment({ ...assessment, painScore: Number(e.target.value) })
                  }
                />
                <div className="flex justify-between text-[10px] text-slate-500 dark:text-slate-400 font-semibold mt-1">
                  <span>0 (None)</span>
                  <span>5 (Moderate)</span>
                  <span>10 (Severe)</span>
                </div>
              </label>
            </div>

            <label className="block">
              <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                Physical Examination Notes
              </span>
              <textarea
                rows={4}
                className="w-full mt-1.5 px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm text-slate-900 dark:text-white outline-none focus:border-teal-600"
                placeholder="Structured clinical exam findings..."
                value={assessment.examinationNotes}
                onChange={(e) =>
                  setAssessment({ ...assessment, examinationNotes: e.target.value })
                }
              />
            </label>
          </div>
        );

      case 'diagnosis':
        return (
          <div className="space-y-5">
            <label className="block">
              <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                Primary Diagnosis (ICD-10 / Clinical Impression)
              </span>
              <input
                type="text"
                className="w-full mt-1.5 px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm text-slate-900 dark:text-white outline-none focus:border-teal-600"
                placeholder="e.g., B50.9 Plasmodium falciparum malaria, unspecified"
                value={diagnosis.primary}
                onChange={(e) => setDiagnosis({ ...diagnosis, primary: e.target.value })}
              />
            </label>

            <label className="block">
              <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                Plan of Care & Clinical Orders
              </span>
              <textarea
                rows={5}
                className="w-full mt-1.5 px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm text-slate-900 dark:text-white outline-none focus:border-teal-600"
                placeholder="Medications, laboratory investigations, or follow-up instructions..."
                value={diagnosis.plan}
                onChange={(e) => setDiagnosis({ ...diagnosis, plan: e.target.value })}
              />
            </label>
          </div>
        );

      case 'summary':
        return (
          <div className="space-y-6">
            {savedSuccess ? (
              <div className="p-6 bg-emerald-50 dark:bg-emerald-950/50 border border-emerald-200 dark:border-emerald-800 rounded-2xl flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                <div className="flex items-start gap-3.5">
                  <CheckCircle className="h-6 w-6 text-emerald-600 dark:text-emerald-400 shrink-0 mt-0.5" />
                  <div>
                    <h3 className="text-sm font-bold text-emerald-950 dark:text-emerald-200">
                      Clinical Intake Saved to Offline SQLite Engine
                    </h3>
                    <p className="text-xs text-emerald-800 dark:text-emerald-300 mt-1">
                      Encounter for <strong>{selectedPatient?.fullName}</strong> has been committed and queued for PostgreSQL synchronization.
                    </p>
                  </div>
                </div>
                <button
                  onClick={handleReset}
                  className="px-4 py-2 rounded-xl bg-emerald-700 hover:bg-emerald-800 text-white text-xs font-semibold flex items-center gap-1.5 shrink-0 cursor-pointer"
                >
                  <RotateCcw className="w-3.5 h-3.5" />
                  <span>New Intake</span>
                </button>
              </div>
            ) : (
              <div className="p-5 bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-800 rounded-xl flex items-start gap-3.5">
                <CheckCircle className="h-5 w-5 text-teal-600 dark:text-teal-400 mt-0.5 shrink-0" />
                <div>
                  <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                    Intake Ready for Finalization
                  </h3>
                  <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
                    Verify the clinical summary below and click Commit Encounter to persist to the local SQLite database.
                  </p>
                </div>
              </div>
            )}

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-6 p-5 rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900">
              <div className="space-y-3">
                <div>
                  <div className="text-[11px] text-slate-400 font-semibold uppercase tracking-wider">
                    Patient
                  </div>
                  <div className="text-sm font-bold text-slate-900 dark:text-white mt-0.5">
                    {selectedPatient?.fullName} ({selectedPatient?.clinicNumber})
                  </div>
                </div>
                <div>
                  <div className="text-[11px] text-slate-400 font-semibold uppercase tracking-wider">
                    Recorded Vitals
                  </div>
                  <div className="text-xs font-mono text-slate-700 dark:text-slate-300 mt-0.5">
                    BP {vitals.systolicBp}/{vitals.diastolicBp} mmHg · HR {vitals.heartRate} bpm · Temp {vitals.temperatureC}°C · SpO2 {vitals.spO2Percent}%
                  </div>
                </div>
              </div>

              <div className="space-y-3">
                <div>
                  <div className="text-[11px] text-slate-400 font-semibold uppercase tracking-wider">
                    Primary Diagnosis
                  </div>
                  <div className="text-sm font-bold text-slate-900 dark:text-white mt-0.5">
                    {diagnosis.primary || 'General clinical evaluation'}
                  </div>
                </div>
                <div>
                  <div className="text-[11px] text-slate-400 font-semibold uppercase tracking-wider">
                    Triage Acuity
                  </div>
                  <div className="text-xs font-bold uppercase text-teal-700 dark:text-teal-400 mt-0.5">
                    {assessment.acuity}
                  </div>
                </div>
              </div>
            </div>
          </div>
        );
    }
  };

  return (
    <div className="max-w-4xl mx-auto px-4 sm:px-6 py-6">
      <div className="bg-white dark:bg-slate-900 rounded-2xl shadow-sm border border-slate-200 dark:border-slate-800 overflow-hidden">
        {/* Header */}
        <div className="px-6 py-6 bg-slate-50/70 dark:bg-slate-800/40 border-b border-slate-200 dark:border-slate-800">
          <div className="flex items-center justify-between gap-4 mb-6">
            <div>
              <h1 className="text-xl font-bold text-slate-900 dark:text-white">
                Clinical Intake Workflow
              </h1>
              <p className="text-slate-500 dark:text-slate-400 text-xs mt-0.5">
                Standardized admission, vital signs & initial diagnosis wizard
              </p>
            </div>
            <div className="h-10 w-10 bg-teal-700 dark:bg-teal-600 rounded-xl flex items-center justify-center text-white shrink-0">
              <Clipboard className="h-5 w-5" />
            </div>
          </div>

          {/* Responsive Stepper */}
          <div className="grid grid-cols-5 gap-2">
            {steps.map((step, idx) => {
              const Icon = step.icon;
              const isActive = currentStep === step.key;
              const isPast = steps.findIndex((s) => s.key === currentStep) > idx;

              return (
                <button
                  key={step.key}
                  type="button"
                  onClick={() => {
                    if (selectedPatient || step.key === 'patient') {
                      setCurrentStep(step.key);
                    }
                  }}
                  className={`flex flex-col sm:flex-row items-center justify-center gap-1.5 py-2 px-2 rounded-xl border text-xs font-semibold transition-colors cursor-pointer ${
                    isActive
                      ? 'bg-teal-700 dark:bg-teal-600 border-teal-700 dark:border-teal-600 text-white'
                      : isPast
                      ? 'bg-emerald-50 dark:bg-emerald-950/40 border-emerald-200 dark:border-emerald-800 text-emerald-800 dark:text-emerald-300'
                      : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-800 text-slate-500 dark:text-slate-400'
                  }`}
                >
                  {isPast ? <CheckCircle className="h-4 w-4 shrink-0" /> : <Icon className="h-4 w-4 shrink-0" />}
                  <span className="text-[11px] truncate">{step.label}</span>
                </button>
              );
            })}
          </div>
        </div>

        {/* Step Content */}
        <div className="p-6 min-h-[340px]">{renderStep()}</div>

        {/* Footer */}
        <div className="px-6 py-4 bg-slate-50/70 dark:bg-slate-800/40 border-t border-slate-200 dark:border-slate-800 flex items-center justify-between">
          <button
            disabled={currentStep === 'patient'}
            onClick={handleBack}
            className="flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-semibold text-slate-700 dark:text-slate-300 hover:bg-slate-200/70 dark:hover:bg-slate-800 disabled:opacity-0 transition-colors cursor-pointer"
          >
            <ChevronLeft className="h-4 w-4" /> Back
          </button>

          {currentStep === 'summary' ? (
            !savedSuccess && (
              <button
                onClick={handleSave}
                className="flex items-center gap-2 px-6 py-2.5 bg-emerald-600 hover:bg-emerald-700 text-white rounded-xl text-xs font-bold transition-colors cursor-pointer"
              >
                <Save className="h-4 w-4" /> Commit Encounter
              </button>
            )
          ) : (
            <button
              disabled={currentStep === 'patient' && !selectedPatient}
              onClick={handleNext}
              className="flex items-center gap-1.5 px-6 py-2.5 bg-teal-700 hover:bg-teal-800 text-white rounded-xl text-xs font-bold disabled:opacity-50 transition-colors cursor-pointer"
            >
              Continue <ChevronRight className="h-4 w-4" />
            </button>
          )}
        </div>
      </div>

      <div className="mt-5 flex items-center justify-center gap-3 text-xs text-slate-500 dark:text-slate-400">
        <span className="flex items-center gap-1.5">
          <AlertCircle className="h-3.5 w-3.5 text-teal-600" />
          Regulatory Compliance Mode
        </span>
        <span>·</span>
        <span className="font-mono">MINSANTE SIG-P v2.0</span>
      </div>
    </div>
  );
};
