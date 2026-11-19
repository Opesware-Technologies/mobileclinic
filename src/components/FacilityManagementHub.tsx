/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Hospital administration: staff, payroll, prices and ledger, roles and permissions, hospital details and first setup.
 * Opened from several menu entries; `initialTab` chooses the starting view. Built on the UI kit (docs/UI_STYLE_GUIDE.md).
 */

import React, { useState, useMemo, useId } from 'react';
import { Plus, Check } from 'lucide-react';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls, type BadgeTone } from './ui';
import { Page, Panel, Segmented, StatGrid, StatTile, Toolbar } from './ui/page';
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list';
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

// ---- Presentation helpers (no data access) ----
const inputCls = `${controlCls} min-h-10`;
const selCls = 'border border-slate-300 bg-white text-slate-900 max-w-full';
const sentence = (s: unknown): string => {
  const t = String(s ?? '').replace(/_/g, ' ').trim().toLowerCase();
  return t ? t.charAt(0).toUpperCase() + t.slice(1) : '—';
};
const has = (q: string, ...parts: unknown[]): boolean => {
  const needle = q.trim().toLowerCase();
  return !needle || parts.filter(Boolean).join(' ').toLowerCase().includes(needle);
};
const staffTone = (s: string): BadgeTone => (s === 'active' ? 'ok' : s === 'appraisal' ? 'warn' : s === 'onboarding' ? 'info' : 'neutral');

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
    <dd className="text-sm font-medium text-slate-900 break-words tabular-nums">{value}</dd>
    {hint ? <dd className="text-xs text-slate-500 break-words">{hint}</dd> : null}
  </div>
);
const noticeCls = { warn: 'bg-amber-50 border-amber-200 text-amber-900', danger: 'bg-red-50 border-red-200 text-red-900', ok: 'bg-emerald-50 border-emerald-200 text-emerald-900' };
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

interface FacilityManagementHubProps {
  language: Language;
  onDataMutated?: () => void;
  initialTab?: 'settings' | 'onboarding' | 'hr' | 'payroll' | 'pricing' | 'rbac';
}

export const FacilityManagementHub: React.FC<FacilityManagementHubProps> = ({
  language,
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

  // Payroll and payslips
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
    setSaveSuccessMsg(language === 'fr' ? 'Fiche de l’hôpital enregistrée' : 'Hospital details saved');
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
      if (remoteRoles.loadError) { setRbacError('Roles could not be loaded from the server; changes are disabled until they reload.'); return; }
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


  // ---- Presentation only below: labels, list filters and pagination. Counts and totals always come from the full lists. ----
  const L = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const barLang = language === 'fr' ? 'fr' : 'en';
  const num = (n: number) => (n || 0).toLocaleString();
  const xaf = (n: number) => `${num(n)} XAF`;
  const staffStatusLabel = (s: string) => ({
    active: L('Active', 'Actif'), onboarding: L('Starting', 'En intégration'), leave: L('On leave', 'En congé'),
    appraisal: L('Appraisal due', 'Évaluation à faire'), offboarded: L('Left', 'Parti'),
  } as Record<string, string>)[s] ?? sentence(s);
  const STAFF_STATUSES = ['active', 'onboarding', 'leave', 'appraisal', 'offboarded'];
  const DEPARTMENTS = ['Clinical OPD', 'Inpatient IPD', 'Pharmacy', 'Laboratory', 'Revenue & Administration', 'Outreach Van'];

  const [staffQuery, setStaffQuery] = useState('');
  const [slipQuery, setSlipQuery] = useState('');
  const [tariffQuery, setTariffQuery] = useState('');
  const [tariffCategory, setTariffCategory] = useState('all');
  const [journalQuery, setJournalQuery] = useState('');
  const [permQuery, setPermQuery] = useState('');
  const staffQ = useDebouncedValue(staffQuery);
  const slipQ = useDebouncedValue(slipQuery);
  const tariffQ = useDebouncedValue(tariffQuery);
  const journalQ = useDebouncedValue(journalQuery);
  const permQ = useDebouncedValue(permQuery);

  const staffRows = useMemo(
    () => filteredStaff.filter((s) => has(staffQ, s.fullName, s.employeeNumber, s.phone, s.role, s.department)),
    [filteredStaff, staffQ],
  );
  const slipRows = useMemo(
    () => payrollSlips.filter((s) => has(slipQ, s.employeeName, s.cnpsMatricule, s.role, s.periodMonth)),
    [payrollSlips, slipQ],
  );
  const tariffCategories = useMemo(() => Array.from(new Set(tariffs.map((t) => t.category))).sort(), [tariffs]);
  const tariffRows = useMemo(
    () => tariffs.filter((t) => (tariffCategory === 'all' || t.category === tariffCategory) && has(tariffQ, t.name, t.minsanteTariffCode, t.category)),
    [tariffs, tariffQ, tariffCategory],
  );
  const journalRows = useMemo(
    () => journal.filter((j) => has(journalQ, j.voucherNumber, j.description, j.accountDebitName, j.accountCreditName, j.recordedBy)),
    [journal, journalQ],
  );
  const permRows = useMemo(
    () => (rbacMatrix[0]?.permissions ?? []).filter((p) => has(permQ, p.label)),
    [rbacMatrix, permQ],
  );

  const pgStaff = usePagination(staffRows, { pageSize: 20, resetKey: `${staffQ}|${staffFilter}|${staffDepartmentFilter}` });
  const pgSlips = usePagination(slipRows, { pageSize: 20, resetKey: slipQ });
  const pgTariffs = usePagination(tariffRows, { pageSize: 20, resetKey: `${tariffQ}|${tariffCategory}` });
  const pgJournal = usePagination(journalRows, { pageSize: 20, resetKey: journalQ });
  const pgHistory = usePagination(rbacHistory, { pageSize: 20 });

  const slipTaxes = (p: PayrollSlipRecord) => p.irppTaxXaf + p.cacSurtaxXaf + p.creditFoncierEmployeeXaf + p.ravTaxXaf + p.tdlTaxXaf;
  const totalGross = payrollSlips.reduce((s, p) => s + p.grossSalaryXaf, 0);
  const totalCnps = payrollSlips.reduce((s, p) => s + p.cnpsPvidEmployeeXaf + p.totalEmployerCnpsXaf, 0);
  const totalTaxes = payrollSlips.reduce((s, p) => s + slipTaxes(p), 0);
  const totalNet = payrollSlips.reduce((s, p) => s + p.netPayableXaf, 0);

  const openNewStaff = () => {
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
  };

  const viewOptions: Array<{ value: typeof activeTab; label: string; count?: number }> = [
    { value: 'hr', label: L('Staff', 'Personnel'), count: staffList.length },
    { value: 'payroll', label: L('Payroll', 'Paie') },
    { value: 'pricing', label: L('Prices', 'Tarifs') },
    { value: 'rbac', label: L('Roles and permissions', 'Rôles et droits') },
    { value: 'settings', label: L('Hospital details', 'Fiche de l’hôpital') },
    { value: 'onboarding', label: L('Setup', 'Mise en route') },
  ];
  const setupSteps = [L('Registration', 'Enregistrement'), L('Departments', 'Services'), L('Prices', 'Tarifs'), L('Director and contacts', 'Direction et contacts'), L('Finish', 'Terminer')];
  const text = (value: string, set: (v: string) => void, extra: React.InputHTMLAttributes<HTMLInputElement> = {}) =>
    (p: Record<string, unknown>) => <input type="text" {...p} {...extra} value={value} onChange={(e) => set(e.target.value)} className={inputCls} />;
  const profile = (patch: Partial<FacilityAccountProfile>) => setFacilityProfile({ ...facilityProfile, ...patch });
  const setup = (patch: Partial<typeof onboardingForm>) => setOnboardingForm({ ...onboardingForm, ...patch });
  const slip = selectedPayslipForPrint;

  return (
    <Page lang={barLang}>
      <PageHeader
        title={L('Hospital administration', 'Administration de l’hôpital')}
        subtitle={[facilityProfile.facilityName, [facilityProfile.healthDistrict, facilityProfile.region].filter(Boolean).join(', ')].filter(Boolean).join(' · ')}
        actions={
          activeTab === 'hr' ? (
            <Button onClick={openNewStaff}><Plus className="w-4 h-4" aria-hidden="true" /> {L('Add staff member', 'Ajouter un agent')}</Button>
          ) : activeTab === 'payroll' ? (
            <Button tone={isGeneratePayslipOpen ? 'plain' : 'primary'} onClick={() => { setPayrollError(null); setIsGeneratePayslipOpen(!isGeneratePayslipOpen); }}>
              {isGeneratePayslipOpen ? L('Cancel', 'Annuler') : <><Plus className="w-4 h-4" aria-hidden="true" /> {L('New payslip', 'Nouveau bulletin')}</>}
            </Button>
          ) : undefined
        }
      />

      <StatGrid className="xl:grid-cols-4">
        <StatTile label={L('Staff', 'Personnel')} value={staffList.length} />
        <StatTile label={L('Beds', 'Lits')} value={facilityProfile.totalBedCapacity} />
        <StatTile label={L('Payslips issued', 'Bulletins émis')} value={payrollSlips.length} />
        <StatTile label={L('Net pay', 'Net à payer')} value={num(totalNet)} hint="XAF" />
      </StatGrid>

      <Segmented value={activeTab} onChange={setActiveTab} options={viewOptions} label={L('Administration views', 'Vues d’administration')} />

      {/* Staff */}
      {activeTab === 'hr' && staffReadError && (
        <Notice tone="warn" role="alert">
          {L('Could not load staff from the server', 'Impossible de charger le personnel depuis le serveur')}: {staffReadError}. {L('Showing the copy saved on this device.', 'Affichage de la copie enregistrée sur cet appareil.')}
        </Notice>
      )}
      {activeTab === 'hr' && (
        <Panel title={L('Staff', 'Personnel')}>
          <Toolbar>
            <SearchInput value={staffQuery} onChange={setStaffQuery} label={L('Search staff', 'Rechercher un agent')} />
            <select aria-label={L('Status', 'Statut')} value={staffFilter} onChange={(e) => setStaffFilter(e.target.value as any)} className={selCls}>
              <option value="all">{L('All statuses', 'Tous les statuts')}</option>
              {STAFF_STATUSES.map((s) => <option key={s} value={s}>{staffStatusLabel(s)}</option>)}
            </select>
            <select aria-label={L('Department', 'Service')} value={staffDepartmentFilter} onChange={(e) => setStaffDepartmentFilter(e.target.value)} className={selCls}>
              <option value="all">{L('All departments', 'Tous les services')}</option>
              {DEPARTMENTS.map((d) => <option key={d} value={d}>{d}</option>)}
            </select>
          </Toolbar>
          {staffRows.length === 0 ? (
            <EmptyState
              title={L('No staff member matches these filters.', 'Aucun agent ne correspond à ces filtres.')}
              action={<Button tone="plain" onClick={() => { setStaffQuery(''); setStaffFilter('all'); setStaffDepartmentFilter('all'); }}>{L('Clear filters', 'Effacer les filtres')}</Button>}
            />
          ) : (
            <Table label={L('Staff', 'Personnel')}>
              <thead>
                <tr>
                  <th scope="col">{L('Employee', 'Agent')}</th>
                  <th scope="col">{L('Role', 'Fonction')}</th>
                  <th scope="col">{L('Contract', 'Contrat')}</th>
                  <th scope="col">{L('Licence', 'Licence')}</th>
                  <th scope="col" className="text-right">{L('Appraisal', 'Évaluation')}</th>
                  <th scope="col" className="text-right">{L('Leave left', 'Congés restants')}</th>
                  <th scope="col">{L('Status', 'Statut')}</th>
                  <th scope="col" className="text-right">{L('Actions', 'Actions')}</th>
                </tr>
              </thead>
              <tbody>
                {pgStaff.pageItems.map((emp) => (
                  <tr key={emp.id} className="h-11">
                    <td><Two a={emp.fullName} b={[emp.employeeNumber, emp.phone].filter(Boolean).join(' · ')} /></td>
                    <td><Two a={emp.role} b={emp.department} /></td>
                    <td className="text-slate-700 whitespace-nowrap">{emp.contractType}</td>
                    <td><Two a={emp.onmcLicenseNumber || '—'} b={emp.licenseExpiryDate ? `${L('Expires', 'Expire le')} ${emp.licenseExpiryDate}` : undefined} /></td>
                    <td className="text-right tabular-nums">
                      {emp.lastAppraisalScore
                        ? <span className={emp.lastAppraisalScore >= 80 ? 'text-emerald-700' : emp.lastAppraisalScore >= 65 ? 'text-amber-700' : 'text-red-700'}>{emp.lastAppraisalScore}%</span>
                        : <span className="text-slate-500">—</span>}
                    </td>
                    <td className="text-right tabular-nums whitespace-nowrap">{emp.annualLeaveDaysRemaining} {L('days', 'jours')}</td>
                    <td><Badge tone={staffTone(emp.status)}>{staffStatusLabel(emp.status)}</Badge></td>
                    <td className="text-right">
                      <Button size="sm" tone="plain" aria-label={`${L('Edit', 'Modifier')} ${emp.fullName}`} onClick={() => { setEditingStaff(emp); setIsStaffModalOpen(true); }}>{L('Edit', 'Modifier')}</Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
          <Pagination {...pgStaff.bar} language={barLang} />
        </Panel>
      )}

      {/* Payroll */}
      {activeTab === 'payroll' && payrollApi && payroll.loadError && (
        <Notice tone="warn" role="alert">
          {L('Could not load payroll from the server', 'Impossible de charger la paie depuis le serveur')} ({payroll.loadError}). {L('Showing the copy saved on this device, which may be out of date.', 'Affichage de la copie enregistrée sur cet appareil, peut-être périmée.')}
        </Notice>
      )}
      {activeTab === 'payroll' && isGeneratePayslipOpen && (
        <Panel title={L('Payslip details', 'Détails du bulletin')}>
          <form onSubmit={handleGeneratePayslip} className="grid gap-4">
            {payrollError && <Notice tone="danger" role="alert">{payrollError}</Notice>}
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
              <FormField label={L('Staff member', 'Agent')}>
                {(p) => (
                  <select
                    {...p}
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
                    className={inputCls}
                  >
                    {(payrollApi && !payroll.loadError ? (payroll.snapshot?.staff ?? []) : staffList).map((s) => (
                      <option key={s.id} value={s.id}>{s.fullName} ({s.role})</option>
                    ))}
                  </select>
                )}
              </FormField>
              <FormField label={L('Month', 'Mois')}>
                {(p) => <input {...p} type="month" value={newPayslipForm.periodMonth} onChange={(e) => setNewPayslipForm({ ...newPayslipForm, periodMonth: e.target.value })} className={inputCls} />}
              </FormField>
              <FormField label={L('CNPS number', 'Matricule CNPS')} hint={payrollApi ? L('Taken from the staff record.', 'Repris de la fiche de l’agent.') : undefined}>
                {(p) => <input {...p} type="text" value={newPayslipForm.cnpsMatricule} disabled={payrollApi} onChange={(e) => setNewPayslipForm({ ...newPayslipForm, cnpsMatricule: e.target.value })} className={inputCls} />}
              </FormField>
              <FormField label={L('Base salary (XAF)', 'Salaire de base (XAF)')}>
                {(p) => <input {...p} type="number" aria-label="Base salary" value={newPayslipForm.baseSalaryXaf} onChange={(e) => setNewPayslipForm({ ...newPayslipForm, baseSalaryXaf: Number(e.target.value) })} className={`${inputCls} tabular-nums`} />}
              </FormField>
              <FormField label={L('On-call allowance (XAF)', 'Prime de garde (XAF)')}>
                {(p) => <input {...p} type="number" value={newPayslipForm.onCallAllowanceXaf} onChange={(e) => setNewPayslipForm({ ...newPayslipForm, onCallAllowanceXaf: Number(e.target.value) })} className={`${inputCls} tabular-nums`} />}
              </FormField>
              <FormField label={L('Risk allowance (XAF)', 'Prime de risque (XAF)')}>
                {(p) => <input {...p} type="number" value={newPayslipForm.hazardAllowanceXaf} onChange={(e) => setNewPayslipForm({ ...newPayslipForm, hazardAllowanceXaf: Number(e.target.value) })} className={`${inputCls} tabular-nums`} />}
              </FormField>
              <FormField label={L('Housing and transport (XAF)', 'Logement et transport (XAF)')}>
                {(p) => <input {...p} type="number" value={newPayslipForm.housingTransportAllowanceXaf} onChange={(e) => setNewPayslipForm({ ...newPayslipForm, housingTransportAllowanceXaf: Number(e.target.value) })} className={`${inputCls} tabular-nums`} />}
              </FormField>
            </div>
            <div className="flex justify-end"><Button type="submit">{L('Create payslip', 'Créer le bulletin')}</Button></div>
          </form>
        </Panel>
      )}
      {activeTab === 'payroll' && (
        <Panel title={L('Payslips', 'Bulletins de paie')}>
          <dl className="grid grid-cols-2 lg:grid-cols-4 gap-x-6 gap-y-4 pb-4 mb-4 border-b border-slate-200/70">
            <Fact label={L('Gross pay', 'Salaire brut')} value={xaf(totalGross)} />
            <Fact label={L('CNPS, employee and employer', 'CNPS, salarié et employeur')} value={xaf(totalCnps)} />
            <Fact label={L('Taxes', 'Impôts')} value={xaf(totalTaxes)} />
            <Fact label={L('Net pay', 'Net à payer')} value={xaf(totalNet)} />
          </dl>
          <Toolbar>
            <SearchInput value={slipQuery} onChange={setSlipQuery} label={L('Search payslips', 'Rechercher un bulletin')} />
          </Toolbar>
          {slipRows.length === 0 ? (
            <EmptyState
              title={payrollSlips.length === 0 ? L('No payslips yet.', 'Aucun bulletin pour le moment.') : L('No payslip matches this search.', 'Aucun bulletin ne correspond à cette recherche.')}
              action={payrollSlips.length === 0 ? undefined : <Button tone="plain" onClick={() => setSlipQuery('')}>{L('Clear search', 'Effacer la recherche')}</Button>}
            />
          ) : (
            <Table label={L('Payslips', 'Bulletins de paie')}>
              <thead>
                <tr>
                  <th scope="col">{L('Employee', 'Agent')}</th>
                  <th scope="col">{L('Month', 'Mois')}</th>
                  <th scope="col" className="text-right">{L('Gross', 'Brut')}</th>
                  <th scope="col" className="text-right">{L('CNPS, employee', 'CNPS salarié')}</th>
                  <th scope="col" className="text-right">{L('Taxes', 'Impôts')}</th>
                  <th scope="col" className="text-right">{L('CNPS, employer', 'CNPS employeur')}</th>
                  <th scope="col" className="text-right">{L('Net pay', 'Net à payer')}</th>
                  <th scope="col" className="text-right">{L('Actions', 'Actions')}</th>
                </tr>
              </thead>
              <tbody>
                {pgSlips.pageItems.map((s) => (
                  <tr key={s.id} className="h-11">
                    <td><Two a={s.employeeName} b={[s.cnpsMatricule, s.role].filter(Boolean).join(' · ')} /></td>
                    <td className="tabular-nums whitespace-nowrap text-slate-700">{s.periodMonth}</td>
                    <td className="text-right tabular-nums">{s.grossSalaryXaf.toLocaleString()}</td>
                    <td className="text-right tabular-nums text-slate-700">-{s.cnpsPvidEmployeeXaf.toLocaleString()}</td>
                    <td className="text-right tabular-nums text-slate-700">-{slipTaxes(s).toLocaleString()}</td>
                    <td className="text-right tabular-nums text-slate-700">{s.totalEmployerCnpsXaf.toLocaleString()}</td>
                    <td className="text-right tabular-nums font-semibold text-slate-900 whitespace-nowrap">{s.netPayableXaf.toLocaleString()} XAF</td>
                    <td className="text-right">
                      <Button size="sm" tone="plain" aria-label={`${L('View payslip of', 'Voir le bulletin de')} ${s.employeeName}`} onClick={() => setSelectedPayslipForPrint(s)}>{L('View', 'Voir')}</Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
          <Pagination {...pgSlips.bar} language={barLang} />
        </Panel>
      )}

      {/* Prices */}
      {activeTab === 'pricing' && (
        <>
          <Panel title={L('Prices', 'Tarifs')}>
            <Toolbar>
              <SearchInput value={tariffQuery} onChange={setTariffQuery} label={L('Search prices', 'Rechercher un tarif')} />
              <select aria-label={L('Category', 'Catégorie')} value={tariffCategory} onChange={(e) => setTariffCategory(e.target.value)} className={selCls}>
                <option value="all">{L('All categories', 'Toutes les catégories')}</option>
                {tariffCategories.map((c) => <option key={c} value={c}>{sentence(c)}</option>)}
              </select>
            </Toolbar>
            {tariffRows.length === 0 ? (
              <EmptyState
                title={tariffs.length === 0 ? L('No prices set yet.', 'Aucun tarif défini.') : L('No price matches these filters.', 'Aucun tarif ne correspond à ces filtres.')}
                action={tariffs.length === 0 ? undefined : <Button tone="plain" onClick={() => { setTariffQuery(''); setTariffCategory('all'); }}>{L('Clear filters', 'Effacer les filtres')}</Button>}
              />
            ) : (
              <Table label={L('Prices', 'Tarifs')}>
                <thead>
                  <tr>
                    <th scope="col">{L('Service', 'Prestation')}</th>
                    <th scope="col">{L('Category', 'Catégorie')}</th>
                    <th scope="col" className="text-right">{L('Price', 'Prix')}</th>
                    <th scope="col" className="text-right">{L('CNPS share', 'Part CNPS')}</th>
                    <th scope="col" className="text-right">{L('Subsidised price', 'Prix subventionné')}</th>
                    <th scope="col">{L('Ledger account', 'Compte comptable')}</th>
                    <th scope="col" className="text-right">{L('Actions', 'Actions')}</th>
                  </tr>
                </thead>
                <tbody>
                  {pgTariffs.pageItems.map((tariff) => (
                    <tr key={tariff.id} className="h-11">
                      <td><Two a={tariff.name} b={tariff.minsanteTariffCode} /></td>
                      <td className="text-slate-700">{sentence(tariff.category)}</td>
                      <td className="text-right tabular-nums font-semibold text-slate-900 whitespace-nowrap">{xaf(tariff.standardPriceXaf)}</td>
                      <td className="text-right tabular-nums text-slate-700">{tariff.cnpsCoPayPercentage}%</td>
                      <td className="text-right tabular-nums text-slate-700 whitespace-nowrap">{xaf(tariff.subsidizedPriceXaf)}</td>
                      <td><Two a={tariff.ledgerAccountName} b={tariff.ledgerAccountCode} /></td>
                      <td className="text-right">
                        <Button size="sm" tone="plain" aria-label={`${L('Change price of', 'Modifier le prix de')} ${tariff.name}`} onClick={() => { setEditingTariff(tariff); setNewTariffPrice(tariff.standardPriceXaf); }}>{L('Change price', 'Modifier le prix')}</Button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            )}
            <Pagination {...pgTariffs.bar} language={barLang} />
          </Panel>

          <Panel title={L('Ledger entries', 'Écritures comptables')}>
            <Toolbar>
              <SearchInput value={journalQuery} onChange={setJournalQuery} label={L('Search ledger entries', 'Rechercher une écriture')} />
            </Toolbar>
            {journalRows.length === 0 ? (
              <EmptyState
                title={journal.length === 0 ? L('No ledger entries yet.', 'Aucune écriture pour le moment.') : L('No entry matches this search.', 'Aucune écriture ne correspond à cette recherche.')}
                action={journal.length === 0 ? undefined : <Button tone="plain" onClick={() => setJournalQuery('')}>{L('Clear search', 'Effacer la recherche')}</Button>}
              />
            ) : (
              <Table label={L('Ledger entries', 'Écritures comptables')}>
                <thead>
                  <tr>
                    <th scope="col">{L('Entry', 'Écriture')}</th>
                    <th scope="col">{L('Description', 'Libellé')}</th>
                    <th scope="col">{L('Debit', 'Débit')}</th>
                    <th scope="col">{L('Credit', 'Crédit')}</th>
                    <th scope="col" className="text-right">{L('Amount', 'Montant')}</th>
                    <th scope="col">{L('Recorded by', 'Saisi par')}</th>
                  </tr>
                </thead>
                <tbody>
                  {pgJournal.pageItems.map((jrn) => (
                    <tr key={jrn.id} className="h-11">
                      <td><Two a={jrn.voucherNumber} b={jrn.entryDate.split('T')[0]} /></td>
                      <td className="max-w-xs"><div className="truncate text-slate-700">{jrn.description}</div></td>
                      <td><Two a={jrn.accountDebitName} b={jrn.accountDebitCode} /></td>
                      <td><Two a={jrn.accountCreditName} b={jrn.accountCreditCode} /></td>
                      <td className="text-right tabular-nums font-semibold text-slate-900 whitespace-nowrap">{xaf(jrn.amountXaf)}</td>
                      <td className="text-slate-700">{jrn.recordedBy}</td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            )}
            <Pagination {...pgJournal.bar} language={barLang} />
          </Panel>
        </>
      )}

      {/* Roles and permissions */}
      {activeTab === 'rbac' && (
        <Panel title={L('Roles and permissions', 'Rôles et droits')}>
          <div className="grid gap-3 empty:hidden mb-4">
            {remoteRoles.loadError && (
              <Notice tone="warn" role="alert">
                {L('Roles could not be loaded from the server', 'Impossible de charger les rôles depuis le serveur')} ({remoteRoles.loadError}). {L('Showing the copy saved on this device; it cannot be changed.', 'Affichage de la copie enregistrée sur cet appareil ; elle ne peut pas être modifiée.')}
              </Notice>
            )}
            {rbacError && <Notice tone="danger" role="alert">{rbacError}</Notice>}
          </div>
          <Toolbar>
            <SearchInput value={permQuery} onChange={setPermQuery} label={L('Search permissions', 'Rechercher un droit')} />
          </Toolbar>
          {permRows.length === 0 ? (
            <EmptyState
              title={L('No permission matches this search.', 'Aucun droit ne correspond à cette recherche.')}
              action={<Button tone="plain" onClick={() => setPermQuery('')}>{L('Clear search', 'Effacer la recherche')}</Button>}
            />
          ) : (
            <Table label={L('Roles and permissions', 'Rôles et droits')}>
              <thead>
                <tr>
                  <th scope="col">{L('Permission', 'Droit')}</th>
                  {rbacMatrix.map((role) => (
                    <th key={role.roleKey} scope="col" className="text-center align-top min-w-28">
                      <div>{role.name}</div>
                      <div className="text-xs text-slate-500 font-normal">{role.description}</div>
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {permRows.map((perm) => (
                  <tr key={perm.code}>
                    <td><Two a={perm.label} b={perm.code} /></td>
                    {rbacMatrix.map((role) => {
                      const isAllowed = role.permissions.find((p) => p.code === perm.code)?.allowed ?? false;
                      return (
                        <td key={role.roleKey} className="text-center">
                          <button
                            type="button"
                            onClick={() => handleToggleRbac(role.roleKey, perm.code)}
                            disabled={rbacBusy}
                            aria-pressed={isAllowed}
                            title={`Toggle ${perm.label} for ${role.name}`}
                            className={`w-10 h-10 rounded-lg inline-flex items-center justify-center border transition-colors cursor-pointer disabled:opacity-60 disabled:cursor-not-allowed ${
                              isAllowed ? 'bg-teal-700 border-teal-700 text-white' : 'bg-white border-slate-300 text-transparent hover:border-slate-400'
                            }`}
                          >
                            <Check className="w-4 h-4" aria-hidden="true" />
                          </button>
                        </td>
                      );
                    })}
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
          {roleApi && (
            <div className="mt-4 pt-4 border-t border-slate-200/70">
              <h3 className="text-sm font-semibold text-slate-900 mb-3">{L('Change history', 'Historique des modifications')}</h3>
              {rbacHistory.length === 0 ? (
                <p className="text-sm text-slate-500">{L('No permission changes recorded.', 'Aucune modification de droit enregistrée.')}</p>
              ) : (
                <div data-testid="rbac-history">
                  <Table label={L('Change history', 'Historique des modifications')}>
                    <thead>
                      <tr>
                        <th scope="col">{L('When', 'Quand')}</th>
                        <th scope="col">{L('Role', 'Rôle')}</th>
                        <th scope="col">{L('Permission', 'Droit')}</th>
                        <th scope="col">{L('Change', 'Modification')}</th>
                        <th scope="col">{L('Changed by', 'Modifié par')}</th>
                      </tr>
                    </thead>
                    <tbody>
                      {pgHistory.pageItems.map((ev) => (
                        <tr key={ev.eventId} className="h-11">
                          <td className="tabular-nums whitespace-nowrap text-slate-700">{String(ev.occurredAt).replace('T', ' ').slice(0, 16)}</td>
                          <td className="text-slate-900">{ev.roleKey}</td>
                          <td className="text-slate-700">{ev.permissionCode}</td>
                          <td><Badge tone={ev.allowed ? 'ok' : 'neutral'}>{ev.allowed ? L('Allowed', 'Autorisé') : L('Denied', 'Refusé')}</Badge></td>
                          <td><Two a={ev.actorId} b={ev.reason || undefined} /></td>
                        </tr>
                      ))}
                    </tbody>
                  </Table>
                  <Pagination {...pgHistory.bar} language={barLang} />
                </div>
              )}
            </div>
          )}
        </Panel>
      )}

      {/* Hospital details */}
      {activeTab === 'settings' && (
        <Panel title={L('Hospital details', 'Fiche de l’hôpital')}>
          <form onSubmit={handleSaveFacilityProfile} className="grid gap-4">
            {saveSuccessMsg && <Notice tone="ok" role="status">{saveSuccessMsg}</Notice>}
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              <FormField label={L('Hospital name', 'Nom de l’hôpital')} required>{text(facilityProfile.facilityName, (v) => profile({ facilityName: v }), { required: true })}</FormField>
              <FormField label={L('Legal entity', 'Entité juridique')} required>{text(facilityProfile.legalEntityName, (v) => profile({ legalEntityName: v }), { required: true })}</FormField>
              <FormField label={L('Ministry code', 'Code du ministère')} required>{text(facilityProfile.minSanteCode, (v) => profile({ minSanteCode: v }), { required: true })}</FormField>
              <FormField label={L('Category', 'Catégorie')}>
                {(p) => (
                  <select {...p} value={facilityProfile.facilityCategory} onChange={(e) => profile({ facilityCategory: e.target.value as FacilityAccountProfile['facilityCategory'] })} className={inputCls}>
                    <option value="District Hospital">{L('District hospital', 'Hôpital de district')}</option>
                    <option value="Sub-Divisional Hospital (CMA)">{L('Sub-divisional hospital (CMA)', 'Centre médical d’arrondissement (CMA)')}</option>
                    <option value="Integrated Health Centre (CSI)">{L('Integrated health centre (CSI)', 'Centre de santé intégré (CSI)')}</option>
                    <option value="Mobile Outreach Van">{L('Mobile clinic', 'Unité médicale mobile')}</option>
                  </select>
                )}
              </FormField>
              <FormField label={L('Health district', 'District de santé')}>{text(facilityProfile.healthDistrict, (v) => profile({ healthDistrict: v }))}</FormField>
              <FormField label={L('Region', 'Région')}>{text(facilityProfile.region, (v) => profile({ region: v }))}</FormField>
              <div className="sm:col-span-2 lg:col-span-3">
                <FormField label={L('Address', 'Adresse')}>{text(facilityProfile.physicalAddress, (v) => profile({ physicalAddress: v }))}</FormField>
              </div>
            </div>
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 pt-4 border-t border-slate-200/70">
              <FormField label={L('Opening hours', 'Horaires d’ouverture')}>{text(facilityProfile.operatingHours, (v) => profile({ operatingHours: v }))}</FormField>
              <FormField label={L('Emergency phone', 'Téléphone d’urgence')}>{text(facilityProfile.emergencyHotline, (v) => profile({ emergencyHotline: v }))}</FormField>
              <FormField label={L('Beds', 'Lits')}>
                {(p) => <input {...p} type="number" value={facilityProfile.totalBedCapacity} onChange={(e) => profile({ totalBedCapacity: parseInt(e.target.value, 10) || 0 })} className={`${inputCls} tabular-nums`} />}
              </FormField>
              <FormField label={L('Medical director', 'Médecin directeur')}>{text(facilityProfile.directorName, (v) => profile({ directorName: v }))}</FormField>
              <FormField label={L('Director phone', 'Téléphone du directeur')}>{text(facilityProfile.directorPhone, (v) => profile({ directorPhone: v }))}</FormField>
              <FormField label={L('Ambulances', 'Ambulances')}>
                {(p) => <input {...p} type="number" value={facilityProfile.activeAmbulances} onChange={(e) => profile({ activeAmbulances: parseInt(e.target.value, 10) || 0 })} className={`${inputCls} tabular-nums`} />}
              </FormField>
            </div>
            <dl className="grid grid-cols-2 lg:grid-cols-4 gap-x-6 gap-y-4 pt-4 border-t border-slate-200/70">
              <Fact label={L('Operating licence', 'Licence d’exploitation')} value={facilityProfile.licenseNumber || '—'} />
              <Fact label={L('Licence valid until', 'Licence valable jusqu’au')} value={facilityProfile.licenseValidUntil || '—'} />
              <Fact label={L('DHIS2 unit', 'Unité DHIS2')} value={facilityProfile.dhis2OrgUnitCode || '—'} />
              <Fact label={L('Currency', 'Devise')} value={facilityProfile.currency} />
              <Fact label={L('Sync interval', 'Intervalle de synchronisation')} value={facilityProfile.syncIntervalMinutes ? `${facilityProfile.syncIntervalMinutes} min` : '—'} />
              <Fact label={L('Record ID', 'Identifiant')} value={facilityProfile.id || '—'} />
            </dl>
            <div className="flex justify-end"><Button type="submit">{L('Save changes', 'Enregistrer')}</Button></div>
          </form>
        </Panel>
      )}

      {/* Setup */}
      {activeTab === 'onboarding' && (
        <Panel title={L('Setup', 'Mise en route')}>
          {onboardingCompleted ? (
            <EmptyState
              title={L('Setup complete', 'Mise en route terminée')}
              body={`${onboardingForm.facilityName} ${L('is ready to use.', 'est prêt à être utilisé.')}`}
              action={<Button onClick={() => { setOnboardingCompleted(false); setOnboardingStep(1); setActiveTab('settings'); }}>{L('Go to hospital details', 'Voir la fiche de l’hôpital')}</Button>}
            />
          ) : (
            <div className="grid gap-4 max-w-3xl">
              <div>
                <p className="text-sm text-slate-600">{L('Step', 'Étape')} {onboardingStep} {L('of', 'sur')} 5 · {setupSteps[onboardingStep - 1]}</p>
                <ol className="mt-2 grid grid-cols-2 sm:grid-cols-5 gap-2">
                  {setupSteps.map((label, i) => {
                    const n = i + 1;
                    const state = onboardingStep > n ? 'done' : onboardingStep === n ? 'current' : 'todo';
                    return (
                      <li key={label} aria-current={state === 'current' ? 'step' : undefined}
                        className={`flex items-center gap-1.5 rounded-lg border px-2 py-1.5 text-xs ${state === 'done' ? 'border-teal-200 bg-teal-50 text-teal-800' : state === 'current' ? 'border-teal-700 bg-white text-slate-900 font-semibold' : 'border-slate-200 bg-white text-slate-500'}`}>
                        {state === 'done' ? <Check className="w-3.5 h-3.5 shrink-0" aria-hidden="true" /> : <span className="tabular-nums">{n}.</span>}
                        <span className="truncate">{label}</span>
                      </li>
                    );
                  })}
                </ol>
              </div>

              {onboardingStep === 1 && (
                <div className="grid gap-4 sm:grid-cols-2">
                  <FormField label={L('Hospital name', 'Nom de l’hôpital')} required>{text(onboardingForm.facilityName, (v) => setup({ facilityName: v }))}</FormField>
                  <FormField label={L('Ministry code', 'Code du ministère')} required>{text(onboardingForm.minSanteCode, (v) => setup({ minSanteCode: v }), { placeholder: 'MIN-LT-2026-402' })}</FormField>
                  <FormField label={L('Region', 'Région')}>
                    {(p) => (
                      <select {...p} value={onboardingForm.region} onChange={(e) => setup({ region: e.target.value })} className={inputCls}>
                        {['Centre', 'Littoral', 'West', 'North West', 'South West', 'North', 'Far North', 'Adamawa', 'East', 'South'].map((r) => <option key={r} value={r}>{r}</option>)}
                      </select>
                    )}
                  </FormField>
                  <FormField label={L('Health district', 'District de santé')}>{text(onboardingForm.healthDistrict, (v) => setup({ healthDistrict: v }))}</FormField>
                </div>
              )}

              {onboardingStep === 2 && (
                <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2">
                  {['General OPD', 'Triage & Emergency', 'Maternity & Labor Ward', 'Pediatric Ward', 'Clinical Laboratory', 'Pharmacy Store', 'Minor Surgery Theatre', 'Immunization & EPI', 'Mobile Outreach Van'].map((dept) => {
                    const isSelected = onboardingForm.departments.includes(dept);
                    return (
                      <button
                        key={dept}
                        type="button"
                        aria-pressed={isSelected}
                        onClick={() => setup({ departments: isSelected ? onboardingForm.departments.filter((d) => d !== dept) : [...onboardingForm.departments, dept] })}
                        className={`min-h-10 px-3 text-left text-sm rounded-lg border bg-white flex items-center justify-between gap-2 cursor-pointer ${
                          isSelected ? 'border-teal-700 text-slate-900 font-medium' : 'border-slate-300 text-slate-700 hover:bg-slate-50'
                        }`}
                      >
                        <span>{dept}</span>
                        {isSelected ? <Check className="w-4 h-4 text-teal-700 shrink-0" aria-hidden="true" /> : null}
                      </button>
                    );
                  })}
                </div>
              )}

              {onboardingStep === 3 && (
                <p className="text-sm text-slate-700">
                  {L('No prices are set yet. Set them under Prices once setup is finished.', 'Aucun tarif n’est encore défini. Définissez-les dans Tarifs une fois la mise en route terminée.')}
                </p>
              )}

              {onboardingStep === 4 && (
                <div className="grid gap-4 sm:grid-cols-2">
                  <FormField label={L('Medical director', 'Médecin directeur')} required>{text(onboardingForm.directorName, (v) => setup({ directorName: v }))}</FormField>
                  <FormField label={L('Director phone', 'Téléphone du directeur')} required>{text(onboardingForm.directorPhone, (v) => setup({ directorPhone: v }), { placeholder: '+237 677 000 000' })}</FormField>
                  <FormField label={L('Emergency phone', 'Téléphone d’urgence')}>{text(onboardingForm.emergencyHotline, (v) => setup({ emergencyHotline: v }), { placeholder: '+237 222 000 112' })}</FormField>
                  <FormField label={L('Beds', 'Lits')}>
                    {(p) => <input {...p} type="number" value={onboardingForm.bedCount} onChange={(e) => setup({ bedCount: parseInt(e.target.value, 10) || 0 })} className={`${inputCls} tabular-nums`} />}
                  </FormField>
                </div>
              )}

              {onboardingStep === 5 && (
                <p className="text-sm text-slate-700">
                  {L('Finishing saves these details and marks the hospital as ready to use.', 'Terminer enregistre ces informations et marque l’hôpital comme prêt à être utilisé.')}
                </p>
              )}

              <div className="flex flex-wrap justify-end gap-2 pt-4 border-t border-slate-200/70">
                <Button tone="plain" disabled={onboardingStep === 1} onClick={() => setOnboardingStep((s) => s - 1)}>{L('Back', 'Retour')}</Button>
                {onboardingStep < 5
                  ? <Button onClick={() => setOnboardingStep((s) => s + 1)}>{L('Next', 'Suivant')}</Button>
                  : <Button onClick={handleCompleteOnboarding}>{L('Finish setup', 'Terminer la mise en route')}</Button>}
              </div>
            </div>
          )}
        </Panel>
      )}

      {/* ---- Dialogs ---- */}
      {editingTariff && (
        <Modal
          title={L('Change price', 'Modifier le prix')}
          footer={
            <>
              <Button tone="plain" onClick={() => setEditingTariff(null)}>{L('Cancel', 'Annuler')}</Button>
              <Button onClick={handleUpdateTariff}>{L('Save price', 'Enregistrer le prix')}</Button>
            </>
          }
        >
          <p className="text-sm text-slate-700">{editingTariff.name} ({editingTariff.minsanteTariffCode})</p>
          <FormField
            label={L('New price (XAF)', 'Nouveau prix (XAF)')}
            hint={`${L('The change is recorded in the ledger account', 'La modification est inscrite au compte')} ${editingTariff.ledgerAccountCode} (${editingTariff.ledgerAccountName}).`}
          >
            {(p) => <input {...p} type="number" value={newTariffPrice} onChange={(e) => setNewTariffPrice(parseInt(e.target.value, 10) || 0)} className={`${inputCls} tabular-nums`} />}
          </FormField>
        </Modal>
      )}

      {isStaffModalOpen && editingStaff && (
        <Modal
          wide
          title={editingStaff.id ? L('Edit staff member', 'Modifier l’agent') : L('New staff member', 'Nouvel agent')}
          onSubmit={handleSaveStaff}
          footer={
            <>
              <Button tone="plain" onClick={() => setIsStaffModalOpen(false)}>{L('Cancel', 'Annuler')}</Button>
              <Button type="submit">{L('Save', 'Enregistrer')}</Button>
            </>
          }
        >
          {staffWriteError && <Notice tone="danger" role="alert">{staffWriteError}</Notice>}
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="sm:col-span-2">
              <FormField label={L('Full name', 'Nom complet')} required>
                {(p) => <input {...p} type="text" required value={editingStaff.fullName} onChange={(e) => setEditingStaff({ ...editingStaff, fullName: e.target.value })} className={inputCls} />}
              </FormField>
            </div>
            <FormField label={L('Role', 'Fonction')}>
              {(p) => (
                <select {...p} value={editingStaff.role} onChange={(e) => setEditingStaff({ ...editingStaff, role: e.target.value as any })} className={inputCls}>
                  {['Medical Director', 'Senior Clinician', 'Triage Nurse', 'Head Pharmacist', 'Lab Scientist', 'Billing & Cashier', 'Ward Matron', 'Community Agent'].map((r) => <option key={r} value={r}>{r}</option>)}
                </select>
              )}
            </FormField>
            <FormField label={L('Department', 'Service')}>
              {(p) => (
                <select {...p} value={editingStaff.department} onChange={(e) => setEditingStaff({ ...editingStaff, department: e.target.value as any })} className={inputCls}>
                  {DEPARTMENTS.map((d) => <option key={d} value={d}>{d}</option>)}
                </select>
              )}
            </FormField>
            <FormField label={L('Contract', 'Contrat')}>
              {(p) => (
                <select {...p} value={editingStaff.contractType} onChange={(e) => setEditingStaff({ ...editingStaff, contractType: e.target.value as any })} className={inputCls}>
                  {['Permanent (CDI)', 'Fixed-Term (CDD)', 'Ministry Civil Servant', 'Community Volunteer'].map((c) => <option key={c} value={c}>{c}</option>)}
                </select>
              )}
            </FormField>
            <FormField label={L('Status', 'Statut')}>
              {(p) => (
                <select {...p} value={editingStaff.status} onChange={(e) => setEditingStaff({ ...editingStaff, status: e.target.value as any })} className={inputCls}>
                  {STAFF_STATUSES.map((s) => <option key={s} value={s}>{staffStatusLabel(s)}</option>)}
                </select>
              )}
            </FormField>
            <FormField label={L('Licence number', 'Numéro de licence')}>
              {(p) => <input {...p} type="text" value={editingStaff.onmcLicenseNumber} onChange={(e) => setEditingStaff({ ...editingStaff, onmcLicenseNumber: e.target.value })} className={inputCls} />}
            </FormField>
            <FormField label={L('Licence expires', 'Expiration de la licence')}>
              {(p) => <input {...p} type="date" value={editingStaff.licenseExpiryDate} onChange={(e) => setEditingStaff({ ...editingStaff, licenseExpiryDate: e.target.value })} className={inputCls} />}
            </FormField>
            <FormField label={L('Phone', 'Téléphone')}>
              {(p) => <input {...p} type="tel" value={editingStaff.phone} onChange={(e) => setEditingStaff({ ...editingStaff, phone: e.target.value })} className={inputCls} />}
            </FormField>
            <FormField label={L('Email', 'E-mail')}>
              {(p) => <input {...p} type="email" value={editingStaff.email} onChange={(e) => setEditingStaff({ ...editingStaff, email: e.target.value })} className={inputCls} />}
            </FormField>
            <FormField label={L('Appraisal (%)', 'Évaluation (%)')}>
              {(p) => <input {...p} type="number" min="0" max="100" value={editingStaff.lastAppraisalScore || 85} onChange={(e) => setEditingStaff({ ...editingStaff, lastAppraisalScore: parseInt(e.target.value, 10) || 0 })} className={`${inputCls} tabular-nums`} />}
            </FormField>
            <FormField label={L('Leave left (days)', 'Congés restants (jours)')}>
              {(p) => <input {...p} type="number" value={editingStaff.annualLeaveDaysRemaining} onChange={(e) => setEditingStaff({ ...editingStaff, annualLeaveDaysRemaining: parseInt(e.target.value, 10) || 0 })} className={`${inputCls} tabular-nums`} />}
            </FormField>
          </div>
        </Modal>
      )}

      {activeTab === 'payroll' && slip && (
        <Modal
          wide
          title={`${L('Payslip', 'Bulletin de paie')} · ${slip.periodMonth}`}
          footer={<Button tone="plain" onClick={() => setSelectedPayslipForPrint(null)}>{L('Close', 'Fermer')}</Button>}
        >
          <dl className="grid grid-cols-1 sm:grid-cols-2 gap-x-6 gap-y-4">
            <Fact label={L('Employee', 'Agent')} value={slip.employeeName} hint={[slip.role, slip.department].filter(Boolean).join(' · ') || undefined} />
            <Fact label={L('Employer', 'Employeur')} value={facilityProfile.facilityName} />
            <Fact label={L('Payslip number', 'Numéro du bulletin')} value={slip.payslipNumber} hint={slip.cnpsMatricule ? `CNPS ${slip.cnpsMatricule}` : undefined} />
            <Fact label={L('Status', 'Statut')} value={sentence(slip.status)} hint={`ID ${slip.id}`} />
          </dl>
          <Table label={L('Payslip lines', 'Lignes du bulletin')}>
            <thead>
              <tr>
                <th scope="col">{L('Line', 'Rubrique')}</th>
                <th scope="col" className="text-right">{L('Earnings', 'Gains')}</th>
                <th scope="col" className="text-right">{L('Employee deductions', 'Retenues salarié')}</th>
                <th scope="col" className="text-right">{L('Employer charges', 'Charges patronales')}</th>
              </tr>
            </thead>
            <tbody className="[&_td:not(:first-child)]:text-right [&_td:not(:first-child)]:tabular-nums">
              <tr><td>{L('Base salary', 'Salaire de base')}</td><td>{slip.baseSalaryXaf.toLocaleString()}</td><td>—</td><td>—</td></tr>
              <tr><td>{L('On-call allowance', 'Prime de garde')}</td><td>{slip.onCallAllowanceXaf.toLocaleString()}</td><td>—</td><td>—</td></tr>
              <tr><td>{L('Risk allowance', 'Prime de risque')}</td><td>{slip.clinicalRiskAllowanceXaf.toLocaleString()}</td><td>—</td><td>—</td></tr>
              <tr><td>{L('Housing and transport', 'Logement et transport')}</td><td>{slip.transportHousingAllowanceXaf.toLocaleString()}</td><td>—</td><td>—</td></tr>
              <tr className="font-semibold"><td>{L('Gross pay', 'Salaire brut')}</td><td>{slip.grossSalaryXaf.toLocaleString()}</td><td>—</td><td>—</td></tr>
              <tr><td>{L('CNPS pension (4.2% each)', 'CNPS pension (4,2 % chacun)')}</td><td>—</td><td>-{slip.cnpsPvidEmployeeXaf.toLocaleString()}</td><td>{slip.cnpsPvidEmployerXaf.toLocaleString()}</td></tr>
              <tr><td>{L('CNPS family (7%) and work injury (1.75%)', 'CNPS prestations familiales (7 %) et accidents du travail (1,75 %)')}</td><td>—</td><td>—</td><td>{(slip.cnpsFamilyAllowanceEmployerXaf + slip.cnpsWorkInjuryEmployerXaf).toLocaleString()}</td></tr>
              <tr><td>{L('Income tax (IRPP) and CAC', 'Impôt sur le revenu (IRPP) et CAC')}</td><td>—</td><td>-{(slip.irppTaxXaf + slip.cacSurtaxXaf).toLocaleString()}</td><td>—</td></tr>
              <tr><td>{L('Crédit foncier, RAV and TDL', 'Crédit foncier, RAV et TDL')}</td><td>—</td><td>-{(slip.creditFoncierEmployeeXaf + slip.ravTaxXaf + slip.tdlTaxXaf).toLocaleString()}</td><td>—</td></tr>
            </tbody>
          </Table>
          <p className="flex flex-wrap items-center justify-between gap-2 pt-3 border-t border-slate-200/70">
            <span className="text-sm font-semibold text-slate-900">{L('Net pay', 'Net à payer')}</span>
            <span className="text-lg font-semibold tabular-nums text-slate-900">{slip.netPayableXaf.toLocaleString()} XAF</span>
          </p>
        </Modal>
      )}
    </Page>
  );
};
