/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Doctor Consultation Workstation
 * Opes Health Systems
 */

import React, { useState, useMemo, useRef, useEffect } from 'react';
import {
  Stethoscope,
  Activity,
  Pill,
  TestTube2,
  CalendarPlus,
  FileCheck2,
  AlertTriangle,
  AlertCircle,
  Plus,
  Trash2,
  CheckCircle,
  HelpCircle,
  Clock,
  Printer,
  Search,
  X,
  User,
  Check,
  Wallet,
} from 'lucide-react';
import {
  Language,
  ClinicalEncounter,
  LabTestOrder,
  PrescribedItem,
  VitalSigns,
  Patient,
  PreconsultRecord,
  CdsAlert,
  InvoiceLine,
} from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { usePatientPickerSource, searchPatientList } from '../api/patientDataSource';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useTriageQueueSource, useEncounterSink, toApiVitals } from '../api/outpatientDataSource';
import { toProblemInfo } from '../api/apiCommon';
import { useModuleApi, useIdempotentWrite } from '../api/moduleSource';
import { collectAll } from '../api/apiCommon';
import { createDiagnosticsApi } from '../api/diagnosticsApi';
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
import { TrendingUp } from 'lucide-react';
import { ClinicalScoresPanel } from './ClinicalScoresPanel.tsx';
import { MedicationSafetyCheckPanel } from './MedicationSafetyPanels.tsx';
import { ReferralsPanel } from './ReferralsPanel.tsx';

/** French text of the strings added by the clinical-workflow fixes (the rest of the screen uses translations.ts). */
const FR: Record<string, string> = {
  'Sign in so the record names the clinician who did it.': 'Connectez-vous pour que le dossier indique le clinicien responsable.',
  'Discard the unsaved consultation draft for this patient?': 'Abandonner le brouillon de consultation non enregistré de ce patient ?',
  'Consultation draft cleared: a different patient was selected.': 'Brouillon de consultation effacé : un autre patient a été sélectionné.',
  'Where each part is saved': 'Où chaque partie est enregistrée',
  'Encounter': 'Consultation', 'Lab orders': 'Examens de laboratoire', 'Prescriptions': 'Prescriptions',
  'server': 'serveur', 'this device': 'cet appareil', 'refused': 'refusé',
  'Lab orders are refused: the encounter is saved on the server but lab orders would stay on this device. Ask an administrator to turn on the diagnostics module too.':
    "Examens refusés : la consultation est enregistrée sur le serveur mais les examens resteraient sur cet appareil. Demandez à un administrateur d'activer aussi le module diagnostics.",
  'Prescribing is refused: pharmacy orders are on the server but the encounter would stay on this device, so the pharmacy would not see them. Ask an administrator to turn on the outpatient module too.':
    "Prescription refusée : les ordonnances de pharmacie sont sur le serveur mais la consultation resterait sur cet appareil, la pharmacie ne les verrait pas. Demandez à un administrateur d'activer aussi le module consultations externes.",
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
};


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
  const [isSearchFocused, setIsSearchFocused] = useState(false);
  const searchContainerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      if (searchContainerRef.current && !searchContainerRef.current.contains(e.target as Node)) {
        setIsSearchFocused(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, []);

  const searchResults = useMemo(() => {
    return pickerSource.patients ? searchPatientList(patients, patientSearchQuery) : offlineDb.searchPatients(patientSearchQuery);
  }, [patientSearchQuery, patients, pickerSource.patients]);

  // Form State
  const clinicianName = authUser?.fullName?.trim() ?? '';
  const clinicianRole: 'doctor' | 'nurse' = authUser?.clinicianRole ?? 'doctor';
  const [licence, setLicence] = useState(authUser?.minSanteId ?? '');
  const [signatureRef, setSignatureRef] = useState('');
  const [pendingRx, setPendingRx] = useState<PrescriptionOrderRequest | null>(null);
  const [examNotes, setExamNotes] = useState('');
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

  // F2: the draft belongs to ONE patient. Any change of the selected patient clears it, so it can never be saved under another patient.
  const draftDirty = !!(examNotes.trim() || primaryDiagnosis.trim() || secondaryDiagnosis.trim() || labTests.length || prescriptions.length);
  const resetDraft = () => {
    setExamNotes(''); setPrimaryDiagnosis(''); setSecondaryDiagnosis(''); setLabTests([]); setPrescriptions([]);
    setNewTestResult(''); setPendingRx(null); setApiWriteError(null);
  };
  const draftOwner = useRef(selectedPatientId);
  useEffect(() => {
    if (draftOwner.current === selectedPatientId) return;
    draftOwner.current = selectedPatientId;
    resetDraft();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedPatientId]);
  const selectPatient = (id: string) => {
    if (id === selectedPatientId) return;
    if (draftDirty && !window.confirm(tx('Discard the unsaved consultation draft for this patient?'))) return;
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
    if (modes.labs === 'refused') { setApiWriteError(tx('Lab orders are refused: the encounter is saved on the server but lab orders would stay on this device. Ask an administrator to turn on the diagnostics module too.')); return; }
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
    if (modes.rx === 'refused') { setApiWriteError(tx('Prescribing is refused: pharmacy orders are on the server but the encounter would stay on this device, so the pharmacy would not see them. Ask an administrator to turn on the outpatient module too.')); return; }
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

    resetDraft();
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

        {/* Patient Search & Quick Switcher */}
        <div ref={searchContainerRef} className="relative w-full sm:w-80 md:w-96">
          <div className="relative">
            <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={patientSearchQuery}
              onChange={(e) => {
                setPatientSearchQuery(e.target.value);
                setIsSearchFocused(true);
              }}
              onFocus={() => setIsSearchFocused(true)}
              placeholder={t.searchConsultationPlaceholder}
              className="w-full pl-9 pr-8 py-2 text-xs sm:text-sm bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 rounded-xl text-slate-900 dark:text-white placeholder-slate-400 focus:outline-none focus:ring-2 focus:ring-teal-500 shadow-xs"
            />
            {patientSearchQuery && (
              <button
                type="button"
                onClick={() => setPatientSearchQuery('')}
                className="absolute right-2.5 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 cursor-pointer p-0.5"
                title="Clear search"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            )}
          </div>

          {/* Autocomplete / Search Results Popover */}
          {isSearchFocused && (
            <div className="absolute left-0 right-0 mt-1.5 z-50 bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-xl shadow-xl max-h-80 overflow-y-auto divide-y divide-slate-100 dark:divide-slate-800">
              <div className="p-2 bg-slate-50 dark:bg-slate-800/60 text-[10px] font-bold uppercase tracking-wider text-slate-500 flex items-center justify-between">
                <span>SQLite Store Search Results</span>
                <span className="font-mono">{searchResults.length} matching</span>
              </div>

              {searchResults.length === 0 ? (
                <div className="p-4 text-center text-xs text-slate-500">
                  No patient matches "{patientSearchQuery}". Check spelling or clinic ID.
                </div>
              ) : (
                searchResults.map((p) => {
                  const queued = preconsultQueue.find((q) => q.patientId === p.id);
                  const isSelected = p.id === selectedPatientId;
                  return (
                    <button
                      key={p.id}
                      type="button"
                      onClick={() => {
                        selectPatient(p.id);
                        setIsSearchFocused(false);
                        setPatientSearchQuery('');
                      }}
                      className={`w-full text-left p-3 hover:bg-slate-50 dark:hover:bg-slate-800/80 transition flex items-center justify-between gap-3 cursor-pointer ${
                        isSelected ? 'bg-teal-50/60 dark:bg-teal-950/40 border-l-4 border-teal-500' : ''
                      }`}
                    >
                      <div className="space-y-0.5 min-w-0">
                        <div className="flex items-center gap-2">
                          <span className="font-semibold text-xs text-slate-900 dark:text-white truncate">
                            {p.fullName}
                          </span>
                          <span className="font-mono text-[10px] px-1.5 py-0.2 rounded bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300">
                            {p.clinicNumber}
                          </span>
                        </div>
                        <div className="text-[11px] text-slate-500 truncate flex items-center gap-1.5">
                          <span>{p.age}y, {p.gender}</span>
                          <span>·</span>
                          <span>{p.village}</span>
                          <span>·</span>
                          <span className="font-mono">{p.id}</span>
                        </div>
                        {queued && (
                          <div className="text-[10px] text-slate-600 dark:text-slate-400 truncate flex items-center gap-1 mt-0.5">
                            <span className="font-semibold text-teal-600 dark:text-teal-400">Chief Complaint:</span>
                            <span className="truncate">{queued.reasonForVisit}</span>
                          </div>
                        )}
                      </div>

                      <div className="shrink-0 flex items-center gap-2">
                        {queued ? (
                          <span
                            className={`text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full ${
                              queued.triageAcuity === 'emergency'
                                ? 'bg-rose-100 text-rose-800 dark:bg-rose-950 dark:text-rose-300'
                                : queued.triageAcuity === 'urgent'
                                ? 'bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300'
                                : 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300'
                            }`}
                          >
                            {queued.triageAcuity}
                          </span>
                        ) : (
                          <span className="text-[10px] text-slate-400 bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded-full">
                            Direct Chart
                          </span>
                        )}
                      </div>
                    </button>
                  );
                })
              )}
            </div>
          )}
        </div>
      </div>

      {/* Quick Queued Patients Switcher Strip */}
      <div className="flex items-center gap-2 overflow-x-auto pb-1 text-xs">
        <span className="text-[11px] font-bold text-slate-400 uppercase tracking-wider whitespace-nowrap">
          Waiting Queue:
        </span>
        {preconsultQueue.length === 0 ? (
          <span className="text-slate-400 text-xs italic">No patients in triage queue</span>
        ) : (
          preconsultQueue.map((item) => {
            const isSelected = item.patientId === selectedPatientId;
            return (
              <button
                key={item.patientId}
                type="button"
                onClick={() => selectPatient(item.patientId)}
                className={`flex items-center gap-1.5 px-3 py-1.5 rounded-full text-xs font-semibold whitespace-nowrap transition cursor-pointer border ${
                  isSelected
                    ? 'bg-teal-600 text-white border-teal-600 shadow-xs'
                    : 'bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-300 border-slate-200 dark:border-slate-800 hover:border-teal-400'
                }`}
              >
                <span>{item.patientName}</span>
                <span
                  className={`px-1.5 py-0.2 rounded-full text-[9px] font-bold uppercase ${
                    isSelected
                      ? 'bg-white/20 text-white'
                      : item.triageAcuity === 'emergency'
                      ? 'bg-rose-100 text-rose-700 dark:bg-rose-950 dark:text-rose-300'
                      : item.triageAcuity === 'urgent'
                      ? 'bg-amber-100 text-amber-700 dark:bg-amber-950 dark:text-amber-300'
                      : 'bg-emerald-100 text-emerald-700 dark:bg-emerald-950 dark:text-emerald-300'
                  }`}
                >
                  {item.triageAcuity}
                </span>
              </button>
            );
          })
        )}
      </div>

      {stockLoadError && (
        <div role="alert" className="p-3 rounded-xl bg-amber-50 border border-amber-200 text-xs text-amber-900">
          Server stock unavailable ({stockLoadError}). Showing the offline formulary on this device.
        </div>
      )}
      {(modes.encounter === 'server' || modes.labs !== 'offline' || modes.rx !== 'offline') && (
        <div className="p-3 rounded-xl border border-slate-200 bg-white text-sm text-slate-800" data-testid="consult-modes">
          <span className="font-semibold">{tx('Where each part is saved')}:</span>{' '}
          {([['Encounter', modes.encounter], ['Lab orders', modes.labs], ['Prescriptions', modes.rx]] as const).map(([k, m], i) => (
            <span key={k}>{i > 0 ? ' · ' : ''}{tx(k)}: <strong className={m === 'refused' ? 'text-rose-700' : ''}>{tx(m === 'offline' ? 'this device' : m === 'refused' ? 'refused' : 'server')}</strong></span>
          ))}
          {modes.labs === 'refused' && <p className="mt-1 text-rose-700">{tx('Lab orders are refused: the encounter is saved on the server but lab orders would stay on this device. Ask an administrator to turn on the diagnostics module too.')}</p>}
          {modes.rx === 'refused' && <p className="mt-1 text-rose-700">{tx('Prescribing is refused: pharmacy orders are on the server but the encounter would stay on this device, so the pharmacy would not see them. Ask an administrator to turn on the outpatient module too.')}</p>}
        </div>
      )}
      {!clinicianName && (
        <div role="alert" className="p-3 rounded-xl bg-amber-50 border border-amber-300 text-amber-900 text-sm">{tx('Sign in so the record names the clinician who did it.')}</div>
      )}
      {pendingRx && orderingApi && (
        <button type="button" onClick={() => void sendRxOrder(pendingRx)} className="px-3 py-2 rounded-lg border border-rose-300 text-rose-800 text-sm font-semibold">{tx('Retry sending the prescription order')}</button>
      )}
      {apiWriteError && (
        <div role="alert" className="p-3.5 rounded-xl bg-rose-50 border border-rose-200 text-rose-800 text-xs flex items-start justify-between gap-3">
          <span>{apiWriteError}</span>
          <button type="button" onClick={() => setApiWriteError(null)} className="font-semibold underline">Dismiss</button>
        </div>
      )}
      {queueSource.mode === 'api' && queueSource.loadError && (
        <div role="alert" className="p-3.5 rounded-xl bg-amber-50 border border-amber-300 text-amber-900 text-xs">
          Could not load the pre-consult queue from the server ({queueSource.loadError}). Showing the offline copy on this device.
        </div>
      )}
      {notification && (
        <div className="p-4 rounded-xl bg-teal-50 dark:bg-teal-950/40 border border-teal-200 dark:border-teal-800 text-teal-800 dark:text-teal-200 flex items-center gap-3 text-sm">
          <CheckCircle className="w-5 h-5 text-teal-600 shrink-0" />
          <span>{notification}</span>
        </div>
      )}

      {!activePatient ? (
        <div className="py-12 bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-8 space-y-6 max-w-2xl mx-auto shadow-xs text-center">
          <div className="w-12 h-12 rounded-2xl bg-teal-50 dark:bg-teal-950/60 text-teal-600 dark:text-teal-400 flex items-center justify-center mx-auto">
            <Stethoscope className="w-6 h-6" />
          </div>

          <div>
            <h2 className="text-lg font-bold text-slate-900 dark:text-white">
              {t.selectPatientPrompt}
            </h2>
            <p className="text-xs text-slate-500 mt-1">
              Search by patient name, clinic number, or ID in the local SQLite storage to open their clinical encounter chart.
            </p>
          </div>

          {/* Embedded Large Search Field */}
          <div className="relative max-w-md mx-auto">
            <Search className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={patientSearchQuery}
              onChange={(e) => setPatientSearchQuery(e.target.value)}
              placeholder="Type patient name or ID (e.g. Maria, p-101, MC-2026-081)..."
              className="w-full pl-10 pr-4 py-2.5 text-sm bg-slate-50 dark:bg-slate-800/80 border border-slate-200 dark:border-slate-700 rounded-xl text-slate-900 dark:text-white placeholder-slate-400 focus:outline-none focus:ring-2 focus:ring-teal-500 shadow-inner"
            />
          </div>

          {/* Instant Search Results Grid */}
          <div className="text-left space-y-2 max-h-64 overflow-y-auto">
            <div className="text-[11px] font-semibold text-slate-400 uppercase tracking-wider px-1">
              Found {searchResults.length} {t.patientsFoundInDb}
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
              {searchResults.slice(0, 6).map((p) => {
                const queued = preconsultQueue.find((q) => q.patientId === p.id);
                return (
                  <button
                    key={p.id}
                    type="button"
                    onClick={() => selectPatient(p.id)}
                    className="p-3 rounded-xl border border-slate-200 dark:border-slate-800 hover:border-teal-500 hover:bg-teal-50/40 dark:hover:bg-teal-950/30 transition text-left cursor-pointer flex items-start justify-between gap-2"
                  >
                    <div>
                      <span className="font-bold text-xs text-slate-900 dark:text-white block">
                        {p.fullName}
                      </span>
                      <span className="font-mono text-[10px] text-teal-600 dark:text-teal-400">
                        {p.clinicNumber} · {p.id}
                      </span>
                      <span className="block text-[11px] text-slate-500 mt-0.5">
                        {p.age}y, {p.village}
                      </span>
                    </div>

                    {queued ? (
                      <span
                        className={`text-[9px] font-bold uppercase px-2 py-0.5 rounded-full ${
                          queued.triageAcuity === 'emergency'
                            ? 'bg-rose-100 text-rose-800 dark:bg-rose-950 dark:text-rose-300'
                            : queued.triageAcuity === 'urgent'
                            ? 'bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300'
                            : 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300'
                        }`}
                      >
                        {queued.triageAcuity}
                      </span>
                    ) : (
                      <span className="text-[9px] text-slate-400 bg-slate-100 dark:bg-slate-800 px-1.5 py-0.5 rounded">
                        Registry
                      </span>
                    )}
                  </button>
                );
              })}
            </div>
          </div>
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

                {/* Real-time CDS Alerts Layer */}
                {cdsAlerts.length > 0 && (
                  <div className="pt-3 border-t border-slate-200 dark:border-slate-700/60 space-y-3">
                    <div className="flex items-center gap-2 text-[10px] font-black text-rose-600 dark:text-rose-400 uppercase tracking-widest">
                      <AlertCircle className="w-3.5 h-3.5" />
                      <span>Critical Decision Alerts Triggered</span>
                    </div>
                    {cdsAlerts.map((alert) => (
                      <div
                        key={alert.id}
                        className={`p-3 rounded-xl border ${
                          alert.severity === 'critical'
                            ? 'bg-rose-50/50 border-rose-200 text-rose-900 dark:bg-rose-950/20 dark:border-rose-900 dark:text-rose-100'
                            : 'bg-amber-50/50 border-amber-200 text-amber-900 dark:bg-amber-950/20 dark:border-amber-900 dark:text-amber-100'
                        }`}
                      >
                        <div className="flex items-center gap-2 mb-1">
                          <h3 className="font-bold text-xs">{alert.title}</h3>
                          <span className={`text-[9px] font-black uppercase px-1.5 py-0.5 rounded ${
                            alert.severity === 'critical' ? 'bg-rose-600 text-white' : 'bg-amber-500 text-white'
                          }`}>
                            {alert.severity}
                          </span>
                        </div>
                        <p className="text-[11px] leading-relaxed mb-2 opacity-80 italic">
                          {alert.message}
                        </p>
                        <div className="p-2 rounded-lg bg-white/40 dark:bg-slate-900/40 border border-white/50 dark:border-slate-800 text-[10px]">
                          <strong className="block mb-0.5 text-slate-500 uppercase tracking-tighter">Clinical Recommendation:</strong>
                          <span>{alert.recommendation}</span>
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            ) : (
              <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl text-xs text-slate-500">
                Direct chart consultation (Pre-consult questionnaire was skipped or not required).
              </div>
            )}

            {/* Historical Vitals Trend Visualization (Recharts) */}
            <div className="pt-2 border-t border-slate-100 dark:border-slate-800">
              <div className="flex items-center justify-between pb-2">
                <button
                  type="button"
                  onClick={() => setShowVitalsChart(!showVitalsChart)}
                  className="flex items-center gap-2 text-xs font-bold text-teal-700 dark:text-teal-400 hover:text-teal-800 dark:hover:text-teal-300 cursor-pointer"
                >
                  <TrendingUp className="w-4 h-4 text-teal-600" />
                  <span>
                    {showVitalsChart
                      ? 'Collapse Longitudinal Vitals Visualization'
                      : 'Show Longitudinal Vitals Visualization (Heart Rate, Blood Pressure, Weight Over Time)'}
                  </span>
                </button>
                <span className="text-[11px] font-mono text-slate-400">
                  SQLite Longitudinal Record
                </span>
              </div>

              {showVitalsChart && (
                <div className="pt-1">
                  <VitalsTrendChart
                    patientId={activePatient.id}
                    patientName={activePatient.fullName}
                    language={language}
                  />
                </div>
              )}
            </div>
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

            {/* 2. Rapid Diagnostic Tests & Central LIS Queue */}
            <div className="bg-white dark:bg-slate-900 rounded-2xl p-6 border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 dark:border-slate-800 pb-3">
                <h2 className="text-base font-semibold text-slate-900 dark:text-white flex items-center gap-2">
                  <TestTube2 className="w-5 h-5 text-teal-600" />
                  <span>{t.labTestsTitle} & Central LIS Integration</span>
                </h2>
                <span className="text-xs font-mono text-slate-500">
                  {patientLisOrders.length} Central LIS Accession(s)
                </span>
              </div>

              {/* Order Test Form */}
              <div className="flex flex-col sm:flex-row items-center gap-3 bg-slate-50 dark:bg-slate-800/40 p-3.5 rounded-xl border border-slate-200 dark:border-slate-800">
                <select
                  value={newTestName}
                  onChange={(e) => setNewTestName(e.target.value)}
                  className="w-full sm:w-2/5 px-3 py-2 text-xs rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white"
                >
                  {LAB_TEST_NAMES.map((n) => <option key={n} value={n}>{n}</option>)}
                </select>

                <input
                  type="text"
                  value={newTestResult}
                  onChange={(e) => setNewTestResult(e.target.value)}
                  aria-label={tx('Point-of-care test (bedside, not a laboratory-released result)')}
                  placeholder={tx('Point-of-care test (bedside, not a laboratory-released result)')}
                  className="w-full sm:w-1/4 px-3 py-2 text-xs rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white"
                />

                <div className="flex items-center gap-2 w-full sm:w-auto">
                  <button
                    type="button"
                    onClick={handleAddLabTest}
                    className="flex-1 sm:flex-initial px-3 py-2 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold whitespace-nowrap transition-colors cursor-pointer"
                  >
                    + {tx('Log point-of-care test')}
                  </button>
                  <button
                    type="button"
                    onClick={handleDispatchToCentralLis}
                    className="flex-1 sm:flex-initial px-3 py-2 rounded-lg border border-teal-600 text-teal-700 dark:text-teal-300 hover:bg-teal-50 dark:hover:bg-teal-950/50 text-xs font-semibold whitespace-nowrap transition-colors cursor-pointer"
                  >
                    Send to Central LIS
                  </button>
                </div>
              </div>

              {/* Recorded Bedside Tests Table */}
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
                        <span className="text-[12px] font-semibold text-slate-600">{tx('Point-of-care')}</span>
                      </div>
                      <button
                        type="button"
                        onClick={() => handleRemoveLabTest(lt.id)}
                        className="text-slate-400 hover:text-rose-600 p-1 cursor-pointer"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    </div>
                  ))}
                </div>
              )}

              {labLoadError && <div role="alert" className="text-sm text-amber-900">{tx('Could not load the lab orders from the server')}: {labLoadError}</div>}
              {/* Active Patient's Central LIS Lab Orders & Verified Results */}
              {patientLisOrders.length > 0 && (
                <div className="space-y-2 pt-2">
                  <div className="text-[11px] font-bold text-slate-500 dark:text-slate-400 uppercase tracking-wider">
                    {tx('Lab orders and results for this patient')} ({patientLisOrders.length})
                  </div>
                  <div className="divide-y divide-slate-200/70 dark:divide-slate-800 border border-slate-200 dark:border-slate-800 rounded-xl overflow-hidden">
                    {patientLisOrders.map((ord) => {
                      const hasCrit = ord.hasCriticalResult ?? ord.results?.some((r) => r.flag === 'critical');
                      return (
                        <div
                          key={ord.id}
                          className="p-3 bg-slate-50/40 dark:bg-slate-800/30 flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-xs"
                        >
                          <div className="space-y-0.5">
                            <div className="flex items-center gap-2 flex-wrap">
                              <span className="font-mono font-bold text-teal-700 dark:text-teal-400">
                                {ord.accessionNumber}
                              </span>
                              <span className="font-bold text-slate-900 dark:text-white">
                                {ord.testName}
                              </span>
                              {hasCrit && (
                                <span className="text-[10px] font-bold uppercase text-rose-600 dark:text-rose-400">
                                  · CRITICAL ABNORMAL
                                </span>
                              )}
                            </div>
                            {ord.results && ord.results.length > 0 ? (
                              <div className="text-[11px] font-mono text-slate-600 dark:text-slate-300">
                                {ord.results
                                  .map((r) => `${r.parameter}: ${r.value} ${r.unit}`)
                                  .join(' · ')}
                              </div>
                            ) : (
                              <div className="text-[11px] text-slate-500 dark:text-slate-400">
                                Status: {ord.specimenStatus.replace('_', ' ')} ({ord.urgency})
                              </div>
                            )}
                          </div>
                          <span className="text-[11px] font-mono font-semibold text-slate-500 dark:text-slate-400 shrink-0 uppercase">
                            {ord.status}
                          </span>
                        </div>
                      );
                    })}
                  </div>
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

              {/* Prescription Helper Component (Weight & Age Dosing) */}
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
                  if (modes.rx === 'refused') { setApiWriteError(tx('Prescribing is refused: pharmacy orders are on the server but the encounter would stay on this device, so the pharmacy would not see them. Ask an administrator to turn on the outpatient module too.')); return; }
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
                      {t.rxDurationDays || t.durationDays}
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

            {modes.rx === 'server-orders' && (
              <div className="bg-white rounded-2xl p-4 border border-slate-200 space-y-3" data-testid="rx-orders">
                <div className="grid sm:grid-cols-2 gap-3 text-sm">
                  <label className="block">{tx('Prescriber licence number')}
                    <input value={licence} onChange={(e) => setLicence(e.target.value)} className="mt-1 w-full px-3 py-2 rounded-lg border border-slate-300" /></label>
                  <label className="block">{tx('Signature reference')}
                    <input value={signatureRef} onChange={(e) => setSignatureRef(e.target.value)} className="mt-1 w-full px-3 py-2 rounded-lg border border-slate-300" /></label>
                </div>
                <h3 className="text-sm font-semibold">{tx('Prescription orders for this patient')} ({rxOrders.length})</h3>
                {rxOrders.length > 0 && (
                  <ul className="text-sm divide-y border rounded-lg">
                    {rxOrders.map((o) => <li key={o.id} className="px-3 py-2" data-testid="rx-order-row"><strong>{o.state}</strong> · {o.lines.map((l) => `${l.medicationName} x${l.quantityOrdered}`).join(', ')}</li>)}
                  </ul>
                )}
              </div>
            )}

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
              <div className="space-y-1.5">
                <div className="text-xs text-slate-500">
                  <span>Clinician: <strong>{clinicianName || '—'}</strong></span>
                  <span className="mx-2">·</span>
                  <span>Date: {new Date().toLocaleDateString()}</span>
                </div>
                {encounterSink.mode === 'api' ? (
                  <p className="text-sm text-slate-700" data-testid="server-billing">{tx('Charges are posted by the server (consultation, lab results, dispensing). No invoice is built on this device.')}</p>
                ) : (<>
                <label className="flex items-center gap-2 text-xs font-semibold text-teal-800 dark:text-teal-300 cursor-pointer">
                  <input
                    type="checkbox"
                    checked={autoGenerateInvoice}
                    onChange={(e) => setAutoGenerateInvoice(e.target.checked)}
                    className="rounded border-slate-300 text-teal-600 focus:ring-teal-500"
                  />
                  <Wallet className="w-3.5 h-3.5 text-teal-600 dark:text-teal-400" />
                  <span>
                    Auto-Generate Hospital Invoice ({invoiceEstimate.unpriced > 0 ? `${invoiceEstimate.unpriced} UNPRICED` : formatXaf(invoiceEstimate.total)} gross · CNPS Co-Pay Auto-Applied)
                  </span>
                </label>
                {autoGenerateInvoice && invoiceEstimate.unpriced > 0 && (
                  <UnpricedNotice item={`${invoiceEstimate.unpriced} item(s)`} category={consultLookup.status === 'unpriced' ? 'consultation' : undefined} language={language} />
                )}
                </>)}
              </div>

              <button
                type="submit"
                className="w-full sm:w-auto px-6 py-3 rounded-xl bg-teal-700 hover:bg-teal-800 text-white font-bold text-sm shadow-xs transition-colors flex items-center justify-center gap-2 cursor-pointer"
              >
                <Printer className="w-4 h-4" />
                <span>{t.completeEncounter}</span>
              </button>
            </div>
          </form>
          {/* Server-backed tools: each renders nothing (and sends nothing) unless its tenant flag is ON */}
          <div className="mt-6 space-y-4">
            <ClinicalScoresPanel language={language} />
            <MedicationSafetyCheckPanel language={language} />
            <ReferralsPanel language={language} patientId={activePatient?.id} />
          </div>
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
