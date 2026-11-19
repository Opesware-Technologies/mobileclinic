/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria triage and vitals screen
 * Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import { UserPlus, QrCode, ScanLine, X } from 'lucide-react';
import { Patient, Language, TriageAcuity, VitalSigns } from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { usePatientPickerSource, searchPatientList } from '../api/patientDataSource';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useTriageQueueSource } from '../api/outpatientDataSource';
import { toProblemInfo } from '../api/apiCommon';
import { PatientQRCodeModal } from './PatientQRCodeModal.tsx';
import { QRScannerModal } from './QRScannerModal.tsx';
import { isDemoSeedEnabled } from '../db/demoMode.ts';
import { useUnsavedChanges, isDraftDirty, useSubmitGuard, savingLabel, useFieldErrors, requiredMsg, vitalProblem, vitalInputAttrs, VITAL_PLAUSIBILITY, type VitalKey } from '../hooks';
import { Badge, Button, EmptyState, FormField, PageHeader, controlCls, type BadgeTone } from './ui/index.tsx';
import { Page, Panel, Segmented } from './ui/page.tsx';
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list.tsx';

/** French text of the strings this screen adds itself (the rest comes from translations.ts). */
const FR: Record<string, string> = {
  'Scan patient QR': 'Scanner le QR du patient',
  'Select patient': 'Choisir le patient',
  'Search patients': 'Rechercher un patient',
  'No patient found.': 'Aucun patient trouvé.',
  'Select →': 'Choisir →',
  'QR pass': 'Pass QR',
  'Change patient': 'Changer de patient',
  'Allergies': 'Allergies',
  'yrs': 'ans',
  'Select a patient to start triage.': 'Choisissez un patient pour commencer le triage.',
  'Symptom notes': 'Précisions sur les symptômes',
  'Presets': 'Préréglages',
  'Normal': 'Normal',
  'Sepsis / severe malaria': 'Sepsis / paludisme grave',
  'Severe hypertension': 'Hypertension sévère',
  'Triage score and priority': 'Score de triage et priorité',
  'Early warning score': "Score d'alerte précoce",
  'Triggers': 'Déclencheurs',
  'Recommended action': 'Action recommandée',
  'Critical': 'Critique',
  'Warning': 'Avertissement',
  'All': 'Tous',
  'Filter by priority': 'Filtrer par priorité',
  'No patients waiting.': 'Aucun patient en attente.',
  'Consult': 'Consulter',
  'Pain': 'Douleur',
  'Took medication before': 'A pris un médicament avant',
  'Dismiss': 'Fermer',
  'Close': 'Fermer',
  'Full name': 'Nom complet',
  'Age (years)': 'Âge (ans)',
  'Gender': 'Sexe',
  'Female': 'Féminin',
  'Male': 'Masculin',
  'Other': 'Autre',
  'Village / community': 'Village / quartier',
  'Phone number': 'Numéro de téléphone',
  'Known drug allergies (comma separated)': 'Allergies médicamenteuses connues (séparées par des virgules)',
  'Chronic conditions': 'Maladies chroniques',
  'Cancel': 'Annuler',
  'Register & continue': 'Enregistrer et continuer',
  'Could not load the pre-consult queue from the server': "Impossible de charger la file de pré-consultation depuis le serveur",
  'Showing the copy saved on this device.': 'Affichage de la copie enregistrée sur cet appareil.',
};

const ACUITY_TONE: Record<TriageAcuity, BadgeTone> = { emergency: 'danger', urgent: 'warn', routine: 'ok' };
const inputCls = `${controlCls} h-10`;
const toggleCls = (on: boolean) =>
  `min-h-10 px-3 rounded-lg border text-sm transition-colors cursor-pointer ${on ? 'border-teal-700 bg-teal-700 text-white font-semibold' : 'border-slate-300 bg-white text-slate-700 font-medium hover:bg-slate-50'}`;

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
  const tx = (k: string) => (language === 'fr' ? FR[k] ?? k : k);

  // Search & Patient selection
  const [searchQuery, setSearchQuery] = useState('');
  const [queueSearchQuery, setQueueSearchQuery] = useState('');
  const patientQuery = useDebouncedValue(searchQuery);
  const queueQuery = useDebouncedValue(queueSearchQuery);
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
  // The unit goes in the label once (the translated label may already carry one).
  const vitalLabel = (label: string, key: VitalKey) => `${label.replace(/\s*\([^)]*\)\s*$/, '')} (${VITAL_PLAUSIBILITY[key].unit})`;
  // Flag OFF (or API read failed): the offline queue, exactly as before.
  const preconsultQueue = triageSource.queue ?? offlineDb.getPreconsultQueue();

  // Search by name, ID, clinic number, village or phone
  const filteredPatients = pickerSource.patients ? searchPatientList(patients, patientQuery) : offlineDb.searchPatients(patientQuery);

  const selectedPatient = patients.find((p) => p.id === selectedPatientId);

  const filteredQueue = preconsultQueue.filter((item) => {
    if (triageFilter !== 'all' && item.triageAcuity !== triageFilter) return false;
    if (queueQuery.trim()) {
      const q = queueQuery.toLowerCase();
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
    // API mode: never create a patient in the offline store (registration happens in the patient directory).
    if (pickerSource.mode === 'api') { setFeedbackMsg(fr ? 'Enregistrez les nouveaux patients dans le répertoire des patients.' : 'Register new patients in the patient directory.'); return; }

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

  const vitalFields: Array<{ key: VitalKey; label: string; placeholder: string; value: string; set: (v: string) => void }> = [
    { key: 'systolicBp', label: t.systolic, placeholder: '120', value: systolicBp, set: setSystolicBp },
    { key: 'diastolicBp', label: t.diastolic, placeholder: '80', value: diastolicBp, set: setDiastolicBp },
    { key: 'heartRate', label: t.heartRate, placeholder: '72', value: heartRate, set: setHeartRate },
    { key: 'temperatureC', label: t.temperature, placeholder: '36.8', value: temperatureC, set: setTemperatureC },
    { key: 'spO2Percent', label: t.spo2, placeholder: '98', value: spO2Percent, set: setSpO2Percent },
    { key: 'respiratoryRate', label: t.respiratoryRate, placeholder: '18', value: respiratoryRate, set: setRespiratoryRate },
    { key: 'bloodGlucoseMgDl', label: t.bloodGlucose, placeholder: '100', value: bloodGlucoseMgDl, set: setBloodGlucoseMgDl },
    { key: 'weightKg', label: t.weight, placeholder: '65', value: weightKg, set: setWeightKg },
  ];
  const applyPreset = (v: [string, string, string, string, string, string, string]) => {
    setSystolicBp(v[0]); setDiastolicBp(v[1]); setHeartRate(v[2]); setTemperatureC(v[3]);
    setSpO2Percent(v[4]); setRespiratoryRate(v[5]); setBloodGlucoseMgDl(v[6]);
  };
  const acuityLabel = (a: TriageAcuity) => (a === 'emergency' ? t.emergency : a === 'urgent' ? t.urgent : t.routine);
  const allergies = selectedPatient ? selectedPatient.knownAllergies.filter((a) => a && a !== 'None known') : [];

  const patientPages = usePagination(filteredPatients, { pageSize: 10, resetKey: patientQuery });
  const queuePages = usePagination(filteredQueue, { pageSize: 10, resetKey: `${queueQuery}|${triageFilter}` });

  return (
    <Page>
      <PageHeader
        title={t.triageTitle}
        subtitle={t.triageSubtitle}
        actions={
          <>
            <Button tone="plain" onClick={() => setShowScannerModal(true)}>
              <ScanLine className="w-4 h-4" aria-hidden="true" />
              <span>{tx('Scan patient QR')}</span>
            </Button>
            <Button onClick={() => setShowNewPatientModal(true)}>
              <UserPlus className="w-4 h-4" aria-hidden="true" />
              <span>{t.newPatientIntake}</span>
            </Button>
          </>
        }
      />

      {apiWriteError && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800 flex flex-wrap items-start justify-between gap-3">
          <span className="min-w-0 break-words">{apiWriteError}</span>
          <button type="button" onClick={() => setApiWriteError(null)} className="font-medium underline cursor-pointer">{tx('Dismiss')}</button>
        </div>
      )}
      {triageSource.mode === 'api' && triageSource.loadError && (
        <div role="alert" className="rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">
          {tx('Could not load the pre-consult queue from the server')} ({triageSource.loadError}). {tx('Showing the copy saved on this device.')}
        </div>
      )}
      {feedbackMsg && (
        <div className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800">{feedbackMsg}</div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-[minmax(0,24rem)_minmax(0,1fr)] gap-6 items-start">
        {/* Pickers: the patient list and the queue of patients already triaged. On phones they move below the open form. */}
        <div className={`min-w-0 space-y-6 ${selectedPatient ? 'order-2 lg:order-1' : ''}`}>
          <Panel title={tx('Select patient')} actions={<span className="text-xs text-slate-500 tabular-nums">{filteredPatients.length} {t.patientsFoundInDb}</span>} className={selectedPatient ? 'hidden lg:block' : undefined}>
            <SearchInput value={searchQuery} onChange={setSearchQuery} label={tx('Search patients')} placeholder={t.searchPatientsPlaceholder} className="mb-3" />
            {filteredPatients.length === 0 ? (
              <EmptyState
                title={tx('No patient found.')}
                action={<Button size="sm" onClick={() => setShowNewPatientModal(true)}>{t.newPatientIntake}</Button>}
              />
            ) : (
              <ul className="divide-y divide-slate-200/70">
                {patientPages.pageItems.map((p) => (
                  <li key={p.id} className="py-2.5 flex items-center justify-between gap-3 min-h-11">
                    <div className="min-w-0">
                      <div className={`text-sm font-semibold truncate ${p.id === selectedPatientId ? 'text-teal-700' : 'text-slate-900'}`}>{p.fullName}</div>
                      <div className="text-xs text-slate-500 truncate">
                        {p.clinicNumber} · {p.age} {tx('yrs')}, {p.gender} · {p.village}
                      </div>
                    </div>
                    <div className="flex items-center gap-2 shrink-0">
                      <button
                        type="button"
                        onClick={() => setQrPatientForModal(p)}
                        aria-label={`${tx('QR pass')}: ${p.fullName}`}
                        title={tx('QR pass')}
                        className="w-10 h-10 inline-flex items-center justify-center rounded-lg text-slate-600 hover:bg-slate-100 cursor-pointer"
                      >
                        <QrCode className="w-4 h-4" aria-hidden="true" />
                      </button>
                      <Button size="sm" tone="plain" onClick={() => selectPatient(p.id)}>{tx('Select →')}</Button>
                    </div>
                  </li>
                ))}
              </ul>
            )}
            <Pagination {...patientPages.bar} language={language} />
          </Panel>

          <Panel title={t.waitingQueue} actions={<Badge>{filteredQueue.length}</Badge>}>
            <Segmented
              label={tx('Filter by priority')}
              value={triageFilter}
              onChange={setTriageFilter}
              className="mb-3"
              options={[
                { value: 'all', label: tx('All') },
                { value: 'emergency', label: t.emergency },
                { value: 'urgent', label: t.urgent },
                { value: 'routine', label: t.routine },
              ]}
            />
            <SearchInput value={queueSearchQuery} onChange={setQueueSearchQuery} label={t.searchQueuePlaceholder} className="mb-3" />
            {filteredQueue.length === 0 ? (
              <EmptyState title={tx('No patients waiting.')} />
            ) : (
              <ul className="divide-y divide-slate-200/70">
                {queuePages.pageItems.map((item) => (
                  <li key={item.id} className="py-3 flex items-start justify-between gap-3">
                    <div className="min-w-0 space-y-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="text-sm font-semibold text-slate-900 break-words">{item.patientName}</span>
                        <Badge tone={ACUITY_TONE[item.triageAcuity]}>{acuityLabel(item.triageAcuity)}</Badge>
                      </div>
                      <div className="text-sm text-slate-700 break-words">{item.reasonForVisit}</div>
                      <div className="text-xs text-slate-500 flex flex-wrap gap-x-2 gap-y-0.5 tabular-nums">
                        <span>{item.clinicNumber}</span>
                        <span>· {item.durationValue} {item.durationUnit}</span>
                        <span>· {tx('Pain')} {item.painScore}/10</span>
                        {item.vitals?.temperatureC && <span>· {item.vitals.temperatureC}°C</span>}
                        {item.tookPriorMedication && <span>· {tx('Took medication before')}</span>}
                      </div>
                    </div>
                    <Button size="sm" tone="plain" className="shrink-0" onClick={() => onSelectPatientForConsult(item.patientId)}>{tx('Consult')}</Button>
                  </li>
                ))}
              </ul>
            )}
            <Pagination {...queuePages.bar} language={language} />
          </Panel>
        </div>

        {/* Work area */}
        <div className={`min-w-0 space-y-6 ${selectedPatient ? 'order-1 lg:order-2' : 'hidden lg:block'}`}>
          {!selectedPatient ? (
            <Panel>
              <EmptyState title={tx('Select a patient to start triage.')} />
            </Panel>
          ) : (
            <>
              <Panel>
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="min-w-0">
                    <h2 className="text-base font-semibold text-slate-900 break-words">{selectedPatient.fullName}</h2>
                    <p className="mt-1 text-sm text-slate-600 break-words">
                      {selectedPatient.clinicNumber} · {selectedPatient.age} {tx('yrs')}, {selectedPatient.gender} · {selectedPatient.village} · {selectedPatient.phone}
                    </p>
                    {allergies.length > 0 && (
                      <div className="mt-2 flex flex-wrap items-center gap-1.5">
                        <span className="text-xs font-medium text-slate-600">{tx('Allergies')}</span>
                        {allergies.map((a) => <Badge key={a} tone="danger" className="!whitespace-normal">{a}</Badge>)}
                      </div>
                    )}
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    <Button tone="plain" size="sm" onClick={() => setQrPatientForModal(selectedPatient)}>
                      <QrCode className="w-4 h-4" aria-hidden="true" />
                      <span>{tx('QR pass')}</span>
                    </Button>
                    <Button tone="plain" size="sm" onClick={() => selectPatient('')}>{tx('Change patient')}</Button>
                  </div>
                </div>
              </Panel>

              <form noValidate onSubmit={handleSubmitTriage} className="space-y-6">
                <Panel title={t.preconsultHeader}>
                  <div className="grid grid-cols-1 gap-4">
                    <FormField label={t.qReasonForVisit} required>
                      {(p) => (
                        <>
                          <input
                            type="text"
                            required
                            {...p}
                            {...fe.fieldProps('reasonForVisit')}
                            value={reasonForVisit}
                            onChange={(e) => { setReasonForVisit(e.target.value); fe.clearField('reasonForVisit'); }}
                            placeholder={t.qReasonPlaceholder}
                            className={inputCls}
                          />
                          <fe.ErrorFor name="reasonForVisit" />
                        </>
                      )}
                    </FormField>

                    <fieldset className="min-w-0">
                      <legend className="text-sm font-medium text-slate-800 mb-2">{t.qSymptoms}</legend>
                      <div className="flex flex-wrap gap-2">
                        {symptomList.map((item) => {
                          const isSelected = selectedSymptoms.includes(item.key);
                          return (
                            <button key={item.key} type="button" aria-pressed={isSelected} onClick={() => handleToggleSymptom(item.key)} className={toggleCls(isSelected)}>
                              {item.label}
                            </button>
                          );
                        })}
                      </div>
                    </fieldset>

                    <FormField label={tx('Symptom notes')}>
                      {(p) => <input type="text" {...p} value={symptomNotes} onChange={(e) => setSymptomNotes(e.target.value)} className={inputCls} />}
                    </FormField>

                    <fieldset className="min-w-0">
                      <legend className="text-sm font-medium text-slate-800 mb-1">{t.qDuration}</legend>
                      <div className="grid grid-cols-2 gap-3 sm:max-w-sm">
                        <input
                          type="number"
                          min="1"
                          max="100"
                          aria-label={t.qDuration}
                          value={durationValue}
                          onChange={(e) => setDurationValue(Math.max(1, parseInt(e.target.value, 10) || 1))}
                          className={`${inputCls} tabular-nums`}
                        />
                        <select
                          aria-label={`${t.qDuration} (${t.durationHours} / ${t.durationDays} / ${t.durationWeeks} / ${t.durationMonths})`}
                          value={durationUnit}
                          onChange={(e) => setDurationUnit(e.target.value as any)}
                          className={inputCls}
                        >
                          <option value="hours">{t.durationHours}</option>
                          <option value="days">{t.durationDays}</option>
                          <option value="weeks">{t.durationWeeks}</option>
                          <option value="months">{t.durationMonths}</option>
                        </select>
                      </div>
                    </fieldset>

                    <fieldset className="min-w-0">
                      <legend className="text-sm font-medium text-slate-800 mb-2">{t.qPriorMeds}</legend>
                      <div className="flex flex-wrap items-center gap-2">
                        <button type="button" aria-pressed={!tookPriorMeds} onClick={() => setTookPriorMeds(false)} className={toggleCls(!tookPriorMeds)}>{t.no}</button>
                        <button type="button" aria-pressed={tookPriorMeds} onClick={() => setTookPriorMeds(true)} className={toggleCls(tookPriorMeds)}>{t.yes}</button>
                      </div>
                    </fieldset>

                    {tookPriorMeds && (
                      <FormField label={t.qMedDetails}>
                        {(p) => (
                          <input type="text" {...p} value={priorMedDetails} onChange={(e) => setPriorMedDetails(e.target.value)} placeholder={t.qMedDetailsPlaceholder} className={inputCls} />
                        )}
                      </FormField>
                    )}

                    <FormField label={`${t.painScoreLabel}: ${painScore} / 10`}>
                      {(p) => (
                        <>
                          <input
                            type="range"
                            min="1"
                            max="10"
                            {...p}
                            value={painScore}
                            onChange={(e) => setPainScore(parseInt(e.target.value, 10))}
                            className="w-full h-10 cursor-pointer accent-teal-700"
                          />
                          <div className="flex justify-between gap-2 text-xs text-slate-500">
                            <span>{t.painMild}</span>
                            <span>{t.painModerate}</span>
                            <span>{t.painSevere}</span>
                          </div>
                        </>
                      )}
                    </FormField>
                  </div>
                </Panel>

                <Panel
                  title={t.vitalsHeader}
                  actions={isDemoSeedEnabled() ? (
                    <>
                      <span className="text-xs text-slate-500">{tx('Presets')}</span>
                      <Button size="sm" tone="plain" onClick={() => applyPreset(['118', '76', '72', '36.8', '98', '16', '96'])}>{tx('Normal')}</Button>
                      <Button size="sm" tone="plain" onClick={() => applyPreset(['86', '54', '128', '39.6', '91', '28', '115'])}>{tx('Sepsis / severe malaria')}</Button>
                      <Button size="sm" tone="plain" onClick={() => applyPreset(['188', '114', '96', '37.1', '96', '20', '142'])}>{tx('Severe hypertension')}</Button>
                    </>
                  ) : undefined}
                >
                  <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-4">
                    {vitalFields.map((f) => {
                      const warning = fe.errors[f.key] ? null : vitalProblem(f.key, f.value, language);
                      return (
                        <FormField key={f.key} label={vitalLabel(f.label, f.key)}>
                          {(p) => (
                            <>
                              <input
                                {...vitalInputAttrs(f.key)}
                                {...p}
                                {...fe.fieldProps(f.key)}
                                placeholder={f.placeholder}
                                value={f.value}
                                onChange={(e) => { f.set(e.target.value); fe.clearField(f.key); }}
                                className={`${inputCls} tabular-nums`}
                              />
                              <fe.ErrorFor name={f.key} />
                              {warning && <p className="text-xs text-amber-800">{warning}</p>}
                            </>
                          )}
                        </FormField>
                      );
                    })}
                  </div>
                </Panel>

                <Panel title={tx('Triage score and priority')} actions={<Badge tone={ACUITY_TONE[previewAcuity]}>{acuityLabel(previewAcuity)}</Badge>}>
                  <div className="flex flex-wrap items-center gap-x-6 gap-y-3">
                    <div>
                      <div className="text-sm font-medium text-slate-600">{tx('Early warning score')}</div>
                      <div className="mt-1 text-3xl leading-none font-semibold tabular-nums text-slate-900">{automatedTriageResult.score}</div>
                    </div>
                    <div className="min-w-0 flex-1 basis-60">
                      <div className="text-sm font-semibold text-slate-900">{automatedTriageResult.label}</div>
                      <p className="text-sm text-slate-600">{automatedTriageResult.rationale}</p>
                    </div>
                  </div>

                  {automatedTriageResult.triggers.length > 0 && (
                    <div className="mt-4 flex flex-wrap items-center gap-1.5">
                      <span className="text-xs font-medium text-slate-600">{tx('Triggers')}</span>
                      {automatedTriageResult.triggers.map((trigger: string, idx: number) => (
                        <Badge key={idx} className="!whitespace-normal">{trigger}</Badge>
                      ))}
                    </div>
                  )}

                  <p className="mt-4 pt-4 border-t border-slate-200/70 text-sm text-slate-700">
                    <span className="font-semibold text-slate-900">{tx('Recommended action')}: </span>
                    <span>{automatedTriageResult.recommendedAction}</span>
                  </p>

                  {cdsAlerts.length > 0 && (
                    <ul className="mt-4 border-t border-slate-200/70 divide-y divide-slate-200/70">
                      {cdsAlerts.map((alert) => (
                        <li key={alert.id} className="py-3 space-y-1.5">
                          <div className="flex flex-wrap items-center gap-2">
                            <Badge tone={alert.severity === 'critical' ? 'danger' : 'warn'}>{tx(alert.severity === 'critical' ? 'Critical' : 'Warning')}</Badge>
                            <h3 className="text-sm font-semibold text-slate-900">{alert.title}</h3>
                          </div>
                          <p className="text-sm text-slate-700">{alert.message}</p>
                          <p className="text-sm text-slate-700">
                            <span className="font-semibold text-slate-900">{tx('Recommended action')}: </span>
                            <span>{alert.recommendation}</span>
                          </p>
                          <div className="flex flex-wrap gap-1.5">
                            {alert.triggeredBy.map((trig, idx) => <Badge key={idx} className="!whitespace-normal">{trig}</Badge>)}
                          </div>
                        </li>
                      ))}
                    </ul>
                  )}
                </Panel>

                <div className="flex flex-wrap justify-end gap-2">
                  <Button type="submit" busy={submitGuard.busy} className="w-full sm:w-auto">
                    {submitGuard.busy ? savingLabel(language) : t.submitTriage}
                  </Button>
                </div>
              </form>
            </>
          )}
        </div>
      </div>

      {/* Register patient dialog */}
      {showNewPatientModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-900/50 overflow-y-auto">
          <div role="dialog" aria-modal="true" aria-label={t.newPatientIntake} className="bg-white rounded-2xl max-w-lg w-full p-4 sm:p-6 border border-slate-200 my-auto">
            <div className="flex items-center justify-between gap-3 mb-4">
              <h3 className="text-base font-semibold text-slate-900">{t.newPatientIntake}</h3>
              <button
                type="button"
                onClick={closeNewPatientModal}
                aria-label={tx('Close')}
                className="w-10 h-10 inline-flex items-center justify-center rounded-lg text-slate-600 hover:bg-slate-100 cursor-pointer"
              >
                <X className="w-4 h-4" aria-hidden="true" />
              </button>
            </div>

            <form noValidate onSubmit={handleRegisterPatient} className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div className="sm:col-span-2">
                <FormField label={tx('Full name')} required>
                  {(p) => (
                    <>
                      <input
                        type="text"
                        required
                        {...p}
                        {...regFe.fieldProps('newPatientName')}
                        value={newPatientName}
                        onChange={(e) => { setNewPatientName(e.target.value); regFe.clearField('newPatientName'); }}
                        placeholder="e.g. Fatima Zahra Diallo"
                        className={inputCls}
                      />
                      <regFe.ErrorFor name="newPatientName" />
                    </>
                  )}
                </FormField>
              </div>

              <FormField label={tx('Age (years)')} required>
                {(p) => (
                  <>
                    <input
                      type="number"
                      required
                      min="0"
                      max="120"
                      {...p}
                      {...regFe.fieldProps('newPatientAge')}
                      value={Number.isNaN(newPatientAge) ? '' : newPatientAge}
                      onChange={(e) => setNewPatientAge(parseInt(e.target.value, 10))}
                      className={`${inputCls} tabular-nums`}
                    />
                    <regFe.ErrorFor name="newPatientAge" />
                  </>
                )}
              </FormField>

              <FormField label={tx('Gender')} required>
                {(p) => (
                  <select {...p} value={newPatientGender} onChange={(e) => setNewPatientGender(e.target.value as any)} className={inputCls}>
                    <option value="female">{tx('Female')}</option>
                    <option value="male">{tx('Male')}</option>
                    <option value="other">{tx('Other')}</option>
                  </select>
                )}
              </FormField>

              <FormField label={tx('Village / community')} required>
                {(p) => (
                  <>
                    <input
                      type="text"
                      required
                      {...p}
                      {...regFe.fieldProps('newPatientVillage')}
                      value={newPatientVillage}
                      onChange={(e) => { setNewPatientVillage(e.target.value); regFe.clearField('newPatientVillage'); }}
                      placeholder="e.g. Maya Valley Sector 4"
                      className={inputCls}
                    />
                    <regFe.ErrorFor name="newPatientVillage" />
                  </>
                )}
              </FormField>

              <FormField label={tx('Phone number')}>
                {(p) => <input type="text" {...p} value={newPatientPhone} onChange={(e) => setNewPatientPhone(e.target.value)} placeholder="+1 555-..." className={inputCls} />}
              </FormField>

              <div className="sm:col-span-2">
                <FormField label={tx('Known drug allergies (comma separated)')}>
                  {(p) => <input type="text" {...p} value={newPatientAllergies} onChange={(e) => setNewPatientAllergies(e.target.value)} placeholder="e.g. Penicillin, Aspirin" className={inputCls} />}
                </FormField>
              </div>

              <div className="sm:col-span-2">
                <FormField label={tx('Chronic conditions')}>
                  {(p) => <input type="text" {...p} value={newPatientChronic} onChange={(e) => setNewPatientChronic(e.target.value)} placeholder="e.g. Hypertension, Asthma" className={inputCls} />}
                </FormField>
              </div>

              <div className="sm:col-span-2 flex flex-wrap justify-end gap-2 pt-2">
                <Button tone="plain" onClick={closeNewPatientModal}>{tx('Cancel')}</Button>
                <Button type="submit">{tx('Register & continue')}</Button>
              </div>
            </form>
          </div>
        </div>
      )}

      {showScannerModal && (
        <QRScannerModal
          onPatientLoaded={handlePatientScanned}
          onClose={() => setShowScannerModal(false)}
        />
      )}

      {qrPatientForModal && (
        <PatientQRCodeModal
          patient={qrPatientForModal}
          language={language}
          onClose={() => setQrPatientForModal(null)}
        />
      )}
    </Page>
  );
};
