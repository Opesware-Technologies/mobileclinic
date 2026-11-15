/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR Clinical Intake Wizard
 * Standardized 5-step patient registration/lookup, MEWS/ETAT vital signs, CDS assessment, ICD-10 diagnosis & IPD admission workflow
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo, useRef } from 'react';
import { usePatientPickerSource, searchPatientList } from '../api/patientDataSource';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useTriageQueueSource, useEncounterSink, toApiVitals } from '../api/outpatientDataSource';
import { useInpatientSource } from '../api/inpatientDataSource';
import { useWardReads } from '../api/overviewReadSource';
import { toProblemInfo } from '../api/apiCommon';
import {
  Patient,
  VitalSigns,
  TriageAcuity,
  ClinicalEncounter,
} from '../types/index.ts';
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
  UserPlus,
  ShieldAlert,
  Building2,
  Sparkles,
} from 'lucide-react';

type Step = 'patient' | 'vitals' | 'assessment' | 'diagnosis' | 'summary';

interface ClinicalIntakeWizardProps {
  onDataMutated?: () => void;
}

const ICD10_QUICK_PRESETS = [
  {
    code: 'B50.9 — Plasmodium falciparum malaria, unspecified',
    plan: 'Artemether-Lumefantrine (Coartem) 80/480mg BD x 3 days + Paracetamol 1g TDS PRN fever + Malaria RDT & Thick Blood Smear confirmation.',
  },
  {
    code: 'J20.9 — Acute bronchitis / Lower respiratory tract infection',
    plan: 'Amoxicillin 500mg TDS x 7 days + Salbutamol 100mcg inhaler 2 puffs PRN wheezing + SpO2 monitoring.',
  },
  {
    code: 'I10 — Essential (primary) hypertension, Stage 2',
    plan: 'Amlodipine 5mg OD PO + Low-sodium dietary counseling + Serum creatinine & ECG workup + Re-check BP in 7 days.',
  },
  {
    code: 'A09 — Infectious gastroenteritis and colitis, unspecified',
    plan: 'WHO Oral Rehydration Salts (ORS) 1L after loose stools + Zinc Sulfate 20mg OD x 10 days + Stool microscopy.',
  },
  {
    code: 'E11.9 — Type 2 diabetes mellitus without complications',
    plan: 'Metformin 500mg BD with meals + Fasting Blood Glucose & HbA1c order + Diabetic foot & retinal screening.',
  },
];

export const ClinicalIntakeWizard: React.FC<ClinicalIntakeWizardProps> = ({
  onDataMutated,
}) => {
  const [currentStep, setCurrentStep] = useState<Step>('patient');
  const [searchQuery, setSearchQuery] = useState('');
  const [selectedPatient, setSelectedPatient] = useState<Patient | null>(null);
  const [savedSuccess, setSavedSuccess] = useState<boolean>(false);
  const [committedSummaryNote, setCommittedSummaryNote] = useState<string>('');

  // Walk-in new patient quick registration state
  const [isRegisteringNew, setIsRegisteringNew] = useState(false);
  const [newFullName, setNewFullName] = useState('');
  const [newAge, setNewAge] = useState<number>(28);
  const [newGender, setNewGender] = useState<'male' | 'female' | 'other'>('female');
  const [newPhone, setNewPhone] = useState('+237 677 ');
  const [newVillage, setNewVillage] = useState('Bonassama, Douala');
  const [newAllergies, setNewAllergies] = useState('');
  const [newPreferredLanguage, setNewPreferredLanguage] = useState<'fr' | 'en' | 'pidgin' | 'fulfulde' | 'es'>('fr');

  const [vitals, setVitals] = useState<VitalSigns>({
    systolicBp: 120,
    diastolicBp: 80,
    heartRate: 76,
    temperatureC: 37.0,
    spO2Percent: 98,
    respiratoryRate: 16,
    weightKg: 68,
    bloodGlucoseMgDl: 98,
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

  // Optional Fast-Track Inpatient Ward (IPD) Admission
  const [admitToIpd, setAdmitToIpd] = useState(false);
  // D228: api.outpatient_clinical ON => triage + encounter on the server; api.inpatient_acute ON => server beds + admission.
  const triageSource = useTriageQueueSource();
  const encounterSink = useEncounterSink();
  const inpatient = useInpatientSource();
  const serverWards = useWardReads();
  const apiMode = triageSource.mode === 'api';
  const wards = useMemo(() => serverWards.data?.wards ?? offlineDb.getWards(), [savedSuccess, serverWards.data]);
  const availableBeds = useMemo(
    () => (serverWards.data?.beds ?? offlineDb.getBeds()).filter((b) => b.status === 'available'),
    [savedSuccess, serverWards.data]
  );
  const [apiDurationValue, setApiDurationValue] = useState('');
  const [apiDurationUnit, setApiDurationUnit] = useState<'hours' | 'days' | 'weeks' | 'months'>('days');
  const [apiError, setApiError] = useState<string | null>(null);
  const [apiBusy, setApiBusy] = useState(false);
  /** Steps already done on the server for this patient: a retry resumes after them (never repeats a completed step). */
  const apiProgress = useRef<{ patientId: string; preconsultId?: string; encounterDone?: boolean } | null>(null);
  const [selectedBedId, setSelectedBedId] = useState<string>(
    () => availableBeds[0]?.id || ''
  );

  const pickerSource = usePatientPickerSource();
  const allPatients = useMemo(
    () => pickerSource.patients ?? offlineDb.getPatients(),
    [savedSuccess, isRegisteringNew, pickerSource.patients]
  );

  const filteredPatients = useMemo(() => {
    if (!searchQuery.trim()) return allPatients;
    return pickerSource.patients ? searchPatientList(allPatients, searchQuery) : offlineDb.searchPatients(searchQuery);
  }, [allPatients, searchQuery, pickerSource.patients]);

  // Live MEWS / ETAT Triage Score & CDS Evaluation
  const triageScore = useMemo(
    () =>
      offlineDb.calculateAutomatedTriageScore(
        vitals,
        assessment.painScore,
        selectedPatient?.age || 30
      ),
    [vitals, assessment.painScore, selectedPatient]
  );

  const cdsAlerts = useMemo(
    () => offlineDb.evaluateCdsRules(vitals, selectedPatient?.age || 30),
    [vitals, selectedPatient]
  );

  const steps: { key: Step; label: string; icon: any }[] = [
    { key: 'patient', label: '1. Patient', icon: User },
    { key: 'vitals', label: '2. Vitals & MEWS', icon: Activity },
    { key: 'assessment', label: '3. Assessment', icon: Clipboard },
    { key: 'diagnosis', label: '4. ICD-10 & IPD', icon: FileText },
    { key: 'summary', label: '5. Commit', icon: CheckCircle },
  ];

  const handleCreateWalkInPatient = (e: React.FormEvent) => {
    if (apiMode) { e.preventDefault(); setApiError('Register new patients in the Patient Directory (server registration); walk-in registration here is offline only.'); return; }
    e.preventDefault();
    if (!newFullName.trim()) return;

    const created = offlineDb.createPatient({
      fullName: newFullName.trim(),
      age: Number(newAge) || 25,
      gender: newGender,
      phone: newPhone.trim() || '+237 600 00 00 00',
      village: newVillage.trim() || 'Bonassama',
      region: 'Littoral',
      healthDistrict: 'Bonassama',
      nationalHealthId: `CM-INS-2026-${Math.floor(100000 + Math.random() * 900000)}`,
      preferredLanguage: newPreferredLanguage,
      knownAllergies: newAllergies
        ? newAllergies
            .split(',')
            .map((s) => s.trim())
            .filter(Boolean)
        : [],
      chronicConditions: [],
    });

    setSelectedPatient(created);
    setIsRegisteringNew(false);
    setNewFullName('');
    setNewAllergies('');
    onDataMutated?.();
  };

  const handleNext = () => {
    const currentIndex = steps.findIndex((s) => s.key === currentStep);
    if (currentStep === 'vitals') {
      // Sync automated MEWS/ETAT acuity recommendation into Step 3
      setAssessment((prev) => ({ ...prev, acuity: triageScore.acuity }));
    }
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

  const handleSaveApi = async () => {
    if (!selectedPatient) return;
    const staffName = offlineDb.getCurrentUser()?.fullName;
    const durationValue = parseInt(apiDurationValue, 10);
    const missing = [
      !staffName && 'signed-in clinician',
      !assessment.chiefComplaint.trim() && 'chief complaint',
      !assessment.examinationNotes.trim() && 'examination notes',
      !diagnosis.primary.trim() && 'primary diagnosis',
      !(Number.isInteger(durationValue) && durationValue >= 0) && 'symptom duration',
    ].filter(Boolean);
    if (missing.length) { setApiError(`Not saved. Required (no defaults are filled in server mode): ${missing.join(', ')}.`); return; }
    if (!apiProgress.current || apiProgress.current.patientId !== selectedPatient.id) apiProgress.current = { patientId: selectedPatient.id };
    const prog = apiProgress.current;
    setApiError(null); setApiBusy(true);
    try {
      if (!prog.preconsultId) {
        const t = await triageSource.recordTriage({
          patientId: selectedPatient.id, reasonForVisit: assessment.chiefComplaint.trim(), symptoms: [assessment.chiefComplaint.trim()],
          symptomNotes: assessment.examinationNotes, durationValue, durationUnit: apiDurationUnit, tookPriorMedication: false,
          painScore: assessment.painScore, vitals,
        });
        prog.preconsultId = t.preconsult.id;
      }
      if (!prog.encounterDone) {
        await encounterSink.recordEncounter({
          patientId: selectedPatient.id, preconsultId: prog.preconsultId, clinicianName: staffName!,
          clinicianRole: offlineDb.getCurrentUser()?.clinicianRole || 'doctor',
          chiefComplaint: assessment.chiefComplaint.trim(), examinationNotes: assessment.examinationNotes.trim(),
          primaryDiagnosis: diagnosis.primary.trim(), secondaryDiagnosis: diagnosis.secondary || null, vitals: toApiVitals(vitals),
          labTests: [], prescriptions: [], followUpRequired: assessment.acuity !== 'routine', encounterNotes: diagnosis.plan || null,
        });
        prog.encounterDone = true;
      }
      let ipdNote = '';
      if (admitToIpd && selectedBedId) {
        const bed = availableBeds.find((b) => b.id === selectedBedId);
        if (!bed) throw new Error('The selected bed is no longer available.');
        if (inpatient.mode !== 'api') throw new Error('Admission was NOT recorded: the inpatient API is off for this tenant (the encounter is saved on the server).');
        await inpatient.admit({ patientId: selectedPatient.id, wardId: bed.wardId, bedId: bed.id, provisionalDiagnosis: diagnosis.primary.trim(), admittedBy: staffName! });
        ipdNote = ` & admitted to bed ${bed.label}`;
      }
      apiProgress.current = null;
      setCommittedSummaryNote(`Triage + encounter saved on the server${ipdNote}.`);
      setSavedSuccess(true);
      onDataMutated?.();
    } catch (e) {
      const done = [prog.preconsultId && 'triage', prog.encounterDone && 'encounter'].filter(Boolean).join(' + ');
      setApiError(`${done ? `Saved so far: ${done}. ` : ''}Failed: ${e instanceof Error && !('status' in (e as object)) ? e.message : toProblemInfo(e).message}. Retry continues from the failed step.`);
    } finally { setApiBusy(false); }
  };

  const handleSave = () => {
    if (!selectedPatient) return;
    if (apiMode) { void handleSaveApi(); return; }

    const currentUser = offlineDb.getCurrentUser();
    const staffName = currentUser?.fullName || 'Dr. Kwame Mensah, MD';

    // 1. Create Preconsult & Vitals Triage Record
    const preconsult = offlineDb.createPreconsult(
      {
        patientId: selectedPatient.id,
        patientName: selectedPatient.fullName,
        clinicNumber: selectedPatient.clinicNumber,
        reasonForVisit:
          assessment.chiefComplaint || 'General outpatient clinical intake',
        symptoms: [assessment.chiefComplaint || 'Clinical evaluation'],
        symptomNotes: assessment.examinationNotes,
        durationValue: 2,
        durationUnit: 'days',
        tookPriorMedication: false,
        painScore: assessment.painScore,
      },
      vitals,
      staffName
    );

    // 2. Create SOAP Clinical Encounter
    const encounter: Omit<ClinicalEncounter, 'id'> = {
      patientId: selectedPatient.id,
      patientName: selectedPatient.fullName,
      clinicNumber: selectedPatient.clinicNumber,
      preconsultId: preconsult.id,
      clinicianName: staffName,
      clinicianRole: currentUser?.clinicianRole || 'doctor',
      date: new Date().toISOString().split('T')[0],
      chiefComplaint:
        assessment.chiefComplaint || 'General outpatient evaluation',
      examinationNotes:
        assessment.examinationNotes ||
        'Alert, oriented, vitals evaluated via MEWS/ETAT protocol.',
      primaryDiagnosis:
        diagnosis.primary || 'Uncomplicated clinical presentation',
      secondaryDiagnosis: diagnosis.secondary,
      vitals: vitals,
      labTests: [],
      prescriptions: [],
      followUpRequired: assessment.acuity !== 'routine',
      encounterNotes: diagnosis.plan,
    };

    offlineDb.createEncounter(encounter);

    // 3. Optional Fast-Track IPD Ward Admission
    let ipdNote = '';
    if (admitToIpd && selectedBedId) {
      const targetBed = availableBeds.find((b) => b.id === selectedBedId);
      if (targetBed) {
        offlineDb.admitPatient({
          patientId: selectedPatient.id,
          patientName: selectedPatient.fullName,
          wardId: targetBed.wardId,
          bedId: targetBed.id,
          admittedAt: new Date().toISOString(),
          admittedBy: staffName,
          provisionalDiagnosis:
            diagnosis.primary ||
            assessment.chiefComplaint ||
            'Acute Inpatient Observation',
        });
        ipdNote = ` & Admitted to Bed ${targetBed.label}`;
      }
    }

    setCommittedSummaryNote(
      `Encounter + MEWS Triage (${triageScore.acuity.toUpperCase()})${ipdNote} committed to SQLite.`
    );
    setSavedSuccess(true);
    onDataMutated?.();
  };

  const handleReset = () => {
    setSavedSuccess(false);
    setCommittedSummaryNote('');
    setCurrentStep('patient');
    setSelectedPatient(null);
    setAdmitToIpd(false);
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
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
              <div className="relative flex-1">
                <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 text-slate-400 h-4 w-4" />
                <input
                  type="text"
                  placeholder="Search patient by name, INS, clinic number, or village..."
                  className="w-full pl-10 pr-4 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-xs text-slate-900 dark:text-white focus:border-teal-600 focus:outline-none transition-colors"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                />
              </div>
              <button
                type="button"
                onClick={() => setIsRegisteringNew(!isRegisteringNew)}
                className="px-3.5 py-2.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold flex items-center gap-1.5 shrink-0 cursor-pointer"
              >
                <UserPlus className="w-4 h-4" />
                <span>
                  {isRegisteringNew
                    ? 'Cancel Registration'
                    : 'Register Walk-In Patient'}
                </span>
              </button>
            </div>

            {isRegisteringNew && (
              <form
                onSubmit={handleCreateWalkInPatient}
                className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-teal-300 dark:border-teal-800 space-y-3 text-xs"
              >
                <div className="font-bold text-teal-800 dark:text-teal-300 uppercase tracking-wider text-[11px]">
                  Fast-Track Walk-In Patient Registration (Auto-Generates Cameroon INS)
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                  <div className="sm:col-span-2">
                    <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Full Legal Name *
                    </label>
                    <input
                      type="text"
                      required
                      placeholder="e.g., Clarisse Ngo Biyong"
                      value={newFullName}
                      onChange={(e) => setNewFullName(e.target.value)}
                      className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white"
                    />
                  </div>
                  <div className="grid grid-cols-2 gap-2">
                    <div>
                      <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                        Age (Yrs)
                      </label>
                      <input
                        type="number"
                        min="0"
                        max="120"
                        value={newAge}
                        onChange={(e) => setNewAge(Number(e.target.value))}
                        className="w-full px-2.5 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-mono"
                      />
                    </div>
                    <div>
                      <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                        Gender
                      </label>
                      <select
                        value={newGender}
                        onChange={(e) => setNewGender(e.target.value as any)}
                        className="w-full px-2 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white"
                      >
                        <option value="female">Female</option>
                        <option value="male">Male</option>
                        <option value="other">Other</option>
                      </select>
                    </div>
                  </div>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
                  <div>
                    <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Telephone (Cameroon)
                    </label>
                    <input
                      type="text"
                      value={newPhone}
                      onChange={(e) => setNewPhone(e.target.value)}
                      className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-mono"
                    />
                  </div>
                  <div>
                    <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Quarter / Village
                    </label>
                    <input
                      type="text"
                      value={newVillage}
                      onChange={(e) => setNewVillage(e.target.value)}
                      className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white"
                    />
                  </div>
                  <div>
                    <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Preferred Language (SMS/Voice)
                    </label>
                    <select
                      value={newPreferredLanguage}
                      onChange={(e) => setNewPreferredLanguage(e.target.value as any)}
                      className="w-full px-2.5 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-semibold"
                    >
                      <option value="fr">Français (FR)</option>
                      <option value="en">English (EN)</option>
                      <option value="pidgin">Cameroon Pidgin</option>
                      <option value="fulfulde">Fulfulde</option>
                      <option value="es">Español</option>
                    </select>
                  </div>
                  <div>
                    <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Known Allergies
                    </label>
                    <input
                      type="text"
                      placeholder="Penicillin, Sulfa, or None"
                      value={newAllergies}
                      onChange={(e) => setNewAllergies(e.target.value)}
                      className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white"
                    />
                  </div>
                </div>

                <div className="flex justify-end pt-1">
                  <button
                    type="submit"
                    className="px-4 py-2 rounded-lg bg-emerald-600 hover:bg-emerald-700 text-white font-bold cursor-pointer"
                  >
                    Save to MPI & Select for Intake
                  </button>
                </div>
              </form>
            )}

            {selectedPatient ? (
              <div className="p-5 bg-teal-50/70 dark:bg-teal-950/40 border border-teal-300 dark:border-teal-800 rounded-xl flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                <div className="flex items-center gap-3.5">
                  <div className="h-12 w-12 rounded-xl bg-teal-700 text-white flex items-center justify-center text-base font-bold shrink-0">
                    {selectedPatient.fullName[0]}
                  </div>
                  <div>
                    <div className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                      <span>{selectedPatient.fullName}</span>
                      <span className="px-2 py-0.5 rounded bg-teal-100 dark:bg-teal-900 text-teal-800 dark:text-teal-200 text-[10px] font-mono uppercase">
                        Lang: {(selectedPatient.preferredLanguage || 'fr').toUpperCase()}
                      </span>
                    </div>
                    <div className="text-xs text-slate-600 dark:text-slate-400 font-mono mt-0.5">
                      {selectedPatient.clinicNumber} · INS:{' '}
                      {selectedPatient.nationalHealthId || 'CM-INS-VERIFIED'} ·{' '}
                      {selectedPatient.gender} · {selectedPatient.age} yrs ·{' '}
                      {selectedPatient.village}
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
                    No matching patients found in local SQLite directory. Click Register Walk-In Patient above.
                  </div>
                )}
              </div>
            )}
          </div>
        );

      case 'vitals':
        return (
          <div className="space-y-5">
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
                      onChange={(e) =>
                        setVitals({ ...vitals, systolicBp: Number(e.target.value) })
                      }
                    />
                    <span className="text-slate-400 font-bold">/</span>
                    <input
                      type="number"
                      placeholder="Diastolic"
                      className="w-full px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm font-mono text-slate-900 dark:text-white outline-none focus:border-teal-600"
                      value={vitals.diastolicBp || ''}
                      onChange={(e) =>
                        setVitals({
                          ...vitals,
                          diastolicBp: Number(e.target.value),
                        })
                      }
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
                    onChange={(e) =>
                      setVitals({ ...vitals, heartRate: Number(e.target.value) })
                    }
                  />
                </label>

                <div className="grid grid-cols-2 gap-3">
                  <label className="block">
                    <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                      Weight (kg)
                    </span>
                    <input
                      type="number"
                      step="0.5"
                      className="w-full mt-1.5 px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm font-mono text-slate-900 dark:text-white outline-none focus:border-teal-600"
                      value={vitals.weightKg || ''}
                      onChange={(e) =>
                        setVitals({ ...vitals, weightKg: Number(e.target.value) })
                      }
                    />
                  </label>
                  <label className="block">
                    <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                      Glucose (mg/dL)
                    </span>
                    <input
                      type="number"
                      className="w-full mt-1.5 px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm font-mono text-slate-900 dark:text-white outline-none focus:border-teal-600"
                      value={vitals.bloodGlucoseMgDl || ''}
                      onChange={(e) =>
                        setVitals({
                          ...vitals,
                          bloodGlucoseMgDl: Number(e.target.value),
                        })
                      }
                    />
                  </label>
                </div>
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
                    onChange={(e) =>
                      setVitals({
                        ...vitals,
                        temperatureC: Number(e.target.value),
                      })
                    }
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
                    onChange={(e) =>
                      setVitals({ ...vitals, spO2Percent: Number(e.target.value) })
                    }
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
                    onChange={(e) =>
                      setVitals({
                        ...vitals,
                        respiratoryRate: Number(e.target.value),
                      })
                    }
                  />
                </label>
              </div>
            </div>

            {/* Live MEWS / ETAT Algorithmic Triage Banner */}
            <div
              className={`p-4 rounded-xl border ${triageScore.bgClass} ${triageScore.borderClass} space-y-2`}
            >
              <div className="flex items-center justify-between">
                <span
                  className={`text-xs font-black uppercase tracking-wider ${triageScore.colorClass}`}
                >
                  MEWS / ETAT Automated Score: {triageScore.score}/10 ·{' '}
                  {triageScore.label}
                </span>
                <span className="text-[11px] font-mono font-bold uppercase px-2 py-0.5 rounded bg-white/80 dark:bg-slate-900/80 text-slate-800 dark:text-slate-200">
                  Acuity: {triageScore.acuity}
                </span>
              </div>
              <p className="text-xs text-slate-700 dark:text-slate-300">
                {triageScore.rationale}
              </p>
              {cdsAlerts.length > 0 && (
                <div className="pt-2 border-t border-current/15 space-y-1.5">
                  {cdsAlerts.map((alert) => (
                    <div
                      key={alert.id}
                      className="flex items-start gap-2 text-xs text-rose-700 dark:text-rose-300 font-semibold"
                    >
                      <ShieldAlert className="w-4 h-4 shrink-0 mt-0.5" />
                      <div>
                        <strong>{alert.title}:</strong> {alert.recommendation}
                      </div>
                    </div>
                  ))}
                </div>
              )}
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
                onChange={(e) =>
                  setAssessment({
                    ...assessment,
                    chiefComplaint: e.target.value,
                  })
                }
              />
            </label>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <label className="block">
                <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                  Triage Acuity Level (Auto-Synced from MEWS)
                </span>
                <select
                  className="w-full mt-1.5 px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm font-semibold text-slate-900 dark:text-white outline-none focus:border-teal-600"
                  value={assessment.acuity}
                  onChange={(e) =>
                    setAssessment({
                      ...assessment,
                      acuity: e.target.value as TriageAcuity,
                    })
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
                    setAssessment({
                      ...assessment,
                      painScore: Number(e.target.value),
                    })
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
                  setAssessment({
                    ...assessment,
                    examinationNotes: e.target.value,
                  })
                }
              />
            </label>
          </div>
        );

      case 'diagnosis':
        return (
          <div className="space-y-5">
            {/* Quick-Select Cameroon MINSANTE ICD-10 Presets */}
            <div className="space-y-2">
              <span className="text-[11px] font-bold uppercase tracking-wider text-slate-500 dark:text-slate-400 flex items-center gap-1.5">
                <Sparkles className="w-3.5 h-3.5 text-teal-600" />
                Quick-Fill MINSANTE Standard ICD-10 Protocol:
              </span>
              <div className="flex flex-wrap gap-1.5">
                {ICD10_QUICK_PRESETS.map((preset) => (
                  <button
                    key={preset.code}
                    type="button"
                    onClick={() =>
                      setDiagnosis({
                        ...diagnosis,
                        primary: preset.code,
                        plan: preset.plan,
                      })
                    }
                    className="px-2.5 py-1 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 hover:border-teal-600 text-[11px] font-semibold text-slate-700 dark:text-slate-300 cursor-pointer"
                  >
                    {preset.code.split('—')[0].trim()} ·{' '}
                    {preset.code.split('—')[1]?.slice(0, 24)}...
                  </button>
                ))}
              </div>
            </div>

            <label className="block">
              <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                Primary Diagnosis (ICD-10 / Clinical Impression)
              </span>
              <input
                type="text"
                className="w-full mt-1.5 px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm text-slate-900 dark:text-white outline-none focus:border-teal-600"
                placeholder="e.g., B50.9 Plasmodium falciparum malaria, unspecified"
                value={diagnosis.primary}
                onChange={(e) =>
                  setDiagnosis({ ...diagnosis, primary: e.target.value })
                }
              />
            </label>

            <label className="block">
              <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                Plan of Care & Clinical Orders
              </span>
              <textarea
                rows={4}
                className="w-full mt-1.5 px-3.5 py-2.5 bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-sm text-slate-900 dark:text-white outline-none focus:border-teal-600"
                placeholder="Medications, laboratory investigations, or follow-up instructions..."
                value={diagnosis.plan}
                onChange={(e) =>
                  setDiagnosis({ ...diagnosis, plan: e.target.value })
                }
              />
            </label>

            {/* Fast-Track Inpatient Ward (IPD) Admission Option */}
            <div className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-800/40 space-y-3">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <Building2 className="w-4 h-4 text-teal-600" />
                  <span className="text-xs font-bold text-slate-900 dark:text-white">
                    Fast-Track Inpatient Ward (IPD) Bed Admission
                  </span>
                </div>
                <input
                  type="checkbox"
                  checked={admitToIpd}
                  onChange={(e) => setAdmitToIpd(e.target.checked)}
                  className="w-4 h-4 accent-teal-600 rounded cursor-pointer"
                />
              </div>
              {admitToIpd && (
                <div>
                  <label className="block text-[11px] font-semibold text-slate-600 dark:text-slate-400 mb-1">
                    Select Available Hospital Ward Bed ({availableBeds.length}{' '}
                    Available):
                  </label>
                  <select
                    value={selectedBedId}
                    onChange={(e) => setSelectedBedId(e.target.value)}
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-xs font-semibold text-slate-900 dark:text-white"
                  >
                    {availableBeds.map((bed) => {
                      const ward = wards.find((w) => w.id === bed.wardId);
                      return (
                        <option key={bed.id} value={bed.id}>
                          {bed.label} — {ward?.name || bed.wardId} (
                          {ward?.category.toUpperCase()})
                        </option>
                      );
                    })}
                  </select>
                </div>
              )}
            </div>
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
                      {committedSummaryNote}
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
                    Patient & National Health ID
                  </div>
                  <div className="text-sm font-bold text-slate-900 dark:text-white mt-0.5">
                    {selectedPatient?.fullName} ({selectedPatient?.clinicNumber})
                  </div>
                  <div className="text-xs font-mono text-teal-700 dark:text-teal-400">
                    INS: {selectedPatient?.nationalHealthId || 'CM-INS-VERIFIED'}
                  </div>
                </div>
                <div>
                  <div className="text-[11px] text-slate-400 font-semibold uppercase tracking-wider">
                    Recorded Vitals & MEWS Score
                  </div>
                  <div className="text-xs font-mono text-slate-700 dark:text-slate-300 mt-0.5">
                    BP {vitals.systolicBp}/{vitals.diastolicBp} mmHg · HR{' '}
                    {vitals.heartRate} bpm · Temp {vitals.temperatureC}°C · SpO2{' '}
                    {vitals.spO2Percent}% (MEWS: {triageScore.score}/10)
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
                    Disposition & Triage Acuity
                  </div>
                  <div className="text-xs font-bold uppercase text-teal-700 dark:text-teal-400 mt-0.5">
                    {assessment.acuity.toUpperCase()}
                    {admitToIpd ? ` · IPD ADMISSION (${selectedBedId})` : ' · OUTPATIENT'}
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
      {apiError && <div role="alert" className="mb-3 p-3 rounded-xl bg-rose-50 border border-rose-200 text-xs text-rose-900">{apiError}</div>}
      <div className="bg-white dark:bg-slate-900 rounded-2xl shadow-xs border border-slate-200 dark:border-slate-800 overflow-hidden">
        {/* Header */}
        <div className="px-6 py-6 bg-slate-50/70 dark:bg-slate-800/40 border-b border-slate-200 dark:border-slate-800">
          <div className="flex items-center justify-between gap-4 mb-6">
            <div>
              <h1 className="text-xl font-bold text-slate-900 dark:text-white">
                5-Step Clinical Intake & Fast-Track Admission Wizard
              </h1>
              <p className="text-slate-500 dark:text-slate-400 text-xs mt-0.5">
                Walk-in MPI registration, MEWS/ETAT vital signs, CDS sepsis screening, ICD-10 diagnosis & IPD bed assignment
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
              const isPast =
                steps.findIndex((s) => s.key === currentStep) > idx;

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
                  {isPast ? (
                    <CheckCircle className="h-4 w-4 shrink-0" />
                  ) : (
                    <Icon className="h-4 w-4 shrink-0" />
                  )}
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
              <>
              {apiMode && (
                <span className="flex items-center gap-1 text-xs">
                  <input aria-label="Symptom duration" inputMode="numeric" value={apiDurationValue} onChange={(e) => setApiDurationValue(e.target.value)} placeholder="Duration" className="w-20 px-2 py-1 border rounded" />
                  <select aria-label="Duration unit" value={apiDurationUnit} onChange={(e) => setApiDurationUnit(e.target.value as typeof apiDurationUnit)} className="px-2 py-1 border rounded">
                    <option value="hours">hours</option><option value="days">days</option><option value="weeks">weeks</option><option value="months">months</option>
                  </select>
                </span>
              )}
              <button
                disabled={apiBusy}
                onClick={handleSave}
                className="flex items-center gap-2 px-6 py-2.5 bg-emerald-600 hover:bg-emerald-700 text-white rounded-xl text-xs font-bold transition-colors cursor-pointer"
              >
                <Save className="h-4 w-4" /> Commit Encounter & Triage
              </button>
              </>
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
        <span className="font-mono">MINSANTE SIG-P v2.0 · MEWS/ETAT Enabled</span>
      </div>
    </div>
  );
};
