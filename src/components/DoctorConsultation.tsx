/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria consultation screen
 * Opes Health Systems
 *
 * Device-only mode (api flags OFF) records everything in the on-device store. Server mode never falls back to the device copy: a failed read shows
 * an error with a retry, a failed write shows the server's message. Nothing is pre-filled with demo values: every clinical field is what the
 * clinician typed or picked (the chief complaint starts from the triage reason for visit, which is the patient's own data).
 */

import React, { useState, useMemo, useRef, useEffect } from 'react';
import { Plus, Trash2, Printer, CheckCircle2, Circle, Loader2, ShieldAlert, BedDouble, ScanLine, ArrowRight } from 'lucide-react';
import {
  Language,
  ClinicalEncounter,
  LabTestOrder,
  PrescribedItem,
  VitalSigns,
  InvoiceLine,
  TriageAcuity,
  CdsAlert,
} from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { usePatientPickerSource, searchPatientList } from '../api/patientDataSource';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useTriageQueueSource, useEncounterSink, toApiVitals, toUiEncounter, computeNews2, type News2Parameter } from '../api/outpatientDataSource';
import { toProblemInfo, type Client } from '../api/apiCommon';
import { useModuleApi, useIdempotentWrite } from '../api/moduleSource';
import { collectAll } from '../api/apiCommon';
import { createDiagnosticsApi, type RadiologyRequest } from '../api/diagnosticsApi';
import { createLabWorkflowApi, releasedResultsFor, type ReleasedResult } from '../api/labWorkflowApi';
import { toUiLabOrder, type DiagLabOrder } from '../api/diagnosticsSource';
import { buildLabOrder, LAB_TEST_NAMES, type LabUrgency } from '../api/diagnosticsLabOrder';
import { createOrderingApi, type PrescriptionOrder, type PrescriptionOrderRequest } from '../api/orderingApi';
import { ICD10_OUTPATIENT, formatIcd10, searchIcd10, type Icd10Entry, type EncounterRequest } from '../api/outpatientApi';
import { createTerminologyCatalogueApi, type CatalogConcept } from '../api/financeGovernanceApi';
import {
  checkMedicationSafety,
  localAllergyConflicts,
  buildSafetyCheckRequest,
  isBlockingFinding,
  findingsOf,
  cleanAllergies,
  type LocalAllergyConflict,
  type SafetyCheckRequest,
  type SafetyCheckView,
} from '../api/medicationSafetyApi';
import { useAuth } from '../context/AuthContext.tsx';
import { usePharmacyStockSource } from '../api/pharmacyStockSource';
import { usePriceBook } from '../pricing/usePriceBook.ts';
import { lookupPrice, lookupItemPrice, formatXaf, type PriceLookup } from '../pricing/priceBook.ts';
import { UnpricedNotice } from '../pricing/UnpricedNotice.tsx';
import { PharmacyLabelModal } from './PharmacyLabelModal.tsx';
import { VitalsTrendChart } from './VitalsTrendChart.tsx';
import { PrescriptionHelper } from './PrescriptionHelper.tsx';
import { ClinicalScoresPanel } from './ClinicalScoresPanel.tsx';
import { MedicationSafetyCheckPanel } from './MedicationSafetyPanels.tsx';
import { ReferralsPanel } from './ReferralsPanel.tsx';
import { Badge, Button, EmptyState, FormField, PageHeader, controlCls, type BadgeTone } from './ui/index.tsx';
import { Page, Panel, Segmented } from './ui/page.tsx';
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list.tsx';

/** French text of this screen's own strings (the shared labels come from translations.ts). */
const FR: Record<string, string> = {
  'Sign in so the record names the clinician who did it.': 'Connectez-vous pour que le dossier indique le clinicien responsable.',
  'Discard the unsaved consultation draft for this patient?': 'Abandonner le brouillon de consultation non enregistré de ce patient ?',
  'Where each part is saved': 'Où chaque partie est enregistrée',
  'Encounter': 'Consultation', 'Lab orders': 'Examens de laboratoire', 'Prescriptions': 'Prescriptions',
  'server': 'serveur', 'this device': 'cet appareil', 'refused': 'refusé',
  'Could not load the released results': 'Impossible de charger les résultats validés',
  'Released results': 'Résultats validés',
  'Critical result': 'Résultat critique',
  'Signed by': 'Signé par',
  'Lab orders are refused: the encounter is saved on the server but lab orders would stay on this device. Ask an administrator to turn on server lab orders too.':
    "Examens refusés : la consultation est enregistrée sur le serveur mais les examens resteraient sur cet appareil. Demandez à un administrateur d'activer aussi les examens sur le serveur.",
  'Prescribing is refused: pharmacy orders are on the server but the encounter would stay on this device, so the pharmacy would not see them. Ask an administrator to turn on server consultations too.':
    "Prescription refusée : les ordonnances de pharmacie sont sur le serveur mais la consultation resterait sur cet appareil, la pharmacie ne les verrait pas. Demandez à un administrateur d'activer aussi les consultations sur le serveur.",
  'Point-of-care test (bedside, not a laboratory-released result)': 'Test au point de soins (au chevet, pas un résultat validé par le laboratoire)',
  'Log point-of-care test': 'Enregistrer un test au point de soins',
  'Point-of-care': 'Point de soins',
  'Enter the bedside result first.': "Saisissez d'abord le résultat au chevet.",
  'Lab orders and results for this patient': 'Examens et résultats de ce patient',
  'Could not load the lab orders from the server': 'Impossible de charger les examens depuis le serveur',
  'Prescription orders for this patient': 'Ordonnances de ce patient',
  'Prescriber licence number': "Numéro d'inscription du prescripteur",
  'Signature reference': 'Référence de signature',
  'Licence number and signature reference are required to send the prescription order.': "Le numéro d'inscription et la référence de signature sont requis pour envoyer l'ordonnance.",
  'Prescription order not created': 'Ordonnance non créée',
  'Retry sending the prescription order': "Renvoyer l'ordonnance",
  'Prescription order sent to the pharmacy.': 'Ordonnance envoyée à la pharmacie.',
  'Charges are posted by the server (consultation, lab results, dispensing). No invoice is built on this device.':
    "Les frais sont imputés par le serveur (consultation, résultats d'examens, délivrance). Aucune facture n'est construite sur cet appareil.",
  'Lab order not created': 'Examen non créé',
  'Encounter was not saved': 'Consultation non enregistrée',
  'Dispatched {test} ({acc}) to the laboratory queue.': '{test} ({acc}) envoyé à la file du laboratoire.',
  'Patients': 'Patients', 'Patient list': 'Liste des patients', 'Waiting': 'En attente', 'All patients': 'Tous les patients',
  'Search patients': 'Rechercher un patient', 'No patients waiting.': 'Aucun patient en attente.', 'No patient found.': 'Aucun patient trouvé.',
  'yrs': 'ans', 'Allergies': 'Allergies', 'Dismiss': 'Fermer', 'Retry': 'Réessayer',
  'Could not load the pharmacy stock': 'Impossible de charger le stock de la pharmacie',
  'Could not load the patient list from the server': 'Impossible de charger la liste des patients depuis le serveur',
  'Could not load the pre-consult queue from the server': 'Impossible de charger la file de pré-consultation depuis le serveur',
  'Nothing is shown from this device while the server is unreachable.': "Rien n'est affiché depuis cet appareil tant que le serveur est injoignable.",
  'lab orders': 'demandes de laboratoire',
  'Dispensing deducts from the pharmacy stock': 'La délivrance est déduite du stock de la pharmacie',
  'Chief complaint': 'Motif de consultation', 'Symptoms and duration': 'Symptômes et durée',
  'Medication before the visit': 'Médicaments avant la visite', 'Self-medicated': 'Automédication', 'None': 'Aucun', 'Pain': 'Douleur',
  'Blood pressure (mmHg)': 'Tension artérielle (mmHg)', 'Heart rate (bpm)': 'Fréquence cardiaque (bpm)', 'Respiratory rate (/min)': 'Fréquence respiratoire (/min)',
  'Temperature (°C)': 'Température (°C)', 'Glucose (mg/dL)': 'Glycémie (mg/dL)', 'Weight (kg)': 'Poids (kg)',
  'Critical': 'Critique', 'Warning': 'Avertissement', 'Recommended action': 'Action recommandée',
  'No triage record for this visit.': 'Aucun triage enregistré pour cette visite.',
  'Vitals trend': 'Évolution des signes vitaux', 'Show': 'Afficher', 'Hide': 'Masquer',
  'Examination': 'Examen', 'Diagnosis': 'Diagnostic', 'Laboratory tests': 'Examens de laboratoire', 'Test': 'Examen',
  'Send to laboratory': 'Envoyer au laboratoire', 'Remove': 'Retirer', 'days': 'jours', 'Qty': 'Qté', 'Print label': "Imprimer l'étiquette",
  'Follow-up required': 'Suivi nécessaire', 'Sign and save': 'Signer et enregistrer', 'Clinician': 'Clinicien',
  'Create the invoice when saving': "Créer la facture à l'enregistrement", 'without a price': 'sans prix',
  'Encounter checklist': 'Progression de la consultation', 'Vitals': 'Constantes', 'SOAP Note': 'Note SOAP',
  'Medications': 'Médicaments', 'Follow-up': 'Suivi', 'Required': 'Requis', 'Ready to sign': 'Prêt à signer',
  'Auto-saving...': 'Enregistrement auto...', 'Draft kept on this device': 'Brouillon conservé sur cet appareil',
  'Age': 'Âge', 'Sex': 'Sexe', 'Village': 'Village', 'Chronic conditions': 'Maladies chroniques',
  'Reason for this visit, in the patient’s words': 'Motif de cette visite, avec les mots du patient',
  'Examination findings': "Résultats de l'examen",
  'e.g. Malaria (Uncomplicated)': 'ex. B54 ou paludisme',
  'e.g. Mild dehydration, Nutritional deficiency': 'ex. Déshydratation légère',
  'Type an ICD-10 code or a name to search; free text is kept as typed.': 'Saisissez un code CIM-10 ou un nom pour chercher ; le texte libre est gardé tel quel.',
  'ICD-10 suggestions': 'Suggestions CIM-10', 'Clinic catalogue': 'Catalogue de la clinique',
  'Indication (why this test)': 'Indication (pourquoi cet examen)', 'Urgency': 'Urgence',
  'Routine': 'Routine', 'Urgent': 'Urgent', 'STAT (emergency)': 'STAT (urgence vitale)',
  'Enter the clinical indication for the laboratory.': "Saisissez l'indication clinique pour le laboratoire.",
  'Imaging': 'Imagerie', 'Study type': "Type d'examen", 'Body part': 'Région', 'Order imaging': "Demander l'imagerie",
  'X-ray': 'Radiographie', 'Ultrasound': 'Échographie', 'CT': 'Scanner', 'MRI': 'IRM',
  'Enter the body part to image.': 'Saisissez la région à imager.',
  'Imaging is refused: the encounter is saved on the server but the imaging order would stay on this device. Ask an administrator to turn on server diagnostics.':
    "Imagerie refusée : la consultation est enregistrée sur le serveur mais la demande resterait sur cet appareil. Demandez à un administrateur d'activer les diagnostics sur le serveur.",
  'Imaging order not created': "Demande d'imagerie non créée",
  'Imaging ordered: {type} ({part}) {no}.': 'Imagerie demandée : {type} ({part}) {no}.',
  'Request admission': "Demander l'hospitalisation",
  'Choose a medicine': 'Choisir un médicament', 'Choose': 'Choisir',
  'e.g. 500 mg or 1 tablet': 'ex. 500 mg ou 1 comprimé', 'e.g. Take with food, finish the course': 'ex. Prendre au repas, finir le traitement',
  'Choose the medicine, dose, frequency, duration and quantity.': 'Choisissez le médicament, la dose, la fréquence, la durée et la quantité.',
  'Medication safety': 'Sécurité médicamenteuse',
  'Allergy conflict': 'Conflit allergique', 'recorded allergy': 'allergie enregistrée', 'drug class': 'classe',
  'Check medication safety': 'Vérifier la sécurité médicamenteuse',
  'Allergy override reason': "Motif de passer outre l'allergie",
  'An allergy conflict blocks signing. Remove the medicine or enter an override reason.': "Un conflit allergique bloque la signature. Retirez le médicament ou saisissez un motif pour passer outre.",
  'No allergy conflict found against the recorded allergies (decision support: not a guarantee of safety).': "Aucun conflit avec les allergies enregistrées (aide à la décision : pas une garantie de sécurité).",
  'Server check': 'Vérification serveur', 'Server check not available': 'Vérification serveur indisponible',
  'Not checked by the server (no drug code)': 'Non vérifié par le serveur (pas de code médicament)',
  'Allergies not coded for the server': 'Allergies non codées pour le serveur',
  'Not checked': 'Non vérifié', 'No findings from the clinic dataset.': 'Aucun constat selon le jeu de données de la clinique.',
  'Allergy override': "Passer outre l'allergie",
  'Required before signing:': 'Requis avant la signature :',
  'Enter the follow-up date.': 'Saisissez la date du suivi.',
  'NEWS2 (partial)': 'NEWS2 (partiel)', 'NEWS2': 'NEWS2', 'Not recorded': 'Non enregistré',
  'respiratoryRate': 'fréquence respiratoire', 'spO2Percent': 'SpO2', 'supplementalO2': 'oxygène', 'temperatureC': 'température',
  'systolicBp': 'tension systolique', 'heartRate': 'fréquence cardiaque', 'consciousness': 'conscience',
  'Low': 'Faible', 'Low-medium': 'Faible-moyen', 'Medium': 'Moyen', 'High': 'Élevé',
  'Decision-support alerts are not available from the server': "Les alertes d'aide à la décision ne sont pas disponibles depuis le serveur",
  'Past visits': 'Visites précédentes', 'No earlier visit recorded.': 'Aucune visite précédente enregistrée.',
  'Could not load the past visits': 'Impossible de charger les visites précédentes',
  'Consultation saved.': 'Consultation enregistrée.',
  'Next patient': 'Patient suivant',
  'No invoice was created: {n} item(s) have no price. Set the clinic prices in Prices and setup, then bill from Revenue & Billing.':
    "Aucune facture créée : {n} élément(s) sans prix. Renseignez les prix de la clinique dans Prix et configuration, puis facturez depuis Recettes et facturation.",
  'Invoice {id} created ({amount} due{cover}).': 'Facture {id} créée ({amount} à payer{cover}).',
  '{provider} {pct}% cover applied': 'couverture {provider} {pct}% appliquée',
  'Consultation': 'Consultation', 'Laboratory': 'Laboratoire', 'Pharmacy': 'Pharmacie',
  'Prescription helper filled: {name} ({dose}).': "Aide à la prescription : {name} ({dose}) prérempli.",
  'Prescription helper added {name} ({dose}) to the prescription.': "Aide à la prescription : {name} ({dose}) ajouté à l'ordonnance.",
  '{n} item(s)': '{n} élément(s)',
};

const ACUITY_TONE: Record<TriageAcuity, BadgeTone> = { emergency: 'danger', urgent: 'warn', routine: 'ok' };
const inputCls = `${controlCls} h-10`;
const noticeCls = 'rounded-xl border px-4 py-3 text-sm';
const iconBtnCls = 'w-10 h-10 shrink-0 inline-flex items-center justify-center rounded-lg text-slate-600 hover:bg-slate-100 hover:text-red-700 cursor-pointer';
interface PickerRow { id: string; name: string; clinicNumber: string; detail?: string; complaint?: string; acuity?: TriageAcuity }
const QUICK_ICD = ['B54', 'A01.0', 'J06.9', 'J18.9', 'A09', 'I10', 'E11.9', 'N39.0', 'D64.9', 'K29.7'];
const STUDY_TYPES: Array<{ value: RadiologyRequest['studyType']; label: string }> = [
  { value: 'xray', label: 'X-ray' }, { value: 'ultrasound', label: 'Ultrasound' }, { value: 'ct', label: 'CT' }, { value: 'mri', label: 'MRI' },
];
const medSafetyClient = (c: Client) => ({ check: (body: SafetyCheckRequest) => checkMedicationSafety(c, body) });

export type PartMode = 'offline' | 'server' | 'refused';
export interface ConsultationModes { encounter: 'offline' | 'server'; labs: PartMode; rx: PartMode | 'server-orders' }
/**
 * F7: where each part of the consultation runs for a given flag combination. A combination that would put one patient's orders in two places
 * (encounter on the server but labs on this device; server pharmacy orders but the encounter on this device) is refused for that part.
 */
export function consultationModes(encounterApi: boolean, diagnosticsApi: boolean, ordersApi: boolean): ConsultationModes {
  return {
    encounter: encounterApi ? 'server' : 'offline',
    labs: diagnosticsApi ? 'server' : encounterApi ? 'refused' : 'offline',
    rx: ordersApi ? (encounterApi ? 'server-orders' : 'refused') : encounterApi ? 'server' : 'offline',
  };
}

interface SafetyState {
  fp: string;
  local: LocalAllergyConflict[];
  server: SafetyCheckView | null;
  serverError: string | null;
  uncodedDrugs: string[];
  uncodedAllergies: string[];
}
export const safetyBlocks = (s: Pick<SafetyState, 'local' | 'server'> | null) => !!s && (s.local.length > 0 || findingsOf(s.server).some(isBlockingFinding));

interface DoctorConsultationProps {
  language: Language;
  selectedPatientId: string;
  onSelectPatient: (id: string) => void;
  onOpenEncounterSlip: (encounter: ClinicalEncounter) => void;
  /** Called once every save of the consultation (encounter, prescription order, lab and imaging orders) has resolved, never mid-consultation. */
  onDataMutated: () => void;
  /** Opens the admission-request flow for this patient (wired by the app shell). The action is hidden when absent. */
  onRequestAdmission?: (patientId: string) => void;
}

export const DoctorConsultation: React.FC<DoctorConsultationProps> = ({
  language,
  selectedPatientId,
  onSelectPatient,
  onOpenEncounterSlip,
  onDataMutated,
  onRequestAdmission,
}) => {
  const t = translations[language];
  const tx = (k: string) => (language === 'fr' ? FR[k] ?? k : k);
  const fill = (k: string, vars: Record<string, string | number>) => Object.entries(vars).reduce((s, [n, v]) => s.split(`{${n}}`).join(String(v)), tx(k));
  const locale = language === 'fr' ? 'fr-FR' : 'en-GB';
  const fmtDate = (iso?: string | null) => { if (!iso) return '—'; const d = new Date(iso); return Number.isNaN(d.getTime()) ? iso : d.toLocaleDateString(locale); };
  const fmtDateTime = (iso?: string | null) => { if (!iso) return '—'; const d = new Date(iso); return Number.isNaN(d.getTime()) ? iso : d.toLocaleString(locale); };
  // F5: the clinician is the signed-in user, never a placeholder name.
  let authUser: { fullName?: string; clinicianRole?: 'doctor' | 'nurse'; minSanteId?: string } | null = null;
  try { authUser = useAuth().currentUser; } catch { authUser = null; }

  // Server mode never shows the device copy: a failed read is an error with a retry.
  const pickerSource = usePatientPickerSource();
  const patientsServer = pickerSource.mode === 'api';
  const patients = patientsServer ? pickerSource.patients ?? [] : offlineDb.getPatients();
  const queueSource = useTriageQueueSource();
  const encounterSink = useEncounterSink();
  const [apiWriteError, setApiWriteError] = useState<string | null>(null);
  const preconsultQueue = queueSource.mode === 'api' ? queueSource.queue ?? [] : offlineDb.getPreconsultQueue();
  // D155: server stock lots only when BOTH the encounter goes to the server (outpatient) AND stock is server-side (orders_medication).
  const stockSource = usePharmacyStockSource();
  const serverStock = encounterSink.mode === 'api' && stockSource.mode === 'api';
  const inventory = serverStock ? stockSource.items ?? [] : offlineDb.getInventory();
  const stockLoadError = serverStock ? stockSource.loadError : null;
  const diagnosticsApi = useModuleApi('diagnostics', createDiagnosticsApi);
  const labWrite = useIdempotentWrite();
  const imagingWrite = useIdempotentWrite();
  const orderingApi = useModuleApi('orders_medication', createOrderingApi);
  const medSafety = useModuleApi('orders_medication', medSafetyClient);
  const terminologyApi = useModuleApi('governance', createTerminologyCatalogueApi);
  const rxWrite = useIdempotentWrite();
  const modes = consultationModes(encounterSink.mode === 'api', !!diagnosticsApi, !!orderingApi);

  const activePatient = patients.find((p) => p.id === selectedPatientId);
  const activePreconsult = preconsultQueue.find((pc) => pc.patientId === selectedPatientId);

  const [patientSearchQuery, setPatientSearchQuery] = useState('');
  const pickerQuery = useDebouncedValue(patientSearchQuery);
  const [pickerView, setPickerView] = useState<'waiting' | 'all'>('waiting');

  const searchResults = useMemo(() => {
    return patientsServer ? searchPatientList(patients, pickerQuery) : offlineDb.searchPatients(pickerQuery);
  }, [pickerQuery, patients, patientsServer]);

  // ---- mutations are reported to the app only once the whole consultation's saves have resolved (never mid-consultation) ----
  const onDataMutatedRef = useRef(onDataMutated);
  onDataMutatedRef.current = onDataMutated;
  const pendingMutation = useRef(false);
  const flushMutation = () => { pendingMutation.current = false; onDataMutatedRef.current(); };
  useEffect(() => () => { if (pendingMutation.current) onDataMutatedRef.current(); }, []);

  // ---- form state (every field starts empty: no demo values) ----
  const clinicianName = authUser?.fullName?.trim() ?? '';
  const clinicianRole: 'doctor' | 'nurse' = authUser?.clinicianRole ?? 'doctor';
  const [licence, setLicence] = useState(authUser?.minSanteId ?? '');
  const [signatureRef, setSignatureRef] = useState('');
  const [pendingRx, setPendingRx] = useState<PrescriptionOrderRequest | null>(null);
  const [chiefComplaint, setChiefComplaint] = useState('');
  const complaintTouched = useRef(false);
  const [examNotes, setExamNotes] = useState(() => offlineDb.getConsultationNoteDraft(selectedPatientId)?.examNotes ?? '');
  const [notesSaveStatus, setNotesSaveStatus] = useState<'idle' | 'saving' | 'saved'>('idle');
  const notesSaveTimerRef = useRef<number | null>(null);
  const [primaryDiagnosis, setPrimaryDiagnosis] = useState('');
  const [dxFocused, setDxFocused] = useState(false);
  const [secondaryDiagnosis, setSecondaryDiagnosis] = useState('');
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  const [labTests, setLabTests] = useState<LabTestOrder[]>([]);
  const [newTestName, setNewTestName] = useState(LAB_TEST_NAMES[0]);
  const [newTestResult, setNewTestResult] = useState('');
  const [labIndication, setLabIndication] = useState('');
  const [labUrgency, setLabUrgency] = useState<LabUrgency>('routine');
  const [studyType, setStudyType] = useState<RadiologyRequest['studyType']>('xray');
  const [bodyPart, setBodyPart] = useState('');

  const [prescriptions, setPrescriptions] = useState<PrescribedItem[]>([]);
  const [labelModalPrescription, setLabelModalPrescription] = useState<PrescribedItem | null>(null);
  const [selectedMedId, setSelectedMedId] = useState('');
  const [dosage, setDosage] = useState('');
  const [frequency, setFrequency] = useState('');
  const [durationDays, setDurationDays] = useState('');
  const [quantityDispensed, setQuantityDispensed] = useState('');
  const [instructions, setInstructions] = useState('');
  const [overrideReason, setOverrideReason] = useState('');
  const [safety, setSafety] = useState<SafetyState | null>(null);
  const [safetyBusy, setSafetyBusy] = useState(false);

  const [followUpRequired, setFollowUpRequired] = useState(false);
  const [followUpDate, setFollowUpDate] = useState('');
  const [followUpReason, setFollowUpReason] = useState('');

  const [saving, setSaving] = useState(false);
  const [notification, setNotification] = useState<string | null>(null);
  const [nextPatient, setNextPatient] = useState<{ id: string; name: string } | null>(null);
  useEffect(() => {
    if (!notification) return;
    const id = window.setTimeout(() => setNotification(null), 6000);
    return () => window.clearTimeout(id);
  }, [notification]);

  // The chief complaint starts from the triage reason for visit (the patient's own words), until the clinician edits it.
  const triageReason = activePreconsult?.reasonForVisit ?? '';
  useEffect(() => {
    if (!complaintTouched.current) setChiefComplaint(triageReason);
  }, [triageReason, selectedPatientId]);

  const clearNotesTimer = () => {
    if (notesSaveTimerRef.current !== null) {
      window.clearTimeout(notesSaveTimerRef.current);
      notesSaveTimerRef.current = null;
    }
  };
  useEffect(() => clearNotesTimer, []);

  const handleExamNotesChange = (value: string) => {
    setExamNotes(value);
    clearNotesTimer();
    if (!selectedPatientId) { setNotesSaveStatus('idle'); return; }
    setNotesSaveStatus('saving');
    const targetPatientId = selectedPatientId;
    notesSaveTimerRef.current = window.setTimeout(() => {
      offlineDb.saveConsultationNoteDraft(targetPatientId, value);
      setNotesSaveStatus(value.trim().length > 0 ? 'saved' : 'idle');
      notesSaveTimerRef.current = null;
    }, 450);
  };

  // F2: the draft belongs to ONE patient. Any change of the selected patient clears it, so it can never be saved under another patient.
  const draftDirty = !!(examNotes.trim() || primaryDiagnosis.trim() || secondaryDiagnosis.trim() || labTests.length || prescriptions.length || (complaintTouched.current && chiefComplaint.trim()));
  const resetDraft = (nextPatientId?: string) => {
    clearNotesTimer();
    const restoredNotes = nextPatientId ? offlineDb.getConsultationNoteDraft(nextPatientId)?.examNotes ?? '' : '';
    setExamNotes(restoredNotes);
    setNotesSaveStatus('idle');
    complaintTouched.current = false;
    setChiefComplaint('');
    setPrimaryDiagnosis(''); setSecondaryDiagnosis(''); setLabTests([]); setPrescriptions([]);
    setNewTestResult(''); setLabIndication(''); setLabUrgency('routine'); setBodyPart('');
    setSelectedMedId(''); setDosage(''); setFrequency(''); setDurationDays(''); setQuantityDispensed(''); setInstructions('');
    setOverrideReason(''); setSafety(null); setFieldErrors({});
    setFollowUpRequired(false); setFollowUpDate(''); setFollowUpReason('');
    setSignatureRef('');
  };
  const draftOwner = useRef(selectedPatientId);
  useEffect(() => {
    if (draftOwner.current === selectedPatientId) return;
    draftOwner.current = selectedPatientId;
    resetDraft(selectedPatientId);
    setPendingRx(null); setApiWriteError(null);
    if (!complaintTouched.current) setChiefComplaint(triageReason);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedPatientId]);
  // An emergency triage starts lab orders at STAT; the clinician can change it.
  useEffect(() => { setLabUrgency(activePreconsult?.triageAcuity === 'emergency' ? 'stat_emergency' : 'routine'); }, [activePreconsult?.triageAcuity, selectedPatientId]);
  const selectPatient = (id: string) => {
    if (id === selectedPatientId) return;
    if (draftDirty && !window.confirm(tx('Discard the unsaved consultation draft for this patient?'))) return;
    if (draftDirty && selectedPatientId) offlineDb.clearConsultationNoteDraft(selectedPatientId);
    setNextPatient(null);
    onSelectPatient(id);
  };
  const [showVitalsChart, setShowVitalsChart] = useState(true);
  const [autoGenerateInvoice, setAutoGenerateInvoice] = useState(true);
  // Every price comes from the clinic's own tariff list (D612); an item without a price is UNPRICED, never defaulted.
  const { book: priceBook } = usePriceBook();
  const invoiceEstimate = useMemo(() => {
    const all = [lookupPrice(priceBook, 'consultation'), ...labTests.map((lt) => lookupItemPrice(priceBook, 'laboratory', lt.testName)), ...prescriptions.map((rx) => lookupItemPrice(priceBook, 'pharmacy', rx.medicationName))];
    return { unpriced: all.filter((l) => l.status === 'unpriced').length, total: all.reduce((s, l) => s + (l.status === 'priced' ? l.priceXaf : 0), 0) };
  }, [priceBook, labTests, prescriptions]);
  const consultLookup = useMemo(() => lookupPrice(priceBook, 'consultation'), [priceBook]);

  const selectedInventoryItem = inventory.find((i) => i.id === selectedMedId);
  const allergies = activePatient ? cleanAllergies(activePatient.knownAllergies) : [];
  const chronic = activePatient ? (activePatient.chronicConditions ?? []).filter((c) => c && !/^none/i.test(c)) : [];
  const vitals = activePreconsult?.vitals;

  // ---- decision support: server rules in server mode, device rules in device mode (no silent fallback) ----
  const outpatientApi = encounterSink.api;
  const vitalsKey = JSON.stringify(vitals ?? null);
  const [serverAlerts, setServerAlerts] = useState<CdsAlert[] | null>(null);
  const [alertsError, setAlertsError] = useState<string | null>(null);
  useEffect(() => {
    setServerAlerts(null); setAlertsError(null);
    const apiVitals = toApiVitals(vitals);
    if (!outpatientApi || !apiVitals || typeof activePatient?.age !== 'number') return;
    let live = true;
    outpatientApi.evaluateClinicalAlerts({ vitals: apiVitals, age: activePatient.age }).then(
      (r) => { if (live) setServerAlerts((r.alerts ?? []).map((a, i) => ({ id: `srv-${i}`, type: a.type, severity: a.severity, title: a.title, message: a.message, recommendation: a.recommendation, triggeredBy: a.triggeredBy ?? [] }))); },
      (e) => { if (live) setAlertsError(toProblemInfo(e).message); },
    );
    return () => { live = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [outpatientApi, vitalsKey, activePatient?.age]);
  const cdsAlerts: CdsAlert[] = useMemo(() => {
    if (outpatientApi) return serverAlerts ?? [];
    if (!vitals || (!vitals.systolicBp && !vitals.heartRate && !vitals.temperatureC && !vitals.spO2Percent && !vitals.respiratoryRate)) return [];
    return offlineDb.evaluateCdsRules(vitals, activePatient?.age);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [outpatientApi, serverAlerts, vitalsKey, activePatient?.age]);

  const news2 = useMemo(() => (vitals ? computeNews2({ respiratoryRate: vitals.respiratoryRate, spO2Percent: vitals.spO2Percent, temperatureC: vitals.temperatureC, systolicBp: vitals.systolicBp, heartRate: vitals.heartRate }) : null), [vitals]);

  // ---- past visits: server encounters in server mode, the device store otherwise ----
  const [pastVisits, setPastVisits] = useState<ClinicalEncounter[] | null>(null);
  const [pastError, setPastError] = useState<string | null>(null);
  const [pastTick, setPastTick] = useState(0);
  useEffect(() => {
    setPastVisits(null); setPastError(null);
    if (!selectedPatientId) return;
    if (!outpatientApi) {
      setPastVisits(offlineDb.getEncounters().filter((e) => e.patientId === selectedPatientId).sort((a, b) => (b.date ?? '').localeCompare(a.date ?? '')).slice(0, 10));
      return;
    }
    let live = true;
    outpatientApi.listPatientEncounters({ patientId: selectedPatientId, limit: 10 }).then(
      (p) => { if (live) setPastVisits((p.items ?? []).filter((e) => e.patientId === selectedPatientId).map(toUiEncounter)); },
      (e) => { if (live) setPastError(toProblemInfo(e).message); },
    );
    return () => { live = false; };
  }, [outpatientApi, selectedPatientId, pastTick]);

  // ---- ICD-10 picker: bundled list, plus the clinic's own terminology catalogue when the server has one ----
  const dxQuery = useDebouncedValue(primaryDiagnosis);
  const icdMatches = useMemo(() => searchIcd10(dxQuery, 8), [dxQuery]);
  const [catalogueMatches, setCatalogueMatches] = useState<CatalogConcept[]>([]);
  useEffect(() => {
    setCatalogueMatches([]);
    const q = dxQuery.trim();
    if (!terminologyApi || q.length < 2 || /\s—\s/.test(q)) return;
    let live = true;
    terminologyApi.search(q, undefined, 8).then((r) => { if (live) setCatalogueMatches(r.items ?? []); }, () => { if (live) setCatalogueMatches([]); });
    return () => { live = false; };
  }, [terminologyApi, dxQuery]);
  const pickedFormatted = /^[A-Z]\d{2}(\.\d{1,2})?\s—\s/.test(primaryDiagnosis);
  const showDxSuggestions = dxFocused && !pickedFormatted && primaryDiagnosis.trim().length > 0 && (icdMatches.length > 0 || catalogueMatches.length > 0);
  const pickDx = (text: string) => { setPrimaryDiagnosis(text); setDxFocused(false); setFieldErrors((f) => ({ ...f, primaryDiagnosis: '' })); };
  const quickIcd = QUICK_ICD.map((c) => ICD10_OUTPATIENT.find((e) => e.code === c)).filter((e): e is Icd10Entry => !!e);

  const [lisRefreshTick, setLisRefreshTick] = useState(0);
  // F1: in API mode the doctor reads the patient's orders and results from the diagnostics module, the same source the orders were created in.
  const [serverLabs, setServerLabs] = useState<DiagLabOrder[] | null>(null);
  const [labLoadError, setLabLoadError] = useState<string | null>(null);
  useEffect(() => {
    setServerLabs(null); setLabLoadError(null);
    if (!diagnosticsApi || !selectedPatientId) return;
    let live = true;
    collectAll((cursor) => diagnosticsApi.listLabOrders({ cursor, limit: 200, patientId: selectedPatientId })).then(
      (items) => { if (live) setServerLabs(items.map(toUiLabOrder).filter((o) => o.patientId === selectedPatientId)); },
      (e) => { if (live) setLabLoadError(toProblemInfo(e).message); },
    );
    return () => { live = false; };
  }, [diagnosticsApi, selectedPatientId, lisRefreshTick]);
  const labWorkflowApi = useModuleApi('diagnostics', createLabWorkflowApi);
  const [releasedResults, setReleasedResults] = useState<ReleasedResult[] | null>(null);
  const [releasedError, setReleasedError] = useState<string | null>(null);
  useEffect(() => {
    setReleasedResults(null); setReleasedError(null);
    if (!labWorkflowApi || !selectedPatientId) return;
    let live = true;
    releasedResultsFor(labWorkflowApi, selectedPatientId).then(
      (items) => { if (live) setReleasedResults(items); },
      (e) => { if (live) setReleasedError(toProblemInfo(e).message); },
    );
    return () => { live = false; };
  }, [labWorkflowApi, selectedPatientId, lisRefreshTick]);
  const patientLisOrders: DiagLabOrder[] = useMemo(() => {
    if (!activePatient) return [];
    if (diagnosticsApi) return serverLabs ?? [];
    return offlineDb.getLabOrders().filter((o) => o.patientId === activePatient.id);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [activePatient, diagnosticsApi, serverLabs, lisRefreshTick]);

  // F3: the patient's server prescription-orders (the same list the ordering desk and the pharmacy see).
  const [rxOrders, setRxOrders] = useState<PrescriptionOrder[]>([]);
  const [rxTick, setRxTick] = useState(0);
  useEffect(() => {
    setRxOrders([]);
    if (!orderingApi || !selectedPatientId) return;
    let live = true;
    orderingApi.listPrescriptionOrders({ patientId: selectedPatientId, limit: 50 }).then(
      (p) => { if (live) setRxOrders((p.items ?? []).filter((o) => o.patientId === selectedPatientId)); },
      () => { if (live) setRxOrders([]); },
    );
    return () => { live = false; };
  }, [orderingApi, selectedPatientId, rxTick]);

  /** True when the order was created. A failure keeps the order for the retry button and the error stays on screen. */
  const sendRxOrder = async (input: PrescriptionOrderRequest): Promise<boolean> => {
    try {
      await rxWrite(input, (key) => orderingApi!.createPrescriptionOrder(input, key));
      setPendingRx(null); setRxTick((n) => n + 1);
      setNotification(tx('Prescription order sent to the pharmacy.'));
      return true;
    } catch (e) {
      setPendingRx(input);
      setApiWriteError(`${tx('Prescription order not created')}: ${toProblemInfo(e).message}`);
      return false;
    }
  };
  const retryRxOrder = async (input: PrescriptionOrderRequest) => {
    setApiWriteError(null);
    if (await sendRxOrder(input)) flushMutation();
  };

  // ---- medication safety ----
  const rxLines = prescriptions.map((p) => ({ medicationName: p.medicationName, genericName: inventory.find((i) => i.id === p.medicationId)?.genericName ?? null }));
  const safetyFp = JSON.stringify([rxLines, allergies, activePatient?.age ?? null]);
  const liveConflicts = useMemo(() => localAllergyConflicts(rxLines, allergies), [safetyFp]); // eslint-disable-line react-hooks/exhaustive-deps
  const currentSafety: SafetyState | null = safety && safety.fp === safetyFp ? safety : null;
  const runSafetyCheck = async (): Promise<SafetyState> => {
    if (currentSafety && (currentSafety.server || currentSafety.serverError || !medSafety)) return currentSafety;
    const local = localAllergyConflicts(rxLines, allergies);
    const built = buildSafetyCheckRequest({ lines: rxLines, allergies, age: activePatient?.age });
    let server: SafetyCheckView | null = null;
    let serverError: string | null = null;
    if (medSafety && built.body) {
      setSafetyBusy(true);
      try { server = await medSafety.check(built.body); } catch (e) { serverError = toProblemInfo(e).message; } finally { setSafetyBusy(false); }
    }
    const st: SafetyState = { fp: safetyFp, local, server, serverError, uncodedDrugs: medSafety ? built.uncodedDrugs : [], uncodedAllergies: medSafety ? built.uncodedAllergies : [] };
    setSafety(st);
    return st;
  };
  const shownSafety: SafetyState | null = currentSafety ?? (prescriptions.length ? { fp: safetyFp, local: liveConflicts, server: null, serverError: null, uncodedDrugs: [], uncodedAllergies: [] } : null);
  const blocking = safetyBlocks(shownSafety);

  // F4: a free-text result is only ever a labelled point-of-care test; laboratory results come only from the lab's release.
  const handleAddLabTest = () => {
    if (!newTestResult.trim()) { setApiWriteError(tx('Enter the bedside result first.')); return; }
    const test: LabTestOrder = {
      id: `lt-${Date.now()}`,
      testName: newTestName,
      result: newTestResult.trim(),
      conductedAt: new Date().toISOString(),
      notes: 'Point-of-care test (bedside, not a laboratory-released result)',
    };
    setNewTestResult('');
    setLabTests([...labTests, test]);
  };

  const handleDispatchToCentralLis = () => {
    if (!activePatient) return;
    if (!clinicianName) { setApiWriteError(tx('Sign in so the record names the clinician who did it.')); return; }
    if (modes.labs === 'refused') { setApiWriteError(tx('Lab orders are refused: the encounter is saved on the server but lab orders would stay on this device. Ask an administrator to turn on server lab orders too.')); return; }
    if (!labIndication.trim()) { setFieldErrors((f) => ({ ...f, labIndication: tx('Enter the clinical indication for the laboratory.') })); setApiWriteError(tx('Enter the clinical indication for the laboratory.')); return; }
    setFieldErrors((f) => ({ ...f, labIndication: '' }));
    const input = buildLabOrder({
      patientId: activePatient.id,
      testName: newTestName,
      urgency: labUrgency,
      clinicalIndication: labIndication.trim(),
      requestedBy: clinicianName,
    });
    const done = (testName: string, acc: string) => { setLabIndication(''); setNotification(fill('Dispatched {test} ({acc}) to the laboratory queue.', { test: testName, acc })); };
    if (diagnosticsApi) {
      // No offline fallback on failure.
      setApiWriteError(null);
      labWrite(input, (key) => diagnosticsApi.orderLabTest(input, key)).then(
        (created) => { pendingMutation.current = true; setLisRefreshTick((v) => v + 1); done(created.testName, created.accessionNumber); },
        (e) => setApiWriteError(`${tx('Lab order not created')}: ${toProblemInfo(e).message}`),
      );
      return;
    }
    const created = offlineDb.createLabOrder({
      ...input,
      clinicalIndication: input.clinicalIndication ?? '',
      patientName: activePatient.fullName,
      clinicNumber: activePatient.clinicNumber,
      specimenStatus: 'pending_collection',
      requestedBy: clinicianName,
    });
    pendingMutation.current = true;
    setLisRefreshTick((v) => v + 1);
    done(created.testName, created.accessionNumber);
  };

  const handleOrderImaging = () => {
    if (!activePatient) return;
    if (!clinicianName) { setApiWriteError(tx('Sign in so the record names the clinician who did it.')); return; }
    if (modes.labs === 'refused') { setApiWriteError(tx('Imaging is refused: the encounter is saved on the server but the imaging order would stay on this device. Ask an administrator to turn on server diagnostics.')); return; }
    if (!bodyPart.trim()) { setFieldErrors((f) => ({ ...f, bodyPart: tx('Enter the body part to image.') })); return; }
    setFieldErrors((f) => ({ ...f, bodyPart: '' }));
    const typeLabel = tx(STUDY_TYPES.find((s) => s.value === studyType)?.label ?? studyType);
    const input: RadiologyRequest = { patientId: activePatient.id, studyType, bodyPart: bodyPart.trim() };
    const done = (no: string) => { setBodyPart(''); pendingMutation.current = true; setNotification(fill('Imaging ordered: {type} ({part}) {no}.', { type: typeLabel, part: input.bodyPart, no })); };
    if (diagnosticsApi) {
      setApiWriteError(null);
      imagingWrite(input, (key) => diagnosticsApi.orderRadiologyStudy(input, key)).then(
        (created) => done(created.studyNumber),
        (e) => setApiWriteError(`${tx('Imaging order not created')}: ${toProblemInfo(e).message}`),
      );
      return;
    }
    const created = offlineDb.orderRadiology({ patientId: activePatient.id, type: studyType, bodyPart: input.bodyPart });
    done(created.id);
  };

  const handleRemoveLabTest = (id: string) => setLabTests(labTests.filter((lt) => lt.id !== id));

  const handleAddPrescription = () => {
    if (modes.rx === 'refused') { setApiWriteError(tx('Prescribing is refused: pharmacy orders are on the server but the encounter would stay on this device, so the pharmacy would not see them. Ask an administrator to turn on server consultations too.')); return; }
    const days = Number(durationDays);
    const qty = Number(quantityDispensed);
    if (!selectedInventoryItem || !dosage.trim() || !frequency || !(days >= 1) || !(qty >= 1)) {
      setApiWriteError(tx('Choose the medicine, dose, frequency, duration and quantity.'));
      return;
    }
    setApiWriteError(null);
    const item: PrescribedItem = {
      medicationId: selectedInventoryItem.id,
      medicationName: selectedInventoryItem.name,
      dosage: dosage.trim(),
      frequency,
      durationDays: Math.round(days),
      quantityDispensed: Math.round(qty),
      instructions: instructions.trim(),
    };
    setPrescriptions([...prescriptions, item]);
    setSelectedMedId(''); setDosage(''); setFrequency(''); setDurationDays(''); setQuantityDispensed(''); setInstructions('');
  };

  const handleRemovePrescription = (index: number) => setPrescriptions(prescriptions.filter((_, idx) => idx !== index));

  /** The first waiting patient in the picker's list other than the one just seen. */
  const nextWaiting = (savedId: string) => {
    const q = preconsultQueue.find((item) => item.patientId !== savedId);
    return q ? { id: q.patientId, name: q.patientName } : null;
  };

  const validate = (): string[] => {
    const errs: Record<string, string> = {};
    if (!chiefComplaint.trim()) errs.chiefComplaint = tx('Required');
    if (!examNotes.trim()) errs.examNotes = tx('Required');
    if (!primaryDiagnosis.trim()) errs.primaryDiagnosis = tx('Required');
    if (followUpRequired && !followUpDate.trim()) errs.followUpDate = tx('Enter the follow-up date.');
    setFieldErrors(errs);
    const labels: Record<string, string> = { chiefComplaint: tx('Chief complaint'), examNotes: tx('Examination findings'), primaryDiagnosis: t.primaryDiagnosis, followUpDate: t.followUpDate };
    return Object.keys(errs).map((k) => labels[k]);
  };

  const handleSaveEncounter = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!activePatient || saving) return;
    setApiWriteError(null);
    if (!clinicianName) { setApiWriteError(tx('Sign in so the record names the clinician who did it.')); return; }
    const missing = validate();
    if (missing.length) { setApiWriteError(`${tx('Required before signing:')} ${missing.join(', ')}`); return; }
    if (draftOwner.current !== activePatient.id) return; // never save a draft under another patient
    const serverRx = modes.rx === 'server-orders' && prescriptions.length > 0;
    if (serverRx && (!licence.trim() || !signatureRef.trim())) { setApiWriteError(tx('Licence number and signature reference are required to send the prescription order.')); return; }

    setSaving(true);
    try {
      // Medication safety before signing: an allergy conflict blocks unless the clinician records why it is overridden.
      let overrideNote: string | null = null;
      if (prescriptions.length > 0) {
        const s = await runSafetyCheck();
        if (safetyBlocks(s)) {
          if (!overrideReason.trim()) { setApiWriteError(tx('An allergy conflict blocks signing. Remove the medicine or enter an override reason.')); return; }
          const hits = [...s.local.map((c) => `${c.medicationName} / ${c.allergy}`), ...findingsOf(s.server).filter(isBlockingFinding).map((f) => f.message)];
          overrideNote = `Allergy override: ${overrideReason.trim()} (${hits.join('; ')})`;
        }
      }
      const savedPatientId = activePatient.id;
      const next = nextWaiting(savedPatientId);

      if (encounterSink.mode === 'api') {
        // One request carries encounter, lab tests, prescriptions and follow-up. A failure is shown and nothing is written offline.
        let r: Awaited<ReturnType<typeof encounterSink.recordEncounter>>;
        try {
          const req: EncounterRequest = {
            patientId: savedPatientId,
            preconsultId: activePreconsult?.id ?? null,
            clinicianName,
            clinicianRole,
            chiefComplaint: chiefComplaint.trim(),
            examinationNotes: examNotes.trim(),
            primaryDiagnosis: primaryDiagnosis.trim(),
            secondaryDiagnosis: secondaryDiagnosis.trim() || null,
            vitals: toApiVitals(activePreconsult?.vitals),
            labTests: labTests.map((lt) => ({ testName: lt.testName, result: lt.result, conductedAt: lt.conductedAt, notes: lt.notes ?? null })),
            // Server orders ON: the prescription-order is the single source (sent below, linked by encounterId); the encounter carries none.
            prescriptions: modes.rx === 'server-orders' ? [] : prescriptions,
            followUpRequired,
            followUpDate: followUpRequired ? followUpDate : null,
            followUpReason: followUpRequired ? followUpReason.trim() || null : null,
            encounterNotes: overrideNote,
          };
          r = await encounterSink.recordEncounter(req);
        } catch (err) {
          setApiWriteError(`${tx('Encounter was not saved')}: ${toProblemInfo(err).message}`);
          return;
        }
        const rxSent = prescriptions;
        pendingMutation.current = true;
        let rxOk = true;
        if (serverRx) {
          rxOk = await sendRxOrder({
            encounterId: r.encounter.id,
            prescriberLicenceNumber: licence.trim(),
            signatureRef: signatureRef.trim(),
            lines: rxSent.map((l) => ({
              medicationId: l.medicationId, medicationName: l.medicationName, quantity: l.quantityDispensed,
              dosage: l.dosage || null, frequency: l.frequency || null, durationDays: l.durationDays, instructions: l.instructions || null,
            })),
          });
        }
        // F6: no client invoice in API mode; the server posts consultation, lab and dispensing charges from its own events.
        queueSource.reload();
        offlineDb.clearConsultationNoteDraft(savedPatientId);
        resetDraft();
        setPastTick((n) => n + 1);
        if (rxOk) setNotification(tx('Consultation saved.'));
        setNextPatient(next);
        onOpenEncounterSlip(serverRx ? { ...r.encounter, prescriptions: rxSent } : r.encounter);
        // Reported only when every save resolved; a failed prescription order is reported after its retry succeeds.
        if (rxOk) flushMutation();
        return;
      }

      const vitalsToRecord: VitalSigns = activePreconsult?.vitals || {}; // not recorded: no demo vitals are stored
      const saved = offlineDb.createEncounter({
        patientId: savedPatientId,
        patientName: activePatient.fullName,
        clinicNumber: activePatient.clinicNumber,
        preconsultId: activePreconsult?.id,
        clinicianName,
        clinicianRole,
        chiefComplaint: chiefComplaint.trim(),
        examinationNotes: examNotes.trim(),
        primaryDiagnosis: primaryDiagnosis.trim(),
        secondaryDiagnosis: secondaryDiagnosis.trim() || undefined,
        vitals: vitalsToRecord,
        labTests,
        prescriptions,
        followUpRequired,
        followUpDate: followUpRequired ? followUpDate : undefined,
        followUpReason: followUpRequired ? followUpReason.trim() || undefined : undefined,
        encounterNotes: overrideNote ?? undefined,
      });

      let billingNote = '';
      if (autoGenerateInvoice) {
        const labLookups = labTests.map((lt) => lookupItemPrice(priceBook, 'laboratory', lt.testName));
        const rxLookups = prescriptions.map((rx) => lookupItemPrice(priceBook, 'pharmacy', rx.medicationName));
        const missingPrices = [consultLookup, ...labLookups, ...rxLookups].filter((l) => l.status === 'unpriced').length;
        if (missingPrices > 0) {
          billingNote = fill('No invoice was created: {n} item(s) have no price. Set the clinic prices in Prices and setup, then bill from Revenue & Billing.', { n: missingPrices });
        } else {
          const price = (l: PriceLookup) => (l.status === 'priced' ? l.priceXaf : 0);
          const dx = primaryDiagnosis.trim();
          const invoiceLines: InvoiceLine[] = [
            { id: `ln-cons-${Date.now()}`, description: `${consultLookup.status === 'priced' ? consultLookup.entry.name : tx('Consultation')} (${dx})`, category: 'consultation', quantity: 1, unitPrice: price(consultLookup), total: price(consultLookup) },
            ...labTests.map((lt, idx) => {
              const p = price(lookupItemPrice(priceBook, 'laboratory', lt.testName));
              return { id: `ln-lab-${Date.now()}-${idx}`, description: `${tx('Laboratory')}: ${lt.testName}`, category: 'lab' as const, quantity: 1, unitPrice: p, total: p };
            }),
            ...prescriptions.map((rx, idx) => {
              const p = price(lookupItemPrice(priceBook, 'pharmacy', rx.medicationName));
              return { id: `ln-rx-${Date.now()}-${idx}`, description: `${tx('Pharmacy')}: ${rx.medicationName} (${rx.dosage})`, category: 'pharmacy' as const, quantity: 1, unitPrice: p, total: p };
            }),
          ];
          const subtotal = invoiceLines.reduce((sum, ln) => sum + ln.total, 0);
          const activePolicy = offlineDb.getInsurancePolicies().find((pol) => pol.patientId === savedPatientId && pol.status === 'active');
          const coveragePct = activePolicy ? (activePolicy.coverageLevel === 'VIP' ? 90 : activePolicy.coverageLevel === 'Premium' ? 80 : 70) : 0;
          const discount = activePolicy ? Math.round((subtotal * coveragePct) / 100) : 0;
          const totalAmount = Math.max(0, subtotal - discount);
          const createdInv = offlineDb.createInvoice({
            patientId: savedPatientId,
            patientName: activePatient.fullName,
            issuedAt: new Date().toISOString(),
            dueDate: new Date(Date.now() + 7 * 86400000).toISOString().split('T')[0],
            status: totalAmount === 0 ? 'paid' : 'unpaid',
            lines: invoiceLines,
            subtotal,
            tax: 0,
            discount,
            totalAmount,
            balanceDue: totalAmount,
            insurancePolicyId: activePolicy?.id,
          });
          billingNote = fill('Invoice {id} created ({amount} due{cover}).', {
            id: createdInv.id.toUpperCase(),
            amount: formatXaf(totalAmount),
            cover: activePolicy ? `, ${fill('{provider} {pct}% cover applied', { provider: activePolicy.provider, pct: coveragePct })}` : '',
          });
        }
      }

      offlineDb.clearConsultationNoteDraft(savedPatientId);
      resetDraft();
      setPastTick((n) => n + 1);
      setNotification(`${t.encounterSaved}${billingNote ? ` · ${billingNote}` : ''}`);
      setNextPatient(next);
      onOpenEncounterSlip(saved);
      flushMutation();
    } finally {
      setSaving(false);
    }
  };

  const goNextPatient = () => {
    if (!nextPatient) return;
    const id = nextPatient.id;
    setNextPatient(null);
    setNotification(null);
    onSelectPatient(id);
  };

  // Patient picker: the waiting queue by default, or every patient; the search box filters the list in view.
  const pickerNeedle = pickerQuery.trim().toLowerCase();
  const pickerRows: PickerRow[] = pickerView === 'all'
    ? searchResults.map((p) => {
        const queued = preconsultQueue.find((q) => q.patientId === p.id);
        return { id: p.id, name: p.fullName, clinicNumber: p.clinicNumber, detail: `${p.age} ${tx('yrs')}, ${p.gender} · ${p.village} · ${p.id}`, complaint: queued?.reasonForVisit, acuity: queued?.triageAcuity };
      })
    : preconsultQueue
        .filter((item) => !pickerNeedle || [item.patientName, item.clinicNumber, item.reasonForVisit].some((v) => (v ?? '').toLowerCase().includes(pickerNeedle)))
        .map((item) => ({ id: item.patientId, name: item.patientName, clinicNumber: item.clinicNumber, complaint: item.reasonForVisit, acuity: item.triageAcuity }));
  const pickerPages = usePagination(pickerRows, { pageSize: 10, resetKey: `${pickerView}|${pickerQuery}` });
  const hasVitals = Boolean(
    vitals && (vitals.systolicBp || vitals.heartRate || vitals.temperatureC || vitals.spO2Percent || vitals.bloodGlucoseMgDl || vitals.respiratoryRate),
  );
  const encounterSteps = [
    { id: 'consult-vitals', label: tx('Vitals'), done: hasVitals, required: false },
    { id: 'consult-soap', label: tx('SOAP Note'), done: examNotes.trim().length > 0 && chiefComplaint.trim().length > 0, required: true },
    { id: 'consult-diagnosis', label: tx('Diagnosis'), done: primaryDiagnosis.trim().length > 0, required: true },
    { id: 'consult-meds', label: tx('Medications'), done: prescriptions.length > 0 || rxOrders.length > 0, required: false },
    { id: 'consult-plan', label: tx('Follow-up'), done: !followUpRequired || Boolean(followUpDate.trim()), required: false },
  ];
  const completedStepsCount = encounterSteps.filter((s) => s.done).length;
  const completionPct = Math.round((completedStepsCount / encounterSteps.length) * 100);
  const requiredComplete = encounterSteps.filter((s) => s.required).every((s) => s.done);

  const jumpToSection = (sectionId: string) => {
    const el = document.getElementById(sectionId);
    if (el && typeof el.scrollIntoView === 'function') el.scrollIntoView({ behavior: 'smooth', block: 'start' });
  };

  const refusedLabsMsg = tx('Lab orders are refused: the encounter is saved on the server but lab orders would stay on this device. Ask an administrator to turn on server lab orders too.');
  const refusedRxMsg = tx('Prescribing is refused: pharmacy orders are on the server but the encounter would stay on this device, so the pharmacy would not see them. Ask an administrator to turn on server consultations too.');
  const riskLabel: Record<string, string> = { low: 'Low', low_medium: 'Low-medium', medium: 'Medium', high: 'High' };
  const loadErrorBanner = (msg: string, detail: string, retry: () => void, testId: string) => (
    <div role="alert" data-testid={testId} className={`${noticeCls} border-red-200 bg-red-50 text-red-800 flex flex-wrap items-start justify-between gap-3`}>
      <span className="min-w-0 break-words">{msg} ({detail}). {tx('Nothing is shown from this device while the server is unreachable.')}</span>
      <Button size="sm" tone="plain" onClick={retry}>{tx('Retry')}</Button>
    </div>
  );

  return (
    <Page>
      <PageHeader title={t.consultTitle} subtitle={t.consultSubtitle} />

      {pickerSource.loadError && loadErrorBanner(tx('Could not load the patient list from the server'), pickerSource.loadError, pickerSource.reload, 'consult-patients-error')}
      {queueSource.mode === 'api' && queueSource.loadError && loadErrorBanner(tx('Could not load the pre-consult queue from the server'), queueSource.loadError, queueSource.reload, 'consult-queue-error')}
      {stockLoadError && loadErrorBanner(tx('Could not load the pharmacy stock'), stockLoadError, stockSource.reload, 'consult-stock-error')}
      {(modes.encounter === 'server' || modes.labs !== 'offline' || modes.rx !== 'offline') && (
        <div className="text-sm text-slate-600" data-testid="consult-modes">
          <span className="font-medium text-slate-800">{tx('Where each part is saved')}:</span>{' '}
          {([['Encounter', modes.encounter], ['Lab orders', modes.labs], ['Prescriptions', modes.rx]] as const).map(([k, m], i) => (
            <span key={k}>{i > 0 ? ' · ' : ''}{tx(k)}: <strong className={m === 'refused' ? 'font-semibold text-red-700' : 'font-semibold text-slate-800'}>{tx(m === 'offline' ? 'this device' : m === 'refused' ? 'refused' : 'server')}</strong></span>
          ))}
          {modes.labs === 'refused' && <p className="mt-1 text-red-700">{refusedLabsMsg}</p>}
          {modes.rx === 'refused' && <p className="mt-1 text-red-700">{refusedRxMsg}</p>}
        </div>
      )}
      {!clinicianName && (
        <div role="alert" className={`${noticeCls} border-amber-200 bg-amber-50 text-amber-900`}>{tx('Sign in so the record names the clinician who did it.')}</div>
      )}
      {pendingRx && orderingApi && (
        <div>
          <Button tone="danger" onClick={() => void retryRxOrder(pendingRx)}>{tx('Retry sending the prescription order')}</Button>
        </div>
      )}
      {apiWriteError && (
        <div role="alert" className={`${noticeCls} border-red-200 bg-red-50 text-red-800 flex flex-wrap items-start justify-between gap-3`}>
          <span className="min-w-0 break-words">{apiWriteError}</span>
          <button type="button" onClick={() => setApiWriteError(null)} className="font-medium underline cursor-pointer">{tx('Dismiss')}</button>
        </div>
      )}
      {(notification || nextPatient) && (
        <div role="status" className={`${noticeCls} border-emerald-200 bg-emerald-50 text-emerald-800 flex flex-wrap items-center justify-between gap-3`}>
          <span className="min-w-0 break-words">{notification}</span>
          {nextPatient && (
            <Button size="sm" onClick={goNextPatient} data-testid="consult-next-patient">
              <span>{tx('Next patient')}: {nextPatient.name}</span>
              <ArrowRight className="w-4 h-4" aria-hidden="true" />
            </Button>
          )}
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-[minmax(0,22rem)_minmax(0,1fr)] gap-6 items-start">
        {/* Patient picker. On phones it moves below the open chart. */}
        <Panel title={tx('Patients')} actions={pickerView === 'all' ? <span className="text-xs text-slate-500 tabular-nums">{searchResults.length} {t.patientsFoundInDb}</span> : undefined} className={activePatient ? 'order-2 lg:order-1' : undefined}>
          <Segmented
            label={tx('Patient list')}
            value={pickerView}
            onChange={setPickerView}
            className="mb-3"
            options={[
              { value: 'waiting', label: tx('Waiting'), count: preconsultQueue.length },
              { value: 'all', label: tx('All patients') },
            ]}
          />
          <SearchInput value={patientSearchQuery} onChange={setPatientSearchQuery} label={tx('Search patients')} placeholder={t.searchConsultationPlaceholder} className="mb-3" />
          {pickerRows.length === 0 ? (
            <EmptyState
              title={pickerView === 'waiting' ? tx('No patients waiting.') : tx('No patient found.')}
              action={pickerView === 'waiting' ? <Button size="sm" tone="plain" onClick={() => setPickerView('all')}>{tx('All patients')}</Button> : undefined}
            />
          ) : (
            <ul className="divide-y divide-slate-200/70">
              {pickerPages.pageItems.map((row) => {
                const isSelected = row.id === selectedPatientId;
                return (
                  <li key={row.id}>
                    <button
                      type="button"
                      aria-current={isSelected ? 'true' : undefined}
                      onClick={() => selectPatient(row.id)}
                      className="w-full min-h-11 py-2.5 px-2 -mx-2 rounded-lg text-left cursor-pointer hover:bg-white/70 flex items-start justify-between gap-3"
                      style={{ width: 'calc(100% + 1rem)' }}
                    >
                      <span className="min-w-0 block">
                        <span className={`block text-sm font-semibold break-words ${isSelected ? 'text-teal-700' : 'text-slate-900'}`}>{row.name}</span>
                        <span className="block text-xs text-slate-500 break-words">{row.clinicNumber}{row.detail ? ` · ${row.detail}` : ''}</span>
                        {row.complaint && <span className="block text-xs text-slate-600 break-words">{row.complaint}</span>}
                      </span>
                      {row.acuity && <Badge tone={ACUITY_TONE[row.acuity]} className="shrink-0">{t[row.acuity]}</Badge>}
                    </button>
                  </li>
                );
              })}
            </ul>
          )}
          <Pagination {...pickerPages.bar} language={language} />
        </Panel>

        {/* Work area */}
        <div className={`min-w-0 space-y-6 ${activePatient ? 'order-1 lg:order-2' : ''}`}>
          {!activePatient ? (
            <Panel>
              <EmptyState title={t.selectPatientPrompt} />
            </Panel>
          ) : (
            <>
              <div
                data-testid="consultation-progress-indicator"
                className="sticky top-0 z-20 rounded-xl border border-[#1d4f91]/20 bg-white/95 backdrop-blur-md p-3.5 shadow-sm space-y-2.5"
                role="region"
                aria-label={tx('Encounter checklist')}
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <span className="text-xs font-semibold text-[#0f2340] uppercase tracking-wider">{tx('Encounter checklist')}</span>
                    {requiredComplete && (
                      <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-emerald-50 border border-emerald-200 text-emerald-800 text-[11px] font-semibold">
                        <CheckCircle2 className="w-3 h-3" aria-hidden="true" />
                        {tx('Ready to sign')}
                      </span>
                    )}
                  </div>
                  <span className="text-xs font-semibold text-[#1d4f91] tabular-nums">{completedStepsCount}/{encounterSteps.length} · {completionPct}%</span>
                </div>
                <div className="w-full h-2 rounded-full bg-slate-100 overflow-hidden border border-slate-200/70" role="progressbar" aria-label={tx('Encounter checklist')} aria-valuenow={completionPct} aria-valuemin={0} aria-valuemax={100}>
                  <div className={`h-full rounded-full transition-all duration-300 ${completionPct === 100 ? 'bg-emerald-600' : 'bg-[#1d4f91]'}`} style={{ width: `${completionPct}%` }} />
                </div>
                <div className="grid grid-cols-2 sm:grid-cols-5 gap-1.5">
                  {encounterSteps.map((step) => (
                    <button
                      key={step.id}
                      type="button"
                      onClick={() => jumpToSection(step.id)}
                      className={`flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg border text-left text-xs font-medium transition-colors cursor-pointer ${
                        step.done
                          ? 'bg-emerald-50/80 border-emerald-200 text-emerald-900 hover:bg-emerald-100/70'
                          : step.required
                            ? 'bg-amber-50/60 border-amber-200 text-amber-950 hover:bg-amber-100/70'
                            : 'bg-slate-50 border-slate-200 text-slate-600 hover:bg-slate-100'
                      }`}
                    >
                      {step.done ? (
                        <CheckCircle2 className="w-3.5 h-3.5 text-emerald-600 shrink-0" aria-hidden="true" />
                      ) : (
                        <Circle className={`w-3.5 h-3.5 shrink-0 ${step.required ? 'text-amber-600' : 'text-slate-400'}`} aria-hidden="true" />
                      )}
                      <span className="truncate">{step.label}</span>
                      {step.required && !step.done && <span className="ml-auto text-[10px] font-semibold text-amber-700 shrink-0" aria-label={tx('Required')}>*</span>}
                    </button>
                  ))}
                </div>
              </div>

              {/* Patient summary */}
              <Panel>
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <h2 className="text-base font-semibold text-slate-900 break-words">{activePatient.fullName}</h2>
                      <div className="flex items-center gap-1.5">
                        <span className="px-1.5 py-0.5 rounded bg-slate-100 text-slate-700 text-xs font-semibold">{tx('Age')}: {activePatient.age}</span>
                        <span className="px-1.5 py-0.5 rounded bg-slate-100 text-slate-700 text-xs font-semibold uppercase">
                          {tx('Sex')}: {activePatient.gender === 'male' ? 'M' : activePatient.gender === 'female' ? 'F' : activePatient.gender}
                        </span>
                      </div>
                    </div>
                    <p className="mt-1 text-sm text-slate-600 flex flex-wrap gap-x-2 gap-y-0.5">
                      <span>{activePatient.clinicNumber}</span>
                      <span>· {activePatient.age} {tx('yrs')}</span>
                      <span aria-hidden="true">·</span>
                      <span>{tx('Village')}: {activePatient.village}</span>
                      <span>· {activePatient.phone}</span>
                    </p>
                    {allergies.length > 0 && (
                      <div className="mt-2 flex flex-wrap items-center gap-1.5" data-testid="consult-allergies">
                        <span className="text-xs font-medium text-slate-600">{tx('Allergies')}</span>
                        {allergies.map((a) => <Badge key={a} tone="danger" className="!whitespace-normal">{a}</Badge>)}
                      </div>
                    )}
                    {chronic.length > 0 && (
                      <div className="mt-2 flex flex-wrap items-center gap-1.5" data-testid="consult-chronic">
                        <span className="text-xs font-medium text-slate-600">{tx('Chronic conditions')}</span>
                        {chronic.map((c) => <Badge key={c} tone="info" className="!whitespace-normal">{c}</Badge>)}
                      </div>
                    )}
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    {activePreconsult && <Badge tone={ACUITY_TONE[activePreconsult.triageAcuity]}>{t[activePreconsult.triageAcuity]}</Badge>}
                    {onRequestAdmission && (
                      <Button size="sm" tone="plain" onClick={() => onRequestAdmission(activePatient.id)} data-testid="consult-request-admission">
                        <BedDouble className="w-4 h-4" aria-hidden="true" />
                        <span>{tx('Request admission')}</span>
                      </Button>
                    )}
                  </div>
                </div>
              </Panel>

              {/* Triage summary */}
              <div id="consult-vitals" className="scroll-mt-28">
              <Panel title={t.preconsultSummary}>
                {activePreconsult ? (
                  <>
                    <dl className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4 text-sm">
                      <div className="min-w-0">
                        <dt className="text-xs text-slate-500">{tx('Chief complaint')}</dt>
                        <dd className="text-slate-900 break-words">{activePreconsult.reasonForVisit}</dd>
                      </div>
                      <div className="min-w-0">
                        <dt className="text-xs text-slate-500">{tx('Symptoms and duration')}</dt>
                        <dd className="text-slate-900 break-words">
                          {activePreconsult.symptoms.join(', ')} ({activePreconsult.durationValue} {activePreconsult.durationUnit})
                          {activePreconsult.symptomNotes && <span className="block text-xs text-slate-600">{activePreconsult.symptomNotes}</span>}
                        </dd>
                      </div>
                      <div className="min-w-0">
                        <dt className="text-xs text-slate-500">{tx('Medication before the visit')}</dt>
                        <dd className="text-slate-900 break-words">{activePreconsult.tookPriorMedication ? (activePreconsult.priorMedicationDetails || tx('Self-medicated')) : tx('None')}</dd>
                      </div>
                      <div className="min-w-0">
                        <dt className="text-xs text-slate-500">{tx('Pain')}</dt>
                        <dd className="text-slate-900 tabular-nums">{activePreconsult.painScore}/10</dd>
                      </div>
                    </dl>

                    {vitals && (
                      <dl className="mt-4 pt-4 border-t border-slate-200/70 grid grid-cols-2 sm:grid-cols-3 xl:grid-cols-4 gap-4 text-sm tabular-nums">
                        {vitals.systolicBp && vitals.diastolicBp && (
                          <div><dt className="text-xs text-slate-500">{tx('Blood pressure (mmHg)')}</dt><dd className="text-slate-900">{vitals.systolicBp}/{vitals.diastolicBp}</dd></div>
                        )}
                        {vitals.heartRate && (
                          <div><dt className="text-xs text-slate-500">{tx('Heart rate (bpm)')}</dt><dd className="text-slate-900">{vitals.heartRate}</dd></div>
                        )}
                        <div>
                          <dt className="text-xs text-slate-500">{tx('Respiratory rate (/min)')}</dt>
                          <dd className="text-slate-900">{vitals.respiratoryRate ?? <span className="text-slate-500">{tx('Not recorded')}</span>}</dd>
                        </div>
                        {vitals.temperatureC && (
                          <div>
                            <dt className="text-xs text-slate-500">{tx('Temperature (°C)')}</dt>
                            <dd className="text-slate-900">{vitals.temperatureC >= 38.3 ? <Badge tone="danger">{vitals.temperatureC}</Badge> : vitals.temperatureC}</dd>
                          </div>
                        )}
                        {vitals.spO2Percent && (
                          <div><dt className="text-xs text-slate-500">SpO2 (%)</dt><dd className="text-slate-900">{vitals.spO2Percent}</dd></div>
                        )}
                        {vitals.bloodGlucoseMgDl && (
                          <div><dt className="text-xs text-slate-500">{tx('Glucose (mg/dL)')}</dt><dd className="text-slate-900">{vitals.bloodGlucoseMgDl}</dd></div>
                        )}
                        {vitals.weightKg && (
                          <div><dt className="text-xs text-slate-500">{tx('Weight (kg)')}</dt><dd className="text-slate-900">{vitals.weightKg}</dd></div>
                        )}
                        {news2 && news2.missing.length < 7 && (
                          <div data-testid="consult-news2">
                            <dt className="text-xs text-slate-500">{tx(news2.complete ? 'NEWS2' : 'NEWS2 (partial)')}</dt>
                            <dd className="text-slate-900 flex flex-wrap items-center gap-1.5">
                              <Badge tone={news2.score >= 7 ? 'danger' : news2.score >= 5 || news2.redParameters.length ? 'warn' : 'ok'}>{news2.score}</Badge>
                              {news2.risk && <span>{tx(riskLabel[news2.risk])}</span>}
                              {!news2.complete && (
                                <span className="text-xs text-slate-500">{tx('Not recorded')}: {news2.missing.map((m: News2Parameter) => tx(m)).join(', ')}</span>
                              )}
                            </dd>
                          </div>
                        )}
                      </dl>
                    )}

                    {alertsError && <p className="mt-4 text-sm text-amber-800" data-testid="consult-cds-error">{tx('Decision-support alerts are not available from the server')}: {alertsError}</p>}
                    {cdsAlerts.length > 0 && (
                      <ul className="mt-4 border-t border-slate-200/70 divide-y divide-slate-200/70" data-testid="consult-cds-alerts">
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
                          </li>
                        ))}
                      </ul>
                    )}
                  </>
                ) : (
                  <p className="text-sm text-slate-600">{tx('No triage record for this visit.')}</p>
                )}
              </Panel>
              </div>

              <Panel title={tx('Past visits')} data-testid="consult-past-visits">
                {pastError ? (
                  <div className="text-sm text-amber-800 flex flex-wrap items-center gap-2">
                    <span>{tx('Could not load the past visits')}: {pastError}</span>
                    <Button size="sm" tone="plain" onClick={() => setPastTick((n) => n + 1)}>{tx('Retry')}</Button>
                  </div>
                ) : pastVisits === null ? (
                  <Loader2 className="w-4 h-4 animate-spin text-slate-500" aria-hidden="true" />
                ) : pastVisits.length === 0 ? (
                  <p className="text-sm text-slate-600">{tx('No earlier visit recorded.')}</p>
                ) : (
                  <ul className="divide-y divide-slate-200/70 text-sm">
                    {pastVisits.map((v) => (
                      <li key={v.id} className="py-2 min-w-0">
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="font-semibold text-slate-900 tabular-nums">{fmtDate(v.date)}</span>
                          <span className="text-slate-800 break-words">{v.primaryDiagnosis}</span>
                        </div>
                        <div className="text-xs text-slate-600 break-words">
                          {v.chiefComplaint}{v.clinicianName ? ` · ${v.clinicianName}` : ''}
                          {v.prescriptions?.length ? ` · ${v.prescriptions.map((p) => p.medicationName).join(', ')}` : ''}
                        </div>
                      </li>
                    ))}
                  </ul>
                )}
              </Panel>

              <Panel
                title={tx('Vitals trend')}
                actions={<Button size="sm" tone="plain" aria-expanded={showVitalsChart} onClick={() => setShowVitalsChart(!showVitalsChart)}>{tx(showVitalsChart ? 'Hide' : 'Show')}</Button>}
              >
                {showVitalsChart && <VitalsTrendChart patientId={activePatient.id} patientName={activePatient.fullName} language={language} />}
              </Panel>

              <form onSubmit={handleSaveEncounter} noValidate className="space-y-6">
                {/* Examination */}
                <div id="consult-soap" className="scroll-mt-28">
                <Panel
                  title={tx('Examination')}
                  actions={
                    notesSaveStatus !== 'idle' ? (
                      <span
                        role="status"
                        aria-live="polite"
                        data-testid="clinical-notes-autosave"
                        className={`inline-flex items-center gap-1.5 text-xs font-medium ${notesSaveStatus === 'saving' ? 'text-[#1d4f91]' : 'text-emerald-700'}`}
                      >
                        {notesSaveStatus === 'saving' ? (
                          <>
                            <Loader2 className="w-3.5 h-3.5 animate-spin shrink-0" aria-hidden="true" />
                            <span>{tx('Auto-saving...')}</span>
                          </>
                        ) : (
                          <>
                            <CheckCircle2 className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
                            <span>{tx('Draft kept on this device')}</span>
                          </>
                        )}
                      </span>
                    ) : undefined
                  }
                >
                  <div className="space-y-4">
                    <FormField label={tx('Chief complaint')} required error={fieldErrors.chiefComplaint || null}>
                      {(p) => (
                        <input type="text" {...p} value={chiefComplaint} onChange={(e) => { complaintTouched.current = true; setChiefComplaint(e.target.value); }} placeholder={tx('Reason for this visit, in the patient’s words')} className={inputCls} />
                      )}
                    </FormField>
                    <FormField label={t.examNotesTitle} required error={fieldErrors.examNotes || null}>
                      {(p) => (
                        <textarea {...p} rows={4} value={examNotes} onChange={(e) => handleExamNotesChange(e.target.value)} placeholder={t.examNotesPlaceholder} className={`${controlCls} leading-relaxed`} />
                      )}
                    </FormField>
                  </div>
                </Panel>
                </div>

                {/* Diagnosis */}
                <div id="consult-diagnosis" className="scroll-mt-28">
                <Panel title={tx('Diagnosis')}>
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div className="relative min-w-0">
                      <FormField label={t.primaryDiagnosis} required error={fieldErrors.primaryDiagnosis || null} hint={tx('Type an ICD-10 code or a name to search; free text is kept as typed.')}>
                        {(p) => (
                          <input
                            type="text"
                            {...p}
                            autoComplete="off"
                            value={primaryDiagnosis}
                            onChange={(e) => { setPrimaryDiagnosis(e.target.value); setDxFocused(true); }}
                            onFocus={() => setDxFocused(true)}
                            onKeyDown={(e) => { if (e.key === 'Escape') setDxFocused(false); }}
                            placeholder={tx('e.g. Malaria (Uncomplicated)')}
                            className={inputCls}
                          />
                        )}
                      </FormField>
                      {showDxSuggestions && (
                        <div className="mt-1 rounded-lg border border-slate-200 bg-white shadow-sm max-h-64 overflow-y-auto" data-testid="icd-suggestions">
                          <p className="px-3 pt-2 text-[11px] font-semibold uppercase tracking-wider text-slate-500">{tx('ICD-10 suggestions')}</p>
                          <ul>
                            {icdMatches.map((e) => (
                              <li key={e.code}>
                                <button type="button" onClick={() => pickDx(formatIcd10(e, language))} className="w-full min-h-10 px-3 py-1.5 text-left text-sm hover:bg-slate-50 cursor-pointer">
                                  <span className="font-mono font-semibold text-slate-900">{e.code}</span> <span className="text-slate-700">{language === 'fr' ? e.fr : e.en}</span>
                                </button>
                              </li>
                            ))}
                          </ul>
                          {catalogueMatches.length > 0 && (
                            <>
                              <p className="px-3 pt-2 text-[11px] font-semibold uppercase tracking-wider text-slate-500">{tx('Clinic catalogue')}</p>
                              <ul>
                                {catalogueMatches.map((c) => (
                                  <li key={`${c.codeSystemId}-${c.code}`}>
                                    <button type="button" onClick={() => pickDx(`${c.code} — ${c.display}`)} className="w-full min-h-10 px-3 py-1.5 text-left text-sm hover:bg-slate-50 cursor-pointer">
                                      <span className="font-mono font-semibold text-slate-900">{c.code}</span> <span className="text-slate-700">{c.display}</span>
                                    </button>
                                  </li>
                                ))}
                              </ul>
                            </>
                          )}
                        </div>
                      )}
                    </div>
                    <FormField label={t.secondaryDiagnosis}>
                      {(p) => (
                        <input type="text" {...p} value={secondaryDiagnosis} onChange={(e) => setSecondaryDiagnosis(e.target.value)} placeholder={tx('e.g. Mild dehydration, Nutritional deficiency')} className={inputCls} />
                      )}
                    </FormField>
                    <div className="sm:col-span-2">
                      <div className="text-xs text-slate-600 mb-2">{t.commonDiagnoses}</div>
                      <div className="flex flex-wrap gap-2">
                        {quickIcd.map((e) => (
                          <Button key={e.code} size="sm" tone="plain" onClick={() => pickDx(formatIcd10(e, language))}>
                            <span className="font-mono">{e.code}</span> <span>{language === 'fr' ? e.fr : e.en}</span>
                          </Button>
                        ))}
                      </div>
                    </div>
                  </div>
                </Panel>
                </div>

                {/* Laboratory */}
                <Panel title={tx('Laboratory tests')} actions={<span className="text-xs text-slate-500 tabular-nums">{patientLisOrders.length} {tx('lab orders')}</span>}>
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <FormField label={tx('Test')}>
                      {(p) => (
                        <select {...p} value={newTestName} onChange={(e) => setNewTestName(e.target.value)} className={inputCls}>
                          {LAB_TEST_NAMES.map((n) => <option key={n} value={n}>{n}</option>)}
                        </select>
                      )}
                    </FormField>
                    <FormField label={tx('Urgency')}>
                      {(p) => (
                        <select {...p} value={labUrgency} onChange={(e) => setLabUrgency(e.target.value as LabUrgency)} className={inputCls}>
                          <option value="routine">{tx('Routine')}</option>
                          <option value="urgent">{tx('Urgent')}</option>
                          <option value="stat_emergency">{tx('STAT (emergency)')}</option>
                        </select>
                      )}
                    </FormField>
                    <div className="sm:col-span-2">
                      <FormField label={tx('Indication (why this test)')} required error={fieldErrors.labIndication || null}>
                        {(p) => <input type="text" {...p} value={labIndication} onChange={(e) => setLabIndication(e.target.value)} className={inputCls} />}
                      </FormField>
                    </div>
                    <div className="sm:col-span-2">
                      <FormField label={tx('Point-of-care test (bedside, not a laboratory-released result)')}>
                        {(p) => <input type="text" {...p} value={newTestResult} onChange={(e) => setNewTestResult(e.target.value)} className={inputCls} />}
                      </FormField>
                    </div>
                  </div>
                  <div className="mt-4 flex flex-wrap justify-end gap-2">
                    <Button tone="plain" onClick={handleAddLabTest}>{tx('Log point-of-care test')}</Button>
                    <Button tone="plain" onClick={handleDispatchToCentralLis}>{tx('Send to laboratory')}</Button>
                  </div>

                  {labTests.length > 0 && (
                    <ul className="mt-4 border-t border-slate-200/70 divide-y divide-slate-200/70">
                      {labTests.map((lt) => (
                        <li key={lt.id} className="py-2 min-h-11 flex items-center justify-between gap-3 text-sm">
                          <div className="min-w-0 flex flex-wrap items-center gap-2">
                            <span className="font-semibold text-slate-900">{lt.testName}</span>
                            <span className="text-slate-700 break-words">{lt.result}</span>
                            <Badge>{tx('Point-of-care')}</Badge>
                          </div>
                          <button type="button" onClick={() => handleRemoveLabTest(lt.id)} aria-label={`${tx('Remove')}: ${lt.testName}`} className={iconBtnCls}>
                            <Trash2 className="w-4 h-4" aria-hidden="true" />
                          </button>
                        </li>
                      ))}
                    </ul>
                  )}

                  {labLoadError && <div role="alert" className="mt-4 text-sm text-amber-800">{tx('Could not load the lab orders from the server')}: {labLoadError}</div>}
                  {releasedError && <div role="alert" className="mt-4 text-sm text-amber-800">{tx('Could not load the released results')}: {releasedError}</div>}
                  {releasedResults && releasedResults.length > 0 && (
                    <div className="mt-4 pt-4 border-t border-slate-200/70" data-testid="released-results">
                      <h3 className="text-sm font-semibold text-slate-900">{tx('Released results')} ({releasedResults.length})</h3>
                      <ul className="mt-1 divide-y divide-slate-200/70">
                        {releasedResults.map((r) => (
                          <li key={r.order.id} className="py-3 text-sm">
                            <div className="flex items-center justify-between gap-2 flex-wrap">
                              <span className="font-semibold text-slate-900">{r.order.testName} · {r.order.accessionNumber}</span>
                              {r.critical && <Badge tone="danger">{tx('Critical result')}</Badge>}
                            </div>
                            <ul className="mt-1 space-y-0.5">
                              {r.version.results.map((res, i) => (
                                <li key={i} className={res.flag === 'critical' ? 'font-semibold text-red-700' : 'text-slate-700'}>
                                  {res.parameter}: {res.value} {res.unit} <span className="text-slate-500">({res.referenceRange})</span>
                                </li>
                              ))}
                            </ul>
                            <div className="text-xs text-slate-500 mt-1">{tx('Signed by')} {r.version.signedBy} · {fmtDateTime(r.version.signedAt)}</div>
                          </li>
                        ))}
                      </ul>
                    </div>
                  )}
                  {patientLisOrders.length > 0 && (
                    <div className="mt-4 pt-4 border-t border-slate-200/70">
                      <h3 className="text-sm font-semibold text-slate-900">{tx('Lab orders and results for this patient')} ({patientLisOrders.length})</h3>
                      <ul className="mt-1 divide-y divide-slate-200/70">
                        {patientLisOrders.map((ord) => {
                          const hasCrit = ord.hasCriticalResult ?? ord.results?.some((r) => r.flag === 'critical');
                          return (
                            <li key={ord.id} className="py-3 flex flex-wrap items-start justify-between gap-2 text-sm">
                              <div className="min-w-0 space-y-0.5">
                                <div className="flex items-center gap-2 flex-wrap">
                                  <span className="font-semibold text-slate-900">{ord.testName}</span>
                                  <span className="text-slate-600">{ord.accessionNumber}</span>
                                  {hasCrit && <Badge tone="danger">{tx('Critical result')}</Badge>}
                                </div>
                                {ord.results && ord.results.length > 0 ? (
                                  <div className="text-slate-700 tabular-nums break-words">{ord.results.map((r) => `${r.parameter}: ${r.value} ${r.unit}`).join(' · ')}</div>
                                ) : (
                                  <div className="text-xs text-slate-500">{ord.specimenStatus.replace('_', ' ')} ({ord.urgency})</div>
                                )}
                              </div>
                              <Badge className="shrink-0">{String(ord.status).replace(/_/g, ' ')}</Badge>
                            </li>
                          );
                        })}
                      </ul>
                    </div>
                  )}
                </Panel>

                {/* Imaging */}
                <Panel title={tx('Imaging')} data-testid="consult-imaging">
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <FormField label={tx('Study type')}>
                      {(p) => (
                        <select {...p} value={studyType} onChange={(e) => setStudyType(e.target.value as RadiologyRequest['studyType'])} className={inputCls}>
                          {STUDY_TYPES.map((s) => <option key={s.value} value={s.value}>{tx(s.label)}</option>)}
                        </select>
                      )}
                    </FormField>
                    <FormField label={tx('Body part')} required error={fieldErrors.bodyPart || null}>
                      {(p) => <input type="text" {...p} value={bodyPart} onChange={(e) => setBodyPart(e.target.value)} className={inputCls} />}
                    </FormField>
                  </div>
                  <div className="mt-4 flex flex-wrap justify-end gap-2">
                    <Button tone="plain" onClick={handleOrderImaging}>
                      <ScanLine className="w-4 h-4" aria-hidden="true" />
                      <span>{tx('Order imaging')}</span>
                    </Button>
                  </div>
                </Panel>

                {/* Prescription */}
                <div id="consult-meds" className="scroll-mt-28">
                <Panel title={t.rxTitle} actions={<span className="text-xs text-slate-500">{tx('Dispensing deducts from the pharmacy stock')}</span>}>
                  <PrescriptionHelper
                    patientAge={activePatient.age}
                    patientGender={activePatient.gender}
                    initialWeight={activePreconsult?.vitals?.weightKg}
                    inventory={inventory}
                    language={language}
                    onApplyPrescription={(data) => {
                      setSelectedMedId(data.medicationId);
                      setDosage(data.dosage);
                      setFrequency(data.frequency);
                      setDurationDays(String(data.durationDays));
                      setQuantityDispensed(String(data.quantityDispensed));
                      setInstructions(data.instructions);
                      setNotification(fill('Prescription helper filled: {name} ({dose}).', { name: data.medicationName, dose: data.dosage }));
                    }}
                    onDispenseDirectly={(data) => {
                      if (modes.rx === 'refused') { setApiWriteError(refusedRxMsg); return; }
                      const item: PrescribedItem = {
                        medicationId: data.medicationId,
                        medicationName: data.medicationName,
                        dosage: data.dosage,
                        frequency: data.frequency,
                        durationDays: data.durationDays,
                        quantityDispensed: data.quantityDispensed,
                        instructions: data.instructions,
                      };
                      setPrescriptions((prev) => [...prev, item]);
                      setNotification(fill('Prescription helper added {name} ({dose}) to the prescription.', { name: data.medicationName, dose: data.dosage }));
                    }}
                  />

                  <div className="mt-4 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
                    <FormField label={t.selectMedication} required>
                      {(p) => (
                        <select {...p} value={selectedMedId} onChange={(e) => setSelectedMedId(e.target.value)} className={inputCls}>
                          <option value="">{tx('Choose a medicine')}</option>
                          {inventory.map((item) => (
                            <option key={item.id} value={item.id}>{item.name} ({item.stockQuantity} {item.unit} {t.stockAvailable})</option>
                          ))}
                        </select>
                      )}
                    </FormField>
                    <FormField label={t.dosage} required>
                      {(p) => <input type="text" {...p} value={dosage} onChange={(e) => setDosage(e.target.value)} placeholder={tx('e.g. 500 mg or 1 tablet')} className={inputCls} />}
                    </FormField>
                    <FormField label={t.frequency} required>
                      {(p) => (
                        <select {...p} value={frequency} onChange={(e) => setFrequency(e.target.value)} className={inputCls}>
                          <option value="">{tx('Choose')}</option>
                          {[t.freqOD, t.freqBD, t.freqTDS, t.freqQDS, t.freqPRN].map((f) => <option key={f} value={f}>{f}</option>)}
                        </select>
                      )}
                    </FormField>
                    <FormField label={t.rxDurationDays || t.durationDays} required>
                      {(p) => <input type="number" min="1" max="90" inputMode="numeric" {...p} value={durationDays} onChange={(e) => setDurationDays(e.target.value)} className={`${inputCls} tabular-nums`} />}
                    </FormField>
                    <FormField label={t.quantity} required>
                      {(p) => <input type="number" min="1" max="500" inputMode="numeric" {...p} value={quantityDispensed} onChange={(e) => setQuantityDispensed(e.target.value)} className={`${inputCls} tabular-nums`} />}
                    </FormField>
                    <FormField label={t.instructions}>
                      {(p) => <input type="text" {...p} value={instructions} onChange={(e) => setInstructions(e.target.value)} placeholder={tx('e.g. Take with food, finish the course')} className={inputCls} />}
                    </FormField>
                  </div>
                  <div className="mt-4 flex flex-wrap justify-end gap-2">
                    <Button tone="plain" onClick={handleAddPrescription}>
                      <Plus className="w-4 h-4" aria-hidden="true" />
                      <span>{t.addPrescription}</span>
                    </Button>
                  </div>

                  {prescriptions.length > 0 && (
                    <ul className="mt-4 border-t border-slate-200/70 divide-y divide-slate-200/70">
                      {prescriptions.map((p, idx) => (
                        <li key={idx} className="py-3 flex flex-wrap items-start justify-between gap-3 text-sm">
                          <div className="min-w-0">
                            <div className="font-semibold text-slate-900 break-words">{p.medicationName} <span className="font-normal text-slate-700">{p.dosage}</span></div>
                            <div className="text-xs text-slate-600 break-words">
                              <span>{p.frequency}</span>
                              <span> · {p.durationDays} {tx('days')}</span>
                              <span className="tabular-nums"> · {tx('Qty')} {p.quantityDispensed}</span>
                              {p.instructions && <> · <span>{p.instructions}</span></>}
                            </div>
                          </div>
                          <div className="flex items-center gap-2 shrink-0">
                            <Button size="sm" tone="plain" onClick={() => setLabelModalPrescription(p)}>
                              <Printer className="w-3.5 h-3.5" aria-hidden="true" />
                              <span>{tx('Print label')}</span>
                            </Button>
                            <button type="button" onClick={() => handleRemovePrescription(idx)} aria-label={`${tx('Remove')}: ${p.medicationName}`} className={iconBtnCls}>
                              <Trash2 className="w-4 h-4" aria-hidden="true" />
                            </button>
                          </div>
                        </li>
                      ))}
                    </ul>
                  )}

                  {shownSafety && (
                    <div className={`mt-4 rounded-xl border p-3 text-sm space-y-2 ${blocking ? 'border-red-300 bg-red-50' : 'border-slate-200 bg-white'}`} data-testid="consult-med-safety">
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <h3 className="font-semibold text-slate-900 inline-flex items-center gap-1.5">
                          <ShieldAlert className={`w-4 h-4 ${blocking ? 'text-red-700' : 'text-slate-500'}`} aria-hidden="true" />
                          {tx('Medication safety')}
                        </h3>
                        {medSafety && (
                          <Button size="sm" tone="plain" busy={safetyBusy} onClick={() => { setSafety(null); void runSafetyCheck(); }}>{tx('Check medication safety')}</Button>
                        )}
                      </div>
                      {shownSafety.local.length > 0 ? (
                        <ul className="space-y-1" data-testid="consult-allergy-conflicts">
                          {shownSafety.local.map((c, i) => (
                            <li key={i} className="text-red-800">
                              <strong>{tx('Allergy conflict')}:</strong> {c.medicationName} · {tx('recorded allergy')} “{c.allergy}”{c.drugClass ? ` (${tx('drug class')}: ${c.drugClass})` : ''}
                            </li>
                          ))}
                        </ul>
                      ) : (
                        <p className="text-slate-700">{tx('No allergy conflict found against the recorded allergies (decision support: not a guarantee of safety).')}</p>
                      )}
                      {shownSafety.serverError && <p className="text-amber-800">{tx('Server check not available')}: {shownSafety.serverError}</p>}
                      {shownSafety.server && (
                        <div data-testid="consult-server-safety">
                          <p className="font-medium text-slate-900">{tx('Server check')}</p>
                          {findingsOf(shownSafety.server).length === 0 ? (
                            <p className="text-slate-700">{tx('No findings from the clinic dataset.')}</p>
                          ) : (
                            <ul className="space-y-1">
                              {findingsOf(shownSafety.server).map((f, i) => (
                                <li key={i} className={isBlockingFinding(f) ? 'text-red-800' : 'text-amber-900'}>
                                  <Badge tone={isBlockingFinding(f) ? 'danger' : 'warn'}>{f.severity}</Badge> {f.type.replace(/_/g, ' ')}: {f.message}
                                </li>
                              ))}
                            </ul>
                          )}
                          {(shownSafety.server.notChecked ?? []).length > 0 && <p className="text-slate-600">{tx('Not checked')}: {shownSafety.server.notChecked.join(', ')}</p>}
                          {shownSafety.server.review && <p className="text-slate-600">{shownSafety.server.review}</p>}
                        </div>
                      )}
                      {shownSafety.uncodedDrugs.length > 0 && <p className="text-slate-600">{tx('Not checked by the server (no drug code)')}: {shownSafety.uncodedDrugs.join(', ')}</p>}
                      {shownSafety.uncodedAllergies.length > 0 && <p className="text-slate-600">{tx('Allergies not coded for the server')}: {shownSafety.uncodedAllergies.join(', ')}</p>}
                      {blocking && (
                        <FormField label={tx('Allergy override reason')} required hint={tx('An allergy conflict blocks signing. Remove the medicine or enter an override reason.')}>
                          {(p) => <input type="text" {...p} value={overrideReason} onChange={(e) => setOverrideReason(e.target.value)} className={inputCls} />}
                        </FormField>
                      )}
                    </div>
                  )}
                </Panel>
                </div>

                {modes.rx === 'server-orders' && (
                  <Panel title={`${tx('Prescription orders for this patient')} (${rxOrders.length})`} data-testid="rx-orders">
                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                      <FormField label={tx('Prescriber licence number')}>
                        {(p) => <input {...p} value={licence} onChange={(e) => setLicence(e.target.value)} className={inputCls} />}
                      </FormField>
                      <FormField label={tx('Signature reference')}>
                        {(p) => <input {...p} value={signatureRef} onChange={(e) => setSignatureRef(e.target.value)} className={inputCls} />}
                      </FormField>
                    </div>
                    {rxOrders.length > 0 && (
                      <ul className="mt-4 border-t border-slate-200/70 divide-y divide-slate-200/70 text-sm">
                        {rxOrders.map((o) => (
                          <li key={o.id} className="py-2 min-h-11 flex flex-wrap items-center gap-2" data-testid="rx-order-row">
                            <Badge>{String(o.state).replace(/_/g, ' ')}</Badge>
                            <span className="text-slate-800 break-words">{o.lines.map((l) => `${l.medicationName} x${l.quantityOrdered}`).join(', ')}</span>
                          </li>
                        ))}
                      </ul>
                    )}
                  </Panel>
                )}

                {/* Plan */}
                <div id="consult-plan" className="scroll-mt-28">
                <Panel title={t.scheduleFollowUpPrompt}>
                  <label className="flex items-center gap-2 min-h-10 text-sm text-slate-800 cursor-pointer">
                    <input type="checkbox" checked={followUpRequired} onChange={(e) => setFollowUpRequired(e.target.checked)} className="w-4 h-4 rounded accent-teal-700" />
                    <span>{tx('Follow-up required')}</span>
                  </label>
                  {followUpRequired && (
                    <div className="mt-3 grid grid-cols-1 sm:grid-cols-2 gap-4">
                      <FormField label={t.followUpDate} required error={fieldErrors.followUpDate || null}>
                        {(p) => <input type="date" {...p} value={followUpDate} min={new Date().toISOString().slice(0, 10)} onChange={(e) => setFollowUpDate(e.target.value)} className={`${inputCls} tabular-nums`} />}
                      </FormField>
                      <FormField label={t.followUpReason}>
                        {(p) => <input type="text" {...p} value={followUpReason} onChange={(e) => setFollowUpReason(e.target.value)} className={inputCls} />}
                      </FormField>
                    </div>
                  )}
                </Panel>
                </div>

                {/* Sign and save */}
                <Panel title={tx('Sign and save')}>
                  <p className="text-sm text-slate-600">
                    {tx('Clinician')}: <span className="font-semibold text-slate-900">{clinicianName || '—'}</span> · {new Date().toLocaleDateString(locale)}
                  </p>
                  {encounterSink.mode === 'api' ? (
                    <p className="mt-2 text-sm text-slate-600" data-testid="server-billing">{tx('Charges are posted by the server (consultation, lab results, dispensing). No invoice is built on this device.')}</p>
                  ) : (
                    <>
                      <label className="mt-2 flex items-center gap-2 min-h-10 text-sm text-slate-800 cursor-pointer">
                        <input type="checkbox" checked={autoGenerateInvoice} onChange={(e) => setAutoGenerateInvoice(e.target.checked)} className="w-4 h-4 rounded accent-teal-700" />
                        <span>
                          {tx('Create the invoice when saving')} ({invoiceEstimate.unpriced > 0 ? `${invoiceEstimate.unpriced} ${tx('without a price')}` : formatXaf(invoiceEstimate.total)})
                        </span>
                      </label>
                      {autoGenerateInvoice && invoiceEstimate.unpriced > 0 && (
                        <UnpricedNotice item={fill('{n} item(s)', { n: invoiceEstimate.unpriced })} category={consultLookup.status === 'unpriced' ? 'consultation' : undefined} language={language} />
                      )}
                    </>
                  )}
                  <div className="mt-4 flex flex-wrap justify-end gap-2">
                    <Button type="submit" busy={saving} className="w-full sm:w-auto">{t.completeEncounter}</Button>
                  </div>
                </Panel>
              </form>

              {/* Server-backed tools: each renders nothing (and sends nothing) unless it is switched on for the facility */}
              <div className="space-y-6">
                <ClinicalScoresPanel language={language} />
                <MedicationSafetyCheckPanel language={language} />
                <ReferralsPanel language={language} patientId={activePatient?.id} />
              </div>
            </>
          )}
        </div>
      </div>

      {labelModalPrescription && activePatient && (
        <PharmacyLabelModal
          prescription={labelModalPrescription}
          patientName={activePatient.fullName}
          clinicNumber={activePatient.clinicNumber}
          language={language}
          onClose={() => setLabelModalPrescription(null)}
        />
      )}
    </Page>
  );
};
