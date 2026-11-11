/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR Navigation Sidebar
 * Developed by Opes Health Systems
 */

import React from 'react';
import {
  ClipboardList,
  Stethoscope,
  Users,
  CalendarCheck,
  PackageCheck,
  FileBarChart2,
  Bed,
  Wallet,
  MessageSquare,
  TestTube2,
  BellRing,
  Video,
  Settings,
  ShieldCheck,
  Network,
  LayoutGrid,
  FileText,
} from 'lucide-react';
import { Language, AppRole } from '../types/index.ts';
import { translations } from '../i18n/translations.ts';

interface SidebarProps {
  currentTab: string;
  onSelectTab: (tab: string) => void;
  language: Language;
  role: AppRole;
}

export const Sidebar: React.FC<SidebarProps> = ({
  currentTab,
  onSelectTab,
  language,
  role,
}) => {
  const t = translations[language];

  const menuItems = role === 'clinician' ? [
    { section: 'Clinical', items: [
      { id: 'triage', label: t.navTriage || 'Triage', icon: ClipboardList },
      { id: 'consult', label: t.navConsult || 'Consultation', icon: Stethoscope },
      { id: 'ipd', label: 'Ward/IPD', icon: Bed },
      { id: 'clinics', label: 'Specialized Programs', icon: LayoutGrid },
      { id: 'telehealth', label: 'Telehealth', icon: Video },
    ]},
    { section: 'Diagnostics', items: [
      { id: 'lab', label: 'Lab & Radiology', icon: TestTube2 },
      { id: 'pharmacy', label: 'Pharmacy Store', icon: PackageCheck },
    ]},
    { section: 'Operations', items: [
      { id: 'comm', label: 'Internal Messaging', icon: MessageSquare },
      { id: 'billing', label: 'Revenue & Billing', icon: Wallet },
      { id: 'reports', label: 'Outreach Reports', icon: FileBarChart2 },
      { id: 'alerts', label: 'Public Health Alerts', icon: BellRing },
    ]},
    { section: 'System', items: [
      { id: 'templates', label: 'Document Templates', icon: FileText },
      { id: 'gateway', label: 'Interop Gateway', icon: Network },
      { id: 'sync', label: 'PostgreSQL Sync', icon: ShieldCheck },
    ]}
  ] : role === 'admin' ? [
    { section: 'Administration', items: [
      { id: 'reports', label: 'Operational Reports', icon: FileBarChart2 },
      { id: 'directory', label: 'Patient Registry (MPI)', icon: Users },
      { id: 'system', label: 'System Settings', icon: Settings },
      { id: 'sync', label: 'Sync Manager', icon: ShieldCheck },
    ]}
  ] : [];

  if (role === 'patient') return null;

  return (
    <aside className="no-print hidden lg:flex flex-col w-64 bg-white dark:bg-slate-900 border-r border-slate-200 dark:border-slate-800 h-screen sticky top-0 overflow-y-auto shrink-0 transition-colors">
      <div className="flex-1 py-6 px-4 space-y-8">
        {menuItems.map((section, idx) => (
          <div key={idx} className="space-y-2">
            <h3 className="px-3 text-[10px] font-black text-slate-400 dark:text-slate-500 uppercase tracking-widest">
              {section.section}
            </h3>
            <div className="space-y-1">
              {section.items.map((item) => {
                const isActive = currentTab === item.id;
                return (
                  <button
                    key={item.id}
                    onClick={() => onSelectTab(item.id)}
                    className={`w-full flex items-center gap-3 px-3 py-2.5 rounded-xl text-xs font-bold transition-all group ${
                      isActive
                        ? 'bg-teal-600 text-white shadow-lg shadow-teal-600/20'
                        : 'text-slate-500 dark:text-slate-400 hover:bg-slate-50 dark:hover:bg-slate-800 hover:text-slate-900 dark:hover:text-white'
                    }`}
                  >
                    <item.icon className={`w-4 h-4 shrink-0 transition-transform ${isActive ? 'scale-110' : 'group-hover:scale-110'}`} />
                    <span className="truncate">{item.label}</span>
                    {isActive && (
                      <div className="ml-auto w-1.5 h-1.5 rounded-full bg-white shadow-[0_0_8px_rgba(255,255,255,0.8)]" />
                    )}
                  </button>
                );
              })}
            </div>
          </div>
        ))}
      </div>

      <div className="p-4 border-t border-slate-100 dark:border-slate-800">
        <div className="bg-slate-50 dark:bg-slate-800/50 rounded-2xl p-4 flex items-center gap-3">
          <div className="w-8 h-8 rounded-lg bg-teal-600 flex items-center justify-center text-white shadow-sm ring-2 ring-teal-500/20">
            <ShieldCheck className="w-4 h-4" />
          </div>
          <div className="flex-1 min-w-0">
            <p className="text-[10px] font-black text-slate-900 dark:text-white uppercase truncate">V3.4 Stable</p>
            <p className="text-[9px] text-slate-500 font-bold uppercase tracking-tight truncate">Offline SQL Engine</p>
          </div>
        </div>
      </div>
    </aside>
  );
};
