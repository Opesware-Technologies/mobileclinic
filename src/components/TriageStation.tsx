/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Triage & Pre-Consultation Station
 * Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import {
  UserPlus,
  Search,
  AlertCircle,
  Activity,
  CheckCircle2,
  Clock,
  ChevronRight,
  Flame,
  Thermometer,
  Heart,
  Droplet,
  Scale,
  QrCode,
  ScanLine,
  X,
} from 'lucide-react';
import { Patient, Language, TriageAcuity, VitalSigns, CdsAlert } from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { usePatientPickerSource, searchPatientList } from '../api/patientDataSource';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useTriageQueueSource } from '../api/outpatientDataSource';
import { toProblemInfo } from '../api/apiCommon';
import { PatientQRCodeModal } from './PatientQRCodeModal.tsx';
import { QRScannerModal } from './QRScannerModal.tsx';
import { isDemoSeedEnabled } from '../db/demoMode.ts';
import { useUnsavedChanges, isDraftDirty, useSubmitGuard, savingLabel, useFieldErrors, requiredMsg, vitalProblem, vitalInputAttrs, VITAL_PLAUSIBILITY, type VitalKey } from '../hooks';

interface TriageStationProps {
  language: Language;
  onSelectPatientForConsult: (patientId: string) => void;
  onDataMutated: () => void;
}

export const TriageStation: React.FC<TriageStationProps> = ({
  language,
  onSelectPatientForConsult,
  onDataMutated,
}) => {
  const t = translations[language];

  // Search & Patient selection
  const [searchQuery, setSearchQuery] = useState('');
  const [queueSearchQuery, setQueueSearchQuery] = useState('');
  const [selectedPatientId, setSelectedPatientId] = useState<string>('');
  const [showNewPatientModal, setShowNewPatientModal] = useState(false);
  const [showScannerModal, setShowScannerModal] = useState(false);
  const [qrPatientForModal, setQrPatientForModal] = useState<Patient | null>(null);

  const handlePatientScanned = (patientId: string) => {
    if (!selectPatient(patientId)) return;
    setShowScannerModal(false);
    const p = offlineDb.getPatients().find((item) => item.id === patientId);
    if (p) {
      setFeedbackMsg(`Patient record loaded via QR scan: ${p.fullName} (${p.clinicNumber})`);
      setTimeout(() => setFeedbackMsg(null), 4000);
    }
  };

  // New patient registration form state
  const [newPatientName, setNewPatientName] = useState('');
  const [newPatientAge, setNewPatientAge] = useState<number>(30);
  const [newPatientGender, setNewPatientGender] = useState<'male' | 'female' | 'other'>('female');
  const [newPatientPhone, setNewPatientPhone] = useState('');
  const [newPatientVillage, setNewPatientVillage] = useState('');
  const [newPatientAllergies, setNewPatientAllergies] = useState('');
  const [newPatientChronic, setNewPatientChronic] = useState('');

  // Pre-Consult Questionnaire State
  const [reasonForVisit, setReasonForVisit] = useState('');
  const [selectedSymptoms, setSelectedSymptoms] = useState<string[]>([]);
  const [symptomNotes, setSymptomNotes] = useState('');
  const [durationValue, setDurationValue] = useState<number>(2);
  const [durationUnit, setDurationUnit] = useState<'hours' | 'days' | 'weeks' | 'months'>('days');
  const [tookPriorMeds, setTookPriorMeds] = useState(false);
  const [priorMedDetails, setPriorMedDetails] = useState('');
  const [painScore, setPainScore] = useState<number>(3);

  // Vitals State
  const [systolicBp, setSystolicBp] = useState<string>('');
  const [diastolicBp, setDiastolicBp] = useState<string>('');
  const [heartRate, setHeartRate] = useState<string>('');
  const [temperatureC, setTemperatureC] = useState<string>('');
  const [spO2Percent, setSpO2Percent] = useState<string>('');
  const [respiratoryRate, setRespiratoryRate] = useState<string>('');
  const [bloodGlucoseMgDl, setBloodGlucoseMgDl] = useState<string>('');
  const [weightKg, setWeightKg] = useState<string>('');

  const [triageFilter, setTriageFilter] = useState<'all' | TriageAcuity>('all');
  const [feedbackMsg, setFeedbackMsg] = useState<string | null>(null);

  const pickerSource = usePatientPickerSource();
  const patients = pickerSource.patients ?? offlineDb.getPatients();
  const triageSource = useTriageQueueSource();
  const [apiWriteError, setApiWriteError] = useState<string | null>(null);
  const fr = language === 'fr';
  const vitalsRaw: Record<VitalKey, string> = { systolicBp, diastolicBp, heartRate, temperatureC, spO2Percent, respiratoryRate, bloodGlucoseMgDl, weightKg };
  const triageDirty = isDraftDirty({ reasonForVisit, selectedSymptoms, symptomNotes, priorMedDetails, tookPriorMeds, ...vitalsRaw });
  const regDirty = isDraftDirty({ newPatientName, newPatientPhone, newPatientVillage, newPatientAllergies, newPatientChronic });
  const triageGuard = useUnsavedChanges(triageDirty, { language });
  const regGuard = useUnsavedChanges(showNewPatientModal && regDirty, { language });
  const submitGuard = useSubmitGuard();
  const fe = useFieldErrors();
  const regFe = useFieldErrors();
  /** Switching patient drops the triage draft: ask first. */
  function selectPatient(id: string): boolean {
    if (id !== selectedPatientId && !triageGuard.confirmDiscard()) return false;
    if (id !== selectedPatientId) fe.clearAll();
    setSelectedPatientId(id);
    return true;
  }
  const closeNewPatientModal = () => { if (regGuard.confirmDiscard()) { regFe.clearAll(); setShowNewPatientModal(false); } };
  const vitalLabel = (label: string, key: VitalKey) => `${label} (${VITAL_PLAUSIBILITY[key].unit})`;
  // Flag OFF (or API read failed): the offline queue, exactly as before.
  const preconsultQueue = triageSource.queue ?? offlineDb.getPreconsultQueue();

  // Search patients across local SQLite storage (by Name, ID, Clinic Number, Village, or Phone)
  const filteredPatients = pickerSource.patients ? searchPatientList(patients, searchQuery) : offlineDb.searchPatients(searchQuery);

  const selectedPatient = patients.find((p) => p.id === selectedPatientId);

  const filteredQueue = preconsultQueue.filter((item) => {
    if (triageFilter !== 'all' && item.triageAcuity !== triageFilter) return false;
    if (queueSearchQuery.trim()) {
      const q = queueSearchQuery.toLowerCase();
      const matchName = item.patientName.toLowerCase().includes(q);
      const matchClinicNo = item.clinicNumber.toLowerCase().includes(q);
      const matchPatientId = item.patientId.toLowerCase().includes(q);
      const matchReason = item.reasonForVisit.toLowerCase().includes(q);
      const matchVillage = item.patient?.village ? item.patient.village.toLowerCase().includes(q) : false;
      return matchName || matchClinicNo || matchPatientId || matchReason || matchVillage;
    }
    return true;
  });

  // Calculate live preview vitals & automated triage score
  const previewVitals: VitalSigns = useMemo(() => ({
    systolicBp: systolicBp ? parseInt(systolicBp, 10) : undefined,
    diastolicBp: diastolicBp ? parseInt(diastolicBp, 10) : undefined,
    heartRate: heartRate ? parseInt(heartRate, 10) : undefined,
    temperatureC: temperatureC ? parseFloat(temperatureC) : undefined,
    spO2Percent: spO2Percent ? parseInt(spO2Percent, 10) : undefined,
    bloodGlucoseMgDl: bloodGlucoseMgDl ? parseInt(bloodGlucoseMgDl, 10) : undefined,
    respiratoryRate: respiratoryRate ? parseInt(respiratoryRate, 10) : undefined,
    weightKg: weightKg ? parseFloat(weightKg) : undefined,
  }), [systolicBp, diastolicBp, heartRate, temperatureC, spO2Percent, bloodGlucoseMgDl, respiratoryRate, weightKg]);

  const automatedTriageResult = useMemo(() => {
    return offlineDb.calculateAutomatedTriageScore(previewVitals, painScore, selectedPatient?.age);
  }, [previewVitals, painScore, selectedPatient?.age]);

  const cdsAlerts = useMemo(() => {
    if (!previewVitals.systolicBp && !previewVitals.heartRate && !previewVitals.temperatureC && !previewVitals.spO2Percent) return [];
    return offlineDb.evaluateCdsRules(previewVitals, selectedPatient?.age);
  }, [previewVitals, selectedPatient?.age]);

  const previewAcuity = automatedTriageResult.acuity;

  const handleRegisterPatient = (e: React.FormEvent) => {
    e.preventDefault();
    const age = Number(newPatientAge);
    if (!regFe.validate({
      newPatientName: newPatientName.trim() ? null : requiredMsg(language),
      newPatientAge: Number.isInteger(age) && age >= 0 && age <= 120 ? null : (fr ? 'Âge entre 0 et 120 ans.' : 'Age must be 0 to 120 years.'),
      newPatientVillage: newPatientVillage.trim() ? null : requiredMsg(language),
    })) return;
    // API mode: never create a patient in the offline store (registration happens in the Patient Directory on the server).
    if (pickerSource.mode === 'api') { setFeedbackMsg(language === 'fr' ? 'Enregistrez les nouveaux patients dans le Répertoire des patients (enregistrement serveur) ; l\'enregistrement sans rendez-vous ici est uniquement hors ligne.' : 'Register new patients in the Patient Directory (server registration); walk-in registration here is offline only.'); return; }

    const created = offlineDb.createPatient({
      fullName: newPatientName.trim(),
      age: Number(newPatientAge) || 25,
      gender: newPatientGender,
      phone: newPatientPhone.trim() || 'N/A',
      village: newPatientVillage.trim(),
      nationalHealthId: `CM-INS-2026-${Math.floor(1000 + Math.random() * 9000)}-${Math.floor(10 + Math.random() * 89)}`,
      knownAllergies: newPatientAllergies ? newPatientAllergies.split(',').map((s) => s.trim()) : ['None known'],
      chronicConditions: newPatientChronic ? newPatientChronic.split(',').map((s) => s.trim()) : [],
    });

    setSelectedPatientId(created.id);
    setShowNewPatientModal(false);
    onDataMutated();

    // Reset registration form
    setNewPatientName('');
    setNewPatientPhone('');
    setNewPatientVillage('');
    setNewPatientAllergies('');
    setNewPatientChronic('');
  };

  const handleToggleSymptom = (symptomKey: string) => {
    if (selectedSymptoms.includes(symptomKey)) {
      setSelectedSymptoms(selectedSymptoms.filter((s) => s !== symptomKey));
    } else {
      setSelectedSymptoms([...selectedSymptoms, symptomKey]);
    }
  };

  const handleSubmitTriage = async (e: React.FormEvent) => {
    e.preventDefault();
    if (submitGuard.busy) return;
    const vitalErrors = Object.fromEntries((Object.keys(vitalsRaw) as VitalKey[]).map((k) => [k, vitalProblem(k, vitalsRaw[k], language)]));
    if (!fe.validate({ reasonForVisit: reasonForVisit.trim() ? null : requiredMsg(language), ...vitalErrors })) return;
    if (!selectedPatientId) { setApiWriteError(fr ? 'Sélectionnez d’abord un patient.' : 'Select a patient first.'); return; }
    setApiWriteError(null);

    const vitals: VitalSigns = {
      systolicBp: systolicBp ? parseInt(systolicBp, 10) : undefined,
      diastolicBp: diastolicBp ? parseInt(diastolicBp, 10) : undefined,
      heartRate: heartRate ? parseInt(heartRate, 10) : undefined,
      temperatureC: temperatureC ? parseFloat(temperatureC) : undefined,
      spO2Percent: spO2Percent ? parseInt(spO2Percent, 10) : undefined,
      respiratoryRate: respiratoryRate ? parseInt(respiratoryRate, 10) : undefined,
      bloodGlucoseMgDl: bloodGlucoseMgDl ? parseInt(bloodGlucoseMgDl, 10) : undefined,
      weightKg: weightKg ? parseFloat(weightKg) : undefined,
    };

    if (triageSource.mode === 'api') {
      // API mode: the server computes acuity and score; a failure is shown, the form is kept and nothing is written offline.
      try {
        const out = await submitGuard.run(selectedPatientId, () => triageSource.recordTriage({
          patientId: selectedPatientId,
          reasonForVisit: reasonForVisit.trim() || 'General health consultation',
          symptoms: selectedSymptoms.length > 0 ? selectedSymptoms : ['Unspecified discomfort'],
          symptomNotes: symptomNotes.trim() || undefined,
          durationValue: Number(durationValue) || 1,
          durationUnit,
          tookPriorMedication: tookPriorMeds,
          priorMedicationDetails: tookPriorMeds ? priorMedDetails.trim() : undefined,
          painScore,
          vitals,
        }));
        if (!out) return;
        setFeedbackMsg(`${t.triageCompleted} (${out.score.label}, score ${out.score.score})`);
        onDataMutated();
        setReasonForVisit(''); setSelectedSymptoms([]); setSymptomNotes(''); setDurationValue(2);
        setTookPriorMeds(false); setPriorMedDetails(''); setPainScore(3);
        setSystolicBp(''); setDiastolicBp(''); setHeartRate(''); setTemperatureC(''); setSpO2Percent('');
        setRespiratoryRate(''); setBloodGlucoseMgDl(''); setWeightKg(''); setSelectedPatientId('');
        setTimeout(() => setFeedbackMsg(null), 3000);
      } catch (err) {
        setApiWriteError(`Triage was not recorded: ${toProblemInfo(err).message}`);
      }
      return;
    }

    offlineDb.createPreconsult(
      {
        patientId: selectedPatientId,
        patientName: selectedPatient?.fullName || 'Patient',
        clinicNumber: selectedPatient?.clinicNumber || 'MC-000',
        reasonForVisit: reasonForVisit.trim() || 'General health consultation',
        symptoms: selectedSymptoms.length > 0 ? selectedSymptoms : ['Unspecified discomfort'],
        symptomNotes: symptomNotes.trim(),
        durationValue: Number(durationValue) || 1,
        durationUnit,
        tookPriorMedication: tookPriorMeds,
        priorMedicationDetails: tookPriorMeds ? priorMedDetails.trim() : undefined,
        painScore,
      },
      vitals,
      'Nurse Beatrice'
    );

    setFeedbackMsg(t.triageCompleted);
    onDataMutated();

    // Clear form
    setReasonForVisit('');
    setSelectedSymptoms([]);
    setSymptomNotes('');
    setDurationValue(2);
    setTookPriorMeds(false);
    setPriorMedDetails('');
    setPainScore(3);
    setSystolicBp('');
    setDiastolicBp('');
    setHeartRate('');
    setTemperatureC('');
    setSpO2Percent('');
    setRespiratoryRate('');
    setBloodGlucoseMgDl('');
    setWeightKg('');
    setSelectedPatientId('');

    setTimeout(() => {
      setFeedbackMsg(null);
    }, 3000);
  };

  const symptomList = [
    { key: t.symptomFever, label: t.symptomFever },
    { key: t.symptomCough, label: t.symptomCough },
    { key: t.symptomHeadache, label: t.symptomHeadache },
    { key: t.symptomBodyPain, label: t.symptomBodyPain },
    { key: t.symptomStomach, label: t.symptomStomach },
    { key: t.symptomSkin, label: t.symptomSkin },
    { key: t.symptomWeakness, label: t.symptomWeakness },
  ];

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-8">
      {/* Page Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 pb-5">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
            {t.triageTitle}
          </h1>
          <p className="text-sm text-slate-500 dark:text-slate-400 mt-1">
            {t.triageSubtitle}
          </p>
        </div>
        <div className="flex items-center gap-2 self-start sm:self-auto">
          <button
            type="button"
            onClick={() => setShowScannerModal(true)}
            className="flex items-center gap-1.5 px-3.5 py-2.5 rounded-lg border border-teal-600 dark:border-teal-500 text-teal-600 dark:text-teal-400 hover:bg-teal-50 dark:hover:bg-teal-950/40 text-xs font-semibold shadow-xs transition-colors whitespace-nowrap"
          >
            <ScanLine className="w-4 h-4" />
            <span>Scan Patient QR</span>
          </button>
          <button
            onClick={() => setShowNewPatientModal(true)}
            className="flex items-center gap-2 px-4 py-2.5 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold shadow-xs transition-colors whitespace-nowrap"
          >
            <UserPlus className="w-4 h-4" />
            <span>{t.newPatientIntake}</span>
          </button>
        </div>
      </div>

      {apiWriteError && (
        <div role="alert" className="p-3.5 rounded-xl bg-rose-50 border border-rose-200 text-rose-800 text-xs flex items-start justify-between gap-3">
          <span>{apiWriteError}</span>
          <button type="button" onClick={() => setApiWriteError(null)} className="font-semibold underline">Dismiss</button>
        </div>
      )}
      {triageSource.mode === 'api' && triageSource.loadError && (
        <div role="alert" className="p-3.5 rounded-xl bg-amber-50 border border-amber-300 text-amber-900 text-xs">
          Could not load the pre-consult queue from the server ({triageSource.loadError}). Showing the offline copy on this device.
        </div>
      )}
      {feedbackMsg && (
        <div className="p-4 rounded-xl bg-teal-50 dark:bg-teal-950/40 border border-teal-200 dark:border-teal-800 text-teal-800 dark:text-teal-200 flex items-center gap-3 text-sm">
          <CheckCircle2 className="w-5 h-5 text-teal-600 shrink-0" />
          <span>{feedbackMsg}</span>
        </div>
      )}

      {/* Main Grid: Form on left/top, Active Waiting Queue on right */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
        {/* Left Column: Patient Selection & Triage Form (7 cols) */}
        <div className="lg:col-span-7 space-y-6">
          {/* Step 1: Select Patient */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl p-6 border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold text-slate-900 dark:text-white">
                1. Select Patient for Intake
              </h2>
              {selectedPatient && (
                <button
                  type="button"
                  onClick={() => selectPatient('')}
                  className="text-xs text-teal-600 hover:underline"
                >
                  Change Patient
                </button>
              )}
            </div>

            {!selectedPatient ? (
              <div className="space-y-3">
                <div className="flex gap-2">
                  <div className="relative flex-1">
                    <Search className="w-4 h-4 absolute left-3 top-3 text-slate-400" />
                    <input
                      type="text"
                      value={searchQuery}
                      onChange={(e) => setSearchQuery(e.target.value)}
                      placeholder={t.searchPatientsPlaceholder}
                      className="w-full pl-9 pr-8 py-2 text-sm rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500"
                    />
                    {searchQuery && (
                      <button
                        type="button"
                        onClick={() => setSearchQuery('')}
                        title="Clear search"
                        className="absolute right-2.5 top-2.5 text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 cursor-pointer"
                      >
                        <X className="w-4 h-4" />
                      </button>
                    )}
                  </div>
                  <button
                    type="button"
                    onClick={() => setShowScannerModal(true)}
                    title="Scan patient card or QR code"
                    className="flex items-center gap-1.5 px-3 py-2 rounded-lg bg-teal-50 dark:bg-teal-950/50 border border-teal-200 dark:border-teal-800/80 text-teal-700 dark:text-teal-300 hover:bg-teal-100 text-xs font-semibold transition-colors shrink-0 cursor-pointer"
                  >
                    <ScanLine className="w-4 h-4 text-teal-600 dark:text-teal-400" />
                    <span>Scan QR</span>
                  </button>
                </div>

                <div className="flex items-center justify-between text-[11px] text-slate-500 px-1">
                  <span>
                    <strong>{filteredPatients.length}</strong> {t.patientsFoundInDb}
                  </span>
                  {searchQuery && (
                    <button
                      type="button"
                      onClick={() => setSearchQuery('')}
                      className="text-teal-600 hover:underline cursor-pointer"
                    >
                      Clear search
                    </button>
                  )}
                </div>

                <div className="max-h-48 overflow-y-auto divide-y divide-slate-100 dark:divide-slate-800 border border-slate-100 dark:border-slate-800 rounded-xl">
                  {filteredPatients.length === 0 ? (
                    <div className="p-4 text-center text-xs text-slate-500">
                      No matching patient found. Tap "Register New Patient" above.
                    </div>
                  ) : (
                    filteredPatients.map((p) => (
                      <div
                        key={p.id}
                        className="w-full px-4 py-2.5 hover:bg-slate-50 dark:hover:bg-slate-800/60 transition-colors flex items-center justify-between"
                      >
                        <button
                          type="button"
                          onClick={() => selectPatient(p.id)}
                          className="text-left flex-1"
                        >
                          <div className="text-sm font-semibold text-slate-900 dark:text-white">
                            {p.fullName}
                          </div>
                          <div className="text-xs text-slate-500 dark:text-slate-400">
                            <span>{p.clinicNumber}</span>
                            <span className="mx-1.5">·</span>
                            <span>{p.age} yrs, {p.gender}</span>
                            <span className="mx-1.5">·</span>
                            <span>{p.village}</span>
                          </div>
                        </button>
                        <div className="flex items-center gap-2 shrink-0">
                          <button
                            type="button"
                            onClick={(e) => {
                              e.stopPropagation();
                              setQrPatientForModal(p);
                            }}
                            title="View Patient QR Health Pass"
                            className="p-1.5 rounded-md hover:bg-slate-200 dark:hover:bg-slate-700 text-slate-500 hover:text-teal-600 transition-colors"
                          >
                            <QrCode className="w-4 h-4" />
                          </button>
                          <button
                            type="button"
                            onClick={() => selectPatient(p.id)}
                            className="text-xs font-semibold text-teal-600 dark:text-teal-400 hover:underline"
                          >
                            Select →
                          </button>
                        </div>
                      </div>
                    ))
                  )}
                </div>
              </div>
            ) : (
              <div className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-800 flex items-center justify-between">
                <div>
                  <div className="text-base font-bold text-slate-900 dark:text-white">
                    {selectedPatient.fullName}
                  </div>
                  <div className="text-xs text-slate-600 dark:text-slate-400 mt-1">
                    <span>{selectedPatient.clinicNumber}</span>
                    <span className="mx-1.5">·</span>
                    <span>{selectedPatient.age} yrs, {selectedPatient.gender}</span>
                    <span className="mx-1.5">·</span>
                    <span>{selectedPatient.village}</span>
                    <span className="mx-1.5">·</span>
                    <span>{selectedPatient.phone}</span>
                  </div>
                  {selectedPatient.knownAllergies.length > 0 && selectedPatient.knownAllergies[0] !== 'None known' && (
                    <div className="text-xs text-rose-600 dark:text-rose-400 font-medium mt-1">
                      Allergies: {selectedPatient.knownAllergies.join(', ')}
                    </div>
                  )}
                </div>
                <div className="flex items-center gap-3">
                  <button
                    type="button"
                    onClick={() => setQrPatientForModal(selectedPatient)}
                    className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 text-xs font-semibold text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-700 transition-colors"
                  >
                    <QrCode className="w-3.5 h-3.5 text-teal-600" />
                    <span>QR Pass</span>
                  </button>
                  <div className="text-right">
                    <span className="text-[11px] font-mono text-slate-500">ID #{selectedPatient.clinicNumber}</span>
                  </div>
                </div>
              </div>
            )}
          </div>

          {/* Step 2: Pre-Consultation Questionnaire */}
          {selectedPatient && (
            <form noValidate onSubmit={handleSubmitTriage} className="space-y-6">
              <div className="bg-white dark:bg-slate-900 rounded-2xl p-6 border border-slate-200 dark:border-slate-800 shadow-xs space-y-5">
                <div className="flex items-center justify-between border-b border-slate-100 dark:border-slate-800 pb-3">
                  <h2 className="text-base font-semibold text-slate-900 dark:text-white">
                    2. {t.preconsultHeader}
                  </h2>
                  <div className="flex items-center gap-1.5 text-xs font-medium">
                    <span className="text-slate-500">Predicted Acuity:</span>
                    <span
                      className={`font-semibold uppercase tracking-wider text-[11px] px-2 py-0.5 rounded ${
                        previewAcuity === 'emergency'
                          ? 'bg-rose-100 text-rose-800 dark:bg-rose-950 dark:text-rose-300'
                          : previewAcuity === 'urgent'
                          ? 'bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300'
                          : 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300'
                      }`}
                    >
                      {previewAcuity === 'emergency' ? t.emergency : previewAcuity === 'urgent' ? t.urgent : t.routine}
                    </span>
                  </div>
                </div>

                {/* Question 1: Reason for visit */}
                <div className="space-y-1.5">
                  <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300">
                    {t.qReasonForVisit} *
                  </label>
                  <input
                    type="text"
                    required
                    aria-required="true"
                    aria-label={t.qReasonForVisit}
                    {...fe.fieldProps('reasonForVisit')}
                    value={reasonForVisit}
                    onChange={(e) => { setReasonForVisit(e.target.value); fe.clearField('reasonForVisit'); }}
                    placeholder={t.qReasonPlaceholder}
                    className="w-full px-3.5 py-2.5 text-sm rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500"
                  />
                  <fe.ErrorFor name="reasonForVisit" />
                </div>

                {/* Question 2: Symptoms */}
                <div className="space-y-2">
                  <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300">
                    {t.qSymptoms}
                  </label>
                  <div className="flex flex-wrap gap-2">
                    {symptomList.map((item) => {
                      const isSelected = selectedSymptoms.includes(item.key);
                      return (
                        <button
                          key={item.key}
                          type="button"
                          onClick={() => handleToggleSymptom(item.key)}
                          className={`px-3 py-1.5 rounded-lg text-xs font-medium transition-colors border ${
                            isSelected
                              ? 'bg-teal-50 border-teal-500 text-teal-800 dark:bg-teal-950 dark:border-teal-400 dark:text-teal-200 font-semibold'
                              : 'bg-slate-50 dark:bg-slate-800/50 border-slate-200 dark:border-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800'
                          }`}
                        >
                          {item.label}
                        </button>
                      );
                    })}
                  </div>
                  <input
                    type="text"
                    value={symptomNotes}
                    onChange={(e) => setSymptomNotes(e.target.value)}
                    placeholder="Additional symptom details, severity notes..."
                    className="w-full px-3 py-2 text-xs rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500 mt-2"
                  />
                </div>

                {/* Question 3: Duration */}
                <div className="space-y-1.5">
                  <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300">
                    {t.qDuration}
                  </label>
                  <div className="grid grid-cols-2 gap-3">
                    <input
                      type="number"
                      min="1"
                      max="100"
                      value={durationValue}
                      onChange={(e) => setDurationValue(Math.max(1, parseInt(e.target.value, 10) || 1))}
                      className="px-3.5 py-2 text-sm rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white font-mono"
                    />
                    <select
                      value={durationUnit}
                      onChange={(e) => setDurationUnit(e.target.value as any)}
                      className="px-3.5 py-2 text-sm rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500"
                    >
                      <option value="hours">{t.durationHours}</option>
                      <option value="days">{t.durationDays}</option>
                      <option value="weeks">{t.durationWeeks}</option>
                      <option value="months">{t.durationMonths}</option>
                    </select>
                  </div>
                </div>

                {/* Question 4: Prior Medication */}
                <div className="space-y-2 pt-2 border-t border-slate-100 dark:border-slate-800">
                  <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300">
                    {t.qPriorMeds}
                  </label>
                  <div className="flex items-center gap-3">
                    <button
                      type="button"
                      onClick={() => setTookPriorMeds(false)}
                      className={`px-4 py-1.5 rounded-lg text-xs font-medium border ${
                        !tookPriorMeds
                          ? 'bg-slate-900 text-white dark:bg-white dark:text-slate-900 border-transparent font-semibold'
                          : 'bg-slate-50 dark:bg-slate-800/50 text-slate-600 dark:text-slate-300 border-slate-200 dark:border-slate-800'
                      }`}
                    >
                      {t.no}
                    </button>
                    <button
                      type="button"
                      onClick={() => setTookPriorMeds(true)}
                      className={`px-4 py-1.5 rounded-lg text-xs font-medium border ${
                        tookPriorMeds
                          ? 'bg-teal-600 text-white border-transparent font-semibold'
                          : 'bg-slate-50 dark:bg-slate-800/50 text-slate-600 dark:text-slate-300 border-slate-200 dark:border-slate-800'
                      }`}
                    >
                      {t.yes}
                    </button>
                  </div>

                  {tookPriorMeds && (
                    <div className="mt-2 space-y-1">
                      <label className="block text-[11px] font-medium text-slate-600 dark:text-slate-400">
                        {t.qMedDetails}
                      </label>
                      <input
                        type="text"
                        value={priorMedDetails}
                        onChange={(e) => setPriorMedDetails(e.target.value)}
                        placeholder={t.qMedDetailsPlaceholder}
                        className="w-full px-3 py-2 text-xs rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500"
                      />
                    </div>
                  )}
                </div>

                {/* Question 5: Pain Score */}
                <div className="space-y-1.5 pt-2 border-t border-slate-100 dark:border-slate-800">
                  <div className="flex items-center justify-between text-xs font-semibold text-slate-700 dark:text-slate-300">
                    <span>{t.painScoreLabel}</span>
                    <span className="font-mono text-teal-600 font-bold text-sm">{painScore} / 10</span>
                  </div>
                  <input
                    type="range"
                    min="1"
                    max="10"
                    value={painScore}
                    onChange={(e) => setPainScore(parseInt(e.target.value, 10))}
                    className="w-full h-2 bg-slate-200 dark:bg-slate-700 rounded-lg appearance-none cursor-pointer accent-teal-600"
                  />
                  <div className="flex justify-between text-[11px] text-slate-500">
                    <span>{t.painMild}</span>
                    <span>{t.painModerate}</span>
                    <span>{t.painSevere}</span>
                  </div>
                </div>
              </div>

              {/* Step 3: Triage Vitals */}
              <div className="bg-white dark:bg-slate-900 rounded-2xl p-6 border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 border-b border-slate-100 dark:border-slate-800 pb-3">
                  <div className="flex items-center gap-2">
                    <Activity className="w-5 h-5 text-teal-600" />
                    <h2 className="text-base font-semibold text-slate-900 dark:text-white">
                      3. {t.vitalsHeader}
                    </h2>
                  </div>
                  {isDemoSeedEnabled() && <div className="flex flex-wrap items-center gap-1.5">
                    <span className="text-[10px] font-bold uppercase tracking-wider text-slate-400 mr-1">
                      1-Click Presets:
                    </span>
                    <button
                      type="button"
                      onClick={() => {
                        setSystolicBp('118');
                        setDiastolicBp('76');
                        setHeartRate('72');
                        setTemperatureC('36.8');
                        setSpO2Percent('98');
                        setRespiratoryRate('16');
                        setBloodGlucoseMgDl('96');
                      }}
                      className="px-2 py-1 rounded-md border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 hover:border-teal-600 text-[10px] font-semibold text-slate-700 dark:text-slate-300 cursor-pointer"
                    >
                      Normal Baseline
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setSystolicBp('86');
                        setDiastolicBp('54');
                        setHeartRate('128');
                        setTemperatureC('39.6');
                        setSpO2Percent('91');
                        setRespiratoryRate('28');
                        setBloodGlucoseMgDl('115');
                      }}
                      className="px-2 py-1 rounded-md border border-rose-200 dark:border-rose-800 bg-rose-50 dark:bg-rose-950/40 hover:border-rose-600 text-[10px] font-semibold text-rose-700 dark:text-rose-300 cursor-pointer"
                    >
                      Sepsis / Severe Malaria
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setSystolicBp('188');
                        setDiastolicBp('114');
                        setHeartRate('96');
                        setTemperatureC('37.1');
                        setSpO2Percent('96');
                        setRespiratoryRate('20');
                        setBloodGlucoseMgDl('142');
                      }}
                      className="px-2 py-1 rounded-md border border-amber-200 dark:border-amber-800 bg-amber-50 dark:bg-amber-950/40 hover:border-amber-600 text-[10px] font-semibold text-amber-800 dark:text-amber-300 cursor-pointer"
                    >
                      HTN Crisis
                    </button>
                  </div>}
                </div>

                <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                  <div>
                    <label className="block text-[11px] font-medium text-slate-600 dark:text-slate-400 mb-1">
                      {vitalLabel(t.systolic, 'systolicBp')}
                    </label>
                    <input
                      {...vitalInputAttrs('systolicBp')}
                      aria-label={vitalLabel(t.systolic, 'systolicBp')}
                      {...fe.fieldProps('systolicBp')}
                      placeholder="120"
                      value={systolicBp}
                      onChange={(e) => { setSystolicBp(e.target.value); fe.clearField('systolicBp'); }}
                      className="w-full px-3 py-2 text-sm rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white font-mono tabular-nums"
                    />
                    {fe.errors.systolicBp ? <fe.ErrorFor name="systolicBp" /> : vitalProblem('systolicBp', systolicBp, language) && <p className="mt-1 text-xs text-amber-800">{vitalProblem('systolicBp', systolicBp, language)}</p>}
                  </div>

                  <div>
                    <label className="block text-[11px] font-medium text-slate-600 dark:text-slate-400 mb-1">
                      {vitalLabel(t.diastolic, 'diastolicBp')}
                    </label>
                    <input
                      {...vitalInputAttrs('diastolicBp')}
                      aria-label={vitalLabel(t.diastolic, 'diastolicBp')}
                      {...fe.fieldProps('diastolicBp')}
                      placeholder="80"
                      value={diastolicBp}
                      onChange={(e) => { setDiastolicBp(e.target.value); fe.clearField('diastolicBp'); }}
                      className="w-full px-3 py-2 text-sm rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white font-mono tabular-nums"
                    />
                    {fe.errors.diastolicBp ? <fe.ErrorFor name="diastolicBp" /> : vitalProblem('diastolicBp', diastolicBp, language) && <p className="mt-1 text-xs text-amber-800">{vitalProblem('diastolicBp', diastolicBp, language)}</p>}
                  </div>

                  <div>
                    <label className="block text-[11px] font-medium text-slate-600 dark:text-slate-400 mb-1">
                      {vitalLabel(t.heartRate, 'heartRate')}
                    </label>
                    <input
                      {...vitalInputAttrs('heartRate')}
                      aria-label={vitalLabel(t.heartRate, 'heartRate')}
                      {...fe.fieldProps('heartRate')}
                      placeholder="72"
                      value={heartRate}
                      onChange={(e) => { setHeartRate(e.target.value); fe.clearField('heartRate'); }}
                      className="w-full px-3 py-2 text-sm rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white font-mono tabular-nums"
                    />
                    {fe.errors.heartRate ? <fe.ErrorFor name="heartRate" /> : vitalProblem('heartRate', heartRate, language) && <p className="mt-1 text-xs text-amber-800">{vitalProblem('heartRate', heartRate, language)}</p>}
                  </div>

                  <div>
                    <label className="block text-[11px] font-medium text-slate-600 dark:text-slate-400 mb-1">
                      {vitalLabel(t.temperature, 'temperatureC')}
                    </label>
                    <input
                      {...vitalInputAttrs('temperatureC')}
                      aria-label={vitalLabel(t.temperature, 'temperatureC')}
                      {...fe.fieldProps('temperatureC')}
                      placeholder="36.8"
                      value={temperatureC}
                      onChange={(e) => { setTemperatureC(e.target.value); fe.clearField('temperatureC'); }}
                      className="w-full px-3 py-2 text-sm rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white font-mono tabular-nums"
                    />
                    {fe.errors.temperatureC ? <fe.ErrorFor name="temperatureC" /> : vitalProblem('temperatureC', temperatureC, language) && <p className="mt-1 text-xs text-amber-800">{vitalProblem('temperatureC', temperatureC, language)}</p>}
                  </div>

                  <div>
                    <label className="block text-[11px] font-medium text-slate-600 dark:text-slate-400 mb-1">
                      {vitalLabel(t.spo2, 'spO2Percent')}
                    </label>
                    <input
                      {...vitalInputAttrs('spO2Percent')}
                      aria-label={vitalLabel(t.spo2, 'spO2Percent')}
                      {...fe.fieldProps('spO2Percent')}
                      placeholder="98"
                      value={spO2Percent}
                      onChange={(e) => { setSpO2Percent(e.target.value); fe.clearField('spO2Percent'); }}
                      className="w-full px-3 py-2 text-sm rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white font-mono tabular-nums"
                    />
                    {fe.errors.spO2Percent ? <fe.ErrorFor name="spO2Percent" /> : vitalProblem('spO2Percent', spO2Percent, language) && <p className="mt-1 text-xs text-amber-800">{vitalProblem('spO2Percent', spO2Percent, language)}</p>}
                  </div>

                  <div>
                    <label className="block text-[11px] font-medium text-slate-600 dark:text-slate-400 mb-1">
                      {vitalLabel(t.bloodGlucose, 'bloodGlucoseMgDl')}
                    </label>
                    <input
                      {...vitalInputAttrs('bloodGlucoseMgDl')}
                      aria-label={vitalLabel(t.bloodGlucose, 'bloodGlucoseMgDl')}
                      {...fe.fieldProps('bloodGlucoseMgDl')}
                      placeholder="100"
                      value={bloodGlucoseMgDl}
                      onChange={(e) => { setBloodGlucoseMgDl(e.target.value); fe.clearField('bloodGlucoseMgDl'); }}
                      className="w-full px-3 py-2 text-sm rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white font-mono tabular-nums"
                    />
                    {fe.errors.bloodGlucoseMgDl ? <fe.ErrorFor name="bloodGlucoseMgDl" /> : vitalProblem('bloodGlucoseMgDl', bloodGlucoseMgDl, language) && <p className="mt-1 text-xs text-amber-800">{vitalProblem('bloodGlucoseMgDl', bloodGlucoseMgDl, language)}</p>}
                  </div>

                  <div>
                    <label className="block text-[11px] font-medium text-slate-600 dark:text-slate-400 mb-1">
                      {vitalLabel(t.respiratoryRate, 'respiratoryRate')}
                    </label>
                    <input
                      {...vitalInputAttrs('respiratoryRate')}
                      aria-label={vitalLabel(t.respiratoryRate, 'respiratoryRate')}
                      {...fe.fieldProps('respiratoryRate')}
                      placeholder="18"
                      value={respiratoryRate}
                      onChange={(e) => { setRespiratoryRate(e.target.value); fe.clearField('respiratoryRate'); }}
                      className="w-full px-3 py-2 text-sm rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white font-mono tabular-nums"
                    />
                    {fe.errors.respiratoryRate ? <fe.ErrorFor name="respiratoryRate" /> : vitalProblem('respiratoryRate', respiratoryRate, language) && <p className="mt-1 text-xs text-amber-800">{vitalProblem('respiratoryRate', respiratoryRate, language)}</p>}
                  </div>

                  <div>
                    <label className="block text-[11px] font-medium text-slate-600 dark:text-slate-400 mb-1">
                      {vitalLabel(t.weight, 'weightKg')}
                    </label>
                    <input
                      {...vitalInputAttrs('weightKg')}
                      aria-label={vitalLabel(t.weight, 'weightKg')}
                      {...fe.fieldProps('weightKg')}
                      placeholder="65"
                      value={weightKg}
                      onChange={(e) => { setWeightKg(e.target.value); fe.clearField('weightKg'); }}
                      className="w-full px-3 py-2 text-sm rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white font-mono tabular-nums"
                    />
                    {fe.errors.weightKg ? <fe.ErrorFor name="weightKg" /> : vitalProblem('weightKg', weightKg, language) && <p className="mt-1 text-xs text-amber-800">{vitalProblem('weightKg', weightKg, language)}</p>}
                  </div>
                </div>

                {/* Automated Triage Score Generator Card */}
                <div className={`p-4 rounded-xl border ${automatedTriageResult.borderClass} ${automatedTriageResult.bgClass} space-y-3 mt-4`}>
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 border-b border-slate-200/60 dark:border-slate-700/60 pb-2.5">
                    <div className="flex items-center gap-2">
                      <div className={`w-7 h-7 rounded-lg flex items-center justify-center font-bold text-xs ${
                        automatedTriageResult.acuity === 'emergency'
                          ? 'bg-rose-600 text-white'
                          : automatedTriageResult.acuity === 'urgent'
                          ? 'bg-amber-600 text-white'
                          : 'bg-teal-600 text-white'
                      }`}>
                        {automatedTriageResult.score}
                      </div>
                      <div>
                        <div className="flex items-center gap-2">
                          <span className="text-xs font-bold uppercase tracking-wider text-slate-500 dark:text-slate-400">
                            Automated Triage Score (MEWS / ETAT):
                          </span>
                          <span className={`text-xs font-black uppercase ${automatedTriageResult.colorClass}`}>
                            {automatedTriageResult.label}
                          </span>
                        </div>
                        <span className="text-[11px] text-slate-600 dark:text-slate-300">
                          {automatedTriageResult.rationale}
                        </span>
                      </div>
                    </div>

                    <div className="flex items-center gap-1.5 self-start sm:self-auto font-mono text-[11px]">
                      <span className="text-slate-500">Urgency:</span>
                      <span className={`px-2 py-0.5 rounded font-bold uppercase text-[10px] ${
                        automatedTriageResult.acuity === 'emergency'
                          ? 'bg-rose-600 text-white'
                          : automatedTriageResult.acuity === 'urgent'
                          ? 'bg-amber-600 text-white'
                          : 'bg-teal-600 text-white'
                      }`}>
                        {automatedTriageResult.acuity}
                      </span>
                    </div>
                  </div>

                  {/* Physiological Triggers List */}
                  {automatedTriageResult.triggers.length > 0 && (
                    <div className="space-y-1 text-xs">
                      <span className="font-semibold text-slate-700 dark:text-slate-300 block text-[11px]">
                        Active Physiological Triggers:
                      </span>
                      <div className="flex flex-wrap gap-1.5">
                        {automatedTriageResult.triggers.map((trigger: string, idx: number) => (
                          <span
                            key={idx}
                            className="px-2 py-0.5 rounded bg-white/80 dark:bg-slate-900/80 border border-slate-200/80 dark:border-slate-700 text-slate-800 dark:text-slate-200 font-mono text-[11px]"
                          >
                            • {trigger}
                          </span>
                        ))}
                      </div>
                    </div>
                  )}

                  {/* Action Recommendation */}
                  <div className="text-[11px] text-slate-700 dark:text-slate-300 bg-white/60 dark:bg-slate-900/60 p-2 rounded-lg border border-slate-200/50 dark:border-slate-800">
                    <strong className="text-slate-900 dark:text-white">Recommended Clinical Action: </strong>
                    <span>{automatedTriageResult.recommendedAction}</span>
                  </div>
                </div>

                {/* Real-time CDS Alerts Layer */}
                {cdsAlerts.length > 0 && (
                  <div className="space-y-3 mt-4">
                    {cdsAlerts.map((alert) => (
                      <div
                        key={alert.id}
                        className={`p-4 rounded-xl border ${
                          alert.severity === 'critical'
                            ? 'bg-rose-50 border-rose-300 text-rose-900 dark:bg-rose-950/40 dark:border-rose-800 dark:text-rose-100'
                            : 'bg-amber-50 border-amber-300 text-amber-900 dark:bg-amber-950/40 dark:border-amber-800 dark:text-amber-100'
                        }`}
                      >
                        <div className="flex items-center gap-2 mb-1.5">
                          <AlertCircle className={`w-5 h-5 ${alert.severity === 'critical' ? 'text-rose-600' : 'text-amber-600'}`} />
                          <h3 className="font-black uppercase tracking-tight text-xs">{alert.title}</h3>
                        </div>
                        <p className="text-xs font-medium leading-relaxed mb-2">
                          {alert.message}
                        </p>
                        <div className="p-2.5 rounded-lg bg-white/60 dark:bg-slate-900/60 border border-slate-200/50 dark:border-slate-800 text-[11px]">
                          <strong className="block mb-0.5">National Health Protocol Action:</strong>
                          <span className="italic">{alert.recommendation}</span>
                        </div>
                        <div className="mt-2 flex flex-wrap gap-1.5">
                          {alert.triggeredBy.map((trig, idx) => (
                            <span key={idx} className="px-1.5 py-0.5 rounded bg-black/5 text-[9px] font-bold uppercase">
                              {trig}
                            </span>
                          ))}
                        </div>
                      </div>
                    ))}
                  </div>
                )}

                <button
                  type="submit"
                  disabled={submitGuard.busy}
                  aria-busy={submitGuard.busy}
                  className="w-full py-3 px-4 rounded-xl bg-teal-600 disabled:opacity-60 hover:bg-teal-700 text-white font-semibold text-sm shadow-xs transition-colors flex items-center justify-center gap-2 mt-4 cursor-pointer"
                >
                  <CheckCircle2 className="w-4 h-4" />
                  <span>{submitGuard.busy ? savingLabel(language) : t.submitTriage}</span>
                </button>
              </div>
            </form>
          )}
        </div>

        {/* Right Column: Triage Waiting Queue (5 cols) */}
        <div className="lg:col-span-5 space-y-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl p-6 border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
            <div className="flex items-center justify-between">
              <div>
                <h2 className="text-base font-bold text-slate-900 dark:text-white">
                  {t.waitingQueue}
                </h2>
                <span className="text-xs text-slate-500 font-mono">
                  {filteredQueue.length} patients ready for Doctor
                </span>
              </div>

              {/* Filter Tabs */}
              <div className="flex items-center bg-slate-100 dark:bg-slate-800 p-0.5 rounded-lg text-[11px] font-medium">
                <button
                  onClick={() => setTriageFilter('all')}
                  className={`px-2 py-1 rounded-md transition-colors ${
                    triageFilter === 'all'
                      ? 'bg-white dark:bg-slate-700 text-slate-900 dark:text-white shadow-xs font-semibold'
                      : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
                  }`}
                >
                  All
                </button>
                <button
                  onClick={() => setTriageFilter('emergency')}
                  className={`px-2 py-1 rounded-md transition-colors ${
                    triageFilter === 'emergency'
                      ? 'bg-rose-600 text-white shadow-xs font-semibold'
                      : 'text-rose-600 dark:text-rose-400'
                  }`}
                >
                  {t.emergency}
                </button>
                <button
                  onClick={() => setTriageFilter('urgent')}
                  className={`px-2 py-1 rounded-md transition-colors ${
                    triageFilter === 'urgent'
                      ? 'bg-amber-600 text-white shadow-xs font-semibold'
                      : 'text-amber-600 dark:text-amber-400'
                  }`}
                >
                  {t.urgent}
                </button>
                <button
                  onClick={() => setTriageFilter('routine')}
                  className={`px-2 py-1 rounded-md transition-colors ${
                    triageFilter === 'routine'
                      ? 'bg-emerald-600 text-white shadow-xs font-semibold'
                      : 'text-emerald-600 dark:text-emerald-400'
                  }`}
                >
                  {t.routine}
                </button>
              </div>
            </div>

            {/* Waiting Queue Search Input */}
            <div className="relative">
              <Search className="w-3.5 h-3.5 absolute left-3 top-2.5 text-slate-400" />
                <input
                  type="text"
                  value={queueSearchQuery}
                  onChange={(e) => setQueueSearchQuery(e.target.value)}
                  placeholder={t.searchQueuePlaceholder}
                  className="w-full pl-8 pr-7 py-1.5 text-xs rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white placeholder-slate-400 focus:outline-none focus:ring-2 focus:ring-teal-500"
                />
                {queueSearchQuery && (
                  <button
                    type="button"
                    onClick={() => setQueueSearchQuery('')}
                    title="Clear queue filter"
                    className="absolute right-2 top-2 text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 cursor-pointer"
                  >
                    <X className="w-3.5 h-3.5" />
                  </button>
                )}
              </div>

            {/* Queue List */}
            <div className="divide-y divide-slate-100 dark:divide-slate-800">
              {filteredQueue.length === 0 ? (
                <div className="py-8 text-center text-xs text-slate-500 dark:text-slate-400">
                  No patients in this queue. Screen and triage a patient on the left to queue them for consultation.
                </div>
              ) : (
                filteredQueue.map((item) => (
                  <div
                    key={item.id}
                    className="py-3.5 hover:bg-slate-50/70 dark:hover:bg-slate-800/40 rounded-xl px-2 transition-colors flex items-start justify-between gap-3"
                  >
                    <div className="space-y-1">
                      <div className="flex items-center gap-2">
                        <span
                          className={`w-2 h-2 rounded-full shrink-0 ${
                            item.triageAcuity === 'emergency'
                              ? 'bg-rose-500'
                              : item.triageAcuity === 'urgent'
                              ? 'bg-amber-500'
                              : 'bg-emerald-500'
                          }`}
                        />
                        <span className="text-sm font-bold text-slate-900 dark:text-white">
                          {item.patientName}
                        </span>
                        <span className="text-[11px] font-mono text-slate-400">
                          {item.clinicNumber}
                        </span>
                      </div>

                      <div className="text-xs text-slate-700 dark:text-slate-300 font-medium line-clamp-1">
                        {item.reasonForVisit}
                      </div>

                      <div className="flex items-center gap-2 text-[11px] text-slate-500 dark:text-slate-400">
                        <span>{item.durationValue} {item.durationUnit}</span>
                        <span>·</span>
                        <span>Pain {item.painScore}/10</span>
                        {item.tookPriorMedication && (
                          <>
                            <span>·</span>
                            <span className="text-amber-600 dark:text-amber-400">Took meds prior</span>
                          </>
                        )}
                        {item.vitals?.temperatureC && (
                          <>
                            <span>·</span>
                            <span>{item.vitals.temperatureC}°C</span>
                          </>
                        )}
                      </div>
                    </div>

                    <button
                      onClick={() => onSelectPatientForConsult(item.patientId)}
                      className="shrink-0 flex items-center gap-1 px-3 py-1.5 rounded-lg bg-teal-50 dark:bg-teal-950/60 text-teal-700 dark:text-teal-300 text-xs font-semibold hover:bg-teal-100 dark:hover:bg-teal-900 transition-colors"
                    >
                      <span>Consult</span>
                      <ChevronRight className="w-3.5 h-3.5" />
                    </button>
                  </div>
                ))
              )}
            </div>
          </div>
        </div>
      </div>

      {/* New Patient Registration Modal */}
      {showNewPatientModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/50 backdrop-blur-xs">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-lg w-full p-6 shadow-xl border border-slate-200 dark:border-slate-800">
            <div className="flex items-center justify-between pb-4 border-b border-slate-100 dark:border-slate-800">
              <div className="flex items-center gap-2">
                <UserPlus className="w-5 h-5 text-teal-600" />
                <h3 className="text-base font-semibold text-slate-900 dark:text-white">
                  {t.newPatientIntake}
                </h3>
              </div>
              <button
                onClick={closeNewPatientModal}
                className="text-slate-400 hover:text-slate-600 text-sm font-bold"
              >
                ✕
              </button>
            </div>

            <form noValidate onSubmit={handleRegisterPatient} className="py-4 space-y-3.5 text-xs">
              <div>
                <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Full Name *
                </label>
                <input
                  type="text"
                  required
                  aria-label="Full Name"
                  {...regFe.fieldProps('newPatientName')}
                  value={newPatientName}
                  onChange={(e) => { setNewPatientName(e.target.value); regFe.clearField('newPatientName'); }}
                  placeholder="e.g. Fatima Zahra Diallo"
                  className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                />
                  <regFe.ErrorFor name="newPatientName" />
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Age (Years) *
                  </label>
                  <input
                    type="number"
                    required
                    min="0"
                    max="120"
                    aria-label="Age (Years)"
                    {...regFe.fieldProps('newPatientAge')}
                    value={Number.isNaN(newPatientAge) ? '' : newPatientAge}
                    onChange={(e) => setNewPatientAge(parseInt(e.target.value, 10))}
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm font-mono"
                  />
                  <regFe.ErrorFor name="newPatientAge" />
                </div>

                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Gender *
                  </label>
                  <select
                    value={newPatientGender}
                    onChange={(e) => setNewPatientGender(e.target.value as any)}
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                  >
                    <option value="female">Female</option>
                    <option value="male">Male</option>
                    <option value="other">Other</option>
                  </select>
                </div>
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Village / Community *
                  </label>
                  <input
                    type="text"
                    required
                    aria-label="Village / Community"
                  {...regFe.fieldProps('newPatientVillage')}
                  value={newPatientVillage}
                    onChange={(e) => { setNewPatientVillage(e.target.value); regFe.clearField('newPatientVillage'); }}
                    placeholder="e.g. Maya Valley Sector 4"
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                  />
                  <regFe.ErrorFor name="newPatientVillage" />
                </div>

                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Phone Number
                  </label>
                  <input
                    type="text"
                    value={newPatientPhone}
                    onChange={(e) => setNewPatientPhone(e.target.value)}
                    placeholder="+1 555-..."
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                  />
                </div>
              </div>

              <div>
                <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Known Drug Allergies (comma separated)
                </label>
                <input
                  type="text"
                  value={newPatientAllergies}
                  onChange={(e) => setNewPatientAllergies(e.target.value)}
                  placeholder="e.g. Penicillin, Aspirin"
                  className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                />
              </div>

              <div>
                <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Chronic Medical Conditions
                </label>
                <input
                  type="text"
                  value={newPatientChronic}
                  onChange={(e) => setNewPatientChronic(e.target.value)}
                  placeholder="e.g. Hypertension, Asthma"
                  className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                />
              </div>

              <div className="pt-3 border-t border-slate-100 dark:border-slate-800 flex justify-end gap-2">
                <button
                  type="button"
                  onClick={closeNewPatientModal}
                  className="px-4 py-2 text-xs font-medium text-slate-600 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800 rounded-lg"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-5 py-2 text-xs font-semibold bg-teal-600 hover:bg-teal-700 text-white rounded-lg shadow-xs"
                >
                  Register & Continue
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* QR Code Scanner & Quick Loader Modal */}
      {showScannerModal && (
        <QRScannerModal
          onPatientLoaded={handlePatientScanned}
          onClose={() => setShowScannerModal(false)}
        />
      )}

      {/* Patient QR Health Pass Modal */}
      {qrPatientForModal && (
        <PatientQRCodeModal
          patient={qrPatientForModal}
          language={language}
          onClose={() => setQrPatientForModal(null)}
        />
      )}
    </div>
  );
};
