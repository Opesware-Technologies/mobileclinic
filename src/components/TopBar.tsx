/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Top Bar Navigation
 * Opes Health Systems
 */

import React, { useState, useEffect, useMemo } from 'react';
import {
  Database,
  Download,
  Upload,
  Sun,
  Moon,
  HeartPulse,
  HardDriveDownload,
  CloudUpload,
  Siren,
  LogOut,
  Fingerprint,
  Menu,
  Compass,
  CheckCircle2,
  Search,
  X,
  ArrowRight,
  User,
  Layers,
  Building2,
  Smartphone,
  Globe2,
  Pill,
  Coins,
} from 'lucide-react';
import { Language, AppRole, UserAccount } from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useAuth } from '../context/AuthContext.tsx';
import { EMR_MODULE_REGISTRY } from './SaasProgressAuditor.tsx';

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
  onOpenEmergencyModal?: () => void;
  onToggleMobileMenu?: () => void;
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
  onOpenEmergencyModal,
  onToggleMobileMenu,
}) => {
  const { registerBiometrics, isBiometricAvailable } = useAuth();
  const [showBackupModal, setShowBackupModal] = useState(false);
  const [showCommandModal, setShowCommandModal] = useState(false);
  const [cmdSearch, setCmdSearch] = useState('');
  const [importStatus, setImportStatus] = useState<string | null>(null);
  const [isRegLoading, setIsRegLoading] = useState(false);
  const [bioFeedback, setBioFeedback] = useState<string | null>(null);

  const t = translations[language];
  const pendingSyncCount = offlineDb.getPendingSyncCount();

  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setShowCommandModal((prev) => !prev);
      } else if (e.key === 'Escape') {
        setShowCommandModal(false);
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, []);

  const matchedPatients = useMemo(() => {
    const all = offlineDb.getPatients();
    if (!cmdSearch.trim()) return all.slice(0, 4);
    const q = cmdSearch.toLowerCase();
    return all
      .filter(
        (p) =>
          p.fullName.toLowerCase().includes(q) ||
          p.clinicNumber.toLowerCase().includes(q) ||
          (p.nationalHealthId && p.nationalHealthId.toLowerCase().includes(q)) ||
          p.village.toLowerCase().includes(q)
      )
      .slice(0, 6);
  }, [cmdSearch, showCommandModal]);

  const matchedModules = useMemo(() => {
    if (!cmdSearch.trim()) return EMR_MODULE_REGISTRY.slice(0, 6);
    const q = cmdSearch.toLowerCase();
    return EMR_MODULE_REGISTRY.filter(
      (m) =>
        m.name.toLowerCase().includes(q) ||
        m.category.toLowerCase().includes(q) ||
        m.description.toLowerCase().includes(q)
    ).slice(0, 8);
  }, [cmdSearch]);

  const handleRegisterBiometrics = async () => {
    setIsRegLoading(true);
    const res = await registerBiometrics();
    setIsRegLoading(false);
    if (res.success) {
      setBioFeedback('WebAuthn Biometric Credential Enrolled');
      setTimeout(() => setBioFeedback(null), 3000);
    } else if (res.error) {
      setBioFeedback(res.error);
      setTimeout(() => setBioFeedback(null), 3000);
    }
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
        <div className="max-w-7xl mx-auto px-3 sm:px-6 flex items-center justify-between gap-2 sm:gap-6 h-16">
          {/* Zone 1: Mobile Menu Trigger + Wordmark and Brand */}
          <div className="flex items-center gap-2.5 shrink-0">
            {role !== 'patient' && onToggleMobileMenu && (
              <button
                onClick={onToggleMobileMenu}
                className="lg:hidden p-2 rounded-lg border border-slate-200 dark:border-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors cursor-pointer"
                aria-label="Open module navigation drawer"
              >
                <Menu className="w-5 h-5" />
              </button>
            )}
            <div className="w-9 h-9 rounded-lg bg-teal-700 dark:bg-teal-600 flex items-center justify-center text-white shrink-0">
              <HeartPulse className="w-5 h-5" />
            </div>
            <div className="min-w-0">
              <span className="text-base sm:text-lg font-bold tracking-tight text-slate-900 dark:text-white whitespace-nowrap block leading-none">
                {t.brandTitle}
              </span>
              <span className="hidden sm:block text-[11px] font-medium text-slate-500 dark:text-slate-400 mt-0.5 whitespace-nowrap">
                {t.brandSubtitle}
              </span>
            </div>
          </div>

          {/* Zone 2: Global Command & Patient Search Trigger */}
          <div className="flex-1 flex justify-center max-w-xs">
            {role !== 'patient' && (
              <button
                type="button"
                onClick={() => setShowCommandModal(true)}
                title="Open Global Patient & Module Command Palette (Ctrl+K / Cmd+K)"
                className="w-full flex items-center justify-between gap-2 px-3 py-1.5 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/60 hover:border-teal-600 dark:hover:border-teal-500 text-slate-500 dark:text-slate-400 text-xs transition-colors cursor-pointer"
              >
                <span className="flex items-center gap-2 truncate">
                  <Search className="w-3.5 h-3.5 text-teal-600 dark:text-teal-400 shrink-0" />
                  <span className="truncate">Search patients, modules...</span>
                </span>
                <kbd className="hidden sm:inline-block px-1.5 py-0.5 rounded bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 text-[10px] font-mono font-bold text-slate-500 dark:text-slate-400 shrink-0">
                  ⌘K
                </kbd>
              </button>
            )}
          </div>

          {/* Zone 3: Controls & Primary Actions */}
          <div className="flex items-center gap-1.5 sm:gap-2.5 shrink-0">
            {bioFeedback && (
              <span className="hidden md:inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-teal-50 dark:bg-teal-950/60 border border-teal-200 dark:border-teal-800 text-teal-800 dark:text-teal-300 text-xs font-medium">
                <CheckCircle2 className="w-3.5 h-3.5" />
                <span>{bioFeedback}</span>
              </span>
            )}

            {/* Dedicated SaaS Company Platform Admin Quick Trigger */}
            <button
              onClick={() => {
                onSelectTab('platform-admin');
                if (role !== 'saas_admin') {
                  onRoleChange('saas_admin');
                }
              }}
              title="SaaS Company Platform Super Admin: Manage all tenant hospitals and infrastructure"
              className={`flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg border text-xs font-semibold transition-colors shrink-0 cursor-pointer ${
                currentTab === 'platform-admin' || role === 'saas_admin'
                  ? 'bg-indigo-900 text-white border-indigo-700 shadow-xs'
                  : 'border-slate-200 dark:border-slate-800 text-slate-700 dark:text-slate-300 hover:bg-indigo-50 dark:hover:bg-indigo-950/40'
              }`}
            >
              <Globe2 className="w-3.5 h-3.5 text-indigo-500" />
              <span className="font-bold">Platform Admin</span>
            </button>

            {/* Dedicated Pharmacy Data Engine & Licensing Trigger */}
            <button
              onClick={() => onSelectTab('pharmacy-data-engine')}
              title="Pharmacy Data Engine, HIPAA Safe Harbor De-identifier & Hospital Value-Exchange Licensing"
              className={`flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg border text-xs font-semibold transition-colors shrink-0 cursor-pointer ${
                currentTab === 'pharmacy-data-engine'
                  ? 'bg-teal-800 text-white border-teal-750 shadow-xs'
                  : 'border-slate-200 dark:border-slate-800 text-slate-700 dark:text-slate-300 hover:bg-teal-50 dark:hover:bg-teal-950/40'
              }`}
            >
              <Pill className="w-3.5 h-3.5 text-teal-600" />
              <span className="font-bold">Data Engine &amp; Licensing</span>
            </button>

            {/* Quick Link to Admin & Facility Operations Hub */}
            {role !== 'patient' && (
              <button
                onClick={() => onSelectTab('admin-hub')}
                title="Facility Admin Panel, Onboarding, HR Lifecycle, Pricing & RBAC"
                className={`flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg border text-xs font-semibold transition-colors shrink-0 cursor-pointer ${
                  currentTab === 'admin-hub'
                    ? 'bg-teal-800 text-white border-teal-800'
                    : 'border-slate-200 dark:border-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800'
                }`}
              >
                <Building2 className="w-3.5 h-3.5 text-teal-600 dark:text-teal-400" />
                <span className="hidden sm:inline">Admin Hub</span>
              </button>
            )}

            {/* Quick Link to Field Outreach Mobile Smartphone App */}
            {role !== 'patient' && (
              <button
                onClick={() => onSelectTab('mobile')}
                title="Open Mobile Clinic Smartphone Touch Mode"
                className={`flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg border text-xs font-semibold transition-colors shrink-0 cursor-pointer ${
                  currentTab === 'mobile'
                    ? 'bg-teal-800 text-white border-teal-800'
                    : 'border-slate-200 dark:border-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800'
                }`}
              >
                <Smartphone className="w-3.5 h-3.5 text-teal-600 dark:text-teal-400" />
                <span className="hidden md:inline">Mobile App</span>
              </button>
            )}

            {/* Quick Link to SaaS Launch Plan & Progress Auditor */}
            {role !== 'patient' && (
              <button
                onClick={() => onSelectTab('audsaas')}
                title="Open SaaS EMR Launch Plan & Progress Auditor"
                className={`hidden lg:flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg border text-xs font-semibold transition-colors shrink-0 cursor-pointer ${
                  currentTab === 'audsaas'
                    ? 'bg-teal-700 text-white border-teal-700'
                    : 'border-slate-200 dark:border-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800'
                }`}
              >
                <Compass className="w-3.5 h-3.5" />
                <span>Launch Auditor</span>
              </button>
            )}

            {/* Emergency Broadcast Quick Trigger */}
            {role !== 'patient' && onOpenEmergencyModal && (
              <button
                onClick={onOpenEmergencyModal}
                title="Broadcast critical hospital emergency (Code Blue, Code Red, Trauma STAT)"
                className="flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg border border-rose-300 dark:border-rose-800 bg-rose-50 dark:bg-rose-950/40 text-rose-700 dark:text-rose-300 hover:bg-rose-100/70 text-xs font-bold transition-colors shrink-0 cursor-pointer"
              >
                <Siren className="w-3.5 h-3.5 text-rose-600 dark:text-rose-400" />
                <span className="hidden sm:inline">Emergency</span>
              </button>
            )}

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
                      ? 'text-amber-600 dark:text-amber-400'
                      : 'text-slate-400'
                  }`}
                />
                <span className="hidden md:inline">Sync</span>
                {pendingSyncCount > 0 && (
                  <span className="px-1.5 py-0.2 rounded text-[10px] bg-amber-500 text-white font-mono font-bold leading-tight">
                    {pendingSyncCount}
                  </span>
                )}
              </button>
            )}

            {/* Offline SQL Status & Direct Dump Button */}
            <button
              onClick={handleDownloadSql}
              title="Download offline SQL dump of all patient and clinical data"
              className="hidden xl:flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg border border-slate-200 dark:border-slate-800 text-xs font-medium text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800/60 transition-colors whitespace-nowrap shrink-0 cursor-pointer"
            >
              <Database className="w-3.5 h-3.5 text-teal-600 dark:text-teal-400" />
              <span>.SQL Dump</span>
            </button>

            {/* Biometric Enrollment Quick Action */}
            {isBiometricAvailable && currentUser && (
              <button
                onClick={handleRegisterBiometrics}
                disabled={isRegLoading}
                title="Enroll this device for secure biometric login (WebAuthn)"
                className={`hidden sm:inline-flex p-2 rounded-lg transition-colors cursor-pointer ${
                  currentUser.biometricCredentials?.length
                    ? 'text-teal-600 dark:text-teal-400 bg-teal-50 dark:bg-teal-950/40 border border-teal-200 dark:border-teal-800'
                    : 'text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white hover:bg-slate-100 dark:hover:bg-slate-800'
                }`}
              >
                {isRegLoading ? (
                  <div className="w-4 h-4 border-2 border-teal-600/30 border-t-teal-600 rounded-full animate-spin" />
                ) : (
                  <Fingerprint className="w-4 h-4" />
                )}
              </button>
            )}

            {/* Backup / Restore Modal Trigger */}
            <button
              onClick={() => setShowBackupModal(true)}
              title="Backup or restore offline clinic data"
              className="hidden sm:inline-flex p-2 rounded-lg text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors cursor-pointer"
            >
              <HardDriveDownload className="w-4 h-4" />
            </button>

            {/* 5-Language Switcher (Responsive: Dropdown on Mobile, Segmented on Tablet+) */}
            <select
              value={language}
              onChange={(e) => onLanguageChange(e.target.value as Language)}
              aria-label="Select Language"
              className="sm:hidden px-2 py-1.5 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-100 dark:bg-slate-800 text-xs font-semibold text-slate-800 dark:text-slate-200"
            >
              <option value="en">EN</option>
              <option value="fr">FR</option>
              <option value="es">ES</option>
              <option value="pidgin">PG</option>
              <option value="fulfulde">FF</option>
            </select>

            <div className="hidden sm:flex items-center bg-slate-100 dark:bg-slate-800 p-0.5 rounded-lg text-xs font-medium">
              {(['en', 'fr', 'es', 'pidgin', 'fulfulde'] as Language[]).map((lang) => (
                <button
                  key={lang}
                  onClick={() => onLanguageChange(lang)}
                  className={`px-2 py-1 rounded-md transition-colors cursor-pointer uppercase ${
                    language === lang
                      ? 'bg-white dark:bg-slate-700 text-teal-700 dark:text-teal-300 shadow-xs font-semibold'
                      : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
                  }`}
                >
                  {lang === 'pidgin' ? 'PG' : lang === 'fulfulde' ? 'FF' : lang}
                </button>
              ))}
            </div>

            {/* Dark Mode Toggle */}
            <button
              onClick={onToggleDarkMode}
              className="p-2 rounded-lg text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors cursor-pointer"
              title={darkMode ? 'Switch to Light Mode' : 'Switch to Dark Mode'}
            >
              {darkMode ? <Sun className="w-4 h-4 text-amber-400" /> : <Moon className="w-4 h-4" />}
            </button>

            {/* User Profile Badge */}
            {currentUser && (
              <div className="hidden 2xl:flex items-center gap-2 px-2.5 py-1 rounded-lg bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-800 text-xs">
                <div className="w-6 h-6 rounded-md bg-teal-700 text-white flex items-center justify-center font-bold text-[10px]">
                  {currentUser.fullName.charAt(0)}
                </div>
                <div className="text-left leading-tight">
                  <span className="font-semibold text-slate-900 dark:text-white block max-w-[120px] truncate">
                    {currentUser.fullName}
                  </span>
                  <span className="text-[10px] text-slate-400 font-mono block">
                    {currentUser.minSanteId || currentUser.role}
                  </span>
                </div>
              </div>
            )}

            {/* Role Switcher Menu (Compact select on mobile, segmented on md+) */}
            <select
              value={role}
              onChange={(e) => {
                const newRole = e.target.value as AppRole;
                onRoleChange(newRole);
                if (newRole === 'saas_admin') {
                  onSelectTab('platform-admin');
                }
              }}
              aria-label="Switch Role"
              className="md:hidden px-2 py-1.5 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-100 dark:bg-slate-800 text-xs font-semibold text-slate-800 dark:text-slate-200"
            >
              <option value="clinician">Clinician</option>
              <option value="admin">Hospital Admin</option>
              <option value="saas_admin">SaaS Platform Admin</option>
              <option value="patient">Patient Portal</option>
            </select>

            <div className="hidden md:flex items-center bg-slate-100 dark:bg-slate-800 p-0.5 rounded-lg text-[11px] font-semibold">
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
                onClick={() => {
                  onRoleChange('saas_admin');
                  onSelectTab('platform-admin');
                }}
                className={`px-2 py-1 rounded-md transition cursor-pointer ${
                  role === 'saas_admin'
                    ? 'bg-indigo-700 text-white shadow-2xs font-bold'
                    : 'text-slate-600 dark:text-slate-400'
                }`}
                title="Switch to SaaS Platform Super Admin Mode"
              >
                SaaS Admin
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
                <span className="hidden xl:inline">Logout</span>
              </button>
            )}
          </div>
        </div>
      </header>

      {/* Global Omnichannel Search & Command Palette (Ctrl+K / Cmd+K) */}
      {showCommandModal && (
        <div className="fixed inset-0 z-50 flex items-start justify-center pt-14 p-4 bg-slate-950/60 backdrop-blur-xs">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-2xl w-full shadow-xl border border-slate-200 dark:border-slate-800 overflow-hidden">
            {/* Search Input Header */}
            <div className="p-4 border-b border-slate-200 dark:border-slate-800 flex items-center gap-3">
              <Search className="w-4 h-4 text-teal-600 dark:text-teal-400 shrink-0" />
              <input
                type="text"
                autoFocus
                value={cmdSearch}
                onChange={(e) => setCmdSearch(e.target.value)}
                placeholder="Search patients by Name / CM-INS / Clinic ID, or jump to any of the 25 EMR modules..."
                className="flex-1 text-sm bg-transparent text-slate-900 dark:text-white placeholder-slate-400 focus:outline-none"
              />
              {cmdSearch && (
                <button
                  type="button"
                  onClick={() => setCmdSearch('')}
                  className="text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 p-1 cursor-pointer"
                >
                  <X className="w-4 h-4" />
                </button>
              )}
              <button
                type="button"
                onClick={() => setShowCommandModal(false)}
                className="px-2 py-1 rounded-lg border border-slate-200 dark:border-slate-700 text-[10px] font-mono font-bold text-slate-500 hover:text-slate-900 dark:hover:text-white cursor-pointer"
              >
                ESC
              </button>
            </div>

            <div className="max-h-[70vh] overflow-y-auto p-4 space-y-5 divide-y divide-slate-100 dark:divide-slate-800">
              {/* Section 1: Matching Patients */}
              <div className="space-y-2">
                <div className="flex items-center justify-between text-[11px] font-bold uppercase tracking-wider text-slate-400">
                  <span className="flex items-center gap-1.5">
                    <User className="w-3.5 h-3.5 text-teal-600" />
                    <span>SQLite Master Patient Index ({matchedPatients.length})</span>
                  </span>
                  <span>1-Click Clinical Jump</span>
                </div>
                {matchedPatients.length === 0 ? (
                  <p className="text-xs text-slate-500 py-2">No matching patient records found.</p>
                ) : (
                  <div className="grid grid-cols-1 gap-2">
                    {matchedPatients.map((pt) => (
                      <div
                        key={pt.id}
                        className="p-2.5 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-200/80 dark:border-slate-800 flex flex-col sm:flex-row sm:items-center justify-between gap-2"
                      >
                        <div>
                          <div className="text-xs font-bold text-slate-900 dark:text-white">
                            {pt.fullName}{' '}
                            <span className="font-mono text-[11px] font-normal text-slate-500">
                              ({pt.clinicNumber} · {pt.nationalHealthId || 'CM-INS'})
                            </span>
                          </div>
                          <div className="text-[11px] text-slate-500 dark:text-slate-400">
                            {pt.age} yrs · {pt.gender} · {pt.village}
                          </div>
                        </div>
                        <div className="flex items-center gap-1.5 shrink-0">
                          <button
                            type="button"
                            onClick={() => {
                              onSelectTab('consult');
                              setShowCommandModal(false);
                            }}
                            className="px-2.5 py-1 rounded-lg bg-teal-700 hover:bg-teal-800 text-white text-[11px] font-semibold cursor-pointer"
                          >
                            Consult
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              onSelectTab('triage');
                              setShowCommandModal(false);
                            }}
                            className="px-2.5 py-1 rounded-lg border border-slate-200 dark:border-slate-700 hover:border-teal-600 text-slate-700 dark:text-slate-300 text-[11px] font-semibold cursor-pointer"
                          >
                            Triage
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              onSelectTab('templates');
                              setShowCommandModal(false);
                            }}
                            className="px-2.5 py-1 rounded-lg border border-slate-200 dark:border-slate-700 hover:border-teal-600 text-slate-700 dark:text-slate-300 text-[11px] font-semibold cursor-pointer"
                          >
                            Dossier
                          </button>
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>

              {/* Section 2: Certified EMR Modules */}
              <div className="pt-4 space-y-2">
                <div className="flex items-center justify-between text-[11px] font-bold uppercase tracking-wider text-slate-400">
                  <span className="flex items-center gap-1.5">
                    <Layers className="w-3.5 h-3.5 text-teal-600" />
                    <span>Certified EMR Modules ({matchedModules.length} of {EMR_MODULE_REGISTRY.length})</span>
                  </span>
                  <span>Direct Navigation</span>
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                  {matchedModules.map((mod) => (
                    <button
                      key={mod.id}
                      type="button"
                      onClick={() => {
                        onSelectTab(mod.tabKey);
                        setShowCommandModal(false);
                      }}
                      className="p-2.5 rounded-xl border border-slate-200 dark:border-slate-800 hover:border-teal-600 dark:hover:border-teal-500 bg-white dark:bg-slate-900 text-left flex items-center justify-between gap-2 transition-colors cursor-pointer"
                    >
                      <div className="min-w-0">
                        <div className="text-xs font-bold text-slate-900 dark:text-white truncate">
                          {mod.name}
                        </div>
                        <div className="text-[10px] text-slate-500 dark:text-slate-400 truncate">
                          {mod.category}
                        </div>
                      </div>
                      <ArrowRight className="w-3.5 h-3.5 text-teal-600 shrink-0" />
                    </button>
                  ))}
                </div>
              </div>

              {/* Section 3: Quick System Actions */}
              <div className="pt-4 space-y-2">
                <div className="text-[11px] font-bold uppercase tracking-wider text-slate-400">
                  Quick System & Database Actions
                </div>
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={() => {
                      onSelectTab('audsaas');
                      setShowCommandModal(false);
                    }}
                    className="px-3 py-1.5 rounded-lg bg-slate-100 dark:bg-slate-800 hover:bg-teal-50 dark:hover:bg-teal-950/50 text-xs font-semibold text-slate-700 dark:text-slate-300 cursor-pointer"
                  >
                    Open 10-Phase SaaS Launch Auditor
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      handleDownloadSql();
                      setShowCommandModal(false);
                    }}
                    className="px-3 py-1.5 rounded-lg bg-slate-100 dark:bg-slate-800 hover:bg-teal-50 dark:hover:bg-teal-950/50 text-xs font-semibold text-slate-700 dark:text-slate-300 cursor-pointer"
                  >
                    Download Offline .SQL Dump
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      onSelectTab('intake');
                      setShowCommandModal(false);
                    }}
                    className="px-3 py-1.5 rounded-lg bg-slate-100 dark:bg-slate-800 hover:bg-teal-50 dark:hover:bg-teal-950/50 text-xs font-semibold text-slate-700 dark:text-slate-300 cursor-pointer"
                  >
                    Launch 5-Step Clinical Intake Wizard
                  </button>
                </div>
              </div>
            </div>
          </div>
        </div>
      )}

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
                className="text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 text-sm font-semibold p-1 cursor-pointer"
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
                  className="flex flex-col items-center justify-center p-3.5 rounded-xl border border-slate-200 dark:border-slate-800 hover:border-teal-500 dark:hover:border-teal-500 bg-slate-50 dark:bg-slate-800/50 transition-colors text-center cursor-pointer"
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
                className="px-4 py-2 text-xs font-medium text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800 rounded-lg transition-colors cursor-pointer"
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
