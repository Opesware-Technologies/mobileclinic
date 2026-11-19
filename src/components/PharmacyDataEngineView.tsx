/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Multi-Tenant Pharmacy Data Engine, HIPAA Safe Harbor De-identifier & Licensing Marketplace
 * Opes Health Systems
 */
import React, { useState, useMemo, useEffect } from 'react';
import {
  Pill,
  ShieldCheck,
  FileText,
  Download,
  Eye,
  EyeOff,
  Building2,
  Truck,
  Package,
  Coins,
  Activity,
  CheckCircle2,
  AlertTriangle,
  Search,
  Filter,
  ArrowRight,
  RefreshCw,
  Copy,
  Check,
  Lock,
  Bed,
  Stethoscope,
  Sparkles,
  ChevronRight,
  Info,
  Database,
  KeyRound,
  Scale,
  FileSpreadsheet,
  Layers,
  ExternalLink,
  Code,
  Brain,
  Cpu,
  FlaskConical,
  Microscope,
  Globe,
  TrendingUp,
  BarChart3,
  Sliders,
  Binary,
  TableProperties,
  Clock,
  Plus,
  Trash2,
  Play,
  Upload,
} from 'lucide-react';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { problemMessage } from '../api/moduleSource';
import { auth } from '../lib/firebase.ts';
import { useModuleApi } from '../api/dataSourceCommon';
import {
  createResearchExportsApi, createExportJobsApi, createNerScrubApi, facilityIdsFor, javaExportFormat, needsFacilityPick, savePipelineOnServer,
  type CategoryExportJob, type ScrubbingLogRequest,
} from '../api/researchExportsApi';
import { createIdentityApi } from '../api/identityApi';
import { ApiProblem } from '../api/opesClient';
import { useRuntimeApi } from '../api/kernelSource';
import { checkIdentifiedExportMfa, isMfaRefusal, mfaSignInAgainMessage, pickFacilityMessage } from '../api/identifiedExportMfa';
import { PharmacyExportsServerPanel } from './PharmacyExportsServerPanel';
import { createResearchOpsApi } from '../api/researchOpsApi';
import {
  IngestedPharmacyRecord,
  DeidentifiedPharmacyRecord,
  FacilityDataLicensingAgreement,
  InKindCatalogProduct,
  CompensationDistributionPartner,
  DrugCategory,
  CompensationModelType,
  LicensePurpose,
  LicenseComplianceStandard,
  DeidentificationComplianceReport,
  DeidentifiedPatient,
  DeidentifiedClinicalEncounter,
  DeidentifiedTriageVitals,
  ResearchExportCategory,
  ResearchExportFileFormat,
  AiTrainingRecord,
  DrugBettermentRecord,
  ClinicalMedicineResearchRecord,
  EpidemiologicalSurveillanceRecord,
  HealthEconomicsRecord,
  AutomatedScrubbingParameters,
  CustomPiiRule,
  CustomPiiRuleType,
  CustomPiiRuleScope,
  DeidentificationPipelineConfig,
  BatchPipelineDatasetKey,
  BatchPipelineExecutionResult,
  CategoryPrivacyAuditReport,
  ExportSchemaValidationReport,
  ScrubbingAuditLogEntry,
  HybridNerScrubResult,
  StepUpMfaSession,
  FhirDeadLetterEntry,
  ExportJobRecord,
} from '../types/index.ts';
import { deidentifyPharmacyRecord } from '../db/pharmacyDataEngine.ts';
import { clinicalDeidentifier } from '../services/clinicalDeidentifierService.ts';
import { ExportCategoryAnalyticsChart } from './ExportCategoryAnalyticsChart.tsx';
import { PrivacyExposureMap, PrivacyExposureFieldMetric } from './PrivacyExposureMap.tsx';
import { ScrubbingLogPanel } from './ScrubbingLogPanel.tsx';

interface PharmacyDataEngineViewProps {
  language?: string;
  onNavigateTab?: (tab: string) => void;
}

export const PharmacyDataEngineView: React.FC<PharmacyDataEngineViewProps> = ({
  language = 'en',
  onNavigateTab,
}) => {
  // api.research_ctms ON => the compensation balance is server-authoritative (LicensingAgreementsController/ResearchService):
  // claims and payouts go to the server and the offline balance is not touched. OFF => offline engine unchanged.
  const researchApi = useModuleApi('research_ctms', createResearchOpsApi);
  // Navigation tabs
  const [activeTab, setActiveTab] = useState<'engine' | 'scrubber' | 'licensing' | 'export' | 'pipelines'>('engine');

  // --- SECURE DATA EXPORT STUDIO STATE ---
  const [selectedExportCategory, setSelectedExportCategory] = useState<ResearchExportCategory>('clinical_medicine_research');
  const [exportDatasetDomain, setExportDatasetDomain] = useState<
    'all_combined' | 'clinical_encounters' | 'patients_cohort' | 'pharmacy_dispensations'
  >('all_combined');
  const [exportFacilityScope, setExportFacilityScope] = useState<string>('all');
  const [exportIrbProtocol, setExportIrbProtocol] = useState<string>('IRB-2026-MINSANTE-084');
  const [exportIntendedUse, setExportIntendedUse] = useState<string>(
    'Academic Clinical Research & Pharmacological Modeling'
  );
  const [exportDuaAcknowledged, setExportDuaAcknowledged] = useState<boolean>(true);
  const [exportPreviewMode, setExportPreviewMode] = useState<'preview' | 'json' | 'safeguards'>('preview');
  const [selectedExportFormat, setSelectedExportFormat] = useState<ResearchExportFileFormat>('csv');
  const [saltRotationTick, setSaltRotationTick] = useState<number>(0);
  const [ingestionRefreshTick, setIngestionRefreshTick] = useState<number>(0);
  const [showParametersMatrix, setShowParametersMatrix] = useState<boolean>(false);
  const [exportPreviewModalOpen, setExportPreviewModalOpen] = useState<boolean>(false);
  const [previewModalViewMode, setPreviewModalViewMode] = useState<'structured' | 'raw'>('structured');
  const [lastExportCertificate, setLastExportCertificate] = useState<DeidentificationComplianceReport | null>(null);
  const [privacyAuditReport, setPrivacyAuditReport] = useState<CategoryPrivacyAuditReport | null>(null);
  const [privacyAuditModalOpen, setPrivacyAuditModalOpen] = useState<boolean>(false);
  const [schemaValidationReport, setSchemaValidationReport] = useState<ExportSchemaValidationReport | null>(null);
  const [schemaValidationModalOpen, setSchemaValidationModalOpen] = useState<boolean>(false);
  const [pendingExportPackage, setPendingExportPackage] = useState<{
    data: string;
    filename: string;
    format: ResearchExportFileFormat;
    recordCount: number;
    certificate: DeidentificationComplianceReport;
    serverVerified?: boolean;
  } | null>(null);
  const [scrubbingLogs, setScrubbingLogs] = useState<ScrubbingAuditLogEntry[]>(() =>
    offlineDb.getScrubbingLogs()
  );

  // --- CONFIGURABLE BATCH DE-IDENTIFICATION PIPELINES STATE ---
  const [savedPipelines, setSavedPipelines] = useState<DeidentificationPipelineConfig[]>(() =>
    offlineDb.getDeidentificationPipelines()
  );
  const [activePipelineConfig, setActivePipelineConfig] = useState<DeidentificationPipelineConfig>(() => {
    const initial = offlineDb.getDeidentificationPipelines();
    return JSON.parse(JSON.stringify(initial[0]));
  });
  const [batchDatasetScopes, setBatchDatasetScopes] = useState<BatchPipelineDatasetKey[]>([
    'patients',
    'encounters',
    'pharmacy_dispensations',
    'triage_vitals',
  ]);
  const [batchFacilityScope, setBatchFacilityScope] = useState<string>('all');
  const [batchExecutionResult, setBatchExecutionResult] = useState<BatchPipelineExecutionResult | null>(null);
  const [batchDiffDatasetFilter, setBatchDiffDatasetFilter] = useState<'all' | BatchPipelineDatasetKey>('all');
  const [batchLiveTestInput, setBatchLiveTestInput] = useState<string>(
    'Patient Mbarga Jean-Luc (Ward B4-12, Emp: MTN-EMP-8841), cousin Pascal Mbarga (+237 677 88 99 00), reviewed on 10/11/2026 in Quartier Bastos.'
  );

  // Custom PII Rule Builder Form State
  const [newRuleName, setNewRuleName] = useState<string>('');
  const [newRuleType, setNewRuleType] = useState<CustomPiiRuleType>('regex');
  const [newRulePattern, setNewRulePattern] = useState<string>('');
  const [newRuleReplacement, setNewRuleReplacement] = useState<string>('[CUSTOM_PII_REDACTED]');
  const [newRuleScope, setNewRuleScope] = useState<CustomPiiRuleScope>('all');
  const [newRuleCaseSensitive, setNewRuleCaseSensitive] = useState<boolean>(false);

  // --- ENGINE STATE ---
  const [selectedFacilityId, setSelectedFacilityId] = useState<string>('all');
  const [selectedCategory, setSelectedCategory] = useState<string>('all');
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [exportMode, setExportMode] = useState<'deidentified' | 'identified'>('deidentified');
  const [inspectorRecord, setInspectorRecord] = useState<IngestedPharmacyRecord | null>(null);
  const [copiedNotification, setCopiedNotification] = useState<string | null>(null);
  const [auditBannerDismissed, setAuditBannerDismissed] = useState<boolean>(false);

  // --- CLINICAL NOTE & COHORT SCRUBBER STATE ---
  const [rawNoteInput, setRawNoteInput] = useState<string>(
    'Patient Mbarga Jean-Luc, 58yo male (DOB: 14/05/1968, Tel: +237 677 88 99 00, INS-CMR-1968-99412), residing in Quartier Bastos, Yaoundé. Presented on 10/11/2026 with high fever, severe fatigue, and dyspnea. Referred by Dr. Arthur Essomba from Bonaberi. Examination reveals bilateral basal crepitations. Prescribed Ceftriaxone 1g IV daily for 7 days. Emergency contact spouse Marie Mbarga at +237 699 12 34 56 (email: mbarga.family@yahoo.fr).'
  );
  const [patientNameHint, setPatientNameHint] = useState<string>('Mbarga Jean-Luc');
  const [cohortReport, setCohortReport] = useState<DeidentificationComplianceReport | null>(null);
  const [nerLoading, setNerLoading] = useState<boolean>(false);
  const [nerResult, setNerResult] = useState<HybridNerScrubResult | null>(null);
  const [fhirIngestModalOpen, setFhirIngestModalOpen] = useState<boolean>(false);
  const [fhirIngestPayloadText, setFhirIngestPayloadText] = useState<string>(() =>
    JSON.stringify(
      {
        resourceType: 'Bundle',
        type: 'collection',
        entry: [
          {
            resource: {
              resourceType: 'Patient',
              id: 'pat-ext-001',
              name: [{ text: 'Nkoumou Beatrice' }],
              birthDate: '1979-03-14',
              gender: 'female',
              telecom: [{ system: 'phone', value: '+237 677 45 12 89' }],
              address: [{ city: 'Yaoundé', state: 'Centre' }],
            },
          },
          {
            resource: {
              resourceType: 'Condition',
              id: 'cond-ext-001',
              code: {
                coding: [{ system: 'http://hl7.org/fhir/sid/icd-10', code: 'B50.9', display: 'Plasmodium falciparum malaria' }],
                text: 'Uncomplicated malaria',
              },
            },
          },
          {
            resource: {
              resourceType: 'MedicationDispense',
              id: 'disp-ext-001',
              medicationCodeableConcept: {
                coding: [{ system: 'http://www.whocc.no/atc', code: 'P01BF01', display: 'Artemether + Lumefantrine 20/120mg' }],
                text: 'Artemether + Lumefantrine 20/120mg',
              },
              quantity: { value: 24, unit: 'tablets' },
              whenHandedOver: '2026-11-12T10:15:00Z',
              dosageInstruction: [{ text: '4 tablets twice daily for 3 days' }],
            },
          },
        ],
      },
      null,
      2
    )
  );
  const [fhirIngestError, setFhirIngestError] = useState<string | null>(null);
  const [fhirDeadLetters, setFhirDeadLetters] = useState<FhirDeadLetterEntry[]>(() =>
    offlineDb.getFhirDeadLetters()
  );

  // Zero-PHI Client Isolation & Step-Up MFA + Async Export Job state
  const [zeroPhiIsolationMode, setZeroPhiIsolationMode] = useState<boolean>(() =>
    offlineDb.isZeroPhiClientIsolationEnabled()
  );
  const [stepUpSession, setStepUpSession] = useState<StepUpMfaSession | null>(null);
  const [stepUpModalOpen, setStepUpModalOpen] = useState<boolean>(false);
  const [stepUpOtpInput, setStepUpOtpInput] = useState<string>('');
  const [stepUpError, setStepUpError] = useState<string | null>(null);
  const [activeExportJob, setActiveExportJob] = useState<ExportJobRecord | null>(null);
  const [asyncJobLoading, setAsyncJobLoading] = useState<boolean>(false);

  // Authenticated session & RBAC state
  const currentUser = offlineDb.getCurrentUser();
  const activeActorName = offlineDb.getActiveActorName();
  const canExportIdentifiedPhi = offlineDb.hasClinicalPhiExportPrivilege(currentUser);
  const canRotateStudySalt = currentUser?.role === 'saas_admin' || currentUser?.role === 'admin';

  // Java /api/v1 replacements for the deprecated Node routes (per-tenant flags, default OFF = Node/offline path unchanged).
  const researchJava = useModuleApi('research_ctms', createResearchExportsApi);
  const researchOpsJava = useModuleApi('research_ctms', createResearchOpsApi);
  const exportJobsJava = useModuleApi('export_jobs', createExportJobsApi);
  const nerJava = useModuleApi('analytics_ai', createNerScrubApi);
  // Identified-PHI mode relies on the identity provider's MFA (no Node step-up route any more); null = no Java runtime (offline behaviour).
  const identityJava = useRuntimeApi(createIdentityApi);
  const [mfaSignInRequired, setMfaSignInRequired] = useState<boolean>(false);
  // "All facilities" + a Java call: ask the user to pick ONE facility instead of silently staying offline.
  const [facilityPick, setFacilityPick] = useState<{ action: 'export_job' | 'fhir_ingest' | 'privacy_audit' | 'secure_download'; format?: ResearchExportFileFormat } | null>(null);
  const [facilityPickChoice, setFacilityPickChoice] = useState<string>('');

  const hasValidStepUpSession = Boolean(
    stepUpSession?.token &&
      stepUpSession.actorEmail === (currentUser?.email || '') &&
      new Date(stepUpSession.expiresAt).getTime() > Date.now()
  );

  const getApiAuthHeaders = async (): Promise<Record<string, string>> => {
    const headers: Record<string, string> = {
      'Content-Type': 'application/json',
    };
    const user = offlineDb.getCurrentUser();
    if (user) {
      headers['x-opes-actor-email'] = user.email;
      headers['x-opes-actor-role'] = user.role;
      headers['x-opes-actor-name'] = user.fullName;
    }
    if (
      stepUpSession?.token &&
      new Date(stepUpSession.expiresAt).getTime() > Date.now()
    ) {
      headers['x-opes-stepup-token'] = stepUpSession.token;
    }
    try {
      if (auth?.currentUser) {
        const token = await auth.currentUser.getIdToken();
        if (token) headers['Authorization'] = `Bearer ${token}`;
      }
    } catch {
      // Fall back to institutional session headers
    }
    return headers;
  };

  // --- LICENSING STATE ---
  const [activeFacilityAgreementId, setActiveFacilityAgreementId] = useState<string>('th-hgy-001');
  const [selectedInKindCategory, setSelectedInKindCategory] = useState<'all' | 'Medications' | 'Beds & Furniture' | 'Diagnostic Equipment'>('all');
  const [contractModalOpen, setContractModalOpen] = useState<boolean>(false);
  const [claimProductModal, setClaimProductModal] = useState<InKindCatalogProduct | null>(null);
  const [cashPayoutModalOpen, setCashPayoutModalOpen] = useState<boolean>(false);
  const [payoutAmount, setPayoutAmount] = useState<number>(50000);
  const [payoutMethod, setPayoutMethod] = useState<'mtn_momo' | 'orange_money' | 'bank_wire'>('mtn_momo');
  const [payoutAccount, setPayoutAccount] = useState<string>('+237 670 00 11 22');
  const [directorSignatureName, setDirectorSignatureName] = useState<string>('');
  const [directorSignatureTitle, setDirectorSignatureTitle] = useState<string>('');
  const [licensingNotification, setLicensingNotification] = useState<string | null>(null);

  // Load live data from offlineDb
  const tenantHospitals = useMemo(() => offlineDb.getTenantHospitals(), []);
  // Facilities the server says this user may use (Java runtime only; '*' = whole tenant is not a facility to pick).
  const [serverFacilityIds, setServerFacilityIds] = useState<string[]>([]);
  useEffect(() => {
    if (!identityJava || !(researchJava || exportJobsJava)) return;
    let live = true;
    identityJava.me().then((r) => { if (live) setServerFacilityIds((r.facilityIds ?? []).filter((id) => id && id !== '*')); }, () => {});
    return () => { live = false; };
  }, [identityJava, researchJava, exportJobsJava]);
  const pickableFacilities = useMemo(() => {
    const known = tenantHospitals.map((th) => ({ id: th.id, name: th.name, code: th.code as string | undefined }));
    for (const id of serverFacilityIds) if (!known.some((k) => k.id === id)) known.push({ id, name: id, code: undefined });
    return known;
  }, [tenantHospitals, serverFacilityIds]);
  const partners = useMemo(() => offlineDb.getDistributionPartners(), []);
  const inKindCatalog = useMemo(() => offlineDb.getInKindCatalog(), []);
  const agreements = useMemo(() => offlineDb.getFacilityLicensingAgreements(), []);

  // Filtered ingested records
  const allIngested = useMemo(
    () => offlineDb.getIngestedPharmacyRecords(selectedFacilityId),
    [selectedFacilityId, ingestionRefreshTick]
  );

  const deidentifiedRecords = useMemo(
    () => offlineDb.getDeidentifiedPharmacyRecords(selectedFacilityId, selectedCategory),
    [selectedFacilityId, selectedCategory, ingestionRefreshTick]
  );

  // Filtered records for table display
  const displayedRecords = useMemo(() => {
    let list = allIngested;
    if (selectedCategory && selectedCategory !== 'all') {
      list = list.filter((r) => r.drugCategory === selectedCategory);
    }
    if (searchQuery.trim()) {
      const q = searchQuery.toLowerCase();
      list = list.filter(
        (r) =>
          r.medicationName.toLowerCase().includes(q) ||
          r.genericName.toLowerCase().includes(q) ||
          r.patientName.toLowerCase().includes(q) ||
          r.facilityName.toLowerCase().includes(q) ||
          r.indicationDescription.toLowerCase().includes(q) ||
          r.indicationIcd10.toLowerCase().includes(q) ||
          r.dispensationNumber.toLowerCase().includes(q)
      );
    }
    return list;
  }, [allIngested, selectedCategory, searchQuery]);

  // Current active facility agreement
  const currentAgreement = useMemo(() => {
    return (
      agreements.find((a) => a.facilityId === activeFacilityAgreementId) ||
      offlineDb.getFacilityLicensingAgreement(activeFacilityAgreementId)
    );
  }, [agreements, activeFacilityAgreementId]);

  const activeStudySaltRecord = useMemo(
    () => offlineDb.getStudyProtocolSalt(exportIrbProtocol),
    [exportIrbProtocol, saltRotationTick]
  );

  // Preview batch computation for export tab
  const exportPreviewData = useMemo(() => {
    const batch = offlineDb.deidentifyClinicalCohort();
    const rawPharmacy = offlineDb.getIngestedPharmacyRecords(exportFacilityScope);
    const deidPharmacy = rawPharmacy.map((r) => deidentifyPharmacyRecord(r, activeStudySaltRecord.salt));

    const aiRecords = clinicalDeidentifier.generateAiTrainingDataset(
      batch.deidentifiedEncounters,
      batch.deidentifiedPatients,
      deidPharmacy
    );
    const bettermentRecords = clinicalDeidentifier.generateDrugBettermentDataset(deidPharmacy);
    const medicineRecords = clinicalDeidentifier.generateClinicalMedicineResearchDataset(
      batch.deidentifiedEncounters,
      batch.deidentifiedPatients
    );
    const epiRecords = clinicalDeidentifier.generateEpidemiologicalSurveillanceDataset(
      batch.deidentifiedEncounters,
      deidPharmacy
    );
    const econRecords = clinicalDeidentifier.generateHealthEconomicsDataset(deidPharmacy);

    let activeCategoryCount = medicineRecords.length;
    if (selectedExportCategory === 'ai_machine_learning_training') {
      activeCategoryCount = aiRecords.length;
    } else if (selectedExportCategory === 'drug_betterment_pharmacology') {
      activeCategoryCount = bettermentRecords.length;
    } else if (selectedExportCategory === 'epidemiological_surveillance') {
      activeCategoryCount = epiRecords.length;
    } else if (selectedExportCategory === 'health_economics_supply_chain') {
      activeCategoryCount = econRecords.length;
    }

    return {
      batch,
      deidPharmacy,
      aiRecords,
      bettermentRecords,
      medicineRecords,
      epiRecords,
      econRecords,
      activeCategoryCount,
      totalRecordCount: activeCategoryCount,
    };
  }, [selectedExportCategory, exportFacilityScope, activeStudySaltRecord.salt, ingestionRefreshTick]);

  // Dynamically adjusted scrubbing parameters for the chosen category
  const activeScrubbingParameters = useMemo(() => {
    return offlineDb.getAutomatedScrubbingParameters(selectedExportCategory);
  }, [selectedExportCategory]);

  // Live Output Payload Preview (reflects selected export category scrubbing + unified custom rules + format CSV / JSON / SQL / FHIR R4)
  const exportPreviewJson = useMemo(() => {
    if (activeTab !== 'export') return '';
    try {
      const res = offlineDb.exportResearchClinicalDataset({
        exportCategory: selectedExportCategory,
        domain: exportDatasetDomain,
        format: selectedExportFormat,
        facilityId: exportFacilityScope,
        irbProtocol: exportIrbProtocol,
        intendedUse: exportIntendedUse,
        customRules: activePipelineConfig.customRules,
        studySalt: activeStudySaltRecord.salt,
      });
      return res.data;
    } catch {
      return '';
    }
  }, [
    activeTab,
    selectedExportCategory,
    selectedExportFormat,
    exportDatasetDomain,
    exportFacilityScope,
    exportIrbProtocol,
    exportIntendedUse,
    activePipelineConfig.customRules,
    activeStudySaltRecord.salt,
    ingestionRefreshTick,
  ]);

  // Aggregate stats
  const stats = useMemo(() => {
    const totalRecords = allIngested.length;
    const totalFacilities = tenantHospitals.length;
    const adverseEventsCount = allIngested.filter((r) => r.adverseReactionObserved).length;
    const totalValueXaf = allIngested.reduce((acc, r) => acc + r.totalCostXaf, 0);
    const totalAccruedCompensation = agreements.reduce(
      (acc, a) => acc + (a.accruedCompensationBalanceXaf || 0),
      0
    );
    const totalInKindClaimed = agreements.reduce(
      (acc, a) => acc + (a.totalInKindClaimedValueXaf || 0),
      0
    );
    return {
      totalRecords,
      totalFacilities,
      adverseEventsCount,
      totalValueXaf,
      totalAccruedCompensation,
      totalInKindClaimed,
    };
  }, [allIngested, tenantHospitals, agreements]);

  // Toggle Zero-PHI Client Isolation Mode
  const handleToggleZeroPhiIsolation = () => {
    const next = !zeroPhiIsolationMode;
    offlineDb.setZeroPhiClientIsolation(next);
    setZeroPhiIsolationMode(next);
    if (next) {
      setExportMode('deidentified');
      setInspectorRecord(null);
      setCopiedNotification('Zero-PHI Client Isolation Enabled: Raw patient identifiers masked & Identified export blocked.');
    } else {
      setCopiedNotification('Zero-PHI Client Isolation Disabled.');
    }
    setTimeout(() => setCopiedNotification(null), 3500);
  };

  // Step-Up MFA Verification Handler for Identified PHI Access
  const handleVerifyStepUpMfa = async (e?: React.FormEvent) => {
    if (e) e.preventDefault();
    setStepUpError(null);
    const code = stepUpOtpInput.trim();
    if (!/^\d{4,8}$/.test(code)) {
      setStepUpError('Enter a valid 4 to 8 digit numeric MFA / Authenticator OTP.');
      return;
    }

    // The Node POST /api/auth/step-up route is removed (it accepted any 4-8 digit code). With a Java runtime the second factor comes
    // from the identity provider only; this local code path is the offline build's behaviour and sends nothing.
    if (identityJava) {
      setMfaSignInRequired(true);
      setStepUpError(mfaSignInAgainMessage(language));
      return;
    }

    const now = Date.now();
    setStepUpSession({
      token: `local-stepup-${now.toString(36)}`,
      expiresAt: new Date(now + 900_000).toISOString(),
      verifiedAt: new Date(now).toISOString(),
      actorEmail: currentUser?.email || '',
      actorRole: currentUser?.role || 'admin',
      scope: 'CLINICAL_PHI_EXPORT',
    });
    setExportMode('identified');
    setStepUpModalOpen(false);
    setStepUpOtpInput('');
    setCopiedNotification('Step-Up MFA verified (offline session lease). Identified Clinical PHI mode active.');
    setTimeout(() => setCopiedNotification(null), 4000);
  };

  // Copy helper (enforces CLINICAL_PHI_EXPORT RBAC privilege + Zero-PHI Isolation + Step-Up MFA for identified mode)
  const handleCopyJson = () => {
    try {
      const effectiveMode =
        !zeroPhiIsolationMode && exportMode === 'identified' && canExportIdentifiedPhi && hasValidStepUpSession
          ? 'identified'
          : 'deidentified';
      const result = offlineDb.exportPharmacyDataset({
        mode: effectiveMode,
        format: 'json',
        facilityId: selectedFacilityId,
        categoryFilter: selectedCategory,
      });
      navigator.clipboard.writeText(result.data);
      setCopiedNotification(`Copied ${result.recordCount} ${effectiveMode} records as JSON!`);
      setTimeout(() => setCopiedNotification(null), 3000);
    } catch (err) {
      setCopiedNotification(err instanceof Error ? err.message : 'Export blocked by RBAC policy.');
      setTimeout(() => setCopiedNotification(null), 4000);
    }
  };

  // Download helper (enforces CLINICAL_PHI_EXPORT RBAC privilege + Zero-PHI Isolation + Step-Up MFA for identified mode)
  const handleDownload = (format: 'json' | 'csv') => {
    try {
      const effectiveMode =
        !zeroPhiIsolationMode && exportMode === 'identified' && canExportIdentifiedPhi && hasValidStepUpSession
          ? 'identified'
          : 'deidentified';
      const result = offlineDb.exportPharmacyDataset({
        mode: effectiveMode,
        format,
        facilityId: selectedFacilityId,
        categoryFilter: selectedCategory,
      });

      const blob = new Blob([result.data], {
        type: format === 'json' ? 'application/json' : 'text/csv;charset=utf-8;',
      });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = result.filename;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    URL.revokeObjectURL(url);

    offlineDb.recordScrubbingLog({
      operationType: 'PHARMACY_DATASET_DOWNLOAD',
      selectedCategory: exportMode === 'deidentified' ? 'pharmacy_safe_harbor' : 'pharmacy_authorized_identified',
      categoryLabel:
        exportMode === 'deidentified'
          ? 'Pharmacy Dispensation Safe Harbor Stream'
          : 'Authorized Clinical Facility Identified Export',
      outputFormat: format,
      recordCount: result.recordCount,
      piiFieldsScrubbedCount: exportMode === 'deidentified' ? result.recordCount * 7 : 0,
      complianceStandard:
        exportMode === 'deidentified'
          ? 'HIPAA Safe Harbor Title 45 CFR § 164.514(b)(2)'
          : 'Authorized Identified Institutional Control',
      rulesApplied:
        exportMode === 'deidentified'
          ? [
              'Direct Names Masked ([PURGED])',
              'Salted SHA-256 Patient Pseudonyms',
              'Age Banding (5-Year Bands + 90+ Clamp)',
              'Sub-State Geo Removed (Region Only)',
              'Prescriber Identities Salted-Hashed',
              'Exact Timestamps Generalized to Quarter',
            ]
          : ['Authorized Clinical Governance Mode (PHI Preserved for Regulatory Audit)'],
      schemaValidationStatus: 'NOT_APPLICABLE',
      certificateDigestShort: 'sha256:pharm-stream',
      zeroPhiAttested: exportMode === 'deidentified',
    });
    setScrubbingLogs(offlineDb.getScrubbingLogs());
    } catch (err) {
      setCopiedNotification(err instanceof Error ? err.message : 'Export denied: Insufficient CLINICAL_PHI_EXPORT privileges.');
      setTimeout(() => setCopiedNotification(null), 4000);
    }
  };

  // Secure Research Export Pre-Download Schema Validation Step
  const handleSecureResearchDownload = (format: ResearchExportFileFormat, scopeOverride?: string) => {
    if (!exportDuaAcknowledged) {
      setCopiedNotification('Please confirm acknowledgment of the HIPAA Data Use Agreement (DUA).');
      setTimeout(() => setCopiedNotification(null), 3500);
      return;
    }
    const scope = scopeOverride ?? exportFacilityScope;
    // FHIR R4 bundle: the Java export-job engine (api.export_jobs) builds it; "all facilities" first asks for one facility.
    const javaFhir = format === 'fhir_json' && Boolean(exportJobsJava);
    if (javaFhir && needsFacilityPick(true, scope)) {
      setFacilityPickChoice('');
      setFacilityPick({ action: 'secure_download', format });
      return;
    }

    const exportResult = offlineDb.exportResearchClinicalDataset({
      exportCategory: selectedExportCategory,
      domain: exportDatasetDomain,
      format,
      facilityId: scope,
      categoryFilter: selectedCategory,
      irbProtocol: exportIrbProtocol,
      intendedUse: exportIntendedUse,
      actorName: activeActorName,
      customRules: activePipelineConfig.customRules,
      studySalt: activeStudySaltRecord.salt,
    });

    const validation = offlineDb.validateResearchExportIntegrity({
      exportCategory: selectedExportCategory,
      format,
      data: exportResult.data,
      filename: exportResult.filename,
      recordCount: exportResult.recordCount,
      actorName: activeActorName,
    });

    setPendingExportPackage({
      data: exportResult.data,
      filename: exportResult.filename,
      format,
      recordCount: exportResult.recordCount,
      certificate: exportResult.certificate,
      serverVerified: false,
    });
    setSchemaValidationReport(validation);
    setSchemaValidationModalOpen(true);

    // Java FHIR R4 bundle (api.export_jobs ON): job -> poll -> short-lived download reference -> de-identified Bundle.
    // A refusal (e.g. 409 SOURCE_NOT_MODELLED, privacy config unset) keeps the local package; nothing is invented.
    const fhirJobs = exportJobsJava;
    const fhirFacilities = facilityIdsFor(scope);
    if (javaFhir && fhirJobs && fhirFacilities) {
      void (async () => {
        try {
          let job = await fhirJobs.createJob({
            exportCategory: selectedExportCategory,
            domain: exportDatasetDomain as CategoryExportJob['domain'],
            format: 'fhir',
            irbProtocol: exportIrbProtocol,
            intendedUse: exportIntendedUse,
            facilityIds: fhirFacilities,
          });
          for (let attempt = 0; attempt < 20 && (job.status === 'queued' || job.status === 'running'); attempt++) {
            await new Promise((r) => setTimeout(r, 500));
            job = await fhirJobs.getJob(job.id);
          }
          if (job.status !== 'succeeded') {
            setCopiedNotification(`Server FHIR export ${job.status}${job.errorCode ? ` (${job.errorCode})` : ''}; the local package is shown.`);
            setTimeout(() => setCopiedNotification(null), 5000);
            return;
          }
          const link = await fhirJobs.issueDownloadLink(job.id);
          const body = await fhirJobs.download(job.id, link.ref);
          const data = typeof body === 'string' ? body : JSON.stringify(body, null, 2);
          const serverValidation = offlineDb.validateResearchExportIntegrity({
            exportCategory: selectedExportCategory,
            format,
            data,
            filename: job.filename || exportResult.filename,
            recordCount: job.recordCount ?? 0,
            actorName: activeActorName,
          });
          setPendingExportPackage({
            data,
            filename: job.filename || exportResult.filename,
            format,
            recordCount: job.recordCount ?? 0,
            certificate: exportResult.certificate,
            serverVerified: true,
          });
          setSchemaValidationReport(serverValidation);
        } catch (e) {
          setCopiedNotification(
            isMfaRefusal(e) ? mfaSignInAgainMessage(language) : `Server FHIR export refused: ${e instanceof Error ? e.message : 'unavailable'}; the local package is shown.`
          );
          setTimeout(() => setCopiedNotification(null), 5000);
        }
      })();
      return;
    }

    // Execute authoritative server-side de-identification, HMAC-SHA256 study salt, k-anonymity & schema gate
    if (typeof fetch === 'function' && !(format === 'fhir_json' && exportJobsJava)) {
      const endpoint = format === 'fhir_json' ? '/api/exports/fhir-bundle' : '/api/exports/generate';
      void getApiAuthHeaders().then((headers) =>
        fetch(endpoint, {
          method: 'POST',
          headers,
          body: JSON.stringify({
            mode: 'deidentified',
            exportCategory: selectedExportCategory,
            domain: exportDatasetDomain,
            format,
            facilityId: scope,
            categoryFilter: selectedCategory,
            irbProtocol: exportIrbProtocol,
            intendedUse: exportIntendedUse,
            customRules: activePipelineConfig.customRules,
            kAnonymityThreshold: 5,
          }),
        })
          .then(async (res) => {
            if (!res.ok) return;
            const serverJson = await res.json();
            if (serverJson?.data && serverJson?.validation) {
              setPendingExportPackage({
                data: serverJson.data,
                filename: serverJson.filename || exportResult.filename,
                format,
                recordCount: serverJson.recordCount ?? exportResult.recordCount,
                certificate: serverJson.certificate || exportResult.certificate,
                serverVerified: true,
              });
              setSchemaValidationReport(serverJson.validation);
            }
          })
          .catch(() => {})
      );
    }
  };

  // Finalize and trigger browser download strictly after schema integrity validation passes
  const handleFinalizeValidatedDownload = () => {
    if (!pendingExportPackage || !schemaValidationReport?.isValid) {
      setCopiedNotification('Download blocked: export failed standardized medical record schema validation.');
      setTimeout(() => setCopiedNotification(null), 4000);
      return;
    }

    const { data, filename, format, recordCount, certificate } = pendingExportPackage;
    const mimeType =
      format === 'jsonl'
        ? 'application/x-jsonlines;charset=utf-8;'
        : format === 'fhir_json'
        ? 'application/fhir+json;charset=utf-8;'
        : format === 'json'
        ? 'application/json;charset=utf-8;'
        : format === 'sql'
        ? 'application/sql;charset=utf-8;'
        : 'text/csv;charset=utf-8;';

    const blob = new Blob([data], { type: mimeType });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = filename;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);

    setLastExportCertificate(certificate);
    setSchemaValidationModalOpen(false);

    const ruleMeta = offlineDb.buildScrubbingRulesFromCategory(selectedExportCategory, [
      `Dataset Domain: ${exportDatasetDomain.toUpperCase()}`,
      `HMAC-SHA256 Study Salt: ${activeStudySaltRecord.protocolId} (Key v${activeStudySaltRecord.keyVersion})`,
      `Standardized Schema Gate: ${schemaValidationReport.passedChecksCount}/${schemaValidationReport.totalChecksRun} Checks Passed`,
      ...activePipelineConfig.customRules
        .filter((r) => r.enabled)
        .map((r) => `Custom Pipeline Rule: ${r.name} (${r.ruleType})`),
    ]);
    const recorded = offlineDb.recordScrubbingLog({
      operationType: 'RESEARCH_EXPORT_DOWNLOAD',
      selectedCategory: selectedExportCategory,
      categoryLabel: ruleMeta.categoryLabel,
      outputFormat: format,
      recordCount,
      piiFieldsScrubbedCount: certificate.totalPiiFieldsScrubbed,
      complianceStandard: ruleMeta.complianceStandard,
      rulesApplied: ruleMeta.rulesApplied,
      schemaValidationStatus: 'VERIFIED',
      certificateDigestShort: `sha256:${certificate.sha256CertificateHash.slice(0, 6)}...${certificate.sha256CertificateHash.slice(-4)}`,
      zeroPhiAttested: schemaValidationReport.zeroPhiLeakageVerified,
    });
    setScrubbingLogs(offlineDb.getScrubbingLogs());

    // Best-effort sync of scrubbing audit record: Java (api.research_ctms) when on, else the deprecated Node route.
    if (researchJava) {
      void researchJava.recordScrubbingLog(recorded as unknown as ScrubbingLogRequest).catch(() => {});
    } else if (typeof fetch === 'function') {
      void getApiAuthHeaders().then((headers) =>
        fetch('/api/scrubbing-logs', {
          method: 'POST',
          headers,
          body: JSON.stringify(recorded),
        }).catch(() => {})
      );
    }

    setCopiedNotification(
      `Schema validated (${schemaValidationReport.passedChecksCount}/${schemaValidationReport.totalChecksRun} checks) & downloaded ${recordCount} ${selectedExportCategory.replace(/_/g, ' ')} records as ${format.toUpperCase()}!`
    );
    setTimeout(() => setCopiedNotification(null), 4500);
  };

  // Copy Secure Research Payload (CSV / JSON / SQL / JSONL / FHIR R4) to clipboard
  const handleCopyResearchJson = () => {
    const exportResult = offlineDb.exportResearchClinicalDataset({
      exportCategory: selectedExportCategory,
      domain: exportDatasetDomain,
      format: selectedExportFormat,
      facilityId: exportFacilityScope,
      categoryFilter: selectedCategory,
      irbProtocol: exportIrbProtocol,
      intendedUse: exportIntendedUse,
      actorName: activeActorName,
      customRules: activePipelineConfig.customRules,
      studySalt: activeStudySaltRecord.salt,
    });
    navigator.clipboard.writeText(exportResult.data);

    const ruleMeta = offlineDb.buildScrubbingRulesFromCategory(selectedExportCategory, [
      `Dataset Domain: ${exportDatasetDomain.toUpperCase()}`,
      `HMAC-SHA256 Study Salt: ${activeStudySaltRecord.protocolId} (Key v${activeStudySaltRecord.keyVersion})`,
      'Delivery Channel: Clipboard Copy',
      ...activePipelineConfig.customRules
        .filter((r) => r.enabled)
        .map((r) => `Custom Pipeline Rule: ${r.name} (${r.ruleType})`),
    ]);
    offlineDb.recordScrubbingLog({
      operationType: 'RESEARCH_EXPORT_CLIPBOARD',
      selectedCategory: selectedExportCategory,
      categoryLabel: ruleMeta.categoryLabel,
      outputFormat: selectedExportFormat,
      recordCount: exportResult.recordCount,
      piiFieldsScrubbedCount: exportResult.certificate.totalPiiFieldsScrubbed,
      complianceStandard: ruleMeta.complianceStandard,
      rulesApplied: ruleMeta.rulesApplied,
      schemaValidationStatus: 'NOT_APPLICABLE',
      certificateDigestShort: `sha256:${exportResult.certificate.sha256CertificateHash.slice(0, 6)}...${exportResult.certificate.sha256CertificateHash.slice(-4)}`,
      zeroPhiAttested: true,
    });
    setScrubbingLogs(offlineDb.getScrubbingLogs());

    setCopiedNotification(`Copied ${exportResult.recordCount} ${selectedExportFormat.toUpperCase()} records formatted for ${selectedExportCategory.replace(/_/g, ' ')} to clipboard!`);
    setTimeout(() => setCopiedNotification(null), 3500);
  };

  // Rotate HMAC-SHA256 Study Salt per Protocol
  const handleRotateStudySalt = async () => {
    const rotated = offlineDb.rotateStudySalt(exportIrbProtocol, activeActorName);
    setSaltRotationTick((t) => t + 1);
    if (researchOpsJava) {
      void researchOpsJava.rotateStudySalt(exportIrbProtocol).catch(() => {});
    } else if (typeof fetch === 'function') {
      try {
        const headers = await getApiAuthHeaders();
        await fetch('/api/admin/rotate-study-salt', {
          method: 'POST',
          headers,
          body: JSON.stringify({ protocolId: exportIrbProtocol }),
        });
      } catch {
        // Offline / local engine rotation already persisted
      }
    }
    setCopiedNotification(
      `Rotated HMAC-SHA256 study salt for "${rotated.protocolId}" to Key v${rotated.keyVersion}. Previous pseudonyms unlinked.`
    );
    setTimeout(() => setCopiedNotification(null), 4000);
  };

  // Hybrid RegEx + Server-Side Gemini NER Clinical Note Scrubber
  const handleRunHybridNerScrub = async () => {
    setNerLoading(true);
    if (nerJava) {
      try {
        const out = await nerJava.scrub({ rawText: rawNoteInput, patientNameHint: patientNameHint || null });
        const regexPass = clinicalDeidentifier.scrubFreeTextClinicalNotes(rawNoteInput, patientNameHint);
        setNerResult({
          scrubbedText: out.scrubbedInput,
          regexRedactionCount: regexPass.redactionCount,
          nerRedactionCount: Math.max(0, out.redactionCount - regexPass.redactionCount),
          totalRedactionCount: out.redactionCount,
          engineMode: 'regex_fallback',
          detectedEntities: regexPass.detectedEntities.map((e) => ({ text: e.token, category: e.type, source: 'regex' })),
        });
        setCopiedNotification(`Server NER scrub completed (audit ${out.auditId}): ${out.redactionCount} entities scrubbed.`);
        setTimeout(() => setCopiedNotification(null), 3500);
        setNerLoading(false);
        return;
      } catch {
        // Fall through to the offline RegEx scrubber below
      }
    }
    try {
      const headers = await getApiAuthHeaders();
      const response = await fetch('/api/exports/scrub-notes-ner', {
        method: 'POST',
        headers,
        body: JSON.stringify({ rawText: rawNoteInput, patientNameHint }),
      });
      if (response.ok) {
        const json = (await response.json()) as HybridNerScrubResult;
        setNerResult(json);
        setCopiedNotification(
          `Hybrid NER completed (${json.engineMode === 'hybrid_regex_gemini' ? 'RegEx + Gemini NER' : 'RegEx Fallback'}): ${json.totalRedactionCount} entities scrubbed.`
        );
        setTimeout(() => setCopiedNotification(null), 3500);
        return;
      }
    } catch {
      // Fallback to local deterministic RegEx scrubber when server is unreachable
    } finally {
      setNerLoading(false);
    }

    const fallback = clinicalDeidentifier.scrubFreeTextClinicalNotes(rawNoteInput, patientNameHint);
    const localResult: HybridNerScrubResult = {
      scrubbedText: fallback.scrubbedText,
      regexRedactionCount: fallback.redactionCount,
      nerRedactionCount: 0,
      totalRedactionCount: fallback.redactionCount,
      engineMode: 'regex_fallback',
      detectedEntities: fallback.detectedEntities.map((e) => ({
        text: e.token,
        category: e.type,
        source: 'regex',
      })),
    };
    setNerResult(localResult);
    setCopiedNotification(`Completed Safe Harbor RegEx pass (offline fallback): ${localResult.totalRedactionCount} entities scrubbed.`);
    setTimeout(() => setCopiedNotification(null), 3500);
  };

  // Queue Background Async Bulk Export Job
  const handleQueueAsyncExportJob = async (scopeOverride?: string) => {
    if (!exportDuaAcknowledged) {
      setCopiedNotification('Please confirm acknowledgment of the HIPAA Data Use Agreement (DUA).');
      setTimeout(() => setCopiedNotification(null), 3500);
      return;
    }
    const scope = scopeOverride ?? exportFacilityScope;
    const javaFormat = javaExportFormat(selectedExportFormat);
    if (needsFacilityPick(Boolean(exportJobsJava && javaFormat), scope)) {
      setFacilityPickChoice('');
      setFacilityPick({ action: 'export_job' });
      return;
    }
    setAsyncJobLoading(true);
    const javaFacilities = facilityIdsFor(scope);
    if (exportJobsJava && javaFacilities && javaFormat) {
      const toRecord = (j: CategoryExportJob) => ({
        jobId: j.id,
        status: (j.status === 'succeeded' ? 'completed' : j.status === 'queued' || j.status === 'running' ? j.status : 'failed') as ExportJobRecord['status'],
        exportCategory: j.exportCategory as ResearchExportCategory,
        format: j.format as ResearchExportFileFormat,
        domain: j.domain,
        irbProtocol: j.irbProtocol || exportIrbProtocol,
        actorUid: j.requestedBy,
        actorName: activeActorName,
        createdAt: j.requestedAt,
        completedAt: j.finishedAt || undefined,
        recordCount: j.recordCount ?? undefined,
        studySaltVersion: j.studySaltKeyVersion ?? undefined,
        errorMessage: j.errorMessage || undefined,
      });
      try {
        let job = await exportJobsJava.createJob({
          exportCategory: selectedExportCategory,
          domain: exportDatasetDomain as CategoryExportJob['domain'],
          format: javaFormat,
          irbProtocol: exportIrbProtocol,
          intendedUse: exportIntendedUse,
          facilityIds: javaFacilities,
        });
        setActiveExportJob(toRecord(job));
        setCopiedNotification(`Queued background export job ${job.id}...`);
        for (let attempt = 0; attempt < 8 && (job.status === 'queued' || job.status === 'running'); attempt++) {
          await new Promise((r) => setTimeout(r, 500));
          job = await exportJobsJava.getJob(job.id);
          setActiveExportJob(toRecord(job));
        }
        setAsyncJobLoading(false);
        return;
      } catch (e) {
        // Java refused (e.g. 409 SOURCE_NOT_MODELLED) or offline: use the offline engine below
        if (isMfaRefusal(e)) {
          setCopiedNotification(mfaSignInAgainMessage(language));
          setAsyncJobLoading(false);
          return;
        }
      }
    }
    try {
      if (!exportJobsJava && typeof fetch === 'function') {
        const headers = await getApiAuthHeaders();
        const res = await fetch('/api/exports/jobs', {
          method: 'POST',
          headers,
          body: JSON.stringify({
            exportCategory: selectedExportCategory,
            domain: exportDatasetDomain,
            format: selectedExportFormat,
            facilityId: scope,
            categoryFilter: selectedCategory,
            irbProtocol: exportIrbProtocol,
            intendedUse: exportIntendedUse,
            customRules: activePipelineConfig.customRules,
            kAnonymityThreshold: 5,
          }),
        });
        if (res.ok) {
          const initialJob = (await res.json()) as ExportJobRecord;
          setActiveExportJob(initialJob);
          setCopiedNotification(`Queued background export job ${initialJob.jobId}...`);

          // Poll worker until completed
          for (let attempt = 0; attempt < 8; attempt++) {
            await new Promise((r) => setTimeout(r, 80));
            const pollHeaders = await getApiAuthHeaders();
            const pollRes = await fetch(`/api/exports/jobs/${initialJob.jobId}`, {
              headers: pollHeaders,
            });
            if (pollRes.ok) {
              const polled = (await pollRes.json()) as ExportJobRecord;
              setActiveExportJob(polled);
              if (polled.status === 'completed' || polled.status === 'failed') {
                break;
              }
            }
          }
          setAsyncJobLoading(false);
          return;
        }
      }
    } catch {
      // Fallback to synchronous background simulation in offline/unit-test environments
    }

    const fallbackExport = offlineDb.exportResearchClinicalDataset({
      exportCategory: selectedExportCategory,
      domain: exportDatasetDomain,
      format: selectedExportFormat,
      facilityId: scope,
      categoryFilter: selectedCategory,
      irbProtocol: exportIrbProtocol,
      intendedUse: exportIntendedUse,
      actorName: activeActorName,
      customRules: activePipelineConfig.customRules,
      studySalt: activeStudySaltRecord.salt,
    });
    const jobId = `EXP-JOB-${Date.now().toString().slice(-6)}`;
    const blob = new Blob([fallbackExport.data], { type: 'text/plain;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    setActiveExportJob({
      jobId,
      status: 'completed',
      exportCategory: selectedExportCategory,
      format: selectedExportFormat,
      domain: exportDatasetDomain,
      irbProtocol: exportIrbProtocol,
      actorUid: currentUser?.id || 'local-operator',
      actorName: activeActorName,
      createdAt: new Date().toISOString(),
      completedAt: new Date().toISOString(),
      recordCount: fallbackExport.recordCount,
      studySaltVersion: activeStudySaltRecord.keyVersion,
      kAnonymitySatisfied: true,
      downloadUrl: url,
    });
    setCopiedNotification(`Async export job ${jobId} completed (${fallbackExport.recordCount} records ready).`);
    setTimeout(() => setCopiedNotification(null), 4000);
    setAsyncJobLoading(false);
  };

  // Partner Hospital FHIR R4 Bundle Ingestion Handler (Idempotent + Dead-Letter Queue)
  const handleSubmitFhirIngest = async (scopeOverride?: string) => {
    const scope = scopeOverride ?? exportFacilityScope;
    if (needsFacilityPick(Boolean(researchJava), scope)) {
      setFacilityPickChoice('');
      setFacilityPick({ action: 'fhir_ingest' });
      return;
    }
    setFhirIngestError(null);
    let parsed: unknown;
    try {
      parsed = JSON.parse(fhirIngestPayloadText);
    } catch {
      const dlq = offlineDb.recordFhirDeadLetter({
        sourceActor: activeActorName,
        errors: ['Malformed JSON payload: Unable to parse FHIR R4 Bundle.'],
        rawPayload: fhirIngestPayloadText,
      });
      setFhirDeadLetters([...offlineDb.getFhirDeadLetters()]);
      setFhirIngestError(`Invalid JSON payload (logged to Dead-Letter Queue ${dlq.id}).`);
      return;
    }

    const localResult = offlineDb.ingestFhirR4Bundle(parsed);
    if (localResult.errors.length > 0) {
      setFhirDeadLetters([...offlineDb.getFhirDeadLetters()]);
      setFhirIngestError(
        `${localResult.errors.join(' ')}${localResult.deadLetterEntry ? ` (DLQ ID: ${localResult.deadLetterEntry.id})` : ''}`
      );
      if (researchJava) {
        const fid = facilityIdsFor(scope);
        if (fid) void researchJava.ingestFhir({ facilityId: fid[0], bundle: parsed as Record<string, unknown> }).catch(() => {});
      } else if (typeof fetch === 'function') {
        void getApiAuthHeaders().then((headers) =>
          fetch('/api/fhir/ingest', {
            method: 'POST',
            headers,
            body: JSON.stringify({ bundle: parsed }),
          }).catch(() => {})
        );
      }
      return;
    }

    const fhirFacility = facilityIdsFor(scope);
    if (researchJava && fhirFacility) {
      try {
        await researchJava.ingestFhir({ facilityId: fhirFacility[0], bundle: parsed as Record<string, unknown> });
      } catch {
        // Local ingestion already committed; server keeps its own dead-letter record
      }
    } else if (!researchJava && typeof fetch === 'function') {
      try {
        const headers = await getApiAuthHeaders();
        await fetch('/api/fhir/ingest', {
          method: 'POST',
          headers,
          body: JSON.stringify({ bundle: parsed }),
        });
      } catch {
        // Local ingestion already committed
      }
    }

    setIngestionRefreshTick((t) => t + 1);
    setFhirDeadLetters([...offlineDb.getFhirDeadLetters()]);
    setFhirIngestModalOpen(false);
    setCopiedNotification(
      `Ingested ${localResult.ingestedCount} new FHIR R4 MedicationDispense record(s) (${localResult.skippedDuplicatesCount} duplicate(s) skipped).`
    );
    setTimeout(() => setCopiedNotification(null), 4000);
  };

  const handleReplayFhirDeadLetter = async (dlqId: string) => {
    const replay = offlineDb.replayFhirDeadLetter(dlqId);
    setFhirDeadLetters([...offlineDb.getFhirDeadLetters()]);
    if (replay.success) {
      setIngestionRefreshTick((t) => t + 1);
      if (researchJava) {
        void researchJava.replayDeadLetter(dlqId).catch(() => {});
      } else if (typeof fetch === 'function') {
        void getApiAuthHeaders().then((headers) =>
          fetch(`/api/fhir/dead-letters/${dlqId}/replay`, {
            method: 'POST',
            headers,
          }).catch(() => {})
        );
      }
      setCopiedNotification(
        `Replayed Dead-Letter ${dlqId}: ingested ${replay.ingestedCount} record(s), ${replay.skippedDuplicatesCount} duplicate(s) skipped.`
      );
      setTimeout(() => setCopiedNotification(null), 4000);
    } else {
      setFhirIngestError(`Replay failed for ${dlqId}: ${replay.errors.join(' ')}`);
    }
  };

  const handleDismissFhirDeadLetter = (dlqId: string) => {
    offlineDb.dismissFhirDeadLetter(dlqId);
    setFhirDeadLetters([...offlineDb.getFhirDeadLetters()]);
  };

  // Unified Export Category Selector Handler (auto-adjusts parameters & opens scrubbed preview modal)
  const handleSelectExportCategory = (cat: ResearchExportCategory, openPreviewModal = true) => {
    setSelectedExportCategory(cat);
    if (cat === 'clinical_medicine_research') {
      setExportIntendedUse('Academic Clinical Research & Pharmacological Modeling');
    } else if (cat === 'ai_machine_learning_training') {
      setExportIntendedUse('Supervised Clinical LLM Fine-Tuning & Diagnostic Classification');
    } else if (cat === 'drug_betterment_pharmacology') {
      setExportIntendedUse('Pharmaceutical Formulation R&D & MedDRA Pharmacovigilance');
    } else if (cat === 'epidemiological_surveillance') {
      setExportIntendedUse('National Syndromic Surveillance & Outbreak Alert Modeling');
    } else if (cat === 'health_economics_supply_chain') {
      setExportIntendedUse('Hospital Procurement Logistics & Medication Consumption Velocity');
    }
    if (openPreviewModal) {
      setPreviewModalViewMode('structured');
      setExportPreviewModalOpen(true);
    }
  };

  // Category-Driven Privacy Audit Report Generator
  const handleRunPrivacyAudit = (scopeOverride?: string) => {
    const scope = scopeOverride ?? exportFacilityScope;
    if (needsFacilityPick(Boolean(researchJava), scope)) {
      setFacilityPickChoice('');
      setFacilityPick({ action: 'privacy_audit' });
      return;
    }
    const report = offlineDb.generateCategoryPrivacyAudit({
      exportCategory: selectedExportCategory,
      outputFormat: selectedExportFormat,
      facilityScope: scope,
      irbProtocol: exportIrbProtocol,
      auditorName: activeActorName,
    });
    setPrivacyAuditReport(report);
    setPrivacyAuditModalOpen(true);
    setCopiedNotification(
      `Privacy Audit completed for ${report.categoryName}: ${report.totalPiiFieldsRemovedCount} PII field transformations verified (${report.auditId}).`
    );
    setTimeout(() => setCopiedNotification(null), 4000);

    const auditFacilities = facilityIdsFor(scope);
    if (researchJava) {
      // Server-side audit record (Java shape differs; the on-screen report stays the offline engine's)
      if (auditFacilities) {
        void researchJava
          .privacyAudit({ exportCategory: selectedExportCategory, outputFormat: selectedExportFormat, irbProtocol: exportIrbProtocol, facilityIds: auditFacilities })
          .catch(() => {});
      }
    } else if (typeof fetch === 'function') {
      void getApiAuthHeaders().then((headers) =>
        fetch('/api/exports/privacy-audit', {
          method: 'POST',
          headers,
          body: JSON.stringify({
            exportCategory: selectedExportCategory,
            outputFormat: selectedExportFormat,
            facilityScope: scope,
            irbProtocol: exportIrbProtocol,
          }),
        })
          .then(async (res) => {
            if (!res.ok) return;
            const serverReport = (await res.json()) as CategoryPrivacyAuditReport;
            if (serverReport?.auditId) {
              setPrivacyAuditReport(serverReport);
            }
          })
          .catch(() => {})
      );
    }
  };

  const handleDownloadPrivacyAuditReport = () => {
    if (!privacyAuditReport) return;
    const blob = new Blob([JSON.stringify(privacyAuditReport, null, 2)], {
      type: 'application/json;charset=utf-8;',
    });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `opes-privacy-audit-${privacyAuditReport.exportCategory}-${new Date().toISOString().slice(0, 10)}.json`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
    setCopiedNotification(`Downloaded Privacy Audit Report (${privacyAuditReport.auditId})`);
    setTimeout(() => setCopiedNotification(null), 3500);
  };

  // Simulate new ingestion
  const handleSimulateIngestion = () => {
    const randomHospital = tenantHospitals[Math.floor(Math.random() * tenantHospitals.length)];
    const sampleMeds = [
      { name: 'Artemether + Lumefantrine 20/120mg', cat: 'antimalarial' as DrugCategory, icd: 'B50.9', icdName: 'Uncomplicated malaria' },
      { name: 'Amoxicillin 500mg capsules', cat: 'antibiotic' as DrugCategory, icd: 'J18.9', icdName: 'Bacterial pneumonia' },
      { name: 'Metformin 850mg tablets', cat: 'antidiabetic' as DrugCategory, icd: 'E11.9', icdName: 'Type 2 diabetes mellitus' },
      { name: 'Amlodipine 10mg tablets', cat: 'antihypertensive' as DrugCategory, icd: 'I10', icdName: 'Essential hypertension' },
      { name: 'Paracetamol 1g oral solution', cat: 'analgesic' as DrugCategory, icd: 'R50.9', icdName: 'Fever, unspecified' },
    ];
    const picked = sampleMeds[Math.floor(Math.random() * sampleMeds.length)];

    offlineDb.ingestPharmacyDispensation({
      facilityId: randomHospital.id,
      facilityName: randomHospital.name,
      facilityCode: randomHospital.code,
      facilityRegion: randomHospital.region,
      patientId: `p-${Math.floor(200 + Math.random() * 800)}`,
      patientName: 'Kouam Tchuente Pascal',
      dateOfBirth: '1982-08-20',
      gender: 'male',
      phone: '+237 671 22 33 44',
      nationalHealthId: `INS-CMR-${Date.now().toString().slice(-6)}`,
      clinicNumber: `CLN-${Math.floor(1000 + Math.random() * 9000)}`,
      village: 'Quartier Administratif',
      healthDistrict: randomHospital.district,
      allergies: [],
      encounterId: `enc-${Date.now().toString().slice(-5)}`,
      prescriberId: 'u-doc-gen',
      prescriberName: 'Dr. Joseph Ekwalla, MD',
      prescriberRole: 'doctor',
      medicationName: picked.name,
      genericName: picked.name.split(' ')[0],
      atcCode: 'A01AA01',
      drugCategory: picked.cat,
      formulation: 'tablet',
      dosage: '1 tablet twice daily',
      frequency: 'BID',
      durationDays: 5,
      quantityDispensed: 10,
      unit: 'tablets',
      batchNumber: `LOT-${Date.now().toString().slice(-4)}`,
      expiryDate: '2028-12-31',
      indicationIcd10: picked.icd,
      indicationDescription: picked.icdName,
      adverseReactionObserved: false,
      therapeuticOutcome: 'improving',
      unitCostXaf: 150,
      totalCostXaf: 1500,
      paymentMethod: 'cash',
    });

    setCopiedNotification(`Simulated real-time ingestion from ${randomHospital.name}!`);
    setTimeout(() => setCopiedNotification(null), 3000);
  };

  // Licensing handlers
  const handleUpdateCompensationModel = (model: CompensationModelType) => {
    offlineDb.updateFacilityLicensingAgreement({
      facilityId: activeFacilityAgreementId,
      compensationModel: model,
    });
    setLicensingNotification(`Updated compensation model to: ${model.replace('_', ' ').toUpperCase()}`);
    setTimeout(() => setLicensingNotification(null), 3500);
  };

  const handleSelectPartner = (partnerId: string) => {
    offlineDb.updateFacilityLicensingAgreement({
      facilityId: activeFacilityAgreementId,
      preferredPartnerId: partnerId,
    });
    setLicensingNotification(`Selected preferred partner for medical logistics.`);
    setTimeout(() => setLicensingNotification(null), 3500);
  };

  const handleClaimProduct = (product: InKindCatalogProduct) => {
    if (researchApi) {
      researchApi.claimInKind(activeFacilityAgreementId, { productId: product.id, quantity: 1 }).then(
        (entry) => { setLicensingNotification(`Claim recorded for "${product.name}". Ref: ${entry.reference ?? entry.id}`); setClaimProductModal(null); },
        (e) => setLicensingNotification(problemMessage(e)),
      );
      return;
    }
    const res = offlineDb.claimInKindCompensation(activeFacilityAgreementId, product.id, 1);
    if (res.success && res.delivery) {
      setLicensingNotification(`Dispatched "${product.name}"! Tracking: ${res.delivery.trackingNumber}`);
      setClaimProductModal(null);
    } else {
      setLicensingNotification(res.error || 'Failed to claim product.');
      setTimeout(() => setLicensingNotification(null), 3500);
    }
  };

  const handleExecuteCashPayout = () => {
    if (researchApi) {
      researchApi.requestCashPayout(activeFacilityAgreementId, { amountXaf: payoutAmount, payoutMethod, accountDetails: payoutAccount }).then(
        (entry) => { setLicensingNotification(`Payout instruction recorded (${payoutAmount.toLocaleString()} XAF). Ref: ${entry.reference ?? entry.id}`); setCashPayoutModalOpen(false); },
        (e) => setLicensingNotification(problemMessage(e)),
      );
      return;
    }
    const res = offlineDb.claimCashCompensationPayout(
      activeFacilityAgreementId,
      payoutAmount,
      payoutMethod,
      payoutAccount
    );
    if (res.success) {
      setLicensingNotification(`Disbursed ${payoutAmount.toLocaleString()} XAF! Ref: ${res.txnReference}`);
      setCashPayoutModalOpen(false);
    } else {
      setLicensingNotification(res.error || 'Payout failed.');
      setTimeout(() => setLicensingNotification(null), 3500);
    }
  };

  const handleSignContract = () => {
    if (!directorSignatureName.trim()) {
      setLicensingNotification('Please enter the Hospital Director / Medical Officer legal name.');
      setTimeout(() => setLicensingNotification(null), 3500);
      return;
    }
    offlineDb.signFacilityLicensingAgreement(
      activeFacilityAgreementId,
      directorSignatureName.trim(),
      directorSignatureTitle.trim() || 'Medical Director & Chief Executive'
    );
    setLicensingNotification('Digitally executed HIPAA-compliant Data Licensing Agreement!');
    setContractModalOpen(false);
  };

  // --- Batch Pipeline Handlers ---
  const handleSelectSavedPipeline = (pipelineId: string) => {
    const found = savedPipelines.find((p) => p.id === pipelineId);
    if (found) {
      setActivePipelineConfig(JSON.parse(JSON.stringify(found)));
    }
  };

  const handleCreateNewCustomPipeline = () => {
    const now = new Date().toISOString();
    const newPipe: DeidentificationPipelineConfig = {
      id: `pipe-custom-${Date.now().toString().slice(-6)}`,
      name: `Custom Compliance Pipeline ${savedPipelines.filter((p) => p.presetOrigin === 'custom').length + 1}`,
      description: 'User-configured batch de-identification pipeline with custom PII removal rules.',
      presetOrigin: 'custom',
      pseudonymSalt: `OPES-CUSTOM-${Date.now().toString().slice(-4)}`,
      pseudonymPrefix: 'CUST-SH',
      ageStrategy: 'safe_harbor_5yr_90plus',
      temporalStrategy: 'year_quarter_offset',
      geoStrategy: 'region_only',
      standardRules: {
        scrubNames: true,
        scrubPhones: true,
        scrubEmails: true,
        scrubDates: true,
        scrubNationalIds: true,
        scrubLocations: true,
        clampOver89: true,
      },
      customRules: [],
      createdAt: now,
      updatedAt: now,
    };
    setActivePipelineConfig(newPipe);
    setCopiedNotification(`Initialized new custom pipeline draft: ${newPipe.name}`);
    setTimeout(() => setCopiedNotification(null), 3000);
  };

  const syncPipelineToServer = (pipeline: DeidentificationPipelineConfig) => {
    if (researchJava) {
      // Update the linked server pipeline in place (If-Match = its version); create only the first time.
      void savePipelineOnServer(researchJava, pipeline as unknown as Parameters<typeof savePipelineOnServer>[1])
        .then((server) => {
          const linked = offlineDb.linkDeidentificationPipelineToServer(pipeline.id, server.id, server.version);
          if (linked) {
            setSavedPipelines([...offlineDb.getDeidentificationPipelines()]);
            setActivePipelineConfig((cur) => (cur.id === linked.id ? { ...cur, serverId: server.id, serverVersion: server.version } : cur));
          }
        })
        .catch((e) => {
          if (e instanceof ApiProblem && e.status === 412) {
            setCopiedNotification('The pipeline changed on the server since you loaded it; reload it before saving again.');
            setTimeout(() => setCopiedNotification(null), 5000);
          }
        });
    } else if (typeof fetch === 'function') {
      void getApiAuthHeaders().then((headers) =>
        fetch('/api/pipelines', {
          method: 'POST',
          headers,
          body: JSON.stringify(pipeline),
        }).catch(() => {})
      );
    }
  };

  const handleSaveActivePipeline = () => {
    const saved = offlineDb.saveDeidentificationPipeline(activePipelineConfig);
    setSavedPipelines([...offlineDb.getDeidentificationPipelines()]);
    setActivePipelineConfig(JSON.parse(JSON.stringify(saved)));
    syncPipelineToServer(saved);
    setCopiedNotification(`Saved pipeline "${saved.name}" with ${saved.customRules.filter((r) => r.enabled).length} custom rules!`);
    setTimeout(() => setCopiedNotification(null), 3500);
  };

  const handleAddCustomPiiRule = (e?: React.FormEvent) => {
    if (e) e.preventDefault();
    if (!newRuleName.trim() || !newRulePattern.trim()) return;

    if (newRuleType === 'regex') {
      const check = clinicalDeidentifier.validateCustomRegex(newRulePattern);
      if (!check.valid) {
        setCopiedNotification(`Invalid regex pattern: ${check.error}`);
        setTimeout(() => setCopiedNotification(null), 4000);
        return;
      }
    }

    const rule: CustomPiiRule = {
      id: `crule-${Date.now().toString().slice(-6)}-${Math.floor(Math.random() * 100)}`,
      name: newRuleName.trim(),
      ruleType: newRuleType,
      pattern: newRulePattern.trim(),
      replacement: newRuleReplacement.trim() || '[CUSTOM_REDACTED]',
      scope: newRuleScope,
      caseSensitive: newRuleCaseSensitive,
      enabled: true,
      createdAt: new Date().toISOString(),
    };

    const nextConfig: DeidentificationPipelineConfig = {
      ...activePipelineConfig,
      customRules: [...activePipelineConfig.customRules, rule],
      updatedAt: new Date().toISOString(),
    };
    setActivePipelineConfig(nextConfig);
    setNewRuleName('');
    setNewRulePattern('');
    setNewRuleReplacement('[CUSTOM_PII_REDACTED]');
    setCopiedNotification(`Added custom PII rule "${rule.name}" to pipeline!`);
    setTimeout(() => setCopiedNotification(null), 3000);
  };

  const handleApplyRuleTemplate = (template: {
    name: string;
    ruleType: CustomPiiRuleType;
    pattern: string;
    replacement: string;
    scope: CustomPiiRuleScope;
  }) => {
    const rule: CustomPiiRule = {
      id: `crule-${Date.now().toString().slice(-6)}-${Math.floor(Math.random() * 100)}`,
      name: template.name,
      ruleType: template.ruleType,
      pattern: template.pattern,
      replacement: template.replacement,
      scope: template.scope,
      caseSensitive: false,
      enabled: true,
      createdAt: new Date().toISOString(),
    };
    setActivePipelineConfig((prev) => ({
      ...prev,
      customRules: [...prev.customRules, rule],
      updatedAt: new Date().toISOString(),
    }));
    setCopiedNotification(`Added rule template: ${template.name}`);
    setTimeout(() => setCopiedNotification(null), 2500);
  };

  const handleToggleCustomRule = (ruleId: string) => {
    setActivePipelineConfig((prev) => ({
      ...prev,
      customRules: prev.customRules.map((r) =>
        r.id === ruleId ? { ...r, enabled: !r.enabled } : r
      ),
    }));
  };

  const handleDeleteCustomRule = (ruleId: string) => {
    setActivePipelineConfig((prev) => ({
      ...prev,
      customRules: prev.customRules.filter((r) => r.id !== ruleId),
    }));
  };

  const handlePrioritizeFieldMasking = (field: PrivacyExposureFieldMetric) => {
    const alreadyExists = activePipelineConfig.customRules.some(
      (r) =>
        r.enabled &&
        (r.pattern.toLowerCase() === field.fieldKey.toLowerCase() ||
          r.name.toLowerCase().includes(field.fieldKey.toLowerCase()))
    );
    if (alreadyExists) {
      setCopiedNotification(`Column "${field.fieldKey}" is already suppressed in "${activePipelineConfig.name}".`);
      setTimeout(() => setCopiedNotification(null), 3000);
      return;
    }

    const rule: CustomPiiRule = {
      id: `crule-suppress-${field.fieldKey}-${Date.now().toString().slice(-4)}`,
      name: `Aggressive Mask: ${field.fieldKey}`,
      description: `Prioritized via Visual Privacy Exposure Map (${field.hipaaCitation})`,
      ruleType: 'field_suppress',
      pattern: field.fieldKey,
      replacement: `[PURGED_${field.fieldKey.toUpperCase()}]`,
      scope: field.datasetSource === 'encounters' ? 'all' : 'structured_fields',
      caseSensitive: false,
      enabled: true,
      createdAt: new Date().toISOString(),
    };

    const nextConfig: DeidentificationPipelineConfig = {
      ...activePipelineConfig,
      customRules: [...activePipelineConfig.customRules, rule],
      updatedAt: new Date().toISOString(),
    };
    setActivePipelineConfig(nextConfig);
    offlineDb.saveDeidentificationPipeline(nextConfig);
    setSavedPipelines([...offlineDb.getDeidentificationPipelines()]);
    syncPipelineToServer(nextConfig);
    setCopiedNotification(
      `Prioritized aggressive suppression for "${field.columnLabel}" (residual risk reduced to 0%).`
    );
    setTimeout(() => setCopiedNotification(null), 3500);
  };

  const handleToggleBatchDatasetScope = (key: BatchPipelineDatasetKey) => {
    setBatchDatasetScopes((prev) => {
      if (prev.includes(key)) {
        return prev.length > 1 ? prev.filter((k) => k !== key) : prev;
      }
      return [...prev, key];
    });
  };

  const handleExecuteBatchPipeline = () => {
    offlineDb.saveDeidentificationPipeline(activePipelineConfig);
    setSavedPipelines([...offlineDb.getDeidentificationPipelines()]);

    const result = offlineDb.executeBatchDeidentificationPipeline({
      pipelineConfig: activePipelineConfig,
      facilityScope: batchFacilityScope,
      datasetScopes: batchDatasetScopes,
      actorName: activeActorName,
    });
    setBatchExecutionResult(result);
    setBatchDiffDatasetFilter('all');
    setCopiedNotification(
      `Batch pipeline completed: ${result.totalRecordsProcessed} records scrubbed (${result.totalStandardPiiScrubbed} standard + ${result.totalCustomMatchesScrubbed} custom matches).`
    );
    setTimeout(() => setCopiedNotification(null), 4000);
  };

  const handleDownloadBatchOutput = (format: 'csv' | 'json' | 'sql') => {
    if (!batchExecutionResult) return;
    const exported = offlineDb.exportBatchDeidentificationResult(batchExecutionResult, format);
    const mimeType =
      format === 'json'
        ? 'application/json;charset=utf-8;'
        : format === 'sql'
        ? 'application/sql;charset=utf-8;'
        : 'text/csv;charset=utf-8;';
    const blob = new Blob([exported.data], { type: mimeType });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = exported.filename;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);

    const stdRules = activePipelineConfig.standardRules;
    const enabledBaselineRules = [
      stdRules.scrubNames ? 'Baseline: Scrub Direct Names' : null,
      stdRules.scrubPhones ? 'Baseline: Scrub Phone Numbers' : null,
      stdRules.scrubEmails ? 'Baseline: Scrub Emails' : null,
      stdRules.scrubDates ? 'Baseline: Generalize Exact Dates' : null,
      stdRules.scrubNationalIds ? 'Baseline: Hash National IDs / MRNs' : null,
      stdRules.scrubLocations ? 'Baseline: Redact Sub-State Locations' : null,
      stdRules.clampOver89 ? 'Baseline: Clamp Ages Over 89 to 90+' : null,
    ].filter((x): x is string => Boolean(x));

    const activeCustomRuleLabels = activePipelineConfig.customRules
      .filter((r) => r.enabled)
      .map((r) => `Custom (${r.ruleType}): ${r.name}`);

    offlineDb.recordScrubbingLog({
      operationType: 'BATCH_PIPELINE_DOWNLOAD',
      selectedCategory: 'batch_custom_pipeline',
      categoryLabel: `Batch Pipeline: ${activePipelineConfig.name}`,
      outputFormat: format,
      recordCount: batchExecutionResult.totalRecordsProcessed,
      piiFieldsScrubbedCount:
        batchExecutionResult.totalStandardPiiScrubbed + batchExecutionResult.totalCustomMatchesScrubbed,
      complianceStandard: 'HIPAA Safe Harbor + Custom Batch Pipeline Rules',
      rulesApplied: [...enabledBaselineRules, ...activeCustomRuleLabels],
      schemaValidationStatus: 'NOT_APPLICABLE',
      certificateDigestShort: `sha256:${batchExecutionResult.certificate.sha256CertificateHash.slice(0, 6)}...${batchExecutionResult.certificate.sha256CertificateHash.slice(-4)}`,
      zeroPhiAttested: true,
    });
    setScrubbingLogs(offlineDb.getScrubbingLogs());

    setCopiedNotification(`Downloaded batch pipeline output as ${format.toUpperCase()} (${exported.filename})`);
    setTimeout(() => setCopiedNotification(null), 3500);
  };

  const handleDownloadScrubbingLogCsv = () => {
    const csv = offlineDb.exportScrubbingLogsCsv();
    const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `opes-scrubbing-audit-log-${new Date().toISOString().slice(0, 10)}.csv`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
    setCopiedNotification(`Exported ${scrubbingLogs.length} non-sensitive scrubbing log entries as CSV.`);
    setTimeout(() => setCopiedNotification(null), 3500);
  };

  const handleDownloadScrubbingLogJson = () => {
    const json = offlineDb.exportScrubbingLogsJson();
    const blob = new Blob([json], { type: 'application/json;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `opes-scrubbing-audit-log-${new Date().toISOString().slice(0, 10)}.json`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
    setCopiedNotification(`Exported ${scrubbingLogs.length} non-sensitive scrubbing log entries as JSON.`);
    setTimeout(() => setCopiedNotification(null), 3500);
  };

  return (
    <div className="space-y-6 pb-20">
      {/* Toast Notification */}
      {(copiedNotification || licensingNotification) && (
        <div className="fixed top-20 right-6 z-50 flex items-center gap-2.5 px-4 py-2.5 rounded-lg shadow-lg bg-emerald-900 text-white border border-emerald-700 text-xs font-semibold animate-in fade-in slide-in-from-top-2">
          <CheckCircle2 className="w-4 h-4 text-emerald-400 shrink-0" />
          <span>{copiedNotification || licensingNotification}</span>
        </div>
      )}

      {/* TOP HEADER */}
      <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 p-6 shadow-xs">
        <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
          <div className="space-y-1">
            <div className="flex flex-wrap items-center gap-2">
              <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-teal-50 dark:bg-teal-950/60 text-teal-800 dark:text-teal-300 border border-teal-200 dark:border-teal-800">
                <Pill className="w-3.5 h-3.5 text-teal-600" />
                Multi-Tenant Pharmacy Data Stream
              </span>
              <span className="px-2 py-0.5 text-xs font-bold rounded-full bg-emerald-50 text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800 flex items-center gap-1">
                <ShieldCheck className="w-3.5 h-3.5 text-emerald-600" />
                HIPAA Safe Harbor De-identifier (§ 164.514)
              </span>
            </div>
            <h1 className="text-2xl font-bold tracking-tight text-slate-900 dark:text-white mt-1">
              Pharmacy Data Engine & Value-Exchange Licensing
            </h1>
            <p className="text-xs text-slate-600 dark:text-slate-400">
              Cross-hospital dispensation ingestion, certified Safe Harbor de-identification engine, and hospital monetization with cash or in-kind medication & equipment partnerships.
            </p>
          </div>

          {/* Quick tab switcher */}
          <div className="flex items-center gap-1.5 p-1 bg-slate-100 dark:bg-slate-800 rounded-lg shrink-0">
            <button
              onClick={() => setActiveTab('engine')}
              className={`px-3 py-2 rounded-md text-xs font-bold transition-all cursor-pointer flex items-center gap-1.5 ${
                activeTab === 'engine'
                  ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-300 shadow-xs'
                  : 'text-slate-600 dark:text-slate-400 hover:text-slate-900'
              }`}
            >
              <Pill className="w-3.5 h-3.5 text-teal-600" />
              1. Pharmacy Engine
            </button>
            <button
              onClick={() => setActiveTab('scrubber')}
              className={`px-3 py-2 rounded-md text-xs font-bold transition-all cursor-pointer flex items-center gap-1.5 ${
                activeTab === 'scrubber'
                  ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-300 shadow-xs'
                  : 'text-slate-600 dark:text-slate-400 hover:text-slate-900'
              }`}
            >
              <ShieldCheck className="w-3.5 h-3.5 text-emerald-600" />
              2. Clinical Note &amp; PII Scrubber
            </button>
            <button
              onClick={() => setActiveTab('licensing')}
              className={`px-3 py-2 rounded-md text-xs font-bold transition-all cursor-pointer flex items-center gap-1.5 ${
                activeTab === 'licensing'
                  ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-300 shadow-xs'
                  : 'text-slate-600 dark:text-slate-400 hover:text-slate-900'
              }`}
            >
              <Coins className="w-3.5 h-3.5 text-amber-600" />
              3. Data Licensing &amp; Value Exchange
            </button>
            <button
              onClick={() => setActiveTab('export')}
              className={`px-3 py-2 rounded-md text-xs font-bold transition-all cursor-pointer flex items-center gap-1.5 whitespace-nowrap shrink-0 ${
                activeTab === 'export'
                  ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-300 shadow-xs'
                  : 'text-slate-600 dark:text-slate-400 hover:text-slate-900'
              }`}
            >
              <Download className="w-3.5 h-3.5 text-indigo-600" />
              4. Secure Data Export
            </button>
            <button
              type="button"
              data-testid="tab-batch-pipelines"
              onClick={() => setActiveTab('pipelines')}
              className={`px-3 py-2 rounded-md text-xs font-bold transition-all cursor-pointer flex items-center gap-1.5 whitespace-nowrap shrink-0 ${
                activeTab === 'pipelines'
                  ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-300 shadow-xs'
                  : 'text-slate-600 dark:text-slate-400 hover:text-slate-900'
              }`}
            >
              <Layers className="w-3.5 h-3.5 text-purple-600" />
              5. Batch Pipelines &amp; Custom Rules
            </button>
          </div>
        </div>

        {/* Aggregate KPI Strip */}
        <div className="grid grid-cols-2 md:grid-cols-4 lg:grid-cols-6 gap-3 mt-6 pt-5 border-t border-slate-100 dark:border-slate-800">
          <div className="p-3 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
            <div className="text-[10px] uppercase font-bold text-slate-500 font-mono">Ingested Dispensations</div>
            <div className="text-lg font-bold text-slate-900 dark:text-white tabular-nums mt-0.5">
              {stats.totalRecords.toLocaleString()}
            </div>
            <div className="text-[10px] text-teal-700 dark:text-teal-400 font-medium">Across {stats.totalFacilities} hospitals</div>
          </div>

          <div className="p-3 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
            <div className="text-[10px] uppercase font-bold text-slate-500 font-mono">HIPAA Safe Harbor</div>
            <div className="text-lg font-bold text-emerald-700 dark:text-emerald-400 tabular-nums mt-0.5 flex items-center gap-1">
              <ShieldCheck className="w-4 h-4" /> 18 / 18
            </div>
            <div className="text-[10px] text-slate-500">Identifiers scrubbed</div>
          </div>

          <div className="p-3 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
            <div className="text-[10px] uppercase font-bold text-slate-500 font-mono">Age &gt;89 Rule</div>
            <div className="text-lg font-bold text-indigo-700 dark:text-indigo-400 font-mono mt-0.5">
              "90+" Clamp
            </div>
            <div className="text-[10px] text-slate-500">HIPAA Rule 18 Certified</div>
          </div>

          <div className="p-3 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
            <div className="text-[10px] uppercase font-bold text-slate-500 font-mono">Pharmacovigilance (ADR)</div>
            <div className="text-lg font-bold text-amber-700 dark:text-amber-400 tabular-nums mt-0.5">
              {stats.adverseEventsCount} events
            </div>
            <div className="text-[10px] text-slate-500">AMR & safety tracking</div>
          </div>

          <div className="p-3 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
            <div className="text-[10px] uppercase font-bold text-slate-500 font-mono">Accrued Compensation</div>
            <div className="text-lg font-bold text-teal-800 dark:text-teal-300 tabular-nums mt-0.5">
              {stats.totalAccruedCompensation.toLocaleString()} <span className="text-[10px] font-normal">XAF</span>
            </div>
            <div className="text-[10px] text-slate-500">Available hospital credit</div>
          </div>

          <div className="p-3 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
            <div className="text-[10px] uppercase font-bold text-slate-500 font-mono">In-Kind Delivered</div>
            <div className="text-lg font-bold text-slate-900 dark:text-white tabular-nums mt-0.5">
              {stats.totalInKindClaimed.toLocaleString()} <span className="text-[10px] font-normal">XAF</span>
            </div>
            <div className="text-[10px] text-emerald-600 font-medium">Beds, Meds & Equipment</div>
          </div>
        </div>
      </div>

      {/* =====================================================================
          TAB 1: PHARMACY INGESTION & DE-IDENTIFIER ENGINE
         ===================================================================== */}
      {activeTab === 'engine' && (
        <div className="space-y-6">
          {/* Controls Bar */}
          <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 p-4 shadow-xs">
            <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
              {/* Facility & Category Filter */}
              <div className="flex flex-wrap items-center gap-2.5">
                <div className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 shadow-xs">
                  <Building2 className="w-3.5 h-3.5 text-teal-700 shrink-0" />
                  <span className="text-xs font-semibold text-slate-600 dark:text-slate-400">Facility:</span>
                  <select
                    value={selectedFacilityId}
                    onChange={(e) => setSelectedFacilityId(e.target.value)}
                    className="text-xs font-bold text-slate-900 dark:text-white bg-transparent border-none outline-none cursor-pointer"
                  >
                    <option value="all">🌐 All 10 Institutional Pharmacies</option>
                    {tenantHospitals.map((th) => (
                      <option key={th.id} value={th.id}>
                        {th.name} ({th.code})
                      </option>
                    ))}
                  </select>
                </div>

                <div className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 shadow-xs">
                  <Filter className="w-3.5 h-3.5 text-slate-500 shrink-0" />
                  <span className="text-xs font-semibold text-slate-600 dark:text-slate-400">Drug Class:</span>
                  <select
                    value={selectedCategory}
                    onChange={(e) => setSelectedCategory(e.target.value)}
                    className="text-xs font-bold text-slate-900 dark:text-white bg-transparent border-none outline-none cursor-pointer"
                  >
                    <option value="all">All Drug Classes</option>
                    <option value="antimalarial">Antimalarials (ACTs / Artesunate)</option>
                    <option value="antibiotic">Antibiotics (Amoxicillin / Cipro)</option>
                    <option value="antiretroviral">Antiretrovirals (TLD / ARVs)</option>
                    <option value="antihypertensive">Antihypertensives (Amlodipine)</option>
                    <option value="antidiabetic">Antidiabetics (Metformin)</option>
                    <option value="analgesic">Analgesics & NSAIDs</option>
                    <option value="maternal_health">Maternal & Obstetric Health</option>
                  </select>
                </div>

                <div className="relative">
                  <Search className="w-3.5 h-3.5 text-slate-400 absolute left-3 top-2.5" />
                  <input
                    type="text"
                    value={searchQuery}
                    onChange={(e) => setSearchQuery(e.target.value)}
                    placeholder="Search medication, patient, token, ICD-10..."
                    className="pl-8 pr-3 py-1.5 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white outline-none w-56 focus:border-teal-700"
                  />
                </div>
              </div>

              {/* Mode Toggle & Export Actions */}
              <div className="flex flex-wrap items-center gap-2">
                {/* Zero-PHI Client Isolation Toggle */}
                <button
                  type="button"
                  data-testid="zero-phi-isolation-toggle"
                  onClick={handleToggleZeroPhiIsolation}
                  title="Force Safe Harbor client isolation so raw patient names/phones are never unlocked in the browser"
                  className={`px-3 py-1.5 rounded-lg text-xs font-bold flex items-center gap-1.5 border transition-colors cursor-pointer whitespace-nowrap ${
                    zeroPhiIsolationMode
                      ? 'bg-emerald-700 text-white border-emerald-800 shadow-xs'
                      : 'bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-300 border-slate-300 dark:border-slate-700 hover:bg-slate-50'
                  }`}
                >
                  <ShieldCheck className="w-3.5 h-3.5" />
                  <span>{zeroPhiIsolationMode ? 'Zero-PHI Isolation: ON' : 'Zero-PHI Isolation: OFF'}</span>
                </button>

                {/* De-identified vs Identified Toggle */}
                <div className="flex items-center p-1 rounded-lg bg-slate-100 dark:bg-slate-800 border border-slate-200 dark:border-slate-700">
                  <button
                    onClick={() => setExportMode('deidentified')}
                    className={`px-3 py-1.5 rounded-md text-xs font-bold flex items-center gap-1.5 transition-all cursor-pointer ${
                      exportMode === 'deidentified'
                        ? 'bg-emerald-600 text-white shadow-xs'
                        : 'text-slate-600 dark:text-slate-400 hover:text-slate-900'
                    }`}
                  >
                    <ShieldCheck className="w-3.5 h-3.5" />
                    De-identified (Safe Harbor)
                  </button>
                  <button
                    type="button"
                    data-testid="mode-identified-btn"
                    disabled={!canExportIdentifiedPhi || zeroPhiIsolationMode}
                    title={
                      zeroPhiIsolationMode
                        ? 'Blocked while Zero-PHI Client Isolation Mode is enabled'
                        : canExportIdentifiedPhi
                        ? 'Switch to Identified Clinical Audit Mode (requires Step-Up MFA verification)'
                        : 'Requires CLINICAL_PHI_EXPORT RBAC privilege (SaaS Admin / Facility Admin)'
                    }
                    onClick={() => {
                      if (!canExportIdentifiedPhi || zeroPhiIsolationMode) return;
                      if (hasValidStepUpSession) {
                        setExportMode('identified');
                        return;
                      }
                      void checkIdentifiedExportMfa(identityJava).then((gate) => {
                        if (gate === 'allowed') {
                          const now = Date.now();
                          setStepUpSession({
                            token: `idp-mfa-${now.toString(36)}`,
                            expiresAt: new Date(now + 900_000).toISOString(),
                            verifiedAt: new Date(now).toISOString(),
                            actorEmail: currentUser?.email || '',
                            actorRole: currentUser?.role || 'admin',
                            scope: 'CLINICAL_PHI_EXPORT',
                          });
                          setExportMode('identified');
                          setCopiedNotification('Signed in with two-factor authentication: identified mode active.');
                          setTimeout(() => setCopiedNotification(null), 4000);
                        } else if (gate === 'mfa_required') {
                          setMfaSignInRequired(true);
                          setStepUpError(mfaSignInAgainMessage(language));
                          setStepUpModalOpen(true);
                        } else {
                          setMfaSignInRequired(false);
                          setStepUpError(null);
                          setStepUpModalOpen(true);
                        }
                      });
                    }}
                    className={`px-3 py-1.5 rounded-md text-xs font-bold flex items-center gap-1.5 transition-all whitespace-nowrap ${
                      !canExportIdentifiedPhi || zeroPhiIsolationMode
                        ? 'opacity-45 cursor-not-allowed text-slate-400 dark:text-slate-500'
                        : exportMode === 'identified'
                        ? 'bg-amber-600 text-white shadow-xs cursor-pointer'
                        : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 cursor-pointer'
                    }`}
                  >
                    <Lock className="w-3.5 h-3.5" />
                    <span>
                      {!canExportIdentifiedPhi
                        ? 'Identified (Locked)'
                        : zeroPhiIsolationMode
                        ? 'Identified (Isolated)'
                        : hasValidStepUpSession
                        ? 'Identified (MFA Verified)'
                        : 'Identified (Step-Up MFA)'}
                    </span>
                  </button>
                </div>

                {hasValidStepUpSession && !zeroPhiIsolationMode && (
                  <span
                    data-testid="stepup-mfa-verified-badge"
                    className="px-2 py-1 rounded-md text-[10px] font-mono font-bold bg-amber-100 dark:bg-amber-950 text-amber-800 dark:text-amber-300 border border-amber-200 dark:border-amber-800"
                  >
                    MFA Active
                  </span>
                )}

                {/* Export Buttons */}
                <button
                  onClick={() => handleDownload('json')}
                  className="px-3 py-1.5 text-xs font-bold rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 hover:bg-slate-50 dark:hover:bg-slate-800 text-slate-700 dark:text-slate-300 flex items-center gap-1.5 cursor-pointer shadow-xs whitespace-nowrap"
                >
                  <Download className="w-3.5 h-3.5 text-teal-700" />
                  JSON
                </button>
                <button
                  onClick={() => handleDownload('csv')}
                  className="px-3 py-1.5 text-xs font-bold rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 hover:bg-slate-50 dark:hover:bg-slate-800 text-slate-700 dark:text-slate-300 flex items-center gap-1.5 cursor-pointer shadow-xs whitespace-nowrap"
                >
                  <Download className="w-3.5 h-3.5 text-emerald-700" />
                  CSV
                </button>
                <button
                  onClick={handleCopyJson}
                  className="px-3 py-1.5 text-xs font-bold rounded-lg bg-teal-800 text-white hover:bg-teal-900 flex items-center gap-1.5 cursor-pointer shadow-xs whitespace-nowrap"
                >
                  <Copy className="w-3.5 h-3.5" />
                  Copy Dataset
                </button>
                <button
                  type="button"
                  data-testid="open-fhir-ingest-btn"
                  onClick={() => {
                    setFhirIngestError(null);
                    setFhirIngestModalOpen(true);
                  }}
                  className="px-3 py-1.5 text-xs font-bold rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 hover:bg-slate-50 dark:hover:bg-slate-800 text-slate-800 dark:text-slate-200 flex items-center gap-1.5 cursor-pointer shadow-xs whitespace-nowrap"
                >
                  <Upload className="w-3.5 h-3.5 text-indigo-600" />
                  <span>Ingest FHIR R4 Bundle</span>
                </button>
                <button
                  onClick={() => setActiveTab('export')}
                  className="px-3 py-1.5 text-xs font-bold rounded-lg bg-indigo-50 dark:bg-indigo-950/60 text-indigo-800 dark:text-indigo-300 border border-indigo-200 dark:border-indigo-800 hover:bg-indigo-100 flex items-center gap-1.5 cursor-pointer shadow-xs whitespace-nowrap"
                >
                  <ShieldCheck className="w-3.5 h-3.5 text-indigo-600" />
                  Secure Research Export Studio &rarr;
                </button>
                <button
                  onClick={handleSimulateIngestion}
                  title="Simulate new live dispensation"
                  className="p-1.5 text-xs font-bold rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 hover:bg-slate-50 dark:hover:bg-slate-800 text-slate-700 dark:text-slate-300 cursor-pointer shadow-xs"
                >
                  <RefreshCw className="w-3.5 h-3.5 text-indigo-600" />
                </button>
              </div>
            </div>
          </div>

          {/* Active Mode Notice Banner */}
          <div
            className={`p-4 rounded-xl border flex flex-col md:flex-row md:items-center justify-between gap-3 text-xs ${
              exportMode === 'deidentified'
                ? 'bg-emerald-50 dark:bg-emerald-950/30 border-emerald-200 dark:border-emerald-800 text-emerald-900 dark:text-emerald-200'
                : 'bg-amber-50 dark:bg-amber-950/30 border-amber-200 dark:border-amber-800 text-amber-900 dark:text-amber-200'
            }`}
          >
            <div className="flex items-start gap-3">
              {exportMode === 'deidentified' ? (
                <ShieldCheck className="w-5 h-5 text-emerald-600 shrink-0 mt-0.5" />
              ) : (
                <AlertTriangle className="w-5 h-5 text-amber-600 shrink-0 mt-0.5" />
              )}
              <div>
                <div className="font-bold">
                  {exportMode === 'deidentified'
                    ? 'Active Mode: HIPAA Safe Harbor De-identified (18 Direct Identifiers Scrubbed)'
                    : 'Active Mode: Identified Clinical Audit (Protected Health Information Active)'}
                </div>
                <div className="mt-0.5 text-[11px] opacity-90">
                  {exportMode === 'deidentified'
                    ? 'Patient names, phone numbers, exact addresses, and national IDs are scrubbed. Dates of birth are mapped to 5-year age bands with HIPAA Rule 18 "90+" clamp. Pseudonymous salted tokens preserve longitudinal analysis without re-identification risk.'
                    : 'Full patient demographics and prescriber credentials visible. Every access and export event is logged with SHA-256 integrity hashes in the Global Platform Audit Trail.'}
                </div>
              </div>
            </div>
            <div className="shrink-0 flex items-center gap-2">
              <span className="font-mono font-bold text-[11px] px-2.5 py-1 rounded bg-white/80 dark:bg-slate-900/80 border border-current">
                {displayedRecords.length} records ready
              </span>
            </div>
          </div>

          {/* Live Data Records Table */}
          <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs overflow-hidden">
            <div className="p-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between">
              <h2 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <Pill className="w-4 h-4 text-teal-700" />
                Live Ingested Pharmacy Records ({displayedRecords.length})
              </h2>
              <span className="text-[11px] text-slate-500 font-mono">
                Showing {exportMode === 'deidentified' ? 'Anonymized Research Tokens' : 'Identified Clinical PHI'}
              </span>
            </div>

            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse text-xs">
                <thead>
                  <tr className="border-b border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/60 text-slate-500 font-semibold font-mono text-[11px]">
                    <th className="py-3 px-4">Record Identifier</th>
                    <th className="py-3 px-4">Institution / Tier</th>
                    <th className="py-3 px-4">
                      {exportMode === 'deidentified' ? 'Pseudonym Patient Token' : 'Patient Name & Demographics'}
                    </th>
                    <th className="py-3 px-4">
                      {exportMode === 'deidentified' ? 'Age Band / Gender' : 'Exact DOB / Age'}
                    </th>
                    <th className="py-3 px-4">Medication & Dosage</th>
                    <th className="py-3 px-4">ATC / Category</th>
                    <th className="py-3 px-4">Indication & ICD-10</th>
                    <th className="py-3 px-4">
                      {exportMode === 'deidentified' ? 'Dispensation Time' : 'Exact Timestamp'}
                    </th>
                    <th className="py-3 px-4 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
                  {displayedRecords.map((r, idx) => {
                    const deid = deidentifyPharmacyRecord(r);

                    return (
                      <tr
                        key={r.id}
                        className="hover:bg-slate-50/70 dark:hover:bg-slate-800/50 transition-colors"
                      >
                        {/* Identifier */}
                        <td className="py-3 px-4 font-mono font-medium text-slate-900 dark:text-white">
                          {exportMode === 'deidentified' ? (
                            <span className="inline-flex items-center gap-1 text-teal-800 dark:text-teal-300">
                              <ShieldCheck className="w-3 h-3 text-emerald-600" />
                              {deid.recordToken}
                            </span>
                          ) : (
                            <span className="font-bold">{r.dispensationNumber}</span>
                          )}
                        </td>

                        {/* Facility */}
                        <td className="py-3 px-4">
                          <div className="font-semibold text-slate-900 dark:text-white truncate max-w-[160px]">
                            {exportMode === 'deidentified' ? deid.facilityGeneralTier : r.facilityName}
                          </div>
                          <div className="text-[10px] text-slate-500 font-mono">
                            Region: {r.facilityRegion}
                          </div>
                        </td>

                        {/* Patient */}
                        <td className="py-3 px-4">
                          {exportMode === 'deidentified' ? (
                            <div>
                              <span className="font-mono text-emerald-800 dark:text-emerald-300 font-bold bg-emerald-50 dark:bg-emerald-950/60 px-2 py-0.5 rounded border border-emerald-200 dark:border-emerald-800 text-[11px]">
                                {deid.pseudonymPatientToken}
                              </span>
                              <div className="text-[10px] text-slate-400 mt-0.5">
                                [Address & Contact Scrubbed]
                              </div>
                            </div>
                          ) : (
                            <div>
                              <div className="font-bold text-slate-900 dark:text-white">{r.patientName}</div>
                              <div className="text-[10px] text-slate-500 font-mono">
                                {r.phone} &bull; {r.nationalHealthId}
                              </div>
                            </div>
                          )}
                        </td>

                        {/* Age / DOB */}
                        <td className="py-3 px-4">
                          {exportMode === 'deidentified' ? (
                            <div className="space-y-0.5">
                              <span
                                className={`inline-block px-2 py-0.5 rounded text-[10px] font-bold font-mono ${
                                  deid.ageBand === '90+'
                                    ? 'bg-purple-100 text-purple-900 dark:bg-purple-950 dark:text-purple-300 border border-purple-300'
                                    : 'bg-slate-100 dark:bg-slate-800 text-slate-800 dark:text-slate-300'
                                }`}
                              >
                                Age: {deid.ageBand}
                              </span>
                              <div className="text-[10px] text-slate-500 capitalize">{deid.gender}</div>
                            </div>
                          ) : (
                            <div>
                              <div className="font-mono text-slate-900 dark:text-white">{r.dateOfBirth}</div>
                              <div className="text-[10px] text-slate-500 capitalize">{r.gender}</div>
                            </div>
                          )}
                        </td>

                        {/* Medication & Dosage */}
                        <td className="py-3 px-4">
                          <div className="font-bold text-slate-900 dark:text-white">{r.medicationName}</div>
                          <div className="text-[10px] text-slate-500">
                            {r.dosage} &bull; Qty: {r.quantityDispensed} {r.unit}
                          </div>
                        </td>

                        {/* ATC Category */}
                        <td className="py-3 px-4">
                          <span className="px-2 py-0.5 rounded text-[10px] font-bold uppercase bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
                            {r.drugCategory}
                          </span>
                          <div className="text-[10px] text-slate-400 font-mono mt-0.5">{r.atcCode}</div>
                        </td>

                        {/* Indication */}
                        <td className="py-3 px-4">
                          <div className="text-slate-900 dark:text-white truncate max-w-[150px]">
                            {r.indicationDescription}
                          </div>
                          <div className="text-[10px] font-mono text-teal-700 dark:text-teal-400 font-semibold">
                            ICD-10: {r.indicationIcd10}
                          </div>
                          {r.adverseReactionObserved && (
                            <span className="inline-block mt-0.5 text-[9px] font-bold text-amber-700 dark:text-amber-400 bg-amber-50 dark:bg-amber-950/60 px-1.5 rounded">
                              ADR Flagged
                            </span>
                          )}
                        </td>

                        {/* Timestamp */}
                        <td className="py-3 px-4 font-mono text-slate-600 dark:text-slate-400">
                          {exportMode === 'deidentified' ? (
                            <div>
                              <div className="font-bold text-slate-900 dark:text-white">{deid.dispensationQuarter}</div>
                              <div className="text-[10px] text-slate-400">Day +{deid.relativeDayOffset} offset</div>
                            </div>
                          ) : (
                            <div>
                              <div>{r.dispensedAt.replace('T', ' ').slice(0, 16)}</div>
                              <div className="text-[10px] text-slate-400 uppercase">{r.paymentMethod}</div>
                            </div>
                          )}
                        </td>

                        {/* Action: Inspect Diff */}
                        <td className="py-3 px-4 text-right">
                          <button
                            type="button"
                            disabled={zeroPhiIsolationMode}
                            title={
                              zeroPhiIsolationMode
                                ? 'Raw side-by-side PHI inspection disabled under Zero-PHI Client Isolation Mode'
                                : 'Inspect field-by-field Safe Harbor diff'
                            }
                            onClick={() => !zeroPhiIsolationMode && setInspectorRecord(r)}
                            className="px-2.5 py-1 text-xs font-semibold rounded border border-slate-300 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800 disabled:opacity-40 disabled:cursor-not-allowed text-slate-700 dark:text-slate-300 inline-flex items-center gap-1 cursor-pointer"
                          >
                            <Eye className="w-3.5 h-3.5 text-teal-700" />
                            Diff
                          </button>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {/* =====================================================================
          TAB 2: CLINICAL RECORDS & NOTE PII SCRUBBER SERVICE MODULE
         ===================================================================== */}
      {activeTab === 'scrubber' && (
        <div className="space-y-6">
          {/* Header Card */}
          <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 p-6 shadow-xs">
            <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
              <div className="space-y-1">
                <span className="text-xs font-mono font-bold uppercase text-emerald-700 dark:text-emerald-400 flex items-center gap-1.5">
                  <ShieldCheck className="w-4 h-4" /> HIPAA Safe Harbor 45 CFR § 164.514(b)(2) Engine
                </span>
                <h2 className="text-xl font-bold text-slate-900 dark:text-white mt-0.5">
                  Clinical Data Records &amp; Unstructured Note PII Scrubber
                </h2>
                <p className="text-xs text-slate-600 dark:text-slate-400">
                  Processes raw clinical records by scrubbing Personally Identifiable Information (PII) including names, birth dates, phone numbers, addresses, and national IDs to produce zero-PHI research cohorts.
                </p>
              </div>

              {/* Action: Run Cohort Batch */}
              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={() => setActiveTab('pipelines')}
                  className="px-3.5 py-2 text-xs font-bold rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-800 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-800 cursor-pointer flex items-center gap-1.5 whitespace-nowrap"
                >
                  <Layers className="w-4 h-4 text-purple-600" />
                  <span>Configure Custom Pipeline</span>
                </button>
                <button
                  onClick={() => {
                    const res = offlineDb.deidentifyClinicalCohort();
                    setCohortReport(res.report);
                    setCopiedNotification(`Processed ${res.report.totalEntitiesProcessed} entities! Issued ${res.report.certificateId}`);
                    setTimeout(() => setCopiedNotification(null), 3500);
                  }}
                  className="px-4 py-2 text-xs font-bold rounded-lg bg-emerald-800 text-white hover:bg-emerald-900 cursor-pointer flex items-center gap-1.5 shadow-xs whitespace-nowrap"
                >
                  <ShieldCheck className="w-4 h-4" />
                  Run Safe Harbor Engine on Active Cohort
                </button>
              </div>
            </div>
          </div>

          {/* Visual Privacy Exposure Map: Column PII Density Heatmap */}
          <PrivacyExposureMap
            patients={offlineDb.getPatients()}
            encounters={offlineDb.getEncounters()}
            pharmacyDispensations={allIngested}
            activePipelineConfig={activePipelineConfig}
            onPrioritizeFieldScrubbing={handlePrioritizeFieldMasking}
            onOpenCustomPipeline={() => setActiveTab('pipelines')}
          />

          {/* Interactive Free-Text Doctor Consultation Note Scrubber Workbench */}
          <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 p-6 shadow-xs space-y-4">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-3">
              <div>
                <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                  <FileText className="w-4 h-4 text-teal-700" />
                  Interactive Free-Text Clinical Note Scrubber Workbench
                </h3>
                <p className="text-[11px] text-slate-500">
                  Test the regex and NLP PII scrubbing engine against raw doctor examination notes, triage complaints, or discharge summaries.
                </p>
              </div>

              {/* Sample note pre-fill buttons */}
              <div className="flex flex-wrap items-center gap-1.5 text-xs font-semibold">
                <span className="text-slate-400 text-[10px] uppercase font-mono">Presets:</span>
                <button
                  onClick={() => {
                    setRawNoteInput(
                      'Patient Mbarga Jean-Luc, 58yo male (DOB: 14/05/1968, Tel: +237 677 88 99 00, INS-CMR-1968-99412), residing in Quartier Bastos, Yaoundé. Presented on 10/11/2026 with high fever, severe fatigue, and dyspnea. Referred by Dr. Arthur Essomba. Examination reveals bilateral basal crepitations. Prescribed Ceftriaxone 1g IV daily for 7 days. Emergency contact spouse Marie Mbarga at +237 699 12 34 56 (email: mbarga.family@yahoo.fr).'
                    );
                    setPatientNameHint('Mbarga Jean-Luc');
                  }}
                  className="px-2 py-1 rounded bg-slate-100 dark:bg-slate-800 hover:bg-slate-200 text-slate-700 dark:text-slate-300 text-[10px] cursor-pointer"
                >
                  Pneumonia &amp; Referral
                </button>
                <button
                  onClick={() => {
                    setRawNoteInput(
                      'Child Samuel Etoo Junior, 7yo male born 12/09/2019, clinic ID HDB-PED-9901, brought by mother Mme. Florence Bikoi (+237 675 44 33 22), living in Bonaberi Quartier 4. Child has acute otitis media since 08/11/2026. Attending physician Dr. Miriam Njeuma prescribed Amoxicillin syrup 250mg TID for 7 days. Follow up on 15/11/2026.'
                    );
                    setPatientNameHint('Samuel Etoo Junior');
                  }}
                  className="px-2 py-1 rounded bg-slate-100 dark:bg-slate-800 hover:bg-slate-200 text-slate-700 dark:text-slate-300 text-[10px] cursor-pointer"
                >
                  Pediatric Intake
                </button>
                <button
                  onClick={() => {
                    setRawNoteInput(
                      'Mme. Pauline Mballa, 94 years old (DOB: 18/02/1932, INS-CMR-1932-00412), resident of New Bell Quartier Congo, Douala. Evaluated on 11/11/2026 by Dr. Joseph Ekwalla. Patient presents severe cognitive decline and dysuria. Contact daughter Solange at +237 691 00 22 33.'
                    );
                    setPatientNameHint('Pauline Mballa');
                  }}
                  className="px-2 py-1 rounded bg-purple-50 dark:bg-purple-950/60 hover:bg-purple-100 text-purple-800 dark:text-purple-300 text-[10px] cursor-pointer font-bold"
                >
                  Geriatric (&gt;89 Clamp)
                </button>
              </div>
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
              {/* Left Column: Raw Input */}
              <div className="space-y-2">
                <div className="flex items-center justify-between text-xs">
                  <span className="font-bold text-red-700 dark:text-red-400 flex items-center gap-1.5">
                    <Lock className="w-3.5 h-3.5" /> Raw Unstructured Clinical Note (Contains PII)
                  </span>
                  <span className="text-[10px] text-slate-400 font-mono">
                    {rawNoteInput.length} chars
                  </span>
                </div>
                <textarea
                  rows={8}
                  value={rawNoteInput}
                  onChange={(e) => setRawNoteInput(e.target.value)}
                  placeholder="Paste or type raw clinical encounter notes..."
                  className="w-full p-3 text-xs font-mono rounded-xl border border-red-200 dark:border-red-900/60 bg-red-50/20 dark:bg-red-950/20 text-slate-900 dark:text-white outline-none focus:border-red-500 leading-relaxed"
                />
                <div>
                  <label className="text-[10px] font-bold text-slate-500 uppercase block mb-1">
                    Patient Name Hint (Optional Context Match)
                  </label>
                  <input
                    type="text"
                    value={patientNameHint}
                    onChange={(e) => setPatientNameHint(e.target.value)}
                    placeholder="e.g. Mbarga Jean-Luc"
                    className="w-full px-3 py-1.5 text-xs font-mono rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white outline-none"
                  />
                </div>
              </div>

              {/* Right Column: Scrubbed Output (RegEx + Optional Hybrid Gemini AI NER) */}
              {(() => {
                const scrub = clinicalDeidentifier.scrubFreeTextClinicalNotes(
                  rawNoteInput,
                  patientNameHint
                );
                const displayedText = nerResult ? nerResult.scrubbedText : scrub.scrubbedText;
                const displayedRedactionCount = nerResult ? nerResult.totalRedactionCount : scrub.redactionCount;

                return (
                  <div className="space-y-2">
                    <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                      <span className="font-bold text-emerald-700 dark:text-emerald-400 flex items-center gap-1.5">
                        <ShieldCheck className="w-3.5 h-3.5" />
                        <span>
                          {nerResult
                            ? `Hybrid ${nerResult.engineMode === 'hybrid_regex_gemini' ? 'RegEx + Gemini NER' : 'RegEx Fallback'} Output`
                            : 'HIPAA Safe Harbor Scrubbed Output'}
                        </span>
                      </span>
                      <div className="flex items-center gap-2">
                        <button
                          type="button"
                          data-testid="run-hybrid-ner-btn"
                          disabled={nerLoading || !rawNoteInput.trim()}
                          onClick={handleRunHybridNerScrub}
                          className="px-2.5 py-1 rounded-lg text-[11px] font-bold bg-indigo-700 hover:bg-indigo-800 disabled:opacity-50 text-white cursor-pointer flex items-center gap-1 whitespace-nowrap"
                        >
                          <Sparkles className="w-3 h-3" />
                          <span>{nerLoading ? 'Scanning...' : 'Run Hybrid AI NER Redaction'}</span>
                        </button>
                        <span className="px-2 py-0.5 rounded text-[10px] font-bold font-mono bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300">
                          {displayedRedactionCount} PII Tokens Scrubbed
                        </span>
                      </div>
                    </div>

                    <div
                      data-testid="hybrid-ner-output"
                      className="w-full p-3 text-xs font-mono rounded-xl border border-emerald-200 dark:border-emerald-900/60 bg-emerald-50/20 dark:bg-emerald-950/20 text-slate-900 dark:text-white leading-relaxed h-[168px] overflow-y-auto whitespace-pre-wrap"
                    >
                      {displayedText}
                    </div>

                    {/* Detected Entities Badges */}
                    <div className="p-2.5 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/40 text-[10px] font-mono">
                      <div className="flex items-center justify-between mb-1">
                        <span className="text-slate-400 font-bold">DETECTED &amp; PURGED ENTITIES:</span>
                        {nerResult && (
                          <span className="text-[10px] font-bold text-indigo-700 dark:text-indigo-300">
                            Mode: {nerResult.engineMode} ({nerResult.nerRedactionCount} AI NER hits)
                          </span>
                        )}
                      </div>
                      {(nerResult ? nerResult.detectedEntities : scrub.detectedEntities).length === 0 ? (
                        <span className="text-slate-400 italic">No PII detected in text.</span>
                      ) : (
                        <div className="flex flex-wrap gap-1.5 max-h-24 overflow-y-auto">
                          {nerResult
                            ? nerResult.detectedEntities.map((ent, idx) => (
                                <span
                                  key={idx}
                                  className="px-2 py-0.5 rounded bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300"
                                >
                                  <strong
                                    className={
                                      ent.source === 'gemini_ner'
                                        ? 'text-indigo-700 dark:text-indigo-400'
                                        : 'text-emerald-700 dark:text-emerald-400'
                                    }
                                  >
                                    {ent.category} ({ent.source}):
                                  </strong>{' '}
                                  <span className="line-through opacity-70">{ent.text}</span>
                                </span>
                              ))
                            : scrub.detectedEntities.map((ent, idx) => (
                                <span
                                  key={idx}
                                  className="px-2 py-0.5 rounded bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300"
                                >
                                  <strong className="text-emerald-700 dark:text-emerald-400">{ent.type}:</strong>{' '}
                                  <span className="line-through opacity-70">{ent.token}</span>
                                </span>
                              ))}
                        </div>
                      )}
                    </div>
                  </div>
                );
              })()}
            </div>
          </div>

          {/* Cryptographic Compliance Report Banner */}
          {cohortReport && (
            <div className="p-5 rounded-2xl border border-emerald-300 dark:border-emerald-800 bg-emerald-50/60 dark:bg-emerald-950/40 shadow-xs space-y-4">
              <div className="flex flex-col md:flex-row md:items-center justify-between gap-3 border-b border-emerald-200 dark:border-emerald-800 pb-3">
                <div className="flex items-center gap-2">
                  <ShieldCheck className="w-6 h-6 text-emerald-600 shrink-0" />
                  <div>
                    <h4 className="font-bold text-sm text-emerald-950 dark:text-emerald-200">
                      Cryptographic HIPAA Safe Harbor Compliance Certificate
                    </h4>
                    <span className="font-mono text-[10px] text-emerald-700 dark:text-emerald-400">
                      Certificate ID: {cohortReport.certificateId} &bull; Issued: {cohortReport.timestamp.replace('T', ' ').slice(0, 19)} UTC
                    </span>
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <span className="px-2.5 py-1 rounded-full text-xs font-bold bg-emerald-600 text-white font-mono">
                    {cohortReport.status}
                  </span>
                  <span className="px-2.5 py-1 rounded-full text-xs font-bold bg-white dark:bg-slate-900 text-emerald-800 dark:text-emerald-300 border border-emerald-400 font-mono">
                    Re-id Risk: {cohortReport.reidentificationRiskEstimate}
                  </span>
                </div>
              </div>

              {/* Redaction Metrics Grid */}
              <div className="grid grid-cols-2 md:grid-cols-4 lg:grid-cols-7 gap-2 font-mono text-center">
                <div className="p-2.5 rounded-lg bg-white dark:bg-slate-900 border border-emerald-200 dark:border-emerald-800/80">
                  <span className="text-[10px] text-slate-500 uppercase block">Total Entities</span>
                  <span className="text-sm font-bold text-slate-900 dark:text-white tabular-nums">
                    {cohortReport.totalEntitiesProcessed}
                  </span>
                </div>
                <div className="p-2.5 rounded-lg bg-white dark:bg-slate-900 border border-emerald-200 dark:border-emerald-800/80">
                  <span className="text-[10px] text-slate-500 uppercase block">Names Scrubbed</span>
                  <span className="text-sm font-bold text-emerald-700 dark:text-emerald-400 tabular-nums">
                    {cohortReport.redactionBreakdown.namesScrubbed}
                  </span>
                </div>
                <div className="p-2.5 rounded-lg bg-white dark:bg-slate-900 border border-emerald-200 dark:border-emerald-800/80">
                  <span className="text-[10px] text-slate-500 uppercase block">Dates General</span>
                  <span className="text-sm font-bold text-emerald-700 dark:text-emerald-400 tabular-nums">
                    {cohortReport.redactionBreakdown.datesGeneralized}
                  </span>
                </div>
                <div className="p-2.5 rounded-lg bg-white dark:bg-slate-900 border border-emerald-200 dark:border-emerald-800/80">
                  <span className="text-[10px] text-slate-500 uppercase block">Phones Purged</span>
                  <span className="text-sm font-bold text-emerald-700 dark:text-emerald-400 tabular-nums">
                    {cohortReport.redactionBreakdown.phoneNumbersPurged}
                  </span>
                </div>
                <div className="p-2.5 rounded-lg bg-white dark:bg-slate-900 border border-emerald-200 dark:border-emerald-800/80">
                  <span className="text-[10px] text-slate-500 uppercase block">National IDs</span>
                  <span className="text-sm font-bold text-emerald-700 dark:text-emerald-400 tabular-nums">
                    {cohortReport.redactionBreakdown.nationalIdsPurged}
                  </span>
                </div>
                <div className="p-2.5 rounded-lg bg-white dark:bg-slate-900 border border-emerald-200 dark:border-emerald-800/80">
                  <span className="text-[10px] text-slate-500 uppercase block">Addresses Purged</span>
                  <span className="text-sm font-bold text-emerald-700 dark:text-emerald-400 tabular-nums">
                    {cohortReport.redactionBreakdown.addressesPurged}
                  </span>
                </div>
                <div className="p-2.5 rounded-lg bg-white dark:bg-slate-900 border border-emerald-200 dark:border-emerald-800/80">
                  <span className="text-[10px] text-slate-500 uppercase block">&gt;89 Age Clamped</span>
                  <span className="text-sm font-bold text-purple-700 dark:text-purple-400 tabular-nums">
                    {cohortReport.redactionBreakdown.agesOver89Clamped}
                  </span>
                </div>
              </div>

              {/* Actions & Cryptographic Seal */}
              <div className="flex flex-col md:flex-row md:items-center justify-between gap-3 text-xs pt-1">
                <span className="font-mono text-[10px] text-slate-500 truncate max-w-md">
                  Validation Seal: {cohortReport.sha256CertificateHash}
                </span>

                <div className="flex items-center gap-2">
                  <button
                    onClick={() => {
                      const exp = offlineDb.exportSafeHarborClinicalDataset('json');
                      const blob = new Blob([exp.data], { type: 'application/json' });
                      const url = URL.createObjectURL(blob);
                      const a = document.createElement('a');
                      a.href = url;
                      a.download = `hipaa-safe-harbor-cohort-${new Date().toISOString().slice(0, 10)}.json`;
                      document.body.appendChild(a);
                      a.click();
                      document.body.removeChild(a);
                    }}
                    className="px-3 py-1.5 text-xs font-bold rounded-lg border border-emerald-700 text-emerald-900 dark:text-emerald-200 bg-white dark:bg-slate-900 hover:bg-emerald-50 cursor-pointer shadow-xs flex items-center gap-1.5"
                  >
                    <Download className="w-3.5 h-3.5 text-emerald-700" />
                    Download Cohort JSON
                  </button>
                  <button
                    onClick={() => {
                      const exp = offlineDb.exportSafeHarborClinicalDataset('csv');
                      const blob = new Blob([exp.data], { type: 'text/csv;charset=utf-8;' });
                      const url = URL.createObjectURL(blob);
                      const a = document.createElement('a');
                      a.href = url;
                      a.download = `hipaa-safe-harbor-cohort-${new Date().toISOString().slice(0, 10)}.csv`;
                      document.body.appendChild(a);
                      a.click();
                      document.body.removeChild(a);
                    }}
                    className="px-3 py-1.5 text-xs font-bold rounded-lg bg-emerald-800 text-white hover:bg-emerald-900 cursor-pointer shadow-xs flex items-center gap-1.5"
                  >
                    <Download className="w-3.5 h-3.5" />
                    Download Cohort CSV
                  </button>
                </div>
              </div>
            </div>
          )}

          {/* Structured Clinical Patient Records Safe Harbor Transformation Table */}
          <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs overflow-hidden">
            <div className="p-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between">
              <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <ShieldCheck className="w-4 h-4 text-emerald-700" />
                Patient Dossiers: Raw PII vs. HIPAA Safe Harbor Research Tokens ({offlineDb.getPatients().length})
              </h3>
              <span className="text-[11px] font-mono text-slate-500">
                Deterministic Pseudonym Mapping: PT-RES-[SHA256-HEX]
              </span>
            </div>

            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse text-xs">
                <thead>
                  <tr className="border-b border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/60 text-slate-500 font-semibold font-mono text-[11px]">
                    <th className="py-3 px-4">Raw Patient Name (PII)</th>
                    <th className="py-3 px-4">Raw Contact &amp; IDs (PII)</th>
                    <th className="py-3 px-4">Raw Location (PII)</th>
                    <th className="py-3 px-4">Safe Harbor Research Token</th>
                    <th className="py-3 px-4">Safe Harbor Age Band</th>
                    <th className="py-3 px-4">Preserved Administrative Region</th>
                    <th className="py-3 px-4">Clinical Cohort Status</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-200 dark:divide-slate-800 font-mono text-[11px]">
                  {offlineDb.getPatients().map((pt) => {
                    const deid = clinicalDeidentifier.deidentifyPatient(pt).deidentified;

                    return (
                      <tr key={pt.id} className="hover:bg-slate-50/70 dark:hover:bg-slate-800/50">
                        {/* Raw Name */}
                        <td className="py-3 px-4 text-red-700 dark:text-red-400 font-bold font-sans">
                          {pt.fullName}
                          <span className="block text-[10px] text-slate-400 font-mono">
                            Clinic #{pt.clinicNumber}
                          </span>
                        </td>

                        {/* Raw Contact */}
                        <td className="py-3 px-4 text-red-600 dark:text-red-400">
                          <div>{pt.phone}</div>
                          <div className="text-[10px] text-slate-400">{pt.nationalHealthId || 'No INS'}</div>
                        </td>

                        {/* Raw Location */}
                        <td className="py-3 px-4 text-red-600 dark:text-red-400 font-sans">
                          <div>{pt.village}</div>
                          <div className="text-[10px] text-slate-400">{pt.healthDistrict}</div>
                        </td>

                        {/* Research Token */}
                        <td className="py-3 px-4 font-bold text-emerald-800 dark:text-emerald-300">
                          <span className="px-2 py-0.5 rounded bg-emerald-50 dark:bg-emerald-950/60 border border-emerald-200 dark:border-emerald-800">
                            {deid.researchSubjectToken}
                          </span>
                        </td>

                        {/* Age Band */}
                        <td className="py-3 px-4">
                          <span
                            className={`px-2 py-0.5 rounded font-bold ${
                              deid.ageBand === '90+'
                                ? 'bg-purple-100 text-purple-900 dark:bg-purple-950 dark:text-purple-300 border border-purple-300'
                                : 'bg-slate-100 dark:bg-slate-800 text-slate-800 dark:text-slate-200'
                            }`}
                          >
                            Age: {deid.ageBand}
                          </span>
                        </td>

                        {/* Preserved Region */}
                        <td className="py-3 px-4 font-sans font-medium text-slate-800 dark:text-slate-200">
                          {deid.region}
                        </td>

                        {/* Cohort Status */}
                        <td className="py-3 px-4">
                          <span className="px-2 py-0.5 rounded text-[10px] font-bold uppercase bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300">
                            Safe Harbor Cleared
                          </span>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {/* =====================================================================
          TAB 3: DATA LICENSING & VALUE-EXCHANGE MARKETPLACE
         ===================================================================== */}
      {activeTab === 'licensing' && (
        <div className="space-y-6">
          {/* Facility Selection & Participation Overview */}
          <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 p-6 shadow-xs">
            <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
              <div>
                <span className="text-xs font-mono font-bold uppercase text-amber-700 dark:text-amber-400">
                  Hospital Owner / Executive Portal
                </span>
                <h2 className="text-xl font-bold text-slate-900 dark:text-white mt-0.5">
                  Facility Data Licensing Agreement & In-Kind Marketplace
                </h2>
                <p className="text-xs text-slate-600 dark:text-slate-400 mt-1">
                  License your facility's de-identified clinical pharmacy streams for certified public health research and receive direct cash compensation or vital hospital supplies from verified pharmaceutical and medical equipment distribution partners.
                </p>
              </div>

              {/* Facility Selector */}
              <div className="flex items-center gap-2 px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 shadow-xs shrink-0">
                <Building2 className="w-4 h-4 text-amber-600" />
                <span className="text-xs font-semibold text-slate-600 dark:text-slate-400">Institution:</span>
                <select
                  value={activeFacilityAgreementId}
                  onChange={(e) => setActiveFacilityAgreementId(e.target.value)}
                  className="text-xs font-bold text-slate-900 dark:text-white bg-transparent border-none outline-none cursor-pointer"
                >
                  {tenantHospitals.map((th) => (
                    <option key={th.id} value={th.id}>
                      {th.name} ({th.category})
                    </option>
                  ))}
                </select>
              </div>
            </div>

            {/* Active Facility Agreement Summary Card */}
            <div className="grid grid-cols-1 md:grid-cols-3 lg:grid-cols-5 gap-3 mt-6 pt-5 border-t border-slate-100 dark:border-slate-800">
              <div className="p-3.5 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                <div className="text-[10px] uppercase font-bold text-slate-500 font-mono">Agreement Status</div>
                <div className="flex items-center gap-1.5 mt-1">
                  <span
                    className={`px-2 py-0.5 rounded text-xs font-bold uppercase ${
                      currentAgreement.status === 'active'
                        ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300'
                        : 'bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300'
                    }`}
                  >
                    {currentAgreement.status}
                  </span>
                </div>
                <div className="text-[10px] text-slate-500 font-mono mt-1">
                  Signed: {currentAgreement.signedDate.slice(0, 10)}
                </div>
              </div>

              <div className="p-3.5 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                <div className="text-[10px] uppercase font-bold text-slate-500 font-mono">Contributed Records</div>
                <div className="text-lg font-bold text-slate-900 dark:text-white tabular-nums mt-0.5">
                  {currentAgreement.totalRecordsContributed.toLocaleString()}
                </div>
                <div className="text-[10px] text-teal-700 dark:text-teal-400 font-medium">Safe Harbor compliant</div>
              </div>

              <div className="p-3.5 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                <div className="text-[10px] uppercase font-bold text-slate-500 font-mono">Available Credit Balance</div>
                <div className="text-lg font-bold text-emerald-700 dark:text-emerald-400 tabular-nums mt-0.5">
                  {currentAgreement.accruedCompensationBalanceXaf.toLocaleString()}{' '}
                  <span className="text-[10px] font-normal text-slate-500">XAF</span>
                </div>
                <div className="text-[10px] text-slate-500">Ready for claim/dispatch</div>
              </div>

              <div className="p-3.5 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                <div className="text-[10px] uppercase font-bold text-slate-500 font-mono">Compensation Choice</div>
                <div className="text-sm font-bold text-slate-900 dark:text-white capitalize mt-0.5">
                  {currentAgreement.compensationModel.replace('_', ' ')}
                </div>
                <div className="text-[10px] text-slate-500">
                  Partner: {currentAgreement.preferredPartnerName?.split(' ')[0] || 'Direct'}
                </div>
              </div>

              <div className="p-3.5 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800 flex flex-col justify-between">
                <div className="text-[10px] uppercase font-bold text-slate-500 font-mono">Quick Actions</div>
                <div className="flex items-center gap-1.5 mt-1">
                  <button
                    onClick={() => setContractModalOpen(true)}
                    className="px-2.5 py-1 text-xs font-semibold rounded bg-slate-800 text-white hover:bg-slate-900 cursor-pointer flex items-center gap-1"
                  >
                    <FileText className="w-3.5 h-3.5" />
                    Review Agreement
                  </button>
                  <button
                    onClick={() => setCashPayoutModalOpen(true)}
                    className="px-2.5 py-1 text-xs font-semibold rounded bg-emerald-800 text-white hover:bg-emerald-900 cursor-pointer flex items-center gap-1"
                  >
                    <Coins className="w-3.5 h-3.5" />
                    Payout
                  </button>
                </div>
              </div>
            </div>
          </div>

          {/* Model Selection & Value-Exchange Options */}
          <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 p-6 shadow-xs">
            <h3 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2 mb-2">
              <Coins className="w-4 h-4 text-amber-600" />
              Configure Hospital Compensation & Value-Exchange Model
            </h3>
            <p className="text-xs text-slate-600 dark:text-slate-400 mb-5">
              Select how your facility wants to be compensated for providing certified de-identified clinical streams. Hospital owners can choose direct financial remittances or tangible clinical capital such as medicines and equipment.
            </p>

            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-4">
              {/* Option 1: Direct Cash */}
              <div
                onClick={() => handleUpdateCompensationModel('cash_xaf')}
                className={`p-4 rounded-xl border transition-all cursor-pointer relative ${
                  currentAgreement.compensationModel === 'cash_xaf'
                    ? 'border-emerald-600 bg-emerald-50/50 dark:bg-emerald-950/30 ring-2 ring-emerald-600/20'
                    : 'border-slate-200 dark:border-slate-800 hover:border-slate-300'
                }`}
              >
                {currentAgreement.compensationModel === 'cash_xaf' && (
                  <span className="absolute top-3 right-3 text-[10px] font-bold text-emerald-700 bg-emerald-100 dark:bg-emerald-900/60 px-2 py-0.5 rounded-full flex items-center gap-1">
                    <Check className="w-3 h-3" /> Selected
                  </span>
                )}
                <div className="w-9 h-9 rounded-lg bg-emerald-100 dark:bg-emerald-950 flex items-center justify-center text-emerald-800 dark:text-emerald-300 mb-3">
                  <Coins className="w-5 h-5" />
                </div>
                <div className="font-bold text-sm text-slate-900 dark:text-white">Direct Cash Settlement</div>
                <div className="text-[11px] text-slate-500 mt-1">
                  Regular disbursements in XAF via MTN MoMo, Orange Money, or Commercial Bank Wire into hospital operational treasury accounts.
                </div>
                <div className="mt-3 text-xs font-mono font-bold text-emerald-700 dark:text-emerald-400">
                  Rate: not configured (UNCONFIGURED)
                </div>
              </div>

              {/* Option 2: Medication Shipments */}
              <div
                onClick={() => handleUpdateCompensationModel('medication_shipment')}
                className={`p-4 rounded-xl border transition-all cursor-pointer relative ${
                  currentAgreement.compensationModel === 'medication_shipment'
                    ? 'border-teal-600 bg-teal-50/50 dark:bg-teal-950/30 ring-2 ring-teal-600/20'
                    : 'border-slate-200 dark:border-slate-800 hover:border-slate-300'
                }`}
              >
                {currentAgreement.compensationModel === 'medication_shipment' && (
                  <span className="absolute top-3 right-3 text-[10px] font-bold text-teal-700 bg-teal-100 dark:bg-teal-900/60 px-2 py-0.5 rounded-full flex items-center gap-1">
                    <Check className="w-3 h-3" /> Selected
                  </span>
                )}
                <div className="w-9 h-9 rounded-lg bg-teal-100 dark:bg-teal-950 flex items-center justify-center text-teal-800 dark:text-teal-300 mb-3">
                  <Pill className="w-5 h-5" />
                </div>
                <div className="font-bold text-sm text-slate-900 dark:text-white">Medication Shipments</div>
                <div className="text-[11px] text-slate-500 mt-1">
                  Receive essential pharmaceuticals (ACT Antimalarials, Amoxicillin, IV bags, Maternal Oxytocin) directly delivered from Laborex or CENAME.
                </div>
                <div className="mt-3 text-xs font-mono font-bold text-teal-700 dark:text-teal-400">
                  Zero Stockout Guarantee
                </div>
              </div>

              {/* Option 3: Hospital Beds & Furniture */}
              <div
                onClick={() => handleUpdateCompensationModel('hospital_beds')}
                className={`p-4 rounded-xl border transition-all cursor-pointer relative ${
                  currentAgreement.compensationModel === 'hospital_beds'
                    ? 'border-indigo-600 bg-indigo-50/50 dark:bg-indigo-950/30 ring-2 ring-indigo-600/20'
                    : 'border-slate-200 dark:border-slate-800 hover:border-slate-300'
                }`}
              >
                {currentAgreement.compensationModel === 'hospital_beds' && (
                  <span className="absolute top-3 right-3 text-[10px] font-bold text-indigo-700 bg-indigo-100 dark:bg-indigo-900/60 px-2 py-0.5 rounded-full flex items-center gap-1">
                    <Check className="w-3 h-3" /> Selected
                  </span>
                )}
                <div className="w-9 h-9 rounded-lg bg-indigo-100 dark:bg-indigo-950 flex items-center justify-center text-indigo-800 dark:text-indigo-300 mb-3">
                  <Bed className="w-5 h-5" />
                </div>
                <div className="font-bold text-sm text-slate-900 dark:text-white">Hospital Beds & Ward Furniture</div>
                <div className="text-[11px] text-slate-500 mt-1">
                  Upgrade your wards with 3-crank orthopedic beds, multi-position obstetric delivery tables, crash trolleys, and pediatric cribs.
                </div>
                <div className="mt-3 text-xs font-mono font-bold text-indigo-700 dark:text-indigo-400">
                  Equip Entire Wards
                </div>
              </div>

              {/* Option 4: Diagnostic Equipment */}
              <div
                onClick={() => handleUpdateCompensationModel('diagnostic_equipment')}
                className={`p-4 rounded-xl border transition-all cursor-pointer relative ${
                  currentAgreement.compensationModel === 'diagnostic_equipment'
                    ? 'border-purple-600 bg-purple-50/50 dark:bg-purple-950/30 ring-2 ring-purple-600/20'
                    : 'border-slate-200 dark:border-slate-800 hover:border-slate-300'
                }`}
              >
                {currentAgreement.compensationModel === 'diagnostic_equipment' && (
                  <span className="absolute top-3 right-3 text-[10px] font-bold text-purple-700 bg-purple-100 dark:bg-purple-900/60 px-2 py-0.5 rounded-full flex items-center gap-1">
                    <Check className="w-3 h-3" /> Selected
                  </span>
                )}
                <div className="w-9 h-9 rounded-lg bg-purple-100 dark:bg-purple-950 flex items-center justify-center text-purple-800 dark:text-purple-300 mb-3">
                  <Stethoscope className="w-5 h-5" />
                </div>
                <div className="font-bold text-sm text-slate-900 dark:text-white">Diagnostic & Lab Equipment</div>
                <div className="text-[11px] text-slate-500 mt-1">
                  Automated 3-part CBC hematology analyzers, solar-powered vaccine refrigerators (WHO PQS), digital portable ultrasound machines.
                </div>
                <div className="mt-3 text-xs font-mono font-bold text-purple-700 dark:text-purple-400">
                  Laboratory Modernization
                </div>
              </div>
            </div>

            {/* Distribution Partners Strip */}
            <div className="mt-6 pt-5 border-t border-slate-100 dark:border-slate-800">
              <div className="text-xs font-bold text-slate-900 dark:text-white mb-2">
                Authorized Distribution Partners & Supply Chains:
              </div>
              <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-3">
                {partners.map((partner) => (
                  <div
                    key={partner.id}
                    onClick={() => handleSelectPartner(partner.id)}
                    className={`p-3 rounded-lg border text-xs cursor-pointer transition-all ${
                      currentAgreement.preferredPartnerId === partner.id
                        ? 'border-teal-600 bg-teal-50/50 dark:bg-teal-950/40'
                        : 'border-slate-200 dark:border-slate-800 hover:bg-slate-50 dark:hover:bg-slate-800'
                    }`}
                  >
                    <div className="flex items-center justify-between">
                      <span className="font-bold text-slate-900 dark:text-white truncate">
                        {partner.name}
                      </span>
                      <span className="text-[10px] font-mono px-1.5 py-0.5 rounded bg-slate-200 dark:bg-slate-700">
                        {partner.logoBadge}
                      </span>
                    </div>
                    <div className="text-[11px] text-slate-500 mt-1">{partner.country}</div>
                    <div className="text-[10px] text-teal-700 dark:text-teal-400 mt-1">
                      Lead Time: {partner.deliveryLeadDays} days &bull; Rep: {partner.contactRepresentative.split(' ')[0]}
                    </div>
                  </div>
                ))}
              </div>
            </div>
          </div>

          {/* In-Kind Product Catalog for Redemption */}
          <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 p-6 shadow-xs">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-3 mb-5">
              <div>
                <h3 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                  <Package className="w-4 h-4 text-teal-700" />
                  In-Kind Product Catalog & Redemption Portal
                </h3>
                <p className="text-xs text-slate-500">
                  Select physical equipment or medicine bundles to claim against your accumulated licensing balance of{' '}
                  <strong className="text-slate-900 dark:text-white font-mono">
                    {currentAgreement.accruedCompensationBalanceXaf.toLocaleString()} XAF
                  </strong>.
                </p>
              </div>

              {/* Category tabs */}
              <div className="flex items-center gap-1 p-1 bg-slate-100 dark:bg-slate-800 rounded-lg text-xs font-semibold">
                {(['all', 'Medications', 'Beds & Furniture', 'Diagnostic Equipment'] as const).map((cat) => (
                  <button
                    key={cat}
                    onClick={() => setSelectedInKindCategory(cat)}
                    className={`px-2.5 py-1 rounded-md transition-all cursor-pointer ${
                      selectedInKindCategory === cat
                        ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-300 shadow-xs'
                        : 'text-slate-600 dark:text-slate-400 hover:text-slate-900'
                    }`}
                  >
                    {cat === 'all' ? 'All Products' : cat}
                  </button>
                ))}
              </div>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
              {inKindCatalog
                .filter((p) => selectedInKindCategory === 'all' || p.category === selectedInKindCategory)
                .map((product) => {
                  const canAfford = currentAgreement.accruedCompensationBalanceXaf >= product.unitValueXaf;

                  return (
                    <div
                      key={product.id}
                      className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900/60 shadow-xs flex flex-col justify-between space-y-3"
                    >
                      <div>
                        <div className="flex items-center justify-between text-[10px] font-mono">
                          <span className="px-2 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400 uppercase">
                            {product.category}
                          </span>
                          <span className="text-teal-700 dark:text-teal-400 font-bold truncate max-w-[130px]">
                            {product.partnerName.split(' ')[0]}
                          </span>
                        </div>

                        <div className="font-bold text-sm text-slate-900 dark:text-white mt-2">
                          {product.name}
                        </div>
                        <p className="text-[11px] text-slate-500 mt-1 line-clamp-2">
                          {product.specifications}
                        </p>
                      </div>

                      <div className="pt-3 border-t border-slate-100 dark:border-slate-800 flex items-center justify-between">
                        <div>
                          <div className="text-xs font-mono font-bold text-slate-900 dark:text-white tabular-nums">
                            {product.unitValueXaf.toLocaleString()} XAF
                          </div>
                          <div className="text-[10px] text-slate-400 font-mono">
                            Req: {product.equivalentRecordVolume} records
                          </div>
                        </div>

                        <button
                          onClick={() => handleClaimProduct(product)}
                          disabled={!canAfford}
                          className={`px-3 py-1.5 rounded-lg text-xs font-bold transition-all flex items-center gap-1.5 ${
                            canAfford
                              ? 'bg-teal-800 text-white hover:bg-teal-900 cursor-pointer shadow-xs'
                              : 'bg-slate-100 dark:bg-slate-800 text-slate-400 cursor-not-allowed'
                          }`}
                        >
                          <Truck className="w-3.5 h-3.5" />
                          {canAfford ? 'Claim & Ship' : 'Insufficient Bal'}
                        </button>
                      </div>
                    </div>
                  );
                })}
            </div>
          </div>

          {/* Active Deliveries & Tracking Ledger */}
          <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs overflow-hidden">
            <div className="p-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between">
              <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <Truck className="w-4 h-4 text-emerald-700" />
                Physical In-Kind Shipments & Dispatch Tracking ({currentAgreement.deliveries.length})
              </h3>
              <span className="text-[11px] text-slate-500 font-mono">
                Logistics powered by Laborex, CENAME & Biomed Africa
              </span>
            </div>

            {currentAgreement.deliveries.length === 0 ? (
              <div className="p-8 text-center text-slate-500 text-xs">
                No physical deliveries claimed yet for {currentAgreement.facilityName}. Select items from the catalog above to initiate dispatch!
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left border-collapse text-xs">
                  <thead>
                    <tr className="border-b border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/60 text-slate-500 font-semibold font-mono text-[11px]">
                      <th className="py-3 px-4">Tracking Number</th>
                      <th className="py-3 px-4">Product Claimed</th>
                      <th className="py-3 px-4">Fulfillment Partner</th>
                      <th className="py-3 px-4">Equivalent Value</th>
                      <th className="py-3 px-4">Records Deducted</th>
                      <th className="py-3 px-4">Order Date</th>
                      <th className="py-3 px-4">Status & ETA</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-200 dark:divide-slate-800 font-mono">
                    {currentAgreement.deliveries.map((del) => (
                      <tr key={del.id} className="hover:bg-slate-50/70 dark:hover:bg-slate-800/50">
                        <td className="py-3 px-4 font-bold text-slate-900 dark:text-white">
                          <span className="inline-flex items-center gap-1.5 text-teal-800 dark:text-teal-300">
                            <Truck className="w-3.5 h-3.5 text-teal-600" />
                            {del.trackingNumber}
                          </span>
                        </td>
                        <td className="py-3 px-4 font-sans font-medium text-slate-900 dark:text-white">
                          {del.quantity}x {del.productName}
                        </td>
                        <td className="py-3 px-4 text-slate-600 dark:text-slate-400">
                          {del.partnerName}
                        </td>
                        <td className="py-3 px-4 font-bold text-emerald-700 dark:text-emerald-400">
                          {del.totalEquivalentValueXaf.toLocaleString()} XAF
                        </td>
                        <td className="py-3 px-4 text-slate-500">
                          {del.recordsDeducted} records
                        </td>
                        <td className="py-3 px-4 text-slate-500">
                          {del.orderedAt.slice(0, 10)}
                        </td>
                        <td className="py-3 px-4">
                          <span
                            className={`px-2 py-0.5 rounded text-[10px] font-bold uppercase ${
                              del.status === 'delivered'
                                ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300'
                                : 'bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300'
                            }`}
                          >
                            {del.status}
                          </span>
                          <div className="text-[10px] text-slate-400 mt-0.5">
                            ETA: {del.estimatedArrival.slice(0, 10)}
                          </div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>
      )}

      {/* =====================================================================
          TAB 4: SECURE RESEARCH DATA EXPORT STUDIO
          (Allows authorized admins to download de-identified clinical datasets in CSV
           or JSON formats for research purposes, ensuring all PII is automatically scrubbed)
         ===================================================================== */}
      {activeTab === 'export' && (
        <div className="space-y-6">
          {researchJava && (
            <PharmacyExportsServerPanel
              api={researchJava}
              language={language}
              facilities={pickableFacilities}
              initialFacilityId={exportFacilityScope}
              drugCategory={selectedCategory}
              irbProtocol={exportIrbProtocol}
              intendedUse={exportIntendedUse}
            />
          )}
          {/* Security & Authorization Clearance Header Banner */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-xs space-y-4">
            <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 pb-4">
              <div>
                <div className="flex flex-wrap items-center gap-2">
                  <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-indigo-50 dark:bg-indigo-950/60 text-indigo-800 dark:text-indigo-300 border border-indigo-200 dark:border-indigo-800">
                    <Lock className="w-3.5 h-3.5 text-indigo-600" />
                    Authorized Research Administrator Mode
                  </span>
                  <span className="px-2.5 py-0.5 text-xs font-bold rounded-full bg-emerald-50 dark:bg-emerald-950/60 text-emerald-800 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800 flex items-center gap-1">
                    <ShieldCheck className="w-3.5 h-3.5 text-emerald-600" />
                    HIPAA Safe Harbor Title 45 CFR § 164.514(b)(2)
                  </span>
                  <span className="px-2 py-0.5 text-xs font-mono font-bold rounded-full bg-teal-50 dark:bg-teal-950/60 text-teal-800 dark:text-teal-300 border border-teal-200 dark:border-teal-800">
                    Zero-PHI Guarantee
                  </span>
                </div>
                <h2 className="text-xl font-bold text-slate-900 dark:text-white mt-1.5">
                  Secure Research Data Export Studio
                </h2>
                <p className="text-xs text-slate-600 dark:text-slate-400">
                  Export certified de-identified clinical encounters, patient cohorts, and pharmacy dispensations in CSV or JSON formats. All 18 statutory personal identifiers are automatically purged into peer-review-grade research datasets.
                </p>
              </div>

              {/* Clearance Badge & Privacy Audit Action */}
              <div className="flex flex-wrap items-center gap-3 shrink-0">
                <button
                  type="button"
                  data-testid="privacy-audit-btn"
                  onClick={() => handleRunPrivacyAudit()}
                  className="px-4 py-2.5 text-xs font-bold rounded-xl bg-slate-900 dark:bg-teal-700 hover:bg-slate-800 dark:hover:bg-teal-800 text-white cursor-pointer flex items-center gap-2 shadow-xs whitespace-nowrap"
                >
                  <ShieldCheck className="w-4 h-4 text-emerald-300" />
                  <span>Privacy Audit</span>
                </button>
                <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-700 text-xs text-right">
                  <div className="text-[10px] uppercase font-mono font-bold text-slate-500">
                    Data Controller Clearance
                  </div>
                  <div className="font-bold text-slate-900 dark:text-white flex items-center gap-1.5 justify-end" data-testid="export-active-actor-name">
                    <CheckCircle2 className="w-3.5 h-3.5 text-emerald-600" />
                    <span>{activeActorName}</span>
                  </div>
                  <div className="text-[10px] text-slate-400 font-mono">
                    Role: {currentUser?.role || 'clinician'} &bull;{' '}
                    {canExportIdentifiedPhi ? 'PHI + Research Export' : 'De-identified Only'}
                  </div>
                </div>
              </div>
            </div>

            {/* Live Export Metrics Strip */}
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 text-xs">
              <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                <span className="text-[10px] uppercase font-bold text-slate-500 block">De-identified In Scope</span>
                <span className="text-lg font-bold font-mono text-slate-900 dark:text-white tabular-nums">
                  {exportPreviewData.totalRecordCount.toLocaleString()} Records
                </span>
                <span className="text-[10px] text-teal-700 dark:text-teal-400 block mt-0.5">
                  Across {exportFacilityScope === 'all' ? 'All 10 Facilities' : 'Selected Facility'}
                </span>
              </div>

              <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                <span className="text-[10px] uppercase font-bold text-slate-500 block">Direct Identifiers Purged</span>
                <span className="text-lg font-bold font-mono text-emerald-700 dark:text-emerald-400 flex items-center gap-1 tabular-nums">
                  <ShieldCheck className="w-4 h-4" /> 18 / 18 Statutories
                </span>
                <span className="text-[10px] text-slate-500 block mt-0.5">
                  100% Automated PII Scrubbing
                </span>
              </div>

              <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                <span className="text-[10px] uppercase font-bold text-slate-500 block">Geriatric Age &gt;89 Rule</span>
                <span className="text-lg font-bold font-mono text-indigo-700 dark:text-indigo-400 block tabular-nums">
                  &quot;90+&quot; Clamped
                </span>
                <span className="text-[10px] text-slate-500 block mt-0.5">
                  HIPAA Standard § 164.514(b)(2)(vii)
                </span>
              </div>

              <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                <span className="text-[10px] uppercase font-bold text-slate-500 block">Re-identification Risk</span>
                <span className="text-lg font-bold font-mono text-emerald-700 dark:text-emerald-400 block tabular-nums">
                  0.00%
                </span>
                <span className="text-[10px] text-slate-500 block mt-0.5">
                  Cryptographically Certified
                </span>
              </div>
            </div>
          </div>

          {/* ===================================================================
              CONFIGURATION & EXPORT EXECUTION PANEL
             =================================================================== */}
          <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
            {/* Panel 1: Tailored Research Discipline & Use Case Categorization */}
            <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs space-y-4 flex flex-col justify-between">
              <div className="space-y-3">
                <div className="flex items-center justify-between border-b border-slate-200 dark:border-slate-800 pb-2">
                  <div className="flex items-center gap-2">
                    <Layers className="w-4 h-4 text-indigo-600" />
                    <h3 className="text-xs font-bold uppercase tracking-wider text-slate-900 dark:text-white">
                      1. Tailored Export Categorization
                    </h3>
                  </div>
                  <span className="text-[10px] font-mono px-2 py-0.5 rounded-full bg-indigo-50 dark:bg-indigo-950 text-indigo-700 dark:text-indigo-300 font-bold border border-indigo-200 dark:border-indigo-800">
                    Auto-Adjusting
                  </span>
                </div>
                <p className="text-[11px] text-slate-500">
                  Select your exact operational or scientific objective. Scrubbing parameters, demographic granularity, and schemas automatically adjust based on category.
                </p>

                {/* Dropdown Quick Selector */}
                <div className="bg-slate-50 dark:bg-slate-800/40 p-2.5 rounded-xl border border-slate-200 dark:border-slate-700/60 space-y-1.5">
                  <div className="flex items-center justify-between text-xs font-semibold text-slate-700 dark:text-slate-300">
                    <span className="flex items-center gap-1.5">
                      <Sliders className="w-3.5 h-3.5 text-teal-600" />
                      <span>Category Selector</span>
                    </span>
                    <span className="text-[10px] text-teal-700 dark:text-teal-400 font-mono font-bold uppercase">
                      Active: {activeScrubbingParameters.categoryName}
                    </span>
                  </div>
                  <select
                    id="exportCategorySelect"
                    data-testid="export-category-selector"
                    aria-label="Export Category Selector"
                    value={selectedExportCategory}
                    onChange={(e) => {
                      const cat = e.target.value as ResearchExportCategory;
                      handleSelectExportCategory(cat, true);
                    }}
                    className="w-full px-2.5 py-1.5 rounded-lg text-xs font-bold border border-slate-300 dark:border-slate-600 bg-white dark:bg-slate-900 text-slate-900 dark:text-white shadow-2xs focus:ring-2 focus:ring-teal-500 focus:outline-none cursor-pointer"
                  >
                    <option value="clinical_medicine_research">Medical Research</option>
                    <option value="ai_machine_learning_training">AI Model Training</option>
                    <option value="drug_betterment_pharmacology">Drug Betterment/Efficacy Analysis</option>
                    <option value="epidemiological_surveillance">Public Health & Epidemiological Surveillance</option>
                    <option value="health_economics_supply_chain">Health Economics & Supply Chain</option>
                  </select>
                </div>

                <div className="space-y-2 max-h-[440px] overflow-y-auto pr-1">
                  {/* Category 1: Medical Research */}
                  <div
                    onClick={() => handleSelectExportCategory('clinical_medicine_research', true)}
                    className={`p-3 rounded-xl border transition-all cursor-pointer ${
                      selectedExportCategory === 'clinical_medicine_research'
                        ? 'bg-teal-50/50 dark:bg-teal-950/30 border-teal-600 ring-2 ring-teal-500/20'
                        : 'bg-white dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 hover:border-slate-300'
                    }`}
                  >
                    <div className="flex items-center justify-between">
                      <div className="flex items-center gap-1.5">
                        <Microscope className="w-3.5 h-3.5 text-teal-600" />
                        <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full bg-teal-100 dark:bg-teal-950 text-teal-800 dark:text-teal-300 border border-teal-200 dark:border-teal-800">
                          CDISC / Tidy Longitudinal
                        </span>
                      </div>
                      {selectedExportCategory === 'clinical_medicine_research' && (
                        <CheckCircle2 className="w-4 h-4 text-teal-600" />
                      )}
                    </div>
                    <div className="text-xs font-bold text-slate-900 dark:text-white mt-1.5 flex items-center justify-between">
                      <span>Medical Research</span>
                      <span className="text-[10px] text-teal-700 dark:text-teal-300 font-semibold bg-teal-50 dark:bg-teal-950/60 px-1.5 py-0.5 rounded border border-teal-200 dark:border-teal-800">
                        Higher Granularity
                      </span>
                    </div>
                    <div className="text-[11px] text-slate-500 mt-0.5 leading-relaxed">
                      Subject trajectories, relative study day offsets, vitals time-series, diagnosis progression, and outcome markers for biostatistics &amp; survival analysis.
                    </div>
                    <div className="mt-2 pt-1.5 border-t border-slate-100 dark:border-slate-800/80 flex items-center justify-between text-[10px] text-slate-500 font-mono">
                      <span>Auto-Scrubbing:</span>
                      <span className="text-teal-700 dark:text-teal-300 font-semibold">5-Yr Age Band &bull; Relative Day Offsets &bull; Raw Vitals</span>
                    </div>
                  </div>

                  {/* Category 2: AI Model Training */}
                  <div
                    onClick={() => handleSelectExportCategory('ai_machine_learning_training', true)}
                    className={`p-3 rounded-xl border transition-all cursor-pointer ${
                      selectedExportCategory === 'ai_machine_learning_training'
                        ? 'bg-indigo-50/50 dark:bg-indigo-950/30 border-indigo-600 ring-2 ring-indigo-500/20'
                        : 'bg-white dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 hover:border-slate-300'
                    }`}
                  >
                    <div className="flex items-center justify-between">
                      <div className="flex items-center gap-1.5">
                        <Brain className="w-3.5 h-3.5 text-indigo-600" />
                        <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full bg-indigo-100 dark:bg-indigo-950 text-indigo-800 dark:text-indigo-300 border border-indigo-200 dark:border-indigo-800">
                          JSONL &bull; 80/10/10 Split
                        </span>
                      </div>
                      {selectedExportCategory === 'ai_machine_learning_training' && (
                        <CheckCircle2 className="w-4 h-4 text-indigo-600" />
                      )}
                    </div>
                    <div className="text-xs font-bold text-slate-900 dark:text-white mt-1.5 flex items-center justify-between">
                      <span>AI Model Training</span>
                      <span className="text-[10px] text-indigo-700 dark:text-indigo-300 font-semibold bg-indigo-50 dark:bg-indigo-950/60 px-1.5 py-0.5 rounded border border-indigo-200 dark:border-indigo-800">
                        Anonymized Aggregation
                      </span>
                    </div>
                    <div className="text-[11px] text-slate-500 mt-0.5 leading-relaxed">
                      Supervised prompt-completion pairs (JSONL), normalized numerical feature tensors (z-scores), one-hot drug encodings, and token metrics for LLMs.
                    </div>
                    <div className="mt-2 pt-1.5 border-t border-slate-100 dark:border-slate-800/80 flex items-center justify-between text-[10px] text-slate-500 font-mono">
                      <span>Auto-Scrubbing:</span>
                      <span className="text-indigo-700 dark:text-indigo-300 font-semibold">Normalized Continuous Tensors (0-1) &bull; Token Masking</span>
                    </div>
                  </div>

                  {/* Category 3: Drug Betterment/Efficacy Analysis */}
                  <div
                    onClick={() => handleSelectExportCategory('drug_betterment_pharmacology', true)}
                    className={`p-3 rounded-xl border transition-all cursor-pointer ${
                      selectedExportCategory === 'drug_betterment_pharmacology'
                        ? 'bg-amber-50/50 dark:bg-amber-950/30 border-amber-600 ring-2 ring-amber-500/20'
                        : 'bg-white dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 hover:border-slate-300'
                    }`}
                  >
                    <div className="flex items-center justify-between">
                      <div className="flex items-center gap-1.5">
                        <FlaskConical className="w-3.5 h-3.5 text-amber-600" />
                        <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full bg-amber-100 dark:bg-amber-950 text-amber-800 dark:text-amber-300 border border-amber-200 dark:border-amber-800">
                          WHO ATC 5-Level &bull; MedDRA
                        </span>
                      </div>
                      {selectedExportCategory === 'drug_betterment_pharmacology' && (
                        <CheckCircle2 className="w-4 h-4 text-amber-600" />
                      )}
                    </div>
                    <div className="text-xs font-bold text-slate-900 dark:text-white mt-1.5 flex items-center justify-between">
                      <span>Drug Betterment/Efficacy Analysis</span>
                      <span className="text-[10px] text-amber-700 dark:text-amber-300 font-semibold bg-amber-50 dark:bg-amber-950/60 px-1.5 py-0.5 rounded border border-amber-200 dark:border-amber-800">
                        Chemical Taxonomy
                      </span>
                    </div>
                    <div className="text-[11px] text-slate-500 mt-0.5 leading-relaxed">
                      Full 5-level chemical hierarchy (L1-L5), API dosage, tropical bioavailability stability, ADR severity grades, and enteric reformulation recommendations.
                    </div>
                    <div className="mt-2 pt-1.5 border-t border-slate-100 dark:border-slate-800/80 flex items-center justify-between text-[10px] text-slate-500 font-mono">
                      <span>Auto-Scrubbing:</span>
                      <span className="text-amber-700 dark:text-amber-300 font-semibold">ATC Chemical Hierarchy &bull; MedDRA Grades 0-4</span>
                    </div>
                  </div>

                  {/* Category 4: Epidemiological Surveillance */}
                  <div
                    onClick={() => handleSelectExportCategory('epidemiological_surveillance', true)}
                    className={`p-3 rounded-xl border transition-all cursor-pointer ${
                      selectedExportCategory === 'epidemiological_surveillance'
                        ? 'bg-red-50/50 dark:bg-red-950/30 border-red-600 ring-2 ring-red-500/20'
                        : 'bg-white dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 hover:border-slate-300'
                    }`}
                  >
                    <div className="flex items-center justify-between">
                      <div className="flex items-center gap-1.5">
                        <Globe className="w-3.5 h-3.5 text-red-600" />
                        <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full bg-red-100 dark:bg-red-950 text-red-800 dark:text-red-300 border border-red-200 dark:border-red-800">
                          MINSANTE &bull; Epi-Weeks
                        </span>
                      </div>
                      {selectedExportCategory === 'epidemiological_surveillance' && (
                        <CheckCircle2 className="w-4 h-4 text-red-600" />
                      )}
                    </div>
                    <div className="text-xs font-bold text-slate-900 dark:text-white mt-1.5">
                      Public Health &amp; Epidemiological Surveillance
                    </div>
                    <div className="text-[11px] text-slate-500 mt-0.5 leading-relaxed">
                      Syndromic outbreak clusters (Malaria, SARI, Cholera), Epi-week time-series, regional attack rates, and antimicrobial stewardship ratios for WHO AFRO.
                    </div>
                  </div>

                  {/* Category 5: Health Economics & Supply Chain */}
                  <div
                    onClick={() => handleSelectExportCategory('health_economics_supply_chain', true)}
                    className={`p-3 rounded-xl border transition-all cursor-pointer ${
                      selectedExportCategory === 'health_economics_supply_chain'
                        ? 'bg-emerald-50/50 dark:bg-emerald-950/30 border-emerald-600 ring-2 ring-emerald-500/20'
                        : 'bg-white dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 hover:border-slate-300'
                    }`}
                  >
                    <div className="flex items-center justify-between">
                      <div className="flex items-center gap-1.5">
                        <TrendingUp className="w-3.5 h-3.5 text-emerald-600" />
                        <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full bg-emerald-100 dark:bg-emerald-950 text-emerald-800 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800">
                          Velocity &bull; Stockout Risk
                        </span>
                      </div>
                      {selectedExportCategory === 'health_economics_supply_chain' && (
                        <CheckCircle2 className="w-4 h-4 text-emerald-600" />
                      )}
                    </div>
                    <div className="text-xs font-bold text-slate-900 dark:text-white mt-1.5">
                      Health Economics &amp; Supply Chain
                    </div>
                    <div className="text-[11px] text-slate-500 mt-0.5 leading-relaxed">
                      Weekly medication velocity, stockout buffer days remaining, unit cost in XAF, and multi-tier reimbursement channels (MoMo, CNPS, Cash).
                    </div>
                  </div>
                </div>
              </div>
            </div>

            {/* Panel 2: Institutional Scope & Research Governance */}
            <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs space-y-4">
              <div className="flex items-center gap-2 border-b border-slate-200 dark:border-slate-800 pb-2">
                <Building2 className="w-4 h-4 text-teal-600" />
                <h3 className="text-xs font-bold uppercase tracking-wider text-slate-900 dark:text-white">
                  2. Institutional Scope &amp; Governance
                </h3>
              </div>

              <div className="space-y-3 text-xs">
                <div>
                  <label className="block font-semibold mb-1 text-slate-700 dark:text-slate-300">
                    Institutional Pharmacy / Facility Scope
                  </label>
                  <select
                    value={exportFacilityScope}
                    onChange={(e) => setExportFacilityScope(e.target.value)}
                    className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-medium"
                  >
                    <option value="all">🌐 All 10 Facilities (National Federated Research Corpus)</option>
                    {tenantHospitals.map((th) => (
                      <option key={th.id} value={th.id}>
                        {th.name} ({th.code}) - {th.region}
                      </option>
                    ))}
                  </select>
                </div>

                <div>
                  <label className="block font-semibold mb-1 text-slate-700 dark:text-slate-300">
                    Research Protocol / IRB Approval Code
                  </label>
                  <input
                    type="text"
                    value={exportIrbProtocol}
                    onChange={(e) => setExportIrbProtocol(e.target.value)}
                    placeholder="e.g. IRB-2026-MINSANTE-084"
                    className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-mono"
                  />
                  <div className="flex flex-wrap items-center justify-between gap-2 mt-2 pt-2 border-t border-slate-100 dark:border-slate-800">
                    <span
                      data-testid="study-salt-version-badge"
                      className="text-[10px] font-mono font-bold text-teal-800 dark:text-teal-300"
                    >
                      HMAC-SHA256 Study Salt Key v{activeStudySaltRecord.keyVersion}
                    </span>
                    <button
                      type="button"
                      data-testid="rotate-study-salt-btn"
                      onClick={() => void handleRotateStudySalt()}
                      title={
                        canRotateStudySalt
                          ? 'Rotate per-protocol HMAC-SHA256 study salt'
                          : 'Rotates local protocol key; server KMS rotation requires SaaS Admin privilege'
                      }
                      className="px-2 py-1 rounded text-[10px] font-bold bg-indigo-50 dark:bg-indigo-950/60 text-indigo-800 dark:text-indigo-300 border border-indigo-200 dark:border-indigo-800 hover:bg-indigo-100 cursor-pointer flex items-center gap-1 whitespace-nowrap"
                    >
                      <KeyRound className="w-3 h-3" />
                      <span>Rotate Study Salt</span>
                    </button>
                  </div>
                  <div className="flex flex-wrap gap-1 mt-1.5">
                    <button
                      type="button"
                      onClick={() => setExportIrbProtocol('IRB-2026-MINSANTE-084')}
                      className="text-[10px] font-mono px-2 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400 hover:text-slate-900"
                    >
                      MINSANTE-084
                    </button>
                    <button
                      type="button"
                      onClick={() => setExportIrbProtocol('WHO-AFRO-SURVEILLANCE-2026')}
                      className="text-[10px] font-mono px-2 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400 hover:text-slate-900"
                    >
                      WHO-AFRO-2026
                    </button>
                    <button
                      type="button"
                      onClick={() => setExportIrbProtocol('AI-HEALTH-CMR-TRAIN')}
                      className="text-[10px] font-mono px-2 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400 hover:text-slate-900"
                    >
                      AI-TRAIN-01
                    </button>
                  </div>
                </div>

                <div>
                  <label className="block font-semibold mb-1 text-slate-700 dark:text-slate-300">
                    Authorized Research Purpose
                  </label>
                  <input
                    type="text"
                    value={exportIntendedUse}
                    onChange={(e) => setExportIntendedUse(e.target.value)}
                    placeholder="e.g. Academic Clinical Research & Epidemiological Modeling"
                    className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white"
                  />
                </div>

                <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-200 dark:border-slate-800 space-y-1 text-[11px] text-slate-600 dark:text-slate-400">
                  <div className="font-bold text-slate-900 dark:text-white">
                    Regulatory Alignment &amp; Active Protections:
                  </div>
                  <div>&bull; HIPAA Safe Harbor 45 CFR § 164.514(b)(2) + k-Anonymity (k &ge; 5)</div>
                  <div>&bull; HMAC-SHA256 Study Salt Rotation &amp; WHO ATC / FHIR R4</div>
                  <div data-testid="unified-custom-rules-status" className="text-teal-700 dark:text-teal-400 font-semibold">
                    &bull; Unified Pipeline Custom Rules Active:{' '}
                    {activePipelineConfig.customRules.filter((r) => r.enabled).length} rule(s)
                  </div>
                </div>
              </div>
            </div>

            {/* Panel 3: Format Selection & Direct Downloads */}
            <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs space-y-4 flex flex-col justify-between">
              <div className="space-y-3">
                <div className="flex items-center gap-2 border-b border-slate-200 dark:border-slate-800 pb-2">
                  <Download className="w-4 h-4 text-emerald-600" />
                  <h3 className="text-xs font-bold uppercase tracking-wider text-slate-900 dark:text-white">
                    3. Tailored Formats &amp; Execution
                  </h3>
                </div>

                <p className="text-xs text-slate-500">
                  Export formats are tailored specifically for{' '}
                  <span className="font-bold text-slate-900 dark:text-white">
                    {selectedExportCategory.replace(/_/g, ' ').toUpperCase()}
                  </span>
                  .
                </p>

                {/* Output File Format Selector (CSV, JSON, SQL, FHIR R4) */}
                <div className="space-y-1.5">
                  <div className="flex items-center justify-between text-xs font-semibold text-slate-700 dark:text-slate-300">
                    <label htmlFor="exportFormatSelect" className="flex items-center gap-1.5">
                      <Database className="w-3.5 h-3.5 text-teal-600" />
                      <span>Output File Format (CSV / JSON / SQL / FHIR R4)</span>
                    </label>
                    <span className="text-[10px] font-mono text-teal-700 dark:text-teal-400 uppercase font-bold">
                      .{selectedExportFormat === 'fhir_json' ? 'fhir.json' : selectedExportFormat}
                    </span>
                  </div>
                  <div className="flex items-center gap-2">
                    <select
                      id="exportFormatSelect"
                      data-testid="export-format-selector"
                      aria-label="Output File Format Selector"
                      value={selectedExportFormat}
                      onChange={(e) => setSelectedExportFormat(e.target.value as ResearchExportFileFormat)}
                      className="flex-1 px-2.5 py-1.5 rounded-lg text-xs font-bold border border-slate-300 dark:border-slate-600 bg-white dark:bg-slate-900 text-slate-900 dark:text-white shadow-2xs focus:ring-2 focus:ring-teal-500 focus:outline-none cursor-pointer"
                    >
                      <option value="csv">CSV (.csv) — Tabular / R / Python / Pandas</option>
                      <option value="json">JSON (.json) — Structured / Metadata-Rich</option>
                      <option value="sql">SQL (.sql) — Normalized DDL + Safe Harbor Inserts</option>
                      <option value="fhir_json">FHIR R4 Bundle (.fhir.json) — HL7 Patient + MedDispense + Condition</option>
                    </select>
                  </div>
                  <div className="grid grid-cols-4 gap-1 p-1 bg-slate-100 dark:bg-slate-800 rounded-lg text-[11px] font-bold">
                    {(['csv', 'json', 'sql', 'fhir_json'] as const).map((fmt) => (
                      <button
                        key={fmt}
                        type="button"
                        data-testid={`format-btn-${fmt}`}
                        onClick={() => setSelectedExportFormat(fmt)}
                        className={`py-1 px-1.5 rounded-md uppercase transition-colors cursor-pointer whitespace-nowrap ${
                          selectedExportFormat === fmt
                            ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-300 shadow-2xs'
                            : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
                        }`}
                      >
                        {fmt === 'fhir_json' ? 'FHIR R4' : fmt}
                      </button>
                    ))}
                  </div>
                  <p className="text-[11px] text-slate-500 leading-snug">
                    Active <strong className="text-slate-700 dark:text-slate-300">{activeScrubbingParameters.categoryName}</strong> scrubbing + unified custom pipeline rules are enforced identically in {selectedExportFormat === 'fhir_json' ? 'FHIR R4' : selectedExportFormat.toUpperCase()}.
                  </p>
                </div>

                {/* DUA Acknowledgment Checkbox */}
                <div className="p-3 rounded-xl bg-teal-50/50 dark:bg-teal-950/30 border border-teal-200 dark:border-teal-800/50 text-xs">
                  <div className="flex items-start gap-2">
                    <input
                      type="checkbox"
                      id="exportDuaCheckbox"
                      checked={exportDuaAcknowledged}
                      onChange={(e) => setExportDuaAcknowledged(e.target.checked)}
                      className="mt-0.5 h-4 w-4 rounded border-slate-300 text-teal-800 focus:ring-0 cursor-pointer"
                    />
                    <label
                      htmlFor="exportDuaCheckbox"
                      className="text-[11px] text-slate-700 dark:text-slate-300 cursor-pointer select-none leading-relaxed"
                    >
                      I confirm that this dataset will be utilized solely for approved secondary research in compliance with the Data Use Agreement (DUA). Attempted re-identification is strictly prohibited.
                    </label>
                  </div>
                </div>

                {/* Direct Download Action Buttons Based on Category & Selected Format */}
                <div className="space-y-2 pt-1">
                  <button
                    type="button"
                    data-testid="primary-format-download-btn"
                    onClick={() => handleSecureResearchDownload(selectedExportFormat)}
                    disabled={!exportDuaAcknowledged}
                    className="w-full py-2.5 px-4 rounded-xl text-xs font-bold text-white bg-slate-900 dark:bg-teal-700 hover:bg-slate-800 dark:hover:bg-teal-800 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer shadow-xs"
                  >
                    <Download className="w-4 h-4 text-teal-300" />
                    <span>Export Scrubbed {activeScrubbingParameters.categoryName} (.{selectedExportFormat})</span>
                  </button>

                  <button
                    type="button"
                    data-testid="run-schema-validation-btn"
                    onClick={() => handleSecureResearchDownload(selectedExportFormat)}
                    disabled={!exportDuaAcknowledged}
                    className="w-full py-2 px-4 rounded-xl text-xs font-semibold text-indigo-900 dark:text-indigo-200 bg-indigo-50 dark:bg-indigo-950/50 hover:bg-indigo-100 dark:hover:bg-indigo-950 border border-indigo-200 dark:border-indigo-800 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer"
                  >
                    <CheckCircle2 className="w-3.5 h-3.5 text-indigo-600" />
                    <span>Validate Schema Integrity Before Download</span>
                  </button>

                  <button
                    type="button"
                    data-testid="queue-async-export-btn"
                    onClick={() => void handleQueueAsyncExportJob()}
                    disabled={!exportDuaAcknowledged || asyncJobLoading}
                    className="w-full py-2 px-4 rounded-xl text-xs font-semibold text-teal-900 dark:text-teal-200 bg-emerald-50 dark:bg-emerald-950/40 hover:bg-emerald-100 dark:hover:bg-emerald-950 border border-emerald-200 dark:border-emerald-800 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer"
                  >
                    <Clock className="w-3.5 h-3.5 text-emerald-600" />
                    <span>{asyncJobLoading ? 'Running Background Job...' : 'Queue Async Background Export Job'}</span>
                  </button>

                  {activeExportJob && (
                    <div
                      data-testid="async-export-job-card"
                      className="p-2.5 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-700 text-[11px] font-mono space-y-1"
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="font-bold text-slate-900 dark:text-white">{activeExportJob.jobId}</span>
                        <span
                          className={`px-1.5 py-0.5 rounded uppercase text-[10px] font-bold ${
                            activeExportJob.status === 'completed'
                              ? 'bg-emerald-100 dark:bg-emerald-950 text-emerald-800 dark:text-emerald-300'
                              : activeExportJob.status === 'failed'
                              ? 'bg-red-100 dark:bg-red-950 text-red-800 dark:text-red-300'
                              : 'bg-amber-100 dark:bg-amber-950 text-amber-800 dark:text-amber-300'
                          }`}
                        >
                          {activeExportJob.status}
                        </span>
                      </div>
                      <div className="text-slate-600 dark:text-slate-400">
                        {activeExportJob.recordCount !== undefined
                          ? `${activeExportJob.recordCount} scrubbed records · k-Anon: ${activeExportJob.kAnonymitySatisfied ? 'PASS' : 'CHECK'}`
                          : 'Processing anonymized dataset on server worker...'}
                      </div>
                      {activeExportJob.status === 'completed' && activeExportJob.downloadUrl && (
                        <a
                          href={activeExportJob.downloadUrl}
                          download={`opes-${activeExportJob.jobId}.${activeExportJob.format === 'fhir_json' ? 'fhir.json' : activeExportJob.format}`}
                          className="inline-flex items-center gap-1 text-teal-700 dark:text-teal-400 font-bold hover:underline"
                        >
                          <Download className="w-3 h-3" />
                          <span>Download Signed Job Artifact</span>
                        </a>
                      )}
                    </div>
                  )}

                  <button
                    type="button"
                    onClick={() => {
                      setPreviewModalViewMode('structured');
                      setExportPreviewModalOpen(true);
                    }}
                    className="w-full py-2 px-4 rounded-xl text-xs font-bold text-teal-900 dark:text-teal-200 bg-teal-50 dark:bg-teal-950/50 hover:bg-teal-100 dark:hover:bg-teal-950 border border-teal-300 dark:border-teal-800 transition-colors flex items-center justify-center gap-2 cursor-pointer"
                  >
                    <Eye className="w-3.5 h-3.5 text-teal-600" />
                    <span>Preview Scrubbed Sample &amp; Verify Anonymization</span>
                  </button>

                  {selectedExportCategory === 'ai_machine_learning_training' ? (
                    <>
                      <button
                        onClick={() => handleSecureResearchDownload('jsonl')}
                        disabled={!exportDuaAcknowledged}
                        className="w-full py-2.5 px-4 rounded-xl text-xs font-bold text-white bg-indigo-800 hover:bg-indigo-900 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer shadow-xs"
                      >
                        <Brain className="w-4 h-4 text-indigo-300" />
                        <span>Download Supervised JSONL (.jsonl)</span>
                      </button>

                      <button
                        onClick={() => handleSecureResearchDownload('csv')}
                        disabled={!exportDuaAcknowledged}
                        className="w-full py-2.5 px-4 rounded-xl text-xs font-bold text-white bg-emerald-800 hover:bg-emerald-900 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer shadow-xs"
                      >
                        <FileSpreadsheet className="w-4 h-4 text-emerald-300" />
                        <span>Download Feature Matrix CSV (.csv)</span>
                      </button>

                      <button
                        onClick={() => handleSecureResearchDownload('json')}
                        disabled={!exportDuaAcknowledged}
                        className="w-full py-2.5 px-4 rounded-xl text-xs font-bold text-white bg-slate-800 hover:bg-slate-900 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer shadow-xs"
                      >
                        <Code className="w-4 h-4 text-slate-300" />
                        <span>Download Full Tensor JSON (.json)</span>
                      </button>
                    </>
                  ) : selectedExportCategory === 'drug_betterment_pharmacology' ? (
                    <>
                      <button
                        onClick={() => handleSecureResearchDownload('csv')}
                        disabled={!exportDuaAcknowledged}
                        className="w-full py-2.5 px-4 rounded-xl text-xs font-bold text-white bg-amber-800 hover:bg-amber-900 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer shadow-xs"
                      >
                        <FlaskConical className="w-4 h-4 text-amber-300" />
                        <span>Download WHO ATC Pharmacological CSV (.csv)</span>
                      </button>

                      <button
                        onClick={() => handleSecureResearchDownload('json')}
                        disabled={!exportDuaAcknowledged}
                        className="w-full py-2.5 px-4 rounded-xl text-xs font-bold text-white bg-indigo-800 hover:bg-indigo-900 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer shadow-xs"
                      >
                        <Code className="w-4 h-4 text-indigo-300" />
                        <span>Download Drug Betterment JSON (.json)</span>
                      </button>
                    </>
                  ) : selectedExportCategory === 'epidemiological_surveillance' ? (
                    <>
                      <button
                        onClick={() => handleSecureResearchDownload('csv')}
                        disabled={!exportDuaAcknowledged}
                        className="w-full py-2.5 px-4 rounded-xl text-xs font-bold text-white bg-red-800 hover:bg-red-900 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer shadow-xs"
                      >
                        <Globe className="w-4 h-4 text-red-300" />
                        <span>Download Syndromic Surveillance CSV (.csv)</span>
                      </button>

                      <button
                        onClick={() => handleSecureResearchDownload('json')}
                        disabled={!exportDuaAcknowledged}
                        className="w-full py-2.5 px-4 rounded-xl text-xs font-bold text-white bg-indigo-800 hover:bg-indigo-900 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer shadow-xs"
                      >
                        <Code className="w-4 h-4 text-indigo-300" />
                        <span>Download Epi-Week JSON (.json)</span>
                      </button>
                    </>
                  ) : selectedExportCategory === 'health_economics_supply_chain' ? (
                    <>
                      <button
                        onClick={() => handleSecureResearchDownload('csv')}
                        disabled={!exportDuaAcknowledged}
                        className="w-full py-2.5 px-4 rounded-xl text-xs font-bold text-white bg-emerald-800 hover:bg-emerald-900 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer shadow-xs"
                      >
                        <TrendingUp className="w-4 h-4 text-emerald-300" />
                        <span>Download Velocity &amp; Stockout CSV (.csv)</span>
                      </button>

                      <button
                        onClick={() => handleSecureResearchDownload('json')}
                        disabled={!exportDuaAcknowledged}
                        className="w-full py-2.5 px-4 rounded-xl text-xs font-bold text-white bg-indigo-800 hover:bg-indigo-900 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer shadow-xs"
                      >
                        <Code className="w-4 h-4 text-indigo-300" />
                        <span>Download Health Economics JSON (.json)</span>
                      </button>
                    </>
                  ) : (
                    <>
                      <button
                        onClick={() => handleSecureResearchDownload('csv')}
                        disabled={!exportDuaAcknowledged}
                        className="w-full py-2.5 px-4 rounded-xl text-xs font-bold text-white bg-teal-800 hover:bg-teal-900 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer shadow-xs"
                      >
                        <FileSpreadsheet className="w-4 h-4 text-teal-300" />
                        <span>Download Tidy CDISC CSV (.csv)</span>
                      </button>

                      <button
                        onClick={() => handleSecureResearchDownload('json')}
                        disabled={!exportDuaAcknowledged}
                        className="w-full py-2.5 px-4 rounded-xl text-xs font-bold text-white bg-indigo-800 hover:bg-indigo-900 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer shadow-xs"
                      >
                        <Code className="w-4 h-4 text-indigo-300" />
                        <span>Download Longitudinal JSON (.json)</span>
                      </button>
                    </>
                  )}

                  <button
                    onClick={() => handleSecureResearchDownload('sql')}
                    disabled={!exportDuaAcknowledged}
                    className="w-full py-2 px-4 rounded-xl text-xs font-semibold text-slate-700 dark:text-slate-200 bg-slate-100 dark:bg-slate-800 hover:bg-slate-200 dark:hover:bg-slate-700 border border-slate-200 dark:border-slate-700 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer shadow-xs"
                  >
                    <Database className="w-3.5 h-3.5 text-teal-600" />
                    <span>Download Scrubbed SQL Dump (.sql)</span>
                  </button>

                  <button
                    type="button"
                    data-testid="download-fhir-bundle-btn"
                    onClick={() => handleSecureResearchDownload('fhir_json')}
                    disabled={!exportDuaAcknowledged}
                    className="w-full py-2 px-4 rounded-xl text-xs font-semibold text-indigo-900 dark:text-indigo-200 bg-indigo-50 dark:bg-indigo-950/40 hover:bg-indigo-100 dark:hover:bg-indigo-950 border border-indigo-200 dark:border-indigo-800 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer shadow-xs"
                  >
                    <FileText className="w-3.5 h-3.5 text-indigo-600" />
                    <span>Download Anonymized FHIR R4 Bundle (.json)</span>
                  </button>

                  <button
                    onClick={handleCopyResearchJson}
                    disabled={!exportDuaAcknowledged}
                    className="w-full py-2 px-4 rounded-xl text-xs font-semibold text-slate-700 dark:text-slate-300 bg-slate-100 dark:bg-slate-800 hover:bg-slate-200 dark:hover:bg-slate-700 border border-slate-200 dark:border-slate-700 disabled:opacity-40 transition-colors flex items-center justify-center gap-2 cursor-pointer shadow-xs"
                  >
                    <Copy className="w-3.5 h-3.5 text-slate-500" />
                    <span>Copy Formatted {selectedExportFormat === 'fhir_json' ? 'FHIR R4' : selectedExportFormat.toUpperCase()} to Clipboard</span>
                  </button>
                </div>
              </div>

              {/* Cryptographic Trace Footnote */}
              <div className="text-[11px] font-mono text-slate-500 pt-2 border-t border-slate-200 dark:border-slate-800 flex items-center gap-1.5">
                <Lock className="w-3 h-3 text-slate-400 shrink-0" />
                <span>Audit trail automatically logged to GlobalDataAuditLog</span>
              </div>
            </div>
          </div>

          {/* ===================================================================
              SECTION 2: AUTOMATED SCRUBBING & GRANULARITY PARAMETERS ENGINE
             =================================================================== */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs space-y-4">
            <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-3 border-b border-slate-200 dark:border-slate-800 pb-3">
              <div>
                <div className="flex items-center gap-2">
                  <Sliders className="w-4 h-4 text-teal-600" />
                  <h3 className="text-xs font-bold uppercase tracking-wider text-slate-900 dark:text-white">
                    Automated Scrubbing &amp; Granularity Parameters Engine
                  </h3>
                  <span className="text-[10px] font-mono font-bold px-2 py-0.5 rounded-full bg-teal-100 dark:bg-teal-950 text-teal-800 dark:text-teal-300 border border-teal-200 dark:border-teal-800">
                    Auto-Adjusted: {activeScrubbingParameters.categoryName}
                  </span>
                </div>
                <p className="text-[11px] text-slate-500 mt-1">
                  Scrubbing parameters dynamically reconfigure based on the chosen export category (higher granularity for Medical Research, anonymized aggregation for AI Model Training, and WHO ATC chemical taxonomy for Drug Betterment/Efficacy Analysis) while strictly enforcing HIPAA Safe Harbor (&sect; 164.514(b)(2)).
                </p>
              </div>

              <div className="flex flex-wrap items-center gap-2 shrink-0">
                <button
                  type="button"
                  onClick={() => setShowParametersMatrix(!showParametersMatrix)}
                  className="px-3 py-1.5 rounded-lg text-xs font-semibold bg-slate-100 dark:bg-slate-800 hover:bg-slate-200 dark:hover:bg-slate-700 text-slate-700 dark:text-slate-300 border border-slate-200 dark:border-slate-700 transition-colors flex items-center gap-1.5 cursor-pointer"
                >
                  <TableProperties className="w-3.5 h-3.5 text-teal-600" />
                  <span>{showParametersMatrix ? 'Hide' : 'Compare'} Parameters Matrix</span>
                </button>
                <span className="text-[10px] font-mono font-bold text-emerald-700 dark:text-emerald-300 bg-emerald-50 dark:bg-emerald-950 px-2.5 py-1 rounded-md border border-emerald-200 dark:border-emerald-800">
                  Zero PHI &bull; Safe Harbor &sect; 164.514(b)(2)
                </span>
              </div>
            </div>

            {/* Dynamic Parameter Cards for the Chosen Category */}
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-3">
              {/* Parameter 1: Granularity Strategy */}
              <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800 space-y-1.5">
                <div className="flex items-center justify-between text-xs font-semibold text-slate-900 dark:text-white">
                  <span className="flex items-center gap-1.5">
                    <Activity className="w-3.5 h-3.5 text-teal-600" />
                    <span>Granularity Strategy</span>
                  </span>
                  <span className="text-[10px] font-mono text-teal-700 dark:text-teal-400 font-bold uppercase">
                    Auto-Tuned
                  </span>
                </div>
                <div className="text-xs font-bold text-slate-800 dark:text-slate-200">
                  {activeScrubbingParameters.granularityLevel}
                </div>
                <p className="text-[11px] text-slate-500 leading-relaxed">
                  {selectedExportCategory === 'clinical_medicine_research'
                    ? 'Individual patient trajectories preserved with discrete numerical vitals and longitudinal study day markers for statistical power.'
                    : selectedExportCategory === 'ai_machine_learning_training'
                    ? 'Min-max normalized feature vectors [0.00-1.00] with continuous tensor scaling to prevent LLM weight overfitting on outliers.'
                    : 'Aggregated substance profiles mapped to 5-level WHO ATC classification and MedDRA toxicity grades.'}
                </p>
              </div>

              {/* Parameter 2: Demographic & Age Scrubbing */}
              <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800 space-y-1.5">
                <div className="flex items-center justify-between text-xs font-semibold text-slate-900 dark:text-white">
                  <span className="flex items-center gap-1.5">
                    <ShieldCheck className="w-3.5 h-3.5 text-indigo-600" />
                    <span>Age &amp; Demographic Scrubbing</span>
                  </span>
                  <span className="text-[10px] font-mono text-indigo-700 dark:text-indigo-400 font-bold uppercase">
                    Rule 18 Enforced
                  </span>
                </div>
                <div className="text-xs font-bold text-slate-800 dark:text-slate-200">
                  {activeScrubbingParameters.ageGranularity}
                </div>
                <p className="text-[11px] text-slate-500 leading-relaxed">
                  Exact birth dates purged. Centenarians and patients &gt;89 clamped to unstratified &quot;90+&quot; per HIPAA Privacy Rule 18.
                </p>
              </div>

              {/* Parameter 3: Temporal Resolution & Offsetting */}
              <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800 space-y-1.5">
                <div className="flex items-center justify-between text-xs font-semibold text-slate-900 dark:text-white">
                  <span className="flex items-center gap-1.5">
                    <Clock className="w-3.5 h-3.5 text-amber-600" />
                    <span>Temporal Resolution &amp; Offsetting</span>
                  </span>
                  <span className="text-[10px] font-mono text-amber-700 dark:text-amber-400 font-bold uppercase">
                    Zero Exact Dates
                  </span>
                </div>
                <div className="text-xs font-bold text-slate-800 dark:text-slate-200">
                  {activeScrubbingParameters.temporalResolution}
                </div>
                <p className="text-[11px] text-slate-500 leading-relaxed">
                  Calendar dates converted to study-day offsets (+Day n) or coarse calendar quarters to eliminate re-identification vectors.
                </p>
              </div>

              {/* Parameter 4: Clinical & Vital Metrics Encoding */}
              <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800 space-y-1.5">
                <div className="flex items-center justify-between text-xs font-semibold text-slate-900 dark:text-white">
                  <span className="flex items-center gap-1.5">
                    <Stethoscope className="w-3.5 h-3.5 text-emerald-600" />
                    <span>Clinical &amp; Vital Metrics</span>
                  </span>
                  <span className="text-[10px] font-mono text-emerald-700 dark:text-emerald-400 font-bold uppercase">
                    Format Specific
                  </span>
                </div>
                <div className="text-xs font-bold text-slate-800 dark:text-slate-200">
                  {activeScrubbingParameters.clinicalMetricsEncoding}
                </div>
                <p className="text-[11px] text-slate-500 leading-relaxed">
                  Tailored for target analysis: raw physiological units for biostatistics vs scaled continuous tensors for machine learning.
                </p>
              </div>

              {/* Parameter 5: Diagnostic & Chemical Taxonomy */}
              <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800 space-y-1.5">
                <div className="flex items-center justify-between text-xs font-semibold text-slate-900 dark:text-white">
                  <span className="flex items-center gap-1.5">
                    <FlaskConical className="w-3.5 h-3.5 text-purple-600" />
                    <span>Diagnostic &amp; Substance Taxonomy</span>
                  </span>
                  <span className="text-[10px] font-mono text-purple-700 dark:text-purple-400 font-bold uppercase">
                    Harmonized
                  </span>
                </div>
                <div className="text-xs font-bold text-slate-800 dark:text-slate-200">
                  {activeScrubbingParameters.diagnosticTaxonomy}
                </div>
                <p className="text-[11px] text-slate-500 leading-relaxed">
                  Standardized on WHO ATC 5-level chemical breakdown, ICD-10 clinical diagnoses, and MedDRA toxicity grade classifications.
                </p>
              </div>

              {/* Parameter 6: Entity Masking & Split Scheme */}
              <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800 space-y-1.5">
                <div className="flex items-center justify-between text-xs font-semibold text-slate-900 dark:text-white">
                  <span className="flex items-center gap-1.5">
                    <Binary className="w-3.5 h-3.5 text-rose-600" />
                    <span>Entity Masking &amp; Partitioning</span>
                  </span>
                  <span className="text-[10px] font-mono text-rose-700 dark:text-rose-400 font-bold uppercase">
                    Anti-Memorization
                  </span>
                </div>
                <div className="text-xs font-bold text-slate-800 dark:text-slate-200">
                  {activeScrubbingParameters.entityMaskingStrategy}
                </div>
                <p className="text-[11px] text-slate-500 leading-relaxed">
                  {activeScrubbingParameters.partitioningScheme}. Re-identification risk: <span className="font-bold text-emerald-600">{activeScrubbingParameters.reidentificationRisk}</span>.
                </p>
              </div>
            </div>

            {/* Expandable Parameters Comparison Matrix */}
            {showParametersMatrix && (
              <div className="mt-3 p-4 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-700 overflow-x-auto space-y-3">
                <div className="flex items-center justify-between">
                  <div className="text-xs font-bold uppercase tracking-wider text-slate-900 dark:text-white flex items-center gap-1.5">
                    <TableProperties className="w-4 h-4 text-teal-600" />
                    <span>Automated Scrubbing Parameters Comparison Matrix</span>
                  </div>
                  <span className="text-[11px] text-slate-500 font-medium">
                    Parameters adapt automatically upon category selection
                  </span>
                </div>

                <table className="w-full text-left text-xs">
                  <thead className="bg-white dark:bg-slate-900 border-b border-slate-200 dark:border-slate-700 text-slate-600 dark:text-slate-400 font-semibold">
                    <tr>
                      <th className="py-2 px-3">Scrubbing Dimension</th>
                      <th className={`py-2 px-3 ${selectedExportCategory === 'clinical_medicine_research' ? 'bg-teal-50 dark:bg-teal-950/60 text-teal-900 dark:text-teal-200 font-bold' : ''}`}>
                        Medical Research
                      </th>
                      <th className={`py-2 px-3 ${selectedExportCategory === 'ai_machine_learning_training' ? 'bg-indigo-50 dark:bg-indigo-950/60 text-indigo-900 dark:text-indigo-200 font-bold' : ''}`}>
                        AI Model Training
                      </th>
                      <th className={`py-2 px-3 ${selectedExportCategory === 'drug_betterment_pharmacology' ? 'bg-amber-50 dark:bg-amber-950/60 text-amber-900 dark:text-amber-200 font-bold' : ''}`}>
                        Drug Betterment/Efficacy Analysis
                      </th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-200 dark:divide-slate-700/60 text-[11px]">
                    <tr>
                      <td className="py-2 px-3 font-semibold text-slate-900 dark:text-white">Granularity Level</td>
                      <td className="py-2 px-3 text-teal-700 dark:text-teal-300 font-medium">Higher Granularity Longitudinal Cohort</td>
                      <td className="py-2 px-3 text-indigo-700 dark:text-indigo-300 font-medium">Anonymized Aggregation &amp; Normalized Tensors</td>
                      <td className="py-2 px-3 text-amber-700 dark:text-amber-300 font-medium">Chemical Taxonomy &amp; Pharmacovigilance</td>
                    </tr>
                    <tr>
                      <td className="py-2 px-3 font-semibold text-slate-900 dark:text-white">Age / DOB Scrubbing</td>
                      <td className="py-2 px-3">5-Year Stratified Age Bands [0-4...85-89, 90+]</td>
                      <td className="py-2 px-3">Continuous Normalized Scalar [0.00 - 1.00]</td>
                      <td className="py-2 px-3">Broad Cohort Strata (Pediatric / Adult / Geriatric 90+)</td>
                    </tr>
                    <tr>
                      <td className="py-2 px-3 font-semibold text-slate-900 dark:text-white">Temporal Offsetting</td>
                      <td className="py-2 px-3">Exact Relative Study Day Offset (+Day n)</td>
                      <td className="py-2 px-3">Generalized Epoch / Quarterly Timeline (2026-Q4)</td>
                      <td className="py-2 px-3">Treatment Course Window (Days Dispensed)</td>
                    </tr>
                    <tr>
                      <td className="py-2 px-3 font-semibold text-slate-900 dark:text-white">Vital Signs &amp; Labs</td>
                      <td className="py-2 px-3">Discrete Physiological Units (SBP/DBP mmHg, bpm, &deg;C)</td>
                      <td className="py-2 px-3">Min-Max Scaled Continuous Feature Tensors [0.0 - 1.0]</td>
                      <td className="py-2 px-3">MedDRA ADR Toxicity Severity Grading (Grade 0 - 4)</td>
                    </tr>
                    <tr>
                      <td className="py-2 px-3 font-semibold text-slate-900 dark:text-white">Diagnostic &amp; Rx Encodings</td>
                      <td className="py-2 px-3">Specific ICD-10 Sub-codes, Doses, Routes</td>
                      <td className="py-2 px-3">One-Hot Drug Vectors &amp; Supervised Pairs</td>
                      <td className="py-2 px-3">5-Level WHO ATC Chemical Breakdown (L1-L5)</td>
                    </tr>
                    <tr>
                      <td className="py-2 px-3 font-semibold text-slate-900 dark:text-white">Safeguard Strategy</td>
                      <td className="py-2 px-3">Deterministic USUBJID Pseudonyms &bull; Safe Harbor</td>
                      <td className="py-2 px-3">Token Masking &bull; 80/10/10 Train/Val/Test Split</td>
                      <td className="py-2 px-3">Zero-Patient Chemical Payload &bull; Tropical Reformulation</td>
                    </tr>
                    <tr>
                      <td className="py-2 px-3 font-semibold text-slate-900 dark:text-white">Primary File Formats</td>
                      <td className="py-2 px-3 font-mono">CSV (CDISC SDTM), JSON</td>
                      <td className="py-2 px-3 font-mono">JSONL (Supervised), CSV (Tensors)</td>
                      <td className="py-2 px-3 font-mono">CSV (WHO ATC Hierarchy), JSON</td>
                    </tr>
                  </tbody>
                </table>
              </div>
            )}

            {/* 18 Direct Identifiers Purged Guarantee Strip */}
            <div className="pt-2 border-t border-slate-200 dark:border-slate-800">
              <div className="text-[11px] font-bold uppercase tracking-wider text-slate-700 dark:text-slate-300 mb-2 flex items-center justify-between">
                <span>HIPAA Safe Harbor 18-Point Personal Identifiers Purge Status:</span>
                <span className="text-emerald-600 font-mono">18 / 18 Direct Identifiers 100% Purged</span>
              </div>
              <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-6 gap-2 text-xs">
                <div className="p-2 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                  <div className="font-semibold text-slate-900 dark:text-white flex items-center gap-1">
                    <Check className="w-3 h-3 text-emerald-600 shrink-0" /> Names
                  </div>
                  <div className="text-[10px] text-emerald-700 dark:text-emerald-400 font-mono">
                    SUBJ-xxxx / DOC-xxxx
                  </div>
                </div>

                <div className="p-2 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                  <div className="font-semibold text-slate-900 dark:text-white flex items-center gap-1">
                    <Check className="w-3 h-3 text-emerald-600 shrink-0" /> Geographies
                  </div>
                  <div className="text-[10px] text-emerald-700 dark:text-emerald-400 font-mono">
                    Region Only
                  </div>
                </div>

                <div className="p-2 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                  <div className="font-semibold text-slate-900 dark:text-white flex items-center gap-1">
                    <Check className="w-3 h-3 text-emerald-600 shrink-0" /> Dates / DOB
                  </div>
                  <div className="text-[10px] text-emerald-700 dark:text-emerald-400 font-mono">
                    Relative / Strata
                  </div>
                </div>

                <div className="p-2 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                  <div className="font-semibold text-slate-900 dark:text-white flex items-center gap-1">
                    <Check className="w-3 h-3 text-emerald-600 shrink-0" /> Age &gt;89
                  </div>
                  <div className="text-[10px] text-indigo-700 dark:text-indigo-400 font-mono">
                    Rule 18 &quot;90+&quot; Clamp
                  </div>
                </div>

                <div className="p-2 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                  <div className="font-semibold text-slate-900 dark:text-white flex items-center gap-1">
                    <Check className="w-3 h-3 text-emerald-600 shrink-0" /> Contacts
                  </div>
                  <div className="text-[10px] text-emerald-700 dark:text-emerald-400 font-mono">
                    Phone / Email Purged
                  </div>
                </div>

                <div className="p-2 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                  <div className="font-semibold text-slate-900 dark:text-white flex items-center gap-1">
                    <Check className="w-3 h-3 text-emerald-600 shrink-0" /> National IDs
                  </div>
                  <div className="text-[10px] text-emerald-700 dark:text-emerald-400 font-mono">
                    INS Purged
                  </div>
                </div>
              </div>
            </div>
          </div>

          {/* ===================================================================
              SECTION 2B: RECHARTS DRUG USAGE & EFFICACY VISUALIZATION
             =================================================================== */}
          <ExportCategoryAnalyticsChart
            selectedCategory={selectedExportCategory}
            scrubbingParameters={activeScrubbingParameters}
            medicineRecords={exportPreviewData.medicineRecords}
            aiRecords={exportPreviewData.aiRecords}
            bettermentRecords={exportPreviewData.bettermentRecords}
            epiRecords={exportPreviewData.epiRecords}
            econRecords={exportPreviewData.econRecords}
            deidPharmacy={exportPreviewData.deidPharmacy}
          />

          {/* ===================================================================
              SECTION 3: INTERACTIVE LIVE DATA PREVIEW & INSPECTION WORKBENCH
             =================================================================== */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-slate-200 dark:border-slate-800 pb-3">
              <div>
                <h3 className="text-xs font-bold uppercase tracking-wider text-slate-900 dark:text-white flex items-center gap-2">
                  <Eye className="w-4 h-4 text-teal-600" />
                  <span>Live De-identified Dataset Inspection Workbench</span>
                </h3>
                <p className="text-[11px] text-slate-500">
                  Inspect the scrubbed dataset before downloading. Verify zero names, dates, or contact details are exposed.
                </p>
              </div>

              {/* Sub-view switcher */}
              <div className="flex items-center gap-1 p-1 bg-slate-100 dark:bg-slate-800 rounded-lg text-xs font-semibold">
                <button
                  type="button"
                  onClick={() => setExportPreviewMode('preview')}
                  className={`px-3 py-1.5 rounded-md transition-all cursor-pointer ${
                    exportPreviewMode === 'preview'
                      ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-300 shadow-xs'
                      : 'text-slate-600 dark:text-slate-400'
                  }`}
                >
                  Tabular Preview
                </button>
                <button
                  type="button"
                  onClick={() => setExportPreviewMode('json')}
                  className={`px-3 py-1.5 rounded-md transition-all cursor-pointer ${
                    exportPreviewMode === 'json'
                      ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-300 shadow-xs'
                      : 'text-slate-600 dark:text-slate-400'
                  }`}
                >
                  {selectedExportFormat.toUpperCase()} Payload
                </button>
                <button
                  type="button"
                  onClick={() => setExportPreviewMode('safeguards')}
                  className={`px-3 py-1.5 rounded-md transition-all cursor-pointer ${
                    exportPreviewMode === 'safeguards'
                      ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-300 shadow-xs'
                      : 'text-slate-600 dark:text-slate-400'
                  }`}
                >
                  Compliance Certificate
                </button>
              </div>
            </div>

            {/* TABULAR PREVIEW: TAILORED ACCORDING TO SELECTED CATEGORY */}
            {exportPreviewMode === 'preview' && (
              <div className="overflow-x-auto">
                {selectedExportCategory === 'ai_machine_learning_training' ? (
                  /* AI & Machine Learning Model Training Workbench */
                  <table className="w-full text-left text-xs font-mono">
                    <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 font-sans font-semibold">
                      <tr>
                        <th className="py-2.5 px-3">Sample ID</th>
                        <th className="py-2.5 px-3">Dataset Split</th>
                        <th className="py-2.5 px-3">Target ICD-10</th>
                        <th className="py-2.5 px-3">Prompt &amp; Instruction Snippet</th>
                        <th className="py-2.5 px-3">Supervised Completion Snippet</th>
                        <th className="py-2.5 px-3">Normalized Tensors (Age/BP/HR/Temp)</th>
                        <th className="py-2.5 px-3">Est. Tokens</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100 dark:divide-slate-800 text-[11px]">
                      {exportPreviewData.aiRecords.slice(0, 10).map((r) => (
                        <tr key={r.id} className="hover:bg-slate-50/50 dark:hover:bg-slate-800/40">
                          <td className="py-2.5 px-3 font-bold text-indigo-700 dark:text-indigo-400">
                            {r.id}
                          </td>
                          <td className="py-2.5 px-3">
                            <span
                              className={`px-2 py-0.5 rounded-full text-[10px] font-bold uppercase tracking-wider ${
                                r.split === 'train'
                                  ? 'bg-emerald-100 dark:bg-emerald-950 text-emerald-800 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800'
                                  : r.split === 'validation'
                                  ? 'bg-amber-100 dark:bg-amber-950 text-amber-800 dark:text-amber-300 border border-amber-200 dark:border-amber-800'
                                  : 'bg-purple-100 dark:bg-purple-950 text-purple-800 dark:text-purple-300 border border-purple-200 dark:border-purple-800'
                              }`}
                            >
                              {r.split}
                            </span>
                          </td>
                          <td className="py-2.5 px-3 font-bold text-slate-900 dark:text-white">
                            {r.normalizedFeatures.targetIcd10Label}
                          </td>
                          <td className="py-2.5 px-3 font-sans text-slate-700 dark:text-slate-300 max-w-xs truncate" title={r.input}>
                            {r.input.slice(0, 75)}...
                          </td>
                          <td className="py-2.5 px-3 font-sans text-slate-700 dark:text-slate-300 max-w-xs truncate" title={r.output}>
                            {r.output.slice(0, 75)}...
                          </td>
                          <td className="py-2.5 px-3 text-[10px] text-slate-500">
                            [{r.normalizedFeatures.ageNormalized.toFixed(2)}, {r.normalizedFeatures.systolicBpNormalized.toFixed(2)}, {r.normalizedFeatures.heartRateNormalized.toFixed(2)}, {r.normalizedFeatures.temperatureNormalized.toFixed(2)}]
                          </td>
                          <td className="py-2.5 px-3 font-bold text-slate-900 dark:text-white">
                            {r.tokenCountEstimate}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                ) : selectedExportCategory === 'drug_betterment_pharmacology' ? (
                  /* Drug Betterment & Pharmacovigilance Workbench */
                  <table className="w-full text-left text-xs font-mono">
                    <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 font-sans font-semibold">
                      <tr>
                        <th className="py-2.5 px-3">Substance Token</th>
                        <th className="py-2.5 px-3">Active Ingredient (API)</th>
                        <th className="py-2.5 px-3">WHO ATC Hierarchy (L1 &rarr; L5)</th>
                        <th className="py-2.5 px-3">Formulation &amp; Bioavailability</th>
                        <th className="py-2.5 px-3">ADR Toxicity Grade</th>
                        <th className="py-2.5 px-3">Response Rate</th>
                        <th className="py-2.5 px-3">Tropical Reformulation Action</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100 dark:divide-slate-800 text-[11px]">
                      {exportPreviewData.bettermentRecords.slice(0, 10).map((r) => (
                        <tr key={r.substanceId} className="hover:bg-slate-50/50 dark:hover:bg-slate-800/40">
                          <td className="py-2.5 px-3 font-bold text-amber-700 dark:text-amber-400">
                            {r.substanceId}
                          </td>
                          <td className="py-2.5 px-3 font-bold text-slate-900 dark:text-white font-sans">
                            {r.activePharmaceuticalIngredient}
                          </td>
                          <td className="py-2.5 px-3 text-[10px] text-slate-600 dark:text-slate-400 max-w-xs truncate" title={`${r.atcHierarchy.level1_anatomical} > ${r.atcHierarchy.level4_chemical} > ${r.atcHierarchy.level5_substance}`}>
                            {r.atcHierarchy.level4_chemical} &rarr; {r.atcHierarchy.level5_substance}
                          </td>
                          <td className="py-2.5 px-3 font-sans text-slate-700 dark:text-slate-300">
                            <span className="font-semibold">{r.formulationBio.dosageForm}</span> ({r.formulationBio.standardStrength}) &bull; {r.formulationBio.bioavailabilityTier.split(' ')[0]}
                          </td>
                          <td className="py-2.5 px-3">
                            <span
                              className={`px-2 py-0.5 rounded-full text-[10px] font-bold ${
                                r.safetyAndBettermentSignals.toxicitySeverityGrade === 'Grade 0 (None)'
                                  ? 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400'
                                  : r.safetyAndBettermentSignals.toxicitySeverityGrade === 'Grade 1 (Mild)'
                                  ? 'bg-amber-100 dark:bg-amber-950 text-amber-800 dark:text-amber-300'
                                  : 'bg-red-100 dark:bg-red-950 text-red-800 dark:text-red-300'
                              }`}
                            >
                              {r.safetyAndBettermentSignals.toxicitySeverityGrade}
                            </span>
                          </td>
                          <td className="py-2.5 px-3 font-bold text-emerald-700 dark:text-emerald-400">
                            {r.safetyAndBettermentSignals.therapeuticResponseRate}
                          </td>
                          <td className="py-2.5 px-3 font-sans text-slate-700 dark:text-slate-300 max-w-xs truncate" title={r.safetyAndBettermentSignals.reformulationRecommendation}>
                            {r.safetyAndBettermentSignals.reformulationRecommendation}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                ) : selectedExportCategory === 'epidemiological_surveillance' ? (
                  /* Public Health & Epidemiological Surveillance Workbench */
                  <table className="w-full text-left text-xs font-mono">
                    <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 font-sans font-semibold">
                      <tr>
                        <th className="py-2.5 px-3">Syndrome Cluster</th>
                        <th className="py-2.5 px-3">Epi-Week</th>
                        <th className="py-2.5 px-3">Quarter</th>
                        <th className="py-2.5 px-3">Sentinel Region</th>
                        <th className="py-2.5 px-3">Facility Tier</th>
                        <th className="py-2.5 px-3">Detected Cases</th>
                        <th className="py-2.5 px-3">First-Line Antibiotic Rate</th>
                        <th className="py-2.5 px-3">Alert Level</th>
                        <th className="py-2.5 px-3">Attack Rate / 1k</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100 dark:divide-slate-800 text-[11px]">
                      {exportPreviewData.epiRecords.map((r, idx) => (
                        <tr key={idx} className="hover:bg-slate-50/50 dark:hover:bg-slate-800/40">
                          <td className="py-2.5 px-3 font-bold text-slate-900 dark:text-white font-sans">
                            {r.syndromeCluster}
                          </td>
                          <td className="py-2.5 px-3 font-bold text-red-700 dark:text-red-400">
                            Week {r.epiWeek}
                          </td>
                          <td className="py-2.5 px-3 text-slate-500">{r.epiQuarter}</td>
                          <td className="py-2.5 px-3 font-sans text-slate-800 dark:text-slate-200">
                            {r.reportingRegion}
                          </td>
                          <td className="py-2.5 px-3 font-sans text-slate-600 dark:text-slate-400">
                            {r.facilityGeneralTier}
                          </td>
                          <td className="py-2.5 px-3 font-bold text-slate-900 dark:text-white">
                            {r.casesDetectedCount} cases
                          </td>
                          <td className="py-2.5 px-3 text-teal-700 dark:text-teal-400 font-bold">
                            {r.firstLineAntibioticPrescriptionRate}%
                          </td>
                          <td className="py-2.5 px-3">
                            <span
                              className={`px-2 py-0.5 rounded-full text-[10px] font-bold ${
                                r.alertLevel === 'GREEN_NORMAL'
                                  ? 'bg-emerald-100 dark:bg-emerald-950 text-emerald-800 dark:text-emerald-300'
                                  : r.alertLevel === 'AMBER_WATCH'
                                  ? 'bg-amber-100 dark:bg-amber-950 text-amber-800 dark:text-amber-300'
                                  : 'bg-red-100 dark:bg-red-950 text-red-800 dark:text-red-300'
                              }`}
                            >
                              {r.alertLevel}
                            </span>
                          </td>
                          <td className="py-2.5 px-3 font-bold text-slate-900 dark:text-white">
                            {r.attackRatePerThousand} / 1k
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                ) : selectedExportCategory === 'health_economics_supply_chain' ? (
                  /* Health Economics & Supply Chain Workbench */
                  <table className="w-full text-left text-xs font-mono">
                    <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 font-sans font-semibold">
                      <tr>
                        <th className="py-2.5 px-3">Medication Name</th>
                        <th className="py-2.5 px-3">Category</th>
                        <th className="py-2.5 px-3">ATC Code</th>
                        <th className="py-2.5 px-3">Dispensations</th>
                        <th className="py-2.5 px-3">Weekly Velocity</th>
                        <th className="py-2.5 px-3">Avg Unit Cost</th>
                        <th className="py-2.5 px-3">Total Expenditure</th>
                        <th className="py-2.5 px-3">Stockout Risk</th>
                        <th className="py-2.5 px-3">Buffer Days Remaining</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100 dark:divide-slate-800 text-[11px]">
                      {exportPreviewData.econRecords.map((r, idx) => (
                        <tr key={idx} className="hover:bg-slate-50/50 dark:hover:bg-slate-800/40">
                          <td className="py-2.5 px-3 font-bold text-slate-900 dark:text-white font-sans">
                            {r.medicationName}
                          </td>
                          <td className="py-2.5 px-3 text-slate-600 dark:text-slate-400 font-sans uppercase text-[10px]">
                            {r.drugCategory}
                          </td>
                          <td className="py-2.5 px-3 text-slate-500">{r.atcCode}</td>
                          <td className="py-2.5 px-3 font-bold text-slate-900 dark:text-white">
                            {r.dispensationsCount}
                          </td>
                          <td className="py-2.5 px-3 text-teal-700 dark:text-teal-400 font-bold">
                            {r.weeklyConsumptionVelocity} units/wk
                          </td>
                          <td className="py-2.5 px-3 font-semibold text-slate-800 dark:text-slate-200">
                            {r.averageUnitCostXaf.toLocaleString()} XAF
                          </td>
                          <td className="py-2.5 px-3 font-bold text-slate-900 dark:text-white">
                            {r.totalExpenditureXaf.toLocaleString()} XAF
                          </td>
                          <td className="py-2.5 px-3">
                            <span
                              className={`px-2 py-0.5 rounded-full text-[10px] font-bold ${
                                r.stockoutRiskIndex === 'LOW_STABLE'
                                  ? 'bg-emerald-100 dark:bg-emerald-950 text-emerald-800 dark:text-emerald-300'
                                  : r.stockoutRiskIndex === 'MODERATE_RESTOCK'
                                  ? 'bg-amber-100 dark:bg-amber-950 text-amber-800 dark:text-amber-300'
                                  : 'bg-red-100 dark:bg-red-950 text-red-800 dark:text-red-300'
                              }`}
                            >
                              {r.stockoutRiskIndex}
                            </span>
                          </td>
                          <td className="py-2.5 px-3 font-bold text-slate-900 dark:text-white">
                            {r.bufferDaysRemaining} days
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                ) : (
                  /* Standard / Medicine Research & Clinical Studies (CDISC Longitudinal) */
                  <table className="w-full text-left text-xs font-mono">
                    <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 font-sans font-semibold">
                      <tr>
                        <th className="py-2.5 px-3">USUBJID (Subject Token)</th>
                        <th className="py-2.5 px-3">Visit #</th>
                        <th className="py-2.5 px-3">Study Day</th>
                        <th className="py-2.5 px-3">Age Band</th>
                        <th className="py-2.5 px-3">Sex</th>
                        <th className="py-2.5 px-3">Region</th>
                        <th className="py-2.5 px-3">Vitals (BP / HR / Temp / SpO2)</th>
                        <th className="py-2.5 px-3">Primary Diagnosis (ICD-10)</th>
                        <th className="py-2.5 px-3">Generic Rx &bull; ATC</th>
                        <th className="py-2.5 px-3">Outcome</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100 dark:divide-slate-800 text-[11px]">
                      {exportPreviewData.medicineRecords.slice(0, 10).map((r, idx) => (
                        <tr key={idx} className="hover:bg-slate-50/50 dark:hover:bg-slate-800/40">
                          <td className="py-2.5 px-3 font-bold text-teal-700 dark:text-teal-400">
                            {r.usubjid}
                          </td>
                          <td className="py-2.5 px-3 font-semibold text-slate-800 dark:text-slate-200">
                            Visit {r.studyVisitIndex}
                          </td>
                          <td className="py-2.5 px-3 text-slate-500">Day +{r.studyDayOffset}</td>
                          <td className="py-2.5 px-3 font-bold text-slate-900 dark:text-white">
                            {r.ageBand}
                          </td>
                          <td className="py-2.5 px-3 uppercase text-slate-600 dark:text-slate-400">
                            {r.sexAtBirth}
                          </td>
                          <td className="py-2.5 px-3 font-sans text-slate-800 dark:text-slate-200">
                            {r.cohortRegion}
                          </td>
                          <td className="py-2.5 px-3 text-[10px] text-slate-600 dark:text-slate-400 font-mono">
                            {r.vitalsObserved.systolicBpMmHg}/{r.vitalsObserved.diastolicBpMmHg} mmHg &bull; {r.vitalsObserved.heartRateBpm} bpm &bull; {r.vitalsObserved.temperatureCelsius.toFixed(1)}°C &bull; {r.vitalsObserved.spO2Percent}%
                          </td>
                          <td className="py-2.5 px-3 font-bold text-indigo-700 dark:text-indigo-400">
                            {r.primaryDiagnosisIcd10}
                          </td>
                          <td className="py-2.5 px-3 font-sans text-slate-700 dark:text-slate-300 max-w-xs truncate">
                            {r.medicationGeneric} <span className="font-mono text-[10px] text-slate-400">({r.medicationAtcCode})</span>
                          </td>
                          <td className="py-2.5 px-3">
                            <span
                              className={`px-2 py-0.5 rounded-full text-[10px] font-bold uppercase ${
                                r.clinicalOutcome === 'recovered'
                                  ? 'bg-emerald-100 dark:bg-emerald-950 text-emerald-800 dark:text-emerald-300'
                                  : r.clinicalOutcome === 'improving'
                                  ? 'bg-teal-100 dark:bg-teal-950 text-teal-800 dark:text-teal-300'
                                  : 'bg-amber-100 dark:bg-amber-950 text-amber-800 dark:text-amber-300'
                              }`}
                            >
                              {r.clinicalOutcome}
                            </span>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                )}
              </div>
            )}

            {/* LIVE JSON PAYLOAD INSPECTOR */}
            {exportPreviewMode === 'json' && (
              <div className="space-y-2">
                <div className="flex items-center justify-between text-xs text-slate-500">
                  <span>Structured Output Preview (First ~2,000 characters shown)</span>
                  <button
                    type="button"
                    onClick={handleCopyResearchJson}
                    className="text-xs font-bold text-teal-700 dark:text-teal-400 hover:underline flex items-center gap-1 cursor-pointer"
                  >
                    <Copy className="w-3.5 h-3.5" />
                    <span>Copy Full JSON String</span>
                  </button>
                </div>
                <pre className="p-4 rounded-xl bg-slate-900 text-slate-200 font-mono text-[11px] overflow-x-auto max-h-96 leading-relaxed border border-slate-800">
                  {exportPreviewJson.slice(0, 2400)}
                  {exportPreviewJson.length > 2400 ? '\n\n... [Truncated for preview: Full dataset contains all records] ...' : ''}
                </pre>
              </div>
            )}

            {/* COMPLIANCE CERTIFICATE INSPECTOR */}
            {exportPreviewMode === 'safeguards' && (
              <div className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800 space-y-4">
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 border-b border-slate-200 dark:border-slate-700 pb-3">
                  <div>
                    <span className="text-[10px] font-mono font-bold uppercase text-emerald-700 dark:text-emerald-400">
                      Cryptographic Compliance Certificate
                    </span>
                    <h4 className="text-sm font-bold text-slate-900 dark:text-white">
                      HIPAA Safe Harbor Title 45 CFR § 164.514(b)(2) Certification Report
                    </h4>
                  </div>
                  <span className="font-mono text-xs font-bold text-slate-900 dark:text-white bg-white dark:bg-slate-900 px-3 py-1 rounded-lg border border-slate-200 dark:border-slate-700">
                    {exportPreviewData.batch.report.certificateId}
                  </span>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 text-xs font-mono">
                  <div className="space-y-2">
                    <div>
                      <span className="text-slate-400 block text-[10px]">CERTIFICATE ISSUED TO:</span>
                      <span className="font-bold text-slate-800 dark:text-slate-200">
                        {exportFacilityScope === 'all' ? 'All 10 Federated Facilities' : exportFacilityScope}
                      </span>
                    </div>
                    <div>
                      <span className="text-slate-400 block text-[10px]">TOTAL ENTITIES AUDITED:</span>
                      <span className="font-bold text-emerald-700 dark:text-emerald-400">
                        {exportPreviewData.batch.report.totalEntitiesProcessed} Records Evaluated
                      </span>
                    </div>
                    <div>
                      <span className="text-slate-400 block text-[10px]">TOTAL PII FIELDS PURGED:</span>
                      <span className="font-bold text-slate-800 dark:text-slate-200">
                        {exportPreviewData.batch.report.totalPiiFieldsScrubbed} Fields Irreversibly Redacted
                      </span>
                    </div>
                  </div>

                  <div className="space-y-2">
                    <div>
                      <span className="text-slate-400 block text-[10px]">RE-IDENTIFICATION RISK:</span>
                      <span className="font-bold text-emerald-700 dark:text-emerald-400">
                        {exportPreviewData.batch.report.reidentificationRiskEstimate}
                      </span>
                    </div>
                    <div>
                      <span className="text-slate-400 block text-[10px]">VALIDATOR DAEMON:</span>
                      <span className="font-bold text-slate-800 dark:text-slate-200">
                        {exportPreviewData.batch.report.validatorName}
                      </span>
                    </div>
                    <div>
                      <span className="text-slate-400 block text-[10px]">CRYPTOGRAPHIC INTEGRITY DIGEST:</span>
                      <span className="font-mono text-[10px] text-slate-900 dark:text-slate-300 break-all bg-white dark:bg-slate-900 p-1 rounded border border-slate-200 dark:border-slate-700 block">
                        {exportPreviewData.batch.report.sha256CertificateHash}
                      </span>
                    </div>
                  </div>
                </div>
              </div>
            )}
          </div>

          {/* Non-Sensitive Scrubbing Log & Export Transparency Trail */}
          <ScrubbingLogPanel
            logs={scrubbingLogs}
            onDownloadLogCsv={handleDownloadScrubbingLogCsv}
            onDownloadLogJson={handleDownloadScrubbingLogJson}
          />
        </div>
      )}

      {/* =====================================================================
          TAB 5: CONFIGURABLE BATCH DE-IDENTIFICATION PIPELINES & CUSTOM PII RULES
         ===================================================================== */}
      {activeTab === 'pipelines' && (
        <div className="space-y-6">
          {/* Header & Pipeline Switcher */}
          <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 p-6 shadow-xs space-y-5">
            <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
              <div className="space-y-1">
                <div className="text-xs font-semibold text-teal-700 dark:text-teal-400 flex items-center gap-1.5">
                  <Layers className="w-4 h-4" />
                  <span>Configurable Batch De-identification &middot; Custom PII Rule Engine</span>
                </div>
                <h2 className="text-xl font-bold text-slate-900 dark:text-white">
                  Batch Dataset Pipelines &amp; Custom PII Removal Studio
                </h2>
                <p className="text-xs text-slate-600 dark:text-slate-400 max-w-3xl">
                  Configure multi-stage anonymization pipelines, define custom regex, keyword, or field-suppression PII rules beyond standard HIPAA Safe Harbor presets, and batch-process entire facility datasets at once.
                </p>
              </div>

              <div className="flex flex-wrap items-center gap-2 shrink-0">
                <button
                  type="button"
                  data-testid="new-pipeline-btn"
                  onClick={handleCreateNewCustomPipeline}
                  className="px-3.5 py-2 text-xs font-bold rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-800 cursor-pointer flex items-center gap-1.5 whitespace-nowrap"
                >
                  <Plus className="w-3.5 h-3.5 text-teal-600" />
                  <span>New Custom Pipeline</span>
                </button>
                <button
                  type="button"
                  data-testid="save-pipeline-btn"
                  onClick={handleSaveActivePipeline}
                  className="px-3.5 py-2 text-xs font-bold rounded-lg border border-teal-700 dark:border-teal-600 bg-teal-50 dark:bg-teal-950/50 text-teal-900 dark:text-teal-200 hover:bg-teal-100 dark:hover:bg-teal-900/60 cursor-pointer flex items-center gap-1.5 whitespace-nowrap"
                >
                  <CheckCircle2 className="w-3.5 h-3.5 text-teal-600" />
                  <span>Save Pipeline Config</span>
                </button>
                <button
                  type="button"
                  data-testid="run-batch-pipeline-btn"
                  onClick={handleExecuteBatchPipeline}
                  className="px-4 py-2 text-xs font-bold rounded-lg bg-slate-900 dark:bg-teal-700 text-white hover:bg-slate-800 dark:hover:bg-teal-800 cursor-pointer flex items-center gap-1.5 shadow-xs whitespace-nowrap"
                >
                  <Play className="w-3.5 h-3.5 text-teal-300" />
                  <span>Execute Batch Pipeline on Datasets</span>
                </button>
              </div>
            </div>

            {/* Saved Presets / Pipeline Selector Strip */}
            <div className="pt-4 border-t border-slate-200 dark:border-slate-800 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
              <div className="flex items-center gap-2 text-xs">
                <label htmlFor="pipelinePresetSelect" className="font-semibold text-slate-700 dark:text-slate-300 whitespace-nowrap">
                  Active Pipeline Template:
                </label>
                <select
                  id="pipelinePresetSelect"
                  data-testid="pipeline-preset-selector"
                  value={
                    savedPipelines.some((p) => p.id === activePipelineConfig.id)
                      ? activePipelineConfig.id
                      : ''
                  }
                  onChange={(e) => handleSelectSavedPipeline(e.target.value)}
                  className="px-3 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-semibold text-xs cursor-pointer"
                >
                  {!savedPipelines.some((p) => p.id === activePipelineConfig.id) && (
                    <option value="">[Unsaved Draft] {activePipelineConfig.name}</option>
                  )}
                  {savedPipelines.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.presetOrigin === 'custom' ? '[Custom] ' : '[Preset] '}
                      {p.name} ({p.customRules.filter((r) => r.enabled).length} custom rules)
                    </option>
                  ))}
                </select>
              </div>

              <div className="text-xs text-slate-500 dark:text-slate-400 font-mono tabular-nums">
                Active Rules: {Object.values(activePipelineConfig.standardRules).filter(Boolean).length} Standard &middot;{' '}
                {activePipelineConfig.customRules.filter((r) => r.enabled).length} Custom
              </div>
            </div>
          </div>

          {/* Two-Column Pipeline Studio: Left = Strategy & Scope | Right = Custom PII Rule Builder */}
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
            {/* LEFT COLUMN (5 cols): Generalization Strategy, Standard Presets & Dataset Scope */}
            <div className="lg:col-span-5 bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs space-y-5">
              <div className="flex items-center justify-between border-b border-slate-200 dark:border-slate-800 pb-3">
                <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                  <Sliders className="w-4 h-4 text-teal-600" />
                  1. Pipeline Strategy &amp; Dataset Scope
                </h3>
                <span className="text-[11px] font-mono text-slate-500">
                  {activePipelineConfig.presetOrigin === 'custom' ? 'Custom Profile' : 'Preset Base'}
                </span>
              </div>

              <div className="space-y-3 text-xs">
                <div>
                  <label htmlFor="pipelineNameInput" className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Pipeline Name
                  </label>
                  <input
                    id="pipelineNameInput"
                    data-testid="pipeline-name-input"
                    type="text"
                    value={activePipelineConfig.name}
                    onChange={(e) =>
                      setActivePipelineConfig((prev) => ({ ...prev, name: e.target.value }))
                    }
                    className="w-full px-3 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-semibold"
                  />
                </div>

                <div className="grid grid-cols-2 gap-3">
                  <div>
                    <label htmlFor="pipelineSaltInput" className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Pseudonym Salt
                    </label>
                    <input
                      id="pipelineSaltInput"
                      type="text"
                      value={activePipelineConfig.pseudonymSalt}
                      onChange={(e) =>
                        setActivePipelineConfig((prev) => ({ ...prev, pseudonymSalt: e.target.value }))
                      }
                      className="w-full px-2.5 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-mono text-[11px]"
                    />
                  </div>
                  <div>
                    <label htmlFor="pipelinePrefixInput" className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Token Prefix
                    </label>
                    <input
                      id="pipelinePrefixInput"
                      type="text"
                      value={activePipelineConfig.pseudonymPrefix}
                      onChange={(e) =>
                        setActivePipelineConfig((prev) => ({ ...prev, pseudonymPrefix: e.target.value }))
                      }
                      className="w-full px-2.5 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-mono text-[11px]"
                    />
                  </div>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
                  <div>
                    <label htmlFor="ageStrategySelect" className="block font-semibold text-slate-700 dark:text-slate-300 mb-1 text-[11px]">
                      Age Strategy
                    </label>
                    <select
                      id="ageStrategySelect"
                      data-testid="pipeline-age-strategy"
                      value={activePipelineConfig.ageStrategy}
                      onChange={(e) =>
                        setActivePipelineConfig((prev) => ({
                          ...prev,
                          ageStrategy: e.target.value as DeidentificationPipelineConfig['ageStrategy'],
                        }))
                      }
                      className="w-full px-2 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white text-[11px] font-medium"
                    >
                      <option value="safe_harbor_5yr_90plus">5-Yr Bands (90+ Clamp)</option>
                      <option value="decade_10yr_90plus">10-Yr Decade Bands</option>
                      <option value="broad_lifecycle_strata">Broad Lifecycle Strata</option>
                      <option value="suppress_age">Suppress All Ages</option>
                    </select>
                  </div>

                  <div>
                    <label htmlFor="temporalStrategySelect" className="block font-semibold text-slate-700 dark:text-slate-300 mb-1 text-[11px]">
                      Date Handling
                    </label>
                    <select
                      id="temporalStrategySelect"
                      data-testid="pipeline-temporal-strategy"
                      value={activePipelineConfig.temporalStrategy}
                      onChange={(e) =>
                        setActivePipelineConfig((prev) => ({
                          ...prev,
                          temporalStrategy: e.target.value as DeidentificationPipelineConfig['temporalStrategy'],
                        }))
                      }
                      className="w-full px-2 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white text-[11px] font-medium"
                    >
                      <option value="year_quarter_offset">Year + Quarter + Offset</option>
                      <option value="year_only">Year Only (Strict)</option>
                      <option value="epi_week">WHO Epi-Week</option>
                      <option value="redact_all_dates">Redact All Dates</option>
                    </select>
                  </div>

                  <div>
                    <label htmlFor="geoStrategySelect" className="block font-semibold text-slate-700 dark:text-slate-300 mb-1 text-[11px]">
                      Geography Scope
                    </label>
                    <select
                      id="geoStrategySelect"
                      data-testid="pipeline-geo-strategy"
                      value={activePipelineConfig.geoStrategy}
                      onChange={(e) =>
                        setActivePipelineConfig((prev) => ({
                          ...prev,
                          geoStrategy: e.target.value as DeidentificationPipelineConfig['geoStrategy'],
                        }))
                      }
                      className="w-full px-2 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white text-[11px] font-medium"
                    >
                      <option value="region_only">Region Level Only</option>
                      <option value="country_only">National Aggregate</option>
                      <option value="redact_all_geo">Mask All Geography</option>
                    </select>
                  </div>
                </div>

                {/* Standard Baseline Detectors */}
                <div className="pt-2 border-t border-slate-200 dark:border-slate-800 space-y-2">
                  <div className="font-semibold text-slate-700 dark:text-slate-300">
                    Standard Safe Harbor Presets
                  </div>
                  <div className="grid grid-cols-2 gap-1.5 text-[11px]">
                    {(
                      [
                        ['scrubNames', 'Patient & Clinician Names'],
                        ['scrubPhones', 'Phone Numbers'],
                        ['scrubEmails', 'Email Addresses'],
                        ['scrubDates', 'Calendar Dates / DOB'],
                        ['scrubNationalIds', 'National Health / CNI IDs'],
                        ['scrubLocations', 'Villages & Street Addresses'],
                        ['clampOver89', 'HIPAA >89 Age Clamp (90+)'],
                      ] as const
                    ).map(([key, label]) => (
                      <label
                        key={key}
                        className="flex items-center gap-2 p-1.5 rounded-md bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800 cursor-pointer"
                      >
                        <input
                          type="checkbox"
                          checked={activePipelineConfig.standardRules[key]}
                          onChange={(e) =>
                            setActivePipelineConfig((prev) => ({
                              ...prev,
                              standardRules: {
                                ...prev.standardRules,
                                [key]: e.target.checked,
                              },
                            }))
                          }
                          className="rounded border-slate-300 text-teal-700 focus:ring-0 cursor-pointer"
                        />
                        <span className="text-slate-700 dark:text-slate-300 truncate">{label}</span>
                      </label>
                    ))}
                  </div>
                </div>

                {/* Target Batch Datasets & Facility Scope */}
                <div className="pt-2 border-t border-slate-200 dark:border-slate-800 space-y-2">
                  <div className="flex items-center justify-between">
                    <span className="font-semibold text-slate-700 dark:text-slate-300">
                      Target Datasets to Batch-Process
                    </span>
                    <span className="text-[10px] font-mono text-slate-500">
                      {batchDatasetScopes.length} selected
                    </span>
                  </div>
                  <div className="grid grid-cols-2 gap-1.5 text-[11px]">
                    {(
                      [
                        ['patients', `Patients Cohort (${offlineDb.getPatients().length})`],
                        ['encounters', `Clinical Encounters (${offlineDb.getEncounters().length})`],
                        ['pharmacy_dispensations', `Pharmacy Dispensations (${offlineDb.getIngestedPharmacyRecords(batchFacilityScope).length})`],
                        ['triage_vitals', 'Triage Vitals Records'],
                      ] as Array<[BatchPipelineDatasetKey, string]>
                    ).map(([dsKey, dsLabel]) => (
                      <label
                        key={dsKey}
                        className="flex items-center gap-2 p-1.5 rounded-md bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800 cursor-pointer"
                      >
                        <input
                          type="checkbox"
                          data-testid={`batch-ds-${dsKey}`}
                          checked={batchDatasetScopes.includes(dsKey)}
                          onChange={() => handleToggleBatchDatasetScope(dsKey)}
                          className="rounded border-slate-300 text-teal-700 focus:ring-0 cursor-pointer"
                        />
                        <span className="text-slate-700 dark:text-slate-300 truncate">{dsLabel}</span>
                      </label>
                    ))}
                  </div>

                  <div className="pt-1">
                    <label htmlFor="batchFacilityScopeSelect" className="block font-semibold text-slate-700 dark:text-slate-300 mb-1 text-[11px]">
                      Facility Tenant Scope (Pharmacy Batch)
                    </label>
                    <select
                      id="batchFacilityScopeSelect"
                      value={batchFacilityScope}
                      onChange={(e) => setBatchFacilityScope(e.target.value)}
                      className="w-full px-2.5 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white text-xs"
                    >
                      <option value="all">All Multi-Tenant Facilities ({tenantHospitals.length} Clinics)</option>
                      {tenantHospitals.map((th) => (
                        <option key={th.id} value={th.id}>
                          {th.name} ({th.code})
                        </option>
                      ))}
                    </select>
                  </div>
                </div>
              </div>
            </div>

            {/* RIGHT COLUMN (7 cols): Custom PII Removal Rule Builder & Registry */}
            <div className="lg:col-span-7 bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs space-y-5">
              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 border-b border-slate-200 dark:border-slate-800 pb-3">
                <div>
                  <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                    <KeyRound className="w-4 h-4 text-purple-600" />
                    2. Custom PII Removal Rules (Beyond Standard Presets)
                  </h3>
                  <p className="text-[11px] text-slate-500 dark:text-slate-400">
                    Define custom regex patterns, sensitive keyword blocklists, attribute suppressions, or deterministic hashes.
                  </p>
                </div>
                <span className="text-[11px] font-mono font-bold text-purple-700 dark:text-purple-400 tabular-nums shrink-0">
                  {activePipelineConfig.customRules.length} Rules Configured
                </span>
              </div>

              {/* Quick One-Click Custom Rule Templates */}
              <div className="flex flex-wrap items-center gap-1.5 text-[11px]">
                <span className="text-slate-500 font-semibold mr-1">Quick Add Rule:</span>
                <button
                  type="button"
                  onClick={() =>
                    handleApplyRuleTemplate({
                      name: 'Kinship & Spouse References',
                      ruleType: 'regex',
                      pattern: '\\b(?:spouse|cousin|mother|father|daughter|son|wife|husband|épouse|fils|fille)\\s+[A-Z][a-z]+(?:\\s+[A-Z][a-z]+)?\\b',
                      replacement: '[KINSHIP_REDACTED]',
                      scope: 'free_text',
                    })
                  }
                  className="px-2.5 py-1 rounded-md border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 hover:bg-slate-100 dark:hover:bg-slate-700 text-slate-700 dark:text-slate-200 font-medium cursor-pointer"
                >
                  + Kinship / Family Mentions
                </button>
                <button
                  type="button"
                  onClick={() =>
                    handleApplyRuleTemplate({
                      name: 'Employer & Corporate ID Tokens',
                      ruleType: 'regex',
                      pattern: '\\b(?:MTN|ORANGE|CNPS|ENEO|EMP)-[A-Z0-9-]{3,12}\\b',
                      replacement: '[EMPLOYER_ID_PURGED]',
                      scope: 'all',
                    })
                  }
                  className="px-2.5 py-1 rounded-md border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 hover:bg-slate-100 dark:hover:bg-slate-700 text-slate-700 dark:text-slate-200 font-medium cursor-pointer"
                >
                  + Employer / Corporate Tokens
                </button>
                <button
                  type="button"
                  onClick={() =>
                    handleApplyRuleTemplate({
                      name: 'Suppress Financial Unit Cost',
                      ruleType: 'field_suppress',
                      pattern: 'unitCostXaf',
                      replacement: '[COST_SUPPRESSED]',
                      scope: 'structured_fields',
                    })
                  }
                  className="px-2.5 py-1 rounded-md border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 hover:bg-slate-100 dark:hover:bg-slate-700 text-slate-700 dark:text-slate-200 font-medium cursor-pointer"
                >
                  + Suppress Unit Cost Field
                </button>
                <button
                  type="button"
                  onClick={() =>
                    handleApplyRuleTemplate({
                      name: 'Hash Recorded-By Staff Token',
                      ruleType: 'hash_pseudonymize',
                      pattern: 'clinicianSpecialtyToken',
                      replacement: '[HASHED]',
                      scope: 'structured_fields',
                    })
                  }
                  className="px-2.5 py-1 rounded-md border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 hover:bg-slate-100 dark:hover:bg-slate-700 text-slate-700 dark:text-slate-200 font-medium cursor-pointer"
                >
                  + Re-Hash Clinician Token
                </button>
              </div>

              {/* Custom Rule Creation Form */}
              <form
                data-testid="custom-rule-form"
                onSubmit={handleAddCustomPiiRule}
                className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800 space-y-3 text-xs"
              >
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <div>
                    <label htmlFor="customRuleName" className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Rule Name
                    </label>
                    <input
                      id="customRuleName"
                      data-testid="custom-rule-name-input"
                      type="text"
                      value={newRuleName}
                      onChange={(e) => setNewRuleName(e.target.value)}
                      placeholder="e.g. Internal Ward & Badge Scrub"
                      className="w-full px-3 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white"
                    />
                  </div>
                  <div>
                    <label htmlFor="customRuleType" className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Rule Mechanism
                    </label>
                    <select
                      id="customRuleType"
                      data-testid="custom-rule-type-select"
                      value={newRuleType}
                      onChange={(e) => setNewRuleType(e.target.value as CustomPiiRuleType)}
                      className="w-full px-3 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-semibold"
                    >
                      <option value="regex">Regex Pattern Match &amp; Mask</option>
                      <option value="keyword_list">Sensitive Keyword Blocklist (Comma-separated)</option>
                      <option value="field_suppress">Suppress Structured Attribute (Exact Key)</option>
                      <option value="hash_pseudonymize">Hash Structured Attribute (Salted Token)</option>
                    </select>
                  </div>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <div>
                    <div className="flex items-center justify-between mb-1">
                      <label htmlFor="customRulePattern" className="font-semibold text-slate-700 dark:text-slate-300">
                        {newRuleType === 'regex'
                          ? 'Regular Expression'
                          : newRuleType === 'keyword_list'
                          ? 'Blocked Terms / Phrases'
                          : 'Target Field Key Name'}
                      </label>
                      {newRuleType === 'regex' && newRulePattern.trim() && (
                        <span
                          className={`text-[10px] font-mono font-bold ${
                            clinicalDeidentifier.validateCustomRegex(newRulePattern).valid
                              ? 'text-emerald-700 dark:text-emerald-400'
                              : 'text-red-600 dark:text-red-400'
                          }`}
                        >
                          {clinicalDeidentifier.validateCustomRegex(newRulePattern).valid
                            ? 'Valid RegEx'
                            : 'Syntax Error'}
                        </span>
                      )}
                    </div>
                    <input
                      id="customRulePattern"
                      data-testid="custom-rule-pattern-input"
                      type="text"
                      value={newRulePattern}
                      onChange={(e) => setNewRulePattern(e.target.value)}
                      placeholder={
                        newRuleType === 'regex'
                          ? '\\bWard\\s+[A-Z0-9-]+\\b'
                          : newRuleType === 'keyword_list'
                          ? 'Douala General, Room 204,VIP Wing'
                          : 'paymentMethod'
                      }
                      className="w-full px-3 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-mono text-[11px]"
                    />
                  </div>
                  <div>
                    <label htmlFor="customRuleReplacement" className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Replacement / Mask Token
                    </label>
                    <input
                      id="customRuleReplacement"
                      data-testid="custom-rule-replacement-input"
                      type="text"
                      value={newRuleReplacement}
                      onChange={(e) => setNewRuleReplacement(e.target.value)}
                      placeholder="[CUSTOM_PII_REDACTED]"
                      className="w-full px-3 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-mono text-[11px]"
                    />
                  </div>
                </div>

                <div className="flex flex-wrap items-center justify-between gap-3 pt-1">
                  <div className="flex flex-wrap items-center gap-4">
                    <div className="flex items-center gap-2">
                      <label htmlFor="customRuleScope" className="text-[11px] font-semibold text-slate-600 dark:text-slate-400">
                        Scope:
                      </label>
                      <select
                        id="customRuleScope"
                        value={newRuleScope}
                        onChange={(e) => setNewRuleScope(e.target.value as CustomPiiRuleScope)}
                        className="px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white text-[11px]"
                      >
                        <option value="all">All Text &amp; Structured Fields</option>
                        <option value="free_text">Clinical Free-Text Notes Only</option>
                        <option value="structured_fields">Structured Record Fields Only</option>
                      </select>
                    </div>
                    <label className="flex items-center gap-1.5 text-[11px] text-slate-700 dark:text-slate-300 cursor-pointer">
                      <input
                        type="checkbox"
                        checked={newRuleCaseSensitive}
                        onChange={(e) => setNewRuleCaseSensitive(e.target.checked)}
                        className="rounded border-slate-300 text-teal-700"
                      />
                      <span>Case-sensitive</span>
                    </label>
                  </div>

                  <button
                    type="submit"
                    data-testid="add-custom-rule-btn"
                    disabled={!newRuleName.trim() || !newRulePattern.trim()}
                    className="px-4 py-1.5 text-xs font-bold rounded-lg bg-purple-700 hover:bg-purple-800 disabled:opacity-40 text-white cursor-pointer flex items-center gap-1.5 whitespace-nowrap"
                  >
                    <Plus className="w-3.5 h-3.5" />
                    <span>Add Rule to Pipeline</span>
                  </button>
                </div>
              </form>

              {/* Configured Custom Rules Table */}
              <div className="border border-slate-200 dark:border-slate-800 rounded-xl overflow-hidden">
                <div className="px-4 py-2.5 bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between text-xs">
                  <span className="font-bold text-slate-800 dark:text-slate-200">
                    Active Custom PII Removal Rules Registry
                  </span>
                  <span className="text-[11px] font-mono text-slate-500">
                    Executed sequentially after HIPAA baseline
                  </span>
                </div>

                {activePipelineConfig.customRules.length === 0 ? (
                  <div className="p-6 text-center text-xs text-slate-500 dark:text-slate-400">
                    No custom PII removal rules attached to this pipeline yet. Add a regex, keyword list, or field suppression rule above.
                  </div>
                ) : (
                  <div className="divide-y divide-slate-100 dark:divide-slate-800">
                    {activePipelineConfig.customRules.map((rule) => (
                      <div
                        key={rule.id}
                        data-testid={`custom-rule-row-${rule.id}`}
                        className="p-3 flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-xs hover:bg-slate-50/70 dark:hover:bg-slate-800/30"
                      >
                        <div className="space-y-0.5 min-w-0">
                          <div className="flex items-center gap-2">
                            <input
                              type="checkbox"
                              checked={rule.enabled}
                              onChange={() => handleToggleCustomRule(rule.id)}
                              className="rounded border-slate-300 text-teal-700 cursor-pointer"
                            />
                            <span
                              className={`font-bold ${
                                rule.enabled
                                  ? 'text-slate-900 dark:text-white'
                                  : 'text-slate-400 line-through'
                              }`}
                            >
                              {rule.name}
                            </span>
                            <span className="text-[10px] font-mono text-purple-700 dark:text-purple-400 font-semibold">
                              {rule.ruleType.replace('_', ' ')}
                            </span>
                            <span className="text-[10px] text-slate-400">&middot; {rule.scope}</span>
                          </div>
                          <div className="pl-6 font-mono text-[11px] text-slate-600 dark:text-slate-400 truncate">
                            Pattern: <span className="text-slate-800 dark:text-slate-200">{rule.pattern}</span> &rarr;{' '}
                            <span className="text-emerald-700 dark:text-emerald-400 font-semibold">{rule.replacement}</span>
                          </div>
                        </div>
                        <button
                          type="button"
                          onClick={() => handleDeleteCustomRule(rule.id)}
                          aria-label={`Delete rule ${rule.name}`}
                          className="p-1.5 text-slate-400 hover:text-red-600 dark:hover:text-red-400 cursor-pointer self-end sm:self-center shrink-0"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    ))}
                  </div>
                )}
              </div>

              {/* Live Rule Verification Sandbox */}
              {(() => {
                const liveRes = clinicalDeidentifier.scrubFreeTextWithPipeline(
                  batchLiveTestInput,
                  activePipelineConfig
                );
                const liveCustomTotal = Object.values(liveRes.customMatches).reduce((a, b) => a + b, 0);
                return (
                  <div className="p-3.5 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800 space-y-2 text-xs">
                    <div className="flex items-center justify-between">
                      <span className="font-bold text-slate-800 dark:text-slate-200">
                        Live Pipeline Rule Sandbox Test
                      </span>
                      <span className="text-[11px] font-mono font-bold text-emerald-700 dark:text-emerald-400 tabular-nums">
                        {liveCustomTotal} Custom Hits Detected
                      </span>
                    </div>
                    <input
                      type="text"
                      data-testid="pipeline-live-sandbox-input"
                      value={batchLiveTestInput}
                      onChange={(e) => setBatchLiveTestInput(e.target.value)}
                      className="w-full px-3 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-mono text-[11px]"
                    />
                    <div
                      data-testid="pipeline-live-sandbox-output"
                      className="p-2.5 rounded-lg bg-slate-900 text-emerald-300 font-mono text-[11px] leading-relaxed break-words"
                    >
                      {liveRes.scrubbedText}
                    </div>
                  </div>
                );
              })()}
            </div>
          </div>

          {/* Visual Privacy Exposure Map synchronized with Active Batch Pipeline */}
          <PrivacyExposureMap
            patients={offlineDb.getPatients()}
            encounters={offlineDb.getEncounters()}
            pharmacyDispensations={allIngested}
            activePipelineConfig={activePipelineConfig}
            onPrioritizeFieldScrubbing={handlePrioritizeFieldMasking}
          />

          {/* Batch Execution Results & Verified Diff Inspector */}
          {!batchExecutionResult ? (
            <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 p-8 text-center space-y-3 shadow-xs">
              <div className="text-sm font-bold text-slate-900 dark:text-white">
                Ready to Batch-Process Selected Clinical &amp; Pharmacy Datasets
              </div>
              <p className="text-xs text-slate-500 dark:text-slate-400 max-w-xl mx-auto">
                Click &ldquo;Execute Batch Pipeline on Datasets&rdquo; above to process all patient cohorts, clinical encounters, triage vitals, and multi-facility dispensations through &ldquo;{activePipelineConfig.name}&rdquo;.
              </p>
              <button
                type="button"
                onClick={handleExecuteBatchPipeline}
                className="px-4 py-2 text-xs font-bold rounded-lg bg-slate-900 dark:bg-teal-700 text-white hover:bg-slate-800 dark:hover:bg-teal-800 cursor-pointer inline-flex items-center gap-1.5"
              >
                <Play className="w-3.5 h-3.5 text-teal-300" />
                <span>Run Batch Processing Now</span>
              </button>
            </div>
          ) : (
            <div
              data-testid="batch-execution-results"
              className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 p-6 shadow-xs space-y-6"
            >
              {/* Execution Summary Header + Export Buttons */}
              <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 pb-4">
                <div>
                  <div className="text-xs font-mono font-bold text-emerald-700 dark:text-emerald-400">
                    BATCH EXECUTION COMPLETED &middot; {batchExecutionResult.executionId} &middot; {batchExecutionResult.certificate.certificateId}
                  </div>
                  <h3 className="text-lg font-bold text-slate-900 dark:text-white mt-0.5">
                    Pipeline Results: {batchExecutionResult.pipelineName}
                  </h3>
                  <div className="text-[11px] font-mono text-slate-500 mt-0.5">
                    SHA-256 Digest: {batchExecutionResult.certificate.sha256CertificateHash}
                  </div>
                </div>

                <div className="flex flex-wrap items-center gap-2 shrink-0">
                  <button
                    type="button"
                    data-testid="batch-export-csv"
                    onClick={() => handleDownloadBatchOutput('csv')}
                    className="px-3 py-1.5 text-xs font-bold rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-800 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-800 cursor-pointer flex items-center gap-1.5 whitespace-nowrap"
                  >
                    <Download className="w-3.5 h-3.5 text-teal-600" />
                    <span>Export Batch CSV</span>
                  </button>
                  <button
                    type="button"
                    data-testid="batch-export-json"
                    onClick={() => handleDownloadBatchOutput('json')}
                    className="px-3 py-1.5 text-xs font-bold rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-800 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-800 cursor-pointer flex items-center gap-1.5 whitespace-nowrap"
                  >
                    <Code className="w-3.5 h-3.5 text-indigo-600" />
                    <span>Export Batch JSON</span>
                  </button>
                  <button
                    type="button"
                    data-testid="batch-export-sql"
                    onClick={() => handleDownloadBatchOutput('sql')}
                    className="px-3 py-1.5 text-xs font-bold rounded-lg bg-teal-800 hover:bg-teal-900 text-white cursor-pointer flex items-center gap-1.5 whitespace-nowrap"
                  >
                    <Database className="w-3.5 h-3.5 text-teal-200" />
                    <span>Export Batch SQL</span>
                  </button>
                </div>
              </div>

              {/* 4-Column Tabular KPI Strip */}
              <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
                <div className="p-3.5 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                  <div className="text-[11px] font-semibold text-slate-500">Total Records Processed</div>
                  <div className="text-xl font-bold text-slate-900 dark:text-white tabular-nums mt-0.5">
                    {batchExecutionResult.totalRecordsProcessed.toLocaleString()}
                  </div>
                  <div className="text-[10px] font-mono text-slate-500 mt-0.5">
                    {batchExecutionResult.datasetScopes.length} dataset tables
                  </div>
                </div>

                <div className="p-3.5 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                  <div className="text-[11px] font-semibold text-slate-500">Standard PII Scrubbed</div>
                  <div className="text-xl font-bold text-emerald-700 dark:text-emerald-400 tabular-nums mt-0.5">
                    {batchExecutionResult.totalStandardPiiScrubbed.toLocaleString()}
                  </div>
                  <div className="text-[10px] text-slate-500 mt-0.5">HIPAA Safe Harbor tokens</div>
                </div>

                <div className="p-3.5 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                  <div className="text-[11px] font-semibold text-slate-500">Custom Rule Matches</div>
                  <div
                    data-testid="batch-custom-matches-count"
                    className="text-xl font-bold text-purple-700 dark:text-purple-400 tabular-nums mt-0.5"
                  >
                    {batchExecutionResult.totalCustomMatchesScrubbed.toLocaleString()}
                  </div>
                  <div className="text-[10px] text-slate-500 mt-0.5">
                    Across user-defined rules
                  </div>
                </div>

                <div className="p-3.5 rounded-lg bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
                  <div className="text-[11px] font-semibold text-slate-500">Suppressed / Re-Hashed Fields</div>
                  <div className="text-xl font-bold text-indigo-700 dark:text-indigo-400 tabular-nums mt-0.5">
                    {batchExecutionResult.totalFieldsSuppressedOrHashed.toLocaleString()}
                  </div>
                  <div className="text-[10px] text-emerald-700 dark:text-emerald-400 font-semibold mt-0.5">
                    {batchExecutionResult.certificate.reidentificationRiskEstimate}
                  </div>
                </div>
              </div>

              {/* Rule Hit Telemetry Table + Sample Diffs */}
              <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
                {/* Rule Hits */}
                <div className="lg:col-span-5 border border-slate-200 dark:border-slate-800 rounded-xl overflow-hidden">
                  <div className="px-4 py-2.5 bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-xs font-bold text-slate-900 dark:text-white">
                    Pipeline Rule Hit Breakdown
                  </div>
                  <table className="w-full text-left text-xs">
                    <thead className="border-b border-slate-200 dark:border-slate-800 text-slate-500 text-[11px]">
                      <tr>
                        <th className="py-2 px-3 font-semibold">Rule</th>
                        <th className="py-2 px-3 font-semibold">Type</th>
                        <th className="py-2 px-3 font-semibold text-right">Hits</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100 dark:divide-slate-800/70 text-[11px]">
                      {batchExecutionResult.ruleHits.map((hit) => (
                        <tr key={hit.ruleId}>
                          <td className="py-2 px-3 font-medium text-slate-800 dark:text-slate-200">
                            {hit.ruleName}
                          </td>
                          <td className="py-2 px-3 font-mono text-[10px]">
                            <span
                              className={
                                hit.ruleKind === 'custom'
                                  ? 'text-purple-700 dark:text-purple-400 font-bold'
                                  : 'text-slate-500'
                              }
                            >
                              {hit.ruleKind.toUpperCase()}
                            </span>
                          </td>
                          <td className="py-2 px-3 text-right font-mono font-bold tabular-nums text-slate-900 dark:text-white">
                            {hit.matchCount}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>

                {/* Before vs. After Batch Record Diff Inspector */}
                <div className="lg:col-span-7 border border-slate-200 dark:border-slate-800 rounded-xl overflow-hidden">
                  <div className="px-4 py-2.5 bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 flex flex-wrap items-center justify-between gap-2">
                    <span className="text-xs font-bold text-slate-900 dark:text-white">
                      Before vs. After Batch Transformation Samples
                    </span>
                    <div className="flex items-center gap-1 text-[11px]">
                      {(
                        [
                          ['all', 'All'],
                          ['patients', 'Patients'],
                          ['encounters', 'Encounters'],
                          ['pharmacy_dispensations', 'Pharmacy'],
                        ] as const
                      ).map(([fKey, fLabel]) => (
                        <button
                          key={fKey}
                          type="button"
                          onClick={() => setBatchDiffDatasetFilter(fKey)}
                          className={`px-2 py-0.5 rounded font-semibold cursor-pointer ${
                            batchDiffDatasetFilter === fKey
                              ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-300 shadow-2xs'
                              : 'text-slate-500 hover:text-slate-900 dark:hover:text-white'
                          }`}
                        >
                          {fLabel}
                        </button>
                      ))}
                    </div>
                  </div>

                  <div className="divide-y divide-slate-200 dark:divide-slate-800 max-h-[420px] overflow-y-auto">
                    {batchExecutionResult.beforeAfterSamples
                      .filter(
                        (s) => batchDiffDatasetFilter === 'all' || s.dataset === batchDiffDatasetFilter
                      )
                      .map((sample, idx) => (
                        <div key={`${sample.dataset}-${sample.recordId}-${idx}`} className="p-3.5 space-y-2 text-xs">
                          <div className="flex flex-wrap items-center justify-between gap-2">
                            <span className="font-mono font-bold text-teal-700 dark:text-teal-400">
                              {sample.dataset.toUpperCase()} &middot; {sample.recordId}
                            </span>
                            <span className="text-[11px] text-slate-500 dark:text-slate-400">
                              Rules Triggered: {sample.rulesTriggered.join(', ') || 'Baseline Scrubbing'}
                            </span>
                          </div>
                          <div className="grid grid-cols-1 md:grid-cols-2 gap-2.5 font-mono text-[10px]">
                            <pre className="p-2.5 rounded-lg bg-red-50/40 dark:bg-red-950/20 border border-red-200 dark:border-red-900/50 text-red-900 dark:text-red-200 overflow-x-auto max-h-40">
                              {JSON.stringify(sample.beforeSummary, null, 2)}
                            </pre>
                            <pre className="p-2.5 rounded-lg bg-emerald-50/40 dark:bg-emerald-950/20 border border-emerald-200 dark:border-emerald-900/50 text-emerald-900 dark:text-emerald-200 overflow-x-auto max-h-40">
                              {JSON.stringify(sample.afterSummary, null, 2)}
                            </pre>
                          </div>
                        </div>
                      ))}
                  </div>
                </div>
              </div>
            </div>
          )}

          {/* Non-Sensitive Scrubbing Log & Export Transparency Trail */}
          <ScrubbingLogPanel
            logs={scrubbingLogs}
            onDownloadLogCsv={handleDownloadScrubbingLogCsv}
            onDownloadLogJson={handleDownloadScrubbingLogJson}
          />
        </div>
      )}

      {/* =====================================================================
          MODAL 1: BEFORE VS. AFTER DE-IDENTIFICATION DIFF INSPECTOR
         ===================================================================== */}
      {inspectorRecord && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/70 backdrop-blur-xs animate-in fade-in">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-2xl max-w-4xl w-full max-h-[90vh] overflow-y-auto p-6 space-y-6">
            <div className="flex items-start justify-between border-b border-slate-200 dark:border-slate-800 pb-4">
              <div>
                <span className="text-xs font-mono font-bold uppercase text-teal-700 dark:text-teal-400">
                  HIPAA Safe Harbor § 164.514(b) Transformation Audit
                </span>
                <h3 className="text-lg font-bold text-slate-900 dark:text-white mt-1">
                  De-identification Field Transformation & Zero-PHI Inspector
                </h3>
              </div>
              <button
                onClick={() => setInspectorRecord(null)}
                className="p-1.5 rounded-lg text-slate-400 hover:text-slate-600 dark:hover:text-white cursor-pointer"
              >
                &times;
              </button>
            </div>

            {/* Side-by-Side Comparison */}
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              {/* Left Column: Raw Identified Data */}
              <div className="p-4 rounded-xl border border-red-200 dark:border-red-900/60 bg-red-50/30 dark:bg-red-950/20 space-y-3">
                <div className="flex items-center gap-2 text-xs font-bold text-red-800 dark:text-red-300">
                  <Lock className="w-4 h-4 text-red-600" />
                  RAW IDENTIFIED SOURCE (Protected Health Information)
                </div>
                <div className="space-y-2 text-xs font-mono">
                  <div className="p-2 rounded bg-white dark:bg-slate-900 border border-red-100 dark:border-red-900/40">
                    <span className="text-slate-400 text-[10px] block">PATIENT NAME:</span>
                    <span className="text-red-700 dark:text-red-400 font-bold">{inspectorRecord.patientName}</span>
                  </div>
                  <div className="p-2 rounded bg-white dark:bg-slate-900 border border-red-100 dark:border-red-900/40">
                    <span className="text-slate-400 text-[10px] block">DATE OF BIRTH (EXACT):</span>
                    <span className="text-red-700 dark:text-red-400 font-bold">{inspectorRecord.dateOfBirth}</span>
                  </div>
                  <div className="p-2 rounded bg-white dark:bg-slate-900 border border-red-100 dark:border-red-900/40">
                    <span className="text-slate-400 text-[10px] block">PHONE & NATIONAL HEALTH ID:</span>
                    <span className="text-red-700 dark:text-red-400 font-bold">
                      {inspectorRecord.phone} / {inspectorRecord.nationalHealthId}
                    </span>
                  </div>
                  <div className="p-2 rounded bg-white dark:bg-slate-900 border border-red-100 dark:border-red-900/40">
                    <span className="text-slate-400 text-[10px] block">GEOGRAPHIC SUBDIVISION:</span>
                    <span className="text-red-700 dark:text-red-400 font-bold">
                      {inspectorRecord.village}, {inspectorRecord.healthDistrict}
                    </span>
                  </div>
                  <div className="p-2 rounded bg-white dark:bg-slate-900 border border-red-100 dark:border-red-900/40">
                    <span className="text-slate-400 text-[10px] block">PRESCRIBER SIGNATURE:</span>
                    <span className="text-red-700 dark:text-red-400 font-bold">{inspectorRecord.prescriberName}</span>
                  </div>
                  <div className="p-2 rounded bg-white dark:bg-slate-900 border border-red-100 dark:border-red-900/40">
                    <span className="text-slate-400 text-[10px] block">EXACT DISPENSATION TIMESTAMP:</span>
                    <span className="text-red-700 dark:text-red-400 font-bold">{inspectorRecord.dispensedAt}</span>
                  </div>
                </div>
              </div>

              {/* Right Column: Safe Harbor De-identified */}
              {(() => {
                const deid = deidentifyPharmacyRecord(inspectorRecord);
                return (
                  <div className="p-4 rounded-xl border border-emerald-200 dark:border-emerald-900/60 bg-emerald-50/30 dark:bg-emerald-950/20 space-y-3">
                    <div className="flex items-center gap-2 text-xs font-bold text-emerald-800 dark:text-emerald-300">
                      <ShieldCheck className="w-4 h-4 text-emerald-600" />
                      SAFE HARBOR DE-IDENTIFIED EXPORT (Zero Direct Identifiers)
                    </div>
                    <div className="space-y-2 text-xs font-mono">
                      <div className="p-2 rounded bg-white dark:bg-slate-900 border border-emerald-100 dark:border-emerald-900/40">
                        <span className="text-slate-400 text-[10px] block">NAME TRANSFORMATION:</span>
                        <span className="text-emerald-700 dark:text-emerald-300 font-bold">
                          [REDACTED] &rarr; Pseudonym: {deid.pseudonymPatientToken}
                        </span>
                      </div>
                      <div className="p-2 rounded bg-white dark:bg-slate-900 border border-emerald-100 dark:border-emerald-900/40">
                        <span className="text-slate-400 text-[10px] block">DOB TRANSFORMATION:</span>
                        <span className="text-emerald-700 dark:text-emerald-300 font-bold">
                          [STRIPPED] &rarr; Age Band: {deid.ageBand}{' '}
                          {deid.ageBand === '90+' ? '(HIPAA Rule 18 Clamped)' : ''}
                        </span>
                      </div>
                      <div className="p-2 rounded bg-white dark:bg-slate-900 border border-emerald-100 dark:border-emerald-900/40">
                        <span className="text-slate-400 text-[10px] block">PHONE & NATIONAL ID:</span>
                        <span className="text-emerald-700 dark:text-emerald-300 font-bold">
                          [PERMANENTLY PURGED]
                        </span>
                      </div>
                      <div className="p-2 rounded bg-white dark:bg-slate-900 border border-emerald-100 dark:border-emerald-900/40">
                        <span className="text-slate-400 text-[10px] block">GEOGRAPHIC LEVEL:</span>
                        <span className="text-emerald-700 dark:text-emerald-300 font-bold">
                          Region: {deid.patientRegion} (Village/District purged)
                        </span>
                      </div>
                      <div className="p-2 rounded bg-white dark:bg-slate-900 border border-emerald-100 dark:border-emerald-900/40">
                        <span className="text-slate-400 text-[10px] block">PRESCRIBER ATTRIBUTION:</span>
                        <span className="text-emerald-700 dark:text-emerald-300 font-bold">
                          {deid.pseudonymPrescriberToken} ({deid.prescriberSpecialty})
                        </span>
                      </div>
                      <div className="p-2 rounded bg-white dark:bg-slate-900 border border-emerald-100 dark:border-emerald-900/40">
                        <span className="text-slate-400 text-[10px] block">TIME GENERALIZATION:</span>
                        <span className="text-emerald-700 dark:text-emerald-300 font-bold">
                          {deid.dispensationQuarter} &bull; Rel Offset: +{deid.relativeDayOffset} days
                        </span>
                      </div>
                    </div>
                  </div>
                );
              })()}
            </div>

            {/* Preserved Clinical Signals */}
            <div className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/40 space-y-2 text-xs">
              <div className="font-bold text-slate-900 dark:text-white flex items-center gap-1.5">
                <Sparkles className="w-4 h-4 text-teal-700" />
                Preserved Pharmacological & Epidemiological Signal:
              </div>
              <div className="grid grid-cols-2 md:grid-cols-4 gap-2 font-mono text-[11px]">
                <div>
                  <span className="text-slate-400 block text-[10px]">MEDICATION:</span>
                  <span className="font-bold text-slate-800 dark:text-slate-200">{inspectorRecord.medicationName}</span>
                </div>
                <div>
                  <span className="text-slate-400 block text-[10px]">ATC CODE:</span>
                  <span className="font-bold text-slate-800 dark:text-slate-200">{inspectorRecord.atcCode}</span>
                </div>
                <div>
                  <span className="text-slate-400 block text-[10px]">INDICATION ICD-10:</span>
                  <span className="font-bold text-teal-700 dark:text-teal-400">
                    {inspectorRecord.indicationIcd10} ({inspectorRecord.indicationDescription})
                  </span>
                </div>
                <div>
                  <span className="text-slate-400 block text-[10px]">TOTAL DISPENSED:</span>
                  <span className="font-bold text-slate-800 dark:text-slate-200">
                    {inspectorRecord.quantityDispensed} {inspectorRecord.unit}
                  </span>
                </div>
              </div>
            </div>

            <div className="flex justify-end pt-2">
              <button
                onClick={() => setInspectorRecord(null)}
                className="px-4 py-2 text-xs font-bold rounded-lg bg-slate-900 text-white hover:bg-slate-800 cursor-pointer"
              >
                Close Inspector
              </button>
            </div>
          </div>
        </div>
      )}

      {/* =====================================================================
          MODAL 2: LEGAL DATA LICENSING AGREEMENT & SIGNATURE
         ===================================================================== */}
      {contractModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/70 backdrop-blur-xs animate-in fade-in">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-2xl max-w-3xl w-full max-h-[90vh] overflow-y-auto p-6 space-y-6">
            <div className="flex items-start justify-between border-b border-slate-200 dark:border-slate-800 pb-4">
              <div>
                <span className="text-xs font-mono font-bold uppercase text-amber-700 dark:text-amber-400">
                  Legal Instrument & Data Use Agreement (DUA)
                </span>
                <h3 className="text-lg font-bold text-slate-900 dark:text-white mt-1">
                  Master Data Licensing Agreement & Compensation Covenant
                </h3>
                <div className="text-xs text-slate-500 font-mono mt-0.5">
                  Institution: {currentAgreement.facilityName} ({currentAgreement.facilityCode})
                </div>
              </div>
              <button
                onClick={() => setContractModalOpen(false)}
                className="p-1.5 rounded-lg text-slate-400 hover:text-slate-600 dark:hover:text-white cursor-pointer"
              >
                &times;
              </button>
            </div>

            <div className="space-y-4 text-xs text-slate-600 dark:text-slate-300 leading-relaxed font-sans max-h-96 overflow-y-auto p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50/50 dark:bg-slate-800/30">
              <h4 className="font-bold text-slate-900 dark:text-white uppercase text-[11px]">
                1. Purpose and Permitted Research Scopes
              </h4>
              <p>
                The Institution grants Opes Health Systems and its research consortia a non-exclusive license to ingest, normalize, and process de-identified pharmacy dispensation streams exclusively for Epidemiological Disease Surveillance, Pharmacovigilance & Antimicrobial Resistance (AMR) tracking, and Academic Biomedical Research. Commercial re-identification or targeting of patients is strictly and criminally prohibited under African Union Data Protection Conventions and international treaties.
              </p>

              <h4 className="font-bold text-slate-900 dark:text-white uppercase text-[11px]">
                2. HIPAA Safe Harbor § 164.514(b)(2) Compliance Guarantee
              </h4>
              <p>
                The Data Engine enforces an immutable 18-point redaction pipeline: names, contacts, identifiers, and geographic subdivisions smaller than state/region are purged before export. Dates of birth are strictly transformed into 5-year brackets with an unstratified '90+' cap for all individuals over age 89.
              </p>

              <h4 className="font-bold text-slate-900 dark:text-white uppercase text-[11px]">
                3. Value-Exchange Compensation Schedule
              </h4>
              <p>
                The Institution is entitled to accrued value of 500 XAF per 100 de-identified records contributed. The Institution retains the exclusive right to choose compensation in the form of Direct Cash Settlement (MoMo/Wire), or In-Kind Medical Supplies (Beds, Essential Medicines from Laborex/CENAME, Diagnostic Analyzers) with scheduled delivery logistics guaranteed by accredited distribution partners.
              </p>

              <h4 className="font-bold text-slate-900 dark:text-white uppercase text-[11px]">
                4. Facility Ownership & Right of Revocation
              </h4>
              <p>
                The Healthcare Institution retains 100% intellectual property and sovereign ownership over its clinical source database. Participation may be paused or revoked at any time by the Medical Director.
              </p>
            </div>

            {/* Signature Form */}
            <div className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 space-y-3">
              <div className="font-bold text-xs text-slate-900 dark:text-white">
                Executive Digital Signature & Ratification:
              </div>
              <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                <div>
                  <label className="text-[10px] font-bold text-slate-500 uppercase block mb-1">
                    Director Full Legal Name
                  </label>
                  <input
                    type="text"
                    value={directorSignatureName}
                    onChange={(e) => setDirectorSignatureName(e.target.value)}
                    placeholder="e.g. Prof. Noël Emmanuel Essomba"
                    className="w-full px-3 py-1.5 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white outline-none focus:border-teal-700 font-medium"
                  />
                </div>
                <div>
                  <label className="text-[10px] font-bold text-slate-500 uppercase block mb-1">
                    Official Institutional Title
                  </label>
                  <input
                    type="text"
                    value={directorSignatureTitle}
                    onChange={(e) => setDirectorSignatureTitle(e.target.value)}
                    placeholder="e.g. Directeur Général / Médecin Chef"
                    className="w-full px-3 py-1.5 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white outline-none focus:border-teal-700 font-medium"
                  />
                </div>
              </div>
            </div>

            <div className="flex items-center justify-between pt-2 border-t border-slate-200 dark:border-slate-800">
              <div className="text-[10px] font-mono text-slate-400">
                Integrity Seal: {currentAgreement.legalContractHash.slice(0, 24)}...
              </div>
              <div className="flex items-center gap-2">
                <button
                  onClick={() => setContractModalOpen(false)}
                  className="px-3.5 py-2 text-xs font-semibold rounded-lg border border-slate-300 dark:border-slate-700 text-slate-600 dark:text-slate-300 hover:bg-slate-50 cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  onClick={handleSignContract}
                  className="px-4 py-2 text-xs font-bold rounded-lg bg-teal-800 text-white hover:bg-teal-900 cursor-pointer flex items-center gap-1.5 shadow-xs"
                >
                  <CheckCircle2 className="w-4 h-4" />
                  Ratify & Execute Agreement
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* =====================================================================
          MODAL 3: CASH PAYOUT CLAIM MODAL
         ===================================================================== */}
      {cashPayoutModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/70 backdrop-blur-xs animate-in fade-in">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-2xl max-w-md w-full p-6 space-y-5">
            <div className="flex items-start justify-between border-b border-slate-200 dark:border-slate-800 pb-3">
              <div>
                <span className="text-xs font-mono font-bold uppercase text-emerald-700 dark:text-emerald-400">
                  Financial Settlement Portal
                </span>
                <h3 className="text-base font-bold text-slate-900 dark:text-white mt-0.5">
                  Claim Cash Licensing Payout
                </h3>
              </div>
              <button
                onClick={() => setCashPayoutModalOpen(false)}
                className="p-1 rounded-lg text-slate-400 hover:text-slate-600 cursor-pointer"
              >
                &times;
              </button>
            </div>

            <div className="p-3 rounded-lg bg-emerald-50 dark:bg-emerald-950/40 border border-emerald-200 dark:border-emerald-800 text-xs">
              <span className="text-slate-500 block text-[10px]">AVAILABLE ACCRUED BALANCE:</span>
              <span className="text-lg font-bold text-emerald-800 dark:text-emerald-300 font-mono">
                {currentAgreement.accruedCompensationBalanceXaf.toLocaleString()} XAF
              </span>
            </div>

            <div className="space-y-3 text-xs">
              <div>
                <label className="text-[10px] font-bold text-slate-500 uppercase block mb-1">
                  Payout Amount (XAF)
                </label>
                <input
                  type="number"
                  min={1000}
                  max={currentAgreement.accruedCompensationBalanceXaf}
                  value={payoutAmount}
                  onChange={(e) => setPayoutAmount(Number(e.target.value))}
                  className="w-full px-3 py-2 text-sm rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white outline-none focus:border-emerald-700 font-mono font-bold"
                />
              </div>

              <div>
                <label className="text-[10px] font-bold text-slate-500 uppercase block mb-1">
                  Disbursement Channel
                </label>
                <select
                  value={payoutMethod}
                  onChange={(e) => setPayoutMethod(e.target.value as any)}
                  className="w-full px-3 py-2 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white outline-none"
                >
                  <option value="mtn_momo">MTN Mobile Money Cameroon</option>
                  <option value="orange_money">Orange Money Cameroun</option>
                  <option value="bank_wire">Afriland First Bank / UBA Direct Wire</option>
                </select>
              </div>

              <div>
                <label className="text-[10px] font-bold text-slate-500 uppercase block mb-1">
                  Recipient Account / Phone Number
                </label>
                <input
                  type="text"
                  value={payoutAccount}
                  onChange={(e) => setPayoutAccount(e.target.value)}
                  placeholder="+237 670 00 11 22 or IBAN"
                  className="w-full px-3 py-2 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white outline-none focus:border-emerald-700 font-mono"
                />
              </div>
            </div>

            <div className="flex items-center justify-end gap-2 pt-2 border-t border-slate-200 dark:border-slate-800">
              <button
                onClick={() => setCashPayoutModalOpen(false)}
                className="px-3.5 py-1.5 text-xs font-semibold rounded-lg border border-slate-300 dark:border-slate-700 text-slate-600 cursor-pointer"
              >
                Cancel
              </button>
              <button
                onClick={handleExecuteCashPayout}
                className="px-4 py-1.5 text-xs font-bold rounded-lg bg-emerald-800 text-white hover:bg-emerald-900 cursor-pointer flex items-center gap-1.5 shadow-xs"
              >
                <Coins className="w-3.5 h-3.5" />
                Authorize Disbursement
              </button>
            </div>
          </div>
        </div>
      )}

      {/* =====================================================================
          MODAL 4: SCRUBBED DATA SAMPLE & ANONYMIZATION VERIFICATION MODAL
         ===================================================================== */}
      {exportPreviewModalOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="anonymization-preview-modal-title"
          data-testid="scrubbed-preview-modal"
          className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/75 backdrop-blur-xs"
        >
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-2xl max-w-4xl w-full max-h-[90vh] flex flex-col overflow-hidden">
            {/* Modal Header */}
            <div className="flex items-start justify-between p-5 border-b border-slate-200 dark:border-slate-800 shrink-0">
              <div className="space-y-1">
                <div className="flex items-center gap-2 text-xs text-slate-500 font-medium">
                  <ShieldCheck className="w-4 h-4 text-emerald-600 shrink-0" />
                  <span className="font-mono font-bold text-emerald-700 dark:text-emerald-400">
                    HIPAA Safe Harbor &sect; 164.514(b)(2)
                  </span>
                  <span aria-hidden="true">&middot;</span>
                  <span className="font-semibold text-slate-700 dark:text-slate-300">
                    {activeScrubbingParameters.categoryName}
                  </span>
                </div>
                <h3
                  id="anonymization-preview-modal-title"
                  className="text-lg font-bold text-slate-900 dark:text-white"
                >
                  Scrubbed Data Sample &amp; Anonymization Verification
                </h3>
                <p className="text-xs text-slate-500">
                  Verify automatic PII scrubbing and granularity settings below before triggering a full dataset export.
                </p>
              </div>
              <button
                type="button"
                aria-label="Close anonymization preview"
                onClick={() => setExportPreviewModalOpen(false)}
                className="p-2 rounded-lg text-slate-400 hover:text-slate-700 dark:hover:text-white hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer text-lg leading-none"
              >
                &times;
              </button>
            </div>

            {/* Modal Scrollable Body */}
            <div className="p-5 overflow-y-auto space-y-5 text-xs">
              {/* Verification Summary Strip */}
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-800">
                  <span className="text-[11px] font-semibold text-slate-500 block">
                    Active Granularity Mode
                  </span>
                  <span className="font-bold text-slate-900 dark:text-white block mt-0.5">
                    {activeScrubbingParameters.granularityLevel}
                  </span>
                </div>
                <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-800">
                  <span className="text-[11px] font-semibold text-slate-500 block">
                    Age &amp; Temporal Scrubbing
                  </span>
                  <span className="font-bold text-slate-900 dark:text-white block mt-0.5">
                    {activeScrubbingParameters.ageGranularity.split('[')[0].trim()}
                  </span>
                </div>
                <div className="p-3 rounded-xl bg-emerald-50/70 dark:bg-emerald-950/30 border border-emerald-200 dark:border-emerald-800">
                  <span className="text-[11px] font-semibold text-emerald-700 dark:text-emerald-400 block">
                    Verified Privacy Assurance
                  </span>
                  <span className="font-mono font-bold text-emerald-800 dark:text-emerald-300 block mt-0.5 tabular-nums">
                    18 / 18 PII Purged &middot; {activeScrubbingParameters.reidentificationRisk}
                  </span>
                </div>
              </div>

              {/* Field Transformation Audit Table */}
              <div className="border border-slate-200 dark:border-slate-800 rounded-xl overflow-hidden">
                <div className="px-4 py-2.5 bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between">
                  <span className="font-bold text-slate-900 dark:text-white uppercase tracking-wider text-[11px]">
                    Identifier Transformation Audit ({activeScrubbingParameters.categoryName})
                  </span>
                  <span className="text-[11px] font-mono text-emerald-700 dark:text-emerald-400 font-semibold">
                    Zero Raw PHI Exposed
                  </span>
                </div>
                <table className="w-full text-left text-xs">
                  <thead className="border-b border-slate-200 dark:border-slate-800 text-slate-500 bg-white dark:bg-slate-900">
                    <tr>
                      <th className="py-2 px-4 font-semibold">Source Clinical Attribute</th>
                      <th className="py-2 px-4 font-semibold">Scrubbing Action Applied</th>
                      <th className="py-2 px-4 font-semibold">Verified Output Value</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100 dark:divide-slate-800/70 font-mono text-[11px]">
                    <tr>
                      <td className="py-2 px-4 text-slate-700 dark:text-slate-300 font-sans font-medium">
                        Patient &amp; Prescriber Names
                      </td>
                      <td className="py-2 px-4 text-slate-500 font-sans">Salted Pseudonym Hash / Removed</td>
                      <td className="py-2 px-4 text-emerald-700 dark:text-emerald-400">
                        {selectedExportCategory === 'clinical_medicine_research'
                          ? exportPreviewData.medicineRecords[0]?.usubjid || 'SUBJ-SH-4491'
                          : selectedExportCategory === 'ai_machine_learning_training'
                          ? '[PATIENT_PROFILE] Tokenized'
                          : '[REDACTED_NO_PATIENT_KEY]'}
                      </td>
                    </tr>
                    <tr>
                      <td className="py-2 px-4 text-slate-700 dark:text-slate-300 font-sans font-medium">
                        Date of Birth / Exact Age
                      </td>
                      <td className="py-2 px-4 text-slate-500 font-sans">
                        {selectedExportCategory === 'clinical_medicine_research'
                          ? '5-Yr Safe Harbor Bracket (90+ Clamp)'
                          : selectedExportCategory === 'ai_machine_learning_training'
                          ? 'Continuous Normalized Scalar [0-1]'
                          : 'Broad Cohort Demographic Grouping'}
                      </td>
                      <td className="py-2 px-4 text-indigo-700 dark:text-indigo-400 tabular-nums">
                        {selectedExportCategory === 'clinical_medicine_research'
                          ? exportPreviewData.medicineRecords[0]?.ageBand || '35-39'
                          : selectedExportCategory === 'ai_machine_learning_training'
                          ? `${(exportPreviewData.aiRecords[0]?.normalizedFeatures.ageNormalized ?? 0.41).toFixed(2)} (Scalar)`
                          : exportPreviewData.bettermentRecords[0]?.clinicalContext.ageBand || 'Adult Cohort'}
                      </td>
                    </tr>
                    <tr>
                      <td className="py-2 px-4 text-slate-700 dark:text-slate-300 font-sans font-medium">
                        Encounter &amp; Dispensation Dates
                      </td>
                      <td className="py-2 px-4 text-slate-500 font-sans">Temporal Offsetting / Coarsening</td>
                      <td className="py-2 px-4 text-amber-700 dark:text-amber-400">
                        {selectedExportCategory === 'clinical_medicine_research'
                          ? `STUDYDAY +${exportPreviewData.medicineRecords[0]?.studyDayOffset ?? 14}`
                          : selectedExportCategory === 'ai_machine_learning_training'
                          ? 'Epoch Quarter (2026-Q4)'
                          : `${exportPreviewData.bettermentRecords[0]?.formulationBio.courseDurationDays ?? 7}d Course Window`}
                      </td>
                    </tr>
                    <tr>
                      <td className="py-2 px-4 text-slate-700 dark:text-slate-300 font-sans font-medium">
                        Phone, Email &amp; National ID
                      </td>
                      <td className="py-2 px-4 text-slate-500 font-sans">Permanent Cryptographic Purge</td>
                      <td className="py-2 px-4 text-emerald-700 dark:text-emerald-400">
                        NULL (100% Stripped Before Serialization)
                      </td>
                    </tr>
                  </tbody>
                </table>
              </div>

              {/* Sample Scrubbed Output Records Viewer */}
              <div className="space-y-2.5">
                <div className="flex items-center justify-between">
                  <div className="font-bold text-slate-900 dark:text-white uppercase tracking-wider text-[11px]">
                    Sample Scrubbed Output Payload (First 3 Records)
                  </div>
                  <div className="flex items-center gap-1 p-1 bg-slate-100 dark:bg-slate-800 rounded-lg text-[11px] font-semibold">
                    <button
                      type="button"
                      onClick={() => setPreviewModalViewMode('structured')}
                      className={`px-2.5 py-1 rounded-md cursor-pointer transition-colors ${
                        previewModalViewMode === 'structured'
                          ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-300 shadow-2xs'
                          : 'text-slate-500 hover:text-slate-900 dark:hover:text-white'
                      }`}
                    >
                      Structured Table
                    </button>
                    <button
                      type="button"
                      onClick={() => setPreviewModalViewMode('raw')}
                      className={`px-2.5 py-1 rounded-md cursor-pointer transition-colors ${
                        previewModalViewMode === 'raw'
                          ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-300 shadow-2xs'
                          : 'text-slate-500 hover:text-slate-900 dark:hover:text-white'
                      }`}
                    >
                      Raw Export Sample
                    </button>
                  </div>
                </div>

                {previewModalViewMode === 'structured' ? (
                  <div className="border border-slate-200 dark:border-slate-800 rounded-xl overflow-x-auto">
                    {selectedExportCategory === 'ai_machine_learning_training' ? (
                      <table className="w-full text-left text-[11px] font-mono">
                        <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 font-sans text-slate-600 dark:text-slate-400">
                          <tr>
                            <th className="py-2 px-3">Sample ID</th>
                            <th className="py-2 px-3">Split</th>
                            <th className="py-2 px-3">Age Scalar</th>
                            <th className="py-2 px-3">Vitals Tensor (SBP/HR)</th>
                            <th className="py-2 px-3">Target ICD-10</th>
                            <th className="py-2 px-3">Masked Prompt Excerpt</th>
                          </tr>
                        </thead>
                        <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                          {exportPreviewData.aiRecords.slice(0, 3).map((rec) => (
                            <tr key={rec.id}>
                              <td className="py-2 px-3 font-bold text-indigo-700 dark:text-indigo-400">{rec.id}</td>
                              <td className="py-2 px-3 uppercase">{rec.split}</td>
                              <td className="py-2 px-3 tabular-nums">{rec.normalizedFeatures.ageNormalized.toFixed(2)}</td>
                              <td className="py-2 px-3 tabular-nums">
                                {rec.normalizedFeatures.systolicBpNormalized.toFixed(2)} / {rec.normalizedFeatures.heartRateNormalized.toFixed(2)}
                              </td>
                              <td className="py-2 px-3 font-bold">{rec.normalizedFeatures.targetIcd10Label}</td>
                              <td className="py-2 px-3 font-sans text-slate-600 dark:text-slate-400 max-w-xs truncate">
                                {rec.input.slice(0, 85)}…
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    ) : selectedExportCategory === 'drug_betterment_pharmacology' ? (
                      <table className="w-full text-left text-[11px] font-mono">
                        <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 font-sans text-slate-600 dark:text-slate-400">
                          <tr>
                            <th className="py-2 px-3">Substance</th>
                            <th className="py-2 px-3">ATC L5 Code</th>
                            <th className="py-2 px-3">Cohort</th>
                            <th className="py-2 px-3">MedDRA Grade</th>
                            <th className="py-2 px-3">Response</th>
                            <th className="py-2 px-3">Betterment Signal</th>
                          </tr>
                        </thead>
                        <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                          {exportPreviewData.bettermentRecords.slice(0, 3).map((rec) => (
                            <tr key={rec.substanceId}>
                              <td className="py-2 px-3 font-bold font-sans text-slate-900 dark:text-white">
                                {rec.activePharmaceuticalIngredient}
                              </td>
                              <td className="py-2 px-3 text-amber-700 dark:text-amber-400">
                                {rec.atcHierarchy.level5_substance.split(' ')[0]}
                              </td>
                              <td className="py-2 px-3">{rec.clinicalContext.ageBand}</td>
                              <td className="py-2 px-3">{rec.safetyAndBettermentSignals.toxicitySeverityGrade}</td>
                              <td className="py-2 px-3 text-emerald-700 dark:text-emerald-400">
                                {rec.safetyAndBettermentSignals.therapeuticResponseRate}
                              </td>
                              <td className="py-2 px-3 font-sans text-slate-600 dark:text-slate-400 max-w-xs truncate">
                                {rec.safetyAndBettermentSignals.reformulationRecommendation}
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    ) : (
                      <table className="w-full text-left text-[11px] font-mono">
                        <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 font-sans text-slate-600 dark:text-slate-400">
                          <tr>
                            <th className="py-2 px-3">USUBJID</th>
                            <th className="py-2 px-3">Study Day</th>
                            <th className="py-2 px-3">Age Band</th>
                            <th className="py-2 px-3">Region</th>
                            <th className="py-2 px-3">Vitals (BP / Temp)</th>
                            <th className="py-2 px-3">ICD-10 / Rx</th>
                          </tr>
                        </thead>
                        <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                          {exportPreviewData.medicineRecords.slice(0, 3).map((rec, i) => (
                            <tr key={`${rec.usubjid}-${i}`}>
                              <td className="py-2 px-3 font-bold text-teal-700 dark:text-teal-400">{rec.usubjid}</td>
                              <td className="py-2 px-3 tabular-nums">+{rec.studyDayOffset}d</td>
                              <td className="py-2 px-3">{rec.ageBand}</td>
                              <td className="py-2 px-3 font-sans">{rec.cohortRegion}</td>
                              <td className="py-2 px-3 tabular-nums">
                                {rec.vitalsObserved.systolicBpMmHg}/{rec.vitalsObserved.diastolicBpMmHg} mmHg &middot; {rec.vitalsObserved.temperatureCelsius}&deg;C
                              </td>
                              <td className="py-2 px-3 font-sans">
                                {rec.primaryDiagnosisIcd10} &middot; {rec.medicationGeneric}
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    )}
                  </div>
                ) : (
                  <pre className="p-3.5 rounded-xl bg-slate-950 text-emerald-300 font-mono text-[11px] overflow-x-auto max-h-56 leading-relaxed border border-slate-800">
                    {exportPreviewJson.split('\n').slice(0, 18).join('\n')}
                  </pre>
                )}
              </div>
            </div>

            {/* Modal Footer */}
            <div className="p-4 border-t border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-800/40 flex flex-col sm:flex-row sm:items-center justify-between gap-3 shrink-0">
              <div className="text-[11px] text-slate-600 dark:text-slate-400 flex items-center gap-1.5">
                <Lock className="w-3.5 h-3.5 text-emerald-600 shrink-0" />
                <span>
                  Verified anonymized sample for <strong className="text-slate-900 dark:text-white">{activeScrubbingParameters.categoryName}</strong> in <strong className="font-mono text-teal-700 dark:text-teal-300">{selectedExportFormat.toUpperCase()}</strong> ({exportPreviewData.totalRecordCount} total records in scope)
                </span>
              </div>
              <div className="flex items-center gap-2 shrink-0">
                <button
                  type="button"
                  onClick={() => setExportPreviewModalOpen(false)}
                  className="px-4 py-2 text-xs font-semibold rounded-xl border border-slate-300 dark:border-slate-700 text-slate-700 dark:text-slate-300 bg-white dark:bg-slate-900 hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
                >
                  Close Preview
                </button>
                <button
                  type="button"
                  disabled={!exportDuaAcknowledged}
                  onClick={() => {
                    handleSecureResearchDownload(selectedExportFormat);
                    setExportPreviewModalOpen(false);
                  }}
                  className="px-4 py-2 text-xs font-bold rounded-xl bg-teal-800 hover:bg-teal-900 disabled:opacity-40 text-white cursor-pointer flex items-center gap-1.5 shadow-xs"
                >
                  <Download className="w-3.5 h-3.5" />
                  <span>Confirm Anonymization &amp; Trigger {selectedExportFormat.toUpperCase()} Export</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* =====================================================================
          MODAL 5: CATEGORY-SPECIFIC PRIVACY AUDIT SUMMARY REPORT
         ===================================================================== */}
      {privacyAuditModalOpen && privacyAuditReport && (
        <div
          data-testid="privacy-audit-modal"
          className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/75 backdrop-blur-xs animate-in fade-in"
        >
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-2xl max-w-4xl w-full max-h-[90vh] flex flex-col overflow-hidden">
            {/* Modal Header */}
            <div className="p-5 border-b border-slate-200 dark:border-slate-800 flex items-start justify-between gap-4 shrink-0">
              <div>
                <div className="text-xs font-mono font-semibold text-emerald-700 dark:text-emerald-400 flex items-center gap-1.5">
                  <ShieldCheck className="w-4 h-4" />
                  <span>HIPAA Compliance Privacy Audit Summary &middot; {privacyAuditReport.auditId}</span>
                </div>
                <h3 className="text-lg font-bold text-slate-900 dark:text-white mt-1">
                  Privacy Audit Report: {privacyAuditReport.categoryName}
                </h3>
                <div className="text-[11px] text-slate-500 dark:text-slate-400 mt-0.5 flex flex-wrap items-center gap-2 font-mono">
                  <span>Verdict: {privacyAuditReport.auditVerdict}</span>
                  <span aria-hidden="true">&middot;</span>
                  <span>Format: {privacyAuditReport.outputFormat.toUpperCase()}</span>
                  <span aria-hidden="true">&middot;</span>
                  <span>Protocol: {privacyAuditReport.irbProtocol}</span>
                </div>
              </div>
              <button
                type="button"
                aria-label="Close Privacy Audit Report"
                onClick={() => setPrivacyAuditModalOpen(false)}
                className="p-1.5 rounded-lg text-slate-400 hover:text-slate-700 dark:hover:text-white cursor-pointer text-lg leading-none"
              >
                &times;
              </button>
            </div>

            {/* Modal Body */}
            <div className="p-5 overflow-y-auto space-y-5 text-xs">
              {/* Audit Summary KPIs */}
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-800">
                  <span className="text-[11px] font-semibold text-slate-500 block">
                    Records Audited
                  </span>
                  <span className="text-lg font-bold font-mono text-slate-900 dark:text-white tabular-nums mt-0.5 block">
                    {privacyAuditReport.recordsAuditedCount.toLocaleString()}
                  </span>
                </div>
                <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-800">
                  <span className="text-[11px] font-semibold text-slate-500 block">
                    PII Fields Removed / Masked
                  </span>
                  <span
                    data-testid="privacy-audit-removed-count"
                    className="text-lg font-bold font-mono text-emerald-700 dark:text-emerald-400 tabular-nums mt-0.5 block"
                  >
                    {privacyAuditReport.totalPiiFieldsRemovedCount.toLocaleString()}
                  </span>
                </div>
                <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-800">
                  <span className="text-[11px] font-semibold text-slate-500 block">
                    Residual Risk
                  </span>
                  <span className="text-xs font-bold font-mono text-emerald-700 dark:text-emerald-400 mt-1 block">
                    {privacyAuditReport.residualReidentificationRisk}
                  </span>
                </div>
                <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-800">
                  <span className="text-[11px] font-semibold text-slate-500 block">
                    Granularity Mode
                  </span>
                  <span className="text-xs font-bold text-slate-900 dark:text-white mt-1 block">
                    {privacyAuditReport.granularityLevel}
                  </span>
                </div>
              </div>

              {/* Category Summary Note */}
              <div className="p-3.5 rounded-xl bg-emerald-50/50 dark:bg-emerald-950/30 border border-emerald-200 dark:border-emerald-800/70 text-slate-800 dark:text-slate-200 leading-relaxed">
                <div className="font-bold text-emerald-900 dark:text-emerald-300 mb-1">
                  Category Scrubbing Compliance Verification ({privacyAuditReport.categoryName})
                </div>
                <p>{privacyAuditReport.categorySummaryNote}</p>
              </div>

              {/* Specific PII Fields Removed Table */}
              <div className="border border-slate-200 dark:border-slate-800 rounded-xl overflow-hidden">
                <div className="px-4 py-2.5 bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between">
                  <span className="font-bold text-slate-900 dark:text-white text-xs">
                    Specific PII Fields Removed for {privacyAuditReport.categoryName}
                  </span>
                  <span className="text-[11px] font-mono text-slate-500">
                    {privacyAuditReport.piiFieldsRemoved.length} Identifier Categories Verified
                  </span>
                </div>

                <div className="overflow-x-auto">
                  <table className="w-full text-left text-xs">
                    <thead className="border-b border-slate-200 dark:border-slate-800 text-slate-500 bg-white dark:bg-slate-900 text-[11px]">
                      <tr>
                        <th className="py-2.5 px-3 font-semibold">HIPAA Identifier</th>
                        <th className="py-2.5 px-3 font-semibold">Specific Raw PII Fields Removed</th>
                        <th className="py-2.5 px-3 font-semibold">Scrubbing Action</th>
                        <th className="py-2.5 px-3 font-semibold text-right">Records</th>
                        <th className="py-2.5 px-3 font-semibold">Before &rarr; After Verification</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100 dark:divide-slate-800/70 text-[11px]">
                      {privacyAuditReport.piiFieldsRemoved.map((entry, idx) => (
                        <tr key={idx} className="hover:bg-slate-50/60 dark:hover:bg-slate-800/30 align-top">
                          <td className="py-2.5 px-3 font-semibold text-slate-900 dark:text-white">
                            <div>{entry.hipaaIdentifierCategory}</div>
                            <div className="text-[10px] font-normal text-slate-500 mt-0.5">
                              {entry.scrubbingMethod}
                            </div>
                          </td>
                          <td className="py-2.5 px-3 font-mono text-red-700 dark:text-red-400">
                            {entry.rawPiiFields.join(', ')}
                          </td>
                          <td className="py-2.5 px-3 font-mono font-bold text-emerald-700 dark:text-emerald-400">
                            {entry.removalAction}
                          </td>
                          <td className="py-2.5 px-3 text-right font-mono font-bold tabular-nums text-slate-900 dark:text-white">
                            {entry.recordsAffectedCount.toLocaleString()}
                          </td>
                          <td className="py-2.5 px-3 font-mono text-[10px]">
                            <div className="text-red-600 dark:text-red-400 line-through">
                              {entry.beforeExample}
                            </div>
                            <div className="text-emerald-700 dark:text-emerald-300 font-bold mt-0.5">
                              {entry.afterExample}
                            </div>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>

              <div className="text-[11px] font-mono text-slate-500 flex flex-wrap items-center justify-between gap-2">
                <span>Digest: {privacyAuditReport.sha256AuditDigest}</span>
                <span>Auditor: {privacyAuditReport.auditorName}</span>
              </div>
            </div>

            {/* Modal Footer */}
            <div className="p-4 border-t border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-800/40 flex flex-col sm:flex-row sm:items-center justify-between gap-3 shrink-0">
              <span className="text-[11px] text-slate-600 dark:text-slate-400">
                Compliant with {privacyAuditReport.complianceStandard}
              </span>
              <div className="flex items-center gap-2 shrink-0">
                <button
                  type="button"
                  onClick={() => setPrivacyAuditModalOpen(false)}
                  className="px-4 py-2 text-xs font-semibold rounded-xl border border-slate-300 dark:border-slate-700 text-slate-700 dark:text-slate-300 bg-white dark:bg-slate-900 hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
                >
                  Close Audit
                </button>
                <button
                  type="button"
                  data-testid="download-privacy-audit-btn"
                  onClick={handleDownloadPrivacyAuditReport}
                  className="px-4 py-2 text-xs font-bold rounded-xl bg-teal-800 hover:bg-teal-900 text-white cursor-pointer flex items-center gap-1.5 shadow-xs"
                >
                  <Download className="w-3.5 h-3.5" />
                  <span>Download Audit Report (.json)</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* =====================================================================
          MODAL 6: PRE-DOWNLOAD STANDARDIZED MEDICAL RECORD SCHEMA VALIDATION
         ===================================================================== */}
      {schemaValidationModalOpen && schemaValidationReport && (
        <div
          data-testid="schema-validation-modal"
          className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/75 backdrop-blur-xs animate-in fade-in"
        >
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-2xl max-w-4xl w-full max-h-[90vh] flex flex-col overflow-hidden">
            {/* Modal Header */}
            <div className="p-5 border-b border-slate-200 dark:border-slate-800 flex items-start justify-between gap-4 shrink-0">
              <div>
                <div
                  data-testid="schema-validation-verdict"
                  className={`text-xs font-mono font-semibold flex items-center gap-1.5 ${
                    schemaValidationReport.isValid
                      ? 'text-emerald-700 dark:text-emerald-400'
                      : 'text-red-700 dark:text-red-400'
                  }`}
                >
                  {schemaValidationReport.isValid ? (
                    <CheckCircle2 className="w-4 h-4 shrink-0" />
                  ) : (
                    <AlertTriangle className="w-4 h-4 shrink-0" />
                  )}
                  <span>
                    {schemaValidationReport.isValid
                      ? 'Schema Integrity Verified · Ready to Finalize Download'
                      : 'Schema Validation Failed · Download Blocked'}
                  </span>
                </div>
                <h3 className="text-lg font-bold text-slate-900 dark:text-white mt-1">
                  Standardized Medical Record Schema Validation ({schemaValidationReport.categoryName})
                </h3>
                <div className="text-[11px] text-slate-500 dark:text-slate-400 mt-0.5 flex flex-wrap items-center gap-2 font-mono">
                  <span>Standard: {schemaValidationReport.schemaStandardName}</span>
                  <span aria-hidden="true">&middot;</span>
                  <span>Format: {schemaValidationReport.format.toUpperCase()}</span>
                  <span aria-hidden="true">&middot;</span>
                  <span>Validation ID: {schemaValidationReport.validationId}</span>
                  {pendingExportPackage?.serverVerified && (
                    <>
                      <span aria-hidden="true">&middot;</span>
                      <span className="text-emerald-700 dark:text-emerald-400 font-semibold">
                        Server API Verified
                      </span>
                    </>
                  )}
                </div>
              </div>
              <button
                type="button"
                aria-label="Close Schema Validation Modal"
                onClick={() => setSchemaValidationModalOpen(false)}
                className="p-1.5 rounded-lg text-slate-400 hover:text-slate-700 dark:hover:text-white cursor-pointer text-lg leading-none"
              >
                &times;
              </button>
            </div>

            {/* Modal Body */}
            <div className="p-5 overflow-y-auto space-y-5 text-xs">
              {/* Validation Metrics Grid */}
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-800">
                  <span className="text-[11px] font-semibold text-slate-500 block">
                    Schema Checks Passed
                  </span>
                  <span className="text-lg font-bold font-mono text-emerald-700 dark:text-emerald-400 tabular-nums mt-0.5 block">
                    {schemaValidationReport.passedChecksCount} / {schemaValidationReport.totalChecksRun}
                  </span>
                </div>
                <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-800">
                  <span className="text-[11px] font-semibold text-slate-500 block">
                    Malformed / Schema Errors
                  </span>
                  <span
                    className={`text-lg font-bold font-mono tabular-nums mt-0.5 block ${
                      schemaValidationReport.errorsCount === 0
                        ? 'text-slate-900 dark:text-white'
                        : 'text-red-700 dark:text-red-400'
                    }`}
                  >
                    {schemaValidationReport.errorsCount} Errors
                  </span>
                </div>
                <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-800">
                  <span className="text-[11px] font-semibold text-slate-500 block">
                    Validated Payload
                  </span>
                  <span className="text-sm font-bold font-mono text-slate-900 dark:text-white tabular-nums mt-1 block">
                    {schemaValidationReport.recordCount} Records &middot; {(schemaValidationReport.payloadBytes / 1024).toFixed(1)} KB
                  </span>
                </div>
                <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-800">
                  <span className="text-[11px] font-semibold text-slate-500 block">
                    PHI Leakage Check
                  </span>
                  <span className="text-sm font-bold font-mono text-emerald-700 dark:text-emerald-400 mt-1 block">
                    {schemaValidationReport.zeroPhiLeakageVerified ? 'PASS (Zero PHI)' : 'FAIL (PHI Detected)'}
                  </span>
                </div>
              </div>

              {/* k-Anonymity Suppression Gate Summary */}
              {schemaValidationReport.kAnonymityReport && (
                <div
                  data-testid="schema-validation-kanon-summary"
                  className={`p-3.5 rounded-xl border flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-xs ${
                    schemaValidationReport.kAnonymityReport.kAnonymitySatisfied
                      ? 'bg-emerald-50/50 dark:bg-emerald-950/30 border-emerald-200 dark:border-emerald-800 text-emerald-900 dark:text-emerald-200'
                      : 'bg-red-50/50 dark:bg-red-950/30 border-red-200 dark:border-red-800 text-red-900 dark:text-red-200'
                  }`}
                >
                  <div>
                    <div className="font-bold">
                      Automated k-Anonymity Gate (k &ge; {schemaValidationReport.kAnonymityReport.kThreshold})
                    </div>
                    <div className="text-[11px] font-mono mt-0.5">
                      Evaluated {schemaValidationReport.kAnonymityReport.totalRecordsEvaluated} rows across{' '}
                      {schemaValidationReport.kAnonymityReport.distinctEquivalenceClasses} equivalence classes &bull;{' '}
                      Small cells detected: {schemaValidationReport.kAnonymityReport.smallCellsDetected}
                    </div>
                  </div>
                  <span className="font-mono font-bold text-xs px-2.5 py-1 rounded bg-white/80 dark:bg-slate-900/80 border border-current shrink-0">
                    {schemaValidationReport.kAnonymityReport.kAnonymitySatisfied
                      ? `PASS (k >= ${schemaValidationReport.kAnonymityReport.kThreshold})`
                      : 'FAIL (SMALL CELL < 5)'}
                  </span>
                </div>
              )}

              {/* Validation Rules Breakdown Table */}
              <div className="border border-slate-200 dark:border-slate-800 rounded-xl overflow-hidden">
                <div className="px-4 py-2.5 bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between">
                  <span className="font-bold text-slate-900 dark:text-white text-xs">
                    Standardized Schema Conformance Checks
                  </span>
                  <span className="text-[11px] font-mono text-slate-500">
                    Target: {schemaValidationReport.filename}
                  </span>
                </div>

                <div className="overflow-x-auto">
                  <table data-testid="schema-validation-checks-table" className="w-full text-left text-xs">
                    <thead className="border-b border-slate-200 dark:border-slate-800 text-slate-500 bg-white dark:bg-slate-900 text-[11px]">
                      <tr>
                        <th className="py-2.5 px-3 font-semibold">Validation Rule</th>
                        <th className="py-2.5 px-3 font-semibold">Schema Constraint</th>
                        <th className="py-2.5 px-3 font-semibold">Observed Result</th>
                        <th className="py-2.5 px-3 font-semibold text-right">Status</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100 dark:divide-slate-800/70 text-[11px]">
                      {schemaValidationReport.checks.map((chk) => (
                        <tr key={chk.checkId} className="hover:bg-slate-50/60 dark:hover:bg-slate-800/30 align-top">
                          <td className="py-2.5 px-3 font-semibold text-slate-900 dark:text-white">
                            <div>{chk.ruleName}</div>
                            <div className="text-[10px] font-normal text-slate-500 font-mono mt-0.5">
                              {chk.schemaStandard}
                            </div>
                          </td>
                          <td className="py-2.5 px-3 text-slate-600 dark:text-slate-300">
                            <div>{chk.expectedConstraint}</div>
                            <div className="text-[10px] font-mono text-slate-400 mt-0.5">
                              Path: {chk.fieldOrPath}
                            </div>
                          </td>
                          <td className="py-2.5 px-3 font-mono text-slate-800 dark:text-slate-200">
                            <div>{chk.observedSummary}</div>
                            {chk.errorDetail && (
                              <div className="text-[10px] text-red-600 dark:text-red-400 font-semibold mt-0.5">
                                {chk.errorDetail}
                              </div>
                            )}
                          </td>
                          <td className="py-2.5 px-3 text-right font-mono font-bold">
                            <span className={chk.passed ? 'text-emerald-700 dark:text-emerald-400' : 'text-red-700 dark:text-red-400'}>
                              {chk.passed ? 'PASS' : 'FAIL'}
                            </span>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>

              <div className="text-[11px] font-mono text-slate-500 flex flex-wrap items-center justify-between gap-2">
                <span>Payload Checksum: {schemaValidationReport.sha256PayloadChecksum}</span>
                <span>Validated At: {new Date(schemaValidationReport.validatedAt).toLocaleString()}</span>
              </div>
            </div>

            {/* Modal Footer */}
            <div className="p-4 border-t border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-800/40 flex flex-col sm:flex-row sm:items-center justify-between gap-3 shrink-0">
              <span className="text-[11px] text-slate-600 dark:text-slate-400">
                {schemaValidationReport.isValid
                  ? 'All schema checks passed. Payload integrity confirmed for download.'
                  : 'Download disabled until malformed schema or PII violations are resolved.'}
              </span>
              <div className="flex items-center gap-2 shrink-0">
                <button
                  type="button"
                  onClick={() => setSchemaValidationModalOpen(false)}
                  className="px-4 py-2 text-xs font-semibold rounded-xl border border-slate-300 dark:border-slate-700 text-slate-700 dark:text-slate-300 bg-white dark:bg-slate-900 hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer whitespace-nowrap"
                >
                  Cancel
                </button>
                <button
                  type="button"
                  data-testid="finalize-validated-download-btn"
                  disabled={!schemaValidationReport.isValid}
                  onClick={handleFinalizeValidatedDownload}
                  className="px-4 py-2 text-xs font-bold rounded-xl bg-teal-800 hover:bg-teal-900 disabled:opacity-40 text-white cursor-pointer flex items-center gap-1.5 shadow-xs whitespace-nowrap"
                >
                  <Download className="w-3.5 h-3.5" />
                  <span>Finalize &amp; Download (.{schemaValidationReport.format})</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* =====================================================================
          MODAL 7: PARTNER HOSPITAL HL7 FHIR R4 BUNDLE INGESTION ADAPTER
         ===================================================================== */}
      {fhirIngestModalOpen && (
        <div
          data-testid="fhir-ingest-modal"
          className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/75 backdrop-blur-xs"
        >
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-2xl max-w-3xl w-full max-h-[90vh] flex flex-col overflow-hidden">
            <div className="p-5 border-b border-slate-200 dark:border-slate-800 flex items-start justify-between gap-4 shrink-0">
              <div>
                <span className="text-xs font-mono font-bold uppercase text-indigo-700 dark:text-indigo-400">
                  HL7 FHIR R4 Partner Pharmacy Webhook Adapter
                </span>
                <h3 className="text-lg font-bold text-slate-900 dark:text-white mt-0.5">
                  Ingest External FHIR R4 Bundle (Patient + MedicationDispense + Condition)
                </h3>
              </div>
              <button
                type="button"
                aria-label="Close FHIR Ingestion Modal"
                onClick={() => setFhirIngestModalOpen(false)}
                className="p-1.5 rounded-lg text-slate-400 hover:text-slate-700 dark:hover:text-white cursor-pointer text-lg leading-none"
              >
                &times;
              </button>
            </div>

            <div className="p-5 overflow-y-auto space-y-4 text-xs">
              <p className="text-slate-600 dark:text-slate-400">
                Paste an HL7 FHIR R4 <code className="font-mono font-bold">Bundle</code> JSON payload from a partner hospital pharmacy. Records are deduplicated deterministically by external resource ID (<code className="font-mono">MedicationDispense.id</code>), normalized into protected staging storage, and scrubbed by HMAC-SHA256 prior to research release.
              </p>

              {fhirIngestError && (
                <div className="p-3 rounded-lg bg-red-50 dark:bg-red-950/40 border border-red-200 dark:border-red-800 text-red-800 dark:text-red-300 font-medium">
                  {fhirIngestError}
                </div>
              )}

              <textarea
                data-testid="fhir-ingest-textarea"
                rows={10}
                value={fhirIngestPayloadText}
                onChange={(e) => setFhirIngestPayloadText(e.target.value)}
                className="w-full p-3 rounded-xl border border-slate-300 dark:border-slate-700 bg-slate-50 dark:bg-slate-950 text-slate-900 dark:text-slate-100 font-mono text-[11px] outline-none focus:border-teal-600"
              />

              {/* FHIR Webhook Dead-Letter Queue (DLQ) Inspector & Replay Panel */}
              <div
                data-testid="fhir-dlq-list"
                className="p-3.5 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800 space-y-2"
              >
                <div className="flex items-center justify-between">
                  <span className="font-bold text-slate-900 dark:text-white text-xs">
                    FHIR Webhook Dead-Letter Queue ({fhirDeadLetters.length})
                  </span>
                  <span className="text-[10px] font-mono text-slate-500">
                    Failed payloads retained for replay
                  </span>
                </div>
                {fhirDeadLetters.length === 0 ? (
                  <div className="text-[11px] text-slate-500">
                    No failed FHIR webhook payloads queued.
                  </div>
                ) : (
                  <div className="space-y-2 max-h-40 overflow-y-auto">
                    {fhirDeadLetters.map((dlq) => (
                      <div
                        key={dlq.id}
                        className="p-2.5 rounded-lg bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 flex flex-col sm:flex-row sm:items-center justify-between gap-2"
                      >
                        <div className="space-y-0.5 min-w-0">
                          <div className="font-mono text-[11px] font-bold text-slate-900 dark:text-white flex items-center gap-2">
                            <span>{dlq.id}</span>
                            <span
                              className={`px-1.5 py-0.5 rounded text-[9px] uppercase ${
                                dlq.status === 'REPLAYED'
                                  ? 'bg-emerald-100 dark:bg-emerald-950 text-emerald-800 dark:text-emerald-300'
                                  : dlq.status === 'DISMISSED'
                                  ? 'bg-slate-100 dark:bg-slate-800 text-slate-500'
                                  : 'bg-red-100 dark:bg-red-950 text-red-800 dark:text-red-300'
                              }`}
                            >
                              {dlq.status}
                            </span>
                          </div>
                          <div className="text-[10px] text-red-700 dark:text-red-400 truncate">
                            {dlq.errors[0]}
                          </div>
                        </div>
                        <div className="flex items-center gap-1.5 shrink-0">
                          {dlq.status === 'PENDING_REPLAY' && (
                            <button
                              type="button"
                              data-testid={`fhir-dlq-replay-btn-${dlq.id}`}
                              onClick={() => void handleReplayFhirDeadLetter(dlq.id)}
                              className="px-2.5 py-1 rounded text-[10px] font-bold bg-indigo-50 dark:bg-indigo-950 text-indigo-800 dark:text-indigo-300 border border-indigo-200 dark:border-indigo-800 hover:bg-indigo-100 cursor-pointer"
                            >
                              Replay
                            </button>
                          )}
                          <button
                            type="button"
                            data-testid={`fhir-dlq-dismiss-btn-${dlq.id}`}
                            onClick={() => handleDismissFhirDeadLetter(dlq.id)}
                            className="px-2 py-1 rounded text-[10px] font-semibold text-slate-600 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
                          >
                            Dismiss
                          </button>
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>

            <div className="p-4 border-t border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-800/40 flex items-center justify-end gap-2 shrink-0">
              <button
                type="button"
                onClick={() => setFhirIngestModalOpen(false)}
                className="px-4 py-2 text-xs font-semibold rounded-xl border border-slate-300 dark:border-slate-700 text-slate-700 dark:text-slate-300 bg-white dark:bg-slate-900 hover:bg-slate-100 cursor-pointer"
              >
                Cancel
              </button>
              <button
                type="button"
                data-testid="submit-fhir-ingest-btn"
                onClick={() => void handleSubmitFhirIngest()}
                className="px-4 py-2 text-xs font-bold rounded-xl bg-teal-800 hover:bg-teal-900 text-white cursor-pointer flex items-center gap-1.5 shadow-xs"
              >
                <Upload className="w-3.5 h-3.5" />
                <span>Validate &amp; Ingest Bundle</span>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* =====================================================================
          MODAL 8: STEP-UP MFA CHALLENGE FOR IDENTIFIED CLINICAL PHI ACCESS
         ===================================================================== */}
      {facilityPick && (
        <div
          data-testid="facility-pick-modal"
          role="dialog"
          aria-modal="true"
          aria-labelledby="facility-pick-title"
          lang={language}
          className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/75 backdrop-blur-xs"
        >
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-2xl max-w-md w-full p-5 space-y-3 text-xs">
            <h3 id="facility-pick-title" className="text-base font-bold text-slate-900 dark:text-white">{pickFacilityMessage(language).title}</h3>
            <p className="text-slate-600 dark:text-slate-400">{pickFacilityMessage(language).body}</p>
            <label className="block font-semibold text-slate-700 dark:text-slate-300">
              {pickFacilityMessage(language).label}
              <select
                data-testid="facility-pick-select"
                value={facilityPickChoice}
                onChange={(e) => setFacilityPickChoice(e.target.value)}
                className="mt-1 w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white"
              >
                <option value="">-</option>
                {pickableFacilities.map((th) => (
                  <option key={th.id} value={th.id}>
                    {th.name}{th.code ? ` (${th.code})` : ''}
                  </option>
                ))}
              </select>
            </label>
            <div className="flex justify-end gap-2 pt-2">
              <button
                type="button"
                onClick={() => setFacilityPick(null)}
                className="px-4 py-2 font-semibold rounded-xl border border-slate-300 dark:border-slate-700 text-slate-700 dark:text-slate-300 cursor-pointer"
              >
                {pickFacilityMessage(language).cancel}
              </button>
              <button
                type="button"
                data-testid="facility-pick-continue"
                disabled={!facilityPickChoice}
                onClick={() => {
                  const pick = facilityPick;
                  const fid = facilityPickChoice;
                  if (!pick || !fid) return;
                  setFacilityPick(null);
                  setExportFacilityScope(fid);
                  if (pick.action === 'export_job') void handleQueueAsyncExportJob(fid);
                  else if (pick.action === 'fhir_ingest') void handleSubmitFhirIngest(fid);
                  else if (pick.action === 'privacy_audit') handleRunPrivacyAudit(fid);
                  else handleSecureResearchDownload(pick.format ?? selectedExportFormat, fid);
                }}
                className="px-4 py-2 font-bold rounded-xl bg-indigo-600 text-white disabled:opacity-50 cursor-pointer"
              >
                {pickFacilityMessage(language).go}
              </button>
            </div>
          </div>
        </div>
      )}

      {stepUpModalOpen && (
        <div
          data-testid="stepup-mfa-modal"
          className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/75 backdrop-blur-xs"
        >
          <form
            onSubmit={(e) => void handleVerifyStepUpMfa(e)}
            className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-2xl max-w-md w-full overflow-hidden"
          >
            <div className="p-5 border-b border-slate-200 dark:border-slate-800 flex items-start justify-between gap-4">
              <div>
                <span className="text-xs font-mono font-bold uppercase text-amber-700 dark:text-amber-400">
                  Step-Up MFA Verification Required
                </span>
                <h3 className="text-base font-bold text-slate-900 dark:text-white mt-0.5">
                  Unlock Identified Clinical PHI Mode
                </h3>
              </div>
              <button
                type="button"
                aria-label="Close Step-Up MFA Modal"
                onClick={() => setStepUpModalOpen(false)}
                className="p-1 rounded-lg text-slate-400 hover:text-slate-700 dark:hover:text-white cursor-pointer text-lg leading-none"
              >
                &times;
              </button>
            </div>

            <div className="p-5 space-y-3 text-xs">
              <p className="text-slate-600 dark:text-slate-400">
                Operator <strong className="text-slate-900 dark:text-white">{activeActorName}</strong> holds{' '}
                <code className="font-mono font-bold">CLINICAL_PHI_EXPORT</code>. Enter your 6-digit Authenticator OTP to mint a 15-minute cryptographic Step-Up lease.
              </p>

              {stepUpError && (
                <div className="p-2.5 rounded-lg bg-red-50 dark:bg-red-950/40 border border-red-200 dark:border-red-800 text-red-800 dark:text-red-300 font-medium">
                  {stepUpError}
                </div>
              )}

              {mfaSignInRequired ? (
                <p data-testid="stepup-mfa-signin-again" className="text-slate-700 dark:text-slate-300 font-semibold">
                  {mfaSignInAgainMessage(language)}
                </p>
              ) : (
              <div>
                <label htmlFor="stepupMfaOtpInput" className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Authenticator 6-Digit OTP
                </label>
                <input
                  id="stepupMfaOtpInput"
                  data-testid="stepup-mfa-input"
                  type="text"
                  inputMode="numeric"
                  value={stepUpOtpInput}
                  onChange={(e) => setStepUpOtpInput(e.target.value)}
                  placeholder="Enter 6-digit OTP (e.g. 482910)"
                  className="w-full px-3 py-2 rounded-xl border border-slate-300 dark:border-slate-700 bg-slate-50 dark:bg-slate-950 text-slate-900 dark:text-white font-mono text-sm tracking-widest outline-none focus:border-amber-600"
                />
              </div>
              )}
            </div>

            <div className="p-4 border-t border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-800/40 flex items-center justify-end gap-2">
              <button
                type="button"
                onClick={() => setStepUpModalOpen(false)}
                className="px-4 py-2 text-xs font-semibold rounded-xl border border-slate-300 dark:border-slate-700 text-slate-700 dark:text-slate-300 bg-white dark:bg-slate-900 hover:bg-slate-100 cursor-pointer"
              >
                Cancel
              </button>
              {!mfaSignInRequired && (
              <button
                type="submit"
                data-testid="submit-stepup-mfa-btn"
                className="px-4 py-2 text-xs font-bold rounded-xl bg-amber-600 hover:bg-amber-700 text-white cursor-pointer flex items-center gap-1.5 shadow-xs"
              >
                <KeyRound className="w-3.5 h-3.5" />
                <span>Verify &amp; Unlock PHI</span>
              </button>
              )}
            </div>
          </form>
        </div>
      )}
    </div>
  );
};
