/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Top Bar Navigation
 * Opes Health Systems
 */

import React, { useState, useEffect, useMemo } from 'react';
import {
  Database,
  Download,
  Upload,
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

/** What the signed-in person sees under their name. */
const ROLE_LABELS: Partial<Record<AppRole, { en: string; fr: string }>> = {
  clinician: { en: 'Clinician', fr: 'Clinicien' },
  triage_nurse: { en: 'Triage nurse', fr: 'Infirmier de triage' },
  pharmacist: { en: 'Pharmacist', fr: 'Pharmacien' },
  lab_technician: { en: 'Lab technician', fr: 'Technicien de laboratoire' },
  radiographer: { en: 'Radiographer', fr: 'Radiographe' },
  cashier: { en: 'Cashier', fr: 'Caissier' },
  accountant: { en: 'Accountant', fr: 'Comptable' },
  hr_payroll: { en: 'HR and payroll', fr: 'RH et paie' },
  admin: { en: 'Hospital admin', fr: 'Administrateur de l’hôpital' },
  saas_admin: { en: 'Platform admin', fr: 'Administrateur de la plateforme' },
  platform_admin: { en: 'Platform admin', fr: 'Administrateur de la plateforme' },
  patient: { en: 'Patient', fr: 'Patient' },
  research_officer: { en: 'Research officer', fr: 'Chargé de recherche' },
  fhir_partner: { en: 'Integration partner', fr: 'Partenaire d’intégration' },
};

interface TopBarProps {
  currentTab: string;
  onSelectTab: (tab: string) => void;
  language: Language;
  onLanguageChange: (lang: Language) => void;
  role: AppRole;
  onRoleChange: (role: AppRole) => void;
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
      <header className="no-print sticky top-0 z-40 bg-white border-b border-slate-200">
        <div className="px-3 sm:px-4 lg:px-6 flex items-center gap-3 h-16">
          {/* Brand */}
          <div className="flex items-center gap-2.5 shrink-0">
            {role !== 'patient' && onToggleMobileMenu && (
              <button
                onClick={onToggleMobileMenu}
                className="lg:hidden w-10 h-10 inline-flex items-center justify-center rounded-lg border border-slate-200 text-slate-700 hover:bg-slate-100 transition-colors cursor-pointer"
                aria-label="Open module navigation drawer"
              >
                <Menu className="w-5 h-5" />
              </button>
            )}
            <div aria-hidden="true" className="w-9 h-9 rounded-lg bg-teal-700 flex items-center justify-center text-white shrink-0">
              <HeartPulse className="w-5 h-5" />
            </div>
            <span className="hidden sm:block text-base font-semibold text-slate-900 whitespace-nowrap">{t.brandTitle}</span>
          </div>

          {/* Search */}
          <div className="flex-1 min-w-0 flex justify-start lg:justify-center">
            {role !== 'patient' && (
              <button
                type="button"
                onClick={() => setShowCommandModal(true)}
                title="Search (Ctrl+K)"
                aria-label="Search patients and modules"
                className="w-full max-w-md h-10 flex items-center justify-between gap-2 px-3 rounded-lg border border-slate-300 bg-white hover:border-teal-700 text-slate-500 text-sm transition-colors cursor-pointer"
              >
                <span className="flex items-center gap-2 min-w-0">
                  <Search className="w-4 h-4 shrink-0" />
                  <span className="truncate">{language === 'fr' ? 'Rechercher un patient ou un écran' : 'Search patients or screens'}</span>
                </span>
                <kbd className="hidden md:inline-block px-1.5 py-0.5 rounded border border-slate-200 text-xs text-slate-500 shrink-0">Ctrl K</kbd>
              </button>
            )}
          </div>

          {/* Actions */}
          <div className="flex items-center gap-2 shrink-0">
            {bioFeedback && (
              <span role="status" className="hidden md:inline-flex items-center gap-1 px-2.5 h-10 rounded-lg bg-teal-50 border border-teal-200 text-teal-800 text-sm">
                <CheckCircle2 className="w-4 h-4" />
                <span>{bioFeedback}</span>
              </span>
            )}

            {role !== 'patient' && pendingSyncCount > 0 && (
              <button
                onClick={() => onSelectTab('sync')}
                title={`${pendingSyncCount} records waiting to sync`}
                className="hidden sm:inline-flex items-center gap-1.5 px-3 h-10 rounded-lg border border-amber-300 bg-amber-50 text-amber-900 hover:bg-amber-100 text-sm font-medium transition-colors cursor-pointer"
              >
                <CloudUpload className="w-4 h-4" />
                <span>{pendingSyncCount}</span>
                <span className="hidden xl:inline">{language === 'fr' ? 'à synchroniser' : 'to sync'}</span>
              </button>
            )}

            {role !== 'patient' && onOpenEmergencyModal && (
              <button
                onClick={onOpenEmergencyModal}
                title="Broadcast a hospital emergency"
                aria-label="Emergency"
                className="inline-flex items-center gap-1.5 px-3 h-10 rounded-lg border border-red-300 bg-white text-red-700 hover:bg-red-50 text-sm font-medium transition-colors cursor-pointer"
              >
                <Siren className="w-4 h-4" />
                <span className="hidden md:inline">{language === 'fr' ? 'Urgence' : 'Emergency'}</span>
              </button>
            )}

            <select
              value={language}
              onChange={(e) => onLanguageChange(e.target.value as Language)}
              aria-label="Select Language"
              className="h-10 px-2 rounded-lg border border-slate-300 bg-white text-sm text-slate-800 cursor-pointer"
            >
              <option value="en">English</option>
              <option value="fr">Français</option>
              <option value="es">Español</option>
              <option value="pidgin">Pidgin</option>
              <option value="fulfulde">Fulfulde</option>
            </select>

            {isBiometricAvailable && currentUser && (
              <button
                onClick={handleRegisterBiometrics}
                disabled={isRegLoading}
                title="Set up fingerprint or face sign-in on this device"
                aria-label="Set up biometric sign-in"
                className="hidden md:inline-flex w-10 h-10 items-center justify-center rounded-lg border border-slate-200 text-slate-600 hover:bg-slate-100 transition-colors cursor-pointer"
              >
                {isRegLoading ? (
                  <div className="w-4 h-4 border-2 border-teal-600/30 border-t-teal-600 rounded-full animate-spin" />
                ) : (
                  <Fingerprint className="w-4 h-4" />
                )}
              </button>
            )}

            {currentUser && (
              <div className="hidden lg:flex items-center gap-2 pl-2 border-l border-slate-200">
                <div aria-hidden="true" className="w-9 h-9 rounded-full bg-slate-100 text-slate-700 flex items-center justify-center text-sm font-semibold">
                  {currentUser.fullName.replace(/^(Dr\.|Prof\.)\s*/i, '').charAt(0)}
                </div>
                <div className="leading-tight min-w-0">
                  <span className="block text-sm font-medium text-slate-900 max-w-40 truncate">{currentUser.fullName}</span>
                  <span className="block text-sm text-slate-500 max-w-40 truncate">{ROLE_LABELS[role]?.[language === 'fr' ? 'fr' : 'en'] ?? role}</span>
                </div>
              </div>
            )}

            {onLogout && (
              <button
                onClick={onLogout}
                title="Log out"
                aria-label="Logout"
                className="inline-flex items-center gap-1.5 px-3 h-10 rounded-lg border border-slate-300 text-slate-700 hover:bg-slate-50 text-sm font-medium transition-colors cursor-pointer"
              >
                <LogOut className="w-4 h-4" />
                <span className="hidden xl:inline">{language === 'fr' ? 'Déconnexion' : 'Logout'}</span>
              </button>
            )}
          </div>
        </div>
      </header>

      {/* Global Omnichannel Search & Command Palette (Ctrl+K / Cmd+K) */}
      {showCommandModal && (
        <div className="fixed inset-0 z-50 flex items-start justify-center pt-14 p-4 bg-slate-950/60 backdrop-blur-xs">
          <div className="bg-white rounded-2xl max-w-2xl w-full shadow-sm border border-slate-200 overflow-hidden">
            {/* Search Input Header */}
            <div className="p-4 border-b border-slate-200 flex items-center gap-3">
              <Search className="w-4 h-4 text-teal-600 shrink-0" />
              <input
                type="text"
                autoFocus
                value={cmdSearch}
                onChange={(e) => setCmdSearch(e.target.value)}
                placeholder="Search patients by Name / CM-INS / Clinic ID, or jump to any of the 25 EMR modules..."
                className="flex-1 text-sm bg-transparent text-slate-900 placeholder-slate-400 focus:outline-none"
              />
              {cmdSearch && (
                <button
                  type="button"
                  onClick={() => setCmdSearch('')}
                  className="text-slate-400 hover:text-slate-600 p-1 cursor-pointer"
                >
                  <X className="w-4 h-4" />
                </button>
              )}
              <button
                type="button"
                onClick={() => setShowCommandModal(false)}
                className="px-2 py-1 rounded-lg border border-slate-200 text-xs font-mono font-bold text-slate-500 hover:text-slate-900 cursor-pointer"
              >
                ESC
              </button>
            </div>

            <div className="max-h-[70vh] overflow-y-auto p-4 space-y-5 divide-y divide-slate-100">
              {/* Section 1: Matching Patients */}
              <div className="space-y-2">
                <div className="flex items-center justify-between text-xs font-bold uppercase tracking-wider text-slate-400">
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
                        className="p-2.5 rounded-xl bg-slate-50 border border-slate-200/80 flex flex-col sm:flex-row sm:items-center justify-between gap-2"
                      >
                        <div>
                          <div className="text-xs font-bold text-slate-900">
                            {pt.fullName}{' '}
                            <span className="font-mono text-xs font-normal text-slate-500">
                              ({pt.clinicNumber} · {pt.nationalHealthId || 'CM-INS'})
                            </span>
                          </div>
                          <div className="text-xs text-slate-500">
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
                            className="px-2.5 py-1 rounded-lg bg-teal-700 hover:bg-teal-800 text-white text-xs font-semibold cursor-pointer"
                          >
                            Consult
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              onSelectTab('triage');
                              setShowCommandModal(false);
                            }}
                            className="px-2.5 py-1 rounded-lg border border-slate-200 hover:border-teal-600 text-slate-700 text-xs font-semibold cursor-pointer"
                          >
                            Triage
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              onSelectTab('templates');
                              setShowCommandModal(false);
                            }}
                            className="px-2.5 py-1 rounded-lg border border-slate-200 hover:border-teal-600 text-slate-700 text-xs font-semibold cursor-pointer"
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
                <div className="flex items-center justify-between text-xs font-bold uppercase tracking-wider text-slate-400">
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
                      className="p-2.5 rounded-xl border border-slate-200 hover:border-teal-600 bg-white text-left flex items-center justify-between gap-2 transition-colors cursor-pointer"
                    >
                      <div className="min-w-0">
                        <div className="text-xs font-bold text-slate-900 truncate">
                          {mod.name}
                        </div>
                        <div className="text-xs text-slate-500 truncate">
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
                <div className="text-xs font-bold uppercase tracking-wider text-slate-400">
                  Quick System & Database Actions
                </div>
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={() => {
                      onSelectTab('audsaas');
                      setShowCommandModal(false);
                    }}
                    className="px-3 py-1.5 rounded-lg bg-slate-100 hover:bg-teal-50 text-xs font-semibold text-slate-700 cursor-pointer"
                  >
                    Open 10-Phase SaaS Launch Auditor
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      handleDownloadSql();
                      setShowCommandModal(false);
                    }}
                    className="px-3 py-1.5 rounded-lg bg-slate-100 hover:bg-teal-50 text-xs font-semibold text-slate-700 cursor-pointer"
                  >
                    Download Offline .SQL Dump
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      onSelectTab('intake');
                      setShowCommandModal(false);
                    }}
                    className="px-3 py-1.5 rounded-lg bg-slate-100 hover:bg-teal-50 text-xs font-semibold text-slate-700 cursor-pointer"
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
          <div className="bg-white rounded-2xl max-w-md w-full p-6 shadow-sm border border-slate-200">
            <div className="flex items-center justify-between pb-4 border-b border-slate-100">
              <div className="flex items-center gap-2">
                <Database className="w-5 h-5 text-teal-600" />
                <h3 className="text-base font-semibold text-slate-900">
                  Offline Database & Backup
                </h3>
              </div>
              <button
                onClick={() => setShowBackupModal(false)}
                className="text-slate-400 hover:text-slate-600 text-sm font-semibold p-1 cursor-pointer"
              >
                ✕
              </button>
            </div>

            <div className="py-4 space-y-4">
              <p className="text-xs text-slate-600 leading-relaxed">
                Medicabria stores all clinical data directly in your browser’s local SQL engine. You can operate completely offline with no network connection.
              </p>

              <div className="grid grid-cols-2 gap-3">
                <button
                  onClick={handleDownloadSql}
                  className="flex flex-col items-center justify-center p-3.5 rounded-xl border border-slate-200 hover:border-teal-500 bg-slate-50 transition-colors text-center cursor-pointer"
                >
                  <Download className="w-5 h-5 text-teal-600 mb-1.5" />
                  <span className="text-xs font-semibold text-slate-900">
                    {t.exportSql}
                  </span>
                  <span className="text-xs text-slate-500 mt-0.5">
                    Full SQLite database dump (.sql)
                  </span>
                </button>

                <button
                  onClick={handleDownloadJson}
                  className="flex flex-col items-center justify-center p-3.5 rounded-xl border border-slate-200 hover:border-teal-500 bg-slate-50 transition-colors text-center cursor-pointer"
                >
                  <Download className="w-5 h-5 text-blue-600 mb-1.5" />
                  <span className="text-xs font-semibold text-slate-900">
                    {t.exportJson}
                  </span>
                  <span className="text-xs text-slate-500 mt-0.5">
                    Portable JSON snapshot
                  </span>
                </button>
              </div>

              <div className="pt-2 border-t border-slate-100">
                <label className="block text-xs font-semibold text-slate-700 mb-1.5">
                  {t.importData}
                </label>
                <label className="flex items-center justify-center gap-2 p-3 rounded-xl border-2 border-dashed border-slate-200 hover:border-teal-500 cursor-pointer bg-slate-50/50 transition-colors">
                  <Upload className="w-4 h-4 text-slate-500" />
                  <span className="text-xs text-slate-600">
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
                <p className="text-xs text-center font-medium text-teal-600 mt-2">
                  {importStatus}
                </p>
              )}
            </div>

            <div className="pt-3 border-t border-slate-100 flex justify-end">
              <button
                onClick={() => setShowBackupModal(false)}
                className="px-4 py-2 text-xs font-medium text-slate-700 hover:bg-slate-100 rounded-lg transition-colors cursor-pointer"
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
