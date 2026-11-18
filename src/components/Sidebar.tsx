/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Navigation Sidebar (Desktop Pinned + Mobile/Tablet Slide-Over Drawer)
 * Developed by Opes Health Systems
 */

import { wpT } from '../i18n/wiringScreens';
import React from 'react';
import {
  ClipboardList,
  Stethoscope,
  Users,
  CalendarCheck,
  PackageCheck,
  FileBarChart2,
  Bed,
  Wallet,
  MessageSquare,
  TestTube2,
  BellRing,
  Video,
  Settings,
  ShieldCheck,
  Network,
  LayoutGrid,
  FileText,
  Activity,
  Compass,
  X,
  Building2,
  Smartphone,
  Globe2,
  Pill,
  Coins,
} from 'lucide-react';
import { Language, AppRole } from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useApiFlag } from '../api/apiFlags';
import { useEnabledRegisterModules } from '../api/useRegisterModules';
import { useEnabledStandardsModules } from '../api/useStandardsModules';
import { standardsT } from '../i18n/standardsScreens';
import { useEnabledClinicalModules } from '../api/useClinicalModules';
import { clinicalModuleName, clinT } from '../i18n/clinicalScreens';
import { registerModuleName, regT } from '../i18n/registerScreens';
import { prT } from '../i18n/pricingScreens';
import { wfT } from '../i18n/workflowScreens.ts';

interface SidebarProps {
  currentTab: string;
  onSelectTab: (tab: string) => void;
  language: Language;
  role: AppRole;
  isOpenMobile?: boolean;
  onCloseMobile?: () => void;
}

export const Sidebar: React.FC<SidebarProps> = ({
  currentTab,
  onSelectTab,
  language,
  role,
  isOpenMobile = false,
  onCloseMobile,
}) => {
  const t = translations[language];
  const queuedConsultsCount = offlineDb
    .getRemoteConsults()
    .filter((r) => r.status === 'queued' || r.status === 'active').length;

  const opsOn = useApiFlag('hospital_operations'); // paperless workflow desks (D730): visible only when the tenant flag is ON
  const revenueOn = useApiFlag('revenue_cycle');
  const clinicalOn = useApiFlag('outpatient_clinical');
  const ordersOn = useApiFlag('orders_medication');
  const wp = wpT(language);
  const clinicalModules = useEnabledClinicalModules(role); // patient-bound clinical form screens (D800): only ON modules whose records this role may read
  const standardsModules = useEnabledStandardsModules(); // generic standards-assessment screen: listed only when at least one pack module's flag is ON
  const registerModules = useEnabledRegisterModules(); // generic register screens (D780): only modules whose api.<module> flag is ON
  const baseMenu =
    role === 'clinician'
      ? [
          {
            section: 'Clinical',
            items: [
              { id: 'facility', label: 'Facility Overview', icon: LayoutGrid },
              { id: 'mobile', label: 'Field Mobile App', icon: Smartphone },
              { id: 'triage', label: t.navTriage || 'Triage', icon: ClipboardList },
              { id: 'intake', label: 'Clinical Intake', icon: Activity },
              { id: 'consult', label: t.navConsult || 'Consultation', icon: Stethoscope },
              { id: 'directory', label: 'Patient Directory', icon: Users },
              { id: 'followups', label: t.navFollowUps || 'Follow-Up Care', icon: CalendarCheck },
              { id: 'telehealth', label: 'Remote Consult', icon: Video, badge: queuedConsultsCount },
              { id: 'ipd', label: 'Ward / IPD', icon: Bed },
              { id: 'clinics', label: 'Specialized Programs', icon: LayoutGrid },
            ],
          },
          {
            section: 'Diagnostics',
            items: [
              { id: 'lab', label: 'Lab & Radiology', icon: TestTube2 },
              { id: 'pharmacy', label: 'Pharmacy Store', icon: PackageCheck },
            ],
          },
          {
            section: 'Operations & Management',
            items: [
              { id: 'pharmacy-data-engine', label: 'Data Engine & Licensing', icon: Pill },
              { id: 'platform-admin', label: 'SaaS Platform Admin', icon: Globe2 },
              { id: 'admin-hub', label: 'Admin & Facility Hub', icon: Building2 },
              { id: 'scheduling', label: 'Resource Planner', icon: CalendarCheck },
              { id: 'insurance', label: 'Insurance Verify', icon: ShieldCheck },
              { id: 'comm', label: 'Internal Messaging', icon: MessageSquare },
              { id: 'billing', label: 'Revenue & Billing', icon: Wallet },
              { id: 'reports', label: 'Outreach Reports', icon: FileBarChart2 },
              { id: 'alerts', label: 'Public Health Alerts', icon: BellRing },
            ],
          },
          {
            section: 'System & Audit',
            items: [
              { id: 'acute-java-hub', label: 'Acute Care & Java 15-Domain (#6,17,19-24)', icon: Activity },
              { id: 'platform-multipliers', label: 'Form Builder & Rules (#90-92)', icon: FileText },
              { id: 'payroll', label: 'CNPS Payroll & DIPE (#71)', icon: Wallet },
              { id: 'audsaas', label: 'SaaS Launch Auditor', icon: Compass },
              { id: 'templates', label: 'Document Templates', icon: FileText },
              { id: 'gateway', label: 'Interop Gateway', icon: Network },
              { id: 'sync', label: 'PostgreSQL Sync', icon: ShieldCheck },
            ],
          },
        ]
      : role === 'admin'
      ? [
          {
            section: 'Facility Administration',
            items: [
              { id: 'acute-java-hub', label: 'Acute Care & Java 15-Domain (#6,17,19-24)', icon: Activity },
              { id: 'pharmacy-data-engine', label: 'Data Engine & Licensing', icon: Pill },
              { id: 'platform-admin', label: 'SaaS Platform Admin', icon: Globe2 },
              { id: 'prices-setup', label: prT(language)('Prices and setup'), icon: Coins },
              { id: 'approvals', label: language === 'fr' ? 'Approbations' : 'Approvals', icon: ShieldCheck },
              { id: 'salaries-setup', label: language === 'fr' ? 'Salaires' : 'Salaries', icon: Wallet },
              { id: 'api-access', label: 'API Keys & Webhooks', icon: Network },
              { id: 'go-live', label: 'Go-live Status', icon: Network },
              { id: 'deid-exports', label: 'Research De-identified Exports', icon: Network },
              { id: 'data-import', label: 'Legacy Data Import', icon: Network },
              { id: 'user-memberships', label: 'User Memberships', icon: Users },
              { id: 'sync-review', label: 'Sync Review Queue', icon: ShieldCheck },
              { id: 'admin-hub', label: 'Admin & Facility Hub', icon: Building2 },
              { id: 'platform-multipliers', label: 'Form Builder & Rules (#90-92)', icon: FileText },
              { id: 'payroll', label: 'CNPS Payroll & DIPE (#71)', icon: Wallet },
              { id: 'facility', label: 'Facility Command Center', icon: LayoutGrid },
              { id: 'mobile', label: 'Mobile Outreach App', icon: Smartphone },
              { id: 'audsaas', label: 'SaaS EMR Launch Plan', icon: Compass },
              { id: 'billing', label: 'Revenue & MoMo Hub', icon: Wallet },
              { id: 'telehealth', label: 'Remote Consult Gateway', icon: Video, badge: queuedConsultsCount },
              { id: 'lab', label: 'Laboratory Diagnostics', icon: TestTube2 },
              { id: 'pharmacy', label: 'Pharmacy Inventory', icon: PackageCheck },
              { id: 'ipd', label: 'Inpatient Wards (IPD)', icon: Bed },
              { id: 'reports', label: 'Operational Reports', icon: FileBarChart2 },
              { id: 'directory', label: 'Patient Registry (MPI)', icon: Users },
              { id: 'scheduling', label: 'Hospital Resources', icon: CalendarCheck },
              { id: 'insurance', label: 'Insurance Registry', icon: ShieldCheck },
              { id: 'alerts', label: 'Public Health Alerts', icon: BellRing },
              { id: 'gateway', label: 'Interop Gateway', icon: Network },
              { id: 'system', label: 'System Settings', icon: Settings },
              { id: 'sync', label: 'Sync Manager', icon: ShieldCheck },
            ],
          },
        ]
      : role === 'saas_admin'
      ? [
          {
            section: 'Platform Headquarters',
            items: [
              { id: 'pharmacy-data-engine', label: 'Data Engine & Licensing', icon: Pill },
              { id: 'platform-admin', label: 'SaaS Platform HQ', icon: Globe2 },
              { id: 'api-access', label: 'API Keys & Webhooks', icon: Network },
              { id: 'go-live', label: 'Go-live Status', icon: Network },
              { id: 'deid-exports', label: 'Research De-identified Exports', icon: Network },
              { id: 'data-import', label: 'Legacy Data Import', icon: Network },
              { id: 'user-memberships', label: 'User Memberships', icon: Users },
              { id: 'sync-review', label: 'Sync Review Queue', icon: ShieldCheck },
              { id: 'tenant-onboarding', label: 'Tenant Onboarding', icon: Globe2 },
              { id: 'approvals', label: language === 'fr' ? 'Approbations' : 'Approvals', icon: ShieldCheck },
              { id: 'platform-pricing', label: language === 'fr' ? 'Tarification plateforme' : 'Platform pricing', icon: Coins },
              { id: 'facility', label: 'Active Facility EMR', icon: LayoutGrid },
              { id: 'admin-hub', label: 'Facility Admin & Tariffs', icon: Building2 },
              { id: 'mobile', label: 'Mobile App Simulator', icon: Smartphone },
              { id: 'audsaas', label: 'Launch & Tenant Auditor', icon: Compass },
              { id: 'billing', label: 'MRR & Revenue Hub', icon: Wallet },
              { id: 'gateway', label: 'Interop & API Gateway', icon: Network },
              { id: 'system', label: 'Global Audit Logs', icon: Settings },
              { id: 'sync', label: 'Central Sync Cluster', icon: ShieldCheck },
            ],
          },
        ]
      : [];

  const w = wfT(language);
  const workflowItems = [
    ...(opsOn && (role === 'clinician' || role === 'admin') ? [
      { id: 'desk-triage', label: w('Triage desk'), icon: ClipboardList },
      { id: 'desk-doctor', label: w('Doctor desk'), icon: Stethoscope },
      { id: 'desk-pharmacy', label: w('Pharmacy desk'), icon: PackageCheck },
      { id: 'desk-lab', label: w('Laboratory desk'), icon: TestTube2 },
      { id: 'desk-imaging', label: w('Imaging desk'), icon: Activity },
      { id: 'desk-admission', label: w('Admission desk'), icon: Bed },
      { id: 'desk-cashier', label: w('Cashier desk'), icon: Wallet },
    ] : []),
    ...(revenueOn && (role === 'clinician' || role === 'admin') ? [{ id: 'catalogue', label: w('Clinic catalogue'), icon: Coins }] : []),
  ];
  const staff = role === 'clinician' || role === 'admin';
  const wiringItems = [
    ...(staff && (revenueOn || ordersOn) ? [{ id: 'approvals-inbox', label: wp('Approvals inbox'), icon: ClipboardList }] : []),
    ...(revenueOn && staff ? [{ id: 'money-controls', label: wp('Money controls'), icon: Coins }] : []),
    ...(clinicalOn && staff ? [{ id: 'scheduling-desk', label: wp('Appointments, queue and referrals'), icon: ClipboardList }] : []),
    ...(ordersOn && staff ? [{ id: 'ordering-desk', label: wp('Orders and medication reconciliation'), icon: PackageCheck }] : []),
    ...(staff ? [{ id: 'rule-policies', label: wp('Rule policies'), icon: Settings }] : []),
  ];
  const regLang = language === 'fr' ? 'fr' : 'en';
  const moreItems = role === 'patient' ? [] : registerModules
    .map((m) => ({ id: `reg-${m.module}`, label: registerModuleName(m.module, regLang), icon: ClipboardList }))
    .concat(standardsModules.length ? [{ id: 'standards', label: standardsT(regLang)('Standards assessments'), icon: ClipboardList }] : [])
    .sort((a, b) => a.label.localeCompare(b.label, regLang));
  const clinicalItems = role === 'patient' ? [] : clinicalModules
    .map((m) => ({ id: `clin-${m.module}`, label: clinicalModuleName(m.module, regLang), icon: Stethoscope, n: m.number }))
    .sort((a, b) => a.n - b.n);
  const allWorkflow = [...workflowItems, ...wiringItems];
  const withWorkflow = allWorkflow.length ? [...baseMenu, { section: w('Clinic workflow'), items: allWorkflow }] : baseMenu;
  const withClinical = clinicalItems.length ? [...withWorkflow, { section: clinT(regLang)('Clinical modules'), items: clinicalItems }] : withWorkflow;
  const menuItems = moreItems.length ? [...withClinical, { section: regT(regLang)('More modules'), items: moreItems }] : withClinical;

  if (role === 'patient') return null;

  const handleSelect = (id: string) => {
    onSelectTab(id);
    if (onCloseMobile) onCloseMobile();
  };

  const renderNavContent = () => (
    <>
      <div className="flex-1 py-5 px-3.5 space-y-6">
        {menuItems.map((section, idx) => (
          <div key={idx} className="space-y-1.5">
            <h3 className="px-3 text-[11px] font-bold text-slate-400 dark:text-slate-500 uppercase tracking-wider">
              {section.section}
            </h3>
            <div className="space-y-0.5">
              {section.items.map((item) => {
                const isActive = currentTab === item.id;
                return (
                  <button
                    key={item.id}
                    onClick={() => handleSelect(item.id)}
                    className={`w-full flex items-center gap-3 px-3 py-2.5 rounded-xl text-xs font-semibold transition-colors cursor-pointer ${
                      isActive
                        ? 'bg-teal-700 dark:bg-teal-600 text-white'
                        : 'text-slate-600 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800 hover:text-slate-900 dark:hover:text-white'
                    }`}
                  >
                    <item.icon className="w-4 h-4 shrink-0" />
                    <span className="truncate">{item.label}</span>
                    {typeof (item as any).badge === 'number' && (item as any).badge > 0 && (
                      <span
                        className={`ml-auto text-[10px] font-mono px-1.5 py-0.5 rounded font-bold ${
                          isActive
                            ? 'bg-white text-teal-900'
                            : 'bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300'
                        }`}
                      >
                        {(item as any).badge}
                      </span>
                    )}
                  </button>
                );
              })}
            </div>
          </div>
        ))}
      </div>

      <div className="p-4 border-t border-slate-200 dark:border-slate-800">
        <div className="bg-slate-50 dark:bg-slate-800/60 rounded-xl p-3.5 flex items-center gap-3 border border-slate-200/70 dark:border-slate-800">
          <div className="w-8 h-8 rounded-lg bg-teal-700 dark:bg-teal-600 flex items-center justify-center text-white shrink-0">
            <ShieldCheck className="w-4 h-4" />
          </div>
          <div className="flex-1 min-w-0">
            <p className="text-xs font-bold text-slate-900 dark:text-white truncate">
              All 12 Phases Certified
            </p>
            <p className="text-[11px] text-slate-500 dark:text-slate-400 truncate">
              25/25 Modules · Offline SQLite
            </p>
          </div>
        </div>
      </div>
    </>
  );

  return (
    <>
      {/* Desktop Pinned Sidebar (>= 1024px) */}
      <aside className="no-print hidden lg:flex flex-col w-64 bg-white dark:bg-slate-900 border-r border-slate-200 dark:border-slate-800 h-[calc(100vh-4rem)] sticky top-16 overflow-y-auto shrink-0 transition-colors">
        {renderNavContent()}
      </aside>

      {/* Mobile & Tablet Slide-Over Drawer (< 1024px) */}
      {isOpenMobile && (
        <div className="no-print lg:hidden fixed inset-0 z-50 flex">
          <div
            className="fixed inset-0 bg-slate-950/60 backdrop-blur-xs"
            onClick={onCloseMobile}
          />
          <aside className="relative z-10 flex flex-col w-72 max-w-[85vw] bg-white dark:bg-slate-900 border-r border-slate-200 dark:border-slate-800 h-full overflow-y-auto shadow-xl">
            <div className="px-4 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between sticky top-0 bg-white dark:bg-slate-900 z-10">
              <span className="text-xs font-bold uppercase tracking-wider text-slate-900 dark:text-white">
                EMR Module Navigation
              </span>
              <button
                onClick={onCloseMobile}
                className="p-2 rounded-lg text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
                aria-label="Close navigation menu"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            {renderNavContent()}
          </aside>
        </div>
      )}
    </>
  );
};
