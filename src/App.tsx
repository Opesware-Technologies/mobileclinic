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
} from 'lucide-react';
import { Language, AppRole, ClinicalEncounter } from './types/index.ts';
import { translations } from './i18n/translations.ts';
import { TopBar } from './components/TopBar.tsx';
import { TriageStation } from './components/TriageStation.tsx';
import { DoctorConsultation } from './components/DoctorConsultation.tsx';
import { FollowUpTracker } from './components/FollowUpTracker.tsx';
import { PharmacyInventory } from './components/PharmacyInventory.tsx';
import { PatientPortal } from './components/PatientPortal.tsx';
import { OutreachReports } from './components/OutreachReports.tsx';
import { EncounterSlipModal } from './components/EncounterSlipModal.tsx';

export default function App() {
  const [language, setLanguage] = useState<Language>('en');
  const [role, setRole] = useState<AppRole>('clinician');
  const [currentTab, setCurrentTab] = useState<string>('triage');
  const [selectedPatientId, setSelectedPatientId] = useState<string>('p-103'); // starts with queued emergency case
  const [activeSlipEncounter, setActiveSlipEncounter] = useState<ClinicalEncounter | null>(null);
  const [darkMode, setDarkMode] = useState<boolean>(false);
  const [dataVersion, setDataVersion] = useState<number>(0);

  const t = translations[language];

  // Dark mode effect
  useEffect(() => {
    if (darkMode) {
      document.documentElement.classList.add('dark');
    } else {
      document.documentElement.classList.remove('dark');
    }
  }, [darkMode]);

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

  return (
    <div className="min-h-screen bg-slate-50 dark:bg-slate-950 text-slate-900 dark:text-slate-100 transition-colors flex flex-col pb-16 lg:pb-0">
      {/* Offline Status Top Alert Strip (Quiet, unboxed) */}
      <div className="no-print bg-teal-700 dark:bg-teal-900 text-white text-[11px] font-medium py-1 px-4 text-center flex items-center justify-center gap-2">
        <Database className="w-3.5 h-3.5 text-teal-200" />
        <span>{t.offlineStatus}</span>
        <span className="text-teal-200">·</span>
        <span>100% field operational without internet</span>
      </div>

      {/* Top Bar Navigation */}
      <TopBar
        currentTab={currentTab}
        onSelectTab={setCurrentTab}
        language={language}
        onLanguageChange={setLanguage}
        role={role}
        onRoleChange={setRole}
        darkMode={darkMode}
        onToggleDarkMode={handleToggleDarkMode}
        onDataMutated={handleDataMutated}
      />

      {/* Main View Area */}
      <main className="flex-1">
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

            {currentTab === 'followups' && (
              <FollowUpTracker
                key={`followups-${dataVersion}-${language}`}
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

            {currentTab === 'reports' && (
              <OutreachReports
                key={`reports-${dataVersion}-${language}`}
                language={language}
              />
            )}
          </>
        )}
      </main>

      {/* Mobile Sticky Thumb Bottom Bar (for viewports < 1024px) */}
      {role === 'clinician' && (
        <nav className="lg:hidden no-print fixed bottom-0 left-0 right-0 z-40 bg-white/95 dark:bg-slate-900/95 backdrop-blur-md border-t border-slate-200 dark:border-slate-800 grid grid-cols-5 items-center h-16 px-1">
          <button
            onClick={() => setCurrentTab('triage')}
            className={`flex flex-col items-center justify-center h-full min-h-[44px] ${
              currentTab === 'triage'
                ? 'text-teal-600 dark:text-teal-400 font-semibold'
                : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
            }`}
          >
            <ClipboardList className="w-4 h-4" />
            <span className="text-[10px] tracking-tight mt-1 truncate max-w-[60px]">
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
            <span className="text-[10px] tracking-tight mt-1 truncate max-w-[60px]">
              Consult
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
            <span className="text-[10px] tracking-tight mt-1 truncate max-w-[60px]">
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
            <span className="text-[10px] tracking-tight mt-1 truncate max-w-[60px]">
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
            <span className="text-[10px] tracking-tight mt-1 truncate max-w-[60px]">
              Reports
            </span>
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
