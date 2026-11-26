/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Clinical Intake Wizard (clinician / admin)
 * 5 steps: patient lookup or walk-in registration, vital signs, assessment, diagnosis and optional ward admission, commit.
 * Nothing clinical is invented: complaint, duration, examination and diagnosis are required, empty vitals stay unrecorded,
 * and the author is the signed-in user.
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo, useRef, useId } from 'react';
import { usePatientPickerSource, searchPatientList } from '../api/patientDataSource';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useTriageQueueSource, useEncounterSink, toApiVitals } from '../api/outpatientDataSource';
import { useInpatientSource } from '../api/inpatientDataSource';
import { useWardReads } from '../api/overviewReadSource';
import { toProblemInfo } from '../api/apiCommon';
import { useAuth } from '../context/AuthContext.tsx';
import { vitalProblem, vitalInputAttrs, VITAL_PLAUSIBILITY, type VitalKey } from '../hooks';
import { Button, FormField, controlCls } from './ui/index.tsx';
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
  ChevronRight,
  ChevronLeft,
  Save,
  RotateCcw,
  UserPlus,
  ShieldAlert,
  Building2,
  Sparkles,
} from 'lucide-react';

type Step = 'patient' | 'vitals' | 'assessment' | 'diagnosis' | 'summary';
type DurationUnit = 'hours' | 'days' | 'weeks' | 'months';

interface ClinicalIntakeWizardProps {
  onDataMutated?: () => void;
  /** Screen language (EN/FR; other languages show English). */
  language?: string;
}

/** French text of this screen (English is the key). */
const FR: Record<string, string> = {
  '1. Patient': '1. Patient',
  '2. Vitals': '2. Constantes',
  '3. Assessment': '3. Évaluation',
  '4. Diagnosis & admission': '4. Diagnostic et admission',
  '5. Commit': '5. Validation',
  'Clinical intake': 'Admission clinique',
  'Patient, vital signs, assessment, diagnosis and optional ward admission.': 'Patient, constantes, évaluation, diagnostic et admission en service si besoin.',
  'Search patients': 'Rechercher un patient',
  'Name, health ID, clinic number or village': 'Nom, identifiant de santé, numéro de dossier ou village',
  'Cancel registration': "Annuler l'enregistrement",
  'Register walk-in patient': 'Enregistrer un patient sans rendez-vous',
  'Walk-in patient registration': 'Enregistrement d’un patient sans rendez-vous',
  'Full name': 'Nom complet',
  'Age (years)': 'Âge (ans)',
  'Gender': 'Sexe',
  'Female': 'Féminin',
  'Male': 'Masculin',
  'Other': 'Autre',
  'Phone': 'Téléphone',
  'Quarter / village': 'Quartier / village',
  'Preferred language': 'Langue préférée',
  'Known allergies (comma separated)': 'Allergies connues (séparées par des virgules)',
  'Save and select': 'Enregistrer et sélectionner',
  'Registering…': 'Enregistrement…',
  'Language': 'Langue',
  'Health ID': 'Identifiant de santé',
  'not recorded': 'non renseigné',
  'yrs': 'ans',
  'Change patient': 'Changer de patient',
  'Select': 'Choisir',
  'No matching patient. Use “Register walk-in patient”.': 'Aucun patient correspondant. Utilisez « Enregistrer un patient sans rendez-vous ».',
  'Loading…': 'Chargement…',
  'Could not load the patient list from the server': 'Impossible de charger la liste des patients depuis le serveur',
  'Retry': 'Réessayer',
  'Systolic BP': 'PA systolique',
  'Diastolic BP': 'PA diastolique',
  'Heart rate': 'Fréquence cardiaque',
  'Temperature': 'Température',
  'SpO2': 'SpO2',
  'Respiratory rate': 'Fréquence respiratoire',
  'Blood glucose': 'Glycémie',
  'Weight': 'Poids',
  'Empty fields are saved as “not recorded”, never as 0.': 'Un champ vide est enregistré comme « non mesuré », jamais comme 0.',
  'Priority score (clinic triage rules)': 'Score de priorité (règles de triage de l’établissement)',
  'Acuity': 'Priorité',
  'routine': 'routine',
  'urgent': 'urgent',
  'emergency': 'urgence vitale',
  'Chief complaint': 'Motif principal',
  'Primary reason for clinical presentation...': 'Raison principale de la consultation…',
  'Symptom duration': 'Durée des symptômes',
  'Duration unit': 'Unité de durée',
  'hours': 'heures',
  'days': 'jours',
  'weeks': 'semaines',
  'months': 'mois',
  'Acuity (pre-set from the vitals, can be changed)': 'Priorité (proposée d’après les constantes, modifiable)',
  'Routine': 'Routine',
  'Urgent': 'Urgent',
  'Emergency': 'Urgence vitale',
  'Pain score': 'Score de douleur',
  'Physical examination notes': 'Notes d’examen clinique',
  'Structured clinical exam findings...': 'Résultats structurés de l’examen…',
  'ICD-10 quick fill': 'Remplissage rapide CIM-10',
  'Primary diagnosis (ICD-10 / clinical impression)': 'Diagnostic principal (CIM-10 / impression clinique)',
  'e.g., B50.9 Plasmodium falciparum malaria, unspecified': 'ex. B50.9 Paludisme à Plasmodium falciparum, sans précision',
  'Plan of care and orders': 'Plan de soins et prescriptions',
  'Medications, investigations or follow-up instructions...': 'Médicaments, examens ou consignes de suivi…',
  'Admit to a ward bed': 'Admettre dans un lit d’hospitalisation',
  'Available bed': 'Lit disponible',
  'available': 'disponible(s)',
  'No bed is available.': 'Aucun lit disponible.',
  'Intake saved': 'Admission clinique enregistrée',
  'New intake': 'Nouvelle admission',
  'Ready to commit': 'Prêt à valider',
  'Check the summary below, then commit.': 'Vérifiez le résumé ci-dessous, puis validez.',
  'Patient': 'Patient',
  'Recorded vitals': 'Constantes relevées',
  'none recorded': 'aucune relevée',
  'Primary diagnosis': 'Diagnostic principal',
  'Disposition and acuity': 'Orientation et priorité',
  'ward admission': 'hospitalisation',
  'outpatient': 'ambulatoire',
  'Back': 'Retour',
  'Continue': 'Continuer',
  'Commit Encounter & Triage': 'Valider la consultation et le triage',
  'Not saved. Required (no defaults are filled in)': 'Non enregistré. Obligatoire (aucune valeur par défaut n’est ajoutée)',
  'signed-in clinician': 'clinicien connecté',
  'chief complaint': 'motif principal',
  'examination notes': 'notes d’examen',
  'primary diagnosis': 'diagnostic principal',
  'symptom duration': 'durée des symptômes',
  'Correct the vital signs first.': 'Corrigez d’abord les constantes.',
  'Saved so far': 'Déjà enregistré',
  'triage': 'triage',
  'encounter': 'consultation',
  'Failed': 'Échec',
  'Retry continues from the failed step.': 'Réessayer reprend à l’étape en échec.',
  'Triage + encounter saved on the server': 'Triage et consultation enregistrés sur le serveur',
  'Triage + encounter saved on this device': 'Triage et consultation enregistrés sur cet appareil',
  'admitted to bed': 'admis au lit',
  'The selected bed is no longer available.': 'Le lit choisi n’est plus disponible.',
  'Admission was NOT recorded: the inpatient API is off for this tenant (the encounter is saved on the server).': 'L’admission n’a PAS été enregistrée : le module hospitalisation est désactivé pour cet établissement (la consultation est enregistrée sur le serveur).',
  'Walk-in registration needs the patient module on the server. Register the patient in the patient directory.': 'L’enregistrement nécessite le module patients sur le serveur. Enregistrez le patient dans le répertoire des patients.',
  'Patient was not registered': 'Le patient n’a pas été enregistré',
  'This field is required.': 'Ce champ est obligatoire.',
  'Age must be 0 to 120 years.': 'Âge entre 0 et 120 ans.',
  'Enter a whole number of at least 1.': 'Saisissez un nombre entier supérieur ou égal à 1.',
};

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

const VITAL_KEYS: VitalKey[] = ['systolicBp', 'diastolicBp', 'heartRate', 'temperatureC', 'spO2Percent', 'respiratoryRate', 'bloodGlucoseMgDl', 'weightKg'];
const VITAL_LABEL_EN: Record<VitalKey, string> = {
  systolicBp: 'Systolic BP', diastolicBp: 'Diastolic BP', heartRate: 'Heart rate', temperatureC: 'Temperature',
  spO2Percent: 'SpO2', respiratoryRate: 'Respiratory rate', bloodGlucoseMgDl: 'Blood glucose', weightKg: 'Weight',
};
const EMPTY_VITALS: Record<VitalKey, string> = {
  systolicBp: '', diastolicBp: '', heartRate: '', temperatureC: '', spO2Percent: '', respiratoryRate: '', bloodGlucoseMgDl: '', weightKg: '',
};

/** Recorded values only: an empty or non-numeric field stays absent (never 0). */
export function parseIntakeVitals(raw: Record<VitalKey, string>): VitalSigns {
  const out: VitalSigns = {};
  for (const k of VITAL_KEYS) {
    const v = raw[k].trim();
    if (v === '') continue;
    const n = Number(v);
    if (Number.isFinite(n)) (out as Record<string, number>)[k] = n;
  }
  return out;
}

const inputCls = `${controlCls} h-10`;
const areaCls = controlCls;

export const ClinicalIntakeWizard: React.FC<ClinicalIntakeWizardProps> = ({
  onDataMutated,
  language = 'en',
}) => {
  const fr = language === 'fr';
  const tx = (k: string) => (fr ? FR[k] ?? k : k);
  const uid = useId();
  const fid = (name: string) => `${uid}-${name}`;
  let auth: ReturnType<typeof useAuth> | null = null;
  try { auth = useAuth(); } catch { auth = null; }

  const [currentStep, setCurrentStep] = useState<Step>('patient');
  const [searchQuery, setSearchQuery] = useState('');
  const [selectedPatient, setSelectedPatient] = useState<Patient | null>(null);
  const [savedSuccess, setSavedSuccess] = useState<boolean>(false);
  const [committedSummaryNote, setCommittedSummaryNote] = useState<string>('');

  // Walk-in registration: every field starts empty (no pre-filled town, phone or age).
  const [isRegisteringNew, setIsRegisteringNew] = useState(false);
  const [newFullName, setNewFullName] = useState('');
  const [newAge, setNewAge] = useState('');
  const [newGender, setNewGender] = useState<'male' | 'female' | 'other'>('female');
  const [newPhone, setNewPhone] = useState('');
  const [newVillage, setNewVillage] = useState('');
  const [newAllergies, setNewAllergies] = useState('');
  const [newPreferredLanguage, setNewPreferredLanguage] = useState<'fr' | 'en' | 'pidgin' | 'fulfulde' | 'es'>(fr ? 'fr' : 'en');
  const [regErrors, setRegErrors] = useState<Record<string, string>>({});
  const [regBusy, setRegBusy] = useState(false);

  const [vitalsRaw, setVitalsRaw] = useState<Record<VitalKey, string>>(EMPTY_VITALS);
  const vitals = useMemo(() => parseIntakeVitals(vitalsRaw), [vitalsRaw]);
  const vitalErrors = useMemo(
    () => Object.fromEntries(VITAL_KEYS.map((k) => [k, vitalProblem(k, vitalsRaw[k], language)])) as Record<VitalKey, string | null>,
    [vitalsRaw, language]
  );
  const vitalsValid = VITAL_KEYS.every((k) => !vitalErrors[k]);

  const [assessment, setAssessment] = useState({
    chiefComplaint: '',
    painScore: 0,
    acuity: 'routine' as TriageAcuity,
    examinationNotes: '',
  });
  const [durationValue, setDurationValue] = useState('');
  const [durationUnit, setDurationUnit] = useState<DurationUnit>('days');

  const [diagnosis, setDiagnosis] = useState({
    primary: '',
    secondary: '',
    plan: '',
  });

  // Optional ward admission
  const [admitToIpd, setAdmitToIpd] = useState(false);
  // D228: api.outpatient_clinical ON => triage + encounter on the server; api.inpatient_acute ON => server beds + admission.
  const triageSource = useTriageQueueSource();
  const encounterSink = useEncounterSink();
  const inpatient = useInpatientSource();
  const serverWards = useWardReads();
  const apiMode = triageSource.mode === 'api';
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const wards = useMemo(() => serverWards.data?.wards ?? offlineDb.getWards(), [savedSuccess, serverWards.data]);
  const availableBeds = useMemo(
    () => (serverWards.data?.beds ?? offlineDb.getBeds()).filter((b) => b.status === 'available'),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [savedSuccess, serverWards.data]
  );
  const [formError, setFormError] = useState<string | null>(null);
  const [apiBusy, setApiBusy] = useState(false);
  /** Steps already done on the server for this patient: a retry resumes after them (never repeats a completed step). */
  const apiProgress = useRef<{ patientId: string; preconsultId?: string; encounterDone?: boolean } | null>(null);
  const [selectedBedId, setSelectedBedId] = useState<string>('');
  const bedId = selectedBedId || availableBeds[0]?.id || '';

  const pickerSource = usePatientPickerSource();
  const allPatients = useMemo(
    () => (pickerSource.mode === 'api' ? (pickerSource.patients ?? []) : offlineDb.getPatients()),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [savedSuccess, isRegisteringNew, pickerSource.mode, pickerSource.patients]
  );

  const filteredPatients = useMemo(() => {
    if (!searchQuery.trim()) return allPatients;
    return pickerSource.mode === 'api' ? searchPatientList(allPatients, searchQuery) : offlineDb.searchPatients(searchQuery);
  }, [allPatients, searchQuery, pickerSource.mode]);

  // Live priority score (the clinic's triage rules) and decision-support alerts. No age is assumed.
  const triageScore = useMemo(
    () => offlineDb.calculateAutomatedTriageScore(vitals, assessment.painScore, selectedPatient?.age),
    [vitals, assessment.painScore, selectedPatient]
  );
  const cdsAlerts = useMemo(
    () => (Object.keys(vitals).length === 0 ? [] : offlineDb.evaluateCdsRules(vitals, selectedPatient?.age)),
    [vitals, selectedPatient]
  );

  const steps: { key: Step; label: string; icon: React.ComponentType<{ className?: string }> }[] = [
    { key: 'patient', label: tx('1. Patient'), icon: User },
    { key: 'vitals', label: tx('2. Vitals'), icon: Activity },
    { key: 'assessment', label: tx('3. Assessment'), icon: Clipboard },
    { key: 'diagnosis', label: tx('4. Diagnosis & admission'), icon: FileText },
    { key: 'summary', label: tx('5. Commit'), icon: CheckCircle },
  ];

  // The signed-in user (AuthProvider); without a provider (embedded/tests) the device session user. Never a fixed name.
  const sessionUser = auth ? auth.currentUser : offlineDb.getCurrentUser();
  const staffName = sessionUser?.fullName ?? '';
  const staffRole = sessionUser?.clinicianRole || 'doctor';
  const acuityText = (a: TriageAcuity) => tx(a === 'emergency' ? 'Emergency' : a === 'urgent' ? 'Urgent' : 'Routine');

  const handleCreateWalkInPatient = async (e: React.FormEvent) => {
    e.preventDefault();
    if (regBusy) return;
    const age = newAge.trim() === '' ? NaN : Number(newAge);
    const errs: Record<string, string> = {};
    if (!newFullName.trim()) errs.name = tx('This field is required.');
    if (newAge.trim() === '') errs.age = tx('This field is required.');
    else if (!(Number.isInteger(age) && age >= 0 && age <= 120)) errs.age = tx('Age must be 0 to 120 years.');
    if (!newVillage.trim()) errs.village = tx('This field is required.');
    setRegErrors(errs);
    if (Object.keys(errs).length) return;
    const form = {
      fullName: newFullName.trim(),
      age,
      gender: newGender,
      phone: newPhone.trim(),
      village: newVillage.trim(),
      knownAllergies: newAllergies.split(',').map((s) => s.trim()).filter(Boolean),
      chronicConditions: [] as string[],
    };

    let created: Patient;
    if (pickerSource.mode === 'api') {
      setRegBusy(true); setFormError(null);
      try { created = await pickerSource.register(form); }
      catch (err) { setFormError(`${tx('Patient was not registered')}: ${toProblemInfo(err).message}`); return; }
      finally { setRegBusy(false); }
    } else if (apiMode) {
      // The encounter goes to the server but patients are on this device: a device-only patient would be unknown there.
      setFormError(tx('Walk-in registration needs the patient module on the server. Register the patient in the patient directory.'));
      return;
    } else {
      // No national health ID, region or district is invented.
      created = offlineDb.createPatient({ ...form, preferredLanguage: newPreferredLanguage });
    }

    setSelectedPatient(created);
    setIsRegisteringNew(false);
    setNewFullName(''); setNewAge(''); setNewPhone(''); setNewVillage(''); setNewAllergies('');
    onDataMutated?.();
  };

  const goTo = (step: Step) => {
    if (currentStep === 'vitals' && step !== 'vitals' && step !== 'patient' && !vitalsValid) {
      setFormError(tx('Correct the vital signs first.'));
      return;
    }
    if (currentStep === 'vitals' && step !== 'vitals') {
      // Pre-set the acuity from the vitals; the clinician can change it in step 3.
      setAssessment((prev) => ({ ...prev, acuity: triageScore.acuity }));
    }
    setFormError(null);
    setCurrentStep(step);
  };

  const handleNext = () => {
    const currentIndex = steps.findIndex((s) => s.key === currentStep);
    if (currentIndex < steps.length - 1) goTo(steps[currentIndex + 1].key);
  };

  const handleBack = () => {
    const currentIndex = steps.findIndex((s) => s.key === currentStep);
    if (currentIndex > 0) { setFormError(null); setCurrentStep(steps[currentIndex - 1].key); }
  };

  /** Missing required fields (translated), or null when the intake can be saved. */
  const missingFields = (): string[] => {
    const d = Number(durationValue);
    return [
      !staffName && tx('signed-in clinician'),
      !assessment.chiefComplaint.trim() && tx('chief complaint'),
      !(durationValue.trim() !== '' && Number.isInteger(d) && d >= 1) && tx('symptom duration'),
      !assessment.examinationNotes.trim() && tx('examination notes'),
      !diagnosis.primary.trim() && tx('primary diagnosis'),
    ].filter(Boolean) as string[];
  };

  const handleSaveApi = async () => {
    if (!selectedPatient) return;
    const duration = Number(durationValue);
    if (!apiProgress.current || apiProgress.current.patientId !== selectedPatient.id) apiProgress.current = { patientId: selectedPatient.id };
    const prog = apiProgress.current;
    setFormError(null); setApiBusy(true);
    try {
      if (!prog.preconsultId) {
        const t = await triageSource.recordTriage({
          patientId: selectedPatient.id, reasonForVisit: assessment.chiefComplaint.trim(), symptoms: [assessment.chiefComplaint.trim()],
          symptomNotes: assessment.examinationNotes, durationValue: duration, durationUnit, tookPriorMedication: false,
          painScore: assessment.painScore, vitals,
        });
        prog.preconsultId = t.preconsult.id;
      }
      if (!prog.encounterDone) {
        await encounterSink.recordEncounter({
          patientId: selectedPatient.id, preconsultId: prog.preconsultId, clinicianName: staffName,
          clinicianRole: staffRole,
          chiefComplaint: assessment.chiefComplaint.trim(), examinationNotes: assessment.examinationNotes.trim(),
          primaryDiagnosis: diagnosis.primary.trim(), secondaryDiagnosis: diagnosis.secondary || null, vitals: toApiVitals(vitals),
          labTests: [], prescriptions: [], followUpRequired: assessment.acuity !== 'routine', encounterNotes: diagnosis.plan || null,
        });
        prog.encounterDone = true;
      }
      let ipdNote = '';
      if (admitToIpd && bedId) {
        const bed = availableBeds.find((b) => b.id === bedId);
        if (!bed) throw new Error(tx('The selected bed is no longer available.'));
        if (inpatient.mode !== 'api') throw new Error(tx('Admission was NOT recorded: the inpatient API is off for this tenant (the encounter is saved on the server).'));
        await inpatient.admit({ patientId: selectedPatient.id, wardId: bed.wardId, bedId: bed.id, provisionalDiagnosis: diagnosis.primary.trim(), admittedBy: staffName });
        ipdNote = `, ${tx('admitted to bed')} ${bed.label}`;
      }
      apiProgress.current = null;
      setCommittedSummaryNote(`${tx('Triage + encounter saved on the server')}${ipdNote}.`);
      setSavedSuccess(true);
      onDataMutated?.();
    } catch (e) {
      const done = [prog.preconsultId && tx('triage'), prog.encounterDone && tx('encounter')].filter(Boolean).join(' + ');
      setFormError(`${done ? `${tx('Saved so far')}: ${done}. ` : ''}${tx('Failed')}: ${e instanceof Error && !('status' in (e as object)) ? e.message : toProblemInfo(e).message}. ${tx('Retry continues from the failed step.')}`);
    } finally { setApiBusy(false); }
  };

  const handleSave = () => {
    if (!selectedPatient) return;
    if (!vitalsValid) { setFormError(tx('Correct the vital signs first.')); return; }
    const missing = missingFields();
    if (missing.length) { setFormError(`${tx('Not saved. Required (no defaults are filled in)')}: ${missing.join(', ')}.`); return; }
    if (apiMode) { void handleSaveApi(); return; }
    setFormError(null);

    // 1. Pre-consult and triage vitals
    const preconsult = offlineDb.createPreconsult(
      {
        patientId: selectedPatient.id,
        patientName: selectedPatient.fullName,
        clinicNumber: selectedPatient.clinicNumber,
        reasonForVisit: assessment.chiefComplaint.trim(),
        symptoms: [assessment.chiefComplaint.trim()],
        symptomNotes: assessment.examinationNotes,
        durationValue: Number(durationValue),
        durationUnit,
        tookPriorMedication: false,
        painScore: assessment.painScore,
      },
      Object.keys(vitals).length ? vitals : undefined,
      staffName
    );

    // 2. Encounter
    const encounter: Omit<ClinicalEncounter, 'id'> = {
      patientId: selectedPatient.id,
      patientName: selectedPatient.fullName,
      clinicNumber: selectedPatient.clinicNumber,
      preconsultId: preconsult.id,
      clinicianName: staffName,
      clinicianRole: staffRole,
      date: new Date().toISOString().split('T')[0],
      chiefComplaint: assessment.chiefComplaint.trim(),
      examinationNotes: assessment.examinationNotes.trim(),
      primaryDiagnosis: diagnosis.primary.trim(),
      secondaryDiagnosis: diagnosis.secondary,
      vitals: vitals,
      labTests: [],
      prescriptions: [],
      followUpRequired: assessment.acuity !== 'routine',
      encounterNotes: diagnosis.plan,
    };
    offlineDb.createEncounter(encounter);

    // 3. Optional ward admission
    let ipdNote = '';
    if (admitToIpd && bedId) {
      const targetBed = availableBeds.find((b) => b.id === bedId);
      if (targetBed) {
        offlineDb.admitPatient({
          patientId: selectedPatient.id,
          patientName: selectedPatient.fullName,
          wardId: targetBed.wardId,
          bedId: targetBed.id,
          admittedAt: new Date().toISOString(),
          admittedBy: staffName,
          provisionalDiagnosis: diagnosis.primary.trim(),
        });
        ipdNote = `, ${tx('admitted to bed')} ${targetBed.label}`;
      }
    }

    setCommittedSummaryNote(`${tx('Triage + encounter saved on this device')} (${acuityText(triageScore.acuity)})${ipdNote}.`);
    setSavedSuccess(true);
    onDataMutated?.();
  };

  const handleReset = () => {
    setSavedSuccess(false);
    setCommittedSummaryNote('');
    setFormError(null);
    setCurrentStep('patient');
    setSelectedPatient(null);
    setAdmitToIpd(false);
    setSelectedBedId('');
    setVitalsRaw(EMPTY_VITALS);
    setDurationValue('');
    setDurationUnit('days');
    setAssessment({ chiefComplaint: '', painScore: 0, acuity: 'routine', examinationNotes: '' });
    setDiagnosis({ primary: '', secondary: '', plan: '' });
  };

  const regField = (name: string) => ({
    id: fid(`reg-${name}`),
    'aria-invalid': regErrors[name] ? true : undefined,
    'aria-describedby': regErrors[name] ? fid(`reg-${name}-err`) : undefined,
  });
  const RegError: React.FC<{ name: string }> = ({ name }) =>
    regErrors[name] ? <p id={fid(`reg-${name}-err`)} className="mt-1 text-xs text-red-700">{regErrors[name]}</p> : null;
  const labelCls = 'block text-sm font-medium text-slate-800 mb-1';

  const recordedVitals = VITAL_KEYS.filter((k) => vitals[k as keyof VitalSigns] !== undefined)
    .map((k) => `${tx(VITAL_LABEL_EN[k])} ${vitals[k as keyof VitalSigns]} ${VITAL_PLAUSIBILITY[k].unit}`);

  const renderStep = () => {
    switch (currentStep) {
      case 'patient':
        return (
          <div className="space-y-5">
            <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-3">
              <div className="flex-1 min-w-0">
                <label htmlFor={fid('search')} className={labelCls}>{tx('Search patients')}</label>
                <input
                  id={fid('search')}
                  type="search"
                  placeholder={tx('Name, health ID, clinic number or village')}
                  className={inputCls}
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                />
              </div>
              <Button onClick={() => { setIsRegisteringNew(!isRegisteringNew); setRegErrors({}); }} aria-expanded={isRegisteringNew}>
                <UserPlus className="w-4 h-4" aria-hidden="true" />
                <span>{isRegisteringNew ? tx('Cancel registration') : tx('Register walk-in patient')}</span>
              </Button>
            </div>

            {pickerSource.mode === 'api' && pickerSource.loadError && (
              <div role="alert" className="p-3 rounded-xl border border-amber-200 bg-amber-50 text-sm text-amber-900 flex flex-wrap items-start justify-between gap-3">
                <span className="min-w-0 break-words">{tx('Could not load the patient list from the server')} ({pickerSource.loadError}).</span>
                <Button size="sm" tone="plain" onClick={pickerSource.reload}>{tx('Retry')}</Button>
              </div>
            )}

            {isRegisteringNew && (
              <form noValidate onSubmit={handleCreateWalkInPatient} aria-label={tx('Walk-in patient registration')}
                className="p-4 rounded-xl bg-slate-50 border border-slate-200 space-y-3">
                <h2 className="text-sm font-semibold text-slate-900">{tx('Walk-in patient registration')}</h2>
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                  <div className="sm:col-span-2">
                    <label htmlFor={fid('reg-name')} className={labelCls}>{tx('Full name')} <span aria-hidden="true">*</span></label>
                    <input type="text" required {...regField('name')} value={newFullName} onChange={(e) => setNewFullName(e.target.value)} className={inputCls} />
                    <RegError name="name" />
                  </div>
                  <div className="grid grid-cols-2 gap-2">
                    <div>
                      <label htmlFor={fid('reg-age')} className={labelCls}>{tx('Age (years)')} <span aria-hidden="true">*</span></label>
                      <input type="number" inputMode="numeric" min="0" max="120" required {...regField('age')} value={newAge} onChange={(e) => setNewAge(e.target.value)} className={`${inputCls} tabular-nums`} />
                      <RegError name="age" />
                    </div>
                    <div>
                      <label htmlFor={fid('reg-gender')} className={labelCls}>{tx('Gender')}</label>
                      <select id={fid('reg-gender')} value={newGender} onChange={(e) => setNewGender(e.target.value as typeof newGender)} className={inputCls}>
                        <option value="female">{tx('Female')}</option>
                        <option value="male">{tx('Male')}</option>
                        <option value="other">{tx('Other')}</option>
                      </select>
                    </div>
                  </div>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
                  <div>
                    <label htmlFor={fid('reg-phone')} className={labelCls}>{tx('Phone')}</label>
                    <input id={fid('reg-phone')} type="tel" inputMode="tel" value={newPhone} onChange={(e) => setNewPhone(e.target.value)} className={inputCls} />
                  </div>
                  <div>
                    <label htmlFor={fid('reg-village')} className={labelCls}>{tx('Quarter / village')} <span aria-hidden="true">*</span></label>
                    <input type="text" required {...regField('village')} value={newVillage} onChange={(e) => setNewVillage(e.target.value)} className={inputCls} />
                    <RegError name="village" />
                  </div>
                  <div>
                    <label htmlFor={fid('reg-lang')} className={labelCls}>{tx('Preferred language')}</label>
                    <select id={fid('reg-lang')} value={newPreferredLanguage} onChange={(e) => setNewPreferredLanguage(e.target.value as typeof newPreferredLanguage)} className={inputCls}>
                      <option value="fr">Français</option>
                      <option value="en">English</option>
                      <option value="pidgin">Cameroon Pidgin</option>
                      <option value="fulfulde">Fulfulde</option>
                      <option value="es">Español</option>
                    </select>
                  </div>
                  <div>
                    <label htmlFor={fid('reg-allergies')} className={labelCls}>{tx('Known allergies (comma separated)')}</label>
                    <input id={fid('reg-allergies')} type="text" value={newAllergies} onChange={(e) => setNewAllergies(e.target.value)} className={inputCls} />
                  </div>
                </div>

                <div className="flex justify-end pt-1">
                  <Button type="submit" busy={regBusy}>{regBusy ? tx('Registering…') : tx('Save and select')}</Button>
                </div>
              </form>
            )}

            {selectedPatient ? (
              <div className="p-4 bg-teal-50/70 border border-teal-300 rounded-xl flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                <div className="min-w-0">
                  <div className="text-base font-semibold text-slate-900 break-words">{selectedPatient.fullName}</div>
                  <div className="text-sm text-slate-600 mt-0.5 break-words">
                    {[
                      selectedPatient.clinicNumber,
                      `${tx('Health ID')}: ${selectedPatient.nationalHealthId || tx('not recorded')}`,
                      selectedPatient.gender ? tx(selectedPatient.gender === 'female' ? 'Female' : selectedPatient.gender === 'male' ? 'Male' : 'Other') : '',
                      typeof selectedPatient.age === 'number' ? `${selectedPatient.age} ${tx('yrs')}` : '',
                      selectedPatient.village,
                      selectedPatient.preferredLanguage ? `${tx('Language')}: ${selectedPatient.preferredLanguage.toUpperCase()}` : '',
                    ].filter(Boolean).join(' · ')}
                  </div>
                </div>
                <Button tone="plain" size="sm" onClick={() => setSelectedPatient(null)}>{tx('Change patient')}</Button>
              </div>
            ) : pickerSource.loading ? (
              <p role="status" className="py-6 text-sm text-slate-600">{tx('Loading…')}</p>
            ) : (
              <ul className="space-y-2 max-h-80 overflow-y-auto pr-1">
                {filteredPatients.map((p) => (
                  <li key={p.id}>
                    <button
                      type="button"
                      onClick={() => setSelectedPatient(p)}
                      className="w-full text-left p-3 bg-white border border-slate-200 rounded-xl hover:border-teal-600 cursor-pointer transition-colors flex items-center justify-between gap-3"
                    >
                      <span className="min-w-0">
                        <span className="block text-sm font-semibold text-slate-900">{p.fullName}</span>
                        <span className="block text-xs text-slate-500 mt-0.5">{p.clinicNumber} · {p.age} {tx('yrs')} · {p.village}</span>
                      </span>
                      <ChevronRight className="h-4 w-4 text-slate-400 shrink-0" aria-hidden="true" />
                    </button>
                  </li>
                ))}
                {filteredPatients.length === 0 && (
                  <li className="text-center py-10 text-sm text-slate-600">{tx('No matching patient. Use “Register walk-in patient”.')}</li>
                )}
              </ul>
            )}
          </div>
        );

      case 'vitals':
        return (
          <div className="space-y-5">
            <p className="text-sm text-slate-600">{tx('Empty fields are saved as “not recorded”, never as 0.')}</p>
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
              {VITAL_KEYS.map((k) => (
                <FormField key={k} label={`${tx(VITAL_LABEL_EN[k])} (${VITAL_PLAUSIBILITY[k].unit})`} error={vitalErrors[k]}>
                  {(p) => (
                    <input
                      {...vitalInputAttrs(k)}
                      {...p}
                      value={vitalsRaw[k]}
                      onChange={(e) => setVitalsRaw((prev) => ({ ...prev, [k]: e.target.value }))}
                      className={`${inputCls} tabular-nums`}
                    />
                  )}
                </FormField>
              ))}
            </div>

            <div className={`p-4 rounded-xl border ${triageScore.bgClass} ${triageScore.borderClass} space-y-2`}>
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className={`text-sm font-semibold ${triageScore.colorClass}`}>
                  {tx('Priority score (clinic triage rules)')}: {triageScore.score} · {triageScore.label}
                </span>
                <span className="text-xs font-semibold px-2 py-0.5 rounded bg-white/80 text-slate-800">
                  {tx('Acuity')}: {acuityText(triageScore.acuity)}
                </span>
              </div>
              <p className="text-sm text-slate-700">{triageScore.rationale}</p>
              {cdsAlerts.length > 0 && (
                <ul className="pt-2 border-t border-current/15 space-y-1.5">
                  {cdsAlerts.map((alert) => (
                    <li key={alert.id} className="flex items-start gap-2 text-sm text-rose-800 font-medium">
                      <ShieldAlert className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
                      <span><strong>{alert.title}:</strong> {alert.recommendation}</span>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </div>
        );

      case 'assessment':
        return (
          <div className="space-y-5">
            <div>
              <label htmlFor={fid('complaint')} className={labelCls}>{tx('Chief complaint')} <span aria-hidden="true">*</span></label>
              <textarea
                id={fid('complaint')}
                rows={2}
                required
                className={areaCls}
                placeholder={tx('Primary reason for clinical presentation...')}
                value={assessment.chiefComplaint}
                onChange={(e) => setAssessment({ ...assessment, chiefComplaint: e.target.value })}
              />
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label htmlFor={fid('duration')} className={labelCls}>{tx('Symptom duration')} <span aria-hidden="true">*</span></label>
                  <input id={fid('duration')} type="number" inputMode="numeric" min="1" step="1" required value={durationValue}
                    onChange={(e) => setDurationValue(e.target.value)} className={`${inputCls} tabular-nums`} />
                </div>
                <div>
                  <label htmlFor={fid('duration-unit')} className={labelCls}>{tx('Duration unit')}</label>
                  <select id={fid('duration-unit')} value={durationUnit} onChange={(e) => setDurationUnit(e.target.value as DurationUnit)} className={inputCls}>
                    {(['hours', 'days', 'weeks', 'months'] as const).map((u) => <option key={u} value={u}>{tx(u)}</option>)}
                  </select>
                </div>
              </div>

              <div>
                <label htmlFor={fid('acuity')} className={labelCls}>{tx('Acuity (pre-set from the vitals, can be changed)')}</label>
                <select
                  id={fid('acuity')}
                  className={inputCls}
                  value={assessment.acuity}
                  onChange={(e) => setAssessment({ ...assessment, acuity: e.target.value as TriageAcuity })}
                >
                  <option value="routine">{tx('Routine')}</option>
                  <option value="urgent">{tx('Urgent')}</option>
                  <option value="emergency">{tx('Emergency')}</option>
                </select>
              </div>
            </div>

            <div>
              <label htmlFor={fid('pain')} className={labelCls}>{tx('Pain score')} (0–10): {assessment.painScore}</label>
              <input
                id={fid('pain')}
                type="range"
                min="0"
                max="10"
                className="w-full h-10 accent-teal-700"
                value={assessment.painScore}
                onChange={(e) => setAssessment({ ...assessment, painScore: Number(e.target.value) })}
              />
            </div>

            <div>
              <label htmlFor={fid('exam')} className={labelCls}>{tx('Physical examination notes')} <span aria-hidden="true">*</span></label>
              <textarea
                id={fid('exam')}
                rows={4}
                required
                className={areaCls}
                placeholder={tx('Structured clinical exam findings...')}
                value={assessment.examinationNotes}
                onChange={(e) => setAssessment({ ...assessment, examinationNotes: e.target.value })}
              />
            </div>
          </div>
        );

      case 'diagnosis':
        return (
          <div className="space-y-5">
            <div className="space-y-2">
              <span className="text-sm font-medium text-slate-700 flex items-center gap-1.5">
                <Sparkles className="w-4 h-4 text-teal-700" aria-hidden="true" />
                {tx('ICD-10 quick fill')}
              </span>
              <div className="flex flex-wrap gap-1.5">
                {ICD10_QUICK_PRESETS.map((preset) => (
                  <button
                    key={preset.code}
                    type="button"
                    onClick={() => setDiagnosis({ ...diagnosis, primary: preset.code, plan: preset.plan })}
                    className="min-h-9 px-2.5 py-1 rounded-lg border border-slate-200 bg-slate-50 hover:border-teal-600 text-xs font-medium text-slate-700 cursor-pointer"
                  >
                    {preset.code.split('—')[0].trim()} · {preset.code.split('—')[1]?.trim().slice(0, 24)}…
                  </button>
                ))}
              </div>
            </div>

            <div>
              <label htmlFor={fid('dx')} className={labelCls}>{tx('Primary diagnosis (ICD-10 / clinical impression)')} <span aria-hidden="true">*</span></label>
              <input
                id={fid('dx')}
                type="text"
                required
                className={inputCls}
                placeholder={tx('e.g., B50.9 Plasmodium falciparum malaria, unspecified')}
                value={diagnosis.primary}
                onChange={(e) => setDiagnosis({ ...diagnosis, primary: e.target.value })}
              />
            </div>

            <div>
              <label htmlFor={fid('plan')} className={labelCls}>{tx('Plan of care and orders')}</label>
              <textarea
                id={fid('plan')}
                rows={4}
                className={areaCls}
                placeholder={tx('Medications, investigations or follow-up instructions...')}
                value={diagnosis.plan}
                onChange={(e) => setDiagnosis({ ...diagnosis, plan: e.target.value })}
              />
            </div>

            <div className="p-4 rounded-xl border border-slate-200 bg-slate-50/70 space-y-3">
              <label htmlFor={fid('admit')} className="flex items-center justify-between gap-3 cursor-pointer">
                <span className="flex items-center gap-2 text-sm font-semibold text-slate-900">
                  <Building2 className="w-4 h-4 text-teal-700" aria-hidden="true" />
                  {tx('Admit to a ward bed')}
                </span>
                <input id={fid('admit')} type="checkbox" checked={admitToIpd} onChange={(e) => setAdmitToIpd(e.target.checked)} className="w-5 h-5 accent-teal-700 cursor-pointer" />
              </label>
              {admitToIpd && (availableBeds.length === 0 ? (
                <p className="text-sm text-slate-600">{tx('No bed is available.')}</p>
              ) : (
                <div>
                  <label htmlFor={fid('bed')} className={labelCls}>{tx('Available bed')} ({availableBeds.length} {tx('available')})</label>
                  <select id={fid('bed')} value={bedId} onChange={(e) => setSelectedBedId(e.target.value)} className={inputCls}>
                    {availableBeds.map((bed) => {
                      const ward = wards.find((w) => w.id === bed.wardId);
                      return <option key={bed.id} value={bed.id}>{bed.label} — {ward?.name || bed.wardId}</option>;
                    })}
                  </select>
                </div>
              ))}
            </div>
          </div>
        );

      case 'summary': {
        const bed = availableBeds.find((b) => b.id === bedId);
        return (
          <div className="space-y-6">
            {savedSuccess ? (
              <div role="status" className="p-5 bg-emerald-50 border border-emerald-200 rounded-2xl flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                <div className="flex items-start gap-3">
                  <CheckCircle className="h-6 w-6 text-emerald-700 shrink-0 mt-0.5" aria-hidden="true" />
                  <div>
                    <h3 className="text-sm font-semibold text-emerald-950">{tx('Intake saved')}</h3>
                    <p className="text-sm text-emerald-900 mt-1">{committedSummaryNote}</p>
                  </div>
                </div>
                <Button onClick={handleReset}>
                  <RotateCcw className="w-4 h-4" aria-hidden="true" />
                  <span>{tx('New intake')}</span>
                </Button>
              </div>
            ) : (
              <div className="p-4 bg-slate-50 border border-slate-200 rounded-xl flex items-start gap-3">
                <CheckCircle className="h-5 w-5 text-teal-700 mt-0.5 shrink-0" aria-hidden="true" />
                <div>
                  <h3 className="text-sm font-semibold text-slate-900">{tx('Ready to commit')}</h3>
                  <p className="text-sm text-slate-600 mt-0.5">{tx('Check the summary below, then commit.')}</p>
                </div>
              </div>
            )}

            <dl className="grid grid-cols-1 sm:grid-cols-2 gap-5 p-5 rounded-xl border border-slate-200 bg-white text-sm">
              <div>
                <dt className="text-xs font-medium text-slate-500">{tx('Patient')}</dt>
                <dd className="font-semibold text-slate-900 mt-0.5">{selectedPatient?.fullName} ({selectedPatient?.clinicNumber})</dd>
                <dd className="text-xs text-slate-600">{tx('Health ID')}: {selectedPatient?.nationalHealthId || tx('not recorded')}</dd>
              </div>
              <div>
                <dt className="text-xs font-medium text-slate-500">{tx('Recorded vitals')}</dt>
                <dd className="text-slate-700 mt-0.5">{recordedVitals.length ? recordedVitals.join(' · ') : tx('none recorded')}</dd>
                <dd className="text-xs text-slate-600">{tx('Priority score (clinic triage rules)')}: {triageScore.score}</dd>
              </div>
              <div>
                <dt className="text-xs font-medium text-slate-500">{tx('Primary diagnosis')}</dt>
                <dd className="font-semibold text-slate-900 mt-0.5">{diagnosis.primary.trim() || '—'}</dd>
              </div>
              <div>
                <dt className="text-xs font-medium text-slate-500">{tx('Disposition and acuity')}</dt>
                <dd className="font-semibold text-teal-800 mt-0.5">
                  {acuityText(assessment.acuity)} · {admitToIpd && bed ? `${tx('ward admission')} (${bed.label})` : tx('outpatient')}
                </dd>
              </div>
            </dl>
          </div>
        );
      }
    }
  };

  return (
    <div className="max-w-4xl mx-auto px-4 sm:px-6 py-6" lang={fr ? 'fr' : 'en'}>
      {formError && <div role="alert" className="mb-3 p-3 rounded-xl bg-rose-50 border border-rose-200 text-sm text-rose-900 break-words">{formError}</div>}
      <div className="bg-white rounded-2xl shadow-xs border border-slate-200 overflow-hidden">
        <div className="px-4 sm:px-6 py-5 bg-slate-50/70 border-b border-slate-200">
          <div className="flex items-center justify-between gap-4 mb-5">
            <div>
              <h1 className="text-xl font-semibold text-slate-900">{tx('Clinical intake')}</h1>
              <p className="text-slate-600 text-sm mt-0.5">{tx('Patient, vital signs, assessment, diagnosis and optional ward admission.')}</p>
            </div>
            <div className="h-10 w-10 bg-teal-700 rounded-xl flex items-center justify-center text-white shrink-0" aria-hidden="true">
              <Clipboard className="h-5 w-5" />
            </div>
          </div>

          <ol className="grid grid-cols-5 gap-1.5 sm:gap-2">
            {steps.map((step, idx) => {
              const Icon = step.icon;
              const isActive = currentStep === step.key;
              const isPast = steps.findIndex((s) => s.key === currentStep) > idx;
              return (
                <li key={step.key} className="min-w-0">
                  <button
                    type="button"
                    aria-current={isActive ? 'step' : undefined}
                    aria-label={step.label}
                    disabled={!selectedPatient && step.key !== 'patient'}
                    onClick={() => goTo(step.key)}
                    className={`w-full min-h-11 flex flex-col sm:flex-row items-center justify-center gap-1.5 py-2 px-1.5 rounded-xl border text-xs font-semibold transition-colors cursor-pointer disabled:cursor-not-allowed ${
                      isActive
                        ? 'bg-teal-700 border-teal-700 text-white'
                        : isPast
                          ? 'bg-emerald-50 border-emerald-200 text-emerald-800'
                          : 'bg-white border-slate-200 text-slate-600'
                    }`}
                  >
                    {isPast ? <CheckCircle className="h-4 w-4 shrink-0" aria-hidden="true" /> : <Icon className="h-4 w-4 shrink-0" aria-hidden="true" />}
                    <span className="hidden sm:inline truncate">{step.label}</span>
                  </button>
                </li>
              );
            })}
          </ol>
        </div>

        <div className="p-4 sm:p-6 min-h-[340px]">{renderStep()}</div>

        <div className="px-4 sm:px-6 py-4 bg-slate-50/70 border-t border-slate-200 flex flex-wrap items-center justify-between gap-3">
          <Button tone="plain" onClick={handleBack} className={currentStep === 'patient' ? 'invisible' : undefined}>
            <ChevronLeft className="h-4 w-4" aria-hidden="true" /> {tx('Back')}
          </Button>

          {currentStep === 'summary' ? (
            !savedSuccess && (
              <Button busy={apiBusy} onClick={handleSave}>
                <Save className="h-4 w-4" aria-hidden="true" /> {tx('Commit Encounter & Triage')}
              </Button>
            )
          ) : (
            <Button disabled={currentStep === 'patient' && !selectedPatient} onClick={handleNext}>
              {tx('Continue')} <ChevronRight className="h-4 w-4" aria-hidden="true" />
            </Button>
          )}
        </div>
      </div>
    </div>
  );
};
