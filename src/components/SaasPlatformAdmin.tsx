/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Platform overview: the platform administrator's home screen.
 * One page per `view` (the app sidebar is the navigation): overview dashboard, hospitals (status, plan, open, suspend,
 * remove), subscriptions, activity, audit log and features. Built on the UI kit (docs/UI_STYLE_GUIDE.md).
 */

import React, { useState, useMemo, useId, useEffect, useCallback } from 'react';
import { Building2, CreditCard, Plus, CheckCircle2, AlertTriangle, RefreshCw, Calendar, TrendingUp } from 'lucide-react';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls, type BadgeTone } from './ui';
import { Page, Panel, StatGrid, StatTile, Toolbar } from './ui/page';
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list';
import { Dialog, Modal } from './ui/dialog';
import {
  Language,
  TenantHospital,
  TenantSubscriptionPlan,
  TenantSubscriptionStatus,
  PlatformGlobalAuditEntry,
} from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { usePlanPrices } from '../pricing/usePlanPrices.ts';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { TenantFlagsPanel } from './TenantFlagsPanel.tsx';
import { BillingTermsPanel, SubscriptionPaymentsPanel } from './BillingAdminPanel.tsx';
import { facilityTypeLabel, facilityTypeOfTenant } from '../platform/facilityTypes';
import { trialLabel, fcfa, planForFacilityType } from '../platform/pricing';
import { listSignupRequests, removeSignupRequest, stageOnboardingPrefill, type SignupRequest } from '../platform/signup';
import { createControlPlaneApi, type CpTenant, type CpImpersonationGrant, type CpProvisionRequest } from '../api/controlPlaneApi';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from '../api/apiRuntime';
import { createWebsiteInquiriesApi, type WebsiteInquiry, type WebsiteInquiryKind } from '../api/websiteInquiriesApi';

/** Server-side sign-up request row (a signup_request of /api/v1/platform/website-inquiries). */
type CpSignupRequestRow = {
  id: string; referenceCode?: string; facilityType: string; facilityName: string; licenceNumber: string; region: string; town: string;
  adminName: string; adminEmail: string; adminPhone: string; planId: string; planName: string; monthlyFeeXaf: number; createdAt: string;
};
import { useAuth } from '../context/AuthContext';
import { PlatformExecutiveAnalytics } from './dashboards/specialized';

const KIND_LABEL: Record<WebsiteInquiryKind, [string, string]> = {
  general_contact: ['Contact', 'Contact'],
  cloud_saas: ['Cloud SaaS', 'SaaS cloud'],
  on_premise_perpetual: ['On-premise proposal', 'Proposition sur site'],
  custom_enterprise: ['Custom build scoping', 'Cadrage sur mesure'],
  signup_request: ['Facility sign-up', 'Inscription'],
};

/** A signup_request website submission -> the sign-up panel row (plan price from the public price list for that facility type). */
function toSignupRow(i: WebsiteInquiry): CpSignupRequestRow {
  const d = i.details ?? {};
  const str = (k: string) => (d[k] === undefined || d[k] === null ? '' : String(d[k]));
  const facilityType = (i.facilityType ?? 'health_centre') as SignupRequest['form']['facilityType'];
  const plan = planForFacilityType(facilityType);
  return {
    id: i.id, referenceCode: i.referenceCode, facilityType, facilityName: i.organization, licenceNumber: str('licenceNumber'), region: str('region'),
    town: str('town'), adminName: i.fullName, adminEmail: i.email, adminPhone: str('adminPhone'), planId: str('planId') || plan.id, planName: plan.name,
    monthlyFeeXaf: plan.monthlyFeeXaf, createdAt: i.createdAt,
  };
}

/** Server tenant -> registry row. Fields the control plane does not report stay empty/zero and are listed in D191 (never estimated). */
function fromCpTenant(t: CpTenant): TenantHospital {
  return {
    id: t.tenantId, name: t.displayName, legalEntity: t.legalEntity ?? '', code: t.minsanteCode ?? '', publicId: t.publicCode ?? undefined,
    category: (t.category ?? 'District Hospital') as TenantHospital['category'], region: t.region ?? '', district: t.district ?? '',
    address: t.address ?? '', directorName: '', directorEmail: '', directorPhone: '', bedCapacity: t.bedCapacity ?? 0,
    activeStaff: 0, monthlyPatients: 0, subscriptionPlan: (t.planId ?? '') as TenantHospital['subscriptionPlan'],
    subscriptionStatus: (t.status ?? 'pending') as TenantHospital['subscriptionStatus'], monthlyFeeXaf: t.monthlyFeeXaf ?? 0,
    currency: 'XAF', billingCycle: t.billingCycle ?? 'monthly', lastSyncTimestamp: '', syncHealth: 'offline', edgeStorageMb: 0,
    activeModules: t.activeModules ?? [], createdAt: t.createdAt ?? '',
  } as TenantHospital;
}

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

/** One page of the platform console; the app sidebar chooses which. */
export type PlatformView = 'overview' | 'registry' | 'subscriptions' | 'analytics' | 'audit' | 'flags';

interface SaasPlatformAdminProps {
  language: Language;
  onSelectTab: (tab: string) => void;
  onDataMutated?: () => void;
  view?: PlatformView;
}

export const SaasPlatformAdmin: React.FC<SaasPlatformAdminProps> = ({
  language,
  onSelectTab,
  onDataMutated,
  view = 'overview',
}) => {
  const planPrices = usePlanPrices();
  // Multi-tenant state
  const [offlineTenants, setTenants] = useState<TenantHospital[]>(() => offlineDb.getTenantHospitals());
  // D191: api.platform_admin ON => control plane (tenants, metrics, plans, subscription, provision, impersonation). OFF => offline console.
  const cp = useModuleApi('platform_admin', createControlPlaneApi);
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
  const cpFail = (what: string) => (e: unknown) => setCpError(`${what}: ${problemMessage(e)}`);
  const [selectedFacilityScope, setSelectedFacilityScope] = useState<string>('all');
  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState('all');
  const [regionFilter, setRegionFilter] = useState('all');

  // Modals
  const [isOnboardingWizardOpen, setIsOnboardingWizardOpen] = useState(false);
  const [onboardingStep, setOnboardingStep] = useState(1);
  const [editingTenant, setEditingTenant] = useState<TenantHospital | null>(null);
  const [deletingTenant, setDeletingTenant] = useState<TenantHospital | null>(null);
  const [inspectingLog, setInspectingLog] = useState<PlatformGlobalAuditEntry | null>(null);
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
    setLastRefreshedAt(
      new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' })
    );
    triggerToast('Data refreshed');
    if (onDataMutated) onDataMutated();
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
        // The server category enum has no pharmacy / imaging / laboratory / clinic yet; this wizard only offers hospital categories.
        category: wizardForm.category as CpProvisionRequest['category'], region: wizardForm.region, district: wizardForm.district, address: wizardForm.address,
        directorName: wizardForm.directorName || null, directorEmail: wizardForm.directorEmail || null, directorPhone: wizardForm.directorPhone || null,
        adminEmail: wizardForm.adminEmail, adminName: wizardForm.adminName, bedCapacity: wizardForm.bedCapacity,
        activeModules: wizardForm.selectedModules, planId: plan.id, monthlyFeeXaf: wizardForm.monthlyFeeXaf,
      };
      setCpError(null);
      cpProvisionWrite(input, (key) => cp.provisionTenant(input, key)).then((t) => {
        cpTenants.reload(); cpMetrics.reload();
        setIsOnboardingWizardOpen(false); setOnboardingStep(1);
        triggerToast(`${t.displayName} added${t.publicCode ? ` (ID ${t.publicCode})` : ''}. Its features start switched off.`);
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
  const [auditQuery, setAuditQuery] = useState('');
  const subQ = useDebouncedValue(subQuery);
  const usageQ = useDebouncedValue(usageQuery);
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
  const auditRows = useMemo(
    () => filteredAuditLogs.filter((l) => has(auditQ, l.actorName, l.facilityName, l.details, l.actionType)),
    [filteredAuditLogs, auditQ],
  );

  const pgTenants = usePagination(filteredTenants, { pageSize: 20, resetKey: `${searchQuery}|${statusFilter}|${regionFilter}` });
  const pgSubs = usePagination(subRows, { pageSize: 20, resetKey: `${subQ}|${subStatus}` });
  const pgUsage = usePagination(usageRows, { pageSize: 20, resetKey: `${usageQ}|${selectedFacilityScope}` });
  const pgAudit = usePagination(auditRows, { pageSize: 20, resetKey: `${auditQ}|${auditActionFilter}|${selectedFacilityScope}` });

  const dialogOpen = !!impersonating || !!deletingTenant || isOnboardingWizardOpen;  const cpAlert = cpError ? <Notice tone="danger" role="alert">{cpError}</Notice> : null;
  const head = ({
    overview: { title: L('Overview', 'Vue d’ensemble'), subtitle: L('Revenue, hospitals and what needs attention across the platform.', 'Revenus, hôpitaux et points à traiter sur la plateforme.') },
    registry: { title: L('Hospitals', 'Hôpitaux'), subtitle: L('Every hospital on the platform, with its plan and status.', 'Tous les hôpitaux de la plateforme, avec leur formule et leur statut.') },
    subscriptions: { title: L('Subscriptions', 'Abonnements'), subtitle: L('Plans, fees and payment status by hospital.', 'Formules, tarifs et état des paiements par hôpital.') },
    analytics: { title: L('Activity', 'Activité'), subtitle: L('Patients per month and fees by hospital and by plan.', 'Patients par mois et tarifs par hôpital et par formule.') },
    audit: { title: L('Audit log', 'Journal d’audit'), subtitle: L('Who did what on the platform, and when.', 'Qui a fait quoi sur la plateforme, et quand.') },
    flags: { title: L('Features', 'Fonctionnalités'), subtitle: L('Switch features on or off for each hospital.', 'Activer ou désactiver les fonctionnalités de chaque hôpital.') },
  } as Record<PlatformView, { title: string; subtitle: string }>)[view];

  // Overview figures: all computed from the hospital list and the audit log already loaded above.
  const activeTenants = useMemo(() => tenants.filter((t) => t.subscriptionStatus === 'active'), [tenants]);
  const monthlyRevenue = useMemo(() => activeTenants.reduce((s, t) => s + (t.monthlyFeeXaf || 0), 0), [activeTenants]);
  const revenueByPlan = useMemo(() => {
    const m = new Map<string, { plan: string; count: number; fee: number }>();
    for (const t of activeTenants) {
      const key = t.subscriptionPlan || L('No plan', 'Sans formule');
      const r = m.get(key) ?? { plan: key, count: 0, fee: 0 };
      r.count += 1; r.fee += t.monthlyFeeXaf || 0; m.set(key, r);
    }
    return Array.from(m.values()).sort((a, b) => b.fee - a.fee);
  }, [activeTenants, language]);
  const suspendedCount = useMemo(() => tenants.filter((t) => t.subscriptionStatus === 'suspended').length, [tenants]);
  const attention = ([
    { key: 'past_due', label: L('Hospitals past due', 'Hôpitaux en retard de paiement'), count: metrics.pastDueHospitals, tone: 'danger', tab: 'platform-subscriptions' },
    { key: 'trial', label: L('Hospitals on trial', 'Hôpitaux en essai'), count: metrics.trialHospitals, tone: 'info', tab: 'platform-subscriptions' },
    { key: 'suspended', label: L('Suspended hospitals', 'Hôpitaux suspendus'), count: suspendedCount, tone: 'warn', tab: 'platform-hospitals' },
  ] as Array<{ key: string; label: string; count: number; tone: BadgeTone; tab: string }>).filter((a) => a.count > 0);
  const recentTenants = useMemo(
    () => [...tenants].sort((a, b) => String(b.createdAt ?? '').localeCompare(String(a.createdAt ?? ''))).slice(0, 5),
    [tenants],
  );
  const recentLogs = useMemo(
    () => [...auditLogs].sort((a, b) => String(b.timestamp).localeCompare(String(a.timestamp))).slice(0, 5),
    [auditLogs],
  );

  let operatorRole: string = 'platform_admin';
  try {
    operatorRole = useAuth().role;
  } catch {
    operatorRole = 'platform_admin';
  }

  return (
    <Page lang={barLang} data-testid={`platform-${view}`}>
      <PageHeader
        title={head.title}
        subtitle={head.subtitle}
        actions={
          <>
            <Badge tone={operatorRole === 'platform_admin' ? 'info' : 'ok'}>
              {operatorRole === 'platform_admin'
                ? L('Platform Operator Scope', 'Portée Opérateur Plateforme')
                : L('SaaS SuperAdmin Scope', 'Portée SuperAdmin SaaS')}
            </Badge>
            {view === 'overview' && (
              <Button tone="plain" onClick={handleRefresh} title={L(`Last refreshed at ${lastRefreshedAt}`, `Dernière actualisation à ${lastRefreshedAt}`)}>
                <RefreshCw className="w-4 h-4" aria-hidden="true" /> {L('Refresh', 'Actualiser')}
              </Button>
            )}
            {view === 'subscriptions' && <Button tone="plain" onClick={() => onSelectTab('platform-pricing')}>{L('Plan prices', 'Prix des formules')}</Button>}
            {(view === 'overview' || view === 'registry') && (
              <Button onClick={openWizard}><Plus className="w-4 h-4" aria-hidden="true" /> {L('Add hospital', 'Ajouter un hôpital')}</Button>
            )}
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

      {/* Overview */}
      {view === 'overview' && (
        <>
          <StatGrid>
            <StatTile label={L('Monthly revenue', 'Revenu mensuel')} value={monthlyRevenue.toLocaleString()} hint={L('XAF, active subscriptions', 'XAF, abonnements actifs')} icon={CreditCard} />
            <StatTile label={L('Annual run rate', 'Revenu annualisé')} value={(monthlyRevenue * 12).toLocaleString()} hint={L('XAF, monthly revenue × 12', 'XAF, revenu mensuel × 12')} icon={TrendingUp} />
            <StatTile label={L('Hospitals', 'Hôpitaux')} value={metrics.totalHospitals} hint={`${metrics.activeHospitals} ${L('active', 'actifs')}`} icon={Building2} onClick={() => onSelectTab('platform-hospitals')} testId="stat-hospitals" />
            <StatTile label={L('On trial', 'En essai')} value={metrics.trialHospitals} icon={Calendar} />
            <StatTile label={L('Past due', 'En retard de paiement')} value={metrics.pastDueHospitals} icon={AlertTriangle} tone={metrics.pastDueHospitals > 0 ? 'danger' : 'neutral'} />
          </StatGrid>

          <PlatformExecutiveAnalytics
            language={language}
            tenants={tenants}
            revenueByPlan={revenueByPlan}
            onSelectTab={onSelectTab}
          />

          <div className="grid gap-6 lg:grid-cols-2 items-start">
            <Panel title={L('Revenue by plan', 'Revenu par formule')}>
              {revenueByPlan.length === 0 ? (
                <p className="text-sm text-slate-500">{L('No active subscription yet.', 'Aucun abonnement actif pour le moment.')}</p>
              ) : (
                <ul className="grid gap-4" data-testid="revenue-by-plan">
                  {revenueByPlan.map((r) => {
                    const share = monthlyRevenue > 0 ? Math.round((r.fee / monthlyRevenue) * 100) : 0;
                    return (
                      <li key={r.plan} className="min-w-0">
                        <div className="flex flex-wrap items-baseline justify-between gap-x-3 text-sm">
                          <span className="font-medium text-slate-900 min-w-0 break-words">{r.plan} <span className="font-normal text-slate-500">· {r.count}</span></span>
                          <span className="tabular-nums text-slate-900 whitespace-nowrap">{xaf(r.fee)} <span className="text-slate-500">· {share}%</span></span>
                        </div>
                        <div className="mt-1.5 h-2 rounded-full bg-slate-200 overflow-hidden" aria-hidden="true">
                          <div className="h-full rounded-full bg-teal-600" style={{ width: `${share}%` }} />
                        </div>
                      </li>
                    );
                  })}
                </ul>
              )}
            </Panel>

            <Panel title={L('Needs attention', 'À traiter')}>
              {attention.length === 0 ? (
                <p className="text-sm text-slate-500">{L('Nothing needs attention.', 'Rien à traiter.')}</p>
              ) : (
                <ul className="divide-y divide-slate-200/70">
                  {attention.map((a) => (
                    <li key={a.key}>
                      <button type="button" onClick={() => onSelectTab(a.tab)} className="w-full min-h-11 py-2 flex items-center justify-between gap-3 text-left text-sm text-slate-900 hover:bg-white/60 rounded-lg px-2 -mx-2 cursor-pointer">
                        <span>{a.label}</span>
                        <span className="flex items-center gap-2 shrink-0"><Badge tone={a.tone}>{a.count}</Badge><span aria-hidden="true" className="text-slate-400">→</span></span>
                      </button>
                    </li>
                  ))}
                </ul>
              )}
            </Panel>
          </div>

          <Panel
            title={L('Recently added hospitals', 'Hôpitaux ajoutés récemment')}
            actions={<Button tone="plain" onClick={() => onSelectTab('platform-hospitals')}>{L('View all hospitals', 'Voir tous les hôpitaux')}</Button>}
          >
            {recentTenants.length === 0 ? (
              <p className="text-sm text-slate-500">{L('No hospital yet.', 'Aucun hôpital pour le moment.')}</p>
            ) : (
              <Table label={L('Recently added hospitals', 'Hôpitaux ajoutés récemment')}>
                <thead>
                  <tr>
                    <th scope="col">{L('Hospital', 'Hôpital')}</th>
                    <th scope="col">{L('Plan', 'Formule')}</th>
                    <th scope="col">{L('Status', 'Statut')}</th>
                    <th scope="col" className="text-right">{L('Monthly fee', 'Tarif mensuel')}</th>
                  </tr>
                </thead>
                <tbody>
                  {recentTenants.map((t) => (
                    <tr key={t.id} className="h-11">
                      <td><Two a={t.name} b={[t.publicId, t.code, t.createdAt ? String(t.createdAt).slice(0, 10) : ''].filter(Boolean).join(' · ')} /></td>
                      <td className="text-slate-700">{t.subscriptionPlan || '—'}</td>
                      <td><Badge tone={statusTone(t.subscriptionStatus)}>{statusLabel(t.subscriptionStatus)}</Badge>{trialLabel(t, language) && <div className="text-xs text-slate-600 mt-0.5">{trialLabel(t, language)}</div>}</td>
                      <td className="text-right tabular-nums whitespace-nowrap">{xaf(t.monthlyFeeXaf)}</td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            )}
          </Panel>

          <Panel title={L('Data services', 'Services de données')}>
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="min-w-0">
                <p className="text-sm font-medium text-slate-900">{L('Pharmacy data engine', 'Moteur de données pharmacie')}</p>
                <p className="text-sm text-slate-600">{L('De-identified pharmacy data, exports and licensing agreements with hospitals.', 'Données pharmacie dé-identifiées, exports et accords de licence avec les hôpitaux.')}</p>
              </div>
              <Button tone="plain" data-testid="console-open-data-engine" onClick={() => onSelectTab('pharmacy-data-engine')}>{L('Open data engine', 'Ouvrir le moteur de données')}</Button>
            </div>
          </Panel>

          <Panel
            title={L('Recent activity', 'Activité récente')}
            actions={<Button tone="plain" onClick={() => onSelectTab('platform-audit')}>{L('View audit log', 'Voir le journal d’audit')}</Button>}
          >
            {recentLogs.length === 0 ? (
              <p className="text-sm text-slate-500">{L('No activity recorded yet.', 'Aucune activité enregistrée.')}</p>
            ) : (
              <ul className="divide-y divide-slate-200/70">
                {recentLogs.map((log) => (
                  <li key={log.id} className="py-2.5 first:pt-0 last:pb-0 flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1">
                    <div className="min-w-0">
                      <div className="text-sm font-medium text-slate-900">{eventLabel(log.actionType)} <span className="font-normal text-slate-600">· {log.facilityName || L('Platform', 'Plateforme')}</span></div>
                      <div className="text-xs text-slate-500">{log.actorName}</div>
                    </div>
                    <span className="text-xs text-slate-500 tabular-nums whitespace-nowrap">{log.timestamp.replace('T', ' ').slice(0, 16)}</span>
                  </li>
                ))}
              </ul>
            )}
          </Panel>
        </>
      )}

      {/* Sign-up requests from /signup (PostgreSQL control-plane queue when live, plus browser offline queue). */}
      {view === 'registry' && <SignupRequestsPanel language={language} cp={cp} onSelectTab={onSelectTab} />}

      {/* Hospitals */}
      {view === 'registry' && (
        <Panel>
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
          <p className="text-sm text-slate-600 mb-3 tabular-nums">{filteredTenants.length} {L('of', 'sur')} {tenants.length} {L('hospitals', 'hôpitaux')}</p>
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
                    <td>
                      <Badge tone={statusTone(tenant.subscriptionStatus)}>{statusLabel(tenant.subscriptionStatus)}</Badge>
                      {trialLabel(tenant, language) && <div className="text-xs text-slate-600 mt-0.5" data-testid="trial-left">{trialLabel(tenant, language)}</div>}
                    </td>
                    <td><Two a={tenant.subscriptionPlan || '—'} b={`${facilityTypeLabel(facilityTypeOfTenant(tenant), language)} · ${sentence(tenant.billingCycle)}`} /></td>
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
                        <Button size="sm" tone="plain" onClick={() => setEditingTenant(tenant)} aria-label={`${L('Details', 'Détails')} ${tenant.name}`}>{L('Details', 'Détails')}</Button>
                        <Button size="sm" tone="danger" onClick={() => setDeletingTenant(tenant)} aria-label={`${L('Remove', 'Retirer')} ${tenant.name}`}>{L('Remove', 'Retirer')}</Button>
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
          <Panel>
            <Toolbar>
              <SearchInput value={subQuery} onChange={setSubQuery} label={L('Search subscriptions', 'Rechercher un abonnement')} />
              <select aria-label={L('Status', 'Statut')} value={subStatus} onChange={(e) => setSubStatus(e.target.value)} className={selCls}>
                <option value="all">{L('All statuses', 'Tous les statuts')}</option>
                {['active', 'suspended', 'pending', 'trial', 'past_due'].map((s) => <option key={s} value={s}>{statusLabel(s)}</option>)}
              </select>
            </Toolbar>
            <p className="text-sm text-slate-600 mb-3">
              {L('Monthly recurring revenue, all hospitals', 'Revenu mensuel récurrent, tous les hôpitaux')}: <strong className="text-slate-900 tabular-nums">{xaf(metrics.totalMrrXaf)}</strong>
            </p>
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
                      <td><Two a={t.name} b={[t.publicId, t.code].filter(Boolean).join(' · ')} /></td>
                      <td className="text-slate-700">{t.subscriptionPlan || '—'}</td>
                      <td className="text-slate-700">{sentence(t.billingCycle)}</td>
                      <td className="text-right tabular-nums whitespace-nowrap">{xaf(t.monthlyFeeXaf)}</td>
                      <td><Badge tone={statusTone(t.subscriptionStatus)}>{statusLabel(t.subscriptionStatus)}</Badge>{trialLabel(t, language) && <div className="text-xs text-slate-600 mt-0.5">{trialLabel(t, language)}</div>}</td>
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
                      <td>
                        <button type="button" onClick={() => setSelectedFacilityScope(t.id)} title={L('Show only this hospital', 'Afficher seulement cet hôpital')} className="font-medium text-slate-900 text-left hover:underline cursor-pointer">{t.name}</button>
                        {t.code || t.publicId ? <div className="text-xs text-slate-500">{[t.publicId, t.code].filter(Boolean).join(' · ')}</div> : null}
                      </td>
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

      {/* Audit log */}
      {view === 'audit' && (
        <Panel>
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
                  <th scope="col" className="text-right"><span className="sr-only">{L('Actions', 'Actions')}</span></th>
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
                    <td className="text-right"><Button size="sm" tone="plain" onClick={() => setInspectingLog(log)}>{L('View', 'Voir')}</Button></td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
          <Pagination {...pgAudit.bar} language={barLang} />
        </Panel>
      )}

      {/* Features */}
      {view === 'flags' && (
        cp && cpTenants.items ? (
          <TenantFlagsPanel cp={cp} tenants={cpTenants.items.map((t) => ({ id: t.id, name: t.name }))} />
        ) : (
          <Panel>
            <EmptyState
              title={L('Feature switches are not available here.', 'Les fonctionnalités ne sont pas disponibles ici.')}
              body={L('They are managed per hospital when you are signed in to the server.', 'Elles se gèrent par hôpital lorsque vous êtes connecté au serveur.')}
              action={<Button tone="plain" onClick={() => onSelectTab('platform-hospitals')}>{L('View hospitals', 'Voir les hôpitaux')}</Button>}
            />
          </Panel>
        )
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
              {editingTenant.subscriptionStatus === 'active' ? (
                <Button tone="plain" onClick={() => { handleToggleStatus(editingTenant, 'suspended'); setEditingTenant(null); }}>{L('Suspend hospital', 'Suspendre l’hôpital')}</Button>
              ) : (
                <Button tone="plain" onClick={() => { handleToggleStatus(editingTenant, 'active'); setEditingTenant(null); }}>{L('Activate hospital', 'Activer l’hôpital')}</Button>
              )}
              <Button tone="plain" onClick={() => setEditingTenant(null)}>{L('Close', 'Fermer')}</Button>
              <Button onClick={() => { const t = editingTenant; setEditingTenant(null); handleImpersonateTenant(t); }}>{L('Open hospital', 'Ouvrir l’hôpital')}</Button>
            </>
          }
        >
          <dl className="grid grid-cols-1 sm:grid-cols-2 gap-x-6 gap-y-4">
            <Fact label={L('Code', 'Code')} value={editingTenant.code || '—'} />
            <Fact label={L('Status', 'Statut')} value={statusLabel(editingTenant.subscriptionStatus)} hint={trialLabel(editingTenant, language) ?? undefined} />
            <Fact label={L('Facility type', 'Type d’établissement')} value={facilityTypeLabel(facilityTypeOfTenant(editingTenant), language)} />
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

      {inspectingLog && (
        <Modal
          title={eventLabel(inspectingLog.actionType)}
          footer={<Button tone="plain" onClick={() => setInspectingLog(null)}>{L('Close', 'Fermer')}</Button>}
        >
          <dl className="grid grid-cols-1 sm:grid-cols-2 gap-x-6 gap-y-4">
            <Fact label={L('Time', 'Heure')} value={inspectingLog.timestamp.replace('T', ' ').slice(0, 19)} />
            <Fact label={L('User', 'Utilisateur')} value={inspectingLog.actorName} hint={inspectingLog.actorRole} />
            <Fact label={L('Hospital', 'Hôpital')} value={inspectingLog.facilityName || L('Platform', 'Plateforme')} />
            <Fact label={L('IP address', 'Adresse IP')} value={inspectingLog.ipAddress || '—'} />
            <div className="sm:col-span-2"><Fact label={L('Details', 'Détails')} value={inspectingLog.details} /></div>
            <div className="sm:col-span-2"><Fact label={L('Integrity hash', 'Empreinte d’intégrité')} value={<span className="font-mono text-xs break-all">{inspectingLog.securityHash || '—'}</span>} /></div>
          </dl>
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

      {toastMessage && (
        <div role="status" className="fixed bottom-6 right-4 left-4 sm:left-auto sm:right-6 z-50 sm:max-w-md px-4 py-3 rounded-xl bg-slate-900 text-white text-sm flex items-start gap-2.5">
          <CheckCircle2 className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
          <span>{toastMessage}</span>
        </div>
      )}
    </Page>
  );
};

/** Requests from "Register your facility" waiting for the platform team (reads PostgreSQL when live + local browser fallback). */
const SignupRequestsPanel: React.FC<{
  language: string;
  cp: ReturnType<typeof createControlPlaneApi> | null;
  onSelectTab: (tab: string) => void;
}> = ({ language, cp, onSelectTab }) => {
  const L = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const [localReqs, setLocalReqs] = useState<SignupRequest[]>(() => listSignupRequests());
  const [serverReqs, setServerReqs] = useState<CpSignupRequestRow[]>([]);
  const [inquiries, setInquiries] = useState<WebsiteInquiry[]>([]);
  const [serverLoaded, setServerLoaded] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);
  const [rtVersion, setRtVersion] = useState(getApiRuntimeVersion());
  useEffect(() => subscribeApiRuntime(() => setRtVersion(getApiRuntimeVersion())), []);
  // Website submissions live on the server (platform.website_inquiry), readable by saas_admin / platform_admin; not behind a module flag.
  const wi = useMemo(() => {
    const rt = getApiRuntime();
    return rt ? createWebsiteInquiriesApi(rt.client) : null;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [rtVersion]);
  void cp;

  const load = useCallback(() => {
    if (!wi) return;
    wi.list({ status: 'NEW', limit: 200 }).then((page) => {
      setServerReqs(page.items.filter((i) => i.kind === 'signup_request').map(toSignupRow));
      setInquiries(page.items.filter((i) => i.kind !== 'signup_request'));
      setServerLoaded(true);
      setServerError(null);
    }, (e: unknown) => setServerError(`${L('Website submissions could not be loaded', 'Les demandes du site n’ont pas pu être chargées')}: ${problemMessage(e)}`));
  }, [wi]);
  useEffect(() => { load(); }, [load]);

  const combined: Array<{
    id: string;
    referenceCode?: string;
    source: 'server' | 'local';
    facilityType: SignupRequest['form']['facilityType'];
    facilityName: string;
    licenceNumber: string;
    region: string;
    town: string;
    adminName: string;
    adminEmail: string;
    adminPhone: string;
    planId: string;
    planName: string;
    monthlyFeeXaf: number;
    createdAt: string;
  }> = [
    ...serverReqs.map((r) => ({
      id: r.id,
      referenceCode: r.referenceCode,
      source: 'server' as const,
      facilityType: (r.facilityType as SignupRequest['form']['facilityType']) || 'hospital',
      facilityName: r.facilityName,
      licenceNumber: r.licenceNumber,
      region: r.region,
      town: r.town,
      adminName: r.adminName,
      adminEmail: r.adminEmail,
      adminPhone: r.adminPhone,
      planId: r.planId,
      planName: r.planName,
      monthlyFeeXaf: r.monthlyFeeXaf,
      createdAt: r.createdAt,
    })),
    // once the server list is available it replaces this browser's local-only queue
    ...(serverLoaded ? [] : localReqs).map((r) => ({
      id: r.id,
      referenceCode: r.referenceCode,
      source: 'local' as const,
      facilityType: r.form.facilityType,
      facilityName: r.form.facilityName,
      licenceNumber: r.form.licenceNumber,
      region: r.form.region,
      town: r.form.town,
      adminName: r.form.adminName,
      adminEmail: r.form.adminEmail,
      adminPhone: r.form.adminPhone,
      planId: r.form.planId,
      planName: r.planName,
      monthlyFeeXaf: r.monthlyFeeXaf,
      createdAt: r.createdAt,
    })),
  ];

  if (combined.length === 0 && inquiries.length === 0 && !serverError) return null;

  const openInWizard = (r: (typeof combined)[number]) => {
    stageOnboardingPrefill({
      signupRequestId: r.source === 'server' ? r.id : undefined,
      referenceCode: r.referenceCode,
      facilityType: r.facilityType,
      facilityName: r.facilityName,
      licenceNumber: r.licenceNumber,
      region: r.region,
      town: r.town,
      adminName: r.adminName,
      adminEmail: r.adminEmail,
      planId: r.planId,
      monthlyFeeXaf: r.monthlyFeeXaf,
    });
    onSelectTab('tenant-onboarding');
  };

  const dismiss = (r: (typeof combined)[number]) => {
    if (r.source === 'server' && wi) {
      wi.markHandled(r.id).then(() => setServerReqs((prev) => prev.filter((x) => x.id !== r.id)),
        (e: unknown) => setServerError(`${L('Not marked as handled', 'Non marquée comme traitée')}: ${problemMessage(e)}`));
    } else {
      removeSignupRequest(r.id);
      setLocalReqs(listSignupRequests());
    }
  };

  return (
    <Panel title={L('Sign-up requests', 'Demandes d’inscription')} className="mb-4" data-testid="signup-requests">
      <p className="text-sm text-slate-600 mb-3">
        {L(
          'Facilities that registered online. Verify the licence and launch the Onboarding Wizard in one click.',
          'Établissements inscrits en ligne. Vérifiez l’autorisation et lancez l’assistant d’intégration en un clic.',
        )}
      </p>
      {serverError && (
        <p role="alert" className="text-sm text-red-700 mb-3" data-testid="website-inquiries-error">{serverError}</p>
      )}
      <Table label={L('Sign-up requests', 'Demandes d’inscription')}>
        <thead>
          <tr>
            <th scope="col">{L('Facility', 'Établissement')}</th>
            <th scope="col">{L('Type and plan', 'Type et formule')}</th>
            <th scope="col">{L('Administrator', 'Administrateur')}</th>
            <th scope="col">{L('Received', 'Reçue')}</th>
            <th scope="col" className="text-right"><span className="sr-only">{L('Actions', 'Actions')}</span></th>
          </tr>
        </thead>
        <tbody>
          {combined.map((r) => (
            <tr key={`${r.source}-${r.id}`} data-testid="signup-request-row">
              <td>
                <Two
                  a={r.facilityName}
                  b={[r.referenceCode, r.licenceNumber, r.town, r.region].filter(Boolean).join(' · ')}
                />
              </td>
              <td>
                <Two
                  a={facilityTypeLabel(r.facilityType, language)}
                  b={`${r.planName} · ${fcfa(r.monthlyFeeXaf)} · ${L('3 months free', '3 mois gratuits')}`}
                />
              </td>
              <td>
                <Two a={r.adminName} b={[r.adminEmail, r.adminPhone].filter(Boolean).join(' · ')} />
              </td>
              <td className="tabular-nums whitespace-nowrap">{String(r.createdAt).slice(0, 10)}</td>
              <td className="text-right">
                <div className="inline-flex items-center gap-2">
                  <Button size="sm" onClick={() => openInWizard(r)}>
                    {L('Provision in wizard', 'Intégrer')}
                  </Button>
                  <Button size="sm" tone="plain" onClick={() => dismiss(r)}>
                    {L('Remove', 'Retirer')}
                  </Button>
                </div>
              </td>
            </tr>
          ))}
        </tbody>
      </Table>
      {inquiries.length > 0 && (
        <div className="mt-6" data-testid="website-inquiries">
          <h3 className="text-sm font-semibold text-slate-800 mb-2">{L('Website inquiries', 'Demandes reçues par le site')}</h3>
          <Table label={L('Website inquiries', 'Demandes reçues par le site')}>
            <thead>
              <tr>
                <th scope="col">{L('From', 'De')}</th>
                <th scope="col">{L('Request', 'Demande')}</th>
                <th scope="col">{L('Received', 'Reçue')}</th>
                <th scope="col" className="text-right"><span className="sr-only">{L('Actions', 'Actions')}</span></th>
              </tr>
            </thead>
            <tbody>
              {inquiries.map((i) => (
                <tr key={i.id} data-testid="website-inquiry-row">
                  <td><Two a={`${i.fullName} · ${i.organization}`} b={[i.email, i.referenceCode].join(' · ')} /></td>
                  <td>
                    <Two
                      a={L(KIND_LABEL[i.kind]?.[0] ?? i.kind, KIND_LABEL[i.kind]?.[1] ?? i.kind)}
                      b={(i.message ?? '').slice(0, 160) + (i.notifyStatus === 'SENT' ? '' : ` · ${L('e-mail', 'e-mail')}: ${i.notifyStatus.toLowerCase()}`)}
                    />
                  </td>
                  <td className="tabular-nums whitespace-nowrap">{String(i.createdAt).slice(0, 10)}</td>
                  <td className="text-right">
                    <Button size="sm" tone="plain" onClick={() => {
                      if (!wi) return;
                      wi.markHandled(i.id).then(() => setInquiries((prev) => prev.filter((x) => x.id !== i.id)),
                        (e: unknown) => setServerError(`${L('Not marked as handled', 'Non marquée comme traitée')}: ${problemMessage(e)}`));
                    }}>
                      {L('Mark handled', 'Marquer traitée')}
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </Table>
        </div>
      )}
    </Panel>
  );
};
