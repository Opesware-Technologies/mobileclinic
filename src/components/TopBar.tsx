/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Top Bar Navigation
 * Opes Health Systems
 */

import React, { useState } from 'react';
import {
  Database,
  Download,
  Upload,
  Globe,
  Sun,
  Moon,
  UserCheck,
  Stethoscope,
  HeartPulse,
  ClipboardList,
  CalendarCheck,
  PackageCheck,
  FileBarChart2,
  HardDriveDownload,
} from 'lucide-react';
import { Language, AppRole } from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';

interface TopBarProps {
  currentTab: string;
  onSelectTab: (tab: string) => void;
  language: Language;
  onLanguageChange: (lang: Language) => void;
  role: AppRole;
  onRoleChange: (role: AppRole) => void;
  darkMode: boolean;
  onToggleDarkMode: () => void;
  onDataMutated: () => void;
}

export const TopBar: React.FC<TopBarProps> = ({
  currentTab,
  onSelectTab,
  language,
  onLanguageChange,
  role,
  onRoleChange,
  darkMode,
  onToggleDarkMode,
  onDataMutated,
}) => {
  const [showBackupModal, setShowBackupModal] = useState(false);
  const [importStatus, setImportStatus] = useState<string | null>(null);
  const t = translations[language];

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
        setImportStatus('Data restored successfully!');
        onDataMutated();
        setTimeout(() => {
          setShowBackupModal(false);
          setImportStatus(null);
        }, 1200);
      } else {
        setImportStatus('Failed to restore. Invalid JSON structure.');
      }
    };
    reader.readAsText(file);
  };

  return (
    <>
      <header className="no-print sticky top-0 z-40 bg-white/95 dark:bg-slate-900/95 backdrop-blur-md border-b border-slate-200 dark:border-slate-800">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 flex items-center justify-between gap-8 h-16">
          {/* Zone 1: Wordmark and Brand (Single element with unboxed subtitle) */}
          <div className="flex items-center gap-3 shrink-0">
            <div className="w-9 h-9 rounded-lg bg-teal-600 dark:bg-teal-500 flex items-center justify-center text-white shadow-sm">
              <HeartPulse className="w-5 h-5" />
            </div>
            <div>
              <span className="text-lg font-bold tracking-tight text-slate-900 dark:text-white whitespace-nowrap block leading-none">
                {t.brandTitle}
              </span>
              <span className="text-[11px] font-medium text-slate-500 dark:text-slate-400 block mt-0.5 whitespace-nowrap">
                {t.brandSubtitle}
              </span>
            </div>
          </div>

          {/* Zone 2: Navigation Links (Single line text links) */}
          {role === 'clinician' ? (
            <nav className="hidden lg:flex items-center gap-6 text-sm font-medium text-slate-600 dark:text-slate-300">
              <button
                onClick={() => onSelectTab('triage')}
                className={`flex items-center gap-1.5 py-1 transition-colors whitespace-nowrap shrink-0 border-b-2 ${
                  currentTab === 'triage'
                    ? 'border-teal-600 text-teal-600 dark:text-teal-400 dark:border-teal-400 font-semibold'
                    : 'border-transparent hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                <ClipboardList className="w-4 h-4" />
                {t.navTriage}
              </button>

              <button
                onClick={() => onSelectTab('consult')}
                className={`flex items-center gap-1.5 py-1 transition-colors whitespace-nowrap shrink-0 border-b-2 ${
                  currentTab === 'consult'
                    ? 'border-teal-600 text-teal-600 dark:text-teal-400 dark:border-teal-400 font-semibold'
                    : 'border-transparent hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                <Stethoscope className="w-4 h-4" />
                {t.navConsult}
              </button>

              <button
                onClick={() => onSelectTab('followups')}
                className={`flex items-center gap-1.5 py-1 transition-colors whitespace-nowrap shrink-0 border-b-2 ${
                  currentTab === 'followups'
                    ? 'border-teal-600 text-teal-600 dark:text-teal-400 dark:border-teal-400 font-semibold'
                    : 'border-transparent hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                <CalendarCheck className="w-4 h-4" />
                {t.navFollowUps}
              </button>

              <button
                onClick={() => onSelectTab('pharmacy')}
                className={`flex items-center gap-1.5 py-1 transition-colors whitespace-nowrap shrink-0 border-b-2 ${
                  currentTab === 'pharmacy'
                    ? 'border-teal-600 text-teal-600 dark:text-teal-400 dark:border-teal-400 font-semibold'
                    : 'border-transparent hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                <PackageCheck className="w-4 h-4" />
                {t.navPharmacy}
              </button>

              <button
                onClick={() => onSelectTab('reports')}
                className={`flex items-center gap-1.5 py-1 transition-colors whitespace-nowrap shrink-0 border-b-2 ${
                  currentTab === 'reports'
                    ? 'border-teal-600 text-teal-600 dark:text-teal-400 dark:border-teal-400 font-semibold'
                    : 'border-transparent hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                <FileBarChart2 className="w-4 h-4" />
                {t.navReports}
              </button>
            </nav>
          ) : (
            <div className="hidden lg:flex items-center text-sm font-medium text-slate-600 dark:text-slate-300">
              <span className="text-teal-600 dark:text-teal-400 font-semibold">
                {t.patientPortalTitle}
              </span>
            </div>
          )}

          {/* Zone 3: Controls & Primary Actions */}
          <div className="flex items-center gap-2.5 shrink-0">
            {/* Offline SQL Status & Direct Dump Button */}
            <button
              onClick={handleDownloadSql}
              title="Download offline SQL dump of all patient and clinical data"
              className="hidden sm:flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg border border-slate-200 dark:border-slate-800 text-xs font-medium text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800/60 transition-colors whitespace-nowrap shrink-0"
            >
              <Database className="w-3.5 h-3.5 text-teal-600 dark:text-teal-400" />
              <span>.SQL Dump</span>
            </button>

            {/* Backup / Restore Modal Trigger */}
            <button
              onClick={() => setShowBackupModal(true)}
              title="Backup or restore offline clinic data"
              className="p-2 rounded-lg text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors"
            >
              <HardDriveDownload className="w-4 h-4" />
            </button>

            {/* Trilingual Switcher */}
            <div className="flex items-center bg-slate-100 dark:bg-slate-800 p-0.5 rounded-lg text-xs font-medium">
              <button
                onClick={() => onLanguageChange('en')}
                className={`px-2 py-1 rounded-md transition-colors ${
                  language === 'en'
                    ? 'bg-white dark:bg-slate-700 text-teal-700 dark:text-teal-300 shadow-xs font-semibold'
                    : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                EN
              </button>
              <button
                onClick={() => onLanguageChange('fr')}
                className={`px-2 py-1 rounded-md transition-colors ${
                  language === 'fr'
                    ? 'bg-white dark:bg-slate-700 text-teal-700 dark:text-teal-300 shadow-xs font-semibold'
                    : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                FR
              </button>
              <button
                onClick={() => onLanguageChange('es')}
                className={`px-2 py-1 rounded-md transition-colors ${
                  language === 'es'
                    ? 'bg-white dark:bg-slate-700 text-teal-700 dark:text-teal-300 shadow-xs font-semibold'
                    : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                ES
              </button>
            </div>

            {/* Dark Mode Toggle */}
            <button
              onClick={onToggleDarkMode}
              className="p-2 rounded-lg text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors"
              title={darkMode ? 'Switch to Light Mode' : 'Switch to Dark Mode'}
            >
              {darkMode ? <Sun className="w-4 h-4 text-amber-400" /> : <Moon className="w-4 h-4" />}
            </button>

            {/* Role Switcher (Primary Action) */}
            <button
              onClick={() => onRoleChange(role === 'clinician' ? 'patient' : 'clinician')}
              className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-medium bg-teal-600 hover:bg-teal-700 text-white transition-colors shadow-xs whitespace-nowrap shrink-0"
            >
              {role === 'clinician' ? (
                <>
                  <UserCheck className="w-3.5 h-3.5" />
                  <span>{t.patientMode}</span>
                </>
              ) : (
                <>
                  <Stethoscope className="w-3.5 h-3.5" />
                  <span>{t.clinicianMode}</span>
                </>
              )}
            </button>
          </div>
        </div>
      </header>

      {/* Backup & Restore Modal */}
      {showBackupModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/50 backdrop-blur-xs">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-md w-full p-6 shadow-xl border border-slate-200 dark:border-slate-800">
            <div className="flex items-center justify-between pb-4 border-b border-slate-100 dark:border-slate-800">
              <div className="flex items-center gap-2">
                <Database className="w-5 h-5 text-teal-600" />
                <h3 className="text-base font-semibold text-slate-900 dark:text-white">
                  Offline Database & Backup
                </h3>
              </div>
              <button
                onClick={() => setShowBackupModal(false)}
                className="text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 text-sm font-semibold p-1"
              >
                ✕
              </button>
            </div>

            <div className="py-4 space-y-4">
              <p className="text-xs text-slate-600 dark:text-slate-400 leading-relaxed">
                Mobileclinic stores all clinical data directly in your browser’s local SQL engine. You can operate completely offline with no network connection.
              </p>

              <div className="grid grid-cols-2 gap-3">
                <button
                  onClick={handleDownloadSql}
                  className="flex flex-col items-center justify-center p-3.5 rounded-xl border border-slate-200 dark:border-slate-800 hover:border-teal-500 dark:hover:border-teal-500 bg-slate-50 dark:bg-slate-800/50 transition-colors text-center"
                >
                  <Download className="w-5 h-5 text-teal-600 mb-1.5" />
                  <span className="text-xs font-semibold text-slate-900 dark:text-white">
                    {t.exportSql}
                  </span>
                  <span className="text-[10px] text-slate-500 dark:text-slate-400 mt-0.5">
                    Standard SQL script
                  </span>
                </button>

                <button
                  onClick={handleDownloadJson}
                  className="flex flex-col items-center justify-center p-3.5 rounded-xl border border-slate-200 dark:border-slate-800 hover:border-teal-500 dark:hover:border-teal-500 bg-slate-50 dark:bg-slate-800/50 transition-colors text-center"
                >
                  <Download className="w-5 h-5 text-blue-600 mb-1.5" />
                  <span className="text-xs font-semibold text-slate-900 dark:text-white">
                    {t.exportJson}
                  </span>
                  <span className="text-[10px] text-slate-500 dark:text-slate-400 mt-0.5">
                    Portable JSON snapshot
                  </span>
                </button>
              </div>

              <div className="pt-2 border-t border-slate-100 dark:border-slate-800">
                <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1.5">
                  {t.importData}
                </label>
                <label className="flex items-center justify-center gap-2 p-3 rounded-xl border-2 border-dashed border-slate-200 dark:border-slate-800 hover:border-teal-500 dark:hover:border-teal-500 cursor-pointer bg-slate-50/50 dark:bg-slate-800/30 transition-colors">
                  <Upload className="w-4 h-4 text-slate-500" />
                  <span className="text-xs text-slate-600 dark:text-slate-300">
                    Upload .json backup file
                  </span>
                  <input
                    type="file"
                    accept=".json"
                    onChange={handleFileUpload}
                    className="hidden"
                  />
                </label>
              </div>

              {importStatus && (
                <p className="text-xs text-center font-medium text-teal-600 dark:text-teal-400 mt-2">
                  {importStatus}
                </p>
              )}
            </div>

            <div className="pt-3 border-t border-slate-100 dark:border-slate-800 flex justify-end">
              <button
                onClick={() => setShowBackupModal(false)}
                className="px-4 py-2 text-xs font-medium text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800 rounded-lg transition-colors"
              >
                {t.close}
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
};
