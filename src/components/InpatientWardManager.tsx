/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Wards and admissions: bed board, admissions, nursing rounds and discharges.
 */

import React, { useState, useMemo } from 'react';
import { usePriceBook } from '../pricing/usePriceBook.ts';
import { entriesIn, formatXaf } from '../pricing/priceBook.ts';
import { UnpricedNotice } from '../pricing/UnpricedNotice.tsx';
import { Plus, X } from 'lucide-react';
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
import { useUnsavedChanges, useFieldErrors, requiredMsg, savingLabel, vitalProblem, vitalInputAttrs, VITAL_PLAUSIBILITY, type VitalKey } from '../hooks';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls } from './ui/index.tsx';
import { Page, Panel, Segmented, StatGrid, StatTile, Toolbar } from './ui/page.tsx';
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list.tsx';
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

/** Dialog shell for this screen: solid white, one title, scrolls with the overlay. */
const Dialog: React.FC<{ title: string; subtitle?: string; onClose: () => void; closeLabel: string; wide?: boolean; children: React.ReactNode }> = ({
  title, subtitle, onClose, closeLabel, wide, children,
}) => (
  <div className="fixed inset-0 z-50 flex items-start sm:items-center justify-center bg-slate-900/50 p-4 overflow-y-auto">
    <div role="dialog" aria-modal="true" aria-label={title} className={`bg-white rounded-2xl w-full ${wide ? 'max-w-3xl' : 'max-w-lg'} border border-slate-200 shadow-lg my-auto`}>
      <div className="flex items-start justify-between gap-3 p-5 pb-4">
        <div className="min-w-0">
          <h2 className="text-base font-semibold text-slate-900 break-words">{title}</h2>
          {subtitle && <p className="text-sm text-slate-600 mt-0.5 break-words">{subtitle}</p>}
        </div>
        <button type="button" onClick={onClose} aria-label={closeLabel} className="shrink-0 w-10 h-10 -mt-2 -mr-2 inline-flex items-center justify-center rounded-lg text-slate-500 hover:bg-slate-100 cursor-pointer">
          <X className="w-5 h-5" aria-hidden="true" />
        </button>
      </div>
      <div className="px-5 pb-5">{children}</div>
    </div>
  </div>
);

export const InpatientWardManager: React.FC<InpatientWardManagerProps> = ({
  onSelectPatientForConsult,
  onDataMutated,
  language,
}) => {
  const { currentUser } = useAuth();
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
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
        triggerRefresh(tr(`Admitted ${pat.fullName} to bed ${targetBed?.label || admitBedId}.`, `${pat.fullName} admis au lit ${targetBed?.label || admitBedId}.`));
      } catch (err) {
        setWriteError(`${tr('Admission failed', "Échec de l'admission")}: ${errorMessage(err)}`);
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
    triggerRefresh(tr(`Admitted ${pat.fullName} to bed ${targetBed?.label || admitBedId}.`, `${pat.fullName} admis au lit ${targetBed?.label || admitBedId}.`));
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
        if (!Number.isFinite(n)) { setWriteError(tr('Nursing round not saved: every vital sign must be a number.', 'Tour non enregistré : chaque constante doit être un nombre.')); return; }
        vitals[k] = n;
      }
      setBusy(true);
      try {
        await src.addNote(activeRoundsAdmission.id, { nurseName: currentUser?.fullName ?? '', vitals, observation: roundObservation.trim(), interventions: roundInterventions.trim() });
        setRoundObservation('');
        setRoundInterventions('');
        setApiNotes(await src.loadNotes(activeRoundsAdmission.id));
        triggerRefresh(tr(`Nursing round saved for ${activeRoundsAdmission.patientName}.`, `Tour infirmier enregistré pour ${activeRoundsAdmission.patientName}.`));
      } catch (err) {
        setWriteError(`${tr('Nursing round not saved', 'Tour non enregistré')}: ${errorMessage(err)}`);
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
    triggerRefresh(tr(`Nursing round saved for ${activeRoundsAdmission.patientName}.`, `Tour infirmier enregistré pour ${activeRoundsAdmission.patientName}.`));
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
        triggerRefresh(tr(`Discharged ${name}. The bed is now marked for cleaning. No invoice was generated: create it in Billing.`, `Sortie de ${name} enregistrée. Le lit est à nettoyer. Aucune facture n'a été créée : créez-la dans Facturation.`));
      } catch (err) {
        setWriteError(`${tr('Discharge failed', 'Échec de la sortie')}: ${errorMessage(err)}`);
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
        triggerRefresh(tr('Discharged without an invoice: no bed price was chosen. Set the bed price per day in Prices, then bill from Billing.', 'Sortie sans facture : aucun prix de lit choisi. Définissez le prix du lit par jour dans Prix, puis facturez depuis Facturation.'));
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

      billingMsg = tr(
        ` Invoice ${createdInv.id.toUpperCase()} created (${totalAmount.toLocaleString()} XAF due${activePolicy ? `, ${activePolicy.provider} covers ${coveragePct}%` : ''}).`,
        ` Facture ${createdInv.id.toUpperCase()} créée (${totalAmount.toLocaleString()} XAF à payer${activePolicy ? `, ${activePolicy.provider} couvre ${coveragePct} %` : ''}).`,
      );
    }

    setDischargingAdmission(null);
    if (activeRoundsAdmission?.id === dischargingAdmission.id) {
      setActiveRoundsAdmission(null);
    }
    triggerRefresh(`${tr(`Discharged ${name}. The bed is now marked for cleaning.`, `Sortie de ${name} enregistrée. Le lit est à nettoyer.`)}${billingMsg}`);
  };

  const handleSanitizeBed = async (bed: BedType) => {
    if (apiMode) {
      try {
        await src.markClean(bed.id);
        triggerRefresh(tr(`Bed ${bed.label} is clean and available.`, `Le lit ${bed.label} est propre et disponible.`));
      } catch (err) {
        setWriteError(`${tr(`Could not mark bed ${bed.label} clean`, `Impossible de marquer le lit ${bed.label} comme propre`)}: ${errorMessage(err)}`);
      }
      return;
    }
    offlineDb.markBedClean(bed.id);
    triggerRefresh(tr(`Bed ${bed.label} is clean and available.`, `Le lit ${bed.label} est propre et disponible.`));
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
      (err) => { if (live) setWriteError(`${tr('Could not load nursing notes', 'Impossible de charger les notes infirmières')}: ${errorMessage(err)}`); },
    );
    return () => { live = false; };
  }, [apiMode, activeRoundsAdmission?.id]);

  // ---- view helpers (presentation only) ----
  const debouncedSearch = useDebouncedValue(searchQuery);
  const searchQ = debouncedSearch.trim().toLowerCase();
  const occupiedBedCount = beds.filter((b) => b.status === 'occupied').length;
  const freeBedCount = beds.filter((b) => b.status === 'available').length;
  const cleaningBedCount = beds.filter((b) => b.status === 'cleaning').length;
  const todayKey = new Date().toDateString();
  const admittedTodayCount = admissions.filter((a) => a.admittedAt && new Date(a.admittedAt).toDateString() === todayKey).length;
  const dischargePg = usePagination(dischargedAdmissions, { pageSize: 20 });
  const notesPg = usePagination(activeAdmissionNotes, { pageSize: 10, resetKey: activeRoundsAdmission?.id });

  const boards = filteredWards.map((ward) => {
    const allWardBeds = beds.filter((b) => b.wardId === ward.id);
    const wardBeds = allWardBeds.filter((b) => {
      if (!searchQ) return true;
      const adm = admissions.find((a) => a.id === b.currentAdmissionId);
      return (
        b.label.toLowerCase().includes(searchQ) ||
        (adm && adm.patientName.toLowerCase().includes(searchQ)) ||
        (adm && adm.provisionalDiagnosis.toLowerCase().includes(searchQ))
      );
    });
    return {
      ward,
      wardBeds,
      total: allWardBeds.length,
      occupied: allWardBeds.filter((b) => b.status === 'occupied').length,
      free: allWardBeds.filter((b) => b.status === 'available').length,
    };
  });
  const visibleBoards = searchQ ? boards.filter((b) => b.wardBeds.length > 0) : boards;

  const vitalFields: Array<{ key: VitalKey; label: string; value: string; set: (v: string) => void }> = [
    { key: 'systolicBp', label: tr('Systolic', 'Systolique'), value: roundSystolic, set: setRoundSystolic },
    { key: 'diastolicBp', label: tr('Diastolic', 'Diastolique'), value: roundDiastolic, set: setRoundDiastolic },
    { key: 'heartRate', label: tr('Heart rate', 'Pouls'), value: roundHr, set: setRoundHr },
    { key: 'temperatureC', label: tr('Temperature', 'Température'), value: roundTemp, set: setRoundTemp },
    { key: 'spO2Percent', label: 'SpO2', value: roundSpo2, set: setRoundSpo2 },
  ];

  const fieldCls = `${controlCls} min-h-10`;

  return (
    <Page>
      <PageHeader
        title={tr('Wards and admissions', 'Services et admissions')}
        subtitle={tr('Beds, admissions, nursing rounds and discharges.', 'Lits, admissions, tours infirmiers et sorties.')}
        actions={
          <Button onClick={() => openAdmitModal()}>
            <Plus className="w-4 h-4" aria-hidden="true" />
            {tr('Admit patient', 'Admettre un patient')}
          </Button>
        }
      />

      {apiMode && src.loadError && (
        <div role="alert" className="rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">
          {tr(
            `Could not load inpatient data from the server (${src.loadError}). Showing the copy saved on this device, which may be out of date.`,
            `Impossible de charger les données d'hospitalisation depuis le serveur (${src.loadError}). Affichage de la copie enregistrée sur cet appareil, peut-être périmée.`,
          )}
        </div>
      )}
      {writeError && (
        <div role="alert" className="fixed top-4 right-4 left-4 sm:left-auto z-[100] sm:max-w-md rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900 flex items-start gap-2">
          <span className="flex-1 min-w-0 break-words">{writeError}</span>
          <button type="button" aria-label={tr('Dismiss error', "Fermer l'erreur")} onClick={() => setWriteError(null)} className="shrink-0 w-8 h-8 -m-1 inline-flex items-center justify-center rounded-lg hover:bg-red-100 cursor-pointer">
            <X className="w-4 h-4" aria-hidden="true" />
          </button>
        </div>
      )}
      {bannerMessage && (
        <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-900 flex items-start gap-2">
          <span className="flex-1 min-w-0">{bannerMessage}</span>
          <button type="button" aria-label={tr('Dismiss', 'Fermer')} onClick={() => setBannerMessage(null)} className="shrink-0 w-8 h-8 -m-1 inline-flex items-center justify-center rounded-lg hover:bg-emerald-100 cursor-pointer">
            <X className="w-4 h-4" aria-hidden="true" />
          </button>
        </div>
      )}

      {/* Server-backed tools (medication administration, paediatrics, oncology): each renders nothing unless its own tenant flag is ON. Kept near the top as in the original screen. */}
      <EmarPanel language={language} />
      <PaediatricsPanel language={language} />
      <OncologyPanel language={language} />

      <StatGrid>
        <StatTile label={tr('Beds occupied', 'Lits occupés')} value={occupiedBedCount} hint={tr(`of ${beds.length} beds`, `sur ${beds.length} lits`)} />
        <StatTile label={tr('Beds free', 'Lits libres')} value={freeBedCount} />
        <StatTile label={tr('Admitted today', "Admis aujourd'hui")} value={admittedTodayCount} hint={tr(`${activeAdmissions.length} inpatients now`, `${activeAdmissions.length} hospitalisés`)} />
        <StatTile label={tr('Intensive care', 'Soins intensifs')} value={icuOccupiedCount} hint={tr('beds occupied', 'lits occupés')} />
        <StatTile label={tr('Beds to clean', 'Lits à nettoyer')} value={cleaningBedCount} tone={cleaningBedCount > 0 ? 'warn' : 'neutral'} />
      </StatGrid>

      <Toolbar className="mb-0">
        <SearchInput
          value={searchQuery}
          onChange={setSearchQuery}
          label={tr('Search beds', 'Rechercher un lit')}
          placeholder={tr('Bed, patient or diagnosis', 'Lit, patient ou diagnostic')}
        />
      </Toolbar>

      <div className="flex flex-col lg:flex-row lg:items-center gap-3">
        <Segmented
          label={tr('Wards', 'Services')}
          value={selectedWardId}
          onChange={setSelectedWardId}
          className="lg:flex-1"
          options={[
            { value: 'all', label: tr('All wards', 'Tous les services'), count: beds.length },
            ...wards.map((w) => {
              const wb = beds.filter((b) => b.wardId === w.id);
              return { value: w.id, label: `${w.name} ${wb.filter((b) => b.status === 'occupied').length}/${wb.length}` };
            }),
          ]}
        />
        <div className="flex flex-wrap items-center gap-2 rounded-xl border border-slate-200/80 bg-white/60 px-3 py-2">
          <span className="text-sm text-slate-700">
            <span className="font-semibold text-slate-900">{tr('Quick admission', 'Admission rapide')}</span>
            {' · '}{tr('click a free bed, or', 'cliquez un lit libre, ou')}
          </span>
          <Button size="sm" onClick={() => openAdmitModal()}>{tr('Open admission form', "Ouvrir le formulaire d'admission")}</Button>
        </div>
      </div>

      {visibleBoards.length === 0 && (
        <EmptyState
          title={searchQ ? tr('No bed matches your search.', 'Aucun lit ne correspond à votre recherche.') : tr('No wards yet.', 'Aucun service pour le moment.')}
          action={searchQ ? <Button tone="plain" onClick={() => setSearchQuery('')}>{tr('Clear search', 'Effacer la recherche')}</Button> : undefined}
        />
      )}

      {visibleBoards.map(({ ward, wardBeds, total, occupied, free }) => (
        <Panel
          key={ward.id}
          title={ward.name}
          actions={
            <>
              <span className="text-sm text-slate-600 tabular-nums">{tr(`${occupied} of ${total} occupied`, `${occupied} sur ${total} occupés`)}</span>
              <Badge tone={free > 0 ? 'ok' : 'neutral'}>{tr(`${free} free`, `${free} libres`)}</Badge>
            </>
          }
        >
          {wardBeds.length === 0 ? (
            <p className="text-sm text-slate-500">{tr('No beds in this ward.', 'Aucun lit dans ce service.')}</p>
          ) : (
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 2xl:grid-cols-4 gap-3">
              {wardBeds.map((bed) => {
                const admission = admissions.find((a) => a.id === bed.currentAdmissionId);
                const notesCount = admission && !apiMode ? offlineDb.getNursingNotes(admission.id).length : 0;
                const isOccupied = bed.status === 'occupied';
                const isFree = bed.status === 'available';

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
                    className="min-w-0 rounded-xl border border-slate-200/70 bg-white/60 p-4 flex flex-col gap-3 cursor-pointer transition-colors hover:border-teal-700"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-sm font-semibold text-slate-900 truncate">{bed.label}</span>
                      <Badge tone={isOccupied ? 'info' : isFree ? 'ok' : 'warn'}>
                        {isOccupied ? tr('Occupied', 'Occupé') : isFree ? tr('Available', 'Disponible') : tr('To clean', 'À nettoyer')}
                      </Badge>
                    </div>

                    {isOccupied && admission ? (
                      <div className="min-w-0 flex-1">
                        <p className="text-base font-semibold text-slate-900 truncate" title={admission.patientName}>{admission.patientName}</p>
                        <p className="text-sm text-slate-600 line-clamp-2">{admission.provisionalDiagnosis}</p>
                        <p className="mt-1 text-xs text-slate-500 truncate">
                          {admission.admittedBy}
                          {notesCount > 0 && <> · {tr(`${notesCount} round${notesCount === 1 ? '' : 's'}`, `${notesCount} tour${notesCount === 1 ? '' : 's'}`)}</>}
                        </p>
                      </div>
                    ) : (
                      <p className="flex-1 text-base text-slate-500">
                        {isOccupied ? tr('Occupied', 'Occupé') : isFree ? tr('Free', 'Libre') : tr('Being cleaned', 'Nettoyage en cours')}
                      </p>
                    )}

                    <div className="flex flex-wrap items-center gap-2" onClick={(e) => e.stopPropagation()}>
                      {isOccupied && admission ? (
                        <>
                          <Button size="sm" tone="plain" onClick={() => setActiveRoundsAdmission(admission)}>{tr('Rounds', 'Tours')}</Button>
                          {onSelectPatientForConsult && (
                            <Button size="sm" tone="plain" onClick={() => onSelectPatientForConsult(admission.patientId)}>{tr('Consult', 'Consulter')}</Button>
                          )}
                          <Button size="sm" tone="plain" onClick={() => setDischargingAdmission(admission)}>{tr('Discharge', 'Sortie')}</Button>
                        </>
                      ) : isFree ? (
                        <Button size="sm" tone="plain" onClick={() => openAdmitModal(ward.id, bed.id)}>{tr('Admit', 'Admettre')}</Button>
                      ) : bed.status === 'cleaning' ? (
                        <Button size="sm" tone="plain" onClick={() => handleSanitizeBed(bed)}>{tr('Mark clean', 'Marquer propre')}</Button>
                      ) : null}
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </Panel>
      ))}

      {dischargedAdmissions.length > 0 && (
        <Panel title={tr(`Recent discharges (${dischargedAdmissions.length})`, `Sorties récentes (${dischargedAdmissions.length})`)}>
          <Table label={tr('Recent discharges', 'Sorties récentes')}>
            <thead>
              <tr>
                <th>{tr('Patient', 'Patient')}</th>
                <th>{tr('Diagnosis', 'Diagnostic')}</th>
                <th>{tr('Summary', 'Résumé')}</th>
                <th>{tr('Date', 'Date')}</th>
              </tr>
            </thead>
            <tbody>
              {dischargePg.pageItems.map((adm) => (
                <tr key={adm.id} className="align-top">
                  <td className="font-medium text-slate-900 whitespace-nowrap">{adm.patientName}</td>
                  <td className="text-slate-700 min-w-48">{adm.provisionalDiagnosis}</td>
                  <td className="text-slate-600 min-w-56">{adm.summary || '—'}</td>
                  <td className="text-slate-600 whitespace-nowrap tabular-nums">
                    {tr('Discharged', 'Sorti le')}{' '}
                    {adm.dischargeDate ? new Date(adm.dischargeDate).toLocaleDateString() : tr('today', "aujourd'hui")}
                  </td>
                </tr>
              ))}
            </tbody>
          </Table>
          <Pagination {...dischargePg.bar} language={language} />
        </Panel>
      )}

      {/* Dialog: admit a patient */}
      {isAdmitModalOpen && (
        <Dialog title={tr('Admit patient', 'Admettre un patient')} onClose={closeAdmit} closeLabel={tr('Close', 'Fermer')}>
          <form noValidate onSubmit={handleConfirmAdmission} className="space-y-4">
            <FormField label={tr('Patient', 'Patient')} required>
              {(p) => (
                <>
                  <select
                    {...p}
                    {...admitFe.fieldProps('admitPatientId')}
                    value={admitPatientId}
                    onChange={(e) => { setAdmitPatientId(e.target.value); admitFe.clearField('admitPatientId'); }}
                    className={fieldCls}
                    required
                  >
                    {patients.map((pt) => (
                      <option key={pt.id} value={pt.id}>
                        {pt.fullName} ({pt.clinicNumber} · {pt.age} {tr('y', 'ans')} · {pt.gender})
                      </option>
                    ))}
                  </select>
                  <admitFe.ErrorFor name="admitPatientId" />
                </>
              )}
            </FormField>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <FormField label={tr('Ward', 'Service')} required>
                {(p) => (
                  <select
                    {...p}
                    value={admitWardId}
                    onChange={(e) => {
                      const nextWardId = e.target.value;
                      setAdmitWardId(nextWardId);
                      const avail = beds.filter((b) => b.wardId === nextWardId && b.status === 'available');
                      setAdmitBedId(avail[0]?.id || '');
                    }}
                    className={fieldCls}
                  >
                    {wards.map((w) => (
                      <option key={w.id} value={w.id}>{w.name}</option>
                    ))}
                  </select>
                )}
              </FormField>

              <FormField label={tr('Bed', 'Lit')} required>
                {(p) => (
                  <>
                    <select
                      {...p}
                      {...admitFe.fieldProps('admitBedId')}
                      value={admitBedId}
                      onChange={(e) => { setAdmitBedId(e.target.value); admitFe.clearField('admitBedId'); }}
                      className={fieldCls}
                      required
                    >
                      {availableBedsForSelectedWard.length === 0 ? (
                        <option value="">{tr('No free bed in this ward', 'Aucun lit libre dans ce service')}</option>
                      ) : (
                        availableBedsForSelectedWard.map((b) => (
                          <option key={b.id} value={b.id}>{b.label} ({tr('free', 'libre')})</option>
                        ))
                      )}
                    </select>
                    <admitFe.ErrorFor name="admitBedId" />
                  </>
                )}
              </FormField>
            </div>

            <FormField label={tr('Admission diagnosis', "Diagnostic d'admission")} required>
              {(p) => (
                <>
                  <select
                    aria-label={tr('Common diagnoses', 'Diagnostics fréquents')}
                    onChange={(e) => { if (e.target.value) setAdmitDiagnosis(e.target.value); }}
                    value=""
                    className={fieldCls}
                  >
                    <option value="">{tr('Choose a common diagnosis', 'Choisir un diagnostic fréquent')}</option>
                    {COMMON_IPD_DIAGNOSES.map((d) => (
                      <option key={d} value={d}>{d}</option>
                    ))}
                  </select>
                  <input
                    type="text"
                    {...p}
                    {...admitFe.fieldProps('admitDiagnosis')}
                    value={admitDiagnosis}
                    onChange={(e) => { setAdmitDiagnosis(e.target.value); admitFe.clearField('admitDiagnosis'); }}
                    placeholder={tr('Type the diagnosis', 'Saisir le diagnostic')}
                    className={fieldCls}
                    required
                  />
                  <admitFe.ErrorFor name="admitDiagnosis" />
                </>
              )}
            </FormField>

            <FormField label={tr('Admitting clinician', 'Clinicien admettant')}>
              {(p) => (
                <input type="text" {...p} value={admitClinician} onChange={(e) => setAdmitClinician(e.target.value)} className={fieldCls} />
              )}
            </FormField>

            <div className="flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={closeAdmit}>{tr('Cancel', 'Annuler')}</Button>
              <Button type="submit" busy={busy}>
                {busy ? savingLabel(language) : tr('Confirm bed assignment', "Confirmer l'attribution du lit")}
              </Button>
            </div>
          </form>
        </Dialog>
      )}

      {/* Dialog: nursing rounds for one admission */}
      {activeRoundsAdmission && (
        <Dialog
          wide
          title={activeRoundsAdmission.patientName}
          subtitle={`${tr('Bed', 'Lit')} ${beds.find((b) => b.id === activeRoundsAdmission.bedId)?.label ?? '—'} · ${activeRoundsAdmission.provisionalDiagnosis}`}
          onClose={closeRounds}
          closeLabel={tr('Close', 'Fermer')}
        >
          <p className="text-sm text-slate-600 -mt-2 mb-4">
            {tr('Admitted by', 'Admis par')} {activeRoundsAdmission.admittedBy}, {new Date(activeRoundsAdmission.admittedAt).toLocaleString()}
          </p>
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            <form noValidate onSubmit={handleSaveNursingRound} className="space-y-4 min-w-0">
              <h3 className="text-sm font-semibold text-slate-900">{tr('New round', 'Nouveau tour')}</h3>

              <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
                {vitalFields.map((f) => {
                  const warning = vitalProblem(f.key, f.value, language);
                  return (
                    <FormField key={f.key} label={`${f.label} (${VITAL_PLAUSIBILITY[f.key].unit})`}>
                      {(p) => (
                        <>
                          <input
                            {...vitalInputAttrs(f.key)}
                            {...p}
                            {...roundFe.fieldProps(f.key)}
                            value={f.value}
                            onChange={(e) => { f.set(e.target.value); roundFe.clearField(f.key); }}
                            className={`${fieldCls} tabular-nums`}
                          />
                          {roundFe.errors[f.key] ? <roundFe.ErrorFor name={f.key} /> : warning && <p className="text-xs text-amber-800">{warning}</p>}
                        </>
                      )}
                    </FormField>
                  );
                })}
              </div>

              <FormField label={tr('Observation', 'Observation')} required>
                {(p) => (
                  <>
                    <textarea
                      rows={3}
                      {...p}
                      {...roundFe.fieldProps('roundObservation')}
                      value={roundObservation}
                      onChange={(e) => { setRoundObservation(e.target.value); roundFe.clearField('roundObservation'); }}
                      placeholder={tr('Consciousness, pain, urine output, breathing', 'Conscience, douleur, diurèse, respiration')}
                      className={controlCls}
                      required
                    />
                    <roundFe.ErrorFor name="roundObservation" />
                  </>
                )}
              </FormField>

              <FormField label={tr('Medicines given and care', 'Médicaments administrés et soins')}>
                {(p) => (
                  <input
                    type="text"
                    {...p}
                    value={roundInterventions}
                    onChange={(e) => setRoundInterventions(e.target.value)}
                    placeholder={tr('For example: IV artesunate given, line flushed', 'Par exemple : artésunate IV administré, voie rincée')}
                    className={fieldCls}
                  />
                )}
              </FormField>

              <div className="flex flex-wrap justify-end gap-2 pt-2">
                {onSelectPatientForConsult && (
                  <Button
                    tone="plain"
                    onClick={() => {
                      const patId = activeRoundsAdmission.patientId;
                      if (!closeRounds()) return;
                      onSelectPatientForConsult(patId);
                    }}
                  >
                    {tr('Open consultation', 'Ouvrir la consultation')}
                  </Button>
                )}
                <Button type="submit" busy={busy}>
                  {busy ? savingLabel(language) : tr('Save nursing round', 'Enregistrer le tour')}
                </Button>
              </div>
            </form>

            <div className="space-y-3 min-w-0 lg:border-l lg:border-slate-200/70 lg:pl-6">
              <h3 className="text-sm font-semibold text-slate-900">
                {tr(`Previous rounds (${activeAdmissionNotes.length})`, `Tours précédents (${activeAdmissionNotes.length})`)}
              </h3>
              {activeAdmissionNotes.length === 0 ? (
                <p className="text-sm text-slate-500">{tr('No rounds recorded yet.', 'Aucun tour enregistré.')}</p>
              ) : (
                <ul className="divide-y divide-slate-200/70">
                  {notesPg.pageItems.map((note) => (
                    <li key={note.id} className="py-3 first:pt-0 space-y-1 text-sm">
                      <div className="flex flex-wrap items-baseline justify-between gap-x-3">
                        <span className="font-medium text-slate-900">{note.nurseName}</span>
                        <span className="text-xs text-slate-500 tabular-nums">
                          {new Date(note.timestamp).toLocaleString([], { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' })}
                        </span>
                      </div>
                      {note.vitals && (
                        <p className="text-xs text-slate-600 tabular-nums">
                          {[
                            note.vitals.systolicBp && `${tr('BP', 'TA')} ${note.vitals.systolicBp}/${note.vitals.diastolicBp}`,
                            note.vitals.heartRate && `${tr('HR', 'FC')} ${note.vitals.heartRate} bpm`,
                            note.vitals.temperatureC && `${note.vitals.temperatureC} °C`,
                            note.vitals.spO2Percent && `SpO2 ${note.vitals.spO2Percent}%`,
                          ].filter(Boolean).join(' · ')}
                        </p>
                      )}
                      <p className="text-slate-800">{note.observation}</p>
                      {note.interventions && <p className="text-xs text-slate-600">{tr('Care', 'Soins')}: {note.interventions}</p>}
                    </li>
                  ))}
                </ul>
              )}
              <Pagination {...notesPg.bar} language={language} />
            </div>
          </div>
        </Dialog>
      )}

      {/* Dialog: discharge */}
      {dischargingAdmission && (
        <Dialog
          title={tr('Discharge patient', 'Sortie du patient')}
          subtitle={`${dischargingAdmission.patientName} · ${tr('Bed', 'Lit')} ${beds.find((b) => b.id === dischargingAdmission.bedId)?.label ?? '—'}`}
          onClose={closeDischarge}
          closeLabel={tr('Close', 'Fermer')}
        >
          <form noValidate onSubmit={handleConfirmDischarge} className="space-y-4">
            <FormField label={tr('Discharge summary and instructions', 'Résumé de sortie et consignes')} required>
              {(p) => (
                <>
                  <textarea
                    rows={4}
                    {...p}
                    {...dischargeFe.fieldProps('dischargeSummary')}
                    value={dischargeSummary}
                    onChange={(e) => { setDischargeSummary(e.target.value); dischargeFe.clearField('dischargeSummary'); }}
                    className={controlCls}
                    required
                  />
                  <dischargeFe.ErrorFor name="dischargeSummary" />
                </>
              )}
            </FormField>

            <div className="border-t border-slate-200/70 pt-4 space-y-3">
              <label className="flex items-center gap-2 min-h-10 text-sm font-medium text-slate-800 cursor-pointer">
                <input
                  type="checkbox"
                  checked={autoBillDischarge && !apiMode}
                  disabled={apiMode}
                  onChange={(e) => setAutoBillDischarge(e.target.checked)}
                  className="w-4 h-4 rounded border-slate-300 accent-teal-700"
                />
                <span>{tr('Create the invoice for this stay', 'Créer la facture de ce séjour')}</span>
              </label>
              {apiMode && (
                <p className="text-sm text-amber-800">
                  {tr('No invoice is created on discharge here. Create it in Billing.', "Aucune facture n'est créée à la sortie ici. Créez-la dans Facturation.")}
                </p>
              )}
              {autoBillDischarge && !apiMode && (
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <FormField label={tr('Days to bill', 'Jours à facturer')}>
                    {(p) => (
                      <input
                        type="number"
                        min="1"
                        max="90"
                        {...p}
                        value={dischargeBedDays}
                        onChange={(e) => setDischargeBedDays(Math.max(1, parseInt(e.target.value, 10) || 1))}
                        className={`${fieldCls} tabular-nums`}
                      />
                    )}
                  </FormField>
                  {bedTariffs.length === 0 ? (
                    <div className="sm:col-span-2"><UnpricedNotice item="the ward bed-day" category="inpatient_bed" /></div>
                  ) : (
                    <FormField label={tr('Bed price per day', 'Prix du lit par jour')}>
                      {(p) => (
                        <select {...p} value={dischargeBedTariffId} onChange={(e) => setDischargeBedTariffId(e.target.value)} className={fieldCls}>
                          <option value="">--</option>
                          {bedTariffs.map((b) => <option key={b.id} value={b.id}>{b.name} ({formatXaf(b.priceXaf)})</option>)}
                        </select>
                      )}
                    </FormField>
                  )}
                  <div className="sm:col-span-2">
                    <FormField label={tr('Extra daily charge (optional)', 'Supplément journalier (facultatif)')}>
                      {(p) => (
                        <select {...p} value={dischargeExtraTariffId} onChange={(e) => setDischargeExtraTariffId(e.target.value)} className={fieldCls}>
                          <option value="">--</option>
                          {priceBook.entries.map((b) => <option key={b.id} value={b.id}>{b.name} ({formatXaf(b.priceXaf)})</option>)}
                        </select>
                      )}
                    </FormField>
                  </div>
                  <p className="sm:col-span-2 flex items-baseline justify-between gap-3 text-sm text-slate-600">
                    <span>{tr('Estimated total', 'Total estimé')}</span>
                    <span className="text-base font-semibold text-slate-900 tabular-nums">
                      {(() => {
                        const bed = priceBook.entries.find((e) => e.id === dischargeBedTariffId);
                        if (!bed) return tr('Not priced', 'Sans prix');
                        const extra = priceBook.entries.find((e) => e.id === dischargeExtraTariffId);
                        return formatXaf(dischargeBedDays * (bed.priceXaf + (extra?.priceXaf ?? 0)));
                      })()}
                    </span>
                  </p>
                </div>
              )}
            </div>

            <div className="flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={closeDischarge}>{tr('Cancel', 'Annuler')}</Button>
              <Button type="submit" busy={busy}>
                {busy ? savingLabel(language) : tr('Confirm discharge', 'Confirmer la sortie')}
              </Button>
            </div>
          </form>
        </Dialog>
      )}
    </Page>
  );
};
