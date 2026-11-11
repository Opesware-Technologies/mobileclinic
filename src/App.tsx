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
import { ClinicianCommunication } from './components/ClinicianCommunication.tsx';
import { SystemAdminHub } from './components/SystemAdminHub.tsx';
import { LoginView } from './components/LoginView.tsx';
import { PublicHealthAlerts } from './components/PublicHealthAlerts.tsx';
import { RemoteConsult } from './components/RemoteConsult.tsx';
import { Sidebar } from './components/Sidebar.tsx';
import { useAuth } from './context/AuthContext.tsx';
import { Users, FileText, Network, Bed, Wallet, MessageSquare, TestTube2, Settings, BellRing, Video } from 'lucide-react';

export default function App() {
  const { currentUser, isAuthenticated, role, logout, switchRole } = useAuth();
  const [language, setLanguage] = useState<Language>('en');
  const [currentTab, setCurrentTab] = useState<string>('triage');
  const [selectedPatientId, setSelectedPatientId] = useState<string>('p-103'); // starts with queued emergency case
  const [activeSlipEncounter, setActiveSlipEncounter] = useState<ClinicalEncounter | null>(null);
  const [darkMode, setDarkMode] = useState<boolean>(false);
  const [dataVersion, setDataVersion] = useState<number>(0);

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
    if (role === 'admin' && (currentTab === 'triage' || currentTab === 'consult' || currentTab === 'followups')) {
      setCurrentTab('reports');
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
      setCurrentTab('reports');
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
      />

      <div className="flex flex-1 overflow-hidden">
        {/* Left Sidebar Menu */}
        <Sidebar
          currentTab={currentTab}
          onSelectTab={setCurrentTab}
          language={language}
          role={role}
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

            {currentTab === 'followups' && (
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
              />
            )}

            {currentTab === 'clinics' && (
              <SpecializedClinics
                key={`clinics-${dataVersion}-${language}`}
                language={language}
              />
            )}

            {currentTab === 'lab' && (
              <LabImagingWorkflow
                key={`lab-${dataVersion}-${language}`}
                language={language}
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

            {currentTab === 'reports' && (
              <OutreachReports
                key={`reports-${dataVersion}-${language}`}
                language={language}
              />
            )}

            {currentTab === 'system' && (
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
              />
            )}

            {currentTab === 'telehealth' && (
              <RemoteConsult
                key={`telehealth-${dataVersion}-${language}`}
                language={language}
              />
            )}
          </>
        )}
        </main>
      </div>

      {/* Mobile Sticky Thumb Bottom Bar (for viewports < 1024px) */}
      {role === 'clinician' && (
        <nav className="lg:hidden no-print fixed bottom-0 left-0 right-0 z-40 bg-white/95 dark:bg-slate-900/95 backdrop-blur-md border-t border-slate-200 dark:border-slate-800 grid grid-cols-7 items-center h-16 px-0.5">
          <button
            onClick={() => setCurrentTab('triage')}
            className={`flex flex-col items-center justify-center h-full min-h-[44px] ${
              currentTab === 'triage'
                ? 'text-teal-600 dark:text-teal-400 font-semibold'
                : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
            }`}
          >
            <ClipboardList className="w-4 h-4" />
            <span className="text-[8.5px] tracking-tight mt-1 truncate max-w-[48px]">
              Triage
            </span>
          </button>

          <button
            onClick={() => setCurrentTab('consult')}
            className={`flex flex-col items-center justify-center h-full min-h-[44px] ${
              currentTab === 'consult'
                ? 'text-teal-600 dark:text-teal-400 font-semibold'
                : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
            }`}
          >
            <Stethoscope className="w-4 h-4" />
            <span className="text-[8.5px] tracking-tight mt-1 truncate max-w-[48px]">
              Consult
            </span>
          </button>

          <button
            onClick={() => setCurrentTab('directory')}
            className={`flex flex-col items-center justify-center h-full min-h-[44px] ${
              currentTab === 'directory'
                ? 'text-teal-600 dark:text-teal-400 font-semibold'
                : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
            }`}
          >
            <Users className="w-4 h-4" />
            <span className="text-[8.5px] tracking-tight mt-1 truncate max-w-[48px]">
              Directory
            </span>
          </button>

          <button
            onClick={() => setCurrentTab('followups')}
            className={`flex flex-col items-center justify-center h-full min-h-[44px] ${
              currentTab === 'followups'
                ? 'text-teal-600 dark:text-teal-400 font-semibold'
                : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
            }`}
          >
            <CalendarCheck className="w-4 h-4" />
            <span className="text-[8.5px] tracking-tight mt-1 truncate max-w-[48px]">
              Follow-Up
            </span>
          </button>

          <button
            onClick={() => setCurrentTab('pharmacy')}
            className={`flex flex-col items-center justify-center h-full min-h-[44px] ${
              currentTab === 'pharmacy'
                ? 'text-teal-600 dark:text-teal-400 font-semibold'
                : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
            }`}
          >
            <PackageCheck className="w-4 h-4" />
            <span className="text-[8.5px] tracking-tight mt-1 truncate max-w-[48px]">
              Pharmacy
            </span>
          </button>

          <button
            onClick={() => setCurrentTab('reports')}
            className={`flex flex-col items-center justify-center h-full min-h-[44px] ${
              currentTab === 'reports'
                ? 'text-teal-600 dark:text-teal-400 font-semibold'
                : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
            }`}
          >
            <FileBarChart2 className="w-4 h-4" />
            <span className="text-[8.5px] tracking-tight mt-1 truncate max-w-[48px]">
              Reports
            </span>
          </button>

          <button
            onClick={() => setCurrentTab('sync')}
            className={`flex flex-col items-center justify-center h-full min-h-[44px] relative ${
              currentTab === 'sync'
                ? 'text-teal-600 dark:text-teal-400 font-semibold'
                : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
            }`}
          >
            <CloudUpload className="w-4 h-4" />
            <span className="text-[8.5px] tracking-tight mt-1 truncate max-w-[48px]">
              Sync
            </span>
            {pendingSyncCount > 0 && (
              <span className="absolute top-1 right-1.5 w-3.5 h-3.5 rounded-full bg-amber-500 text-white font-mono text-[8px] font-bold flex items-center justify-center">
                {pendingSyncCount}
              </span>
            )}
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
