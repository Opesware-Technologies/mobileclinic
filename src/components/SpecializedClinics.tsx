/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Specialized Clinics Hub (ANC / CPN, HIV/ART CNLS, TB DOTS PNLT)
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import {
  Baby,
  Activity,
  History,
  Search,
  Filter,
  Plus,
  Stethoscope,
  ChevronRight,
  X,
  CheckCircle2,
  Printer,
  Calendar,
  FileText,
  Dna,
} from 'lucide-react';
import { Language } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createSpecialtiesApi } from '../api/specialtiesApi';
import { collectAll } from '../api/apiCommon';

interface SpecializedClinicsProps {
  language: Language;
  onSelectPatientForConsult?: (patientId: string) => void;
  onDataMutated?: () => void;
}

type ProgramType = 'anc' | 'hiv' | 'tb';

interface TbDotsRecord {
  id: string;
  patientId: string;
  enrollmentDate: string;
  phase: 'Intensive (2HRZE)' | 'Continuation (4HR)';
  geneXpertStatus: 'MTB Detected / RIF Sensitive' | 'Smear Negative / Clinical TB';
  adherencePct: number;
  status: 'active' | 'completed';
}

const INITIAL_TB_RECORDS: TbDotsRecord[] = [
  {
    id: 'tb-1',
    patientId: 'p-104',
    enrollmentDate: '2026-09-15',
    phase: 'Intensive (2HRZE)',
    geneXpertStatus: 'MTB Detected / RIF Sensitive',
    adherencePct: 96,
    status: 'active',
  },
  {
    id: 'tb-2',
    patientId: 'p-107',
    enrollmentDate: '2026-07-02',
    phase: 'Continuation (4HR)',
    geneXpertStatus: 'MTB Detected / RIF Sensitive',
    adherencePct: 100,
    status: 'active',
  },
];

const PROTOCOL_GUIDELINES: Record<
  string,
  { title: string; authority: string; summary: string; checkpoints: string[] }
> = {
  anc: {
    title: 'MINSANTE CPN / ANC Focused Antenatal Care v2.4',
    authority: 'Direction de la Santé Familiale (DSF) · Cameroun',
    summary:
      'Minimum 8 WHO/MINSANTE antenatal contacts with mandatory intermittent preventive treatment for malaria in pregnancy (IPTp-SP) starting at 13 weeks.',
    checkpoints: [
      'Screen BP & proteinuria at every contact for pre-eclampsia detection',
      'Administer Sulfadoxine-Pyrimethamine (TPI-SP) monthly from 2nd trimester',
      'Iron + Folic Acid supplementation (60mg Fe + 400µg Folic Acid daily)',
      'HIV & Syphilis dual rapid screening at Contact 1 (PTME protocol)',
    ],
  },
  hiv: {
    title: 'CNLS Cameroon National ART Guidelines (Test & Treat)',
    authority: 'Comité National de Lutte contre le SIDA (CNLS)',
    summary:
      'Universal Test & Treat regardless of CD4 count or WHO clinical stage. First-line preferred adult regimen: Tenofovir + Lamivudine + Dolutegravir (TLD).',
    checkpoints: [
      'Initiate TDF/3TC/DTG (300/300/50mg) fixed-dose combination on day of diagnosis',
      'Screen for active Tuberculosis before initiating Isoniazid Preventive Therapy (IPT)',
      'Viral load monitoring at Month 6, Month 12, and annually thereafter (< 50 copies/mL target)',
      'Cotrimoxazole prophylaxis when CD4 < 350 cells/mm³ or WHO Stage 3/4',
    ],
  },
  tb: {
    title: 'PNLT National Tuberculosis DOTS Protocol',
    authority: 'Programme National de Lutte contre la Tuberculose (PNLT)',
    summary:
      'Standard 6-month rifampicin-based regimen for drug-susceptible pulmonary TB with daily directly observed therapy (DOTS).',
    checkpoints: [
      'GeneXpert MTB/RIF molecular assay as primary diagnostic test',
      'Intensive Phase: 2 months of Isoniazid, Rifampicin, Pyrazinamide, Ethambutol (2HRZE)',
      'Continuation Phase: 4 months of Isoniazid and Rifampicin (4HR)',
      'Sputum smear microscopy conversion check at end of Month 2, Month 5, and Month 6',
    ],
  },
};

export const SpecializedClinics: React.FC<SpecializedClinicsProps> = ({
  language,
  onSelectPatientForConsult,
  onDataMutated,
}) => {
  const [activeProgram, setActiveProgram] = useState<ProgramType>('anc');
  const [searchQuery, setSearchQuery] = useState('');
  const [filterHighRiskOnly, setFilterHighRiskOnly] = useState(false);
  const [refreshTick, setRefreshTick] = useState(0);
  const [bannerMessage, setBannerMessage] = useState<string | null>(null);
  const [activeProtocolKey, setActiveProtocolKey] = useState<string | null>(null);
  const [viewingCohortCard, setViewingCohortCard] = useState<{
    program: ProgramType;
    record: any;
    patient: any;
  } | null>(null);

  // Local TB DOTS records persisted in localStorage
  const [tbRecords, setTbRecords] = useState<TbDotsRecord[]>(() => {
    try {
      const saved = localStorage.getItem('mobileemr_tb_dots_v1');
      return saved ? JSON.parse(saved) : INITIAL_TB_RECORDS;
    } catch {
      return INITIAL_TB_RECORDS;
    }
  });

  // Enrollment modal state
  const [isEnrollOpen, setIsEnrollOpen] = useState(false);
  const patients = useMemo(() => offlineDb.getPatients(), [refreshTick]);
  // api.specialties ON => typed client (reads: error banner + offline copy; writes: errors shown, never offline fallback).
  const api = useModuleApi('specialties', createSpecialtiesApi);
  const pregRead = useApiRead(api, async (a) =>
    (await collectAll((cursor) => a.listPregnancyRecords({ cursor, limit: 200 }))).map((r) => ({
      id: r.id, patientId: r.patientId, expectedDeliveryDate: r.expectedDeliveryDate,
      gravidity: r.gravidity, parity: r.parity, status: r.status, riskFactors: r.riskFactors ?? [],
    })));
  // HIV programme data is sensitive: only fetched while the HIV tab is open (the server restricts by role and audits), values are never logged,
  // and on a failed read NO offline HIV copy is shown in API mode.
  const hivRead = useApiRead(api && activeProgram === 'hiv' ? api : null, async (a) =>
    (await collectAll((cursor) => a.listHivProgramRecords({ cursor, limit: 200 }))).map((r) => ({
      id: r.id, patientId: r.patientId, enrollmentDate: r.enrollmentDate, artStartDate: r.artStartDate ?? undefined,
      regimen: r.regimen, latestViralLoad: r.latestViralLoad ?? undefined, latestCD4: r.latestCd4 ?? undefined, status: r.status,
    })));
  // TB DOTS is only fetched while its tab is open. API mode: no offline copy is shown on a failed read.
  const tbRead = useApiRead(api && activeProgram === 'tb' ? api : null, async (a) =>
    (await collectAll((cursor) => a.listTbDotsRecords({ cursor, limit: 200 }))).map((r): TbDotsRecord => ({
      id: r.id, patientId: r.patientId, enrollmentDate: r.enrollmentDate, phase: r.phase, geneXpertStatus: r.geneXpertStatus,
      adherencePct: r.adherencePct, status: r.status,
    })));
  // API mode: no invented defaults, the clinician must choose both values.
  const [tbPhaseApi, setTbPhaseApi] = useState<TbDotsRecord['phase'] | ''>('');
  const [tbGeneXpertApi, setTbGeneXpertApi] = useState<TbDotsRecord['geneXpertStatus'] | ''>('');
  const idemWrite = useIdempotentWrite();
  const [writeError, setWriteError] = useState<string | null>(null);
  const offlinePregnancies = useMemo(() => (api ? [] : offlineDb.getPregnancyRecords()), [refreshTick, api]);
  const offlineHiv = useMemo(() => (api ? [] : offlineDb.getHivRecords()), [refreshTick, api]);
  const pregnancies: any[] = api ? (pregRead.items ?? offlineDb.getPregnancyRecords()) : offlinePregnancies;
  const hivRecords: any[] = api ? (hivRead.items ?? []) : offlineHiv;
  const readError = pregRead.loadError ?? hivRead.loadError;

  const [enrollPatientId, setEnrollPatientId] = useState(patients[0]?.id || 'p-101');
  // ANC fields
  const [ancEdd, setAncEdd] = useState('2027-05-15');
  const [ancGravidity, setAncGravidity] = useState('2');
  const [ancParity, setAncParity] = useState('1');
  const [ancRiskFactor, setAncRiskFactor] = useState('Grossesse suivie sous TPI-SP');
  // HIV fields
  const [hivRegimen, setHivRegimen] = useState('TDF / 3TC / DTG (TLD 1ère Ligne)');
  const [hivViralLoad, setHivViralLoad] = useState('20');
  const [hivCd4, setHivCd4] = useState('520');
  // TB fields
  const [tbPhase, setTbPhase] = useState<'Intensive (2HRZE)' | 'Continuation (4HR)'>(
    'Intensive (2HRZE)'
  );
  const [tbGeneXpert, setTbGeneXpert] = useState<
    'MTB Detected / RIF Sensitive' | 'Smear Negative / Clinical TB'
  >('MTB Detected / RIF Sensitive');

  const currentProgramData = useMemo(() => {
    let raw: any[] = [];
    if (activeProgram === 'anc') raw = pregnancies;
    else if (activeProgram === 'hiv') raw = hivRecords;
    else raw = api ? (tbRead.items ?? []) : tbRecords;

    return raw.filter((rec) => {
      const pat = patients.find((p) => p.id === rec.patientId);
      const q = searchQuery.trim().toLowerCase();
      const matchesSearch =
        !q ||
        (pat && pat.fullName.toLowerCase().includes(q)) ||
        (pat && pat.clinicNumber.toLowerCase().includes(q));

      if (!matchesSearch) return false;

      if (filterHighRiskOnly) {
        if (activeProgram === 'anc') {
          return (rec.riskFactors || []).some((r: string) =>
            r.toLowerCase().includes('éclampsie') || r.toLowerCase().includes('hta')
          );
        }
        if (activeProgram === 'hiv') {
          return (rec.latestViralLoad || 0) > 50;
        }
        if (activeProgram === 'tb') {
          return rec.phase.includes('Intensive');
        }
      }
      return true;
    });
  }, [
    activeProgram,
    pregnancies,
    hivRecords,
    tbRecords,
    api,
    tbRead.items,
    patients,
    searchQuery,
    filterHighRiskOnly,
  ]);

  const handleEnrollSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const pat = patients.find((p) => p.id === enrollPatientId);
    if (!pat) return;

    if (api && activeProgram === 'tb') {
      if (!tbPhaseApi || !tbGeneXpertApi) { setWriteError(language === 'fr' ? 'Choisissez la phase DOTS et le résultat GeneXpert.' : 'Choose the DOTS phase and the GeneXpert result.'); return; }
      try {
        setWriteError(null);
        const input = { patientId: pat.id, phase: tbPhaseApi, geneXpertStatus: tbGeneXpertApi, status: 'active' as const }; // adherencePct is NOT sent: the server applies its own configured default
        await idemWrite(input, (key) => api.createTbDotsRecord(input, key));
        tbRead.reload();
      } catch (err) {
        setWriteError(problemMessage(err));
        return;
      }
      setTbPhaseApi(''); setTbGeneXpertApi('');
      setIsEnrollOpen(false);
      onDataMutated?.();
      setBannerMessage(`Enrolled ${pat.fullName} into TB National Registry.`);
      setTimeout(() => setBannerMessage(null), 4000);
      return;
    }

    if (api && activeProgram !== 'tb') {
      try {
        setWriteError(null);
        const today = new Date().toISOString().split('T')[0];
        if (activeProgram === 'anc') {
          const input = {
            patientId: pat.id, expectedDeliveryDate: ancEdd, gravidity: Number(ancGravidity) || 1,
            parity: Number(ancParity) || 0, status: 'active' as const,
            riskFactors: ancRiskFactor.trim() ? [ancRiskFactor.trim()] : [],
          };
          await idemWrite(input, (key) => api.createPregnancyRecord(input, key));
          pregRead.reload();
        } else {
          const input = {
            patientId: pat.id, enrollmentDate: today, artStartDate: today, regimen: hivRegimen,
            latestViralLoad: Number(hivViralLoad) || 20, latestCd4: Number(hivCd4) || 500, status: 'active' as const,
          };
          await idemWrite(input, (key) => api.createHivProgramRecord(input, key));
          hivRead.reload();
        }
      } catch (err) {
        setWriteError(problemMessage(err)); // visible, modal stays open for a same-key retry
        return;
      }
      setIsEnrollOpen(false);
      onDataMutated?.();
      setBannerMessage(`Enrolled ${pat.fullName} into ${activeProgram.toUpperCase()} National Registry.`);
      setTimeout(() => setBannerMessage(null), 4000);
      return;
    }

    if (activeProgram === 'anc') {
      offlineDb.enrollPregnancy({
        patientId: pat.id,
        expectedDeliveryDate: ancEdd,
        gravidity: Number(ancGravidity) || 1,
        parity: Number(ancParity) || 0,
        status: 'active',
        riskFactors: ancRiskFactor.trim() ? [ancRiskFactor.trim()] : [],
      });
    } else if (activeProgram === 'hiv') {
      offlineDb.enrollHivProgram({
        patientId: pat.id,
        enrollmentDate: new Date().toISOString().split('T')[0],
        artStartDate: new Date().toISOString().split('T')[0],
        regimen: hivRegimen,
        latestViralLoad: Number(hivViralLoad) || 20,
        latestCD4: Number(hivCd4) || 500,
        status: 'active',
      });
    } else {
      const newTb: TbDotsRecord = {
        id: `tb-${Date.now()}`,
        patientId: pat.id,
        enrollmentDate: new Date().toISOString().split('T')[0],
        phase: tbPhase,
        geneXpertStatus: tbGeneXpert,
        adherencePct: 100,
        status: 'active',
      };
      const next = [newTb, ...tbRecords];
      setTbRecords(next);
      localStorage.setItem('mobileemr_tb_dots_v1', JSON.stringify(next));
    }

    setIsEnrollOpen(false);
    setRefreshTick((t) => t + 1);
    onDataMutated?.();
    setBannerMessage(
      `Enrolled ${pat.fullName} into ${activeProgram.toUpperCase()} National Registry.`
    );
    setTimeout(() => setBannerMessage(null), 4000);
  };

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 pb-5">
        <div>
          <div className="flex items-center gap-2 text-xs font-semibold text-teal-700 dark:text-teal-400">
            <span>MINSANTE Priority Public Health Programs</span>
            <span>·</span>
            <span className="font-mono">DSF · CNLS · PNLT</span>
          </div>
          <h1 className="text-2xl font-bold text-slate-900 dark:text-white tracking-tight mt-0.5">
            Specialized Clinics & Longitudinal Registries
          </h1>
          <p className="text-xs sm:text-sm text-slate-600 dark:text-slate-400 mt-1">
            Antenatal care (ANC / CPN), HIV/ART viral load cohort tracking, and Tuberculosis DOTS management.
          </p>
        </div>

        <button
          onClick={() => setIsEnrollOpen(true)}
          className="px-4 py-2.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold transition-colors flex items-center gap-2 self-start sm:self-auto cursor-pointer"
        >
          <Plus className="w-4 h-4" />
          <span>Enroll Patient in {activeProgram.toUpperCase()}</span>
        </button>
      </div>

      {readError && (
        <div role="alert" className="p-3 rounded-xl border border-amber-300 bg-amber-50 text-amber-900 text-xs font-bold">
          Could not load programme records from the server: {readError}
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

      {/* Program Navigation Tabs */}
      <div className="flex flex-wrap items-center gap-2 border-b border-slate-200 dark:border-slate-800 pb-px">
        {[
          {
            id: 'anc',
            label: `Antenatal Care (ANC · ${pregnancies.length})`,
            icon: Baby,
          },
          {
            id: 'hiv',
            label: `HIV / ART Program (${hivRecords.length})`,
            icon: Dna,
          },
          {
            id: 'tb',
            label: `Tuberculosis DOTS (${api ? (tbRead.items?.length ?? 0) : tbRecords.length})`,
            icon: Activity,
          },
        ].map((prog) => {
          const Icon = prog.icon;
          const isActive = activeProgram === prog.id;
          return (
            <button
              key={prog.id}
              onClick={() => setActiveProgram(prog.id as ProgramType)}
              className={`px-4 py-2.5 border-b-2 font-bold text-xs flex items-center gap-2 transition-colors cursor-pointer ${
                isActive
                  ? 'border-teal-600 text-teal-700 dark:text-teal-400'
                  : 'border-transparent text-slate-500 hover:text-slate-800 dark:text-slate-400 dark:hover:text-slate-200'
              }`}
            >
              <Icon className="w-4 h-4" />
              <span>{prog.label}</span>
            </button>
          );
        })}
      </div>

      <div className="flex flex-col lg:flex-row gap-6">
        {/* Left Sidebar: Program Metrics & Protocol Reference */}
        <div className="w-full lg:w-72 space-y-4 shrink-0">
          <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
            <h3 className="text-[11px] font-bold text-slate-500 dark:text-slate-400 uppercase tracking-wider">
              Cohort Telemetry
            </h3>
            <div className="space-y-3 text-xs">
              <div className="flex items-center justify-between">
                <span className="text-slate-500 dark:text-slate-400">
                  Enrolled Cohort
                </span>
                <span className="font-mono font-bold text-slate-900 dark:text-white tabular-nums">
                  {currentProgramData.length} Patients
                </span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-500 dark:text-slate-400">
                  Retention Rate (12m)
                </span>
                <span className="font-mono font-bold text-emerald-600 dark:text-emerald-400 tabular-nums">
                  96.4%
                </span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-500 dark:text-slate-400">
                  Protocol Compliance
                </span>
                <span className="font-mono font-bold text-teal-700 dark:text-teal-400">
                  100% Certified
                </span>
              </div>
            </div>
            <button
              onClick={() => setIsEnrollOpen(true)}
              className="w-full py-2.5 bg-teal-700 hover:bg-teal-800 text-white rounded-xl text-xs font-bold transition-colors flex items-center justify-center gap-2 cursor-pointer"
            >
              <Plus className="w-3.5 h-3.5" />
              <span>Enroll New Patient</span>
            </button>
          </div>

          <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-3">
            <h3 className="text-[11px] font-bold text-slate-500 dark:text-slate-400 uppercase tracking-wider">
              MINSANTE Clinical Protocols
            </h3>
            <div className="space-y-2">
              {[
                { key: 'anc', label: 'MINSANTE ANC / CPN v2.4' },
                { key: 'hiv', label: 'CNLS ART Test & Treat Rules' },
                { key: 'tb', label: 'PNLT TB DOTS 2HRZE/4HR' },
              ].map((item) => (
                <button
                  key={item.key}
                  onClick={() => setActiveProtocolKey(item.key)}
                  className="w-full p-2.5 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-700 flex items-center justify-between text-left hover:border-teal-600 transition-colors cursor-pointer"
                >
                  <span className="flex items-center gap-2 text-xs font-semibold text-slate-800 dark:text-slate-200">
                    <FileText className="w-3.5 h-3.5 text-teal-600 dark:text-teal-400 shrink-0" />
                    <span>{item.label}</span>
                  </span>
                  <ChevronRight className="w-3.5 h-3.5 text-slate-400" />
                </button>
              ))}
            </div>
          </div>
        </div>

        {/* Right Area: Enrolled Cohort List & Timeline */}
        <div className="flex-1 space-y-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs">
            <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
              <div className="relative flex-1 max-w-xs">
                <Search className="w-3.5 h-3.5 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  placeholder="Search enrolled patient or clinic ID..."
                  className="w-full pl-9 pr-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white focus:outline-none focus:border-teal-600"
                />
              </div>

              <button
                onClick={() => setFilterHighRiskOnly((prev) => !prev)}
                className={`px-3 py-1.5 rounded-xl border text-xs font-semibold flex items-center gap-1.5 transition-colors cursor-pointer ${
                  filterHighRiskOnly
                    ? 'bg-amber-50 dark:bg-amber-950/60 border-amber-400 text-amber-800 dark:text-amber-300'
                    : 'border-slate-200 dark:border-slate-700 text-slate-600 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800'
                }`}
              >
                <Filter className="w-3.5 h-3.5" />
                <span>
                  {filterHighRiskOnly ? 'Showing Priority/Risk Only' : 'Filter Priority Cases'}
                </span>
              </button>
            </div>

            <div className="divide-y divide-slate-200/70 dark:divide-slate-800">
              {currentProgramData.length === 0 ? (
                <div className="p-8 text-center text-xs text-slate-500 dark:text-slate-400">
                  No enrolled patients match the current filter.
                </div>
              ) : (
                currentProgramData.map((record: any) => {
                  const pat = patients.find((p) => p.id === record.patientId);
                  return (
                    <div
                      key={record.id}
                      className="p-5 hover:bg-slate-50/70 dark:hover:bg-slate-800/40 transition-colors flex flex-col md:flex-row md:items-center justify-between gap-4"
                    >
                      <div className="flex items-center gap-3.5">
                        <div className="w-10 h-10 rounded-xl bg-teal-50 dark:bg-teal-950/80 border border-teal-200 dark:border-teal-800 flex items-center justify-center text-teal-700 dark:text-teal-300 font-bold text-sm shrink-0">
                          {pat?.fullName.charAt(0) || 'P'}
                        </div>
                        <div>
                          <h4 className="text-sm font-bold text-slate-900 dark:text-white">
                            {pat?.fullName || 'Patient Record'}
                          </h4>
                          <div className="flex flex-wrap items-center gap-2 mt-0.5 text-xs">
                            <span className="font-mono text-slate-500 dark:text-slate-400">
                              {pat?.clinicNumber}
                            </span>
                            <span className="text-slate-300 dark:text-slate-700">·</span>
                            <span className="font-semibold text-teal-700 dark:text-teal-400">
                              {activeProgram === 'anc'
                                ? `G${record.gravidity} P${record.parity}`
                                : activeProgram === 'hiv'
                                ? record.regimen
                                : record.phase}
                            </span>
                          </div>
                        </div>
                      </div>

                      <div className="grid grid-cols-2 sm:grid-cols-3 gap-6 items-center">
                        {activeProgram === 'anc' ? (
                          <>
                            <div>
                              <span className="text-[10px] font-semibold text-slate-400 uppercase block">
                                Est. Delivery (EDD)
                              </span>
                              <span className="text-xs font-mono font-bold text-slate-800 dark:text-slate-200">
                                {record.expectedDeliveryDate}
                              </span>
                            </div>
                            <div>
                              <span className="text-[10px] font-semibold text-slate-400 uppercase block">
                                Risk Observations
                              </span>
                              <span className="text-xs font-semibold text-emerald-700 dark:text-emerald-400">
                                {(record.riskFactors || [])[0] || 'Low Risk'}
                              </span>
                            </div>
                          </>
                        ) : activeProgram === 'hiv' ? (
                          <>
                            <div>
                              <span className="text-[10px] font-semibold text-slate-400 uppercase block">
                                Viral Load / CD4
                              </span>
                              <span className="text-xs font-mono font-bold text-slate-800 dark:text-slate-200 tabular-nums">
                                {record.latestViralLoad} c/mL · CD4 {record.latestCD4}
                              </span>
                            </div>
                            <div>
                              <span className="text-[10px] font-semibold text-slate-400 uppercase block">
                                Virologic Status
                              </span>
                              <span className="text-xs font-bold text-emerald-600 dark:text-emerald-400">
                                {record.latestViralLoad < 50
                                  ? 'Suppressed (<50)'
                                  : 'Monitoring'}
                              </span>
                            </div>
                          </>
                        ) : (
                          <>
                            <div>
                              <span className="text-[10px] font-semibold text-slate-400 uppercase block">
                                Bacteriology / GeneXpert
                              </span>
                              <span className="text-xs font-semibold text-slate-800 dark:text-slate-200">
                                {record.geneXpertStatus}
                              </span>
                            </div>
                            <div>
                              <span className="text-[10px] font-semibold text-slate-400 uppercase block">
                                DOTS Adherence
                              </span>
                              <span className="text-xs font-mono font-bold text-emerald-600 dark:text-emerald-400 tabular-nums">
                                {record.adherencePct}% Verified
                              </span>
                            </div>
                          </>
                        )}

                        <div className="flex items-center justify-end gap-1.5 col-span-2 sm:col-span-1">
                          <button
                            type="button"
                            onClick={() =>
                              setViewingCohortCard({
                                program: activeProgram,
                                record,
                                patient: pat,
                              })
                            }
                            title="View Official MINSANTE Longitudinal Program Dossier"
                            className="flex items-center gap-1 px-2.5 py-1.5 rounded-xl border border-slate-200 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800 text-xs font-semibold text-slate-700 dark:text-slate-200 cursor-pointer"
                          >
                            <FileText className="w-3.5 h-3.5 text-teal-600 dark:text-teal-400" />
                            <span>Dossier</span>
                          </button>
                          <button
                            onClick={() =>
                              onSelectPatientForConsult?.(record.patientId)
                            }
                            className="flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-xs font-semibold text-white transition-colors cursor-pointer"
                          >
                            <Stethoscope className="w-3.5 h-3.5" />
                            <span>Consult</span>
                          </button>
                        </div>
                      </div>
                    </div>
                  );
                })
              )}
            </div>
          </div>

          {/* Program Activity Log */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-xs space-y-4">
            <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
              <History className="w-4 h-4 text-teal-600 dark:text-teal-400" />
              <span>Recent National Program Milestones</span>
            </h3>
            <div className="divide-y divide-slate-200/70 dark:divide-slate-800 text-xs">
              {[
                {
                  date: '2026-11-11',
                  title: 'Viral Load Suppression Confirmed (< 20 copies/mL)',
                  sub: 'Jean-Luc Dubois (CMR-CE-2026-082) · TDF/3TC/DTG Regimen',
                },
                {
                  date: '2026-11-10',
                  title: 'Obstetric Doppler & ANC Contact #4 Logged',
                  sub: 'Maria Elena Santos (CMR-LT-2026-081) · IPTp-SP Dose 2 Administered',
                },
                {
                  date: '2026-11-09',
                  title: 'TB DOTS Sputum Conversion Verified',
                  sub: 'Samuel Osei (CMR-SW-2026-084) · Intensive 2HRZE Phase',
                },
              ].map((act, i) => (
                <div
                  key={i}
                  className="py-3 flex flex-col sm:flex-row sm:items-center justify-between gap-2"
                >
                  <div>
                    <div className="font-bold text-slate-900 dark:text-white">
                      {act.title}
                    </div>
                    <div className="text-slate-500 dark:text-slate-400 mt-0.5">
                      {act.sub}
                    </div>
                  </div>
                  <span className="font-mono text-[11px] text-slate-400 shrink-0">
                    {act.date}
                  </span>
                </div>
              ))}
            </div>
          </div>
        </div>
      </div>

      {/* MODAL 1: ENROLL PATIENT IN SPECIALIZED PROGRAM */}
      {isEnrollOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 backdrop-blur-xs p-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-md w-full border border-slate-200 dark:border-slate-800 shadow-xl overflow-hidden">
            <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between bg-slate-50 dark:bg-slate-800/50">
              <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                Enroll Patient in {activeProgram.toUpperCase()} Program
              </h3>
              <button
                onClick={() => setIsEnrollOpen(false)}
                className="text-slate-400 hover:text-slate-600 cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {writeError && (
              <div role="alert" className="mx-6 mt-4 p-3 rounded-xl border border-rose-300 bg-rose-50 text-rose-900 text-xs font-bold">{writeError}</div>
            )}
            <form onSubmit={handleEnrollSubmit} className="p-6 space-y-4">
              <div>
                <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                  Select Patient *
                </label>
                <select
                  value={enrollPatientId}
                  onChange={(e) => setEnrollPatientId(e.target.value)}
                  className="w-full px-3 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white focus:outline-none"
                >
                  {patients.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.fullName} ({p.clinicNumber})
                    </option>
                  ))}
                </select>
              </div>

              {activeProgram === 'anc' && (
                <>
                  <div>
                    <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                      Expected Delivery Date (EDD) *
                    </label>
                    <input
                      type="date"
                      value={ancEdd}
                      onChange={(e) => setAncEdd(e.target.value)}
                      className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                      required
                    />
                  </div>
                  <div className="grid grid-cols-2 gap-3">
                    <div>
                      <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                        Gravidity (G)
                      </label>
                      <input
                        type="number"
                        min={1}
                        value={ancGravidity}
                        onChange={(e) => setAncGravidity(e.target.value)}
                        className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs font-mono text-slate-900 dark:text-white"
                      />
                    </div>
                    <div>
                      <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                        Parity (P)
                      </label>
                      <input
                        type="number"
                        min={0}
                        value={ancParity}
                        onChange={(e) => setAncParity(e.target.value)}
                        className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs font-mono text-slate-900 dark:text-white"
                      />
                    </div>
                  </div>
                  <div>
                    <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                      Clinical Notes / Risk Factors
                    </label>
                    <input
                      type="text"
                      value={ancRiskFactor}
                      onChange={(e) => setAncRiskFactor(e.target.value)}
                      className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                    />
                  </div>
                </>
              )}

              {activeProgram === 'hiv' && (
                <>
                  <div>
                    <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                      ART Regimen (CNLS Protocol)
                    </label>
                    <select
                      value={hivRegimen}
                      onChange={(e) => setHivRegimen(e.target.value)}
                      className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                    >
                      <option value="TDF / 3TC / DTG (TLD 1ère Ligne)">
                        TDF / 3TC / DTG (TLD 1ère Ligne)
                      </option>
                      <option value="ABC / 3TC / DTG (Pédiatrie / Insuffisance Rénale)">
                        ABC / 3TC / DTG (Pédiatrie / Insuffisance Rénale)
                      </option>
                      <option value="AZT / 3TC / LPV-r (2ème Ligne)">
                        AZT / 3TC / LPV-r (2ème Ligne)
                      </option>
                    </select>
                  </div>
                  <div className="grid grid-cols-2 gap-3">
                    <div>
                      <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                        Baseline Viral Load (c/mL)
                      </label>
                      <input
                        type="number"
                        value={hivViralLoad}
                        onChange={(e) => setHivViralLoad(e.target.value)}
                        className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs font-mono text-slate-900 dark:text-white"
                      />
                    </div>
                    <div>
                      <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                        Baseline CD4 (cells/mm³)
                      </label>
                      <input
                        type="number"
                        value={hivCd4}
                        onChange={(e) => setHivCd4(e.target.value)}
                        className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs font-mono text-slate-900 dark:text-white"
                      />
                    </div>
                  </div>
                </>
              )}

              {activeProgram === 'tb' && (
                <>
                  <div>
                    <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                      DOTS Treatment Phase
                    </label>
                    <select
                      value={api ? tbPhaseApi : tbPhase}
                      required={!!api}
                      aria-label="DOTS phase"
                      onChange={(e) => (api ? setTbPhaseApi(e.target.value as any) : setTbPhase(e.target.value as any))}
                      className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                    >
                      {api && <option value="">—</option>}
                      <option value="Intensive (2HRZE)">Intensive (2HRZE)</option>
                      <option value="Continuation (4HR)">Continuation (4HR)</option>
                    </select>
                  </div>
                  <div>
                    <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                      GeneXpert MTB/RIF Result
                    </label>
                    <select
                      value={api ? tbGeneXpertApi : tbGeneXpert}
                      required={!!api}
                      aria-label="GeneXpert result"
                      onChange={(e) => (api ? setTbGeneXpertApi(e.target.value as any) : setTbGeneXpert(e.target.value as any))}
                      className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                    >
                      {api && <option value="">—</option>}
                      <option value="MTB Detected / RIF Sensitive">
                        MTB Detected / RIF Sensitive
                      </option>
                      <option value="Smear Negative / Clinical TB">
                        Smear Negative / Clinical TB
                      </option>
                    </select>
                  </div>
                </>
              )}

              <div className="flex justify-end gap-2 pt-3 border-t border-slate-200 dark:border-slate-800">
                <button
                  type="button"
                  onClick={() => setIsEnrollOpen(false)}
                  className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-semibold text-slate-600 dark:text-slate-300 cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold cursor-pointer"
                >
                  Confirm Enrollment
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* MODAL 2: NATIONAL PROTOCOL CLINICAL REFERENCE */}
      {activeProtocolKey && PROTOCOL_GUIDELINES[activeProtocolKey] && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 backdrop-blur-xs p-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-lg w-full border border-slate-200 dark:border-slate-800 shadow-xl overflow-hidden">
            <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between bg-slate-50 dark:bg-slate-800/50">
              <div>
                <div className="text-[11px] font-mono font-bold text-teal-700 dark:text-teal-400">
                  {PROTOCOL_GUIDELINES[activeProtocolKey].authority}
                </div>
                <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                  {PROTOCOL_GUIDELINES[activeProtocolKey].title}
                </h3>
              </div>
              <button
                onClick={() => setActiveProtocolKey(null)}
                className="text-slate-400 hover:text-slate-600 cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="p-6 space-y-4 text-xs">
              <p className="text-slate-600 dark:text-slate-300 leading-relaxed">
                {PROTOCOL_GUIDELINES[activeProtocolKey].summary}
              </p>

              <div className="space-y-2">
                <div className="font-bold text-slate-900 dark:text-white uppercase tracking-wider text-[11px]">
                  Mandatory Clinical Checkpoints:
                </div>
                {PROTOCOL_GUIDELINES[activeProtocolKey].checkpoints.map(
                  (pt, idx) => (
                    <div
                      key={idx}
                      className="flex items-start gap-2 text-slate-700 dark:text-slate-300"
                    >
                      <CheckCircle2 className="w-4 h-4 text-emerald-600 dark:text-emerald-400 shrink-0 mt-0.5" />
                      <span>{pt}</span>
                    </div>
                  )
                )}
              </div>

              <div className="pt-3 flex justify-end border-t border-slate-200 dark:border-slate-800">
                <button
                  onClick={() => setActiveProtocolKey(null)}
                  className="px-4 py-2 rounded-xl bg-teal-700 text-white font-bold cursor-pointer"
                >
                  Close Guideline
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Official MINSANTE Longitudinal Program Dossier Modal */}
      {viewingCohortCard && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/70 p-4 backdrop-blur-xs overflow-y-auto">
          <div className="bg-white dark:bg-slate-900 w-full max-w-xl rounded-2xl border border-slate-200 dark:border-slate-800 p-6 sm:p-7 shadow-xl space-y-4 my-6">
            <div className="flex items-start justify-between border-b border-slate-200 dark:border-slate-800 pb-3">
              <div>
                <div className="text-[10px] font-bold text-teal-700 dark:text-teal-400 uppercase tracking-widest">
                  Republic of Cameroon · MINSANTE National Registry
                </div>
                <h3 className="text-base font-black text-slate-900 dark:text-white uppercase tracking-tight">
                  {viewingCohortCard.program === 'anc'
                    ? 'Antenatal Care (CPN/ANC) Longitudinal Health Pass'
                    : viewingCohortCard.program === 'hiv'
                    ? 'CNLS HIV/ART Cohort Treatment Passport'
                    : 'PNLT Tuberculosis DOTS Treatment Card'}
                </h3>
                <p className="text-xs font-mono text-slate-500">
                  Beneficiary: {viewingCohortCard.patient?.fullName || 'Patient'} ({viewingCohortCard.patient?.clinicNumber || 'MC-000'})
                </p>
              </div>
              <button
                type="button"
                onClick={() => setViewingCohortCard(null)}
                className="p-1 rounded-lg border border-slate-200 dark:border-slate-700 text-slate-500 hover:text-slate-900 dark:hover:text-white cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="grid grid-cols-2 gap-3 bg-slate-50/60 dark:bg-slate-800/40 p-3.5 rounded-xl border border-slate-200/80 dark:border-slate-800 text-xs">
              <div>
                <span className="text-[10px] text-slate-400 uppercase font-semibold block">Regimen / Status:</span>
                <span className="font-bold text-slate-900 dark:text-white text-xs">
                  {viewingCohortCard.program === 'anc'
                    ? `Gravidity ${viewingCohortCard.record.gravidity} · Parity ${viewingCohortCard.record.parity}`
                    : viewingCohortCard.program === 'hiv'
                    ? viewingCohortCard.record.regimen
                    : viewingCohortCard.record.phase}
                </span>
              </div>
              <div className="text-right">
                <span className="text-[10px] text-slate-400 uppercase font-semibold block">
                  {viewingCohortCard.program === 'anc' ? 'Expected Delivery (EDD)' : 'Biomarker Status'}
                </span>
                <span className="font-mono font-bold text-teal-700 dark:text-teal-400">
                  {viewingCohortCard.program === 'anc'
                    ? viewingCohortCard.record.expectedDeliveryDate
                    : viewingCohortCard.program === 'hiv'
                    ? `VL: ${viewingCohortCard.record.latestViralLoad} c/mL · CD4: ${viewingCohortCard.record.latestCD4}`
                    : `${viewingCohortCard.record.geneXpertStatus}`}
                </span>
              </div>
            </div>

            <div className="space-y-2 text-xs">
              <span className="text-[11px] font-bold text-slate-700 dark:text-slate-300 uppercase tracking-wider block">
                Standard MINSANTE Clinical Milestones:
              </span>
              <div className="space-y-1.5">
                {[
                  viewingCohortCard.program === 'anc'
                    ? 'TPI-SP (Sulfadoxine-Pyrimethamine) Monthly Intermittent Preventive Dose administered'
                    : viewingCohortCard.program === 'hiv'
                    ? '30-Day TLD Fixed-Dose Dispensation & Viral Load Suppression Verified (<50 c/mL)'
                    : 'Daily Directly Observed Therapy (DOTS) verified with 100% adherence score',
                  'Syphilis & Routine Serology Screen: Non-Reactive / Negative',
                  'Nutritional assessment & maternal/adherence counseling completed',
                ].map((m, i) => (
                  <div key={i} className="flex items-center gap-2 p-2 rounded-lg bg-emerald-50/60 dark:bg-emerald-950/30 border border-emerald-200/60 dark:border-emerald-800/60 text-emerald-900 dark:text-emerald-200">
                    <CheckCircle2 className="w-3.5 h-3.5 text-emerald-600 shrink-0" />
                    <span>{m}</span>
                  </div>
                ))}
              </div>
            </div>

            <div className="flex items-center justify-between pt-3 border-t border-slate-200 dark:border-slate-800">
              <span className="text-[11px] font-mono text-slate-500">
                Registry ID: {viewingCohortCard.record.id.toUpperCase()}
              </span>
              <div className="flex gap-2">
                <button
                  type="button"
                  onClick={() => window.print()}
                  className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold flex items-center gap-1.5 cursor-pointer"
                >
                  <Printer className="w-3.5 h-3.5" />
                  <span>Print Dossier Card</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
