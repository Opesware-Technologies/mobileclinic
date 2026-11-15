/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Facility Management Hub — Comprehensive Admin Panel, Facility Settings,
 * Onboarding Wizard, HR Lifecycle Manager, Pricing/Accounting Ledger, and RBAC Matrix
 * Developed by Opes Health Systems for MINSANTE Cameroon National Health Architecture
 */

import React, { useState, useMemo } from 'react';
import {
  Building2,
  ShieldCheck,
  Users,
  BadgeDollarSign,
  Lock,
  Plus,
  CheckCircle2,
  AlertTriangle,
  RefreshCw,
  Phone,
  Clock,
  MapPin,
  Save,
  Check,
  Calendar,
  CreditCard,
  UserCheck,
  Briefcase,
  Sliders,
  DollarSign,
  Receipt,
  FileSpreadsheet,
} from 'lucide-react';
import {
  Language,
  FacilityAccountProfile,
  StaffEmployee,
  EmployeeLifecycleStage,
  TariffPriceItem,
  AccountingJournalEntry,
  PayrollSlipRecord,
} from '../types/index.ts';
import { salaryFor } from '../salary/salaryStore.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { usePayrollSource } from '../api/workforceDataSource';
import { errorMessage } from '../api/dataSourceCommon';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createWorkforceApi } from '../api/workforceApi';
import { collectAll } from '../api/apiCommon';
import { createRoleCatalogueApi, type RolePermissionEvent } from '../api/roleCatalogueApi';

interface FacilityManagementHubProps {
  language: Language;
  onDataMutated?: () => void;
  initialTab?: 'settings' | 'onboarding' | 'hr' | 'payroll' | 'pricing' | 'rbac';
}

export const FacilityManagementHub: React.FC<FacilityManagementHubProps> = ({
  initialTab = 'settings',
  onDataMutated,
}) => {
  const [activeTab, setActiveTab] = useState<'settings' | 'onboarding' | 'hr' | 'payroll' | 'pricing' | 'rbac'>(
    initialTab
  );

  // Facility Profile State
  const [facilityProfile, setFacilityProfile] = useState<FacilityAccountProfile>(() =>
    offlineDb.getFacilityAccount()
  );
  const [saveSuccessMsg, setSaveSuccessMsg] = useState<string | null>(null);

  // Staff State
  const [offlineStaffList, setStaffList] = useState<StaffEmployee[]>(() => offlineDb.getStaffEmployees());
  // api.workforce ON => the staff directory uses the typed client (payroll, RBAC, tariffs, journal stay offline).
  const workforce = useModuleApi('workforce', createWorkforceApi);
  const staffRead = useApiRead(workforce, async (a) =>
    (await collectAll((cursor) => a.listStaffEmployees({ cursor, limit: 200 }))).map((e): StaffEmployee => ({
      id: e.id, employeeNumber: e.employeeNumber, fullName: e.fullName, role: e.role, systemAppRole: (e.systemAppRole ?? 'clinician') as StaffEmployee['systemAppRole'],
      department: e.department ?? 'Clinical OPD', contractType: e.contractType ?? 'Permanent (CDI)', onmcLicenseNumber: e.onmcLicenseNumber ?? '',
      licenseExpiryDate: e.licenseExpiryDate ?? '', hireDate: e.hireDate ?? '', phone: e.phone ?? '', email: e.email ?? '', status: e.status,
      emergencyContact: e.emergencyContact ?? '', lastAppraisalScore: e.lastAppraisalScore ?? undefined,
      annualLeaveDaysRemaining: e.annualLeaveDaysRemaining, assignedWard: e.assignedWard ?? undefined,
    })));
  const staffList = staffRead.items ?? offlineStaffList;
  const staffIdem = useIdempotentWrite();
  const [staffWriteError, setStaffWriteError] = useState<string | null>(null);
  const [staffFilter, setStaffFilter] = useState<'all' | EmployeeLifecycleStage>('all');
  const [staffDepartmentFilter, setStaffDepartmentFilter] = useState<string>('all');
  const [isStaffModalOpen, setIsStaffModalOpen] = useState(false);
  const [editingStaff, setEditingStaff] = useState<StaffEmployee | null>(null);

  // Wave 1: Cameroon CNPS Payroll & Payslips (Module 71 & Form 2.35)
  const [offlinePayrollSlips, setPayrollSlips] = useState<PayrollSlipRecord[]>(() =>
    offlineDb.getPayrollSlips()
  );
  // DataSource switch: flag api.workforce OFF => offlineDb exactly as before; ON => typed client (payslip amounts are server-computed).
  const payroll = usePayrollSource();
  const payrollApi = payroll.mode === 'api';
  const [payrollError, setPayrollError] = useState<string | null>(null);
  const payrollSlips = payrollApi && !payroll.loadError ? (payroll.snapshot?.slips ?? []) : offlinePayrollSlips;
  const [selectedPayslipForPrint, setSelectedPayslipForPrint] =
    useState<PayrollSlipRecord | null>(null);
  const [isGeneratePayslipOpen, setIsGeneratePayslipOpen] = useState(false);
  const [newPayslipForm, setNewPayslipForm] = useState({
    employeeId: 'STF-2026-001',
    periodMonth: '2026-06',
    cnpsMatricule: 'CNPS-309-88412-C',
    // Salary amounts come from the clinic's own salary configuration (Salaries screen); nothing is pre-filled here (D617).
    baseSalaryXaf: 0,
    onCallAllowanceXaf: 0,
    hazardAllowanceXaf: 0,
    housingTransportAllowanceXaf: 0,
  });

  // Tariff & Accounting State
  const [tariffs, setTariffs] = useState<TariffPriceItem[]>(() => offlineDb.getTariffPricing());
  const [journal, setJournal] = useState<AccountingJournalEntry[]>(() =>
    offlineDb.getAccountingJournal()
  );
  const [editingTariff, setEditingTariff] = useState<TariffPriceItem | null>(null);
  const [newTariffPrice, setNewTariffPrice] = useState<number>(0);

  // RBAC State
  const [offlineRbacMatrix, setRbacMatrix] = useState(() => offlineDb.getRbacRoleMatrix());
  // D190: the role catalogue is kernel (no own flag); it is switched with the hub's api.workforce flag. OFF => offline matrix untouched.
  const roleApi = useModuleApi('workforce', createRoleCatalogueApi);
  const remoteRoles = useApiRead(roleApi, async (a) => (await a.listRoles()).items);
  const remoteRbacHistory = useApiRead(roleApi, async (a) => (await a.listPermissionHistory({ limit: 50 })).items);
  const [rbacError, setRbacError] = useState<string | null>(null);
  const [rbacBusy, setRbacBusy] = useState(false);
  const rbacMatrix = (remoteRoles.items ?? offlineRbacMatrix) as Array<{ roleKey: string; name: string; description: string; permissions: Array<{ code: string; label: string; allowed: boolean }> }>;
  const rbacHistory: RolePermissionEvent[] = remoteRbacHistory.items ?? [];

  // Onboarding Wizard State
  const [onboardingStep, setOnboardingStep] = useState<number>(1);
  const [onboardingForm, setOnboardingForm] = useState({
    facilityName: '',
    minSanteCode: '',
    category: 'Sub-Divisional Hospital (CMA)',
    region: 'Centre',
    healthDistrict: 'Yaoundé II',
    directorName: '',
    directorPhone: '',
    emergencyHotline: '',
    bedCount: 24,
    departments: ['General OPD', 'Maternity Ward', 'Clinical Lab', 'Dispensary'],
    adminEmail: '',
    adminPass: '',
  });
  const [onboardingCompleted, setOnboardingCompleted] = useState(false);

  // Filtered staff
  const staffReadError = staffRead.loadError;
  const filteredStaff = useMemo(() => {
    return staffList.filter((s) => {
      const matchStage = staffFilter === 'all' || s.status === staffFilter;
      const matchDept = staffDepartmentFilter === 'all' || s.department === staffDepartmentFilter;
      return matchStage && matchDept;
    });
  }, [staffList, staffFilter, staffDepartmentFilter]);

  // Handlers
  const handleSaveFacilityProfile = (e: React.FormEvent) => {
    e.preventDefault();
    const updated = offlineDb.updateFacilityAccount(facilityProfile);
    setFacilityProfile(updated);
    setSaveSuccessMsg('Facility profile and operational parameters saved to SQLite successfully');
    setTimeout(() => setSaveSuccessMsg(null), 4000);
    if (onDataMutated) onDataMutated();
  };

  const handleUpdateTariff = () => {
    if (!editingTariff || newTariffPrice <= 0) return;
    offlineDb.updateTariffPrice(editingTariff.id, { standardPriceXaf: newTariffPrice });
    setTariffs(offlineDb.getTariffPricing());
    setJournal(offlineDb.getAccountingJournal());
    setEditingTariff(null);
    if (onDataMutated) onDataMutated();
  };

  const handleToggleRbac = (roleKey: string, permCode: string) => {
    if (roleApi) {
      // Explicit target value; the server refuses escalation (shown as-is). Never falls back to the offline matrix.
      if (remoteRoles.loadError) { setRbacError('Role catalogue could not be loaded from the server; changes are disabled until it reloads.'); return; }
      const current = rbacMatrix.find((r) => r.roleKey === roleKey)?.permissions.find((p) => p.code === permCode)?.allowed ?? false;
      setRbacError(null);
      setRbacBusy(true);
      roleApi.setRolePermission(roleKey, permCode, { allowed: !current }).then(
        () => { remoteRoles.reload(); remoteRbacHistory.reload(); if (onDataMutated) onDataMutated(); },
        (e) => setRbacError(`Permission not changed: ${problemMessage(e)}`),
      ).finally(() => setRbacBusy(false));
      return;
    }
    offlineDb.toggleRbacPermission(roleKey, permCode);
    setRbacMatrix(offlineDb.getRbacRoleMatrix());
    if (onDataMutated) onDataMutated();
  };

  const handleSaveStaff = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editingStaff) return;

    if (workforce) {
      // No fabricated defaults (the offline path invents appraisal 85 and 24 leave days): send what the form holds.
      const input = {
        fullName: editingStaff.fullName, role: editingStaff.role, systemAppRole: editingStaff.systemAppRole as 'clinician' | 'admin',
        department: editingStaff.department, contractType: editingStaff.contractType, onmcLicenseNumber: editingStaff.onmcLicenseNumber,
        licenseExpiryDate: editingStaff.licenseExpiryDate || null, hireDate: editingStaff.hireDate || new Date().toISOString().split('T')[0],
        phone: editingStaff.phone, email: editingStaff.email, status: editingStaff.status,
        emergencyContact: editingStaff.emergencyContact || null, lastAppraisalScore: editingStaff.lastAppraisalScore ?? null,
        annualLeaveDaysRemaining: editingStaff.annualLeaveDaysRemaining ?? 0, assignedWard: editingStaff.assignedWard ?? null,
      };
      try {
        setStaffWriteError(null);
        if (editingStaff.id) await workforce.updateStaffEmployee(editingStaff.id, input);
        else await staffIdem(input, (key) => workforce.onboardStaffEmployee(input, key));
      } catch (err) {
        setStaffWriteError(problemMessage(err)); // visible, modal stays open, no offline write
        return;
      }
      staffRead.reload();
      setIsStaffModalOpen(false);
      setEditingStaff(null);
      if (onDataMutated) onDataMutated();
      return;
    }

    if (editingStaff.id) {
      offlineDb.updateStaffEmployee(editingStaff.id, editingStaff);
    } else {
      offlineDb.createStaffEmployee({
        fullName: editingStaff.fullName,
        role: editingStaff.role,
        systemAppRole: editingStaff.systemAppRole,
        department: editingStaff.department,
        contractType: editingStaff.contractType,
        onmcLicenseNumber: editingStaff.onmcLicenseNumber,
        licenseExpiryDate: editingStaff.licenseExpiryDate,
        hireDate: editingStaff.hireDate || new Date().toISOString().split('T')[0],
        phone: editingStaff.phone,
        email: editingStaff.email,
        status: editingStaff.status,
        emergencyContact: editingStaff.emergencyContact,
        annualLeaveDaysRemaining: editingStaff.annualLeaveDaysRemaining || 24,
        lastAppraisalScore: editingStaff.lastAppraisalScore || 85,
        assignedWard: editingStaff.assignedWard,
      });
    }

    setStaffList(offlineDb.getStaffEmployees());
    setIsStaffModalOpen(false);
    setEditingStaff(null);
    if (onDataMutated) onDataMutated();
  };

  const handleGeneratePayslip = async (e: React.FormEvent) => {
    e.preventDefault();
    if (payrollApi) {
      setPayrollError(null);
      const apiStaff = payroll.snapshot?.staff ?? [];
      const emp = apiStaff.find((x) => x.id === newPayslipForm.employeeId) || apiStaff[0];
      if (!emp) { setPayrollError('Payslip not generated: no staff record is loaded from the server.'); return; }
      try {
        await payroll.generate({
          employeeId: emp.id,
          periodMonth: newPayslipForm.periodMonth,
          baseSalaryXaf: newPayslipForm.baseSalaryXaf,
          onCallAllowanceXaf: newPayslipForm.onCallAllowanceXaf,
          clinicalRiskAllowanceXaf: newPayslipForm.hazardAllowanceXaf,
          transportHousingAllowanceXaf: newPayslipForm.housingTransportAllowanceXaf,
          paymentMethod: 'Bank Transfer (Virement)',
        });
        setIsGeneratePayslipOpen(false);
        if (onDataMutated) onDataMutated();
      } catch (err) {
        setPayrollError(`Payslip not generated: ${errorMessage(err)}`);
      }
      return;
    }
    const staff =
      staffList.find((s) => s.id === newPayslipForm.employeeId) || staffList[0];
    if (!staff) return;
    if (!(Number(newPayslipForm.baseSalaryXaf) > 0)) {
      setPayrollError('Payslip not generated: this employee has no configured base salary. Set it on the Salaries screen first.');
      return;
    }
    setPayrollError(null);

    offlineDb.generateEmployeePayslip({
      employeeId: staff.id,
      periodMonth: newPayslipForm.periodMonth,
      baseSalaryXaf: Number(newPayslipForm.baseSalaryXaf),
      onCallAllowanceXaf: Number(newPayslipForm.onCallAllowanceXaf) || 0,
      clinicalRiskAllowanceXaf: Number(newPayslipForm.hazardAllowanceXaf) || 0,
      transportHousingAllowanceXaf:
        Number(newPayslipForm.housingTransportAllowanceXaf) || 0,
      paymentMethod: 'Bank Transfer (Virement)',
    });
    setPayrollSlips(offlineDb.getPayrollSlips());
    setIsGeneratePayslipOpen(false);
    if (onDataMutated) onDataMutated();
  };

  const handleCompleteOnboarding = () => {
    offlineDb.updateFacilityAccount({
      facilityName: onboardingForm.facilityName,
      minSanteCode: onboardingForm.minSanteCode,
      region: onboardingForm.region,
      healthDistrict: onboardingForm.healthDistrict,
      directorName: onboardingForm.directorName,
      directorPhone: onboardingForm.directorPhone,
      emergencyHotline: onboardingForm.emergencyHotline,
      totalBedCapacity: onboardingForm.bedCount,
      onboardingStatus: 'completed',
    });
    setFacilityProfile(offlineDb.getFacilityAccount());
    setOnboardingCompleted(true);
    if (onDataMutated) onDataMutated();
  };

  return (
    <div className="p-4 md:p-6 space-y-6 max-w-7xl mx-auto">
      {/* Header Banner — Pure White / Dark Slate with Crisp Borders */}
      <div className="glass-white p-5 rounded-xl flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <div className="flex items-center gap-2">
            <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-teal-50 dark:bg-teal-950/60 text-teal-800 dark:text-teal-300 border border-teal-200 dark:border-teal-800">
              <ShieldCheck className="w-3.5 h-3.5" /> MINSANTE Accredited Operations Hub
            </span>
            <span className="text-xs text-slate-500 font-mono">
              Code: {facilityProfile.minSanteCode}
            </span>
          </div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900 dark:text-white mt-1">
            Admin & Facility Operations Command Center
          </h1>
          <p className="text-sm text-slate-600 dark:text-slate-400">
            {facilityProfile.facilityName} &bull; {facilityProfile.healthDistrict} District (
            {facilityProfile.region} Region) &bull; Edge Engine Online
          </p>
        </div>

        {/* Global Tab Switcher */}
        <div className="flex flex-wrap items-center gap-1.5 bg-slate-100 dark:bg-slate-800 p-1.5 rounded-lg border border-slate-200 dark:border-slate-700">
          <button
            onClick={() => setActiveTab('settings')}
            className={`px-3 py-1.5 text-xs font-medium rounded-md transition-all flex items-center gap-1.5 ${
              activeTab === 'settings'
                ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-400 shadow-xs border border-slate-200 dark:border-slate-700 font-semibold'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <Building2 className="w-3.5 h-3.5" /> Facility Settings
          </button>
          <button
            onClick={() => setActiveTab('onboarding')}
            className={`px-3 py-1.5 text-xs font-medium rounded-md transition-all flex items-center gap-1.5 ${
              activeTab === 'onboarding'
                ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-400 shadow-xs border border-slate-200 dark:border-slate-700 font-semibold'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <Sliders className="w-3.5 h-3.5" /> Onboarding Wizard
          </button>
          <button
            onClick={() => setActiveTab('hr')}
            className={`px-3 py-1.5 text-xs font-medium rounded-md transition-all flex items-center gap-1.5 ${
              activeTab === 'hr'
                ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-400 shadow-xs border border-slate-200 dark:border-slate-700 font-semibold'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <Users className="w-3.5 h-3.5" /> HR & Staff ({staffList.length})
          </button>
          <button
            onClick={() => setActiveTab('payroll')}
            className={`px-3 py-1.5 text-xs font-medium rounded-md transition-all flex items-center gap-1.5 ${
              activeTab === 'payroll'
                ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-400 shadow-xs border border-slate-200 dark:border-slate-700 font-semibold'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <FileSpreadsheet className="w-3.5 h-3.5" /> CNPS Payroll & DIPE (#71)
          </button>
          <button
            onClick={() => setActiveTab('pricing')}
            className={`px-3 py-1.5 text-xs font-medium rounded-md transition-all flex items-center gap-1.5 ${
              activeTab === 'pricing'
                ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-400 shadow-xs border border-slate-200 dark:border-slate-700 font-semibold'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <BadgeDollarSign className="w-3.5 h-3.5" /> Tariffs & Accounting
          </button>
          <button
            onClick={() => setActiveTab('rbac')}
            className={`px-3 py-1.5 text-xs font-medium rounded-md transition-all flex items-center gap-1.5 ${
              activeTab === 'rbac'
                ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-400 shadow-xs border border-slate-200 dark:border-slate-700 font-semibold'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <Lock className="w-3.5 h-3.5" /> RBAC Matrix
          </button>
        </div>
      </div>

      {/* TAB 1: FACILITY SETTINGS & ACCOUNT SETUP */}
      {activeTab === 'settings' && (
        <form onSubmit={handleSaveFacilityProfile} className="space-y-6">
          {saveSuccessMsg && (
            <div className="p-3.5 rounded-lg bg-emerald-50 dark:bg-emerald-950/50 border border-emerald-300 dark:border-emerald-800 text-emerald-800 dark:text-emerald-300 text-sm flex items-center gap-2">
              <CheckCircle2 className="w-4 h-4 shrink-0" />
              <span>{saveSuccessMsg}</span>
            </div>
          )}

          <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
            {/* Column 1 & 2: Main Facility Information */}
            <div className="lg:col-span-2 space-y-6">
              <div className="bg-white dark:bg-slate-900 p-5 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
                <div className="border-b border-slate-200 dark:border-slate-800 pb-3 flex items-center justify-between">
                  <h2 className="text-base font-semibold text-slate-900 dark:text-white flex items-center gap-2">
                    <Building2 className="w-4 h-4 text-teal-700 dark:text-teal-400" />
                    Facility Legal Identity & MINSANTE Accreditation
                  </h2>
                  <span className="text-xs bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded text-slate-600 dark:text-slate-400 font-mono">
                    ID: {facilityProfile.id}
                  </span>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <div>
                    <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Operating Clinic Name
                    </label>
                    <input
                      type="text"
                      value={facilityProfile.facilityName}
                      onChange={(e) =>
                        setFacilityProfile({ ...facilityProfile, facilityName: e.target.value })
                      }
                      className="w-full px-3 py-2 text-sm rounded-lg"
                      required
                    />
                  </div>
                  <div>
                    <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Legal Registered Entity Name
                    </label>
                    <input
                      type="text"
                      value={facilityProfile.legalEntityName}
                      onChange={(e) =>
                        setFacilityProfile({ ...facilityProfile, legalEntityName: e.target.value })
                      }
                      className="w-full px-3 py-2 text-sm rounded-lg"
                      required
                    />
                  </div>
                  <div>
                    <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      MINSANTE National Health Code
                    </label>
                    <input
                      type="text"
                      value={facilityProfile.minSanteCode}
                      onChange={(e) =>
                        setFacilityProfile({ ...facilityProfile, minSanteCode: e.target.value })
                      }
                      className="w-full px-3 py-2 text-sm rounded-lg font-mono"
                      required
                    />
                  </div>
                  <div>
                    <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Facility Category / Level
                    </label>
                    <select
                      value={facilityProfile.facilityCategory}
                      onChange={(e) =>
                        setFacilityProfile({
                          ...facilityProfile,
                          facilityCategory: e.target.value as FacilityAccountProfile['facilityCategory'],
                        })
                      }
                      className="w-full px-3 py-2 text-sm rounded-lg"
                    >
                      <option value="District Hospital">District Hospital (Hôpital de District)</option>
                      <option value="Sub-Divisional Hospital (CMA)">
                        Sub-Divisional Hospital (CMA)
                      </option>
                      <option value="Integrated Health Centre (CSI)">
                        Integrated Health Centre (CSI)
                      </option>
                      <option value="Mobile Outreach Van">
                        Mobile Outreach Van (Unité Médicale Mobile)
                      </option>
                    </select>
                  </div>
                  <div>
                    <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Health District Delegation
                    </label>
                    <input
                      type="text"
                      value={facilityProfile.healthDistrict}
                      onChange={(e) =>
                        setFacilityProfile({ ...facilityProfile, healthDistrict: e.target.value })
                      }
                      className="w-full px-3 py-2 text-sm rounded-lg"
                    />
                  </div>
                  <div>
                    <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Administrative Region
                    </label>
                    <input
                      type="text"
                      value={facilityProfile.region}
                      onChange={(e) =>
                        setFacilityProfile({ ...facilityProfile, region: e.target.value })
                      }
                      className="w-full px-3 py-2 text-sm rounded-lg"
                    />
                  </div>
                  <div className="sm:col-span-2">
                    <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Physical Street Address & Catchment Area
                    </label>
                    <input
                      type="text"
                      value={facilityProfile.physicalAddress}
                      onChange={(e) =>
                        setFacilityProfile({ ...facilityProfile, physicalAddress: e.target.value })
                      }
                      className="w-full px-3 py-2 text-sm rounded-lg"
                    />
                  </div>
                </div>
              </div>

              {/* Operational & Clinical Parameters */}
              <div className="bg-white dark:bg-slate-900 p-5 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
                <h2 className="text-base font-semibold text-slate-900 dark:text-white flex items-center gap-2 border-b border-slate-200 dark:border-slate-800 pb-3">
                  <Clock className="w-4 h-4 text-teal-700 dark:text-teal-400" />
                  Clinical Capacity & Emergency Contacts
                </h2>

                <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                  <div>
                    <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Operating Hours
                    </label>
                    <input
                      type="text"
                      value={facilityProfile.operatingHours}
                      onChange={(e) =>
                        setFacilityProfile({ ...facilityProfile, operatingHours: e.target.value })
                      }
                      className="w-full px-3 py-2 text-sm rounded-lg"
                    />
                  </div>
                  <div>
                    <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Emergency Hotline (24/7)
                    </label>
                    <input
                      type="text"
                      value={facilityProfile.emergencyHotline}
                      onChange={(e) =>
                        setFacilityProfile({ ...facilityProfile, emergencyHotline: e.target.value })
                      }
                      className="w-full px-3 py-2 text-sm rounded-lg"
                    />
                  </div>
                  <div>
                    <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Total Inpatient Beds
                    </label>
                    <input
                      type="number"
                      value={facilityProfile.totalBedCapacity}
                      onChange={(e) =>
                        setFacilityProfile({
                          ...facilityProfile,
                          totalBedCapacity: parseInt(e.target.value, 10) || 0,
                        })
                      }
                      className="w-full px-3 py-2 text-sm rounded-lg tabular-nums"
                    />
                  </div>
                  <div>
                    <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Medical Director
                    </label>
                    <input
                      type="text"
                      value={facilityProfile.directorName}
                      onChange={(e) =>
                        setFacilityProfile({ ...facilityProfile, directorName: e.target.value })
                      }
                      className="w-full px-3 py-2 text-sm rounded-lg"
                    />
                  </div>
                  <div>
                    <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Director Phone
                    </label>
                    <input
                      type="text"
                      value={facilityProfile.directorPhone}
                      onChange={(e) =>
                        setFacilityProfile({ ...facilityProfile, directorPhone: e.target.value })
                      }
                      className="w-full px-3 py-2 text-sm rounded-lg"
                    />
                  </div>
                  <div>
                    <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                      Active Ambulances
                    </label>
                    <input
                      type="number"
                      value={facilityProfile.activeAmbulances}
                      onChange={(e) =>
                        setFacilityProfile({
                          ...facilityProfile,
                          activeAmbulances: parseInt(e.target.value, 10) || 0,
                        })
                      }
                      className="w-full px-3 py-2 text-sm rounded-lg tabular-nums"
                    />
                  </div>
                </div>
              </div>
            </div>

            {/* Column 3: Edge Vault, Accreditation, and Action Button */}
            <div className="space-y-6">
              <div className="glass-green p-5 rounded-xl shadow-xs space-y-4">
                <div className="flex items-center gap-2">
                  <ShieldCheck className="w-5 h-5 text-teal-100" />
                  <h3 className="font-semibold text-sm">MINSANTE Edge Vault</h3>
                </div>
                <div className="text-xs space-y-2 opacity-95 text-teal-50">
                  <p>
                    <strong>License:</strong> {facilityProfile.licenseNumber}
                  </p>
                  <p>
                    <strong>Valid Until:</strong> {facilityProfile.licenseValidUntil}
                  </p>
                  <p>
                    <strong>DHIS2 Org Unit:</strong>{' '}
                    <span className="font-mono">{facilityProfile.dhis2OrgUnitCode}</span>
                  </p>
                  <p>
                    <strong>Sync Frequency:</strong> Every {facilityProfile.syncIntervalMinutes} min
                  </p>
                  <p>
                    <strong>Currency:</strong> {facilityProfile.currency} (Central African CFA Franc)
                  </p>
                </div>
                <div className="pt-2 border-t border-teal-700/50">
                  <span className="inline-block px-2.5 py-1 text-xs font-semibold bg-emerald-600 rounded text-white">
                    Operational Status: Active & Compliant
                  </span>
                </div>
              </div>

              <div className="bg-white dark:bg-slate-900 p-5 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
                <h3 className="text-sm font-semibold text-slate-900 dark:text-white">Save Changes</h3>
                <p className="text-xs text-slate-600 dark:text-slate-400">
                  Updates are saved immediately to local SQLite edge storage and queued for central
                  MINSANTE server synchronization.
                </p>
                <button
                  type="submit"
                  className="w-full py-2.5 px-4 bg-teal-800 hover:bg-teal-900 text-white rounded-lg text-sm font-semibold flex items-center justify-center gap-2 transition-colors"
                >
                  <Save className="w-4 h-4" /> Save Facility Profile
                </button>
              </div>
            </div>
          </div>
        </form>
      )}

      {/* TAB 2: FACILITY ONBOARDING FLOW & WIZARD */}
      {activeTab === 'onboarding' && (
        <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs p-6 space-y-6">
          <div className="border-b border-slate-200 dark:border-slate-800 pb-4">
            <h2 className="text-lg font-bold text-slate-900 dark:text-white">
              Health Facility Onboarding Wizard
            </h2>
            <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
              5-step guided enrollment workflow for new sub-divisional hospitals, health centres, or mobile clinic outreach vans.
            </p>
          </div>

          {/* Stepper Header */}
          <div className="grid grid-cols-5 gap-2 text-center text-xs">
            {[
              '1. Accreditation',
              '2. Departments',
              '3. Tariffs & Fees',
              '4. Staff Setup',
              '5. Edge Activation',
            ].map((stepLabel, idx) => {
              const stepNum = idx + 1;
              const isDone = onboardingStep > stepNum;
              const isCurrent = onboardingStep === stepNum;
              return (
                <div
                  key={idx}
                  className={`p-2.5 rounded-lg border text-xs font-medium transition-all ${
                    isDone
                      ? 'bg-teal-50 dark:bg-teal-950/40 border-teal-300 dark:border-teal-800 text-teal-800 dark:text-teal-300'
                      : isCurrent
                      ? 'bg-white dark:bg-slate-800 border-teal-700 text-teal-800 dark:text-teal-300 font-semibold'
                      : 'bg-slate-50 dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 text-slate-400'
                  }`}
                >
                  {isDone ? <Check className="w-3.5 h-3.5 mx-auto mb-1 text-teal-700" /> : null}
                  {stepLabel}
                </div>
              );
            })}
          </div>

          {onboardingCompleted ? (
            <div className="p-8 text-center space-y-4 max-w-lg mx-auto">
              <div className="w-14 h-14 bg-emerald-100 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-400 rounded-full flex items-center justify-center mx-auto border border-emerald-300 dark:border-emerald-800">
                <CheckCircle2 className="w-8 h-8" />
              </div>
              <h3 className="text-lg font-bold text-slate-900 dark:text-white">
                Facility Successfully Onboarded!
              </h3>
              <p className="text-sm text-slate-600 dark:text-slate-400">
                {onboardingForm.facilityName} is now fully provisioned on the Opes Health Systems
                edge network. MINSANTE DHIS2 unit code registered.
              </p>
              <button
                onClick={() => {
                  setOnboardingCompleted(false);
                  setOnboardingStep(1);
                  setActiveTab('settings');
                }}
                className="px-5 py-2 bg-teal-800 hover:bg-teal-900 text-white rounded-lg text-sm font-semibold"
              >
                Go to Facility Dashboard
              </button>
            </div>
          ) : (
            <div className="space-y-6">
              {/* Step 1 */}
              {onboardingStep === 1 && (
                <div className="space-y-4 max-w-2xl">
                  <h3 className="text-sm font-semibold text-slate-900 dark:text-white">
                    Step 1: Facility Registration & Official Accreditation
                  </h3>
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div>
                      <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                        Facility Name *
                      </label>
                      <input
                        type="text"
                        placeholder="e.g. CMA d'Akwa Outreach Unit"
                        value={onboardingForm.facilityName}
                        onChange={(e) =>
                          setOnboardingForm({ ...onboardingForm, facilityName: e.target.value })
                        }
                        className="w-full px-3 py-2 text-sm rounded-lg"
                      />
                    </div>
                    <div>
                      <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                        MINSANTE Hospital Code *
                      </label>
                      <input
                        type="text"
                        placeholder="e.g. MIN-LT-2026-402"
                        value={onboardingForm.minSanteCode}
                        onChange={(e) =>
                          setOnboardingForm({ ...onboardingForm, minSanteCode: e.target.value })
                        }
                        className="w-full px-3 py-2 text-sm rounded-lg font-mono"
                      />
                    </div>
                    <div>
                      <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                        Administrative Region
                      </label>
                      <select
                        value={onboardingForm.region}
                        onChange={(e) =>
                          setOnboardingForm({ ...onboardingForm, region: e.target.value })
                        }
                        className="w-full px-3 py-2 text-sm rounded-lg"
                      >
                        <option value="Centre">Centre (Yaoundé)</option>
                        <option value="Littoral">Littoral (Douala)</option>
                        <option value="West">West (Bafoussam)</option>
                        <option value="North West">North West (Bamenda)</option>
                        <option value="South West">South West (Buea)</option>
                        <option value="North">North (Garoua)</option>
                        <option value="Far North">Far North (Maroua)</option>
                        <option value="Adamawa">Adamawa (Ngaoundéré)</option>
                        <option value="East">East (Bertoua)</option>
                        <option value="South">South (Ebolowa)</option>
                      </select>
                    </div>
                    <div>
                      <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                        Health District
                      </label>
                      <input
                        type="text"
                        placeholder="e.g. Deido Health District"
                        value={onboardingForm.healthDistrict}
                        onChange={(e) =>
                          setOnboardingForm({ ...onboardingForm, healthDistrict: e.target.value })
                        }
                        className="w-full px-3 py-2 text-sm rounded-lg"
                      />
                    </div>
                  </div>
                </div>
              )}

              {/* Step 2 */}
              {onboardingStep === 2 && (
                <div className="space-y-4 max-w-2xl">
                  <h3 className="text-sm font-semibold text-slate-900 dark:text-white">
                    Step 2: Clinical Departments & Wards
                  </h3>
                  <p className="text-xs text-slate-500">
                    Select the active departments running in this facility.
                  </p>
                  <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
                    {[
                      'General OPD',
                      'Triage & Emergency',
                      'Maternity & Labor Ward',
                      'Pediatric Ward',
                      'Clinical Laboratory',
                      'Pharmacy Store',
                      'Minor Surgery Theatre',
                      'Immunization & EPI',
                      'Mobile Outreach Van',
                    ].map((dept) => {
                      const isSelected = onboardingForm.departments.includes(dept);
                      return (
                        <button
                          key={dept}
                          type="button"
                          onClick={() => {
                            if (isSelected) {
                              setOnboardingForm({
                                ...onboardingForm,
                                departments: onboardingForm.departments.filter((d) => d !== dept),
                              });
                            } else {
                              setOnboardingForm({
                                ...onboardingForm,
                                departments: [...onboardingForm.departments, dept],
                              });
                            }
                          }}
                          className={`p-3 text-left text-xs rounded-lg border flex items-center justify-between ${
                            isSelected
                              ? 'bg-teal-50 dark:bg-teal-950/40 border-teal-600 text-teal-800 dark:text-teal-300 font-semibold'
                              : 'bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300'
                          }`}
                        >
                          <span>{dept}</span>
                          {isSelected ? <Check className="w-3.5 h-3.5 text-teal-700" /> : null}
                        </button>
                      );
                    })}
                  </div>
                </div>
              )}

              {/* Step 3 */}
              {onboardingStep === 3 && (
                <div className="space-y-4 max-w-2xl">
                  <h3 className="text-sm font-semibold text-slate-900 dark:text-white">
                    Step 3: Initial Tariffs & Accounting Integration
                  </h3>
                  <div className="p-4 bg-slate-50 dark:bg-slate-800/50 rounded-lg border border-slate-200 dark:border-slate-700 text-xs space-y-2">
                    <p className="font-semibold text-slate-800 dark:text-slate-200">
                      No prices are pre-configured: the clinic sets its own in Prices and setup.
                    </p>
                    <ul className="list-disc pl-5 space-y-1 text-slate-600 dark:text-slate-400">
                      <li>CNPS Universal Co-Pay standard: 80% coverage on registered insured patients</li>
                    </ul>
                    <p className="text-slate-500 italic">
                      Tariffs will link automatically to the General Ledger Journal upon onboarding.
                    </p>
                  </div>
                </div>
              )}

              {/* Step 4 */}
              {onboardingStep === 4 && (
                <div className="space-y-4 max-w-2xl">
                  <h3 className="text-sm font-semibold text-slate-900 dark:text-white">
                    Step 4: Medical Director & Administrative Access
                  </h3>
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div>
                      <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                        Medical Director Full Name *
                      </label>
                      <input
                        type="text"
                        placeholder="Dr. Jean Paul Mbarga"
                        value={onboardingForm.directorName}
                        onChange={(e) =>
                          setOnboardingForm({ ...onboardingForm, directorName: e.target.value })
                        }
                        className="w-full px-3 py-2 text-sm rounded-lg"
                      />
                    </div>
                    <div>
                      <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                        Director Contact Phone *
                      </label>
                      <input
                        type="text"
                        placeholder="+237 677 000 000"
                        value={onboardingForm.directorPhone}
                        onChange={(e) =>
                          setOnboardingForm({ ...onboardingForm, directorPhone: e.target.value })
                        }
                        className="w-full px-3 py-2 text-sm rounded-lg"
                      />
                    </div>
                    <div>
                      <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                        24/7 Emergency Line
                      </label>
                      <input
                        type="text"
                        placeholder="+237 222 000 112"
                        value={onboardingForm.emergencyHotline}
                        onChange={(e) =>
                          setOnboardingForm({ ...onboardingForm, emergencyHotline: e.target.value })
                        }
                        className="w-full px-3 py-2 text-sm rounded-lg"
                      />
                    </div>
                    <div>
                      <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                        Inpatient Bed Capacity
                      </label>
                      <input
                        type="number"
                        value={onboardingForm.bedCount}
                        onChange={(e) =>
                          setOnboardingForm({
                            ...onboardingForm,
                            bedCount: parseInt(e.target.value, 10) || 0,
                          })
                        }
                        className="w-full px-3 py-2 text-sm rounded-lg"
                      />
                    </div>
                  </div>
                </div>
              )}

              {/* Step 5 */}
              {onboardingStep === 5 && (
                <div className="space-y-4 max-w-2xl">
                  <h3 className="text-sm font-semibold text-slate-900 dark:text-white">
                    Step 5: Edge Encryption & Network Activation
                  </h3>
                  <div className="p-4 bg-teal-50 dark:bg-teal-950/40 rounded-lg border border-teal-200 dark:border-teal-800 text-xs space-y-2 text-teal-900 dark:text-teal-200">
                    <p className="font-semibold flex items-center gap-1.5">
                      <ShieldCheck className="w-4 h-4 text-teal-700" />
                      Offline First SQLite Database Provisioning Ready
                    </p>
                    <p>
                      Clicking <strong>Complete Onboarding</strong> creates the facility encryption key, seeds the clinical registers, and marks this facility as operational under the MINSANTE national registry.
                    </p>
                  </div>
                </div>
              )}

              {/* Nav buttons */}
              <div className="flex items-center justify-between pt-4 border-t border-slate-200 dark:border-slate-800">
                <button
                  type="button"
                  disabled={onboardingStep === 1}
                  onClick={() => setOnboardingStep((s) => s - 1)}
                  className="px-4 py-2 text-xs font-medium rounded-lg border border-slate-300 dark:border-slate-700 disabled:opacity-40"
                >
                  Previous
                </button>
                {onboardingStep < 5 ? (
                  <button
                    type="button"
                    onClick={() => setOnboardingStep((s) => s + 1)}
                    className="px-4 py-2 text-xs font-semibold rounded-lg bg-teal-800 text-white hover:bg-teal-900"
                  >
                    Next Step
                  </button>
                ) : (
                  <button
                    type="button"
                    onClick={handleCompleteOnboarding}
                    className="px-5 py-2 text-xs font-semibold rounded-lg bg-emerald-700 text-white hover:bg-emerald-800 flex items-center gap-1.5"
                  >
                    <CheckCircle2 className="w-4 h-4" /> Complete Onboarding & Activate
                  </button>
                )}
              </div>
            </div>
          )}
        </div>
      )}

      {/* TAB 3: HR & STAFF LIFECYCLE MANAGEMENT */}
      {activeTab === 'hr' && (
        <div className="space-y-6">
          {staffReadError && (
            <div role="alert" className="p-3 rounded-xl border border-amber-300 bg-amber-50 text-amber-900 text-xs font-bold">
              Could not load staff from the server: {staffReadError}. Showing the offline copy.
            </div>
          )}
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 bg-white dark:bg-slate-900 p-5 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs">
            <div>
              <h2 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <Users className="w-4 h-4 text-teal-700" />
                Staff Directory & Employee Lifecycle Manager
              </h2>
              <p className="text-xs text-slate-500">
                Manage recruitment, ONMC licensing, active contracts, appraisal ratings, and offboarding.
              </p>
            </div>
            <button
              onClick={() => {
                setEditingStaff({
                  id: '',
                  employeeNumber: '',
                  fullName: '',
                  role: 'Senior Clinician',
                  systemAppRole: 'clinician',
                  department: 'Clinical OPD',
                  contractType: 'Permanent (CDI)',
                  onmcLicenseNumber: 'ONMC-2026-',
                  licenseExpiryDate: '2027-12-31',
                  hireDate: new Date().toISOString().split('T')[0],
                  phone: '+237 6',
                  email: '',
                  status: 'onboarding',
                  emergencyContact: '',
                  annualLeaveDaysRemaining: 24,
                  lastAppraisalScore: 85,
                });
                setIsStaffModalOpen(true);
              }}
              className="py-2 px-3.5 bg-teal-800 hover:bg-teal-900 text-white rounded-lg text-xs font-semibold flex items-center gap-1.5 self-start"
            >
              <Plus className="w-3.5 h-3.5" /> Onboard New Employee
            </button>
          </div>

          {/* Filter Bar */}
          <div className="flex flex-wrap items-center gap-3">
            <div className="flex items-center gap-1.5 text-xs font-medium text-slate-600 dark:text-slate-400">
              <span>Lifecycle Status:</span>
              <select
                value={staffFilter}
                onChange={(e) => setStaffFilter(e.target.value as any)}
                className="px-2.5 py-1.5 text-xs rounded-lg"
              >
                <option value="all">All Stages ({staffList.length})</option>
                <option value="active">Active Duty</option>
                <option value="onboarding">Onboarding</option>
                <option value="leave">On Leave</option>
                <option value="appraisal">Appraisal Due</option>
                <option value="offboarded">Offboarded</option>
              </select>
            </div>
            <div className="flex items-center gap-1.5 text-xs font-medium text-slate-600 dark:text-slate-400">
              <span>Department:</span>
              <select
                value={staffDepartmentFilter}
                onChange={(e) => setStaffDepartmentFilter(e.target.value)}
                className="px-2.5 py-1.5 text-xs rounded-lg"
              >
                <option value="all">All Departments</option>
                <option value="Clinical OPD">Clinical OPD</option>
                <option value="Inpatient IPD">Inpatient IPD</option>
                <option value="Pharmacy">Pharmacy</option>
                <option value="Laboratory">Laboratory</option>
                <option value="Revenue & Administration">Revenue & Administration</option>
                <option value="Outreach Van">Outreach Van</option>
              </select>
            </div>
          </div>

          {/* Staff Table */}
          <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs overflow-hidden">
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 font-semibold">
                  <tr>
                    <th className="py-3 px-4">Employee</th>
                    <th className="py-3 px-4">Role & Dept</th>
                    <th className="py-3 px-4">Contract</th>
                    <th className="py-3 px-4">ONMC License</th>
                    <th className="py-3 px-4">Appraisal</th>
                    <th className="py-3 px-4">Leave Days</th>
                    <th className="py-3 px-4">Status</th>
                    <th className="py-3 px-4 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                  {filteredStaff.map((emp) => (
                    <tr key={emp.id} className="hover:bg-slate-50/60 dark:hover:bg-slate-800/40">
                      <td className="py-3 px-4">
                        <div className="font-semibold text-slate-900 dark:text-white">
                          {emp.fullName}
                        </div>
                        <div className="text-[11px] text-slate-500 font-mono">
                          {emp.employeeNumber} &bull; {emp.phone}
                        </div>
                      </td>
                      <td className="py-3 px-4">
                        <div className="font-medium text-slate-800 dark:text-slate-200">{emp.role}</div>
                        <div className="text-[11px] text-slate-500">{emp.department}</div>
                      </td>
                      <td className="py-3 px-4">
                        <span className="inline-block px-2 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 font-medium text-[11px]">
                          {emp.contractType}
                        </span>
                      </td>
                      <td className="py-3 px-4">
                        <div className="font-mono text-slate-700 dark:text-slate-300 font-medium">
                          {emp.onmcLicenseNumber}
                        </div>
                        <div className="text-[11px] text-slate-400">
                          Exp: {emp.licenseExpiryDate}
                        </div>
                      </td>
                      <td className="py-3 px-4">
                        {emp.lastAppraisalScore ? (
                          <div className="flex items-center gap-1.5">
                            <span
                              className={`font-semibold tabular-nums ${
                                emp.lastAppraisalScore >= 80
                                  ? 'text-emerald-700 dark:text-emerald-400'
                                  : emp.lastAppraisalScore >= 65
                                  ? 'text-amber-600'
                                  : 'text-rose-600'
                              }`}
                            >
                              {emp.lastAppraisalScore}%
                            </span>
                          </div>
                        ) : (
                          <span className="text-slate-400 italic">Pending</span>
                        )}
                      </td>
                      <td className="py-3 px-4 font-mono tabular-nums">
                        {emp.annualLeaveDaysRemaining} days
                      </td>
                      <td className="py-3 px-4">
                        <span
                          className={`inline-block px-2 py-0.5 rounded-full text-[11px] font-semibold ${
                            emp.status === 'active'
                              ? 'bg-emerald-50 dark:bg-emerald-950/40 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800'
                              : emp.status === 'onboarding'
                              ? 'bg-teal-50 dark:bg-teal-950/40 text-teal-700 dark:text-teal-300 border border-teal-200 dark:border-teal-800'
                              : emp.status === 'leave'
                              ? 'bg-blue-50 dark:bg-blue-950/40 text-blue-700 dark:text-blue-300 border border-blue-200 dark:border-blue-800'
                              : emp.status === 'appraisal'
                              ? 'bg-amber-50 dark:bg-amber-950/40 text-amber-700 dark:text-amber-300 border border-amber-200 dark:border-amber-800'
                              : 'bg-slate-100 text-slate-500'
                          }`}
                        >
                          {emp.status}
                        </span>
                      </td>
                      <td className="py-3 px-4 text-right">
                        <button
                          onClick={() => {
                            setEditingStaff(emp);
                            setIsStaffModalOpen(true);
                          }}
                          className="px-2.5 py-1 text-xs font-semibold text-teal-800 dark:text-teal-400 hover:underline"
                        >
                          Edit Profile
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

      {/* TAB 4: PRICING TARIFFS & GENERAL LEDGER ACCOUNTING */}
      {activeTab === 'pricing' && (
        <div className="space-y-6">
          <div className="bg-white dark:bg-slate-900 p-5 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-slate-200 dark:border-slate-800 pb-3">
              <div>
                <h2 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                  <BadgeDollarSign className="w-4 h-4 text-teal-700" />
                  Dynamic Tariff Pricing & Financial Ledger Integration
                </h2>
                <p className="text-xs text-slate-500">
                  Every price revision automatically records double-entry journal vouchers to hospital general ledger accounts.
                </p>
              </div>
              <span className="text-xs px-2.5 py-1 rounded bg-teal-50 dark:bg-teal-950 text-teal-800 dark:text-teal-300 font-semibold border border-teal-200 dark:border-teal-800">
                OHADA / MINSANTE Standard
              </span>
            </div>

            {/* Tariffs Table */}
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 font-semibold">
                  <tr>
                    <th className="py-3 px-4">MINSANTE Code</th>
                    <th className="py-3 px-4">Clinical Service Item</th>
                    <th className="py-3 px-4">Category</th>
                    <th className="py-3 px-4">Standard Price</th>
                    <th className="py-3 px-4">CNPS Co-Pay</th>
                    <th className="py-3 px-4">Subsidized Price</th>
                    <th className="py-3 px-4">GL Account</th>
                    <th className="py-3 px-4 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                  {tariffs.map((tariff) => (
                    <tr key={tariff.id} className="hover:bg-slate-50/60 dark:hover:bg-slate-800/40">
                      <td className="py-3 px-4 font-mono font-medium text-slate-700 dark:text-slate-300">
                        {tariff.minsanteTariffCode}
                      </td>
                      <td className="py-3 px-4 font-semibold text-slate-900 dark:text-white">
                        {tariff.name}
                      </td>
                      <td className="py-3 px-4 capitalize text-slate-600 dark:text-slate-400">
                        {tariff.category}
                      </td>
                      <td className="py-3 px-4 font-mono font-bold text-slate-900 dark:text-white tabular-nums">
                        {tariff.standardPriceXaf.toLocaleString()} XAF
                      </td>
                      <td className="py-3 px-4 font-mono text-emerald-700 dark:text-emerald-400 tabular-nums">
                        {tariff.cnpsCoPayPercentage}%
                      </td>
                      <td className="py-3 px-4 font-mono text-slate-600 dark:text-slate-400 tabular-nums">
                        {tariff.subsidizedPriceXaf.toLocaleString()} XAF
                      </td>
                      <td className="py-3 px-4">
                        <span className="font-mono text-[11px] text-teal-800 dark:text-teal-300 font-semibold">
                          {tariff.ledgerAccountCode}
                        </span>
                        <div className="text-[10px] text-slate-500">{tariff.ledgerAccountName}</div>
                      </td>
                      <td className="py-3 px-4 text-right">
                        <button
                          onClick={() => {
                            setEditingTariff(tariff);
                            setNewTariffPrice(tariff.standardPriceXaf);
                          }}
                          className="px-2.5 py-1 text-xs font-semibold text-teal-800 dark:text-teal-400 hover:underline"
                        >
                          Revise Price
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>

          {/* Real-time General Ledger Journal View */}
          <div className="bg-white dark:bg-slate-900 p-5 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
            <div className="flex items-center justify-between border-b border-slate-200 dark:border-slate-800 pb-3">
              <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <FileSpreadsheet className="w-4 h-4 text-teal-700" />
                Live General Ledger Journal (Double-Entry Accounting)
              </h3>
              <span className="text-xs text-slate-500">
                {journal.length} Vouchers Recorded
              </span>
            </div>

            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 font-semibold">
                  <tr>
                    <th className="py-2.5 px-3">Voucher #</th>
                    <th className="py-2.5 px-3">Date</th>
                    <th className="py-2.5 px-3">Description</th>
                    <th className="py-2.5 px-3">Debit Account</th>
                    <th className="py-2.5 px-3">Credit Account</th>
                    <th className="py-2.5 px-3 text-right">Amount (XAF)</th>
                    <th className="py-2.5 px-3">Recorded By</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 dark:divide-slate-800 font-mono text-[11px]">
                  {journal.slice(0, 8).map((jrn) => (
                    <tr key={jrn.id} className="hover:bg-slate-50/60 dark:hover:bg-slate-800/40">
                      <td className="py-2 px-3 font-semibold text-teal-800 dark:text-teal-400">
                        {jrn.voucherNumber}
                      </td>
                      <td className="py-2 px-3 text-slate-600 dark:text-slate-400">
                        {jrn.entryDate.split('T')[0]}
                      </td>
                      <td className="py-2 px-3 font-sans text-slate-800 dark:text-slate-200 max-w-xs truncate">
                        {jrn.description}
                      </td>
                      <td className="py-2 px-3 text-slate-700 dark:text-slate-300">
                        {jrn.accountDebitCode} ({jrn.accountDebitName})
                      </td>
                      <td className="py-2 px-3 text-slate-700 dark:text-slate-300">
                        {jrn.accountCreditCode} ({jrn.accountCreditName})
                      </td>
                      <td className="py-2 px-3 text-right font-bold text-slate-900 dark:text-white tabular-nums">
                        {jrn.amountXaf.toLocaleString()}
                      </td>
                      <td className="py-2 px-3 font-sans text-slate-500">
                        {jrn.recordedBy}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {/* TAB 5: RBAC (ROLE-BASED ACCESS CONTROL MATRIX) */}
      {activeTab === 'rbac' && (
        <div className="bg-white dark:bg-slate-900 p-5 rounded-xl border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
          <div className="border-b border-slate-200 dark:border-slate-800 pb-3">
            <h2 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
              <Lock className="w-4 h-4 text-teal-700" />
              Role-Based Access Control (RBAC Matrix)
            </h2>
            <p className="text-xs text-slate-500">
              Interactive permission matrix across clinical and operational staff tiers. Click any permission cell to toggle active access.
            </p>
          </div>
          {remoteRoles.loadError && (
            <div role="alert" className="p-3 rounded-xl bg-amber-50 border border-amber-200 text-xs text-amber-900">
              Server role catalogue unavailable ({remoteRoles.loadError}). Showing the offline copy on this device (read-only).
            </div>
          )}
          {rbacError && (
            <div role="alert" className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-xs text-rose-900">{rbacError}</div>
          )}

          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs border border-slate-200 dark:border-slate-800">
              <thead className="bg-slate-50 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
                <tr>
                  <th className="py-3 px-4 border-r border-slate-200 dark:border-slate-800 font-bold">
                    Permission Scope
                  </th>
                  {rbacMatrix.map((role) => (
                    <th
                      key={role.roleKey}
                      className="py-3 px-3 text-center border-r border-slate-200 dark:border-slate-800"
                    >
                      <div className="font-bold text-slate-900 dark:text-white">{role.name}</div>
                      <div className="text-[10px] text-slate-500 font-normal">{role.description}</div>
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
                {rbacMatrix[0]?.permissions.map((perm) => (
                  <tr key={perm.code} className="hover:bg-slate-50/50 dark:hover:bg-slate-800/40">
                    <td className="py-2.5 px-4 border-r border-slate-200 dark:border-slate-800 font-medium text-slate-800 dark:text-slate-200">
                      <div>{perm.label}</div>
                      <div className="text-[10px] font-mono text-slate-400">{perm.code}</div>
                    </td>
                    {rbacMatrix.map((role) => {
                      const rolePerm = role.permissions.find((p) => p.code === perm.code);
                      const isAllowed = rolePerm?.allowed ?? false;
                      return (
                        <td
                          key={role.roleKey}
                          className="py-2 px-3 text-center border-r border-slate-200 dark:border-slate-800"
                        >
                          <button
                            type="button"
                            onClick={() => handleToggleRbac(role.roleKey, perm.code)}
                            disabled={rbacBusy}
                            className={`w-7 h-7 rounded-md inline-flex items-center justify-center transition-all ${
                              isAllowed
                                ? 'bg-teal-700 text-white shadow-xs'
                                : 'bg-slate-100 dark:bg-slate-800 text-slate-300 dark:text-slate-600 hover:text-slate-500'
                            }`}
                            title={`Toggle ${perm.label} for ${role.name}`}
                          >
                            <Check className={`w-4 h-4 ${isAllowed ? 'opacity-100' : 'opacity-0'}`} />
                          </button>
                        </td>
                      );
                    })}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {roleApi && (
            <div className="border-t border-slate-200 dark:border-slate-800 pt-3">
              <h3 className="text-xs font-bold text-slate-800 dark:text-slate-200 mb-2">Permission change history (server, append-only)</h3>
              {rbacHistory.length === 0 ? (
                <p className="text-xs text-slate-500">No permission changes recorded.</p>
              ) : (
                <ul className="text-xs space-y-1" data-testid="rbac-history">
                  {rbacHistory.map((ev) => (
                    <li key={ev.eventId} className="font-mono text-slate-600 dark:text-slate-300">
                      {ev.occurredAt} · {ev.roleKey} · {ev.permissionCode} → {ev.allowed ? 'allowed' : 'denied'} · {ev.actorId}{ev.reason ? ` · ${ev.reason}` : ''}
                    </li>
                  ))}
                </ul>
              )}
            </div>
          )}
        </div>
      )}

      {/* Price Revision Modal */}
      {editingTariff && (
        <div className="fixed inset-0 z-50 bg-black/50 backdrop-blur-xs flex items-center justify-center p-4">
          <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-300 dark:border-slate-700 p-6 max-w-md w-full shadow-lg space-y-4">
            <h3 className="text-base font-bold text-slate-900 dark:text-white">
              Revise Official Tariff Price
            </h3>
            <p className="text-xs text-slate-600 dark:text-slate-400">
              {editingTariff.name} ({editingTariff.minsanteTariffCode})
            </p>
            <div>
              <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                New Standard Price (XAF)
              </label>
              <input
                type="number"
                value={newTariffPrice}
                onChange={(e) => setNewTariffPrice(parseInt(e.target.value, 10) || 0)}
                className="w-full px-3 py-2 text-sm rounded-lg font-mono font-bold tabular-nums"
              />
            </div>
            <div className="p-3 bg-slate-50 dark:bg-slate-800 rounded-lg text-xs space-y-1 text-slate-600 dark:text-slate-400">
              <p>
                <strong>Accounting Impact:</strong> Price difference will immediately be logged to General Ledger Account{' '}
                <span className="font-mono text-teal-800 dark:text-teal-300 font-semibold">
                  {editingTariff.ledgerAccountCode}
                </span>{' '}
                ({editingTariff.ledgerAccountName}).
              </p>
            </div>
            <div className="flex items-center justify-end gap-2 pt-2">
              <button
                type="button"
                onClick={() => setEditingTariff(null)}
                className="px-3 py-2 text-xs font-medium rounded-lg border border-slate-300 dark:border-slate-700"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleUpdateTariff}
                className="px-4 py-2 text-xs font-semibold rounded-lg bg-teal-800 text-white hover:bg-teal-900"
              >
                Post Revision to Ledger
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Staff Edit / Onboard Modal */}
      {isStaffModalOpen && editingStaff && (
        <div className="fixed inset-0 z-50 bg-black/50 backdrop-blur-xs flex items-center justify-center p-4">
          <form
            onSubmit={handleSaveStaff}
            className="bg-white dark:bg-slate-900 rounded-xl border border-slate-300 dark:border-slate-700 p-6 max-w-xl w-full shadow-lg space-y-4 max-h-[90vh] overflow-y-auto"
          >
            {staffWriteError && (
              <div role="alert" className="p-3 rounded-xl border border-rose-300 bg-rose-50 text-rose-900 text-xs font-bold">{staffWriteError}</div>
            )}
            <h3 className="text-base font-bold text-slate-900 dark:text-white">
              {editingStaff.id ? 'Edit Employee Profile' : 'Onboard New Staff Member'}
            </h3>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
              <div className="sm:col-span-2">
                <label className="block font-semibold mb-1">Full Legal Name *</label>
                <input
                  type="text"
                  required
                  value={editingStaff.fullName}
                  onChange={(e) => setEditingStaff({ ...editingStaff, fullName: e.target.value })}
                  className="w-full px-3 py-2 rounded-lg"
                />
              </div>
              <div>
                <label className="block font-semibold mb-1">Clinical / Admin Role</label>
                <select
                  value={editingStaff.role}
                  onChange={(e) =>
                    setEditingStaff({ ...editingStaff, role: e.target.value as any })
                  }
                  className="w-full px-3 py-2 rounded-lg"
                >
                  <option value="Medical Director">Medical Director</option>
                  <option value="Senior Clinician">Senior Clinician</option>
                  <option value="Triage Nurse">Triage Nurse</option>
                  <option value="Head Pharmacist">Head Pharmacist</option>
                  <option value="Lab Scientist">Lab Scientist</option>
                  <option value="Billing & Cashier">Billing & Cashier</option>
                  <option value="Ward Matron">Ward Matron</option>
                  <option value="Community Agent">Community Agent</option>
                </select>
              </div>
              <div>
                <label className="block font-semibold mb-1">Department</label>
                <select
                  value={editingStaff.department}
                  onChange={(e) =>
                    setEditingStaff({ ...editingStaff, department: e.target.value as any })
                  }
                  className="w-full px-3 py-2 rounded-lg"
                >
                  <option value="Clinical OPD">Clinical OPD</option>
                  <option value="Inpatient IPD">Inpatient IPD</option>
                  <option value="Pharmacy">Pharmacy</option>
                  <option value="Laboratory">Laboratory</option>
                  <option value="Revenue & Administration">Revenue & Administration</option>
                  <option value="Outreach Van">Outreach Van</option>
                </select>
              </div>
              <div>
                <label className="block font-semibold mb-1">Contract Type</label>
                <select
                  value={editingStaff.contractType}
                  onChange={(e) =>
                    setEditingStaff({ ...editingStaff, contractType: e.target.value as any })
                  }
                  className="w-full px-3 py-2 rounded-lg"
                >
                  <option value="Permanent (CDI)">Permanent (CDI)</option>
                  <option value="Fixed-Term (CDD)">Fixed-Term (CDD)</option>
                  <option value="Ministry Civil Servant">Ministry Civil Servant</option>
                  <option value="Community Volunteer">Community Volunteer</option>
                </select>
              </div>
              <div>
                <label className="block font-semibold mb-1">Lifecycle Status</label>
                <select
                  value={editingStaff.status}
                  onChange={(e) =>
                    setEditingStaff({ ...editingStaff, status: e.target.value as any })
                  }
                  className="w-full px-3 py-2 rounded-lg"
                >
                  <option value="active">Active Duty</option>
                  <option value="onboarding">Onboarding</option>
                  <option value="leave">On Leave</option>
                  <option value="appraisal">Appraisal Scheduled</option>
                  <option value="offboarded">Offboarded</option>
                </select>
              </div>
              <div>
                <label className="block font-semibold mb-1">ONMC Medical License #</label>
                <input
                  type="text"
                  value={editingStaff.onmcLicenseNumber}
                  onChange={(e) =>
                    setEditingStaff({ ...editingStaff, onmcLicenseNumber: e.target.value })
                  }
                  className="w-full px-3 py-2 rounded-lg font-mono"
                />
              </div>
              <div>
                <label className="block font-semibold mb-1">License Expiry Date</label>
                <input
                  type="date"
                  value={editingStaff.licenseExpiryDate}
                  onChange={(e) =>
                    setEditingStaff({ ...editingStaff, licenseExpiryDate: e.target.value })
                  }
                  className="w-full px-3 py-2 rounded-lg font-mono"
                />
              </div>
              <div>
                <label className="block font-semibold mb-1">Phone Number</label>
                <input
                  type="tel"
                  value={editingStaff.phone}
                  onChange={(e) => setEditingStaff({ ...editingStaff, phone: e.target.value })}
                  className="w-full px-3 py-2 rounded-lg"
                />
              </div>
              <div>
                <label className="block font-semibold mb-1">Email Address</label>
                <input
                  type="email"
                  value={editingStaff.email}
                  onChange={(e) => setEditingStaff({ ...editingStaff, email: e.target.value })}
                  className="w-full px-3 py-2 rounded-lg"
                />
              </div>
              <div>
                <label className="block font-semibold mb-1">Performance Appraisal (%)</label>
                <input
                  type="number"
                  min="0"
                  max="100"
                  value={editingStaff.lastAppraisalScore || 85}
                  onChange={(e) =>
                    setEditingStaff({
                      ...editingStaff,
                      lastAppraisalScore: parseInt(e.target.value, 10) || 0,
                    })
                  }
                  className="w-full px-3 py-2 rounded-lg tabular-nums font-mono"
                />
              </div>
              <div>
                <label className="block font-semibold mb-1">Leave Balance (Days)</label>
                <input
                  type="number"
                  value={editingStaff.annualLeaveDaysRemaining}
                  onChange={(e) =>
                    setEditingStaff({
                      ...editingStaff,
                      annualLeaveDaysRemaining: parseInt(e.target.value, 10) || 0,
                    })
                  }
                  className="w-full px-3 py-2 rounded-lg tabular-nums font-mono"
                />
              </div>
            </div>
            <div className="flex items-center justify-end gap-2 pt-3 border-t border-slate-200 dark:border-slate-800">
              <button
                type="button"
                onClick={() => setIsStaffModalOpen(false)}
                className="px-3 py-2 text-xs font-medium rounded-lg border border-slate-300 dark:border-slate-700"
              >
                Cancel
              </button>
              <button
                type="submit"
                className="px-4 py-2 text-xs font-semibold rounded-lg bg-teal-800 text-white hover:bg-teal-900"
              >
                Save Staff Record
              </button>
            </div>
          </form>
        </div>
      )}

      {/* TAB 6: WAVE 1 — CAMEROON CNPS PAYROLL, DIPE DECLARATIONS & OFFICIAL PAYSLIPS (MODULE 71 & FORM 2.35) */}
      {activeTab === 'payroll' && payrollApi && payroll.loadError && (
        <div role="alert" className="p-3.5 rounded-xl bg-amber-50 border border-amber-300 text-xs font-semibold text-amber-900">
          Could not load payroll from the server ({payroll.loadError}). Showing the offline copy, which may be out of date.
        </div>
      )}
      {activeTab === 'payroll' && (
        <div className="space-y-6">
          <div className="glass-white p-5 rounded-xl flex flex-col md:flex-row md:items-center justify-between gap-4">
            <div>
              <div className="flex items-center gap-2">
                <span className="px-2 py-0.5 rounded bg-teal-50 dark:bg-teal-950/60 text-teal-800 dark:text-teal-300 border border-teal-200 dark:border-teal-800 text-[10px] font-bold uppercase">
                  Module 71 · Form 2.35 · Report 3.4
                </span>
                <span className="text-xs font-mono text-slate-500">
                  CNPS PVID Cap: 750,000 XAF/month
                </span>
              </div>
              <h2 className="text-lg font-bold text-slate-900 dark:text-white mt-1">
                Cameroon Statutory Payroll, CNPS Social Security & DIPE Declarations
              </h2>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                Employee PVID (4.2%) · Employer CNPS (7.0% Family + 4.2% PVID + 1.75% AT/MP) · IRPP, CAC (10%), CFC (1%), RAV & TDL
              </p>
            </div>
            <button
              onClick={() => { setPayrollError(null); setIsGeneratePayslipOpen(!isGeneratePayslipOpen); }}
              className="px-4 py-2.5 rounded-lg bg-teal-800 hover:bg-teal-900 text-white text-xs font-bold flex items-center gap-2 cursor-pointer"
            >
              <Plus className="w-4 h-4" />
              <span>
                {isGeneratePayslipOpen
                  ? 'Cancel Payslip Generation'
                  : 'Generate Monthly Payslip (Bulletin de Paie)'}
              </span>
            </button>
          </div>

          {/* DIPE Statutory Summary Cards */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            <div className="glass-white p-4 rounded-xl">
              <div className="text-[11px] font-bold uppercase text-slate-500">
                Total Gross Payroll (Salaire Brut)
              </div>
              <div className="text-xl font-bold font-mono text-slate-900 dark:text-white mt-1">
                {payrollSlips
                  .reduce((s, p) => s + p.grossSalaryXaf, 0)
                  .toLocaleString()}{' '}
                XAF
              </div>
              <div className="text-[11px] text-slate-500 mt-1">
                {payrollSlips.length} issued bulletins de paie
              </div>
            </div>
            <div className="glass-white p-4 rounded-xl">
              <div className="text-[11px] font-bold uppercase text-slate-500">
                CNPS Combined (Employee + Employer)
              </div>
              <div className="text-xl font-bold font-mono text-teal-700 dark:text-teal-400 mt-1">
                {payrollSlips
                  .reduce(
                    (s, p) =>
                      s + p.cnpsPvidEmployeeXaf + p.totalEmployerCnpsXaf,
                    0
                  )
                  .toLocaleString()}{' '}
                XAF
              </div>
              <div className="text-[11px] text-slate-500 mt-1">
                4.2% Employee PVID + 12.95% Employer CNPS
              </div>
            </div>
            <div className="glass-white p-4 rounded-xl">
              <div className="text-[11px] font-bold uppercase text-slate-500">
                DGI Taxes (IRPP + CAC + CFC + RAV + TDL)
              </div>
              <div className="text-xl font-bold font-mono text-amber-700 dark:text-amber-400 mt-1">
                {payrollSlips
                  .reduce(
                    (s, p) =>
                      s +
                      p.irppTaxXaf +
                      p.cacSurtaxXaf +
                      p.creditFoncierEmployeeXaf +
                      p.ravTaxXaf +
                      p.tdlTaxXaf,
                    0
                  )
                  .toLocaleString()}{' '}
                XAF
              </div>
              <div className="text-[11px] text-slate-500 mt-1">
                Monthly DIPE Electronic Declaration Ready
              </div>
            </div>
            <div className="glass-white p-4 rounded-xl">
              <div className="text-[11px] font-bold uppercase text-slate-500">
                Net Payable to Staff (Net à Payer)
              </div>
              <div className="text-xl font-bold font-mono text-emerald-700 dark:text-emerald-400 mt-1">
                {payrollSlips
                  .reduce((s, p) => s + p.netPayableXaf, 0)
                  .toLocaleString()}{' '}
                XAF
              </div>
              <div className="text-[11px] text-slate-500 mt-1">
                Disbursed via Bank Wire & Mobile Money
              </div>
            </div>
          </div>

          {isGeneratePayslipOpen && (
            <form
              onSubmit={handleGeneratePayslip}
              className="glass-white p-5 rounded-xl border-teal-300 dark:border-teal-800 space-y-4 text-xs"
            >
              <div className="font-bold text-sm text-slate-900 dark:text-white">
                Compute & Issue Official Cameroon Payslip (Auto-Calculates CNPS & IRPP/CAC/CFC/RAV/TDL)
              </div>
              {payrollError && (
                <div role="alert" className="p-2.5 rounded-lg bg-red-50 border border-red-300 text-red-900 font-bold">{payrollError}</div>
              )}
              {payrollApi && (
                <div className="text-[11px] text-slate-500">API mode: deductions are computed by the server and the CNPS matricule is taken from the staff record.</div>
              )}
              <div className="grid grid-cols-1 md:grid-cols-4 gap-3">
                <div>
                  <label className="block font-semibold mb-1">Staff Member</label>
                  <select
                    value={newPayslipForm.employeeId}
                    onChange={(e) => {
                      const cfg = salaryFor(e.target.value);
                      setNewPayslipForm({
                        ...newPayslipForm,
                        employeeId: e.target.value,
                        baseSalaryXaf: cfg?.baseSalaryXaf ?? 0,
                        onCallAllowanceXaf: cfg?.onCallAllowanceXaf ?? 0,
                        hazardAllowanceXaf: cfg?.clinicalRiskAllowanceXaf ?? 0,
                        housingTransportAllowanceXaf: cfg?.transportHousingAllowanceXaf ?? 0,
                      });
                    }}
                    className="w-full px-3 py-2 rounded-lg"
                  >
                    {(payrollApi && !payroll.loadError ? (payroll.snapshot?.staff ?? []) : staffList).map((s) => (
                      <option key={s.id} value={s.id}>
                        {s.fullName} ({s.role})
                      </option>
                    ))}
                  </select>
                </div>
                <div>
                  <label className="block font-semibold mb-1">Payroll Period</label>
                  <input
                    type="month"
                    value={newPayslipForm.periodMonth}
                    onChange={(e) =>
                      setNewPayslipForm({
                        ...newPayslipForm,
                        periodMonth: e.target.value,
                      })
                    }
                    className="w-full px-3 py-2 rounded-lg font-mono"
                  />
                </div>
                <div>
                  <label className="block font-semibold mb-1">CNPS Matricule</label>
                  <input
                    type="text"
                    value={newPayslipForm.cnpsMatricule}
                    disabled={payrollApi}
                    onChange={(e) =>
                      setNewPayslipForm({
                        ...newPayslipForm,
                        cnpsMatricule: e.target.value,
                      })
                    }
                    className="w-full px-3 py-2 rounded-lg font-mono"
                  />
                </div>
                <div>
                  <label className="block font-semibold mb-1">Base Salary (XAF)</label>
                  <input
                    type="number"
                    aria-label="Base salary"
                    value={newPayslipForm.baseSalaryXaf}
                    onChange={(e) =>
                      setNewPayslipForm({
                        ...newPayslipForm,
                        baseSalaryXaf: Number(e.target.value),
                      })
                    }
                    className="w-full px-3 py-2 rounded-lg font-mono"
                  />
                </div>
              </div>
              <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
                <div>
                  <label className="block font-semibold mb-1">
                    On-Call / Guard Duty Allowance (Prime de Garde XAF)
                  </label>
                  <input
                    type="number"
                    value={newPayslipForm.onCallAllowanceXaf}
                    onChange={(e) =>
                      setNewPayslipForm({
                        ...newPayslipForm,
                        onCallAllowanceXaf: Number(e.target.value),
                      })
                    }
                    className="w-full px-3 py-2 rounded-lg font-mono"
                  />
                </div>
                <div>
                  <label className="block font-semibold mb-1">
                    Clinical Hazard Allowance (Prime de Risque XAF)
                  </label>
                  <input
                    type="number"
                    value={newPayslipForm.hazardAllowanceXaf}
                    onChange={(e) =>
                      setNewPayslipForm({
                        ...newPayslipForm,
                        hazardAllowanceXaf: Number(e.target.value),
                      })
                    }
                    className="w-full px-3 py-2 rounded-lg font-mono"
                  />
                </div>
                <div>
                  <label className="block font-semibold mb-1">
                    Housing & Transport (Logement / Transport XAF)
                  </label>
                  <input
                    type="number"
                    value={newPayslipForm.housingTransportAllowanceXaf}
                    onChange={(e) =>
                      setNewPayslipForm({
                        ...newPayslipForm,
                        housingTransportAllowanceXaf: Number(e.target.value),
                      })
                    }
                    className="w-full px-3 py-2 rounded-lg font-mono"
                  />
                </div>
              </div>
              <div className="flex justify-end gap-2">
                <button
                  type="submit"
                  className="px-4 py-2 rounded-lg bg-teal-800 hover:bg-teal-900 text-white font-bold cursor-pointer"
                >
                  Compute Statutory Deductions & Issue Payslip
                </button>
              </div>
            </form>
          )}

          {/* Payroll Slips Register Table */}
          <div className="glass-white rounded-xl overflow-hidden">
            <div className="p-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between">
              <div className="text-sm font-bold text-slate-900 dark:text-white">
                Monthly DIPE & Payslip Register (Bulletins de Paie)
              </div>
              <span className="text-xs font-mono text-slate-500">
                DIPE Ref: {payrollSlips[0]?.payslipNumber || 'DIPE-CM-2026'}
              </span>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse text-xs">
                <thead>
                  <tr className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-[11px] font-bold uppercase text-slate-500">
                    <th className="py-3 px-4">Employee & CNPS</th>
                    <th className="py-3 px-3">Period</th>
                    <th className="py-3 px-3 text-right">Gross (Brut)</th>
                    <th className="py-3 px-3 text-right">CNPS Emp (4.2%)</th>
                    <th className="py-3 px-3 text-right">IRPP+CAC+CFC+RAV+TDL</th>
                    <th className="py-3 px-3 text-right">CNPS Patronal (12.95%)</th>
                    <th className="py-3 px-3 text-right">Net Payable</th>
                    <th className="py-3 px-4 text-right">Bulletin</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
                  {payrollSlips.map((slip) => {
                    const taxes =
                      slip.irppTaxXaf +
                      slip.cacSurtaxXaf +
                      slip.creditFoncierEmployeeXaf +
                      slip.ravTaxXaf +
                      slip.tdlTaxXaf;
                    return (
                      <tr
                        key={slip.id}
                        className="hover:bg-slate-50/80 dark:hover:bg-slate-800/40"
                      >
                        <td className="py-3 px-4">
                          <div className="font-bold text-slate-900 dark:text-white">
                            {slip.employeeName}
                          </div>
                          <div className="text-[11px] text-slate-500 font-mono">
                            {slip.cnpsMatricule} · {slip.role}
                          </div>
                        </td>
                        <td className="py-3 px-3 font-mono">{slip.periodMonth}</td>
                        <td className="py-3 px-3 text-right font-mono font-semibold">
                          {slip.grossSalaryXaf.toLocaleString()}
                        </td>
                        <td className="py-3 px-3 text-right font-mono text-rose-600 dark:text-rose-400">
                          -{slip.cnpsPvidEmployeeXaf.toLocaleString()}
                        </td>
                        <td className="py-3 px-3 text-right font-mono text-amber-700 dark:text-amber-400">
                          -{taxes.toLocaleString()}
                        </td>
                        <td className="py-3 px-3 text-right font-mono text-slate-600 dark:text-slate-400">
                          {slip.totalEmployerCnpsXaf.toLocaleString()}
                        </td>
                        <td className="py-3 px-3 text-right font-mono font-bold text-emerald-700 dark:text-emerald-400">
                          {slip.netPayableXaf.toLocaleString()} XAF
                        </td>
                        <td className="py-3 px-4 text-right">
                          <button
                            onClick={() => setSelectedPayslipForPrint(slip)}
                            className="px-2.5 py-1.5 rounded-lg bg-slate-100 dark:bg-slate-800 hover:bg-teal-50 dark:hover:bg-teal-950/50 text-teal-800 dark:text-teal-300 font-semibold border border-slate-200 dark:border-slate-700 cursor-pointer"
                          >
                            Bulletin de Paie
                          </button>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>

          {/* Printable Official Payslip Modal (Form 2.35 — Bulletin de Paie) */}
          {selectedPayslipForPrint && (
            <div className="fixed inset-0 z-50 bg-slate-950/60 flex items-center justify-center p-4">
              <div className="bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-xl max-w-2xl w-full p-6 space-y-4 shadow-xl text-xs">
                <div className="flex items-start justify-between border-b border-slate-200 dark:border-slate-800 pb-3">
                  <div>
                    <div className="text-[10px] font-bold uppercase tracking-wider text-teal-700 dark:text-teal-400">
                      République du Cameroun · Form 2.35 · Official Bulletin de Paie
                    </div>
                    <h3 className="text-base font-bold text-slate-900 dark:text-white mt-0.5">
                      {facilityProfile.facilityName} — Bulletin de Paie ({selectedPayslipForPrint.periodMonth})
                    </h3>
                    <p className="text-[11px] text-slate-500 font-mono">
                      Slip #: {selectedPayslipForPrint.payslipNumber} · CNPS Matricule: {selectedPayslipForPrint.cnpsMatricule}
                    </p>
                  </div>
                  <button
                    onClick={() => setSelectedPayslipForPrint(null)}
                    className="px-2.5 py-1 rounded border border-slate-200 dark:border-slate-700 text-slate-500 hover:text-slate-900"
                  >
                    Close
                  </button>
                </div>

                <div className="grid grid-cols-2 gap-3 p-3 rounded-lg bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-800">
                  <div>
                    <span className="text-slate-500 block">Salarié / Employee:</span>
                    <strong className="text-slate-900 dark:text-white text-sm">
                      {selectedPayslipForPrint.employeeName}
                    </strong>
                    <span className="block text-[11px] text-slate-500">
                      {selectedPayslipForPrint.role} · {selectedPayslipForPrint.department}
                    </span>
                  </div>
                  <div className="text-right font-mono">
                    <span className="text-slate-500 block">Slip ID: {selectedPayslipForPrint.id}</span>
                    <span className="text-emerald-700 dark:text-emerald-400 font-bold uppercase">
                      Status: {selectedPayslipForPrint.status}
                    </span>
                  </div>
                </div>

                <table className="w-full border-collapse text-xs">
                  <thead>
                    <tr className="border-b border-slate-200 dark:border-slate-700 text-slate-500 uppercase text-[10px]">
                      <th className="py-2 text-left">Rubrique / Line Item</th>
                      <th className="py-2 text-right">Gains (Earnings XAF)</th>
                      <th className="py-2 text-right">Retenues Salarié (XAF)</th>
                      <th className="py-2 text-right">Charges Patronales (XAF)</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-200 dark:divide-slate-800 font-mono">
                    <tr>
                      <td className="py-2 font-sans">Salaire de Base (Base Salary)</td>
                      <td className="py-2 text-right">{selectedPayslipForPrint.baseSalaryXaf.toLocaleString()}</td>
                      <td className="py-2 text-right">—</td>
                      <td className="py-2 text-right">—</td>
                    </tr>
                    <tr>
                      <td className="py-2 font-sans">Prime de Garde (On-Call Allowance)</td>
                      <td className="py-2 text-right">{selectedPayslipForPrint.onCallAllowanceXaf.toLocaleString()}</td>
                      <td className="py-2 text-right">—</td>
                      <td className="py-2 text-right">—</td>
                    </tr>
                    <tr>
                      <td className="py-2 font-sans">Prime de Risque Clinique (Hazard Allowance)</td>
                      <td className="py-2 text-right">{selectedPayslipForPrint.clinicalRiskAllowanceXaf.toLocaleString()}</td>
                      <td className="py-2 text-right">—</td>
                      <td className="py-2 text-right">—</td>
                    </tr>
                    <tr>
                      <td className="py-2 font-sans">Indemnité Logement & Transport</td>
                      <td className="py-2 text-right">{selectedPayslipForPrint.transportHousingAllowanceXaf.toLocaleString()}</td>
                      <td className="py-2 text-right">—</td>
                      <td className="py-2 text-right">—</td>
                    </tr>
                    <tr className="bg-slate-50 dark:bg-slate-800/40 font-bold">
                      <td className="py-2 font-sans">TOTAL BRUT (Gross Salary)</td>
                      <td className="py-2 text-right">{selectedPayslipForPrint.grossSalaryXaf.toLocaleString()}</td>
                      <td className="py-2 text-right">—</td>
                      <td className="py-2 text-right">—</td>
                    </tr>
                    <tr>
                      <td className="py-2 font-sans">CNPS PVID Pension (4.2% Salarié / 4.2% Employeur, Plafond 750k)</td>
                      <td className="py-2 text-right">—</td>
                      <td className="py-2 text-right text-rose-600">-{selectedPayslipForPrint.cnpsPvidEmployeeXaf.toLocaleString()}</td>
                      <td className="py-2 text-right">{selectedPayslipForPrint.cnpsPvidEmployerXaf.toLocaleString()}</td>
                    </tr>
                    <tr>
                      <td className="py-2 font-sans">CNPS Prestations Familiales (7.0%) & Accidents du Travail (1.75%)</td>
                      <td className="py-2 text-right">—</td>
                      <td className="py-2 text-right">—</td>
                      <td className="py-2 text-right">
                        {(selectedPayslipForPrint.cnpsFamilyAllowanceEmployerXaf + selectedPayslipForPrint.cnpsWorkInjuryEmployerXaf).toLocaleString()}
                      </td>
                    </tr>
                    <tr>
                      <td className="py-2 font-sans">IRPP (Impôt sur le Revenu) + CAC (10% Centimes Additionnels)</td>
                      <td className="py-2 text-right">—</td>
                      <td className="py-2 text-right text-rose-600">
                        -{(selectedPayslipForPrint.irppTaxXaf + selectedPayslipForPrint.cacSurtaxXaf).toLocaleString()}
                      </td>
                      <td className="py-2 text-right">—</td>
                    </tr>
                    <tr>
                      <td className="py-2 font-sans">Crédit Foncier (CFC 1%) + Redevance Audio-Visuelle (RAV) + TDL</td>
                      <td className="py-2 text-right">—</td>
                      <td className="py-2 text-right text-rose-600">
                        -{(selectedPayslipForPrint.creditFoncierEmployeeXaf + selectedPayslipForPrint.ravTaxXaf + selectedPayslipForPrint.tdlTaxXaf).toLocaleString()}
                      </td>
                      <td className="py-2 text-right">—</td>
                    </tr>
                  </tbody>
                </table>

                <div className="p-3.5 rounded-xl bg-emerald-50 dark:bg-emerald-950/50 border border-emerald-300 dark:border-emerald-800 flex items-center justify-between">
                  <span className="font-bold text-emerald-900 dark:text-emerald-200 uppercase">
                    NET À PAYER (Net Salary Disbursed)
                  </span>
                  <span className="text-lg font-bold font-mono text-emerald-800 dark:text-emerald-300">
                    {selectedPayslipForPrint.netPayableXaf.toLocaleString()} FCFA (XAF)
                  </span>
                </div>
              </div>
            </div>
          )}
        </div>
      )}
    </div>
  );
};
