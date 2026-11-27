/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Wards and admissions: bed board, admissions, nursing rounds (vitals + NEWS2 + escalation), observation chart, fluid balance,
 * care plan, bed transfer and discharges. Actions are shown only to the roles the server accepts (ward/wardRoles.ts).
 * Doctors: searchable admission, admission requests -> bed, doctor's review (signed progress note), lab/imaging orders from the bed, ICU flowsheet, and the
 * discharge that matches the clinic's bed controls (structured signed summary when ON, plain summary when OFF).
 * CLINICAL-RISK: no vital sign, author or clinical text is invented; required observations are validated; the author is the signed-in user.
 */

import React, { useState, useMemo } from 'react';
import { usePriceBook } from '../pricing/usePriceBook.ts';
import { entriesIn, formatXaf } from '../pricing/priceBook.ts';
import { UnpricedNotice } from '../pricing/UnpricedNotice.tsx';
import { Plus, X, ChevronDown } from 'lucide-react';
import {
  Language,
  Bed as BedType,
  InpatientAdmission,
  NursingNote,
  InvoiceLine,
  VitalSigns,
} from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useAuth } from '../context/AuthContext.tsx';
import { useInpatientSource } from '../api/inpatientDataSource';
import { usePatientDirectorySource } from '../api/patientDataSource';
import { useApiFlag } from '../api/apiFlags';
import { errorMessage } from '../api/dataSourceCommon';
import { isStructuredDischargeRequired, type News2Result } from '../api/inpatientApi';
import { PaediatricsPanel } from './PaediatricsPanel.tsx';
import { useUnsavedChanges, useFieldErrors, requiredMsg, savingLabel, vitalProblem, vitalInputAttrs, VITAL_PLAUSIBILITY, type VitalKey } from '../hooks';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls } from './ui/index.tsx';
import { Page, Panel, Segmented, StatGrid, StatTile, Toolbar } from './ui/page.tsx';
import { Dialog } from './ui/dialog.tsx';
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list.tsx';
import { OncologyPanel } from './OncologyPanel.tsx';
import { MedicationRounds } from './MedicationRounds.tsx';
import { AVPU_VALUES, computeNews2, news2InputsFrom, news2Label, news2OfVitals, type Avpu, type News2Escalation } from './ward/news2';
import { ObservationChart, news2Tone } from './ward/ObservationChart';
import { CarePlanPanel, FluidBalancePanel } from './ward/NursingFormsPanels';
import { TransferBedDialog } from './ward/TransferBedDialog';
import {
  ADMIT_ROLES, ADMISSION_REQUEST_ROLES, CENSUS_SIGN_ROLES, CLEAN_ROLES, DIAGNOSTIC_ORDER_ROLES, DISCHARGE_ROLES, ICU_FLOWSHEET_ROLES, NURSING_WRITE_ROLES,
  PROGRESS_NOTE_READ_ROLES, PROGRESS_NOTE_WRITE_ROLES, STRUCTURED_DISCHARGE_ROLES, TRANSFER_ROLES, hasAnyRole, rolesOf,
} from './ward/wardRoles';
import { StructuredDischargeDialog, DischargeSummaryDialog } from './ward/StructuredDischargeDialog';
import { DoctorReviewPanel } from './ward/DoctorReviewPanel';
import { AdmissionRequestsPanel, CensusNotice } from './ward/AdmissionRequestsPanel';
import { BedOrdersPanel } from './ward/BedOrdersPanel';
import { IcuFlowsheetPanel } from './ward/IcuFlowsheetPanel';
import { PatientSearchSelect } from './ward/PatientSearchSelect';
import { bedDayItem, commonIpdDiagnoses, dischargeTemplate } from './ward/wardText';

interface InpatientWardManagerProps {
  language: Language;
  onSelectPatientForConsult?: (patientId: string) => void;
  onDataMutated?: () => void;
  /** Opens the patient's medication record (App: the 'emar' tab). Without it the record opens in a dialog on this page. */
  onOpenMar?: (patientId: string) => void;
  /** Opens the paediatrics screen for a child (App: the 'paediatrics' tab). Without it the round only says PEWS is not available yet. */
  onOpenPaediatrics?: (patientId: string) => void;
}

type RoundTab = 'round' | 'chart' | 'fluids' | 'careplan' | 'review' | 'orders' | 'icu';

/** Escalation banner: urgent for NEWS2 5-6 or any single parameter at 3; emergency for 7 or more. */
const EscalationBanner: React.FC<{ language: string; score: number; escalation: News2Escalation; source: 'device' | 'server'; server?: News2Result | null }> = ({ language, score, escalation, source, server }) => {
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const cls = escalation === 'emergency' ? 'border-red-300 bg-red-50 text-red-900' : escalation === 'urgent' ? 'border-amber-300 bg-amber-50 text-amber-900' : 'border-emerald-200 bg-emerald-50 text-emerald-900';
  const responder = server?.responseConfigured && server.response ? `${server.response.responder} (${server.response.responseTime})` : null;
  return (
    <div role={escalation === 'none' ? 'status' : 'alert'} data-testid="news2-banner" className={`rounded-xl border px-4 py-3 text-sm space-y-1 ${cls}`}>
      <p className="font-semibold">
        NEWS2 {score}
        {escalation === 'emergency' ? ` · ${tr('EMERGENCY RESPONSE', 'RÉPONSE D’URGENCE')}` : escalation === 'urgent' ? ` · ${tr('URGENT REVIEW', 'AVIS URGENT')}` : ''}
        <span className="font-normal"> · {source === 'server' ? tr('calculated by the server', 'calculé par le serveur') : tr('calculated on this device', 'calculé sur cet appareil')}</span>
      </p>
      <p>{news2Label(language, escalation)}</p>
      {server && server.redParameters.length > 0 && <p>{tr('Parameters at 3', 'Paramètres à 3')}: {server.redParameters.join(', ')}</p>}
      {server && (responder
        ? <p>{tr('Clinic escalation', 'Escalade de la clinique')}: {responder}</p>
        : <p>{tr('The clinic has not set who responds at this level: follow the local escalation policy.', 'La clinique n’a pas défini qui répond à ce niveau : suivez la procédure locale d’escalade.')}</p>)}
      {server?.sepsisScreeningRequired && <p className="font-semibold">{tr('Screen for sepsis.', 'Dépistez un sepsis.')}</p>}
    </div>
  );
};

export const InpatientWardManager: React.FC<InpatientWardManagerProps> = ({
  onSelectPatientForConsult,
  onDataMutated,
  onOpenMar,
  onOpenPaediatrics,
  language,
}) => {
  const auth = useAuth();
  const { currentUser } = auth;
  const roles = rolesOf(auth as Parameters<typeof rolesOf>[0]);
  const canAdmit = hasAnyRole(roles, ADMIT_ROLES);
  const canDischarge = hasAnyRole(roles, DISCHARGE_ROLES);
  const canClean = hasAnyRole(roles, CLEAN_ROLES);
  const canTransfer = hasAnyRole(roles, TRANSFER_ROLES);
  const canNurse = hasAnyRole(roles, NURSING_WRITE_ROLES);
  const canStructuredDischarge = hasAnyRole(roles, STRUCTURED_DISCHARGE_ROLES);
  const canWriteReview = hasAnyRole(roles, PROGRESS_NOTE_WRITE_ROLES);
  const canReadReview = hasAnyRole(roles, PROGRESS_NOTE_READ_ROLES);
  const canAssignBed = hasAnyRole(roles, ADMISSION_REQUEST_ROLES);
  const canOrderDiagnostics = hasAnyRole(roles, DIAGNOSTIC_ORDER_ROLES);
  const canIcuFlowsheet = hasAnyRole(roles, ICU_FLOWSHEET_ROLES);
  const canSignCensus = hasAnyRole(roles, CENSUS_SIGN_ROLES);
  const signedInName = currentUser?.fullName ?? '';
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const [refreshTick, setRefreshTick] = useState(0);

  // DataSource switch: flag api.inpatient_acute OFF => offlineDb exactly as before; ON => typed client.
  const src = useInpatientSource();
  const patientSrc = usePatientDirectorySource();
  const emarOn = useApiFlag('emar');
  const neonatalOn = useApiFlag('neonatal');
  const immunisationOn = useApiFlag('immunisation_cold_chain');
  const paedOn = neonatalOn || immunisationOn;
  const oncoOn = useApiFlag('oncology');
  const apiMode = src.mode === 'api';
  const [writeError, setWriteError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [apiNotes, setApiNotes] = useState<NursingNote[]>([]);
  const [notesLoading, setNotesLoading] = useState(false);
  const [boardNotes, setBoardNotes] = useState<Record<string, NursingNote[]>>({});

  const wards = useMemo(() => (apiMode && !src.loadError ? (src.snapshot?.wards ?? []) : offlineDb.getWards()), [refreshTick, apiMode, src.snapshot]);
  const beds = useMemo(() => (apiMode && !src.loadError ? (src.snapshot?.beds ?? []) : offlineDb.getBeds()), [refreshTick, apiMode, src.snapshot]);
  const admissions = useMemo(() => (apiMode && !src.loadError ? (src.snapshot?.admissions ?? []) : offlineDb.getAdmissions()), [refreshTick, apiMode, src.snapshot]);
  const offlinePatients = useMemo(() => offlineDb.getPatients(), [refreshTick]);
  const patients = apiMode && patientSrc.mode === 'api' && patientSrc.patients ? patientSrc.patients : offlinePatients;
  const diagnoses = commonIpdDiagnoses(language);

  const [selectedWardId, setSelectedWardId] = useState<string>('all');
  const [searchQuery, setSearchQuery] = useState('');
  const [bannerMessage, setBannerMessage] = useState<string | null>(null);

  // Modal states
  const [isAdmitModalOpen, setIsAdmitModalOpen] = useState(false);
  const [admitPatientId, setAdmitPatientId] = useState('');
  const [admitWardId, setAdmitWardId] = useState(wards[0]?.id || '');
  const [admitBedId, setAdmitBedId] = useState('');
  const [admitDiagnosis, setAdmitDiagnosis] = useState('');
  // "Admitted by" is the signed-in clinician (never typed); the server records the actor when it is blank.
  const admitClinician = signedInName;

  // Nursing round: every field starts empty (nothing is pre-filled or substituted).
  const [activeRoundsAdmission, setActiveRoundsAdmission] = useState<InpatientAdmission | null>(null);
  const [roundTab, setRoundTab] = useState<RoundTab>('round');
  const [roundSystolic, setRoundSystolic] = useState('');
  const [roundDiastolic, setRoundDiastolic] = useState('');
  const [roundHr, setRoundHr] = useState('');
  const [roundRr, setRoundRr] = useState('');
  const [roundTemp, setRoundTemp] = useState('');
  const [roundSpo2, setRoundSpo2] = useState('');
  const [roundO2, setRoundO2] = useState<'' | 'yes' | 'no'>('');
  const [roundO2Flow, setRoundO2Flow] = useState('');
  const [roundAvpu, setRoundAvpu] = useState<'' | Avpu>('');
  const [roundPain, setRoundPain] = useState('');
  const [roundObservation, setRoundObservation] = useState('');
  const [roundInterventions, setRoundInterventions] = useState('');
  const [serverNews2, setServerNews2] = useState<News2Result | null>(null);
  const [news2Notice, setNews2Notice] = useState<string | null>(null);

  // Bed actions
  const [cleanBed, setCleanBed] = useState<BedType | null>(null);
  const [transferAdmission, setTransferAdmission] = useState<InpatientAdmission | null>(null);
  const [marPatientId, setMarPatientId] = useState<string | null>(null);

  // Discharge Modal
  const [dischargingAdmission, setDischargingAdmission] = useState<InpatientAdmission | null>(null);
  // Bed controls ON: signed structured discharge instead of the plain summary; the summary of a past discharge can be read.
  const [structuredAdmission, setStructuredAdmission] = useState<{ adm: InpatientAdmission; notice: string | null } | null>(null);
  const [summaryAdmission, setSummaryAdmission] = useState<InpatientAdmission | null>(null);
  const [reviewDirty, setReviewDirty] = useState(false);
  const [dischargeSummary, setDischargeSummary] = useState('');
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
  const roundValues = [roundSystolic, roundDiastolic, roundHr, roundRr, roundTemp, roundSpo2, roundO2, roundO2Flow, roundAvpu, roundPain, roundObservation, roundInterventions];
  const roundDirty = !!activeRoundsAdmission && (roundValues.some((v) => v.trim() !== '') || reviewDirty);
  const dischargeDirty = !!dischargingAdmission && dischargeSummary.trim() !== '';
  const draftGuard = useUnsavedChanges(admitDirty || roundDirty || dischargeDirty, { language });
  const admitFe = useFieldErrors();
  const roundFe = useFieldErrors();
  const dischargeFe = useFieldErrors();
  const resetRound = () => {
    setRoundSystolic(''); setRoundDiastolic(''); setRoundHr(''); setRoundRr(''); setRoundTemp(''); setRoundSpo2('');
    setRoundO2(''); setRoundO2Flow(''); setRoundAvpu(''); setRoundPain(''); setRoundObservation(''); setRoundInterventions('');
  };
  const openRounds = (adm: InpatientAdmission, tab: RoundTab = 'round') => { setServerNews2(null); setNews2Notice(null); setRoundTab(tab); setActiveRoundsAdmission(adm); };
  const closeAdmit = () => { if (draftGuard.confirmDiscard()) { admitFe.clearAll(); setIsAdmitModalOpen(false); } };
  const closeRounds = () => { if (!roundDirty || draftGuard.confirmDiscard()) { roundFe.clearAll(); resetRound(); setReviewDirty(false); setServerNews2(null); setNews2Notice(null); setActiveRoundsAdmission(null); return true; } return false; };
  const closeDischarge = () => { if (!dischargeDirty || draftGuard.confirmDiscard()) { dischargeFe.clearAll(); setDischargeSummary(''); setDischargingAdmission(null); } };

  const required = (v: string) => (v.trim() ? null : requiredMsg(language));
  const roundErrors = () => ({
    systolicBp: required(roundSystolic) ?? vitalProblem('systolicBp', roundSystolic, language),
    diastolicBp: vitalProblem('diastolicBp', roundDiastolic, language),
    heartRate: required(roundHr) ?? vitalProblem('heartRate', roundHr, language),
    respiratoryRate: required(roundRr) ?? vitalProblem('respiratoryRate', roundRr, language),
    temperatureC: required(roundTemp) ?? vitalProblem('temperatureC', roundTemp, language),
    spO2Percent: required(roundSpo2) ?? vitalProblem('spO2Percent', roundSpo2, language),
    roundO2: roundO2 ? null : requiredMsg(language),
    roundO2Flow: roundO2 === 'yes' && roundO2Flow.trim() && !(Number(roundO2Flow) >= 0 && Number(roundO2Flow) <= 60) ? tr('Enter 0 to 60 L/min.', 'Saisissez 0 à 60 L/min.') : null,
    roundAvpu: roundAvpu ? null : requiredMsg(language),
    roundPain: roundPain.trim() && !(Number.isInteger(Number(roundPain)) && Number(roundPain) >= 0 && Number(roundPain) <= 10) ? tr('Enter a whole number from 0 to 10.', 'Saisissez un entier de 0 à 10.') : null,
    roundObservation: required(roundObservation),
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

  const activeAdmissions = useMemo(() => admissions.filter((a) => a.status === 'admitted'), [admissions]);
  const dischargedAdmissions = useMemo(() => admissions.filter((a) => a.status === 'discharged'), [admissions]);

  const icuOccupiedCount = useMemo(() => {
    const icuWardIds = wards.filter((w) => w.category === 'icu').map((w) => w.id);
    return beds.filter((b) => icuWardIds.includes(b.wardId) && b.status === 'occupied').length;
  }, [wards, beds]);

  const filteredWards = useMemo(() => (selectedWardId === 'all' ? wards : wards.filter((w) => w.id === selectedWardId)), [wards, selectedWardId]);
  const availableBedsForSelectedWard = useMemo(() => beds.filter((b) => b.wardId === admitWardId && b.status === 'available'), [beds, admitWardId]);

  // Server mode: load every active admission's rounds once per refresh so the bed cards show the real round count and the latest NEWS2.
  const activeIdsKey = activeAdmissions.map((a) => a.id).join(',');
  React.useEffect(() => {
    if (!apiMode || !activeIdsKey) { setBoardNotes({}); return; }
    let live = true;
    Promise.all(activeIdsKey.split(',').map(async (id) => [id, await src.loadNotes(id).catch(() => null)] as const)).then((pairs) => {
      if (!live) return;
      const m: Record<string, NursingNote[]> = {};
      for (const [id, n] of pairs) if (n) m[id] = n;
      setBoardNotes(m);
    });
    return () => { live = false; };
  }, [apiMode, activeIdsKey, src.tick, refreshTick]);
  const notesFor = (admissionId: string): NursingNote[] | null => (apiMode ? (boardNotes[admissionId] ?? null) : offlineDb.getNursingNotes(admissionId));

  const openAdmitModal = (presetWardId?: string, presetBedId?: string) => {
    if (!canAdmit) return;
    const targetWardId = presetWardId || wards[0]?.id || '';
    setAdmitWardId(targetWardId);
    const wardAvailable = beds.filter((b) => b.wardId === targetWardId && b.status === 'available');
    const bed = presetBedId || wardAvailable[0]?.id || '';
    setAdmitBedId(bed);
    setAdmitBaseline(JSON.stringify([admitPatientId, targetWardId, bed, admitDiagnosis, admitClinician]));
    admitFe.clearAll();
    setIsAdmitModalOpen(true);
  };

  const handleConfirmAdmission = async (e: React.FormEvent) => {
    e.preventDefault();
    if (busy) return;
    const pat = patients.find((p) => p.id === admitPatientId);
    if (!admitFe.validate({
      admitPatientId: pat ? null : requiredMsg(language),
      admitBedId: admitBedId ? null : tr('Choose an available bed.', 'Aucun lit disponible choisi.'),
      admitDiagnosis: admitDiagnosis.trim() ? null : requiredMsg(language),
    }) || !pat) return;

    const targetBed = beds.find((b) => b.id === admitBedId);
    const done = () => {
      setIsAdmitModalOpen(false); setAdmitPatientId(''); setAdmitDiagnosis('');
      triggerRefresh(tr(`Admitted ${pat.fullName} to bed ${targetBed?.label || admitBedId}.`, `${pat.fullName} admis au lit ${targetBed?.label || admitBedId}.`));
    };
    if (apiMode) {
      setBusy(true);
      try {
        await src.admit({ patientId: pat.id, wardId: admitWardId, bedId: admitBedId, provisionalDiagnosis: admitDiagnosis.trim(), admittedBy: admitClinician.trim() });
        done();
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
      admittedBy: admitClinician.trim(),
      provisionalDiagnosis: admitDiagnosis.trim(),
    });
    done();
  };

  // Live NEWS2 from what the nurse has typed (null until every parameter is entered).
  const roundInputs = news2InputsFrom({
    respiratoryRate: roundRr, spO2Percent: roundSpo2, onSupplementalO2: roundO2 || null, systolicBp: roundSystolic, heartRate: roundHr, temperatureC: roundTemp, avpu: roundAvpu || null,
  });
  const liveNews2 = roundInputs ? computeNews2(roundInputs) : null;
  const roundPatientAge = activeRoundsAdmission ? patients.find((p) => p.id === activeRoundsAdmission.patientId)?.age : undefined;
  const news2Applies = roundPatientAge === undefined || roundPatientAge >= 18;

  const handleSaveNursingRound = async (e: React.FormEvent) => {
    e.preventDefault();
    if (busy || !activeRoundsAdmission) return;
    if (!roundFe.validate(roundErrors()) || !roundInputs) return;
    const local = computeNews2(roundInputs);
    const adm = activeRoundsAdmission;

    let server: News2Result | null = null;
    setServerNews2(null); setNews2Notice(null);
    if (apiMode && news2Applies && roundPatientAge !== undefined) {
      try {
        server = await src.evaluateNews2({
          ageYears: roundPatientAge,
          respiratoryRate: roundInputs.respiratoryRate, spo2Pct: roundInputs.spO2Percent, spo2Scale: 'SCALE_1', onSupplementalO2: roundInputs.onSupplementalO2,
          systolicBp: roundInputs.systolicBp, heartRate: roundInputs.heartRate, temperatureCelsius: roundInputs.temperatureC,
          // The server request has no "C" (new confusion); it scores 3 exactly like V in RCP NEWS2. The evaluation is stateless; the note keeps "C".
          avpu: roundInputs.avpu === 'C' ? 'V' : roundInputs.avpu,
        });
        setServerNews2(server);
      } catch (err) {
        setNews2Notice(`${tr('The server could not calculate NEWS2; the score below is from this device', 'Le serveur n’a pas pu calculer le NEWS2 ; le score ci-dessous vient de cet appareil')}: ${errorMessage(err)}`);
      }
    } else if (apiMode && roundPatientAge === undefined) {
      setNews2Notice(tr('Patient age unknown: NEWS2 calculated on this device only.', 'Âge du patient inconnu : NEWS2 calculé sur cet appareil seulement.'));
    }

    const vitals: Record<string, number | string | boolean> = {
      systolicBp: Number(roundSystolic), heartRate: Number(roundHr), respiratoryRate: Number(roundRr), temperatureC: Number(roundTemp), spO2Percent: Number(roundSpo2),
      onSupplementalO2: roundO2 === 'yes', avpu: roundAvpu,
    };
    if (roundDiastolic.trim()) vitals.diastolicBp = Number(roundDiastolic);
    if (roundO2 === 'yes' && roundO2Flow.trim()) vitals.o2FlowLPerMin = Number(roundO2Flow);
    if (roundPain.trim()) vitals.painScore = Number(roundPain);
    if (news2Applies) { vitals.news2Score = server?.score ?? local.total; vitals.news2Source = server ? 'server' : 'device'; }

    if (apiMode) {
      setBusy(true);
      try {
        await src.addNote(adm.id, { nurseName: signedInName, vitals, observation: roundObservation.trim(), interventions: roundInterventions.trim() });
        resetRound(); roundFe.clearAll();
        setApiNotes(await src.loadNotes(adm.id));
        triggerRefresh(tr(`Nursing round saved for ${adm.patientName}.`, `Tour infirmier enregistré pour ${adm.patientName}.`));
      } catch (err) {
        setWriteError(`${tr('Nursing round not saved', 'Tour non enregistré')}: ${errorMessage(err)}`);
      } finally { setBusy(false); }
      return;
    }

    offlineDb.addNursingNote({
      admissionId: adm.id,
      nurseName: signedInName,
      vitals: vitals as unknown as VitalSigns,
      observation: roundObservation.trim(),
      interventions: roundInterventions.trim(),
    });
    resetRound(); roundFe.clearAll();
    triggerRefresh(tr(`Nursing round saved for ${adm.patientName}.`, `Tour infirmier enregistré pour ${adm.patientName}.`));
  };

  const handleConfirmDischarge = async (e: React.FormEvent) => {
    e.preventDefault();
    if (busy || !dischargingAdmission) return;
    if (!dischargeFe.validate({ dischargeSummary: dischargeSummary.trim() ? null : requiredMsg(language) })) return;

    if (apiMode) {
      // Auto-billing uses client-side tariffs: refused in API mode, invoices come from the revenue module.
      setBusy(true);
      try {
        await src.discharge(dischargingAdmission.id, dischargeSummary.trim());
        const name = dischargingAdmission.patientName;
        if (activeRoundsAdmission?.id === dischargingAdmission.id) setActiveRoundsAdmission(null);
        setDischargingAdmission(null); setDischargeSummary('');
        triggerRefresh(tr(`Discharged ${name}. The bed is now marked for cleaning. No invoice was generated: create it in Billing.`, `Sortie de ${name} enregistrée. Le lit est à nettoyer. Aucune facture n'a été créée : créez-la dans Facturation.`));
      } catch (err) {
        if (isStructuredDischargeRequired(err) && canStructuredDischarge) {
          // The clinic's bed controls are ON: the server wants the signed structured summary. Move to it (the plain summary is not reused as clinical text).
          const adm = dischargingAdmission;
          dischargeFe.clearAll(); setDischargeSummary(''); setDischargingAdmission(null);
          setStructuredAdmission({ adm, notice: tr('The server refused the plain discharge: this clinic uses bed controls, so the patient leaves with a signed structured summary. Every section is required; write "none" when there is nothing to record.',
            'Le serveur a refusé la sortie simple : cette clinique utilise le contrôle des lits, le patient sort donc avec un résumé structuré et signé. Chaque rubrique est obligatoire ; écrivez « aucun » quand il n’y a rien à noter.') });
        } else {
          setWriteError(`${tr('Discharge failed', 'Échec de la sortie')}: ${errorMessage(err)}`);
        }
      } finally { setBusy(false); }
      return;
    }

    offlineDb.dischargePatient(dischargingAdmission.id, dischargeSummary.trim());
    const name = dischargingAdmission.patientName;
    const targetBed = beds.find((b) => b.id === dischargingAdmission.bedId);

    let billingMsg = '';
    if (autoBillDischarge) {
      const days = Math.max(1, Number(dischargeBedDays) || 1);
      const targetWard = wards.find((w) => w.id === dischargingAdmission.wardId);
      const bedTariff = priceBook.entries.find((x) => x.id === dischargeBedTariffId);
      const extraTariff = priceBook.entries.find((x) => x.id === dischargeExtraTariffId);
      if (!bedTariff) {
        setDischargingAdmission(null); setDischargeSummary('');
        triggerRefresh(tr('Discharged without an invoice: no bed price was chosen. Set the bed price per day in Prices, then bill from Billing.', 'Sortie sans facture : aucun prix de lit choisi. Définissez le prix du lit par jour dans Prix, puis facturez depuis Facturation.'));
        return;
      }
      const lines: InvoiceLine[] = [
        {
          id: `ln-ward-${Date.now()}-1`,
          description: tr(
            `${bedTariff.name} (${days} day${days > 1 ? 's' : ''} in ${targetWard?.name || 'ward'}, bed ${targetBed?.label || ''})`,
            `${bedTariff.name} (${days} jour${days > 1 ? 's' : ''} en ${targetWard?.name || 'service'}, lit ${targetBed?.label || ''})`,
          ),
          category: 'bed',
          quantity: days,
          unitPrice: bedTariff.priceXaf,
          total: days * bedTariff.priceXaf,
        },
        ...(extraTariff ? [{
          id: `ln-ward-${Date.now()}-2`,
          description: tr(`${extraTariff.name} (${days} days)`, `${extraTariff.name} (${days} jours)`),
          category: 'ward' as const,
          quantity: days,
          unitPrice: extraTariff.priceXaf,
          total: days * extraTariff.priceXaf,
        }] : []),
      ];
      const subtotal = lines.reduce((acc, ln) => acc + ln.total, 0);

      const activePolicy = offlineDb.getInsurancePolicies().find((pol) => pol.patientId === dischargingAdmission.patientId && pol.status === 'active');
      const coveragePct = activePolicy ? (activePolicy.coverageLevel === 'VIP' ? 90 : activePolicy.coverageLevel === 'Premium' ? 80 : 70) : 0;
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

    setDischargingAdmission(null); setDischargeSummary('');
    if (activeRoundsAdmission?.id === dischargingAdmission.id) setActiveRoundsAdmission(null);
    triggerRefresh(`${tr(`Discharged ${name}. The bed is now marked for cleaning.`, `Sortie de ${name} enregistrée. Le lit est à nettoyer.`)}${billingMsg}`);
  };

  const handleSanitizeBed = async (bed: BedType) => {
    setCleanBed(null);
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

  const openMar = (patientId: string) => (onOpenMar ? onOpenMar(patientId) : setMarPatientId(patientId));
  const structuredMode = apiMode && src.bedControls === 'on';
  const canDischargeHere = structuredMode ? canStructuredDischarge : canDischarge;
  const startDischarge = (adm: InpatientAdmission) => (structuredMode ? setStructuredAdmission({ adm, notice: null }) : setDischargingAdmission(adm));
  const wardCategoryOf = (wardId: string) => wards.find((w) => w.id === wardId)?.category;

  const activeAdmissionNotes: NursingNote[] = useMemo(() => {
    if (!activeRoundsAdmission) return [];
    if (apiMode) return apiNotes;
    return offlineDb.getNursingNotes(activeRoundsAdmission.id);
  }, [activeRoundsAdmission, refreshTick, apiMode, apiNotes]);

  React.useEffect(() => {
    if (!apiMode || !activeRoundsAdmission) { setApiNotes([]); return; }
    let live = true;
    setNotesLoading(true);
    src.loadNotes(activeRoundsAdmission.id).then(
      (n) => { if (live) { setApiNotes(n); setNotesLoading(false); } },
      (err) => { if (live) { setNotesLoading(false); setWriteError(`${tr('Could not load nursing notes', 'Impossible de charger les notes infirmières')}: ${errorMessage(err)}`); } },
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

  const vitalFields: Array<{ key: VitalKey; label: string; value: string; set: (v: string) => void; required: boolean }> = [
    { key: 'respiratoryRate', label: tr('Respiratory rate', 'Fréquence respiratoire'), value: roundRr, set: setRoundRr, required: true },
    { key: 'spO2Percent', label: 'SpO2', value: roundSpo2, set: setRoundSpo2, required: true },
    { key: 'systolicBp', label: tr('Systolic', 'Systolique'), value: roundSystolic, set: setRoundSystolic, required: true },
    { key: 'diastolicBp', label: tr('Diastolic', 'Diastolique'), value: roundDiastolic, set: setRoundDiastolic, required: false },
    { key: 'heartRate', label: tr('Heart rate', 'Pouls'), value: roundHr, set: setRoundHr, required: true },
    { key: 'temperatureC', label: tr('Temperature', 'Température'), value: roundTemp, set: setRoundTemp, required: true },
  ];

  const fieldCls = `${controlCls} min-h-10`;
  const bedLabelOf = (id: string) => beds.find((b) => b.id === id)?.label ?? '—';

  return (
    <Page>
      <PageHeader
        title={tr('Wards and admissions', 'Services et admissions')}
        subtitle={tr('Beds, admissions, nursing rounds and discharges.', 'Lits, admissions, tours infirmiers et sorties.')}
        actions={canAdmit ? (
          <Button onClick={() => openAdmitModal()}>
            <Plus className="w-4 h-4" aria-hidden="true" />
            {tr('Admit patient', 'Admettre un patient')}
          </Button>
        ) : undefined}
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

      <StatGrid>
        <StatTile label={tr('Beds occupied', 'Lits occupés')} value={occupiedBedCount} hint={tr(`of ${beds.length} beds`, `sur ${beds.length} lits`)} />
        <StatTile label={tr('Beds free', 'Lits libres')} value={freeBedCount} />
        <StatTile label={tr('Admitted today', "Admis aujourd'hui")} value={admittedTodayCount} hint={tr(`${activeAdmissions.length} inpatients now`, `${activeAdmissions.length} hospitalisés`)} />
        <StatTile label={tr('Intensive care', 'Soins intensifs')} value={icuOccupiedCount} hint={tr('beds occupied', 'lits occupés')} />
        <StatTile label={tr('Beds to clean', 'Lits à nettoyer')} value={cleaningBedCount} tone={cleaningBedCount > 0 ? 'warn' : 'neutral'} />
      </StatGrid>

      <CensusNotice src={src} language={language} canSign={canSignCensus} onSigned={(m) => triggerRefresh(m)} />
      <AdmissionRequestsPanel src={src} wards={wards} beds={beds} language={language} canAssign={canAssignBed} onAdmitted={(m) => triggerRefresh(m)} />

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
        {canAdmit && (
          <div className="flex flex-wrap items-center gap-2 rounded-xl border border-slate-200/80 bg-white/60 px-3 py-2">
            <span className="text-sm text-slate-700">
              <span className="font-semibold text-slate-900">{tr('Quick admission', 'Admission rapide')}</span>
              {' · '}{tr('choose a free bed, or', 'choisissez un lit libre, ou')}
            </span>
            <Button size="sm" onClick={() => openAdmitModal()}>{tr('Open admission form', "Ouvrir le formulaire d'admission")}</Button>
          </div>
        )}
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
                const notes = admission ? notesFor(admission.id) : null;
                const notesCount = notes?.length ?? 0;
                const latestNote = notes && notes.length ? [...notes].sort((a, b) => b.timestamp.localeCompare(a.timestamp))[0] : null;
                const latestNews2 = latestNote ? news2OfVitals(latestNote.vitals as Record<string, unknown> | undefined) : null;
                const isOccupied = bed.status === 'occupied';
                const isFree = bed.status === 'available';
                const isCleaning = bed.status === 'cleaning';
                const primary: (() => void) | null =
                  isOccupied && admission ? () => openRounds(admission)
                    : isFree && canAdmit ? () => openAdmitModal(ward.id, bed.id)
                      : isCleaning && canClean ? () => setCleanBed(bed)
                        : null;
                const primaryLabel = isOccupied && admission ? tr(`Open nursing rounds for ${admission.patientName}, bed ${bed.label}`, `Ouvrir les tours de ${admission.patientName}, lit ${bed.label}`)
                  : isFree ? tr(`Admit a patient to bed ${bed.label}`, `Admettre un patient au lit ${bed.label}`)
                    : tr(`Mark bed ${bed.label} clean`, `Marquer le lit ${bed.label} propre`);
                const content = (
                  <>
                    <span className="flex items-center justify-between gap-2">
                      <span className="text-sm font-semibold text-slate-900 truncate">{bed.label}</span>
                      <span className="flex items-center gap-1">
                        {latestNews2 !== null && <Badge tone={news2Tone(latestNews2)}>NEWS2 {latestNews2}</Badge>}
                        <Badge tone={isOccupied ? 'info' : isFree ? 'ok' : 'warn'}>
                          {isOccupied ? tr('Occupied', 'Occupé') : isFree ? tr('Available', 'Disponible') : tr('To clean', 'À nettoyer')}
                        </Badge>
                      </span>
                    </span>
                    {isOccupied && admission ? (
                      <span className="block min-w-0 flex-1">
                        <span className="block text-base font-semibold text-slate-900 truncate" title={admission.patientName}>{admission.patientName}</span>
                        <span className="block text-sm text-slate-600 line-clamp-2">{admission.provisionalDiagnosis}</span>
                        <span className="mt-1 block text-xs text-slate-500 truncate">
                          {admission.admittedBy}
                          {notes === null
                            ? null
                            : <> · {tr(`${notesCount} round${notesCount === 1 ? '' : 's'}`, `${notesCount} tour${notesCount === 1 ? '' : 's'}`)}</>}
                        </span>
                      </span>
                    ) : (
                      <span className="block flex-1 text-base text-slate-500">
                        {isOccupied ? tr('Occupied', 'Occupé') : isFree ? tr('Free', 'Libre') : tr('Waiting for cleaning', 'En attente de nettoyage')}
                      </span>
                    )}
                  </>
                );

                return (
                  <div key={bed.id} data-testid={`bed-${bed.id}`} className="min-w-0 rounded-xl border border-slate-200/70 bg-white/60 p-4 flex flex-col gap-3 transition-colors hover:border-teal-700 focus-within:border-teal-700">
                    {primary ? (
                      <button type="button" onClick={primary} aria-label={primaryLabel} className="text-left flex flex-col gap-3 flex-1 min-w-0 rounded-lg cursor-pointer focus:outline-none focus-visible:ring-2 focus-visible:ring-teal-700 focus-visible:ring-offset-2">
                        {content}
                      </button>
                    ) : (
                      <div className="flex flex-col gap-3 flex-1 min-w-0">{content}</div>
                    )}

                    <div className="flex flex-wrap items-center gap-2">
                      {isOccupied && admission ? (
                        <>
                          <Button size="sm" tone="plain" onClick={() => openRounds(admission)}>{tr('Rounds', 'Tours')}</Button>
                          {emarOn && <Button size="sm" tone="plain" onClick={() => openMar(admission.patientId)}>{tr('Medication record', 'Médicaments')}</Button>}
                          {onSelectPatientForConsult && (
                            <Button size="sm" tone="plain" onClick={() => onSelectPatientForConsult(admission.patientId)}>{tr('Consult', 'Consulter')}</Button>
                          )}
                          {canWriteReview && <Button size="sm" tone="plain" onClick={() => openRounds(admission, 'review')}>{tr('Doctor’s review', 'Visite médicale')}</Button>}
                          {canOrderDiagnostics && <Button size="sm" tone="plain" onClick={() => openRounds(admission, 'orders')}>{tr('Order lab/imaging', 'Demander analyse/imagerie')}</Button>}
                          {canTransfer && <Button size="sm" tone="plain" onClick={() => setTransferAdmission(admission)}>{tr('Transfer bed', 'Changer de lit')}</Button>}
                          {canDischargeHere && <Button size="sm" tone="plain" onClick={() => startDischarge(admission)}>{tr('Discharge', 'Sortie')}</Button>}
                        </>
                      ) : isFree && canAdmit ? (
                        <Button size="sm" tone="plain" onClick={() => openAdmitModal(ward.id, bed.id)}>{tr('Admit', 'Admettre')}</Button>
                      ) : isCleaning && canClean ? (
                        <Button size="sm" tone="plain" onClick={() => setCleanBed(bed)}>{tr('Mark clean', 'Marquer propre')}</Button>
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
                {structuredMode && <th><span className="sr-only">{tr('Discharge summary', 'Résumé de sortie')}</span></th>}
              </tr>
            </thead>
            <tbody>
              {dischargePg.pageItems.map((adm) => (
                <tr key={adm.id} className="align-top">
                  <td className="font-medium text-slate-900 whitespace-nowrap">{adm.patientName}</td>
                  <td className="text-slate-700 min-w-48">{adm.provisionalDiagnosis}</td>
                  <td className="text-slate-600 min-w-56 whitespace-pre-line">{adm.summary || '—'}</td>
                  <td className="text-slate-600 whitespace-nowrap tabular-nums">
                    {tr('Discharged', 'Sorti le')}{' '}
                    {adm.dischargeDate ? new Date(adm.dischargeDate).toLocaleDateString() : tr('today', "aujourd'hui")}
                  </td>
                  {structuredMode && (
                    <td className="text-right">
                      <Button size="sm" tone="plain" onClick={() => setSummaryAdmission(adm)}>{tr('Discharge summary', 'Résumé de sortie')}<span className="sr-only"> {adm.patientName}</span></Button>
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </Table>
          <Pagination {...dischargePg.bar} language={language} />
        </Panel>
      )}

      {/* Specialty tools (each renders nothing unless its own tenant flag is ON): below the ward board, collapsed by default. */}
      {(paedOn || oncoOn) && (
        <details className="group rounded-2xl border border-slate-200/80 bg-white/60" data-testid="ward-specialty-tools">
          <summary className="cursor-pointer list-none flex items-center justify-between gap-2 px-4 py-3 text-sm font-semibold text-slate-900">
            {tr('Specialty tools: paediatrics and oncology', 'Outils de spécialité : pédiatrie et oncologie')}
            <ChevronDown className="w-4 h-4 transition-transform group-open:rotate-180" aria-hidden="true" />
          </summary>
          <div className="space-y-4 p-4 pt-0">
            <PaediatricsPanel language={language} />
            <OncologyPanel language={language} />
          </div>
        </details>
      )}

      {/* Dialog: admit a patient (clinicians only) */}
      {isAdmitModalOpen && canAdmit && (
        <Dialog title={tr('Admit patient', 'Admettre un patient')} onClose={closeAdmit} closeLabel={tr('Close', 'Fermer')}>
          <form noValidate onSubmit={handleConfirmAdmission} className="space-y-4">
            <FormField label={tr('Patient', 'Patient')} required>
              {(p) => (
                <>
                  <PatientSearchSelect
                    patients={patients}
                    value={admitPatientId}
                    onChange={(id) => { setAdmitPatientId(id); admitFe.clearField('admitPatientId'); }}
                    language={language}
                    selectProps={{ ...p, ...admitFe.fieldProps('admitPatientId'), required: true }}
                  />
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
                    onChange={(e) => { if (e.target.value) { setAdmitDiagnosis(e.target.value); admitFe.clearField('admitDiagnosis'); } }}
                    value=""
                    className={fieldCls}
                  >
                    <option value="">{tr('Choose a common diagnosis', 'Choisir un diagnostic fréquent')}</option>
                    {diagnoses.map((d) => (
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

            <p className="text-sm text-slate-700" data-testid="admitted-by">
              {tr('Admitting clinician', 'Clinicien admettant')}: <span className="font-medium text-slate-900">{admitClinician || tr('the signed-in user', 'l’utilisateur connecté')}</span>
            </p>

            <div className="flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={closeAdmit}>{tr('Cancel', 'Annuler')}</Button>
              <Button type="submit" busy={busy}>
                {busy ? savingLabel(language) : tr('Confirm bed assignment', "Confirmer l'attribution du lit")}
              </Button>
            </div>
          </form>
        </Dialog>
      )}

      {/* Dialog: nursing rounds, observation chart, fluid balance and care plan for one admission */}
      {activeRoundsAdmission && (
        <Dialog
          wide
          title={activeRoundsAdmission.patientName}
          subtitle={`${tr('Bed', 'Lit')} ${bedLabelOf(activeRoundsAdmission.bedId)} · ${activeRoundsAdmission.provisionalDiagnosis}`}
          onClose={closeRounds}
          closeLabel={tr('Close', 'Fermer')}
          testId="rounds-dialog"
        >
          <div className="flex flex-wrap items-center justify-between gap-2 -mt-2 mb-4">
            <p className="text-sm text-slate-600">
              {tr('Admitted by', 'Admis par')} {activeRoundsAdmission.admittedBy}, {new Date(activeRoundsAdmission.admittedAt).toLocaleString()}
            </p>
            <div className="flex flex-wrap gap-2">
              {emarOn && <Button size="sm" tone="plain" onClick={() => { const pid = activeRoundsAdmission.patientId; if (!onOpenMar || closeRounds()) openMar(pid); }}>{tr('Medication record', 'Médicaments')}</Button>}
              {canTransfer && <Button size="sm" tone="plain" onClick={() => setTransferAdmission(activeRoundsAdmission)}>{tr('Transfer bed', 'Changer de lit')}</Button>}
              {canDischargeHere && <Button size="sm" tone="plain" onClick={() => { const adm = activeRoundsAdmission; if (closeRounds()) startDischarge(adm); }}>{tr('Discharge', 'Sortie')}</Button>}
              {onSelectPatientForConsult && (
                <Button size="sm" tone="plain" onClick={() => { const patId = activeRoundsAdmission.patientId; if (!closeRounds()) return; onSelectPatientForConsult(patId); }}>
                  {tr('Open consultation', 'Ouvrir la consultation')}
                </Button>
              )}
            </div>
          </div>
          <Segmented
            label={tr('Nursing record', 'Dossier infirmier')}
            value={roundTab}
            onChange={setRoundTab}
            className="mb-4"
            options={[
              { value: 'round', label: tr('New round', 'Nouveau tour') },
              { value: 'chart', label: tr('Observation chart', 'Surveillance'), count: activeAdmissionNotes.length },
              { value: 'fluids', label: tr('Fluid balance', 'Bilan hydrique') },
              { value: 'careplan', label: tr('Care plan', 'Plan de soins') },
              ...(canReadReview ? [{ value: 'review' as const, label: tr('Doctor’s review', 'Visite médicale') }] : []),
              ...(canOrderDiagnostics ? [{ value: 'orders' as const, label: tr('Order lab/imaging', 'Demander analyse/imagerie') }] : []),
              ...(canIcuFlowsheet && wardCategoryOf(activeRoundsAdmission.wardId) === 'icu' ? [{ value: 'icu' as const, label: tr('ICU flowsheet', 'Feuille de réanimation') }] : []),
            ]}
          />

          {roundTab === 'round' && (
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              <form noValidate onSubmit={handleSaveNursingRound} className="space-y-4 min-w-0">
                {!canNurse && <p className="text-sm text-amber-800">{tr('Your role cannot record nursing rounds.', 'Votre rôle ne permet pas d’enregistrer des tours infirmiers.')}</p>}
                <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
                  {vitalFields.map((f) => {
                    const warning = vitalProblem(f.key, f.value, language);
                    return (
                      <FormField key={f.key} label={`${f.label} (${VITAL_PLAUSIBILITY[f.key].unit})`} required={f.required}>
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
                  <FormField label={tr('Supplemental oxygen', 'Oxygène d’appoint')} required>
                    {(p) => (
                      <>
                        <select {...p} {...roundFe.fieldProps('roundO2')} value={roundO2} onChange={(e) => { setRoundO2(e.target.value as '' | 'yes' | 'no'); roundFe.clearField('roundO2'); }} className={fieldCls}>
                          <option value="">{tr('Choose', 'Choisir')}</option>
                          <option value="no">{tr('No (room air)', 'Non (air ambiant)')}</option>
                          <option value="yes">{tr('Yes', 'Oui')}</option>
                        </select>
                        <roundFe.ErrorFor name="roundO2" />
                      </>
                    )}
                  </FormField>
                  {roundO2 === 'yes' && (
                    <FormField label={tr('Oxygen flow (L/min)', 'Débit d’oxygène (L/min)')}>
                      {(p) => (
                        <>
                          <input {...p} {...roundFe.fieldProps('roundO2Flow')} type="number" inputMode="decimal" min={0} max={60} step={0.5} value={roundO2Flow} onChange={(e) => { setRoundO2Flow(e.target.value); roundFe.clearField('roundO2Flow'); }} className={`${fieldCls} tabular-nums`} />
                          <roundFe.ErrorFor name="roundO2Flow" />
                        </>
                      )}
                    </FormField>
                  )}
                  <FormField label={tr('Consciousness (ACVPU)', 'Conscience (ACVPU)')} required>
                    {(p) => (
                      <>
                        <select {...p} {...roundFe.fieldProps('roundAvpu')} value={roundAvpu} onChange={(e) => { setRoundAvpu(e.target.value as '' | Avpu); roundFe.clearField('roundAvpu'); }} className={fieldCls}>
                          <option value="">{tr('Choose', 'Choisir')}</option>
                          {AVPU_VALUES.map((v) => <option key={v} value={v}>{v}: {news2Label(language, v)}</option>)}
                        </select>
                        <roundFe.ErrorFor name="roundAvpu" />
                      </>
                    )}
                  </FormField>
                  <FormField label={tr('Pain score (0-10)', 'Douleur (0-10)')}>
                    {(p) => (
                      <>
                        <input {...p} {...roundFe.fieldProps('roundPain')} type="number" inputMode="numeric" min={0} max={10} step={1} value={roundPain} onChange={(e) => { setRoundPain(e.target.value); roundFe.clearField('roundPain'); }} className={`${fieldCls} tabular-nums`} />
                        <roundFe.ErrorFor name="roundPain" />
                      </>
                    )}
                  </FormField>
                </div>

                {!news2Applies ? (
                  <div className="text-sm text-slate-600 space-y-2">
                    <p>{tr('NEWS2 applies to adults (18 and over). A paediatric early-warning score (PEWS) is not available yet: assess this child against your paediatric escalation policy.',
                      'Le NEWS2 s’applique aux adultes (18 ans et plus). Le score d’alerte pédiatrique (PEWS) n’est pas encore disponible : évaluez cet enfant selon votre procédure d’escalade pédiatrique.')}</p>
                    {onOpenPaediatrics && (
                      <Button size="sm" tone="plain" onClick={() => { const pid = activeRoundsAdmission.patientId; if (closeRounds()) onOpenPaediatrics(pid); }}>{tr('Open paediatrics', 'Ouvrir la pédiatrie')}</Button>
                    )}
                  </div>
                ) : serverNews2 ? (
                  <EscalationBanner language={language} score={serverNews2.score} escalation={serverNews2.triggerCode === 'HIGH' ? 'emergency' : serverNews2.triggerCode === 'LOW' ? 'none' : 'urgent'} source="server" server={serverNews2} />
                ) : liveNews2 ? (
                  <EscalationBanner language={language} score={liveNews2.total} escalation={liveNews2.escalation} source="device" />
                ) : (
                  <p className="text-sm text-slate-600">{tr('NEWS2 appears when every observation above is entered.', 'Le NEWS2 s’affiche quand toutes les observations ci-dessus sont saisies.')}</p>
                )}
                {news2Notice && <p role="status" className="text-sm text-amber-800">{news2Notice}</p>}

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

                <p className="text-xs text-slate-600">{tr('Recorded by', 'Enregistré par')} {signedInName || tr('the signed-in user', 'l’utilisateur connecté')}</p>
                <div className="flex flex-wrap justify-end gap-2 pt-2">
                  <Button type="submit" busy={busy} disabled={!canNurse}>
                    {busy ? savingLabel(language) : tr('Save nursing round', 'Enregistrer le tour')}
                  </Button>
                </div>
              </form>

              <div className="space-y-3 min-w-0 lg:border-l lg:border-slate-200/70 lg:pl-6">
                <h3 className="text-sm font-semibold text-slate-900">
                  {tr(`Previous rounds (${activeAdmissionNotes.length})`, `Tours précédents (${activeAdmissionNotes.length})`)}
                </h3>
                {activeAdmissionNotes.length === 0 ? (
                  <p className="text-sm text-slate-500">{notesLoading ? tr('Loading…', 'Chargement…') : tr('No rounds recorded yet.', 'Aucun tour enregistré.')}</p>
                ) : (
                  <ul className="divide-y divide-slate-200/70">
                    {notesPg.pageItems.map((note) => {
                      const v = (note.vitals ?? {}) as Record<string, unknown>;
                      const score = news2OfVitals(v);
                      return (
                        <li key={note.id} className="py-3 first:pt-0 space-y-1 text-sm">
                          <div className="flex flex-wrap items-baseline justify-between gap-x-3">
                            <span className="font-medium text-slate-900">{note.nurseName || tr('Unknown author', 'Auteur inconnu')}</span>
                            <span className="text-xs text-slate-500 tabular-nums">
                              {new Date(note.timestamp).toLocaleString([], { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' })}
                            </span>
                          </div>
                          {note.vitals && (
                            <p className="text-xs text-slate-600 tabular-nums">
                              {[
                                v.respiratoryRate != null && `${tr('RR', 'FR')} ${v.respiratoryRate}`,
                                v.spO2Percent != null && `SpO2 ${v.spO2Percent}%${v.onSupplementalO2 === true ? ' (O2)' : ''}`,
                                v.systolicBp != null && `${tr('BP', 'TA')} ${v.systolicBp}${v.diastolicBp != null ? `/${v.diastolicBp}` : ''}`,
                                v.heartRate != null && `${tr('HR', 'FC')} ${v.heartRate}`,
                                v.temperatureC != null && `${v.temperatureC} °C`,
                                typeof v.avpu === 'string' && `AVPU ${v.avpu}`,
                                v.painScore != null && `${tr('Pain', 'Douleur')} ${v.painScore}/10`,
                                score !== null && `NEWS2 ${score}`,
                              ].filter(Boolean).join(' · ')}
                            </p>
                          )}
                          <p className="text-slate-800">{note.observation}</p>
                          {note.interventions && <p className="text-xs text-slate-600">{tr('Care', 'Soins')}: {note.interventions}</p>}
                        </li>
                      );
                    })}
                  </ul>
                )}
                <Pagination {...notesPg.bar} language={language} />
              </div>
            </div>
          )}
          {roundTab === 'chart' && <ObservationChart notes={activeAdmissionNotes} language={language} loading={notesLoading && activeAdmissionNotes.length === 0} />}
          {roundTab === 'fluids' && <FluidBalancePanel src={src} admission={activeRoundsAdmission} language={language} canWrite={canNurse} />}
          {roundTab === 'careplan' && <CarePlanPanel src={src} admission={activeRoundsAdmission} language={language} canWrite={canNurse} />}
          {roundTab === 'review' && canReadReview && <DoctorReviewPanel admission={activeRoundsAdmission} language={language} canWrite={canWriteReview} onDirtyChange={setReviewDirty} />}
          {roundTab === 'orders' && canOrderDiagnostics && (
            <BedOrdersPanel admission={activeRoundsAdmission} clinicNumber={patients.find((p) => p.id === activeRoundsAdmission.patientId)?.clinicNumber} language={language} requestedBy={signedInName} />
          )}
          {roundTab === 'icu' && canIcuFlowsheet && <IcuFlowsheetPanel src={src} admission={activeRoundsAdmission} bedLabel={bedLabelOf(activeRoundsAdmission.bedId)} language={language} canWrite={canIcuFlowsheet} />}
        </Dialog>
      )}

      {/* Dialog: confirm a bed is clean (clinicians only) */}
      {cleanBed && canClean && (
        <Dialog role="alertdialog" title={tr(`Mark bed ${cleanBed.label} clean?`, `Marquer le lit ${cleanBed.label} propre ?`)} onClose={() => setCleanBed(null)} closeLabel={tr('Close', 'Fermer')} testId="clean-bed-dialog">
          <p className="text-sm text-slate-700">{tr('Confirm that the bed has been cleaned and disinfected. It will become available for a new admission.', 'Confirmez que le lit a été nettoyé et désinfecté. Il deviendra disponible pour une nouvelle admission.')}</p>
          <div className="flex flex-wrap justify-end gap-2 pt-4">
            <Button tone="plain" onClick={() => setCleanBed(null)}>{tr('Cancel', 'Annuler')}</Button>
            <Button onClick={() => handleSanitizeBed(cleanBed)}>{tr('Confirm: bed is clean', 'Confirmer : lit propre')}</Button>
          </div>
        </Dialog>
      )}

      {transferAdmission && canTransfer && (
        <TransferBedDialog
          src={src}
          admission={transferAdmission}
          wards={wards}
          beds={beds}
          language={language}
          onClose={() => setTransferAdmission(null)}
          onDone={(msg) => { setTransferAdmission(null); setActiveRoundsAdmission(null); triggerRefresh(msg); }}
        />
      )}

      {marPatientId && (
        <Dialog wide title={tr('Medication record', 'Dossier des médicaments')} onClose={() => setMarPatientId(null)} closeLabel={tr('Close', 'Fermer')} testId="mar-dialog">
          <MedicationRounds embedded language={language === 'fr' ? 'fr' : 'en'} roles={roles} patientId={marPatientId} />
        </Dialog>
      )}

      {structuredAdmission && canStructuredDischarge && (
        <StructuredDischargeDialog
          src={src}
          admission={structuredAdmission.adm}
          bedLabel={bedLabelOf(structuredAdmission.adm.bedId)}
          language={language}
          signerName={signedInName}
          notice={structuredAdmission.notice}
          onClose={() => setStructuredAdmission(null)}
          onDone={(msg) => { const id = structuredAdmission.adm.id; setStructuredAdmission(null); if (activeRoundsAdmission?.id === id) setActiveRoundsAdmission(null); triggerRefresh(msg); }}
        />
      )}
      {summaryAdmission && <DischargeSummaryDialog src={src} admission={summaryAdmission} language={language} onClose={() => setSummaryAdmission(null)} />}

      {/* Dialog: discharge (admin, clinician) */}
      {dischargingAdmission && canDischarge && (
        <Dialog
          title={tr('Discharge patient', 'Sortie du patient')}
          subtitle={`${dischargingAdmission.patientName} · ${tr('Bed', 'Lit')} ${bedLabelOf(dischargingAdmission.bedId)}`}
          onClose={closeDischarge}
          closeLabel={tr('Close', 'Fermer')}
        >
          <form noValidate onSubmit={handleConfirmDischarge} className="space-y-4">
            <FormField label={tr('Discharge summary and instructions', 'Résumé de sortie et consignes')} required>
              {(p) => (
                <>
                  <textarea
                    rows={5}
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
            {!dischargeSummary.trim() && (
              <Button size="sm" tone="plain" onClick={() => { setDischargeSummary(dischargeTemplate(language)); dischargeFe.clearField('dischargeSummary'); }}>
                {tr('Insert the summary template', 'Insérer le modèle de résumé')}
              </Button>
            )}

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
                    <div className="sm:col-span-2"><UnpricedNotice item={bedDayItem(language)} category="inpatient_bed" language={language} /></div>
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
                        const bed = priceBook.entries.find((x) => x.id === dischargeBedTariffId);
                        if (!bed) return tr('Not priced', 'Sans prix');
                        const extra = priceBook.entries.find((x) => x.id === dischargeExtraTariffId);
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
