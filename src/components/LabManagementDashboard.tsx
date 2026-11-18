/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Laboratory Management Dashboard & Specimen Tracking System (LIS)
 * Developed for Cameroon National Health Architecture & Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import {
  TestTube2,
  Beaker,
  Droplet,
  Search,
  Filter,
  Plus,
  ArrowRight,
  CheckCircle2,
  Clock,
  AlertTriangle,
  AlertCircle,
  FileText,
  Printer,
  X,
  QrCode,
  ShieldAlert,
  Activity,
  Layers,
  ChevronRight,
  UserCheck,
  Microscope,
  Check,
  Calendar,
  Sparkles,
  Barcode,
  Image as ImageIcon,
  Download,
  Eye,
} from 'lucide-react';
import {
  Language,
  LabOrderRequest,
  LabTestCategory,
  SpecimenCollectionStatus,
  LabUrgency,
  LabResultItem,
  Patient,
  RadiologyStudy,
} from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useAuth } from '../context/AuthContext.tsx';
import { useDiagnosticsSource, isCriticalOrder } from '../api/diagnosticsSource';
import { toProblemInfo } from '../api/apiCommon';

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
  const [activeMainTab, setActiveMainTab] = useState<'lab' | 'radiology'>('lab');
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
  const [orderCategory, setOrderCategory] = useState<LabTestCategory>('hematology');
  const [orderTestName, setOrderTestName] = useState('Complete Blood Count (NFS / Hémogramme)');
  const [orderSpecimenType, setOrderSpecimenType] = useState<'blood' | 'serum' | 'urine' | 'sputum' | 'swab' | 'stool' | 'csf'>('blood');
  const [orderUrgency, setOrderUrgency] = useState<LabUrgency>('routine');
  const [orderIndication, setOrderIndication] = useState('');

  // Form states for Results Entry Modal
  const [resultItems, setResultItems] = useState<LabResultItem[]>([]);
  const [interpretationText, setInterpretationText] = useState('');
  const [technicianName, setTechnicianName] = useState('Lab Tech. Roger Ndam');

  // Collection modal state
  const [collectorName, setCollectorName] = useState(currentUser?.fullName || 'Phlebotomist / Nurse');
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
  const labOrders: Array<ReturnType<typeof offlineDb.getLabOrders>[number] & { hasCriticalResult?: boolean }> = source.labOrders ?? offlineDb.getLabOrders();
  const patients = apiMode ? [] : offlineDb.getPatients();
  const radiologyStudies: Array<RadiologyStudy & { patientName?: string }> = source.radiologyStudies ?? offlineDb.getRadiologyStudies();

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
  const filteredOrders = useMemo(() => {
    return labOrders.filter((order) => {
      // Search
      const matchesSearch =
        searchQuery.trim() === '' ||
        order.patientName.toLowerCase().includes(searchQuery.toLowerCase()) ||
        order.clinicNumber.toLowerCase().includes(searchQuery.toLowerCase()) ||
        order.accessionNumber.toLowerCase().includes(searchQuery.toLowerCase()) ||
        order.testName.toLowerCase().includes(searchQuery.toLowerCase());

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
  }, [labOrders, searchQuery, selectedCategory, selectedUrgency, selectedStatusTab]);

  // Handle Preset Selection in Order Modal
  const handleSelectPreset = (presetName: string) => {
    const matched = STANDARD_TEST_PRESETS.find((p) => p.name === presetName);
    if (matched) {
      setOrderTestName(matched.name);
      setOrderCategory(matched.category);
      setOrderSpecimenType(matched.specimenType);
    }
  };

  // Radiology modal states
  const [isRadiologyOrderOpen, setIsRadiologyOrderOpen] = useState(false);
  const [radPatientId, setRadPatientId] = useState(patients[0]?.id || 'p-101');
  const [radType, setRadType] = useState<'xray' | 'ultrasound' | 'ct' | 'mri'>('xray');
  const [radBodyPart, setRadBodyPart] = useState('Thorax Face (PA)');
  const [radFindings, setRadFindings] = useState('');
  const [radInterpretation, setRadInterpretation] = useState('');
  const [editingRadStudy, setEditingRadStudy] = useState<RadiologyStudy | null>(null);

  const handleCreateRadiologyOrder = (e: React.FormEvent) => {
    e.preventDefault();
    if (!radPatientId || !radBodyPart.trim()) return;
    if (apiMode) {
      if (radFindings.trim() || radInterpretation.trim()) {
        setActionError('Findings and interpretation cannot be sent with the order in server mode: order the study, then use "Record Radiology Report".');
        return;
      }
      void runApiWrite('Radiology order was not placed', () => source.orderRadiology({ patientId: radPatientId.trim(), studyType: radType, bodyPart: radBodyPart.trim() }))
        .then((ok) => { if (ok) setIsRadiologyOrderOpen(false); });
      return;
    }
    offlineDb.orderRadiology({
      patientId: radPatientId,
      type: radType,
      bodyPart: radBodyPart.trim(),
      findings: radFindings.trim() || 'Acquisition réalisée au service d’imagerie.',
      interpretation: radInterpretation.trim() || undefined,
    });
    setIsRadiologyOrderOpen(false);
    setRadFindings('');
    setRadInterpretation('');
    onDataMutated?.();
  };

  const handleSaveRadiologyReport = (e: React.FormEvent) => {
    e.preventDefault();
    if (!editingRadStudy) return;
    if (apiMode) {
      void runApiWrite('Radiology report was not saved', () => source.completeRadiology(editingRadStudy.id, radFindings.trim(), radInterpretation.trim()))
        .then((ok) => { if (ok) setEditingRadStudy(null); });
      return;
    }
    offlineDb.updateRadiologyStudy(
      editingRadStudy.id,
      radFindings.trim(),
      radInterpretation.trim()
    );
    setEditingRadStudy(null);
    onDataMutated?.();
  };

  // Submit New Order
  const handleCreateOrder = (e: React.FormEvent) => {
    e.preventDefault();
    if (!orderPatientId) return;
    if (apiMode) {
      void runApiWrite('Lab order was not placed', () => source.orderLab({
        patientId: orderPatientId.trim(),
        testCategory: orderCategory,
        testName: orderTestName,
        specimenType: orderSpecimenType,
        urgency: orderUrgency,
        clinicalIndication: orderIndication || null,
        requestedBy: currentUser?.fullName || null,
      })).then((ok) => { if (ok) { setIsOrderModalOpen(false); setOrderIndication(''); } });
      return;
    }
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
    setCollectorName(currentUser?.fullName || 'Infirmière Fatima Zahra, IDE');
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
    setTechnicianName(order.performedBy || 'Lab Tech. Roger Ndam');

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

    if (apiMode) {
      void runApiWrite('Results were not saved', () => source.recordResults(recordingOrder.id, resultItems, interpretationText, technicianName))
        .then((ok) => { if (ok) setRecordingOrder(null); });
      return;
    }

    offlineDb.recordLabResult(
      recordingOrder.id,
      resultItems,
      interpretationText,
      technicianName,
      currentUser?.fullName || 'Dr. Kwame Mensah, MD'
    );

    setRecordingOrder(null);
    onDataMutated?.();
  };

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {source.loadError && (
        <div role="alert" className="p-3 rounded-lg bg-amber-50 text-amber-800 border border-amber-200 text-xs font-semibold">
          Could not load lab and radiology data from the server ({source.loadError}). Showing the offline copy, which may be out of date.
        </div>
      )}
      {actionError && (
        <div role="alert" className="fixed top-4 inset-x-4 z-[60] p-3 rounded-lg bg-rose-50 text-rose-800 border border-rose-300 text-xs font-bold shadow-lg flex items-start justify-between gap-3">
          <span>{actionError}</span>
          <button type="button" onClick={() => setActionError(null)} aria-label="Dismiss error" className="shrink-0 cursor-pointer">x</button>
        </div>
      )}
      {/* Top Banner & Header */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 pb-5">
        <div>
          <div className="flex items-center gap-2">
            <span className="px-2 py-0.5 text-[10px] font-black uppercase tracking-wider bg-teal-100 dark:bg-teal-950/70 text-teal-800 dark:text-teal-300 rounded-md">
              LIS Diagnostic Platform
            </span>
            <span className="text-xs text-slate-400 font-mono">
              MINSANTE Specimen Chain-of-Custody
            </span>
          </div>
          <h1 className="text-2xl font-black text-slate-900 dark:text-white tracking-tight mt-1 flex items-center gap-2.5">
            <Beaker className="w-7 h-7 text-teal-600 dark:text-teal-400" />
            <span>Laboratory & Specimen Management</span>
          </h1>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
            Order standard MINSANTE diagnostic panels, monitor specimen transit, and record verified clinical biochemistry, hematology, and parasitology results.
          </p>
        </div>

        <div className="flex items-center gap-3">
          {/* Main Tab Toggle: LIS vs Radiology */}
          <div className="flex p-1 bg-slate-100 dark:bg-slate-800 rounded-xl border border-slate-200 dark:border-slate-700">
            <button
              onClick={() => setActiveMainTab('lab')}
              className={`px-3 py-1.5 rounded-lg text-xs font-bold transition flex items-center gap-1.5 cursor-pointer ${
                activeMainTab === 'lab'
                  ? 'bg-white dark:bg-slate-900 text-teal-700 dark:text-teal-400 shadow-xs'
                  : 'text-slate-600 dark:text-slate-400 hover:text-slate-900'
              }`}
            >
              <TestTube2 className="w-3.5 h-3.5" />
              <span>Lab Queue</span>
            </button>
            <button
              onClick={() => setActiveMainTab('radiology')}
              className={`px-3 py-1.5 rounded-lg text-xs font-bold transition flex items-center gap-1.5 cursor-pointer ${
                activeMainTab === 'radiology'
                  ? 'bg-white dark:bg-slate-900 text-teal-700 dark:text-teal-400 shadow-xs'
                  : 'text-slate-600 dark:text-slate-400 hover:text-slate-900'
              }`}
            >
              <ImageIcon className="w-3.5 h-3.5" />
              <span>Radiology ({radiologyStudies.length})</span>
            </button>
          </div>

          <button
            onClick={() => {
              if (apiMode) setOrderPatientId(''); // no hard-coded patient in server mode
              else if (patients.length > 0) setOrderPatientId(patients[0].id);
              setIsOrderModalOpen(true);
            }}
            className="px-4 py-2.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-white font-bold text-xs shadow-xs transition flex items-center gap-2 cursor-pointer active:scale-95"
          >
            <Plus className="w-4 h-4" />
            <span>Order Lab Test</span>
          </button>
        </div>
      </div>

      {activeMainTab === 'lab' ? (
        <>
          {/* KPI Summary Cards */}
          <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-5 gap-3.5">
            <div className="p-4 rounded-xl bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 shadow-2xs">
              <div className="flex items-center justify-between">
                <span className="text-[11px] font-bold text-slate-500 uppercase tracking-wider">
                  Total Orders
                </span>
                <Layers className="w-4 h-4 text-slate-400" />
              </div>
              <div className="text-2xl font-black text-slate-900 dark:text-white mt-1">
                {stats.total}
              </div>
              <span className="text-[10px] text-slate-400">All accessions logged</span>
            </div>

            <div className="p-4 rounded-xl bg-white dark:bg-slate-900 border border-amber-200 dark:border-amber-900/50 shadow-2xs">
              <div className="flex items-center justify-between">
                <span className="text-[11px] font-bold text-amber-700 dark:text-amber-400 uppercase tracking-wider">
                  Pending Collection
                </span>
                <Clock className="w-4 h-4 text-amber-600" />
              </div>
              <div className="text-2xl font-black text-amber-900 dark:text-amber-200 mt-1">
                {stats.pendingCollection}
              </div>
              <span className="text-[10px] text-amber-600/80">Awaiting phlebotomy</span>
            </div>

            <div className="p-4 rounded-xl bg-white dark:bg-slate-900 border border-blue-200 dark:border-blue-900/50 shadow-2xs">
              <div className="flex items-center justify-between">
                <span className="text-[11px] font-bold text-blue-700 dark:text-blue-400 uppercase tracking-wider">
                  In Processing
                </span>
                <Microscope className="w-4 h-4 text-blue-600" />
              </div>
              <div className="text-2xl font-black text-blue-900 dark:text-blue-200 mt-1">
                {stats.inProcessing}
              </div>
              <span className="text-[10px] text-blue-600/80">In-bench laboratory</span>
            </div>

            <div className="p-4 rounded-xl bg-white dark:bg-slate-900 border border-teal-200 dark:border-teal-900/50 shadow-2xs">
              <div className="flex items-center justify-between">
                <span className="text-[11px] font-bold text-teal-700 dark:text-teal-400 uppercase tracking-wider">
                  Completed Reports
                </span>
                <CheckCircle2 className="w-4 h-4 text-teal-600" />
              </div>
              <div className="text-2xl font-black text-teal-900 dark:text-teal-200 mt-1">
                {stats.completed}
              </div>
              <span className="text-[10px] text-teal-600/80">Verified & printable</span>
            </div>

            <div className="p-4 rounded-xl bg-white dark:bg-slate-900 border border-rose-200 dark:border-rose-900/50 shadow-2xs">
              <div className="flex items-center justify-between">
                <span className="text-[11px] font-bold text-rose-700 dark:text-rose-400 uppercase tracking-wider">
                  Critical Flags
                </span>
                <AlertTriangle className="w-4 h-4 text-rose-600" />
              </div>
              <div className="text-2xl font-black text-rose-900 dark:text-rose-200 mt-1">
                {stats.criticalFlags}
              </div>
              <span className="text-[10px] text-rose-600/80">Urgent clinician alert</span>
            </div>
          </div>

          {/* Search, Filter Bar and Status Tabs */}
          <div className="space-y-3">
            <div className="flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3">
              {/* Search Bar */}
              <div className="relative flex-1">
                <Search className="w-4 h-4 text-slate-400 absolute left-3 top-3 pointer-events-none" />
                <input
                  type="text"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  placeholder="Search by Accession # (e.g. ACC-2026), patient name, clinic #, test..."
                  className="w-full pl-9 pr-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500 font-mono"
                />
                {searchQuery && (
                  <button
                    onClick={() => setSearchQuery('')}
                    className="absolute right-3 top-2.5 text-slate-400 hover:text-slate-600 cursor-pointer"
                  >
                    <X className="w-3.5 h-3.5" />
                  </button>
                )}
              </div>

              {/* Category Dropdown */}
              <select
                value={selectedCategory}
                onChange={(e) => setSelectedCategory(e.target.value)}
                className="px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-300 font-semibold focus:outline-none focus:ring-2 focus:ring-teal-500 cursor-pointer"
              >
                <option value="all">All Diagnostic Categories</option>
                <option value="hematology">Hematology (NFS / CBC)</option>
                <option value="parasitology">Parasitology (Malaria / GE)</option>
                <option value="biochemistry">Biochemistry (Glycemia / Renal)</option>
                <option value="microbiology">Microbiology (Stool / KOP)</option>
                <option value="serology">Serology (Typhoid / HIV)</option>
                <option value="urinalysis">Urinalysis (Dipstick)</option>
              </select>

              {/* Urgency Dropdown */}
              <select
                value={selectedUrgency}
                onChange={(e) => setSelectedUrgency(e.target.value)}
                className="px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-300 font-semibold focus:outline-none focus:ring-2 focus:ring-teal-500 cursor-pointer"
              >
                <option value="all">All Urgency Levels</option>
                <option value="routine">Routine</option>
                <option value="urgent">Urgent</option>
                <option value="stat_emergency">STAT Emergency</option>
              </select>
            </div>

            {/* Status Tabs */}
            <div className="flex items-center gap-2 overflow-x-auto pb-1 text-xs font-bold border-b border-slate-200 dark:border-slate-800">
              <button
                onClick={() => setSelectedStatusTab('all')}
                className={`px-3 py-2 border-b-2 whitespace-nowrap transition cursor-pointer ${
                  selectedStatusTab === 'all'
                    ? 'border-teal-600 text-teal-700 dark:text-teal-400'
                    : 'border-transparent text-slate-500 hover:text-slate-800 dark:hover:text-slate-200'
                }`}
              >
                All Requests ({labOrders.length})
              </button>
              <button
                onClick={() => setSelectedStatusTab('pending_collection')}
                className={`px-3 py-2 border-b-2 whitespace-nowrap transition cursor-pointer flex items-center gap-1.5 ${
                  selectedStatusTab === 'pending_collection'
                    ? 'border-amber-600 text-amber-700 dark:text-amber-400'
                    : 'border-transparent text-slate-500 hover:text-slate-800'
                }`}
              >
                <Clock className="w-3.5 h-3.5" />
                <span>Pending Phlebotomy ({stats.pendingCollection})</span>
              </button>
              <button
                onClick={() => setSelectedStatusTab('in_lab')}
                className={`px-3 py-2 border-b-2 whitespace-nowrap transition cursor-pointer flex items-center gap-1.5 ${
                  selectedStatusTab === 'in_lab'
                    ? 'border-blue-600 text-blue-700 dark:text-blue-400'
                    : 'border-transparent text-slate-500 hover:text-slate-800'
                }`}
              >
                <Microscope className="w-3.5 h-3.5" />
                <span>In-Bench Processing ({stats.inProcessing})</span>
              </button>
              <button
                onClick={() => setSelectedStatusTab('completed')}
                className={`px-3 py-2 border-b-2 whitespace-nowrap transition cursor-pointer flex items-center gap-1.5 ${
                  selectedStatusTab === 'completed'
                    ? 'border-teal-600 text-teal-700 dark:text-teal-400'
                    : 'border-transparent text-slate-500 hover:text-slate-800'
                }`}
              >
                <CheckCircle2 className="w-3.5 h-3.5" />
                <span>Completed Results ({stats.completed})</span>
              </button>
              <button
                onClick={() => setSelectedStatusTab('critical')}
                className={`px-3 py-2 border-b-2 whitespace-nowrap transition cursor-pointer flex items-center gap-1.5 ${
                  selectedStatusTab === 'critical'
                    ? 'border-rose-600 text-rose-700 dark:text-rose-400'
                    : 'border-transparent text-slate-500 hover:text-slate-800'
                }`}
              >
                <AlertTriangle className="w-3.5 h-3.5 text-rose-600" />
                <span>Critical Flags ({stats.criticalFlags})</span>
              </button>
            </div>
          </div>

          {/* Central Lab Queue Table */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-2xs">
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse text-xs">
                <thead>
                  <tr className="border-b border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-800/40 text-[11px] font-bold text-slate-500 uppercase tracking-wider">
                    <th className="py-3 px-4">Accession / Barcode</th>
                    <th className="py-3 px-4">Patient Details</th>
                    <th className="py-3 px-4">Requested Test</th>
                    <th className="py-3 px-4">Specimen Status</th>
                    <th className="py-3 px-4">Urgency</th>
                    <th className="py-3 px-4">Requested By</th>
                    <th className="py-3 px-4 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                  {filteredOrders.length === 0 ? (
                    <tr>
                      <td colSpan={7} className="py-12 text-center text-slate-400">
                        <Beaker className="w-8 h-8 mx-auto mb-2 opacity-40 text-teal-600" />
                        <p className="font-semibold text-sm">No laboratory orders matched your filter.</p>
                        <p className="text-[11px]">Click "+ Order Lab Test" above to request a diagnostic test.</p>
                      </td>
                    </tr>
                  ) : (
                    filteredOrders.map((order) => {
                      const hasCritical = isCriticalOrder(order);
                      return (
                        <tr
                          key={order.id}
                          className={`hover:bg-slate-50/80 dark:hover:bg-slate-800/40 transition-colors ${
                            hasCritical ? 'bg-rose-50/30 dark:bg-rose-950/10' : ''
                          }`}
                        >
                          {/* Accession & Barcode */}
                          <td className="py-3.5 px-4">
                            <div className="font-mono font-bold text-teal-800 dark:text-teal-300">
                              {order.accessionNumber}
                            </div>
                            <div className="text-[10px] text-slate-400 flex items-center gap-1 font-mono">
                              <Barcode className="w-3 h-3 text-slate-400" />
                              <span>{order.specimenType.toUpperCase()}</span>
                            </div>
                          </td>

                          {/* Patient Details */}
                          <td className="py-3.5 px-4">
                            <div className="font-bold text-slate-900 dark:text-white">
                              {order.patientName}
                            </div>
                            <div className="text-[11px] text-slate-500 font-mono">
                              {order.clinicNumber}
                            </div>
                          </td>

                          {/* Test Name & Category */}
                          <td className="py-3.5 px-4 max-w-xs">
                            <div className="font-bold text-slate-900 dark:text-slate-100 truncate">
                              {order.testName}
                            </div>
                            <div className="text-[10px] text-slate-400 uppercase font-semibold">
                              {order.testCategory}
                            </div>
                            {order.clinicalIndication && (
                              <p className="text-[11px] text-slate-500 italic truncate mt-0.5" title={order.clinicalIndication}>
                                "{order.clinicalIndication}"
                              </p>
                            )}
                          </td>

                          {/* Specimen Status Pipeline */}
                          <td className="py-3.5 px-4">
                            <div className="space-y-1">
                              <span
                                className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-black uppercase tracking-wider ${
                                  order.specimenStatus === 'pending_collection'
                                    ? 'bg-amber-100 dark:bg-amber-950/80 text-amber-800 dark:text-amber-300'
                                    : order.specimenStatus === 'collected'
                                    ? 'bg-sky-100 dark:bg-sky-950/80 text-sky-800 dark:text-sky-300'
                                    : order.specimenStatus === 'received' || order.specimenStatus === 'processing'
                                    ? 'bg-blue-100 dark:bg-blue-950/80 text-blue-800 dark:text-blue-300'
                                    : 'bg-emerald-100 dark:bg-emerald-950/80 text-emerald-800 dark:text-emerald-300'
                                }`}
                              >
                                {order.specimenStatus === 'pending_collection' && <Clock className="w-3 h-3" />}
                                {order.specimenStatus === 'collected' && <Droplet className="w-3 h-3" />}
                                {(order.specimenStatus === 'received' || order.specimenStatus === 'processing') && (
                                  <Microscope className="w-3 h-3" />
                                )}
                                {order.specimenStatus === 'completed' && <CheckCircle2 className="w-3 h-3" />}
                                <span>{order.specimenStatus.replace('_', ' ')}</span>
                              </span>

                              {/* Progress bar */}
                              <div className="w-24 h-1.5 bg-slate-200 dark:bg-slate-700 rounded-full overflow-hidden">
                                <div
                                  className={`h-full ${
                                    order.specimenStatus === 'pending_collection'
                                      ? 'w-1/4 bg-amber-500'
                                      : order.specimenStatus === 'collected'
                                      ? 'w-2/4 bg-sky-500'
                                      : order.specimenStatus === 'received' || order.specimenStatus === 'processing'
                                      ? 'w-3/4 bg-blue-500'
                                      : 'w-full bg-emerald-500'
                                  }`}
                                />
                              </div>
                            </div>
                          </td>

                          {/* Urgency */}
                          <td className="py-3.5 px-4">
                            <span
                              className={`inline-block px-2 py-0.5 rounded-md text-[10px] font-black uppercase tracking-wider ${
                                order.urgency === 'stat_emergency'
                                  ? 'bg-rose-100 dark:bg-rose-950 text-rose-700 dark:text-rose-300 border border-rose-300 dark:border-rose-800'
                                  : order.urgency === 'urgent'
                                  ? 'bg-amber-100 dark:bg-amber-950 text-amber-800 dark:text-amber-300'
                                  : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400'
                              }`}
                            >
                              {order.urgency.replace('_', ' ')}
                            </span>
                          </td>

                          {/* Requested By & Date */}
                          <td className="py-3.5 px-4 text-[11px]">
                            <div className="font-semibold text-slate-800 dark:text-slate-200 truncate">
                              {order.requestedBy}
                            </div>
                            <div className="text-slate-400 font-mono text-[10px]">
                              {new Date(order.requestedAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                            </div>
                          </td>

                          {/* Action Buttons */}
                          <td className="py-3.5 px-4 text-right">
                            <div className="flex items-center justify-end gap-1.5">
                              {order.specimenStatus === 'pending_collection' && (
                                <button
                                  onClick={() => handleOpenCollectModal(order)}
                                  className="px-2.5 py-1.5 bg-amber-600 hover:bg-amber-700 text-white rounded-lg text-xs font-bold transition flex items-center gap-1 cursor-pointer"
                                  title="Phlebotomy Specimen Collection"
                                >
                                  <Droplet className="w-3.5 h-3.5" />
                                  <span>Collect</span>
                                </button>
                              )}

                              {order.specimenStatus === 'collected' && (
                                <button
                                  onClick={() => handleReceiveInLab(order)}
                                  className="px-2.5 py-1.5 bg-sky-600 hover:bg-sky-700 text-white rounded-lg text-xs font-bold transition flex items-center gap-1 cursor-pointer"
                                  title="Receive Specimen at Laboratory Bench"
                                >
                                  <Check className="w-3.5 h-3.5" />
                                  <span>Receive</span>
                                </button>
                              )}

                              {(order.specimenStatus === 'received' || order.specimenStatus === 'processing') && (
                                <button
                                  onClick={() => handleOpenResultsModal(order)}
                                  className="px-2.5 py-1.5 bg-blue-600 hover:bg-blue-700 text-white rounded-lg text-xs font-bold transition flex items-center gap-1 cursor-pointer"
                                  title="Record Results"
                                >
                                  <FileText className="w-3.5 h-3.5" />
                                  <span>Results</span>
                                </button>
                              )}

                              {apiMode && (order.status === 'pending' || order.status === 'in_progress') && (
                                <button
                                  onClick={() => {
                                    const reason = window.prompt('Reason for cancelling this lab order (optional):');
                                    if (reason === null) return;
                                    void runApiWrite('Lab order was not cancelled', () => source.cancelLab(order.id, reason.trim() || undefined));
                                  }}
                                  className="px-2.5 py-1.5 border border-rose-300 text-rose-700 hover:bg-rose-50 rounded-lg text-xs font-bold transition cursor-pointer"
                                  title="Cancel lab order"
                                >
                                  Cancel
                                </button>
                              )}

                              {order.status === 'completed' && (
                                <>
                                  <button
                                    onClick={() => setViewingReportOrder(order)}
                                    className="px-2.5 py-1.5 bg-teal-50 dark:bg-teal-950 border border-teal-300 dark:border-teal-700 text-teal-800 dark:text-teal-200 hover:bg-teal-100 rounded-lg text-xs font-bold transition flex items-center gap-1 cursor-pointer"
                                    title="View & Print Official Lab Report"
                                  >
                                    <FileText className="w-3.5 h-3.5" />
                                    <span>Report</span>
                                  </button>
                                  <button
                                    onClick={() => handleOpenResultsModal(order)}
                                    className="p-1.5 text-slate-400 hover:text-slate-600 rounded-lg border border-slate-200 dark:border-slate-800 cursor-pointer"
                                    title="Edit Results"
                                  >
                                    <Activity className="w-3.5 h-3.5" />
                                  </button>
                                </>
                              )}
                            </div>
                          </td>
                        </tr>
                      );
                    })
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </>
      ) : (
        /* Radiology & Imaging Tab */
        <div className="space-y-4">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div>
              <h3 className="text-sm font-bold text-slate-900 dark:text-white uppercase tracking-wider">
                Diagnostic Radiology & Imaging Studies ({radiologyStudies.length})
              </h3>
              <span className="text-xs text-slate-500 font-mono">
                DICOM Study Registry & Radiologist Clinical Impressions
              </span>
            </div>
            <button
              onClick={() => {
                if (apiMode) setRadPatientId('');
                else if (patients.length > 0) setRadPatientId(patients[0].id);
                setIsRadiologyOrderOpen(true);
              }}
              className="px-3.5 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold flex items-center gap-1.5 self-start sm:self-auto cursor-pointer"
            >
              <Plus className="w-3.5 h-3.5" />
              <span>Order Imaging Study</span>
            </button>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {radiologyStudies.map((study) => {
              const pat = patients.find((p) => p.id === study.patientId);
              return (
                <div
                  key={study.id}
                  className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-2xs space-y-4 flex flex-col justify-between"
                >
                  <div className="space-y-4">
                    <div className="flex items-center justify-between">
                      <span className="text-[11px] font-mono font-bold text-teal-700 dark:text-teal-300 uppercase">
                        {study.id}
                      </span>
                      <span
                        className={`text-[10px] font-bold uppercase ${
                          study.status === 'completed'
                            ? 'text-emerald-600 dark:text-emerald-400'
                            : 'text-amber-600 dark:text-amber-400'
                        }`}
                      >
                        {study.status}
                      </span>
                    </div>

                    <div className="flex items-center gap-3">
                      <div className="w-14 h-14 rounded-xl bg-slate-900 flex items-center justify-center text-slate-400 border border-slate-800 overflow-hidden shrink-0">
                        {study.imageUrl ? (
                          <img
                            src={study.imageUrl}
                            alt={study.bodyPart}
                            className="w-full h-full object-cover"
                          />
                        ) : (
                          <ImageIcon className="w-7 h-7 opacity-40 text-white" />
                        )}
                      </div>
                      <div>
                        <h4 className="text-sm font-bold text-slate-900 dark:text-white uppercase tracking-tight">
                          {study.type.toUpperCase()} · {study.bodyPart}
                        </h4>
                        <p className="text-xs font-bold text-teal-700 dark:text-teal-400">
                          {pat?.fullName || study.patientName || 'Patient Record'} ({pat?.clinicNumber})
                        </p>
                        <span className="text-[10px] text-slate-400 font-mono">
                          Ordered: {new Date(study.orderedAt).toLocaleDateString()}
                        </span>
                      </div>
                    </div>

                    {study.findings && (
                      <div className="text-xs text-slate-600 dark:text-slate-300">
                        <strong className="text-slate-900 dark:text-white">
                          Findings:
                        </strong>{' '}
                        {study.findings}
                      </div>
                    )}

                    <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-200/80 dark:border-slate-800 text-xs text-slate-600 dark:text-slate-300">
                      <strong className="block text-slate-900 dark:text-white uppercase text-[10px] tracking-wider mb-1 font-bold">
                        Radiologist Clinical Impression:
                      </strong>
                      {study.interpretation ||
                        'Awaiting formal review by district radiologist.'}
                    </div>
                  </div>

                  <div className="pt-2 flex justify-end">
                    <button
                      onClick={() => {
                        setEditingRadStudy(study);
                        setRadFindings(study.findings || '');
                        setRadInterpretation(study.interpretation || '');
                      }}
                      className="px-3 py-1.5 rounded-xl border border-slate-200 dark:border-slate-700 hover:border-teal-600 text-xs font-semibold text-slate-700 dark:text-slate-200 transition-colors cursor-pointer"
                    >
                      {study.interpretation
                        ? 'Update Radiology Report'
                        : 'Record Radiology Report'}
                    </button>
                  </div>
                </div>
              );
            })}
          </div>

          {/* Order New Imaging Study Modal */}
          {isRadiologyOrderOpen && (
            <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 backdrop-blur-xs p-4">
              <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-md w-full border border-slate-200 dark:border-slate-800 shadow-xl overflow-hidden">
                <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between bg-slate-50 dark:bg-slate-800/50">
                  <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                    Order Radiology / Ultrasound Study
                  </h3>
                  <button
                    onClick={() => setIsRadiologyOrderOpen(false)}
                    className="text-slate-400 hover:text-slate-600 cursor-pointer"
                  >
                    <X className="w-5 h-5" />
                  </button>
                </div>
                <form onSubmit={handleCreateRadiologyOrder} className="p-6 space-y-4">
                  <div>
                    <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                      Patient *
                    </label>
                    {apiMode ? (
                      <input
                        aria-label="Radiology patient ID"
                        value={radPatientId}
                        onChange={(e) => setRadPatientId(e.target.value)}
                        placeholder="Patient ID from the patient registry"
                        className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                      />
                    ) : (
                    <select
                      value={radPatientId}
                      onChange={(e) => setRadPatientId(e.target.value)}
                      className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                    >
                      {patients.map((p) => (
                        <option key={p.id} value={p.id}>
                          {p.fullName} ({p.clinicNumber})
                        </option>
                      ))}
                    </select>
                    )}
                  </div>
                  <div className="grid grid-cols-2 gap-3">
                    <div>
                      <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                        Modality
                      </label>
                      <select
                        value={radType}
                        onChange={(e) => setRadType(e.target.value as any)}
                        className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                      >
                        <option value="xray">X-Ray (Radiographie)</option>
                        <option value="ultrasound">Ultrasound (Échographie)</option>
                        <option value="ct">CT Scan (Scanner)</option>
                        <option value="mri">MRI (IRM)</option>
                      </select>
                    </div>
                    <div>
                      <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                        Anatomical Region *
                      </label>
                      <input
                        type="text"
                        value={radBodyPart}
                        onChange={(e) => setRadBodyPart(e.target.value)}
                        className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                        required
                      />
                    </div>
                  </div>
                  <div>
                    <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                      Initial Findings / Clinical Indication
                    </label>
                    <textarea
                      rows={2}
                      value={radFindings}
                      onChange={(e) => setRadFindings(e.target.value)}
                      placeholder="Enter clinical indication or preliminary findings..."
                      className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                    />
                  </div>
                  <div className="flex justify-end gap-2 pt-2">
                    <button
                      type="button"
                      onClick={() => setIsRadiologyOrderOpen(false)}
                      className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-semibold text-slate-600 dark:text-slate-300 cursor-pointer"
                    >
                      Cancel
                    </button>
                    <button
                      type="submit"
                      className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold cursor-pointer"
                    >
                      Submit Imaging Order
                    </button>
                  </div>
                </form>
              </div>
            </div>
          )}

          {/* Update Radiology Report Modal */}
          {editingRadStudy && (
            <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 backdrop-blur-xs p-4">
              <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-md w-full border border-slate-200 dark:border-slate-800 shadow-xl overflow-hidden">
                <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between bg-slate-50 dark:bg-slate-800/50">
                  <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                    Radiologist Report · {editingRadStudy.id}
                  </h3>
                  <button
                    onClick={() => setEditingRadStudy(null)}
                    className="text-slate-400 hover:text-slate-600 cursor-pointer"
                  >
                    <X className="w-5 h-5" />
                  </button>
                </div>
                <form onSubmit={handleSaveRadiologyReport} className="p-6 space-y-4">
                  <div>
                    <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                      Radiological Findings *
                    </label>
                    <textarea
                      rows={3}
                      value={radFindings}
                      onChange={(e) => setRadFindings(e.target.value)}
                      className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                      required
                    />
                  </div>
                  <div>
                    <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                      Formal Clinical Impression *
                    </label>
                    <textarea
                      rows={2}
                      value={radInterpretation}
                      onChange={(e) => setRadInterpretation(e.target.value)}
                      className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                      required
                    />
                  </div>
                  <div className="flex justify-end gap-2 pt-2">
                    <button
                      type="button"
                      onClick={() => setEditingRadStudy(null)}
                      className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-semibold text-slate-600 dark:text-slate-300 cursor-pointer"
                    >
                      Cancel
                    </button>
                    <button
                      type="submit"
                      className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold cursor-pointer"
                    >
                      Verify & Save Report
                    </button>
                  </div>
                </form>
              </div>
            </div>
          )}
        </div>
      )}

      {/* MODAL 1: ORDER LAB TEST MODAL */}
      {isOrderModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 backdrop-blur-xs p-4 overflow-y-auto">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-xl w-full border border-slate-200 dark:border-slate-800 shadow-xl overflow-hidden my-8">
            <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between bg-teal-50/50 dark:bg-slate-800/50">
              <div className="flex items-center gap-2">
                <Beaker className="w-5 h-5 text-teal-600" />
                <h3 className="text-base font-bold text-slate-900 dark:text-white">
                  Order Laboratory Test
                </h3>
              </div>
              <button
                onClick={() => setIsOrderModalOpen(false)}
                className="text-slate-400 hover:text-slate-600 cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <form onSubmit={handleCreateOrder} className="p-6 space-y-4">
              {/* Patient Selection */}
              <div className="space-y-1">
                <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 uppercase">
                  Select Patient *
                </label>
                {apiMode ? (
                  <input
                    aria-label="Patient ID"
                    value={orderPatientId}
                    onChange={(e) => setOrderPatientId(e.target.value)}
                    required
                    placeholder="Patient ID from the patient registry"
                    className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 font-semibold"
                  />
                ) : (
                <select
                  value={orderPatientId}
                  onChange={(e) => setOrderPatientId(e.target.value)}
                  required
                  className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 font-semibold focus:outline-none focus:ring-2 focus:ring-teal-500 cursor-pointer"
                >
                  {patients.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.fullName} ({p.clinicNumber}) — {p.age}y / {p.gender}
                    </option>
                  ))}
                </select>
                )}
              </div>

              {/* Standard Test Presets Picker */}
              <div className="space-y-1">
                <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 uppercase">
                  MINSANTE Predefined Diagnostic Panels
                </label>
                <select
                  value={orderTestName}
                  onChange={(e) => handleSelectPreset(e.target.value)}
                  className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 font-semibold focus:outline-none focus:ring-2 focus:ring-teal-500 cursor-pointer"
                >
                  {STANDARD_TEST_PRESETS.map((preset) => (
                    <option key={preset.name} value={preset.name}>
                      [{preset.category.toUpperCase()}] {preset.name}
                    </option>
                  ))}
                </select>
              </div>

              <div className="grid grid-cols-2 gap-3">
                {/* Category */}
                <div className="space-y-1">
                  <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 uppercase">
                    Category
                  </label>
                  <select
                    value={orderCategory}
                    onChange={(e) => setOrderCategory(e.target.value as LabTestCategory)}
                    className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 font-semibold"
                  >
                    <option value="hematology">Hematology</option>
                    <option value="parasitology">Parasitology</option>
                    <option value="biochemistry">Biochemistry</option>
                    <option value="microbiology">Microbiology</option>
                    <option value="serology">Serology</option>
                    <option value="urinalysis">Urinalysis</option>
                  </select>
                </div>

                {/* Specimen Type */}
                <div className="space-y-1">
                  <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 uppercase">
                    Specimen Type
                  </label>
                  <select
                    value={orderSpecimenType}
                    onChange={(e) => setOrderSpecimenType(e.target.value as any)}
                    className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 font-semibold"
                  >
                    <option value="blood">Whole Blood (EDTA)</option>
                    <option value="serum">Serum (Dry Tube)</option>
                    <option value="urine">Clean-Catch Urine</option>
                    <option value="stool">Fresh Stool</option>
                    <option value="sputum">Sputum</option>
                    <option value="swab">Swab</option>
                    <option value="csf">CSF</option>
                  </select>
                </div>
              </div>

              {/* Urgency */}
              <div className="space-y-1">
                <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 uppercase">
                  Clinical Urgency Level
                </label>
                <div className="grid grid-cols-3 gap-2">
                  {(['routine', 'urgent', 'stat_emergency'] as LabUrgency[]).map((urg) => (
                    <button
                      key={urg}
                      type="button"
                      onClick={() => setOrderUrgency(urg)}
                      className={`py-2 px-3 rounded-xl text-xs font-bold transition border cursor-pointer ${
                        orderUrgency === urg
                          ? urg === 'stat_emergency'
                            ? 'bg-rose-600 text-white border-rose-600'
                            : urg === 'urgent'
                            ? 'bg-amber-600 text-white border-amber-600'
                            : 'bg-teal-700 text-white border-teal-700'
                          : 'border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 hover:bg-slate-50'
                      }`}
                    >
                      {urg === 'stat_emergency' ? 'STAT EMERGENCY' : urg.toUpperCase()}
                    </button>
                  ))}
                </div>
              </div>

              {/* Indication */}
              <div className="space-y-1">
                <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 uppercase">
                  Clinical Indication / Diagnostic Suspicion
                </label>
                <textarea
                  rows={3}
                  value={orderIndication}
                  onChange={(e) => setOrderIndication(e.target.value)}
                  placeholder="e.g. Recurrent fever 39.5°C, abdominal cramps, rule out severe malaria or typhoid..."
                  className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 focus:outline-none focus:ring-2 focus:ring-teal-500"
                />
              </div>

              <div className="pt-3 border-t border-slate-200 dark:border-slate-800 flex justify-end gap-3">
                <button
                  type="button"
                  onClick={() => setIsOrderModalOpen(false)}
                  className="px-4 py-2 text-xs font-bold text-slate-600 hover:text-slate-800 cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-5 py-2.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold shadow-xs cursor-pointer flex items-center gap-1.5"
                >
                  <Plus className="w-4 h-4" />
                  <span>Generate Accession & Order</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* MODAL 2: SPECIMEN COLLECTION MODAL */}
      {collectingOrder && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 backdrop-blur-xs p-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-md w-full border border-slate-200 dark:border-slate-800 shadow-xl overflow-hidden">
            <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between bg-amber-50 dark:bg-amber-950/40">
              <div className="flex items-center gap-2">
                <Droplet className="w-5 h-5 text-amber-600" />
                <h3 className="text-base font-bold text-amber-900 dark:text-amber-200">
                  Phlebotomy & Specimen Collection
                </h3>
              </div>
              <button
                onClick={() => setCollectingOrder(null)}
                className="text-slate-400 hover:text-slate-600 cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="p-6 space-y-4">
              <div className="p-3 bg-slate-50 dark:bg-slate-800/60 rounded-xl space-y-1 text-xs">
                <div className="flex justify-between font-mono font-bold text-teal-700 dark:text-teal-400">
                  <span>{collectingOrder.accessionNumber}</span>
                  <span className="uppercase">{collectingOrder.specimenType}</span>
                </div>
                <div className="font-bold text-slate-900 dark:text-white">
                  {collectingOrder.patientName} ({collectingOrder.clinicNumber})
                </div>
                <div className="text-slate-500">{collectingOrder.testName}</div>
              </div>

              <div className="space-y-1">
                <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 uppercase">
                  Collector / Phlebotomist Name
                </label>
                <input
                  type="text"
                  value={collectorName}
                  onChange={(e) => setCollectorName(e.target.value)}
                  className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 font-semibold"
                />
              </div>

              <div className="space-y-1">
                <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 uppercase">
                  Specimen Container Barcode / Label ID
                </label>
                <input
                  type="text"
                  value={containerBarcode}
                  onChange={(e) => setContainerBarcode(e.target.value)}
                  className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 font-mono font-semibold"
                />
              </div>

              <div className="p-3 bg-teal-50 dark:bg-teal-950/40 border border-teal-200 dark:border-teal-800 rounded-xl text-teal-800 dark:text-teal-300 text-xs flex items-center gap-2">
                <CheckCircle2 className="w-4 h-4 shrink-0 text-teal-600" />
                <span>Affix label barcode to specimen tube before laboratory courier transit.</span>
              </div>

              <div className="pt-2 border-t border-slate-200 dark:border-slate-800 flex justify-end gap-3">
                <button
                  type="button"
                  onClick={() => setCollectingOrder(null)}
                  className="px-4 py-2 text-xs font-bold text-slate-600 hover:text-slate-800 cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="button"
                  onClick={handleConfirmCollection}
                  className="px-5 py-2.5 rounded-xl bg-amber-600 hover:bg-amber-700 text-white text-xs font-bold shadow-xs cursor-pointer flex items-center gap-1.5"
                >
                  <Check className="w-4 h-4" />
                  <span>Confirm Phlebotomy</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* MODAL 3: RESULTS ENTRY & INTERPRETATION MODAL */}
      {recordingOrder && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 backdrop-blur-xs p-4 overflow-y-auto">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-3xl w-full border border-slate-200 dark:border-slate-800 shadow-xl overflow-hidden my-8">
            <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between bg-blue-50/50 dark:bg-slate-800/50">
              <div>
                <div className="text-[10px] font-mono font-bold text-teal-700 dark:text-teal-400">
                  {recordingOrder.accessionNumber} · {recordingOrder.clinicNumber}
                </div>
                <h3 className="text-base font-black text-slate-900 dark:text-white">
                  Enter Laboratory Results: {recordingOrder.testName}
                </h3>
              </div>
              <button
                onClick={() => setRecordingOrder(null)}
                className="text-slate-400 hover:text-slate-600 cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <form onSubmit={handleSaveResults} className="p-6 space-y-5">
              {/* Patient Banner */}
              <div className="p-3 bg-slate-50 dark:bg-slate-800/60 rounded-xl flex items-center justify-between text-xs">
                <div>
                  <span className="font-bold text-slate-900 dark:text-white">{recordingOrder.patientName}</span>
                  <span className="text-slate-400 ml-2">({recordingOrder.specimenType.toUpperCase()})</span>
                </div>
                <span className="font-semibold text-slate-500">
                  Ordered by: {recordingOrder.requestedBy}
                </span>
              </div>

              {/* Analyte Parameters Table */}
              <div className="space-y-2">
                <div className="flex items-center justify-between">
                  <label className="text-xs font-bold text-slate-700 dark:text-slate-300 uppercase tracking-wider">
                    Analyte Results & Reference Intervals
                  </label>
                  <button
                    type="button"
                    onClick={handleAddParam}
                    className="text-[11px] font-bold text-teal-700 dark:text-teal-400 hover:underline flex items-center gap-1 cursor-pointer"
                  >
                    <Plus className="w-3 h-3" />
                    <span>Add Parameter</span>
                  </button>
                </div>

                <div className="border border-slate-200 dark:border-slate-800 rounded-xl overflow-hidden">
                  <table className="w-full text-left text-xs">
                    <thead>
                      <tr className="bg-slate-50 dark:bg-slate-800 text-[10px] font-bold text-slate-500 uppercase">
                        <th className="py-2.5 px-3">Parameter</th>
                        <th className="py-2.5 px-3">Measured Value</th>
                        <th className="py-2.5 px-3">Unit</th>
                        <th className="py-2.5 px-3">Reference Range</th>
                        <th className="py-2.5 px-3">Flag</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                      {resultItems.map((item, idx) => (
                        <tr key={idx} className="hover:bg-slate-50/50">
                          <td className="py-2 px-3">
                            <input
                              type="text"
                              value={item.parameter}
                              onChange={(e) => handleResultChange(idx, 'parameter', e.target.value)}
                              className="w-full px-2 py-1 bg-transparent border-b border-slate-200 dark:border-slate-700 font-semibold focus:outline-none"
                            />
                          </td>
                          <td className="py-2 px-3">
                            <input
                              type="text"
                              value={item.value}
                              onChange={(e) => handleResultChange(idx, 'value', e.target.value)}
                              placeholder="Value..."
                              className="w-full px-2 py-1 bg-white dark:bg-slate-800 rounded-lg border border-slate-200 dark:border-slate-700 font-mono font-bold focus:outline-none focus:ring-1 focus:ring-teal-500"
                            />
                          </td>
                          <td className="py-2 px-3">
                            <input
                              type="text"
                              value={item.unit}
                              onChange={(e) => handleResultChange(idx, 'unit', e.target.value)}
                              className="w-20 px-2 py-1 bg-transparent text-slate-500 text-[11px] focus:outline-none"
                            />
                          </td>
                          <td className="py-2 px-3">
                            <input
                              type="text"
                              value={item.referenceRange}
                              onChange={(e) => handleResultChange(idx, 'referenceRange', e.target.value)}
                              className="w-28 px-2 py-1 bg-transparent text-slate-400 text-[11px] font-mono focus:outline-none"
                            />
                          </td>
                          <td className="py-2 px-3">
                            <select
                              value={item.flag || 'normal'}
                              onChange={(e) => handleResultChange(idx, 'flag', e.target.value as any)}
                              className={`text-[10px] font-bold px-2 py-1 rounded-md border focus:outline-none cursor-pointer ${
                                item.flag === 'critical'
                                  ? 'bg-rose-100 text-rose-800 border-rose-300'
                                  : item.flag === 'high'
                                  ? 'bg-amber-100 text-amber-800 border-amber-300'
                                  : item.flag === 'low'
                                  ? 'bg-blue-100 text-blue-800 border-blue-300'
                                  : 'bg-slate-100 text-slate-700 border-slate-200 dark:bg-slate-800 dark:text-slate-300'
                              }`}
                            >
                              <option value="normal">NORMAL</option>
                              <option value="low">LOW</option>
                              <option value="high">HIGH</option>
                              <option value="critical">CRITICAL</option>
                            </select>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>

              {/* Interpretation */}
              <div className="space-y-1">
                <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 uppercase">
                  Biologist / Clinician Interpretation & Clinical Decision Support
                </label>
                <textarea
                  rows={3}
                  value={interpretationText}
                  onChange={(e) => setInterpretationText(e.target.value)}
                  placeholder="Clinical synthesis, alert notes, recommended follow-up therapy..."
                  className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 focus:outline-none focus:ring-2 focus:ring-teal-500"
                />
              </div>

              {/* Performed By */}
              <div className="grid grid-cols-2 gap-3">
                <div className="space-y-1">
                  <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 uppercase">
                    Laboratory Technologist
                  </label>
                  <input
                    type="text"
                    value={technicianName}
                    onChange={(e) => setTechnicianName(e.target.value)}
                    className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 font-semibold"
                  />
                </div>
                <div className="space-y-1">
                  <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 uppercase">
                    Attending Medical Validator
                  </label>
                  <input
                    type="text"
                    disabled
                    value={currentUser?.fullName || 'Dr. Kwame Mensah, MD'}
                    className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-100 dark:bg-slate-800/50 text-slate-500 font-semibold"
                  />
                </div>
              </div>

              <div className="pt-3 border-t border-slate-200 dark:border-slate-800 flex justify-end gap-3">
                <button
                  type="button"
                  onClick={() => setRecordingOrder(null)}
                  className="px-4 py-2 text-xs font-bold text-slate-600 hover:text-slate-800 cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-5 py-2.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold shadow-xs cursor-pointer flex items-center gap-1.5"
                >
                  <CheckCircle2 className="w-4 h-4" />
                  <span>Verify & Sign Lab Report</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* MODAL 4: OFFICIAL PRINTABLE LAB REPORT MODAL */}
      {viewingReportOrder && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 backdrop-blur-xs p-4 overflow-y-auto">
          <div className="bg-white text-slate-900 rounded-2xl max-w-2xl w-full border border-slate-300 shadow-2xl overflow-hidden my-8">
            {/* Modal Controls (Not Printed) */}
            <div className="no-print px-6 py-3 border-b border-slate-200 bg-slate-50 flex items-center justify-between">
              <span className="text-xs font-bold text-slate-600">
                Official Laboratory Report Preview
              </span>
              <div className="flex items-center gap-2">
                <button
                  onClick={() => window.print()}
                  className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-bold flex items-center gap-1.5 cursor-pointer shadow-xs"
                >
                  <Printer className="w-3.5 h-3.5" />
                  <span>Print Report</span>
                </button>
                <button
                  onClick={() => setViewingReportOrder(null)}
                  className="text-slate-400 hover:text-slate-600 cursor-pointer"
                >
                  <X className="w-5 h-5" />
                </button>
              </div>
            </div>

            {/* Printable Report Sheet */}
            <div className="p-8 space-y-6 text-slate-900 bg-white">
              {/* Header: Republic of Cameroon MINSANTE */}
              <div className="text-center border-b-2 border-slate-900 pb-4">
                <div className="text-[11px] font-bold uppercase tracking-wider text-slate-700">
                  RÉPUBLIQUE DU CAMEROUN · REPUBLIC OF CAMEROON
                </div>
                <div className="text-[10px] text-slate-500 italic">
                  Paix - Travail - Patrie / Peace - Work - Fatherland
                </div>
                <div className="text-xs font-extrabold uppercase mt-1 text-slate-800">
                  MINISTÈRE DE LA SANTÉ PUBLIQUE (MINSANTE)
                </div>
                <div className="text-sm font-black text-teal-900 uppercase mt-0.5">
                  LABORATOIRE CENTRAL DE BIOLOGIE CLINIQUE
                </div>
                <div className="text-[10px] text-slate-500">
                  District de Santé de Bonassama · Hôpital de District & Unité Mobile
                </div>
              </div>

              {/* Accession & Patient Information Grid */}
              <div className="grid grid-cols-2 gap-4 text-xs border border-slate-200 p-3 rounded-lg bg-slate-50/50">
                <div>
                  <div><strong className="text-slate-600">Patient:</strong> <span className="font-bold text-slate-900">{viewingReportOrder.patientName}</span></div>
                  <div><strong className="text-slate-600">Clinic N°:</strong> <span className="font-mono">{viewingReportOrder.clinicNumber}</span></div>
                  <div><strong className="text-slate-600">Accession N°:</strong> <span className="font-mono font-bold text-teal-800">{viewingReportOrder.accessionNumber}</span></div>
                </div>
                <div>
                  <div><strong className="text-slate-600">Prescribing Clinician:</strong> {viewingReportOrder.requestedBy}</div>
                  <div><strong className="text-slate-600">Specimen Type:</strong> {viewingReportOrder.specimenType.toUpperCase()}</div>
                  <div><strong className="text-slate-600">Validated:</strong> {viewingReportOrder.completedAt ? new Date(viewingReportOrder.completedAt).toLocaleString() : 'N/A'}</div>
                </div>
              </div>

              {/* Test Name Title */}
              <div>
                <h4 className="text-sm font-black uppercase tracking-wide border-b border-teal-700 pb-1 text-teal-900">
                  {viewingReportOrder.testName}
                </h4>
              </div>

              {/* Results Table */}
              <table className="w-full text-left text-xs border-collapse">
                <thead>
                  <tr className="border-b border-slate-300 text-[10px] font-bold text-slate-600 uppercase bg-slate-100">
                    <th className="py-2 px-3">Analyte / Examination</th>
                    <th className="py-2 px-3">Result</th>
                    <th className="py-2 px-3">Unit</th>
                    <th className="py-2 px-3">Biological Reference</th>
                    <th className="py-2 px-3 text-center">Status</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-200">
                  {viewingReportOrder.results?.map((res, i) => (
                    <tr key={i} className={res.flag === 'critical' ? 'bg-rose-50 font-bold' : ''}>
                      <td className="py-2 px-3">{res.parameter}</td>
                      <td className="py-2 px-3 font-mono font-bold text-slate-900">{res.value}</td>
                      <td className="py-2 px-3 text-slate-600 text-[11px]">{res.unit}</td>
                      <td className="py-2 px-3 text-slate-500 font-mono text-[11px]">{res.referenceRange}</td>
                      <td className="py-2 px-3 text-center">
                        <span
                          className={`text-[9px] font-black uppercase px-2 py-0.5 rounded-full ${
                            res.flag === 'critical'
                              ? 'bg-rose-200 text-rose-900'
                              : res.flag === 'high' || res.flag === 'low'
                              ? 'bg-amber-100 text-amber-900'
                              : 'bg-emerald-100 text-emerald-900'
                          }`}
                        >
                          {res.flag || 'NORMAL'}
                        </span>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>

              {/* Interpretation Section */}
              {viewingReportOrder.interpretation && (
                <div className="p-3 bg-slate-50 border border-slate-200 rounded-lg text-xs space-y-1">
                  <div className="font-bold text-slate-800 uppercase text-[10px]">
                    Clinical Biology Diagnostic Interpretation:
                  </div>
                  <p className="text-slate-700 leading-relaxed font-serif">
                    {viewingReportOrder.interpretation}
                  </p>
                </div>
              )}

              {/* Signatures & QR Code */}
              <div className="pt-6 border-t-2 border-slate-800 flex items-center justify-between text-xs">
                <div className="flex items-center gap-3">
                  <QrCode className="w-12 h-12 text-slate-800" />
                  <div className="text-[10px] text-slate-500">
                    <span className="font-bold block text-slate-700">Digital MOH Verification</span>
                    <span>MINSANTE-LIS-{viewingReportOrder.accessionNumber}</span>
                  </div>
                </div>

                <div className="text-right space-y-1">
                  <div className="text-[10px] text-slate-500">Validated Electronically by:</div>
                  <div className="font-bold font-serif text-slate-900">
                    {viewingReportOrder.verifiedBy || 'Dr. Kwame Mensah, MD'}
                  </div>
                  <div className="text-[10px] text-slate-500">Ordre National des Médecins: CM-ONMC-4821</div>
                </div>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
