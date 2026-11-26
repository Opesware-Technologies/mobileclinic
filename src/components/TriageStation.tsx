/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria triage and vitals screen
 * Opes Health Systems
 */

import React, { useState, useMemo, useEffect } from 'react';
import { UserPlus, QrCode, ScanLine } from 'lucide-react';
import type { AppRole, Patient, Language, TriageAcuity, VitalSigns } from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { usePatientPickerSource, searchPatientList } from '../api/patientDataSource';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useTriageQueueSource, computeNews2, type Consciousness, type News2Parameter, type News2Risk, type QueueItem } from '../api/outpatientDataSource';
import type { TriageNews2 } from '../api/outpatientApi';
import { toProblemInfo } from '../api/apiCommon';
import { useAuth } from '../context/AuthContext.tsx';
import { canSeeTab } from '../navigation/permissions';
import { PatientQRCodeModal } from './PatientQRCodeModal.tsx';
import { QRScannerModal } from './QRScannerModal.tsx';
import { isDemoSeedEnabled } from '../db/demoMode.ts';
import { useUnsavedChanges, isDraftDirty, useSubmitGuard, savingLabel, useFieldErrors, requiredMsg, vitalProblem, vitalInputAttrs, VITAL_PLAUSIBILITY, type VitalKey } from '../hooks';
import { Badge, Button, EmptyState, FormField, PageHeader, controlCls, type BadgeTone } from './ui/index.tsx';
import { Page, Panel, Segmented } from './ui/page.tsx';
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list.tsx';
import { Dialog, DialogActions } from './ui/dialog.tsx';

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
  'Could not load the patient list from the server': 'Impossible de charger la liste des patients depuis le serveur',
  'No patient can be selected until the list loads. Nothing from this device is shown instead.': 'Aucun patient ne peut être choisi tant que la liste n’est pas chargée. Les données de cet appareil ne sont pas affichées à la place.',
  'Retry': 'Réessayer',
  'Loading…': 'Chargement…',
  'Loading patient…': 'Chargement du patient…',
  'This patient is not in the patient list.': 'Ce patient ne figure pas dans la liste des patients.',
  'Re-triage': 'Re-trier',
  'Select a patient first.': 'Sélectionnez d’abord un patient.',
  'Triage was not recorded': 'Le triage n’a pas été enregistré',
  'Triage was not recorded: no signed-in user to record it. Sign in again.': 'Le triage n’a pas été enregistré : aucun utilisateur connecté pour le signer. Reconnectez-vous.',
  'Patient was not registered': 'Le patient n’a pas été enregistré',
  'Patient record loaded via QR scan': 'Dossier patient chargé par QR',
  'Age must be 0 to 120 years.': 'Âge entre 0 et 120 ans.',
  'Enter a whole number of at least 1.': 'Saisissez un nombre entier supérieur ou égal à 1.',
  'Consciousness (ACVPU)': 'Conscience (ACVPU)',
  'Alert': 'Alerte',
  'New confusion': 'Confusion récente',
  'Responds to voice': 'Répond à la voix',
  'Responds to pain': 'Répond à la douleur',
  'Unresponsive': 'Ne répond pas',
  'Oxygen': 'Oxygène',
  'Room air': 'Air ambiant',
  'Supplemental oxygen': 'Oxygène d’appoint',
  'Priority (clinic triage rules)': 'Priorité (règles de triage de l’établissement)',
  'Priority rules score': 'Score des règles de priorité',
  'NEWS2 incomplete. Missing': 'NEWS2 incomplet. Manquant',
  'Risk': 'Risque',
  'low': 'faible',
  'low_medium': 'faible à moyen (un paramètre à 3)',
  'medium': 'moyen',
  'high': 'élevé',
  'computed on this device': 'calculé sur cet appareil',
  'computed by the server': 'calculé par le serveur',
  'NEWS2 not computed by the server': 'NEWS2 non calculé par le serveur',
  'Triage saved': 'Triage enregistré',
  'Where the patient went': 'Où se trouve le patient',
  'is now waiting for the doctor (consultation queue).': 'attend maintenant le médecin (file de consultation).',
  'Priority set by the server': 'Priorité fixée par le serveur',
  'Priority': 'Priorité',
  'Emergency priority: tell the doctor on duty now, do not rely on the queue alone.': 'Priorité urgence vitale : prévenez le médecin de garde maintenant, ne vous fiez pas seulement à la file.',
  'Recorded by': 'Enregistré par',
  'Phone example: +237 6XX XX XX XX': 'Exemple : +237 6XX XX XX XX',
  'e.g. Penicillin, Aspirin': 'ex. Pénicilline, Aspirine',
  'e.g. Hypertension, Asthma': 'ex. Hypertension, Asthme',
  'Registering…': 'Enregistrement…',
  'respiratoryRate': 'Fréquence respiratoire',
  'spO2Percent': 'SpO2',
  'supplementalO2': 'Oxygène',
  'temperatureC': 'Température',
  'systolicBp': 'PA systolique',
  'heartRate': 'Fréquence cardiaque',
  'consciousness': 'Conscience',
};

/** English names of the NEWS2 parameters (the FR names are in FR above). */
const NEWS2_PARAM_EN: Record<News2Parameter, string> = {
  respiratoryRate: 'Respiratory rate', spO2Percent: 'SpO2', supplementalO2: 'Oxygen', temperatureC: 'Temperature',
  systolicBp: 'Systolic BP', heartRate: 'Heart rate', consciousness: 'Consciousness',
};
const NEWS2_RISK_EN: Record<News2Risk, string> = { low: 'Low', low_medium: 'Low-medium (a single parameter scored 3)', medium: 'Medium', high: 'High' };
const NEWS2_RISK_TONE: Record<News2Risk, BadgeTone> = { low: 'ok', low_medium: 'warn', medium: 'warn', high: 'danger' };
const CONSCIOUSNESS: Array<{ value: Consciousness; en: string }> = [
  { value: 'A', en: 'Alert' }, { value: 'C', en: 'New confusion' }, { value: 'V', en: 'Responds to voice' },
  { value: 'P', en: 'Responds to pain' }, { value: 'U', en: 'Unresponsive' },
];

/** Symptom keys of translations.ts. The STORED value is the English label (stable across screen languages). */
const SYMPTOM_KEYS = ['symptomFever', 'symptomCough', 'symptomHeadache', 'symptomBodyPain', 'symptomStomach', 'symptomSkin', 'symptomWeakness'] as const;
type SymptomKey = typeof SYMPTOM_KEYS[number];
/** Maps a stored symptom (English, or a translated label from older records) to its stable English value. */
export function canonicalSymptom(s: string): string {
  for (const k of SYMPTOM_KEYS) {
    for (const lang of Object.keys(translations) as Array<keyof typeof translations>) {
      if ((translations[lang] as Record<string, string>)[k] === s) return translations.en[k];
    }
  }
  return s;
}

/** Result of the last saved triage, shown until the next patient (server values when the server answered). */
interface TriageSaved {
  patientName: string;
  headline: string;
  acuity: TriageAcuity;
  server: boolean;
  serverNews2: TriageNews2 | null;
  localNews2: ReturnType<typeof computeNews2>;
}

const ACUITY_TONE: Record<TriageAcuity, BadgeTone> = { emergency: 'danger', urgent: 'warn', routine: 'ok' };
const inputCls = `${controlCls} h-10`;
const toggleCls = (on: boolean) =>
  `min-h-10 px-3 rounded-lg border text-sm transition-colors cursor-pointer ${on ? 'border-teal-700 bg-teal-700 text-white font-semibold' : 'border-slate-300 bg-white text-slate-700 font-medium hover:bg-slate-50'}`;

interface TriageStationProps {
  language: Language;
  onSelectPatientForConsult: (patientId: string) => void;
  onDataMutated: () => void;
  /** Roles of the signed-in user. Default: useAuth().roles (unknown roles => the clinician behaviour, as before). */
  roles?: readonly AppRole[];
  /** Preselects this patient (e.g. "Start triage" on a triage-desk row). */
  initialPatientId?: string;
}

export const TriageStation: React.FC<TriageStationProps> = ({
  language,
  onSelectPatientForConsult,
  onDataMutated,
  roles: rolesProp,
  initialPatientId,
}) => {
  const t = translations[language];
  const tx = (k: string) => (language === 'fr' ? FR[k] ?? k : k);
  let auth: ReturnType<typeof useAuth> | null = null;
  try { auth = useAuth(); } catch { auth = null; }
  const roles: readonly AppRole[] | null = rolesProp ?? auth?.roles ?? null;
  // A nurse (no clinician role) never opens the consultation and saves through the nursing route.
  const mayConsult = roles ? canSeeTab(roles, 'consult') : true;
  const nursingRoute = !!roles && roles.includes('triage_nurse') && !roles.includes('clinician');
  // The signed-in user (AuthProvider); without a provider (embedded/tests) the device session user. Never a fixed name.
  const recorderName = (auth ? auth.currentUser?.fullName : offlineDb.getCurrentUser()?.fullName) ?? '';

  // Search & Patient selection
  const [searchQuery, setSearchQuery] = useState('');
  const [queueSearchQuery, setQueueSearchQuery] = useState('');
  const patientQuery = useDebouncedValue(searchQuery);
  const queueQuery = useDebouncedValue(queueSearchQuery);
  const [selectedPatientId, setSelectedPatientId] = useState<string>(initialPatientId ?? '');
  /** A patient known only from the queue or a just-registered server patient (until the list reloads). */
  const [pinnedPatient, setPinnedPatient] = useState<Patient | null>(null);
  const [showNewPatientModal, setShowNewPatientModal] = useState(false);
  const [showScannerModal, setShowScannerModal] = useState(false);
  const [qrPatientForModal, setQrPatientForModal] = useState<Patient | null>(null);

  const handlePatientScanned = (patientId: string) => {
    if (!selectPatient(patientId)) return;
    setShowScannerModal(false);
    const p = patients.find((item) => item.id === patientId);
    if (p) {
      setFeedbackMsg(`${tx('Patient record loaded via QR scan')}: ${p.fullName} (${p.clinicNumber})`);
      setTimeout(() => setFeedbackMsg(null), 4000);
    }
  };

  // New patient registration form state
  const [newPatientName, setNewPatientName] = useState('');
  const [newPatientAge, setNewPatientAge] = useState<string>('');
  const [newPatientGender, setNewPatientGender] = useState<'male' | 'female' | 'other'>('female');
  const [newPatientPhone, setNewPatientPhone] = useState('');
  const [newPatientVillage, setNewPatientVillage] = useState('');
  const [newPatientAllergies, setNewPatientAllergies] = useState('');
  const [newPatientChronic, setNewPatientChronic] = useState('');
  const [regBusy, setRegBusy] = useState(false);
  const [regError, setRegError] = useState<string | null>(null);

  // Pre-Consult Questionnaire State
  const [reasonForVisit, setReasonForVisit] = useState('');
  const [selectedSymptoms, setSelectedSymptoms] = useState<string[]>([]);
  const [symptomNotes, setSymptomNotes] = useState('');
  const [durationValue, setDurationValue] = useState<string>('');
  const [durationUnit, setDurationUnit] = useState<'hours' | 'days' | 'weeks' | 'months'>('days');
  const [tookPriorMeds, setTookPriorMeds] = useState(false);
  const [priorMedDetails, setPriorMedDetails] = useState('');
  const [painScore, setPainScore] = useState<number>(0);

  // Vitals State
  const [systolicBp, setSystolicBp] = useState<string>('');
  const [diastolicBp, setDiastolicBp] = useState<string>('');
  const [heartRate, setHeartRate] = useState<string>('');
  const [temperatureC, setTemperatureC] = useState<string>('');
  const [spO2Percent, setSpO2Percent] = useState<string>('');
  const [respiratoryRate, setRespiratoryRate] = useState<string>('');
  const [bloodGlucoseMgDl, setBloodGlucoseMgDl] = useState<string>('');
  const [weightKg, setWeightKg] = useState<string>('');
  // NEWS2 observations: not recorded until the nurse chooses (never assumed).
  const [consciousness, setConsciousness] = useState<Consciousness | null>(null);
  const [onOxygen, setOnOxygen] = useState<boolean | null>(null);
  const [saved, setSaved] = useState<TriageSaved | null>(null);

  const [triageFilter, setTriageFilter] = useState<'all' | TriageAcuity>('all');
  const [feedbackMsg, setFeedbackMsg] = useState<string | null>(null);

  const pickerSource = usePatientPickerSource();
  // Server mode: the server list only. A failed read is shown (banner + retry), never silently replaced by the device copy.
  const patients = pickerSource.mode === 'api' ? (pickerSource.patients ?? []) : offlineDb.getPatients();
  const triageSource = useTriageQueueSource();
  const [apiWriteError, setApiWriteError] = useState<string | null>(null);
  const fr = language === 'fr';
  const vitalsRaw: Record<VitalKey, string> = { systolicBp, diastolicBp, heartRate, temperatureC, spO2Percent, respiratoryRate, bloodGlucoseMgDl, weightKg };
  const triageDirty = isDraftDirty({ reasonForVisit, selectedSymptoms, symptomNotes, priorMedDetails, tookPriorMeds, durationValue, consciousness, onOxygen, ...vitalsRaw });
  const regDirty = isDraftDirty({ newPatientName, newPatientAge, newPatientPhone, newPatientVillage, newPatientAllergies, newPatientChronic });
  const triageGuard = useUnsavedChanges(triageDirty, { language });
  const regGuard = useUnsavedChanges(showNewPatientModal && regDirty, { language });
  const submitGuard = useSubmitGuard();
  const fe = useFieldErrors();
  const regFe = useFieldErrors();
  /** Switching patient drops the triage draft: ask first. */
  function selectPatient(id: string): boolean {
    if (id !== selectedPatientId && !triageGuard.confirmDiscard()) return false;
    if (id !== selectedPatientId) { fe.clearAll(); setSaved(null); }
    setSelectedPatientId(id);
    return true;
  }
  // "Start triage" from a desk row: open that patient.
  useEffect(() => {
    if (initialPatientId) setSelectedPatientId(initialPatientId);
  }, [initialPatientId]);
  const closeNewPatientModal = () => { if (regGuard.confirmDiscard()) { regFe.clearAll(); setRegError(null); setShowNewPatientModal(false); } };
  // The unit goes in the label once (the translated label may already carry one).
  const vitalLabel = (label: string, key: VitalKey) => `${label.replace(/\s*\([^)]*\)\s*$/, '')} (${VITAL_PLAUSIBILITY[key].unit})`;
  // Flag OFF (or API read failed): the offline queue, exactly as before.
  const preconsultQueue: QueueItem[] = triageSource.queue ?? offlineDb.getPreconsultQueue();

  // Search by name, ID, clinic number, village or phone
  const filteredPatients = pickerSource.mode === 'api' ? searchPatientList(patients, patientQuery) : offlineDb.searchPatients(patientQuery);

  const selectedPatient: Patient | undefined = patients.find((p) => p.id === selectedPatientId)
    ?? (pinnedPatient && pinnedPatient.id === selectedPatientId ? pinnedPatient : undefined);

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

  const news2 = useMemo(() => computeNews2({
    respiratoryRate: previewVitals.respiratoryRate, spO2Percent: previewVitals.spO2Percent, onSupplementalO2: onOxygen,
    temperatureC: previewVitals.temperatureC, systolicBp: previewVitals.systolicBp, heartRate: previewVitals.heartRate, consciousness,
  }), [previewVitals, onOxygen, consciousness]);

  const cdsAlerts = useMemo(() => {
    if (!previewVitals.systolicBp && !previewVitals.heartRate && !previewVitals.temperatureC && !previewVitals.spO2Percent) return [];
    return offlineDb.evaluateCdsRules(previewVitals, selectedPatient?.age);
  }, [previewVitals, selectedPatient?.age]);

  const previewAcuity = automatedTriageResult.acuity;

  const resetRegistration = () => {
    setNewPatientName(''); setNewPatientAge(''); setNewPatientPhone(''); setNewPatientVillage('');
    setNewPatientAllergies(''); setNewPatientChronic(''); setRegError(null);
  };
  const splitList = (v: string) => v.split(',').map((s) => s.trim()).filter(Boolean);

  const handleRegisterPatient = async (e: React.FormEvent) => {
    e.preventDefault();
    if (regBusy) return;
    const age = newPatientAge.trim() === '' ? NaN : Number(newPatientAge);
    if (!regFe.validate({
      newPatientName: newPatientName.trim() ? null : requiredMsg(language),
      newPatientAge: newPatientAge.trim() === '' ? requiredMsg(language) : Number.isInteger(age) && age >= 0 && age <= 120 ? null : tx('Age must be 0 to 120 years.'),
      newPatientVillage: newPatientVillage.trim() ? null : requiredMsg(language),
    })) return;
    const form = {
      fullName: newPatientName.trim(),
      age,
      gender: newPatientGender,
      phone: newPatientPhone.trim(),
      village: newPatientVillage.trim(),
      knownAllergies: splitList(newPatientAllergies),
      chronicConditions: splitList(newPatientChronic),
    };

    let created: Patient;
    if (pickerSource.mode === 'api') {
      // Server mode: POST /patient-access/patients (never the offline store). A failure stays visible in the dialog.
      setRegBusy(true); setRegError(null);
      try {
        created = await pickerSource.register(form);
      } catch (err) {
        setRegError(`${tx('Patient was not registered')}: ${toProblemInfo(err).message}`);
        return;
      } finally { setRegBusy(false); }
      setPinnedPatient(created);
    } else {
      // No national health ID is invented: it stays empty until the real one is recorded.
      created = offlineDb.createPatient(form);
    }

    setSelectedPatientId(created.id);
    setSaved(null);
    setShowNewPatientModal(false);
    onDataMutated();
    resetRegistration();
  };

  const handleToggleSymptom = (symptomKey: string) => {
    if (selectedSymptoms.includes(symptomKey)) {
      setSelectedSymptoms(selectedSymptoms.filter((s) => s !== symptomKey));
    } else {
      setSelectedSymptoms([...selectedSymptoms, symptomKey]);
    }
  };

  const resetTriageForm = () => {
    setReasonForVisit(''); setSelectedSymptoms([]); setSymptomNotes(''); setDurationValue(''); setDurationUnit('days');
    setTookPriorMeds(false); setPriorMedDetails(''); setPainScore(0);
    setSystolicBp(''); setDiastolicBp(''); setHeartRate(''); setTemperatureC(''); setSpO2Percent('');
    setRespiratoryRate(''); setBloodGlucoseMgDl(''); setWeightKg(''); setConsciousness(null); setOnOxygen(null);
    setSelectedPatientId(''); setPinnedPatient(null);
  };

  const handleSubmitTriage = async (e: React.FormEvent) => {
    e.preventDefault();
    if (submitGuard.busy) return;
    const vitalErrors = Object.fromEntries((Object.keys(vitalsRaw) as VitalKey[]).map((k) => [k, vitalProblem(k, vitalsRaw[k], language)]));
    const duration = Number(durationValue);
    if (!fe.validate({
      reasonForVisit: reasonForVisit.trim() ? null : requiredMsg(language),
      durationValue: durationValue.trim() === '' ? requiredMsg(language) : Number.isInteger(duration) && duration >= 1 ? null : tx('Enter a whole number of at least 1.'),
      ...vitalErrors,
    })) return;
    if (!selectedPatientId) { setApiWriteError(tx('Select a patient first.')); return; }
    setApiWriteError(null);
    const patientName = selectedPatient?.fullName ?? selectedPatientId;
    const news2AtSave = news2;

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
      // API mode: the server computes acuity, score and NEWS2; a failure is shown, the form is kept and nothing is written offline.
      // A nurse saves through POST /nursing/preconsults (POST /preconsults is clinician only).
      try {
        const out = await submitGuard.run(selectedPatientId, () => triageSource.recordTriage({
          patientId: selectedPatientId,
          reasonForVisit: reasonForVisit.trim(),
          symptoms: selectedSymptoms,
          symptomNotes: symptomNotes.trim() || undefined,
          durationValue: duration,
          durationUnit,
          tookPriorMedication: tookPriorMeds,
          priorMedicationDetails: tookPriorMeds ? priorMedDetails.trim() : undefined,
          painScore,
          vitals,
          observations: { consciousness, onSupplementalO2: onOxygen },
        }, { route: nursingRoute ? 'nursing' : 'clinician' }));
        if (!out) return;
        setSaved({
          patientName, server: true, acuity: out.score.acuity, serverNews2: out.news2 ?? null, localNews2: news2AtSave,
          headline: `${t.triageCompleted} (${out.score.label}, score ${out.score.score})`,
        });
        onDataMutated();
        resetTriageForm();
      } catch (err) {
        setApiWriteError(`${tx('Triage was not recorded')}: ${toProblemInfo(err).message}`);
      }
      return;
    }

    if (!recorderName) { setApiWriteError(tx('Triage was not recorded: no signed-in user to record it. Sign in again.')); return; }
    const created = offlineDb.createPreconsult(
      {
        patientId: selectedPatientId,
        patientName,
        clinicNumber: selectedPatient?.clinicNumber ?? '',
        reasonForVisit: reasonForVisit.trim(),
        symptoms: selectedSymptoms,
        symptomNotes: symptomNotes.trim(),
        durationValue: duration,
        durationUnit,
        tookPriorMedication: tookPriorMeds,
        priorMedicationDetails: tookPriorMeds ? priorMedDetails.trim() : undefined,
        painScore,
      },
      vitals,
      recorderName,
    );

    setSaved({ patientName, server: false, acuity: created.triageAcuity, serverNews2: null, localNews2: news2AtSave, headline: t.triageCompleted });
    onDataMutated();
    resetTriageForm();
  };

  /** Re-triage from the queue: open the patient with the last answers (new vitals are measured again). */
  const handleRetriage = (item: QueueItem) => {
    if (!patients.some((p) => p.id === item.patientId)) {
      setPinnedPatient(item.patient ?? ({
        id: item.patientId, fullName: item.patientName, clinicNumber: item.clinicNumber, knownAllergies: [], chronicConditions: [],
      } as unknown as Patient));
    }
    if (!selectPatient(item.patientId)) return;
    setReasonForVisit(item.reasonForVisit ?? '');
    setSelectedSymptoms((item.symptoms ?? []).map(canonicalSymptom));
    setSymptomNotes(item.symptomNotes ?? '');
    setDurationValue(item.durationValue ? String(item.durationValue) : '');
    setDurationUnit(item.durationUnit ?? 'days');
    setTookPriorMeds(!!item.tookPriorMedication);
    setPriorMedDetails(item.priorMedicationDetails ?? '');
    setPainScore(Number.isFinite(item.painScore) ? item.painScore : 0);
  };

  // The stored value is the English label (stable); the button shows the screen language.
  const symptomList = SYMPTOM_KEYS.map((k: SymptomKey) => ({ key: translations.en[k], label: t[k] }));
  const unitLabel = (u: string) => (u === 'hours' ? t.durationHours : u === 'weeks' ? t.durationWeeks : u === 'months' ? t.durationMonths : t.durationDays);
  const genderLabel = (g: string | undefined) => (g === 'female' ? tx('Female') : g === 'male' ? tx('Male') : g === 'other' ? tx('Other') : '');
  const patientLine = (p: Patient) => [
    p.clinicNumber,
    typeof p.age === 'number' ? `${p.age} ${tx('yrs')}` : '',
    genderLabel(p.gender),
    p.village,
    p.phone,
  ].filter(Boolean).join(' · ');
  const news2Param = (k: News2Parameter) => (fr ? FR[k] : NEWS2_PARAM_EN[k]);
  const news2Risk = (r: News2Risk) => (fr ? FR[r] : NEWS2_RISK_EN[r]);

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
    // Demo presets only (isDemoSeedEnabled).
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
      {pickerSource.mode === 'api' && pickerSource.loadError && (
        <div role="alert" className="rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900 flex flex-wrap items-start justify-between gap-3">
          <span className="min-w-0 break-words">
            {tx('Could not load the patient list from the server')} ({pickerSource.loadError}). {tx('No patient can be selected until the list loads. Nothing from this device is shown instead.')}
          </span>
          <Button size="sm" tone="plain" onClick={pickerSource.reload}>{tx('Retry')}</Button>
        </div>
      )}
      {feedbackMsg && (
        <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800">{feedbackMsg}</div>
      )}
      {saved && (
        <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-900 space-y-1.5">
          <div className="flex flex-wrap items-start justify-between gap-3">
            <p className="font-semibold min-w-0 break-words">{saved.headline}</p>
            <button type="button" onClick={() => setSaved(null)} className="font-medium underline cursor-pointer">{tx('Dismiss')}</button>
          </div>
          <p className="break-words">
            <span className="font-medium">{tx('Where the patient went')}: </span>
            {saved.patientName} {tx('is now waiting for the doctor (consultation queue).')}{' '}
            <span>{saved.server ? tx('Priority set by the server') : tx('Priority')}: </span>
            <Badge tone={ACUITY_TONE[saved.acuity]}>{acuityLabel(saved.acuity)}</Badge>
          </p>
          {saved.acuity === 'emergency' && <p className="font-semibold text-red-800">{tx('Emergency priority: tell the doctor on duty now, do not rely on the queue alone.')}</p>}
          <p data-testid="triage-saved-news2">
            {saved.serverNews2
              ? (saved.serverNews2.status === 'computed' && typeof saved.serverNews2.score === 'number'
                ? <>NEWS2 {saved.serverNews2.score}{saved.serverNews2.riskLevel ? ` · ${tx('Risk')}: ${news2Risk(saved.serverNews2.riskLevel)}` : ''} ({tx('computed by the server')})</>
                : <>{tx('NEWS2 not computed by the server')} ({saved.serverNews2.status}{saved.serverNews2.reason ? `: ${saved.serverNews2.reason}` : ''})</>)
              : saved.localNews2.complete && saved.localNews2.risk
                ? <>NEWS2 {saved.localNews2.score} · {tx('Risk')}: {news2Risk(saved.localNews2.risk)} ({tx('computed on this device')})</>
                : <>{tx('NEWS2 incomplete. Missing')}: {saved.localNews2.missing.map(news2Param).join(', ')}</>}
          </p>
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-[minmax(0,24rem)_minmax(0,1fr)] gap-6 items-start">
        {/* Pickers: the patient list and the queue of patients already triaged. On phones they move below the open form. */}
        <div className={`min-w-0 space-y-6 ${selectedPatient ? 'order-2 lg:order-1' : ''}`}>
          <Panel title={tx('Select patient')} actions={<span className="text-xs text-slate-500 tabular-nums">{filteredPatients.length} {t.patientsFoundInDb}</span>} className={selectedPatient ? 'hidden lg:block' : undefined}>
            <SearchInput value={searchQuery} onChange={setSearchQuery} label={tx('Search patients')} placeholder={t.searchPatientsPlaceholder} className="mb-3" />
            {pickerSource.loading ? (
              <p role="status" className="py-4 text-sm text-slate-600">{tx('Loading…')}</p>
            ) : filteredPatients.length === 0 ? (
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
                        {[p.clinicNumber, `${p.age} ${tx('yrs')}`, genderLabel(p.gender), p.village].filter(Boolean).join(' · ')}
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
            {triageSource.loading ? (
              <p role="status" className="py-4 text-sm text-slate-600">{tx('Loading…')}</p>
            ) : filteredQueue.length === 0 ? (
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
                        {item.durationValue > 0 && <span>· {item.durationValue} {unitLabel(item.durationUnit).toLowerCase()}</span>}
                        <span>· {tx('Pain')} {item.painScore}/10</span>
                        {item.vitals?.temperatureC && <span>· {item.vitals.temperatureC}°C</span>}
                        {item.tookPriorMedication && <span>· {tx('Took medication before')}</span>}
                      </div>
                    </div>
                    {mayConsult ? (
                      <Button size="sm" tone="plain" className="shrink-0" onClick={() => onSelectPatientForConsult(item.patientId)}>{tx('Consult')}</Button>
                    ) : (
                      <Button size="sm" tone="plain" className="shrink-0" aria-label={`${tx('Re-triage')}: ${item.patientName}`} onClick={() => handleRetriage(item)}>{tx('Re-triage')}</Button>
                    )}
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
              <EmptyState title={!selectedPatientId
                ? tx('Select a patient to start triage.')
                : pickerSource.loading ? tx('Loading patient…') : tx('This patient is not in the patient list.')} />
            </Panel>
          ) : (
            <>
              <Panel>
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="min-w-0">
                    <h2 className="text-base font-semibold text-slate-900 break-words">{selectedPatient.fullName}</h2>
                    <p className="mt-1 text-sm text-slate-600 break-words">{patientLine(selectedPatient)}</p>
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
                      <legend className="text-sm font-medium text-slate-800 mb-1">{t.qDuration} <span className="text-red-700" aria-hidden="true">*</span></legend>
                      <div className="grid grid-cols-2 gap-3 sm:max-w-sm">
                        <div>
                          <input
                            type="number"
                            inputMode="numeric"
                            min="1"
                            step="1"
                            required
                            aria-label={t.qDuration}
                            {...fe.fieldProps('durationValue')}
                            value={durationValue}
                            onChange={(e) => { setDurationValue(e.target.value); fe.clearField('durationValue'); }}
                            className={`${inputCls} tabular-nums`}
                          />
                          <fe.ErrorFor name="durationValue" />
                        </div>
                        <select
                          aria-label={`${t.qDuration} (${t.durationHours} / ${t.durationDays} / ${t.durationWeeks} / ${t.durationMonths})`}
                          value={durationUnit}
                          onChange={(e) => setDurationUnit(e.target.value as typeof durationUnit)}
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

                    <FormField label={`${t.painScoreLabel.replace(/\s*\([^)]*\)\s*$/, '')} (0–10): ${painScore}`}>
                      {(p) => (
                        <>
                          <input
                            type="range"
                            min="0"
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
                  <div className="mt-4 grid grid-cols-1 lg:grid-cols-2 gap-4">
                    <fieldset className="min-w-0">
                      <legend className="text-sm font-medium text-slate-800 mb-2">{tx('Consciousness (ACVPU)')}</legend>
                      <div className="flex flex-wrap gap-2">
                        {CONSCIOUSNESS.map((c) => (
                          <button key={c.value} type="button" aria-pressed={consciousness === c.value}
                            onClick={() => setConsciousness(consciousness === c.value ? null : c.value)} className={toggleCls(consciousness === c.value)}>
                            {c.value} · {tx(c.en)}
                          </button>
                        ))}
                      </div>
                    </fieldset>
                    <fieldset className="min-w-0">
                      <legend className="text-sm font-medium text-slate-800 mb-2">{tx('Oxygen')}</legend>
                      <div className="flex flex-wrap gap-2">
                        <button type="button" aria-pressed={onOxygen === false} onClick={() => setOnOxygen(onOxygen === false ? null : false)} className={toggleCls(onOxygen === false)}>{tx('Room air')}</button>
                        <button type="button" aria-pressed={onOxygen === true} onClick={() => setOnOxygen(onOxygen === true ? null : true)} className={toggleCls(onOxygen === true)}>{tx('Supplemental oxygen')}</button>
                      </div>
                    </fieldset>
                  </div>
                </Panel>

                <Panel title={tx('Triage score and priority')} actions={<Badge tone={ACUITY_TONE[previewAcuity]}>{acuityLabel(previewAcuity)}</Badge>}>
                  <div className="flex flex-wrap items-start gap-x-6 gap-y-3" data-testid="news2-panel">
                    <div>
                      <div className="text-sm font-medium text-slate-600">NEWS2</div>
                      <div className="mt-1 text-3xl leading-none font-semibold tabular-nums text-slate-900" data-testid="news2-score">
                        {news2.complete ? news2.score : '–'}
                      </div>
                    </div>
                    <div className="min-w-0 flex-1 basis-60 text-sm">
                      {news2.complete && news2.risk ? (
                        <p className="flex flex-wrap items-center gap-2">
                          <span className="text-slate-600">{tx('Risk')}:</span>
                          <Badge tone={NEWS2_RISK_TONE[news2.risk]}>{news2Risk(news2.risk)}</Badge>
                          <span className="text-xs text-slate-500">({tx('computed on this device')})</span>
                        </p>
                      ) : (
                        <p className="text-slate-600">{tx('NEWS2 incomplete. Missing')}: {news2.missing.map(news2Param).join(', ')}</p>
                      )}
                    </div>
                  </div>

                  <div className="mt-4 pt-4 border-t border-slate-200/70 flex flex-wrap items-center gap-x-6 gap-y-3">
                    <div>
                      <div className="text-sm font-medium text-slate-600">{tx('Priority rules score')}</div>
                      <div className="mt-1 text-2xl leading-none font-semibold tabular-nums text-slate-900">{automatedTriageResult.score}</div>
                    </div>
                    <div className="min-w-0 flex-1 basis-60">
                      <div className="text-xs font-medium text-slate-500">{tx('Priority (clinic triage rules)')}</div>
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
        <Dialog
          title={t.newPatientIntake}
          onClose={closeNewPatientModal}
          closeLabel={tx('Close')}
          size="lg"
        >
          <form noValidate onSubmit={handleRegisterPatient} className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            {regError && (
              <div role="alert" className="sm:col-span-2 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800 break-words">{regError}</div>
            )}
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
                    inputMode="numeric"
                    value={newPatientAge}
                    onChange={(e) => { setNewPatientAge(e.target.value); regFe.clearField('newPatientAge'); }}
                    className={`${inputCls} tabular-nums`}
                  />
                  <regFe.ErrorFor name="newPatientAge" />
                </>
              )}
            </FormField>

            <FormField label={tx('Gender')} required>
              {(p) => (
                <select {...p} value={newPatientGender} onChange={(e) => setNewPatientGender(e.target.value as typeof newPatientGender)} className={inputCls}>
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
                    className={inputCls}
                  />
                  <regFe.ErrorFor name="newPatientVillage" />
                </>
              )}
            </FormField>

            <FormField label={tx('Phone number')}>
              {(p) => <input {...p} value={newPatientPhone} onChange={(e) => setNewPatientPhone(e.target.value)} type="tel" inputMode="tel" autoComplete="off" placeholder={tx('Phone example: +237 6XX XX XX XX')} className={inputCls} />}
            </FormField>

            <div className="sm:col-span-2">
              <FormField label={tx('Known drug allergies (comma separated)')}>
                {(p) => <input type="text" {...p} value={newPatientAllergies} onChange={(e) => setNewPatientAllergies(e.target.value)} placeholder={tx('e.g. Penicillin, Aspirin')} className={inputCls} />}
              </FormField>
            </div>

            <div className="sm:col-span-2">
              <FormField label={tx('Chronic conditions')}>
                {(p) => <input type="text" {...p} value={newPatientChronic} onChange={(e) => setNewPatientChronic(e.target.value)} placeholder={tx('e.g. Hypertension, Asthma')} className={inputCls} />}
              </FormField>
            </div>

            <DialogActions className="sm:col-span-2">
              <Button tone="plain" onClick={closeNewPatientModal}>{tx('Cancel')}</Button>
              <Button type="submit" busy={regBusy}>{regBusy ? tx('Registering…') : tx('Register & continue')}</Button>
            </DialogActions>
          </form>
        </Dialog>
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
