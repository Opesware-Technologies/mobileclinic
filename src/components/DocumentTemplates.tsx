/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Official Health Document Templates Module
 * Standardized for Cameroon National Health System (MINSANTE)
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import {
  FileText,
  Printer,
  CheckCircle2,
  Calendar,
  Building2,
  Stethoscope,
  ShieldCheck,
  Search,
  Filter,
  User,
  Plus,
  Trash2,
  Download,
  AlertTriangle,
  Clock,
  Sparkles,
  Award,
  TestTube2,
  Baby,
  ArrowRightLeft,
  Flame,
  FileCheck,
  Heart,
  Clipboard,
  Package,
  Users,
  XCircle,
} from 'lucide-react';
import {
  Language,
  Patient,
  DocumentTemplateType,
  GeneratedDocument,
} from '../types/index.ts';
import { offlineDb, INITIAL_DOCUMENTS } from '../db/offlineSqlEngine.ts';
import {
  PrintableDocument,
  PrintActions,
  printStateOf,
  documentsApi,
  fetchDischargeSummary,
  DOCUMENT_TYPE_LABELS,
  type DocumentType,
  type IssuedDocument,
  type Letterhead,
} from './documents';
import { useAuth } from '../context/AuthContext.tsx';
import { usePatientPickerSource } from '../api/patientDataSource';
import { useOutpatientApi, toUiEncounter } from '../api/outpatientDataSource';
import { useModuleApi } from '../api/moduleSource';
import { createDiagnosticsApi } from '../api/diagnosticsApi';
import { createInpatientApi, type Admission as ServerAdmission } from '../api/inpatientApi';
import { useStaffDirectory } from '../api/schedulingApi';
import { toProblemInfo } from '../api/apiCommon';
import type { ClinicalEncounter } from '../types/index.ts';

/** A lab line for the printed report: server or device lab orders, normalised. */
interface LabLine { testName: string; resultValue?: string; interpretation?: string | null; status?: string }

interface DocumentTemplatesProps {
  language: Language;
  onDataMutated?: () => void;
  preselectedPatientId?: string;
}

export const DocumentTemplates: React.FC<DocumentTemplatesProps> = ({
  language,
  onDataMutated,
  preselectedPatientId,
}) => {
  // Server mode (api.patient_access ON): the server registry only, never the device copy.
  const patientSource = usePatientPickerSource();
  const patientsServerMode = patientSource.mode === 'api';
  const patients = patientsServerMode ? patientSource.patients ?? [] : offlineDb.getPatients();
  const outpatientApi = useOutpatientApi();
  const diagnosticsApi = useModuleApi('diagnostics', createDiagnosticsApi);
  const inpatientApi = useModuleApi('inpatient_acute', createInpatientApi);
  // Signer = the signed-in user. The licence number comes from the user's own staff profile (HR) or account; never a sample value.
  let auth: ReturnType<typeof useAuth> | null = null;
  try { auth = useAuth(); } catch { auth = null; }
  const staffDir = useStaffDirectory();
  const [documents, setDocuments] = useState<GeneratedDocument[]>(() =>
    offlineDb.getGeneratedDocuments()
  );

  const [activeTab, setActiveTab] = useState<'editor' | 'archive'>('editor');
  const [selectedTemplateType, setSelectedTemplateType] = useState<DocumentType>('medical_certificate');
  // Server state of the document on screen: null = not issued (DRAFT, no verification claim).
  const [issued, setIssued] = useState<IssuedDocument | null>(null);
  const [serverDocs, setServerDocs] = useState<Record<string, IssuedDocument>>({});
  const [letterhead, setLetterhead] = useState<Letterhead | null>(null);
  const [serverOn, setServerOn] = useState(false);
  const [busy, setBusy] = useState(false);
  const [admissionId, setAdmissionId] = useState('');
  React.useEffect(() => {
    let live = true;
    void documentsApi.available().then(async (on) => {
      if (!live) return;
      setServerOn(on);
      if (on) {
        try { const lh = await documentsApi.letterhead(); if (live) { setLetterhead(lh); if (lh.facilityName) setFacilityName(lh.facilityName); } } catch { /* letterhead stays unconfigured */ }
      }
    });
    return () => { live = false; };
  }, []);
  const [selectedPatientId, setSelectedPatientId] = useState<string>(
    preselectedPatientId || patients[0]?.id || ''
  );
  const [activeArchiveDocId, setActiveArchiveDocId] = useState<string>(
    documents[0]?.id || ''
  );

  const [notification, setNotification] = useState<string | null>(null);

  // Form Field States
  const [issuedDate, setIssuedDate] = useState<string>(
    () => new Date().toISOString().split('T')[0]
  );
  const clinicianName = auth?.currentUser?.fullName ?? '';
  const [minSanteId, setMinSanteId] = useState<string>(() => auth?.currentUser?.minSanteId ?? '');
  React.useEffect(() => {
    const fromProfile = staffDir.me?.licenseNumber?.trim();
    if (fromProfile) setMinSanteId((cur) => cur || fromProfile);
  }, [staffDir.me]);
  const [facilityName, setFacilityName] = useState<string>('');

  // Template 1: Medical Certificate Fields
  const [certPurpose, setCertPurpose] = useState('');
  const [certClinicalConclusion, setCertClinicalConclusion] = useState('');
  const [certFitnessStatus, setCertFitnessStatus] = useState<'fit' | 'unfit' | 'temporary_leave'>('fit');
  const [certSickLeaveDays, setCertSickLeaveDays] = useState<number>(0);
  const [certBp, setCertBp] = useState('');
  const [certHr, setCertHr] = useState<number | ''>('');
  const [certWeight, setCertWeight] = useState<number | ''>('');
  const [certVision, setCertVision] = useState('');

  // Template 2: Lab Referral Fields
  const [targetLab, setTargetLab] = useState('');
  const [labUrgency, setLabUrgency] = useState<'routine' | 'urgent' | 'stat'>('urgent');
  const [labDiagnosis, setLabDiagnosis] = useState('');
  const [labPanels, setLabPanels] = useState<string[]>([]);
  const [labNotes, setLabNotes] = useState('');

  // Template 3: Immunization Record Fields
  const [motherName, setMotherName] = useState('');
  const [fatherName, setFatherName] = useState('');
  const [birthWeightKg, setBirthWeightKg] = useState<number | ''>('');
  const [currentWeightKg, setCurrentWeightKg] = useState<number | ''>('');
  const [nextAppointment, setNextAppointment] = useState('');

  // Template 4: Counter-Referral Fields
  const [referringFacility, setReferringFacility] = useState('');
  const [receivingFacility, setReceivingFacility] = useState('');
  const [referralReason, setReferralReason] = useState('');
  const [treatmentInitiated, setTreatmentInitiated] = useState('');
  const [requestedCare, setRequestedCare] = useState('');

  // Template 5: Epidemic Notification Fields
  const [suspectedDisease, setSuspectedDisease] = useState('');
  const [epiWeek, setEpiWeek] = useState('');
  const [onsetDate, setOnsetDate] = useState('');
  const [gpsCoordinates, setGpsCoordinates] = useState('');
  const [containmentMeasures, setContainmentMeasures] = useState('');

  // Additional Universal Clinical / Civil Dossier Fields (for the remaining 13 MINSANTE templates)
  const [customDossierNote, setCustomDossierNote] = useState('');
  const [secondaryReference, setSecondaryReference] = useState('');

  const selectedPatient = useMemo(() => {
    return patients.find((p) => p.id === selectedPatientId) || patients[0];
  }, [patients, selectedPatientId]);
  const spid = selectedPatient?.id;

  // Encounters, labs and admissions: from the server for each module that is ON; the device copy only in device mode.
  const [serverEncounters, setServerEncounters] = useState<ClinicalEncounter[]>([]);
  const [serverLabs, setServerLabs] = useState<LabLine[]>([]);
  const [serverAdmissions, setServerAdmissions] = useState<ServerAdmission[]>([]);
  const [serverReadError, setServerReadError] = useState<string | null>(null);
  React.useEffect(() => {
    setServerEncounters([]); setServerLabs([]); setServerAdmissions([]); setServerReadError(null);
    if (!spid) return;
    let live = true;
    const fail = (e: unknown) => { if (live) setServerReadError(toProblemInfo(e).message); };
    if (outpatientApi) outpatientApi.listPatientEncounters({ patientId: spid, limit: 50 }).then((r) => { if (live) setServerEncounters(r.items.map(toUiEncounter)); }, fail);
    if (diagnosticsApi) diagnosticsApi.listLabOrders({ patientId: spid, limit: 50 }).then((r) => {
      if (live) setServerLabs(r.items.map((l) => ({ testName: l.testName, interpretation: l.interpretation, status: l.status })));
    }, fail);
    if (inpatientApi) inpatientApi.listAdmissions({ patientId: spid, limit: 50 }).then((r) => { if (live) setServerAdmissions(r.items); }, fail);
    return () => { live = false; };
  }, [spid, outpatientApi, diagnosticsApi, inpatientApi]);

  const patientEncounters = useMemo(
    () => (outpatientApi ? serverEncounters : patientsServerMode ? [] : offlineDb.getEncounters().filter((e) => e.patientId === spid)),
    [spid, outpatientApi, serverEncounters, patientsServerMode]
  );
  const patientLabs = useMemo<LabLine[]>(
    () => (diagnosticsApi ? serverLabs : patientsServerMode ? [] : offlineDb.getLabOrders().filter((l) => l.patientId === spid)),
    [spid, diagnosticsApi, serverLabs, patientsServerMode]
  );
  const patientImaging = useMemo(
    () => (patientsServerMode ? [] : offlineDb.getRadiologyStudies().filter((i) => i.patientId === spid)),
    [spid, patientsServerMode]
  );
  const patientAdmissions = useMemo<Array<{ id: string; wardId: string; bedId: string; provisionalDiagnosis: string; admittedAt?: string; status?: string }>>(
    () => (inpatientApi ? serverAdmissions : patientsServerMode ? [] : offlineDb.getAdmissions().filter((a) => a.patientId === spid)),
    [spid, inpatientApi, serverAdmissions, patientsServerMode]
  );
  const pharmacyStock = useMemo(() => (patientsServerMode ? [] : offlineDb.getInventory().slice(0, 5)), [patientsServerMode]);
  const facilityShifts = useMemo(() => (patientsServerMode ? [] : offlineDb.getStaffShifts().slice(0, 6)), [patientsServerMode]);

  // Synchronize patient vitals when patient selection changes
  const handleSelectPatient = (patientId: string) => {
    setSelectedPatientId(patientId);
    const p = patients.find((item) => item.id === patientId);
    if (!p) return;

    const histVitals = patientsServerMode ? [] : offlineDb.getPatientHistoricalVitals(patientId);
    if (histVitals && histVitals.length > 0) {
      const v = histVitals[histVitals.length - 1];
      if (v.systolicBp && v.diastolicBp) {
        setCertBp(`${v.systolicBp}/${v.diastolicBp} mmHg`);
      }
      if (v.heartRate) setCertHr(v.heartRate);
      if (v.weightKg) setCertWeight(v.weightKg);
    }
  };

  const handlePrint = () => {
    window.print();
  };

  const handleLoadDischargeSummary = async () => {
    if (!admissionId.trim()) return;
    setBusy(true);
    try {
      const d = await fetchDischargeSummary(admissionId.trim());
      setCustomDossierNote(
        [`Diagnosis: ${d.diagnosis}`, `Course: ${d.course}`, `Procedures: ${d.procedures}`, `Medication reconciliation: ${d.medicationReconciliation}`,
          `Condition at discharge: ${d.condition}`, `Follow-up: ${d.followUp}`, `Referrals: ${d.referrals}`, `Alerts: ${d.alerts}`,
          `Signed by ${d.signedBy} at ${d.signedAt}`].join('\n')
      );
      setNotification('Signed discharge summary loaded from the server.');
    } catch (e) {
      setNotification(`Discharge summary not available: ${(e as Error).message}`);
    } finally {
      setBusy(false);
      setTimeout(() => setNotification(null), 4000);
    }
  };

  const handleSaveDocument = async (): Promise<boolean> => {
    if (!selectedPatient) return false;
    if (!clinicianName) {
      setNotification('No signed-in clinician: the document cannot be signed.');
      setTimeout(() => setNotification(null), 4000);
      return false;
    }
    if (serverOn && !minSanteId.trim()) {
      setNotification('Enter your professional registration (licence) number before issuing a verifiable document.');
      setTimeout(() => setNotification(null), 4000);
      return false;
    }

    let title = '';
    let contentData: Record<string, any> = {};

    if (selectedTemplateType === 'medical_certificate') {
      title = "Certificat Médical d'Aptitude Physique (MINSANTE Form #CM-701)";
      contentData = {
        purpose: certPurpose,
        clinicalConclusion: certClinicalConclusion,
        fitnessStatus: certFitnessStatus,
        sickLeaveDays: certSickLeaveDays,
        bpStr: certBp,
        heartRate: certHr,
        weightKg: certWeight,
        visionAcuity: certVision,
      };
    } else if (selectedTemplateType === 'lab_referral') {
      title = "Bulletin d'Examen Biologique & Référence Laboratoire";
      contentData = {
        targetLab,
        urgency: labUrgency,
        clinicalDiagnosis: labDiagnosis,
        requestedPanels: labPanels,
        sampleNotes: labNotes,
      };
    } else if (selectedTemplateType === 'immunization_record') {
      title = 'Carnet de Vaccination PEV & Suivi Nutritionnel (MINSANTE EPI)';
      contentData = {
        motherName,
        fatherName,
        birthWeightKg,
        currentWeightKg,
        nextAppointment,
      };
    } else if (selectedTemplateType === 'counter_referral') {
      title = 'Fiche de Référé & Contre-Référence Hospitalière';
      contentData = {
        referringFacility,
        receivingFacility,
        reasonForReferral: referralReason,
        treatmentInitiated,
        requestedCare,
      };
    } else if (selectedTemplateType === 'epidemic_notification') {
      title = 'Fiche de Notification Immédiate de Maladie à Potentiel Épidémique (SIMR)';
      contentData = {
        suspectedDisease,
        epidemiologicalWeek: epiWeek,
        onsetDate,
        gpsCoordinates,
        containmentMeasures,
      };
    } else {
      const templateTitles: Record<string, string> = {
        birth_notification: 'Déclaration Officielle de Naissance (Avis Civil MINSANTE)',
        death_certificate: 'Certificat Médical de Constat de Décès (MINSANTE Form #CM-904)',
        surgical_consent: 'Formulaire de Consentement Éclairé Pré-Opératoire & Anesthésie',
        admission_form: "Fiche d'Admission Hospitalière (Service d'Hospitalisation IPD)",
        discharge_summary: "Compte Rendu d'Hospitalisation & Billet de Sortie",
        prescription_official: 'Ordonnance Médicale Officielle (Liste Nationale MINSANTE)',
        lab_results_report: 'Bulletin Officiel de Validation des Résultats Biologiques',
        radiology_report: "Compte Rendu d'Imagerie Médicale & Radiodiagnostic",
        anc_followup_detailed: 'Fiche de Suivi de Consultation Prénatale (CPN Recentrée)',
        treatment_sheet: 'Feuille de Surveillance Clinique & Administration Thérapeutique',
        consultation_form: 'Fiche de Consultation Médicale Générale & Spécialisée',
        inventory_requisition: 'Bon de Commande & Réquisition de Médicaments Essentiels (CENAME)',
        staff_schedule_official: 'Tableau Officiel de Garde & Planning Médical 24h/24',
      };
      title = (templateTitles as Record<string, string>)[selectedTemplateType] || DOCUMENT_TYPE_LABELS[selectedTemplateType];
      contentData = {
        templateType: selectedTemplateType,
        clinicalSummary: customDossierNote,
        protocolReference: secondaryReference,
        linkedEncountersCount: patientEncounters.length,
        linkedLabOrdersCount: patientLabs.length,
        linkedAdmissionsCount: patientAdmissions.length,
        vitalsSnapshot: { bp: certBp, hr: certHr, weightKg: certWeight },
      };
    }

    const newDoc: GeneratedDocument = {
      id: `doc-${Date.now()}`,
      templateType: selectedTemplateType as DocumentTemplateType,   // the offline archive type (src/types) predates the server vocabulary
      title,
      patientId: selectedPatient.id,
      patientName: selectedPatient.fullName,
      nationalHealthId: selectedPatient.nationalHealthId,
      facilityName,
      clinicianName,
      minSanteId,
      issuedDate,
      contentData,
      // The verification code is issued by the server only. Offline, the document is a DRAFT without any verification claim.
      verificationCode: '',
    };

    if (!serverOn) {
      offlineDb.saveGeneratedDocument(newDoc);
      setDocuments(offlineDb.getGeneratedDocuments());
      setActiveArchiveDocId(newDoc.id);
      setIssued(null);
      setNotification('Saved locally as a DRAFT. Connect to the server to issue a verifiable document.');
      setTimeout(() => setNotification(null), 4000);
      onDataMutated?.();
      return false;
    }
    setBusy(true);
    try {
      const doc = await documentsApi.issue({
        templateType: selectedTemplateType, title, patientId: selectedPatient.id, nationalHealthId: selectedPatient.nationalHealthId ?? null,
        facilityName: facilityName || letterhead?.facilityName || letterhead?.organisationName || auth?.currentUser?.facilityName || '', clinicianName, minSanteId: minSanteId.trim(), issuedDate, contentData,
      });
      const local: GeneratedDocument = { ...newDoc, id: doc.id, verificationCode: doc.verificationCode, patientName: doc.patientName ?? newDoc.patientName };
      offlineDb.saveGeneratedDocument(local);
      setDocuments(offlineDb.getGeneratedDocuments());
      setServerDocs((m) => ({ ...m, [doc.id]: doc }));
      setActiveArchiveDocId(doc.id);
      setIssued(doc);
      setNotification(`Document issued by the server: ${doc.verificationCode}`);
      onDataMutated?.();
      return true;
    } catch (e) {
      setNotification(`The server did not issue the document: ${(e as Error).message}`);
      return false;
    } finally {
      setBusy(false);
      setTimeout(() => setNotification(null), 4000);
    }
  };

  /** Print / PDF of the editor preview: the document is issued on the server first (once), so the print carries a real code. */
  const issueBeforePrint = async (): Promise<boolean> => {
    if (issued && issued.templateType === selectedTemplateType) return true;
    if (!serverOn) return true;   // prints as DRAFT, with no verification claim
    return handleSaveDocument();
  };

  const handleVoidArchiveDoc = async (id: string) => {
    const doc = serverDocs[id] ?? (serverOn ? await documentsApi.get(id).catch(() => null) : null);
    if (!doc) { setNotification('Only documents issued by the server can be voided.'); setTimeout(() => setNotification(null), 3000); return; }
    const reason = window.prompt('Reason for voiding this document?');
    if (!reason) return;
    try {
      const v = await documentsApi.void(id, reason, doc.version);
      setServerDocs((m) => ({ ...m, [id]: v }));
      setNotification('Document voided on the server. Its verification page now shows VOID.');
    } catch (e) {
      setNotification(`Void refused: ${(e as Error).message}`);
    }
    setTimeout(() => setNotification(null), 4000);
  };

  const handleDeleteArchiveDoc = (id: string, e: React.MouseEvent) => {
    e.stopPropagation();
    offlineDb.deleteGeneratedDocument(id);
    const updated = offlineDb.getGeneratedDocuments();
    setDocuments(updated);
    if (activeArchiveDocId === id && updated.length > 0) {
      setActiveArchiveDocId(updated[0].id);
    }
    setNotification('Document removed from local archive.');
    setTimeout(() => setNotification(null), 3000);
    onDataMutated?.();
  };

  const activeArchiveDoc = useMemo(() => {
    return documents.find((d) => d.id === activeArchiveDocId) || documents[0];
  }, [documents, activeArchiveDocId]);

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {/* Toast Notification */}
      {notification && (
        <div className="no-print fixed top-18 right-6 z-50 p-3 rounded-xl bg-teal-800 text-white shadow-sm flex items-center gap-2 border border-teal-600 text-xs font-semibold">
          <CheckCircle2 className="w-4 h-4 text-emerald-300 shrink-0" />
          <span>{notification}</span>
        </div>
      )}

      {/* Header Bar */}
      <div className="no-print border-b border-slate-200 pb-5 flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-xl bg-white border border-slate-200 text-slate-700 flex items-center justify-center font-bold">
              <FileText className="w-5 h-5" />
            </div>
            <div>
              <h1 className="text-xl sm:text-2xl font-black tracking-tight text-slate-900 font-display">
                Official Cameroon Health Document Templates
              </h1>
              <p className="text-xs text-slate-500 mt-0.5">
                Ministère de la Santé Publique (MINSANTE) Standardized Clinical Certificates & Referral Slips
              </p>
            </div>
          </div>
        </div>

        {/* Top Controls */}
        <div className="flex items-center gap-2.5">
          <div className="flex items-center border border-slate-200 rounded-lg overflow-hidden text-xs">
            <button
              type="button"
              onClick={() => setActiveTab('editor')}
              className={`px-3 py-1.5 font-semibold transition cursor-pointer ${
                activeTab === 'editor'
                  ? 'bg-teal-700 text-white'
                  : 'bg-white text-slate-700'
              }`}
            >
              Document Creator
            </button>
            <button
              type="button"
              onClick={() => setActiveTab('archive')}
              className={`px-3 py-1.5 font-semibold transition cursor-pointer flex items-center gap-1.5 ${
                activeTab === 'archive'
                  ? 'bg-teal-700 text-white'
                  : 'bg-white text-slate-700'
              }`}
            >
              <span>Saved Archive</span>
              <span className="px-1.5 py-0.2 rounded-full text-xs bg-teal-900 text-teal-200 font-mono">
                {documents.length}
              </span>
            </button>
          </div>

          {activeTab === 'editor' ? <PrintActions onBeforePrint={issueBeforePrint} disabled={busy} /> : null}
        </div>
      </div>

      {/* Main Workspace */}
      {activeTab === 'editor' ? (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
          {/* Left Form Configuration Column (no-print) */}
          <div className="no-print lg:col-span-5 space-y-5">
            {selectedTemplateType === 'discharge_summary' && serverOn ? (
              <div className="bg-white rounded-2xl border border-slate-200 p-4 space-y-2">
                <label className="block text-sm font-semibold text-slate-800" htmlFor="dt-admission">{language === 'fr' ? 'Hospitalisation (charge le compte rendu de sortie signé)' : 'Admission (loads the signed discharge summary)'}</label>
                <div className="flex gap-2">
                  <select id="dt-admission" value={admissionId} onChange={(e) => setAdmissionId(e.target.value)} className="flex-1 min-w-0 rounded-lg border border-slate-300 px-3 py-2 text-sm bg-white">
                    <option value="">{patientAdmissions.length === 0 ? (language === 'fr' ? 'Aucune hospitalisation pour ce patient' : 'No admission for this patient') : (language === 'fr' ? 'Choisir une hospitalisation' : 'Choose an admission')}</option>
                    {patientAdmissions.map((a) => (
                      <option key={a.id} value={a.id}>{(a.admittedAt ?? '').slice(0, 10)} · {a.wardId}/{a.bedId} · {a.provisionalDiagnosis}{a.status ? ` (${a.status})` : ''}</option>
                    ))}
                  </select>
                  <button type="button" disabled={busy || !admissionId.trim()} aria-busy={busy} onClick={() => void handleLoadDischargeSummary()} className="px-3 py-2 rounded-lg border border-slate-300 text-sm font-semibold disabled:opacity-60">
                    {busy ? 'Loading…' : 'Load'}
                  </button>
                </div>
              </div>
            ) : null}
            {/* Template Selector Card */}
            <div className="bg-white rounded-2xl border border-slate-200 p-5 space-y-4 shadow-xs">
              <h2 className="text-xs font-bold uppercase tracking-wider text-slate-500 flex items-center gap-1.5">
                <FileCheck className="w-4 h-4 text-teal-600" />
                <span>1. Select Official MINSANTE Template</span>
              </h2>

              <div className="space-y-2">
                {[
                  {
                    type: 'medical_certificate' as DocumentTemplateType,
                    title: "Certificat Médical d'Aptitude Physique",
                    desc: 'Employment, civil service recruitment, sports, or sick leave',
                    icon: Award,
                  },
                  {
                    type: 'birth_notification' as DocumentTemplateType,
                    title: 'Déclaration de Naissance (Avis de Naissance)',
                    desc: 'Official hospital record for civil status registration',
                    icon: Baby,
                  },
                  {
                    type: 'death_certificate' as DocumentTemplateType,
                    title: 'Certificat de Décès (Constat de Décès)',
                    desc: 'Medical certification of death and clinical cause',
                    icon: XCircle,
                  },
                  {
                    type: 'surgical_consent' as DocumentTemplateType,
                    title: 'Consentement Éclairé Pré-Opératoire',
                    desc: 'Informed consent for surgical procedures & anesthesia',
                    icon: ShieldCheck,
                  },
                  {
                    type: 'admission_form' as DocumentTemplateType,
                    title: 'Fiche d’Admission Hospitalière (IPD)',
                    desc: 'Patient admission record for ward placement',
                    icon: Building2,
                  },
                  {
                    type: 'discharge_summary' as DocumentTemplateType,
                    title: 'Compte Rendu d’Hospitalisation (Discharge)',
                    desc: 'Clinical summary and post-discharge treatment plan',
                    icon: FileCheck,
                  },
                  {
                    type: 'prescription_official' as DocumentTemplateType,
                    title: 'Ordonnance Médicale Officielle',
                    desc: 'Standardized medication prescription for pharmacy',
                    icon: Stethoscope,
                  },
                  {
                    type: 'lab_referral' as DocumentTemplateType,
                    title: 'Bulletin de Référé & Examen de Laboratoire',
                    desc: 'Biological investigations to regional reference laboratories',
                    icon: TestTube2,
                  },
                  {
                    type: 'lab_results_report' as DocumentTemplateType,
                    title: 'Rapport de Résultats de Laboratoire',
                    desc: 'Official validation of biological test findings',
                    icon: CheckCircle2,
                  },
                  {
                    type: 'radiology_report' as DocumentTemplateType,
                    title: 'Rapport d’Imagerie Médicale (Radiologie)',
                    desc: 'Interpretation of X-ray, Ultrasound, or CT findings',
                    icon: FileText,
                  },
                  {
                    type: 'anc_followup_detailed' as DocumentTemplateType,
                    title: 'Fiche de Suivi Prénatal (ANC Detailed)',
                    desc: 'Comprehensive antenatal care monitoring record',
                    icon: Heart,
                  },
                  {
                    type: 'treatment_sheet' as DocumentTemplateType,
                    title: 'Feuille de Surveillance & Traitements',
                    desc: 'Nursing administration and vitals monitoring sheet',
                    icon: Clock,
                  },
                  {
                    type: 'consultation_form' as DocumentTemplateType,
                    title: 'Fiche de Consultation Générale / Spécialisée',
                    desc: 'Clinical encounter and physical examination record',
                    icon: Clipboard,
                  },
                  {
                    type: 'immunization_record' as DocumentTemplateType,
                    title: 'Carnet de Vaccination PEV (EPI Child Card)',
                    desc: 'Expanded Programme on Immunization & growth monitoring',
                    icon: Baby,
                  },
                  {
                    type: 'counter_referral' as DocumentTemplateType,
                    title: 'Fiche de Référé & Contre-Référence',
                    desc: 'Mobile unit to District / Regional hospital referral slip',
                    icon: ArrowRightLeft,
                  },
                  {
                    type: 'epidemic_notification' as DocumentTemplateType,
                    title: 'Fiche de Notification Immédiate (SIMR / IDSR)',
                    desc: 'Mandatory surveillance for Cholera, Yellow Fever, Mpox, etc.',
                    icon: Flame,
                  },
                  {
                    type: 'inventory_requisition' as DocumentTemplateType,
                    title: 'Bon de Réquisition de Pharmacie / Stock',
                    desc: 'Internal request for medical supplies and medicines',
                    icon: Package,
                  },
                  {
                    type: 'staff_schedule_official' as DocumentTemplateType,
                    title: 'Tableau de Garde & Planning du Personnel',
                    desc: 'Official facility-wide staff shift roster',
                    icon: Users,
                  },
                  ...(['referral_letter', 'sick_leave_certificate', 'consent_form', 'invoice', 'payment_receipt', 'credit_note', 'refund_note', 'insurance_claim'] as DocumentType[]).map((t) => ({
                    type: t,
                    title: DOCUMENT_TYPE_LABELS[t],
                    desc: 'Issued on the server with a verification code and QR code',
                    icon: FileText,
                  })),
                
                ].map((tmpl) => {
                  const Icon = tmpl.icon;
                  const isSelected = selectedTemplateType === tmpl.type;
                  return (
                    <button
                      key={tmpl.type}
                      type="button"
                      onClick={() => setSelectedTemplateType(tmpl.type)}
                      className={`w-full text-left p-3 rounded-xl border transition flex items-start gap-3 cursor-pointer ${
                        isSelected
                          ? 'bg-teal-50 border-teal-500 ring-1 ring-teal-500'
                          : 'bg-white border-slate-200 hover:border-slate-300'
                      }`}
                    >
                      <div
                        className={`w-8 h-8 rounded-lg shrink-0 flex items-center justify-center ${
                          isSelected
                            ? 'bg-teal-700 text-white'
                            : 'bg-slate-100 text-slate-500'
                        }`}
                      >
                        <Icon className="w-4 h-4" />
                      </div>
                      <div className="min-w-0">
                        <strong className="text-xs font-bold text-slate-900 block truncate">
                          {tmpl.title}
                        </strong>
                        <span className="text-xs text-slate-500 block line-clamp-1">
                          {tmpl.desc}
                        </span>
                      </div>
                    </button>
                  );
                })}
              </div>
            </div>

            {/* Patient Auto-Fill Selector Card */}
            <div className="bg-white rounded-2xl border border-slate-200 p-5 space-y-4 shadow-xs">
              <h2 className="text-xs font-bold uppercase tracking-wider text-slate-500 flex items-center gap-1.5">
                <User className="w-4 h-4 text-teal-600" />
                <span>{language === 'fr' ? '2. Patient' : '2. Patient'}{patientsServerMode ? (language === 'fr' ? ' (serveur)' : ' (server)') : (language === 'fr' ? ' (cet appareil)' : ' (this device)')}</span>
              </h2>
              {patientSource.loadError && (
                <div role="alert" className="p-2 rounded-lg border border-red-200 bg-red-50 text-xs text-red-900">
                  {language === 'fr' ? 'Impossible de charger les patients depuis le serveur' : 'Could not load patients from the server'}: {patientSource.loadError}
                </div>
              )}
              {serverReadError && (
                <div role="alert" className="p-2 rounded-lg border border-amber-200 bg-amber-50 text-xs text-amber-900">
                  {language === 'fr' ? 'Une partie du dossier n’a pas pu être chargée depuis le serveur' : 'Part of the record could not be loaded from the server'}: {serverReadError}
                </div>
              )}

              <div className="space-y-2">
                <label className="block text-xs font-semibold text-slate-700">
                  Select Patient to Pre-populate Form:
                </label>
                <select
                  value={selectedPatientId}
                  onChange={(e) => handleSelectPatient(e.target.value)}
                  className="w-full text-xs px-3 py-2 rounded-lg border border-slate-200 bg-white text-slate-900 font-medium focus:ring-1 focus:ring-teal-500"
                >
                  {patients.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.fullName} ({p.clinicNumber}) · {p.nationalHealthId || 'No INS'} · {p.village}
                    </option>
                  ))}
                </select>

                {selectedPatient && (
                  <div className="p-3 bg-slate-50 rounded-xl border border-slate-200 text-xs space-y-1">
                    <div className="flex justify-between">
                      <span className="text-slate-500">National Health ID (INS):</span>
                      <span className="font-mono font-bold text-teal-700">
                        {selectedPatient.nationalHealthId || '—'}
                      </span>
                    </div>
                    <div className="flex justify-between">
                      <span className="text-slate-500">Demographics:</span>
                      <span className="text-slate-800">
                        {selectedPatient.age} yrs · {selectedPatient.gender.toUpperCase()}
                      </span>
                    </div>
                    <div className="flex justify-between">
                      <span className="text-slate-500">Health District & Region:</span>
                      <span className="text-slate-800">
                        {selectedPatient.healthDistrict || 'District'}, {selectedPatient.region || 'Littoral'}
                      </span>
                    </div>
                  </div>
                )}
              </div>
            </div>

            {/* Template-Specific Custom Fields Card */}
            <div className="bg-white rounded-2xl border border-slate-200 p-5 space-y-4 shadow-xs">
              <h2 className="text-xs font-bold uppercase tracking-wider text-slate-500 flex items-center gap-1.5">
                <Stethoscope className="w-4 h-4 text-teal-600" />
                <span>3. Template Fields & Clinical Details</span>
              </h2>

              <div className="space-y-3 text-xs">
                {/* Common Issuance Details */}
                <div className="grid grid-cols-2 gap-2">
                  <div>
                    <label className="block text-xs font-semibold text-slate-600 mb-1">
                      Date of Issue
                    </label>
                    <input
                      type="date"
                      value={issuedDate}
                      onChange={(e) => setIssuedDate(e.target.value)}
                      className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900"
                    />
                  </div>
                  <div>
                    <label htmlFor="dt-licence" className="block text-xs font-semibold text-slate-600 mb-1">
                      {language === 'fr' ? 'N° d’inscription professionnelle (licence)' : 'Professional registration (licence) no.'}{serverOn ? ' *' : ''}
                    </label>
                    <input
                      id="dt-licence"
                      type="text"
                      value={minSanteId}
                      required={serverOn}
                      onChange={(e) => setMinSanteId(e.target.value)}
                      className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900 font-mono"
                    />
                    <p className="text-xs text-slate-500 mt-1">
                      {language === 'fr' ? 'Signataire' : 'Signer'}: {clinicianName || (language === 'fr' ? 'aucun utilisateur connecté' : 'no signed-in user')}
                    </p>
                  </div>
                </div>

                {/* Specifics based on template type */}
                {selectedTemplateType === 'medical_certificate' && (
                  <>
                    <div>
                      <label className="block text-xs font-semibold text-slate-600 mb-1">
                        Purpose of Certificate
                      </label>
                      <input
                        type="text"
                        value={certPurpose}
                        onChange={(e) => setCertPurpose(e.target.value)}
                        className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900"
                      />
                    </div>

                    <div className="grid grid-cols-3 gap-2">
                      <div>
                        <label className="block text-xs font-semibold text-slate-600 mb-1">
                          Blood Pressure
                        </label>
                        <input
                          type="text"
                          value={certBp}
                          onChange={(e) => setCertBp(e.target.value)}
                          className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900 font-mono"
                        />
                      </div>
                      <div>
                        <label className="block text-xs font-semibold text-slate-600 mb-1">
                          Heart Rate (bpm)
                        </label>
                        <input
                          type="number"
                          value={certHr}
                          onChange={(e) => setCertHr(e.target.value === '' ? '' : Number(e.target.value))}
                          className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900 font-mono"
                        />
                      </div>
                      <div>
                        <label className="block text-xs font-semibold text-slate-600 mb-1">
                          Weight (kg)
                        </label>
                        <input
                          type="number"
                          value={certWeight}
                          onChange={(e) => setCertWeight(e.target.value === '' ? '' : Number(e.target.value))}
                          className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900 font-mono"
                        />
                      </div>
                    </div>

                    <div>
                      <label className="block text-xs font-semibold text-slate-600 mb-1">
                        Physical & Mental Fitness Conclusion
                      </label>
                      <textarea
                        rows={2}
                        value={certClinicalConclusion}
                        onChange={(e) => setCertClinicalConclusion(e.target.value)}
                        className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900"
                      />
                    </div>

                    <div>
                      <label className="block text-xs font-semibold text-slate-600 mb-1">
                        Fitness Determination
                      </label>
                      <div className="grid grid-cols-3 gap-2">
                        <button
                          type="button"
                          onClick={() => setCertFitnessStatus('fit')}
                          className={`py-1 rounded font-semibold text-xs border ${
                            certFitnessStatus === 'fit'
                              ? 'bg-emerald-600 text-white border-emerald-600'
                              : 'bg-slate-50 text-slate-700 border-slate-200'
                          }`}
                        >
                          APTE (Fit)
                        </button>
                        <button
                          type="button"
                          onClick={() => setCertFitnessStatus('unfit')}
                          className={`py-1 rounded font-semibold text-xs border ${
                            certFitnessStatus === 'unfit'
                              ? 'bg-rose-600 text-white border-rose-600'
                              : 'bg-slate-50 text-slate-700 border-slate-200'
                          }`}
                        >
                          INAPTE (Unfit)
                        </button>
                        <button
                          type="button"
                          onClick={() => setCertFitnessStatus('temporary_leave')}
                          className={`py-1 rounded font-semibold text-xs border ${
                            certFitnessStatus === 'temporary_leave'
                              ? 'bg-amber-600 text-white border-amber-600'
                              : 'bg-slate-50 text-slate-700 border-slate-200'
                          }`}
                        >
                          Repos Médical
                        </button>
                      </div>
                    </div>
                  </>
                )}

                {selectedTemplateType === 'lab_referral' && (
                  <>
                    <div>
                      <label className="block text-xs font-semibold text-slate-600 mb-1">
                        Target Reference Laboratory
                      </label>
                      <input
                        type="text"
                        value={targetLab}
                        onChange={(e) => setTargetLab(e.target.value)}
                        className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900"
                      />
                    </div>
                    <div>
                      <label className="block text-xs font-semibold text-slate-600 mb-1">
                        Presumptive Clinical Diagnosis
                      </label>
                      <input
                        type="text"
                        value={labDiagnosis}
                        onChange={(e) => setLabDiagnosis(e.target.value)}
                        className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900"
                      />
                    </div>
                  </>
                )}

                {selectedTemplateType === 'immunization_record' && (
                  <div className="grid grid-cols-2 gap-2">
                    <div>
                      <label className="block text-xs font-semibold text-slate-600 mb-1">
                        Mother’s Name
                      </label>
                      <input
                        type="text"
                        value={motherName}
                        onChange={(e) => setMotherName(e.target.value)}
                        className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900"
                      />
                    </div>
                    <div>
                      <label className="block text-xs font-semibold text-slate-600 mb-1">
                        Father’s Name
                      </label>
                      <input
                        type="text"
                        value={fatherName}
                        onChange={(e) => setFatherName(e.target.value)}
                        className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900"
                      />
                    </div>
                  </div>
                )}

                {selectedTemplateType === 'counter_referral' && (
                  <>
                    <div>
                      <label className="block text-xs font-semibold text-slate-600 mb-1">
                        Receiving Hospital (Service de Spécialité)
                      </label>
                      <input
                        type="text"
                        value={receivingFacility}
                        onChange={(e) => setReceivingFacility(e.target.value)}
                        className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900"
                      />
                    </div>
                    <div>
                      <label className="block text-xs font-semibold text-slate-600 mb-1">
                        Clinical Reason for Immediate Referral
                      </label>
                      <input
                        type="text"
                        value={referralReason}
                        onChange={(e) => setReferralReason(e.target.value)}
                        className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900"
                      />
                    </div>
                  </>
                )}

                {selectedTemplateType === 'epidemic_notification' && (
                  <>
                    <div>
                      <label className="block text-xs font-semibold text-slate-600 mb-1">
                        Suspected Epidemic Condition (SIMR / DLMEP)
                      </label>
                      <input
                        type="text"
                        value={suspectedDisease}
                        onChange={(e) => setSuspectedDisease(e.target.value)}
                        className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900 font-bold"
                      />
                    </div>
                    <div>
                      <label className="block text-xs font-semibold text-slate-600 mb-1">
                        Epidemiological Week
                      </label>
                      <input
                        type="text"
                        value={epiWeek}
                        onChange={(e) => setEpiWeek(e.target.value)}
                        className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900 font-mono"
                      />
                    </div>
                  </>
                )}

                {![
                  'medical_certificate',
                  'lab_referral',
                  'immunization_record',
                  'counter_referral',
                  'epidemic_notification',
                ].includes(selectedTemplateType) && (
                  <>
                    <div>
                      <label className="block text-xs font-semibold text-slate-600 mb-1">
                        Reference Protocol / Administrative Directive
                      </label>
                      <input
                        type="text"
                        value={secondaryReference}
                        onChange={(e) => setSecondaryReference(e.target.value)}
                        className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900"
                      />
                    </div>
                    <div>
                      <label className="block text-xs font-semibold text-slate-600 mb-1">
                        Clinical Observations & Official Certification Notes
                      </label>
                      <textarea
                        rows={3}
                        value={customDossierNote}
                        onChange={(e) => setCustomDossierNote(e.target.value)}
                        className="w-full text-xs px-2.5 py-1.5 rounded-lg border border-slate-200 bg-white text-slate-900"
                      />
                    </div>
                  </>
                )}

                <div className="pt-2">
                  <button
                    type="button"
                    onClick={() => void handleSaveDocument()}
                    className="w-full py-2.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-white font-bold text-xs flex items-center justify-center gap-2 shadow-xs transition cursor-pointer"
                  >
                    <FileCheck className="w-4 h-4" />
                    <span>{serverOn ? 'Issue on server (verification code + QR)' : 'Save local draft (not verifiable offline)'}</span>
                  </button>
                </div>
              </div>
            </div>
          </div>

          {/* Right Live Document Preview Column (Printable Target) */}
          <div className="lg:col-span-7 bg-white rounded-2xl border border-slate-200 p-6 sm:p-8 shadow-sm">
            {/* Print Header Ribbon */}
            <div className="flex items-center justify-between pb-3 border-b border-slate-100 text-xs">
              <span className="font-bold text-slate-500 uppercase tracking-wider text-xs">
                Live Standardized Document Sheet (Cameroon MINSANTE Specification)
              </span>
              <PrintActions onBeforePrint={issueBeforePrint} disabled={busy} />
            </div>

            {/* Branded, server-verifiable document frame (letterhead, watermark, overlays, QR footer) */}
            <div className="mt-4">
            <PrintableDocument
              letterhead={letterhead}
              title=""
              state={printStateOf(issued && issued.templateType === selectedTemplateType ? issued : null, false)}
              verificationCode={issued && issued.templateType === selectedTemplateType ? issued.verificationCode : null}
              documentNumber={issued && issued.templateType === selectedTemplateType ? issued.id : null}
            >
            <div className="space-y-6 font-serif">
              {/* Document Title Banner */}
              <div className="text-center space-y-1 font-sans">
                <h2 className="text-lg sm:text-xl font-black uppercase tracking-tight text-slate-950 border-b border-t border-slate-900 py-1 inline-block px-4">
                  {selectedTemplateType === 'medical_certificate' && "CERTIFICAT MÉDICAL D'APTITUDE PHYSIQUE"}
                  {selectedTemplateType === 'birth_notification' && 'DÉCLARATION OFFICIELLE DE NAISSANCE (ÉTAT CIVIL)'}
                  {selectedTemplateType === 'death_certificate' && 'CERTIFICAT MÉDICAL DE CONSTAT DE DÉCÈS'}
                  {selectedTemplateType === 'surgical_consent' && 'CONSENTEMENT ÉCLAIRÉ PRÉ-OPÉRATOIRE & ANESTHÉSIE'}
                  {selectedTemplateType === 'admission_form' && "FICHE D'ADMISSION HOSPITALIÈRE (IPD)"}
                  {selectedTemplateType === 'discharge_summary' && "COMPTE RENDU D'HOSPITALISATION (BILLET DE SORTIE)"}
                  {selectedTemplateType === 'prescription_official' && 'ORDONNANCE MÉDICALE OFFICIELLE'}
                  {selectedTemplateType === 'lab_referral' && 'BULLETIN DE RÉFÉRÉ ET DE LABORATOIRE'}
                  {selectedTemplateType === 'lab_results_report' && 'RAPPORT OFFICIEL DE RÉSULTATS BIOLOGIQUES'}
                  {selectedTemplateType === 'radiology_report' && "COMPTE RENDU D'IMAGERIE MÉDICALE (RADIOLOGIE)"}
                  {selectedTemplateType === 'anc_followup_detailed' && 'FICHE DE SUIVI PRÉNATAL (CPN RECENTRÉE)'}
                  {selectedTemplateType === 'treatment_sheet' && 'FEUILLE DE SURVEILLANCE & TRAITEMENTS INFIRMIERS'}
                  {selectedTemplateType === 'consultation_form' && 'FICHE DE CONSULTATION CLINIQUE GÉNÉRALE'}
                  {selectedTemplateType === 'immunization_record' && 'CARNET DE VACCINATION PEV & NUTRITION'}
                  {selectedTemplateType === 'counter_referral' && 'FICHE DE RÉFÉRÉ & CONTRE-RÉFÉRENCE'}
                  {selectedTemplateType === 'epidemic_notification' && 'NOTIFICATION DE MALADIE À POTENTIEL ÉPIDÉMIQUE'}
                  {selectedTemplateType === 'inventory_requisition' && 'BON DE RÉQUISITION DE MÉDICAMENTS ESSENTIELS'}
                  {selectedTemplateType === 'staff_schedule_official' && 'TABLEAU OFFICIEL DE GARDE & PLANNING DU PERSONNEL'}
                </h2>
                <div className="text-xs font-mono text-slate-600">
                  N° D’ENREGISTREMENT: <strong>CM-DOC-2026-{selectedPatient?.clinicNumber || '0000'}</strong>
                </div>
              </div>

              {/* Patient Identification Block */}
              <div className="border border-slate-900 p-3.5 rounded-lg font-sans text-xs space-y-1.5 bg-slate-50/50">
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                  <div>
                    <span className="text-slate-600 text-xs block">Nom et Prénom(s) du Patient / Full Name:</span>
                    <strong className="text-sm uppercase text-slate-950 font-bold">
                      {selectedPatient?.fullName || 'N/A'}
                    </strong>
                  </div>
                  <div>
                    <span className="text-slate-600 text-xs block">Identifiant National de Santé (INS):</span>
                    <strong className="text-sm font-mono text-teal-800 font-bold">
                      {selectedPatient?.nationalHealthId || 'CM-INS-PENDING'}
                    </strong>
                  </div>
                </div>

                <div className="grid grid-cols-3 gap-2 pt-1 border-t border-slate-200 text-xs">
                  <div>
                    <span className="text-slate-500">Âge / Sexe: </span>
                    <strong className="text-slate-900">
                      {selectedPatient?.age} ans / {selectedPatient?.gender.toUpperCase()}
                    </strong>
                  </div>
                  <div>
                    <span className="text-slate-500">Téléphone: </span>
                    <strong className="text-slate-900 font-mono">
                      {selectedPatient?.phone || 'N/A'}
                    </strong>
                  </div>
                  <div>
                    <span className="text-slate-500">Localité / Village: </span>
                    <strong className="text-slate-900">
                      {selectedPatient?.village || 'N/A'}
                    </strong>
                  </div>
                </div>
              </div>

              {/* Template Body */}
              <div className="font-serif text-xs leading-relaxed space-y-4 text-slate-900">
                {selectedTemplateType === 'medical_certificate' && (
                  <>
                    <p>
                      Je soussigné, <strong>{clinicianName}</strong>, Médecin titulaire inscrit à l’Ordre National des Médecins du Cameroun sous le matricule <strong>{minSanteId}</strong>, certifie avoir examiné ce jour le(la) nommé(e) <strong>{selectedPatient?.fullName}</strong>.
                    </p>

                    <div className="p-3 bg-slate-50 border border-slate-200 rounded text-xs space-y-1 font-sans">
                      <strong className="text-xs uppercase tracking-wider text-slate-700 block">
                        Constatations Cliniques d’Examen:
                      </strong>
                      <div className="grid grid-cols-2 sm:grid-cols-4 gap-2 text-xs">
                        <div>Tension Artérielle: <strong>{certBp}</strong></div>
                        <div>Fréquence Cardiaque: <strong>{certHr} bpm</strong></div>
                        <div>Poids Corporel: <strong>{certWeight} kg</strong></div>
                        <div>Acuité Visuelle: <strong>{certVision}</strong></div>
                      </div>
                    </div>

                    <p>
                      <strong>Conclusion Médicale: </strong>
                      {certClinicalConclusion}
                    </p>

                    <div className="my-2 p-2.5 text-center font-sans font-bold border-2 border-slate-900 uppercase tracking-wider text-sm">
                      DÉCISION: {certFitnessStatus === 'fit' ? 'APTE AU SERVICE' : certFitnessStatus === 'unfit' ? 'INAPTE TEMPORAIRE' : `REPOS MÉDICAL DE ${certSickLeaveDays} JOURS`}
                    </div>

                    <p className="text-xs italic">
                      En foi de quoi, ce certificat médical lui est délivré pour servir et valoir ce que de droit dans le cadre de: <em>{certPurpose}</em>.
                    </p>
                  </>
                )}

                {selectedTemplateType === 'lab_referral' && (
                  <>
                    <p>
                      Au Responsable du Laboratoire d’Analyses Médicales de: <strong>{targetLab}</strong>.
                    </p>
                    <p>
                      Prière de réaliser en urgence les investigations biologiques suivantes pour le patient ci-dessus identifié, suivi par {letterhead?.facilityName || facilityName || 'notre établissement'}.
                    </p>
                    <div className="p-3 bg-slate-50 border border-slate-300 rounded font-sans text-xs space-y-2">
                      <strong className="block text-xs uppercase text-slate-800">
                        Examens Biologiques Demandés:
                      </strong>
                      <ul className="list-disc list-inside space-y-1 font-medium">
                        {labPanels.map((panel, idx) => (
                          <li key={idx}>[ ] {panel}</li>
                        ))}
                      </ul>
                    </div>
                    <p>
                      <strong>Hypothèse Diagnostique: </strong> {labDiagnosis}
                    </p>
                    <p className="text-xs text-slate-600">
                      <strong>Remarques de Prélèvement: </strong> {labNotes}
                    </p>
                  </>
                )}

                {selectedTemplateType === 'immunization_record' && (
                  <>
                    <p>
                      Filiation: Enfant de <strong>{fatherName}</strong> et de <strong>{motherName}</strong>.
                      Poids de naissance: <strong>{birthWeightKg} kg</strong>. Poids actuel: <strong>{currentWeightKg} kg</strong>.
                    </p>
                    <div className="border border-slate-900 rounded overflow-hidden font-sans text-xs">
                      <table className="w-full text-left border-collapse">
                        <thead className="bg-slate-100 border-b border-slate-900 font-bold">
                          <tr>
                            <th className="p-1.5 border-r border-slate-900">Vaccin (PEV)</th>
                            <th className="p-1.5 border-r border-slate-900">Âge Théorique</th>
                            <th className="p-1.5 border-r border-slate-900">Date Réalisée</th>
                            <th className="p-1.5">Lot & Visa</th>
                          </tr>
                        </thead>
                        <tbody className="divide-y divide-slate-200">
                          <tr>
                            <td className="p-1.5 border-r border-slate-900 font-semibold">BCG + VPO-0</td>
                            <td className="p-1.5 border-r border-slate-900">Naissance</td>
                            <td className="p-1.5 border-r border-slate-900 font-mono">Conforme</td>
                            <td className="p-1.5">BCG-2024 / Validé</td>
                          </tr>
                          <tr>
                            <td className="p-1.5 border-r border-slate-900 font-semibold">Penta 1 + VPO 1 + PCV 1</td>
                            <td className="p-1.5 border-r border-slate-900">6 Semaines</td>
                            <td className="p-1.5 border-r border-slate-900 font-mono">Conforme</td>
                            <td className="p-1.5">PNT-991 / Validé</td>
                          </tr>
                          <tr>
                            <td className="p-1.5 border-r border-slate-900 font-semibold">Penta 2 + VPO 2 + PCV 2</td>
                            <td className="p-1.5 border-r border-slate-900">10 Semaines</td>
                            <td className="p-1.5 border-r border-slate-900 font-mono">Conforme</td>
                            <td className="p-1.5">PNT-992 / Validé</td>
                          </tr>
                          <tr>
                            <td className="p-1.5 border-r border-slate-900 font-semibold">Penta 3 + VPO 3 + VPI</td>
                            <td className="p-1.5 border-r border-slate-900">14 Semaines</td>
                            <td className="p-1.5 border-r border-slate-900 font-mono">Conforme</td>
                            <td className="p-1.5">VPI-331 / Validé</td>
                          </tr>
                          <tr>
                            <td className="p-1.5 border-r border-slate-900 font-semibold">Rougeole-Rubéole + VAA</td>
                            <td className="p-1.5 border-r border-slate-900">9 Mois</td>
                            <td className="p-1.5 border-r border-slate-900 font-mono">À jour</td>
                            <td className="p-1.5">RR-004 / Validé</td>
                          </tr>
                        </tbody>
                      </table>
                    </div>
                    <p className="text-xs font-sans">
                      <strong>Prochain Rendez-vous: </strong> {nextAppointment}
                    </p>
                  </>
                )}

                {selectedTemplateType === 'counter_referral' && (
                  <>
                    <p>
                      Établissement Référent: <strong>{referringFacility}</strong>.
                      Établissement d’Accueil: <strong>{receivingFacility}</strong>.
                    </p>
                    <p>
                      <strong>Motif de Référence: </strong> {referralReason}
                    </p>
                    <div className="p-2.5 bg-slate-50 border border-slate-300 rounded text-xs space-y-1">
                      <strong>Soins et Traitements Initiés sur le Terrain: </strong>
                      <p>{treatmentInitiated}</p>
                    </div>
                    <p>
                      <strong>Examens Complémentaires et Prise en Charge Demandés: </strong>
                      {requestedCare}
                    </p>
                  </>
                )}

                {selectedTemplateType === 'epidemic_notification' && (
                  <>
                    <div className="p-3 bg-rose-50 border-2 border-rose-600 rounded font-sans text-xs space-y-1">
                      <strong className="text-rose-900 uppercase">
                        NOTIFICATION OBLIGATOIRE MINSANTE / DIRECTION DE LA LUTTE CONTRE LES MALADIES
                      </strong>
                      <p className="text-rose-800">
                        Cas suspect de: <strong>{suspectedDisease}</strong>.
                      </p>
                    </div>
                    <div className="grid grid-cols-2 gap-2 font-sans text-xs">
                      <div>Semaine Épidémiologique: <strong>{epiWeek}</strong></div>
                      <div>Date Début Symptômes: <strong>{onsetDate}</strong></div>
                      <div>Coordonnées GPS: <strong>{gpsCoordinates}</strong></div>
                      <div>Laboratoire Référence: <strong>Centre Pasteur du Cameroun (CPC)</strong></div>
                    </div>
                    <p>
                      <strong>Mesures de Riposte et d’Isolement Immédiates: </strong>
                      {containmentMeasures}
                    </p>
                  </>
                )}

                {![
                  'medical_certificate',
                  'lab_referral',
                  'immunization_record',
                  'counter_referral',
                  'epidemic_notification',
                ].includes(selectedTemplateType) && (
                  <div className="space-y-3 font-sans text-xs">
                    <div className="p-3 bg-slate-50 border border-slate-300 rounded space-y-1">
                      <strong className="text-xs uppercase tracking-wider text-slate-700 block">
                        Référence Réglementaire & Protocole:
                      </strong>
                      <p className="font-semibold text-slate-900">{secondaryReference}</p>
                    </div>

                    {/* Hydrated SQLite Clinical Summary Table */}
                    <div className="grid grid-cols-3 gap-2 p-2.5 border border-slate-300 rounded text-xs bg-white">
                      <div>
                        <span className="text-slate-500 block">Paramètres Vitaux:</span>
                        <strong>TA {certBp} · FC {certHr} bpm</strong>
                      </div>
                      <div>
                        <span className="text-slate-500 block">Poids / Dossier:</span>
                        <strong>{certWeight} kg · {patientEncounters.length} Consult.</strong>
                      </div>
                      <div>
                        <span className="text-slate-500 block">Unité Sanitaire:</span>
                        <strong>{facilityName.split('(')[0]}</strong>
                      </div>
                    </div>

                    {selectedTemplateType === 'prescription_official' && (
                      <div className="border border-slate-900 rounded overflow-hidden">
                        <div className="bg-slate-100 px-3 py-1.5 border-b border-slate-900 font-bold text-xs uppercase">
                          Prescription Médicamenteuse (DCI - Liste Nationale MINSANTE)
                        </div>
                        <div className="p-3 space-y-2 text-xs">
                          {(patientEncounters[0]?.prescriptions?.length
                            ? patientEncounters[0].prescriptions.map(
                                (p) => `${p.medicationName} ${p.dosage} — ${p.frequency} pendant ${p.durationDays} jours`
                              )
                            : ['Aucune prescription enregistrée / No prescription recorded']
                          ).map((rx, i) => (
                            <div key={i} className="flex items-start gap-2 border-b border-slate-100 pb-1">
                              <span className="font-mono font-bold">R/{i + 1}</span>
                              <span>{rx}</span>
                            </div>
                          ))}
                        </div>
                      </div>
                    )}

                    {selectedTemplateType === 'lab_results_report' && (
                      <div className="border border-slate-900 rounded overflow-hidden">
                        <div className="bg-slate-100 px-3 py-1.5 border-b border-slate-900 font-bold text-xs uppercase">
                          Résultats Biologiques Validés (SQLite LIS Store)
                        </div>
                        <div className="p-3 space-y-1.5 text-xs">
                          {(patientLabs.length > 0
                            ? patientLabs
                            : [{ testName: 'Aucun résultat enregistré / No result recorded' } as LabLine]
                          ).map((lab: any, idx: number) => (
                            <div key={idx} className="flex justify-between border-b border-slate-100 pb-1">
                              <span className="font-semibold">{lab.testName}</span>
                              <span className="font-mono font-bold text-teal-900">
                                {lab.resultValue || lab.interpretation || lab.status?.toUpperCase()}
                              </span>
                            </div>
                          ))}
                        </div>
                      </div>
                    )}

                    {selectedTemplateType === 'radiology_report' && (
                      <div className="border border-slate-900 rounded p-3 space-y-1.5 text-xs">
                        <div className="font-bold uppercase text-slate-800">
                          Examen d’Imagerie & Compte Rendu Radiologique:
                        </div>
                        <p>
                          <strong>Modalité: </strong>
                          {patientImaging[0]?.type?.toUpperCase() || '—'} —{' '}
                          {patientImaging[0]?.bodyPart || '—'}
                        </p>
                        <p>
                          <strong>Conclusion Radiologique: </strong>
                          {patientImaging[0]?.findings || '—'}
                        </p>
                      </div>
                    )}

                    {(selectedTemplateType === 'admission_form' ||
                      selectedTemplateType === 'discharge_summary' ||
                      selectedTemplateType === 'treatment_sheet') && (
                      <div className="border border-slate-900 rounded p-3 space-y-1.5 text-xs">
                        <div className="font-bold uppercase text-slate-800">
                          Synthèse de Séjour Hospitalier (Unité IPD):
                        </div>
                        <p>
                          <strong>Pavillon / Lit: </strong>
                          Pavillon {patientAdmissions[0]?.wardId || '—'} · Lit{' '}
                          {patientAdmissions[0]?.bedId || '—'}
                        </p>
                        <p>
                          <strong>Diagnostic Principal: </strong>
                          {patientAdmissions[0]?.provisionalDiagnosis ||
                            patientEncounters[0]?.primaryDiagnosis ||
                            '—'}
                        </p>
                      </div>
                    )}

                    {selectedTemplateType === 'inventory_requisition' && (
                      <div className="border border-slate-900 rounded overflow-hidden text-xs">
                        <table className="w-full text-left border-collapse">
                          <thead className="bg-slate-100 border-b border-slate-900 font-bold">
                            <tr>
                              <th className="p-1.5 border-r border-slate-900">Désignation CENAME</th>
                              <th className="p-1.5 border-r border-slate-900">Lot FEFO</th>
                              <th className="p-1.5 border-r border-slate-900">Stock Actuel</th>
                              <th className="p-1.5">Qté Demandée</th>
                            </tr>
                          </thead>
                          <tbody className="divide-y divide-slate-200">
                            {pharmacyStock.map((med) => (
                              <tr key={med.id}>
                                <td className="p-1.5 border-r border-slate-900 font-semibold">{med.name}</td>
                                <td className="p-1.5 border-r border-slate-900 font-mono">{med.batchNumber}</td>
                                <td className="p-1.5 border-r border-slate-900 font-mono">{med.stockQuantity} {med.unit}</td>
                                <td className="p-1.5 font-mono font-bold">+{Math.max(50, med.minThreshold * 2)} {med.unit}</td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                    )}

                    {selectedTemplateType === 'staff_schedule_official' && (
                      <div className="border border-slate-900 rounded overflow-hidden text-xs">
                        <table className="w-full text-left border-collapse">
                          <thead className="bg-slate-100 border-b border-slate-900 font-bold">
                            <tr>
                              <th className="p-1.5 border-r border-slate-900">Praticien / Agent</th>
                              <th className="p-1.5 border-r border-slate-900">Rôle</th>
                              <th className="p-1.5 border-r border-slate-900">Tranche Horaire</th>
                              <th className="p-1.5">Affectation</th>
                            </tr>
                          </thead>
                          <tbody className="divide-y divide-slate-200">
                            {facilityShifts.map((s) => (
                              <tr key={s.id}>
                                <td className="p-1.5 border-r border-slate-900 font-semibold">{s.userName}</td>
                                <td className="p-1.5 border-r border-slate-900 uppercase">{s.role}</td>
                                <td className="p-1.5 border-r border-slate-900 font-mono">{s.startTime} - {s.endTime}</td>
                                <td className="p-1.5">{s.assignedArea || 'Unité Mobile #04'}</td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                    )}

                    <div className="p-3 bg-slate-50 border border-slate-200 rounded space-y-1 font-serif">
                      <strong className="font-sans text-xs uppercase tracking-wider text-slate-700 block">
                        Observations Médicales & Conclusions Certifiées:
                      </strong>
                      <p className="text-xs leading-relaxed text-slate-900">{customDossierNote}</p>
                    </div>
                  </div>
                )}
              </div>

              {/* Signature block (the verification code and QR code are in the shared footer, issued by the server) */}
              <div className="pt-6 font-sans text-sm flex items-end justify-end">
                <div className="text-right space-y-1">
                  <p>{letterhead?.address ? `${letterhead.address}, ` : ''}{issuedDate}</p>
                  <p className="font-bold uppercase">{clinicianName}</p>
                  {minSanteId ? <p className="text-slate-700">Professional reg. no: {minSanteId}</p> : null}
                  <div className="mt-2 w-40 h-14 border border-dashed border-slate-400 ml-auto rounded flex items-center justify-center text-xs text-slate-600">
                    Signature and stamp
                  </div>
                </div>
              </div>
            </div>
            </PrintableDocument>
            </div>
          </div>
        </div>
      ) : (
        /* Saved Documents Archive View */
        <div className="space-y-4">
          <div className="bg-white rounded-2xl border border-slate-200 p-5 shadow-xs flex items-center justify-between">
            <div>
              <h2 className="text-base font-bold text-slate-900">
                Archived Official Health Documents ({documents.length})
              </h2>
              <p className="text-xs text-slate-500">
                All certificates, referral slips, and vaccination records generated and stored in offline SQLite
              </p>
            </div>
            <button
              type="button"
              onClick={() => setActiveTab('editor')}
              className="px-3.5 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-bold transition hover:bg-teal-800 cursor-pointer flex items-center gap-1.5"
            >
              <Plus className="w-3.5 h-3.5" />
              <span>Create New Document</span>
            </button>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
            {documents.map((doc) => {
              const isSelected = doc.id === activeArchiveDocId;
              return (
                <div
                  key={doc.id}
                  onClick={() => setActiveArchiveDocId(doc.id)}
                  className={`p-4 rounded-xl border transition cursor-pointer flex flex-col justify-between space-y-3 ${
                    isSelected
                      ? 'bg-teal-50/70 border-teal-500 ring-1 ring-teal-500'
                      : 'bg-white border-slate-200 hover:border-slate-300'
                  }`}
                >
                  <div className="space-y-1.5">
                    <div className="flex items-center justify-between">
                      <span className="font-mono text-xs font-bold px-1.5 py-0.5 rounded bg-slate-100 text-slate-700">
                        {doc.verificationCode || 'DRAFT'}
                      </span>
                      <button
                        type="button"
                        onClick={(e) => (doc.verificationCode ? (e.stopPropagation(), void handleVoidArchiveDoc(doc.id)) : handleDeleteArchiveDoc(doc.id, e))}
                        className="text-slate-400 hover:text-rose-600 transition p-1"
                        title={doc.verificationCode ? 'Void on the server' : 'Delete local draft'}
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    </div>

                    <h3 className="text-xs font-bold text-slate-900 line-clamp-1">
                      {doc.title}
                    </h3>
                    <p className="text-xs font-semibold text-teal-800">
                      Patient: {doc.patientName}
                    </p>
                    <p className="text-xs text-slate-500 font-mono">
                      INS: {doc.nationalHealthId || 'CM-INS-PENDING'}
                    </p>
                  </div>

                  <div className="pt-2 border-t border-slate-100 text-xs text-slate-500 flex items-center justify-between">
                    <span>Issued: {doc.issuedDate}</span>
                    <span className="font-semibold text-slate-700">
                      {doc.clinicianName.split(',')[0]}
                    </span>
                  </div>
                </div>
              );
            })}
          </div>

          {/* Active Document Full Inspector */}
          {activeArchiveDoc && (
            <div className="bg-white rounded-2xl border border-slate-200 p-6 space-y-4">
              <div className="flex items-center justify-between border-b border-slate-100 pb-3">
                <div>
                  <h3 className="text-sm font-bold text-slate-900">
                    Inspecting Archived Document: {activeArchiveDoc.title}
                  </h3>
                  <span className="text-xs font-mono text-slate-500">
                    Verification Code: {activeArchiveDoc.verificationCode} · Issued on {activeArchiveDoc.issuedDate}
                  </span>
                </div>
                <button
                  type="button"
                  onClick={handlePrint}
                  className="px-3 py-1.5 rounded-lg bg-slate-900 text-white text-xs font-bold flex items-center gap-1.5 cursor-pointer"
                >
                  <Printer className="w-3.5 h-3.5" />
                  <span>Print This Archived Copy</span>
                </button>
              </div>

              <div className="p-4 bg-slate-50 rounded-xl text-xs space-y-2 font-mono">
                <div><strong>Patient:</strong> {activeArchiveDoc.patientName} (INS: {activeArchiveDoc.nationalHealthId})</div>
                <div><strong>Facility:</strong> {activeArchiveDoc.facilityName}</div>
                <div><strong>Clinician:</strong> {activeArchiveDoc.clinicianName} (MINSANTE: {activeArchiveDoc.minSanteId})</div>
                <div><strong>Payload Content:</strong></div>
                <pre className="p-3 bg-white rounded border border-slate-200 text-xs overflow-x-auto text-slate-800">
                  {JSON.stringify(activeArchiveDoc.contentData, null, 2)}
                </pre>
              </div>
            </div>
          )}
        </div>
      )}
    </div>
  );
};
