/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Inpatient Department (IPD) & Electronic Nursing Rounds Manager
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import { usePriceBook } from '../pricing/usePriceBook.ts';
import { entriesIn, formatXaf } from '../pricing/priceBook.ts';
import { UnpricedNotice } from '../pricing/UnpricedNotice.tsx';
import {
  Bed,
  Users,
  Building2,
  Plus,
  Search,
  CheckCircle2,
  Clock,
  AlertCircle,
  Stethoscope,
  LogOut,
  ClipboardList,
  Activity,
  X,
  Check,
  Sparkles,
  UserCheck,
  ArrowRight,
  Wallet,
  Receipt,
} from 'lucide-react';
import {
  Language,
  Ward,
  Bed as BedType,
  InpatientAdmission,
  NursingNote,
  InvoiceLine,
} from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useAuth } from '../context/AuthContext.tsx';
import { useInpatientSource } from '../api/inpatientDataSource';
import { usePatientDirectorySource } from '../api/patientDataSource';
import { errorMessage } from '../api/dataSourceCommon';
import { PaediatricsPanel } from './PaediatricsPanel.tsx';
import { useUnsavedChanges, useFieldErrors, requiredMsg, savingLabel, vitalProblem, vitalInputAttrs, VITAL_PLAUSIBILITY } from '../hooks';
import { OncologyPanel } from './OncologyPanel.tsx';
import { EmarPanel } from './EmarPanel.tsx';

interface InpatientWardManagerProps {
  language: Language;
  onSelectPatientForConsult?: (patientId: string) => void;
  onDataMutated?: () => void;
}

const COMMON_IPD_DIAGNOSES = [
  'Paludisme Grave Forme Anémique / Neurologique (B50.8)',
  'Crise Hypertensive Urgente / Cardiopathie (I11.9)',
  'Décompensation Diabétique avec Cétose (E11.1)',
  'Pré-éclampsie Sévère / Surveillance Obstétricale (O14.1)',
  'Pneumopathie Aiguë Communautaire Hypoxémiante (J18.9)',
  'Gastro-entérite Aiguë avec Déshydratation Sévère (A09)',
];

const DEFAULT_DISCHARGE_SUMMARY = 'Évolution clinique favorable. Constantes hémodynamiques stables. Sortie autorisée avec ordonnance de relais ambulatoire et contrôle à J7.';

export const InpatientWardManager: React.FC<InpatientWardManagerProps> = ({
  onSelectPatientForConsult,
  onDataMutated,
  language,
}) => {
  const { currentUser } = useAuth();
  const [refreshTick, setRefreshTick] = useState(0);

  // DataSource switch: flag api.inpatient_acute OFF => offlineDb exactly as before; ON => typed client.
  const src = useInpatientSource();
  const patientSrc = usePatientDirectorySource();
  const apiMode = src.mode === 'api';
  const [writeError, setWriteError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [apiNotes, setApiNotes] = useState<NursingNote[]>([]);

  const wards = useMemo(() => (apiMode && !src.loadError ? (src.snapshot?.wards ?? []) : offlineDb.getWards()), [refreshTick, apiMode, src.snapshot]);
  const beds = useMemo(() => (apiMode && !src.loadError ? (src.snapshot?.beds ?? []) : offlineDb.getBeds()), [refreshTick, apiMode, src.snapshot]);
  const admissions = useMemo(() => (apiMode && !src.loadError ? (src.snapshot?.admissions ?? []) : offlineDb.getAdmissions()), [refreshTick, apiMode, src.snapshot]);
  const offlinePatients = useMemo(() => offlineDb.getPatients(), [refreshTick]);
  const patients = apiMode && patientSrc.mode === 'api' && patientSrc.patients ? patientSrc.patients : offlinePatients;

  const [selectedWardId, setSelectedWardId] = useState<string>('all');
  const [searchQuery, setSearchQuery] = useState('');
  const [bannerMessage, setBannerMessage] = useState<string | null>(null);

  // Modal states
  const [isAdmitModalOpen, setIsAdmitModalOpen] = useState(false);
  const [admitPatientId, setAdmitPatientId] = useState(patients[0]?.id || '');
  const [admitWardId, setAdmitWardId] = useState(wards[0]?.id || 'ward-1');
  const [admitBedId, setAdmitBedId] = useState('');
  const [admitDiagnosis, setAdmitDiagnosis] = useState(COMMON_IPD_DIAGNOSES[0]);
  const [admitClinician, setAdmitClinician] = useState(
    currentUser?.fullName || 'Dr. Kwame Mensah, MD'
  );

  // Nursing Rounds & Clinical Inspection Modal
  const [activeRoundsAdmission, setActiveRoundsAdmission] =
    useState<InpatientAdmission | null>(null);
  const [roundSystolic, setRoundSystolic] = useState('128');
  const [roundDiastolic, setRoundDiastolic] = useState('82');
  const [roundHr, setRoundHr] = useState('78');
  const [roundTemp, setRoundTemp] = useState('37.1');
  const [roundSpo2, setRoundSpo2] = useState('98');
  const [roundObservation, setRoundObservation] = useState('');
  const [roundInterventions, setRoundInterventions] = useState('');

  // Discharge Modal
  const [dischargingAdmission, setDischargingAdmission] =
    useState<InpatientAdmission | null>(null);
  const [dischargeSummary, setDischargeSummary] = useState(DEFAULT_DISCHARGE_SUMMARY);
  const [autoBillDischarge, setAutoBillDischarge] = useState(true);
  const [dischargeBedDays, setDischargeBedDays] = useState(3);
  // Bed-day prices come from the clinic's tariff list (D612). The clinic picks the tariff for this stay; nothing is defaulted.
  const { book: priceBook } = usePriceBook();
  const bedTariffs = useMemo(() => entriesIn(priceBook, 'inpatient_bed'), [priceBook]);
  const [dischargeBedTariffId, setDischargeBedTariffId] = useState('');
  const [dischargeExtraTariffId, setDischargeExtraTariffId] = useState('');
  // Draft-loss protection: each modal's draft is compared with what it held when opened.
  const admitSnapshot = () => JSON.stringify([admitPatientId, admitWardId, admitBedId, admitDiagnosis, admitClinician]);
  const [admitBaseline, setAdmitBaseline] = useState('');
  const admitDirty = isAdmitModalOpen && admitSnapshot() !== admitBaseline;
  const roundDirty = !!activeRoundsAdmission && !!(roundObservation.trim() || roundInterventions.trim());
  const dischargeDirty = !!dischargingAdmission && dischargeSummary !== DEFAULT_DISCHARGE_SUMMARY;
  const draftGuard = useUnsavedChanges(admitDirty || roundDirty || dischargeDirty, { language });
  const admitFe = useFieldErrors();
  const roundFe = useFieldErrors();
  const dischargeFe = useFieldErrors();
  const closeAdmit = () => { if (draftGuard.confirmDiscard()) { admitFe.clearAll(); setIsAdmitModalOpen(false); } };
  const closeRounds = () => { if (!roundDirty || draftGuard.confirmDiscard()) { roundFe.clearAll(); setRoundObservation(''); setRoundInterventions(''); setActiveRoundsAdmission(null); return true; } return false; };
  const closeDischarge = () => { if (!dischargeDirty || draftGuard.confirmDiscard()) { dischargeFe.clearAll(); setDischargeSummary(DEFAULT_DISCHARGE_SUMMARY); setDischargingAdmission(null); } };
  const roundVitalErrors = () => ({
    systolicBp: vitalProblem('systolicBp', roundSystolic, language), diastolicBp: vitalProblem('diastolicBp', roundDiastolic, language),
    heartRate: vitalProblem('heartRate', roundHr, language), temperatureC: vitalProblem('temperatureC', roundTemp, language), spO2Percent: vitalProblem('spO2Percent', roundSpo2, language),
  });
  React.useEffect(() => { if (!dischargeBedTariffId && bedTariffs.length === 1) setDischargeBedTariffId(bedTariffs[0].id); }, [bedTariffs, dischargeBedTariffId]);

  const triggerRefresh = (msg?: string) => {
    setRefreshTick((t) => t + 1);
    setWriteError(null);
    onDataMutated?.();
    if (msg) {
      setBannerMessage(msg);
      setTimeout(() => setBannerMessage(null), 4000);
    }
  };

  const activeAdmissions = useMemo(
    () => admissions.filter((a) => a.status === 'admitted'),
    [admissions]
  );

  const dischargedAdmissions = useMemo(
    () => admissions.filter((a) => a.status === 'discharged'),
    [admissions]
  );

  const icuOccupiedCount = useMemo(() => {
    const icuWardIds = wards.filter((w) => w.category === 'icu').map((w) => w.id);
    return beds.filter(
      (b) => icuWardIds.includes(b.wardId) && b.status === 'occupied'
    ).length;
  }, [wards, beds]);

  const filteredWards = useMemo(() => {
    if (selectedWardId === 'all') return wards;
    return wards.filter((w) => w.id === selectedWardId);
  }, [wards, selectedWardId]);

  const availableBedsForSelectedWard = useMemo(() => {
    return beds.filter(
      (b) => b.wardId === admitWardId && b.status === 'available'
    );
  }, [beds, admitWardId]);

  const openAdmitModal = (presetWardId?: string, presetBedId?: string) => {
    const targetWardId = presetWardId || wards[0]?.id || 'ward-1';
    setAdmitWardId(targetWardId);
    const wardAvailable = beds.filter(
      (b) => b.wardId === targetWardId && b.status === 'available'
    );
    setAdmitBedId(presetBedId || wardAvailable[0]?.id || '');
    if (!admitPatientId && patients.length > 0) {
      setAdmitPatientId(patients[0].id);
    }
    setAdmitBaseline(JSON.stringify([admitPatientId || patients[0]?.id || '', targetWardId, presetBedId || wardAvailable[0]?.id || '', admitDiagnosis, admitClinician]));
    admitFe.clearAll();
    setIsAdmitModalOpen(true);
  };

  const handleConfirmAdmission = async (e: React.FormEvent) => {
    e.preventDefault();
    if (busy) return;
    const pat = patients.find((p) => p.id === admitPatientId);
    if (!admitFe.validate({
      admitPatientId: pat ? null : requiredMsg(language),
      admitBedId: admitBedId ? null : (language === 'fr' ? 'Aucun lit disponible choisi.' : 'Choose an available bed.'),
      admitDiagnosis: admitDiagnosis.trim() ? null : requiredMsg(language),
    }) || !pat) return;

    const targetBed = beds.find((b) => b.id === admitBedId);
    if (apiMode) {
      setBusy(true);
      try {
        await src.admit({ patientId: pat.id, wardId: admitWardId, bedId: admitBedId, provisionalDiagnosis: admitDiagnosis.trim(), admittedBy: admitClinician });
        setIsAdmitModalOpen(false);
        triggerRefresh(`Admitted ${pat.fullName} to bed ${targetBed?.label || admitBedId}.`);
      } catch (err) {
        setWriteError(`Admission failed: ${errorMessage(err)}`);
      } finally { setBusy(false); }
      return;
    }
    offlineDb.admitPatient({
      patientId: pat.id,
      patientName: pat.fullName,
      wardId: admitWardId,
      bedId: admitBedId,
      admittedAt: new Date().toISOString(),
      admittedBy: admitClinician,
      provisionalDiagnosis: admitDiagnosis.trim(),
    });

    setIsAdmitModalOpen(false);
    triggerRefresh(
      `Admitted ${pat.fullName} to bed ${targetBed?.label || admitBedId}.`
    );
  };

  const handleSaveNursingRound = async (e: React.FormEvent) => {
    e.preventDefault();
    if (busy || !activeRoundsAdmission) return;
    if (!roundFe.validate({ ...roundVitalErrors(), roundObservation: roundObservation.trim() ? null : requiredMsg(language) })) return;

    if (apiMode) {
      // API mode never invents vitals: every entered value must be a number (the offline path keeps its silent defaults).
      const entered: Record<string, string> = { systolicBp: roundSystolic, diastolicBp: roundDiastolic, heartRate: roundHr, temperatureC: roundTemp, spO2Percent: roundSpo2 };
      const vitals: Record<string, number> = {};
      for (const [k, v] of Object.entries(entered)) {
        if (v.trim() === '') continue;
        const n = Number(v);
        if (!Number.isFinite(n)) { setWriteError(`Nursing round not saved: ${k} must be a number.`); return; }
        vitals[k] = n;
      }
      setBusy(true);
      try {
        await src.addNote(activeRoundsAdmission.id, { nurseName: currentUser?.fullName ?? '', vitals, observation: roundObservation.trim(), interventions: roundInterventions.trim() });
        setRoundObservation('');
        setRoundInterventions('');
        setApiNotes(await src.loadNotes(activeRoundsAdmission.id));
        triggerRefresh(`Recorded bedside nursing round for ${activeRoundsAdmission.patientName}.`);
      } catch (err) {
        setWriteError(`Nursing round not saved: ${errorMessage(err)}`);
      } finally { setBusy(false); }
      return;
    }

    offlineDb.addNursingNote({
      admissionId: activeRoundsAdmission.id,
      nurseName: currentUser?.fullName || 'Infirmière Fatima Zahra, IDE',
      vitals: {
        systolicBp: Number(roundSystolic) || 120,
        diastolicBp: Number(roundDiastolic) || 80,
        heartRate: Number(roundHr) || 76,
        temperatureC: Number(roundTemp) || 37.0,
        spO2Percent: Number(roundSpo2) || 98,
      },
      observation: roundObservation.trim(),
      interventions:
        roundInterventions.trim() || 'Surveillance clinique et constantes.',
    });

    setRoundObservation('');
    setRoundInterventions('');
    triggerRefresh(
      `Recorded bedside nursing round for ${activeRoundsAdmission.patientName}.`
    );
  };

  const handleConfirmDischarge = async (e: React.FormEvent) => {
    e.preventDefault();
    if (busy || !dischargingAdmission) return;
    if (!dischargeFe.validate({ dischargeSummary: dischargeSummary.trim() ? null : requiredMsg(language) })) return;

    if (apiMode) {
      // Auto-billing uses client-side tariffs (hard-coded bed/nursing prices): refused in API mode, invoices come from the revenue module.
      setBusy(true);
      try {
        await src.discharge(dischargingAdmission.id, dischargeSummary.trim());
        const name = dischargingAdmission.patientName;
        if (activeRoundsAdmission?.id === dischargingAdmission.id) setActiveRoundsAdmission(null);
        setDischargingAdmission(null); setDischargeSummary(DEFAULT_DISCHARGE_SUMMARY);
        triggerRefresh(`Discharged ${name}. Bed marked for bio-cleaning & sanitization. No invoice was generated: create the inpatient invoice in the Revenue hub.`);
      } catch (err) {
        setWriteError(`Discharge failed: ${errorMessage(err)}`);
      } finally { setBusy(false); }
      return;
    }

    offlineDb.dischargePatient(
      dischargingAdmission.id,
      dischargeSummary.trim()
    );
    const name = dischargingAdmission.patientName;
    const targetBed = beds.find((b) => b.id === dischargingAdmission.bedId);

    let billingMsg = '';
    if (autoBillDischarge) {
      const days = Math.max(1, Number(dischargeBedDays) || 1);
      const targetWard = wards.find((w) => w.id === dischargingAdmission.wardId);
      const bedTariff = priceBook.entries.find((e) => e.id === dischargeBedTariffId);
      const extraTariff = priceBook.entries.find((e) => e.id === dischargeExtraTariffId);
      if (!bedTariff) {
        setDischargingAdmission(null);
        triggerRefresh('Discharged without an invoice: no priced bed-day tariff was selected. Set the ward bed-day price in Prices and setup, then bill from Revenue & Billing.');
        return;
      }
      const lines: InvoiceLine[] = [
        {
          id: `ln-ward-${Date.now()}-1`,
          description: `${bedTariff.name} (${days} day${days > 1 ? 's' : ''} in ${targetWard?.name || 'Ward'}, Bed ${targetBed?.label || 'Bed'})`,
          category: 'bed',
          quantity: days,
          unitPrice: bedTariff.priceXaf,
          total: days * bedTariff.priceXaf,
        },
        ...(extraTariff ? [{
          id: `ln-ward-${Date.now()}-2`,
          description: `${extraTariff.name} (${days} days)`,
          category: 'ward' as const,
          quantity: days,
          unitPrice: extraTariff.priceXaf,
          total: days * extraTariff.priceXaf,
        }] : []),
      ];
      const subtotal = lines.reduce((acc, ln) => acc + ln.total, 0);

      const activePolicy = offlineDb
        .getInsurancePolicies()
        .find((pol) => pol.patientId === dischargingAdmission.patientId && pol.status === 'active');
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
        patientId: dischargingAdmission.patientId,
        patientName: dischargingAdmission.patientName,
        issuedAt: new Date().toISOString(),
        dueDate: new Date(Date.now() + 7 * 86400000).toISOString().split('T')[0],
        status: totalAmount === 0 ? 'paid' : 'unpaid',
        lines,
        subtotal,
        tax: 0,
        discount,
        totalAmount,
        balanceDue: totalAmount,
        insurancePolicyId: activePolicy?.id,
      });

      billingMsg = ` · IPD Invoice ${createdInv.id.toUpperCase()} generated (${totalAmount.toLocaleString()} XAF due${
        activePolicy ? `, ${activePolicy.provider} ${coveragePct}% insurance co-pay applied` : ''
      })`;
    }

    setDischargingAdmission(null);
    if (activeRoundsAdmission?.id === dischargingAdmission.id) {
      setActiveRoundsAdmission(null);
    }
    triggerRefresh(
      `Discharged ${name}. Bed marked for bio-cleaning & sanitization.${billingMsg}`
    );
  };

  const handleSanitizeBed = async (bed: BedType) => {
    if (apiMode) {
      try {
        await src.markClean(bed.id);
        triggerRefresh(`Bed ${bed.label} sanitized and marked available for admission.`);
      } catch (err) {
        setWriteError(`Could not mark bed ${bed.label} clean: ${errorMessage(err)}`);
      }
      return;
    }
    offlineDb.markBedClean(bed.id);
    triggerRefresh(`Bed ${bed.label} sanitized and marked available for admission.`);
  };

  const activeAdmissionNotes: NursingNote[] = useMemo(() => {
    if (!activeRoundsAdmission) return [];
    if (apiMode) return apiNotes;
    return offlineDb.getNursingNotes(activeRoundsAdmission.id);
  }, [activeRoundsAdmission, refreshTick, apiMode, apiNotes]);

  React.useEffect(() => {
    if (!apiMode || !activeRoundsAdmission) { setApiNotes([]); return; }
    let live = true;
    src.loadNotes(activeRoundsAdmission.id).then(
      (n) => { if (live) setApiNotes(n); },
      (err) => { if (live) setWriteError(`Could not load nursing notes: ${errorMessage(err)}`); },
    );
    return () => { live = false; };
  }, [apiMode, activeRoundsAdmission?.id]);

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {/* Server-backed tools: each renders nothing (and sends nothing) unless its own tenant flag is ON */}
      <EmarPanel language={language} />
      <PaediatricsPanel language={language} />
      <OncologyPanel language={language} />
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 pb-5">
        <div>
          <div className="flex items-center gap-2 text-xs font-semibold text-teal-700 dark:text-teal-400">
            <span>Phase 2 Clinical Operations</span>
            <span>·</span>
            <span className="font-mono">IPD & Bedside Nursing Rounds</span>
          </div>
          <h1 className="text-2xl font-bold text-slate-900 dark:text-white tracking-tight mt-0.5">
            Inpatient Ward & Bed Management (IPD)
          </h1>
          <p className="text-xs sm:text-sm text-slate-600 dark:text-slate-400 mt-1">
            Real-time bed occupancy matrix, direct inpatient admissions, bedside nursing vitals rounds, and clinical discharge summaries.
          </p>
        </div>

        <div className="flex items-center gap-2.5 self-start sm:self-auto">
          <button
            onClick={() => openAdmitModal()}
            className="px-4 py-2.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold transition-colors flex items-center gap-2 cursor-pointer"
          >
            <Plus className="w-4 h-4" />
            <span>Admit Inpatient</span>
          </button>
        </div>
      </div>

      {apiMode && src.loadError && (
        <div role="alert" className="p-3.5 rounded-xl bg-amber-50 border border-amber-300 text-xs font-semibold text-amber-900">
          Could not load inpatient data from the server ({src.loadError}). Showing the offline copy, which may be out of date.
        </div>
      )}
      {writeError && (
        <div role="alert" className="fixed top-4 right-4 z-[100] max-w-md p-3.5 rounded-xl bg-red-50 border border-red-300 text-xs font-semibold text-red-900 shadow-lg flex items-start gap-2">
          <span className="flex-1">{writeError}</span>
          <button type="button" aria-label="Dismiss error" onClick={() => setWriteError(null)} className="cursor-pointer"><X className="w-3.5 h-3.5" /></button>
        </div>
      )}

      {bannerMessage && (
        <div className="p-3.5 rounded-xl bg-emerald-50 dark:bg-emerald-950/60 border border-emerald-200 dark:border-emerald-800 flex items-center justify-between text-xs font-semibold text-emerald-800 dark:text-emerald-200">
          <div className="flex items-center gap-2">
            <CheckCircle2 className="w-4 h-4 text-emerald-600 dark:text-emerald-400 shrink-0" />
            <span>{bannerMessage}</span>
          </div>
          <button
            onClick={() => setBannerMessage(null)}
            className="text-emerald-600 hover:text-emerald-800 cursor-pointer"
          >
            <X className="w-3.5 h-3.5" />
          </button>
        </div>
      )}

      {/* Ward Status KPIs */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs">
          <div className="flex items-center justify-between mb-2">
            <span className="text-[11px] font-bold text-slate-500 dark:text-slate-400 uppercase tracking-wider">
              Active Inpatients
            </span>
            <Users className="w-4 h-4 text-teal-600 dark:text-teal-400" />
          </div>
          <span className="text-2xl font-bold text-slate-900 dark:text-white font-mono tabular-nums">
            {activeAdmissions.length}
          </span>
          <p className="text-[11px] text-slate-500 dark:text-slate-400 mt-1">
            Across {wards.length} hospital wards
          </p>
        </div>

        <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs">
          <div className="flex items-center justify-between mb-2">
            <span className="text-[11px] font-bold text-slate-500 dark:text-slate-400 uppercase tracking-wider">
              Available Beds
            </span>
            <Bed className="w-4 h-4 text-emerald-600 dark:text-emerald-400" />
          </div>
          <span className="text-2xl font-bold text-slate-900 dark:text-white font-mono tabular-nums">
            {beds.filter((b) => b.status === 'available').length}
          </span>
          <p className="text-[11px] text-slate-500 dark:text-slate-400 mt-1">
            Ready for immediate assignment
          </p>
        </div>

        <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs">
          <div className="flex items-center justify-between mb-2">
            <span className="text-[11px] font-bold text-slate-500 dark:text-slate-400 uppercase tracking-wider">
              Critical / ICU
            </span>
            <AlertCircle className="w-4 h-4 text-rose-600 dark:text-rose-400" />
          </div>
          <span className="text-2xl font-bold text-slate-900 dark:text-white font-mono tabular-nums">
            {icuOccupiedCount}
          </span>
          <p className="text-[11px] text-slate-500 dark:text-slate-400 mt-1">
            High-acuity continuous monitoring
          </p>
        </div>

        <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs">
          <div className="flex items-center justify-between mb-2">
            <span className="text-[11px] font-bold text-slate-500 dark:text-slate-400 uppercase tracking-wider">
              Bio-Cleaning Queue
            </span>
            <Clock className="w-4 h-4 text-amber-600 dark:text-amber-400" />
          </div>
          <span className="text-2xl font-bold text-slate-900 dark:text-white font-mono tabular-nums">
            {beds.filter((b) => b.status === 'cleaning').length}
          </span>
          <p className="text-[11px] text-slate-500 dark:text-slate-400 mt-1">
            Click bed card to mark sanitized
          </p>
        </div>
      </div>

      {/* Ward Management Layout */}
      <div className="flex flex-col lg:flex-row gap-6">
        {/* Left: Ward Selection & Search */}
        <div className="w-full lg:w-72 space-y-4 shrink-0">
          <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
            <div className="relative">
              <Search className="w-3.5 h-3.5 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Filter bed, patient, diagnosis..."
                className="w-full pl-8 pr-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white focus:outline-none focus:border-teal-600"
              />
            </div>

            <div>
              <h3 className="text-[11px] font-bold text-slate-500 dark:text-slate-400 uppercase tracking-wider mb-2">
                Hospital Wards
              </h3>
              <div className="space-y-1">
                <button
                  onClick={() => setSelectedWardId('all')}
                  className={`w-full text-left px-3 py-2.5 rounded-xl text-xs font-semibold transition-colors flex items-center justify-between cursor-pointer ${
                    selectedWardId === 'all'
                      ? 'bg-teal-50 dark:bg-teal-950/60 text-teal-800 dark:text-teal-300 border border-teal-200 dark:border-teal-800/80'
                      : 'text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800/60'
                  }`}
                >
                  <span>All Wards ({beds.length} Beds)</span>
                  <Building2 className="w-3.5 h-3.5 opacity-60" />
                </button>
                {wards.map((w) => {
                  const wardBeds = beds.filter((b) => b.wardId === w.id);
                  const occ = wardBeds.filter((b) => b.status === 'occupied').length;
                  const isSelected = selectedWardId === w.id;
                  return (
                    <button
                      key={w.id}
                      onClick={() => setSelectedWardId(w.id)}
                      className={`w-full text-left px-3 py-2.5 rounded-xl text-xs font-semibold transition-colors flex items-center justify-between cursor-pointer ${
                        isSelected
                          ? 'bg-teal-50 dark:bg-teal-950/60 text-teal-800 dark:text-teal-300 border border-teal-200 dark:border-teal-800/80'
                          : 'text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800/60'
                      }`}
                    >
                      <span className="truncate pr-2">{w.name}</span>
                      <span className="text-[11px] font-mono text-slate-500 dark:text-slate-400 shrink-0 tabular-nums">
                        {occ}/{wardBeds.length}
                      </span>
                    </button>
                  );
                })}
              </div>
            </div>
          </div>

          <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-3">
            <h3 className="text-xs font-bold text-slate-900 dark:text-white">
              Quick Inpatient Admission
            </h3>
            <p className="text-xs text-slate-500 dark:text-slate-400 leading-relaxed">
              Click any available bed card on the ward map or launch the direct admission form below.
            </p>
            <button
              onClick={() => openAdmitModal()}
              className="w-full py-2.5 px-4 rounded-xl bg-slate-900 hover:bg-slate-800 text-white dark:bg-slate-100 dark:hover:bg-white dark:text-slate-900 text-xs font-bold transition-colors cursor-pointer"
            >
              Launch Admission Form
            </button>
          </div>
        </div>

        {/* Right: Ward Map & Bed Grid */}
        <div className="flex-1 space-y-6">
          {filteredWards.map((ward) => {
            const wardBeds = beds
              .filter((b) => b.wardId === ward.id)
              .filter((b) => {
                if (!searchQuery.trim()) return true;
                const q = searchQuery.toLowerCase();
                const adm = admissions.find((a) => a.id === b.currentAdmissionId);
                return (
                  b.label.toLowerCase().includes(q) ||
                  (adm && adm.patientName.toLowerCase().includes(q)) ||
                  (adm && adm.provisionalDiagnosis.toLowerCase().includes(q))
                );
              });

            const freeCount = beds.filter(
              (b) => b.wardId === ward.id && b.status === 'available'
            ).length;

            return (
              <div
                key={ward.id}
                className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs"
              >
                <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex flex-wrap items-center justify-between gap-3 bg-slate-50/60 dark:bg-slate-800/40">
                  <div className="flex items-center gap-3">
                    <div className="w-8 h-8 rounded-xl bg-teal-700 flex items-center justify-center text-white shrink-0">
                      <Building2 className="w-4 h-4" />
                    </div>
                    <div>
                      <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                        {ward.name}
                      </h3>
                      <span className="text-[11px] text-slate-500 dark:text-slate-400 font-medium uppercase tracking-wider">
                        {ward.category} Ward · {ward.capacity} Configured Beds
                      </span>
                    </div>
                  </div>
                  <div className="flex items-center gap-3 text-xs font-semibold text-emerald-700 dark:text-emerald-400">
                    <div className="w-2 h-2 rounded-full bg-emerald-500" />
                    <span className="font-mono tabular-nums">{freeCount} Free</span>
                  </div>
                </div>

                <div className="p-5 grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-4">
                  {wardBeds.map((bed) => {
                    const admission = admissions.find(
                      (a) => a.id === bed.currentAdmissionId
                    );
                    const notesCount = admission && !apiMode
                      ? offlineDb.getNursingNotes(admission.id).length
                      : 0;

                    return (
                      <div
                        key={bed.id}
                        onClick={() => {
                          if (bed.status === 'occupied' && admission) {
                            setActiveRoundsAdmission(admission);
                          } else if (bed.status === 'available') {
                            openAdmitModal(ward.id, bed.id);
                          } else if (bed.status === 'cleaning') {
                            handleSanitizeBed(bed);
                          }
                        }}
                        className={`p-4 rounded-xl border transition-colors cursor-pointer flex flex-col justify-between ${
                          bed.status === 'occupied'
                            ? 'bg-teal-50/40 dark:bg-teal-950/25 border-teal-200 dark:border-teal-800/80 hover:border-teal-500'
                            : bed.status === 'available'
                            ? 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-800 hover:border-teal-600'
                            : 'bg-amber-50/40 dark:bg-amber-950/20 border-amber-200 dark:border-amber-800/80 hover:border-amber-500'
                        }`}
                      >
                        <div>
                          <div className="flex items-center justify-between mb-2.5">
                            <span
                              className={`text-xs font-mono font-bold ${
                                bed.status === 'occupied'
                                  ? 'text-teal-700 dark:text-teal-300'
                                  : bed.status === 'cleaning'
                                  ? 'text-amber-700 dark:text-amber-300'
                                  : 'text-slate-500 dark:text-slate-400'
                              }`}
                            >
                              {bed.label}
                            </span>
                            <span
                              className={`text-[10px] font-semibold uppercase tracking-wider ${
                                bed.status === 'occupied'
                                  ? 'text-teal-700 dark:text-teal-400'
                                  : bed.status === 'cleaning'
                                  ? 'text-amber-700 dark:text-amber-400'
                                  : 'text-emerald-600 dark:text-emerald-400'
                              }`}
                            >
                              {bed.status}
                            </span>
                          </div>

                          {bed.status === 'occupied' && admission ? (
                            <div className="space-y-2">
                              <div
                                className="text-sm font-bold text-slate-900 dark:text-white truncate"
                                title={admission.patientName}
                              >
                                {admission.patientName}
                              </div>
                              <div className="text-xs text-slate-600 dark:text-slate-300 line-clamp-2 leading-snug">
                                {admission.provisionalDiagnosis}
                              </div>
                              <div className="text-[11px] text-slate-500 dark:text-slate-400 flex items-center justify-between pt-1">
                                <span>{admission.admittedBy}</span>
                                <span className="font-mono">
                                  {notesCount} round{notesCount === 1 ? '' : 's'}
                                </span>
                              </div>
                            </div>
                          ) : bed.status === 'available' ? (
                            <div className="py-5 text-center space-y-1">
                              <div className="text-xs font-bold text-teal-700 dark:text-teal-400">
                                + Assign Patient to Bed
                              </div>
                              <div className="text-[11px] text-slate-400">
                                Click to admit inpatient
                              </div>
                            </div>
                          ) : (
                            <div className="py-5 text-center space-y-1">
                              <div className="text-xs font-bold text-amber-700 dark:text-amber-300">
                                Bio-Cleaning Required
                              </div>
                              <div className="text-[11px] text-amber-600 dark:text-amber-400 underline">
                                Click to mark sanitized & ready
                              </div>
                            </div>
                          )}
                        </div>

                        {bed.status === 'occupied' && admission && (
                          <div
                            className="pt-3 mt-3 border-t border-teal-200/60 dark:border-teal-800/60 flex items-center justify-between gap-1"
                            onClick={(e) => e.stopPropagation()}
                          >
                            <button
                              onClick={() => setActiveRoundsAdmission(admission)}
                              className="px-2.5 py-1.5 rounded-lg bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 hover:border-teal-600 text-[11px] font-semibold text-slate-700 dark:text-slate-200 flex items-center gap-1 cursor-pointer"
                              title="Bedside Nursing Rounds & Vitals"
                            >
                              <ClipboardList className="w-3.5 h-3.5 text-teal-600 dark:text-teal-400" />
                              <span>Rounds</span>
                            </button>

                            {onSelectPatientForConsult && (
                              <button
                                onClick={() =>
                                  onSelectPatientForConsult(admission.patientId)
                                }
                                className="px-2.5 py-1.5 rounded-lg bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 hover:border-teal-600 text-[11px] font-semibold text-slate-700 dark:text-slate-200 flex items-center gap-1 cursor-pointer"
                                title="Open Patient in Doctor SOAP Consult"
                              >
                                <Stethoscope className="w-3.5 h-3.5 text-teal-600 dark:text-teal-400" />
                                <span>Consult</span>
                              </button>
                            )}

                            <button
                              onClick={() => setDischargingAdmission(admission)}
                              className="px-2.5 py-1.5 rounded-lg bg-white dark:bg-slate-800 border border-rose-200 dark:border-rose-800/80 hover:bg-rose-50 dark:hover:bg-rose-950/40 text-[11px] font-semibold text-rose-700 dark:text-rose-300 flex items-center gap-1 cursor-pointer"
                              title="Discharge Inpatient"
                            >
                              <LogOut className="w-3.5 h-3.5" />
                              <span>Discharge</span>
                            </button>
                          </div>
                        )}
                      </div>
                    );
                  })}
                </div>
              </div>
            );
          })}

          {/* Recent Discharges Log */}
          {dischargedAdmissions.length > 0 && (
            <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-xs space-y-4">
              <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                Recent Inpatient Discharges ({dischargedAdmissions.length})
              </h3>
              <div className="divide-y divide-slate-200/70 dark:divide-slate-800">
                {dischargedAdmissions.map((adm) => (
                  <div
                    key={adm.id}
                    className="py-3 flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-xs"
                  >
                    <div>
                      <span className="font-bold text-slate-900 dark:text-white">
                        {adm.patientName}
                      </span>
                      <span className="text-slate-400 mx-2">·</span>
                      <span className="text-slate-600 dark:text-slate-300">
                        {adm.provisionalDiagnosis}
                      </span>
                      {adm.summary && (
                        <p className="text-[11px] text-slate-500 dark:text-slate-400 mt-0.5">
                          Summary: {adm.summary}
                        </p>
                      )}
                    </div>
                    <span className="text-[11px] font-mono text-slate-400 shrink-0">
                      Discharged{' '}
                      {adm.dischargeDate
                        ? new Date(adm.dischargeDate).toLocaleDateString()
                        : 'Today'}
                    </span>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      </div>

      {/* MODAL 1: ADMIT INPATIENT */}
      {isAdmitModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 backdrop-blur-xs p-4 overflow-y-auto">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-lg w-full border border-slate-200 dark:border-slate-800 shadow-xl overflow-hidden">
            <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between bg-slate-50 dark:bg-slate-800/50">
              <div className="flex items-center gap-2">
                <Bed className="w-5 h-5 text-teal-600 dark:text-teal-400" />
                <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                  Admit Patient to Inpatient Ward
                </h3>
              </div>
              <button
                onClick={closeAdmit}
                className="text-slate-400 hover:text-slate-600 cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <form noValidate onSubmit={handleConfirmAdmission} className="p-6 space-y-4">
              <div>
                <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                  Select Patient *
                </label>
                <select
                  aria-label="Select Patient"
                  {...admitFe.fieldProps('admitPatientId')}
                  value={admitPatientId}
                  onChange={(e) => { setAdmitPatientId(e.target.value); admitFe.clearField('admitPatientId'); }}
                  className="w-full px-3 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white focus:outline-none"
                  required
                >
                  {patients.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.fullName} ({p.clinicNumber} · {p.age}y {p.gender})
                    </option>
                  ))}
                </select>
                <admitFe.ErrorFor name="admitPatientId" />
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <div>
                  <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                    Target Hospital Ward *
                  </label>
                  <select
                    value={admitWardId}
                    onChange={(e) => {
                      const nextWardId = e.target.value;
                      setAdmitWardId(nextWardId);
                      const avail = beds.filter(
                        (b) => b.wardId === nextWardId && b.status === 'available'
                      );
                      setAdmitBedId(avail[0]?.id || '');
                    }}
                    className="w-full px-3 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white focus:outline-none"
                  >
                    {wards.map((w) => (
                      <option key={w.id} value={w.id}>
                        {w.name}
                      </option>
                    ))}
                  </select>
                </div>

                <div>
                  <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                    Assign Available Bed *
                  </label>
                  <select
                    aria-label="Assign Available Bed"
                    {...admitFe.fieldProps('admitBedId')}
                    value={admitBedId}
                    onChange={(e) => { setAdmitBedId(e.target.value); admitFe.clearField('admitBedId'); }}
                    className="w-full px-3 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs font-mono text-slate-900 dark:text-white focus:outline-none"
                    required
                  >
                    {availableBedsForSelectedWard.length === 0 ? (
                      <option value="">No available beds in this ward</option>
                    ) : (
                      availableBedsForSelectedWard.map((b) => (
                        <option key={b.id} value={b.id}>
                          {b.label} (Available)
                        </option>
                      ))
                    )}
                  </select>
                <admitFe.ErrorFor name="admitBedId" />
                </div>
              </div>

              <div>
                <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                  Provisional Admission Diagnosis (ICD-10) *
                </label>
                <select
                  onChange={(e) => {
                    if (e.target.value) setAdmitDiagnosis(e.target.value);
                  }}
                  value=""
                  className="w-full mb-2 px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-600 dark:text-slate-300 focus:outline-none"
                >
                  <option value="">-- Quick Select MINSANTE IPD Diagnosis --</option>
                  {COMMON_IPD_DIAGNOSES.map((d) => (
                    <option key={d} value={d}>
                      {d}
                    </option>
                  ))}
                </select>
                <input
                  type="text"
                  aria-label="Provisional Admission Diagnosis"
                  {...admitFe.fieldProps('admitDiagnosis')}
                  value={admitDiagnosis}
                  onChange={(e) => { setAdmitDiagnosis(e.target.value); admitFe.clearField('admitDiagnosis'); }}
                  placeholder="Enter provisional diagnosis..."
                  className="w-full px-3 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white focus:outline-none"
                  required
                />
                <admitFe.ErrorFor name="admitDiagnosis" />
              </div>

              <div>
                <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                  Admitting Clinician
                </label>
                <input
                  type="text"
                  value={admitClinician}
                  onChange={(e) => setAdmitClinician(e.target.value)}
                  className="w-full px-3 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white focus:outline-none"
                />
              </div>

              <div className="flex justify-end gap-2 pt-3 border-t border-slate-200 dark:border-slate-800">
                <button
                  type="button"
                  onClick={closeAdmit}
                  className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-semibold text-slate-600 dark:text-slate-300 cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={busy}
                  aria-busy={busy}
                  className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 disabled:opacity-50 text-white text-xs font-bold cursor-pointer"
                >
                  {busy ? savingLabel(language) : 'Confirm Bed Assignment'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* MODAL 2: BEDSIDE NURSING ROUNDS & VITALS CONSOLE */}
      {activeRoundsAdmission && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 backdrop-blur-xs p-4 overflow-y-auto">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-3xl w-full border border-slate-200 dark:border-slate-800 shadow-xl overflow-hidden my-8">
            <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between bg-slate-50 dark:bg-slate-800/50">
              <div>
                <div className="text-[11px] font-mono font-bold text-teal-700 dark:text-teal-400 uppercase">
                  Electronic Nursing Rounds · Bed{' '}
                  {beds.find((b) => b.id === activeRoundsAdmission.bedId)?.label}
                </div>
                <h3 className="text-base font-bold text-slate-900 dark:text-white">
                  {activeRoundsAdmission.patientName}
                </h3>
              </div>
              <div className="flex items-center gap-2">
                {onSelectPatientForConsult && (
                  <button
                    onClick={() => {
                      const patId = activeRoundsAdmission.patientId;
                      if (!closeRounds()) return;
                      onSelectPatientForConsult(patId);
                    }}
                    className="px-3 py-1.5 rounded-xl border border-teal-600 text-teal-700 dark:text-teal-300 text-xs font-bold hover:bg-teal-50 dark:hover:bg-teal-950/40 flex items-center gap-1.5 cursor-pointer"
                  >
                    <Stethoscope className="w-3.5 h-3.5" />
                    <span>Open SOAP Consult</span>
                  </button>
                )}
                <button
                  onClick={closeRounds}
                  className="text-slate-400 hover:text-slate-600 cursor-pointer p-1"
                >
                  <X className="w-5 h-5" />
                </button>
              </div>
            </div>

            <div className="p-6 grid grid-cols-1 lg:grid-cols-2 gap-6 max-h-[80vh] overflow-y-auto">
              {/* Left: Log New Bedside Round */}
              <form noValidate onSubmit={handleSaveNursingRound} className="space-y-4">
                <div className="p-3.5 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-800 space-y-1 text-xs">
                  <div className="font-bold text-slate-900 dark:text-white">
                    Admission Diagnosis:
                  </div>
                  <div className="text-slate-600 dark:text-slate-300">
                    {activeRoundsAdmission.provisionalDiagnosis}
                  </div>
                  <div className="text-[11px] text-slate-400 pt-1">
                    Admitted by {activeRoundsAdmission.admittedBy} on{' '}
                    {new Date(activeRoundsAdmission.admittedAt).toLocaleString()}
                  </div>
                </div>

                <h4 className="text-xs font-bold text-slate-900 dark:text-white uppercase tracking-wider">
                  Record New Bedside Vitals & Nursing Round
                </h4>

                <div className="grid grid-cols-3 sm:grid-cols-5 gap-2">
                  <div>
                    <label className="block text-[10px] font-bold text-slate-500 uppercase">
                      Sys BP ({VITAL_PLAUSIBILITY.systolicBp.unit})
                    </label>
                    <input
                      {...vitalInputAttrs('systolicBp')}
                      aria-label={`systolicBp (${VITAL_PLAUSIBILITY.systolicBp.unit})`}
                      {...roundFe.fieldProps('systolicBp')}
                      value={roundSystolic}
                      onChange={(e) => { setRoundSystolic(e.target.value); roundFe.clearField('systolicBp'); }}
                      className="w-full mt-1 px-2.5 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs font-mono text-slate-900 dark:text-white"
                    />
                    {roundFe.errors.systolicBp ? <roundFe.ErrorFor name="systolicBp" /> : vitalProblem('systolicBp', roundSystolic, language) && <p className="mt-1 text-xs text-amber-800">{vitalProblem('systolicBp', roundSystolic, language)}</p>}
                  </div>
                  <div>
                    <label className="block text-[10px] font-bold text-slate-500 uppercase">
                      Dia BP ({VITAL_PLAUSIBILITY.diastolicBp.unit})
                    </label>
                    <input
                      {...vitalInputAttrs('diastolicBp')}
                      aria-label={`diastolicBp (${VITAL_PLAUSIBILITY.diastolicBp.unit})`}
                      {...roundFe.fieldProps('diastolicBp')}
                      value={roundDiastolic}
                      onChange={(e) => { setRoundDiastolic(e.target.value); roundFe.clearField('diastolicBp'); }}
                      className="w-full mt-1 px-2.5 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs font-mono text-slate-900 dark:text-white"
                    />
                    {roundFe.errors.diastolicBp ? <roundFe.ErrorFor name="diastolicBp" /> : vitalProblem('diastolicBp', roundDiastolic, language) && <p className="mt-1 text-xs text-amber-800">{vitalProblem('diastolicBp', roundDiastolic, language)}</p>}
                  </div>
                  <div>
                    <label className="block text-[10px] font-bold text-slate-500 uppercase">
                      HR (bpm) ({VITAL_PLAUSIBILITY.heartRate.unit})
                    </label>
                    <input
                      {...vitalInputAttrs('heartRate')}
                      aria-label={`heartRate (${VITAL_PLAUSIBILITY.heartRate.unit})`}
                      {...roundFe.fieldProps('heartRate')}
                      value={roundHr}
                      onChange={(e) => { setRoundHr(e.target.value); roundFe.clearField('heartRate'); }}
                      className="w-full mt-1 px-2.5 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs font-mono text-slate-900 dark:text-white"
                    />
                    {roundFe.errors.heartRate ? <roundFe.ErrorFor name="heartRate" /> : vitalProblem('heartRate', roundHr, language) && <p className="mt-1 text-xs text-amber-800">{vitalProblem('heartRate', roundHr, language)}</p>}
                  </div>
                  <div>
                    <label className="block text-[10px] font-bold text-slate-500 uppercase">
                      Temp °C ({VITAL_PLAUSIBILITY.temperatureC.unit})
                    </label>
                    <input
                      {...vitalInputAttrs('temperatureC')}
                      aria-label={`temperatureC (${VITAL_PLAUSIBILITY.temperatureC.unit})`}
                      {...roundFe.fieldProps('temperatureC')}
                      value={roundTemp}
                      onChange={(e) => { setRoundTemp(e.target.value); roundFe.clearField('temperatureC'); }}
                      className="w-full mt-1 px-2.5 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs font-mono text-slate-900 dark:text-white"
                    />
                    {roundFe.errors.temperatureC ? <roundFe.ErrorFor name="temperatureC" /> : vitalProblem('temperatureC', roundTemp, language) && <p className="mt-1 text-xs text-amber-800">{vitalProblem('temperatureC', roundTemp, language)}</p>}
                  </div>
                  <div>
                    <label className="block text-[10px] font-bold text-slate-500 uppercase">
                      SpO2 % ({VITAL_PLAUSIBILITY.spO2Percent.unit})
                    </label>
                    <input
                      {...vitalInputAttrs('spO2Percent')}
                      aria-label={`spO2Percent (${VITAL_PLAUSIBILITY.spO2Percent.unit})`}
                      {...roundFe.fieldProps('spO2Percent')}
                      value={roundSpo2}
                      onChange={(e) => { setRoundSpo2(e.target.value); roundFe.clearField('spO2Percent'); }}
                      className="w-full mt-1 px-2.5 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs font-mono text-slate-900 dark:text-white"
                    />
                    {roundFe.errors.spO2Percent ? <roundFe.ErrorFor name="spO2Percent" /> : vitalProblem('spO2Percent', roundSpo2, language) && <p className="mt-1 text-xs text-amber-800">{vitalProblem('spO2Percent', roundSpo2, language)}</p>}
                  </div>
                </div>

                <div>
                  <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                    Clinical Observation / Bedside Status *
                  </label>
                  <textarea
                    rows={3}
                    {...roundFe.fieldProps('roundObservation')}
                    value={roundObservation}
                    onChange={(e) => { setRoundObservation(e.target.value); roundFe.clearField('roundObservation'); }}
                    placeholder="Document consciousness, pain level, urine output, respiratory effort..."
                    className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white focus:outline-none"
                    required
                  />
                  <roundFe.ErrorFor name="roundObservation" />
                </div>

                <div>
                  <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                    Medications Administered & Nursing Interventions
                  </label>
                  <input
                    type="text"
                    value={roundInterventions}
                    onChange={(e) => setRoundInterventions(e.target.value)}
                    placeholder="e.g., IV Artesunate 2.4mg/kg H24 administered, IV line flushed..."
                    className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white focus:outline-none"
                  />
                </div>

                <button
                  type="submit"
                  disabled={busy}
                  aria-busy={busy}
                  className="w-full py-2.5 px-4 rounded-xl bg-teal-700 hover:bg-teal-800 disabled:opacity-60 text-white text-xs font-bold transition-colors cursor-pointer"
                >
                  {busy ? savingLabel(language) : 'Save Bedside Nursing Round'}
                </button>
              </form>

              {/* Right: Chronological Nursing Notes History */}
              <div className="space-y-3">
                <h4 className="text-xs font-bold text-slate-900 dark:text-white uppercase tracking-wider">
                  Chronological Nursing Rounds ({activeAdmissionNotes.length})
                </h4>

                <div className="space-y-3 max-h-96 overflow-y-auto pr-1">
                  {activeAdmissionNotes.length === 0 ? (
                    <div className="p-6 text-center rounded-xl border border-slate-200 dark:border-slate-800 text-xs text-slate-400">
                      No bedside nursing rounds logged yet for this admission.
                    </div>
                  ) : (
                    activeAdmissionNotes.map((note) => (
                      <div
                        key={note.id}
                        className="p-3.5 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50/50 dark:bg-slate-800/40 space-y-2 text-xs"
                      >
                        <div className="flex items-center justify-between text-[11px]">
                          <span className="font-bold text-teal-700 dark:text-teal-400">
                            {note.nurseName}
                          </span>
                          <span className="font-mono text-slate-400">
                            {new Date(note.timestamp).toLocaleString([], {
                              month: 'short',
                              day: 'numeric',
                              hour: '2-digit',
                              minute: '2-digit',
                            })}
                          </span>
                        </div>

                        {note.vitals && (
                          <div className="flex flex-wrap gap-2 py-1.5 px-2.5 rounded-lg bg-white dark:bg-slate-900 border border-slate-200/80 dark:border-slate-800 font-mono text-[11px] text-slate-700 dark:text-slate-300">
                            {note.vitals.systolicBp && (
                              <span>
                                BP: <strong>{note.vitals.systolicBp}/{note.vitals.diastolicBp}</strong>
                              </span>
                            )}
                            {note.vitals.heartRate && (
                              <span>
                                · HR: <strong>{note.vitals.heartRate}</strong> bpm
                              </span>
                            )}
                            {note.vitals.temperatureC && (
                              <span>
                                · Temp: <strong>{note.vitals.temperatureC}°C</strong>
                              </span>
                            )}
                            {note.vitals.spO2Percent && (
                              <span>
                                · SpO2: <strong>{note.vitals.spO2Percent}%</strong>
                              </span>
                            )}
                          </div>
                        )}

                        <p className="text-slate-800 dark:text-slate-200 leading-relaxed">
                          {note.observation}
                        </p>
                        {note.interventions && (
                          <p className="text-[11px] text-slate-500 dark:text-slate-400">
                            <strong className="text-slate-700 dark:text-slate-300">
                              Interventions:
                            </strong>{' '}
                            {note.interventions}
                          </p>
                        )}
                      </div>
                    ))
                  )}
                </div>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* MODAL 3: DISCHARGE SUMMARY */}
      {dischargingAdmission && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 backdrop-blur-xs p-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-md w-full border border-slate-200 dark:border-slate-800 shadow-xl overflow-hidden">
            <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between bg-slate-50 dark:bg-slate-800/50">
              <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                Inpatient Clinical Discharge Summary
              </h3>
              <button
                onClick={closeDischarge}
                className="text-slate-400 hover:text-slate-600 cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <form noValidate onSubmit={handleConfirmDischarge} className="p-6 space-y-4">
              <div className="text-xs text-slate-600 dark:text-slate-300">
                Discharging{' '}
                <strong className="text-slate-900 dark:text-white">
                  {dischargingAdmission.patientName}
                </strong>{' '}
                from bed{' '}
                <strong className="font-mono text-teal-700 dark:text-teal-400">
                  {beds.find((b) => b.id === dischargingAdmission.bedId)?.label}
                </strong>
                .
              </div>

              <div>
                <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                  Final Discharge Instructions & Clinical Summary *
                </label>
                <textarea
                  rows={4}
                  aria-label="Final Discharge Instructions & Clinical Summary"
                  {...dischargeFe.fieldProps('dischargeSummary')}
                  value={dischargeSummary}
                  onChange={(e) => { setDischargeSummary(e.target.value); dischargeFe.clearField('dischargeSummary'); }}
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white focus:outline-none"
                  required
                />
                <dischargeFe.ErrorFor name="dischargeSummary" />
              </div>

              {/* IPD Billing Reconciliation Checkbox */}
              <div className="p-3.5 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-700 space-y-2">
                <label className="flex items-center gap-2 text-xs font-bold text-teal-800 dark:text-teal-300 cursor-pointer">
                  <input
                    type="checkbox"
                    checked={autoBillDischarge && !apiMode}
                    disabled={apiMode}
                    onChange={(e) => setAutoBillDischarge(e.target.checked)}
                    className="rounded border-slate-300 text-teal-600 focus:ring-teal-500"
                  />
                  <Wallet className="w-3.5 h-3.5 text-teal-600 dark:text-teal-400" />
                  <span>Auto-Generate Itemized Inpatient Stay Invoice</span>
                </label>
                {apiMode && (
                  <p className="text-[11px] text-amber-700 dark:text-amber-400">
                    Not available in API mode: no invoice is generated on discharge (prices are owned by the server). Create the invoice in the Revenue hub.
                  </p>
                )}
                {autoBillDischarge && !apiMode && (
                  <div className="grid grid-cols-2 gap-3 pt-1 text-xs">
                    <div>
                      <span className="block text-[11px] text-slate-500 font-medium">Billed Bed Days:</span>
                      <input
                        type="number"
                        min="1"
                        max="90"
                        value={dischargeBedDays}
                        onChange={(e) => setDischargeBedDays(Math.max(1, parseInt(e.target.value, 10) || 1))}
                        className="w-full px-2.5 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono text-xs"
                      />
                    </div>
                    <div className="col-span-2 space-y-1.5">
                      {bedTariffs.length === 0 ? (
                        <UnpricedNotice item="the ward bed-day" category="inpatient_bed" />
                      ) : (
                        <label className="block text-[11px] text-slate-500 font-medium">Bed-day tariff
                          <select aria-label="Bed-day tariff" value={dischargeBedTariffId} onChange={(e) => setDischargeBedTariffId(e.target.value)}
                            className="w-full px-2.5 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-xs">
                            <option value="">--</option>
                            {bedTariffs.map((b) => <option key={b.id} value={b.id}>{b.name} ({formatXaf(b.priceXaf)})</option>)}
                          </select>
                        </label>
                      )}
                      <label className="block text-[11px] text-slate-500 font-medium">Extra daily tariff (optional, e.g. nursing)
                        <select aria-label="Extra daily tariff" value={dischargeExtraTariffId} onChange={(e) => setDischargeExtraTariffId(e.target.value)}
                          className="w-full px-2.5 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-xs">
                          <option value="">--</option>
                          {priceBook.entries.map((b) => <option key={b.id} value={b.id}>{b.name} ({formatXaf(b.priceXaf)})</option>)}
                        </select>
                      </label>
                      <div className="text-right">
                        <span className="text-[10px] text-slate-400 uppercase font-semibold">Estimated Gross: </span>
                        <span className="font-mono font-bold text-slate-900 dark:text-white">
                          {(() => {
                            const bed = priceBook.entries.find((e) => e.id === dischargeBedTariffId);
                            if (!bed) return 'UNPRICED';
                            const extra = priceBook.entries.find((e) => e.id === dischargeExtraTariffId);
                            return formatXaf(dischargeBedDays * (bed.priceXaf + (extra?.priceXaf ?? 0)));
                          })()}
                        </span>
                      </div>
                    </div>
                  </div>
                )}
              </div>

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={closeDischarge}
                  className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-semibold text-slate-600 dark:text-slate-300 cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={busy}
                  aria-busy={busy}
                  className="px-4 py-2 rounded-xl bg-rose-600 hover:bg-rose-700 disabled:opacity-60 text-white text-xs font-bold cursor-pointer"
                >
                  {busy ? savingLabel(language) : 'Confirm Discharge'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};
