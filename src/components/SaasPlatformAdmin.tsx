/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Platform overview: the platform administrator's home screen.
 * Hospitals (status, plan, open, suspend, remove), subscriptions, activity, clinical records across hospitals,
 * audit log and data licensing. Built on the UI kit (docs/UI_STYLE_GUIDE.md).
 */

import React, { useState, useMemo, useEffect, useId } from 'react';
import { Building2, CreditCard, Plus, CheckCircle2, AlertTriangle, RefreshCw, Calendar } from 'lucide-react';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls, type BadgeTone } from './ui';
import { Page, Panel, Segmented, StatGrid, StatTile, Toolbar } from './ui/page';
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list';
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
export const CONTROL_PLANE_REFUSED = 'This action is not available yet; nothing was changed.';

// ---- Presentation helpers (no data access) ----
const inputCls = `${controlCls} min-h-10`;
const selCls = 'border border-slate-300 bg-white text-slate-900 max-w-full';
/** "past_due" / "IN_TRANSIT" -> "Past due" / "In transit". */
const sentence = (s: unknown): string => {
  const t = String(s ?? '').replace(/_/g, ' ').trim().toLowerCase();
  return t ? t.charAt(0).toUpperCase() + t.slice(1) : '—';
};
const has = (q: string, ...parts: unknown[]): boolean => {
  const needle = q.trim().toLowerCase();
  return !needle || parts.filter(Boolean).join(' ').toLowerCase().includes(needle);
};
const statusTone = (s: string): BadgeTone =>
  s === 'active' ? 'ok' : s === 'suspended' || s === 'deprovisioned' ? 'danger' : s === 'past_due' || s === 'pending' ? 'warn' : s === 'trial' ? 'info' : 'neutral';

/** Table cell: one primary line and at most one secondary line. */
const Two: React.FC<{ a: React.ReactNode; b?: React.ReactNode }> = ({ a, b }) => (
  <>
    <div className="font-medium text-slate-900">{a}</div>
    {b ? <div className="text-xs text-slate-500">{b}</div> : null}
  </>
);
const Fact: React.FC<{ label: string; value: React.ReactNode; hint?: React.ReactNode }> = ({ label, value, hint }) => (
  <div className="min-w-0">
    <dt className="text-xs text-slate-500">{label}</dt>
    <dd className="text-sm font-medium text-slate-900 break-words">{value}</dd>
    {hint ? <dd className="text-xs text-slate-500 break-words">{hint}</dd> : null}
  </div>
);
const noticeCls = { warn: 'bg-amber-50 border-amber-200 text-amber-900', danger: 'bg-red-50 border-red-200 text-red-900', info: 'bg-blue-50 border-blue-200 text-blue-900' };
const Notice: React.FC<{ tone: keyof typeof noticeCls; role: 'alert' | 'status'; children: React.ReactNode }> = ({ tone, role, children }) => (
  <div role={role} className={`p-3 rounded-xl border text-sm ${noticeCls[tone]}`}>{children}</div>
);
/** Dialog: solid white, one title, actions bottom right. Renders a form when onSubmit is given. */
const Modal: React.FC<{ title: string; footer: React.ReactNode; wide?: boolean; onSubmit?: (e: React.FormEvent) => void; children: React.ReactNode }> = ({ title, footer, wide, onSubmit, children }) => {
  const id = useId();
  const cls = `bg-white rounded-2xl border border-slate-200 w-full ${wide ? 'max-w-2xl' : 'max-w-lg'} max-h-[90vh] overflow-y-auto p-5 sm:p-6 space-y-4`;
  const body = (
    <>
      <h2 id={id} className="text-base font-semibold text-slate-900 break-words">{title}</h2>
      {children}
      <div className="flex flex-wrap justify-end gap-2 pt-2">{footer}</div>
    </>
  );
  return (
    <div className="fixed inset-0 z-50 bg-slate-900/50 flex items-center justify-center p-4">
      {onSubmit
        ? <form role="dialog" aria-modal="true" aria-labelledby={id} onSubmit={onSubmit} className={cls}>{body}</form>
        : <div role="dialog" aria-modal="true" aria-labelledby={id} className={cls}>{body}</div>}
    </div>
  );
};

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
    'observatory' | 'analytics' | 'registry' | 'audit' | 'subscriptions' | 'licensing-hub' | 'flags'
  >('registry');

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
    triggerToast('Data refreshed');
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
    triggerToast(`Licence type updated for ${updated.facilityName}`);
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
    triggerToast(`Compensation method updated for ${updated.facilityName}`);
    if (onDataMutated) onDataMutated();
  };

  const handleSignAgreement = (e: React.FormEvent) => {
    e.preventDefault();
    if (cpRefuse()) return;
    if (!signatoryNameInput.trim()) {
      triggerToast('Enter the name of the signatory');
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
    triggerToast(`Agreement signed for ${signed.facilityName}`);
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
      triggerToast(result.error || 'The order could not be placed');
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
      triggerToast(`Payout of ${payoutAmountXaf.toLocaleString()} XAF requested for ${payoutRecipient}`);
      if (onDataMutated) onDataMutated();
    } else {
      triggerToast(result.error || 'The payout could not be requested');
    }
  };

  // Toggle Facility Status (Active / Suspended / Pending)
  const handleToggleStatus = (tenant: TenantHospital, newStatus: TenantSubscriptionStatus) => {
    if (cp) {
      setCpError(null);
      cp.changeSubscription(tenant.id, { status: newStatus }).then(() => {
        cpTenants.reload(); cpMetrics.reload();
        triggerToast(`${tenant.name} is now ${newStatus.replace(/_/g, ' ')}`);
        if (onDataMutated) onDataMutated();
      }, cpFail('Status not changed'));
      return;
    }
    offlineDb.toggleFacilityStatus(tenant.id, newStatus);
    setTenants(offlineDb.getTenantHospitals());
    setAuditLogs(offlineDb.getGlobalAuditLogs());
    triggerToast(`${tenant.name} is now ${newStatus.replace(/_/g, ' ')}`);
    if (onDataMutated) onDataMutated();
  };

  // Automated Facility Onboarding Flow Execution
  const handleCompleteOnboardingWizard = (e: React.FormEvent) => {
    e.preventDefault();
    if (!wizardForm.name || !wizardForm.code || !wizardForm.adminEmail) return;
    if (cp) {
      // No password is sent (identity provider owns credentials); plan must exist on the server; fee only if typed (D191).
      const plan = (cpPlans.items ?? []).find((pl) => pl.name === wizardForm.subscriptionPlan || pl.id === wizardForm.subscriptionPlan);
      if (!plan) { setCpError(`Hospital not added: the plan "${wizardForm.subscriptionPlan}" is not set up yet.`); return; }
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
        triggerToast(`${t.displayName} added. Its features start switched off.`);
        if (onDataMutated) onDataMutated();
      }, cpFail('Hospital not added'));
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
      `${result.tenant.name} added. Administrator: ${result.adminUser.email}`
    );
    if (onDataMutated) onDataMutated();
  };

  const handleDeleteTenant = () => {
    if (!deletingTenant) return;
    if (cp) {
      // Soft, final de-provisioning with a required reason; the tenant row is kept (no hard delete).
      if (deprovisionReason.trim().length < 10) { setCpError('A reason of at least 10 characters is required.'); return; }
      const t = deletingTenant;
      setCpError(null);
      cp.changeSubscription(t.id, { status: 'deprovisioned', reason: deprovisionReason.trim() }).then(() => {
        cpTenants.reload(); cpMetrics.reload();
        triggerToast(`${t.name} closed (record kept)`);
        setDeletingTenant(null); setDeprovisionReason('');
        if (onDataMutated) onDataMutated();
      }, cpFail('Hospital not removed'));
      return;
    }
    offlineDb.deleteTenantHospital(deletingTenant.id);
    setTenants(offlineDb.getTenantHospitals());
    setAuditLogs(offlineDb.getGlobalAuditLogs());
    triggerToast(`${deletingTenant.name} removed`);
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
    }, cpFail('Session refused'));
  };

  const handleEndImpersonation = () => {
    if (!cp || !activeGrant) return;
    cp.endImpersonation(activeGrant.sessionId).then(() => setActiveGrant(null), cpFail('Session not ended'));
  };

  const handleImpersonateTenant = (tenant: TenantHospital) => {
    if (cp) { setCpError(null); setImpersonating(tenant); return; }
    offlineDb.impersonateTenant(tenant.id);
    triggerToast(`Opening ${tenant.name}`);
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

  // ---- Presentation only below: labels, list filters and pagination. Counts always come from the full lists. ----
  const L = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const barLang = language === 'fr' ? 'fr' : 'en';
  const xaf = (n: number) => `${(n || 0).toLocaleString()} XAF`;
  const day = (iso?: string | null) => (iso ? iso.replace('T', ' ').slice(0, 16) : '—');
  const openWizard = () => { setOnboardingStep(1); setIsOnboardingWizardOpen(true); };
  const statusLabel = (s: string) => ({
    active: L('Active', 'Actif'), suspended: L('Suspended', 'Suspendu'), pending: L('Pending', 'En attente'), trial: L('Trial', 'Essai'),
    past_due: L('Past due', 'En retard'), deprovisioned: L('Removed', 'Retiré'), pending_signature: L('Not signed', 'Non signé'),
  } as Record<string, string>)[s] ?? sentence(s);
  const eventLabel = (a: string) => ({
    FACILITY_PROVISIONED: L('Hospital added', 'Hôpital ajouté'), ADMIN_LOGIN: L('Administrator sign-in', 'Connexion administrateur'),
    CONFIG_UPDATED: L('Settings changed', 'Paramètres modifiés'), STATUS_TOGGLED: L('Status changed', 'Statut modifié'),
    CLINICAL_ACCESS: L('Record viewed', 'Dossier consulté'), SCHEMA_MIGRATION: L('System update', 'Mise à jour du système'),
  } as Record<string, string>)[a] ?? sentence(a);
  const hospitalOptions = tenants.map((t) => <option key={t.id} value={t.id}>{t.name}</option>);
  const scopeSelect = (
    <select aria-label={L('Hospital', 'Hôpital')} value={selectedFacilityScope} onChange={(e) => setSelectedFacilityScope(e.target.value)} className={selCls}>
      <option value="all">{L('All hospitals', 'Tous les hôpitaux')}</option>
      {hospitalOptions}
    </select>
  );

  const [subQuery, setSubQuery] = useState('');
  const [subStatus, setSubStatus] = useState('all');
  const [usageQuery, setUsageQuery] = useState('');
  const [obsQuery, setObsQuery] = useState('');
  const [auditQuery, setAuditQuery] = useState('');
  const subQ = useDebouncedValue(subQuery);
  const usageQ = useDebouncedValue(usageQuery);
  const obsQ = useDebouncedValue(obsQuery);
  const auditQ = useDebouncedValue(auditQuery);

  const subRows = useMemo(
    () => tenants.filter((t) => (subStatus === 'all' || t.subscriptionStatus === subStatus) && has(subQ, t.name, t.code, t.subscriptionPlan)),
    [tenants, subQ, subStatus],
  );
  const usageRows = useMemo(
    () => tenants.filter((t) => (selectedFacilityScope === 'all' || t.id === selectedFacilityScope) && has(usageQ, t.name, t.code)),
    [tenants, usageQ, selectedFacilityScope],
  );
  const maxPatients = useMemo(() => Math.max(1, ...tenants.map((t) => t.monthlyPatients || 0)), [tenants]);
  const planRows = useMemo(() => {
    const m = new Map<string, { plan: string; count: number; fee: number }>();
    for (const t of tenants) {
      const key = t.subscriptionPlan || '—';
      const r = m.get(key) ?? { plan: key, count: 0, fee: 0 };
      r.count += 1; r.fee += t.monthlyFeeXaf || 0; m.set(key, r);
    }
    return Array.from(m.values());
  }, [tenants]);
  const obsAll: any[] =
    observatorySection === 'patients' ? masterData.patients
    : observatorySection === 'prescriptions' ? masterData.prescriptions
    : observatorySection === 'triage' ? masterData.preconsults
    : observatorySection === 'lab' ? masterData.labOrders
    : observatorySection === 'admissions' ? masterData.admissions
    : masterData.encounters;
  const obsRows = useMemo(
    () => obsAll.filter((r) => has(obsQ, r.patientName, r.fullName, r.facilityName, r.facilityCode, r.medicationName, r.testName, r.primaryDiagnosis, r.clinicianName)),
    [obsAll, obsQ],
  );
  const auditRows = useMemo(
    () => filteredAuditLogs.filter((l) => has(auditQ, l.actorName, l.facilityName, l.details, l.actionType)),
    [filteredAuditLogs, auditQ],
  );
  const deliveries = currentAgreement.deliveries;

  const pgTenants = usePagination(filteredTenants, { pageSize: 20, resetKey: `${searchQuery}|${statusFilter}|${regionFilter}` });
  const pgSubs = usePagination(subRows, { pageSize: 20, resetKey: `${subQ}|${subStatus}` });
  const pgUsage = usePagination(usageRows, { pageSize: 20, resetKey: `${usageQ}|${selectedFacilityScope}` });
  const pgObs = usePagination(obsRows, { pageSize: 20, resetKey: `${observatorySection}|${selectedFacilityScope}|${obsQ}` });
  const pgAudit = usePagination(auditRows, { pageSize: 20, resetKey: `${auditQ}|${auditActionFilter}|${selectedFacilityScope}` });
  const pgDeliveries = usePagination(deliveries, { pageSize: 20, resetKey: selectedLicensingFacilityId });

  const lic = currentAgreement.licenseType;
  const comp = currentAgreement.compensationModel;
  const licenceOptions = [
    {
      key: 'research', on: lic.includes('Research') && !lic.includes('Commercial'),
      name: L('Research', 'Recherche'), about: L('Universities and clinical studies, non-commercial.', 'Universités et études cliniques, sans but commercial.'),
      rate: L('500 XAF per 100 records', '500 XAF pour 100 dossiers'), action: L('Select research', 'Choisir recherche'),
      pick: () => handleToggleLicenseType('Academic & Clinical Research License', ['academic_clinical_research']),
    },
    {
      key: 'public', on: lic.includes('Public Health') || lic.includes('Surveillance'),
      name: L('Public health', 'Santé publique'), about: L('Health ministry and disease surveillance.', 'Ministère de la santé et surveillance des maladies.'),
      rate: L('500 XAF per 100 records, priority for supplies', '500 XAF pour 100 dossiers, priorité d’approvisionnement'), action: L('Select public health', 'Choisir santé publique'),
      pick: () => handleToggleLicenseType('Public Health & Epidemiological Surveillance License', ['epidemiological_surveillance', 'pharmacovigilance_amr']),
    },
    {
      key: 'commercial', on: lic.includes('Commercial'),
      name: L('Commercial', 'Commercial'), about: L('Companies developing medicines and diagnostic tools.', 'Entreprises développant des médicaments et des outils de diagnostic.'),
      rate: L('650 XAF per 100 records', '650 XAF pour 100 dossiers'), action: L('Select commercial', 'Choisir commercial'),
      pick: () => handleToggleLicenseType('Commercial Life Sciences & AI Training License', ['commercial_ai_training', 'supply_chain_logistics']),
    },
  ];
  const compensationOptions = [
    {
      key: 'cash', on: comp === 'cash_xaf', name: L('Cash', 'Espèces'),
      about: L('Paid to the hospital by bank transfer or mobile money.', 'Versé à l’hôpital par virement ou mobile money.'),
      action: L('Choose cash', 'Choisir espèces'), pick: () => handleToggleCompensationModel('cash_xaf'),
    },
    {
      key: 'supplies', on: comp === 'medication_shipment', name: L('Medical supplies', 'Fournitures médicales'),
      about: L('Medicines delivered by a partner distributor.', 'Médicaments livrés par un distributeur partenaire.'),
      action: L('Choose supplies', 'Choisir fournitures'), pick: () => handleToggleCompensationModel('medication_shipment', 'Medications', 'partner-laborex'),
    },
    {
      key: 'equipment', on: comp === 'hospital_beds' || comp === 'diagnostic_equipment', name: L('Equipment and beds', 'Équipement et lits'),
      about: L('Beds and monitoring equipment delivered by a partner.', 'Lits et équipements de surveillance livrés par un partenaire.'),
      action: L('Choose equipment', 'Choisir équipement'), pick: () => handleToggleCompensationModel('hospital_beds', 'Beds & Furniture', 'partner-biomed'),
    },
    {
      key: 'hybrid', on: comp === 'hybrid_split', name: L('Half cash, half supplies', 'Moitié espèces, moitié fournitures'),
      about: L('Half paid in cash, half delivered as medicines and equipment.', 'Moitié en espèces, moitié en médicaments et équipements.'),
      action: L('Choose hybrid', 'Choisir mixte'), pick: () => handleToggleCompensationModel('hybrid_split', 'Medications', 'partner-laborex'),
    },
  ];
  const compensationName = compensationOptions.find((o) => o.on)?.name ?? sentence(comp);
  const licenceName = licenceOptions.find((o) => o.on)?.name ?? lic;
  const agreementSigned = currentAgreement.status !== 'pending_signature';

  const dialogOpen = !!impersonating || !!deletingTenant || isOnboardingWizardOpen;
  const cpAlert = cpError ? <Notice tone="danger" role="alert">{cpError}</Notice> : null;
  const flagsAvailable = !!cp && !!cpTenants.items;
  const view = activeTab === 'flags' && !flagsAvailable ? 'registry' : activeTab;
  const viewOptions: Array<{ value: typeof activeTab; label: string; count?: number }> = [
    { value: 'registry', label: L('Hospitals', 'Hôpitaux'), count: tenants.length },
    { value: 'subscriptions', label: L('Subscriptions', 'Abonnements') },
    { value: 'analytics', label: L('Activity', 'Activité') },
    { value: 'observatory', label: L('Clinical records', 'Dossiers cliniques') },
    { value: 'audit', label: L('Audit log', 'Journal d’audit') },
    { value: 'licensing-hub', label: L('Data licensing', 'Licences de données') },
    ...(flagsAvailable ? [{ value: 'flags' as const, label: L('Features', 'Fonctionnalités') }] : []),
  ];
  const hospitalCell = (r: any) => <Two a={r.facilityName} b={r.facilityCode} />;

  return (
    <Page lang={barLang} data-testid="platform-overview">
      <PageHeader
        title={L('Platform overview', 'Vue d’ensemble de la plateforme')}
        subtitle={L('Every hospital on the platform, its subscription and its activity.', 'Tous les hôpitaux de la plateforme, leur abonnement et leur activité.')}
        actions={
          <>
            <Button tone="plain" onClick={handleRefresh} title={L(`Last refreshed at ${lastRefreshedAt}`, `Dernière actualisation à ${lastRefreshedAt}`)}>
              <RefreshCw className="w-4 h-4" aria-hidden="true" /> {L('Refresh', 'Actualiser')}
            </Button>
            <Button onClick={openWizard}><Plus className="w-4 h-4" aria-hidden="true" /> {L('Add hospital', 'Ajouter un hôpital')}</Button>
          </>
        }
      />

      {(cpTenants.loadError || cpMetrics.loadError) && (
        <Notice tone="warn" role="alert">
          {L('The server could not be reached', 'Le serveur est injoignable')} ({cpTenants.loadError || cpMetrics.loadError}). {L('Showing the copy saved on this device.', 'Affichage de la copie enregistrée sur cet appareil.')}
        </Notice>
      )}
      {!dialogOpen && cpAlert}
      {activeGrant && (
        <Notice tone="info" role="status">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <span>
              {L('Support session', 'Session d’assistance')} {activeGrant.sessionId} {L('open for', 'ouverte pour')} <strong>{activeGrant.tenantName}</strong> {L('until', 'jusqu’au')} {new Date(activeGrant.expiresAt).toLocaleString()}. {L('Roles', 'Rôles')}: {activeGrant.grantedRoles.join(', ')}.
            </span>
            <Button tone="plain" onClick={handleEndImpersonation}>{L('End session', 'Terminer la session')}</Button>
          </div>
        </Notice>
      )}

      <StatGrid>
        <StatTile label={L('Hospitals', 'Hôpitaux')} value={metrics.totalHospitals} icon={Building2} />
        <StatTile label={L('Active subscriptions', 'Abonnements actifs')} value={metrics.activeHospitals} icon={CheckCircle2} tone="ok" />
        <StatTile label={L('On trial', 'En essai')} value={metrics.trialHospitals} icon={Calendar} />
        <StatTile label={L('Past due', 'En retard de paiement')} value={metrics.pastDueHospitals} icon={AlertTriangle} tone={metrics.pastDueHospitals > 0 ? 'danger' : 'neutral'} />
        <StatTile label={L('Monthly revenue', 'Revenu mensuel')} value={(metrics.totalMrrXaf || 0).toLocaleString()} hint="XAF" icon={CreditCard} />
      </StatGrid>

      <Segmented value={view} onChange={setActiveTab} options={viewOptions} label={L('Platform views', 'Vues de la plateforme')} />

      {/* Hospitals */}
      {view === 'registry' && (
        <Panel title={L('Hospitals', 'Hôpitaux')}>
          <Toolbar>
            <SearchInput value={searchQuery} onChange={setSearchQuery} label={L('Search hospitals', 'Rechercher un hôpital')} />
            <select aria-label={L('Status', 'Statut')} value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)} className={selCls}>
              <option value="all">{L('All statuses', 'Tous les statuts')}</option>
              {['active', 'suspended', 'pending', 'trial', 'past_due'].map((s) => <option key={s} value={s}>{statusLabel(s)}</option>)}
            </select>
            <select aria-label={L('Region', 'Région')} value={regionFilter} onChange={(e) => setRegionFilter(e.target.value)} className={selCls}>
              <option value="all">{L('All regions', 'Toutes les régions')}</option>
              {['Centre', 'Littoral', 'West', 'North', 'Far North', 'Adamawa', 'South'].map((r) => <option key={r} value={r}>{r}</option>)}
            </select>
          </Toolbar>
          {filteredTenants.length === 0 ? (
            <EmptyState
              title={L('No hospital matches these filters.', 'Aucun hôpital ne correspond à ces filtres.')}
              action={<Button tone="plain" onClick={() => { setSearchQuery(''); setStatusFilter('all'); setRegionFilter('all'); }}>{L('Clear filters', 'Effacer les filtres')}</Button>}
            />
          ) : (
            <Table label={L('Hospitals', 'Hôpitaux')}>
              <thead>
                <tr>
                  <th scope="col">{L('Hospital', 'Hôpital')}</th>
                  <th scope="col">{L('Status', 'Statut')}</th>
                  <th scope="col">{L('Plan', 'Formule')}</th>
                  <th scope="col">{L('Size', 'Taille')}</th>
                  <th scope="col" className="text-right">{L('Monthly fee', 'Tarif mensuel')}</th>
                  <th scope="col">{L('Last sign-in', 'Dernière connexion')}</th>
                  <th scope="col" className="text-right">{L('Actions', 'Actions')}</th>
                </tr>
              </thead>
              <tbody>
                {pgTenants.pageItems.map((tenant) => (
                  <tr key={tenant.id} className="h-11">
                    <td>
                      <button type="button" onClick={() => setEditingTenant(tenant)} className="font-medium text-slate-900 text-left hover:underline cursor-pointer">{tenant.name}</button>
                      <div className="text-xs text-slate-500">{[tenant.code, tenant.district, tenant.region].filter(Boolean).join(' · ')}</div>
                    </td>
                    <td><Badge tone={statusTone(tenant.subscriptionStatus)}>{statusLabel(tenant.subscriptionStatus)}</Badge></td>
                    <td><Two a={tenant.subscriptionPlan || '—'} b={sentence(tenant.billingCycle)} /></td>
                    <td className="whitespace-nowrap text-slate-700">{tenant.bedCapacity} {L('beds', 'lits')} · {tenant.activeStaff} {L('staff', 'agents')}</td>
                    <td className="text-right tabular-nums whitespace-nowrap">{xaf(tenant.monthlyFeeXaf)}</td>
                    <td className="tabular-nums whitespace-nowrap text-slate-700">{day(tenant.lastLoginTime || tenant.lastSyncTimestamp)}</td>
                    <td>
                      <div className="flex justify-end gap-2">
                        <Button size="sm" onClick={() => handleImpersonateTenant(tenant)} aria-label={`${L('Open', 'Ouvrir')} ${tenant.name}`}>{L('Open', 'Ouvrir')}</Button>
                        {tenant.subscriptionStatus === 'active' ? (
                          <Button size="sm" tone="plain" onClick={() => handleToggleStatus(tenant, 'suspended')} aria-label={`${L('Suspend', 'Suspendre')} ${tenant.name}`}>{L('Suspend', 'Suspendre')}</Button>
                        ) : (
                          <Button size="sm" tone="plain" onClick={() => handleToggleStatus(tenant, 'active')} aria-label={`${L('Activate', 'Activer')} ${tenant.name}`}>{L('Activate', 'Activer')}</Button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
          <Pagination {...pgTenants.bar} language={barLang} />
        </Panel>
      )}

      {/* Subscriptions */}
      {view === 'subscriptions' && (
        <>
          <Panel title={L('Subscriptions', 'Abonnements')}>
            <Toolbar>
              <SearchInput value={subQuery} onChange={setSubQuery} label={L('Search subscriptions', 'Rechercher un abonnement')} />
              <select aria-label={L('Status', 'Statut')} value={subStatus} onChange={(e) => setSubStatus(e.target.value)} className={selCls}>
                <option value="all">{L('All statuses', 'Tous les statuts')}</option>
                {['active', 'suspended', 'pending', 'trial', 'past_due'].map((s) => <option key={s} value={s}>{statusLabel(s)}</option>)}
              </select>
            </Toolbar>
            {subRows.length === 0 ? (
              <EmptyState
                title={L('No subscription matches these filters.', 'Aucun abonnement ne correspond à ces filtres.')}
                action={<Button tone="plain" onClick={() => { setSubQuery(''); setSubStatus('all'); }}>{L('Clear filters', 'Effacer les filtres')}</Button>}
              />
            ) : (
              <Table label={L('Subscriptions', 'Abonnements')}>
                <thead>
                  <tr>
                    <th scope="col">{L('Hospital', 'Hôpital')}</th>
                    <th scope="col">{L('Plan', 'Formule')}</th>
                    <th scope="col">{L('Billing', 'Facturation')}</th>
                    <th scope="col" className="text-right">{L('Monthly fee', 'Tarif mensuel')}</th>
                    <th scope="col">{L('Status', 'Statut')}</th>
                    <th scope="col" className="text-right">{L('Actions', 'Actions')}</th>
                  </tr>
                </thead>
                <tbody>
                  {pgSubs.pageItems.map((t) => (
                    <tr key={t.id} className="h-11">
                      <td><Two a={t.name} b={t.code} /></td>
                      <td className="text-slate-700">{t.subscriptionPlan || '—'}</td>
                      <td className="text-slate-700">{sentence(t.billingCycle)}</td>
                      <td className="text-right tabular-nums whitespace-nowrap">{xaf(t.monthlyFeeXaf)}</td>
                      <td><Badge tone={statusTone(t.subscriptionStatus)}>{statusLabel(t.subscriptionStatus)}</Badge></td>
                      <td className="text-right">
                        <Button size="sm" tone="plain" onClick={() => triggerToast(L(`Receipt created for ${t.name}`, `Reçu créé pour ${t.name}`))}>{L('Receipt', 'Reçu')}</Button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            )}
            <Pagination {...pgSubs.bar} language={barLang} />
          </Panel>
          {/* Server mode only: both render nothing otherwise */}
          <BillingTermsPanel language={language} tenants={cpTenants.items?.map((t) => ({ id: t.id, name: t.name }))} />
          <SubscriptionPaymentsPanel language={language} tenants={cpTenants.items?.map((t) => ({ id: t.id, name: t.name }))} />
        </>
      )}

      {/* Activity */}
      {view === 'analytics' && (
        <>
          <Panel title={L('Activity by hospital', 'Activité par hôpital')}>
            <Toolbar>
              <SearchInput value={usageQuery} onChange={setUsageQuery} label={L('Search hospitals', 'Rechercher un hôpital')} />
              {scopeSelect}
            </Toolbar>
            <p className="text-sm text-slate-600 mb-3">
              {L('Patients per month, all hospitals', 'Patients par mois, tous les hôpitaux')}: <strong className="text-slate-900 tabular-nums">{metrics.totalMonthlyPatients === null ? L('not available', 'non disponible') : metrics.totalMonthlyPatients.toLocaleString()}</strong>
            </p>
            {usageRows.length === 0 ? (
              <EmptyState
                title={L('No hospital matches this search.', 'Aucun hôpital ne correspond à cette recherche.')}
                action={<Button tone="plain" onClick={() => { setUsageQuery(''); setSelectedFacilityScope('all'); }}>{L('Clear filters', 'Effacer les filtres')}</Button>}
              />
            ) : (
              <Table label={L('Activity by hospital', 'Activité par hôpital')}>
                <thead>
                  <tr>
                    <th scope="col">{L('Hospital', 'Hôpital')}</th>
                    <th scope="col" className="w-2/5">{L('Patients per month', 'Patients par mois')}</th>
                    <th scope="col" className="text-right">{L('Monthly fee', 'Tarif mensuel')}</th>
                  </tr>
                </thead>
                <tbody>
                  {pgUsage.pageItems.map((t) => (
                    <tr key={t.id} className="h-11">
                      <td><Two a={t.name} b={t.code} /></td>
                      <td>
                        <div className="flex items-center gap-3">
                          <div className="flex-1 min-w-16 h-2 rounded-full bg-slate-200 overflow-hidden" aria-hidden="true">
                            <div className="h-full rounded-full bg-slate-500" style={{ width: `${Math.round(((t.monthlyPatients || 0) / maxPatients) * 100)}%` }} />
                          </div>
                          <span className="tabular-nums w-16 text-right">{(t.monthlyPatients || 0).toLocaleString()}</span>
                        </div>
                      </td>
                      <td className="text-right tabular-nums whitespace-nowrap">{xaf(t.monthlyFeeXaf)}</td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            )}
            <Pagination {...pgUsage.bar} language={barLang} />
          </Panel>
          <Panel title={L('Hospitals by plan', 'Hôpitaux par formule')}>
            <Table label={L('Hospitals by plan', 'Hôpitaux par formule')}>
              <thead>
                <tr>
                  <th scope="col">{L('Plan', 'Formule')}</th>
                  <th scope="col" className="text-right">{L('Hospitals', 'Hôpitaux')}</th>
                  <th scope="col" className="text-right">{L('Monthly fees', 'Tarifs mensuels')}</th>
                </tr>
              </thead>
              <tbody>
                {planRows.map((r) => (
                  <tr key={r.plan} className="h-11">
                    <td className="font-medium text-slate-900">{r.plan}</td>
                    <td className="text-right tabular-nums">{r.count}</td>
                    <td className="text-right tabular-nums whitespace-nowrap">{xaf(r.fee)}</td>
                  </tr>
                ))}
              </tbody>
            </Table>
          </Panel>
        </>
      )}

      {/* Clinical records */}
      {view === 'observatory' && (
        <Panel title={L('Clinical records', 'Dossiers cliniques')}>
          <Toolbar>
            <SearchInput value={obsQuery} onChange={setObsQuery} label={L('Search records', 'Rechercher un dossier')} />
            <select aria-label={L('Record type', 'Type de dossier')} value={observatorySection} onChange={(e) => setObservatorySection(e.target.value as typeof observatorySection)} className={selCls}>
              <option value="consultations">{L('Consultations', 'Consultations')} ({masterData.encounters.length})</option>
              <option value="patients">{L('Patients', 'Patients')} ({masterData.patients.length})</option>
              <option value="prescriptions">{L('Prescriptions', 'Ordonnances')} ({masterData.prescriptions.length})</option>
              <option value="triage">{L('Triage', 'Triage')} ({masterData.preconsults.length})</option>
              <option value="lab">{L('Lab orders', 'Demandes de laboratoire')} ({masterData.labOrders.length})</option>
              <option value="admissions">{L('Admissions', 'Hospitalisations')} ({masterData.admissions.length})</option>
            </select>
            {scopeSelect}
          </Toolbar>
          {obsRows.length === 0 ? (
            <EmptyState
              title={L('No record matches this search.', 'Aucun dossier ne correspond à cette recherche.')}
              action={<Button tone="plain" onClick={() => { setObsQuery(''); setSelectedFacilityScope('all'); }}>{L('Clear filters', 'Effacer les filtres')}</Button>}
            />
          ) : (
            <Table label={L('Clinical records', 'Dossiers cliniques')}>
              {observatorySection === 'consultations' && (
                <>
                  <thead>
                    <tr>
                      <th scope="col">{L('Hospital', 'Hôpital')}</th>
                      <th scope="col">{L('Patient', 'Patient')}</th>
                      <th scope="col">{L('Clinician', 'Clinicien')}</th>
                      <th scope="col">{L('Diagnosis', 'Diagnostic')}</th>
                      <th scope="col">{L('Complaint', 'Motif')}</th>
                      <th scope="col">{L('Date', 'Date')}</th>
                      <th scope="col" className="text-right">{L('Actions', 'Actions')}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {pgObs.pageItems.map((enc) => (
                      <tr key={enc.id} className="h-11">
                        <td>{hospitalCell(enc)}</td>
                        <td><Two a={enc.patientName} b={enc.clinicNumber} /></td>
                        <td><Two a={enc.clinicianName} b={sentence(enc.clinicianRole)} /></td>
                        <td><Two a={enc.primaryDiagnosis} b={enc.secondaryDiagnosis} /></td>
                        <td className="max-w-xs"><div className="truncate text-slate-700">{enc.chiefComplaint}</div></td>
                        <td className="tabular-nums whitespace-nowrap text-slate-700">{enc.date}</td>
                        <td className="text-right"><Button size="sm" tone="plain" onClick={() => setInspectingEncounter(enc)}>{L('View', 'Voir')}</Button></td>
                      </tr>
                    ))}
                  </tbody>
                </>
              )}
              {observatorySection === 'patients' && (
                <>
                  <thead>
                    <tr>
                      <th scope="col">{L('Hospital', 'Hôpital')}</th>
                      <th scope="col">{L('Patient', 'Patient')}</th>
                      <th scope="col">{L('National health ID', 'Identifiant national de santé')}</th>
                      <th scope="col">{L('Village', 'Village')}</th>
                      <th scope="col">{L('Allergies', 'Allergies')}</th>
                      <th scope="col">{L('Long-term conditions', 'Maladies chroniques')}</th>
                      <th scope="col" className="text-right">{L('Actions', 'Actions')}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {pgObs.pageItems.map((pat) => (
                      <tr key={pat.id} className="h-11">
                        <td>{hospitalCell(pat)}</td>
                        <td><Two a={pat.fullName} b={`${pat.age} ${L('years', 'ans')} · ${pat.gender}`} /></td>
                        <td className="tabular-nums text-slate-700">{pat.nationalHealthId || L('Not assigned', 'Non attribué')}</td>
                        <td className="text-slate-700">{pat.village}</td>
                        <td>{pat.knownAllergies?.length > 0 ? <Badge tone="danger">{pat.knownAllergies.join(', ')}</Badge> : <span className="text-slate-500">{L('None', 'Aucune')}</span>}</td>
                        <td>{pat.chronicConditions?.length > 0 ? <Badge tone="warn">{pat.chronicConditions.join(', ')}</Badge> : <span className="text-slate-500">{L('None', 'Aucune')}</span>}</td>
                        <td className="text-right"><Button size="sm" tone="plain" onClick={() => setInspectingPatient(pat)}>{L('View', 'Voir')}</Button></td>
                      </tr>
                    ))}
                  </tbody>
                </>
              )}
              {observatorySection === 'prescriptions' && (
                <>
                  <thead>
                    <tr>
                      <th scope="col">{L('Hospital', 'Hôpital')}</th>
                      <th scope="col">{L('Medicine', 'Médicament')}</th>
                      <th scope="col">{L('Patient', 'Patient')}</th>
                      <th scope="col" className="text-right">{L('Quantity', 'Quantité')}</th>
                      <th scope="col">{L('Prescriber', 'Prescripteur')}</th>
                      <th scope="col">{L('Instructions', 'Instructions')}</th>
                      <th scope="col">{L('Date', 'Date')}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {pgObs.pageItems.map((rx) => (
                      <tr key={rx.id} className="h-11">
                        <td>{hospitalCell(rx)}</td>
                        <td><Two a={rx.medicationName} b={[rx.dosage, rx.frequency].filter(Boolean).join(' · ')} /></td>
                        <td className="text-slate-700">{rx.patientName}</td>
                        <td className="text-right tabular-nums">{rx.quantityDispensed}</td>
                        <td className="text-slate-700">{rx.clinicianName}</td>
                        <td className="max-w-xs"><div className="truncate text-slate-700">{rx.instructions}</div></td>
                        <td className="tabular-nums whitespace-nowrap text-slate-700">{rx.date}</td>
                      </tr>
                    ))}
                  </tbody>
                </>
              )}
              {observatorySection === 'triage' && (
                <>
                  <thead>
                    <tr>
                      <th scope="col">{L('Hospital', 'Hôpital')}</th>
                      <th scope="col">{L('Patient', 'Patient')}</th>
                      <th scope="col">{L('Urgency', 'Urgence')}</th>
                      <th scope="col" className="text-right">{L('Pain score', 'Douleur')}</th>
                      <th scope="col">{L('Blood pressure', 'Tension artérielle')}</th>
                      <th scope="col">{L('Date', 'Date')}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {pgObs.pageItems.map((pc) => (
                      <tr key={pc.id} className="h-11">
                        <td>{hospitalCell(pc)}</td>
                        <td><Two a={pc.patientName} b={pc.reasonForVisit} /></td>
                        <td><Badge tone={pc.triageAcuity === 'emergency' ? 'danger' : pc.triageAcuity === 'urgent' ? 'warn' : 'ok'}>{sentence(pc.triageAcuity)}</Badge></td>
                        <td className="text-right tabular-nums">{pc.painScore} / 10</td>
                        <td className="tabular-nums whitespace-nowrap text-slate-700">{pc.vitals?.systolicBp ? `${pc.vitals.systolicBp}/${pc.vitals.diastolicBp} mmHg` : '—'}</td>
                        <td className="tabular-nums whitespace-nowrap text-slate-700">{String(pc.createdAt ?? '').split('T')[0]}</td>
                      </tr>
                    ))}
                  </tbody>
                </>
              )}
              {observatorySection === 'lab' && (
                <>
                  <thead>
                    <tr>
                      <th scope="col">{L('Hospital', 'Hôpital')}</th>
                      <th scope="col">{L('Patient', 'Patient')}</th>
                      <th scope="col">{L('Test', 'Analyse')}</th>
                      <th scope="col">{L('Requested by', 'Demandé par')}</th>
                      <th scope="col">{L('Status', 'Statut')}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {pgObs.pageItems.map((lo) => (
                      <tr key={lo.id} className="h-11">
                        <td>{hospitalCell(lo)}</td>
                        <td className="font-medium text-slate-900">{lo.patientName}</td>
                        <td><Two a={lo.testName || '—'} b={lo.testCategory} /></td>
                        <td><Two a={lo.requestedBy || '—'} b={lo.urgency ? sentence(lo.urgency) : undefined} /></td>
                        <td><Badge tone={lo.status === 'completed' ? 'ok' : 'neutral'}>{sentence(lo.status)}</Badge></td>
                      </tr>
                    ))}
                  </tbody>
                </>
              )}
              {observatorySection === 'admissions' && (
                <>
                  <thead>
                    <tr>
                      <th scope="col">{L('Hospital', 'Hôpital')}</th>
                      <th scope="col">{L('Patient', 'Patient')}</th>
                      <th scope="col">{L('Bed', 'Lit')}</th>
                      <th scope="col">{L('Diagnosis', 'Diagnostic')}</th>
                      <th scope="col">{L('Admitted', 'Admission')}</th>
                      <th scope="col">{L('Status', 'Statut')}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {pgObs.pageItems.map((adm) => (
                      <tr key={adm.id} className="h-11">
                        <td>{hospitalCell(adm)}</td>
                        <td className="font-medium text-slate-900">{adm.patientName}</td>
                        <td className="text-slate-700">{adm.bedId}</td>
                        <td className="text-slate-700">{adm.provisionalDiagnosis}</td>
                        <td><Two a={String(adm.admittedAt ?? '').split('T')[0]} b={adm.admittedBy} /></td>
                        <td><Badge tone={adm.status === 'discharged' ? 'neutral' : 'info'}>{sentence(adm.status)}</Badge></td>
                      </tr>
                    ))}
                  </tbody>
                </>
              )}
            </Table>
          )}
          <Pagination {...pgObs.bar} language={barLang} />
        </Panel>
      )}

      {/* Audit log */}
      {view === 'audit' && (
        <Panel title={L('Audit log', 'Journal d’audit')}>
          <Toolbar>
            <SearchInput value={auditQuery} onChange={setAuditQuery} label={L('Search the audit log', 'Rechercher dans le journal')} />
            <select aria-label={L('Event', 'Évènement')} value={auditActionFilter} onChange={(e) => setAuditActionFilter(e.target.value)} className={selCls}>
              <option value="all">{L('All events', 'Tous les évènements')}</option>
              {['FACILITY_PROVISIONED', 'ADMIN_LOGIN', 'CONFIG_UPDATED', 'STATUS_TOGGLED', 'CLINICAL_ACCESS', 'SCHEMA_MIGRATION'].map((a) => <option key={a} value={a}>{eventLabel(a)}</option>)}
            </select>
            {scopeSelect}
          </Toolbar>
          {auditRows.length === 0 ? (
            <EmptyState
              title={L('No event matches these filters.', 'Aucun évènement ne correspond à ces filtres.')}
              action={<Button tone="plain" onClick={() => { setAuditQuery(''); setAuditActionFilter('all'); setSelectedFacilityScope('all'); }}>{L('Clear filters', 'Effacer les filtres')}</Button>}
            />
          ) : (
            <Table label={L('Audit log', 'Journal d’audit')}>
              <thead>
                <tr>
                  <th scope="col">{L('Time', 'Heure')}</th>
                  <th scope="col">{L('Event', 'Évènement')}</th>
                  <th scope="col">{L('User', 'Utilisateur')}</th>
                  <th scope="col">{L('Hospital', 'Hôpital')}</th>
                  <th scope="col">{L('Details', 'Détails')}</th>
                </tr>
              </thead>
              <tbody>
                {pgAudit.pageItems.map((log) => (
                  <tr key={log.id} className="h-11">
                    <td className="tabular-nums whitespace-nowrap text-slate-700">{log.timestamp.replace('T', ' ').slice(0, 19)}</td>
                    <td><Badge tone={log.actionType === 'STATUS_TOGGLED' ? 'warn' : log.actionType === 'FACILITY_PROVISIONED' ? 'ok' : 'neutral'}>{eventLabel(log.actionType)}</Badge></td>
                    <td><Two a={log.actorName} b={log.actorRole} /></td>
                    <td className="text-slate-700">{log.facilityName || L('Platform', 'Plateforme')}</td>
                    <td className="max-w-md text-slate-700">{log.details}</td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
          <Pagination {...pgAudit.bar} language={barLang} />
        </Panel>
      )}

      {/* Data licensing */}
      {view === 'licensing-hub' && (
        <>
          <Panel
            title={L('Data licensing', 'Licences de données')}
            actions={<Button tone={agreementSigned ? 'plain' : 'primary'} onClick={() => setIsSigningModalOpen(true)}>{agreementSigned ? L('Change signatory', 'Changer le signataire') : L('Sign agreement', 'Signer l’accord')}</Button>}
          >
            <div className="flex flex-wrap items-end gap-3 mb-4">
              <div className="flex-1 min-w-56 max-w-md">
                <FormField label={L('Hospital', 'Hôpital')}>
                  {(p) => (
                    <select {...p} value={selectedLicensingFacilityId} onChange={(e) => setSelectedLicensingFacilityId(e.target.value)} className={inputCls}>
                      {tenants.map((t) => <option key={t.id} value={t.id}>{t.name} ({t.code})</option>)}
                    </select>
                  )}
                </FormField>
              </div>
              <Badge tone={currentAgreement.status === 'active' ? 'ok' : agreementSigned ? 'danger' : 'warn'}>
                {currentAgreement.status === 'active' ? L('Agreement signed', 'Accord signé') : agreementSigned ? L('Agreement suspended', 'Accord suspendu') : L('Agreement not signed', 'Accord non signé')}
              </Badge>
            </div>
            <dl className="grid grid-cols-2 lg:grid-cols-4 gap-x-6 gap-y-4 pt-4 border-t border-slate-200/70">
              <Fact label={L('Balance', 'Solde')} value={xaf(currentAgreement.accruedCompensationBalanceXaf)} hint={`${currentAgreement.totalRecordsContributed.toLocaleString()} ${L('records shared', 'dossiers partagés')}`} />
              <Fact label={L('Licence', 'Licence')} value={licenceName} />
              <Fact label={L('Compensation', 'Compensation')} value={compensationName} hint={currentAgreement.preferredPartnerName || undefined} />
              <Fact label={L('Paid out', 'Déjà versé')} value={xaf(currentAgreement.totalCashDisbursedXaf + currentAgreement.totalInKindClaimedValueXaf)} hint={`${xaf(currentAgreement.totalCashDisbursedXaf)} ${L('in cash', 'en espèces')}`} />
            </dl>
            {agreementSigned && (
              <p className="text-xs text-slate-500 mt-4">
                {L('Signed by', 'Signé par')} {currentAgreement.signatoryDirectorName || '—'} ({currentAgreement.signatoryTitle}) · {new Date(currentAgreement.signedDate).toLocaleDateString()} · {L('Reference', 'Référence')} <span className="break-all">{currentAgreement.legalContractHash}</span>
              </p>
            )}
          </Panel>

          <Panel title={L('Licence type', 'Type de licence')}>
            <ul className="divide-y divide-slate-200/70">
              {licenceOptions.map((o) => (
                <li key={o.key} className="py-3 first:pt-0 last:pb-0 flex flex-wrap items-center justify-between gap-3">
                  <div className="min-w-0">
                    <div className="text-sm font-medium text-slate-900">{o.name}</div>
                    <div className="text-xs text-slate-500">{o.about} {o.rate}.</div>
                  </div>
                  {o.on ? <Badge tone="ok">{L('Current', 'Actuelle')}</Badge> : <Button tone="plain" onClick={o.pick}>{o.action}</Button>}
                </li>
              ))}
            </ul>
          </Panel>

          <Panel title={L('Compensation method', 'Mode de compensation')}>
            <ul className="divide-y divide-slate-200/70">
              {compensationOptions.map((o) => (
                <li key={o.key} className="py-3 first:pt-0 last:pb-0 flex flex-wrap items-center justify-between gap-3">
                  <div className="min-w-0">
                    <div className="text-sm font-medium text-slate-900">{o.name}</div>
                    <div className="text-xs text-slate-500">{o.about}</div>
                  </div>
                  {o.on ? <Badge tone="ok">{L('Current', 'Actuel')}</Badge> : <Button tone="plain" onClick={o.pick}>{o.action}</Button>}
                </li>
              ))}
            </ul>
          </Panel>

          <Panel title={L('Agreement', 'Accord')}>
            <div className="space-y-3 text-sm text-slate-700 max-w-prose">
              <p className="font-medium text-slate-900">
                {L('Data use agreement between Medicabria (Opes Health Systems) and', 'Accord d’utilisation des données entre Medicabria (Opes Health Systems) et')} {currentAgreement.facilityName} ({currentAgreement.facilityCode})
              </p>
              <p>
                <strong className="text-slate-900">1. {L('De-identification.', 'Dé-identification.')}</strong>{' '}
                All clinical records, encounters and dispensations contributed by {currentAgreement.facilityName} are de-identified before any use. All eighteen (18) personal identifiers specified under Title 45 CFR §164.514(b)(2) are irreversibly removed. Ages over 89 years are grouped as &apos;90+&apos;, and free-text clinical notes are scrubbed before research use.
              </p>
              <p>
                <strong className="text-slate-900">2. {L('No re-identification.', 'Interdiction de ré-identification.')}</strong>{' '}
                Any licensed recipient of data under this agreement is strictly prohibited from re-identifying, reverse engineering, or linking research subject tokens to any living individual. Attempted re-identification constitutes a material contractual breach incurring automatic liquidated damages of $500,000 USD per violation and immediate revocation of access.
              </p>
              <p>
                <strong className="text-slate-900">3. {L('Compensation.', 'Compensation.')}</strong>{' '}
                {currentAgreement.facilityName} elects to receive compensation as <strong className="text-slate-900">{compensationName}</strong>. Deliveries of medicines and hospital equipment are fulfilled by certified distribution partners (Laborex Cameroun, CENAME, Biomed Africa) within 5-10 business days of requisition. Cash is paid on a net-30 schedule.
              </p>
              <p>
                <strong className="text-slate-900">4. {L('Regulation.', 'Réglementation.')}</strong>{' '}
                This agreement operates under the supervision of the Cameroon Ministry of Public Health (MINSANTE) and the African Union Data Protection Convention. Clinical data stays encrypted within the hospital&apos;s own jurisdiction.
              </p>
            </div>
            <form onSubmit={handleSignAgreement} className="grid gap-4 mt-4 pt-4 border-t border-slate-200/70">
              <div className="grid gap-4 sm:grid-cols-2">
                <FormField label={L('Signatory name', 'Nom du signataire')} required>
                  {(p) => <input {...p} type="text" value={signatoryNameInput} onChange={(e) => setSignatoryNameInput(e.target.value)} required className={inputCls} />}
                </FormField>
                <FormField label={L('Signatory title', 'Fonction du signataire')} required>
                  {(p) => <input {...p} type="text" value={signatoryTitleInput} onChange={(e) => setSignatoryTitleInput(e.target.value)} required className={inputCls} />}
                </FormField>
              </div>
              <div className="flex items-start gap-2.5">
                <input type="checkbox" id="duaComplianceCheckbox" checked={hasAgreedToDuaTerms} onChange={(e) => setHasAgreedToDuaTerms(e.target.checked)} className="mt-0.5 h-4 w-4 rounded border-slate-300 accent-teal-700 cursor-pointer" />
                <label htmlFor="duaComplianceCheckbox" className="text-sm text-slate-700 cursor-pointer">
                  I, as the authorized representative of <strong>{currentAgreement.facilityName}</strong>, sign this data use agreement with the licence type <strong>{licenceName}</strong> and the compensation method <strong>{compensationName}</strong>.
                </label>
              </div>
              <div className="flex justify-end">
                <Button type="submit" disabled={!hasAgreedToDuaTerms || !signatoryNameInput.trim()}>
                  {currentAgreement.status === 'active' ? L('Update signature', 'Mettre à jour la signature') : L('Sign agreement', 'Signer l’accord')}
                </Button>
              </div>
            </form>
          </Panel>

          <Panel
            title={L('Deliveries', 'Livraisons')}
            actions={
              <>
                <Button tone="plain" disabled={currentAgreement.accruedCompensationBalanceXaf <= 0} onClick={() => setIsCashPayoutModalOpen(true)}>{L('Request payout', 'Demander un versement')}</Button>
                <Button onClick={() => setIsClaimProductModalOpen(true)}>{L('Order supplies', 'Commander des fournitures')}</Button>
              </>
            }
          >
            {deliveries.length === 0 ? (
              <EmptyState title={L('No deliveries for this hospital yet.', 'Aucune livraison pour cet hôpital.')} />
            ) : (
              <Table label={L('Deliveries', 'Livraisons')}>
                <thead>
                  <tr>
                    <th scope="col">{L('Product', 'Produit')}</th>
                    <th scope="col">{L('Partner', 'Partenaire')}</th>
                    <th scope="col" className="text-right">{L('Quantity', 'Quantité')}</th>
                    <th scope="col" className="text-right">{L('Value', 'Valeur')}</th>
                    <th scope="col">{L('Status', 'Statut')}</th>
                    <th scope="col">{L('Expected', 'Prévue le')}</th>
                  </tr>
                </thead>
                <tbody>
                  {pgDeliveries.pageItems.map((del) => (
                    <tr key={del.id} className="h-11">
                      <td><Two a={del.productName} b={del.trackingNumber} /></td>
                      <td className="text-slate-700">{del.partnerName}</td>
                      <td className="text-right tabular-nums">{del.quantity}</td>
                      <td className="text-right tabular-nums whitespace-nowrap">{xaf(del.totalEquivalentValueXaf)}</td>
                      <td><Badge tone={del.status === 'delivered' ? 'ok' : del.status === 'in_transit' ? 'warn' : 'neutral'}>{sentence(del.status)}</Badge></td>
                      <td className="tabular-nums whitespace-nowrap text-slate-700">{new Date(del.estimatedArrival).toLocaleDateString()}</td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            )}
            <Pagination {...pgDeliveries.bar} language={barLang} />
          </Panel>
        </>
      )}

      {/* Features (server mode only) */}
      {view === 'flags' && cp && cpTenants.items && (
        <TenantFlagsPanel cp={cp} tenants={cpTenants.items.map((t) => ({ id: t.id, name: t.name }))} />
      )}

      {/* ---- Dialogs ---- */}
      {impersonating && (
        <Modal
          title={`${L('Open', 'Ouvrir')} ${impersonating.name}`}
          footer={
            <>
              <Button tone="plain" onClick={() => setImpersonating(null)}>{L('Cancel', 'Annuler')}</Button>
              <Button disabled={impersonationReason.trim().length < 10} onClick={handleStartImpersonation}>{L('Start session', 'Démarrer la session')}</Button>
            </>
          }
        >
          {cpAlert}
          <FormField label={L('Reason', 'Motif')} hint={L('10 to 300 characters. The reason is recorded and the session ends by itself.', '10 à 300 caractères. Le motif est enregistré et la session se termine d’elle-même.')} required>
            {(p) => <textarea {...p} aria-label="Impersonation reason" value={impersonationReason} onChange={(e) => setImpersonationReason(e.target.value)} className={`${controlCls} min-h-24`} maxLength={300} />}
          </FormField>
        </Modal>
      )}

      {editingTenant && (
        <Modal
          title={editingTenant.name}
          footer={
            <>
              <Button tone="danger" onClick={() => { setDeletingTenant(editingTenant); setEditingTenant(null); }}>{L('Remove hospital', 'Retirer l’hôpital')}</Button>
              <Button tone="plain" onClick={() => setEditingTenant(null)}>{L('Close', 'Fermer')}</Button>
            </>
          }
        >
          <dl className="grid grid-cols-1 sm:grid-cols-2 gap-x-6 gap-y-4">
            <Fact label={L('Code', 'Code')} value={editingTenant.code || '—'} />
            <Fact label={L('Status', 'Statut')} value={statusLabel(editingTenant.subscriptionStatus)} />
            <Fact label={L('Category', 'Catégorie')} value={editingTenant.category || '—'} />
            <Fact label={L('Location', 'Lieu')} value={[editingTenant.district, editingTenant.region].filter(Boolean).join(', ') || '—'} hint={editingTenant.address || undefined} />
            <Fact label={L('Director', 'Directeur')} value={editingTenant.directorName || '—'} hint={[editingTenant.directorPhone, editingTenant.directorEmail].filter(Boolean).join(' · ') || undefined} />
            <Fact label={L('Plan', 'Formule')} value={editingTenant.subscriptionPlan || '—'} hint={`${xaf(editingTenant.monthlyFeeXaf)} · ${sentence(editingTenant.billingCycle)}`} />
            <Fact label={L('Beds', 'Lits')} value={editingTenant.bedCapacity} />
            <Fact label={L('Staff', 'Personnel')} value={editingTenant.activeStaff} />
          </dl>
          {editingTenant.activeModules?.length > 0 && (
            <p className="text-sm text-slate-700"><span className="text-slate-500">{L('Services', 'Services')}:</span> {editingTenant.activeModules.join(', ')}</p>
          )}
        </Modal>
      )}

      {deletingTenant && (
        <Modal
          title={L('Remove this hospital?', 'Retirer cet hôpital ?')}
          footer={
            <>
              <Button tone="plain" onClick={() => setDeletingTenant(null)}>{L('Cancel', 'Annuler')}</Button>
              <Button tone="danger" onClick={handleDeleteTenant}>{L('Remove hospital', 'Retirer l’hôpital')}</Button>
            </>
          }
        >
          {cpAlert}
          <p className="text-sm text-slate-700">
            <strong>{deletingTenant.name}</strong> ({deletingTenant.code}) {cp
              ? L('will be closed. Its record is kept.', 'sera fermé. Sa fiche est conservée.')
              : L('and its data will be removed from the platform. This cannot be undone.', 'et ses données seront retirés de la plateforme. Cette action est définitive.')}
          </p>
          {cp && (
            <FormField label={L('Reason', 'Motif')} hint={L('At least 10 characters. Kept in the audit log.', 'Au moins 10 caractères. Conservé dans le journal d’audit.')} required>
              {(p) => <textarea {...p} aria-label="De-provisioning reason" value={deprovisionReason} onChange={(e) => setDeprovisionReason(e.target.value)} className={`${controlCls} min-h-24`} maxLength={500} />}
            </FormField>
          )}
        </Modal>
      )}

      {isOnboardingWizardOpen && (
        <Modal
          wide
          title={L('Add hospital', 'Ajouter un hôpital')}
          onSubmit={handleCompleteOnboardingWizard}
          footer={
            <>
              <Button tone="plain" onClick={() => setIsOnboardingWizardOpen(false)}>{L('Cancel', 'Annuler')}</Button>
              {onboardingStep > 1 && <Button tone="plain" onClick={() => setOnboardingStep((s) => s - 1)}>{L('Back', 'Retour')}</Button>}
              {onboardingStep < 3
                ? <Button onClick={() => setOnboardingStep((s) => s + 1)}>{L('Continue', 'Continuer')}</Button>
                : <Button type="submit">{L('Create hospital', 'Créer l’hôpital')}</Button>}
            </>
          }
        >
          <p className="text-sm text-slate-600">
            {L('Step', 'Étape')} {onboardingStep} {L('of', 'sur')} 3 · {[L('Hospital', 'Hôpital'), L('Size and plan', 'Taille et formule'), L('Administrator', 'Administrateur')][onboardingStep - 1]}
          </p>
          {cpAlert}
          {onboardingStep === 1 && (
            <div className="grid gap-4 sm:grid-cols-2">
              <div className="sm:col-span-2">
                <FormField label={L('Hospital name', 'Nom de l’hôpital')} required>
                  {(p) => <input {...p} type="text" required value={wizardForm.name} onChange={(e) => setWizardForm({ ...wizardForm, name: e.target.value })} className={inputCls} />}
                </FormField>
              </div>
              <FormField label={L('Legal entity', 'Entité juridique')}>
                {(p) => <input {...p} type="text" value={wizardForm.legalEntity} onChange={(e) => setWizardForm({ ...wizardForm, legalEntity: e.target.value })} className={inputCls} />}
              </FormField>
              <FormField label={L('Ministry code', 'Code du ministère')} required>
                {(p) => <input {...p} type="text" required placeholder="MIN-SGM-012" value={wizardForm.code} onChange={(e) => setWizardForm({ ...wizardForm, code: e.target.value })} className={inputCls} />}
              </FormField>
              <FormField label={L('Category', 'Catégorie')}>
                {(p) => (
                  <select {...p} value={wizardForm.category} onChange={(e) => setWizardForm({ ...wizardForm, category: e.target.value as TenantHospital['category'] })} className={inputCls}>
                    {['District Hospital', 'Regional Hospital', 'National Referral', 'Sub-Divisional (CMA)', 'Integrated Health Centre (CSI)', 'Mobile Outreach Fleet', 'Faith-Based Mission'].map((c) => <option key={c} value={c}>{c}</option>)}
                  </select>
                )}
              </FormField>
              <FormField label={L('Region', 'Région')}>
                {(p) => (
                  <select {...p} value={wizardForm.region} onChange={(e) => setWizardForm({ ...wizardForm, region: e.target.value })} className={inputCls}>
                    {['Centre', 'Littoral', 'West', 'North', 'Far North', 'Adamawa', 'East', 'South', 'North West', 'South West'].map((r) => <option key={r} value={r}>{r}</option>)}
                  </select>
                )}
              </FormField>
            </div>
          )}
          {onboardingStep === 2 && (
            <div className="grid gap-4 sm:grid-cols-2">
              <FormField label={L('Health district', 'District de santé')}>
                {(p) => <input {...p} type="text" value={wizardForm.district} onChange={(e) => setWizardForm({ ...wizardForm, district: e.target.value })} className={inputCls} />}
              </FormField>
              <FormField label={L('Beds', 'Lits')}>
                {(p) => <input {...p} type="number" value={wizardForm.bedCapacity} onChange={(e) => setWizardForm({ ...wizardForm, bedCapacity: parseInt(e.target.value, 10) || 0 })} className={`${inputCls} tabular-nums`} />}
              </FormField>
              <FormField label={L('Plan', 'Formule')}>
                {(p) => (
                  <select
                    {...p}
                    value={wizardForm.subscriptionPlan}
                    onChange={(e) => {
                      const plan = e.target.value as TenantSubscriptionPlan;
                      const configured = planPrices.priceFor(plan); // set by the platform administrator; null = not configured
                      setWizardForm({ ...wizardForm, subscriptionPlan: plan, monthlyFeeXaf: configured ?? 0 });
                    }}
                    className={inputCls}
                  >
                    <option value="Enterprise Health System">Enterprise Health System</option>
                    <option value="Regional Network Tier">Regional Network Tier</option>
                    <option value="District Hospital Tier">District Hospital Tier</option>
                    <option value="Standard Clinic Tier">Standard Clinic Tier</option>
                    <option value="Mobile Outreach Free">Mobile Outreach Free</option>
                  </select>
                )}
              </FormField>
              <FormField label={L('Monthly fee (XAF)', 'Tarif mensuel (XAF)')}>
                {(p) => <input {...p} type="number" value={wizardForm.monthlyFeeXaf} onChange={(e) => setWizardForm({ ...wizardForm, monthlyFeeXaf: parseInt(e.target.value, 10) || 0 })} className={`${inputCls} tabular-nums`} />}
              </FormField>
            </div>
          )}
          {onboardingStep === 3 && (
            <div className="grid gap-4 sm:grid-cols-2">
              <FormField label={L('Administrator name', 'Nom de l’administrateur')} required>
                {(p) => <input {...p} type="text" required value={wizardForm.adminName} onChange={(e) => setWizardForm({ ...wizardForm, adminName: e.target.value })} className={inputCls} />}
              </FormField>
              <FormField label={L('Administrator email', 'E-mail de l’administrateur')} required>
                {(p) => <input {...p} type="email" required value={wizardForm.adminEmail} onChange={(e) => setWizardForm({ ...wizardForm, adminEmail: e.target.value })} className={inputCls} />}
              </FormField>
              {!cp && (
                <div className="sm:col-span-2">
                  <FormField label={L('Temporary password', 'Mot de passe temporaire')} hint={L('Leave empty to use the default temporary password.', 'Laisser vide pour utiliser le mot de passe temporaire par défaut.')}>
                    {(p) => <input {...p} type="text" autoComplete="off" value={wizardForm.adminPassword} onChange={(e) => setWizardForm({ ...wizardForm, adminPassword: e.target.value })} className={inputCls} />}
                  </FormField>
                </div>
              )}
            </div>
          )}
        </Modal>
      )}

      {inspectingEncounter && (
        <Modal
          title={L('Consultation', 'Consultation')}
          footer={<Button tone="plain" onClick={() => setInspectingEncounter(null)}>{L('Close', 'Fermer')}</Button>}
        >
          <dl className="grid grid-cols-1 sm:grid-cols-2 gap-x-6 gap-y-4">
            <Fact label={L('Patient', 'Patient')} value={inspectingEncounter.patientName} hint={inspectingEncounter.clinicNumber} />
            <Fact label={L('Hospital', 'Hôpital')} value={inspectingEncounter.facilityName} hint={inspectingEncounter.facilityCode} />
            <Fact label={L('Clinician', 'Clinicien')} value={inspectingEncounter.clinicianName} hint={sentence(inspectingEncounter.clinicianRole)} />
            <Fact label={L('Date', 'Date')} value={inspectingEncounter.date} />
            <Fact label={L('Diagnosis', 'Diagnostic')} value={inspectingEncounter.primaryDiagnosis} hint={inspectingEncounter.secondaryDiagnosis || undefined} />
            {inspectingEncounter.vitals?.systolicBp ? (
              <Fact label={L('Blood pressure', 'Tension artérielle')} value={`${inspectingEncounter.vitals.systolicBp}/${inspectingEncounter.vitals.diastolicBp} mmHg`} hint={inspectingEncounter.vitals.temperatureC ? `${inspectingEncounter.vitals.temperatureC} °C` : undefined} />
            ) : null}
          </dl>
          <div>
            <div className="text-xs text-slate-500">{L('Complaint and notes', 'Motif et notes')}</div>
            <p className="text-sm text-slate-800 mt-1">{inspectingEncounter.chiefComplaint}</p>
            <p className="text-sm text-slate-700 mt-1">{inspectingEncounter.examinationNotes}</p>
          </div>
          {inspectingEncounter.prescriptions?.length > 0 && (
            <div>
              <div className="text-xs text-slate-500">{L('Prescriptions', 'Ordonnances')} ({inspectingEncounter.prescriptions.length})</div>
              <ul className="mt-1 divide-y divide-slate-200/70 text-sm">
                {inspectingEncounter.prescriptions.map((rx: any, idx: number) => (
                  <li key={idx} className="py-2 flex items-center justify-between gap-3">
                    <span className="text-slate-900">{rx.medicationName} ({rx.dosage})</span>
                    <span className="tabular-nums text-slate-600">{rx.quantityDispensed}</span>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </Modal>
      )}

      {inspectingPatient && (
        <Modal
          title={inspectingPatient.fullName}
          footer={<Button tone="plain" onClick={() => setInspectingPatient(null)}>{L('Close', 'Fermer')}</Button>}
        >
          <dl className="grid grid-cols-1 sm:grid-cols-2 gap-x-6 gap-y-4">
            <Fact label={L('Hospital', 'Hôpital')} value={inspectingPatient.facilityName} hint={inspectingPatient.facilityCode} />
            <Fact label={L('National health ID', 'Identifiant national de santé')} value={inspectingPatient.nationalHealthId || L('Not assigned', 'Non attribué')} />
            <Fact label={L('Age and sex', 'Âge et sexe')} value={`${inspectingPatient.age} ${L('years', 'ans')} · ${inspectingPatient.gender}`} />
            <Fact label={L('Village', 'Village')} value={inspectingPatient.village} hint={inspectingPatient.healthDistrict} />
            <Fact label={L('Allergies', 'Allergies')} value={inspectingPatient.knownAllergies?.join(', ') || L('None known', 'Aucune connue')} />
            <Fact label={L('Long-term conditions', 'Maladies chroniques')} value={inspectingPatient.chronicConditions?.join(', ') || L('None recorded', 'Aucune enregistrée')} />
          </dl>
        </Modal>
      )}

      {isSigningModalOpen && (
        <Modal
          title={L('Sign the data use agreement', 'Signer l’accord d’utilisation des données')}
          onSubmit={handleSignAgreement}
          footer={
            <>
              <Button tone="plain" onClick={() => setIsSigningModalOpen(false)}>{L('Cancel', 'Annuler')}</Button>
              <Button type="submit" disabled={!hasAgreedToDuaTerms || !signatoryNameInput.trim()}>{L('Sign', 'Signer')}</Button>
            </>
          }
        >
          <p className="text-sm text-slate-700">
            {currentAgreement.facilityName} ({currentAgreement.facilityCode}) · {licenceName} · {compensationName}
          </p>
          <FormField label={L('Signatory name', 'Nom du signataire')} required>
            {(p) => <input {...p} type="text" required value={signatoryNameInput} onChange={(e) => setSignatoryNameInput(e.target.value)} className={inputCls} />}
          </FormField>
          <FormField label={L('Signatory title', 'Fonction du signataire')} required>
            {(p) => <input {...p} type="text" required value={signatoryTitleInput} onChange={(e) => setSignatoryTitleInput(e.target.value)} className={inputCls} />}
          </FormField>
          <div className="flex items-start gap-2.5">
            <input type="checkbox" id="modalSignCheck" checked={hasAgreedToDuaTerms} onChange={(e) => setHasAgreedToDuaTerms(e.target.checked)} className="mt-0.5 h-4 w-4 rounded border-slate-300 accent-teal-700" />
            <label htmlFor="modalSignCheck" className="text-sm text-slate-700">
              {L('I certify that I am authorised to sign this agreement for the hospital.', 'Je certifie être habilité à signer cet accord pour l’hôpital.')}
            </label>
          </div>
        </Modal>
      )}

      {isClaimProductModalOpen && (
        <Modal
          title={L('Order supplies', 'Commander des fournitures')}
          onSubmit={handleClaimProduct}
          footer={
            <>
              <Button tone="plain" onClick={() => setIsClaimProductModalOpen(false)}>{L('Cancel', 'Annuler')}</Button>
              <Button type="submit" disabled={!selectedCatalogProduct || selectedCatalogProduct.unitValueXaf * claimQuantity > currentAgreement.accruedCompensationBalanceXaf}>{L('Place order', 'Passer la commande')}</Button>
            </>
          }
        >
          <dl className="grid grid-cols-2 gap-x-6 gap-y-4">
            <Fact label={L('Balance', 'Solde')} value={xaf(currentAgreement.accruedCompensationBalanceXaf)} />
            <Fact label={L('Deliver to', 'Livrer à')} value={currentAgreement.facilityName} />
          </dl>
          <FormField label={L('Product', 'Produit')} required>
            {(p) => (
              <select {...p} required value={selectedCatalogProduct?.id || ''} onChange={(e) => setSelectedCatalogProduct(inKindCatalog.find((x) => x.id === e.target.value) || null)} className={inputCls}>
                <option value="">{L('Choose a product', 'Choisir un produit')}</option>
                {inKindCatalog.map((prod) => (
                  <option key={prod.id} value={prod.id}>{prod.name} · {prod.partnerName} · {xaf(prod.unitValueXaf)}</option>
                ))}
              </select>
            )}
          </FormField>
          {selectedCatalogProduct && (
            <p className="text-xs text-slate-500">{selectedCatalogProduct.specifications} {L('Supplied by', 'Fourni par')} {selectedCatalogProduct.partnerName}.</p>
          )}
          <FormField label={L('Quantity', 'Quantité')}>
            {(p) => <input {...p} type="number" min="1" max="50" value={claimQuantity} onChange={(e) => setClaimQuantity(Math.max(1, parseInt(e.target.value, 10) || 1))} className={`${inputCls} tabular-nums`} />}
          </FormField>
          {selectedCatalogProduct && (
            <p className="flex items-center justify-between text-sm pt-3 border-t border-slate-200/70">
              <span className="text-slate-600">{L('Total', 'Total')}</span>
              <span className={`font-semibold tabular-nums ${selectedCatalogProduct.unitValueXaf * claimQuantity > currentAgreement.accruedCompensationBalanceXaf ? 'text-red-700' : 'text-slate-900'}`}>
                {xaf(selectedCatalogProduct.unitValueXaf * claimQuantity)}
              </span>
            </p>
          )}
        </Modal>
      )}

      {isCashPayoutModalOpen && (
        <Modal
          title={L('Request payout', 'Demander un versement')}
          onSubmit={handleCashPayout}
          footer={
            <>
              <Button tone="plain" onClick={() => setIsCashPayoutModalOpen(false)}>{L('Cancel', 'Annuler')}</Button>
              <Button type="submit" disabled={payoutAmountXaf <= 0 || payoutAmountXaf > currentAgreement.accruedCompensationBalanceXaf || !payoutRecipient.trim()}>{L('Request payout', 'Demander le versement')}</Button>
            </>
          }
        >
          <dl className="grid grid-cols-2 gap-x-6 gap-y-4">
            <Fact label={L('Balance', 'Solde')} value={xaf(currentAgreement.accruedCompensationBalanceXaf)} />
            <Fact label={L('Pay to', 'Bénéficiaire')} value={currentAgreement.facilityName} />
          </dl>
          <FormField label={L('Amount (XAF)', 'Montant (XAF)')} required>
            {(p) => <input {...p} type="number" required min="500" max={currentAgreement.accruedCompensationBalanceXaf} value={payoutAmountXaf} onChange={(e) => setPayoutAmountXaf(parseInt(e.target.value, 10) || 0)} className={`${inputCls} tabular-nums`} />}
          </FormField>
          <FormField label={L('Paid by', 'Moyen de paiement')} required>
            {(p) => (
              <select {...p} value={payoutChannel} onChange={(e) => setPayoutChannel(e.target.value as any)} className={inputCls}>
                <option value="mtn_momo">MTN Mobile Money</option>
                <option value="orange_money">Orange Money</option>
                <option value="bank_transfer">{L('Bank transfer', 'Virement bancaire')}</option>
              </select>
            )}
          </FormField>
          <FormField label={L('Account or phone number', 'Compte ou numéro de téléphone')} required>
            {(p) => <input {...p} type="text" required value={payoutRecipient} onChange={(e) => setPayoutRecipient(e.target.value)} className={inputCls} />}
          </FormField>
        </Modal>
      )}

      {toastMessage && (
        <div role="status" className="fixed bottom-6 right-4 left-4 sm:left-auto sm:right-6 z-50 sm:max-w-md px-4 py-3 rounded-xl bg-slate-900 text-white text-sm flex items-start gap-2.5">
          <CheckCircle2 className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
          <span>{toastMessage}</span>
        </div>
      )}
    </Page>
  );
};
