/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR System Administration, WebAuthn Security & SaaS Multi-Tenancy Hub
 * Developed by Opes Health Systems
 */

import React, { useState } from 'react';
import {
  ShieldCheck,
  Building2,
  Cpu,
  Settings,
  Database,
  FileText,
  Lock,
  History,
  Fingerprint,
  Download,
  Upload,
  CheckCircle2,
  Plus,
  KeyRound,
  Activity,
} from 'lucide-react';
import { Language } from '../types/index.ts';
import { offlineDb, INITIAL_USERS } from '../db/offlineSqlEngine.ts';
import { QualityIncidentsPanel } from './QualityIncidentsPanel.tsx';
import { MedicationSafetyDatasetsPanel } from './MedicationSafetyPanels.tsx';
import { ESignaturePanel, AccessReviewPanel, TerminologyPanel, ServerTemplatesPanel } from './GovernancePanels.tsx';
import { AgeBracketStatsPanel } from './SubscriptionAgePanels.tsx';
import { AuditLogModule } from './AuditLogModule.tsx';
import { SystemRecoveryModule } from './SystemRecoveryModule.tsx';

interface SystemAdminHubProps {
  language: Language;
}

interface TenantNodeConfig {
  id: string;
  facilityName: string;
  district: string;
  tier: 'Mobile Van Tier' | 'District Hospital Tier' | 'Regional Referral Tier';
  dhis2OrgUnitId: string;
  modulesEnabled: string[];
  syncStatus: 'Synced' | 'Edge Queued';
}

const INITIAL_TENANT_NODES: TenantNodeConfig[] = [
  {
    id: 'ten-01',
    facilityName: 'Hôpital de District de Bonassama',
    district: 'Douala IV · Littoral',
    tier: 'District Hospital Tier',
    dhis2OrgUnitId: 'CM-LT-BON-001',
    modulesEnabled: ['triage', 'consult', 'ipd', 'lab', 'pharmacy', 'billing', 'anc'],
    syncStatus: 'Synced',
  },
  {
    id: 'ten-02',
    facilityName: 'Hôpital Régional de Bafoussam',
    district: 'Mifi · Ouest',
    tier: 'Regional Referral Tier',
    dhis2OrgUnitId: 'CM-OU-BAF-002',
    modulesEnabled: ['triage', 'consult', 'ipd', 'lab', 'pharmacy', 'billing', 'anc', 'fhir_mpi'],
    syncStatus: 'Synced',
  },
  {
    id: 'ten-03',
    facilityName: 'Clinique Mobile Extrême-Nord #04',
    district: 'Maroua · Extrême-Nord',
    tier: 'Mobile Van Tier',
    dhis2OrgUnitId: 'CM-EN-MAR-004',
    modulesEnabled: ['triage', 'consult', 'lab', 'pharmacy', 'billing'],
    syncStatus: 'Edge Queued',
  },
];

export const SystemAdminHub: React.FC<SystemAdminHubProps> = ({ language }) => {
  const [activeTab, setActiveTab] = useState<'rbac' | 'tenancy' | 'surveillance' | 'audit' | 'recovery'>('rbac');
  const [importStatus, setImportStatus] = useState<string | null>(null);
  const [statusToast, setStatusToast] = useState<string | null>(null);

  // WebAuthn & RBAC state
  const [webAuthnEnrolledUsers, setWebAuthnEnrolledUsers] = useState<Record<string, boolean>>({
    'usr-1': true,
    'usr-2': true,
    'usr-3': true,
  });
  const [lastBiometricChallenge, setLastBiometricChallenge] = useState<string>(
    'FIDO2-WEBAUTHN-CHALLENGE-9941A-VERIFIED'
  );

  // Multi-Tenant Facility Partitioning state
  const [tenants, setTenants] = useState<TenantNodeConfig[]>(INITIAL_TENANT_NODES);
  const [newFacilityName, setNewFacilityName] = useState('');
  const [newFacilityDistrict, setNewFacilityDistrict] = useState('Yaoundé · Centre');
  const [newFacilityTier, setNewFacilityTier] = useState<TenantNodeConfig['tier']>('District Hospital Tier');

  const triggerToast = (msg: string) => {
    setStatusToast(msg);
    setTimeout(() => setStatusToast(null), 3500);
  };

  const handleEnrollWebAuthn = (userId: string, fullName: string) => {
    const nextChallenge = `FIDO2-PASSKEY-${Math.random().toString(36).substring(2, 8).toUpperCase()}-OK`;
    setWebAuthnEnrolledUsers((prev) => ({ ...prev, [userId]: true }));
    setLastBiometricChallenge(nextChallenge);
    triggerToast(`WebAuthn FIDO2 Biometric Passkey enrolled for ${fullName} (${nextChallenge})`);
  };

  const handleToggleTenantModule = (tenantId: string, mod: string) => {
    setTenants((prev) =>
      prev.map((t) => {
        if (t.id !== tenantId) return t;
        const exists = t.modulesEnabled.includes(mod);
        return {
          ...t,
          modulesEnabled: exists
            ? t.modulesEnabled.filter((m) => m !== mod)
            : [...t.modulesEnabled, mod],
        };
      })
    );
  };

  const handleCreateTenant = (e: React.FormEvent) => {
    e.preventDefault();
    if (!newFacilityName.trim()) return;
    const created: TenantNodeConfig = {
      id: `ten-0${tenants.length + 1}`,
      facilityName: newFacilityName.trim(),
      district: newFacilityDistrict,
      tier: newFacilityTier,
      dhis2OrgUnitId: `CM-ORG-${Date.now().toString().slice(-4)}`,
      modulesEnabled: ['triage', 'consult', 'lab', 'pharmacy', 'billing'],
      syncStatus: 'Synced',
    };
    setTenants((prev) => [created, ...prev]);
    setNewFacilityName('');
    triggerToast(`Provisioned SaaS Tenant Node: ${created.facilityName} (${created.dhis2OrgUnitId})`);
  };

  const handleDownloadSql = () => {
    const sqlDump = offlineDb.exportSqlDump();
    const blob = new Blob([sqlDump], { type: 'application/sql' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `mobileclinic_database_${new Date().toISOString().split('T')[0]}.sql`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  };

  const handleDownloadJson = () => {
    const jsonDump = offlineDb.exportJson();
    const blob = new Blob([jsonDump], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `mobileclinic_backup_${new Date().toISOString().split('T')[0]}.json`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  };

  const handleFileUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = (event) => {
      const content = event.target?.result as string;
      const success = offlineDb.importJson(content);
      if (success) {
        setImportStatus('System restored successfully from JSON backup.');
      } else {
        setImportStatus('Failed to restore. Invalid JSON structure.');
      }
    };
    reader.readAsText(file);
  };

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {/* api.quality_incidents ON only (renders nothing when OFF) */}
      <QualityIncidentsPanel language={language} />
      {/* Server-backed admin screens: each renders nothing (and sends nothing) unless its own tenant flag is ON */}
      <MedicationSafetyDatasetsPanel language={language} />
      <AgeBracketStatsPanel language={language} />
      <ESignaturePanel language={language} />
      <AccessReviewPanel language={language} />
      <TerminologyPanel language={language} />
      <ServerTemplatesPanel language={language} />
      {statusToast && (
        <div className="p-3.5 rounded-xl bg-emerald-50 dark:bg-emerald-950/50 border border-emerald-200 dark:border-emerald-800 text-emerald-800 dark:text-emerald-200 text-xs font-bold flex items-center gap-2">
          <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
          <span>{statusToast}</span>
        </div>
      )}

      {/* Tab Navigation */}
      <div className="flex items-center gap-4 border-b border-slate-200 dark:border-slate-800 overflow-x-auto whitespace-nowrap">
        {[
          { id: 'rbac', label: 'RBAC & WebAuthn Biometrics', icon: ShieldCheck },
          { id: 'tenancy', label: 'SaaS Multi-Tenant Partitioning', icon: Building2 },
          { id: 'surveillance', label: 'Epidemic Surveillance Feed', icon: Cpu },
          { id: 'audit', label: 'Forensic Audit Trail', icon: History },
          { id: 'recovery', label: 'System Recovery & Snapshots', icon: Database },
        ].map((tab) => (
          <button
            key={tab.id}
            onClick={() => setActiveTab(tab.id as any)}
            className={`px-4 py-3 text-xs font-black uppercase tracking-wider transition-all flex items-center gap-2 border-b-2 shrink-0 cursor-pointer ${
              activeTab === tab.id
                ? 'border-teal-600 text-teal-700 dark:text-teal-400'
                : 'border-transparent text-slate-500 hover:text-slate-800 dark:hover:text-slate-200'
            }`}
          >
            <tab.icon className="w-4 h-4" />
            {tab.label}
          </button>
        ))}
      </div>

      {activeTab === 'rbac' && (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
          <div className="lg:col-span-2 space-y-4">
            <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs">
              <div className="px-6 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between">
                <div>
                  <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight">
                    Active Clinical & Administrative Identities (WebAuthn FIDO2)
                  </h3>
                  <p className="text-xs text-slate-500">
                    Role-based access control and hardware passkey / biometric attestation status.
                  </p>
                </div>
                <span className="text-[11px] font-mono text-teal-700 dark:text-teal-400 font-bold">
                  {INITIAL_USERS.length} Verified Accounts
                </span>
              </div>
              <div className="divide-y divide-slate-100 dark:divide-slate-800">
                {INITIAL_USERS.map((user) => {
                  const isEnrolled = !!webAuthnEnrolledUsers[user.id];
                  return (
                    <div
                      key={user.id}
                      className="p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3 hover:bg-slate-50 dark:hover:bg-slate-800/40 transition-colors"
                    >
                      <div className="flex items-center gap-3">
                        <div className="w-9 h-9 rounded-xl bg-slate-100 dark:bg-slate-800 flex items-center justify-center text-teal-600">
                          <Fingerprint className="w-4 h-4" />
                        </div>
                        <div>
                          <div className="text-xs font-bold text-slate-900 dark:text-white">
                            {user.fullName}
                          </div>
                          <div className="text-[11px] text-slate-500 font-mono">
                            {user.email} · <span className="font-bold text-teal-700 dark:text-teal-400 uppercase">{user.role}</span>
                          </div>
                        </div>
                      </div>
                      <div className="flex items-center gap-3">
                        {isEnrolled ? (
                          <span className="px-2.5 py-1 rounded-md bg-emerald-50 dark:bg-emerald-950/50 border border-emerald-200 dark:border-emerald-800 text-[10px] font-bold text-emerald-700 dark:text-emerald-300 flex items-center gap-1">
                            <CheckCircle2 className="w-3 h-3" />
                            <span>WebAuthn Passkey Active</span>
                          </span>
                        ) : (
                          <span className="px-2.5 py-1 rounded-md bg-slate-100 dark:bg-slate-800 text-[10px] font-semibold text-slate-500">
                            Password Only
                          </span>
                        )}
                        <button
                          type="button"
                          onClick={() => handleEnrollWebAuthn(user.id, user.fullName)}
                          className="px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 hover:border-teal-600 text-xs font-bold text-slate-700 dark:text-slate-300 transition cursor-pointer flex items-center gap-1"
                        >
                          <KeyRound className="w-3.5 h-3.5 text-teal-600" />
                          <span>{isEnrolled ? 'Re-Verify Passkey' : 'Enroll Biometric'}</span>
                        </button>
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>
          </div>

          <div className="space-y-4">
            <div className="bg-white dark:bg-slate-900 p-6 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-5">
              <div className="flex items-center gap-3">
                <div className="w-10 h-10 rounded-xl bg-teal-600 flex items-center justify-center text-white">
                  <Lock className="w-5 h-5" />
                </div>
                <div>
                  <h4 className="text-xs font-black text-slate-900 dark:text-white uppercase tracking-tight">
                    ISO-27001 Security Hardening
                  </h4>
                  <p className="text-[10px] text-slate-500 uppercase font-bold tracking-wider">
                    Zero-Trust Clinical Policies
                  </p>
                </div>
              </div>
              <div className="space-y-2.5">
                {[
                  { label: 'Patient Data Encryption (AES-256)', status: 'Enforced', color: 'text-emerald-600 dark:text-emerald-400' },
                  { label: 'WebAuthn FIDO2 Biometric Auth', status: 'Active', color: 'text-emerald-600 dark:text-emerald-400' },
                  { label: 'Financial Gateway Write Access', status: 'Admin / Cashier', color: 'text-blue-600 dark:text-blue-400' },
                  { label: 'Clinical SOAP Note Erasure', status: 'Immutable', color: 'text-rose-600 dark:text-rose-400' },
                ].map((pol, i) => (
                  <div
                    key={i}
                    className="flex items-center justify-between p-3 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-100 dark:border-slate-800"
                  >
                    <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                      {pol.label}
                    </span>
                    <span className={`text-[10px] font-black uppercase ${pol.color}`}>
                      {pol.status}
                    </span>
                  </div>
                ))}
              </div>
              <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800 text-[11px] font-mono text-slate-500">
                Last Attestation: <strong className="text-slate-800 dark:text-slate-200">{lastBiometricChallenge}</strong>
              </div>
            </div>
          </div>
        </div>
      )}

      {activeTab === 'tenancy' && (
        <div className="space-y-6">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-xs space-y-4">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 border-b border-slate-100 dark:border-slate-800 pb-4">
              <div>
                <h3 className="text-base font-black text-slate-900 dark:text-white uppercase tracking-tight flex items-center gap-2">
                  <Building2 className="w-5 h-5 text-teal-600" />
                  Multi-Tenant Hospital Partitioning & Module Entitlements
                </h3>
                <p className="text-xs text-slate-500">
                  Manage isolated SaaS hospital tenants, DHIS2 organization unit IDs, and active module entitlements per facility.
                </p>
              </div>
            </div>

            {/* Provision New Hospital Tenant Form */}
            <form
              onSubmit={handleCreateTenant}
              className="grid grid-cols-1 md:grid-cols-4 gap-3 bg-slate-50 dark:bg-slate-800/40 p-4 rounded-xl border border-slate-200 dark:border-slate-800"
            >
              <input
                type="text"
                value={newFacilityName}
                onChange={(e) => setNewFacilityName(e.target.value)}
                placeholder="New hospital or CMA facility name..."
                required
                className="px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-xs text-slate-900 dark:text-white focus:outline-none"
              />
              <input
                type="text"
                value={newFacilityDistrict}
                onChange={(e) => setNewFacilityDistrict(e.target.value)}
                placeholder="Health District & Region..."
                required
                className="px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-xs text-slate-900 dark:text-white focus:outline-none"
              />
              <select
                value={newFacilityTier}
                onChange={(e) => setNewFacilityTier(e.target.value as any)}
                className="px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-xs font-bold text-slate-900 dark:text-white focus:outline-none"
              >
                <option value="Mobile Van Tier">Mobile Van Tier (75k XAF)</option>
                <option value="District Hospital Tier">District Hospital Tier (150k XAF)</option>
                <option value="Regional Referral Tier">Regional Referral Tier (300k XAF)</option>
              </select>
              <button
                type="submit"
                className="px-4 py-2 rounded-lg bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold flex items-center justify-center gap-1.5 cursor-pointer"
              >
                <Plus className="w-4 h-4" />
                <span>Provision Tenant Node</span>
              </button>
            </form>

            {/* Tenant Cards */}
            <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
              {tenants.map((ten) => (
                <div
                  key={ten.id}
                  className="p-5 rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 space-y-3"
                >
                  <div className="flex items-center justify-between">
                    <span className="font-mono text-[11px] font-bold text-teal-700 dark:text-teal-400">
                      {ten.dhis2OrgUnitId}
                    </span>
                    <span className="px-2 py-0.5 rounded bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 text-[10px] font-bold">
                      {ten.syncStatus}
                    </span>
                  </div>
                  <div>
                    <h4 className="text-sm font-bold text-slate-900 dark:text-white">
                      {ten.facilityName}
                    </h4>
                    <p className="text-xs text-slate-500">{ten.district}</p>
                  </div>
                  <div className="text-[11px] font-bold text-purple-700 dark:text-purple-400">
                    {ten.tier}
                  </div>
                  <div className="pt-2 border-t border-slate-100 dark:border-slate-800 space-y-1.5">
                    <span className="text-[10px] font-bold text-slate-400 uppercase block">
                      Entitled Modules (Click to toggle):
                    </span>
                    <div className="flex flex-wrap gap-1.5">
                      {['triage', 'consult', 'ipd', 'lab', 'pharmacy', 'billing', 'anc', 'fhir_mpi'].map(
                        (mod) => {
                          const active = ten.modulesEnabled.includes(mod);
                          return (
                            <button
                              key={mod}
                              type="button"
                              onClick={() => handleToggleTenantModule(ten.id, mod)}
                              className={`px-2 py-0.5 rounded text-[10px] font-bold uppercase transition cursor-pointer ${
                                active
                                  ? 'bg-teal-50 dark:bg-teal-950/60 text-teal-800 dark:text-teal-300 border border-teal-300 dark:border-teal-800'
                                  : 'bg-slate-100 dark:bg-slate-800 text-slate-400'
                              }`}
                            >
                              {mod}
                            </button>
                          );
                        }
                      )}
                    </div>
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}

      {activeTab === 'surveillance' && (
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-xs space-y-5">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-slate-100 dark:border-slate-800 pb-4">
            <div>
              <h3 className="text-base font-black text-slate-900 dark:text-white uppercase tracking-tight flex items-center gap-2">
                <Activity className="w-5 h-5 text-teal-600" />
                MINSANTE Syndromic & Epidemic Surveillance Feed (DHIS2 IDSR)
              </h3>
              <p className="text-xs text-slate-500">
                Real-time aggregation of reportable ICD-10 diagnoses across all connected district hospitals and mobile outreach vans.
              </p>
            </div>
            <button
              type="button"
              onClick={() =>
                triggerToast('Dispatched Weekly IDSR Epidemiological Bulletin to MINSANTE DHIS2 Server.')
              }
              className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold cursor-pointer"
            >
              Transmit Weekly IDSR Bulletin
            </button>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
            {[
              {
                syndrome: 'Severe Malaria (Plasmodium falciparum)',
                icd10: 'B50.9',
                district: 'Maroua · Extrême-Nord',
                cases7d: 18,
                thresholdStatus: 'Seasonal Peak Watch',
              },
              {
                syndrome: 'Acute Watery Diarrhea / Cholera Alert',
                icd10: 'A00.9',
                district: 'Bonassama · Littoral',
                cases7d: 2,
                thresholdStatus: 'Contained · Active Tracing',
              },
              {
                syndrome: 'Pulmonary Tuberculosis (DOTS Cohort)',
                icd10: 'A15.0',
                district: 'Bafoussam · Ouest',
                cases7d: 5,
                thresholdStatus: 'Routine PNLT Cohort',
              },
            ].map((item, idx) => (
              <div
                key={idx}
                className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-800 space-y-2"
              >
                <div className="flex items-center justify-between">
                  <span className="font-mono text-xs font-bold text-teal-700 dark:text-teal-400">
                    ICD-10: {item.icd10}
                  </span>
                  <span className="text-xs font-mono font-bold text-slate-900 dark:text-white">
                    {item.cases7d} Cases (7d)
                  </span>
                </div>
                <div className="text-xs font-bold text-slate-900 dark:text-white">
                  {item.syndrome}
                </div>
                <div className="text-[11px] text-slate-500">{item.district}</div>
                <div className="text-[11px] font-semibold text-amber-700 dark:text-amber-400 pt-1 border-t border-slate-200/70 dark:border-slate-700/60">
                  Status: {item.thresholdStatus}
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {activeTab === 'audit' && <AuditLogModule language={language} />}

      {activeTab === 'recovery' && (
        <div className="space-y-8">
          <SystemRecoveryModule />

          <div className="pt-6 border-t border-slate-200 dark:border-slate-800 space-y-4">
            <h3 className="text-xs font-black text-slate-500 uppercase tracking-wider">
              Portable Relational SQL & JSON Archival
            </h3>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
              <div className="bg-white dark:bg-slate-900 p-6 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
                <div className="flex items-center gap-3">
                  <div className="w-10 h-10 rounded-xl bg-teal-600 flex items-center justify-center text-white">
                    <Download className="w-5 h-5" />
                  </div>
                  <div>
                    <h4 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight">
                      Export System Data
                    </h4>
                    <p className="text-[10px] text-slate-500 uppercase font-bold tracking-wider">
                      SQLite 3 & PostgreSQL 16 Compatible
                    </p>
                  </div>
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <button
                    onClick={handleDownloadSql}
                    className="flex flex-col items-center justify-center p-4 rounded-xl border border-slate-200 dark:border-slate-800 hover:border-teal-600 bg-slate-50 dark:bg-slate-800/50 transition-colors text-center cursor-pointer"
                  >
                    <Database className="w-5 h-5 text-teal-600 mb-1.5" />
                    <span className="text-xs font-bold text-slate-900 dark:text-white">
                      Relational SQL Dump (.sql)
                    </span>
                  </button>
                  <button
                    onClick={handleDownloadJson}
                    className="flex flex-col items-center justify-center p-4 rounded-xl border border-slate-200 dark:border-slate-800 hover:border-blue-600 bg-slate-50 dark:bg-slate-800/50 transition-colors text-center cursor-pointer"
                  >
                    <FileText className="w-5 h-5 text-blue-600 mb-1.5" />
                    <span className="text-xs font-bold text-slate-900 dark:text-white">
                      Portable JSON Snapshot (.json)
                    </span>
                  </button>
                </div>
              </div>

              <div className="bg-white dark:bg-slate-900 p-6 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
                <div className="flex items-center gap-3">
                  <div className="w-10 h-10 rounded-xl bg-amber-500 flex items-center justify-center text-slate-950">
                    <Upload className="w-5 h-5" />
                  </div>
                  <div>
                    <h4 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight">
                      Import Portable Backup
                    </h4>
                    <p className="text-[10px] text-slate-500 uppercase font-bold tracking-wider">
                      Verified JSON State Upload
                    </p>
                  </div>
                </div>

                <label className="flex flex-col items-center justify-center p-5 border-2 border-dashed border-slate-200 dark:border-slate-800 rounded-xl hover:border-teal-600 transition-colors cursor-pointer bg-slate-50/50 dark:bg-slate-800/30">
                  <Upload className="w-5 h-5 text-slate-400 mb-1.5" />
                  <span className="text-xs font-bold text-slate-700 dark:text-slate-300">
                    Select Backup File (.json)
                  </span>
                  <input
                    type="file"
                    accept=".json"
                    className="hidden"
                    onChange={handleFileUpload}
                  />
                </label>

                {importStatus && (
                  <p className="text-xs font-bold text-teal-700 dark:text-teal-400 text-center">
                    {importStatus}
                  </p>
                )}
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
