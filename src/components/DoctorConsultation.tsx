/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria consultation screen
 * Opes Health Systems
 */

import React, { useState, useMemo, useRef, useEffect } from 'react';
import { Plus, Trash2, Printer, CheckCircle2, Circle, Loader2 } from 'lucide-react';
import {
  Language,
  ClinicalEncounter,
  LabTestOrder,
  PrescribedItem,
  VitalSigns,
  InvoiceLine,
  TriageAcuity,
} from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { usePatientPickerSource, searchPatientList } from '../api/patientDataSource';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useTriageQueueSource, useEncounterSink, toApiVitals } from '../api/outpatientDataSource';
import { toProblemInfo } from '../api/apiCommon';
import { useModuleApi, useIdempotentWrite } from '../api/moduleSource';
import { collectAll } from '../api/apiCommon';
import { createDiagnosticsApi } from '../api/diagnosticsApi';
import { createLabWorkflowApi, releasedResultsFor, type ReleasedResult } from '../api/labWorkflowApi';
import { toUiLabOrder, type DiagLabOrder } from '../api/diagnosticsSource';
import { buildLabOrder, LAB_TEST_NAMES } from '../api/diagnosticsLabOrder';
import { createOrderingApi, type PrescriptionOrder, type PrescriptionOrderRequest } from '../api/orderingApi';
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

/** French text of the strings added by the clinical-workflow fixes (the rest of the screen uses translations.ts). */
const FR: Record<string, string> = {
  'Sign in so the record names the clinician who did it.': 'Connectez-vous pour que le dossier indique le clinicien responsable.',
  'Discard the unsaved consultation draft for this patient?': 'Abandonner le brouillon de consultation non enregistré de ce patient ?',
  'Consultation draft cleared: a different patient was selected.': 'Brouillon de consultation effacé : un autre patient a été sélectionné.',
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
  'Prescription order not created': "Ordonnance non créée",
  'Retry sending the prescription order': "Renvoyer l'ordonnance",
  'Prescription order sent to the pharmacy.': "Ordonnance envoyée à la pharmacie.",
  'Charges are posted by the server (consultation, lab results, dispensing). No invoice is built on this device.':
    "Les frais sont imputés par le serveur (consultation, résultats d'examens, délivrance). Aucune facture n'est construite sur cet appareil.",
  'Lab order not created': "Examen non créé",
  'Encounter was not saved': "Consultation non enregistrée",
  'Dispatched {test} ({acc}) to the laboratory queue.': "{test} ({acc}) envoyé à la file du laboratoire.",
  'Patients': 'Patients', 'Patient list': 'Liste des patients', 'Waiting': 'En attente', 'All patients': 'Tous les patients',
  'Search patients': 'Rechercher un patient', 'No patients waiting.': 'Aucun patient en attente.', 'No patient found.': 'Aucun patient trouvé.',
  'yrs': 'ans', 'Allergies': 'Allergies', 'Dismiss': 'Fermer',
  'Could not load the pharmacy stock': 'Impossible de charger le stock de la pharmacie',
  'lab orders': 'demandes de laboratoire',
  'Dispensing deducts from the van stock': 'La dispensation est déduite du stock du véhicule',
  'Could not load the pre-consult queue from the server':"Impossible de charger la file de pré-consultation depuis le serveur",
  'Showing the copy saved on this device.': 'Affichage de la copie enregistrée sur cet appareil.',
  'Chief complaint': 'Motif de consultation', 'Symptoms and duration': 'Symptômes et durée',
  'Medication before the visit': 'Médicaments avant la visite', 'Self-medicated': 'Automédication', 'None': 'Aucun', 'Pain': 'Douleur',
  'Blood pressure (mmHg)': 'Tension artérielle (mmHg)', 'Heart rate (bpm)': 'Fréquence cardiaque (bpm)',
  'Temperature (°C)': 'Température (°C)', 'Glucose (mg/dL)': 'Glycémie (mg/dL)',
  'Critical': 'Critique', 'Warning': 'Avertissement', 'Recommended action': 'Action recommandée',
  'No triage record for this visit.': 'Aucun triage enregistré pour cette visite.',
  'Vitals trend': 'Évolution des signes vitaux', 'Show': 'Afficher', 'Hide': 'Masquer',
  'Examination': 'Examen', 'Diagnosis': 'Diagnostic', 'Laboratory tests': 'Examens de laboratoire', 'Test': 'Examen',
  'Send to laboratory': 'Envoyer au laboratoire', 'Remove': 'Retirer', 'days': 'jours', 'Qty': 'Qté', 'Print label': "Imprimer l'étiquette",
  'Follow-up required': 'Suivi nécessaire', 'Sign and save': 'Signer et enregistrer', 'Clinician': 'Clinicien',
  'Create the invoice when saving': "Créer la facture à l'enregistrement", 'without a price': 'sans prix',
  'Encounter checklist': 'Progression de la consultation', 'Vitals': 'Constantes', 'SOAP Note': 'Note SOAP',
  'Medications': 'Médicaments', 'Follow-up': 'Suivi', 'Required': 'Requis', 'Ready to sign': 'Prêt à signer',
  'Auto-saving...': 'Enregistrement auto...', 'Saved to offline SQLite': 'Enregistré en SQLite hors ligne',
};

const ACUITY_TONE: Record<TriageAcuity, BadgeTone> = { emergency: 'danger', urgent: 'warn', routine: 'ok' };
const inputCls = `${controlCls} h-10`;
const noticeCls = 'rounded-xl border px-4 py-3 text-sm';
const iconBtnCls = 'w-10 h-10 shrink-0 inline-flex items-center justify-center rounded-lg text-slate-600 hover:bg-slate-100 hover:text-red-700 cursor-pointer';
interface PickerRow { id: string; name: string; clinicNumber: string; detail?: string; complaint?: string; acuity?: TriageAcuity }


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
  const tx = (k: string) => (language === 'fr' ? FR[k] ?? k : k);
  // F5: the clinician is the signed-in user, never a placeholder name.
  let authUser: { fullName?: string; clinicianRole?: 'doctor' | 'nurse'; minSanteId?: string } | null = null;
  try { authUser = useAuth().currentUser; } catch { authUser = null; }

  const pickerSource = usePatientPickerSource();
  const patients = pickerSource.patients ?? offlineDb.getPatients();
  const queueSource = useTriageQueueSource();
  const encounterSink = useEncounterSink();
  const [apiWriteError, setApiWriteError] = useState<string | null>(null);
  // Flag OFF (or API read failed): the offline queue, exactly as before.
  const preconsultQueue = queueSource.queue ?? offlineDb.getPreconsultQueue();
  // D155: server stock lots only when BOTH the encounter goes to the server (outpatient) AND stock is server-side (orders_medication):
  // the server then deducts on the dispensing event. Otherwise the offline encounter deducts offline stock, so the offline list stays.
  const stockSource = usePharmacyStockSource();
  const serverStock = encounterSink.mode === 'api' && stockSource.mode === 'api';
  const inventory = (serverStock ? stockSource.items : null) ?? offlineDb.getInventory();
  const stockLoadError = serverStock ? stockSource.loadError : null;
  // D154: lab orders go to the diagnostics module when api.diagnostics is ON.
  const diagnosticsApi = useModuleApi('diagnostics', createDiagnosticsApi);
  const labWrite = useIdempotentWrite();
  // F3: prescriptions are server prescription-orders linked to the encounter when api.orders_medication is ON.
  const orderingApi = useModuleApi('orders_medication', createOrderingApi);
  const rxWrite = useIdempotentWrite();
  // F7: the mode of each part, and the combinations that would split a patient's orders between this device and the server.
  const modes = consultationModes(encounterSink.mode === 'api', !!diagnosticsApi, !!orderingApi);

  // Selected Patient Details
  const activePatient = patients.find((p) => p.id === selectedPatientId);
  const activePreconsult = preconsultQueue.find((pc) => pc.patientId === selectedPatientId);

  // Search input & results state
  const [patientSearchQuery, setPatientSearchQuery] = useState('');
  const pickerQuery = useDebouncedValue(patientSearchQuery);
  const [pickerView, setPickerView] = useState<'waiting' | 'all'>('waiting');

  const searchResults = useMemo(() => {
    return pickerSource.patients ? searchPatientList(patients, pickerQuery) : offlineDb.searchPatients(pickerQuery);
  }, [pickerQuery, patients, pickerSource.patients]);

  // Form State
  const clinicianName = authUser?.fullName?.trim() ?? '';
  const clinicianRole: 'doctor' | 'nurse' = authUser?.clinicianRole ?? 'doctor';
  const [licence, setLicence] = useState(authUser?.minSanteId ?? '');
  const [signatureRef, setSignatureRef] = useState('');
  const [pendingRx, setPendingRx] = useState<PrescriptionOrderRequest | null>(null);
  const [examNotes, setExamNotes] = useState(() => offlineDb.getConsultationNoteDraft(selectedPatientId)?.examNotes ?? '');
  const [notesSaveStatus, setNotesSaveStatus] = useState<'idle' | 'saving' | 'saved'>('idle');
  const notesSaveTimerRef = useRef<number | null>(null);
  const [primaryDiagnosis, setPrimaryDiagnosis] = useState('');
  const [secondaryDiagnosis, setSecondaryDiagnosis] = useState('');

  // Lab Tests State
  const [labTests, setLabTests] = useState<LabTestOrder[]>([]);
  const [newTestName, setNewTestName] = useState('Malaria RDT (Ag/Pf)');
  const [newTestResult, setNewTestResult] = useState('');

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
  // One timer, cleared on change and on unmount (no leaking setTimeout).
  useEffect(() => {
    if (!notification) return;
    const id = window.setTimeout(() => setNotification(null), 4500);
    return () => window.clearTimeout(id);
  }, [notification]);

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
    if (!selectedPatientId) {
      setNotesSaveStatus('idle');
      return;
    }
    setNotesSaveStatus('saving');
    const targetPatientId = selectedPatientId;
    notesSaveTimerRef.current = window.setTimeout(() => {
      offlineDb.saveConsultationNoteDraft(targetPatientId, value);
      setNotesSaveStatus(value.trim().length > 0 ? 'saved' : 'idle');
      notesSaveTimerRef.current = null;
    }, 450);
  };

  // F2: the draft belongs to ONE patient. Any change of the selected patient clears it, so it can never be saved under another patient.
  const draftDirty = !!(examNotes.trim() || primaryDiagnosis.trim() || secondaryDiagnosis.trim() || labTests.length || prescriptions.length);
  const resetDraft = (nextPatientId?: string) => {
    clearNotesTimer();
    const restoredNotes = nextPatientId ? offlineDb.getConsultationNoteDraft(nextPatientId)?.examNotes ?? '' : '';
    setExamNotes(restoredNotes);
    setNotesSaveStatus('idle');
    setPrimaryDiagnosis(''); setSecondaryDiagnosis(''); setLabTests([]); setPrescriptions([]);
    setNewTestResult(''); setPendingRx(null); setApiWriteError(null);
  };
  const draftOwner = useRef(selectedPatientId);
  useEffect(() => {
    if (draftOwner.current === selectedPatientId) return;
    draftOwner.current = selectedPatientId;
    resetDraft(selectedPatientId);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedPatientId]);
  const selectPatient = (id: string) => {
    if (id === selectedPatientId) return;
    if (draftDirty && !window.confirm(tx('Discard the unsaved consultation draft for this patient?'))) return;
    if (draftDirty && selectedPatientId) {
      offlineDb.clearConsultationNoteDraft(selectedPatientId);
    }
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
  // The list can switch from the offline formulary to server stock after load: keep the selection on an item that exists.
  useEffect(() => {
    if (!selectedInventoryItem && inventory[0]) setSelectedMedId(inventory[0].id);
  }, [selectedInventoryItem, inventory]);

  const cdsAlerts = useMemo(() => {
    const vitals = activePreconsult?.vitals;
    if (!vitals || (!vitals.systolicBp && !vitals.heartRate && !vitals.temperatureC && !vitals.spO2Percent)) return [];
    return offlineDb.evaluateCdsRules(vitals, activePatient?.age);
  }, [activePreconsult?.vitals, activePatient?.age]);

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
  // Released (validated and signed) results for the ordering clinician, with the server's critical flag. API mode only.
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

  const sendRxOrder = async (input: PrescriptionOrderRequest) => {
    try {
      await rxWrite(input, (key) => orderingApi!.createPrescriptionOrder(input, key));
      setPendingRx(null); setRxTick((n) => n + 1);
      setNotification(tx('Prescription order sent to the pharmacy.'));
    } catch (e) {
      setPendingRx(input);
      setApiWriteError(`${tx('Prescription order not created')}: ${toProblemInfo(e).message}`);
    }
  };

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
    const input = buildLabOrder({
      patientId: activePatient.id,
      testName: newTestName,
      triageAcuity: activePreconsult?.triageAcuity,
      clinicalIndication: primaryDiagnosis || activePreconsult?.reasonForVisit || 'Ordered from Doctor Consultation',
      requestedBy: clinicianName,
    });
    const done = (testName: string, acc: string) => setNotification(tx('Dispatched {test} ({acc}) to the laboratory queue.').replace('{test}', testName).replace('{acc}', acc));
    if (diagnosticsApi) {
      // No offline fallback on failure.
      setApiWriteError(null);
      labWrite(input, (key) => diagnosticsApi.orderLabTest(input, key)).then(
        (created) => { onDataMutated(); setLisRefreshTick((v) => v + 1); done(created.testName, created.accessionNumber); },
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
    setLisRefreshTick((v) => v + 1);
    onDataMutated();
    done(created.testName, created.accessionNumber);
  };

  const handleRemoveLabTest = (id: string) => {
    setLabTests(labTests.filter((lt) => lt.id !== id));
  };

  const handleAddPrescription = () => {
    if (!selectedInventoryItem) return;
    if (modes.rx === 'refused') { setApiWriteError(tx('Prescribing is refused: pharmacy orders are on the server but the encounter would stay on this device, so the pharmacy would not see them. Ask an administrator to turn on server consultations too.')); return; }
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

  const handleSaveEncounter = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!activePatient || !primaryDiagnosis.trim()) return;
    setApiWriteError(null);
    if (!clinicianName) { setApiWriteError(tx('Sign in so the record names the clinician who did it.')); return; }
    if (draftOwner.current !== activePatient.id) return;   // never save a draft under another patient
    const serverRx = modes.rx === 'server-orders' && prescriptions.length > 0;
    if (serverRx && (!licence.trim() || !signatureRef.trim())) { setApiWriteError(tx('Licence number and signature reference are required to send the prescription order.')); return; }

    if (encounterSink.mode === 'api') {
      // API mode: one request carries encounter, lab tests, prescriptions and follow-up. A failure is shown and nothing is written offline.
      // No vitals are invented when none were recorded at triage; auto-billing stays offline-only (revenue_cycle is a separate slice) and is refused.
      try {
        const r = await encounterSink.recordEncounter({
          patientId: activePatient.id,
          preconsultId: activePreconsult?.id ?? null,
          clinicianName,
          clinicianRole,
          chiefComplaint: activePreconsult?.reasonForVisit || 'Medical consultation',
          examinationNotes: examNotes || 'Patient examined, findings consistent with clinical diagnosis.',
          primaryDiagnosis: primaryDiagnosis.trim(),
          secondaryDiagnosis: secondaryDiagnosis.trim() || null,
          vitals: toApiVitals(activePreconsult?.vitals),
          labTests: labTests.map((lt) => ({ testName: lt.testName, result: lt.result, conductedAt: lt.conductedAt, notes: lt.notes ?? null })),
          // Server orders ON: the prescription-order is the single source (sent below, linked by encounterId); the encounter carries none.
          prescriptions: modes.rx === 'server-orders' ? [] : prescriptions,
          followUpRequired,
          followUpDate: followUpRequired ? followUpDate : null,
          followUpReason: followUpRequired ? followUpReason : null,
        });
        queueSource.reload();
        onDataMutated();
        // F6: no client invoice in API mode; the server posts consultation, lab and dispensing charges from its own events.
        setNotification(t.encounterSaved);
        const rxLines = prescriptions;
        onOpenEncounterSlip(serverRx ? { ...r.encounter, prescriptions: rxLines } : r.encounter);
        offlineDb.clearConsultationNoteDraft(activePatient.id);
        resetDraft();
        if (serverRx) {
          await sendRxOrder({
            encounterId: r.encounter.id,
            prescriberLicenceNumber: licence.trim(),
            signatureRef: signatureRef.trim(),
            lines: rxLines.map((l) => ({
              medicationId: l.medicationId, medicationName: l.medicationName, quantity: l.quantityDispensed,
              dosage: l.dosage || null, frequency: l.frequency || null, durationDays: l.durationDays, instructions: l.instructions || null,
            })),
          });
        }
      } catch (err) {
        setApiWriteError(`${tx('Encounter was not saved')}: ${toProblemInfo(err).message}`);
      }
      return;
    }

    const vitalsToRecord: VitalSigns = activePreconsult?.vitals || {}; // not recorded: no demo vitals are stored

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

    let billingNote = '';
    if (autoGenerateInvoice) {
      const labLookups = labTests.map((lt) => lookupItemPrice(priceBook, 'laboratory', lt.testName));
      const rxLookups = prescriptions.map((rx) => lookupItemPrice(priceBook, 'pharmacy', rx.medicationName));
      const missing = [consultLookup, ...labLookups, ...rxLookups].filter((l) => l.status === 'unpriced').length;
      if (missing > 0) {
        billingNote = ` · No invoice was created: ${missing} item(s) are UNPRICED. Set the clinic prices in Prices and setup, then bill from Revenue & Billing.`;
      }
    }
    if (autoGenerateInvoice && billingNote === '') {
      const price = (l: PriceLookup) => (l.status === 'priced' ? l.priceXaf : 0);
      const invoiceLines: InvoiceLine[] = [
        {
          id: `ln-cons-${Date.now()}`,
          description: `${consultLookup.status === 'priced' ? consultLookup.entry.name : 'Medical Consultation'} (${primaryDiagnosis.trim()})`,
          category: 'consultation',
          quantity: 1,
          unitPrice: price(consultLookup),
          total: price(consultLookup),
        },
        ...labTests.map((lt, idx) => {
          const p = price(lookupItemPrice(priceBook, 'laboratory', lt.testName));
          return { id: `ln-lab-${Date.now()}-${idx}`, description: `Diagnostic Lab: ${lt.testName}`, category: 'lab' as const, quantity: 1, unitPrice: p, total: p };
        }),
        ...prescriptions.map((rx, idx) => {
          const p = price(lookupItemPrice(priceBook, 'pharmacy', rx.medicationName));
          return { id: `ln-rx-${Date.now()}-${idx}`, description: `Pharmacy: ${rx.medicationName} (${rx.dosage})`, category: 'pharmacy' as const, quantity: 1, unitPrice: p, total: p };
        }),
      ];
      const subtotal = invoiceLines.reduce((sum, ln) => sum + ln.total, 0);
      const activePolicy = offlineDb
        .getInsurancePolicies()
        .find((pol) => pol.patientId === activePatient.id && pol.status === 'active');
      const coveragePct = activePolicy
        ? activePolicy.coverageLevel === 'VIP'
          ? 90
          : activePolicy.coverageLevel === 'Premium'
          ? 80
          : 70
        : 0;
      const discount = activePolicy ? Math.round((subtotal * coveragePct) / 100) : 0;
      const totalAmount = Math.max(0, subtotal - discount);

      const createdInv = offlineDb.createInvoice({
        patientId: activePatient.id,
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
      billingNote = ` · Auto-Billed Invoice ${createdInv.id.toUpperCase()} (${totalAmount.toLocaleString()} XAF due${
        activePolicy ? `, ${activePolicy.provider} ${coveragePct}% co-pay applied` : ''
      })`;
    }

    onDataMutated();
    setNotification(`${t.encounterSaved}${billingNote}`);

    // Open printable slip
    onOpenEncounterSlip(saved);

    offlineDb.clearConsultationNoteDraft(activePatient.id);
    resetDraft();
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
  const allergies = activePatient ? (activePatient.knownAllergies ?? []).filter((a) => a && a !== 'None known') : [];
  const vitals = activePreconsult?.vitals;
  const hasVitals = Boolean(
    vitals && (vitals.systolicBp || vitals.heartRate || vitals.temperatureC || vitals.spO2Percent || vitals.bloodGlucoseMgDl),
  );
  const encounterSteps = [
    { id: 'consult-vitals', label: tx('Vitals'), done: hasVitals, required: false },
    { id: 'consult-soap', label: tx('SOAP Note'), done: examNotes.trim().length > 0, required: true },
    { id: 'consult-diagnosis', label: tx('Diagnosis'), done: primaryDiagnosis.trim().length > 0, required: true },
    { id: 'consult-meds', label: tx('Medications'), done: prescriptions.length > 0 || rxOrders.length > 0, required: false },
    { id: 'consult-plan', label: tx('Follow-up'), done: !followUpRequired || Boolean(followUpDate.trim()), required: false },
  ];
  const completedStepsCount = encounterSteps.filter((s) => s.done).length;
  const completionPct = Math.round((completedStepsCount / encounterSteps.length) * 100);
  const requiredComplete = encounterSteps.filter((s) => s.required).every((s) => s.done);

  const jumpToSection = (sectionId: string) => {
    const el = document.getElementById(sectionId);
    if (el && typeof el.scrollIntoView === 'function') {
      el.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }
  };

  const refusedLabsMsg = tx('Lab orders are refused: the encounter is saved on the server but lab orders would stay on this device. Ask an administrator to turn on server lab orders too.');
  const refusedRxMsg = tx('Prescribing is refused: pharmacy orders are on the server but the encounter would stay on this device, so the pharmacy would not see them. Ask an administrator to turn on server consultations too.');

  return (
    <Page>
      <PageHeader title={t.consultTitle} subtitle={t.consultSubtitle} />

      {stockLoadError && (
        <div role="alert" className={`${noticeCls} border-amber-200 bg-amber-50 text-amber-900`}>
          {tx('Could not load the pharmacy stock')} ({stockLoadError}). {tx('Showing the copy saved on this device.')}
        </div>
      )}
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
          <Button tone="danger" onClick={() => void sendRxOrder(pendingRx)}>{tx('Retry sending the prescription order')}</Button>
        </div>
      )}
      {apiWriteError && (
        <div role="alert" className={`${noticeCls} border-red-200 bg-red-50 text-red-800 flex flex-wrap items-start justify-between gap-3`}>
          <span className="min-w-0 break-words">{apiWriteError}</span>
          <button type="button" onClick={() => setApiWriteError(null)} className="font-medium underline cursor-pointer">{tx('Dismiss')}</button>
        </div>
      )}
      {queueSource.mode === 'api' && queueSource.loadError && (
        <div role="alert" className={`${noticeCls} border-amber-200 bg-amber-50 text-amber-900`}>
          {tx('Could not load the pre-consult queue from the server')} ({queueSource.loadError}). {tx('Showing the copy saved on this device.')}
        </div>
      )}
      {notification && (
        <div className={`${noticeCls} border-emerald-200 bg-emerald-50 text-emerald-800 break-words`}>{notification}</div>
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
              {/* Visual Encounter Completion Progress Indicator */}
              <div
                data-testid="consultation-progress-indicator"
                className="sticky top-0 z-20 rounded-xl border border-[#1d4f91]/20 bg-white/95 backdrop-blur-md p-3.5 shadow-sm space-y-2.5"
                role="region"
                aria-label={tx('Encounter checklist')}
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <span className="text-xs font-semibold text-[#0f2340] uppercase tracking-wider">
                      {tx('Encounter checklist')}
                    </span>
                    {requiredComplete && (
                      <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-emerald-50 border border-emerald-200 text-emerald-800 text-[11px] font-semibold">
                        <CheckCircle2 className="w-3 h-3" aria-hidden="true" />
                        {tx('Ready to sign')}
                      </span>
                    )}
                  </div>
                  <span className="text-xs font-semibold text-[#1d4f91] tabular-nums">
                    {completedStepsCount}/{encounterSteps.length} · {completionPct}%
                  </span>
                </div>

                {/* Progress Bar */}
                <div
                  className="w-full h-2 rounded-full bg-slate-100 overflow-hidden border border-slate-200/70"
                  role="progressbar"
                  aria-valuenow={completionPct}
                  aria-valuemin={0}
                  aria-valuemax={100}
                >
                  <div
                    className={`h-full rounded-full transition-all duration-300 ${
                      completionPct === 100 ? 'bg-emerald-600' : 'bg-[#1d4f91]'
                    }`}
                    style={{ width: `${completionPct}%` }}
                  />
                </div>

                {/* Interactive Milestone Stepper */}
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
                        <Circle
                          className={`w-3.5 h-3.5 shrink-0 ${step.required ? 'text-amber-600' : 'text-slate-400'}`}
                          aria-hidden="true"
                        />
                      )}
                      <span className="truncate">{step.label}</span>
                      {step.required && !step.done && (
                        <span className="ml-auto text-[10px] font-semibold text-amber-700 shrink-0">*</span>
                      )}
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
                        <span className="px-1.5 py-0.5 rounded bg-slate-100 text-slate-700 text-xs font-semibold">
                          Age: {activePatient.age}
                        </span>
                        <span className="px-1.5 py-0.5 rounded bg-slate-100 text-slate-700 text-xs font-semibold uppercase">
                          Gender: {activePatient.gender === 'male' ? 'M' : activePatient.gender === 'female' ? 'F' : activePatient.gender}
                        </span>
                      </div>
                    </div>
                    <p className="mt-1 text-sm text-slate-600 flex flex-wrap gap-x-2 gap-y-0.5">
                      <span>{activePatient.clinicNumber}</span>
                      <span>· {activePatient.age} {tx('yrs')}</span>
                      <span className="capitalize">· {activePatient.gender}</span>
                      <span aria-hidden="true">·</span>
                      <span>Village: {activePatient.village}</span>
                      <span>· {activePatient.phone}</span>
                    </p>
                    {allergies.length > 0 && (
                      <div className="mt-2 flex flex-wrap items-center gap-1.5">
                        <span className="text-xs font-medium text-slate-600">{tx('Allergies')}</span>
                        {allergies.map((a) => <Badge key={a} tone="danger" className="!whitespace-normal">{a}</Badge>)}
                      </div>
                    )}
                  </div>
                  {activePreconsult && <Badge tone={ACUITY_TONE[activePreconsult.triageAcuity]}>{t[activePreconsult.triageAcuity]}</Badge>}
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
                        <dd className="text-slate-900 break-words">
                          {activePreconsult.tookPriorMedication ? (activePreconsult.priorMedicationDetails || tx('Self-medicated')) : tx('None')}
                        </dd>
                      </div>
                      <div className="min-w-0">
                        <dt className="text-xs text-slate-500">{tx('Pain')}</dt>
                        <dd className="text-slate-900 tabular-nums">{activePreconsult.painScore}/10</dd>
                      </div>
                    </dl>

                    {vitals && (
                      <dl className="mt-4 pt-4 border-t border-slate-200/70 grid grid-cols-2 sm:grid-cols-3 xl:grid-cols-5 gap-4 text-sm tabular-nums">
                        {vitals.systolicBp && vitals.diastolicBp && (
                          <div><dt className="text-xs text-slate-500">{tx('Blood pressure (mmHg)')}</dt><dd className="text-slate-900">{vitals.systolicBp}/{vitals.diastolicBp}</dd></div>
                        )}
                        {vitals.heartRate && (
                          <div><dt className="text-xs text-slate-500">{tx('Heart rate (bpm)')}</dt><dd className="text-slate-900">{vitals.heartRate}</dd></div>
                        )}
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
                      </dl>
                    )}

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

              <Panel
                title={tx('Vitals trend')}
                actions={<Button size="sm" tone="plain" aria-expanded={showVitalsChart} onClick={() => setShowVitalsChart(!showVitalsChart)}>{tx(showVitalsChart ? 'Hide' : 'Show')}</Button>}
              >
                {showVitalsChart && (
                  <VitalsTrendChart patientId={activePatient.id} patientName={activePatient.fullName} language={language} />
                )}
              </Panel>

              <form onSubmit={handleSaveEncounter} className="space-y-6">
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
                        className={`inline-flex items-center gap-1.5 text-xs font-medium ${
                          notesSaveStatus === 'saving' ? 'text-[#1d4f91]' : 'text-emerald-700'
                        }`}
                      >
                        {notesSaveStatus === 'saving' ? (
                          <>
                            <Loader2 className="w-3.5 h-3.5 animate-spin shrink-0" aria-hidden="true" />
                            <span>{tx('Auto-saving...')}</span>
                          </>
                        ) : (
                          <>
                            <CheckCircle2 className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
                            <span>{tx('Saved to offline SQLite')}</span>
                          </>
                        )}
                      </span>
                    ) : undefined
                  }
                >
                  <FormField label={t.examNotesTitle}>
                    {(p) => (
                      <textarea {...p} rows={4} value={examNotes} onChange={(e) => handleExamNotesChange(e.target.value)} placeholder={t.examNotesPlaceholder} className={`${controlCls} leading-relaxed`} />
                    )}
                  </FormField>
                </Panel>
                </div>

                {/* Diagnosis */}
                <div id="consult-diagnosis" className="scroll-mt-28">
                <Panel title={tx('Diagnosis')}>
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <FormField label={t.primaryDiagnosis} required>
                      {(p) => (
                        <input type="text" required {...p} value={primaryDiagnosis} onChange={(e) => setPrimaryDiagnosis(e.target.value)} placeholder="e.g. Malaria (Uncomplicated)" className={inputCls} />
                      )}
                    </FormField>
                    <FormField label={t.secondaryDiagnosis}>
                      {(p) => (
                        <input type="text" {...p} value={secondaryDiagnosis} onChange={(e) => setSecondaryDiagnosis(e.target.value)} placeholder="e.g. Mild dehydration, Nutritional deficiency" className={inputCls} />
                      )}
                    </FormField>
                    <div className="sm:col-span-2">
                      <div className="text-xs text-slate-600 mb-2">{t.commonDiagnoses}</div>
                      <div className="flex flex-wrap gap-2">
                        {commonDiagnoses.map((diag) => (
                          <Button key={diag} size="sm" tone="plain" onClick={() => setPrimaryDiagnosis(diag)}>{diag}</Button>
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
                    <FormField label={tx('Point-of-care test (bedside, not a laboratory-released result)')}>
                      {(p) => <input type="text" {...p} value={newTestResult} onChange={(e) => setNewTestResult(e.target.value)} className={inputCls} />}
                    </FormField>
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
                            <div className="text-xs text-slate-500 mt-1">{tx('Signed by')} {r.version.signedBy} · {new Date(r.version.signedAt).toLocaleString()}</div>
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
                                  <div className="text-slate-700 tabular-nums break-words">
                                    {ord.results.map((r) => `${r.parameter}: ${r.value} ${r.unit}`).join(' · ')}
                                  </div>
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

                {/* Prescription */}
                <div id="consult-meds" className="scroll-mt-28">
                <Panel title={t.rxTitle} actions={<span className="text-xs text-slate-500">{tx('Dispensing deducts from the van stock')}</span>}>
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
                      setDurationDays(data.durationDays);
                      setQuantityDispensed(data.quantityDispensed);
                      setInstructions(data.instructions);
                      setNotification(`Prescription Helper loaded: ${data.medicationName} (${data.dosage})`);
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
                      setNotification(
                        `Prescription Helper added: ${data.medicationName} (${data.dosage}) directly to prescription chart.`
                      );
                    }}
                  />

                  <div className="mt-4 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
                    <FormField label={t.selectMedication}>
                      {(p) => (
                        <select {...p} value={selectedMedId} onChange={(e) => setSelectedMedId(e.target.value)} className={inputCls}>
                          {inventory.map((item) => (
                            <option key={item.id} value={item.id}>
                              {item.name} ({item.stockQuantity} {item.unit} {t.stockAvailable})
                            </option>
                          ))}
                        </select>
                      )}
                    </FormField>
                    <FormField label={t.dosage}>
                      {(p) => <input type="text" {...p} value={dosage} onChange={(e) => setDosage(e.target.value)} placeholder="e.g. 500mg or 1 strip" className={inputCls} />}
                    </FormField>
                    <FormField label={t.frequency}>
                      {(p) => (
                        <select {...p} value={frequency} onChange={(e) => setFrequency(e.target.value)} className={inputCls}>
                          <option value={t.freqTDS}>{t.freqTDS}</option>
                          <option value={t.freqBD}>{t.freqBD}</option>
                          <option value={t.freqOD}>{t.freqOD}</option>
                          <option value={t.freqQDS}>{t.freqQDS}</option>
                          <option value={t.freqPRN}>{t.freqPRN}</option>
                        </select>
                      )}
                    </FormField>
                    <FormField label={t.rxDurationDays || t.durationDays}>
                      {(p) => <input type="number" min="1" max="90" {...p} value={durationDays} onChange={(e) => setDurationDays(parseInt(e.target.value, 10))} className={`${inputCls} tabular-nums`} />}
                    </FormField>
                    <FormField label={t.quantity}>
                      {(p) => <input type="number" min="1" max="200" {...p} value={quantityDispensed} onChange={(e) => setQuantityDispensed(parseInt(e.target.value, 10))} className={`${inputCls} tabular-nums`} />}
                    </FormField>
                    <FormField label={t.instructions}>
                      {(p) => <input type="text" {...p} value={instructions} onChange={(e) => setInstructions(e.target.value)} placeholder="e.g. Take with food, finish course" className={inputCls} />}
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
                            <div className="font-semibold text-slate-900 break-words">
                              {p.medicationName} <span className="font-normal text-slate-700">{p.dosage}</span>
                            </div>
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
                      <FormField label={t.followUpDate} required>
                        {(p) => <input type="date" required {...p} value={followUpDate} onChange={(e) => setFollowUpDate(e.target.value)} className={`${inputCls} tabular-nums`} />}
                      </FormField>
                      <FormField label={t.followUpReason}>
                        {(p) => <input type="text" {...p} value={followUpReason} onChange={(e) => setFollowUpReason(e.target.value)} placeholder="e.g. Check temperature and fever resolution, BP check" className={inputCls} />}
                      </FormField>
                    </div>
                  )}
                </Panel>
                </div>

                {/* Sign and save */}
                <Panel title={tx('Sign and save')}>
                  <p className="text-sm text-slate-600">
                    {tx('Clinician')}: <span className="font-semibold text-slate-900">{clinicianName || '—'}</span> · {new Date().toLocaleDateString()}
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
                        <UnpricedNotice item={`${invoiceEstimate.unpriced} item(s)`} category={consultLookup.status === 'unpriced' ? 'consultation' : undefined} language={language} />
                      )}
                    </>
                  )}
                  <div className="mt-4 flex flex-wrap justify-end gap-2">
                    <Button type="submit" className="w-full sm:w-auto">{t.completeEncounter}</Button>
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
