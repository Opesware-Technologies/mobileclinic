/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Top Bar Navigation
 * Semantic role-aware global header prioritizing high-traffic operational modules,
 * grouping administrative functions into an accessible 'System' dropdown,
 * with Ctrl+K Command Palette, Quick-Create actions, and Sync Status controls.
 * Opes Health Systems
 */

import React, { useState, useEffect, useMemo, useRef } from 'react';
import {
  HeartPulse,
  Siren,
  LogOut,
  Fingerprint,
  Menu,
  CheckCircle2,
  Search,
  X,
  ArrowRight,
  Plus,
  Stethoscope,
  UserPlus,
  Pill,
  Receipt,
  TestTube2,
  ThermometerSnowflake,
  Scissors,
  ChevronDown,
  Settings2,
} from 'lucide-react';
import { Language, AppRole, UserAccount } from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useAuth } from '../context/AuthContext.tsx';
import { headerNavigationFor, menuFor } from '../navigation/menus';
import { canSeeTab } from '../navigation/permissions';
import { canonicalTab } from '../navigation/tabs';
import { facilityTypeLabel } from '../platform/facilityTypes';
import type { QuickViewPayload } from './ui/QuickViewDrawer';
import { SyncStatusIndicator } from './ui/SyncStatusIndicator';
import { BRAND_ICON_SVG, BRAND_LOGO_HORIZONTAL, BRAND_NAME } from '../brand';
import { NotificationsBell } from './NotificationsBell';
import { useNavModuleState } from '../api/apiFlags';
import { useModuleApi } from '../api/moduleSource';
import { createPatientAccessApi } from '../api/patientAccessApi';
import { toProblemInfo } from '../api/apiCommon';
import { useDebouncedValue } from './ui/list';

const LANGUAGE_CODES: Partial<Record<Language, string>> = { en: 'EN', fr: 'FR', es: 'ES', pidgin: 'PCM', fulfulde: 'FF' };

const ROLE_LABELS: Partial<Record<AppRole, { en: string; fr: string }>> = {
  clinician: { en: 'Clinician', fr: 'Clinicien' },
  ward_nurse: { en: 'Ward nurse', fr: 'Infirmier(ère) de service' },
  triage_nurse: { en: 'Triage nurse', fr: 'Infirmier de triage' },
  pharmacist: { en: 'Pharmacist', fr: 'Pharmacien' },
  lab_technician: { en: 'Lab technician', fr: 'Technicien de laboratoire' },
  radiographer: { en: 'Radiographer', fr: 'Radiographe' },
  cashier: { en: 'Cashier', fr: 'Caissier' },
  accountant: { en: 'Accountant', fr: 'Comptable' },
  hr_payroll: { en: 'HR and payroll', fr: 'RH et paie' },
  admin: { en: 'Facility admin', fr: 'Administrateur' },
  saas_admin: { en: 'Platform admin', fr: 'Administrateur plateforme' },
  platform_admin: { en: 'Platform admin', fr: 'Administrateur plateforme' },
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
  onQuickView?: (item: QuickViewPayload) => void;
}

export const TopBar: React.FC<TopBarProps> = ({
  currentTab,
  onSelectTab,
  language,
  onLanguageChange,
  role,
  onDataMutated,
  currentUser,
  onLogout,
  onOpenEmergencyModal,
  onToggleMobileMenu,
  onQuickView,
}) => {
  const { registerBiometrics, isBiometricAvailable } = useAuth();
  const [showCommandModal, setShowCommandModal] = useState(false);
  const [showQuickCreate, setShowQuickCreate] = useState(false);
  const [showSystemMenu, setShowSystemMenu] = useState(false);
  const [cmdSearch, setCmdSearch] = useState('');
  const [activeIndex, setActiveIndex] = useState(0);
  const [isRegLoading, setIsRegLoading] = useState(false);
  const [bioFeedback, setBioFeedback] = useState<string | null>(null);
  const quickMenuRef = useRef<HTMLDivElement>(null);
  const systemMenuRef = useRef<HTMLLIElement>(null);

  const t = translations[language];
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);
  const activeTab = canonicalTab(currentTab);

  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setShowQuickCreate(false);
        setShowSystemMenu(false);
        setShowCommandModal((prev) => !prev);
      } else if (e.key === 'Escape') {
        setShowCommandModal(false);
        setShowQuickCreate(false);
        setShowSystemMenu(false);
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, []);

  useEffect(() => {
    if (!showQuickCreate && !showSystemMenu) return;
    const onOutside = (e: MouseEvent) => {
      const target = e.target as Node;
      if (showQuickCreate && quickMenuRef.current && !quickMenuRef.current.contains(target)) {
        setShowQuickCreate(false);
      }
      if (showSystemMenu && systemMenuRef.current && !systemMenuRef.current.contains(target)) {
        setShowSystemMenu(false);
      }
    };
    document.addEventListener('mousedown', onOutside);
    return () => document.removeEventListener('mousedown', onOutside);
  }, [showQuickCreate, showSystemMenu]);

  const hospitalStaff = role !== 'patient' && role !== 'saas_admin' && role !== 'platform_admin';
  const myRoles: AppRole[] = useMemo(
    () => (currentUser?.roles?.length ? currentUser.roles : [role]),
    [currentUser?.roles, role],
  );

  const navFlagOn = useNavModuleState();
  // Role-scoped primary high-traffic modules + grouped administrative System dropdown
  const headerNav = useMemo(
    () => headerNavigationFor(role, myRoles, currentUser?.facilityType, 4, navFlagOn),
    [role, myRoles, currentUser?.facilityType, navFlagOn],
  );

  const activeInSystem = useMemo(
    () => headerNav.systemGroups.some((g) => g.items.some((item) => item.id === activeTab)),
    [headerNav.systemGroups, activeTab],
  );

  const canSearchPatients = ['directory', 'triage', 'consult', 'desk-cashier', 'billing'].some((id) =>
    canSeeTab(myRoles, id),
  );
  const patientTarget =
    ['directory', 'triage', 'consult', 'desk-cashier', 'billing'].find((id) => canSeeTab(myRoles, id)) ?? currentTab;
  // The quick-view button says where it really goes (a nurse lands on triage, not on the patient directory).
  const PATIENT_TARGET_LABELS: Record<string, [string, string]> = {
    directory: ['Open patient record', 'Ouvrir le dossier du patient'],
    triage: ['Open triage and vitals', 'Ouvrir le triage et les constantes'],
    consult: ['Open consultation', 'Ouvrir la consultation'],
    'desk-cashier': ['Open cashier desk', 'Ouvrir la caisse'],
    billing: ['Open billing', 'Ouvrir la facturation'],
  };
  const patientTargetLabel = PATIENT_TARGET_LABELS[patientTarget]
    ? tr(...PATIENT_TARGET_LABELS[patientTarget])
    : tr('Open', 'Ouvrir');

  const quickCreateActions = useMemo(() => {
    const candidates = [
      { id: 'qc-patient', label: tr('Register Patient', 'Enregistrer un patient'), tab: 'directory', icon: UserPlus },
      { id: 'qc-triage', label: tr('Record Triage & Vitals', 'Triage et constantes'), tab: 'triage', icon: HeartPulse },
      { id: 'qc-consult', label: tr('Start Consultation', 'Démarrer consultation'), tab: 'consult', icon: Stethoscope },
      { id: 'qc-dispense', label: tr('Dispense Prescription', 'Dispenser ordonnance'), tab: 'desk-pharmacy', icon: Pill },
      { id: 'qc-lab', label: tr('Laboratory & Imaging', 'Laboratoire et imagerie'), tab: 'lab', icon: TestTube2 },
      { id: 'qc-bill', label: tr('Create Invoice / Payment', 'Facturation / Paiement'), tab: 'billing', icon: Receipt },
    ];
    return candidates.filter((a) => canSeeTab(myRoles, a.tab));
  }, [myRoles, fr]);

  // Server mode (api.patient_access ON): the search asks the server registry (GET /patient-access/patients?q=), never the device copy.
  const patientsApi = useModuleApi('patient_access', createPatientAccessApi);
  const serverQuery = useDebouncedValue(cmdSearch).trim();
  const [serverPatients, setServerPatients] = useState<{ q: string; items: Array<{ id: string; fullName: string; clinicNumber: string; age: number; village: string }>; error: string | null } | null>(null);
  useEffect(() => {
    if (!patientsApi || !canSearchPatients || !showCommandModal || !serverQuery) { setServerPatients(null); return; }
    let live = true;
    patientsApi.listPatients({ q: serverQuery, limit: 5 }).then(
      (pg) => { if (live) setServerPatients({ q: serverQuery, items: pg.items.map((p) => ({ id: p.id, fullName: p.fullName, clinicNumber: p.clinicNumber, age: p.age, village: p.village })), error: null }); },
      (e) => { if (live) setServerPatients({ q: serverQuery, items: [], error: toProblemInfo(e).message }); },
    );
    return () => { live = false; };
  }, [patientsApi, canSearchPatients, showCommandModal, serverQuery]);
  const serverSearching = !!patientsApi && !!cmdSearch.trim() && (serverPatients?.q !== cmdSearch.trim());

  const matchedPatients = useMemo(() => {
    if (patientsApi) return serverPatients && serverPatients.q === cmdSearch.trim() ? serverPatients.items : [];
    const all = offlineDb.getPatients();
    if (!cmdSearch.trim()) return [];
    const q = cmdSearch.toLowerCase();
    return all
      .filter(
        (p) =>
          p.fullName.toLowerCase().includes(q) ||
          p.clinicNumber.toLowerCase().includes(q) ||
          (p.nationalHealthId && p.nationalHealthId.toLowerCase().includes(q)) ||
          p.village.toLowerCase().includes(q),
      )
      .slice(0, 5);
  }, [cmdSearch, showCommandModal, patientsApi, serverPatients]);

  const matchedScreens = useMemo(() => {
    const all = menuFor(role, myRoles).flatMap((sec) => sec.items);
    const q = cmdSearch.trim().toLowerCase();
    if (!q) return all.slice(0, 8);
    return all.filter((sc) => sc.en.toLowerCase().includes(q) || sc.fr.toLowerCase().includes(q)).slice(0, 8);
  }, [cmdSearch, role, myRoles]);

  // Flat list of keyboard-selectable items in Ctrl+K
  const paletteItems = useMemo(() => {
    const list: Array<
      | { kind: 'patient'; id: string; title: string; subtitle: string }
      | { kind: 'screen'; id: string; title: string }
    > = [];
    if (canSearchPatients) {
      for (const pt of matchedPatients) {
        list.push({
          kind: 'patient',
          id: pt.id,
          title: pt.fullName,
          subtitle: `${pt.clinicNumber} · ${pt.age} · ${pt.village}`,
        });
      }
    }
    for (const sc of matchedScreens) {
      list.push({ kind: 'screen', id: sc.id, title: fr ? sc.fr : sc.en });
    }
    return list;
  }, [canSearchPatients, matchedPatients, matchedScreens, fr]);

  useEffect(() => {
    setActiveIndex(0);
  }, [cmdSearch, showCommandModal]);

  const activatePaletteItem = (item: (typeof paletteItems)[number]) => {
    if (item.kind === 'patient') {
      if (onQuickView) {
        onQuickView({
          kind: 'patient',
          id: item.id,
          title: item.title,
          subtitle: item.subtitle,
          targetTab: patientTarget,
          targetLabel: patientTargetLabel,
        });
      } else {
        onSelectTab(patientTarget);
      }
    } else {
      onSelectTab(item.id);
    }
    setShowCommandModal(false);
    setCmdSearch('');
  };

  const handlePaletteKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (!paletteItems.length) return;
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setActiveIndex((idx) => (idx + 1) % paletteItems.length);
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setActiveIndex((idx) => (idx - 1 + paletteItems.length) % paletteItems.length);
    } else if (e.key === 'Enter') {
      e.preventDefault();
      const target = paletteItems[activeIndex];
      if (target) activatePaletteItem(target);
    }
  };

  const handleRegisterBiometrics = async () => {
    setIsRegLoading(true);
    const res = await registerBiometrics();
    setIsRegLoading(false);
    if (res.success) {
      setBioFeedback(tr('Fingerprint or face sign-in is set up on this device', 'Connexion par empreinte ou visage activée sur cet appareil'));
      setTimeout(() => setBioFeedback(null), 3000);
    } else if (res.error) {
      setBioFeedback(res.error);
      setTimeout(() => setBioFeedback(null), 3000);
    }
  };

  const facilityLabel =
    hospitalStaff && currentUser?.facilityType ? facilityTypeLabel(currentUser.facilityType, language) : null;

  return (
    <>
      <header role="banner" className="app-header no-print sticky top-0 z-40">
        <div className="px-3 sm:px-4 lg:px-6 flex items-center justify-between gap-2 sm:gap-3 h-16">
          {/* Left Zone: Brand + Priority Role Navigation + Grouped System Dropdown */}
          <div className="flex items-center gap-2 sm:gap-3 xl:gap-5 shrink-0 xl:shrink xl:flex-1 xl:min-w-0">
            <div className="flex items-center gap-2 sm:gap-2.5 shrink-0">
              {role !== 'patient' && onToggleMobileMenu && (
                <button
                  type="button"
                  onClick={onToggleMobileMenu}
                  className="lg:hidden w-9 h-9 sm:w-10 sm:h-10 inline-flex items-center justify-center rounded-lg border border-slate-200 text-slate-700 hover:bg-slate-100 transition-colors cursor-pointer"
                  aria-label={tr('Open module navigation drawer', 'Ouvrir le menu de navigation')}
                >
                  <Menu className="w-5 h-5" strokeWidth={1.75} aria-hidden="true" />
                </button>
              )}
              <button
                type="button"
                onClick={() => {
                  const homeItem = headerNav.primary[0];
                  if (homeItem) onSelectTab(homeItem.id);
                }}
                aria-label={`${BRAND_NAME} — ${tr('Workspace home', 'Accueil de l’espace')}`}
                className="flex items-center gap-2.5 text-left rounded-lg focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#10345F] cursor-pointer"
              >
                {/* Phones show the square brand mark so the controls on the right never cover the logo. */}
                <img
                  src={BRAND_ICON_SVG}
                  alt=""
                  aria-hidden="true"
                  data-testid="topbar-brand-mark"
                  referrerPolicy="no-referrer"
                  className="sm:hidden h-8 w-8 object-contain shrink-0"
                />
                <img
                  src={BRAND_LOGO_HORIZONTAL}
                  alt={`${BRAND_NAME} Integrated Healthcare Information System`}
                  data-testid="topbar-brand-logo"
                  referrerPolicy="no-referrer"
                  className="hidden sm:block h-10 sm:h-11 w-auto max-w-[220px] xl:max-w-[190px] 2xl:max-w-[250px] object-contain shrink-0"
                />
                <span className="sr-only">{t.brandTitle}</span>
                {facilityLabel && (
                  <span className="hidden 2xl:inline-flex items-center pl-2.5 border-l border-slate-200 text-xs font-medium text-slate-500 whitespace-nowrap">
                    {facilityLabel}
                  </span>
                )}
              </button>
            </div>

            {/* Semantic Role-Based Primary Navigation (High-Traffic Modules + Administrative 'System' Dropdown) */}
            {headerNav.primary.length > 0 && (
              <nav
                aria-label={tr('Primary workspace navigation', 'Navigation principale de l’espace')}
                data-testid="topbar-primary-nav"
                className="hidden xl:flex items-center min-w-0 flex-1 gap-1"
              >
                {/* The tab strip scrolls sideways inside its own box: it can never run under the search box on the right. */}
                <div className="min-w-0 overflow-x-auto [scrollbar-width:none] [&::-webkit-scrollbar]:hidden">
                <ul role="list" className="flex items-center gap-1">
                  {headerNav.primary.map((item) => {
                    const isActive = activeTab === item.id;
                    return (
                      <li key={item.id}>
                        <button
                          type="button"
                          data-testid={`topbar-nav-${item.id}`}
                          aria-current={isActive ? 'page' : undefined}
                          onClick={() => {
                            setShowSystemMenu(false);
                            onSelectTab(item.id);
                          }}
                          className={`relative px-3 h-10 rounded-lg text-sm whitespace-nowrap shrink-0 transition-colors cursor-pointer inline-flex items-center focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#10345F] ${
                            isActive
                              ? 'text-[#10345F] font-semibold bg-[#10345F]/[0.07]'
                              : 'text-slate-600 font-medium hover:text-[#10345F] hover:bg-slate-100/80'
                          }`}
                        >
                          <span>{fr ? item.fr : item.en}</span>
                        </button>
                      </li>
                    );
                  })}

                </ul>
                </div>

                {/* Administrative 'System' Dropdown (Only rendered for roles with administrative functions); outside the scrolling strip so its menu is never clipped. */}
                {headerNav.systemGroups.length > 0 && (
                  <ul role="list" className="flex items-center shrink-0">
                    <li className="relative" ref={systemMenuRef}>
                      <button
                        type="button"
                        data-testid="topbar-system-trigger"
                        aria-haspopup="menu"
                        aria-expanded={showSystemMenu}
                        aria-controls="topbar-system-menu"
                        onClick={() => {
                          setShowQuickCreate(false);
                          setShowSystemMenu((prev) => !prev);
                        }}
                        className={`px-3 h-10 rounded-lg text-sm whitespace-nowrap shrink-0 transition-colors cursor-pointer inline-flex items-center gap-1.5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#10345F] ${
                          activeInSystem || showSystemMenu
                            ? 'text-[#10345F] font-semibold bg-[#10345F]/[0.07]'
                            : 'text-slate-600 font-medium hover:text-[#10345F] hover:bg-slate-100/80'
                        }`}
                      >
                        <Settings2 className="w-4 h-4 shrink-0" strokeWidth={1.75} aria-hidden="true" />
                        <span>{tr('System', 'Système')}</span>
                        <ChevronDown
                          className={`w-3.5 h-3.5 shrink-0 transition-transform ${showSystemMenu ? 'rotate-180' : ''}`}
                          aria-hidden="true"
                        />
                      </button>

                      {showSystemMenu && (
                        <div
                          id="topbar-system-menu"
                          role="menu"
                          data-testid="topbar-system-menu"
                          aria-label={tr('System administration menu', 'Menu d’administration système')}
                          className="absolute left-0 mt-2 w-72 max-h-[75vh] overflow-y-auto rounded-2xl bg-white border border-slate-200/90 shadow-xl p-2 z-50 space-y-2.5"
                        >
                          {headerNav.systemGroups.map((group, gIdx) => {
                            const headingId = `topbar-sys-group-${group.id}`;
                            return (
                              <div
                                key={group.id}
                                role="group"
                                aria-labelledby={headingId}
                                className={gIdx > 0 ? 'pt-2 border-t border-slate-100' : ''}
                              >
                                <p
                                  id={headingId}
                                  className="px-3 py-1 text-xs font-semibold text-[#10345F]/75"
                                >
                                  {fr ? group.fr : group.en}
                                </p>
                                <div className="mt-0.5 space-y-0.5">
                                  {group.items.map((item) => {
                                    const Icon = item.icon;
                                    const isActive = activeTab === item.id;
                                    return (
                                      <button
                                        key={item.id}
                                        type="button"
                                        role="menuitem"
                                        data-testid={`topbar-system-item-${item.id}`}
                                        aria-current={isActive ? 'page' : undefined}
                                        onClick={() => {
                                          onSelectTab(item.id);
                                          setShowSystemMenu(false);
                                        }}
                                        className={`w-full px-3 py-2 rounded-xl text-sm flex items-center gap-2.5 text-left transition-colors cursor-pointer ${
                                          isActive
                                            ? 'bg-[#10345F] text-white font-semibold'
                                            : 'text-slate-800 hover:bg-[#10345F]/[0.06] hover:text-[#10345F] font-medium'
                                        }`}
                                      >
                                        <Icon
                                          className={`w-4 h-4 shrink-0 ${isActive ? 'text-[#5EEAD4]' : 'text-[#10345F]'}`}
                                          strokeWidth={1.75}
                                          aria-hidden="true"
                                        />
                                        <span className="truncate">{fr ? item.fr : item.en}</span>
                                      </button>
                                    );
                                  })}
                                </div>
                              </div>
                            );
                          })}
                        </div>
                      )}
                    </li>
                  </ul>
                )}
              </nav>
            )}
          </div>

          {/* Right Controls: Search + Quick Create + Sync + Emergency + Language + Profile + Logout */}
          <div className="flex items-center justify-end gap-1.5 sm:gap-2 min-w-0 xl:shrink-0">
            {role !== 'patient' && (
              <button
                type="button"
                onClick={() => setShowCommandModal(true)}
                title={tr('Search (Ctrl+K)', 'Rechercher (Ctrl+K)')}
                aria-label={tr('Search patients and modules', 'Rechercher un patient ou un module')}
                className="w-9 h-9 sm:w-10 sm:h-10 md:w-52 xl:w-40 2xl:w-60 min-w-9 sm:min-w-10 shrink flex items-center justify-center md:justify-between gap-2 px-2.5 md:px-3 rounded-xl border border-slate-300/90 bg-white/90 hover:border-[#10345F] text-slate-500 text-sm transition-colors cursor-pointer"
              >
                <span className="flex items-center gap-2 min-w-0">
                  <Search className="w-4 h-4 shrink-0 text-slate-400" strokeWidth={1.75} aria-hidden="true" />
                  <span className="hidden md:inline truncate">
                    {canSearchPatients
                      ? tr('Search patients…', 'Rechercher…')
                      : tr('Search screens…', 'Rechercher…')}
                  </span>
                </span>
                <kbd className="hidden 2xl:inline-block px-1.5 py-0.5 rounded border border-slate-200 bg-slate-50 text-xs text-slate-500 shrink-0">
                  Ctrl K
                </kbd>
              </button>
            )}

            {bioFeedback && (
              <span
                role="status"
                className="hidden md:inline-flex items-center gap-1 px-2.5 h-10 rounded-lg bg-[#10345F]/10 border border-[#10345F]/25 text-[#10345F] text-sm"
              >
                <CheckCircle2 className="w-4 h-4" aria-hidden="true" />
                <span>{bioFeedback}</span>
              </span>
            )}

            {/* Quick-Create (+) Popover */}
            {role !== 'patient' && quickCreateActions.length > 0 && (
              <div className="relative hidden sm:block" ref={quickMenuRef}>
                <button
                  type="button"
                  onClick={() => {
                    setShowSystemMenu(false);
                    setShowQuickCreate((v) => !v);
                  }}
                  aria-expanded={showQuickCreate}
                  aria-haspopup="menu"
                  title={tr('Quick actions', 'Actions rapides')}
                  className="inline-flex items-center gap-1.5 px-3 h-10 rounded-xl bg-[#10345F] text-white hover:bg-[#0B2545] text-sm font-medium whitespace-nowrap transition-colors cursor-pointer"
                >
                  <Plus className="w-4 h-4" strokeWidth={2} aria-hidden="true" />
                  <span className="hidden md:inline">{tr('Quick', 'Rapide')}</span>
                </button>
                {showQuickCreate && (
                  <div
                    role="menu"
                    className="absolute right-0 mt-2 w-64 rounded-2xl bg-white border border-slate-200/90 shadow-xl p-1.5 z-50"
                  >
                    <p className="px-3 py-1.5 text-xs font-semibold text-[#10345F]/75">
                      {tr('Quick Workflows', 'Actions rapides')}
                    </p>
                    {quickCreateActions.map((a) => {
                      const Icon = a.icon;
                      return (
                        <button
                          key={a.id}
                          type="button"
                          role="menuitem"
                          onClick={() => {
                            onSelectTab(a.tab);
                            setShowQuickCreate(false);
                          }}
                          className="w-full px-3 py-2 rounded-xl text-sm text-slate-800 hover:bg-[#10345F]/[0.06] hover:text-[#10345F] flex items-center gap-2.5 text-left transition-colors cursor-pointer"
                        >
                          <Icon className="w-4 h-4 shrink-0 text-[#10345F]" strokeWidth={1.75} aria-hidden="true" />
                          <span className="truncate font-medium">{a.label}</span>
                        </button>
                      );
                    })}
                  </div>
                )}
              </div>
            )}

            {/* Below 2xl the sync chip shows only its status dot (the full status stays in its accessible name and popover). */}
            <div className="[&_[data-testid=sync-status-label]]:hidden 2xl:[&_[data-testid=sync-status-label]]:inline">
              <SyncStatusIndicator
                language={language}
                canOpenSyncQueue={hospitalStaff && canSeeTab(myRoles, 'sync')}
                onOpenSyncQueue={() => onSelectTab('sync')}
                onDataMutated={onDataMutated}
              />
            </div>

            {currentUser && role !== 'patient' && (
              <NotificationsBell
                language={fr ? 'fr' : 'en'}
                onNavigate={onSelectTab}
                canOpen={(tab) => canSeeTab(myRoles, tab)}
              />
            )}

            {hospitalStaff && onOpenEmergencyModal && (
              <button
                type="button"
                onClick={onOpenEmergencyModal}
                title={tr('Broadcast a hospital emergency', 'Déclencher une alerte d’urgence hospitalière')}
                aria-label={tr('Emergency', 'Urgence')}
                className="inline-flex items-center justify-center gap-1.5 w-9 h-9 sm:w-auto sm:h-10 sm:px-3 rounded-xl border border-red-300 bg-white text-red-700 hover:bg-red-50 text-sm font-medium transition-colors whitespace-nowrap cursor-pointer"
              >
                <Siren className="w-4 h-4" strokeWidth={1.75} aria-hidden="true" />
                <span className="hidden 2xl:inline">{fr ? 'Urgence' : 'Emergency'}</span>
              </button>
            )}

            {/* Phones: the select is laid over a short language code so it never gets clipped; the native picker still lists full names. */}
            <div className="relative shrink-0">
              <span
                aria-hidden="true"
                className="sm:hidden inline-flex items-center justify-center w-11 h-9 rounded-xl border border-slate-300 bg-white text-xs font-semibold text-slate-800"
              >
                {LANGUAGE_CODES[language] ?? language.slice(0, 2).toUpperCase()}
              </span>
              <select
                value={language}
                onChange={(e) => onLanguageChange(e.target.value as Language)}
                aria-label={tr('Language', 'Langue')}
                title={tr('Language', 'Langue')}
                className="absolute inset-0 w-full h-full opacity-0 sm:static sm:opacity-100 sm:w-auto sm:h-10 sm:px-2.5 rounded-xl border border-slate-300 bg-white text-sm text-slate-800 cursor-pointer"
              >
                <option value="en">English</option>
                <option value="fr">Français</option>
                <option value="es">Español</option>
                <option value="pidgin">Pidgin</option>
                <option value="fulfulde">Fulfulde</option>
              </select>
            </div>

            {isBiometricAvailable && currentUser && (
              <button
                type="button"
                onClick={handleRegisterBiometrics}
                disabled={isRegLoading}
                title={tr('Set up fingerprint or face sign-in on this device', 'Configurer la connexion par empreinte ou visage sur cet appareil')}
                aria-label={tr('Set up biometric sign-in', 'Configurer la connexion biométrique')}
                className="hidden md:inline-flex w-10 h-10 items-center justify-center rounded-xl border border-slate-200 text-slate-600 hover:bg-slate-100 transition-colors cursor-pointer"
              >
                {isRegLoading ? (
                  <div className="w-4 h-4 border-2 border-[#10345F]/30 border-t-[#10345F] rounded-full animate-spin" />
                ) : (
                  <Fingerprint className="w-4 h-4" strokeWidth={1.75} aria-hidden="true" />
                )}
              </button>
            )}

            {currentUser && (
              <div className="hidden lg:flex items-center gap-2 pl-2 border-l border-slate-200">
                <div
                  aria-hidden="true"
                  className="w-9 h-9 rounded-full bg-[#10345F]/10 text-[#10345F] flex items-center justify-center text-sm font-semibold"
                >
                  {currentUser.fullName.replace(/^(Dr\.|Prof\.)\s*/i, '').charAt(0)}
                </div>
                <div className="leading-tight min-w-0">
                  <span className="block text-sm font-semibold text-slate-900 max-w-36 truncate">
                    {currentUser.fullName}
                  </span>
                  <span className="block text-xs text-slate-500 max-w-36 truncate">
                    {ROLE_LABELS[role]?.[fr ? 'fr' : 'en'] ?? role}
                  </span>
                </div>
              </div>
            )}

            {onLogout && (
              <button
                type="button"
                onClick={onLogout}
                title={tr('Log out', 'Se déconnecter')}
                aria-label={tr('Logout', 'Déconnexion')}
                className="inline-flex items-center justify-center gap-1.5 w-9 h-9 sm:w-auto sm:h-10 sm:px-3 rounded-xl border border-slate-300 text-slate-700 hover:bg-slate-50 hover:border-[#10345F]/40 text-sm font-medium transition-colors whitespace-nowrap cursor-pointer"
              >
                <LogOut className="w-4 h-4" strokeWidth={1.75} aria-hidden="true" />
                <span aria-hidden="true" className="hidden 2xl:inline">{fr ? 'Déconnexion' : 'Logout'}</span>
              </button>
            )}
          </div>
        </div>
      </header>

      {/* Frosted-Glass Command Palette (Ctrl+K) with Keyboard Navigation & Direct Patient Quick-View */}
      {showCommandModal && (
        <div
          className="fixed inset-0 z-50 flex items-start justify-center pt-16 p-4 bg-slate-950/40 backdrop-blur-[2px]"
          onClick={(e) => {
            if (e.target === e.currentTarget) setShowCommandModal(false);
          }}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-label={tr('Command search', 'Recherche rapide')}
            className="bg-white/95 backdrop-blur-xl rounded-2xl max-w-xl w-full border border-slate-200/90 shadow-2xl overflow-hidden"
          >
            <div className="px-4 h-14 border-b border-slate-200/80 flex items-center gap-3">
              <Search className="w-4 h-4 text-[#10345F] shrink-0" aria-hidden="true" strokeWidth={1.9} />
              <input
                type="search"
                autoFocus
                value={cmdSearch}
                onChange={(e) => setCmdSearch(e.target.value)}
                onKeyDown={handlePaletteKeyDown}
                aria-label={tr('Search patients or screens', 'Rechercher un patient ou un écran')}
                placeholder={tr('Patient name, clinic ID, or screen…', 'Nom du patient, N° dossier ou écran…')}
                className="flex-1 min-w-0 text-sm bg-transparent text-slate-900 placeholder:text-slate-400 focus:outline-none [&::-webkit-search-cancel-button]:hidden"
              />
              <button
                type="button"
                onClick={() => setShowCommandModal(false)}
                aria-label={tr('Close search', 'Fermer la recherche')}
                className="w-9 h-9 inline-flex items-center justify-center rounded-lg text-slate-500 hover:bg-slate-100 cursor-pointer"
              >
                <X className="w-4 h-4" aria-hidden="true" />
              </button>
            </div>

            <div className="p-4 space-y-5 max-h-[70vh] overflow-y-auto">
              {canSearchPatients && cmdSearch.trim() && (
                <section className="space-y-2">
                  <h2 className="text-xs font-semibold text-slate-500">
                    {tr('Patients (Opens Quick View)', 'Patients (Aperçu rapide)')}
                  </h2>
                  {serverPatients?.error ? (
                    <p role="alert" className="text-sm text-amber-800" data-testid="topbar-patient-search-error">
                      {tr('Patient search failed.', 'La recherche de patient a échoué.')} {serverPatients.error}
                    </p>
                  ) : serverSearching ? (
                    <p role="status" className="text-sm text-slate-500">{tr('Searching…', 'Recherche…')}</p>
                  ) : matchedPatients.length === 0 ? (
                    <p className="text-sm text-slate-500">{tr('No patient matches.', 'Aucun patient ne correspond.')}</p>
                  ) : (
                    <ul className="divide-y divide-slate-100 border border-slate-200/80 rounded-xl overflow-hidden">
                      {matchedPatients.map((pt, idx) => {
                        const isSelected = activeIndex === idx;
                        return (
                          <li key={pt.id}>
                            <button
                              type="button"
                              onMouseEnter={() => setActiveIndex(idx)}
                              onClick={() =>
                                activatePaletteItem({
                                  kind: 'patient',
                                  id: pt.id,
                                  title: pt.fullName,
                                  subtitle: `${pt.clinicNumber} · ${pt.age} · ${pt.village}`,
                                })
                              }
                              className={`w-full px-3.5 py-2.5 flex items-center justify-between gap-3 text-left transition-colors cursor-pointer ${
                                isSelected ? 'bg-[#10345F]/8' : 'hover:bg-slate-50'
                              }`}
                            >
                              <span className="min-w-0">
                                <span className="block text-sm font-semibold text-slate-900 truncate">{pt.fullName}</span>
                                <span className="block text-xs text-slate-500 truncate">
                                  {pt.clinicNumber} · {pt.age} · {pt.village}
                                </span>
                              </span>
                              <span className="text-xs font-medium text-[#10345F] inline-flex items-center gap-1 shrink-0">
                                {tr('Quick View', 'Aperçu')}
                                <ArrowRight className="w-3.5 h-3.5" aria-hidden="true" />
                              </span>
                            </button>
                          </li>
                        );
                      })}
                    </ul>
                  )}
                </section>
              )}

              <section className="space-y-2">
                <h2 className="text-xs font-semibold text-slate-500">
                  {tr('Screens & Workspaces', 'Écrans et espaces')}
                </h2>
                {matchedScreens.length === 0 ? (
                  <p className="text-sm text-slate-500">{tr('No screen matches.', 'Aucun écran ne correspond.')}</p>
                ) : (
                  <ul className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                    {matchedScreens.map((s, sIdx) => {
                      const flatIdx = (canSearchPatients && cmdSearch.trim() ? matchedPatients.length : 0) + sIdx;
                      const isSelected = activeIndex === flatIdx;
                      const Icon = s.icon;
                      return (
                        <li key={s.id}>
                          <button
                            type="button"
                            onMouseEnter={() => setActiveIndex(flatIdx)}
                            onClick={() => activatePaletteItem({ kind: 'screen', id: s.id, title: fr ? s.fr : s.en })}
                            className={`w-full min-h-10 px-3 py-2 rounded-xl border text-left text-sm flex items-center justify-between gap-2 transition-colors cursor-pointer ${
                              isSelected
                                ? 'border-[#10345F] bg-[#10345F]/8 text-[#10345F] font-medium'
                                : 'border-slate-200/80 text-slate-800 hover:border-[#10345F]/50'
                            }`}
                          >
                            <span className="inline-flex items-center gap-2 min-w-0">
                              <Icon className="w-4 h-4 shrink-0 text-[#10345F]" strokeWidth={1.75} aria-hidden="true" />
                              <span className="truncate">{fr ? s.fr : s.en}</span>
                            </span>
                            <ArrowRight className="w-3.5 h-3.5 text-slate-400 shrink-0" aria-hidden="true" />
                          </button>
                        </li>
                      );
                    })}
                  </ul>
                )}
              </section>
            </div>

            <div className="px-4 py-2.5 border-t border-slate-200/80 bg-slate-50/70 flex items-center justify-between text-xs text-slate-500">
              <span>{tr('Use ↑ ↓ to navigate · Enter to open · Esc to close', '↑ ↓ pour naviguer · Entrée pour ouvrir · Échap pour fermer')}</span>
            </div>
          </div>
        </div>
      )}
    </>
  );
};
