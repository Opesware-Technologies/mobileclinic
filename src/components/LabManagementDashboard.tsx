/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Laboratory Management Dashboard & Specimen Tracking System (LIS)
 * Developed for Cameroon National Health Architecture & Opes Health Systems
 */

import React, { useEffect, useId, useMemo, useRef, useState } from 'react';
import { CheckCircle2, Plus, Printer, X, QrCode } from 'lucide-react';
import {
  Language,
  LabOrderRequest,
  LabTestCategory,
  LabUrgency,
  LabResultItem,
} from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useAuth } from '../context/AuthContext.tsx';
import { useDiagnosticsSource, isCriticalOrder, toUiLabOrder } from '../api/diagnosticsSource';
import { emergencyBroadcastService } from '../services/emergencyBroadcastService.ts';
import {
  buildCriticalLabEventFromOrder,
  labCriticalAlertService,
} from '../services/labCriticalAlertService.ts';
import { LabReleaseActions } from './LabReleaseActions.tsx';
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list.tsx';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls, type BadgeTone } from './ui/index.tsx';
import { Page, Panel, Segmented, StatGrid, StatTile, Toolbar } from './ui/page.tsx';
import { Dialog } from './ui/dialog.tsx';
import { ClinicalPatientPicker, type PickedPatient } from './ClinicalPatientPicker.tsx';
import { anyRole, effectiveRoles } from '../auth/effectiveRoles';
import { useModuleApi } from '../api/moduleSource';
import { newIdempotencyKey, toProblemInfo } from '../api/apiCommon';
import { createResultAcknowledgementApi, RESULT_ACK_ROLES, type ResultLoop } from '../api/resultAcknowledgementApi';
import type { AppRole } from '../types/index.ts';

/**
 * Who may do what on the lab bench. Mirrors the server role lists (src/test/resources/authz/expected-roles.json); an action the server
 * would refuse is not offered. The doctor (clinician) may order, collect/receive/reject, enter results, release, cancel and acknowledge.
 */
export const LAB_ROLES = {
  order: ['clinician'],
  specimen: ['clinician', 'lab_technician'],   // feat/rbac-tightening: admin removed (clinical content; break-glass reads only)
  results: ['clinician', 'lab_technician'],
  release: ['clinician', 'lab_technician'],
  cancel: ['clinician'],   // feat/rbac-tightening: admin removed
  acknowledge: RESULT_ACK_ROLES,
} as const satisfies Record<string, readonly AppRole[]>;

const fieldCls = `${controlCls} h-10`;

type Labels = Record<string, { en: string; fr: string }>;
const CATEGORY_LABELS: Labels = {
  hematology: { en: 'Haematology', fr: 'Hématologie' },
  parasitology: { en: 'Parasitology', fr: 'Parasitologie' },
  biochemistry: { en: 'Biochemistry', fr: 'Biochimie' },
  microbiology: { en: 'Microbiology', fr: 'Microbiologie' },
  serology: { en: 'Serology', fr: 'Sérologie' },
  urinalysis: { en: 'Urinalysis', fr: 'Analyse d’urine' },
};
const SPECIMEN_LABELS: Labels = {
  blood: { en: 'Whole blood', fr: 'Sang total' },
  serum: { en: 'Serum', fr: 'Sérum' },
  urine: { en: 'Urine', fr: 'Urine' },
  stool: { en: 'Stool', fr: 'Selles' },
  sputum: { en: 'Sputum', fr: 'Crachat' },
  swab: { en: 'Swab', fr: 'Écouvillon' },
  csf: { en: 'CSF', fr: 'LCR' },
};
const URGENCY_LABELS: Labels = {
  routine: { en: 'Routine', fr: 'Routine' },
  urgent: { en: 'Urgent', fr: 'Urgent' },
  stat_emergency: { en: 'Emergency', fr: 'Urgence vitale' },
};
const FLAG_LABELS: Labels = {
  normal: { en: 'Normal', fr: 'Normal' },
  low: { en: 'Low', fr: 'Bas' },
  high: { en: 'High', fr: 'Élevé' },
  critical: { en: 'Critical', fr: 'Critique' },
};

interface LabManagementDashboardProps {
  language: Language;
  onDataMutated?: () => void;
}

// Predefined test presets for Cameroonian primary and district hospitals
const STANDARD_TEST_PRESETS: Array<{
  category: LabTestCategory;
  name: string;
  specimenType: 'blood' | 'serum' | 'urine' | 'sputum' | 'swab' | 'stool' | 'csf';
  defaultParameters: Array<{
    parameter: string;
    unit: string;
    referenceRange: string;
    defaultValue?: string;
  }>;
}> = [
  {
    category: 'hematology',
    name: 'Complete Blood Count (NFS / Hémogramme)',
    specimenType: 'blood',
    defaultParameters: [
      { parameter: 'Hemoglobin (Hb)', unit: 'g/dL', referenceRange: '11.5 - 16.0' },
      { parameter: 'Hematocrit (Hct)', unit: '%', referenceRange: '36.0 - 48.0' },
      { parameter: 'White Blood Cells (WBC)', unit: '10^3/µL', referenceRange: '4.0 - 11.0' },
      { parameter: 'Platelets', unit: '10^3/µL', referenceRange: '150 - 450' },
      { parameter: 'Mean Corpuscular Volume (MCV)', unit: 'fL', referenceRange: '80.0 - 100.0' },
    ],
  },
  {
    category: 'parasitology',
    name: 'Thick Blood Smear & Rapid Malaria Test (GE / TDR Palu)',
    specimenType: 'blood',
    defaultParameters: [
      { parameter: 'Rapid Diagnostic Test (TDR Pf/Pan)', unit: 'qualitative', referenceRange: 'Negative' },
      { parameter: 'Thick Blood Film (Goutte Épaisse)', unit: 'trophozoites/µL', referenceRange: 'Negative' },
      { parameter: 'Plasmodium Species', unit: 'species', referenceRange: 'None observed' },
    ],
  },
  {
    category: 'biochemistry',
    name: 'Fasting Blood Glucose & Glycated Hemoglobin (HbA1c)',
    specimenType: 'serum',
    defaultParameters: [
      { parameter: 'Fasting Blood Glucose', unit: 'mg/dL', referenceRange: '70 - 110' },
      { parameter: 'Glycated Hemoglobin (HbA1c)', unit: '%', referenceRange: '4.0 - 5.6' },
      { parameter: 'Serum Ketones', unit: 'qualitative', referenceRange: 'Negative' },
    ],
  },
  {
    category: 'biochemistry',
    name: 'Renal Function & Electrolytes (Urea, Creatinine, eGFR)',
    specimenType: 'serum',
    defaultParameters: [
      { parameter: 'Serum Creatinine', unit: 'mg/dL', referenceRange: '0.7 - 1.3' },
      { parameter: 'Serum Urea', unit: 'g/L', referenceRange: '0.15 - 0.45' },
      { parameter: 'eGFR (CKD-EPI)', unit: 'mL/min/1.73m²', referenceRange: '> 90' },
      { parameter: 'Potassium (K+)', unit: 'mmol/L', referenceRange: '3.5 - 5.1' },
      { parameter: 'Sodium (Na+)', unit: 'mmol/L', referenceRange: '135 - 145' },
    ],
  },
  {
    category: 'biochemistry',
    name: 'Liver Function Panel (ALAT, ASAT, Total Bilirubin)',
    specimenType: 'serum',
    defaultParameters: [
      { parameter: 'ALAT (SGPT)', unit: 'IU/L', referenceRange: '10 - 45' },
      { parameter: 'ASAT (SGOT)', unit: 'IU/L', referenceRange: '10 - 40' },
      { parameter: 'Total Bilirubin', unit: 'mg/dL', referenceRange: '0.2 - 1.2' },
      { parameter: 'Alkaline Phosphatase', unit: 'IU/L', referenceRange: '40 - 130' },
    ],
  },
  {
    category: 'microbiology',
    name: 'Stool Parasitology & Direct Examination (KOP)',
    specimenType: 'stool',
    defaultParameters: [
      { parameter: 'Macroscopic Appearance', unit: 'consistency', referenceRange: 'Formed / Soft' },
      { parameter: 'Helminth Ova / Parasite Cysts', unit: 'microscopic', referenceRange: 'None observed' },
      { parameter: 'Protozoan Trophozoites', unit: 'microscopic', referenceRange: 'None observed' },
      { parameter: 'Red / White Blood Cells', unit: 'per HPF', referenceRange: 'None / Rare' },
    ],
  },
  {
    category: 'urinalysis',
    name: 'Urinalysis Reagent Strip (10 Parameters)',
    specimenType: 'urine',
    defaultParameters: [
      { parameter: 'Protein / Albumin', unit: 'qualitative', referenceRange: 'Negative' },
      { parameter: 'Glucose', unit: 'qualitative', referenceRange: 'Negative' },
      { parameter: 'Leukocyte Esterase', unit: 'qualitative', referenceRange: 'Negative' },
      { parameter: 'Nitrites', unit: 'qualitative', referenceRange: 'Negative' },
      { parameter: 'Blood / Hemoglobin', unit: 'qualitative', referenceRange: 'Negative' },
      { parameter: 'pH', unit: 'pH scale', referenceRange: '5.0 - 7.5' },
    ],
  },
  {
    category: 'serology',
    name: 'Typhoid Serology (Widal & Felix) + HIV 1/2 Screening',
    specimenType: 'serum',
    defaultParameters: [
      { parameter: 'Salmonella Typhi O Antigen', unit: 'titer', referenceRange: '< 1/80' },
      { parameter: 'Salmonella Typhi H Antigen', unit: 'titer', referenceRange: '< 1/80' },
      { parameter: 'HIV 1/2 Determine / Stat-Pak', unit: 'qualitative', referenceRange: 'Non-Reactive' },
    ],
  },
];

export const LabManagementDashboard: React.FC<LabManagementDashboardProps> = ({
  language,
  onDataMutated,
}) => {
  const { currentUser } = useAuth();
  const myRoles = effectiveRoles(currentUser?.role, currentUser?.roles);
  const may = (k: keyof typeof LAB_ROLES) => anyRole(myRoles, LAB_ROLES[k]);
  const [searchQuery, setSearchQuery] = useState('');
  const [selectedCategory, setSelectedCategory] = useState<string>('all');
  const [selectedStatusTab, setSelectedStatusTab] = useState<string>('all');
  const [selectedUrgency, setSelectedUrgency] = useState<string>('all');

  // Modals state
  const [isOrderModalOpen, setIsOrderModalOpen] = useState(false);
  const [collectingOrder, setCollectingOrder] = useState<LabOrderRequest | null>(null);
  const [recordingOrder, setRecordingOrder] = useState<LabOrderRequest | null>(null);
  const [viewingReportOrder, setViewingReportOrder] = useState<LabOrderRequest | null>(null);

  // Form states for New Order Modal
  const [orderPatientId, setOrderPatientId] = useState('');
  const [orderPatient, setOrderPatient] = useState<PickedPatient | null>(null);
  const [orderCategory, setOrderCategory] = useState<LabTestCategory>('hematology');
  const [orderTestName, setOrderTestName] = useState('Complete Blood Count (NFS / Hémogramme)');
  const [orderSpecimenType, setOrderSpecimenType] = useState<'blood' | 'serum' | 'urine' | 'sputum' | 'swab' | 'stool' | 'csf'>('blood');
  const [orderUrgency, setOrderUrgency] = useState<LabUrgency>('routine');
  const [orderIndication, setOrderIndication] = useState('');

  // Form states for Results Entry Modal
  const [resultItems, setResultItems] = useState<LabResultItem[]>([]);
  const [interpretationText, setInterpretationText] = useState('');
  const [technicianName, setTechnicianName] = useState(currentUser?.fullName ?? '');

  // Collection modal state
  const [collectorName, setCollectorName] = useState(currentUser?.fullName ?? '');
  const [containerBarcode, setContainerBarcode] = useState('');

  // DataSource switch: flag api.diagnostics OFF => source rows are null and the old offline path below is untouched.
  const source = useDiagnosticsSource();
  const apiMode = source.mode === 'api';
  const [actionError, setActionError] = useState<string | null>(null);
  /** Runs an API write; the error is shown (never a silent offline fallback). Resolves true on success. */
  const runApiWrite = async (label: string, fn: () => Promise<unknown>): Promise<boolean> => {
    try {
      await fn();
      setActionError(null);
      onDataMutated?.();
      return true;
    } catch (err) {
      setActionError(`${label}: ${toProblemInfo(err).message}`);
      return false;
    }
  };
  const [, setOfflineTick] = useState(0);
  const labOrders: Array<ReturnType<typeof offlineDb.getLabOrders>[number] & { hasCriticalResult?: boolean }> = source.labOrders ?? offlineDb.getLabOrders();
  const patients = apiMode ? [] : offlineDb.getPatients();

  // Track already-finalized critical lab orders so initial mount does not trigger alerts for historical results
  const knownFinalizedCriticalRef = useRef<Set<string> | null>(null);
  const apiInitialSeededRef = useRef(false);

  // Real-time critical lab notification listener (WebSocket + BroadcastChannel + local finalizations)
  useEffect(() => {
    const unsubscribeAlerts = labCriticalAlertService.subscribe((event) => {
      emergencyBroadcastService.triggerCriticalLabAlert(event);
      if (apiMode) {
        source.reload();
      } else {
        setOfflineTick((n) => n + 1);
      }
    });

    return () => {
      unsubscribeAlerts();
    };
  }, [apiMode, source.reload]);

  // Listen for offline SQLite lab order finalizations and publish critical results in real time
  useEffect(() => {
    if (knownFinalizedCriticalRef.current === null) {
      const initial = new Set<string>();
      for (const order of offlineDb.getLabOrders()) {
        if (order.status === 'completed' && isCriticalOrder(order)) {
          const key = `${order.id}:${order.completedAt ?? 'completed'}`;
          initial.add(key);
          labCriticalAlertService.markOrderEventKnown(order.id, order.completedAt);
        }
      }
      knownFinalizedCriticalRef.current = initial;
    }

    const unsubscribeDb = offlineDb.subscribe(() => {
      setOfflineTick((n) => n + 1);
      if (apiMode) return;
      const seen = knownFinalizedCriticalRef.current ?? new Set<string>();
      for (const order of offlineDb.getLabOrders()) {
        if (order.status === 'completed' && isCriticalOrder(order)) {
          const key = `${order.id}:${order.completedAt ?? 'completed'}`;
          if (!seen.has(key)) {
            seen.add(key);
            const event = buildCriticalLabEventFromOrder(order);
            if (event) {
              labCriticalAlertService.publishCriticalLabResult(event);
            }
          }
        }
      }
    });

    return () => {
      unsubscribeDb();
    };
  }, [apiMode]);

  // In API mode, detect newly finalized critical lab results synced from the diagnostics server
  useEffect(() => {
    if (!apiMode || !source.labOrders) {
      apiInitialSeededRef.current = false;
      return;
    }
    const seen = knownFinalizedCriticalRef.current ?? new Set<string>();
    knownFinalizedCriticalRef.current = seen;

    if (!apiInitialSeededRef.current) {
      // Seed initial server snapshot once loaded (ignore empty loading array until first non-empty sync or subsequent update)
      if (source.labOrders.length === 0) return;
      for (const order of source.labOrders) {
        if (order.status === 'completed' && isCriticalOrder(order)) {
          const key = `${order.id}:${order.completedAt ?? 'completed'}`;
          seen.add(key);
          labCriticalAlertService.markOrderEventKnown(order.id, order.completedAt);
        }
      }
      apiInitialSeededRef.current = true;
      return;
    }

    for (const order of source.labOrders) {
      if (order.status === 'completed' && isCriticalOrder(order)) {
        const key = `${order.id}:${order.completedAt ?? 'completed'}`;
        if (!seen.has(key)) {
          seen.add(key);
          const event = buildCriticalLabEventFromOrder(order);
          if (event) {
            labCriticalAlertService.publishCriticalLabResult(event);
          }
        }
      }
    }
  }, [apiMode, source.labOrders]);

  // Statistics calculation
  const stats = useMemo(() => {
    const total = labOrders.length;
    const pendingCollection = labOrders.filter((o) => o.specimenStatus === 'pending_collection').length;
    const inProcessing = labOrders.filter(
      (o) => o.specimenStatus === 'collected' || o.specimenStatus === 'received' || o.specimenStatus === 'processing'
    ).length;
    const completed = labOrders.filter((o) => o.status === 'completed').length;
    const criticalFlags = labOrders.filter((o) => isCriticalOrder(o)).length;

    return { total, pendingCollection, inProcessing, completed, criticalFlags };
  }, [labOrders]);

  // Filtered orders
  const debouncedSearch = useDebouncedValue(searchQuery);
  const filteredOrders = useMemo(() => {
    const q = debouncedSearch.trim().toLowerCase();
    return labOrders.filter((order) => {
      // Search
      const matchesSearch =
        q === '' ||
        order.patientName.toLowerCase().includes(q) ||
        order.clinicNumber.toLowerCase().includes(q) ||
        order.accessionNumber.toLowerCase().includes(q) ||
        order.testName.toLowerCase().includes(q);

      // Category
      const matchesCategory =
        selectedCategory === 'all' || order.testCategory === selectedCategory;

      // Urgency
      const matchesUrgency =
        selectedUrgency === 'all' || order.urgency === selectedUrgency;

      // Status
      let matchesStatus = true;
      if (selectedStatusTab === 'pending_collection') {
        matchesStatus = order.specimenStatus === 'pending_collection';
      } else if (selectedStatusTab === 'in_lab') {
        matchesStatus =
          order.specimenStatus === 'collected' ||
          order.specimenStatus === 'received' ||
          order.specimenStatus === 'processing';
      } else if (selectedStatusTab === 'completed') {
        matchesStatus = order.status === 'completed';
      } else if (selectedStatusTab === 'critical') {
        matchesStatus = isCriticalOrder(order);
      }

      return matchesSearch && matchesCategory && matchesUrgency && matchesStatus;
    });
  }, [labOrders, debouncedSearch, selectedCategory, selectedUrgency, selectedStatusTab]);
  const pg = usePagination(filteredOrders, {
    pageSize: 20,
    resetKey: `${debouncedSearch}|${selectedCategory}|${selectedUrgency}|${selectedStatusTab}`,
  });

  // Handle Preset Selection in Order Modal
  const handleSelectPreset = (presetName: string) => {
    const matched = STANDARD_TEST_PRESETS.find((p) => p.name === presetName);
    if (matched) {
      setOrderTestName(matched.name);
      setOrderCategory(matched.category);
      setOrderSpecimenType(matched.specimenType);
    }
  };

  // Specimen rejection (one form; the reason is required and stored with the specimen status)
  const [rejectingOrder, setRejectingOrder] = useState<LabOrderRequest | null>(null);
  const [rejectReason, setRejectReason] = useState('');
  const [rejectError, setRejectError] = useState<string | null>(null);
  const [rejectBusy, setRejectBusy] = useState(false);
  const handleRejectSpecimen = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!rejectingOrder) return;
    const reason = rejectReason.trim();
    if (!reason) { setRejectError(language === 'fr' ? 'Le motif du refus est obligatoire.' : 'A rejection reason is required.'); return; }
    const note = `Specimen rejected: ${reason}`;
    if (apiMode) {
      setRejectBusy(true);
      const ok = await runApiWrite('Specimen rejection was not saved', () => source.updateSpecimen(rejectingOrder.id, 'rejected', note));
      setRejectBusy(false);
      if (ok) setRejectingOrder(null);
      return;
    }
    offlineDb.updateSpecimenStatus(rejectingOrder.id, 'rejected', note);
    setRejectingOrder(null);
    onDataMutated?.();
  };

  // Submit New Order
  const handleCreateOrder = (e: React.FormEvent) => {
    e.preventDefault();
    if (apiMode) {
      // Server mode: the patient is picked from the server registry (or typed as a server ID when patient search is off).
      if (!orderPatient) {
        setActionError(language === 'fr' ? 'Choisissez d’abord le patient.' : 'Choose the patient first.');
        return;
      }
      void runApiWrite('Lab order was not placed', () => source.orderLab({
        patientId: orderPatient.id,
        testCategory: orderCategory,
        testName: orderTestName,
        specimenType: orderSpecimenType,
        urgency: orderUrgency,
        clinicalIndication: orderIndication || null,
        requestedBy: currentUser?.fullName || null,
      })).then((ok) => { if (ok) { setIsOrderModalOpen(false); setOrderIndication(''); setOrderPatient(null); } });
      return;
    }
    if (!orderPatientId) return;
    const patient = patients.find((p) => p.id === orderPatientId);
    if (!patient) return;

    offlineDb.createLabOrder({
      patientId: patient.id,
      patientName: patient.fullName,
      clinicNumber: patient.clinicNumber,
      testCategory: orderCategory,
      testName: orderTestName,
      specimenType: orderSpecimenType,
      specimenStatus: 'pending_collection',
      urgency: orderUrgency,
      clinicalIndication: orderIndication,
      requestedBy: currentUser?.fullName || 'Clinician',
    });

    setIsOrderModalOpen(false);
    // Reset form
    setOrderIndication('');
    onDataMutated?.();
  };

  // Open Collect Specimen Modal
  const handleOpenCollectModal = (order: LabOrderRequest) => {
    setCollectingOrder(order);
    setCollectorName(currentUser?.fullName ?? '');
    setContainerBarcode(`TUBE-${order.accessionNumber.replace('ACC-', '')}-EDTA`);
  };

  // Confirm Specimen Collection
  const handleConfirmCollection = () => {
    if (!collectingOrder) return;
    if (apiMode) {
      void runApiWrite('Specimen collection was not saved', () => source.updateSpecimen(collectingOrder.id, 'collected', `Collected by ${collectorName} [Barcode: ${containerBarcode}]`))
        .then((ok) => { if (ok) setCollectingOrder(null); });
      return;
    }
    offlineDb.updateSpecimenStatus(
      collectingOrder.id,
      'collected',
      `Collected by ${collectorName} [Barcode: ${containerBarcode}]`
    );
    setCollectingOrder(null);
    onDataMutated?.();
  };

  // Transition from Collected to Received
  const handleReceiveInLab = (order: LabOrderRequest) => {
    if (apiMode) {
      void runApiWrite('Specimen receipt was not saved', () => source.updateSpecimen(order.id, 'received', 'Accepted by Central Lab Bench'));
      return;
    }
    offlineDb.updateSpecimenStatus(order.id, 'received', `Accepted by Central Lab Bench`);
    onDataMutated?.();
  };

  // Open Results Entry Modal
  const handleOpenResultsModal = (order: LabOrderRequest) => {
    setRecordingOrder(order);
    setInterpretationText(order.interpretation || '');
    setTechnicianName(order.performedBy || currentUser?.fullName || '');

    // Prepopulate results if they exist, or fetch from presets
    if (order.results && order.results.length > 0) {
      setResultItems(JSON.parse(JSON.stringify(order.results)));
    } else {
      const preset = STANDARD_TEST_PRESETS.find(
        (p) => p.name.toLowerCase() === order.testName.toLowerCase() || p.category === order.testCategory
      );
      if (preset) {
        setResultItems(
          preset.defaultParameters.map((p) => ({
            parameter: p.parameter,
            value: '',
            unit: p.unit,
            referenceRange: p.referenceRange,
            flag: 'normal',
          }))
        );
      } else {
        setResultItems([
          { parameter: 'Main Analyte / Finding', value: '', unit: '', referenceRange: 'Normal', flag: 'normal' },
        ]);
      }
    }
  };

  // Update a single result row
  const handleResultChange = (
    index: number,
    field: keyof LabResultItem,
    val: string
  ) => {
    setResultItems((prev) => {
      const updated = [...prev];
      updated[index] = { ...updated[index], [field]: val };
      return updated;
    });
  };

  // Add another analyte parameter
  const handleAddParam = () => {
    setResultItems((prev) => [
      ...prev,
      { parameter: 'Additional Analyte', value: '', unit: '', referenceRange: '', flag: 'normal' },
    ]);
  };

  // Save Results
  const handleSaveResults = (e: React.FormEvent) => {
    e.preventDefault();
    if (!recordingOrder) return;

    const targetOrder = recordingOrder;
    // The verifier is the signed-in user (never an invented name); the server records its own verified actor in server mode.
    const verifierName = currentUser?.fullName ?? '';

    if (apiMode) {
      let savedOrder: (ReturnType<typeof offlineDb.getLabOrders>[number] & { hasCriticalResult?: boolean }) | null = null;
      void runApiWrite('Results were not saved', async () => {
        savedOrder = await source.recordResults(targetOrder.id, resultItems, interpretationText, technicianName);
      }).then((ok) => {
        if (ok) {
          setRecordingOrder(null);
          if (savedOrder && savedOrder.status === 'completed' && isCriticalOrder(savedOrder)) {
            const event = buildCriticalLabEventFromOrder(savedOrder, verifierName ? { finalizedBy: verifierName } : undefined);
            if (event) {
              knownFinalizedCriticalRef.current?.add(`${savedOrder.id}:${savedOrder.completedAt ?? event.finalizedAt}`);
              labCriticalAlertService.publishCriticalLabResult(event);
            }
          }
        }
      });
      return;
    }

    offlineDb.recordLabResult(
      targetOrder.id,
      resultItems,
      interpretationText,
      technicianName,
      verifierName
    );

    setRecordingOrder(null);
    onDataMutated?.();
  };

  const fr = language === 'fr';
  const tr = (en: string, french: string) => (fr ? french : en);
  const pick = (map: Record<string, { en: string; fr: string }>, key: string) => (map[key] ? map[key][fr ? 'fr' : 'en'] : key.replace(/_/g, ' '));
  const closeLabel = tr('Close', 'Fermer');
  const cancelLabel = tr('Cancel', 'Annuler');
  const specimenBadge = (order: LabOrderRequest): { tone: BadgeTone; label: string } => {
    if (order.status === 'cancelled') return { tone: 'neutral', label: tr('Cancelled', 'Annulée') };
    switch (order.specimenStatus) {
      case 'pending_collection': return { tone: 'warn', label: tr('To collect', 'À prélever') };
      case 'collected': return { tone: 'info', label: tr('Collected', 'Prélevé') };
      case 'received': return { tone: 'info', label: tr('Received', 'Reçu') };
      case 'processing': return { tone: 'info', label: tr('In progress', 'En cours') };
      case 'rejected': return { tone: 'danger', label: tr('Rejected', 'Refusé') };
      default: return { tone: 'ok', label: tr('Completed', 'Terminé') };
    }
  };
  const urgencyTone = (u: LabUrgency): BadgeTone => (u === 'stat_emergency' ? 'danger' : u === 'urgent' ? 'warn' : 'neutral');
  const flagTone = (f?: string): BadgeTone => (f === 'critical' ? 'danger' : f === 'high' || f === 'low' ? 'warn' : 'ok');
  const filtersActive = !!searchQuery || selectedCategory !== 'all' || selectedUrgency !== 'all' || selectedStatusTab !== 'all';

  return (
    <Page>
      {source.loadError && (
        <div role="alert" className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-800">
          {tr(
            `Could not load lab data from the server (${source.loadError}). Showing the offline copy, which may be out of date.`,
            `Impossible de charger les données du laboratoire depuis le serveur (${source.loadError}). La copie hors ligne affichée peut ne pas être à jour.`,
          )}
        </div>
      )}
      {actionError && (
        <div role="alert" className="fixed inset-x-4 top-4 z-[60] mx-auto flex max-w-xl items-start justify-between gap-3 rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-800">
          <span className="min-w-0 break-words">{actionError}</span>
          <button type="button" onClick={() => setActionError(null)} aria-label={tr('Dismiss error', 'Fermer le message')} className="-my-1 -mr-1 inline-flex h-8 w-8 shrink-0 cursor-pointer items-center justify-center rounded-md hover:bg-red-100">
            <X className="h-4 w-4" aria-hidden="true" />
          </button>
        </div>
      )}

      <PageHeader
        title={tr('Laboratory', 'Laboratoire')}
        actions={may('order') ? (
          <Button
            onClick={() => {
              if (apiMode) setOrderPatient(null); // no hard-coded patient in server mode
              else if (patients.length > 0) setOrderPatientId(patients[0].id);
              setIsOrderModalOpen(true);
            }}
          >
            <Plus className="h-4 w-4" aria-hidden="true" />
            {tr('Walk-in lab order', 'Demande sans rendez-vous')}
          </Button>
        ) : undefined}
      />

      <StatGrid className="xl:grid-cols-5">
        <StatTile label={tr('All orders', 'Toutes les demandes')} value={stats.total} />
        <StatTile label={tr('To collect', 'À prélever')} value={stats.pendingCollection} tone={stats.pendingCollection > 0 ? 'warn' : 'neutral'} />
        <StatTile label={tr('In progress', 'En cours')} value={stats.inProcessing} />
        <StatTile label={tr('Completed', 'Terminées')} value={stats.completed} />
        <StatTile label={tr('Critical results', 'Résultats critiques')} value={stats.criticalFlags} tone={stats.criticalFlags > 0 ? 'danger' : 'neutral'} />
      </StatGrid>

      <Segmented<string>
        label={tr('Order status', 'État des demandes')}
        value={selectedStatusTab}
        onChange={setSelectedStatusTab}
        options={[
          { value: 'all', label: tr('All', 'Toutes'), count: labOrders.length },
          { value: 'pending_collection', label: tr('To collect', 'À prélever'), count: stats.pendingCollection },
          { value: 'in_lab', label: tr('In progress', 'En cours'), count: stats.inProcessing },
          { value: 'completed', label: tr('Completed', 'Terminées'), count: stats.completed },
          { value: 'critical', label: tr('Critical', 'Critiques'), count: stats.criticalFlags },
        ]}
      />

      <Panel>
        <Toolbar>
          <SearchInput
            value={searchQuery}
            onChange={setSearchQuery}
            label={tr('Search lab orders', 'Rechercher une demande de laboratoire')}
            placeholder={tr('Search by patient, order number or test', 'Rechercher par patient, numéro de demande ou analyse')}
          />
          <select
            value={selectedCategory}
            onChange={(e) => setSelectedCategory(e.target.value)}
            aria-label={tr('Category', 'Catégorie')}
            className="cursor-pointer border border-slate-300 bg-white text-slate-800"
          >
            <option value="all">{tr('All categories', 'Toutes les catégories')}</option>
            {Object.keys(CATEGORY_LABELS).map((k) => <option key={k} value={k}>{pick(CATEGORY_LABELS, k)}</option>)}
          </select>
          <select
            value={selectedUrgency}
            onChange={(e) => setSelectedUrgency(e.target.value)}
            aria-label={tr('Urgency', 'Urgence')}
            className="cursor-pointer border border-slate-300 bg-white text-slate-800"
          >
            <option value="all">{tr('All urgencies', 'Toutes les urgences')}</option>
            {Object.keys(URGENCY_LABELS).map((k) => <option key={k} value={k}>{pick(URGENCY_LABELS, k)}</option>)}
          </select>
        </Toolbar>

        {filteredOrders.length === 0 ? (
          <EmptyState
            title={tr('No lab orders match.', 'Aucune demande ne correspond.')}
            action={filtersActive ? (
              <Button tone="plain" onClick={() => { setSearchQuery(''); setSelectedCategory('all'); setSelectedUrgency('all'); setSelectedStatusTab('all'); }}>
                {tr('Clear filters', 'Effacer les filtres')}
              </Button>
            ) : undefined}
          />
        ) : (
          <Table label={tr('Lab orders', 'Demandes de laboratoire')}>
            <thead>
              <tr>
                <th scope="col">{tr('Order', 'Demande')}</th>
                <th scope="col">{tr('Patient', 'Patient')}</th>
                <th scope="col">{tr('Test', 'Analyse')}</th>
                <th scope="col">{tr('Status', 'État')}</th>
                <th scope="col">{tr('Urgency', 'Urgence')}</th>
                <th scope="col">{tr('Requested', 'Demandé')}</th>
                <th scope="col" className="text-right">{tr('Actions', 'Actions')}</th>
              </tr>
            </thead>
            <tbody>
              {pg.pageItems.map((order) => {
                const hasCritical = isCriticalOrder(order);
                const badge = specimenBadge(order);
                const canReject = may('specimen') && (order.specimenStatus === 'pending_collection' || order.specimenStatus === 'collected' || order.specimenStatus === 'received') && order.status !== 'cancelled';
                return (
                  <tr key={order.id} className={`align-top ${hasCritical ? 'bg-red-50/50' : ''}`}>
                    <td className="whitespace-nowrap">
                      <div className="font-medium text-slate-900">{order.accessionNumber}</div>
                      <div className="text-xs text-slate-500">{pick(SPECIMEN_LABELS, order.specimenType)}</div>
                    </td>
                    <td className="min-w-40">
                      <div className="font-medium text-slate-900">{order.patientName}</div>
                      <div className="text-xs text-slate-500">{order.clinicNumber}</div>
                    </td>
                    <td className="min-w-48 max-w-xs">
                      <div className="text-slate-900">{order.testName}</div>
                      <div className="text-xs text-slate-500">{pick(CATEGORY_LABELS, order.testCategory)}</div>
                      {order.clinicalIndication && (
                        <div className="mt-0.5 line-clamp-2 text-xs text-slate-600" title={order.clinicalIndication}>
                          <span className="font-medium text-slate-700">{tr('Indication', 'Indication')}:</span> {order.clinicalIndication}
                        </div>
                      )}
                    </td>
                    <td>
                      <div className="flex flex-wrap gap-1">
                        <Badge tone={badge.tone}>{badge.label}</Badge>
                        {hasCritical && <Badge tone="danger">{tr('Critical', 'Critique')}</Badge>}
                      </div>
                    </td>
                    <td><Badge tone={urgencyTone(order.urgency)}>{pick(URGENCY_LABELS, order.urgency)}</Badge></td>
                    <td className="min-w-32">
                      <div className="text-slate-900">{order.requestedBy}</div>
                      <div className="text-xs tabular-nums text-slate-500">
                        {new Date(order.requestedAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                      </div>
                    </td>
                    <td className="min-w-44">
                      <div className="flex flex-wrap items-center justify-end gap-2">
                        {may('specimen') && order.specimenStatus === 'pending_collection' && (
                          <Button size="sm" onClick={() => handleOpenCollectModal(order)}>{tr('Collect', 'Prélever')}</Button>
                        )}
                        {may('specimen') && order.specimenStatus === 'collected' && (
                          <Button size="sm" onClick={() => handleReceiveInLab(order)}>{tr('Receive', 'Réceptionner')}</Button>
                        )}
                        {may('results') && (order.specimenStatus === 'received' || order.specimenStatus === 'processing') && (
                          <Button size="sm" className="whitespace-nowrap" onClick={() => handleOpenResultsModal(order)}>{tr('Enter results', 'Saisir les résultats')}</Button>
                        )}
                        {order.status === 'completed' && (
                          <>
                            <Button size="sm" tone="plain" onClick={() => setViewingReportOrder(order)}>{tr('Report', 'Compte rendu')}</Button>
                            {may('results') && (
                              <Button size="sm" tone="plain" className="whitespace-nowrap" onClick={() => handleOpenResultsModal(order)}>{tr('Edit results', 'Modifier')}</Button>
                            )}
                          </>
                        )}
                        {canReject && (
                          <Button
                            size="sm"
                            tone="danger"
                            onClick={() => { setRejectingOrder(order); setRejectReason(''); setRejectError(null); }}
                            title={tr('Reject specimen', 'Refuser l’échantillon')}
                          >
                            {tr('Reject', 'Refuser')}
                          </Button>
                        )}
                        {apiMode && may('cancel') && (order.status === 'pending' || order.status === 'in_progress') && (
                          <Button
                            size="sm"
                            tone="ghost"
                            className="whitespace-nowrap"
                            onClick={() => {
                              const reason = window.prompt('Reason for cancelling this lab order (optional):');
                              if (reason === null) return;
                              void runApiWrite('Lab order was not cancelled', () => source.cancelLab(order.id, reason.trim() || undefined));
                            }}
                          >
                            {tr('Cancel order', 'Annuler la demande')}
                          </Button>
                        )}
                      </div>
                      {apiMode && order.status === 'completed' && (
                        <LabResultAcknowledgement
                          orderId={order.id}
                          critical={hasCritical}
                          mayAcknowledge={may('acknowledge')}
                          language={language}
                        />
                      )}
                      {apiMode && may('release') && (order.status === 'in_progress' || order.status === 'completed') && (
                        <LabReleaseActions
                          orderId={order.id}
                          language={language}
                          onChanged={() => source.reload()}
                          onCriticalReleased={(releasedOrder) => {
                            const uiOrder = toUiLabOrder(releasedOrder);
                            const releasedAt = new Date().toISOString();
                            const event = buildCriticalLabEventFromOrder(uiOrder, {
                              finalizedBy: currentUser?.fullName || uiOrder.verifiedBy || undefined,
                              finalizedAt: releasedAt,
                            });
                            if (event) {
                              knownFinalizedCriticalRef.current?.add(`${uiOrder.id}:${uiOrder.completedAt ?? releasedAt}`);
                              labCriticalAlertService.publishCriticalLabResult(event);
                            }
                          }}
                        />
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </Table>
        )}
        <Pagination {...pg.bar} language={language} />
        <p className="pt-3 text-xs text-slate-500" data-testid="imaging-redirect">
          {tr('Imaging studies: see the radiology worklist.', 'Imagerie : voir la liste de travail radiologie.')}
        </p>
      </Panel>

      {/* Reject specimen */}
      {rejectingOrder && (
        <Dialog title={`${tr('Reject specimen', 'Refuser l’échantillon')} · ${rejectingOrder.accessionNumber}`} closeLabel={closeLabel} onClose={() => setRejectingOrder(null)} size="max-w-md">
          <form onSubmit={handleRejectSpecimen} className="space-y-4" data-testid="specimen-reject-form">
            <p className="text-sm text-slate-600">{rejectingOrder.patientName} · {rejectingOrder.testName}</p>
            <FormField
              label={tr('Rejection reason', 'Motif du refus')}
              hint={tr('For example haemolysed, mislabelled, insufficient volume.', 'Par exemple hémolysé, mal étiqueté, volume insuffisant.')}
            >
              {(p) => <textarea {...p} rows={3} value={rejectReason} onChange={(e) => setRejectReason(e.target.value)} className={controlCls} />}
            </FormField>
            {rejectError && <p role="alert" className="text-sm text-red-700">{rejectError}</p>}
            <div className="flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={() => setRejectingOrder(null)}>{cancelLabel}</Button>
              <Button type="submit" tone="danger" disabled={rejectBusy}>
                {rejectBusy ? tr('Working…', 'En cours…') : tr('Reject specimen', 'Refuser l’échantillon')}
              </Button>
            </div>
          </form>
        </Dialog>
      )}

      {/* New lab order */}
      {isOrderModalOpen && (
        <Dialog title={tr('New lab order', 'Nouvelle demande de laboratoire')} closeLabel={closeLabel} onClose={() => setIsOrderModalOpen(false)}>
          {apiMode && (
            <ClinicalPatientPicker idPrefix="lab-order-patient" label={tr('Patient', 'Patient')} value={orderPatient} onChange={setOrderPatient} t={pickerT(fr)} />
          )}
          <form onSubmit={handleCreateOrder} className="space-y-4">
            {!apiMode && (
              <FormField label={tr('Patient', 'Patient')} required>
                {(p) => (
                  <select {...p} value={orderPatientId} onChange={(e) => setOrderPatientId(e.target.value)} required className={fieldCls}>
                    {patients.map((pt) => (
                      <option key={pt.id} value={pt.id}>{pt.fullName} ({pt.clinicNumber}) · {pt.age} {tr('y', 'ans')} · {pt.gender}</option>
                    ))}
                  </select>
                )}
              </FormField>
            )}

            <FormField label={tr('Test', 'Analyse')}>
              {(p) => (
                <select {...p} value={orderTestName} onChange={(e) => handleSelectPreset(e.target.value)} className={fieldCls}>
                  {STANDARD_TEST_PRESETS.map((preset) => (
                    <option key={preset.name} value={preset.name}>{pick(CATEGORY_LABELS, preset.category)} · {preset.name}</option>
                  ))}
                </select>
              )}
            </FormField>

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <FormField label={tr('Category', 'Catégorie')}>
                {(p) => (
                  <select {...p} value={orderCategory} onChange={(e) => setOrderCategory(e.target.value as LabTestCategory)} className={fieldCls}>
                    {Object.keys(CATEGORY_LABELS).map((k) => <option key={k} value={k}>{pick(CATEGORY_LABELS, k)}</option>)}
                  </select>
                )}
              </FormField>
              <FormField label={tr('Specimen', 'Échantillon')}>
                {(p) => (
                  <select {...p} value={orderSpecimenType} onChange={(e) => setOrderSpecimenType(e.target.value as any)} className={fieldCls}>
                    {Object.keys(SPECIMEN_LABELS).map((k) => <option key={k} value={k}>{pick(SPECIMEN_LABELS, k)}</option>)}
                  </select>
                )}
              </FormField>
            </div>

            <FormField label={tr('Urgency', 'Urgence')}>
              {(p) => (
                <select {...p} value={orderUrgency} onChange={(e) => setOrderUrgency(e.target.value as LabUrgency)} className={fieldCls}>
                  {Object.keys(URGENCY_LABELS).map((k) => <option key={k} value={k}>{pick(URGENCY_LABELS, k)}</option>)}
                </select>
              )}
            </FormField>

            <FormField label={tr('Clinical indication', 'Indication clinique')}>
              {(p) => <textarea {...p} rows={3} value={orderIndication} onChange={(e) => setOrderIndication(e.target.value)} className={controlCls} />}
            </FormField>

            <div className="flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={() => setIsOrderModalOpen(false)}>{cancelLabel}</Button>
              <Button type="submit">{tr('Place order', 'Passer la demande')}</Button>
            </div>
          </form>
        </Dialog>
      )}

      {/* Collect specimen */}
      {collectingOrder && (
        <Dialog title={`${tr('Collect specimen', 'Prélever l’échantillon')} · ${collectingOrder.accessionNumber}`} closeLabel={closeLabel} onClose={() => setCollectingOrder(null)} size="max-w-md">
          <div className="space-y-4">
            <div className="text-sm">
              <div className="font-medium text-slate-900">{collectingOrder.patientName} · {collectingOrder.clinicNumber}</div>
              <div className="text-slate-600">{collectingOrder.testName} · {pick(SPECIMEN_LABELS, collectingOrder.specimenType)}</div>
            </div>
            <FormField label={tr('Collected by', 'Prélevé par')}>
              {(p) => <input {...p} type="text" value={collectorName} onChange={(e) => setCollectorName(e.target.value)} className={fieldCls} />}
            </FormField>
            <FormField
              label={tr('Container label', 'Étiquette du tube')}
              hint={tr('Label the container before it goes to the laboratory.', 'Étiquetez le tube avant son envoi au laboratoire.')}
            >
              {(p) => <input {...p} type="text" value={containerBarcode} onChange={(e) => setContainerBarcode(e.target.value)} className={fieldCls} />}
            </FormField>
            <div className="flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={() => setCollectingOrder(null)}>{cancelLabel}</Button>
              <Button onClick={handleConfirmCollection}>{tr('Confirm collection', 'Valider le prélèvement')}</Button>
            </div>
          </div>
        </Dialog>
      )}

      {/* Enter or edit results */}
      {recordingOrder && (
        <Dialog title={`${tr('Results', 'Résultats')} · ${recordingOrder.testName}`} closeLabel={closeLabel} onClose={() => setRecordingOrder(null)} size="max-w-3xl">
          <form onSubmit={handleSaveResults} className="space-y-4">
            <div className="text-sm">
              <div className="font-medium text-slate-900">{recordingOrder.patientName} · {recordingOrder.clinicNumber}</div>
              <div className="text-slate-600">
                {recordingOrder.accessionNumber} · {pick(SPECIMEN_LABELS, recordingOrder.specimenType)} · {tr('Ordered by', 'Demandé par')} {recordingOrder.requestedBy}
              </div>
              {recordingOrder.clinicalIndication && <div className="text-slate-600">{recordingOrder.clinicalIndication}</div>}
            </div>

            <Table label={tr('Results', 'Résultats')}>
              <thead>
                <tr>
                  <th scope="col">{tr('Parameter', 'Paramètre')}</th>
                  <th scope="col">{tr('Value', 'Valeur')}</th>
                  <th scope="col">{tr('Unit', 'Unité')}</th>
                  <th scope="col">{tr('Reference range', 'Valeurs de référence')}</th>
                  <th scope="col">{tr('Flag', 'Alerte')}</th>
                </tr>
              </thead>
              <tbody>
                {resultItems.map((item, idx) => (
                  <tr key={idx}>
                    <td className="min-w-48">
                      <input type="text" aria-label={tr('Parameter', 'Paramètre')} value={item.parameter} onChange={(e) => handleResultChange(idx, 'parameter', e.target.value)} className={fieldCls} />
                    </td>
                    <td className="min-w-28">
                      <input type="text" aria-label={tr('Value', 'Valeur')} value={item.value} onChange={(e) => handleResultChange(idx, 'value', e.target.value)} className={`${fieldCls} tabular-nums`} />
                    </td>
                    <td className="min-w-24">
                      <input type="text" aria-label={tr('Unit', 'Unité')} value={item.unit} onChange={(e) => handleResultChange(idx, 'unit', e.target.value)} className={fieldCls} />
                    </td>
                    <td className="min-w-32">
                      <input type="text" aria-label={tr('Reference range', 'Valeurs de référence')} value={item.referenceRange} onChange={(e) => handleResultChange(idx, 'referenceRange', e.target.value)} className={fieldCls} />
                    </td>
                    <td className="min-w-28">
                      <select aria-label={tr('Flag', 'Alerte')} value={item.flag || 'normal'} onChange={(e) => handleResultChange(idx, 'flag', e.target.value as any)} className={fieldCls}>
                        {Object.keys(FLAG_LABELS).map((k) => <option key={k} value={k}>{pick(FLAG_LABELS, k)}</option>)}
                      </select>
                    </td>
                  </tr>
                ))}
              </tbody>
            </Table>
            <Button tone="plain" size="sm" onClick={handleAddParam}>
              <Plus className="h-3.5 w-3.5" aria-hidden="true" />
              {tr('Add parameter', 'Ajouter un paramètre')}
            </Button>

            <FormField label={tr('Interpretation', 'Interprétation')}>
              {(p) => <textarea {...p} rows={3} value={interpretationText} onChange={(e) => setInterpretationText(e.target.value)} className={controlCls} />}
            </FormField>

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <FormField label={tr('Performed by', 'Réalisé par')}>
                {(p) => <input {...p} type="text" value={technicianName} onChange={(e) => setTechnicianName(e.target.value)} className={fieldCls} />}
              </FormField>
              <FormField label={tr('Validated by', 'Validé par')}>
                {(p) => <input {...p} type="text" disabled value={currentUser?.fullName ?? ''} placeholder={tr('Signed-in user', 'Utilisateur connecté')} className={`${fieldCls} bg-slate-50 text-slate-500`} />}
              </FormField>
            </div>

            <div className="flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={() => setRecordingOrder(null)}>{cancelLabel}</Button>
              <Button type="submit">{tr('Save results', 'Enregistrer les résultats')}</Button>
            </div>
          </form>
        </Dialog>
      )}

      {/* Printable lab report */}
      {viewingReportOrder && (
        <Dialog title={tr('Laboratory report', 'Compte rendu de laboratoire')} closeLabel={closeLabel} onClose={() => setViewingReportOrder(null)} size="max-w-2xl" printable>
          <div className="space-y-5 text-sm text-slate-900">
            <div className="border-b border-slate-300 pb-4 text-center">
              <div className="text-xs text-slate-600">République du Cameroun · Republic of Cameroon</div>
              <div className="text-xs text-slate-600">Ministère de la Santé Publique</div>
              <div className="mt-1 text-base font-semibold">Laboratoire central de biologie clinique</div>
              {currentUser?.facilityName && <div className="text-xs text-slate-600">{currentUser.facilityName}</div>}
            </div>

            <dl className="grid grid-cols-1 gap-x-6 gap-y-1 sm:grid-cols-2">
              <div className="flex gap-2"><dt className="text-slate-500">{tr('Patient', 'Patient')}</dt><dd className="font-medium">{viewingReportOrder.patientName}</dd></div>
              <div className="flex gap-2"><dt className="text-slate-500">{tr('Requested by', 'Prescripteur')}</dt><dd>{viewingReportOrder.requestedBy}</dd></div>
              <div className="flex gap-2"><dt className="text-slate-500">{tr('Clinic number', 'Numéro de dossier')}</dt><dd>{viewingReportOrder.clinicNumber}</dd></div>
              <div className="flex gap-2"><dt className="text-slate-500">{tr('Specimen', 'Échantillon')}</dt><dd>{pick(SPECIMEN_LABELS, viewingReportOrder.specimenType)}</dd></div>
              <div className="flex gap-2"><dt className="text-slate-500">{tr('Order number', 'Numéro de demande')}</dt><dd className="font-medium">{viewingReportOrder.accessionNumber}</dd></div>
              <div className="flex gap-2"><dt className="text-slate-500">{tr('Validated', 'Validé le')}</dt><dd>{viewingReportOrder.completedAt ? new Date(viewingReportOrder.completedAt).toLocaleString() : '—'}</dd></div>
            </dl>

            <h3 className="border-b border-slate-300 pb-1 text-base font-semibold">{viewingReportOrder.testName}</h3>

            <Table label={tr('Results', 'Résultats')}>
              <thead>
                <tr>
                  <th scope="col">{tr('Parameter', 'Paramètre')}</th>
                  <th scope="col">{tr('Result', 'Résultat')}</th>
                  <th scope="col">{tr('Unit', 'Unité')}</th>
                  <th scope="col">{tr('Reference range', 'Valeurs de référence')}</th>
                  <th scope="col">{tr('Flag', 'Alerte')}</th>
                </tr>
              </thead>
              <tbody>
                {viewingReportOrder.results?.map((res, i) => (
                  <tr key={i}>
                    <td>{res.parameter}</td>
                    <td className="font-semibold tabular-nums">{res.value}</td>
                    <td className="text-slate-600">{res.unit}</td>
                    <td className="tabular-nums text-slate-600">{res.referenceRange}</td>
                    <td><Badge tone={flagTone(res.flag)}>{pick(FLAG_LABELS, res.flag || 'normal')}</Badge></td>
                  </tr>
                ))}
              </tbody>
            </Table>

            {viewingReportOrder.interpretation && (
              <div>
                <div className="font-medium">{tr('Interpretation', 'Interprétation')}</div>
                <p className="mt-1 leading-relaxed text-slate-700">{viewingReportOrder.interpretation}</p>
              </div>
            )}

            <div className="flex flex-wrap items-end justify-between gap-4 border-t border-slate-300 pt-4 text-xs text-slate-600">
              <div className="flex items-center gap-3">
                <QrCode className="h-12 w-12 text-slate-800" aria-hidden="true" />
                <span>{tr('Verification code', 'Code de vérification')}<br />{viewingReportOrder.accessionNumber}</span>
              </div>
              <div className="text-right">
                {viewingReportOrder.verifiedBy ? (
                  <>
                    <div>{tr('Validated electronically by', 'Validé électroniquement par')}</div>
                    <div className="text-sm font-semibold text-slate-900" data-testid="lab-report-verifier">{viewingReportOrder.verifiedBy}</div>
                  </>
                ) : (
                  <div className="text-sm font-semibold text-amber-800" data-testid="lab-report-verifier">{tr('Not yet validated', 'Pas encore validé')}</div>
                )}
              </div>
            </div>

            <div className="no-print flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={() => setViewingReportOrder(null)}>{closeLabel}</Button>
              <Button onClick={() => window.print()}>
                <Printer className="h-4 w-4" aria-hidden="true" />
                {tr('Print report', 'Imprimer le compte rendu')}
              </Button>
            </div>
          </div>
        </Dialog>
      )}
    </Page>
  );
};

/** Text for the shared patient picker (EN keys, FR translations). */
const PICKER_FR: Record<string, string> = {
  'Search by name or clinic number': 'Rechercher par nom ou numéro de dossier',
  'Search patients': 'Rechercher',
  'Patient ID': 'Identifiant du patient',
  'Use this patient': 'Utiliser ce patient',
  'Patient search is not enabled for your clinic: type the patient ID.': 'La recherche de patients n’est pas activée pour votre établissement : saisissez l’identifiant du patient.',
  'No patient found.': 'Aucun patient trouvé.',
  'Search results': 'Résultats',
  'Clear patient': 'Retirer le patient',
  Facility: 'Établissement',
};
export const pickerT = (fr: boolean) => (s: string) => (fr ? PICKER_FR[s] ?? s : s);

/**
 * Closed-loop acknowledgement of ONE completed lab result by a clinician (api.mobile_practitioner ON; else nothing is rendered).
 * Reads the loop (GET .../lab-results/{id}/loop) for who acknowledged and whether this clinician may, and acknowledges with
 * If-Match = the order version from that loop and an Idempotency-Key reused on retry. The server decides who may acknowledge.
 */
const ACK_FR: Record<string, string> = {
  Acknowledge: 'Accuser réception',
  'Acknowledge critical result': 'Accuser réception du résultat critique',
  'Acknowledged by': 'Reçu par',
  'Not yet acknowledged': 'Pas encore accusé',
  'Awaiting acknowledgement by': 'En attente de l’accusé de',
  'Working…': 'En cours…',
  'Result acknowledged.': 'Réception du résultat accusée.',
  'Already acknowledged at this version: nothing changed.': 'Déjà accusé pour cette version : rien n’a changé.',
  'The result changed since it was loaded. It has been reloaded: review it and acknowledge again.':
    'Le résultat a changé depuis son chargement. Il a été rechargé : relisez-le et accusez de nouveau réception.',
  'Refused (403): only the ordering clinician or an active cover can acknowledge this result. Nothing was changed.':
    'Refusé (403) : seul le prescripteur ou un remplaçant actif peut accuser réception de ce résultat. Rien n’a été modifié.',
  'Could not load the acknowledgement status.': 'Impossible de charger l’état de l’accusé de réception.',
  ordering: 'prescripteur',
  covering: 'remplaçant',
  delegate: 'délégué',
};
export const LAB_ACK_FR_KEYS = Object.keys(ACK_FR);

export const LabResultAcknowledgement: React.FC<{
  orderId: string;
  critical: boolean;
  /** The signed-in user holds a role the server lets acknowledge (clinician). */
  mayAcknowledge: boolean;
  language?: string;
  onAcknowledged?: () => void;
}> = ({ orderId, critical, mayAcknowledge, language = 'en', onAcknowledged }) => {
  const t = (s: string) => (language === 'fr' ? ACK_FR[s] ?? s : s);
  const locale = language === 'fr' ? 'fr-FR' : 'en-GB';
  const api = useModuleApi('mobile_practitioner', createResultAcknowledgementApi);
  const [loop, setLoop] = useState<ResultLoop | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState<{ ok: boolean; text: string } | null>(null);
  const [tick, setTick] = useState(0);
  const key = useRef<{ version: number; key: string } | null>(null);

  useEffect(() => {
    if (!api) return;
    let live = true;
    api.loop(orderId).then(
      (l) => { if (live) { setLoop(l); setLoadError(null); } },
      (e) => {
        if (!live) return;
        const p = toProblemInfo(e);
        // 404: the feature is not on for this facility; 403: the role cannot read the loop. Neither is an error to show on every row.
        setLoop(null);
        setLoadError(p.status === 404 || p.kind === 'forbidden' ? null : p.message);
      },
    );
    return () => { live = false; };
  }, [api, orderId, tick]);

  if (!api) return null;
  if (loadError) return <p className="mt-1 text-xs text-amber-800" role="alert">{t('Could not load the acknowledgement status.')} {loadError}</p>;
  if (!loop) return null;

  const acknowledge = async () => {
    setBusy(true); setMsg(null);
    if (!key.current || key.current.version !== loop.orderVersion) key.current = { version: loop.orderVersion, key: newIdempotencyKey() };
    try {
      await api.acknowledge(orderId, loop.orderVersion, {}, key.current.key);
      key.current = null;
      setMsg({ ok: true, text: t('Result acknowledged.') });
      setTick((n) => n + 1);
      onAcknowledged?.();
    } catch (e) {
      const p = toProblemInfo(e);
      if (p.status === 409) { setMsg({ ok: true, text: t('Already acknowledged at this version: nothing changed.') }); setTick((n) => n + 1); }
      else if (p.status === 412) { setMsg({ ok: false, text: t('The result changed since it was loaded. It has been reloaded: review it and acknowledge again.') }); setTick((n) => n + 1); }
      else if (p.kind === 'forbidden') setMsg({ ok: false, text: t('Refused (403): only the ordering clinician or an active cover can acknowledge this result. Nothing was changed.') });
      else setMsg({ ok: false, text: p.message });
    } finally { setBusy(false); }
  };

  const latest = loop.acknowledgements[0];
  return (
    <div className="mt-2 space-y-1 text-left text-xs" data-testid="lab-ack">
      {loop.acknowledged && latest ? (
        <p className="inline-flex items-center gap-1 text-emerald-800" data-testid="lab-ack-by">
          <CheckCircle2 className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
          {t('Acknowledged by')} {latest.acknowledgedBy}{latest.actingAs ? ` (${t(latest.actingAs)})` : ''} · {new Date(latest.acknowledgedAt).toLocaleString(locale)}
        </p>
      ) : (
        <p className={critical ? 'font-semibold text-red-700' : 'text-slate-600'}>
          {loop.canAcknowledge && mayAcknowledge ? t('Not yet acknowledged') : `${t('Awaiting acknowledgement by')} ${loop.orderingClinician}`}
        </p>
      )}
      {!loop.acknowledged && loop.canAcknowledge && mayAcknowledge && (
        <Button size="sm" tone={critical ? 'danger' : 'primary'} disabled={busy} onClick={acknowledge} className="whitespace-nowrap">
          {busy ? t('Working…') : critical ? t('Acknowledge critical result') : t('Acknowledge')}
        </Button>
      )}
      {msg && <p role={msg.ok ? 'status' : 'alert'} className={msg.ok ? 'text-emerald-800' : 'text-red-800'}>{msg.text}</p>}
    </div>
  );
};
