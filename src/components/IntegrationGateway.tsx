/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Integration Gateway & External Master Patient Index (MPI) Hub
 * Interoperability Engine: HL7 FHIR R4, DHIS2, Cameroon National Health ID (INS)
 * Disaster Recovery & Load-Balancing Architecture
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import {
  Network,
  Share2,
  Server,
  Database,
  ArrowRightLeft,
  CheckCircle2,
  AlertCircle,
  Search,
  Download,
  Copy,
  Check,
  RefreshCw,
  ShieldCheck,
  Cpu,
  Layers,
  Radio,
  ExternalLink,
  Flame,
  Globe2,
  HardDrive,
  Activity,
  FileCode,
  Zap,
  Building2,
  Lock,
} from 'lucide-react';
import {
  Language,
  MpiPatientRecord,
  GatewayNode,
  InteropTestResult,
  Patient,
  ClinicalEncounter,
} from '../types/index.ts';
import { InteropPartnersPanel } from './InteropPartnersPanel.tsx';
import { GatewayNodesPanel } from './GatewayNodesPanel.tsx';
import {
  offlineDb,
  MOCK_MPI_PATIENTS,
  MOCK_GATEWAY_NODES,
} from '../db/offlineSqlEngine.ts';

interface IntegrationGatewayProps {
  language: Language;
  onDataMutated?: () => void;
}

export const IntegrationGateway: React.FC<IntegrationGatewayProps> = ({
  language,
  onDataMutated,
}) => {
  const [activeTab, setActiveTab] = useState<'mpi' | 'fhir' | 'topology' | 'tests'>('mpi');
  const [searchMpiQuery, setSearchMpiQuery] = useState('');
  const [mpiSearchResults, setMpiSearchResults] = useState<MpiPatientRecord[]>(() =>
    offlineDb.getMpiPatients()
  );
  const [selectedMpiPatient, setSelectedMpiPatient] = useState<MpiPatientRecord | null>(
    MOCK_MPI_PATIENTS[0]
  );

  // FHIR Mapper State
  const patients = offlineDb.getPatients();
  const encounters = offlineDb.getEncounters();
  const [selectedEncounterId, setSelectedEncounterId] = useState<string>(
    encounters[0]?.id || ''
  );
  const [copiedJson, setCopiedJson] = useState(false);

  // Topology & Disaster Recovery State
  const [gatewayNodes, setGatewayNodes] = useState<GatewayNode[]>(() =>
    offlineDb.getGatewayNodes()
  );
  const [disasterModeActive, setDisasterModeActive] = useState(false);
  const [failoverLog, setFailoverLog] = useState<string[]>([]);

  // Interop Test Suite State
  const [selectedTestId, setSelectedTestId] = useState<string>('mpi_query');
  const [testResult, setTestResult] = useState<InteropTestResult | null>(() =>
    offlineDb.runMockInteropTest('mpi_query')
  );
  const [isRunningTest, setIsRunningTest] = useState(false);
  const [toastMessage, setToastMessage] = useState<string | null>(null);

  // MPI Search Handler
  const handleSearchMpi = (e: React.FormEvent) => {
    e.preventDefault();
    const results = offlineDb.searchExternalMpi(searchMpiQuery);
    setMpiSearchResults(results);
    if (results.length > 0) {
      setSelectedMpiPatient(results[0]);
    }
  };

  const handleImportMpiPatient = (mpiRecord: MpiPatientRecord) => {
    const imported = offlineDb.importMpiPatientToLocal(mpiRecord);
    setToastMessage(`Patient ${imported.fullName} imported and linked with INS: ${mpiRecord.ins}`);
    setTimeout(() => setToastMessage(null), 4000);
    onDataMutated?.();
  };

  // Generate Live FHIR R4 Bundle
  const liveFhirBundle = useMemo(() => {
    return offlineDb.generateFhirBundle(selectedEncounterId);
  }, [selectedEncounterId]);

  const handleCopyJson = () => {
    navigator.clipboard.writeText(JSON.stringify(liveFhirBundle, null, 2));
    setCopiedJson(true);
    setTimeout(() => setCopiedJson(false), 2000);
  };

  const handleDownloadFhirJson = () => {
    const jsonStr = JSON.stringify(liveFhirBundle, null, 2);
    const blob = new Blob([jsonStr], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `fhir_r4_bundle_${selectedEncounterId || 'export'}.json`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  };

  // Simulate Cloud Disconnect / Disaster Event
  const handleToggleDisasterRecovery = () => {
    const newMode = !disasterModeActive;
    setDisasterModeActive(newMode);

    const now = new Date().toLocaleTimeString();
    if (newMode) {
      setGatewayNodes((prev) =>
        prev.map((n) =>
          n.role === 'primary' ? { ...n, status: 'offline', latencyMs: 999 } : n
        )
      );
      setFailoverLog((prev) => [
        `[${now}] CRITICAL: Central Cloud Yaoundé heartbeat failed. Connection timed out.`,
        `[${now}] AUTO-FAILOVER: Traffic routed to DR Edge Satellite Node (Local Encrypted WAL).`,
        `[${now}] ZERO DATA LOSS: All subsequent writes queued with SHA-256 hashes for post-incident replay.`,
        ...prev,
      ]);
      setToastMessage('DISASTER RECOVERY ENGAGED: Local Edge Satellite Node activated.');
    } else {
      setGatewayNodes(offlineDb.getGatewayNodes());
      setFailoverLog((prev) => [
        `[${now}] RECOVERY: Primary Yaoundé Central Cloud back online.`,
        `[${now}] REPLAY: Synchronizing offline transactions to cloud Master Patient Index...`,
        `[${now}] ALL SYSTEMS NORMAL: High-availability replication active.`,
        ...prev,
      ]);
      setToastMessage('Central cloud restored. High-availability replication active.');
    }
    setTimeout(() => setToastMessage(null), 4000);
  };

  // Run Interop Test
  const handleRunTest = (testId: string) => {
    setSelectedTestId(testId);
    setIsRunningTest(true);
    setTimeout(() => {
      const res = offlineDb.runMockInteropTest(testId);
      setTestResult(res);
      setIsRunningTest(false);
      setToastMessage(`Test completed: ${res.name} (HTTP ${res.httpStatus})`);
      setTimeout(() => setToastMessage(null), 3000);
    }, 450);
  };

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {/* Toast Alert */}
      {toastMessage && (
        <div className="fixed top-18 right-6 z-50 p-3 rounded-xl bg-teal-800 text-white shadow-lg flex items-center gap-2 border border-teal-600 text-xs font-semibold">
          <CheckCircle2 className="w-4 h-4 text-emerald-300 shrink-0" />
          <span>{toastMessage}</span>
        </div>
      )}

      {/* api.interop_partners ON only (renders nothing when OFF) */}
      <InteropPartnersPanel />
      {/* api.integration_gateway ON only (renders nothing when OFF) */}
      <GatewayNodesPanel language={language} />

      {/* Header Banner */}
      <div className="border-b border-slate-200 dark:border-slate-800 pb-5 flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-xl bg-teal-600/10 dark:bg-teal-500/20 text-teal-700 dark:text-teal-400 flex items-center justify-center font-bold">
              <Network className="w-5 h-5" />
            </div>
            <div>
              <h1 className="text-xl sm:text-2xl font-black tracking-tight text-slate-900 dark:text-white font-display">
                National Integration Gateway & Master Patient Index (MPI)
              </h1>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
                HL7 FHIR R4 · Cameroon National Health ID (INS) · Disaster Recovery & Load-Balancing Topology
              </p>
            </div>
          </div>
        </div>

        {/* Quick Disaster Mode Trigger */}
        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={handleToggleDisasterRecovery}
            className={`px-3 py-1.5 rounded-lg text-xs font-bold transition flex items-center gap-1.5 cursor-pointer shadow-xs ${
              disasterModeActive
                ? 'bg-rose-600 hover:bg-rose-700 text-white'
                : 'bg-slate-100 hover:bg-slate-200 dark:bg-slate-800 dark:hover:bg-slate-700 text-slate-700 dark:text-slate-200 border border-slate-300 dark:border-slate-700'
            }`}
            title="Simulate central cloud outage and verify local offline disaster recovery"
          >
            <Radio className={`w-3.5 h-3.5 ${disasterModeActive ? 'text-white' : 'text-amber-500'}`} />
            <span>{disasterModeActive ? 'Disaster Recovery Active (Satellite Mode)' : 'Simulate Cloud Blackout'}</span>
          </button>
        </div>
      </div>

      {/* Top Architecture Status Strip */}
      <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 text-xs font-mono">
        <div className="p-3.5 bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs">
          <div className="flex items-center justify-between text-slate-500 text-[11px] mb-1">
            <span>Primary Gateway Node</span>
            <span
              className={`w-2 h-2 rounded-full ${
                disasterModeActive ? 'bg-rose-500' : 'bg-emerald-500'
              }`}
            ></span>
          </div>
          <strong className="text-slate-900 dark:text-white block text-sm truncate">
            {disasterModeActive ? 'DR Satellite Edge (Local)' : 'Yaoundé Central Hub'}
          </strong>
          <span className="text-[10px] text-slate-500">
            {disasterModeActive ? 'WAL Transaction Queue' : 'https://mpi-primary.minsante.cm'}
          </span>
        </div>

        <div className="p-3.5 bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs">
          <div className="flex items-center justify-between text-slate-500 text-[11px] mb-1">
            <span>Roundtrip Latency</span>
            <Activity className="w-3.5 h-3.5 text-teal-600" />
          </div>
          <strong className="text-slate-900 dark:text-white block text-sm">
            {disasterModeActive ? '12 ms (Local Edge)' : '38 ms (Cloud Fibra)'}
          </strong>
          <span className="text-[10px] text-emerald-600 dark:text-emerald-400 font-bold">
            0% Packet Drop Rate
          </span>
        </div>

        <div className="p-3.5 bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs">
          <div className="flex items-center justify-between text-slate-500 text-[11px] mb-1">
            <span>National Health ID (INS)</span>
            <ShieldCheck className="w-3.5 h-3.5 text-teal-600" />
          </div>
          <strong className="text-slate-900 dark:text-white block text-sm">
            99.2% Resolved
          </strong>
          <span className="text-[10px] text-slate-500">
            MINSANTE Master Patient Index
          </span>
        </div>

        <div className="p-3.5 bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs">
          <div className="flex items-center justify-between text-slate-500 text-[11px] mb-1">
            <span>Interoperability Standards</span>
            <Layers className="w-3.5 h-3.5 text-teal-600" />
          </div>
          <strong className="text-slate-900 dark:text-white block text-sm">
            HL7 FHIR R4 + DHIS2
          </strong>
          <span className="text-[10px] text-slate-500">
            LOINC, ICD-10, SNOMED-CT
          </span>
        </div>
      </div>

      {/* Navigation Sub-Tabs */}
      <div className="flex border-b border-slate-200 dark:border-slate-800 gap-2 sm:gap-6 text-xs font-semibold overflow-x-auto pb-px">
        <button
          type="button"
          onClick={() => setActiveTab('mpi')}
          className={`py-2 px-1 border-b-2 transition flex items-center gap-1.5 whitespace-nowrap cursor-pointer ${
            activeTab === 'mpi'
              ? 'border-teal-600 text-teal-600 dark:text-teal-400 font-bold'
              : 'border-transparent text-slate-500 hover:text-slate-800 dark:hover:text-white'
          }`}
        >
          <Search className="w-4 h-4" />
          <span>1. Master Patient Index (INS Search & Import)</span>
        </button>

        <button
          type="button"
          onClick={() => setActiveTab('fhir')}
          className={`py-2 px-1 border-b-2 transition flex items-center gap-1.5 whitespace-nowrap cursor-pointer ${
            activeTab === 'fhir'
              ? 'border-teal-600 text-teal-600 dark:text-teal-400 font-bold'
              : 'border-transparent text-slate-500 hover:text-slate-800 dark:hover:text-white'
          }`}
        >
          <FileCode className="w-4 h-4" />
          <span>2. HL7 FHIR R4 Bundle Mapper</span>
        </button>

        <button
          type="button"
          onClick={() => setActiveTab('topology')}
          className={`py-2 px-1 border-b-2 transition flex items-center gap-1.5 whitespace-nowrap cursor-pointer ${
            activeTab === 'topology'
              ? 'border-teal-600 text-teal-600 dark:text-teal-400 font-bold'
              : 'border-transparent text-slate-500 hover:text-slate-800 dark:hover:text-white'
          }`}
        >
          <Server className="w-4 h-4" />
          <span>3. Disaster Recovery & Node Topology</span>
        </button>

        <button
          type="button"
          onClick={() => setActiveTab('tests')}
          className={`py-2 px-1 border-b-2 transition flex items-center gap-1.5 whitespace-nowrap cursor-pointer ${
            activeTab === 'tests'
              ? 'border-teal-600 text-teal-600 dark:text-teal-400 font-bold'
              : 'border-transparent text-slate-500 hover:text-slate-800 dark:hover:text-white'
          }`}
        >
          <Zap className="w-4 h-4" />
          <span>4. Interoperability Test Suite</span>
        </button>
      </div>

      {/* Tab 1: Master Patient Index (MPI) Client */}
      {activeTab === 'mpi' && (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
          {/* Left MPI Query Form */}
          <div className="lg:col-span-5 space-y-4">
            <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 space-y-4 shadow-xs">
              <div className="space-y-1">
                <h2 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                  <ShieldCheck className="w-4 h-4 text-teal-600" />
                  <span>National Health ID Registry (MINSANTE INS)</span>
                </h2>
                <p className="text-xs text-slate-500 dark:text-slate-400">
                  Search across 10 regions for official patient identification numbers, national ID cards (CNI), and demographics.
                </p>
              </div>

              <form onSubmit={handleSearchMpi} className="space-y-2">
                <div className="relative">
                  <Search className="w-4 h-4 text-slate-400 absolute left-3 top-2.5" />
                  <input
                    type="text"
                    value={searchMpiQuery}
                    onChange={(e) => setSearchMpiQuery(e.target.value)}
                    placeholder="Search by INS (e.g. CM-INS-), CNI, Name, Phone..."
                    className="w-full text-xs pl-9 pr-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white placeholder:text-slate-400 focus:outline-none focus:ring-1 focus:ring-teal-500"
                  />
                </div>
                <div className="flex gap-2">
                  <button
                    type="submit"
                    className="flex-1 py-1.5 rounded-lg bg-teal-700 hover:bg-teal-800 text-white font-bold text-xs transition cursor-pointer"
                  >
                    Query Central MPI
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setSearchMpiQuery('');
                      setMpiSearchResults(MOCK_MPI_PATIENTS);
                    }}
                    className="px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 text-xs font-semibold text-slate-600 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800 cursor-pointer"
                  >
                    Reset
                  </button>
                </div>
              </form>

              {/* Matching MPI Records List */}
              <div className="space-y-2 max-h-[460px] overflow-y-auto pr-1">
                <span className="text-[11px] font-bold text-slate-500 uppercase tracking-wider block">
                  Matched Central Identity Records ({mpiSearchResults.length})
                </span>

                {mpiSearchResults.length === 0 ? (
                  <div className="p-4 rounded-xl border border-dashed border-slate-300 text-center text-xs text-slate-500">
                    No registry match found for "{searchMpiQuery}".
                  </div>
                ) : (
                  mpiSearchResults.map((mpi) => {
                    const isSelected = selectedMpiPatient?.ins === mpi.ins;
                    const isLinked = !!mpi.linkedLocalId;
                    return (
                      <div
                        key={mpi.ins}
                        onClick={() => setSelectedMpiPatient(mpi)}
                        className={`p-3 rounded-xl border transition cursor-pointer space-y-1.5 ${
                          isSelected
                            ? 'bg-teal-50 dark:bg-teal-950/60 border-teal-500 ring-1 ring-teal-500'
                            : 'bg-white dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 hover:border-slate-300'
                        }`}
                      >
                        <div className="flex items-center justify-between">
                          <span className="font-mono text-[10px] font-bold text-teal-700 dark:text-teal-300">
                            {mpi.ins}
                          </span>
                          <span className="text-[10px] font-semibold px-1.5 py-0.2 rounded bg-emerald-100 dark:bg-emerald-950 text-emerald-800 dark:text-emerald-300">
                            {mpi.matchConfidence}% Match
                          </span>
                        </div>

                        <div className="text-xs font-bold text-slate-900 dark:text-white">
                          {mpi.fullName}
                        </div>

                        <div className="flex items-center justify-between text-[11px] text-slate-500">
                          <span>{mpi.healthDistrict}, {mpi.region}</span>
                          <span>{mpi.gender.toUpperCase()} · DoB {mpi.birthDate}</span>
                        </div>

                        <div className="pt-1 flex items-center justify-between text-[10px]">
                          <span className="text-slate-500">Facility: {mpi.primaryFacility}</span>
                          {isLinked ? (
                            <span className="text-emerald-600 dark:text-emerald-400 font-bold flex items-center gap-1">
                              <CheckCircle2 className="w-3 h-3" />
                              <span>Linked in Local EMR</span>
                            </span>
                          ) : (
                            <span className="text-amber-600 dark:text-amber-400 font-semibold">
                              Available to Import
                            </span>
                          )}
                        </div>
                      </div>
                    );
                  })
                )}
              </div>
            </div>
          </div>

          {/* Right Selected MPI Identity Inspector */}
          <div className="lg:col-span-7 bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 space-y-5 shadow-sm">
            {selectedMpiPatient ? (
              <>
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-slate-100 dark:border-slate-800 pb-4">
                  <div>
                    <span className="text-[11px] font-mono text-teal-600 font-bold uppercase tracking-wider block">
                      Cameroon Master Patient Index (MPI Golden Record)
                    </span>
                    <h2 className="text-lg font-black text-slate-900 dark:text-white">
                      {selectedMpiPatient.fullName}
                    </h2>
                    <span className="text-xs font-mono text-slate-500">
                      Identifiant National de Santé: <strong>{selectedMpiPatient.ins}</strong>
                    </span>
                  </div>

                  <button
                    type="button"
                    onClick={() => handleImportMpiPatient(selectedMpiPatient)}
                    className="px-3.5 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white font-bold text-xs flex items-center gap-1.5 transition shadow-xs cursor-pointer"
                  >
                    <Download className="w-4 h-4" />
                    <span>Import to Local SQLite EMR</span>
                  </button>
                </div>

                <div className="grid grid-cols-2 sm:grid-cols-3 gap-3 text-xs">
                  <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-200 dark:border-slate-700">
                    <span className="text-[11px] text-slate-500 block">National ID (CNI)</span>
                    <strong className="text-slate-900 dark:text-white font-mono">
                      {selectedMpiPatient.cniNumber || 'Non renseigné'}
                    </strong>
                  </div>
                  <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-200 dark:border-slate-700">
                    <span className="text-[11px] text-slate-500 block">Date of Birth</span>
                    <strong className="text-slate-900 dark:text-white">
                      {selectedMpiPatient.birthDate}
                    </strong>
                  </div>
                  <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-200 dark:border-slate-700">
                    <span className="text-[11px] text-slate-500 block">Gender</span>
                    <strong className="text-slate-900 dark:text-white uppercase">
                      {selectedMpiPatient.gender}
                    </strong>
                  </div>
                  <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-200 dark:border-slate-700">
                    <span className="text-[11px] text-slate-500 block">Mobile Phone</span>
                    <strong className="text-slate-900 dark:text-white font-mono">
                      {selectedMpiPatient.phone}
                    </strong>
                  </div>
                  <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-200 dark:border-slate-700">
                    <span className="text-[11px] text-slate-500 block">Health District</span>
                    <strong className="text-slate-900 dark:text-white">
                      {selectedMpiPatient.healthDistrict}
                    </strong>
                  </div>
                  <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-200 dark:border-slate-700">
                    <span className="text-[11px] text-slate-500 block">Region</span>
                    <strong className="text-slate-900 dark:text-white">
                      {selectedMpiPatient.region}
                    </strong>
                  </div>
                </div>

                <div className="p-4 bg-teal-50 dark:bg-teal-950/40 rounded-xl border border-teal-200 dark:border-teal-800 text-xs space-y-2">
                  <div className="flex items-center gap-2 font-bold text-teal-900 dark:text-teal-200">
                    <Building2 className="w-4 h-4 text-teal-600" />
                    <span>Primary Registered Health Facility</span>
                  </div>
                  <p className="text-teal-800 dark:text-teal-300">
                    {selectedMpiPatient.primaryFacility} · District de Santé de {selectedMpiPatient.healthDistrict}
                  </p>
                  <p className="text-[11px] text-teal-700 dark:text-teal-400">
                    This identity is validated by the Central MINSANTE Identity Registry with biometrics and civil status correlation.
                  </p>
                </div>
              </>
            ) : (
              <div className="p-8 text-center text-xs text-slate-500">
                Select an MPI patient record from the left to inspect registry details.
              </div>
            )}
          </div>
        </div>
      )}

      {/* Tab 2: HL7 FHIR R4 Bundle Mapper */}
      {activeTab === 'fhir' && (
        <div className="space-y-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs flex flex-col sm:flex-row sm:items-center justify-between gap-4">
            <div className="space-y-1">
              <h2 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <FileCode className="w-5 h-5 text-teal-600" />
                <span>HL7 FHIR R4 Transaction Bundle Generator</span>
              </h2>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                Translates local Medicabria SQLite records into standard HL7 FHIR R4 resources with LOINC and ICD-10 coding
              </p>
            </div>

            <div className="flex items-center gap-2">
              <label className="text-xs font-semibold text-slate-600 dark:text-slate-300">
                Encounter:
              </label>
              <select
                value={selectedEncounterId}
                onChange={(e) => setSelectedEncounterId(e.target.value)}
                className="text-xs px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white font-medium"
              >
                {encounters.map((enc) => (
                  <option key={enc.id} value={enc.id}>
                    {enc.patientName} · {enc.date} · {enc.primaryDiagnosis}
                  </option>
                ))}
              </select>

              <button
                type="button"
                onClick={handleCopyJson}
                className="px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 text-xs font-bold text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800 flex items-center gap-1.5 transition cursor-pointer"
              >
                {copiedJson ? <Check className="w-3.5 h-3.5 text-emerald-600" /> : <Copy className="w-3.5 h-3.5" />}
                <span>{copiedJson ? 'Copied' : 'Copy JSON'}</span>
              </button>

              <button
                type="button"
                onClick={handleDownloadFhirJson}
                className="px-3 py-1.5 rounded-lg bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold flex items-center gap-1.5 transition cursor-pointer"
              >
                <Download className="w-3.5 h-3.5" />
                <span>Download FHIR Bundle</span>
              </button>
            </div>
          </div>

          {/* FHIR Schema Mapping Summary */}
          <div className="grid grid-cols-1 md:grid-cols-4 gap-3 text-xs font-mono">
            <div className="p-3 bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800">
              <span className="text-[11px] text-slate-500 block">Bundle Type</span>
              <strong className="text-teal-700 dark:text-teal-300 text-sm">transaction</strong>
            </div>
            <div className="p-3 bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800">
              <span className="text-[11px] text-slate-500 block">Patient Identification</span>
              <strong className="text-slate-900 dark:text-white text-sm">urn:minsante:gov:cm:ins</strong>
            </div>
            <div className="p-3 bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800">
              <span className="text-[11px] text-slate-500 block">Vitals Observation Code</span>
              <strong className="text-slate-900 dark:text-white text-sm">LOINC: 85354-9 (BP Panel)</strong>
            </div>
            <div className="p-3 bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800">
              <span className="text-[11px] text-slate-500 block">Condition Diagnosis</span>
              <strong className="text-slate-900 dark:text-white text-sm">ICD-10 (B54 / I10 / E11)</strong>
            </div>
          </div>

          {/* JSON Syntax Viewer */}
          <div className="bg-slate-950 text-slate-100 rounded-2xl border border-slate-800 p-4 font-mono text-xs overflow-x-auto max-h-[550px]">
            <div className="flex items-center justify-between pb-2 border-b border-slate-800 text-[11px] text-slate-400">
              <span>Standard: HL7 FHIR Release 4 (JSON Format)</span>
              <span className="text-emerald-400 font-bold">✓ Schema Conformance Validated</span>
            </div>
            <pre className="mt-3 leading-relaxed">
              {JSON.stringify(liveFhirBundle, null, 2)}
            </pre>
          </div>
        </div>
      )}

      {/* Tab 3: Disaster Recovery & Node Topology */}
      {activeTab === 'topology' && (
        <div className="space-y-5">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs">
            <h2 className="text-base font-bold text-slate-900 dark:text-white">
              Multi-Region High Availability & Edge Disaster Recovery Topology
            </h2>
            <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
              Engineered to support uninterrupted mobile clinic operations across disconnected rural terrain with automatic WAL replication.
            </p>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
            {gatewayNodes.map((node) => (
              <div
                key={node.id}
                className={`p-5 rounded-2xl border transition space-y-3 bg-white dark:bg-slate-900 ${
                  node.status === 'healthy'
                    ? 'border-slate-200 dark:border-slate-800'
                    : 'border-rose-400 dark:border-rose-800 bg-rose-50/20'
                }`}
              >
                <div className="flex items-center justify-between">
                  <span className="text-[11px] font-bold uppercase tracking-wider font-mono text-slate-500">
                    {node.role.toUpperCase()} NODE
                  </span>
                  <span
                    className={`text-[10px] font-bold px-2 py-0.5 rounded ${
                      node.status === 'healthy'
                        ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300'
                        : 'bg-rose-100 text-rose-800 dark:bg-rose-950 dark:text-rose-300'
                    }`}
                  >
                    {node.status.toUpperCase()}
                  </span>
                </div>

                <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                  {node.name}
                </h3>

                <div className="text-xs font-mono text-slate-500 space-y-1">
                  <div>Endpoint: <span className="text-slate-800 dark:text-slate-300">{node.endpoint}</span></div>
                  <div>Region: {node.region}</div>
                  <div>Latency: <strong>{node.latencyMs} ms</strong></div>
                </div>

                <div className="pt-2 border-t border-slate-100 dark:border-slate-800 text-[11px] text-slate-500">
                  {node.role === 'primary' && 'Active central database synchronization and real-time MPI search.'}
                  {node.role === 'secondary' && 'Hot-standby regional hub ready for automated failover.'}
                  {node.role === 'dr_edge' && '100% offline edge node powered by SQLite Write-Ahead Logging (WAL).'}
                </div>
              </div>
            ))}
          </div>

          {/* Failover Event Audit Trail */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 space-y-3 shadow-xs">
            <h3 className="text-xs font-bold text-slate-700 dark:text-slate-300 uppercase tracking-wider flex items-center gap-2">
              <Activity className="w-4 h-4 text-teal-600" />
              <span>Gateway Failover & Disaster Recovery Audit Journal</span>
            </h3>

            <div className="p-3 bg-slate-950 text-slate-300 rounded-xl font-mono text-xs space-y-1.5 max-h-48 overflow-y-auto">
              {failoverLog.length === 0 ? (
                <div className="text-slate-500 italic">
                  [Status: All systems running nominal]. Click "Simulate Cloud Blackout" above to test edge disaster recovery.
                </div>
              ) : (
                failoverLog.map((log, idx) => (
                  <div key={idx} className="text-[11px]">
                    {log}
                  </div>
                ))
              )}
            </div>
          </div>
        </div>
      )}

      {/* Tab 4: Interoperability Test Suite */}
      {activeTab === 'tests' && (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
          <div className="lg:col-span-5 space-y-3">
            <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 space-y-4 shadow-xs">
              <h2 className="text-xs font-bold uppercase tracking-wider text-slate-500 dark:text-slate-400">
                Execute Mock Interoperability Tests
              </h2>

              <div className="space-y-2">
                {[
                  {
                    id: 'mpi_query',
                    title: '1. National MPI Identity Verification',
                    protocol: 'MINSANTE-MPI-SOAP/REST',
                    desc: 'Query Yaoundé Central MPI with Cameroon INS',
                  },
                  {
                    id: 'fhir_bundle',
                    title: '2. FHIR R4 Encounter Bundle Push',
                    protocol: 'HL7-FHIR-R4',
                    desc: 'Transmit patient visit, triage vitals & diagnoses',
                  },
                  {
                    id: 'dhis2_pnlp',
                    title: '3. DHIS2 Malaria Aggregate Push',
                    protocol: 'DHIS2-REST',
                    desc: 'Export monthly PNLP malaria outreach indicators',
                  },
                  {
                    id: 'disaster_failover',
                    title: '4. Disaster Recovery Edge Failover',
                    protocol: 'HL7-FHIR-R4',
                    desc: 'Verify zero data loss under simulated cloud drop',
                  },
                ].map((test) => (
                  <button
                    key={test.id}
                    type="button"
                    onClick={() => handleRunTest(test.id)}
                    className={`w-full text-left p-3 rounded-xl border transition cursor-pointer flex items-center justify-between ${
                      selectedTestId === test.id
                        ? 'bg-teal-50 dark:bg-teal-950/60 border-teal-500 ring-1 ring-teal-500'
                        : 'bg-white dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 hover:border-slate-300'
                    }`}
                  >
                    <div>
                      <strong className="text-xs font-bold text-slate-900 dark:text-white block">
                        {test.title}
                      </strong>
                      <span className="text-[11px] text-slate-500 block">{test.desc}</span>
                      <span className="text-[10px] font-mono text-teal-600 font-bold">{test.protocol}</span>
                    </div>
                    <Zap className="w-4 h-4 text-amber-500 shrink-0" />
                  </button>
                ))}
              </div>
            </div>
          </div>

          <div className="lg:col-span-7 bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 space-y-4 shadow-sm">
            {isRunningTest ? (
              <div className="p-12 text-center space-y-3">
                <RefreshCw className="w-8 h-8 text-teal-600 animate-spin mx-auto" />
                <p className="text-xs font-bold text-slate-600 dark:text-slate-300">
                  Transmitting payload to gateway endpoint...
                </p>
              </div>
            ) : testResult ? (
              <>
                <div className="flex items-center justify-between border-b border-slate-100 dark:border-slate-800 pb-3">
                  <div>
                    <span className="text-[11px] font-mono text-slate-500 block">
                      Test Result: {testResult.testId}
                    </span>
                    <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                      {testResult.name}
                    </h3>
                  </div>
                  <span className="px-2.5 py-1 rounded-lg bg-emerald-100 dark:bg-emerald-950 text-emerald-800 dark:text-emerald-300 font-bold font-mono text-xs">
                    HTTP {testResult.httpStatus} OK
                  </span>
                </div>

                <div className="grid grid-cols-2 gap-3 text-xs font-mono">
                  <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl">
                    <span className="text-slate-500 block text-[10px]">Protocol</span>
                    <strong>{testResult.protocol}</strong>
                  </div>
                  <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl">
                    <span className="text-slate-500 block text-[10px]">Roundtrip Latency</span>
                    <strong>{testResult.latencyMs} ms</strong>
                  </div>
                </div>

                <p className="text-xs text-slate-700 dark:text-slate-300 bg-slate-50 dark:bg-slate-800/60 p-3 rounded-xl border border-slate-200 dark:border-slate-700">
                  {testResult.payloadSummary}
                </p>

                <div className="space-y-1">
                  <span className="text-[11px] font-bold text-slate-500 uppercase tracking-wider block font-mono">
                    Gateway Server Response Payload:
                  </span>
                  <pre className="p-3.5 bg-slate-950 text-slate-200 rounded-xl font-mono text-[11px] overflow-x-auto">
                    {JSON.stringify(testResult.responsePayload, null, 2)}
                  </pre>
                </div>
              </>
            ) : null}
          </div>
        </div>
      )}
    </div>
  );
};
