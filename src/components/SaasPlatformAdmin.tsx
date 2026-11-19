/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * SaaS Platform Super Admin & Multi-Tenant Headquarters Dashboard
 * Includes:
 * 1. Omniscient Master Multi-Tenant Clinical Observatory (Patients, Consultations, Notes, Prescriptions, Encounters, etc.)
 * 2. Automated Facility Onboarding Wizard (Schema & Admin Provisioning)
 * 3. Enterprise Audit Dashboard (Visual Charts & Drill-Down)
 * 4. Facility Registry (Status toggling, Tier, Last Login, Quick Actions)
 * 5. Global Data Audit Log (Secure Cryptographic Trail)
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo, useEffect } from 'react';
import {
  Globe2,
  Building2,
  ShieldCheck,
  Users,
  Bed,
  CreditCard,
  Plus,
  Search,
  Filter,
  CheckCircle2,
  AlertTriangle,
  Trash2,
  Edit,
  ExternalLink,
  RefreshCw,
  Server,
  Activity,
  Layers,
  Database,
  Sliders,
  DollarSign,
  TrendingUp,
  FileSpreadsheet,
  X,
  Check,
  Phone,
  Mail,
  MapPin,
  Calendar,
  Stethoscope,
  Pill,
  ClipboardList,
  TestTube2,
  Eye,
  KeyRound,
  Lock,
  PauseCircle,
  PlayCircle,
  History,
  FileText,
  ChevronRight,
  Sparkles,
  BarChart3,
  PieChart,
  Truck,
  Scale,
} from 'lucide-react';
import {
  Language,
  TenantHospital,
  TenantSubscriptionPlan,
  TenantSubscriptionStatus,
  PlatformGlobalAuditEntry,
  ClinicalEncounter,
  Patient,
  FacilityDataLicensingAgreement,
  CompensationModelType,
  LicensePurpose,
  InKindCatalogProduct,
  CompensationDistributionPartner,
} from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { usePlanPrices } from '../pricing/usePlanPrices.ts';
import { createResearchOpsApi } from '../api/researchOpsApi';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { TenantFlagsPanel } from './TenantFlagsPanel.tsx';
import { BillingTermsPanel, SubscriptionPaymentsPanel } from './BillingAdminPanel.tsx';
import { createControlPlaneApi, type CpTenant, type CpImpersonationGrant, type CpProvisionRequest } from '../api/controlPlaneApi';

/** Server tenant -> registry row. Fields the control plane does not report stay empty/zero and are listed in D191 (never estimated). */
function fromCpTenant(t: CpTenant): TenantHospital {
  return {
    id: t.tenantId, name: t.displayName, legalEntity: t.legalEntity ?? '', code: t.minsanteCode ?? '',
    category: (t.category ?? 'District Hospital') as TenantHospital['category'], region: t.region ?? '', district: t.district ?? '',
    address: t.address ?? '', directorName: '', directorEmail: '', directorPhone: '', bedCapacity: t.bedCapacity ?? 0,
    activeStaff: 0, monthlyPatients: 0, subscriptionPlan: (t.planId ?? '') as TenantHospital['subscriptionPlan'],
    subscriptionStatus: (t.status ?? 'pending') as TenantHospital['subscriptionStatus'], monthlyFeeXaf: t.monthlyFeeXaf ?? 0,
    currency: 'XAF', billingCycle: t.billingCycle ?? 'monthly', lastSyncTimestamp: '', syncHealth: 'offline', edgeStorageMb: 0,
    activeModules: t.activeModules ?? [], createdAt: t.createdAt ?? '',
  } as TenantHospital;
}

/** Shown for SaaS console actions the control-plane API does not offer (licensing hub writes). */
export const CONTROL_PLANE_REFUSED = 'This action is not available in the server control plane yet; nothing was changed.';

interface SaasPlatformAdminProps {
  language: Language;
  onSelectTab: (tab: string) => void;
  onDataMutated?: () => void;
}

export const SaasPlatformAdmin: React.FC<SaasPlatformAdminProps> = ({
  language,
  onSelectTab,
  onDataMutated,
}) => {
  const planPrices = usePlanPrices();
  // Navigation tabs within SaasPlatformAdmin
  const [activeTab, setActiveTab] = useState<
    'observatory' | 'analytics' | 'registry' | 'audit' | 'subscriptions' | 'licensing-hub'
  >('observatory');

  // Multi-tenant state
  const [offlineTenants, setTenants] = useState<TenantHospital[]>(() => offlineDb.getTenantHospitals());
  // D191: api.platform_admin ON => control plane (tenants, metrics, plans, subscription, provision, impersonation). OFF => offline console.
  const cp = useModuleApi('platform_admin', createControlPlaneApi);
  // api.research_ctms ON => compensation claims/payouts are server-authoritative (LicensingAgreementsController); offline balance untouched.
  const researchApi = useModuleApi('research_ctms', createResearchOpsApi);
  const cpTenants = useApiRead(cp, async (a) => (await a.listTenants({ limit: 200 })).items.map(fromCpTenant));
  const cpMetrics = useApiRead(cp, async (a) => [await a.getMetrics()]);
  const cpPlans = useApiRead(cp, async (a) => await a.listPlans());
  const tenants = cpTenants.items ?? offlineTenants;
  const cpProvisionWrite = useIdempotentWrite();
  const [cpError, setCpError] = useState<string | null>(null);
  const [deprovisionReason, setDeprovisionReason] = useState('');
  const [impersonating, setImpersonating] = useState<TenantHospital | null>(null);
  const [impersonationReason, setImpersonationReason] = useState('');
  /** Active grant: session id + expiry only (the grant carries no token; nothing is persisted). */
  const [activeGrant, setActiveGrant] = useState<(CpImpersonationGrant & { tenantName: string }) | null>(null);
  const cpRefuse = () => { if (cp) { setCpError(CONTROL_PLANE_REFUSED); return true; } return false; };
  const cpFail = (what: string) => (e: unknown) => setCpError(`${what}: ${problemMessage(e)}`);
  const [selectedFacilityScope, setSelectedFacilityScope] = useState<string>('all');
  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState('all');
  const [regionFilter, setRegionFilter] = useState('all');

  // Data Licensing Hub State
  const [selectedLicensingFacilityId, setSelectedLicensingFacilityId] = useState<string>(() => {
    const list = offlineDb.getTenantHospitals();
    return list[0]?.id || 'fac-cm-dla-01';
  });
  const [licensingAgreements, setLicensingAgreements] = useState<FacilityDataLicensingAgreement[]>(() =>
    offlineDb.getFacilityLicensingAgreements()
  );
  const [distributionPartners] = useState<CompensationDistributionPartner[]>(() =>
    offlineDb.getDistributionPartners()
  );
  const [inKindCatalog] = useState<InKindCatalogProduct[]>(() =>
    offlineDb.getInKindCatalog()
  );

  // Signing and Compensation Modals / Inputs
  const [isSigningModalOpen, setIsSigningModalOpen] = useState(false);
  const [isClaimProductModalOpen, setIsClaimProductModalOpen] = useState(false);
  const [isCashPayoutModalOpen, setIsCashPayoutModalOpen] = useState(false);
  const [selectedCatalogProduct, setSelectedCatalogProduct] = useState<InKindCatalogProduct | null>(null);
  const [claimQuantity, setClaimQuantity] = useState<number>(1);
  const [payoutAmountXaf, setPayoutAmountXaf] = useState<number>(0);
  const [payoutChannel, setPayoutChannel] = useState<'bank_transfer' | 'mtn_momo' | 'orange_money'>('mtn_momo');
  const [payoutRecipient, setPayoutRecipient] = useState<string>('+237 677 888 999');

  const currentAgreement = useMemo(() => {
    return (
      licensingAgreements.find((a) => a.facilityId === selectedLicensingFacilityId) ||
      offlineDb.getFacilityLicensingAgreement(selectedLicensingFacilityId)
    );
  }, [licensingAgreements, selectedLicensingFacilityId]);

  const [signatoryNameInput, setSignatoryNameInput] = useState(currentAgreement?.signatoryDirectorName || '');
  const [signatoryTitleInput, setSignatoryTitleInput] = useState(currentAgreement?.signatoryTitle || 'Directeur Général');
  const [hasAgreedToDuaTerms, setHasAgreedToDuaTerms] = useState(false);

  useEffect(() => {
    if (currentAgreement) {
      setSignatoryNameInput(currentAgreement.signatoryDirectorName || '');
      setSignatoryTitleInput(currentAgreement.signatoryTitle || 'Directeur Général');
    }
  }, [currentAgreement]);

  // Clinical Observatory Sub-view
  const [observatorySection, setObservatorySection] = useState<
    'consultations' | 'patients' | 'prescriptions' | 'triage' | 'lab' | 'admissions' | 'staff'
  >('consultations');

  // Modals
  const [isOnboardingWizardOpen, setIsOnboardingWizardOpen] = useState(false);
  const [onboardingStep, setOnboardingStep] = useState(1);
  const [inspectingEncounter, setInspectingEncounter] = useState<any | null>(null);
  const [inspectingPatient, setInspectingPatient] = useState<any | null>(null);
  const [editingTenant, setEditingTenant] = useState<TenantHospital | null>(null);
  const [deletingTenant, setDeletingTenant] = useState<TenantHospital | null>(null);
  const [toastMessage, setToastMessage] = useState<string | null>(null);
  const [lastRefreshedAt, setLastRefreshedAt] = useState<string>(
    new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' })
  );

  // Facility Onboarding Wizard Form State
  const [wizardForm, setWizardForm] = useState({
    name: '',
    legalEntity: '',
    code: 'MIN-',
    category: 'District Hospital' as TenantHospital['category'],
    region: 'Centre',
    district: 'Yaoundé II',
    address: '',
    directorName: '',
    directorEmail: '',
    directorPhone: '+237 6',
    adminEmail: '',
    adminName: '',
    adminPassword: '',
    bedCapacity: 60,
    subscriptionPlan: 'District Hospital Tier' as TenantSubscriptionPlan,
    monthlyFeeXaf: 0,
    selectedModules: ['Pharmacy Store', 'Inpatient Wards (IPD)', 'DHIS2 Export', 'Telehealth'],
  });

  // Audit Logs State
  const [auditActionFilter, setAuditActionFilter] = useState<string>('all');
  const [auditLogs, setAuditLogs] = useState<PlatformGlobalAuditEntry[]>(() =>
    offlineDb.getGlobalAuditLogs()
  );

  // Master records
  const masterData = useMemo(() => {
    return offlineDb.getOmniscientMasterRecords(selectedFacilityScope);
  }, [tenants, selectedFacilityScope]);

  // Real-time Platform Metrics
  const metrics = useMemo(() => {
    const server = cpMetrics.items?.[0];
    // Server metrics carry no patient throughput: shown as n/a, never estimated (D191).
    if (server) return { ...server, totalMonthlyPatients: null as number | null };
    return offlineDb.getPlatformMetrics() as ReturnType<typeof offlineDb.getPlatformMetrics> & { totalMonthlyPatients: number | null };
  }, [tenants, cpMetrics.items]);

  const triggerToast = (msg: string) => {
    setToastMessage(msg);
    setTimeout(() => setToastMessage(null), 4000);
  };

  const handleRefresh = () => {
    setTenants(offlineDb.getTenantHospitals());
    setAuditLogs(offlineDb.getGlobalAuditLogs());
    setLicensingAgreements(offlineDb.getFacilityLicensingAgreements());
    setLastRefreshedAt(
      new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' })
    );
    triggerToast('Platform-wide data and cross-facility records synchronized in real time');
    if (onDataMutated) onDataMutated();
  };

  // Data Licensing Hub Handlers
  const handleToggleLicenseType = (
    type: FacilityDataLicensingAgreement['licenseType'],
    purposes: LicensePurpose[]
  ) => {
    if (cpRefuse()) return;
    const updated = offlineDb.updateFacilityLicensingAgreement({
      facilityId: selectedLicensingFacilityId,
      licenseType: type,
      purposesAllowed: purposes,
    });
    setLicensingAgreements(offlineDb.getFacilityLicensingAgreements());
    setAuditLogs(offlineDb.getGlobalAuditLogs());
    triggerToast(`License type updated to "${type}" for ${updated.facilityName}`);
    if (onDataMutated) onDataMutated();
  };

  const handleToggleCompensationModel = (
    model: CompensationModelType,
    preferredCategory?: 'Medications' | 'Beds & Furniture' | 'Diagnostic Equipment',
    partnerId?: string
  ) => {
    if (cpRefuse()) return;
    const updated = offlineDb.updateFacilityLicensingAgreement({
      facilityId: selectedLicensingFacilityId,
      compensationModel: model,
      preferredInKindCategory: preferredCategory,
      preferredPartnerId: partnerId,
    });
    setLicensingAgreements(offlineDb.getFacilityLicensingAgreements());
    setAuditLogs(offlineDb.getGlobalAuditLogs());
    triggerToast(`Compensation model set to "${model.replace(/_/g, ' ').toUpperCase()}" for ${updated.facilityName}`);
    if (onDataMutated) onDataMutated();
  };

  const handleSignAgreement = (e: React.FormEvent) => {
    e.preventDefault();
    if (cpRefuse()) return;
    if (!signatoryNameInput.trim()) {
      triggerToast('Please specify the authorized signatory Director name');
      return;
    }
    const signed = offlineDb.signFacilityLicensingAgreement(
      selectedLicensingFacilityId,
      signatoryNameInput.trim(),
      signatoryTitleInput.trim() || 'Directeur Médical'
    );
    setLicensingAgreements(offlineDb.getFacilityLicensingAgreements());
    setAuditLogs(offlineDb.getGlobalAuditLogs());
    setIsSigningModalOpen(false);
    triggerToast(`HIPAA Data Licensing Agreement signed and ratified for ${signed.facilityName}!`);
    if (onDataMutated) onDataMutated();
  };

  const handleClaimProduct = (e: React.FormEvent) => {
    e.preventDefault();
    if (cpRefuse()) return;
    if (!selectedCatalogProduct) return;
    if (researchApi) {
      const product = selectedCatalogProduct;
      researchApi.claimInKind(selectedLicensingFacilityId, { productId: product.id, quantity: claimQuantity }).then(
        (entry) => { setIsClaimProductModalOpen(false); triggerToast(`Claim recorded for ${claimQuantity}x ${product.name} (Ref: ${entry.reference ?? entry.id})`); if (onDataMutated) onDataMutated(); },
        (e) => triggerToast(problemMessage(e)),
      );
      return;
    }
    const result = offlineDb.claimInKindCompensation(
      selectedLicensingFacilityId,
      selectedCatalogProduct.id,
      claimQuantity
    );
    if (result.success && result.delivery) {
      setLicensingAgreements(offlineDb.getFacilityLicensingAgreements());
      setAuditLogs(offlineDb.getGlobalAuditLogs());
      setIsClaimProductModalOpen(false);
      triggerToast(`Order placed for ${claimQuantity}x ${selectedCatalogProduct.name} (Tracking: ${result.delivery.trackingNumber})`);
      if (onDataMutated) onDataMutated();
    } else {
      triggerToast(result.error || 'Failed to order equipment/medications');
    }
  };

  const handleCashPayout = (e: React.FormEvent) => {
    e.preventDefault();
    if (cpRefuse()) return;
    if (researchApi) {
      researchApi.requestCashPayout(selectedLicensingFacilityId, { amountXaf: payoutAmountXaf, payoutMethod: payoutChannel, accountDetails: payoutRecipient }).then(
        (entry) => { setIsCashPayoutModalOpen(false); triggerToast(`Payout instruction recorded: ${payoutAmountXaf.toLocaleString()} XAF (Ref: ${entry.reference ?? entry.id})`); if (onDataMutated) onDataMutated(); },
        (e) => triggerToast(problemMessage(e)),
      );
      return;
    }
    const result = offlineDb.claimCashCompensationPayout(
      selectedLicensingFacilityId,
      payoutAmountXaf,
      payoutChannel,
      payoutRecipient
    );
    if (result.success) {
      setLicensingAgreements(offlineDb.getFacilityLicensingAgreements());
      setAuditLogs(offlineDb.getGlobalAuditLogs());
      setIsCashPayoutModalOpen(false);
      triggerToast(`Disbursed ${payoutAmountXaf.toLocaleString()} XAF via ${payoutChannel} to ${payoutRecipient}`);
      if (onDataMutated) onDataMutated();
    } else {
      triggerToast(result.error || 'Failed to process cash payout');
    }
  };

  // Toggle Facility Status (Active / Suspended / Pending)
  const handleToggleStatus = (tenant: TenantHospital, newStatus: TenantSubscriptionStatus) => {
    if (cp) {
      setCpError(null);
      cp.changeSubscription(tenant.id, { status: newStatus }).then(() => {
        cpTenants.reload(); cpMetrics.reload();
        triggerToast(`Facility ${tenant.name} status updated to "${newStatus.toUpperCase()}"`);
        if (onDataMutated) onDataMutated();
      }, cpFail('Status not changed'));
      return;
    }
    offlineDb.toggleFacilityStatus(tenant.id, newStatus);
    setTenants(offlineDb.getTenantHospitals());
    setAuditLogs(offlineDb.getGlobalAuditLogs());
    triggerToast(`Facility ${tenant.name} status updated to "${newStatus.toUpperCase()}"`);
    if (onDataMutated) onDataMutated();
  };

  // Automated Facility Onboarding Flow Execution
  const handleCompleteOnboardingWizard = (e: React.FormEvent) => {
    e.preventDefault();
    if (!wizardForm.name || !wizardForm.code || !wizardForm.adminEmail) return;
    if (cp) {
      // No password is sent (identity provider owns credentials); plan must exist on the server; fee only if typed (D191).
      const plan = (cpPlans.items ?? []).find((pl) => pl.name === wizardForm.subscriptionPlan || pl.id === wizardForm.subscriptionPlan);
      if (!plan) { setCpError(`Facility not provisioned: plan "${wizardForm.subscriptionPlan}" is not configured on the server.`); return; }
      const tenantId = wizardForm.code.toLowerCase().replace(/[^a-z0-9_-]+/g, '-').replace(/^-+|-+$/g, '');
      const input: CpProvisionRequest = {
        tenantId, displayName: wizardForm.name, legalEntity: wizardForm.legalEntity || null, minsanteCode: wizardForm.code,
        category: wizardForm.category, region: wizardForm.region, district: wizardForm.district, address: wizardForm.address,
        directorName: wizardForm.directorName || null, directorEmail: wizardForm.directorEmail || null, directorPhone: wizardForm.directorPhone || null,
        adminEmail: wizardForm.adminEmail, adminName: wizardForm.adminName, bedCapacity: wizardForm.bedCapacity,
        activeModules: wizardForm.selectedModules, planId: plan.id, monthlyFeeXaf: wizardForm.monthlyFeeXaf,
      };
      setCpError(null);
      cpProvisionWrite(input, (key) => cp.provisionTenant(input, key)).then((t) => {
        cpTenants.reload(); cpMetrics.reload();
        setIsOnboardingWizardOpen(false); setOnboardingStep(1);
        triggerToast(`Provisioned ${t.displayName} (tenant ${t.tenantId}); feature flags start OFF.`);
        if (onDataMutated) onDataMutated();
      }, cpFail('Facility not provisioned'));
      return;
    }

    const result = offlineDb.provisionNewFacilityWithSchemaAndAdmin({
      name: wizardForm.name,
      legalEntity: wizardForm.legalEntity || wizardForm.name,
      code: wizardForm.code,
      category: wizardForm.category,
      region: wizardForm.region,
      district: wizardForm.district,
      address: wizardForm.address || `${wizardForm.district}, Cameroon`,
      directorName: wizardForm.directorName || 'Medical Director',
      directorEmail: wizardForm.directorEmail || wizardForm.adminEmail,
      directorPhone: wizardForm.directorPhone,
      adminEmail: wizardForm.adminEmail,
      adminName: wizardForm.adminName || 'Facility Administrator',
      adminPassword: wizardForm.adminPassword || 'AdminPass2026!',
      bedCapacity: wizardForm.bedCapacity,
      subscriptionPlan: wizardForm.subscriptionPlan,
      monthlyFeeXaf: wizardForm.monthlyFeeXaf,
      initialModules: wizardForm.selectedModules,
    });

    setTenants(offlineDb.getTenantHospitals());
    setAuditLogs(offlineDb.getGlobalAuditLogs());
    setIsOnboardingWizardOpen(false);
    setOnboardingStep(1);
    triggerToast(
      `Provisioned clinic ${result.tenant.name} with SQLite schema key [${result.schemaKey}] and Admin [${result.adminUser.email}]`
    );
    if (onDataMutated) onDataMutated();
  };

  const handleDeleteTenant = () => {
    if (!deletingTenant) return;
    if (cp) {
      // Soft, final de-provisioning with a required reason; the tenant row is kept (no hard delete).
      if (deprovisionReason.trim().length < 10) { setCpError('A de-provisioning reason of at least 10 characters is required.'); return; }
      const t = deletingTenant;
      setCpError(null);
      cp.changeSubscription(t.id, { status: 'deprovisioned', reason: deprovisionReason.trim() }).then(() => {
        cpTenants.reload(); cpMetrics.reload();
        triggerToast(`De-provisioned ${t.name} (record kept)`);
        setDeletingTenant(null); setDeprovisionReason('');
        if (onDataMutated) onDataMutated();
      }, cpFail('Tenant not de-provisioned'));
      return;
    }
    offlineDb.deleteTenantHospital(deletingTenant.id);
    setTenants(offlineDb.getTenantHospitals());
    setAuditLogs(offlineDb.getGlobalAuditLogs());
    triggerToast(`De-provisioned and removed ${deletingTenant.name}`);
    setDeletingTenant(null);
    if (onDataMutated) onDataMutated();
  };

  const handleStartImpersonation = () => {
    if (!cp || !impersonating) return;
    const t = impersonating;
    setCpError(null);
    cp.startImpersonation(t.id, { reason: impersonationReason.trim() }).then((g) => {
      setActiveGrant({ ...g, tenantName: t.name });
      setImpersonating(null); setImpersonationReason('');
    }, cpFail('Impersonation refused'));
  };

  const handleEndImpersonation = () => {
    if (!cp || !activeGrant) return;
    cp.endImpersonation(activeGrant.sessionId).then(() => setActiveGrant(null), cpFail('Impersonation not ended'));
  };

  const handleImpersonateTenant = (tenant: TenantHospital) => {
    if (cp) { setCpError(null); setImpersonating(tenant); return; }
    offlineDb.impersonateTenant(tenant.id);
    triggerToast(`Switched active workspace to ${tenant.name}. Loading facility console...`);
    setTimeout(() => {
      onSelectTab('facility');
    }, 600);
    if (onDataMutated) onDataMutated();
  };

  // Filtered Registry Clinics
  const filteredTenants = useMemo(() => {
    return tenants.filter((t) => {
      const matchSearch =
        !searchQuery.trim() ||
        t.name.toLowerCase().includes(searchQuery.toLowerCase()) ||
        t.code.toLowerCase().includes(searchQuery.toLowerCase()) ||
        t.directorName.toLowerCase().includes(searchQuery.toLowerCase()) ||
        t.district.toLowerCase().includes(searchQuery.toLowerCase());

      const matchRegion = regionFilter === 'all' || t.region === regionFilter;
      const matchStatus = statusFilter === 'all' || t.subscriptionStatus === statusFilter;

      return matchSearch && matchRegion && matchStatus;
    });
  }, [tenants, searchQuery, regionFilter, statusFilter]);

  // Filtered Audit Logs
  const filteredAuditLogs = useMemo(() => {
    return auditLogs.filter((log) => {
      const matchAction = auditActionFilter === 'all' || log.actionType === auditActionFilter;
      const matchFacility =
        selectedFacilityScope === 'all' || log.facilityId === selectedFacilityScope;
      return matchAction && matchFacility;
    });
  }, [auditLogs, auditActionFilter, selectedFacilityScope]);

  return (
    <div className="p-4 md:p-6 space-y-6 max-w-7xl mx-auto">
      {(cpTenants.loadError || cpMetrics.loadError) && (
        <div role="alert" className="p-3 rounded-xl bg-amber-50 border border-amber-200 text-xs text-amber-900">
          Control plane unavailable ({cpTenants.loadError || cpMetrics.loadError}). Showing the offline copy on this device.
        </div>
      )}
      {cpError && (
        <div role="alert" className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-xs text-rose-900">{cpError}</div>
      )}
      {activeGrant && (
        <div role="status" className="p-3 rounded-xl bg-indigo-50 border border-indigo-200 text-xs text-indigo-900 flex items-center justify-between gap-3">
          <span>Impersonating <strong>{activeGrant.tenantName}</strong> (session {activeGrant.sessionId}) until <strong>{new Date(activeGrant.expiresAt).toLocaleString()}</strong>; roles: {activeGrant.grantedRoles.join(', ')}.</span>
          <button type="button" onClick={handleEndImpersonation} className="px-3 py-1.5 rounded-lg bg-indigo-700 text-white font-bold">End impersonation</button>
        </div>
      )}
      {impersonating && (
        <div className="fixed inset-0 z-50 bg-black/50 flex items-center justify-center p-4">
          <div className="bg-white dark:bg-slate-900 rounded-xl p-6 max-w-md w-full space-y-3">
            <h3 className="text-base font-bold">Impersonate {impersonating.name}</h3>
            <p className="text-xs text-slate-600">A reason (10-300 characters) is required and audited. The session is time-boxed by the server.</p>
            <textarea aria-label="Impersonation reason" value={impersonationReason} onChange={(e) => setImpersonationReason(e.target.value)} className="w-full border rounded-lg p-2 text-xs" maxLength={300} />
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setImpersonating(null)} className="px-3 py-2 text-xs border rounded-lg">Cancel</button>
              <button type="button" disabled={impersonationReason.trim().length < 10} onClick={handleStartImpersonation} className="px-3 py-2 text-xs rounded-lg bg-teal-700 text-white font-bold disabled:opacity-50">Start time-boxed session</button>
            </div>
          </div>
        </div>
      )}
      {cp && cpTenants.items && (
        <TenantFlagsPanel cp={cp} tenants={cpTenants.items.map((t) => ({ id: t.id, name: t.name }))} />
      )}
      {/* api.platform_admin ON only: both render nothing when OFF */}
      <BillingTermsPanel language={language} tenants={cpTenants.items?.map((t) => ({ id: t.id, name: t.name }))} />
      <SubscriptionPaymentsPanel language={language} tenants={cpTenants.items?.map((t) => ({ id: t.id, name: t.name }))} />
      {/* Toast Notification */}
      {toastMessage && (
        <div className="fixed bottom-6 right-6 z-50 p-3.5 rounded-xl bg-teal-900 text-white border border-teal-700 shadow-xl flex items-center gap-2.5 text-xs font-semibold animate-in fade-in slide-in-from-bottom-2">
          <CheckCircle2 className="w-4 h-4 text-teal-300 shrink-0" />
          <span>{toastMessage}</span>
        </div>
      )}

      {/* Global Super Admin Header Banner */}
      <div className="glass-white p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs flex flex-col lg:flex-row lg:items-center justify-between gap-4">
        <div>
          <div className="flex flex-wrap items-center gap-2">
            <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-indigo-50 dark:bg-indigo-950/60 text-indigo-800 dark:text-indigo-300 border border-indigo-200 dark:border-indigo-800">
              <Globe2 className="w-3.5 h-3.5" /> Opes Health Systems Global Cloud HQ
            </span>
            <span className="px-2 py-0.5 text-xs font-bold rounded-full bg-emerald-50 text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800">
              Omniscient Super Admin Mode (All Facilities)
            </span>
          </div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900 dark:text-white mt-1">
            SaaS Platform Multi-Tenant Master Operations
          </h1>
          <p className="text-xs text-slate-600 dark:text-slate-400">
            Cross-facility clinical observatory, automated facility onboarding wizard, enterprise audit analytics, and secure cryptographic logs.
          </p>
        </div>

        {/* Global Facility Scope Filter & Actions */}
        <div className="flex flex-wrap items-center gap-2 shrink-0">
          <div className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 shadow-xs">
            <Building2 className="w-3.5 h-3.5 text-indigo-600 shrink-0" />
            <span className="text-xs font-semibold text-slate-600 dark:text-slate-400">Scope:</span>
            <select
              value={selectedFacilityScope}
              onChange={(e) => setSelectedFacilityScope(e.target.value)}
              className="text-xs font-bold text-slate-900 dark:text-white bg-transparent border-none outline-none cursor-pointer"
            >
              <option value="all">🌐 All 10 Facilities (Global Federation)</option>
              {tenants.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.name} ({t.code})
                </option>
              ))}
            </select>
          </div>

          <button
            onClick={handleRefresh}
            className="px-3 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-xs font-semibold text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800 flex items-center gap-1.5 transition-colors cursor-pointer shadow-xs"
            title="Refresh telemetry and clinical caches"
          >
            <RefreshCw className="w-3.5 h-3.5 text-teal-600" />
            <span>Sync ({lastRefreshedAt})</span>
          </button>

          <button
            onClick={() => {
              setOnboardingStep(1);
              setIsOnboardingWizardOpen(true);
            }}
            className="px-3.5 py-1.5 rounded-lg bg-teal-800 hover:bg-teal-900 text-white text-xs font-bold flex items-center gap-1.5 transition-colors cursor-pointer shadow-xs"
          >
            <Sparkles className="w-3.5 h-3.5 text-teal-300" />
            <span>Facility Onboarding Wizard</span>
          </button>
        </div>
      </div>

      {/* Primary Module Navigation Tabs */}
      <div className="flex flex-wrap items-center gap-2 border-b border-slate-200 dark:border-slate-800 pb-3">
        <button
          onClick={() => setActiveTab('observatory')}
          className={`px-3.5 py-2 rounded-xl text-xs font-bold transition-all flex items-center gap-2 cursor-pointer ${
            activeTab === 'observatory'
              ? 'bg-teal-800 text-white shadow-xs'
              : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800'
          }`}
        >
          <Stethoscope className="w-4 h-4 text-teal-300" />
          <span>Cross-Facility Master Clinical Vault</span>
          <span className="px-1.5 py-0.2 rounded-full text-[10px] font-mono bg-teal-950 text-teal-200">
            {masterData.encounters.length} Encounters
          </span>
        </button>

        <button
          onClick={() => setActiveTab('analytics')}
          className={`px-3.5 py-2 rounded-xl text-xs font-bold transition-all flex items-center gap-2 cursor-pointer ${
            activeTab === 'analytics'
              ? 'bg-teal-800 text-white shadow-xs'
              : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800'
          }`}
        >
          <BarChart3 className="w-4 h-4 text-indigo-400" />
          <span>Enterprise Audit Dashboard (Visual Charts)</span>
        </button>

        <button
          onClick={() => setActiveTab('registry')}
          className={`px-3.5 py-2 rounded-xl text-xs font-bold transition-all flex items-center gap-2 cursor-pointer ${
            activeTab === 'registry'
              ? 'bg-teal-800 text-white shadow-xs'
              : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800'
          }`}
        >
          <Building2 className="w-4 h-4 text-emerald-400" />
          <span>Facility Registry & Actions</span>
          <span className="px-1.5 py-0.2 rounded-full text-[10px] font-mono bg-slate-200 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
            {tenants.length} Clinics
          </span>
        </button>

        <button
          onClick={() => setActiveTab('audit')}
          className={`px-3.5 py-2 rounded-xl text-xs font-bold transition-all flex items-center gap-2 cursor-pointer ${
            activeTab === 'audit'
              ? 'bg-teal-800 text-white shadow-xs'
              : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800'
          }`}
        >
          <History className="w-4 h-4 text-amber-400" />
          <span>Global Data Audit Log (SHA-256 Trail)</span>
        </button>

        <button
          onClick={() => setActiveTab('subscriptions')}
          className={`px-3.5 py-2 rounded-xl text-xs font-bold transition-all flex items-center gap-2 cursor-pointer ${
            activeTab === 'subscriptions'
              ? 'bg-teal-800 text-white shadow-xs'
              : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800'
          }`}
        >
          <DollarSign className="w-4 h-4 text-emerald-400" />
          <span>MRR &amp; Subscription Invoices</span>
        </button>

        <button
          onClick={() => setActiveTab('licensing-hub')}
          className={`px-3.5 py-2 rounded-xl text-xs font-bold transition-all flex items-center gap-2 cursor-pointer ${
            activeTab === 'licensing-hub'
              ? 'bg-teal-800 text-white shadow-xs'
              : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800'
          }`}
        >
          <ShieldCheck className="w-4 h-4 text-emerald-400" />
          <span>Data Licensing Hub</span>
          <span className="px-1.5 py-0.2 rounded-full text-[10px] font-mono bg-emerald-950 text-emerald-200">
            HIPAA DUA
          </span>
        </button>

        <button
          onClick={() => onSelectTab('pharmacy-data-engine')}
          className="px-3.5 py-2 rounded-xl text-xs font-bold transition-all flex items-center gap-2 cursor-pointer bg-gradient-to-r from-teal-800 to-emerald-800 text-white shadow-xs hover:from-teal-900 hover:to-emerald-900"
        >
          <Pill className="w-4 h-4 text-teal-300" />
          <span>Pharmacy Data Engine &amp; Ingestion</span>
          <span className="px-1.5 py-0.2 rounded-full text-[10px] font-mono bg-white/20 text-white">
            HIPAA Safe Harbor
          </span>
        </button>
      </div>

      {/* =========================================================================
          MODULE 1: MASTER MULTI-TENANT CLINICAL OBSERVATORY
          (Super Admin can see EVERYTHING in every facility: patients, consultations,
           consultation nodes, prescriptions, encounters, triage, labs, admissions)
         ========================================================================= */}
      {activeTab === 'observatory' && (
        <div className="space-y-4">
          {/* Sub-navigation pill selector */}
          <div className="bg-white dark:bg-slate-900 p-3 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs flex flex-wrap items-center justify-between gap-3">
            <div className="flex flex-wrap items-center gap-1.5 text-xs font-semibold">
              <button
                onClick={() => setObservatorySection('consultations')}
                className={`px-3 py-1.5 rounded-lg transition-colors cursor-pointer flex items-center gap-1.5 ${
                  observatorySection === 'consultations'
                    ? 'bg-teal-800 text-white'
                    : 'bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-200'
                }`}
              >
                <Stethoscope className="w-3.5 h-3.5" />
                <span>Consultations & Encounter Nodes ({masterData.encounters.length})</span>
              </button>

              <button
                onClick={() => setObservatorySection('patients')}
                className={`px-3 py-1.5 rounded-lg transition-colors cursor-pointer flex items-center gap-1.5 ${
                  observatorySection === 'patients'
                    ? 'bg-teal-800 text-white'
                    : 'bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-200'
                }`}
              >
                <Users className="w-3.5 h-3.5" />
                <span>Patients Received ({masterData.patients.length})</span>
              </button>

              <button
                onClick={() => setObservatorySection('prescriptions')}
                className={`px-3 py-1.5 rounded-lg transition-colors cursor-pointer flex items-center gap-1.5 ${
                  observatorySection === 'prescriptions'
                    ? 'bg-teal-800 text-white'
                    : 'bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-200'
                }`}
              >
                <Pill className="w-3.5 h-3.5" />
                <span>Prescriptions & Pharmacy ({masterData.prescriptions.length})</span>
              </button>

              <button
                onClick={() => setObservatorySection('triage')}
                className={`px-3 py-1.5 rounded-lg transition-colors cursor-pointer flex items-center gap-1.5 ${
                  observatorySection === 'triage'
                    ? 'bg-teal-800 text-white'
                    : 'bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-200'
                }`}
              >
                <Activity className="w-3.5 h-3.5" />
                <span>Triage Intakes & Vitals ({masterData.preconsults.length})</span>
              </button>

              <button
                onClick={() => setObservatorySection('lab')}
                className={`px-3 py-1.5 rounded-lg transition-colors cursor-pointer flex items-center gap-1.5 ${
                  observatorySection === 'lab'
                    ? 'bg-teal-800 text-white'
                    : 'bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-200'
                }`}
              >
                <TestTube2 className="w-3.5 h-3.5" />
                <span>Lab Orders ({masterData.labOrders.length})</span>
              </button>

              <button
                onClick={() => setObservatorySection('admissions')}
                className={`px-3 py-1.5 rounded-lg transition-colors cursor-pointer flex items-center gap-1.5 ${
                  observatorySection === 'admissions'
                    ? 'bg-teal-800 text-white'
                    : 'bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-200'
                }`}
              >
                <Bed className="w-3.5 h-3.5" />
                <span>Inpatient Wards ({masterData.admissions.length})</span>
              </button>
            </div>

            <span className="text-[11px] font-mono text-slate-500">
              Viewing scope:{' '}
              <strong className="text-teal-700 dark:text-teal-400">
                {selectedFacilityScope === 'all'
                  ? 'All Facilities (National)'
                  : tenants.find((t) => t.id === selectedFacilityScope)?.name || selectedFacilityScope}
              </strong>
            </span>
          </div>

          {/* SECTION A: CONSULTATIONS & ENCOUNTER NODES */}
          {observatorySection === 'consultations' && (
            <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs overflow-hidden">
              <div className="p-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between">
                <div>
                  <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                    <Stethoscope className="w-4 h-4 text-teal-700" />
                    Doctor Consultation Records & Clinical Examination Nodes
                  </h3>
                  <p className="text-xs text-slate-500">
                    Live clinical encounter logs across tenant hospitals, including ICD diagnoses, chief complaints, and examination notes.
                  </p>
                </div>
                <span className="text-xs font-mono font-bold text-teal-800 dark:text-teal-300">
                  {masterData.encounters.length} Active Records
                </span>
              </div>

              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 font-semibold">
                    <tr>
                      <th className="py-3 px-4">Facility & Code</th>
                      <th className="py-3 px-4">Patient & Clinic ID</th>
                      <th className="py-3 px-4">Attending Doctor</th>
                      <th className="py-3 px-4">Primary Diagnosis (ICD)</th>
                      <th className="py-3 px-4">Chief Complaint & Notes</th>
                      <th className="py-3 px-4">Vitals Summary</th>
                      <th className="py-3 px-4">Date</th>
                      <th className="py-3 px-4 text-right">Super Admin Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                    {masterData.encounters.map((enc) => (
                      <tr key={enc.id} className="hover:bg-slate-50/60 dark:hover:bg-slate-800/40">
                        <td className="py-3 px-4">
                          <span className="font-semibold text-slate-900 dark:text-white block max-w-[160px] truncate">
                            {enc.facilityName}
                          </span>
                          <span className="font-mono text-[10px] text-teal-700 dark:text-teal-400 font-bold">
                            {enc.facilityCode}
                          </span>
                        </td>
                        <td className="py-3 px-4">
                          <div className="font-bold text-slate-900 dark:text-white">
                            {enc.patientName}
                          </div>
                          <div className="font-mono text-[10px] text-slate-500">
                            {enc.clinicNumber}
                          </div>
                        </td>
                        <td className="py-3 px-4">
                          <div className="font-medium text-slate-800 dark:text-slate-200">
                            {enc.clinicianName}
                          </div>
                          <div className="text-[10px] text-slate-400 capitalize">
                            {enc.clinicianRole}
                          </div>
                        </td>
                        <td className="py-3 px-4">
                          <span className="px-2 py-0.5 rounded font-semibold bg-emerald-50 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800 inline-block text-[11px]">
                            {enc.primaryDiagnosis}
                          </span>
                          {enc.secondaryDiagnosis && (
                            <div className="text-[10px] text-slate-500 mt-0.5">
                              + {enc.secondaryDiagnosis}
                            </div>
                          )}
                        </td>
                        <td className="py-3 px-4 max-w-xs">
                          <div className="font-medium text-slate-900 dark:text-white truncate">
                            {enc.chiefComplaint}
                          </div>
                          <div className="text-[10px] text-slate-500 line-clamp-1 italic">
                            &quot;{enc.examinationNotes}&quot;
                          </div>
                        </td>
                        <td className="py-3 px-4 font-mono text-[11px] text-slate-700 dark:text-slate-300">
                          {enc.vitals?.systolicBp}/{enc.vitals?.diastolicBp} mmHg &bull;{' '}
                          {enc.vitals?.temperatureC || 37.0}&deg;C
                        </td>
                        <td className="py-3 px-4 font-mono text-slate-500 whitespace-nowrap">
                          {enc.date}
                        </td>
                        <td className="py-3 px-4 text-right">
                          <button
                            onClick={() => setInspectingEncounter(enc)}
                            className="px-2.5 py-1 text-xs font-semibold rounded bg-teal-800 text-white hover:bg-teal-900 cursor-pointer inline-flex items-center gap-1"
                          >
                            <Eye className="w-3 h-3" /> Inspect Node
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}

          {/* SECTION B: PATIENTS RECEIVED */}
          {observatorySection === 'patients' && (
            <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs overflow-hidden">
              <div className="p-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between">
                <div>
                  <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                    <Users className="w-4 h-4 text-teal-700" />
                    All Patients Received Across Facilities
                  </h3>
                  <p className="text-xs text-slate-500">
                    Master Patient Index (MPI) federation mapping national health IDs, chronic conditions, and facility registrations.
                  </p>
                </div>
                <span className="text-xs font-mono font-bold text-teal-800 dark:text-teal-300">
                  {masterData.patients.length} Patient Records
                </span>
              </div>

              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 font-semibold">
                    <tr>
                      <th className="py-3 px-4">Facility</th>
                      <th className="py-3 px-4">Full Legal Name</th>
                      <th className="py-3 px-4">National Health ID (INS)</th>
                      <th className="py-3 px-4">Age & Gender</th>
                      <th className="py-3 px-4">Village / District</th>
                      <th className="py-3 px-4">Known Allergies</th>
                      <th className="py-3 px-4">Chronic Illnesses</th>
                      <th className="py-3 px-4 text-right">Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                    {masterData.patients.map((pat) => (
                      <tr key={pat.id} className="hover:bg-slate-50/60 dark:hover:bg-slate-800/40">
                        <td className="py-3 px-4">
                          <span className="font-semibold text-slate-900 dark:text-white block max-w-[150px] truncate">
                            {pat.facilityName}
                          </span>
                          <span className="font-mono text-[10px] text-teal-700 dark:text-teal-400">
                            {pat.facilityCode}
                          </span>
                        </td>
                        <td className="py-3 px-4 font-bold text-slate-900 dark:text-white">
                          {pat.fullName}
                        </td>
                        <td className="py-3 px-4 font-mono font-bold text-slate-700 dark:text-slate-300">
                          {pat.nationalHealthId || 'INS-PENDING'}
                        </td>
                        <td className="py-3 px-4 capitalize">
                          {pat.age}y &bull; {pat.gender}
                        </td>
                        <td className="py-3 px-4 text-slate-600 dark:text-slate-400">
                          {pat.village}
                        </td>
                        <td className="py-3 px-4">
                          {pat.knownAllergies?.length > 0 ? (
                            <span className="px-2 py-0.5 rounded font-mono text-[10px] bg-rose-50 text-rose-700 border border-rose-200">
                              {pat.knownAllergies.join(', ')}
                            </span>
                          ) : (
                            <span className="text-slate-400">None</span>
                          )}
                        </td>
                        <td className="py-3 px-4">
                          {pat.chronicConditions?.length > 0 ? (
                            <span className="px-2 py-0.5 rounded font-mono text-[10px] bg-amber-50 text-amber-700 border border-amber-200">
                              {pat.chronicConditions.join(', ')}
                            </span>
                          ) : (
                            <span className="text-slate-400">None</span>
                          )}
                        </td>
                        <td className="py-3 px-4 text-right">
                          <button
                            onClick={() => setInspectingPatient(pat)}
                            className="px-2.5 py-1 text-xs font-semibold rounded bg-teal-800 text-white hover:bg-teal-900 cursor-pointer"
                          >
                            Inspect Dossier
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}

          {/* SECTION C: PRESCRIPTIONS ACROSS ALL HOSPITALS */}
          {observatorySection === 'prescriptions' && (
            <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs overflow-hidden">
              <div className="p-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between">
                <div>
                  <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                    <Pill className="w-4 h-4 text-teal-700" />
                    All Prescriptions & Medication Dispensations
                  </h3>
                  <p className="text-xs text-slate-500">
                    Comprehensive pharmaceutical tracking across all 10 hospital dispensaries and mobile clinic van stocks.
                  </p>
                </div>
                <span className="text-xs font-mono font-bold text-teal-800 dark:text-teal-300">
                  {masterData.prescriptions.length} Active Prescriptions
                </span>
              </div>

              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 font-semibold">
                    <tr>
                      <th className="py-3 px-4">Facility</th>
                      <th className="py-3 px-4">Medication & Form</th>
                      <th className="py-3 px-4">Patient Name</th>
                      <th className="py-3 px-4">Dosage & Frequency</th>
                      <th className="py-3 px-4">Qty Dispensed</th>
                      <th className="py-3 px-4">Prescribing Doctor</th>
                      <th className="py-3 px-4">Clinical Instructions</th>
                      <th className="py-3 px-4">Date</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                    {masterData.prescriptions.map((rx) => (
                      <tr key={rx.id} className="hover:bg-slate-50/60 dark:hover:bg-slate-800/40">
                        <td className="py-3 px-4 font-semibold text-slate-900 dark:text-white">
                          <div>{rx.facilityName}</div>
                          <span className="text-[10px] font-mono text-teal-700">{rx.facilityCode}</span>
                        </td>
                        <td className="py-3 px-4 font-bold text-teal-800 dark:text-teal-300">
                          {rx.medicationName}
                        </td>
                        <td className="py-3 px-4 font-medium text-slate-800 dark:text-slate-200">
                          {rx.patientName}
                        </td>
                        <td className="py-3 px-4 font-mono">
                          {rx.dosage} &bull; {rx.frequency}
                        </td>
                        <td className="py-3 px-4 font-mono font-bold tabular-nums">
                          {rx.quantityDispensed} units
                        </td>
                        <td className="py-3 px-4 text-slate-600 dark:text-slate-400">
                          {rx.clinicianName}
                        </td>
                        <td className="py-3 px-4 text-slate-500 max-w-xs truncate italic">
                          &quot;{rx.instructions}&quot;
                        </td>
                        <td className="py-3 px-4 font-mono text-slate-400 whitespace-nowrap">
                          {rx.date}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}

          {/* SECTION D: TRIAGE INTAKES & VITALS */}
          {observatorySection === 'triage' && (
            <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs overflow-hidden">
              <div className="p-4 border-b border-slate-200 dark:border-slate-800">
                <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                  <Activity className="w-4 h-4 text-teal-700" />
                  Pre-Consultation Triage & Acuity Queues
                </h3>
                <p className="text-xs text-slate-500">
                  Real-time vital signs and Modified Early Warning Scores (MEWS) logged at nursing intake stations.
                </p>
              </div>

              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 font-semibold">
                    <tr>
                      <th className="py-3 px-4">Facility</th>
                      <th className="py-3 px-4">Patient</th>
                      <th className="py-3 px-4">Reason for Visit</th>
                      <th className="py-3 px-4">Acuity Status</th>
                      <th className="py-3 px-4">Pain Score</th>
                      <th className="py-3 px-4">Vitals Summary</th>
                      <th className="py-3 px-4">Created At</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                    {masterData.preconsults.map((pc) => (
                      <tr key={pc.id} className="hover:bg-slate-50/60 dark:hover:bg-slate-800/40">
                        <td className="py-3 px-4 font-semibold">
                          <div>{pc.facilityName}</div>
                          <span className="text-[10px] font-mono text-teal-700">{pc.facilityCode}</span>
                        </td>
                        <td className="py-3 px-4 font-bold text-slate-900 dark:text-white">
                          {pc.patientName}
                        </td>
                        <td className="py-3 px-4 text-slate-700 dark:text-slate-300">
                          {pc.reasonForVisit}
                        </td>
                        <td className="py-3 px-4">
                          <span
                            className={`px-2 py-0.5 rounded-full text-[10px] font-bold uppercase ${
                              pc.triageAcuity === 'emergency'
                                ? 'bg-rose-100 text-rose-800 dark:bg-rose-950 dark:text-rose-300'
                                : pc.triageAcuity === 'urgent'
                                ? 'bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300'
                                : 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300'
                            }`}
                          >
                            {pc.triageAcuity}
                          </span>
                        </td>
                        <td className="py-3 px-4 font-mono font-bold">
                          {pc.painScore} / 10
                        </td>
                        <td className="py-3 px-4 font-mono text-[11px] text-slate-600 dark:text-slate-400">
                          {pc.vitals?.systolicBp ? `${pc.vitals.systolicBp}/${pc.vitals.diastolicBp} mmHg` : 'Standard'}
                        </td>
                        <td className="py-3 px-4 font-mono text-slate-400">
                          {pc.createdAt.split('T')[0]}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}

          {/* SECTION E: LAB ORDERS */}
          {observatorySection === 'lab' && (
            <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs p-5">
              <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2 mb-3">
                <TestTube2 className="w-4 h-4 text-teal-700" />
                Laboratory & Diagnostic Test Orders Across Facilities
              </h3>
              <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-3">
                {masterData.labOrders.map((lo) => (
                  <div
                    key={lo.id}
                    className="p-3 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50/50 dark:bg-slate-800/40 text-xs space-y-1.5"
                  >
                    <div className="flex items-center justify-between">
                      <span className="font-bold text-slate-900 dark:text-white">{lo.patientName}</span>
                      <span className="px-2 py-0.5 rounded text-[10px] font-bold uppercase bg-teal-100 text-teal-800 dark:bg-teal-950 dark:text-teal-300">
                        {lo.status}
                      </span>
                    </div>
                    <div className="text-[11px] text-slate-500 font-mono">
                      Facility: {lo.facilityName} ({lo.facilityCode})
                    </div>
                    <div className="text-[11px] text-slate-600 dark:text-slate-400">
                      Test: {lo.testName || 'Comprehensive Metabolic Panel'} ({lo.testCategory || 'General'})
                    </div>
                    <div className="text-[10px] text-slate-400">
                      Requested by: {lo.requestedBy || 'Attending Physician'} &bull; Urgency: {lo.urgency}
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}

          {/* SECTION F: INPATIENT ADMISSIONS */}
          {observatorySection === 'admissions' && (
            <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs p-5">
              <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2 mb-3">
                <Bed className="w-4 h-4 text-teal-700" />
                Inpatient Ward Admissions Across Facilities
              </h3>
              <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-3">
                {masterData.admissions.map((adm: any) => (
                  <div
                    key={adm.id}
                    className="p-3 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50/50 dark:bg-slate-800/40 text-xs space-y-1.5"
                  >
                    <div className="flex items-center justify-between">
                      <span className="font-bold text-slate-900 dark:text-white">{adm.patientName}</span>
                      <span className="px-2 py-0.5 rounded text-[10px] font-bold uppercase bg-emerald-100 text-emerald-800">
                        {adm.status}
                      </span>
                    </div>
                    <div className="text-[11px] text-slate-500 font-mono">
                      {adm.facilityName} &bull; Bed: {adm.bedId}
                    </div>
                    <div className="text-[11px] text-slate-700 dark:text-slate-300">
                      Diagnosis: {adm.provisionalDiagnosis}
                    </div>
                    <div className="text-[10px] text-slate-400">
                      Admitted: {adm.admittedAt.split('T')[0]} by {adm.admittedBy}
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      )}

      {/* =========================================================================
          MODULE 2: ENTERPRISE AUDIT DASHBOARD (VISUAL CHARTS & DRILL-DOWN)
         ========================================================================= */}
      {activeTab === 'analytics' && (
        <div className="space-y-6">
          <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-6">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-slate-200 dark:border-slate-800 pb-4">
              <div>
                <h2 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                  <BarChart3 className="w-5 h-5 text-teal-700 dark:text-teal-400" />
                  Enterprise Multi-Tenant Audit Dashboard
                </h2>
                <p className="text-xs text-slate-500">
                  Comparative consultation volumes, intake acuity breakdown, and revenue collection across all 10 facilities.
                </p>
              </div>

              <div className="flex items-center gap-2">
                <span className="text-xs font-semibold text-slate-600 dark:text-slate-400">Drill-Down Facility:</span>
                <select
                  value={selectedFacilityScope}
                  onChange={(e) => setSelectedFacilityScope(e.target.value)}
                  className="px-3 py-1.5 text-xs font-bold rounded-lg border border-slate-300 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white"
                >
                  <option value="all">All 10 Facilities (National Federation)</option>
                  {tenants.map((t) => (
                    <option key={t.id} value={t.id}>
                      {t.name}
                    </option>
                  ))}
                </select>
              </div>
            </div>

            {/* Visual Chart 1: Consultation Volume Comparison Bar Chart */}
            <div className="space-y-3">
              <h3 className="text-xs font-bold uppercase tracking-wider text-slate-700 dark:text-slate-300 flex items-center justify-between">
                <span>Facility Consultation Volume Comparison (Monthly Encounters)</span>
                <span className="text-slate-400 font-mono">Total Throughput: {metrics.totalMonthlyPatients === null ? 'n/a' : metrics.totalMonthlyPatients.toLocaleString()} / mo</span>
              </h3>

              <div className="space-y-2 pt-2">
                {tenants.map((tenant) => {
                  const maxVolume = 12200; // HLD max
                  const pct = Math.round((tenant.monthlyPatients / maxVolume) * 100);
                  const isIsolated = selectedFacilityScope === 'all' || selectedFacilityScope === tenant.id;

                  return (
                    <div
                      key={tenant.id}
                      onClick={() => setSelectedFacilityScope(tenant.id)}
                      className={`p-2.5 rounded-xl border transition-all cursor-pointer ${
                        isIsolated
                          ? 'bg-slate-50 dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 hover:border-teal-600'
                          : 'opacity-40 border-transparent'
                      }`}
                    >
                      <div className="flex items-center justify-between text-xs mb-1.5">
                        <div className="flex items-center gap-2">
                          <span className="font-mono text-[10px] font-bold px-1.5 py-0.5 rounded bg-slate-200 dark:bg-slate-700">
                            {tenant.code}
                          </span>
                          <span className="font-bold text-slate-900 dark:text-white">
                            {tenant.name}
                          </span>
                        </div>
                        <div className="font-mono font-bold text-slate-800 dark:text-slate-200">
                          {tenant.monthlyPatients.toLocaleString()} patients &bull;{' '}
                          <span className="text-teal-700 dark:text-teal-400">
                            {tenant.monthlyFeeXaf.toLocaleString()} XAF
                          </span>
                        </div>
                      </div>

                      {/* Bar fill */}
                      <div className="w-full bg-slate-200 dark:bg-slate-700 rounded-full h-2.5 overflow-hidden">
                        <div
                          className="bg-teal-700 dark:bg-teal-500 h-full rounded-full transition-all duration-500"
                          style={{ width: `${Math.max(pct, 5)}%` }}
                        />
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>

            {/* Visual Chart 2: Grid of Acuity & Revenue Proportions */}
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4 pt-4 border-t border-slate-200 dark:border-slate-800">
              <div className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-700 space-y-3">
                <h4 className="text-xs font-bold text-slate-900 dark:text-white flex items-center justify-between">
                  <span>Patient Intake Acuity Distribution</span>
                  <PieChart className="w-4 h-4 text-teal-600" />
                </h4>
                <div className="space-y-2 text-xs">
                  <div>
                    <div className="flex justify-between text-slate-600 dark:text-slate-400 mb-1">
                      <span>Routine Primary Care</span>
                      <span className="font-mono font-bold">68%</span>
                    </div>
                    <div className="w-full bg-slate-200 dark:bg-slate-700 h-2 rounded-full overflow-hidden">
                      <div className="bg-emerald-600 h-full rounded-full" style={{ width: '68%' }} />
                    </div>
                  </div>
                  <div>
                    <div className="flex justify-between text-slate-600 dark:text-slate-400 mb-1">
                      <span>Urgent Care / High Fever</span>
                      <span className="font-mono font-bold">24%</span>
                    </div>
                    <div className="w-full bg-slate-200 dark:bg-slate-700 h-2 rounded-full overflow-hidden">
                      <div className="bg-amber-500 h-full rounded-full" style={{ width: '24%' }} />
                    </div>
                  </div>
                  <div>
                    <div className="flex justify-between text-slate-600 dark:text-slate-400 mb-1">
                      <span>Critical / Emergency STAT</span>
                      <span className="font-mono font-bold">8%</span>
                    </div>
                    <div className="w-full bg-slate-200 dark:bg-slate-700 h-2 rounded-full overflow-hidden">
                      <div className="bg-rose-600 h-full rounded-full" style={{ width: '8%' }} />
                    </div>
                  </div>
                </div>
              </div>

              <div className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-700 space-y-3">
                <h4 className="text-xs font-bold text-slate-900 dark:text-white flex items-center justify-between">
                  <span>SaaS Subscription Tier Distribution</span>
                  <DollarSign className="w-4 h-4 text-emerald-600" />
                </h4>
                <div className="space-y-2 text-xs">
                  <div className="flex items-center justify-between p-2 rounded bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800">
                    <span className="font-medium">Enterprise Referral Tier (950k - 1.2M XAF)</span>
                    <span className="font-mono font-bold text-teal-800 dark:text-teal-300">2 Facilities</span>
                  </div>
                  <div className="flex items-center justify-between p-2 rounded bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800">
                    <span className="font-medium">Regional Network Tier (450k - 550k XAF)</span>
                    <span className="font-mono font-bold text-teal-800 dark:text-teal-300">3 Facilities</span>
                  </div>
                  <div className="flex items-center justify-between p-2 rounded bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800">
                    <span className="font-medium">Standard Clinic & CSI Tier (150k - 250k XAF)</span>
                    <span className="font-mono font-bold text-teal-800 dark:text-teal-300">4 Facilities</span>
                  </div>
                  <div className="flex items-center justify-between p-2 rounded bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800">
                    <span className="font-medium">Mobile Outreach Subsidized Free</span>
                    <span className="font-mono font-bold text-emerald-600">1 Fleet Van</span>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* =========================================================================
          MODULE 3: FACILITY REGISTRY (STATUS, TIER, LAST LOGIN, QUICK ACTIONS)
         ========================================================================= */}
      {activeTab === 'registry' && (
        <div className="space-y-4">
          <div className="bg-white dark:bg-slate-900 p-4 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs flex flex-wrap items-center justify-between gap-3">
            <div className="flex flex-wrap items-center gap-2 flex-1 min-w-[280px]">
              <div className="relative flex-1 min-w-[200px]">
                <Search className="w-4 h-4 text-slate-400 absolute left-3 top-2.5" />
                <input
                  type="text"
                  placeholder="Filter by facility name, code, district, director..."
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  className="w-full pl-9 pr-3 py-1.5 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
                />
              </div>

              <select
                value={statusFilter}
                onChange={(e) => setStatusFilter(e.target.value)}
                className="px-2.5 py-1.5 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              >
                <option value="all">All Statuses</option>
                <option value="active">Active</option>
                <option value="suspended">Suspended</option>
                <option value="pending">Pending</option>
                <option value="trial">Trial</option>
                <option value="past_due">Past Due</option>
              </select>

              <select
                value={regionFilter}
                onChange={(e) => setRegionFilter(e.target.value)}
                className="px-2.5 py-1.5 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              >
                <option value="all">All Regions</option>
                <option value="Centre">Centre</option>
                <option value="Littoral">Littoral</option>
                <option value="West">West</option>
                <option value="North">North</option>
                <option value="Far North">Far North</option>
                <option value="Adamawa">Adamawa</option>
                <option value="South">South</option>
              </select>
            </div>

            <div className="flex items-center gap-2">
              <span className="text-xs font-mono text-slate-500">
                {filteredTenants.length} of {tenants.length} Clinics
              </span>
              <button
                onClick={() => {
                  setOnboardingStep(1);
                  setIsOnboardingWizardOpen(true);
                }}
                className="px-3 py-1.5 rounded-lg bg-teal-800 text-white text-xs font-bold hover:bg-teal-900 flex items-center gap-1.5 cursor-pointer shadow-xs"
              >
                <Plus className="w-3.5 h-3.5" /> Register Clinic
              </button>
            </div>
          </div>

          {/* Full Registry Table */}
          <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs overflow-hidden">
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 font-semibold">
                  <tr>
                    <th className="py-3 px-4">MINSANTE Code</th>
                    <th className="py-3 px-4">Clinic / Hospital Name</th>
                    <th className="py-3 px-4">Status</th>
                    <th className="py-3 px-4">Subscription Tier</th>
                    <th className="py-3 px-4">Last Login Time</th>
                    <th className="py-3 px-4">Beds / Staff</th>
                    <th className="py-3 px-4">Monthly Fee</th>
                    <th className="py-3 px-4 text-right">Quick Account Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                  {filteredTenants.map((tenant) => (
                    <tr key={tenant.id} className="hover:bg-slate-50/60 dark:hover:bg-slate-800/40">
                      <td className="py-3 px-4 font-mono font-bold text-slate-800 dark:text-slate-200">
                        {tenant.code}
                      </td>
                      <td className="py-3 px-4">
                        <div className="font-semibold text-slate-900 dark:text-white">
                          {tenant.name}
                        </div>
                        <div className="text-[11px] text-slate-500">
                          {tenant.district} &bull; {tenant.region} Region
                        </div>
                      </td>
                      <td className="py-3 px-4">
                        <span
                          className={`inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[10px] font-bold uppercase ${
                            tenant.subscriptionStatus === 'active'
                              ? 'bg-emerald-50 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300 border border-emerald-300 dark:border-emerald-800'
                              : tenant.subscriptionStatus === 'suspended'
                              ? 'bg-rose-50 text-rose-800 dark:bg-rose-950 dark:text-rose-300 border border-rose-300 dark:border-rose-800'
                              : tenant.subscriptionStatus === 'pending'
                              ? 'bg-amber-50 text-amber-800 dark:bg-amber-950 dark:text-amber-300 border border-amber-300 dark:border-amber-800'
                              : tenant.subscriptionStatus === 'trial'
                              ? 'bg-indigo-50 text-indigo-800 dark:bg-indigo-950 dark:text-indigo-300 border border-indigo-300 dark:border-indigo-800'
                              : 'bg-orange-50 text-orange-800 dark:bg-orange-950 dark:text-orange-300 border border-orange-300 dark:border-orange-800'
                          }`}
                        >
                          <span
                            className={`w-1.5 h-1.5 rounded-full ${
                              tenant.subscriptionStatus === 'active'
                                ? 'bg-emerald-500'
                                : tenant.subscriptionStatus === 'suspended'
                                ? 'bg-rose-500'
                                : tenant.subscriptionStatus === 'pending'
                                ? 'bg-amber-500'
                                : 'bg-indigo-500'
                            }`}
                          />
                          {tenant.subscriptionStatus}
                        </span>
                      </td>
                      <td className="py-3 px-4">
                        <div className="font-semibold text-slate-800 dark:text-slate-200">
                          {tenant.subscriptionPlan}
                        </div>
                        <div className="text-[10px] text-slate-400 font-mono">
                          {tenant.billingCycle} cycle
                        </div>
                      </td>
                      <td className="py-3 px-4 font-mono text-slate-600 dark:text-slate-400">
                        {(tenant.lastLoginTime || tenant.lastSyncTimestamp || '2025-05-14T10:00:00Z').replace('T', ' ').slice(0, 16)} UTC
                      </td>
                      <td className="py-3 px-4 font-mono font-medium">
                        {tenant.bedCapacity} beds / {tenant.activeStaff} staff
                      </td>
                      <td className="py-3 px-4 font-mono font-bold text-teal-800 dark:text-teal-300 tabular-nums">
                        {tenant.monthlyFeeXaf.toLocaleString()} XAF
                      </td>
                      <td className="py-3 px-4 text-right">
                        <div className="flex items-center justify-end gap-1.5">
                          {/* Impersonate Button */}
                          <button
                            onClick={() => handleImpersonateTenant(tenant)}
                            className="px-2.5 py-1 text-xs font-semibold rounded bg-teal-800 text-white hover:bg-teal-900 cursor-pointer inline-flex items-center gap-1"
                            title="Impersonate & Enter Hospital EMR Console"
                          >
                            <ExternalLink className="w-3 h-3" />
                            <span>Enter EMR</span>
                          </button>

                          {/* Status Toggle Button (Active <-> Suspended) */}
                          {tenant.subscriptionStatus === 'active' ? (
                            <button
                              onClick={() => handleToggleStatus(tenant, 'suspended')}
                              className="p-1 rounded text-amber-600 hover:text-amber-800 hover:bg-amber-50 dark:hover:bg-amber-950 cursor-pointer"
                              title="Suspend Facility Account"
                            >
                              <PauseCircle className="w-4 h-4" />
                            </button>
                          ) : (
                            <button
                              onClick={() => handleToggleStatus(tenant, 'active')}
                              className="p-1 rounded text-emerald-600 hover:text-emerald-800 hover:bg-emerald-50 dark:hover:bg-emerald-950 cursor-pointer"
                              title="Activate / Reinstate Facility"
                            >
                              <PlayCircle className="w-4 h-4" />
                            </button>
                          )}

                          <button
                            onClick={() => setEditingTenant(tenant)}
                            className="p-1 rounded text-slate-500 hover:text-slate-900 dark:hover:text-white cursor-pointer"
                            title="Edit Settings"
                          >
                            <Edit className="w-3.5 h-3.5" />
                          </button>

                          <button
                            onClick={() => setDeletingTenant(tenant)}
                            className="p-1 rounded text-rose-500 hover:text-rose-700 cursor-pointer"
                            title="De-provision (Delete)"
                          >
                            <Trash2 className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {/* =========================================================================
          MODULE 4: GLOBAL DATA AUDIT LOG (SHA-256 TRAIL)
         ========================================================================= */}
      {activeTab === 'audit' && (
        <div className="space-y-4">
          <div className="bg-white dark:bg-slate-900 p-4 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs flex flex-wrap items-center justify-between gap-3">
            <div>
              <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <History className="w-4 h-4 text-teal-700" />
                Global Data Audit Log (Cryptographically Verified Activity Trail)
              </h3>
              <p className="text-xs text-slate-500">
                Immutable activity trail tracking facility provisioning, configuration changes, administrative logins, and clinical accesses.
              </p>
            </div>

            <div className="flex items-center gap-2">
              <span className="text-xs font-semibold text-slate-600 dark:text-slate-400">Filter Event:</span>
              <select
                value={auditActionFilter}
                onChange={(e) => setAuditActionFilter(e.target.value)}
                className="px-2.5 py-1.5 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              >
                <option value="all">All Platform Events</option>
                <option value="FACILITY_PROVISIONED">Facility Provisioned</option>
                <option value="ADMIN_LOGIN">Admin Login</option>
                <option value="CONFIG_UPDATED">Config Updated</option>
                <option value="STATUS_TOGGLED">Status Toggled</option>
                <option value="CLINICAL_ACCESS">Clinical Access</option>
                <option value="SCHEMA_MIGRATION">Schema Migration</option>
              </select>
            </div>
          </div>

          <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs overflow-hidden">
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs font-mono">
                <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 font-sans font-semibold">
                  <tr>
                    <th className="py-3 px-4">Timestamp (UTC)</th>
                    <th className="py-3 px-4">Event Type</th>
                    <th className="py-3 px-4">Actor & Role</th>
                    <th className="py-3 px-4">Target Facility</th>
                    <th className="py-3 px-4">Activity Description</th>
                    <th className="py-3 px-4">IP Address</th>
                    <th className="py-3 px-4">SHA-256 Security Hash</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 dark:divide-slate-800 text-[11px]">
                  {filteredAuditLogs.map((log) => (
                    <tr key={log.id} className="hover:bg-slate-50/50 dark:hover:bg-slate-800/40">
                      <td className="py-2.5 px-4 text-slate-600 dark:text-slate-400 whitespace-nowrap">
                        {log.timestamp.replace('T', ' ').slice(0, 19)}
                      </td>
                      <td className="py-2.5 px-4 font-sans">
                        <span
                          className={`px-2 py-0.5 rounded-full text-[10px] font-bold ${
                            log.actionType === 'FACILITY_PROVISIONED'
                              ? 'bg-teal-100 text-teal-800 dark:bg-teal-950 dark:text-teal-300'
                              : log.actionType === 'ADMIN_LOGIN'
                              ? 'bg-indigo-100 text-indigo-800 dark:bg-indigo-950 dark:text-indigo-300'
                              : log.actionType === 'STATUS_TOGGLED'
                              ? 'bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300'
                              : 'bg-slate-100 text-slate-800 dark:bg-slate-800 dark:text-slate-300'
                          }`}
                        >
                          {log.actionType}
                        </span>
                      </td>
                      <td className="py-2.5 px-4 font-sans font-semibold text-slate-900 dark:text-white">
                        <div>{log.actorName}</div>
                        <div className="text-[10px] text-slate-400 font-normal">{log.actorRole}</div>
                      </td>
                      <td className="py-2.5 px-4 font-sans text-slate-700 dark:text-slate-300">
                        {log.facilityName || 'Global Cloud'}
                      </td>
                      <td className="py-2.5 px-4 font-sans text-slate-600 dark:text-slate-400 max-w-sm">
                        {log.details}
                      </td>
                      <td className="py-2.5 px-4 text-slate-500 whitespace-nowrap">
                        {log.ipAddress || '194.230.14.88'}
                      </td>
                      <td className="py-2.5 px-4 text-slate-400 font-mono text-[10px] max-w-[120px] truncate" title={log.securityHash}>
                        {log.securityHash.slice(0, 16)}...
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {/* =========================================================================
          MODULE 5: MRR & SUBSCRIPTION INVOICING
         ========================================================================= */}
      {activeTab === 'subscriptions' && (
        <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs space-y-4">
          <div className="flex items-center justify-between border-b border-slate-200 dark:border-slate-800 pb-3">
            <div>
              <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <FileSpreadsheet className="w-4 h-4 text-teal-700" />
                Monthly Recurring Revenue (MRR) Ledger
              </h3>
              <p className="text-xs text-slate-500">
                Real-time subscription billing schedule collected via MTN MoMo and Orange Money corporate channels.
              </p>
            </div>
            <div className="text-right">
              <div className="text-xs text-slate-500">Aggregated Platform MRR</div>
              <div className="text-lg font-bold font-mono text-teal-800 dark:text-teal-300">
                {metrics.totalMrrXaf.toLocaleString()} XAF / month
              </div>
            </div>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs font-mono">
              <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 font-sans font-semibold">
                <tr>
                  <th className="py-2.5 px-3">Hospital</th>
                  <th className="py-2.5 px-3">Plan Tier</th>
                  <th className="py-2.5 px-3">Billing Cycle</th>
                  <th className="py-2.5 px-3">Monthly Fee (XAF)</th>
                  <th className="py-2.5 px-3">Status</th>
                  <th className="py-2.5 px-3 text-right">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 dark:divide-slate-800 text-[11px]">
                {tenants.map((t) => (
                  <tr key={t.id} className="hover:bg-slate-50/50 dark:hover:bg-slate-800/40">
                    <td className="py-2 px-3 font-sans font-semibold text-slate-900 dark:text-white">
                      {t.name}
                    </td>
                    <td className="py-2 px-3 font-sans text-slate-600 dark:text-slate-400">
                      {t.subscriptionPlan}
                    </td>
                    <td className="py-2 px-3 uppercase text-slate-500">{t.billingCycle}</td>
                    <td className="py-2 px-3 font-bold text-slate-900 dark:text-white tabular-nums">
                      {t.monthlyFeeXaf.toLocaleString()}
                    </td>
                    <td className="py-2 px-3">
                      <span
                        className={`px-2 py-0.5 rounded text-[10px] font-sans font-bold uppercase ${
                          t.subscriptionStatus === 'active'
                            ? 'bg-emerald-100 text-emerald-800'
                            : t.subscriptionStatus === 'trial'
                            ? 'bg-blue-100 text-blue-800'
                            : 'bg-rose-100 text-rose-800'
                        }`}
                      >
                        {t.subscriptionStatus}
                      </span>
                    </td>
                    <td className="py-2 px-3 text-right font-sans">
                      <button
                        onClick={() =>
                          triggerToast(`Generated OHADA subscription receipt invoice for ${t.name}`)
                        }
                        className="px-2 py-1 text-xs text-teal-800 dark:text-teal-400 font-semibold hover:underline cursor-pointer"
                      >
                        Generate Receipt
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* =========================================================================
          MODULE 6: DATA LICENSING HUB (HIPAA-COMPLIANT VALUE EXCHANGE)
          (Hospital owners review, select, and sign HIPAA-compliant data sharing agreements.
           Toggle between license types: research, public health, commercial.
           Define preferred compensation method: cash, medical supplies, equipment).
         ========================================================================= */}
      {activeTab === 'licensing-hub' && (
        <div className="space-y-6">
          {/* Facility Selector & Legal Status Banner */}
          <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
            <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 pb-4">
              <div>
                <div className="flex flex-wrap items-center gap-2">
                  <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-emerald-50 dark:bg-emerald-950/60 text-emerald-800 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800">
                    <ShieldCheck className="w-3.5 h-3.5" /> HIPAA Safe Harbor 18-Point Certified
                  </span>
                  <span
                    className={`px-2.5 py-0.5 text-xs font-bold rounded-full border ${
                      currentAgreement.status === 'active'
                        ? 'bg-emerald-100 dark:bg-emerald-950 text-emerald-800 dark:text-emerald-300 border-emerald-300 dark:border-emerald-800'
                        : currentAgreement.status === 'pending_signature'
                        ? 'bg-amber-100 dark:bg-amber-950 text-amber-800 dark:text-amber-300 border-amber-300 dark:border-amber-800'
                        : 'bg-rose-100 dark:bg-rose-950 text-rose-800 dark:text-rose-300 border-rose-300 dark:border-rose-800'
                    }`}
                  >
                    {currentAgreement.status === 'active'
                      ? '✓ Ratified & Active Agreement'
                      : currentAgreement.status === 'pending_signature'
                      ? '⚠ Pending Director Signature'
                      : 'Agreement Suspended'}
                  </span>
                </div>
                <h2 className="text-xl font-bold text-slate-900 dark:text-white mt-1.5">
                  Hospital Data Licensing &amp; Value Exchange Hub
                </h2>
                <p className="text-xs text-slate-600 dark:text-slate-400">
                  Select, review, and digitally sign HIPAA Safe Harbor data agreements. Allocate compensation to cash remittances, pharmaceutical shipments, or hospital beds.
                </p>
              </div>

              {/* Institution Facility Switcher */}
              <div className="flex flex-wrap items-center gap-3">
                <div className="flex items-center gap-2 px-3 py-2 rounded-xl border border-slate-300 dark:border-slate-700 bg-slate-50 dark:bg-slate-800/60 shadow-xs">
                  <Building2 className="w-4 h-4 text-teal-600 shrink-0" />
                  <div className="flex flex-col">
                    <span className="text-[10px] font-bold uppercase tracking-wider text-slate-500">
                      Managing Facility Agreement
                    </span>
                    <select
                      value={selectedLicensingFacilityId}
                      onChange={(e) => setSelectedLicensingFacilityId(e.target.value)}
                      className="text-xs font-bold text-slate-900 dark:text-white bg-transparent border-none outline-none cursor-pointer pr-4"
                    >
                      {tenants.map((t) => (
                        <option key={t.id} value={t.id}>
                          {t.name} ({t.code})
                        </option>
                      ))}
                    </select>
                  </div>
                </div>

                {currentAgreement.status === 'pending_signature' ? (
                  <button
                    onClick={() => setIsSigningModalOpen(true)}
                    className="px-3.5 py-2 rounded-xl bg-teal-800 hover:bg-teal-900 text-white text-xs font-bold flex items-center gap-1.5 cursor-pointer shadow-xs transition-colors"
                  >
                    <CheckCircle2 className="w-4 h-4 text-teal-300" />
                    <span>Ratify &amp; Sign Agreement</span>
                  </button>
                ) : (
                  <button
                    onClick={() => setIsSigningModalOpen(true)}
                    className="px-3.5 py-2 rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-700 dark:text-slate-300 text-xs font-semibold flex items-center gap-1.5 cursor-pointer shadow-xs hover:bg-slate-50 dark:hover:bg-slate-700 transition-colors"
                  >
                    <Edit className="w-3.5 h-3.5 text-teal-600" />
                    <span>Amend Legal Signatory</span>
                  </button>
                )}
              </div>
            </div>

            {/* Cryptographic Seal & Signatory Sub-bar */}
            <div className="flex flex-wrap items-center justify-between gap-3 text-xs text-slate-600 dark:text-slate-400 bg-slate-50 dark:bg-slate-800/40 p-3 rounded-xl border border-slate-200 dark:border-slate-800">
              <div className="flex items-center gap-2">
                <Lock className="w-4 h-4 text-emerald-600 shrink-0" />
                <span className="font-semibold text-slate-700 dark:text-slate-300">DUA/BAA Seal:</span>
                <span className="font-mono text-[11px] text-slate-900 dark:text-slate-200">
                  {currentAgreement.legalContractHash}
                </span>
              </div>
              <div className="flex items-center gap-4 text-[11px]">
                <span>
                  <strong className="text-slate-900 dark:text-white">Director Signatory:</strong>{' '}
                  {currentAgreement.signatoryDirectorName || 'Pending'} ({currentAgreement.signatoryTitle})
                </span>
                <span>
                  <strong className="text-slate-900 dark:text-white">Ratified Date:</strong>{' '}
                  {new Date(currentAgreement.signedDate).toLocaleDateString()}
                </span>
              </div>
            </div>
          </div>

          {/* Accrued Value Exchange & Compensation Metrics */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            <div className="bg-white dark:bg-slate-900 p-4 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs flex flex-col justify-between">
              <div>
                <div className="flex items-center justify-between text-slate-500 text-xs">
                  <span>Accrued Value Balance</span>
                  <DollarSign className="w-4 h-4 text-teal-600" />
                </div>
                <div className="text-xl font-bold font-mono text-slate-900 dark:text-white mt-1 tabular-nums">
                  {currentAgreement.accruedCompensationBalanceXaf.toLocaleString()} XAF
                </div>
                <div className="text-[11px] text-slate-500 mt-1">
                  Generated from {currentAgreement.totalRecordsContributed.toLocaleString()} scrubbed records
                </div>
              </div>
              <button
                onClick={() => setIsCashPayoutModalOpen(true)}
                disabled={currentAgreement.accruedCompensationBalanceXaf <= 0}
                className="mt-3 w-full py-1.5 px-3 rounded-lg text-xs font-semibold bg-teal-50 dark:bg-teal-950/60 hover:bg-teal-100 text-teal-800 dark:text-teal-300 border border-teal-200 dark:border-teal-800 transition-colors disabled:opacity-40 cursor-pointer text-center"
              >
                Request Cash Payout &rarr;
              </button>
            </div>

            <div className="bg-white dark:bg-slate-900 p-4 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs flex flex-col justify-between">
              <div>
                <div className="flex items-center justify-between text-slate-500 text-xs">
                  <span>Active License Tier</span>
                  <Scale className="w-4 h-4 text-indigo-600" />
                </div>
                <div className="text-sm font-bold text-slate-900 dark:text-white mt-1 line-clamp-1">
                  {currentAgreement.licenseType.includes('Commercial')
                    ? 'Commercial R&D'
                    : currentAgreement.licenseType.includes('Public Health')
                    ? 'Public Health'
                    : 'Research License'}
                </div>
                <div className="text-[11px] text-slate-500 mt-1">
                  {currentAgreement.purposesAllowed.length} permitted study &amp; monitoring scopes
                </div>
              </div>
              <div className="mt-3 text-[11px] font-mono text-indigo-700 dark:text-indigo-400 font-semibold bg-indigo-50 dark:bg-indigo-950/40 p-1.5 rounded-lg border border-indigo-200 dark:border-indigo-800/40 text-center">
                {currentAgreement.complianceStandard}
              </div>
            </div>

            <div className="bg-white dark:bg-slate-900 p-4 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs flex flex-col justify-between">
              <div>
                <div className="flex items-center justify-between text-slate-500 text-xs">
                  <span>Compensation Method</span>
                  <Building2 className="w-4 h-4 text-emerald-600" />
                </div>
                <div className="text-sm font-bold text-slate-900 dark:text-white mt-1 capitalize">
                  {currentAgreement.compensationModel.replace(/_/g, ' ')}
                </div>
                <div className="text-[11px] text-slate-500 mt-1 line-clamp-1">
                  Partner: {currentAgreement.preferredPartnerName || 'Direct Treasury Wire'}
                </div>
              </div>
              <button
                onClick={() => setIsClaimProductModalOpen(true)}
                className="mt-3 w-full py-1.5 px-3 rounded-lg text-xs font-semibold bg-emerald-50 dark:bg-emerald-950/60 hover:bg-emerald-100 text-emerald-800 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800 transition-colors cursor-pointer text-center"
              >
                Order Supplies / Beds &rarr;
              </button>
            </div>

            <div className="bg-white dark:bg-slate-900 p-4 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs flex flex-col justify-between">
              <div>
                <div className="flex items-center justify-between text-slate-500 text-xs">
                  <span>Disbursed &amp; In-Kind Value</span>
                  <Truck className="w-4 h-4 text-amber-600" />
                </div>
                <div className="text-xl font-bold font-mono text-slate-900 dark:text-white mt-1 tabular-nums">
                  {(
                    currentAgreement.totalCashDisbursedXaf + currentAgreement.totalInKindClaimedValueXaf
                  ).toLocaleString()}{' '}
                  XAF
                </div>
                <div className="text-[11px] text-slate-500 mt-1">
                  {currentAgreement.totalCashDisbursedXaf.toLocaleString()} XAF cash &bull;{' '}
                  {currentAgreement.deliveries.length} physical shipments
                </div>
              </div>
              <div className="mt-3 text-[11px] text-slate-600 dark:text-slate-400 bg-slate-50 dark:bg-slate-800 p-1.5 rounded-lg border border-slate-200 dark:border-slate-700 text-center">
                Net 30-Day Auto Settlement
              </div>
            </div>
          </div>

          {/* =====================================================================
              FEATURE 1: LICENSE TYPE TOGGLE (Research, Public Health, Commercial)
             ===================================================================== */}
          <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 border-b border-slate-200 dark:border-slate-800 pb-3">
              <div>
                <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                  <Scale className="w-4 h-4 text-teal-600" />
                  <span>1. Toggle HIPAA Data License Type</span>
                </h3>
                <p className="text-xs text-slate-500">
                  Select the scope of authorized data utilization for research partners, public health authorities, and life sciences innovators.
                </p>
              </div>
              <span className="text-[11px] font-mono text-teal-800 dark:text-teal-400 font-bold bg-teal-50 dark:bg-teal-950 px-2.5 py-1 rounded-lg border border-teal-200 dark:border-teal-800">
                Safe Harbor Rule &bull; 18 Identifiers Purged
              </span>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
              {/* Option A: Academic & Clinical Research */}
              <div
                onClick={() =>
                  handleToggleLicenseType('Academic & Clinical Research License', [
                    'academic_clinical_research',
                  ])
                }
                className={`p-4 rounded-xl border transition-all cursor-pointer flex flex-col justify-between ${
                  currentAgreement.licenseType.includes('Research') &&
                  !currentAgreement.licenseType.includes('Commercial')
                    ? 'bg-teal-50/50 dark:bg-teal-950/30 border-teal-600 ring-2 ring-teal-500/20'
                    : 'bg-white dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 hover:border-slate-300'
                }`}
              >
                <div>
                  <div className="flex items-center justify-between">
                    <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full bg-blue-100 dark:bg-blue-950 text-blue-800 dark:text-blue-300 border border-blue-200 dark:border-blue-800">
                      Academic &amp; Studies
                    </span>
                    {currentAgreement.licenseType.includes('Research') &&
                      !currentAgreement.licenseType.includes('Commercial') && (
                        <CheckCircle2 className="w-4 h-4 text-teal-600" />
                      )}
                  </div>
                  <h4 className="text-sm font-bold text-slate-900 dark:text-white mt-2">
                    Research License
                  </h4>
                  <p className="text-xs text-slate-600 dark:text-slate-400 mt-1">
                    Academic institutions, clinical trials consortia, and university medical faculties. Strictly observational, non-commercial peer-reviewed studies.
                  </p>

                  <div className="mt-3 space-y-1.5 text-[11px] text-slate-500">
                    <div className="flex items-center gap-1.5">
                      <Check className="w-3.5 h-3.5 text-teal-600 shrink-0" />
                      <span>Observational cohorts &amp; disease modeling</span>
                    </div>
                    <div className="flex items-center gap-1.5">
                      <Check className="w-3.5 h-3.5 text-teal-600 shrink-0" />
                      <span>Co-authorship &amp; citation attribution</span>
                    </div>
                    <div className="flex items-center gap-1.5">
                      <Check className="w-3.5 h-3.5 text-teal-600 shrink-0" />
                      <span>IRB Ethical Review mandated</span>
                    </div>
                  </div>
                </div>

                <div className="mt-4 pt-3 border-t border-slate-200 dark:border-slate-700 flex items-center justify-between">
                  <span className="text-xs font-mono font-bold text-slate-900 dark:text-white">
                    500 XAF / 100 records
                  </span>
                  <button
                    type="button"
                    className={`text-xs font-bold px-2.5 py-1 rounded-lg ${
                      currentAgreement.licenseType.includes('Research') &&
                      !currentAgreement.licenseType.includes('Commercial')
                        ? 'bg-teal-800 text-white'
                        : 'bg-slate-100 dark:bg-slate-700 text-slate-700 dark:text-slate-300'
                    }`}
                  >
                    {currentAgreement.licenseType.includes('Research') &&
                    !currentAgreement.licenseType.includes('Commercial')
                      ? 'Active License'
                      : 'Select Research'}
                  </button>
                </div>
              </div>

              {/* Option B: Public Health & Epidemiological Surveillance */}
              <div
                onClick={() =>
                  handleToggleLicenseType('Public Health & Epidemiological Surveillance License', [
                    'epidemiological_surveillance',
                    'pharmacovigilance_amr',
                  ])
                }
                className={`p-4 rounded-xl border transition-all cursor-pointer flex flex-col justify-between ${
                  currentAgreement.licenseType.includes('Public Health') ||
                  currentAgreement.licenseType.includes('Surveillance')
                    ? 'bg-emerald-50/50 dark:bg-emerald-950/30 border-emerald-600 ring-2 ring-emerald-500/20'
                    : 'bg-white dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 hover:border-slate-300'
                }`}
              >
                <div>
                  <div className="flex items-center justify-between">
                    <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full bg-emerald-100 dark:bg-emerald-950 text-emerald-800 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800">
                      MINSANTE &amp; WHO
                    </span>
                    {(currentAgreement.licenseType.includes('Public Health') ||
                      currentAgreement.licenseType.includes('Surveillance')) && (
                      <CheckCircle2 className="w-4 h-4 text-emerald-600" />
                    )}
                  </div>
                  <h4 className="text-sm font-bold text-slate-900 dark:text-white mt-2">
                    Public Health License
                  </h4>
                  <p className="text-xs text-slate-600 dark:text-slate-400 mt-1">
                    National health ministries (MINSANTE), WHO Africa CDC, and municipal surveillance. Real-time outbreak alerting and Antimicrobial Resistance (AMR) tracking.
                  </p>

                  <div className="mt-3 space-y-1.5 text-[11px] text-slate-500">
                    <div className="flex items-center gap-1.5">
                      <Check className="w-3.5 h-3.5 text-emerald-600 shrink-0" />
                      <span>Cholera, Malaria, Dengue early warning</span>
                    </div>
                    <div className="flex items-center gap-1.5">
                      <Check className="w-3.5 h-3.5 text-emerald-600 shrink-0" />
                      <span>Pharmacovigilance &amp; drug resistance</span>
                    </div>
                    <div className="flex items-center gap-1.5">
                      <Check className="w-3.5 h-3.5 text-emerald-600 shrink-0" />
                      <span>Priority disaster medical allocation</span>
                    </div>
                  </div>
                </div>

                <div className="mt-4 pt-3 border-t border-slate-200 dark:border-slate-700 flex items-center justify-between">
                  <span className="text-xs font-mono font-bold text-slate-900 dark:text-white">
                    500 XAF + Supply Priority
                  </span>
                  <button
                    type="button"
                    className={`text-xs font-bold px-2.5 py-1 rounded-lg ${
                      currentAgreement.licenseType.includes('Public Health') ||
                      currentAgreement.licenseType.includes('Surveillance')
                        ? 'bg-emerald-800 text-white'
                        : 'bg-slate-100 dark:bg-slate-700 text-slate-700 dark:text-slate-300'
                    }`}
                  >
                    {currentAgreement.licenseType.includes('Public Health') ||
                    currentAgreement.licenseType.includes('Surveillance')
                      ? 'Active License'
                      : 'Select Public Health'}
                  </button>
                </div>
              </div>

              {/* Option C: Commercial Life Sciences & AI Training */}
              <div
                onClick={() =>
                  handleToggleLicenseType('Commercial Life Sciences & AI Training License', [
                    'commercial_ai_training',
                    'supply_chain_logistics',
                  ])
                }
                className={`p-4 rounded-xl border transition-all cursor-pointer flex flex-col justify-between ${
                  currentAgreement.licenseType.includes('Commercial')
                    ? 'bg-indigo-50/50 dark:bg-indigo-950/30 border-indigo-600 ring-2 ring-indigo-500/20'
                    : 'bg-white dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 hover:border-slate-300'
                }`}
              >
                <div>
                  <div className="flex items-center justify-between">
                    <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full bg-indigo-100 dark:bg-indigo-950 text-indigo-800 dark:text-indigo-300 border border-indigo-200 dark:border-indigo-800">
                      Commercial AI &amp; R&amp;D
                    </span>
                    {currentAgreement.licenseType.includes('Commercial') && (
                      <CheckCircle2 className="w-4 h-4 text-indigo-600" />
                    )}
                  </div>
                  <h4 className="text-sm font-bold text-slate-900 dark:text-white mt-2">
                    Commercial License
                  </h4>
                  <p className="text-xs text-slate-600 dark:text-slate-400 mt-1">
                    Life sciences enterprises, clinical AI algorithm training, and pharmaceutical R&amp;D. Highest monetization tier with strict non-reidentification covenants.
                  </p>

                  <div className="mt-3 space-y-1.5 text-[11px] text-slate-500">
                    <div className="flex items-center gap-1.5">
                      <Check className="w-3.5 h-3.5 text-indigo-600 shrink-0" />
                      <span>Diagnostic model &amp; LLM training rights</span>
                    </div>
                    <div className="flex items-center gap-1.5">
                      <Check className="w-3.5 h-3.5 text-indigo-600 shrink-0" />
                      <span>$500,000 Liquidated damages clause</span>
                    </div>
                    <div className="flex items-center gap-1.5">
                      <Check className="w-3.5 h-3.5 text-indigo-600 shrink-0" />
                      <span>Perpetual institutional royalty credit</span>
                    </div>
                  </div>
                </div>

                <div className="mt-4 pt-3 border-t border-slate-200 dark:border-slate-700 flex items-center justify-between">
                  <span className="text-xs font-mono font-bold text-slate-900 dark:text-white">
                    650 XAF / 100 records
                  </span>
                  <button
                    type="button"
                    className={`text-xs font-bold px-2.5 py-1 rounded-lg ${
                      currentAgreement.licenseType.includes('Commercial')
                        ? 'bg-indigo-800 text-white'
                        : 'bg-slate-100 dark:bg-slate-700 text-slate-700 dark:text-slate-300'
                    }`}
                  >
                    {currentAgreement.licenseType.includes('Commercial')
                      ? 'Active License'
                      : 'Select Commercial'}
                  </button>
                </div>
              </div>
            </div>
          </div>

          {/* =====================================================================
              FEATURE 2: COMPENSATION METHOD CONFIGURATOR
              (Cash, Medical Supplies, Equipment, Hybrid)
             ===================================================================== */}
          <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 border-b border-slate-200 dark:border-slate-800 pb-3">
              <div>
                <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                  <DollarSign className="w-4 h-4 text-emerald-600" />
                  <span>2. Define Preferred Compensation &amp; Value Return Method</span>
                </h3>
                <p className="text-xs text-slate-500">
                  Hospital owners select how value generated from de-identified data is delivered to their healthcare facility.
                </p>
              </div>
              <span className="text-[11px] font-mono text-slate-600 dark:text-slate-400">
                Verified Logistics Partners: Laborex &bull; CENAME &bull; Biomed Africa
              </span>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
              {/* Method 1: Cash Remittances */}
              <div
                onClick={() => handleToggleCompensationModel('cash_xaf')}
                className={`p-4 rounded-xl border transition-all cursor-pointer flex flex-col justify-between ${
                  currentAgreement.compensationModel === 'cash_xaf'
                    ? 'bg-emerald-50/50 dark:bg-emerald-950/30 border-emerald-600 ring-2 ring-emerald-500/20'
                    : 'bg-white dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 hover:border-slate-300'
                }`}
              >
                <div>
                  <div className="flex items-center justify-between">
                    <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full bg-emerald-100 dark:bg-emerald-950 text-emerald-800 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800">
                      Direct Cash
                    </span>
                    {currentAgreement.compensationModel === 'cash_xaf' && (
                      <CheckCircle2 className="w-4 h-4 text-emerald-600" />
                    )}
                  </div>
                  <h4 className="text-sm font-bold text-slate-900 dark:text-white mt-2">
                    Direct Cash Remittances
                  </h4>
                  <p className="text-xs text-slate-600 dark:text-slate-400 mt-1">
                    Automated electronic wire transfer to hospital treasury via Bank (UBA, Ecobank) or MTN / Orange Mobile Money.
                  </p>

                  <div className="mt-3 space-y-1 text-[11px] text-slate-500">
                    <div>&bull; Monthly automated payouts</div>
                    <div>&bull; Zero currency conversion fee</div>
                    <div>&bull; Treasury receipt generated</div>
                  </div>
                </div>

                <div className="mt-4 pt-3 border-t border-slate-200 dark:border-slate-700">
                  <button
                    type="button"
                    className={`w-full py-1 text-xs font-bold rounded-lg text-center ${
                      currentAgreement.compensationModel === 'cash_xaf'
                        ? 'bg-emerald-800 text-white'
                        : 'bg-slate-100 dark:bg-slate-700 text-slate-700 dark:text-slate-300'
                    }`}
                  >
                    {currentAgreement.compensationModel === 'cash_xaf' ? 'Active Selected' : 'Choose Cash'}
                  </button>
                </div>
              </div>

              {/* Method 2: Medical Supplies */}
              <div
                onClick={() =>
                  handleToggleCompensationModel('medication_shipment', 'Medications', 'partner-laborex')
                }
                className={`p-4 rounded-xl border transition-all cursor-pointer flex flex-col justify-between ${
                  currentAgreement.compensationModel === 'medication_shipment'
                    ? 'bg-teal-50/50 dark:bg-teal-950/30 border-teal-600 ring-2 ring-teal-500/20'
                    : 'bg-white dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 hover:border-slate-300'
                }`}
              >
                <div>
                  <div className="flex items-center justify-between">
                    <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full bg-teal-100 dark:bg-teal-950 text-teal-800 dark:text-teal-300 border border-teal-200 dark:border-teal-800">
                      Pharmaceuticals
                    </span>
                    {currentAgreement.compensationModel === 'medication_shipment' && (
                      <CheckCircle2 className="w-4 h-4 text-teal-600" />
                    )}
                  </div>
                  <h4 className="text-sm font-bold text-slate-900 dark:text-white mt-2">
                    Medical Supplies
                  </h4>
                  <p className="text-xs text-slate-600 dark:text-slate-400 mt-1">
                    Receive shipments of essential medications from Laborex Cameroun (Eurapharma) and CENAME National Store.
                  </p>

                  <div className="mt-3 space-y-1 text-[11px] text-slate-500">
                    <div>&bull; ACT Antimalarials &amp; Antibiotics</div>
                    <div>&bull; IV Fluids &amp; Surgical consumables</div>
                    <div>&bull; Cold-chain delivery guaranteed</div>
                  </div>
                </div>

                <div className="mt-4 pt-3 border-t border-slate-200 dark:border-slate-700">
                  <button
                    type="button"
                    className={`w-full py-1 text-xs font-bold rounded-lg text-center ${
                      currentAgreement.compensationModel === 'medication_shipment'
                        ? 'bg-teal-800 text-white'
                        : 'bg-slate-100 dark:bg-slate-700 text-slate-700 dark:text-slate-300'
                    }`}
                  >
                    {currentAgreement.compensationModel === 'medication_shipment'
                      ? 'Active Selected'
                      : 'Choose Supplies'}
                  </button>
                </div>
              </div>

              {/* Method 3: Hospital Equipment & Beds */}
              <div
                onClick={() =>
                  handleToggleCompensationModel('hospital_beds', 'Beds & Furniture', 'partner-biomed')
                }
                className={`p-4 rounded-xl border transition-all cursor-pointer flex flex-col justify-between ${
                  currentAgreement.compensationModel === 'hospital_beds' ||
                  currentAgreement.compensationModel === 'diagnostic_equipment'
                    ? 'bg-indigo-50/50 dark:bg-indigo-950/30 border-indigo-600 ring-2 ring-indigo-500/20'
                    : 'bg-white dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 hover:border-slate-300'
                }`}
              >
                <div>
                  <div className="flex items-center justify-between">
                    <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full bg-indigo-100 dark:bg-indigo-950 text-indigo-800 dark:text-indigo-300 border border-indigo-200 dark:border-indigo-800">
                      Capital Assets
                    </span>
                    {(currentAgreement.compensationModel === 'hospital_beds' ||
                      currentAgreement.compensationModel === 'diagnostic_equipment') && (
                      <CheckCircle2 className="w-4 h-4 text-indigo-600" />
                    )}
                  </div>
                  <h4 className="text-sm font-bold text-slate-900 dark:text-white mt-2">
                    Hospital Equipment &amp; Beds
                  </h4>
                  <p className="text-xs text-slate-600 dark:text-slate-400 mt-1">
                    Equip clinical wards with 3-crank hydraulic beds, vital signs monitors, and auto-analyzers via Biomed Africa.
                  </p>

                  <div className="mt-3 space-y-1 text-[11px] text-slate-500">
                    <div>&bull; Hydraulic Inpatient Beds</div>
                    <div>&bull; Multi-Parameter Monitors</div>
                    <div>&bull; 2-Year warranty &amp; installation</div>
                  </div>
                </div>

                <div className="mt-4 pt-3 border-t border-slate-200 dark:border-slate-700">
                  <button
                    type="button"
                    className={`w-full py-1 text-xs font-bold rounded-lg text-center ${
                      currentAgreement.compensationModel === 'hospital_beds' ||
                      currentAgreement.compensationModel === 'diagnostic_equipment'
                        ? 'bg-indigo-800 text-white'
                        : 'bg-slate-100 dark:bg-slate-700 text-slate-700 dark:text-slate-300'
                    }`}
                  >
                    {currentAgreement.compensationModel === 'hospital_beds' ||
                    currentAgreement.compensationModel === 'diagnostic_equipment'
                      ? 'Active Selected'
                      : 'Choose Equipment'}
                  </button>
                </div>
              </div>

              {/* Method 4: Hybrid Value Split */}
              <div
                onClick={() =>
                  handleToggleCompensationModel('hybrid_split', 'Medications', 'partner-laborex')
                }
                className={`p-4 rounded-xl border transition-all cursor-pointer flex flex-col justify-between ${
                  currentAgreement.compensationModel === 'hybrid_split'
                    ? 'bg-amber-50/50 dark:bg-amber-950/30 border-amber-600 ring-2 ring-amber-500/20'
                    : 'bg-white dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 hover:border-slate-300'
                }`}
              >
                <div>
                  <div className="flex items-center justify-between">
                    <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full bg-amber-100 dark:bg-amber-950 text-amber-800 dark:text-amber-300 border border-amber-200 dark:border-amber-800">
                      Dual Split
                    </span>
                    {currentAgreement.compensationModel === 'hybrid_split' && (
                      <CheckCircle2 className="w-4 h-4 text-amber-600" />
                    )}
                  </div>
                  <h4 className="text-sm font-bold text-slate-900 dark:text-white mt-2">
                    Hybrid 50/50 Allocation
                  </h4>
                  <p className="text-xs text-slate-600 dark:text-slate-400 mt-1">
                    Balanced value: 50% credited as cash remittances to treasury, and 50% allocated to physical medicines and beds.
                  </p>

                  <div className="mt-3 space-y-1 text-[11px] text-slate-500">
                    <div>&bull; 50% Direct Cash wire</div>
                    <div>&bull; 50% Physical equipment/supplies</div>
                    <div>&bull; Flexible quarterly rebalance</div>
                  </div>
                </div>

                <div className="mt-4 pt-3 border-t border-slate-200 dark:border-slate-700">
                  <button
                    type="button"
                    className={`w-full py-1 text-xs font-bold rounded-lg text-center ${
                      currentAgreement.compensationModel === 'hybrid_split'
                        ? 'bg-amber-800 text-white'
                        : 'bg-slate-100 dark:bg-slate-700 text-slate-700 dark:text-slate-300'
                    }`}
                  >
                    {currentAgreement.compensationModel === 'hybrid_split'
                      ? 'Active Selected'
                      : 'Choose Hybrid'}
                  </button>
                </div>
              </div>
            </div>
          </div>

          {/* =====================================================================
              FEATURE 3: HIPAA-COMPLIANT DATA SHARING AGREEMENT REVIEW & SIGN
             ===================================================================== */}
          <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 border-b border-slate-200 dark:border-slate-800 pb-3">
              <div>
                <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                  <FileText className="w-4 h-4 text-teal-600" />
                  <span>3. Review HIPAA-Compliant Data Sharing Agreement &amp; Ratification</span>
                </h3>
                <p className="text-xs text-slate-500">
                  Formal Data Use Agreement (DUA) and Business Associate Agreement (BAA) governing de-identified data exchange.
                </p>
              </div>
              <div className="flex items-center gap-2">
                <span className="text-[11px] font-mono text-emerald-700 dark:text-emerald-400 font-bold bg-emerald-50 dark:bg-emerald-950 px-2 py-0.5 rounded border border-emerald-200 dark:border-emerald-800">
                  Title 45 CFR §164.514(b)
                </span>
              </div>
            </div>

            {/* Legal Agreement Document Viewer */}
            <div className="bg-slate-50 dark:bg-slate-800/40 rounded-xl p-4 border border-slate-200 dark:border-slate-800 space-y-3 font-sans text-xs text-slate-700 dark:text-slate-300 max-h-72 overflow-y-auto">
              <div className="text-center border-b border-slate-200 dark:border-slate-700 pb-2">
                <h5 className="font-bold text-slate-900 dark:text-white uppercase tracking-wider text-xs">
                  DATA USE &amp; VALUE EXCHANGE MASTER AGREEMENT (DUA/BAA)
                </h5>
                <p className="text-[10px] text-slate-500 mt-0.5">
                  BETWEEN MEDICABRIA (OPES HEALTH SYSTEMS) &bull; AND {currentAgreement.facilityName.toUpperCase()} ({currentAgreement.facilityCode})
                </p>
              </div>

              <div>
                <strong className="text-slate-900 dark:text-white block mb-0.5">
                  1. Statutory Safe Harbor De-identification Covenants
                </strong>
                <p className="text-[11px] leading-relaxed text-slate-600 dark:text-slate-400">
                  The Platform certifies that all clinical records, encounters, and pharmaceutical dispensations contributed by {currentAgreement.facilityName} are processed through the automated Clinical De-identifier Engine. All eighteen (18) statutory personal identifiers specified under Title 45 CFR §164.514(b)(2) are irreversibly expunged. Ages over 89 years are consolidated into the &apos;90+&apos; category, and free-text clinical notes undergo multi-pass NLP scrubbing prior to research ingestion.
                </p>
              </div>

              <div>
                <strong className="text-slate-900 dark:text-white block mb-0.5">
                  2. Strict Non-Reidentification Obligation &amp; Liquidated Damages
                </strong>
                <p className="text-[11px] leading-relaxed text-slate-600 dark:text-slate-400">
                  Any licensed recipient of data under this agreement is strictly prohibited from re-identifying, reverse engineering, or linking research subject tokens to any living individual. Attempted re-identification constitutes a material contractual breach incurring automatic liquidated damages of $500,000 USD per violation and immediate revocation of access tokens.
                </p>
              </div>

              <div>
                <strong className="text-slate-900 dark:text-white block mb-0.5">
                  3. Compensation Allocation &amp; Partner Delivery Guarantees
                </strong>
                <p className="text-[11px] leading-relaxed text-slate-600 dark:text-slate-400">
                  {currentAgreement.facilityName} elects to receive compensation via{' '}
                  <span className="font-bold underline text-slate-900 dark:text-white">
                    {currentAgreement.compensationModel.replace(/_/g, ' ').toUpperCase()}
                  </span>
                  . In-kind deliveries of pharmaceuticals and capital hospital equipment are fulfilled by certified distribution partners (Laborex Cameroun, CENAME, Biomed Africa) within 5-10 business days of requisition. Cash remittances are disbursed on a net-30 schedule.
                </p>
              </div>

              <div>
                <strong className="text-slate-900 dark:text-white block mb-0.5">
                  4. Regulatory Alignment &amp; National Sovereignty
                </strong>
                <p className="text-[11px] leading-relaxed text-slate-600 dark:text-slate-400">
                  This agreement operates under the regulatory supervision of the Cameroon Ministry of Public Health (MINSANTE) and the African Union Data Protection Convention. Master clinical keys remain encrypted within the host tenant jurisdiction.
                </p>
              </div>
            </div>

            {/* Ratification & Digital Signing Form */}
            <div className="bg-white dark:bg-slate-900 p-4 rounded-xl border border-slate-200 dark:border-slate-800 space-y-4">
              {currentAgreement.status === 'pending_signature' ? (
                <div className="p-3 bg-amber-50 dark:bg-amber-950/40 border border-amber-300 dark:border-amber-800 rounded-xl flex items-start gap-3">
                  <AlertTriangle className="w-5 h-5 text-amber-600 shrink-0 mt-0.5" />
                  <div className="text-xs">
                    <span className="font-bold text-amber-900 dark:text-amber-200">
                      Pending Ratification:
                    </span>{' '}
                    <span className="text-amber-800 dark:text-amber-300">
                      This facility has not yet completed the digital signature ratification. The Medical Director or authorized executive must sign below to activate value exchange disbursements.
                    </span>
                  </div>
                </div>
              ) : (
                <div className="p-3 bg-emerald-50 dark:bg-emerald-950/40 border border-emerald-300 dark:border-emerald-800 rounded-xl flex items-start gap-3">
                  <CheckCircle2 className="w-5 h-5 text-emerald-600 shrink-0 mt-0.5" />
                  <div className="text-xs">
                    <span className="font-bold text-emerald-900 dark:text-emerald-200">
                      Legally Ratified &amp; Active:
                    </span>{' '}
                    <span className="text-emerald-800 dark:text-emerald-300">
                      Signed by {currentAgreement.signatoryDirectorName} ({currentAgreement.signatoryTitle}) on{' '}
                      {new Date(currentAgreement.signedDate).toLocaleDateString()}. Cryptographic integrity seal:{' '}
                      <code className="font-mono text-[10px] bg-white dark:bg-slate-900 px-1 py-0.5 rounded border border-emerald-300 dark:border-emerald-700">
                        {currentAgreement.legalContractHash}
                      </code>
                    </span>
                  </div>
                </div>
              )}

              <form onSubmit={handleSignAgreement} className="space-y-3">
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <div>
                    <label className="block text-[11px] font-bold uppercase tracking-wider text-slate-700 dark:text-slate-300 mb-1">
                      Authorized Medical Director Full Name
                    </label>
                    <input
                      type="text"
                      value={signatoryNameInput}
                      onChange={(e) => setSignatoryNameInput(e.target.value)}
                      placeholder="e.g. Dr. Joseph Ndongo"
                      required
                      className="w-full px-3 py-2 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white outline-none focus:border-teal-700"
                    />
                  </div>
                  <div>
                    <label className="block text-[11px] font-bold uppercase tracking-wider text-slate-700 dark:text-slate-300 mb-1">
                      Signatory Legal Executive Title
                    </label>
                    <input
                      type="text"
                      value={signatoryTitleInput}
                      onChange={(e) => setSignatoryTitleInput(e.target.value)}
                      placeholder="e.g. Directeur Général / Medical Director"
                      required
                      className="w-full px-3 py-2 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white outline-none focus:border-teal-700"
                    />
                  </div>
                </div>

                <div className="flex items-start gap-2.5 pt-1">
                  <input
                    type="checkbox"
                    id="duaComplianceCheckbox"
                    checked={hasAgreedToDuaTerms}
                    onChange={(e) => setHasAgreedToDuaTerms(e.target.checked)}
                    className="mt-0.5 h-4 w-4 rounded border-slate-300 text-teal-800 focus:ring-0 cursor-pointer"
                  />
                  <label
                    htmlFor="duaComplianceCheckbox"
                    className="text-xs text-slate-600 dark:text-slate-400 cursor-pointer select-none"
                  >
                    I, as the authorized representative of <strong>{currentAgreement.facilityName}</strong>, hereby ratify this HIPAA-compliant data sharing agreement. I confirm the selected license type (<strong>{currentAgreement.licenseType}</strong>) and preferred compensation method (<strong>{currentAgreement.compensationModel.replace(/_/g, ' ')}</strong>).
                  </label>
                </div>

                <div className="flex items-center justify-end gap-3 pt-2">
                  <button
                    type="submit"
                    disabled={!hasAgreedToDuaTerms || !signatoryNameInput.trim()}
                    className="px-5 py-2 rounded-xl text-xs font-bold text-white bg-teal-800 hover:bg-teal-900 disabled:opacity-40 transition-colors flex items-center gap-2 cursor-pointer shadow-xs"
                  >
                    <ShieldCheck className="w-4 h-4 text-teal-300" />
                    <span>
                      {currentAgreement.status === 'active'
                        ? 'Update & Re-ratify Covenants'
                        : 'Sign & Ratify Agreement Now'}
                    </span>
                  </button>
                </div>
              </form>
            </div>
          </div>

          {/* =====================================================================
              FEATURE 4: IN-KIND DELIVERIES & ACCRUED VALUE COMPENSATION LEDGER
             ===================================================================== */}
          <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-slate-200 dark:border-slate-800 pb-3">
              <div>
                <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                  <Truck className="w-4 h-4 text-amber-600" />
                  <span>4. In-Kind Deliveries &amp; Physical Supply Tracking Ledger</span>
                </h3>
                <p className="text-xs text-slate-500">
                  Track physical shipments of hospital beds, medications, and laboratory hardware dispatched to {currentAgreement.facilityName}.
                </p>
              </div>

              <div className="flex items-center gap-2">
                <button
                  onClick={() => setIsClaimProductModalOpen(true)}
                  className="px-3 py-1.5 rounded-lg bg-teal-800 hover:bg-teal-900 text-white text-xs font-semibold flex items-center gap-1.5 cursor-pointer shadow-xs transition-colors"
                >
                  <Plus className="w-3.5 h-3.5" />
                  <span>Order from Catalog</span>
                </button>
                <button
                  onClick={() => setIsCashPayoutModalOpen(true)}
                  className="px-3 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-700 dark:text-slate-300 text-xs font-semibold flex items-center gap-1.5 cursor-pointer shadow-xs hover:bg-slate-50 dark:hover:bg-slate-700 transition-colors"
                >
                  <DollarSign className="w-3.5 h-3.5 text-emerald-600" />
                  <span>Disburse Cash Payout</span>
                </button>
              </div>
            </div>

            {currentAgreement.deliveries.length === 0 ? (
              <div className="py-8 text-center text-xs text-slate-500">
                <Truck className="w-8 h-8 text-slate-300 mx-auto mb-2" />
                No physical equipment or medication shipments dispatched yet for this facility.
                <div className="mt-2">
                  <button
                    onClick={() => setIsClaimProductModalOpen(true)}
                    className="text-teal-700 dark:text-teal-400 font-bold hover:underline cursor-pointer"
                  >
                    Click here to order hospital beds or essential medicines from the partner catalog.
                  </button>
                </div>
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs font-mono">
                  <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 font-sans font-semibold">
                    <tr>
                      <th className="py-2.5 px-3">Order Tracking</th>
                      <th className="py-2.5 px-3">Product / Equipment</th>
                      <th className="py-2.5 px-3">Distributor Partner</th>
                      <th className="py-2.5 px-3">Quantity</th>
                      <th className="py-2.5 px-3">Value (XAF)</th>
                      <th className="py-2.5 px-3">Status</th>
                      <th className="py-2.5 px-3">Est. Delivery</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100 dark:divide-slate-800 text-[11px]">
                    {currentAgreement.deliveries.map((del) => (
                      <tr key={del.id} className="hover:bg-slate-50/50 dark:hover:bg-slate-800/40">
                        <td className="py-2.5 px-3 font-mono font-bold text-slate-900 dark:text-white">
                          {del.trackingNumber}
                        </td>
                        <td className="py-2.5 px-3 font-sans font-medium text-slate-800 dark:text-slate-200">
                          {del.productName}
                        </td>
                        <td className="py-2.5 px-3 font-sans text-slate-600 dark:text-slate-400">
                          {del.partnerName}
                        </td>
                        <td className="py-2.5 px-3 font-mono font-semibold text-slate-900 dark:text-white">
                          {del.quantity} unit(s)
                        </td>
                        <td className="py-2.5 px-3 font-mono text-emerald-700 dark:text-emerald-400 font-bold tabular-nums">
                          {del.totalEquivalentValueXaf.toLocaleString()}
                        </td>
                        <td className="py-2.5 px-3">
                          <span
                            className={`px-2 py-0.5 rounded text-[10px] font-sans font-bold uppercase ${
                              del.status === 'delivered'
                                ? 'bg-emerald-100 text-emerald-800'
                                : del.status === 'in_transit'
                                ? 'bg-amber-100 text-amber-800'
                                : 'bg-slate-100 text-slate-700'
                            }`}
                          >
                            {del.status.replace('_', ' ')}
                          </span>
                        </td>
                        <td className="py-2.5 px-3 font-sans text-slate-500">
                          {new Date(del.estimatedArrival).toLocaleDateString()}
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

      {/* =========================================================================
          MODAL 1: AUTOMATED FACILITY ONBOARDING WIZARD
          (Registers clinic, configures initial settings, automatically provisions
           database schema with key and admin account in one automated flow)
         ========================================================================= */}
      {isOnboardingWizardOpen && (
        <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-xs flex items-center justify-center p-4">
          <form
            onSubmit={handleCompleteOnboardingWizard}
            className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-300 dark:border-slate-700 p-6 max-w-2xl w-full shadow-2xl space-y-5 max-h-[90vh] overflow-y-auto"
          >
            <div className="flex items-center justify-between border-b border-slate-200 dark:border-slate-800 pb-3">
              <div>
                <span className="text-[10px] font-bold uppercase font-mono text-teal-700 dark:text-teal-400">
                  Step {onboardingStep} of 3 &bull; Automated Deployment Engine
                </span>
                <h3 className="text-base font-bold text-slate-900 dark:text-white">
                  Automated Clinic & Hospital Onboarding Wizard
                </h3>
              </div>
              <button
                type="button"
                onClick={() => setIsOnboardingWizardOpen(false)}
                className="text-slate-400 hover:text-slate-600"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {/* Stepper Progress */}
            <div className="grid grid-cols-3 gap-2 text-xs font-semibold text-center">
              <div
                className={`p-2 rounded-lg border ${
                  onboardingStep >= 1
                    ? 'bg-teal-50 dark:bg-teal-950/60 border-teal-700 text-teal-800 dark:text-teal-300'
                    : 'bg-slate-50 border-slate-200 text-slate-400'
                }`}
              >
                1. Organization & MINSANTE
              </div>
              <div
                className={`p-2 rounded-lg border ${
                  onboardingStep >= 2
                    ? 'bg-teal-50 dark:bg-teal-950/60 border-teal-700 text-teal-800 dark:text-teal-300'
                    : 'bg-slate-50 border-slate-200 text-slate-400'
                }`}
              >
                2. Parameters & Tier
              </div>
              <div
                className={`p-2 rounded-lg border ${
                  onboardingStep >= 3
                    ? 'bg-teal-50 dark:bg-teal-950/60 border-teal-700 text-teal-800 dark:text-teal-300'
                    : 'bg-slate-50 border-slate-200 text-slate-400'
                }`}
              >
                3. Admin Account & Schema
              </div>
            </div>

            {/* STEP 1: LEGAL & ACCREDITATION */}
            {onboardingStep === 1 && (
              <div className="space-y-4 text-xs">
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <div className="sm:col-span-2">
                    <label className="block font-semibold mb-1">Facility Name *</label>
                    <input
                      type="text"
                      required
                      placeholder="e.g. Centre Médical d'Arrondissement de Sangmélima"
                      value={wizardForm.name}
                      onChange={(e) => setWizardForm({ ...wizardForm, name: e.target.value })}
                      className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700"
                    />
                  </div>
                  <div>
                    <label className="block font-semibold mb-1">Legal Entity Registered Name</label>
                    <input
                      type="text"
                      placeholder="e.g. Établissement Public de Santé CMA"
                      value={wizardForm.legalEntity}
                      onChange={(e) => setWizardForm({ ...wizardForm, legalEntity: e.target.value })}
                      className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700"
                    />
                  </div>
                  <div>
                    <label className="block font-semibold mb-1">MINSANTE Accreditation Code *</label>
                    <input
                      type="text"
                      required
                      placeholder="MIN-SGM-012"
                      value={wizardForm.code}
                      onChange={(e) => setWizardForm({ ...wizardForm, code: e.target.value })}
                      className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 font-mono"
                    />
                  </div>
                  <div>
                    <label className="block font-semibold mb-1">Category</label>
                    <select
                      value={wizardForm.category}
                      onChange={(e) =>
                        setWizardForm({
                          ...wizardForm,
                          category: e.target.value as TenantHospital['category'],
                        })
                      }
                      className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700"
                    >
                      <option value="District Hospital">District Hospital</option>
                      <option value="Regional Hospital">Regional Hospital</option>
                      <option value="National Referral">National Referral</option>
                      <option value="Sub-Divisional (CMA)">Sub-Divisional (CMA)</option>
                      <option value="Integrated Health Centre (CSI)">Integrated Health Centre (CSI)</option>
                      <option value="Mobile Outreach Fleet">Mobile Outreach Fleet</option>
                      <option value="Faith-Based Mission">Faith-Based Mission</option>
                    </select>
                  </div>
                  <div>
                    <label className="block font-semibold mb-1">Region</label>
                    <select
                      value={wizardForm.region}
                      onChange={(e) => setWizardForm({ ...wizardForm, region: e.target.value })}
                      className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700"
                    >
                      <option value="Centre">Centre</option>
                      <option value="Littoral">Littoral</option>
                      <option value="West">West</option>
                      <option value="North">North</option>
                      <option value="Far North">Far North</option>
                      <option value="Adamawa">Adamawa</option>
                      <option value="East">East</option>
                      <option value="South">South</option>
                      <option value="North West">North West</option>
                      <option value="South West">South West</option>
                    </select>
                  </div>
                </div>
              </div>
            )}

            {/* STEP 2: OPERATIONAL & SUBSCRIPTION */}
            {onboardingStep === 2 && (
              <div className="space-y-4 text-xs">
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <div>
                    <label className="block font-semibold mb-1">Health District</label>
                    <input
                      type="text"
                      placeholder="e.g. Sangmélima Health District"
                      value={wizardForm.district}
                      onChange={(e) => setWizardForm({ ...wizardForm, district: e.target.value })}
                      className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700"
                    />
                  </div>
                  <div>
                    <label className="block font-semibold mb-1">Bed Capacity</label>
                    <input
                      type="number"
                      value={wizardForm.bedCapacity}
                      onChange={(e) =>
                        setWizardForm({
                          ...wizardForm,
                          bedCapacity: parseInt(e.target.value, 10) || 0,
                        })
                      }
                      className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 font-mono"
                    />
                  </div>
                  <div>
                    <label className="block font-semibold mb-1">Subscription Plan</label>
                    <select
                      value={wizardForm.subscriptionPlan}
                      onChange={(e) => {
                        const plan = e.target.value as TenantSubscriptionPlan;
                        const configured = planPrices.priceFor(plan); // set by the platform administrator; null = not configured
                        setWizardForm({
                          ...wizardForm,
                          subscriptionPlan: plan,
                          monthlyFeeXaf: configured ?? 0,
                        });
                      }}
                      className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700"
                    >
                      <option value="Enterprise Health System">Enterprise Health System</option>
                      <option value="Regional Network Tier">Regional Network Tier</option>
                      <option value="District Hospital Tier">District Hospital Tier</option>
                      <option value="Standard Clinic Tier">Standard Clinic Tier</option>
                      <option value="Mobile Outreach Free">Mobile Outreach Free</option>
                    </select>
                  </div>
                  <div>
                    <label className="block font-semibold mb-1">Monthly Billing Fee (XAF)</label>
                    <input
                      type="number"
                      value={wizardForm.monthlyFeeXaf}
                      onChange={(e) =>
                        setWizardForm({
                          ...wizardForm,
                          monthlyFeeXaf: parseInt(e.target.value, 10) || 0,
                        })
                      }
                      className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 font-mono tabular-nums font-bold"
                    />
                  </div>
                </div>
              </div>
            )}

            {/* STEP 3: ADMIN ACCOUNT & AUTOMATED SCHEMA DEPLOYMENT */}
            {onboardingStep === 3 && (
              <div className="space-y-4 text-xs">
                <div className="p-3.5 bg-teal-50 dark:bg-teal-950/40 rounded-xl border border-teal-200 dark:border-teal-800 space-y-1.5 text-teal-900 dark:text-teal-200">
                  <div className="font-bold flex items-center gap-1.5">
                    <KeyRound className="w-4 h-4 text-teal-700" />
                    Automated SQLite Edge Schema & Admin Provisioning
                  </div>
                  <p className="text-[11px] leading-relaxed">
                    Completing this step will automatically generate the facility encryption key, seed the full MINSANTE table schemas, and provision an administrator user account.
                  </p>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <div>
                    <label className="block font-semibold mb-1">Facility Administrator Full Name *</label>
                    <input
                      type="text"
                      required
                      placeholder="e.g. Dr. Thomas Manga"
                      value={wizardForm.adminName}
                      onChange={(e) => setWizardForm({ ...wizardForm, adminName: e.target.value })}
                      className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700"
                    />
                  </div>
                  <div>
                    <label className="block font-semibold mb-1">Admin Email Address *</label>
                    <input
                      type="email"
                      required
                      placeholder="admin@sangmelima-cma.cm"
                      value={wizardForm.adminEmail}
                      onChange={(e) => setWizardForm({ ...wizardForm, adminEmail: e.target.value })}
                      className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700"
                    />
                  </div>
                  <div className="sm:col-span-2">
                    <label className="block font-semibold mb-1">Temporary Security Password</label>
                    <input
                      type="text"
                      placeholder="Auto-generated secure password"
                      value={wizardForm.adminPassword || 'SaaSAdmin#2026!Secure'}
                      onChange={(e) => setWizardForm({ ...wizardForm, adminPassword: e.target.value })}
                      className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 font-mono"
                    />
                  </div>
                </div>
              </div>
            )}

            {/* Stepper Navigation Buttons */}
            <div className="flex items-center justify-between pt-3 border-t border-slate-200 dark:border-slate-800">
              <button
                type="button"
                disabled={onboardingStep === 1}
                onClick={() => setOnboardingStep((s) => s - 1)}
                className="px-4 py-2 text-xs font-semibold rounded-lg border border-slate-300 dark:border-slate-700 disabled:opacity-40 cursor-pointer"
              >
                Previous
              </button>

              {onboardingStep < 3 ? (
                <button
                  type="button"
                  onClick={() => setOnboardingStep((s) => s + 1)}
                  className="px-4 py-2 text-xs font-bold rounded-lg bg-teal-800 text-white hover:bg-teal-900 cursor-pointer"
                >
                  Continue
                </button>
              ) : (
                <button
                  type="submit"
                  className="px-5 py-2 text-xs font-bold rounded-lg bg-emerald-700 text-white hover:bg-emerald-800 flex items-center gap-1.5 cursor-pointer shadow-sm"
                >
                  <Sparkles className="w-3.5 h-3.5" />
                  <span>Execute Automated Provisioning</span>
                </button>
              )}
            </div>
          </form>
        </div>
      )}

      {/* =========================================================================
          MODAL 2: CLINICAL ENCOUNTER DEEP-DIVE INSPECTOR
         ========================================================================= */}
      {inspectingEncounter && (
        <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-xs flex items-center justify-center p-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-300 dark:border-slate-700 p-6 max-w-xl w-full shadow-2xl space-y-4 max-h-[90vh] overflow-y-auto">
            <div className="flex items-center justify-between border-b border-slate-200 dark:border-slate-800 pb-3">
              <div>
                <span className="text-[10px] font-mono text-teal-700 dark:text-teal-400 uppercase font-bold">
                  {inspectingEncounter.facilityName} ({inspectingEncounter.facilityCode})
                </span>
                <h3 className="text-base font-bold text-slate-900 dark:text-white">
                  Clinical Encounter Deep-Dive Audit
                </h3>
              </div>
              <button
                onClick={() => setInspectingEncounter(null)}
                className="text-slate-400 hover:text-slate-600"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="space-y-3 text-xs">
              <div className="p-3 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 space-y-1">
                <div className="font-bold text-sm text-slate-900 dark:text-white">
                  Patient: {inspectingEncounter.patientName} ({inspectingEncounter.clinicNumber})
                </div>
                <div className="text-slate-500">
                  Attending Clinician: {inspectingEncounter.clinicianName} ({inspectingEncounter.clinicianRole}) &bull; Date: {inspectingEncounter.date}
                </div>
              </div>

              <div>
                <div className="font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Primary Diagnosis:
                </div>
                <div className="p-2.5 rounded-lg bg-emerald-50 dark:bg-emerald-950/40 text-emerald-800 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800 font-bold">
                  {inspectingEncounter.primaryDiagnosis}
                </div>
              </div>

              <div>
                <div className="font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Examination & Clinical Notes:
                </div>
                <div className="p-3 rounded-lg bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-slate-800 dark:text-slate-200 leading-relaxed">
                  {inspectingEncounter.examinationNotes}
                </div>
              </div>

              {inspectingEncounter.prescriptions?.length > 0 && (
                <div>
                  <div className="font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Dispensed Prescriptions ({inspectingEncounter.prescriptions.length}):
                  </div>
                  <div className="space-y-1.5">
                    {inspectingEncounter.prescriptions.map((rx: any, idx: number) => (
                      <div
                        key={idx}
                        className="p-2 rounded bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 flex items-center justify-between font-mono"
                      >
                        <span className="font-bold text-teal-800 dark:text-teal-300">
                          {rx.medicationName} ({rx.dosage})
                        </span>
                        <span>{rx.quantityDispensed} units</span>
                      </div>
                    ))}
                  </div>
                </div>
              )}
            </div>

            <div className="pt-3 border-t border-slate-200 dark:border-slate-800 flex justify-end">
              <button
                onClick={() => setInspectingEncounter(null)}
                className="px-4 py-2 text-xs font-bold rounded-lg bg-teal-800 text-white"
              >
                Close Inspector
              </button>
            </div>
          </div>
        </div>
      )}

      {/* =========================================================================
          MODAL 3: PATIENT DOSSIER INSPECTOR
         ========================================================================= */}
      {inspectingPatient && (
        <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-xs flex items-center justify-center p-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-300 dark:border-slate-700 p-6 max-w-lg w-full shadow-2xl space-y-4">
            <div className="flex items-center justify-between border-b border-slate-200 dark:border-slate-800 pb-3">
              <div>
                <span className="text-[10px] font-mono text-teal-700 font-bold uppercase">
                  {inspectingPatient.facilityName} ({inspectingPatient.facilityCode})
                </span>
                <h3 className="text-base font-bold text-slate-900 dark:text-white">
                  Patient Medical Dossier
                </h3>
              </div>
              <button
                onClick={() => setInspectingPatient(null)}
                className="text-slate-400 hover:text-slate-600"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="space-y-3 text-xs">
              <div className="grid grid-cols-2 gap-2 p-3 bg-slate-50 dark:bg-slate-800 rounded-xl">
                <div>
                  <span className="text-slate-500 block text-[10px]">Full Name:</span>
                  <span className="font-bold text-sm text-slate-900 dark:text-white">
                    {inspectingPatient.fullName}
                  </span>
                </div>
                <div>
                  <span className="text-slate-500 block text-[10px]">National Health ID (INS):</span>
                  <span className="font-mono font-bold text-teal-700">
                    {inspectingPatient.nationalHealthId || 'INS-PENDING'}
                  </span>
                </div>
                <div>
                  <span className="text-slate-500 block text-[10px]">Demographics:</span>
                  <span>
                    {inspectingPatient.age} years &bull; {inspectingPatient.gender}
                  </span>
                </div>
                <div>
                  <span className="text-slate-500 block text-[10px]">Village & District:</span>
                  <span>
                    {inspectingPatient.village} ({inspectingPatient.healthDistrict})
                  </span>
                </div>
              </div>

              <div>
                <div className="font-semibold mb-1">Known Allergies:</div>
                <div className="p-2 bg-slate-50 dark:bg-slate-800 rounded border border-slate-200 dark:border-slate-700">
                  {inspectingPatient.knownAllergies?.join(', ') || 'No known allergies'}
                </div>
              </div>

              <div>
                <div className="font-semibold mb-1">Chronic Conditions:</div>
                <div className="p-2 bg-slate-50 dark:bg-slate-800 rounded border border-slate-200 dark:border-slate-700">
                  {inspectingPatient.chronicConditions?.join(', ') || 'No chronic conditions registered'}
                </div>
              </div>
            </div>

            <div className="pt-3 border-t border-slate-200 dark:border-slate-800 flex justify-end">
              <button
                onClick={() => setInspectingPatient(null)}
                className="px-4 py-2 text-xs font-bold rounded-lg bg-teal-800 text-white"
              >
                Close Dossier
              </button>
            </div>
          </div>
        </div>
      )}

      {/* =========================================================================
          MODAL 4: DELETE / DE-PROVISION TENANT
         ========================================================================= */}
      {deletingTenant && (
        <div className="fixed inset-0 z-50 bg-black/50 backdrop-blur-xs flex items-center justify-center p-4">
          <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-300 dark:border-slate-700 p-6 max-w-md w-full shadow-2xl space-y-4">
            <div className="w-10 h-10 rounded-full bg-rose-100 text-rose-600 flex items-center justify-center">
              <Trash2 className="w-5 h-5" />
            </div>

            <div>
              <h3 className="text-base font-bold text-slate-900 dark:text-white">
                De-provision Clinic / Hospital?
              </h3>
              <p className="text-xs text-slate-600 dark:text-slate-400 mt-1">
                Are you sure you want to delete <strong>{deletingTenant.name}</strong> ({deletingTenant.code})? This will immediately remove this clinic and its database partition.
              </p>
              {cp && (
                <textarea aria-label="De-provisioning reason" placeholder="Reason (required, kept in the audit trail)" value={deprovisionReason}
                  onChange={(e) => setDeprovisionReason(e.target.value)} className="mt-2 w-full border rounded-lg p-2 text-xs" maxLength={500} />
              )}
            </div>

            <div className="flex items-center justify-end gap-2 pt-3 border-t border-slate-200 dark:border-slate-800">
              <button
                type="button"
                onClick={() => setDeletingTenant(null)}
                className="px-3.5 py-2 text-xs font-semibold rounded-lg border border-slate-300 dark:border-slate-700 cursor-pointer"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleDeleteTenant}
                className="px-4 py-2 text-xs font-bold rounded-lg bg-rose-600 text-white hover:bg-rose-700 cursor-pointer"
              >
                Yes, Delete Clinic
              </button>
            </div>
          </div>
        </div>
      )}

      {/* =========================================================================
          MODAL 5: DIGITAL SIGNATURE & RATIFICATION MODAL
         ========================================================================= */}
      {isSigningModalOpen && (
        <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-xs flex items-center justify-center p-4">
          <form
            onSubmit={handleSignAgreement}
            className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-300 dark:border-slate-700 p-6 max-w-lg w-full shadow-2xl space-y-4 max-h-[90vh] overflow-y-auto"
          >
            <div className="flex items-center justify-between border-b border-slate-200 dark:border-slate-800 pb-3">
              <div className="flex items-center gap-2">
                <ShieldCheck className="w-5 h-5 text-teal-700 dark:text-teal-400" />
                <h3 className="text-base font-bold text-slate-900 dark:text-white">
                  Ratify HIPAA Data Sharing Agreement
                </h3>
              </div>
              <button
                type="button"
                onClick={() => setIsSigningModalOpen(false)}
                className="text-slate-400 hover:text-slate-600"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="p-3 bg-teal-50 dark:bg-teal-950/40 border border-teal-200 dark:border-teal-800 rounded-xl text-xs space-y-1">
              <div className="font-bold text-teal-900 dark:text-teal-200">
                Facility: {currentAgreement.facilityName} ({currentAgreement.facilityCode})
              </div>
              <div className="text-teal-800 dark:text-teal-300">
                License: <strong>{currentAgreement.licenseType}</strong> &bull; Compensation: <strong>{currentAgreement.compensationModel.replace(/_/g, ' ').toUpperCase()}</strong>
              </div>
            </div>

            <div className="space-y-3 text-xs">
              <div>
                <label className="block font-semibold mb-1 text-slate-700 dark:text-slate-300">
                  Authorized Signatory Name *
                </label>
                <input
                  type="text"
                  required
                  value={signatoryNameInput}
                  onChange={(e) => setSignatoryNameInput(e.target.value)}
                  placeholder="e.g. Dr. Joseph Ndongo"
                  className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white"
                />
              </div>

              <div>
                <label className="block font-semibold mb-1 text-slate-700 dark:text-slate-300">
                  Legal Executive Title *
                </label>
                <input
                  type="text"
                  required
                  value={signatoryTitleInput}
                  onChange={(e) => setSignatoryTitleInput(e.target.value)}
                  placeholder="e.g. Medical Director / Directeur Général"
                  className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white"
                />
              </div>

              <div className="flex items-start gap-2 pt-2">
                <input
                  type="checkbox"
                  id="modalSignCheck"
                  checked={hasAgreedToDuaTerms}
                  onChange={(e) => setHasAgreedToDuaTerms(e.target.checked)}
                  className="mt-0.5 h-4 w-4 rounded border-slate-300 text-teal-800"
                />
                <label htmlFor="modalSignCheck" className="text-slate-600 dark:text-slate-400 text-xs">
                  I certify that I have legal executive power to bind this facility to the HIPAA Safe Harbor Data Use Agreement, covenants, and selected compensation framework.
                </label>
              </div>
            </div>

            <div className="flex items-center justify-end gap-2 pt-3 border-t border-slate-200 dark:border-slate-800">
              <button
                type="button"
                onClick={() => setIsSigningModalOpen(false)}
                className="px-3.5 py-2 text-xs font-semibold rounded-lg border border-slate-300 dark:border-slate-700"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={!hasAgreedToDuaTerms || !signatoryNameInput.trim()}
                className="px-4 py-2 text-xs font-bold rounded-lg bg-teal-800 hover:bg-teal-900 text-white disabled:opacity-40"
              >
                Ratify &amp; Generate SHA-256 Seal
              </button>
            </div>
          </form>
        </div>
      )}

      {/* =========================================================================
          MODAL 6: IN-KIND EQUIPMENT & PHARMACEUTICAL CATALOG ORDER MODAL
         ========================================================================= */}
      {isClaimProductModalOpen && (
        <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-xs flex items-center justify-center p-4">
          <form
            onSubmit={handleClaimProduct}
            className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-300 dark:border-slate-700 p-6 max-w-xl w-full shadow-2xl space-y-4 max-h-[90vh] overflow-y-auto"
          >
            <div className="flex items-center justify-between border-b border-slate-200 dark:border-slate-800 pb-3">
              <div className="flex items-center gap-2">
                <Truck className="w-5 h-5 text-amber-600" />
                <h3 className="text-base font-bold text-slate-900 dark:text-white">
                  Order Hospital Equipment &amp; Medical Supplies
                </h3>
              </div>
              <button
                type="button"
                onClick={() => setIsClaimProductModalOpen(false)}
                className="text-slate-400 hover:text-slate-600"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="p-3 bg-slate-50 dark:bg-slate-800/60 rounded-xl flex items-center justify-between text-xs">
              <div>
                <span className="text-slate-500 block">Available Accrued Balance</span>
                <span className="text-base font-bold font-mono text-emerald-700 dark:text-emerald-400">
                  {currentAgreement.accruedCompensationBalanceXaf.toLocaleString()} XAF
                </span>
              </div>
              <div className="text-right">
                <span className="text-slate-500 block">Facility Destination</span>
                <span className="font-semibold text-slate-900 dark:text-white">
                  {currentAgreement.facilityName}
                </span>
              </div>
            </div>

            <div className="space-y-3 text-xs">
              <div>
                <label className="block font-semibold mb-1 text-slate-700 dark:text-slate-300">
                  Select Equipment / Pharmaceutical Product *
                </label>
                <select
                  required
                  value={selectedCatalogProduct?.id || ''}
                  onChange={(e) => {
                    const prod = inKindCatalog.find((p) => p.id === e.target.value) || null;
                    setSelectedCatalogProduct(prod);
                  }}
                  className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-medium"
                >
                  <option value="">-- Choose from Verified Partner Catalog --</option>
                  {inKindCatalog.map((prod) => (
                    <option key={prod.id} value={prod.id}>
                      [{prod.category}] {prod.name} ({prod.partnerName}) &bull; {prod.unitValueXaf.toLocaleString()} XAF
                    </option>
                  ))}
                </select>
              </div>

              {selectedCatalogProduct && (
                <div className="p-3 bg-teal-50/60 dark:bg-teal-950/30 border border-teal-200 dark:border-teal-800/50 rounded-xl text-xs space-y-1.5">
                  <div className="flex justify-between">
                    <span className="font-bold text-slate-900 dark:text-white">
                      {selectedCatalogProduct.name}
                    </span>
                    <span className="font-mono font-bold text-teal-800 dark:text-teal-300">
                      {selectedCatalogProduct.unitValueXaf.toLocaleString()} XAF / unit
                    </span>
                  </div>
                  <div className="text-slate-600 dark:text-slate-400 text-[11px]">
                    {selectedCatalogProduct.specifications}
                  </div>
                  <div className="text-slate-500 text-[10px]">
                    Fulfilled by: <strong>{selectedCatalogProduct.partnerName}</strong> &bull; Lead time: 5-7 business days
                  </div>
                </div>
              )}

              <div>
                <label className="block font-semibold mb-1 text-slate-700 dark:text-slate-300">
                  Quantity Required
                </label>
                <input
                  type="number"
                  min="1"
                  max="50"
                  value={claimQuantity}
                  onChange={(e) => setClaimQuantity(Math.max(1, parseInt(e.target.value, 10) || 1))}
                  className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-mono"
                />
              </div>

              {selectedCatalogProduct && (
                <div className="pt-2 border-t border-slate-200 dark:border-slate-800 flex justify-between items-center text-xs font-semibold">
                  <span>Total Order Cost:</span>
                  <span
                    className={`font-mono text-sm font-bold ${
                      selectedCatalogProduct.unitValueXaf * claimQuantity >
                      currentAgreement.accruedCompensationBalanceXaf
                        ? 'text-rose-600'
                        : 'text-emerald-700 dark:text-emerald-400'
                    }`}
                  >
                    {(selectedCatalogProduct.unitValueXaf * claimQuantity).toLocaleString()} XAF
                  </span>
                </div>
              )}
            </div>

            <div className="flex items-center justify-end gap-2 pt-3 border-t border-slate-200 dark:border-slate-800">
              <button
                type="button"
                onClick={() => setIsClaimProductModalOpen(false)}
                className="px-3.5 py-2 text-xs font-semibold rounded-lg border border-slate-300 dark:border-slate-700"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={
                  !selectedCatalogProduct ||
                  selectedCatalogProduct.unitValueXaf * claimQuantity >
                    currentAgreement.accruedCompensationBalanceXaf
                }
                className="px-4 py-2 text-xs font-bold rounded-lg bg-teal-800 hover:bg-teal-900 text-white disabled:opacity-40"
              >
                Confirm Dispatch Order
              </button>
            </div>
          </form>
        </div>
      )}

      {/* =========================================================================
          MODAL 7: CASH COMPENSATION DISBURSEMENT MODAL
         ========================================================================= */}
      {isCashPayoutModalOpen && (
        <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-xs flex items-center justify-center p-4">
          <form
            onSubmit={handleCashPayout}
            className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-300 dark:border-slate-700 p-6 max-w-md w-full shadow-2xl space-y-4"
          >
            <div className="flex items-center justify-between border-b border-slate-200 dark:border-slate-800 pb-3">
              <div className="flex items-center gap-2">
                <DollarSign className="w-5 h-5 text-emerald-600" />
                <h3 className="text-base font-bold text-slate-900 dark:text-white">
                  Request Cash Disbursement
                </h3>
              </div>
              <button
                type="button"
                onClick={() => setIsCashPayoutModalOpen(false)}
                className="text-slate-400 hover:text-slate-600"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="p-3 bg-slate-50 dark:bg-slate-800/60 rounded-xl text-xs space-y-1">
              <div className="flex justify-between">
                <span className="text-slate-500">Available Accrued Balance:</span>
                <span className="font-bold font-mono text-emerald-700 dark:text-emerald-400">
                  {currentAgreement.accruedCompensationBalanceXaf.toLocaleString()} XAF
                </span>
              </div>
              <div className="flex justify-between text-[11px]">
                <span className="text-slate-500">Beneficiary Institution:</span>
                <span className="font-semibold text-slate-800 dark:text-slate-200">
                  {currentAgreement.facilityName}
                </span>
              </div>
            </div>

            <div className="space-y-3 text-xs">
              <div>
                <label className="block font-semibold mb-1 text-slate-700 dark:text-slate-300">
                  Disbursement Amount (XAF) *
                </label>
                <input
                  type="number"
                  required
                  min="500"
                  max={currentAgreement.accruedCompensationBalanceXaf}
                  value={payoutAmountXaf}
                  onChange={(e) => setPayoutAmountXaf(parseInt(e.target.value, 10) || 0)}
                  className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-mono"
                />
              </div>

              <div>
                <label className="block font-semibold mb-1 text-slate-700 dark:text-slate-300">
                  Payout Remittance Channel *
                </label>
                <select
                  value={payoutChannel}
                  onChange={(e) => setPayoutChannel(e.target.value as any)}
                  className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-medium"
                >
                  <option value="mtn_momo">MTN Mobile Money Cameroon</option>
                  <option value="orange_money">Orange Money Cameroon</option>
                  <option value="bank_transfer">Direct Treasury Wire (UBA / Ecobank)</option>
                </select>
              </div>

              <div>
                <label className="block font-semibold mb-1 text-slate-700 dark:text-slate-300">
                  Destination Account / Phone Number *
                </label>
                <input
                  type="text"
                  required
                  value={payoutRecipient}
                  onChange={(e) => setPayoutRecipient(e.target.value)}
                  placeholder="e.g. +237 677 888 999 or CM21 1000 5000 ..."
                  className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white font-mono"
                />
              </div>
            </div>

            <div className="flex items-center justify-end gap-2 pt-3 border-t border-slate-200 dark:border-slate-800">
              <button
                type="button"
                onClick={() => setIsCashPayoutModalOpen(false)}
                className="px-3.5 py-2 text-xs font-semibold rounded-lg border border-slate-300 dark:border-slate-700"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={
                  payoutAmountXaf <= 0 ||
                  payoutAmountXaf > currentAgreement.accruedCompensationBalanceXaf ||
                  !payoutRecipient.trim()
                }
                className="px-4 py-2 text-xs font-bold rounded-lg bg-emerald-800 hover:bg-emerald-900 text-white disabled:opacity-40"
              >
                Disburse Payout
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};
