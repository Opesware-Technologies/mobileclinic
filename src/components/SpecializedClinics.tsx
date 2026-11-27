/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Specialised clinics: antenatal care (ANC / CPN), HIV/ART and TB DOTS programme registers.
 * - Server mode (api.specialties ON): records are read and written through the typed client; a failed write is shown and never falls back
 *   to the device. Patients come from the server registry when api.patient_access is ON (usePatientPickerSource).
 * - Device mode: ANC and HIV enrolments are stored in the device store (offlineDb), like before. The device has no TB DOTS store, so TB DOTS
 *   needs server mode (said on screen; nothing is kept in browser storage).
 * No pre-filled clinical values: every enrolment field starts empty and is validated. No invented statistics or milestones are shown.
 */

import React, { useState, useMemo } from 'react';
import { Baby, Activity, Search, Filter, Plus, Stethoscope, ChevronRight, X, CheckCircle2, Printer, FileText, Dna } from 'lucide-react';
import { Language } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createSpecialtiesApi } from '../api/specialtiesApi';
import { collectAll } from '../api/apiCommon';
import { usePatientPickerSource } from '../api/patientDataSource';
import { Dialog, DialogActions } from './ui/dialog.tsx';
import { todayIso } from '../hooks';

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

type Bi = [string, string];
const PROTOCOL_GUIDELINES: Record<ProgramType, { title: Bi; authority: string; summary: Bi; checkpoints: Bi[] }> = {
  anc: {
    title: ['MINSANTE focused antenatal care (CPN / ANC)', 'Consultations prénatales recentrées MINSANTE (CPN)'],
    authority: 'Direction de la Santé Familiale (DSF) · Cameroun',
    summary: ['At least 8 WHO/MINSANTE antenatal contacts, with intermittent preventive treatment of malaria in pregnancy (IPTp-SP) from 13 weeks.',
      'Au moins 8 contacts prénatals OMS/MINSANTE, avec traitement préventif intermittent du paludisme (TPI-SP) dès 13 semaines.'],
    checkpoints: [
      ['Screen blood pressure and proteinuria at every contact (pre-eclampsia)', 'Dépister tension artérielle et protéinurie à chaque contact (pré-éclampsie)'],
      ['Sulfadoxine-pyrimethamine (IPTp-SP) monthly from the 2nd trimester', 'Sulfadoxine-pyriméthamine (TPI-SP) mensuelle dès le 2e trimestre'],
      ['Iron + folic acid supplementation (60 mg Fe + 400 µg folic acid daily)', 'Supplémentation fer + acide folique (60 mg Fe + 400 µg d’acide folique par jour)'],
      ['HIV and syphilis dual rapid test at contact 1 (PMTCT)', 'Test rapide double VIH et syphilis au contact 1 (PTME)'],
    ],
  },
  hiv: {
    title: ['CNLS national ART guidelines (Test & Treat)', 'Directives nationales TARV du CNLS (Tester et traiter)'],
    authority: 'Comité National de Lutte contre le SIDA (CNLS)',
    summary: ['Treat everyone diagnosed, whatever the CD4 count or WHO stage. Preferred adult first line: tenofovir + lamivudine + dolutegravir (TLD).',
      'Traiter toute personne diagnostiquée, quel que soit le taux de CD4 ou le stade OMS. Première ligne adulte préférée : ténofovir + lamivudine + dolutégravir (TLD).'],
    checkpoints: [
      ['Start TDF/3TC/DTG (300/300/50 mg) as early as possible after diagnosis', 'Débuter TDF/3TC/DTG (300/300/50 mg) le plus tôt possible après le diagnostic'],
      ['Screen for active tuberculosis before isoniazid preventive therapy', 'Dépister une tuberculose active avant le traitement préventif à l’isoniazide'],
      ['Viral load at month 6, month 12, then yearly (target < 50 copies/mL)', 'Charge virale à 6 mois, 12 mois puis chaque année (cible < 50 copies/mL)'],
      ['Cotrimoxazole prophylaxis when CD4 < 350 cells/mm³ or WHO stage 3/4', 'Prophylaxie au cotrimoxazole si CD4 < 350 cellules/mm³ ou stade OMS 3/4'],
    ],
  },
  tb: {
    title: ['PNLT national tuberculosis DOTS protocol', 'Protocole national DOTS de la tuberculose (PNLT)'],
    authority: 'Programme National de Lutte contre la Tuberculose (PNLT)',
    summary: ['Standard 6-month rifampicin-based regimen for drug-susceptible pulmonary TB with directly observed therapy (DOTS).',
      'Schéma standard de 6 mois à base de rifampicine pour la tuberculose pulmonaire sensible, sous traitement directement observé (DOTS).'],
    checkpoints: [
      ['GeneXpert MTB/RIF as the first diagnostic test', 'GeneXpert MTB/RIF comme premier test diagnostique'],
      ['Intensive phase: 2 months of isoniazid, rifampicin, pyrazinamide, ethambutol (2HRZE)', 'Phase intensive : 2 mois d’isoniazide, rifampicine, pyrazinamide, éthambutol (2HRZE)'],
      ['Continuation phase: 4 months of isoniazid and rifampicin (4HR)', 'Phase de continuation : 4 mois d’isoniazide et rifampicine (4HR)'],
      ['Sputum smear conversion check at the end of months 2, 5 and 6', 'Contrôle de la conversion des frottis à la fin des mois 2, 5 et 6'],
    ],
  },
};

const HIV_REGIMENS = ['TDF / 3TC / DTG (TLD 1ère Ligne)', 'ABC / 3TC / DTG (Pédiatrie / Insuffisance Rénale)', 'AZT / 3TC / LPV-r (2ème Ligne)'];

/** Enrolment field errors (EN/FR); empty when the enrolment can be sent. */
export function enrolmentErrors(
  program: ProgramType,
  v: { patientId: string; edd: string; gravidity: string; parity: string; regimen: string; viralLoad: string; cd4: string; tbPhase: string; tbGeneXpert: string },
  language?: string,
): Record<string, string> {
  const fr = language === 'fr';
  const req = fr ? 'Obligatoire.' : 'Required.';
  const e: Record<string, string> = {};
  if (!v.patientId) e.patientId = fr ? 'Choisissez un patient.' : 'Choose a patient.';
  const isInt = (s: string) => /^\d+$/.test(s.trim());
  if (program === 'anc') {
    if (!v.edd) e.edd = req;
    else if (v.edd < todayIso()) e.edd = fr ? 'La date prévue d’accouchement est passée.' : 'The expected delivery date is in the past.';
    if (!v.gravidity.trim()) e.gravidity = req; else if (!isInt(v.gravidity) || Number(v.gravidity) < 1) e.gravidity = fr ? 'Nombre entier, 1 ou plus.' : 'Whole number, 1 or more.';
    if (!v.parity.trim()) e.parity = req; else if (!isInt(v.parity)) e.parity = fr ? 'Nombre entier, 0 ou plus.' : 'Whole number, 0 or more.';
    else if (!e.gravidity && Number(v.parity) >= Number(v.gravidity)) e.parity = fr ? 'La parité doit être inférieure à la gestité (grossesse en cours).' : 'Parity must be lower than gravidity (current pregnancy).';
  } else if (program === 'hiv') {
    if (!v.regimen) e.regimen = req;
    if (v.viralLoad.trim() && !isInt(v.viralLoad)) e.viralLoad = fr ? 'Nombre entier (copies/mL).' : 'Whole number (copies/mL).';
    if (v.cd4.trim() && !isInt(v.cd4)) e.cd4 = fr ? 'Nombre entier (cellules/mm³).' : 'Whole number (cells/mm³).';
  } else {
    if (!v.tbPhase) e.tbPhase = req;
    if (!v.tbGeneXpert) e.tbGeneXpert = req;
  }
  return e;
}

const emptyEnrol = { patientId: '', edd: '', gravidity: '', parity: '', riskFactor: '', regimen: '', viralLoad: '', cd4: '', tbPhase: '', tbGeneXpert: '' };

export const SpecializedClinics: React.FC<SpecializedClinicsProps> = ({ language, onSelectPatientForConsult, onDataMutated }) => {
  const fr = language === 'fr';
  const L = (en: string, frText: string) => (fr ? frText : en);
  const [activeProgram, setActiveProgram] = useState<ProgramType>('anc');
  const [searchQuery, setSearchQuery] = useState('');
  const [filterHighRiskOnly, setFilterHighRiskOnly] = useState(false);
  const [refreshTick, setRefreshTick] = useState(0);
  const [bannerMessage, setBannerMessage] = useState<string | null>(null);
  const [activeProtocolKey, setActiveProtocolKey] = useState<ProgramType | null>(null);
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const [viewingCohortCard, setViewingCohortCard] = useState<{ program: ProgramType; record: any; patient: any } | null>(null);
  const [isEnrollOpen, setIsEnrollOpen] = useState(false);

  // Patients: the server registry when api.patient_access is ON, else the device store.
  const pickerSource = usePatientPickerSource();
  const patients = useMemo(
    () => (pickerSource.mode === 'api' ? (pickerSource.patients ?? []) : offlineDb.getPatients()),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [refreshTick, pickerSource.mode, pickerSource.patients],
  );
  const api = useModuleApi('specialties', createSpecialtiesApi);
  const pregRead = useApiRead(api, async (a) =>
    (await collectAll((cursor) => a.listPregnancyRecords({ cursor, limit: 200 }))).map((r) => ({
      id: r.id, patientId: r.patientId, expectedDeliveryDate: r.expectedDeliveryDate,
      gravidity: r.gravidity, parity: r.parity, status: r.status, riskFactors: r.riskFactors ?? [],
    })));
  // HIV programme data is sensitive: only fetched while the HIV tab is open; on a failed read NO offline HIV copy is shown in API mode.
  const hivRead = useApiRead(api && activeProgram === 'hiv' ? api : null, async (a) =>
    (await collectAll((cursor) => a.listHivProgramRecords({ cursor, limit: 200 }))).map((r) => ({
      id: r.id, patientId: r.patientId, enrollmentDate: r.enrollmentDate, artStartDate: r.artStartDate ?? undefined,
      regimen: r.regimen, latestViralLoad: r.latestViralLoad ?? undefined, latestCD4: r.latestCd4 ?? undefined, status: r.status,
    })));
  const tbRead = useApiRead(api && activeProgram === 'tb' ? api : null, async (a) =>
    (await collectAll((cursor) => a.listTbDotsRecords({ cursor, limit: 200 }))).map((r): TbDotsRecord => ({
      id: r.id, patientId: r.patientId, enrollmentDate: r.enrollmentDate, phase: r.phase, geneXpertStatus: r.geneXpertStatus,
      adherencePct: r.adherencePct, status: r.status,
    })));
  const idemWrite = useIdempotentWrite();
  const [writeError, setWriteError] = useState<string | null>(null);
  const [v, setV] = useState(emptyEnrol);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const set = (k: keyof typeof emptyEnrol) => (val: string) => { setV((o) => ({ ...o, [k]: val })); setErrors((e) => { const n = { ...e }; delete n[k]; return n; }); };

  const offlinePregnancies = useMemo(() => (api ? [] : offlineDb.getPregnancyRecords()), [refreshTick, api]);
  const offlineHiv = useMemo(() => (api ? [] : offlineDb.getHivRecords()), [refreshTick, api]);
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const pregnancies: any[] = api ? (pregRead.items ?? offlineDb.getPregnancyRecords()) : offlinePregnancies;
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const hivRecords: any[] = api ? (hivRead.items ?? []) : offlineHiv;
  const tbRecords: TbDotsRecord[] = api ? (tbRead.items ?? []) : [];
  const readError = pregRead.loadError ?? hivRead.loadError ?? tbRead.loadError;
  const tbNeedsServer = !api && activeProgram === 'tb';

  const currentProgramData = useMemo(() => {
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const raw: any[] = activeProgram === 'anc' ? pregnancies : activeProgram === 'hiv' ? hivRecords : tbRecords;
    return raw.filter((rec) => {
      const pat = patients.find((p) => p.id === rec.patientId);
      const q = searchQuery.trim().toLowerCase();
      if (q && !(pat && (pat.fullName.toLowerCase().includes(q) || pat.clinicNumber.toLowerCase().includes(q)))) return false;
      if (filterHighRiskOnly) {
        if (activeProgram === 'anc') return (rec.riskFactors || []).length > 0;
        if (activeProgram === 'hiv') return typeof rec.latestViralLoad === 'number' && rec.latestViralLoad >= 50;
        return String(rec.phase).includes('Intensive');
      }
      return true;
    });
  }, [activeProgram, pregnancies, hivRecords, tbRecords, patients, searchQuery, filterHighRiskOnly]);

  const programName = (p: ProgramType) => (p === 'anc' ? L('ANC', 'CPN') : p === 'hiv' ? L('HIV', 'VIH') : L('TB', 'TB'));
  const announce = (name: string) => {
    setBannerMessage(L(`Enrolled ${name} in the ${programName(activeProgram)} programme.`, `${name} inscrit(e) au programme ${programName(activeProgram)}.`));
    setTimeout(() => setBannerMessage(null), 4000);
  };
  const openEnrol = () => { setV(emptyEnrol); setErrors({}); setWriteError(null); setIsEnrollOpen(true); };

  const handleEnrollSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (tbNeedsServer) return;
    const errs = enrolmentErrors(activeProgram, v, language);
    setErrors(errs);
    if (Object.keys(errs).length) return;
    const pat = patients.find((p) => p.id === v.patientId);
    if (!pat) { setErrors({ patientId: L('Choose a patient.', 'Choisissez un patient.') }); return; }
    const today = todayIso();
    const ancInput = {
      patientId: pat.id, expectedDeliveryDate: v.edd, gravidity: Number(v.gravidity), parity: Number(v.parity), status: 'active' as const,
      riskFactors: v.riskFactor.trim() ? [v.riskFactor.trim()] : [],
    };
    const vl = v.viralLoad.trim() ? Number(v.viralLoad) : undefined;
    const cd4 = v.cd4.trim() ? Number(v.cd4) : undefined;

    if (api) {
      try {
        setWriteError(null);
        if (activeProgram === 'tb') {
          const input = { patientId: pat.id, phase: v.tbPhase as TbDotsRecord['phase'], geneXpertStatus: v.tbGeneXpert as TbDotsRecord['geneXpertStatus'], status: 'active' as const }; // adherencePct: server default
          await idemWrite(input, (key) => api.createTbDotsRecord(input, key));
          tbRead.reload();
        } else if (activeProgram === 'anc') {
          await idemWrite(ancInput, (key) => api.createPregnancyRecord(ancInput, key));
          pregRead.reload();
        } else {
          const input = { patientId: pat.id, enrollmentDate: today, regimen: v.regimen, status: 'active' as const,
            ...(vl !== undefined ? { latestViralLoad: vl } : {}), ...(cd4 !== undefined ? { latestCd4: cd4 } : {}) };
          await idemWrite(input, (key) => api.createHivProgramRecord(input, key));
          hivRead.reload();
        }
      } catch (err) {
        setWriteError(problemMessage(err)); // visible; the dialog stays open for a same-key retry
        return;
      }
    } else if (activeProgram === 'anc') {
      offlineDb.enrollPregnancy(ancInput);
    } else if (activeProgram === 'hiv') {
      offlineDb.enrollHivProgram({ patientId: pat.id, enrollmentDate: today, regimen: v.regimen, latestViralLoad: vl, latestCD4: cd4, status: 'active' });
    }
    setIsEnrollOpen(false);
    setRefreshTick((t) => t + 1);
    onDataMutated?.();
    announce(pat.fullName);
  };

  const fieldErr = (k: string) => errors[k] ? <span id={`enrol-${k}-err`} className="text-xs text-red-700">{errors[k]}</span> : null;
  const ctl = 'w-full px-3 py-2 rounded-xl border border-slate-200 bg-white text-xs text-slate-900';
  const aria = (k: string) => ({ 'aria-invalid': errors[k] ? true : undefined, 'aria-describedby': errors[k] ? `enrol-${k}-err` : undefined });
  const guide = activeProtocolKey ? PROTOCOL_GUIDELINES[activeProtocolKey] : null;
  const pick = (b: Bi) => (fr ? b[1] : b[0]);

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-slate-200 pb-5">
        <div>
          <div className="flex items-center gap-2 text-xs font-semibold text-teal-700">
            <span>{L('MINSANTE priority public health programmes', 'Programmes prioritaires de santé publique MINSANTE')}</span>
            <span>·</span>
            <span className="font-mono">DSF · CNLS · PNLT</span>
          </div>
          <h1 className="text-2xl font-bold text-slate-900 tracking-tight mt-0.5">{L('Specialised clinics and programme registers', 'Cliniques spécialisées et registres des programmes')}</h1>
          <p className="text-xs sm:text-sm text-slate-600 mt-1">
            {L('Antenatal care (ANC / CPN), HIV/ART follow-up and tuberculosis DOTS.', 'Consultations prénatales (CPN), suivi VIH/TARV et tuberculose DOTS.')}
            {' '}{api ? L('Records from the server.', 'Dossiers du serveur.') : L('Records stored on this device.', 'Dossiers enregistrés sur cet appareil.')}
          </p>
        </div>
        <button onClick={openEnrol} disabled={tbNeedsServer}
          className="px-4 py-2.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold transition-colors flex items-center gap-2 self-start sm:self-auto cursor-pointer disabled:opacity-60 disabled:cursor-not-allowed">
          <Plus className="w-4 h-4" />
          <span>{L(`Enroll Patient in ${activeProgram.toUpperCase()}`, `Inscrire un patient (${programName(activeProgram)})`)}</span>
        </button>
      </div>

      {readError && (
        <div role="alert" className="p-3 rounded-xl border border-amber-300 bg-amber-50 text-amber-900 text-xs font-bold">
          {L('Could not load programme records from the server', 'Impossible de charger les dossiers des programmes depuis le serveur')}: {readError}
        </div>
      )}
      {pickerSource.loadError && (
        <div role="alert" className="p-3 rounded-xl border border-amber-300 bg-amber-50 text-amber-900 text-xs">
          {L('The patient list could not be loaded from the server; showing the patients on this device.', 'La liste des patients n’a pas pu être chargée depuis le serveur ; affichage des patients de cet appareil.')} ({pickerSource.loadError})
        </div>
      )}
      {bannerMessage && (
        <div role="status" className="p-3.5 rounded-xl bg-emerald-50 border border-emerald-200 flex items-center justify-between text-xs font-semibold text-emerald-800">
          <div className="flex items-center gap-2"><CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" /><span>{bannerMessage}</span></div>
          <button onClick={() => setBannerMessage(null)} aria-label={L('Close', 'Fermer')} className="text-emerald-600 hover:text-emerald-800 cursor-pointer"><X className="w-3.5 h-3.5" /></button>
        </div>
      )}

      <div className="flex flex-wrap items-center gap-2 border-b border-slate-200 pb-px" role="tablist" aria-label={L('Programmes', 'Programmes')}>
        {[
          { id: 'anc' as const, label: L(`Antenatal Care (ANC · ${pregnancies.length})`, `Consultations prénatales (CPN · ${pregnancies.length})`), icon: Baby },
          { id: 'hiv' as const, label: L(`HIV / ART Program (${hivRecords.length})`, `Programme VIH / TARV (${hivRecords.length})`), icon: Dna },
          { id: 'tb' as const, label: L(`Tuberculosis DOTS (${tbRecords.length})`, `Tuberculose DOTS (${tbRecords.length})`), icon: Activity },
        ].map((prog) => {
          const Icon = prog.icon;
          const isActive = activeProgram === prog.id;
          return (
            <button key={prog.id} role="tab" aria-selected={isActive} onClick={() => setActiveProgram(prog.id)}
              className={`px-4 py-2.5 border-b-2 font-bold text-xs flex items-center gap-2 transition-colors cursor-pointer ${isActive ? 'border-teal-600 text-teal-700' : 'border-transparent text-slate-500 hover:text-slate-800'}`}>
              <Icon className="w-4 h-4" /><span>{prog.label}</span>
            </button>
          );
        })}
      </div>

      {tbNeedsServer && (
        <div role="status" data-testid="tb-needs-server" className="p-3 rounded-xl border border-slate-200 bg-slate-50 text-sm text-slate-700">
          {L('TB DOTS needs server mode: this device has no TB register, so TB enrolments are recorded on the server only (specialties module).',
            'La TB DOTS nécessite le mode serveur : cet appareil n’a pas de registre TB, les inscriptions TB sont enregistrées uniquement sur le serveur (module spécialités).')}
        </div>
      )}

      <div className="flex flex-col lg:flex-row gap-6">
        <div className="w-full lg:w-72 space-y-4 shrink-0">
          <div className="bg-white p-5 rounded-2xl border border-slate-200 shadow-xs space-y-3">
            <h3 className="text-xs font-bold text-slate-500 uppercase tracking-wider">{L('Cohort', 'Cohorte')}</h3>
            <div className="flex items-center justify-between text-xs">
              <span className="text-slate-500">{L('Enrolled (current filter)', 'Inscrits (filtre actuel)')}</span>
              <span className="font-mono font-bold text-slate-900 tabular-nums">{currentProgramData.length}</span>
            </div>
            <button onClick={openEnrol} disabled={tbNeedsServer}
              className="w-full py-2.5 bg-teal-700 hover:bg-teal-800 text-white rounded-xl text-xs font-bold transition-colors flex items-center justify-center gap-2 cursor-pointer disabled:opacity-60 disabled:cursor-not-allowed">
              <Plus className="w-3.5 h-3.5" /><span>{L('Enrol a patient', 'Inscrire un patient')}</span>
            </button>
          </div>
          <div className="bg-white p-5 rounded-2xl border border-slate-200 shadow-xs space-y-3">
            <h3 className="text-xs font-bold text-slate-500 uppercase tracking-wider">{L('National protocols', 'Protocoles nationaux')}</h3>
            <div className="space-y-2">
              {(['anc', 'hiv', 'tb'] as const).map((key) => (
                <button key={key} onClick={() => setActiveProtocolKey(key)}
                  className="w-full p-2.5 rounded-xl bg-slate-50 border border-slate-200 flex items-center justify-between text-left hover:border-teal-600 transition-colors cursor-pointer">
                  <span className="flex items-center gap-2 text-xs font-semibold text-slate-800"><FileText className="w-3.5 h-3.5 text-teal-600 shrink-0" /><span>{pick(PROTOCOL_GUIDELINES[key].title)}</span></span>
                  <ChevronRight className="w-3.5 h-3.5 text-slate-400" />
                </button>
              ))}
            </div>
          </div>
        </div>

        <div className="flex-1 space-y-4">
          <div className="bg-white rounded-2xl border border-slate-200 overflow-hidden shadow-xs">
            <div className="px-6 py-4 border-b border-slate-200 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
              <div className="relative flex-1 max-w-xs">
                <Search className="w-3.5 h-3.5 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                <input type="text" value={searchQuery} onChange={(e) => setSearchQuery(e.target.value)} aria-label={L('Search enrolled patients', 'Rechercher un patient inscrit')}
                  placeholder={L('Search by name or clinic number…', 'Rechercher par nom ou numéro de dossier…')}
                  className="w-full pl-9 pr-4 py-2 rounded-xl border border-slate-200 bg-slate-50 text-xs text-slate-900 focus:outline-none focus:border-teal-600" />
              </div>
              <button onClick={() => setFilterHighRiskOnly((prev) => !prev)} aria-pressed={filterHighRiskOnly}
                className={`px-3 py-1.5 rounded-xl border text-xs font-semibold flex items-center gap-1.5 transition-colors cursor-pointer ${filterHighRiskOnly ? 'bg-amber-50 border-amber-400 text-amber-800' : 'border-slate-200 text-slate-600 hover:bg-slate-50'}`}>
                <Filter className="w-3.5 h-3.5" />
                <span>{activeProgram === 'anc' ? L('With risk factors only', 'Avec facteurs de risque seulement') : activeProgram === 'hiv' ? L('Viral load ≥ 50 only', 'Charge virale ≥ 50 seulement') : L('Intensive phase only', 'Phase intensive seulement')}</span>
              </button>
            </div>

            <div className="divide-y divide-slate-200/70">
              {currentProgramData.length === 0 ? (
                <div className="p-8 text-center text-xs text-slate-500">{L('No enrolled patients match the current filter.', 'Aucun patient inscrit ne correspond au filtre.')}</div>
              ) : currentProgramData.map((record) => {
                const pat = patients.find((p) => p.id === record.patientId);
                return (
                  <div key={record.id} className="p-5 hover:bg-slate-50/70 transition-colors flex flex-col md:flex-row md:items-center justify-between gap-4">
                    <div className="flex items-center gap-3.5">
                      <div className="w-10 h-10 rounded-xl bg-white border border-teal-200 flex items-center justify-center text-slate-700 font-bold text-sm shrink-0">{pat?.fullName.charAt(0) || '?'}</div>
                      <div>
                        <h4 className="text-sm font-bold text-slate-900">{pat?.fullName || L(`Patient ${record.patientId}`, `Patient ${record.patientId}`)}</h4>
                        <div className="flex flex-wrap items-center gap-2 mt-0.5 text-xs">
                          {pat?.clinicNumber && <span className="font-mono text-slate-500">{pat.clinicNumber}</span>}
                          <span className="font-semibold text-teal-700">{activeProgram === 'anc' ? `G${record.gravidity} P${record.parity}` : activeProgram === 'hiv' ? record.regimen : record.phase}</span>
                        </div>
                      </div>
                    </div>
                    <div className="grid grid-cols-2 sm:grid-cols-3 gap-6 items-center">
                      {activeProgram === 'anc' ? (
                        <>
                          <div><span className="text-xs font-semibold text-slate-400 uppercase block">{L('Expected delivery', 'Accouchement prévu')}</span><span className="text-xs font-mono font-bold text-slate-800">{record.expectedDeliveryDate}</span></div>
                          <div><span className="text-xs font-semibold text-slate-400 uppercase block">{L('Risk factors', 'Facteurs de risque')}</span><span className="text-xs font-semibold text-slate-800">{(record.riskFactors || []).join(', ') || L('None recorded', 'Aucun renseigné')}</span></div>
                        </>
                      ) : activeProgram === 'hiv' ? (
                        <>
                          <div><span className="text-xs font-semibold text-slate-400 uppercase block">{L('Viral load / CD4', 'Charge virale / CD4')}</span>
                            <span className="text-xs font-mono font-bold text-slate-800 tabular-nums">{typeof record.latestViralLoad === 'number' ? `${record.latestViralLoad} c/mL` : L('VL not recorded', 'CV non renseignée')} · {typeof record.latestCD4 === 'number' ? `CD4 ${record.latestCD4}` : L('CD4 not recorded', 'CD4 non renseigné')}</span></div>
                          <div><span className="text-xs font-semibold text-slate-400 uppercase block">{L('Virological status', 'Statut virologique')}</span>
                            <span className="text-xs font-bold text-slate-800">{typeof record.latestViralLoad !== 'number' ? L('No result', 'Pas de résultat') : record.latestViralLoad < 50 ? L('Suppressed (<50)', 'Supprimée (<50)') : L('Not suppressed', 'Non supprimée')}</span></div>
                        </>
                      ) : (
                        <>
                          <div><span className="text-xs font-semibold text-slate-400 uppercase block">GeneXpert</span><span className="text-xs font-semibold text-slate-800">{record.geneXpertStatus}</span></div>
                          <div><span className="text-xs font-semibold text-slate-400 uppercase block">{L('DOTS adherence', 'Observance DOTS')}</span><span className="text-xs font-mono font-bold text-slate-800 tabular-nums">{typeof record.adherencePct === 'number' ? `${record.adherencePct}%` : '—'}</span></div>
                        </>
                      )}
                      <div className="flex items-center justify-end gap-1.5 col-span-2 sm:col-span-1">
                        <button type="button" onClick={() => setViewingCohortCard({ program: activeProgram, record, patient: pat })}
                          className="flex items-center gap-1 px-2.5 py-1.5 rounded-xl border border-slate-200 hover:bg-slate-100 text-xs font-semibold text-slate-700 cursor-pointer">
                          <FileText className="w-3.5 h-3.5 text-teal-600" /><span>{L('Card', 'Fiche')}</span>
                        </button>
                        {onSelectPatientForConsult && (
                          <button onClick={() => onSelectPatientForConsult(record.patientId)}
                            className="flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-xs font-semibold text-white transition-colors cursor-pointer">
                            <Stethoscope className="w-3.5 h-3.5" /><span>{L('Consult', 'Consulter')}</span>
                          </button>
                        )}
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        </div>
      </div>

      {isEnrollOpen && (
        <Dialog title={L(`Enrol a patient in the ${programName(activeProgram)} programme`, `Inscrire un patient au programme ${programName(activeProgram)}`)} onClose={() => setIsEnrollOpen(false)} size="md">
          {writeError && <div role="alert" className="mb-4 p-3 rounded-xl border border-rose-300 bg-rose-50 text-rose-900 text-xs font-bold">{writeError}</div>}
          <form onSubmit={handleEnrollSubmit} noValidate className="space-y-4">
            <div>
              <label htmlFor="enrol-patient" className="block text-xs font-bold text-slate-700 mb-1">{L('Patient *', 'Patient *')}</label>
              <select id="enrol-patient" value={v.patientId} onChange={(e) => set('patientId')(e.target.value)} className={ctl} {...aria('patientId')}>
                <option value="">{pickerSource.loading ? L('Loading…', 'Chargement…') : '—'}</option>
                {patients.map((p) => <option key={p.id} value={p.id}>{p.fullName} ({p.clinicNumber})</option>)}
              </select>
              {fieldErr('patientId')}
            </div>

            {activeProgram === 'anc' && (
              <>
                <div>
                  <label htmlFor="enrol-edd" className="block text-xs font-bold text-slate-700 mb-1">{L('Expected delivery date (EDD) *', 'Date prévue d’accouchement (DPA) *')}</label>
                  <input id="enrol-edd" type="date" min={todayIso()} value={v.edd} onChange={(e) => set('edd')(e.target.value)} className={ctl} {...aria('edd')} />
                  {fieldErr('edd')}
                </div>
                <div className="grid grid-cols-2 gap-3">
                  <div>
                    <label htmlFor="enrol-g" className="block text-xs font-bold text-slate-700 mb-1">{L('Gravidity (G) *', 'Gestité (G) *')}</label>
                    <input id="enrol-g" type="number" min={1} step={1} value={v.gravidity} onChange={(e) => set('gravidity')(e.target.value)} className={ctl} {...aria('gravidity')} />
                    {fieldErr('gravidity')}
                  </div>
                  <div>
                    <label htmlFor="enrol-p" className="block text-xs font-bold text-slate-700 mb-1">{L('Parity (P) *', 'Parité (P) *')}</label>
                    <input id="enrol-p" type="number" min={0} step={1} value={v.parity} onChange={(e) => set('parity')(e.target.value)} className={ctl} {...aria('parity')} />
                    {fieldErr('parity')}
                  </div>
                </div>
                <div>
                  <label htmlFor="enrol-risk" className="block text-xs font-bold text-slate-700 mb-1">{L('Risk factor (optional)', 'Facteur de risque (facultatif)')}</label>
                  <input id="enrol-risk" type="text" maxLength={200} value={v.riskFactor} onChange={(e) => set('riskFactor')(e.target.value)} className={ctl} />
                </div>
              </>
            )}

            {activeProgram === 'hiv' && (
              <>
                <div>
                  <label htmlFor="enrol-regimen" className="block text-xs font-bold text-slate-700 mb-1">{L('ART regimen (CNLS) *', 'Schéma TARV (CNLS) *')}</label>
                  <select id="enrol-regimen" value={v.regimen} onChange={(e) => set('regimen')(e.target.value)} className={ctl} {...aria('regimen')}>
                    <option value="">—</option>
                    {HIV_REGIMENS.map((r) => <option key={r} value={r}>{r}</option>)}
                  </select>
                  {fieldErr('regimen')}
                </div>
                <div className="grid grid-cols-2 gap-3">
                  <div>
                    <label htmlFor="enrol-vl" className="block text-xs font-bold text-slate-700 mb-1">{L('Latest viral load (c/mL, if known)', 'Dernière charge virale (c/mL, si connue)')}</label>
                    <input id="enrol-vl" type="number" min={0} step={1} value={v.viralLoad} onChange={(e) => set('viralLoad')(e.target.value)} className={ctl} {...aria('viralLoad')} />
                    {fieldErr('viralLoad')}
                  </div>
                  <div>
                    <label htmlFor="enrol-cd4" className="block text-xs font-bold text-slate-700 mb-1">{L('Latest CD4 (cells/mm³, if known)', 'Dernier CD4 (cellules/mm³, si connu)')}</label>
                    <input id="enrol-cd4" type="number" min={0} step={1} value={v.cd4} onChange={(e) => set('cd4')(e.target.value)} className={ctl} {...aria('cd4')} />
                    {fieldErr('cd4')}
                  </div>
                </div>
              </>
            )}

            {activeProgram === 'tb' && (
              <>
                <div>
                  <label htmlFor="enrol-phase" className="block text-xs font-bold text-slate-700 mb-1">{L('DOTS treatment phase *', 'Phase du traitement DOTS *')}</label>
                  <select id="enrol-phase" value={v.tbPhase} aria-label="DOTS phase" onChange={(e) => set('tbPhase')(e.target.value)} className={ctl} {...aria('tbPhase')}>
                    <option value="">—</option>
                    <option value="Intensive (2HRZE)">{L('Intensive (2HRZE)', 'Intensive (2HRZE)')}</option>
                    <option value="Continuation (4HR)">{L('Continuation (4HR)', 'Continuation (4HR)')}</option>
                  </select>
                  {fieldErr('tbPhase')}
                </div>
                <div>
                  <label htmlFor="enrol-gx" className="block text-xs font-bold text-slate-700 mb-1">{L('GeneXpert MTB/RIF result *', 'Résultat GeneXpert MTB/RIF *')}</label>
                  <select id="enrol-gx" value={v.tbGeneXpert} aria-label="GeneXpert result" onChange={(e) => set('tbGeneXpert')(e.target.value)} className={ctl} {...aria('tbGeneXpert')}>
                    <option value="">—</option>
                    <option value="MTB Detected / RIF Sensitive">{L('MTB detected / RIF sensitive', 'MTB détecté / RIF sensible')}</option>
                    <option value="Smear Negative / Clinical TB">{L('Smear negative / clinical TB', 'Frottis négatif / TB clinique')}</option>
                  </select>
                  {fieldErr('tbGeneXpert')}
                </div>
              </>
            )}

            <DialogActions>
              <button type="button" onClick={() => setIsEnrollOpen(false)} className="px-4 py-2 rounded-xl border border-slate-200 text-xs font-semibold text-slate-600 hover:bg-slate-50 transition-colors cursor-pointer">{L('Cancel', 'Annuler')}</button>
              <button type="submit" className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold transition-colors cursor-pointer">{L('Confirm Enrollment', 'Confirmer l’inscription')}</button>
            </DialogActions>
          </form>
        </Dialog>
      )}

      {guide && (
        <Dialog title={pick(guide.title)} subtitle={guide.authority} onClose={() => setActiveProtocolKey(null)} size="lg">
          <div className="space-y-4 text-xs">
            <p className="text-slate-600 leading-relaxed">{pick(guide.summary)}</p>
            <div className="space-y-2">
              <div className="font-bold text-slate-900 uppercase tracking-wider text-xs">{L('Key checkpoints', 'Points de contrôle clés')}</div>
              {guide.checkpoints.map((pt, idx) => (
                <div key={idx} className="flex items-start gap-2 text-slate-700"><CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0 mt-0.5" /><span>{pick(pt)}</span></div>
              ))}
            </div>
            <DialogActions>
              <button type="button" onClick={() => setActiveProtocolKey(null)} className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white font-bold cursor-pointer transition-colors">{L('Close', 'Fermer')}</button>
            </DialogActions>
          </div>
        </Dialog>
      )}

      {viewingCohortCard && (
        <Dialog
          title={viewingCohortCard.program === 'anc' ? L('Antenatal care card', 'Fiche de consultation prénatale') : viewingCohortCard.program === 'hiv' ? L('HIV/ART treatment card', 'Fiche de traitement VIH/TARV') : L('TB DOTS treatment card', 'Fiche de traitement TB DOTS')}
          subtitle={`${viewingCohortCard.patient?.fullName ?? viewingCohortCard.record.patientId}${viewingCohortCard.patient?.clinicNumber ? ` (${viewingCohortCard.patient.clinicNumber})` : ''}`}
          onClose={() => setViewingCohortCard(null)}
          size="xl"
          printable
          footer={
            <div className="flex items-center justify-between w-full">
              <span className="text-xs font-mono text-slate-500">{L('Record', 'Dossier')}: {viewingCohortCard.record.id}</span>
              <button type="button" onClick={() => window.print()} className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold flex items-center gap-1.5 cursor-pointer transition-colors">
                <Printer className="w-3.5 h-3.5" /><span>{L('Print card', 'Imprimer la fiche')}</span>
              </button>
            </div>
          }
        >
          <dl className="grid grid-cols-2 gap-3 bg-slate-50/60 p-3.5 rounded-xl border border-slate-200/80 text-xs">
            {viewingCohortCard.program === 'anc' ? (
              <>
                <div><dt className="text-slate-500 font-semibold">{L('Gravidity / parity', 'Gestité / parité')}</dt><dd className="font-bold">G{viewingCohortCard.record.gravidity} P{viewingCohortCard.record.parity}</dd></div>
                <div><dt className="text-slate-500 font-semibold">{L('Expected delivery', 'Accouchement prévu')}</dt><dd className="font-mono font-bold">{viewingCohortCard.record.expectedDeliveryDate}</dd></div>
                <div className="col-span-2"><dt className="text-slate-500 font-semibold">{L('Risk factors', 'Facteurs de risque')}</dt><dd>{(viewingCohortCard.record.riskFactors || []).join(', ') || L('None recorded', 'Aucun renseigné')}</dd></div>
              </>
            ) : viewingCohortCard.program === 'hiv' ? (
              <>
                <div><dt className="text-slate-500 font-semibold">{L('Regimen', 'Schéma')}</dt><dd className="font-bold">{viewingCohortCard.record.regimen}</dd></div>
                <div><dt className="text-slate-500 font-semibold">{L('Enrolled on', 'Inscrit le')}</dt><dd className="font-mono">{viewingCohortCard.record.enrollmentDate}</dd></div>
                <div><dt className="text-slate-500 font-semibold">{L('Viral load', 'Charge virale')}</dt><dd>{typeof viewingCohortCard.record.latestViralLoad === 'number' ? `${viewingCohortCard.record.latestViralLoad} c/mL` : L('Not recorded', 'Non renseignée')}</dd></div>
                <div><dt className="text-slate-500 font-semibold">CD4</dt><dd>{typeof viewingCohortCard.record.latestCD4 === 'number' ? viewingCohortCard.record.latestCD4 : L('Not recorded', 'Non renseigné')}</dd></div>
              </>
            ) : (
              <>
                <div><dt className="text-slate-500 font-semibold">{L('Phase', 'Phase')}</dt><dd className="font-bold">{viewingCohortCard.record.phase}</dd></div>
                <div><dt className="text-slate-500 font-semibold">{L('Enrolled on', 'Inscrit le')}</dt><dd className="font-mono">{viewingCohortCard.record.enrollmentDate}</dd></div>
                <div><dt className="text-slate-500 font-semibold">GeneXpert</dt><dd>{viewingCohortCard.record.geneXpertStatus}</dd></div>
                <div><dt className="text-slate-500 font-semibold">{L('DOTS adherence', 'Observance DOTS')}</dt><dd>{typeof viewingCohortCard.record.adherencePct === 'number' ? `${viewingCohortCard.record.adherencePct}%` : '—'}</dd></div>
              </>
            )}
          </dl>
        </Dialog>
      )}
    </div>
  );
};
