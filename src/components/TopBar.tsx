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
  CloudUpload,
  Users,
  FileText,
  Network,
  Bed,
  Wallet,
  MessageSquare,
  TestTube2,
  LayoutGrid,
  ChevronDown,
  Settings,
  BellRing,
  Video,
} from 'lucide-react';
import { Language, AppRole, UserAccount } from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import {
  LogOut,
  Building2,
  ShieldCheck,
  Cpu,
} from 'lucide-react';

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
  currentUser?: UserAccount | null;
  onLogout?: () => void;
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
  currentUser,
  onLogout,
}) => {
  const [showBackupModal, setShowBackupModal] = useState(false);
  const [importStatus, setImportStatus] = useState<string | null>(null);
  const t = translations[language];
  const pendingSyncCount = offlineDb.getPendingSyncCount();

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

          {/* Zone 2: Navigation Links (Comprehensive Hospital SaaS Modules) */}
          {role === 'clinician' ? (
            <nav className="hidden lg:flex items-center gap-6 text-[10px] font-extrabold text-slate-500 dark:text-slate-400 uppercase tracking-tighter">
              {/* Group: Clinical */}
              <div className="flex items-center gap-4 pr-4 border-r border-slate-200 dark:border-slate-800">
                {[
                  { id: 'triage', label: t.navTriage, icon: ClipboardList },
                  { id: 'consult', label: t.navConsult, icon: Stethoscope },
                  { id: 'ipd', label: 'Ward/IPD', icon: Bed },
                  { id: 'clinics', label: 'Programs', icon: HeartPulse },
                  { id: 'telehealth', label: 'Telehealth', icon: Video },
                ].map(tab => (
                  <button
                    key={tab.id}
                    onClick={() => onSelectTab(tab.id)}
                    className={`flex flex-col items-center gap-1 transition-colors relative py-1 ${
                      currentTab === tab.id ? 'text-teal-600 dark:text-teal-400' : 'hover:text-slate-900 dark:hover:text-white'
                    }`}
                  >
                    <tab.icon className="w-3.5 h-3.5" />
                    <span className="whitespace-nowrap">{tab.label}</span>
                    {currentTab === tab.id && (
                      <div className="absolute -bottom-2.5 left-0 right-0 h-0.5 bg-teal-600 rounded-full" />
                    )}
                  </button>
                ))}
              </div>

              {/* Group: Diagnostics & Services */}
              <div className="flex items-center gap-4 px-4 border-r border-slate-200 dark:border-slate-800">
                {[
                  { id: 'lab', label: 'Lab/Rad', icon: TestTube2 },
                  { id: 'pharmacy', label: 'Pharmacy', icon: PackageCheck },
                ].map(tab => (
                  <button
                    key={tab.id}
                    onClick={() => onSelectTab(tab.id)}
                    className={`flex flex-col items-center gap-1 transition-colors relative py-1 ${
                      currentTab === tab.id ? 'text-teal-600 dark:text-teal-400' : 'hover:text-slate-900 dark:hover:text-white'
                    }`}
                  >
                    <tab.icon className="w-3.5 h-3.5" />
                    <span className="whitespace-nowrap">{tab.label}</span>
                    {currentTab === tab.id && (
                      <div className="absolute -bottom-2.5 left-0 right-0 h-0.5 bg-teal-600 rounded-full" />
                    )}
                  </button>
                ))}
              </div>

              {/* Group: Operations */}
              <div className="flex items-center gap-4 pl-4">
                {[
                  { id: 'comm', label: 'Messaging', icon: MessageSquare },
                  { id: 'billing', label: 'Revenue', icon: Wallet },
                  { id: 'reports', label: 'Reports', icon: FileBarChart2 },
                  { id: 'alerts', label: 'Alerts', icon: BellRing },
                ].map(tab => (
                  <button
                    key={tab.id}
                    onClick={() => onSelectTab(tab.id)}
                    className={`flex flex-col items-center gap-1 transition-colors relative py-1 ${
                      currentTab === tab.id ? 'text-teal-600 dark:text-teal-400' : 'hover:text-slate-900 dark:hover:text-white'
                    }`}
                  >
                    <tab.icon className="w-3.5 h-3.5" />
                    <span className="whitespace-nowrap">{tab.label}</span>
                    {currentTab === tab.id && (
                      <div className="absolute -bottom-2.5 left-0 right-0 h-0.5 bg-teal-600 rounded-full" />
                    )}
                  </button>
                ))}
              </div>
            </nav>
          ) : role === 'admin' ? (
            <nav className="hidden lg:flex items-center gap-6 text-sm font-medium text-slate-600 dark:text-slate-300">
              <button
                onClick={() => onSelectTab('reports')}
                className={`flex items-center gap-1.5 py-1 transition-colors whitespace-nowrap shrink-0 border-b-2 ${
                  currentTab === 'reports'
                    ? 'border-teal-600 text-teal-600 dark:text-teal-400 dark:border-teal-400 font-semibold'
                    : 'border-transparent hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                <FileBarChart2 className="w-4 h-4" />
                <span>Reports & Coverage Map</span>
              </button>

              <button
                onClick={() => onSelectTab('directory')}
                className={`flex items-center gap-1.5 py-1 transition-colors whitespace-nowrap shrink-0 border-b-2 ${
                  currentTab === 'directory'
                    ? 'border-teal-600 text-teal-600 dark:text-teal-400 dark:border-teal-400 font-semibold'
                    : 'border-transparent hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                <Users className="w-4 h-4" />
                <span>Patient Registry (MPI)</span>
              </button>

              <button
                onClick={() => onSelectTab('system')}
                className={`flex items-center gap-1.5 py-1 transition-colors whitespace-nowrap shrink-0 border-b-2 ${
                  currentTab === 'system'
                    ? 'border-teal-600 text-teal-600 dark:text-teal-400 dark:border-teal-400 font-semibold'
                    : 'border-transparent hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                <Settings className="w-4 h-4" />
                <span>System Administration</span>
              </button>

              <button
                onClick={() => onSelectTab('sync')}
                className={`flex items-center gap-1.5 py-1 transition-colors whitespace-nowrap shrink-0 border-b-2 ${
                  currentTab === 'sync'
                    ? 'border-teal-600 text-teal-600 dark:text-teal-400 dark:border-teal-400 font-semibold'
                    : 'border-transparent hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                <CloudUpload className="w-4 h-4" />
                <span>{t.navSyncQueue}</span>
                {pendingSyncCount > 0 && (
                  <span className="px-1.5 py-0.2 rounded-full text-[10px] font-bold bg-amber-500 text-white font-mono">
                    {pendingSyncCount}
                  </span>
                )}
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
            {/* Sync Queue Quick Action */}
            {role !== 'patient' && (
              <button
                onClick={() => onSelectTab('sync')}
                title={`${pendingSyncCount} pending offline records waiting for PostgreSQL sync`}
                className={`flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg border text-xs font-semibold transition-colors shrink-0 cursor-pointer ${
                  currentTab === 'sync'
                    ? 'bg-teal-50 dark:bg-teal-950/80 border-teal-500 text-teal-700 dark:text-teal-300'
                    : pendingSyncCount > 0
                    ? 'border-amber-300 dark:border-amber-700 bg-amber-50 dark:bg-amber-950/40 text-amber-800 dark:text-amber-300 hover:bg-amber-100/60'
                    : 'border-slate-200 dark:border-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800'
                }`}
              >
                <CloudUpload
                  className={`w-3.5 h-3.5 ${
                    pendingSyncCount > 0
                      ? 'text-amber-600 dark:text-amber-400 animate-pulse'
                      : 'text-slate-400'
                  }`}
                />
                <span className="hidden sm:inline">Sync Queue</span>
                {pendingSyncCount > 0 && (
                  <span className="px-1.5 py-0.2 rounded-full text-[10px] bg-amber-500 text-white font-mono font-bold leading-tight">
                    {pendingSyncCount}
                  </span>
                )}
              </button>
            )}

            {/* Offline SQL Status & Direct Dump Button */}
            <button
              onClick={handleDownloadSql}
              title="Download offline SQL dump of all patient and clinical data"
              className="hidden md:flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg border border-slate-200 dark:border-slate-800 text-xs font-medium text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800/60 transition-colors whitespace-nowrap shrink-0 cursor-pointer"
            >
              <Database className="w-3.5 h-3.5 text-teal-600 dark:text-teal-400" />
              <span>.SQL Dump</span>
            </button>

            {/* Backup / Restore Modal Trigger */}
            <button
              onClick={() => setShowBackupModal(true)}
              title="Backup or restore offline clinic data"
              className="p-2 rounded-lg text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors cursor-pointer"
            >
              <HardDriveDownload className="w-4 h-4" />
            </button>

            {/* Trilingual Switcher */}
            <div className="flex items-center bg-slate-100 dark:bg-slate-800 p-0.5 rounded-lg text-xs font-medium">
              <button
                onClick={() => onLanguageChange('en')}
                className={`px-2 py-1 rounded-md transition-colors cursor-pointer ${
                  language === 'en'
                    ? 'bg-white dark:bg-slate-700 text-teal-700 dark:text-teal-300 shadow-xs font-semibold'
                    : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                EN
              </button>
              <button
                onClick={() => onLanguageChange('fr')}
                className={`px-2 py-1 rounded-md transition-colors cursor-pointer ${
                  language === 'fr'
                    ? 'bg-white dark:bg-slate-700 text-teal-700 dark:text-teal-300 shadow-xs font-semibold'
                    : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                FR
              </button>
              <button
                onClick={() => onLanguageChange('es')}
                className={`px-2 py-1 rounded-md transition-colors cursor-pointer ${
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
              className="p-2 rounded-lg text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors cursor-pointer"
              title={darkMode ? 'Switch to Light Mode' : 'Switch to Dark Mode'}
            >
              {darkMode ? <Sun className="w-4 h-4 text-amber-400" /> : <Moon className="w-4 h-4" />}
            </button>

            {/* User Profile Badge & Facility Indicator */}
            {currentUser && (
              <div className="hidden xl:flex items-center gap-2 px-2.5 py-1 rounded-lg bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-800 text-xs">
                <div className="w-6 h-6 rounded-md bg-teal-600 text-white flex items-center justify-center font-bold text-[10px]">
                  {currentUser.fullName.charAt(0)}
                </div>
                <div className="text-left leading-tight">
                  <span className="font-semibold text-slate-900 dark:text-white block max-w-[130px] truncate">
                    {currentUser.fullName}
                  </span>
                  <span className="text-[10px] text-slate-400 font-mono block">
                    {currentUser.minSanteId || currentUser.role}
                  </span>
                </div>
              </div>
            )}

            {/* Role Switcher Menu */}
            <div className="flex items-center bg-slate-100 dark:bg-slate-800 p-0.5 rounded-lg text-[11px] font-semibold">
              <button
                onClick={() => onRoleChange('clinician')}
                className={`px-2 py-1 rounded-md transition cursor-pointer ${
                  role === 'clinician'
                    ? 'bg-white dark:bg-slate-700 text-teal-700 dark:text-teal-300 shadow-2xs font-bold'
                    : 'text-slate-600 dark:text-slate-400'
                }`}
                title="Switch to Clinician Mode"
              >
                Clinician
              </button>
              <button
                onClick={() => onRoleChange('admin')}
                className={`px-2 py-1 rounded-md transition cursor-pointer ${
                  role === 'admin'
                    ? 'bg-white dark:bg-slate-700 text-teal-700 dark:text-teal-300 shadow-2xs font-bold'
                    : 'text-slate-600 dark:text-slate-400'
                }`}
                title="Switch to Hospital Admin Mode"
              >
                Admin
              </button>
              <button
                onClick={() => onRoleChange('patient')}
                className={`px-2 py-1 rounded-md transition cursor-pointer ${
                  role === 'patient'
                    ? 'bg-white dark:bg-slate-700 text-teal-700 dark:text-teal-300 shadow-2xs font-bold'
                    : 'text-slate-600 dark:text-slate-400'
                }`}
                title="Switch to Patient Portal"
              >
                Patient
              </button>
            </div>

            {/* Logout Button */}
            {onLogout && (
              <button
                onClick={onLogout}
                title="Log out of MobileEMR session"
                className="flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-slate-200 dark:border-slate-800 hover:border-rose-300 dark:hover:border-rose-800 text-slate-600 hover:text-rose-600 dark:text-slate-400 dark:hover:text-rose-400 text-xs font-medium transition-colors cursor-pointer"
              >
                <LogOut className="w-3.5 h-3.5" />
                <span className="hidden sm:inline">Logout</span>
              </button>
            )}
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
                  className="flex flex-col items-center justify-center p-3.5 rounded-xl border border-slate-200 dark:border-slate-800 hover:border-teal-500 dark:hover:border-teal-500 bg-slate-50 dark:bg-slate-800/50 transition-colors text-center cursor-pointer"
                >
                  <Download className="w-5 h-5 text-teal-600 mb-1.5" />
                  <span className="text-xs font-semibold text-slate-900 dark:text-white">
                    {t.exportSql}
                  </span>
                  <span className="text-[10px] text-slate-500 dark:text-slate-400 mt-0.5">
                    Full SQLite database dump (.sql)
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
