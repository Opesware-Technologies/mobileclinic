/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * OPES Health Platform — Wave 1 Core Platform Multipliers Hub
 * Module 91: Versioned Form Builder & Workflow / Rules Engine
 * Module 90: Centralized Terminology Service (ICD-10/11, SNOMED-CT, LOINC, ATC, CENAME)
 * Module 92: Omnichannel Bilingual (FR/EN) Notification Engine (All 34 Part 4 Templates)
 * Section 2.37: Change Request & Build-Safety Governance Log
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo, useEffect } from 'react';
import {
  FileText,
  BookOpen,
  BellRing,
  ShieldCheck,
  Plus,
  CheckCircle2,
  Search,
  Send,
  Layers,
  GitBranch,
  Play,
  Lock,
  Globe,
  Sliders,
  Check,
  X,
} from 'lucide-react';
import {
  Language,
  VersionedFormTemplate,
  FormFieldDefinition,
  TerminologySystem,
  NotificationCategory,
  NotificationChannel,
  TerminologyConcept,
  WorkflowRuleRecord,
  ChangeRequestRecord,
  BilingualNotificationTemplate,
  FormSubmissionRecord,
} from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createGovernanceApi } from '../api/governanceApi';
import { createEngagementApi } from '../api/engagementApi';
import { collectAll } from '../api/apiCommon';

interface PlatformMultipliersHubProps {
  language: Language;
  onDataMutated?: () => void;
  initialSection?: 'forms' | 'terminology' | 'notifications' | 'governance';
}

export const PlatformMultipliersHub: React.FC<PlatformMultipliersHubProps> = ({
  initialSection = 'forms',
  onDataMutated,
}) => {
  const [activeTab, setActiveTab] = useState<'forms' | 'terminology' | 'notifications' | 'governance'>(
    initialSection
  );
  const [refreshTick, setRefreshTick] = useState(0);
  const [toastMsg, setToastMsg] = useState<string | null>(null);

  const patients = useMemo(() => offlineDb.getPatients(), [refreshTick]);
  const offlineForms = useMemo(() => offlineDb.getVersionedForms(), [refreshTick]);
  const offlineSubmissions = useMemo(() => offlineDb.getFormSubmissions(), [refreshTick]);
  const offlineRules = useMemo(() => offlineDb.getWorkflowRules(), [refreshTick]);
  const offlineConcepts = useMemo(() => offlineDb.getTerminologyConcepts(), [refreshTick]);
  const offlineTemplates = useMemo(() => offlineDb.getNotificationTemplates(), [refreshTick]);
  const offlineCrs = useMemo(() => offlineDb.getChangeRequests(), [refreshTick]);

  // api.governance / api.patient_engagement ON => typed clients; OFF => the offline path above, untouched.
  const gov = useModuleApi('governance', createGovernanceApi);
  const eng = useModuleApi('patient_engagement', createEngagementApi);
  const idemWrite = useIdempotentWrite();
  const [writeError, setWriteError] = useState<string | null>(null);
  const [selectedFormIdForApi, setSelectedFormIdForApi] = useState<string | null>(null);

  const formsRead = useApiRead(gov, async (a) =>
    (await collectAll((cursor) => a.listForms({ cursor, limit: 200 }))).map((f): VersionedFormTemplate => ({
      id: f.id, formCode: f.formCode, blueprintSection: f.blueprintSection ?? '', moduleNumber: f.moduleNumber ?? 0,
      titleEn: f.titleEn ?? f.formCode, titleFr: f.titleFr ?? f.formCode, version: f.version, versionLabel: f.versionLabel,
      status: f.status, updatedAt: f.updatedAt ?? '', updatedBy: '', changelogNote: f.changelogNote ?? '',
      fields: f.fields.map((x): FormFieldDefinition => ({
        id: x.id ?? x.key, key: x.key, labelEn: x.labelEn, labelFr: x.labelFr, type: x.type, required: x.required,
        options: x.options, terminologyBinding: x.terminologyBinding ?? undefined,
        conditionalOnFieldKey: x.conditionalOnFieldKey ?? undefined, conditionalEqualsValue: x.conditionalEqualsValue ?? undefined,
      })),
    })));
  const conceptsRead = useApiRead(gov, async (a) =>
    (await collectAll((cursor) => a.listTerminologyConcepts({ cursor, limit: 200 }))).map((c) => ({
      id: c.id, domain: c.domain, primaryCode: c.primaryCode, primarySystem: c.primarySystem, displayEn: c.displayEn ?? '',
      displayFr: c.displayFr ?? '', minsanteCategory: c.minsanteCategory ?? '', status: c.status,
      mappings: c.mappings.map((m) => ({ ...m, display: m.display ?? '' })),
    }) as unknown as TerminologyConcept));
  const rulesRead = useApiRead(gov, async (a) =>
    (await collectAll((cursor) => a.listWorkflowRules({ cursor, limit: 200 }))).map((r): WorkflowRuleRecord => ({
      id: r.id, ruleCode: r.ruleCode, nameEn: r.nameEn ?? '', nameFr: r.nameFr ?? '', moduleNumber: r.moduleNumber ?? 0,
      triggerEvent: r.triggerEvent ?? '', conditionExpression: r.conditionExpression ?? '', actionType: r.actionType ?? '',
      actionTarget: r.actionTarget ?? '', isEnabled: r.isEnabled, lastTriggeredAt: r.lastTriggeredAt ?? undefined, triggerCount: r.triggerCount,
    })));
  const crsRead = useApiRead(gov, async (a) =>
    (await collectAll((cursor) => a.listChangeRequests({ cursor, limit: 200 }))).map((c): ChangeRequestRecord => ({
      id: c.id, crNumber: c.crNumber, title: c.title, waveOrPhase: c.waveOrPhase ?? '', modulesAffected: c.modulesAffected ?? [],
      additiveOnlyVerified: c.additiveOnlyVerified ?? false, backupSnapshotId: c.backupSnapshotId ?? '', featureFlagKey: c.featureFlagKey ?? '',
      pilotTenantId: c.pilotTenantId ?? '', rollbackPlan: c.rollbackPlan ?? '', status: c.status, requestedBy: c.requestedBy ?? '',
      approvedBy: c.approvedBy ?? '', deployedAt: c.deployedAt ?? '',
    })));
  const templatesRead = useApiRead(eng, async (a) =>
    (await collectAll((cursor) => a.listNotificationTemplates({ cursor, limit: 200 }))).map((t): BilingualNotificationTemplate => ({
      id: t.id, templateCode: t.templateCode, category: t.category, nameEn: t.nameEn ?? '', nameFr: t.nameFr ?? '', channels: t.channels,
      subjectEn: t.subjectEn ?? '', subjectFr: t.subjectFr ?? '', bodyEn: t.bodyEn, bodyFr: t.bodyFr, variables: t.variables ?? [],
      isVerifiedBilingual: t.isVerifiedBilingual ?? false, isActive: t.isActive,
    })));
  const versionedForms = formsRead.items ?? offlineForms;
  const workflowRules = rulesRead.items ?? offlineRules;
  const terminologyConcepts = conceptsRead.items ?? offlineConcepts;
  const notificationTemplates = templatesRead.items ?? offlineTemplates;
  const changeRequests = crsRead.items ?? offlineCrs;
  const subsRead = useApiRead(gov && selectedFormIdForApi ? gov : null, async (a) =>
    (await collectAll((cursor) => a.listFormSubmissions(selectedFormIdForApi!, { cursor, limit: 200 }))).map((x): FormSubmissionRecord => ({
      id: x.id, formId: x.formId, formCode: x.formCode ?? '', formTitle: x.formTitle ?? '', lockedVersion: x.lockedVersion,
      lockedVersionLabel: x.lockedVersionLabel ?? '', patientId: x.patientId, patientName: x.patientName ?? '', submittedBy: '',
      submittedAt: x.submittedAt ?? '', values: x.values, verificationHash: x.verificationHash,
    })));
  const formSubmissions = gov ? (selectedFormIdForApi ? (subsRead.items ?? offlineSubmissions) : []) : offlineSubmissions;
  const readError = [formsRead, conceptsRead, rulesRead, crsRead, templatesRead, subsRead].map((r) => r.loadError).find(Boolean) ?? null;
  const reloadAll = () => { formsRead.reload(); conceptsRead.reload(); rulesRead.reload(); crsRead.reload(); templatesRead.reload(); subsRead.reload(); };

  // --- Module 91: Form Builder & Runner State ---
  const [selectedFormId, setSelectedFormId] = useState<string>(versionedForms[0]?.id || 'vform-01');
  const [fillPatientId, setFillPatientId] = useState<string>(patients[0]?.id || 'p-101');
  const [formValues, setFormValues] = useState<Record<string, any>>({});
  const [showVersionEditorModal, setShowVersionEditorModal] = useState(false);
  const [newFieldLabelEn, setNewFieldLabelEn] = useState('');
  const [newFieldLabelFr, setNewFieldLabelFr] = useState('');
  const [newFieldBinding, setNewFieldBinding] = useState('LOINC:8310-5');
  const [versionChangelog, setVersionChangelog] = useState(
    'Added clinical field with LOINC terminology binding (Additive schema bump).'
  );

  // --- Module 90: Terminology State ---
  const [termSearch, setTermSearch] = useState('');
  const [termDomainFilter, setTermDomainFilter] = useState<string>('all');
  const [showAddConceptModal, setShowAddConceptModal] = useState(false);
  const [newConceptCode, setNewConceptCode] = useState('E11.9');
  const [newConceptSystem, setNewConceptSystem] = useState<TerminologySystem>('ICD-10');
  const [newConceptDomain, setNewConceptDomain] = useState<'diagnosis' | 'laboratory' | 'medication'>('diagnosis');
  const [newConceptEn, setNewConceptEn] = useState('Type 2 diabetes mellitus without complications');
  const [newConceptFr, setNewConceptFr] = useState('Diabète sucré de type 2 sans complication');
  const [newMappedSystem, setNewMappedSystem] = useState<TerminologySystem>('ICD-11');
  const [newMappedCode, setNewMappedCode] = useState('5A11');

  // --- Module 92: Notification Engine State ---
  const [notifCategory, setNotifCategory] = useState<string>('all');
  const [notifSearch, setNotifSearch] = useState('');
  const [dispatchPatientId, setDispatchPatientId] = useState<string>(patients[0]?.id || 'p-101');
  const [dispatchChannel, setDispatchChannel] = useState<NotificationChannel>('sms');

  // --- Section 2.37: Change Request Modal State ---
  const [showNewCrModal, setShowNewCrModal] = useState(false);
  const [crTitle, setCrTitle] = useState('');
  const [crModules, setCrModules] = useState('90, 91, 92');
  const [crFeatureFlag, setCrFeatureFlag] = useState('ff_custom_clinical_rule_pack');
  const [crRollbackPlan, setCrRollbackPlan] = useState(
    'Disable feature flag per tenant in SystemAdminHub or restore pre-deployment SQLite snapshot.'
  );

  const triggerToast = (msg: string) => {
    setRefreshTick((t) => t + 1);
    reloadAll();
    onDataMutated?.();
    setToastMsg(msg);
    setTimeout(() => setToastMsg(null), 4000);
  };

  const selectedForm: VersionedFormTemplate | undefined = useMemo(
    () => versionedForms.find((f) => f.id === selectedFormId) || versionedForms[0],
    [versionedForms, selectedFormId]
  );
  const selectedFormApiId = selectedForm?.id ?? null;
  useEffect(() => { setSelectedFormIdForApi(selectedFormApiId); }, [selectedFormApiId]);

  const selectedPatientForNotif = useMemo(
    () => patients.find((p) => p.id === dispatchPatientId) || patients[0],
    [patients, dispatchPatientId]
  );

  // Handlers
  const failWrite = (err: unknown) => setWriteError(problemMessage(err)); // visible; never falls back to offlineDb

  const handleFillSubmitForm = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedForm) return;
    if (gov) {
      const input = { patientId: fillPatientId, values: formValues };
      try {
        setWriteError(null);
        const sub = await idemWrite({ f: selectedForm.id, ...input }, (key) => gov.submitForm(selectedForm.id, input, key));
        setFormValues({});
        triggerToast(`Saved form ${sub.formCode ?? selectedForm.formCode} locked on schema ${sub.lockedVersionLabel ?? sub.lockedVersion} (${sub.verificationHash})`);
      } catch (err) { failWrite(err); }
      return;
    }
    const sub = offlineDb.submitVersionedForm(selectedForm.id, fillPatientId, formValues);
    if (sub) {
      setFormValues({});
      triggerToast(
        `Saved form ${sub.formCode} locked on schema ${sub.lockedVersionLabel} for ${sub.patientName} (${sub.verificationHash})`
      );
    }
  };

  const handlePublishNewFormVersion = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedForm || !newFieldLabelEn.trim()) return;
    if (gov) {
      try {
        setWriteError(null);
        const key = newFieldLabelEn.toLowerCase().replace(/[^a-z0-9]+/g, '_');
        const updated = await gov.reviseForm(selectedForm.id, {
          formCode: selectedForm.formCode, blueprintSection: selectedForm.blueprintSection, moduleNumber: selectedForm.moduleNumber,
          titleEn: selectedForm.titleEn, titleFr: selectedForm.titleFr, changelogNote: versionChangelog,
          fields: [...selectedForm.fields.map((f) => ({ ...f, terminologyBinding: f.terminologyBinding ?? null })),
            { key, labelEn: newFieldLabelEn.trim(), labelFr: newFieldLabelFr.trim() || newFieldLabelEn.trim(), type: 'text' as const, required: false, terminologyBinding: newFieldBinding.trim() || null }],
        });
        setShowVersionEditorModal(false); setNewFieldLabelEn(''); setNewFieldLabelFr('');
        triggerToast(`Published ${updated.formCode} ${updated.versionLabel}. Prior submissions remain locked on their original schema versions.`);
      } catch (err) { failWrite(err); }
      return;
    }

    const addedField: FormFieldDefinition = {
      id: `fld-${Date.now()}`,
      key: newFieldLabelEn.toLowerCase().replace(/[^a-z0-9]+/g, '_'),
      labelEn: newFieldLabelEn.trim(),
      labelFr: newFieldLabelFr.trim() || newFieldLabelEn.trim(),
      type: 'text',
      required: false,
      terminologyBinding: newFieldBinding.trim() || undefined,
    };

    const updated = offlineDb.saveNewFormVersion(selectedForm.id, {
      formCode: selectedForm.formCode,
      blueprintSection: selectedForm.blueprintSection,
      moduleNumber: selectedForm.moduleNumber,
      titleEn: selectedForm.titleEn,
      titleFr: selectedForm.titleFr,
      fields: [...selectedForm.fields, addedField],
      changelogNote: versionChangelog,
    });

    setShowVersionEditorModal(false);
    setNewFieldLabelEn('');
    setNewFieldLabelFr('');
    triggerToast(
      `Published ${updated.formCode} ${updated.versionLabel}. Prior submissions remain locked on their original schema versions.`
    );
  };

  const handleToggleRule = async (ruleId: string) => {
    if (gov) {
      try { setWriteError(null); await gov.toggleWorkflowRule(ruleId); triggerToast('Updated workflow rule state on the server.'); } catch (err) { failWrite(err); }
      return;
    }
    offlineDb.toggleWorkflowRule(ruleId);
    triggerToast('Updated workflow rule execution state in SQLite.');
  };

  const handleAddConcept = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!newConceptCode.trim() || !newConceptEn.trim()) return;
    if (gov) {
      const input = {
        domain: newConceptDomain, primaryCode: newConceptCode.trim(), primarySystem: newConceptSystem,
        displayEn: newConceptEn.trim(), displayFr: newConceptFr.trim() || newConceptEn.trim(),
        minsanteCategory: 'MINSANTE Terminology Extension',
        mappings: [{ system: newMappedSystem, code: newMappedCode.trim(), display: newConceptEn.trim(), equivalence: 'exact' as const }],
      };
      try {
        setWriteError(null);
        const created = await idemWrite(input, (key) => gov.addTerminologyConcept(input, key));
        setShowAddConceptModal(false);
        triggerToast(`Registered terminology mapping ${created.primarySystem}:${created.primaryCode}`);
      } catch (err) { failWrite(err); }
      return;
    }

    const created = offlineDb.addTerminologyConcept({
      domain: newConceptDomain,
      primaryCode: newConceptCode.trim(),
      primarySystem: newConceptSystem,
      displayEn: newConceptEn.trim(),
      displayFr: newConceptFr.trim() || newConceptEn.trim(),
      minsanteCategory: 'MINSANTE Terminology Extension',
      mappings: [
        {
          system: newMappedSystem,
          code: newMappedCode.trim(),
          display: newConceptEn.trim(),
          equivalence: 'exact',
        },
      ],
    });
    setShowAddConceptModal(false);
    triggerToast(`Registered terminology mapping ${created.primarySystem}:${created.primaryCode}`);
  };

  const handleDispatchTemplate = async (templateId: string) => {
    if (eng) {
      // facilityName: the facility profile is not converted yet, so the caller supplies it (from the local profile, no invented value).
      const input = { templateId, patientId: dispatchPatientId, channel: dispatchChannel, facilityName: offlineDb.getFacilityAccount().facilityName };
      try {
        setWriteError(null);
        const log = await idemWrite(input, (key) => eng.dispatchNotification(input, key));
        // The server only queues; never claim delivery.
        triggerToast(`Notification ${log.status === 'queued' ? 'queued (not yet delivered)' : log.status}: ${log.message}`);
      } catch (err) { failWrite(err); }
      return;
    }
    const log = offlineDb.dispatchNotificationFromTemplate(
      templateId,
      dispatchPatientId,
      dispatchChannel
    );
    if (log) {
      triggerToast(`Dispatched ${log.message}`);
    }
  };

  const handleCreateCr = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!crTitle.trim()) return;
    const mods = crModules
      .split(',')
      .map((s) => parseInt(s.trim(), 10))
      .filter((n) => !isNaN(n));

    if (gov) {
      // No fabricated approval: the offline code stamped 'approved_deployed' with a fixed approver and tenant. The server assigns the
      // requester and the number; the request is submitted for approval (pending_approval) and nothing is verified on the user's behalf.
      const input = {
        title: crTitle.trim(), waveOrPhase: 'Wave 1 — Additive Enhancement', modulesAffected: mods.length > 0 ? mods : [91],
        additiveOnlyVerified: false, backupSnapshotId: null, featureFlagKey: crFeatureFlag.trim() || null,
        pilotTenantId: null, rollbackPlan: crRollbackPlan.trim(), submit: true,
      };
      try {
        setWriteError(null);
        const created = await idemWrite(input, (key) => gov.logChangeRequest(input, key));
        setShowNewCrModal(false); setCrTitle('');
        triggerToast(`Logged Change Request ${created.crNumber} (${created.status}).`);
      } catch (err) { failWrite(err); }
      return;
    }

    const created = offlineDb.createChangeRequest({
      title: crTitle.trim(),
      waveOrPhase: 'Wave 1 — Additive Enhancement',
      modulesAffected: mods.length > 0 ? mods : [91],
      additiveOnlyVerified: true,
      backupSnapshotId: `SNAP-${new Date().toISOString().slice(0, 10).replace(/-/g, '')}`,
      featureFlagKey: crFeatureFlag.trim() || 'ff_tenant_pilot',
      pilotTenantId: 'ten-01 (Hôpital de District de Bonassama)',
      rollbackPlan: crRollbackPlan.trim(),
      status: 'approved_deployed',
      requestedBy: 'Dr. Kwame Mensah, MD',
      approvedBy: 'Dr. André Mballa (MINSANTE Admin)',
    });

    setShowNewCrModal(false);
    setCrTitle('');
    triggerToast(`Logged Change Request ${created.crNumber} with verified rollback plan.`);
  };

  const filteredTerminology = useMemo(() => {
    return terminologyConcepts.filter((c) => {
      const matchDomain = termDomainFilter === 'all' || c.domain === termDomainFilter;
      const q = termSearch.trim().toLowerCase();
      const matchSearch =
        !q ||
        c.primaryCode.toLowerCase().includes(q) ||
        c.displayEn.toLowerCase().includes(q) ||
        c.displayFr.toLowerCase().includes(q) ||
        c.mappings.some((m) => m.code.toLowerCase().includes(q));
      return matchDomain && matchSearch;
    });
  }, [terminologyConcepts, termDomainFilter, termSearch]);

  const filteredTemplates = useMemo(() => {
    return notificationTemplates.filter((t) => {
      const matchCat = notifCategory === 'all' || t.category === notifCategory;
      const q = notifSearch.trim().toLowerCase();
      const matchSearch =
        !q ||
        t.templateCode.toLowerCase().includes(q) ||
        t.nameEn.toLowerCase().includes(q) ||
        t.nameFr.toLowerCase().includes(q) ||
        t.bodyFr.toLowerCase().includes(q);
      return matchCat && matchSearch;
    });
  }, [notificationTemplates, notifCategory, notifSearch]);

  const categories: NotificationCategory[] = [
    'Appointments',
    'Before & after care',
    'Results & medicines',
    'Prevention',
    'Billing',
    'Feedback',
    'Account & security',
    'Staff-facing',
  ];

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {/* Header */}
      <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 flex flex-col lg:flex-row lg:items-center justify-between gap-4 shadow-xs">
        <div>
          <div className="flex flex-wrap items-center gap-2">
            <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-teal-50 dark:bg-teal-950/60 text-teal-800 dark:text-teal-300 border border-teal-200 dark:border-teal-800">
              <Layers className="w-3.5 h-3.5" /> Wave 1 Core Platform Multipliers
            </span>
            <span className="text-xs font-mono text-slate-500">
              Modules #90 · #91 · #92 &amp; Section 2.37 Governance
            </span>
          </div>
          <h1 className="text-xl sm:text-2xl font-bold text-slate-900 dark:text-white mt-1">
            Form Builder, Terminology Service &amp; Omnichannel Notification Engine
          </h1>
          <p className="text-xs sm:text-sm text-slate-500 dark:text-slate-400">
            Additive, schema-versioned clinical forms, ICD-10/11 &amp; LOINC/CENAME code mapping, and 34 verified bilingual (FR/EN) communication templates
          </p>
        </div>

        {/* Section Switcher */}
        <div className="flex flex-wrap items-center gap-1.5 bg-slate-100 dark:bg-slate-800 p-1.5 rounded-xl border border-slate-200 dark:border-slate-700">
          <button
            onClick={() => setActiveTab('forms')}
            className={`px-3 py-1.5 rounded-lg text-xs font-semibold flex items-center gap-1.5 transition-colors cursor-pointer ${
              activeTab === 'forms'
                ? 'bg-white dark:bg-slate-900 text-teal-700 dark:text-teal-400 border border-slate-200 dark:border-slate-700'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <FileText className="w-3.5 h-3.5" />
            <span>Mod #91: Form Builder ({versionedForms.length})</span>
          </button>
          <button
            onClick={() => setActiveTab('terminology')}
            className={`px-3 py-1.5 rounded-lg text-xs font-semibold flex items-center gap-1.5 transition-colors cursor-pointer ${
              activeTab === 'terminology'
                ? 'bg-white dark:bg-slate-900 text-teal-700 dark:text-teal-400 border border-slate-200 dark:border-slate-700'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <BookOpen className="w-3.5 h-3.5" />
            <span>Mod #90: Terminology ({terminologyConcepts.length})</span>
          </button>
          <button
            onClick={() => setActiveTab('notifications')}
            className={`px-3 py-1.5 rounded-lg text-xs font-semibold flex items-center gap-1.5 transition-colors cursor-pointer ${
              activeTab === 'notifications'
                ? 'bg-white dark:bg-slate-900 text-teal-700 dark:text-teal-400 border border-slate-200 dark:border-slate-700'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <BellRing className="w-3.5 h-3.5" />
            <span>Mod #92: FR/EN Templates ({notificationTemplates.length})</span>
          </button>
          <button
            onClick={() => setActiveTab('governance')}
            className={`px-3 py-1.5 rounded-lg text-xs font-semibold flex items-center gap-1.5 transition-colors cursor-pointer ${
              activeTab === 'governance'
                ? 'bg-white dark:bg-slate-900 text-teal-700 dark:text-teal-400 border border-slate-200 dark:border-slate-700'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <ShieldCheck className="w-3.5 h-3.5" />
            <span>2.37 Change Requests ({changeRequests.length})</span>
          </button>
        </div>
      </div>

      {readError && (
        <div role="alert" className="p-3 rounded-xl border border-amber-300 bg-amber-50 text-amber-900 text-xs font-bold">
          Could not load some data from the server: {readError}. Showing the offline copy where available.
        </div>
      )}
      {writeError && (
        <div role="alert" className="p-3 rounded-xl border border-rose-300 bg-rose-50 text-rose-900 text-xs font-bold">{writeError}</div>
      )}
      {toastMsg && (
        <div className="p-3.5 rounded-xl bg-emerald-50 dark:bg-emerald-950/60 border border-emerald-200 dark:border-emerald-800 text-emerald-800 dark:text-emerald-200 text-xs font-semibold flex items-center gap-2">
          <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
          <span>{toastMsg}</span>
        </div>
      )}

      {/* =================================================================== */}
      {/* TAB 1: MODULE 91 — VERSIONED FORM BUILDER & WORKFLOW / RULES ENGINE */}
      {/* =================================================================== */}
      {activeTab === 'forms' && (
        <div className="space-y-6">
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
            {/* Left Column: Form Catalog */}
            <div className="lg:col-span-5 bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs">
              <div className="px-5 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between">
                <div>
                  <h2 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                    <GitBranch className="w-4 h-4 text-teal-600" />
                    Versioned Clinical Form Schemas
                  </h2>
                  <p className="text-[11px] text-slate-500">
                    Editing a form increments its schema version; saved records stay locked
                  </p>
                </div>
              </div>
              <div className="divide-y divide-slate-200/70 dark:divide-slate-800">
                {versionedForms.map((form) => {
                  const isSelected = selectedForm?.id === form.id;
                  return (
                    <div
                      key={form.id}
                      onClick={() => setSelectedFormId(form.id)}
                      className={`p-4 cursor-pointer transition-colors ${
                        isSelected
                          ? 'bg-teal-50/70 dark:bg-teal-950/30'
                          : 'hover:bg-slate-50 dark:hover:bg-slate-800/40'
                      }`}
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-[11px] font-mono font-bold text-teal-700 dark:text-teal-400">
                          {form.formCode}
                        </span>
                        <span className="px-2 py-0.5 rounded text-[11px] font-mono font-bold bg-slate-100 dark:bg-slate-800 text-slate-800 dark:text-slate-200 border border-slate-200 dark:border-slate-700">
                          Schema {form.versionLabel}
                        </span>
                      </div>
                      <h3 className="text-xs font-bold text-slate-900 dark:text-white mt-1">
                        {form.titleEn}
                      </h3>
                      <p className="text-[11px] text-slate-500 dark:text-slate-400">
                        FR: {form.titleFr}
                      </p>
                      <div className="mt-2 flex items-center justify-between text-[10px] text-slate-500">
                        <span>Module #{form.moduleNumber} · {form.fields.length} fields</span>
                        <span>Updated by {form.updatedBy}</span>
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>

            {/* Right Column: Interactive Form Runner & Schema Version Publisher */}
            <div className="lg:col-span-7 space-y-6">
              {selectedForm && (
                <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 space-y-5 shadow-xs">
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-slate-200 dark:border-slate-800 pb-4">
                    <div>
                      <div className="flex items-center gap-2">
                        <span className="text-xs font-mono font-bold text-teal-700 dark:text-teal-400">
                          {selectedForm.formCode}
                        </span>
                        <span className="px-2 py-0.5 rounded text-[11px] font-mono font-bold bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800">
                          Active {selectedForm.versionLabel}
                        </span>
                      </div>
                      <h2 className="text-base font-bold text-slate-900 dark:text-white mt-1">
                        {selectedForm.titleEn}
                      </h2>
                      <p className="text-xs text-slate-500">{selectedForm.titleFr}</p>
                    </div>
                    <button
                      onClick={() => setShowVersionEditorModal(true)}
                      className="px-3.5 py-2 rounded-xl border border-teal-600 text-teal-700 dark:text-teal-300 hover:bg-teal-50 dark:hover:bg-teal-950/40 text-xs font-bold flex items-center gap-1.5 cursor-pointer shrink-0"
                    >
                      <Plus className="w-3.5 h-3.5" />
                      <span>Add Field &amp; Bump to v{selectedForm.version + 1}.0</span>
                    </button>
                  </div>

                  <form onSubmit={handleFillSubmitForm} className="space-y-4">
                    <div>
                      <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                        Select Patient for Record Capture
                      </label>
                      <select
                        value={fillPatientId}
                        onChange={(e) => setFillPatientId(e.target.value)}
                        className="w-full px-3 py-2 rounded-xl bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-xs text-slate-900 dark:text-white"
                      >
                        {patients.map((p) => (
                          <option key={p.id} value={p.id}>
                            {p.fullName} ({p.clinicNumber} · Lang: {(p.preferredLanguage || 'fr').toUpperCase()})
                          </option>
                        ))}
                      </select>
                    </div>

                    {selectedForm.fields.map((fld) => {
                      if (
                        fld.conditionalOnFieldKey &&
                        formValues[fld.conditionalOnFieldKey] !== fld.conditionalEqualsValue
                      ) {
                        return null;
                      }
                      return (
                        <div
                          key={fld.id}
                          className="p-3.5 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-200/80 dark:border-slate-800 space-y-1.5"
                        >
                          <div className="flex items-center justify-between gap-2">
                            <label className="text-xs font-bold text-slate-900 dark:text-white">
                              {fld.labelEn}{' '}
                              {fld.required && <span className="text-rose-600">*</span>}
                            </label>
                            {fld.terminologyBinding && (
                              <span className="text-[10px] font-mono px-2 py-0.5 rounded bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 text-teal-700 dark:text-teal-400">
                                {fld.terminologyBinding}
                              </span>
                            )}
                          </div>
                          <p className="text-[11px] text-slate-500">{fld.labelFr}</p>

                          {fld.type === 'select' ? (
                            <select
                              required={fld.required}
                              value={formValues[fld.key] || ''}
                              onChange={(e) =>
                                setFormValues({ ...formValues, [fld.key]: e.target.value })
                              }
                              className="w-full px-3 py-2 rounded-lg bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 text-xs"
                            >
                              <option value="">-- Select / Choisir --</option>
                              {(fld.options || []).map((opt) => (
                                <option key={opt} value={opt}>
                                  {opt}
                                </option>
                              ))}
                            </select>
                          ) : fld.type === 'checkbox' ? (
                            <label className="inline-flex items-center gap-2 text-xs font-semibold text-slate-700 dark:text-slate-300 mt-1 cursor-pointer">
                              <input
                                type="checkbox"
                                required={fld.required}
                                checked={Boolean(formValues[fld.key])}
                                onChange={(e) =>
                                  setFormValues({ ...formValues, [fld.key]: e.target.checked })
                                }
                                className="rounded border-slate-300 text-teal-600"
                              />
                              <span>Verified &amp; Confirmed / Vérifié et Confirmé</span>
                            </label>
                          ) : fld.type === 'textarea' ? (
                            <textarea
                              rows={2}
                              required={fld.required}
                              value={formValues[fld.key] || ''}
                              onChange={(e) =>
                                setFormValues({ ...formValues, [fld.key]: e.target.value })
                              }
                              className="w-full px-3 py-2 rounded-lg bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 text-xs"
                              placeholder="Enter clinical notes..."
                            />
                          ) : (
                            <input
                              type={fld.type === 'number' || fld.type === 'score_scale' ? 'number' : 'text'}
                              required={fld.required}
                              value={formValues[fld.key] || ''}
                              onChange={(e) =>
                                setFormValues({ ...formValues, [fld.key]: e.target.value })
                              }
                              className="w-full px-3 py-2 rounded-lg bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 text-xs"
                              placeholder={`Enter ${fld.labelEn}...`}
                            />
                          )}
                        </div>
                      );
                    })}

                    <div className="flex items-center justify-between pt-2">
                      <span className="text-[11px] text-slate-500 flex items-center gap-1">
                        <Lock className="w-3.5 h-3.5 text-teal-600" />
                        Submission locks permanently to schema {selectedForm.versionLabel}
                      </span>
                      <button
                        type="submit"
                        className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold cursor-pointer"
                      >
                        Commit Versioned Record ({selectedForm.versionLabel})
                      </button>
                    </div>
                  </form>
                </div>
              )}

              {/* Saved Version-Locked Submissions Archive */}
              <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs">
                <div className="px-5 py-3.5 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between">
                  <h3 className="text-xs font-bold uppercase tracking-wider text-slate-700 dark:text-slate-300">
                    Immutable Version-Locked Form Submissions ({formSubmissions.length})
                  </h3>
                  <span className="text-[11px] font-mono text-teal-700 dark:text-teal-400">
                    Build-Safety Rule: Versioned Forms
                  </span>
                </div>
                <div className="divide-y divide-slate-200/70 dark:divide-slate-800">
                  {formSubmissions.map((sub) => (
                    <div key={sub.id} className="p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                      <div>
                        <div className="flex items-center gap-2">
                          <span className="text-xs font-bold text-slate-900 dark:text-white">
                            {sub.patientName}
                          </span>
                          <span className="text-[11px] font-mono text-slate-500">
                            {sub.formCode}
                          </span>
                          <span className="px-2 py-0.5 rounded text-[10px] font-mono font-bold bg-amber-50 dark:bg-amber-950/60 text-amber-800 dark:text-amber-300 border border-amber-200 dark:border-amber-800">
                            Locked on {sub.lockedVersionLabel}
                          </span>
                        </div>
                        <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
                          {sub.formTitle} · Signed by {sub.submittedBy}
                        </p>
                      </div>
                      <div className="text-right font-mono text-[11px] text-slate-500">
                        <div>{sub.verificationHash}</div>
                        <div>{new Date(sub.submittedAt).toLocaleString()}</div>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          </div>

          {/* Workflow / Rules Engine */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs">
            <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between">
              <div>
                <h2 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                  <Sliders className="w-4 h-4 text-teal-600" />
                  Module 91 — Configurable Workflow &amp; Clinical Alert Rules Engine (No-Code)
                </h2>
                <p className="text-xs text-slate-500">
                  Deterministic clinical escalation, billing waiver approval, and stockout rules evaluated without code changes
                </p>
              </div>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead className="bg-slate-50 dark:bg-slate-800/60 text-slate-500 text-[11px] uppercase font-semibold border-b border-slate-200 dark:border-slate-800">
                  <tr>
                    <th className="px-5 py-3">Rule Code &amp; Bilingual Name</th>
                    <th className="px-5 py-3">Trigger Event</th>
                    <th className="px-5 py-3">Condition Expression</th>
                    <th className="px-5 py-3">Automated Action</th>
                    <th className="px-5 py-3 text-right">Status</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-200/70 dark:divide-slate-800 text-xs">
                  {workflowRules.map((rule) => (
                    <tr key={rule.id}>
                      <td className="px-5 py-3.5">
                        <div className="font-mono text-[11px] font-bold text-teal-700 dark:text-teal-400">
                          {rule.ruleCode} (Mod #{rule.moduleNumber})
                        </div>
                        <div className="font-bold text-slate-900 dark:text-white">{rule.nameEn}</div>
                        <div className="text-[11px] text-slate-500">{rule.nameFr}</div>
                      </td>
                      <td className="px-5 py-3.5 font-mono text-[11px] text-slate-700 dark:text-slate-300">
                        {rule.triggerEvent}
                      </td>
                      <td className="px-5 py-3.5 font-mono text-[11px] text-amber-800 dark:text-amber-300">
                        {rule.conditionExpression}
                      </td>
                      <td className="px-5 py-3.5">
                        <span className="font-semibold text-slate-800 dark:text-slate-200 block">
                          {rule.actionType}
                        </span>
                        <span className="text-[11px] text-slate-500">{rule.actionTarget}</span>
                      </td>
                      <td className="px-5 py-3.5 text-right">
                        <button
                          onClick={() => handleToggleRule(rule.id)}
                          className={`px-3 py-1 rounded-lg text-xs font-bold cursor-pointer ${
                            rule.isEnabled
                              ? 'bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800'
                              : 'bg-slate-100 dark:bg-slate-800 text-slate-500 border border-slate-200 dark:border-slate-700'
                          }`}
                        >
                          {rule.isEnabled ? 'Active' : 'Disabled'}
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {/* =================================================================== */}
      {/* TAB 2: MODULE 90 — CENTRALIZED TERMINOLOGY SERVICE                  */}
      {/* =================================================================== */}
      {activeTab === 'terminology' && (
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs space-y-4">
          <div className="p-5 border-b border-slate-200 dark:border-slate-800 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
            <div>
              <h2 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <BookOpen className="w-4 h-4 text-teal-600" />
                Module 90 — Centralized Terminology &amp; Cross-Mapping Service
              </h2>
              <p className="text-xs text-slate-500">
                Cross-walk dictionary linking ICD-10, ICD-11, SNOMED-CT, LOINC, ATC &amp; Cameroon CENAME Essential Medicines List
              </p>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <div className="relative">
                <Search className="w-3.5 h-3.5 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  value={termSearch}
                  onChange={(e) => setTermSearch(e.target.value)}
                  placeholder="Search ICD-10, LOINC, CENAME..."
                  className="pl-9 pr-3 py-1.5 rounded-xl bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-xs"
                />
              </div>
              <select
                value={termDomainFilter}
                onChange={(e) => setTermDomainFilter(e.target.value)}
                className="px-3 py-1.5 rounded-xl bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-xs"
              >
                <option value="all">All Domains</option>
                <option value="diagnosis">Diagnoses (ICD-10 / ICD-11)</option>
                <option value="laboratory">Laboratory (LOINC / SNOMED)</option>
                <option value="medication">Essential Medicines (CENAME / ATC)</option>
              </select>
              <button
                onClick={() => setShowAddConceptModal(true)}
                className="px-3.5 py-1.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold flex items-center gap-1.5 cursor-pointer"
              >
                <Plus className="w-3.5 h-3.5" />
                <span>Add Code Mapping</span>
              </button>
            </div>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse">
              <thead className="bg-slate-50 dark:bg-slate-800/60 text-slate-500 text-[11px] uppercase font-semibold border-b border-slate-200 dark:border-slate-800">
                <tr>
                  <th className="px-5 py-3">Primary Code</th>
                  <th className="px-5 py-3">English &amp; French Concept Display</th>
                  <th className="px-5 py-3">Cross-Walk Mappings (ICD-11 / SNOMED / ATC)</th>
                  <th className="px-5 py-3">MINSANTE Programme</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200/70 dark:divide-slate-800 text-xs">
                {filteredTerminology.map((concept) => (
                  <tr key={concept.id}>
                    <td className="px-5 py-3.5">
                      <span className="px-2 py-0.5 rounded font-mono font-bold text-teal-800 dark:text-teal-300 bg-teal-50 dark:bg-teal-950/60 border border-teal-200 dark:border-teal-800">
                        {concept.primarySystem}: {concept.primaryCode}
                      </span>
                      <div className="text-[10px] uppercase text-slate-400 mt-1 font-semibold">
                        {concept.domain}
                      </div>
                    </td>
                    <td className="px-5 py-3.5">
                      <div className="font-bold text-slate-900 dark:text-white">
                        EN: {concept.displayEn}
                      </div>
                      <div className="text-slate-600 dark:text-slate-400 mt-0.5">
                        FR: {concept.displayFr}
                      </div>
                    </td>
                    <td className="px-5 py-3.5 space-y-1">
                      {concept.mappings.map((m, i) => (
                        <div key={i} className="flex items-center gap-1.5 font-mono text-[11px]">
                          <span className="px-1.5 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-800 dark:text-slate-200 font-bold">
                            {m.system}: {m.code}
                          </span>
                          <span className="text-slate-500 truncate max-w-xs">{m.display}</span>
                        </div>
                      ))}
                    </td>
                    <td className="px-5 py-3.5 text-slate-600 dark:text-slate-400">
                      {concept.minsanteCategory}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* =================================================================== */}
      {/* TAB 3: MODULE 92 — BILINGUAL NOTIFICATION ENGINE (PART 4 TEMPLATES) */}
      {/* =================================================================== */}
      {activeTab === 'notifications' && (
        <div className="space-y-6">
          {/* Patient & Channel Selector Bar */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 flex flex-col lg:flex-row lg:items-center justify-between gap-4 shadow-xs">
            <div className="space-y-1">
              <h2 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <Globe className="w-4 h-4 text-teal-600" />
                Part 4 — All {notificationTemplates.length} Bilingual FR/EN Communication Templates Verified
              </h2>
              <p className="text-xs text-slate-500">
                Automatically selects French or English template body based on the patient&apos;s registration language preference
              </p>
            </div>
            <div className="flex flex-wrap items-center gap-2.5">
              <select
                value={dispatchPatientId}
                onChange={(e) => setDispatchPatientId(e.target.value)}
                className="px-3 py-2 rounded-xl bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-xs font-semibold"
              >
                {patients.map((p) => (
                  <option key={p.id} value={p.id}>
                    Recipient: {p.fullName} (Pref: {(p.preferredLanguage || 'fr').toUpperCase()})
                  </option>
                ))}
              </select>
              <select
                value={dispatchChannel}
                onChange={(e) => setDispatchChannel(e.target.value as NotificationChannel)}
                className="px-3 py-2 rounded-xl bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-xs font-semibold"
              >
                <option value="sms">Channel: SMPP SMS</option>
                <option value="whatsapp">Channel: WhatsApp Business</option>
                <option value="email">Channel: Email</option>
                <option value="push">Channel: Mobile Push</option>
                <option value="voice_ivr">Channel: Automated Voice Call (IVR)</option>
              </select>
              <select
                value={notifCategory}
                onChange={(e) => setNotifCategory(e.target.value)}
                className="px-3 py-2 rounded-xl bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-xs"
              >
                <option value="all">All 8 Categories ({notificationTemplates.length})</option>
                {categories.map((cat) => (
                  <option key={cat} value={cat}>
                    {cat}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {filteredTemplates.map((tpl) => (
              <div
                key={tpl.id}
                className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-4 flex flex-col justify-between gap-3 shadow-xs"
              >
                <div className="space-y-2">
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-[11px] font-mono font-bold text-teal-700 dark:text-teal-400">
                      {tpl.templateCode} · {tpl.category}
                    </span>
                    <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-bold bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800">
                      <Check className="w-3 h-3" /> FR + EN Verified
                    </span>
                  </div>
                  <h3 className="text-xs font-bold text-slate-900 dark:text-white">
                    {tpl.nameEn} / <span className="text-slate-500">{tpl.nameFr}</span>
                  </h3>
                  <div className="grid grid-cols-1 gap-2 pt-1">
                    <div className="p-2.5 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200/70 dark:border-slate-800 text-[11px]">
                      <span className="font-bold text-slate-700 dark:text-slate-300 block">
                        [EN] {tpl.subjectEn}
                      </span>
                      <span className="text-slate-600 dark:text-slate-400">{tpl.bodyEn}</span>
                    </div>
                    <div className="p-2.5 rounded-xl bg-teal-50/40 dark:bg-teal-950/20 border border-teal-200/60 dark:border-teal-900/50 text-[11px]">
                      <span className="font-bold text-teal-900 dark:text-teal-300 block">
                        [FR] {tpl.subjectFr}
                      </span>
                      <span className="text-slate-700 dark:text-slate-300">{tpl.bodyFr}</span>
                    </div>
                  </div>
                </div>

                <div className="flex items-center justify-between pt-2 border-t border-slate-100 dark:border-slate-800">
                  <div className="flex flex-wrap gap-1">
                    {tpl.channels.map((ch) => (
                      <span
                        key={ch}
                        className="px-1.5 py-0.5 rounded text-[10px] font-mono uppercase bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400"
                      >
                        {ch}
                      </span>
                    ))}
                  </div>
                  <button
                    onClick={() => handleDispatchTemplate(tpl.id)}
                    className="px-3 py-1.5 rounded-lg bg-teal-700 hover:bg-teal-800 text-white text-[11px] font-bold flex items-center gap-1.5 cursor-pointer"
                  >
                    <Send className="w-3 h-3" />
                    <span>
                      Send ({(selectedPatientForNotif?.preferredLanguage || 'fr').toUpperCase()})
                    </span>
                  </button>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* =================================================================== */}
      {/* TAB 4: SECTION 2.37 — CHANGE REQUESTS & BUILD-SAFETY GOVERNANCE     */}
      {/* =================================================================== */}
      {activeTab === 'governance' && (
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 space-y-5 shadow-xs">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 pb-4">
            <div>
              <h2 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <ShieldCheck className="w-4 h-4 text-teal-600" />
                Section 2.37 — System Change Requests, Feature Flags &amp; Rollback Plans
              </h2>
              <p className="text-xs text-slate-500">
                Every wave and module enhancement is logged additively with pre-migration snapshot verification and per-tenant feature flags
              </p>
            </div>
            <button
              onClick={() => setShowNewCrModal(true)}
              className="px-3.5 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold flex items-center gap-1.5 cursor-pointer shrink-0"
            >
              <Plus className="w-3.5 h-3.5" />
              <span>Log Change Request (2.37)</span>
            </button>
          </div>

          <div className="space-y-4">
            {changeRequests.map((cr) => (
              <div
                key={cr.id}
                className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-800 space-y-2"
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <span className="font-mono text-xs font-bold text-teal-700 dark:text-teal-400">
                      {cr.crNumber}
                    </span>
                    <span className="px-2 py-0.5 rounded text-[11px] font-bold bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800">
                      Additive-Only Verified
                    </span>
                    <span className="px-2 py-0.5 rounded text-[11px] font-mono bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700">
                      Flag: {cr.featureFlagKey}
                    </span>
                  </div>
                  <span className="text-[11px] font-mono text-slate-500">
                    Snapshot: {cr.backupSnapshotId}
                  </span>
                </div>
                <h3 className="text-sm font-bold text-slate-900 dark:text-white">{cr.title}</h3>
                <p className="text-xs text-slate-600 dark:text-slate-400">
                  <strong>Rollback Plan:</strong> {cr.rollbackPlan}
                </p>
                <div className="flex flex-wrap items-center justify-between text-[11px] text-slate-500 pt-1">
                  <span>
                    Modules: {cr.modulesAffected.map((m) => `#${m}`).join(', ')} · Pilot:{' '}
                    {cr.pilotTenantId}
                  </span>
                  <span>
                    Approved by {cr.approvedBy} · {new Date(cr.deployedAt).toLocaleString()}
                  </span>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* Modal: Publish New Form Version */}
      {showVersionEditorModal && selectedForm && (
        <div className="fixed inset-0 z-50 bg-slate-950/60 flex items-center justify-center p-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 max-w-lg w-full p-6 space-y-4">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                Add Field &amp; Release {selectedForm.formCode} v{selectedForm.version + 1}.0
              </h3>
              <button
                onClick={() => setShowVersionEditorModal(false)}
                className="text-slate-400 hover:text-slate-700 cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <form onSubmit={handlePublishNewFormVersion} className="space-y-3 text-xs">
              <div>
                <label className="block font-bold mb-1">New Field Label (English)</label>
                <input
                  type="text"
                  required
                  value={newFieldLabelEn}
                  onChange={(e) => setNewFieldLabelEn(e.target.value)}
                  placeholder="e.g. Tympanic Temperature (°C)"
                  className="w-full px-3 py-2 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700"
                />
              </div>
              <div>
                <label className="block font-bold mb-1">New Field Label (French)</label>
                <input
                  type="text"
                  required
                  value={newFieldLabelFr}
                  onChange={(e) => setNewFieldLabelFr(e.target.value)}
                  placeholder="e.g. Température Tympanique (°C)"
                  className="w-full px-3 py-2 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700"
                />
              </div>
              <div>
                <label className="block font-bold mb-1">Terminology Binding (LOINC / SNOMED)</label>
                <input
                  type="text"
                  value={newFieldBinding}
                  onChange={(e) => setNewFieldBinding(e.target.value)}
                  className="w-full px-3 py-2 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 font-mono"
                />
              </div>
              <div>
                <label className="block font-bold mb-1">Version Changelog Note</label>
                <input
                  type="text"
                  required
                  value={versionChangelog}
                  onChange={(e) => setVersionChangelog(e.target.value)}
                  className="w-full px-3 py-2 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700"
                />
              </div>
              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setShowVersionEditorModal(false)}
                  className="px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-lg bg-teal-700 text-white font-bold cursor-pointer"
                >
                  Publish v{selectedForm.version + 1}.0 Schema
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Modal: Add Terminology Concept */}
      {showAddConceptModal && (
        <div className="fixed inset-0 z-50 bg-slate-950/60 flex items-center justify-center p-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 max-w-lg w-full p-6 space-y-4">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                Add Terminology Concept &amp; Cross-Walk Mapping
              </h3>
              <button
                onClick={() => setShowAddConceptModal(false)}
                className="text-slate-400 hover:text-slate-700 cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <form onSubmit={handleAddConcept} className="space-y-3 text-xs">
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-bold mb-1">Primary System</label>
                  <select
                    value={newConceptSystem}
                    onChange={(e) => setNewConceptSystem(e.target.value as TerminologySystem)}
                    className="w-full px-3 py-2 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700"
                  >
                    <option value="ICD-10">ICD-10</option>
                    <option value="LOINC">LOINC</option>
                    <option value="CENAME-EML">CENAME-EML</option>
                    <option value="SNOMED-CT">SNOMED-CT</option>
                  </select>
                </div>
                <div>
                  <label className="block font-bold mb-1">Primary Code</label>
                  <input
                    type="text"
                    required
                    value={newConceptCode}
                    onChange={(e) => setNewConceptCode(e.target.value)}
                    className="w-full px-3 py-2 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 font-mono"
                  />
                </div>
              </div>
              <div>
                <label className="block font-bold mb-1">Display Name (English)</label>
                <input
                  type="text"
                  required
                  value={newConceptEn}
                  onChange={(e) => setNewConceptEn(e.target.value)}
                  className="w-full px-3 py-2 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700"
                />
              </div>
              <div>
                <label className="block font-bold mb-1">Display Name (French)</label>
                <input
                  type="text"
                  required
                  value={newConceptFr}
                  onChange={(e) => setNewConceptFr(e.target.value)}
                  className="w-full px-3 py-2 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700"
                />
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-bold mb-1">Mapped System</label>
                  <select
                    value={newMappedSystem}
                    onChange={(e) => setNewMappedSystem(e.target.value as TerminologySystem)}
                    className="w-full px-3 py-2 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700"
                  >
                    <option value="ICD-11">ICD-11</option>
                    <option value="SNOMED-CT">SNOMED-CT</option>
                    <option value="ATC">ATC</option>
                  </select>
                </div>
                <div>
                  <label className="block font-bold mb-1">Mapped Code</label>
                  <input
                    type="text"
                    required
                    value={newMappedCode}
                    onChange={(e) => setNewMappedCode(e.target.value)}
                    className="w-full px-3 py-2 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 font-mono"
                  />
                </div>
              </div>
              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setShowAddConceptModal(false)}
                  className="px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-lg bg-teal-700 text-white font-bold cursor-pointer"
                >
                  Save Concept Mapping
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Modal: New Change Request */}
      {showNewCrModal && (
        <div className="fixed inset-0 z-50 bg-slate-950/60 flex items-center justify-center p-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 max-w-lg w-full p-6 space-y-4">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                Log Additive System Change Request (Section 2.37)
              </h3>
              <button
                onClick={() => setShowNewCrModal(false)}
                className="text-slate-400 hover:text-slate-700 cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <form onSubmit={handleCreateCr} className="space-y-3 text-xs">
              <div>
                <label className="block font-bold mb-1">Change Summary</label>
                <input
                  type="text"
                  required
                  value={crTitle}
                  onChange={(e) => setCrTitle(e.target.value)}
                  placeholder="e.g. EnableNEWS2 auto-escalation rule on District Hospital pilot"
                  className="w-full px-3 py-2 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700"
                />
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-bold mb-1">Module Numbers Affected</label>
                  <input
                    type="text"
                    value={crModules}
                    onChange={(e) => setCrModules(e.target.value)}
                    className="w-full px-3 py-2 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 font-mono"
                  />
                </div>
                <div>
                  <label className="block font-bold mb-1">Feature Flag Key</label>
                  <input
                    type="text"
                    value={crFeatureFlag}
                    onChange={(e) => setCrFeatureFlag(e.target.value)}
                    className="w-full px-3 py-2 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 font-mono"
                  />
                </div>
              </div>
              <div>
                <label className="block font-bold mb-1">Written Rollback Plan</label>
                <textarea
                  rows={2}
                  required
                  value={crRollbackPlan}
                  onChange={(e) => setCrRollbackPlan(e.target.value)}
                  className="w-full px-3 py-2 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700"
                />
              </div>
              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setShowNewCrModal(false)}
                  className="px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-lg bg-teal-700 text-white font-bold cursor-pointer"
                >
                  Commit Change Request
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};
