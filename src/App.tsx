/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria — Field Health Platform
 * Developed by Opes Health Systems
 */

import React, { useState, useEffect, useRef } from 'react';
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
import { PublicSiteRouter } from './components/public/PublicSiteRouter.tsx';
import { PublicHealthAlerts } from './components/PublicHealthAlerts.tsx';
import { RemoteConsult } from './components/RemoteConsult.tsx';
import { InsuranceVerifier } from './components/InsuranceVerifier.tsx';
import { ResourcePlanner } from './components/ResourcePlanner.tsx';
import { ClinicalIntakeWizard } from './components/ClinicalIntakeWizard.tsx';
import { FacilityOverview } from './components/FacilityOverview.tsx';
import { EmergencyBroadcastBanner } from './components/EmergencyBroadcastBanner.tsx';
import { TriggerEmergencyModal } from './components/TriggerEmergencyModal.tsx';
import { Sidebar } from './components/Sidebar.tsx';
import { WorkspaceFooter } from './components/WorkspaceFooter.tsx';
import { FacilityManagementHub } from './components/FacilityManagementHub.tsx';
import { SaasPlatformAdmin } from './components/SaasPlatformAdmin.tsx';
import { SystemAdminHub } from './components/SystemAdminHub.tsx';
import { PharmacyDataEngineView } from './components/PharmacyDataEngineView.tsx';
import { ApiAccessAdmin } from './components/ApiAccessAdmin.tsx';
import { AccessAuditLogDashboard } from './components/AccessAuditLogDashboard.tsx';
import { RoleGuard } from './navigation/withRoleGuard.tsx';
import { ApiAuthBanner } from './components/ApiAuthBanner.tsx';
import { GoLiveDashboard } from './components/GoLiveDashboard.tsx';
import { EmergencyDepartmentBoard } from './components/EmergencyDepartmentBoard.tsx';
import { OperatingTheatreBoard } from './components/OperatingTheatreBoard.tsx';
import { RevenueAnalyticsDashboard } from './components/dashboards/RevenueAnalyticsDashboard.tsx';
import { ProcurementBiomedHub } from './components/ProcurementBiomedHub.tsx';
import { ColdChainCalculatorsHub } from './components/ColdChainCalculatorsHub.tsx';
import { SpringBootOperationsDeck } from './components/SpringBootOperationsDeck.tsx';
import { QuickViewDrawer, type QuickViewPayload } from './components/ui/QuickViewDrawer.tsx';
import { DeidExportAdmin } from './components/DeidExportAdmin.tsx';
import { ResearchOpsPanels } from './components/ResearchOpsPanels.tsx';
import { MySubscriptionPanel } from './components/MySubscriptionPanel.tsx';
import { DataImportAdmin } from './components/DataImportAdmin.tsx';
import { TenantOnboardingWizard } from './components/TenantOnboardingWizard.tsx';
import { UserMembershipsAdmin } from './components/UserMembershipsAdmin.tsx';
import { SyncReviewQueue } from './components/SyncReviewQueue.tsx';
import { FacilitySelector } from './components/FacilitySelector.tsx';
import { MoneyControlsPanel } from './components/MoneyControlsPanel.tsx';
import { SchedulingDeskPanel } from './components/SchedulingDeskPanel.tsx';
import { ShiftHandover } from './components/ShiftHandover.tsx';
import { MedicationRounds } from './components/MedicationRounds.tsx';
import { PaediatricsScreen } from './components/PaediatricsScreen.tsx';
import { AdmissionRequestDialog } from './components/AdmissionRequestDialog.tsx';
import { MyShifts } from './components/MyShifts.tsx';
import { OrderingDeskPanel } from './components/OrderingDeskPanel.tsx';
import { RulePoliciesPanel } from './components/RulePoliciesPanel.tsx';
import { PayrollRunPanel } from './components/finance/PayrollRunPanel';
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
import { FacilityOfferOnboarding } from './components/master/FacilityOfferOnboarding.tsx';
import { MasterCataloguePlatform } from './components/master/MasterCataloguePlatform.tsx';
import { DESKS } from './api/workflowApi';
import { useAuth } from './context/AuthContext.tsx';
import { usePathTab, tabLabel, documentTitle } from './navigation/routing';
import { tabStatus, canSeeTab, setActiveFacilityType } from './navigation/permissions';
import { PharmacyAdminDashboard, ImagingAdminDashboard, LaboratoryAdminDashboard } from './components/dashboards/facility';
import { landingTab, bottomBarTabs } from './navigation/menus';
import { ROLE_LABELS, rolesForAccount } from './navigation/roles';
import { canonicalTab } from './navigation/tabs';
import { NotAuthorisedPanel, NotFoundPanel } from './navigation/panels';
import { useNavFlags } from './components/Sidebar.tsx';
import {
  NurseDashboard, PharmacistDashboard, LabDashboard, CashierDashboard, AccountantDashboard, HrDashboard, ClinicianDashboard, AdminDashboard,
  RadiographerDashboard, ResearchDashboard, PartnerDashboard,
} from './components/dashboards';
import { Users, FileText, Network, Bed, Wallet, MessageSquare, TestTube2, Settings, BellRing, Video, LayoutGrid } from 'lucide-react';
import { BRAND_NAME } from './brand';

/** Platform console pages: one route per area, all rendered by the console component. */
const PLATFORM_VIEWS: Record<string, 'overview' | 'registry' | 'subscriptions' | 'analytics' | 'audit' | 'flags'> = {
  'platform-admin': 'overview',
  'platform-hospitals': 'registry',
  'platform-subscriptions': 'subscriptions',
  'platform-activity': 'analytics',
  'platform-audit': 'audit',
  'platform-features': 'flags',
};

export default function App() {
  const { currentUser, isAuthenticated, role, roles, logout, switchRole } = useAuth();
  // The account's facility type limits its screens (pharmacy, imaging centre, laboratory); set before anything reads canSeeTab.
  setActiveFacilityType(isAuthenticated ? currentUser?.facilityType : undefined);
  // The chosen language survives a reload (a French-speaking hospital should not re-pick French after each refresh).
  const [language, setLanguageState] = useState<Language>(() => {
    try {
      const saved = localStorage.getItem('mobileemr_language');
      return saved && saved in translations ? (saved as Language) : 'en';
    } catch {
      return 'en';
    }
  });
  const setLanguage = (l: Language) => {
    setLanguageState(l);
    try { localStorage.setItem('mobileemr_language', l); } catch { /* storage blocked: keep it for this session only */ }
  };
  // The screen lives in the URL path (/<screen>): deep links, back/forward and refresh keep it. Every navigation,
  // including onSelectTab / onNavigateTab calls from inside screens, goes through the same canSeeTab guard at render time.
  const { tab: hashTab, navigate: setCurrentTab, replace: replaceTab } = usePathTab();
  const home = landingTab(role);
  const currentTab = canonicalTab(hashTab || home);
  const status = tabStatus(roles, currentTab);
  const navFlagOn = useNavFlags();
  const unassignedLabel = language === 'fr' ? ROLE_LABELS.unassigned.fr : ROLE_LABELS.unassigned.en;
  useEffect(() => {
    if (isAuthenticated && role === 'unassigned') {
      document.title = documentTitle(unassignedLabel);
      return;
    }
    const label = status === 'ok' ? tabLabel(currentTab, language) : status === 'forbidden' ? (language === 'fr' ? 'Accès non autorisé' : 'Not authorised') : language === 'fr' ? 'Page introuvable' : 'Page not found';
    document.title = documentTitle(isAuthenticated ? label : '');
  }, [currentTab, status, language, isAuthenticated, role, unassignedLabel]);
  useEffect(() => {
    const open = () => setCurrentTab('prices-setup');
    window.addEventListener(SET_PRICE_EVENT, open);
    return () => window.removeEventListener(SET_PRICE_EVENT, open);
  }, []);
  const [selectedPatientId, setSelectedPatientId] = useState<string>('p-103'); // starts with queued emergency case
  const [activeSlipEncounter, setActiveSlipEncounter] = useState<ClinicalEncounter | null>(null);
  const [dataVersion, setDataVersion] = useState<number>(0);
  const [isEmergencyModalOpen, setIsEmergencyModalOpen] = useState<boolean>(false);
  const [isMobileMenuOpen, setIsMobileMenuOpen] = useState<boolean>(false);
  const [quickViewItem, setQuickViewItem] = useState<QuickViewPayload | null>(null);
  // Patient preselected on the triage screen when a nurse starts triage from the triage desk.
  const [triagePatientId, setTriagePatientId] = useState<string | undefined>(undefined);
  // Patient whose medication record opens when a nurse clicks "Medication record" on a bed.
  const [marPatientId, setMarPatientId] = useState<string | undefined>(undefined);
  // Child opened on the paediatrics screen from a ward bed.
  const [paedsPatientId, setPaedsPatientId] = useState<string | undefined>(undefined);
  // Admission request opened from the consultation or the ED board.
  const [admissionFor, setAdmissionFor] = useState<string | null>(null);
  const [rbacToast, setRbacToast] = useState<string | null>(null);
  const lastNonConsultTab = useRef<string>(home);

  useEffect(() => {
    if (currentTab && currentTab !== 'consult' && status === 'ok') {
      lastNonConsultTab.current = currentTab;
    }
  }, [currentTab, status]);

  // Log unauthorized deep-link attempts and guard patient URL tampering
  const lastBlockedAudit = useRef<string | null>(null);
  useEffect(() => {
    if (!isAuthenticated) return;
    if (role === 'patient' && hashTab && canonicalTab(hashTab) !== 'patient-portal') {
      const attempted = canonicalTab(hashTab);
      const key = `patient:${attempted}`;
      if (lastBlockedAudit.current !== key) {
        lastBlockedAudit.current = key;
        try {
          offlineDb.logActivity('UPDATE_RBAC', `Unauthorized access attempt by patient to module '${attempted}' redirected to 'patient-portal'.`, attempted, 'failure');
        } catch {
          // ignore
        }
      }
      setRbacToast(
        language === 'fr'
          ? `Accès refusé au module ${attempted}. Redirection vers votre portail patient.`
          : `Access denied to '${attempted}'. Redirected to your Patient Portal.`,
      );
      replaceTab('patient-portal');
      return;
    }
    if (status === 'forbidden') {
      const key = `${roles.join(',')}:${currentTab}`;
      if (lastBlockedAudit.current !== key) {
        lastBlockedAudit.current = key;
        try {
          offlineDb.logActivity('UPDATE_RBAC', `Unauthorized access attempt to module '${currentTab}' blocked by RBAC route guard.`, currentTab, 'failure');
        } catch {
          // ignore
        }
      }
    }
  }, [isAuthenticated, role, roles, hashTab, currentTab, status, language, replaceTab]);

  useEffect(() => {
    if (!rbacToast) return;
    const timer = window.setTimeout(() => setRbacToast(null), 4500);
    return () => window.clearTimeout(timer);
  }, [rbacToast]);

  const handleRoleGuardRedirect = React.useCallback(
    (targetTab: string, alertMessage?: string) => {
      if (alertMessage) setRbacToast(alertMessage);
      replaceTab(targetTab);
    },
    [replaceTab],
  );

  const t = translations[language];
  const pendingSyncCount = offlineDb.getPendingSyncCount();

  // Role change: an empty path, or a screen the new role may not open, lands on the role's dashboard.
  // A deep link opened directly keeps its URL and shows the Not authorised / Page not found panel instead.
  const prevRole = useRef<AppRole | null>(null);
  useEffect(() => {
    if (!isAuthenticated) return;
    const switched = prevRole.current !== null && prevRole.current !== role;
    prevRole.current = role;
    if (switched) {
      try {
        offlineDb.logActivity('UPDATE_RBAC', `Role switch performed to '${role}'.`, role, 'success');
      } catch {
        // ignore
      }
    }
    if (!hashTab || (switched && !canSeeTab(roles, canonicalTab(hashTab)))) replaceTab(landingTab(role));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [role, isAuthenticated]);

  const handleDataMutated = () => {
    setDataVersion((v) => v + 1);
  };

  const handleSelectPatientForConsult = (patientId: string) => {
    if (!canSeeTab(roles, 'consult')) {
      setRbacToast(
        language === 'fr'
          ? 'Accès consultation réservé aux médecins et administrateurs.'
          : 'Consultation access is restricted to clinicians and administrators.',
      );
      return;
    }
    setSelectedPatientId(patientId);
    setCurrentTab('consult');
  };

  const handleLoginSuccess = (user: typeof currentUser) => {
    if (!user) return;
    // Each role lands on its own dashboard, unless a deep link the account may open is already in the URL.
    const wanted = canonicalTab(hashTab);
    setActiveFacilityType(user.facilityType);
    const { roles: held, role: selected } = rolesForAccount(user);
    if (!wanted || !canSeeTab(held, wanted, user.facilityType ?? 'hospital')) replaceTab(landingTab(selected, user.facilityType ?? 'hospital'));
    setDataVersion((v) => v + 1);
  };

  // If not authenticated, render the full public-facing website & classical sign-in router
  if (!isAuthenticated) {
    return (
      <PublicSiteRouter
        language={language}
        onLanguageChange={setLanguage}
        onLoginSuccess={handleLoginSuccess}
      />
    );
  }

  // A signed-in identity can exist before the facility provisions a recognized role.
  if (role === 'unassigned') {
    return (
      <main className="p-6">
        <h1>{unassignedLabel}</h1>
        <p>{language === 'fr' ? 'Demandez à votre établissement de vérifier votre accès.' : 'Ask your facility to review your access.'}</p>
        <button type="button" onClick={logout}>{language === 'fr' ? 'Se déconnecter' : 'Sign out'}</button>
      </main>
    );
  }

  return (
    <div className="app-shell h-dvh overflow-hidden app-bg text-slate-900 flex flex-col pb-16 lg:pb-0">
      {/* Real-Time Omnipresent Emergency Broadcast System Banner & Response Overlay */}
      <EmergencyBroadcastBanner />

      {/* Top Bar Navigation */}
      <TopBar
        currentTab={currentTab}
        onSelectTab={setCurrentTab}
        language={language}
        onLanguageChange={setLanguage}
        role={role}
        onRoleChange={switchRole}
        onDataMutated={handleDataMutated}
        currentUser={currentUser}
        onLogout={() => {
          // The platform operator returns to /platform, facility staff and patients return to /login.
          const toPlatform = role === 'saas_admin' || role === 'platform_admin';
          logout();
          window.history.replaceState(null, '', toPlatform ? '/platform' : '/login');
        }}
        onOpenEmergencyModal={() => setIsEmergencyModalOpen(true)}
        onToggleMobileMenu={() => setIsMobileMenuOpen((prev) => !prev)}
        onQuickView={setQuickViewItem}
      />

      <div className="flex flex-1 min-h-0 overflow-hidden">
        {/* Left Sidebar Menu (Desktop Pinned + Mobile/Tablet Drawer) */}
        <Sidebar
          currentTab={currentTab}
          onSelectTab={setCurrentTab}
          language={language}
          role={role}
          roles={roles}
          isOpenMobile={isMobileMenuOpen}
          onCloseMobile={() => setIsMobileMenuOpen(false)}
        />

        {/* Main View Area */}
        <main className="app-main flex-1 min-w-0 overflow-y-auto">
        {role === 'patient' ? (
          <PatientPortal
            key={`patient-${dataVersion}-${language}`}
            ownRecordOnly
            language={language}
            onDataMutated={handleDataMutated}
          />
        ) : (
          <>
            <ApiAuthBanner language={language === 'fr' ? 'fr' : 'en'} />
            <FacilitySelector language={language === 'fr' ? 'fr' : 'en'} />
            {rbacToast && (
              <div
                role="alert"
                data-testid="rbac-toast"
                className="mx-4 sm:mx-6 lg:mx-8 mt-4 rounded-xl border border-amber-300 bg-amber-50 px-4 py-3 text-sm font-medium text-amber-900 flex items-center justify-between gap-3 shadow-sm"
              >
                <span>{rbacToast}</span>
                <button
                  type="button"
                  onClick={() => setRbacToast(null)}
                  className="text-xs font-semibold text-amber-800 hover:text-amber-950 cursor-pointer shrink-0"
                >
                  ✕
                </button>
              </div>
            )}
            {status === 'forbidden' && <NotAuthorisedPanel language={language} onHome={() => setCurrentTab(home)} />}
            {status === 'not-found' && <NotFoundPanel language={language} onHome={() => setCurrentTab(home)} />}
            {status === 'ok' && (<>
            {currentTab === 'dash-clinician' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="dash-clinician" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <ClinicianDashboard language={language} onNavigate={setCurrentTab} onQuickView={setQuickViewItem} />
              </RoleGuard>
            )}
            {currentTab === 'dash-nurse' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="dash-nurse" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <NurseDashboard language={language} onNavigate={setCurrentTab} onQuickView={setQuickViewItem} />
              </RoleGuard>
            )}
            {currentTab === 'dash-pharmacist' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="dash-pharmacist" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <PharmacistDashboard language={language} onNavigate={setCurrentTab} onQuickView={setQuickViewItem} />
              </RoleGuard>
            )}
            {currentTab === 'dash-lab' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="dash-lab" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <LabDashboard language={language} onNavigate={setCurrentTab} onQuickView={setQuickViewItem} />
              </RoleGuard>
            )}
            {currentTab === 'dash-radiographer' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="dash-radiographer" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <RadiographerDashboard language={language} onNavigate={setCurrentTab} onQuickView={setQuickViewItem} />
              </RoleGuard>
            )}
            {currentTab === 'dash-research' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="dash-research" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <ResearchDashboard language={language} onNavigate={setCurrentTab} onQuickView={setQuickViewItem} />
              </RoleGuard>
            )}
            {currentTab === 'dash-partner' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="dash-partner" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <PartnerDashboard language={language} onNavigate={setCurrentTab} onQuickView={setQuickViewItem} />
              </RoleGuard>
            )}
            {currentTab === 'dash-cashier' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="dash-cashier" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <CashierDashboard language={language} onNavigate={setCurrentTab} onQuickView={setQuickViewItem} />
              </RoleGuard>
            )}
            {currentTab === 'dash-accountant' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="dash-accountant" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <AccountantDashboard language={language} onNavigate={setCurrentTab} onQuickView={setQuickViewItem} />
              </RoleGuard>
            )}
            {currentTab === 'dash-hr' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="dash-hr" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <HrDashboard language={language} onNavigate={setCurrentTab} onQuickView={setQuickViewItem} />
              </RoleGuard>
            )}
            {currentTab === 'dash-admin' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="dash-admin" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <AdminDashboard language={language} onNavigate={setCurrentTab} onQuickView={setQuickViewItem} />
              </RoleGuard>
            )}
            {currentTab === 'dash-pharmacy' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="dash-pharmacy" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <PharmacyAdminDashboard language={language} onNavigate={setCurrentTab} onQuickView={setQuickViewItem} />
              </RoleGuard>
            )}
            {currentTab === 'dash-imaging' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="dash-imaging" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <ImagingAdminDashboard language={language} onNavigate={setCurrentTab} onQuickView={setQuickViewItem} />
              </RoleGuard>
            )}
            {currentTab === 'dash-laboratory' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="dash-laboratory" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <LaboratoryAdminDashboard language={language} onNavigate={setCurrentTab} onQuickView={setQuickViewItem} />
              </RoleGuard>
            )}
            {currentTab === 'facility' && (
              <FacilityOverview
                key={`facility-${dataVersion}-${language}`}
                language={language}
                onOpenEmergencyModal={() => setIsEmergencyModalOpen(true)}
                onSelectTab={setCurrentTab}
              />
            )}

            {currentTab === 'triage' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="triage" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <TriageStation
                  key={`triage-${language}`}
                  language={language}
                  initialPatientId={triagePatientId}
                  onSelectPatientForConsult={handleSelectPatientForConsult}
                  onDataMutated={handleDataMutated}
                />
              </RoleGuard>
            )}

            {currentTab === 'ed-board' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="ed-board" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <EmergencyDepartmentBoard key={`ed-board-${dataVersion}-${language}`} language={language === 'fr' ? 'fr' : 'en'} roles={roles} onQuickView={setQuickViewItem} onRequestAdmission={setAdmissionFor} />
              </RoleGuard>
            )}
            {currentTab === 'operating-theatre' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="operating-theatre" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <OperatingTheatreBoard key={`operating-theatre-${dataVersion}-${language}`} language={language === 'fr' ? 'fr' : 'en'} roles={roles} onQuickView={setQuickViewItem} />
              </RoleGuard>
            )}

            {currentTab === 'consult' && (
              <div
                role="dialog"
                aria-modal="true"
                aria-label={language === 'fr' ? 'Consultation médicale' : 'Clinical consultation'}
                onKeyDown={(e) => { if (e.key === 'Escape') setCurrentTab(lastNonConsultTab.current || home); }}
                className="fixed inset-0 z-50 flex items-center justify-center p-3 sm:p-6 bg-slate-950/40 backdrop-blur-xs overflow-y-auto"
                onClick={(e) => {
                  if (e.target === e.currentTarget) setCurrentTab(lastNonConsultTab.current || home);
                }}
              >
                <div className="relative w-full max-w-5xl max-h-[92vh] flex flex-col bg-white/98 backdrop-blur-2xl rounded-2xl border border-slate-200/90 shadow-2xl overflow-hidden">
                  <div className="flex items-center justify-between px-5 py-3.5 border-b border-slate-200/80 bg-slate-50/80 shrink-0">
                    <div className="flex items-center gap-2">
                      <span className="w-8 h-8 rounded-lg bg-[#1d4f91]/10 text-[#1d4f91] flex items-center justify-center font-semibold text-sm">🩺</span>
                      <h2 className="text-sm font-semibold text-slate-900">
                        {language === 'fr' ? 'Session de consultation médicale' : 'Clinical Consultation Session'}
                      </h2>
                    </div>
                    <button
                      type="button"
                      onClick={() => setCurrentTab(lastNonConsultTab.current || home)}
                      className="w-8 h-8 inline-flex items-center justify-center rounded-lg text-slate-500 hover:bg-slate-200 hover:text-slate-900 transition-colors cursor-pointer"
                      aria-label={language === 'fr' ? 'Fermer la consultation' : 'Close consultation'}
                    >
                      ✕
                    </button>
                  </div>
                  <div className="flex-1 overflow-y-auto p-4 sm:p-6">
                    <DoctorConsultation
                      key={`consult-${language}`}
                      language={language}
                      selectedPatientId={selectedPatientId}
                      onSelectPatient={setSelectedPatientId}
                      onOpenEncounterSlip={setActiveSlipEncounter}
                      onDataMutated={handleDataMutated}
                      onRequestAdmission={setAdmissionFor}
                    />
                  </div>
                </div>
              </div>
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
                // Not keyed on dataVersion: a saved nursing round must not remount the screen (it closed the rounds dialog and dropped the NEWS2 escalation).
                key={`ipd-${language}`}
                onOpenPaediatrics={canSeeTab(roles, 'paediatrics') ? (id) => { setPaedsPatientId(id); setCurrentTab('paediatrics'); } : undefined}
                onOpenMar={canSeeTab(roles, 'emar') ? (id) => { setMarPatientId(id); setCurrentTab('emar'); } : undefined}
                language={language}
                // A nurse cannot open the consultation: no dead "Consult" button on the bed card.
                onSelectPatientForConsult={canSeeTab(roles, 'consult') ? handleSelectPatientForConsult : undefined}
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

            {currentTab === 'radiology' && (
              <LabImagingWorkflow
                key={`radiology-${dataVersion}-${language}`}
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
            {currentTab === 'revenue-analytics' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="revenue-analytics" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <RevenueAnalyticsDashboard key={`revenue-analytics-${dataVersion}-${language}`} language={language === 'fr' ? 'fr' : 'en'} onNavigate={setCurrentTab} />
              </RoleGuard>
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
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="intake" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <ClinicalIntakeWizard
                  key={`intake-${dataVersion}-${language}`}
                  language={language}
                  onDataMutated={handleDataMutated}
                />
              </RoleGuard>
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

            {DESKS.map((d) => currentTab === `desk-${d}` && <DeskQueue key={`desk-${d}`} desk={d} role={role} roles={roles} language={language === 'fr' ? 'fr' : 'en'} onStartTriage={(id) => { setTriagePatientId(id); setCurrentTab('triage'); }} onOpenConsult={handleSelectPatientForConsult} />)}
            {currentTab === 'standards' && <StandardsAssessmentScreen role={role} roles={roles} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab.startsWith('reg-') && getRegisterModule(currentTab.slice(4)) && (
              <RegisterModuleScreen key={currentTab} def={getRegisterModule(currentTab.slice(4))!} role={role} roles={roles} language={language === 'fr' ? 'fr' : 'en'} />
            )}
            {currentTab.startsWith('clin-') && getClinicalModule(currentTab.slice(5)) && (
              <ClinicalFormsScreen key={currentTab} def={getClinicalModule(currentTab.slice(5))!} role={role} roles={roles} language={language === 'fr' ? 'fr' : 'en'} />
            )}
            {currentTab === 'prices-setup' && <PricesAndSetup key="prices-setup" role={role} roles={roles} language={language === 'fr' ? 'fr' : 'en'} onNavigateTab={setCurrentTab} />}
            {currentTab === 'platform-pricing' && <PlatformPricing key="platform-pricing" role={role} roles={roles} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'approvals' && (navFlagOn('revenue_cycle') || navFlagOn('orders_medication')) && <ApprovalsInbox key="approvals-inbox" role={role} roles={roles} language={language === 'fr' ? 'fr' : 'en'} onOpen={setCurrentTab} />}
            {currentTab === 'approvals' && (roles.includes('admin') || roles.includes('saas_admin')) && <Approvals key="approvals" language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'salaries-setup' && <SalarySetup key="salaries-setup" role={role} roles={roles} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'money-controls' && <MoneyControlsPanel key="money-controls" role={role} roles={roles} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'paediatrics' && <PaediatricsScreen key={`paeds-${paedsPatientId ?? 'none'}`} language={language === 'fr' ? 'fr' : 'en'} roles={roles} patientId={paedsPatientId} />}
            {currentTab === 'emar' && <MedicationRounds key={`emar-${marPatientId ?? 'all'}`} language={language === 'fr' ? 'fr' : 'en'} roles={roles} patientId={marPatientId} />}
            {currentTab === 'handover' && <ShiftHandover key="handover" language={language === 'fr' ? 'fr' : 'en'} roles={roles} />}
            {currentTab === 'my-shifts' && <MyShifts key="my-shifts" language={language === 'fr' ? 'fr' : 'en'} roles={roles} />}
            {currentTab === 'scheduling-desk' && <SchedulingDeskPanel key="scheduling-desk" role={role} roles={roles} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'ordering-desk' && <OrderingDeskPanel key="ordering-desk" role={role} roles={roles} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'payroll-approval' && <PayrollRunPanel key="payroll-approval" roles={roles} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'rule-policies' && <RulePoliciesPanel key="rule-policies" role={role} roles={roles} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'facility-offer' && <FacilityOfferOnboarding key="facility-offer" role={role} roles={roles} language={language === 'fr' ? 'fr' : 'en'} onFinish={() => setCurrentTab('catalogue')} />}
            {currentTab === 'master-catalogue' && <MasterCataloguePlatform key="master-catalogue" role={role} roles={roles} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'catalogue' && <CatalogueManager key="catalogue" role={role} roles={roles} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'api-access' && <ApiAccessAdmin key={`api-access-${dataVersion}`} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'go-live' && <><GoLiveDashboard key={`go-live-${dataVersion}`} language={language === 'fr' ? 'fr' : 'en'} />{role === 'admin' && <div className="max-w-6xl mx-auto p-4 md:p-6"><MySubscriptionPanel language={language === 'fr' ? 'fr' : 'en'} /></div>}</>}
            {currentTab === 'deid-exports' && <><DeidExportAdmin key={`deid-exports-${dataVersion}`} language={language === 'fr' ? 'fr' : 'en'} /><div className="max-w-6xl mx-auto p-4 md:p-6"><ResearchOpsPanels language={language === 'fr' ? 'fr' : 'en'} /></div></>}
            {currentTab === 'data-import' && <DataImportAdmin key={`data-import-${dataVersion}`} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'tenant-onboarding' && <TenantOnboardingWizard key={`tenant-onboarding-${dataVersion}`} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'procurement-biomed' && <ProcurementBiomedHub key="procurement-biomed" roles={roles} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'cold-chain-calculators' && <ColdChainCalculatorsHub key="cold-chain-calculators" roles={roles} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'vps-operations' && <SpringBootOperationsDeck key={`vps-operations-${dataVersion}`} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'user-memberships' && <UserMembershipsAdmin key={`user-memberships-${dataVersion}`} language={language === 'fr' ? 'fr' : 'en'} />}
            {currentTab === 'sync-review' && <SyncReviewQueue key={`sync-review-${dataVersion}`} language={language === 'fr' ? 'fr' : 'en'} />}

            {currentTab === 'pharmacy-data-engine' && (
              <PharmacyDataEngineView key={`pharmacy-engine-${dataVersion}-${language}`} language={language} onNavigateTab={setCurrentTab} />
            )}

            {currentTab === 'access-audit-log' && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab="access-audit-log" onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <AccessAuditLogDashboard key={`access-audit-${dataVersion}-${language}`} language={language === 'fr' ? 'fr' : 'en'} roles={roles} />
              </RoleGuard>
            )}

            {(currentTab === 'system' || currentTab === 'audit') && (
              <SystemAdminHub key={`system-${dataVersion}-${language}`} language={language} />
            )}

            {PLATFORM_VIEWS[currentTab] && (
              <RoleGuard roles={roles} currentTab={currentTab} requiredTab={currentTab} onRedirect={handleRoleGuardRedirect} language={language === 'fr' ? 'fr' : 'en'}>
                <SaasPlatformAdmin
                  key={`${currentTab}-${dataVersion}-${language}`}
                  view={PLATFORM_VIEWS[currentTab]}
                  language={language}
                  onSelectTab={setCurrentTab}
                  onDataMutated={handleDataMutated}
                />
              </RoleGuard>
            )}

            </>)}
          </>
        )}
        <WorkspaceFooter language={language} />
        </main>
      </div>

      {/* Mobile Sticky Thumb Bottom Bar (for viewports < 1024px) */}
      {role !== 'patient' && (
        <nav className="lg:hidden no-print fixed bottom-0 left-0 right-0 z-40 glass-bar border-t grid grid-cols-6 items-center h-16 px-1">
          {bottomBarTabs(role, roles, navFlagOn).map((tb) => {
            const Icon = tb.icon;
            const active = currentTab === tb.id;
            return (
              <button
                key={tb.id}
                data-tab={tb.id}
                aria-label={language === 'fr' ? tb.fr : tb.en}
                aria-current={active ? 'page' : undefined}
                onClick={() => setCurrentTab(tb.id)}
                className={`flex flex-col items-center justify-center h-full min-h-[44px] cursor-pointer ${active ? 'text-teal-800 font-semibold' : 'text-slate-600 hover:text-slate-900'}`}
              >
                <Icon className="w-4 h-4" />
                <span className="text-xs tracking-tight mt-1 truncate max-w-full px-0.5">{language === 'fr' ? (tb.short?.fr ?? tb.fr) : (tb.short?.en ?? tb.en)}</span>
              </button>
            );
          })}

          {/* Universal All Modules Drawer Trigger on Mobile */}
          <button
            onClick={() => setIsMobileMenuOpen(true)}
            className="flex flex-col items-center justify-center h-full min-h-[44px] text-slate-600 dark:text-slate-300 hover:text-teal-700 dark:hover:text-teal-400 font-semibold cursor-pointer"
          >
            <LayoutGrid className="w-4 h-4" />
            <span className="text-xs tracking-tight mt-1 truncate">{language === 'fr' ? 'Menu' : 'Menu'}</span>
          </button>
        </nav>
      )}

      {/* Admission request (from the consultation or the ED board): rendered after the consultation modal so it opens on top of it. */}
      {admissionFor && (
        <AdmissionRequestDialog
          patientId={admissionFor}
          patientName={offlineDb.getPatients().find((p) => p.id === admissionFor)?.fullName}
          language={language === 'fr' ? 'fr' : 'en'}
          onClose={() => setAdmissionFor(null)}
        />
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

      {/* Global Frosted-Glass Quick-View Slide-Over Drawer */}
      <QuickViewDrawer
        item={quickViewItem}
        language={language}
        roles={roles}
        onClose={() => setQuickViewItem(null)}
        onNavigate={setCurrentTab}
        onOpenConsult={handleSelectPatientForConsult}
      />

    </div>
  );
}
