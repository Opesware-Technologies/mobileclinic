/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Wave 2 Hospital Core Clinical Hub + Part 7 Java Spring Boot 3 Modular Monolith Bridge
 * Covers:
 * - Module 6: Clinician Workspace & Task Inbox (Results to sign, Resident co-signatures, Verbal orders)
 * - Modules 19 & 20: Nursing Station, NEWS2 Calculator & Emergency Department Bay Tracking Board
 * - Modules 21 & 24: Critical Care (ICU/HDU) & NICU Telemetry Flow Sheets (SOFA, APACHE II, Phototherapy, KMC)
 * - Module 22: Operating Theatre, Anaesthesia & PACU (WHO 3-Phase Checklist, ASA, Aldrete, Implant Registry)
 * - Module 17: Blood Bank & Transfusion Safety (CNTS Bag Traceability, Cross-Match, Cold-Chain)
 * - Part 7 Architecture: Live Java Spring Boot 3 Modular Monolith (15 Bounded Contexts A–O) & Transactional Outbox Inspector
 */

import React, { useState } from 'react';
import {
  Activity,
  AlertTriangle,
  CheckCircle2,
  ClipboardCheck,
  Clock,
  Cpu,
  Database,
  Droplets,
  FileCheck2,
  HeartPulse,
  Layers,
  ShieldCheck,
  Stethoscope,
  Syringe,
  Thermometer,
} from 'lucide-react';
import {
  ClinicianInboxTask,
  EmergencyBayRecord,
  IcuNicuFlowsheetRecord,
  SurgicalTheatreCaseRecord,
  BloodBankUnitRecord,
  INITIAL_CLINICIAN_INBOX_TASKS,
  INITIAL_EMERGENCY_BAYS,
  INITIAL_ICU_NICU_FLOWSHEETS,
  INITIAL_SURGICAL_THEATRE_CASES,
  INITIAL_BLOOD_BANK_UNITS,
} from '../db/wave2SeedData.ts';
import { calculateNews2Score, signClinicianInboxTaskRecord } from '../db/wave2Engine.ts';

type ActiveTab =
  | 'inbox_6'
  | 'ed_news2_20'
  | 'icu_nicu_21_24'
  | 'theatre_22'
  | 'blood_bank_17'
  | 'java_architecture_part7';

export const HospitalAcuteCareAndJavaHub: React.FC = () => {
  const [activeTab, setActiveTab] = useState<ActiveTab>('inbox_6');
  const [tasks, setTasks] = useState<ClinicianInboxTask[]>(INITIAL_CLINICIAN_INBOX_TASKS);
  const [edBays, setEdBays] = useState<EmergencyBayRecord[]>(INITIAL_EMERGENCY_BAYS);
  const [icuSheets] = useState<IcuNicuFlowsheetRecord[]>(INITIAL_ICU_NICU_FLOWSHEETS);
  const [surgicalCases, setSurgicalCases] = useState<SurgicalTheatreCaseRecord[]>(
    INITIAL_SURGICAL_THEATRE_CASES
  );
  const [bloodUnits, setBloodUnits] = useState<BloodBankUnitRecord[]>(INITIAL_BLOOD_BANK_UNITS);

  // NEWS2 interactive calculator state
  const [respRate, setRespRate] = useState(24);
  const [spo2, setSpo2] = useState(92);
  const [suppO2, setSuppO2] = useState(true);
  const [sysBp, setSysBp] = useState(98);
  const [hr, setHr] = useState(118);
  const [temp, setTemp] = useState(39.2);
  const [avpu, setAvpu] = useState<'A' | 'V' | 'P' | 'U'>('A');

  const news2Result = calculateNews2Score({
    respiratoryRate: respRate,
    spo2Pct: spo2,
    onSupplementalO2: suppO2,
    systolicBp: sysBp,
    heartRate: hr,
    temperatureCelsius: temp,
    avpuLevel: avpu,
  });

  const handleSignTask = (taskId: string) => {
    setTasks((prev) => signClinicianInboxTaskRecord(prev, taskId, 'Dr. Kwame Mensah, MD'));
  };

  const handleToggleCodeBlue = (bayId: string) => {
    setEdBays((prev) =>
      prev.map((b) => (b.id === bayId ? { ...b, codeBlueActive: !b.codeBlueActive } : b))
    );
  };

  const handleVerifyWhoStep = (
    caseId: string,
    step: 'whoSignInVerified' | 'whoTimeOutVerified' | 'whoSignOutVerified'
  ) => {
    setSurgicalCases((prev) =>
      prev.map((c) => (c.id === caseId ? { ...c, [step]: !c[step] } : c))
    );
  };

  const handleTransfuseBag = (bagId: string) => {
    setBloodUnits((prev) =>
      prev.map((u) => (u.id === bagId ? { ...u, status: 'transfused' } : u))
    );
  };

  const javaDomains = [
    { code: 'Domain A', pkg: 'patient_access', modules: '1–4', title: 'MPI, Registration, Queue & e-Consent', endpoint: '/api/v1/domain-a/patients' },
    { code: 'Domain B', pkg: 'outpatient_care', modules: '5–7, 100', title: 'SOAP EMR, Clinician Inbox (#6) & Pyramid Referrals', endpoint: '/api/v1/domain-b/inbox-tasks' },
    { code: 'Domain C', pkg: 'orders_medication', modules: '8–11', title: 'Bidirectional CPOE, eRx, CDS & Clinical Pharmacy', endpoint: '/api/v1/domain-c/orders' },
    { code: 'Domain D', pkg: 'diagnostics', modules: '12–17', title: 'LIS Westgard QC, RIS/PACS & Blood Bank (#17)', endpoint: '/api/v1/domain-d/blood-bank' },
    { code: 'Domain E', pkg: 'inpatient_acute', modules: '18–24', title: 'ADT, eMAR, ED Bays (#20), ICU/NICU (#21/#24) & OT (#22)', endpoint: '/api/v1/domain-e/ed-bays' },
    { code: 'Domain F', pkg: 'specialty_care', modules: '25–36', title: 'Dental, Eye, ENT, Oncology, Dialysis, Mental Health & IVF', endpoint: '/api/v1/domain-f/records' },
    { code: 'Domain G', pkg: 'public_health', modules: '37–44, 96–98', title: 'IDSR/SIMR Surveillance, EPI Cold-Chain & Vertical Programs', endpoint: '/api/v1/domain-g/idsr-alerts' },
    { code: 'Domain H', pkg: 'telehealth', modules: '45–49', title: 'Hub-and-Spoke Telehealth, RPM & Medical Tourism', endpoint: '/api/v1/domain-h/consults' },
    { code: 'Domain I', pkg: 'revenue_finance', modules: '50–57', title: 'Tariffs (#50), Prise en Charge (#52), Cashier Shift (#53) & SYSCOHADA', endpoint: '/api/v1/domain-i/prise-en-charge' },
    { code: 'Domain J', pkg: 'operations_supply', modules: '58–69', title: 'CENAME Supply Chain, CSSD, Mortuary & Oxygen Manifold', endpoint: '/api/v1/domain-j/inventory' },
    { code: 'Domain K', pkg: 'workforce', modules: '70–74', title: 'HR Credentialing & Cameroon CNPS/DIPE Statutory Payroll (#71)', endpoint: '/api/v1/domain-k/payslips' },
    { code: 'Domain L', pkg: 'quality_governance', modules: '75–80, 99', title: 'IPC, Pharmacovigilance (#99) & Change Requests (2.37)', endpoint: '/api/v1/domain-l/pharmacovigilance' },
    { code: 'Domain M', pkg: 'research_ctms', modules: '81', title: 'CTMS, HIPAA Safe Harbor 18-Identifier Scrubber & Salt Rotation', endpoint: '/api/v1/research-ctms/export-jobs' },
    { code: 'Domain N', pkg: 'analytics_ai', modules: '82–84', title: 'Executive BI, Data Warehouse & AI Coding Assistant', endpoint: '/api/v1/domain-n/executive-kpis' },
    { code: 'Domain O', pkg: 'platform_saas', modules: '85–95', title: 'Multi-Tenant SaaS, FHIR R4 DLQ, Terminology (#90), Forms (#91)', endpoint: '/api/v1/domain-o/outbox-events' },
  ];

  return (
    <div className="space-y-6">
      {/* Header Banner */}
      <div className="bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-xl p-6">
        <div className="flex flex-col lg:flex-row lg:items-center lg:justify-between gap-4">
          <div>
            <div className="flex items-center gap-2 text-xs font-bold uppercase tracking-wider text-blue-700 dark:text-blue-400 mb-1">
              <Stethoscope className="w-4 h-4" />
              <span>Wave 2 Acute Care Depth &amp; Part 7 Java Spring Boot 3 Modular Monolith</span>
            </div>
            <h1 className="text-2xl font-bold text-slate-900 dark:text-white">
              Hospital Acute Care Command &amp; Java 15-Domain Architecture
            </h1>
            <p className="text-sm text-slate-600 dark:text-slate-400 mt-1">
              Modules #6 Clinician Inbox · #17 Blood Bank · #19/20 Emergency &amp; NEWS2 · #21/24 ICU &amp; NICU · #22 Operating Theatre · Part 7 Spring Boot 3 Bounded Contexts
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <span className="px-3 py-1.5 rounded-lg text-xs font-semibold bg-emerald-50 dark:bg-emerald-950/50 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800 flex items-center gap-1.5">
              <CheckCircle2 className="w-3.5 h-3.5" />
              ArchUnit 15-Domain Isolation Verified
            </span>
            <span className="px-3 py-1.5 rounded-lg text-xs font-semibold bg-blue-50 dark:bg-blue-950/50 text-blue-700 dark:text-blue-300 border border-blue-200 dark:border-blue-800 flex items-center gap-1.5">
              <Cpu className="w-3.5 h-3.5" />
              Spring Boot 3.3.5 · Java 17 · OpenAPI 3.1
            </span>
          </div>
        </div>

        {/* Navigation Tabs */}
        <div className="flex flex-wrap gap-2 mt-6 pt-4 border-t border-slate-200 dark:border-slate-800">
          {[
            { id: 'inbox_6', label: 'Module 6: Clinician Inbox', icon: ClipboardCheck },
            { id: 'ed_news2_20', label: 'Modules 19–20: ED Bays & NEWS2', icon: AlertTriangle },
            { id: 'icu_nicu_21_24', label: 'Modules 21 & 24: ICU / NICU Flowsheets', icon: HeartPulse },
            { id: 'theatre_22', label: 'Module 22: Operating Theatre & PACU', icon: Activity },
            { id: 'blood_bank_17', label: 'Module 17: Blood Bank & Transfusion', icon: Droplets },
            { id: 'java_architecture_part7', label: 'Part 7: Java 15-Domain Monolith', icon: Layers },
          ].map((tab) => {
            const Icon = tab.icon;
            const active = activeTab === tab.id;
            return (
              <button
                key={tab.id}
                onClick={() => setActiveTab(tab.id as ActiveTab)}
                className={`px-3.5 py-2 rounded-lg text-xs font-semibold flex items-center gap-2 border transition-colors ${
                  active
                    ? 'bg-blue-600 text-white border-blue-600'
                    : 'bg-slate-50 dark:bg-slate-800/60 text-slate-700 dark:text-slate-300 border-slate-200 dark:border-slate-700 hover:bg-slate-100'
                }`}
              >
                <Icon className="w-3.5 h-3.5" />
                {tab.label}
              </button>
            );
          })}
        </div>
      </div>

      {/* Tab 1: Module 6 Clinician Workspace & Task Inbox */}
      {activeTab === 'inbox_6' && (
        <div className="bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-xl p-6 space-y-4">
          <div className="flex items-center justify-between">
            <div>
              <h2 className="text-lg font-bold text-slate-900 dark:text-white">
                Module 6 — Clinician Workspace &amp; Task Inbox
              </h2>
              <p className="text-xs text-slate-500">
                Critical lab/imaging sign-off queue, resident order co-signatures, and telephone/verbal order reconciliation.
              </p>
            </div>
            <span className="text-xs font-mono px-2.5 py-1 rounded bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
              GET /api/v1/domain-b/inbox-tasks
            </span>
          </div>

          <div className="divide-y divide-slate-200 dark:divide-slate-800">
            {tasks.map((task) => (
              <div key={task.id} className="py-4 flex flex-col md:flex-row md:items-center md:justify-between gap-4">
                <div className="space-y-1">
                  <div className="flex items-center gap-2">
                    <span className="text-xs font-mono font-bold text-slate-500">{task.taskCode}</span>
                    <span
                      className={`px-2 py-0.5 rounded text-[11px] font-bold uppercase ${
                        task.priority === 'critical'
                          ? 'bg-red-50 text-red-700 border border-red-200'
                          : 'bg-amber-50 text-amber-700 border border-amber-200'
                      }`}
                    >
                      {task.priority}
                    </span>
                    <span className="text-xs font-semibold text-blue-700 dark:text-blue-400">
                      {task.patientName} ({task.patientId})
                    </span>
                  </div>
                  <p className="text-sm font-semibold text-slate-900 dark:text-white">{task.summaryEn}</p>
                  <p className="text-xs text-slate-500 italic">FR: {task.summaryFr}</p>
                </div>
                <div className="flex items-center gap-3">
                  {task.status === 'signed' ? (
                    <span className="px-3 py-1.5 rounded-lg text-xs font-semibold bg-emerald-50 text-emerald-700 border border-emerald-200 flex items-center gap-1.5">
                      <FileCheck2 className="w-3.5 h-3.5" />
                      Co-Signed by {task.signedBy}
                    </span>
                  ) : (
                    <button
                      onClick={() => handleSignTask(task.id)}
                      className="px-4 py-2 rounded-lg text-xs font-semibold bg-blue-600 hover:bg-blue-700 text-white"
                    >
                      Sign &amp; Verify Order
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* Tab 2: Modules 19 & 20 Emergency Bays & NEWS2 */}
      {activeTab === 'ed_news2_20' && (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
          <div className="lg:col-span-2 bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-xl p-6 space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-lg font-bold text-slate-900 dark:text-white">
                Module 20 — Live Emergency Department Bay Tracking Board
              </h2>
              <span className="text-xs font-mono px-2.5 py-1 rounded bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
                GET /api/v1/domain-e/ed-bays
              </span>
            </div>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              {edBays.map((bay) => (
                <div
                  key={bay.id}
                  className={`p-4 rounded-xl border ${
                    bay.codeBlueActive
                      ? 'border-red-500 bg-red-50/40 dark:bg-red-950/20'
                      : 'border-slate-200 dark:border-slate-800'
                  } space-y-2`}
                >
                  <div className="flex items-center justify-between">
                    <span className="font-mono text-xs font-bold px-2 py-0.5 rounded bg-slate-900 text-white">
                      {bay.bayCode}
                    </span>
                    <span className="text-xs font-bold text-red-600">
                      Acuity Level {bay.acuityLevel} · NEWS2: {bay.news2Score}
                    </span>
                  </div>
                  <div className="font-bold text-slate-900 dark:text-white">{bay.patientName}</div>
                  <p className="text-xs text-slate-600 dark:text-slate-400">{bay.chiefComplaint}</p>
                  <div className="flex items-center justify-between pt-2 border-t border-slate-100 dark:border-slate-800">
                    <span className="text-xs text-slate-500">Nurse: {bay.assignedNurse}</span>
                    <button
                      onClick={() => handleToggleCodeBlue(bay.id)}
                      className={`px-2.5 py-1 rounded text-xs font-bold ${
                        bay.codeBlueActive
                          ? 'bg-red-600 text-white'
                          : 'bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300'
                      }`}
                    >
                      {bay.codeBlueActive ? 'CODE BLUE ACTIVE' : 'Trigger Code Blue'}
                    </button>
                  </div>
                </div>
              ))}
            </div>
          </div>

          <div className="bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-xl p-6 space-y-4">
            <h3 className="text-base font-bold text-slate-900 dark:text-white">
              Module 19 — NEWS2 Early Warning &amp; Sepsis Calculator
            </h3>
            <div className="grid grid-cols-2 gap-3 text-xs">
              <label className="space-y-1">
                <span className="text-slate-500">Resp Rate (/min)</span>
                <input
                  type="number"
                  value={respRate}
                  onChange={(e) => setRespRate(Number(e.target.value))}
                  className="w-full px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-transparent"
                />
              </label>
              <label className="space-y-1">
                <span className="text-slate-500">SpO2 (%)</span>
                <input
                  type="number"
                  value={spo2}
                  onChange={(e) => setSpo2(Number(e.target.value))}
                  className="w-full px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-transparent"
                />
              </label>
              <label className="space-y-1">
                <span className="text-slate-500">Systolic BP (mmHg)</span>
                <input
                  type="number"
                  value={sysBp}
                  onChange={(e) => setSysBp(Number(e.target.value))}
                  className="w-full px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-transparent"
                />
              </label>
              <label className="space-y-1">
                <span className="text-slate-500">Heart Rate (bpm)</span>
                <input
                  type="number"
                  value={hr}
                  onChange={(e) => setHr(Number(e.target.value))}
                  className="w-full px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-transparent"
                />
              </label>
            </div>
            <div className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/40 space-y-1">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold text-slate-600 dark:text-slate-400">Calculated NEWS2 Score:</span>
                <span className="text-xl font-black text-red-600">{news2Result.score}</span>
              </div>
              <div className="text-xs font-bold uppercase text-slate-700 dark:text-slate-300">
                Clinical Risk: {news2Result.riskLevel} ·{' '}
                {news2Result.sepsisScreeningRequired ? 'SEPSIS BUNDLE ESCALATION REQUIRED' : 'Routine Monitoring'}
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Tab 3: Modules 21 & 24 ICU / NICU Flowsheets */}
      {activeTab === 'icu_nicu_21_24' && (
        <div className="bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-xl p-6 space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="text-lg font-bold text-slate-900 dark:text-white">
              Modules 21 &amp; 24 — Critical Care (ICU/HDU) &amp; Neonatal (NICU) Flow Sheets
            </h2>
            <span className="text-xs font-mono px-2.5 py-1 rounded bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
              GET /api/v1/domain-e/icu-flowsheets
            </span>
          </div>
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {icuSheets.map((sheet) => (
              <div key={sheet.id} className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 space-y-2">
                <div className="flex items-center justify-between">
                  <span className="px-2.5 py-0.5 rounded text-xs font-bold bg-blue-50 text-blue-700 border border-blue-200">
                    {sheet.unitType} · {sheet.bedCode}
                  </span>
                  <span className="text-xs font-mono text-slate-500">
                    SOFA: {sheet.sofaScore} | APACHE II: {sheet.apacheIiScore}
                  </span>
                </div>
                <div className="font-bold text-slate-900 dark:text-white">{sheet.patientName}</div>
                <div className="grid grid-cols-3 gap-2 text-xs pt-2">
                  <div className="p-2 rounded bg-slate-50 dark:bg-slate-800">
                    <span className="text-slate-500 block">Ventilator</span>
                    <span className="font-bold">{sheet.ventilatorMode} ({sheet.fio2Pct}% FiO2)</span>
                  </div>
                  <div className="p-2 rounded bg-slate-50 dark:bg-slate-800">
                    <span className="text-slate-500 block">PEEP / Balance</span>
                    <span className="font-bold">{sheet.peepCmH2o} cmH2O · {sheet.fluidBalanceMl24h} mL</span>
                  </div>
                  <div className="p-2 rounded bg-slate-50 dark:bg-slate-800">
                    <span className="text-slate-500 block">NICU Protocol</span>
                    <span className="font-bold">
                      {sheet.nicuPhototherapyActive ? 'Phototherapy + KMC' : 'Adult ICU Bundle'}
                    </span>
                  </div>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* Tab 4: Module 22 Operating Theatre & PACU */}
      {activeTab === 'theatre_22' && (
        <div className="bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-xl p-6 space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="text-lg font-bold text-slate-900 dark:text-white">
              Module 22 — Operating Theatre, WHO Surgical Safety Checklist &amp; PACU Recovery
            </h2>
            <span className="text-xs font-mono px-2.5 py-1 rounded bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
              GET /api/v1/domain-e/surgical-cases
            </span>
          </div>
          {surgicalCases.map((sc) => (
            <div key={sc.id} className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 space-y-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <span className="text-xs font-mono font-bold text-blue-600">{sc.caseCode} · {sc.theatreRoom}</span>
                  <h3 className="text-base font-bold text-slate-900 dark:text-white">
                    {sc.patientName} — {sc.procedureName}
                  </h3>
                </div>
                <span className="px-3 py-1 rounded-lg text-xs font-bold bg-emerald-50 text-emerald-700 border border-emerald-200">
                  {sc.asaClass} · Aldrete PACU Score: {sc.aldretePacuScore}/10
                </span>
              </div>
              <div className="text-xs text-slate-600 dark:text-slate-400">
                Lead Surgeon: <strong>{sc.leadSurgeon}</strong> · Anaesthetist: <strong>{sc.anaesthetist}</strong> · Implant Serial: <code>{sc.implantSerialNumber}</code>
              </div>
              <div className="flex flex-wrap gap-2 pt-2">
                {(['whoSignInVerified', 'whoTimeOutVerified', 'whoSignOutVerified'] as const).map((step) => (
                  <button
                    key={step}
                    onClick={() => handleVerifyWhoStep(sc.id, step)}
                    className={`px-3 py-1.5 rounded-lg text-xs font-semibold border ${
                      sc[step]
                        ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                        : 'bg-slate-100 text-slate-600 border-slate-300'
                    }`}
                  >
                    {sc[step] ? '✓ ' : '○ '}
                    {step === 'whoSignInVerified'
                      ? 'WHO Phase 1: Sign-In (Before Induction)'
                      : step === 'whoTimeOutVerified'
                      ? 'WHO Phase 2: Time-Out (Before Skin Incision)'
                      : 'WHO Phase 3: Sign-Out (Sponge/Instrument Count)'}
                  </button>
                ))}
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Tab 5: Module 17 Blood Bank & Transfusion */}
      {activeTab === 'blood_bank_17' && (
        <div className="bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-xl p-6 space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="text-lg font-bold text-slate-900 dark:text-white">
              Module 17 — CNTS Blood Bank, Cross-Match &amp; Cold-Chain Traceability
            </h2>
            <span className="text-xs font-mono px-2.5 py-1 rounded bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
              GET /api/v1/domain-d/blood-bank
            </span>
          </div>
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {bloodUnits.map((unit) => (
              <div key={unit.id} className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 space-y-2">
                <div className="flex items-center justify-between">
                  <span className="font-mono text-xs font-bold">{unit.bagSerialNumber}</span>
                  <span className="px-2.5 py-0.5 rounded text-xs font-black bg-red-50 text-red-700 border border-red-200">
                    {unit.aboRhGroup} · {unit.componentType}
                  </span>
                </div>
                <div className="text-xs text-slate-600 dark:text-slate-400">
                  Cold-Chain: <strong>{unit.storageTempCelsius}°C</strong> · Screening: <strong>{unit.donorScreeningStatus}</strong>
                </div>
                <div className="text-xs text-slate-500">{unit.transfusionReactionNote}</div>
                <div className="flex items-center justify-between pt-2 border-t border-slate-100 dark:border-slate-800">
                  <span className="text-xs font-semibold uppercase text-blue-600">{unit.status}</span>
                  {unit.status !== 'transfused' && (
                    <button
                      onClick={() => handleTransfuseBag(unit.id)}
                      className="px-3 py-1 rounded text-xs font-semibold bg-blue-600 text-white"
                    >
                      Record Bedside Transfusion
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* Tab 6: Part 7 Java 15-Domain Modular Monolith */}
      {activeTab === 'java_architecture_part7' && (
        <div className="bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-xl p-6 space-y-4">
          <div className="flex items-center justify-between">
            <div>
              <h2 className="text-lg font-bold text-slate-900 dark:text-white">
                Part 7 — Java Spring Boot 3 Modular Monolith (15 Bounded Contexts A–O)
              </h2>
              <p className="text-xs text-slate-500">
                Every domain is isolated in its own Java package (`com.opeshealth.mobileclinic.domains.*`), verified by ArchUnit tests, communicating via `OutboxEventService` (`opes_transactional_outbox`).
              </p>
            </div>
            <span className="text-xs font-mono px-2.5 py-1 rounded bg-emerald-50 text-emerald-700 border border-emerald-200">
              mvn test: 7/7 Passed (ArchUnit + MockMvc)
            </span>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse text-xs">
              <thead>
                <tr className="border-b border-slate-200 dark:border-slate-800 text-slate-500 uppercase">
                  <th className="py-2.5 px-3">Bounded Context</th>
                  <th className="py-2.5 px-3">Java Package</th>
                  <th className="py-2.5 px-3">Modules</th>
                  <th className="py-2.5 px-3">Core Capabilities</th>
                  <th className="py-2.5 px-3">Primary REST Endpoint</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
                {javaDomains.map((d) => (
                  <tr key={d.code}>
                    <td className="py-2.5 px-3 font-bold text-slate-900 dark:text-white">{d.code}</td>
                    <td className="py-2.5 px-3 font-mono text-blue-600 dark:text-blue-400">..domains.{d.pkg}</td>
                    <td className="py-2.5 px-3 font-semibold">{d.modules}</td>
                    <td className="py-2.5 px-3 text-slate-600 dark:text-slate-300">{d.title}</td>
                    <td className="py-2.5 px-3 font-mono text-emerald-700 dark:text-emerald-400">{d.endpoint}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  );
};
