/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic — Field Health Platform
 * Developed by Opes Health Systems
 */

import React, { useState, useEffect } from 'react';
import {
  ClipboardList,
  Stethoscope,
  CalendarCheck,
  PackageCheck,
  FileBarChart2,
  Heart,
  Database,
  CloudOff,
  CloudUpload,
} from 'lucide-react';
import { Language, AppRole, ClinicalEncounter } from './types/index.ts';
import { translations } from './i18n/translations.ts';
import { offlineDb } from './db/offlineSqlEngine.ts';
import { TopBar } from './components/TopBar.tsx';
import { TriageStation } from './components/TriageStation.tsx';
import { DoctorConsultation } from './components/DoctorConsultation.tsx';
import { FollowUpTracker } from './components/FollowUpTracker.tsx';
import { PharmacyInventory } from './components/PharmacyInventory.tsx';
import { PatientPortal } from './components/PatientPortal.tsx';
import { OutreachReports } from './components/OutreachReports.tsx';
import { EncounterSlipModal } from './components/EncounterSlipModal.tsx';
import { SyncQueueDashboard } from './components/SyncQueueDashboard.tsx';
import { PatientDirectory } from './components/PatientDirectory.tsx';
import { DocumentTemplates } from './components/DocumentTemplates.tsx';
import { IntegrationGateway } from './components/IntegrationGateway.tsx';
import { HospitalRevenueHub } from './components/HospitalRevenueHub.tsx';
import { InpatientWardManager } from './components/InpatientWardManager.tsx';
import { SpecializedClinics } from './components/SpecializedClinics.tsx';
import { LabImagingWorkflow } from './components/LabImagingWorkflow.tsx';
import { LabManagementDashboard } from './components/LabManagementDashboard.tsx';
import { ClinicianCommunication } from './components/ClinicianCommunication.tsx';
import { SystemAdminHub } from './components/SystemAdminHub.tsx';
import { LoginView } from './components/LoginView.tsx';
import { PublicHealthAlerts } from './components/PublicHealthAlerts.tsx';
import { RemoteConsult } from './components/RemoteConsult.tsx';
import { InsuranceVerifier } from './components/InsuranceVerifier.tsx';
import { ResourcePlanner } from './components/ResourcePlanner.tsx';
import { ClinicalIntakeWizard } from './components/ClinicalIntakeWizard.tsx';
import { FacilityOverview } from './components/FacilityOverview.tsx';
import { EmergencyBroadcastBanner } from './components/EmergencyBroadcastBanner.tsx';
import { TriggerEmergencyModal } from './components/TriggerEmergencyModal.tsx';
import { Sidebar } from './components/Sidebar.tsx';
import { SaasProgressAuditor } from './components/SaasProgressAuditor.tsx';
import { FacilityManagementHub } from './components/FacilityManagementHub.tsx';
import { MobileAppSimulator } from './components/MobileAppSimulator.tsx';
import { SaasPlatformAdmin } from './components/SaasPlatformAdmin.tsx';
import { PharmacyDataEngineView } from './components/PharmacyDataEngineView.tsx';
import { PlatformMultipliersHub } from './components/PlatformMultipliersHub.tsx';
import { ApiAccessAdmin } from './components/ApiAccessAdmin.tsx';
import { ApiAuthBanner } from './components/ApiAuthBanner.tsx';
import { GoLiveDashboard } from './components/GoLiveDashboard.tsx';
import { DeidExportAdmin } from './components/DeidExportAdmin.tsx';
import { ResearchOpsPanels } from './components/ResearchOpsPanels.tsx';
import { MySubscriptionPanel } from './components/MySubscriptionPanel.tsx';
import { DataImportAdmin } from './components/DataImportAdmin.tsx';
import { TenantOnboardingWizard } from './components/TenantOnboardingWizard.tsx';
import { UserMembershipsAdmin } from './components/UserMembershipsAdmin.tsx';
import { SyncReviewQueue } from './components/SyncReviewQueue.tsx';
import { FacilitySelector } from './components/FacilitySelector.tsx';
import { HospitalAcuteCareAndJavaHub } from './components/HospitalAcuteCareAndJavaHub.tsx';
import { MoneyControlsPanel } from './components/MoneyControlsPanel.tsx';
import { SchedulingDeskPanel } from './components/SchedulingDeskPanel.tsx';
import { OrderingDeskPanel } from './components/OrderingDeskPanel.tsx';
import { RulePoliciesPanel } from './components/RulePoliciesPanel.tsx';
import { ApprovalsInbox } from './components/ApprovalsInbox.tsx';
import { DeskQueue } from './components/DeskQueue.tsx';
import { RegisterModuleScreen } from './components/RegisterModuleScreen.tsx';
import { getRegisterModule } from './api/registerApi';
import { StandardsAssessmentScreen } from './components/StandardsAssessmentScreen.tsx';
import { ClinicalFormsScreen } from './components/ClinicalFormsScreen.tsx';
import { getClinicalModule } from './api/clinicalApi';
import { PricesAndSetup } from './components/PricesAndSetup.tsx';
import { PlatformPricing } from './components/PlatformPricing.tsx';
import { Approvals } from './components/Approvals.tsx';
import { SalarySetup } from './components/SalarySetup.tsx';
import { SET_PRICE_EVENT } from './pricing/setPriceNavigation.ts';
import { CatalogueManager } from './components/CatalogueManager.tsx';
import { DESKS } from './api/workflowApi';
import { useAuth } from './context/AuthContext.tsx';
import { Users, FileText, Network, Bed, Wallet, MessageSquare, TestTube2, Settings, BellRing, Video, LayoutGrid } from 'lucide-react';

export default function App() {
  const { currentUser, isAuthenticated, role, logout, switchRole } = useAuth();
  const [language, setLanguage] = useState<Language>('en');
  const [currentTab, setCurrentTab] = useState<string>('triage');
  useEffect(() => {
    const open = () => setCurrentTab('prices-setup');
    window.addEventListener(SET_PRICE_EVENT, open);
    return () => window.removeEventListener(SET_PRICE_EVENT, open);
  }, []);
  const [selectedPatientId, setSelectedPatientId] = useState<string>('p-103'); // starts with queued emergency case
  const [activeSlipEncounter, setActiveSlipEncounter] = useState<ClinicalEncounter | null>(null);
  const [darkMode, setDarkMode] = useState<boolean>(false);
  const [dataVersion, setDataVersion] = useState<number>(0);
  const [isEmergencyModalOpen, setIsEmergencyModalOpen] = useState<boolean>(false);
  const [isMobileMenuOpen, setIsMobileMenuOpen] = useState<boolean>(false);

  const t = translations[language];
  const pendingSyncCount = offlineDb.getPendingSyncCount();

  // Dark mode effect
  useEffect(() => {
    if (darkMode) {
      document.documentElement.classList.add('dark');
    } else {
      document.documentElement.classList.remove('dark');
    }
  }, [darkMode]);

  // Role-based navigation sync
  useEffect(() => {
    if (role === 'saas_admin') {
      setCurrentTab('platform-admin');
    } else if (role === 'admin' && (currentTab === 'triage' || currentTab === 'consult' || currentTab === 'followups')) {
      setCurrentTab('facility');
    } else if (role === 'clinician' && currentTab === 'patient-portal') {
      setCurrentTab('triage');
    }
  }, [role]);

  const handleToggleDarkMode = () => {
    setDarkMode(!darkMode);
  };

  const handleDataMutated = () => {
    setDataVersion((v) => v + 1);
  };

  const handleSelectPatientForConsult = (patientId: string) => {
    setSelectedPatientId(patientId);
    setCurrentTab('consult');
  };

  const handleLoginSuccess = (user: typeof currentUser) => {
    if (!user) return;
    // Redirect logic tailored to role:
    if (user.role === 'admin') {
      setCurrentTab('facility');
    } else if (user.role === 'patient') {
      setCurrentTab('patient-portal');
    } else {
      setCurrentTab('triage');
    }
    setDataVersion((v) => v + 1);
  };

  // If not authenticated, render Login component with form validation & SQLite persistence
  if (!isAuthenticated) {
    return (
      <div className="min-h-screen bg-slate-50 dark:bg-slate-950 text-slate-900 dark:text-slate-100 transition-colors">
        <LoginView
          language={language}
          onLanguageChange={setLanguage}
          darkMode={darkMode}
          onLoginSuccess={handleLoginSuccess}
        />
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-slate-50 dark:bg-slate-950 text-slate-900 dark:text-slate-100 transition-colors flex flex-col pb-16 lg:pb-0">
      {/* Real-Time Omnipresent Emergency Broadcast System Banner & Response Overlay */}
      <EmergencyBroadcastBanner />

      {/* Offline Status Top Alert Strip (Quiet, unboxed) */}
      <div className="no-print bg-teal-700 dark:bg-teal-900 text-white text-[11px] font-medium py-1 px-4 text-center flex items-center justify-center gap-2">
        <Database className="w-3.5 h-3.5 text-teal-200" />
        <span>{t.offlineStatus}</span>
        <span className="text-teal-200">·</span>
        <span>MobileEMR Cameroon · 100% field operational without internet</span>
        {role !== 'patient' && pendingSyncCount > 0 && (
          <>
            <span className="text-teal-200">·</span>
            <button
              onClick={() => setCurrentTab('sync')}
              className="inline-flex items-center gap-1 font-semibold underline text-amber-200 hover:text-white cursor-pointer"
            >
              <CloudUpload className="w-3.5 h-3.5 text-amber-300" />
              <span>{pendingSyncCount} pending offline records (Open Sync Queue)</span>
            </button>
          </>
        )}
      </div>

      {/* Top Bar Navigation */}
      <TopBar
        currentTab={currentTab}
        onSelectTab={setCurrentTab}
        language={language}
        onLanguageChange={setLanguage}
        role={role}
        onRoleChange={switchRole}
        darkMode={darkMode}
        onToggleDarkMode={handleToggleDarkMode}
        onDataMutated={handleDataMutated}
        currentUser={currentUser}
        onLogout={logout}
        onOpenEmergencyModal={() => setIsEmergencyModalOpen(true)}
        onToggleMobileMenu={() => setIsMobileMenuOpen((prev) => !prev)}
      />

      <div className="flex flex-1 overflow-hidden">
        {/* Left Sidebar Menu (Desktop Pinned + Mobile/Tablet Drawer) */}
        <Sidebar
          currentTab={currentTab}
          onSelectTab={setCurrentTab}
          language={language}
          role={role}
          isOpenMobile={isMobileMenuOpen}
          onCloseMobile={() => setIsMobileMenuOpen(false)}
        />

        {/* Main View Area */}
        <main className="flex-1 overflow-y-auto bg-slate-50 dark:bg-slate-950">
        {role === 'patient' ? (
          <PatientPortal
            key={`patient-${dataVersion}-${language}`}
            language={language}
            onDataMutated={handleDataMutated}
          />
        ) : (
          <>
            <ApiAuthBanner language={language === 'fr' ? 'fr' : 'en'} />
            <FacilitySelector language={language === 'fr' ? 'fr' : 'en'} />
            {currentTab === 'facility' && (
              <FacilityOverview
                key={`facility-${dataVersion}-${language}`}
                language={language}
                onOpenEmergencyModal={() => setIsEmergencyModalOpen(true)}
                onSelectTab={setCurrentTab}
              />
            )}

            {currentTab === 'triage' && (
              <TriageStation
                key={`triage-${dataVersion}-${language}`}
                language={language}
                onSelectPatientForConsult={handleSelectPatientForConsult}
                onDataMutated={handleDataMutated}
              />
            )}

            {currentTab === 'consult' && (
              <DoctorConsultation
                key={`consult-${dataVersion}-${language}`}
                language={language}
                selectedPatientId={selectedPatientId}
                onSelectPatient={setSelectedPatientId}
                onOpenEncounterSlip={setActiveSlipEncounter}
                onDataMutated={handleDataMutated}
              />
            )}

            {currentTab === 'directory' && (
              <PatientDirectory
                key={`directory-${dataVersion}-${language}`}
                language={language}
                onSelectPatientForConsult={handleSelectPatientForConsult}
                onOpenEncounterSlip={setActiveSlipEncounter}
                onDataMutated={handleDataMutated}
                onNavigateToTemplates={(patId) => {
                  setSelectedPatientId(patId);
                  setCurrentTab('templates');
                }}
              />
            )}

            {(currentTab === 'followups' || currentTab === 'followup') && (
              <FollowUpTracker
                key={`followups-${dataVersion}-${language}`}
                language={language}
                onDataMutated={handleDataMutated}
              />
            )}

            {currentTab === 'ipd' && (
              <InpatientWardManager
                key={`ipd-${dataVersion}-${language}`}
                language={language}
                onSelectPatientForConsult={handleSelectPatientForConsult}
                onDataMutated={handleDataMutated}
              />
            )}

            {currentTab === 'clinics' && (
              <SpecializedClinics
                key={`clinics-${dataVersion}-${language}`}
                language={language}
                onSelectPatientForConsult={handleSelectPatientForConsult}
                onDataMutated={handleDataMutated}
              />
            )}

            {currentTab === 'lab' && (
              <LabManagementDashboard
                key={`lab-${dataVersion}-${language}`}
                language={language}
                onDataMutated={handleDataMutated}
              />
            )}

            {currentTab === 'pharmacy' && (
              <PharmacyInventory
                key={`pharmacy-${dataVersion}-${language}`}
                language={language}
                onDataMutated={handleDataMutated}
              />
            )}

            {currentTab === 'comm' && (
              <ClinicianCommunication
                key={`comm-${dataVersion}-${language}`}
                language={language}
              />
            )}

            {currentTab === 'billing' && (
              <HospitalRevenueHub
                key={`billing-${dataVersion}-${language}`}
                language={language}
              />
            )}

            {currentTab === 'templates' && (
              <DocumentTemplates
                key={`templates-${dataVersion}-${language}`}
                language={language}
                preselectedPatientId={selectedPatientId}
                onDataMutated={handleDataMutated}
              />
            )}

            {currentTab === 'gateway' && (
              <IntegrationGateway
                key={`gateway-${dataVersion}-${language}`}
                language={language}
                onDataMutated={handleDataMutated}
              />
            )}

            {(currentTab === 'reports' || currentTab === 'outreach' || currentTab === 'dhis2') && (
              <OutreachReports
                key={`reports-${dataVersion}-${language}`}
                language={language}
              />
            )}

            {currentTab === 'audsaas' && (
              <SaasProgressAuditor
                key={`audsaas-${dataVersion}-${language}`}
                language={language}
                onNavigateTab={(tab) => setCurrentTab(tab)}
              />
            )}

            {(currentTab === 'system' || currentTab === 'audit') && (
              <SystemAdminHub
                key={`system-${dataVersion}-${language}`}
                language={language}
              />
            )}

            {currentTab === 'sync' && (
              <SyncQueueDashboard
                key={`sync-${dataVersion}-${language}`}
                language={language}
                onDataMutated={handleDataMutated}
              />
            )}

            {currentTab === 'alerts' && (
              <PublicHealthAlerts
                key={`alerts-${dataVersion}-${language}`}
                language={language}
                onDataMutated={handleDataMutated}
              />
            )}

            {(currentTab === 'portal' || currentTab === 'patient-portal') && (
              <PatientPortal
                key={`portal-${dataVersion}-${language}`}
                language={language}
                onDataMutated={handleDataMutated}
              />
            )}

            {currentTab === 'telehealth' && (
              <RemoteConsult
                key={`telehealth-${dataVersion}-${language}`}
                language={language}
                onDataMutated={handleDataMutated}
              />
            )}

            {currentTab === 'insurance' && (
              <InsuranceVerifier
                key={`insurance-${dataVersion}-${language}`}
              />
            )}

            {currentTab === 'scheduling' && (
              <ResourcePlanner
                key={`scheduling-${dataVersion}-${language}`}
                language={language === 'fr' ? 'fr' : 'en'}
              />
            )}

            {currentTab === 'intake' && (
              <ClinicalIntakeWizard
                key={`intake-${dataVersion}-${language}`}
                onDataMutated={handleDataMutated}
              />
            )}

            {(currentTab === 'admin-hub' ||
              currentTab === 'facility-settings' ||
              currentTab === 'hr-management' ||
              currentTab === 'payroll' ||
              currentTab === 'pricing-ledger' ||
              currentTab === 'rbac') && (
              <FacilityManagementHub
                key={`admin-hub-${currentTab}-${dataVersion}-${language}`}
                language={language}
                onDataMutated={handleDataMutated}
                initialTab={
                  currentTab === 'facility-settings'
                    ? 'settings'
                    : currentTab === 'hr-management'
                    ? 'hr'
                    : currentTab === 'payroll'
                    ? 'payroll'
                    : currentTab === 'pricing-ledger'
                    ? 'pricing'
                    : currentTab === 'rbac'
                    ? 'rbac'
                    : 'settings'
                }
              />
            )}

            {currentTab === 'acute-java-hub' && (
              <HospitalAcuteCareAndJavaHub
                key={`acute-java-${dataVersion}-${language}`}
              />
            )}

            {(currentTab === 'platform-multipliers' ||
              currentTab === 'form-builder' ||
              currentTab === 'terminology' ||
              currentTab === 'notifications') && (
              <PlatformMultipliersHub
                key={`multipliers-${currentTab}-${dataVersion}-${language}`}
                language={language}
                onDataMutated={handleDataMutated}
              />
            )}

            {currentTab === 'mobile' && (
              <MobileAppSimulator
                key={`mobile-${dataVersion}-${language}`}
                language={language}
                onSelectPatientForConsult={handleSelectPatientForConsult}
                onDataMutated={handleDataMutated}
              />
            )}

            {DESKS.map((d) => currentTab === `desk-${d}` && <DeskQueue key={`desk-${d}`} desk={d} role={role} language={language === 'fr' ? 'fr' : 'en'} />)}
            {currentTab === 'standards' && <StandardsAssessmentScreen role={role} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab.startsWith('reg-') && getRegisterModule(currentTab.slice(4)) && (
              <RegisterModuleScreen key={currentTab} def={getRegisterModule(currentTab.slice(4))!} role={role} language={language === 'fr' ? 'fr' : 'en'} />
            )}
            {currentTab.startsWith('clin-') && getClinicalModule(currentTab.slice(5)) && (
              <ClinicalFormsScreen key={currentTab} def={getClinicalModule(currentTab.slice(5))!} role={role} language={language === 'fr' ? 'fr' : 'en'} />
            )}
            {currentTab === 'prices-setup' && (role === 'admin' || role === 'clinician') && <PricesAndSetup key="prices-setup" role={role} language={language === 'fr' ? 'fr' : 'en'} onNavigateTab={setCurrentTab} />}
            {currentTab === 'platform-pricing' && role === 'saas_admin' && <PlatformPricing key="platform-pricing" role={role} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'approvals' && (role === 'admin' || role === 'saas_admin') && <Approvals key="approvals" language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'salaries-setup' && role === 'admin' && <SalarySetup key="salaries-setup" role={role} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'money-controls' && <MoneyControlsPanel key="money-controls" role={role} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'scheduling-desk' && <SchedulingDeskPanel key="scheduling-desk" role={role} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'ordering-desk' && <OrderingDeskPanel key="ordering-desk" role={role} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'rule-policies' && <RulePoliciesPanel key="rule-policies" role={role} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'approvals-inbox' && <ApprovalsInbox key="approvals-inbox" role={role} language={language === 'fr' ? 'fr' : 'en'} onOpen={setCurrentTab} />}
            {currentTab === 'catalogue' && <CatalogueManager key="catalogue" role={role} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'api-access' && <ApiAccessAdmin key={`api-access-${dataVersion}`} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'go-live' && <><GoLiveDashboard key={`go-live-${dataVersion}`} language={language === 'fr' ? 'fr' : 'en'} />{role === 'admin' && <div className="max-w-6xl mx-auto p-4 md:p-6"><MySubscriptionPanel language={language === 'fr' ? 'fr' : 'en'} /></div>}</>}
            {currentTab === 'deid-exports' && <><DeidExportAdmin key={`deid-exports-${dataVersion}`} language={language === 'fr' ? 'fr' : 'en'} /><div className="max-w-6xl mx-auto p-4 md:p-6"><ResearchOpsPanels language={language === 'fr' ? 'fr' : 'en'} /></div></>}
            {currentTab === 'data-import' && <DataImportAdmin key={`data-import-${dataVersion}`} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'tenant-onboarding' && role === 'saas_admin' && <TenantOnboardingWizard key={`tenant-onboarding-${dataVersion}`} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'user-memberships' && (role === 'admin' || role === 'saas_admin') && <UserMembershipsAdmin key={`user-memberships-${dataVersion}`} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'sync-review' && (role === 'admin' || role === 'saas_admin') && <SyncReviewQueue key={`sync-review-${dataVersion}`} language={language === 'fr' ? 'fr' : 'en'} />}

            {currentTab === 'platform-admin' && (
              <SaasPlatformAdmin
                key={`platform-admin-${dataVersion}-${language}`}
                language={language}
                onSelectTab={setCurrentTab}
                onDataMutated={handleDataMutated}
              />
            )}

            {currentTab === 'pharmacy-data-engine' && (
              <PharmacyDataEngineView
                key={`pharmacy-engine-${dataVersion}-${language}`}
                language={language}
                onNavigateTab={setCurrentTab}
              />
            )}
          </>
        )}
        </main>
      </div>

      {/* Mobile Sticky Thumb Bottom Bar (for viewports < 1024px) */}
      {role !== 'patient' && (
        <nav className="lg:hidden no-print fixed bottom-0 left-0 right-0 z-40 bg-white/95 dark:bg-slate-900/95 backdrop-blur-md border-t border-slate-200 dark:border-slate-800 grid grid-cols-6 items-center h-16 px-1">
          {role === 'clinician' ? (
            <>
              <button
                onClick={() => setCurrentTab('triage')}
                className={`flex flex-col items-center justify-center h-full min-h-[44px] cursor-pointer ${
                  currentTab === 'triage'
                    ? 'text-teal-700 dark:text-teal-400 font-semibold'
                    : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
                }`}
              >
                <ClipboardList className="w-4 h-4" />
                <span className="text-[10px] tracking-tight mt-1 truncate">Triage</span>
              </button>

              <button
                onClick={() => setCurrentTab('consult')}
                className={`flex flex-col items-center justify-center h-full min-h-[44px] cursor-pointer ${
                  currentTab === 'consult'
                    ? 'text-teal-700 dark:text-teal-400 font-semibold'
                    : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
                }`}
              >
                <Stethoscope className="w-4 h-4" />
                <span className="text-[10px] tracking-tight mt-1 truncate">Consult</span>
              </button>

              <button
                onClick={() => setCurrentTab('directory')}
                className={`flex flex-col items-center justify-center h-full min-h-[44px] cursor-pointer ${
                  currentTab === 'directory'
                    ? 'text-teal-700 dark:text-teal-400 font-semibold'
                    : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
                }`}
              >
                <Users className="w-4 h-4" />
                <span className="text-[10px] tracking-tight mt-1 truncate">Patients</span>
              </button>

              <button
                onClick={() => setCurrentTab('lab')}
                className={`flex flex-col items-center justify-center h-full min-h-[44px] cursor-pointer ${
                  currentTab === 'lab'
                    ? 'text-teal-700 dark:text-teal-400 font-semibold'
                    : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
                }`}
              >
                <TestTube2 className="w-4 h-4" />
                <span className="text-[10px] tracking-tight mt-1 truncate">Labs</span>
              </button>

              <button
                onClick={() => setCurrentTab('billing')}
                className={`flex flex-col items-center justify-center h-full min-h-[44px] cursor-pointer ${
                  currentTab === 'billing'
                    ? 'text-teal-700 dark:text-teal-400 font-semibold'
                    : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
                }`}
              >
                <Wallet className="w-4 h-4" />
                <span className="text-[10px] tracking-tight mt-1 truncate">Billing</span>
              </button>
            </>
          ) : (
            <>
              <button
                onClick={() => setCurrentTab('facility')}
                className={`flex flex-col items-center justify-center h-full min-h-[44px] cursor-pointer ${
                  currentTab === 'facility'
                    ? 'text-teal-700 dark:text-teal-400 font-semibold'
                    : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
                }`}
              >
                <LayoutGrid className="w-4 h-4" />
                <span className="text-[10px] tracking-tight mt-1 truncate">Command</span>
              </button>

              <button
                onClick={() => setCurrentTab('audsaas')}
                className={`flex flex-col items-center justify-center h-full min-h-[44px] cursor-pointer ${
                  currentTab === 'audsaas'
                    ? 'text-teal-700 dark:text-teal-400 font-semibold'
                    : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
                }`}
              >
                <FileBarChart2 className="w-4 h-4" />
                <span className="text-[10px] tracking-tight mt-1 truncate">Launch Plan</span>
              </button>

              <button
                onClick={() => setCurrentTab('billing')}
                className={`flex flex-col items-center justify-center h-full min-h-[44px] cursor-pointer ${
                  currentTab === 'billing'
                    ? 'text-teal-700 dark:text-teal-400 font-semibold'
                    : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
                }`}
              >
                <Wallet className="w-4 h-4" />
                <span className="text-[10px] tracking-tight mt-1 truncate">Revenue</span>
              </button>

              <button
                onClick={() => setCurrentTab('system')}
                className={`flex flex-col items-center justify-center h-full min-h-[44px] cursor-pointer ${
                  currentTab === 'system'
                    ? 'text-teal-700 dark:text-teal-400 font-semibold'
                    : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
                }`}
              >
                <Settings className="w-4 h-4" />
                <span className="text-[10px] tracking-tight mt-1 truncate">System</span>
              </button>

              <button
                onClick={() => setCurrentTab('sync')}
                className={`flex flex-col items-center justify-center h-full min-h-[44px] relative cursor-pointer ${
                  currentTab === 'sync'
                    ? 'text-teal-700 dark:text-teal-400 font-semibold'
                    : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
                }`}
              >
                <CloudUpload className="w-4 h-4" />
                <span className="text-[10px] tracking-tight mt-1 truncate">Sync</span>
              </button>
            </>
          )}

          {/* Universal All Modules Drawer Trigger on Mobile */}
          <button
            onClick={() => setIsMobileMenuOpen(true)}
            className="flex flex-col items-center justify-center h-full min-h-[44px] text-slate-600 dark:text-slate-300 hover:text-teal-700 dark:hover:text-teal-400 font-semibold cursor-pointer"
          >
            <LayoutGrid className="w-4 h-4" />
            <span className="text-[10px] tracking-tight mt-1 truncate">All Modules</span>
          </button>
        </nav>
      )}

      {/* Clinical Encounter Slip Modal */}
      {activeSlipEncounter && (
        <EncounterSlipModal
          encounter={activeSlipEncounter}
          language={language}
          onClose={() => setActiveSlipEncounter(null)}
        />
      )}

      {/* Emergency Broadcast Transmitter Modal */}
      {isEmergencyModalOpen && (
        <TriggerEmergencyModal
          language={language}
          onClose={() => setIsEmergencyModalOpen(false)}
        />
      )}

      {/* Quiet Footer */}
      <footer className="no-print mt-auto py-6 border-t border-slate-200 dark:border-slate-800 text-center text-xs text-slate-500 dark:text-slate-400">
        <div className="max-w-7xl mx-auto px-4 flex flex-col sm:flex-row items-center justify-between gap-2">
          <span>
            Mobileclinic Field Health Platform · Developed by <strong>Opes Health Systems</strong>
          </span>
          <span className="font-mono text-[11px] text-slate-400">
            Offline SQLite Wasm Engine · PostgreSQL Relational Model
          </span>
        </div>
      </footer>
    </div>
  );
}
