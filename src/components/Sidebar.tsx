/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Navigation sidebar (desktop pinned + mobile/tablet drawer). Need-first, grouped per role; every item passes canSeeTab.
 * Developed by Opes Health Systems
 */

import React, { useState } from 'react';
import { ChevronDown, X } from 'lucide-react';
import { Language, AppRole } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useApiFlag } from '../api/apiFlags';
import { useEnabledRegisterModules } from '../api/useRegisterModules';
import { useEnabledStandardsModules } from '../api/useStandardsModules';
import { useEnabledClinicalModules } from '../api/useClinicalModules';
import { clinicalModuleName, clinT } from '../i18n/clinicalScreens';
import { registerModuleName, regT } from '../i18n/registerScreens';
import { menuFor, SECTION_LABELS } from '../navigation/menus';
import { canSeeTab } from '../navigation/permissions';
import { DYNAMIC_PREFIXES, TAB_BY_ID, canonicalTab, type ModuleFlag } from '../navigation/tabs';
import { MODULE_OFF } from '../navigation/panels';
import { useAuth } from '../context/AuthContext.tsx';
import { BRAND_EMBLEM_WHITE, BRAND_ICON_SVG, BRAND_NAME } from '../brand';

interface SidebarProps {
  currentTab: string;
  onSelectTab: (tab: string) => void;
  language: Language;
  role: AppRole;
  /** Every role the account holds; defaults to [role]. */
  roles?: AppRole[];
  isOpenMobile?: boolean;
  onCloseMobile?: () => void;
}

interface NavItem { id: string; label: string; icon: React.ComponentType<{ className?: string }>; disabled?: boolean; badge?: number }
interface NavSection { title: string; items: NavItem[]; collapsible?: boolean }

/** Reads the four module flags the navigation needs (hooks are always called in the same order). */
export function useNavFlags(): (flag: string) => boolean {
  const flags: Record<ModuleFlag, boolean> = {
    hospital_operations: useApiFlag('hospital_operations'),
    revenue_cycle: useApiFlag('revenue_cycle'),
    outpatient_clinical: useApiFlag('outpatient_clinical'),
    orders_medication: useApiFlag('orders_medication'),
  };
  return (f: string) => !!flags[f as ModuleFlag];
}

export const Sidebar: React.FC<SidebarProps> = ({
  currentTab,
  onSelectTab,
  language,
  role,
  roles,
  isOpenMobile = false,
  onCloseMobile,
}) => {
  const fr = language === 'fr';
  const regLang = fr ? 'fr' : 'en';
  const allRoles = roles && roles.length ? roles : [role];
  const flagOn = useNavFlags();
  const clinicalModules = useEnabledClinicalModules(role);
  const standardsModules = useEnabledStandardsModules();
  const registerModules = useEnabledRegisterModules();
  const queuedConsultsCount = offlineDb
    .getRemoteConsults()
    .filter((r) => r.status === 'queued' || r.status === 'active').length;

  // The menu lists only what the account can open right now: a screen the role may not see (canSeeTab, in menuFor) or whose
  // module is switched off for the clinic is left out, never shown as a dead or "not authorised" entry.


  const sections: NavSection[] = menuFor(role, allRoles)
    .map((s) => ({
      title: fr ? SECTION_LABELS[s.section].fr : SECTION_LABELS[s.section].en,
      items: s.items
        // the generic standards screen is only listed when a standards module is ON
        .filter((t) => t.id !== 'standards' || standardsModules.length > 0)
        .map((t) => ({
          id: t.id,
          label: fr ? t.fr : t.en,
          icon: t.icon,
          disabled: !!t.flag && !flagOn(t.flag),
          badge: t.id === 'telehealth' ? queuedConsultsCount : undefined,
        })),
    }))
    .filter((s) => s.items.length);

  const clinPrefix = DYNAMIC_PREFIXES.find((p) => p.prefix === 'clin-')!;
  const regPrefix = DYNAMIC_PREFIXES.find((p) => p.prefix === 'reg-')!;
  const clinicalItems: NavItem[] = clinicalModules
    .filter((m) => canSeeTab(allRoles, `clin-${m.module}`))
    .slice()
    .sort((a, b) => a.number - b.number)
    .map((m) => ({ id: `clin-${m.module}`, label: clinicalModuleName(m.module, regLang), icon: clinPrefix.icon }));
  const moreItems: NavItem[] = registerModules
    .filter((m) => canSeeTab(allRoles, `reg-${m.module}`))
    .map((m) => ({ id: `reg-${m.module}`, label: registerModuleName(m.module, regLang), icon: regPrefix.icon }))
    .sort((a, b) => a.label.localeCompare(b.label, regLang));
  // Optional modules a clinic switched on: grouped and collapsed, so the daily menu above stays short. One entry per module.
  const unique = (items: NavItem[]) => items.filter((it, i) => items.findIndex((o) => o.id === it.id) === i);
  if (clinicalItems.length) sections.push({ title: clinT(regLang)('Clinical modules'), items: unique(clinicalItems), collapsible: true });
  if (moreItems.length) sections.push({ title: regT(regLang)('More modules'), items: unique(moreItems), collapsible: true });

  // The platform operator works in a console with its own look, so it is never mistaken for a hospital workspace.
  const consoleMode = role === 'saas_admin' || role === 'platform_admin';
  // What the person is working in, shown at the top of the navigation: the platform console, or their hospital.
  let facilityName: string | null = null;
  try { facilityName = useAuth().currentUser?.facilityName ?? null; } catch { facilityName = null; /* rendered outside the auth provider (tests) */ }
  const workspaceLabel = consoleMode ? (fr ? 'Console de la plateforme' : 'Platform console') : (facilityName || 'Medicabria');
  const active = canonicalTab(currentTab);
  const [openGroups, setOpenGroups] = useState<Record<string, boolean>>({});
  const handleSelect = (id: string) => {
    onSelectTab(id);
    if (onCloseMobile) onCloseMobile();
  };

  // A short optional group is simply shown; a long one starts collapsed unless the person opened it or is on one of its screens.
  const isOpen = (section: NavSection) => !section.collapsible || (openGroups[section.title] ?? section.items.length <= 6) || section.items.some((i) => i.id === active);

  const renderNavContent = () => (
    <nav aria-label={fr ? 'Navigation principale' : 'Main navigation'} className="flex-1 min-h-0 overflow-y-auto py-4 px-3 space-y-4">
      {sections.map((section) => (
        <div key={section.title} className="space-y-1.5" data-testid="nav-section">
          {section.collapsible ? (
            <button
              type="button"
              data-nav-toggle
              aria-expanded={isOpen(section)}
              onClick={() => setOpenGroups((g) => ({ ...g, [section.title]: !isOpen(section) }))}
              className="w-full min-h-9 px-3 flex items-center justify-between gap-2 rounded-lg text-xs font-medium text-slate-500 hover:bg-white/70 hover:text-slate-800 cursor-pointer"
            >
              <span className="flex items-center gap-1.5"><span>{section.title}</span><span className="tabular-nums">{section.items.length}</span></span>
              <ChevronDown aria-hidden="true" className={`w-4 h-4 transition-transform ${isOpen(section) ? 'rotate-180' : ''}`} />
            </button>
          ) : (
            <h3 className="px-3 text-xs font-medium text-slate-500">{section.title}</h3>
          )}
          <ul className={isOpen(section) ? 'space-y-1' : 'hidden'}>
            {section.items.map((item) => {
              const isActive = active === item.id;
              const Icon = item.icon;
              return (
                <li key={item.id}>
                  <button
                    type="button"
                    data-tab={item.id}
                    disabled={item.disabled}
                    aria-disabled={item.disabled || undefined}
                    aria-current={isActive ? 'page' : undefined}
                    title={item.disabled ? (fr ? MODULE_OFF.fr : MODULE_OFF.en) : undefined}
                    onClick={() => !item.disabled && handleSelect(item.id)}
                    className={`w-full min-h-9 flex items-center gap-3 px-3 py-1.5 rounded-lg text-sm text-left transition-colors ${
                      item.disabled
                        ? 'text-slate-400 cursor-not-allowed'
                        : isActive
                        ? 'bg-teal-700 text-white font-semibold cursor-pointer'
                        : 'text-slate-700 font-medium hover:bg-white/70 hover:text-slate-900 cursor-pointer'
                    }`}
                  >
                    <Icon className="w-[18px] h-[18px] shrink-0" />
                    <span className="flex-1 min-w-0">
                      <span className="block truncate">{item.label}</span>
                      {item.disabled && <span className="block text-xs text-slate-500">{fr ? MODULE_OFF.fr : MODULE_OFF.en}</span>}
                    </span>
                    {typeof item.badge === 'number' && item.badge > 0 && (
                      <span className={`ml-auto text-xs font-mono px-1.5 py-0.5 rounded font-bold ${isActive ? 'bg-white text-teal-900' : 'bg-slate-100 text-slate-800'}`}>
                        {item.badge}
                      </span>
                    )}
                  </button>
                </li>
              );
            })}
          </ul>
        </div>
      ))}
    </nav>
  );

  // After every hook: a patient-only account has no staff navigation.
  if (role === 'patient' && allRoles.length === 1) return null;

  const renderSidebarEmblem = () => (
    <div
      data-testid="sidebar-white-emblem"
      className="mt-auto shrink-0 border-t border-white/10 px-4 py-3.5 flex items-center justify-start gap-3 select-none"
    >
      <img
        src={BRAND_EMBLEM_WHITE}
        alt={`${BRAND_NAME} IHIS Official Emblem`}
        referrerPolicy="no-referrer"
        className="w-12 h-12 shrink-0 object-contain opacity-90"
      />
      <div className="min-w-0 leading-tight">
        <p className="text-xs font-semibold text-white/90 truncate">{BRAND_NAME} IHIS</p>
        <p className="text-[12px] text-[#8fb0dd] truncate">Opes Health Systems</p>
      </div>
    </div>
  );

  return (
    <>
      <aside data-console={consoleMode || undefined} className="app-nav no-print hidden lg:flex flex-col w-64 border-r h-full overflow-hidden shrink-0">
        <div className="shrink-0 px-5 pt-5 pb-1 flex items-center gap-2.5 min-w-0">
          <img
            src={BRAND_ICON_SVG}
            alt=""
            aria-hidden="true"
            referrerPolicy="no-referrer"
            className="w-6 h-6 shrink-0 object-contain"
          />
          <p className="app-nav-label truncate" title={workspaceLabel}>{workspaceLabel}</p>
        </div>
        {renderNavContent()}
        {renderSidebarEmblem()}
      </aside>

      {isOpenMobile && (
        <div className="no-print lg:hidden fixed inset-0 z-50 flex">
          <div className="fixed inset-0 bg-slate-950/50" onClick={onCloseMobile} />
          <aside data-console={consoleMode || undefined} className="app-nav relative z-10 flex flex-col w-72 max-w-[85vw] border-r h-full overflow-hidden">
            <div className="app-nav-head px-4 py-4 flex items-center justify-between gap-2 shrink-0 z-10">
              <div className="flex items-center gap-2 min-w-0">
                <img
                  src={BRAND_ICON_SVG}
                  alt=""
                  aria-hidden="true"
                  referrerPolicy="no-referrer"
                  className="w-6 h-6 shrink-0 object-contain"
                />
                <span className="app-nav-label truncate">{workspaceLabel}</span>
              </div>
              <button
                onClick={onCloseMobile}
                className="app-nav-close p-2 rounded-lg cursor-pointer"
                aria-label={fr ? 'Fermer le menu' : 'Close navigation menu'}
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            {renderNavContent()}
            {renderSidebarEmblem()}
          </aside>
        </div>
      )}
    </>
  );
};

