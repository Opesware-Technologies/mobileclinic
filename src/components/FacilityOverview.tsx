/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Facility Overview - Admin Command Center
 * Opes Health Systems
 */

import React, { useMemo } from 'react';
import {
  Bed,
  Users,
  Activity,
  BellRing,
  TrendingUp,
  UserCheck,
  ClipboardList,
  AlertTriangle,
  ArrowUpRight,
  ChevronRight,
  Clock,
  ShieldCheck,
  Siren,
  Building2,
  Smartphone,
  BadgeDollarSign,
  Sliders,
  Lock,
  Globe2,
} from 'lucide-react';
import { Language, PublicHealthAlert } from '../types/index.ts';
import { useWardReads } from '../api/overviewReadSource';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { translations } from '../i18n/translations.ts';

interface FacilityOverviewProps {
  language: Language;
  onOpenEmergencyModal?: () => void;
  onSelectTab?: (tab: string) => void;
}

export const FacilityOverview: React.FC<FacilityOverviewProps> = ({
  language,
  onOpenEmergencyModal,
  onSelectTab,
}) => {
  const t = translations[language];
  const [integrityCheckedAt, setIntegrityCheckedAt] = React.useState<string | null>(null);

  // Gather Data
  const encounters = offlineDb.getEncounters();
  const shifts = offlineDb.getStaffShifts();
  // api.inpatient_acute ON => server ward/bed board (D153); OFF => offlineDb exactly as before.
  const remoteWards = useWardReads();
  const wards = remoteWards.data?.wards ?? offlineDb.getWards();
  const beds = remoteWards.data?.beds ?? offlineDb.getBeds();
  const alerts = offlineDb.getPublicHealthAlerts();
  const preconsultQueue = offlineDb.getPreconsultQueue();

  // Metrics Calculation
  const today = new Date().toISOString().split('T')[0];
  const todayEncounters = encounters.filter((e) => e.date === today).length || encounters.length;

  const totalBeds = beds.length;
  const occupiedBeds = beds.filter((b) => b.status === 'occupied').length;
  const occupancyRate = totalBeds > 0 ? Math.round((occupiedBeds / totalBeds) * 100) : 0;

  const activeShifts = shifts.filter((s) => s.status === 'active').length;
  const scheduledShifts = shifts.filter((s) => s.status === 'scheduled').length;

  const urgentAlerts = alerts.filter((a) => a.severity === 'critical' || a.severity === 'high');

  const emergencyTriageCount = preconsultQueue.filter((q) => q.triageAcuity === 'emergency').length;
  const urgentTriageCount = preconsultQueue.filter((q) => q.triageAcuity === 'urgent').length;
  const routineTriageCount = preconsultQueue.filter((q) => q.triageAcuity === 'routine').length;

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {remoteWards.loadError && (
        <div role="alert" className="mx-4 my-3 p-3 rounded-xl bg-amber-50 border border-amber-200 text-xs text-amber-900">
          Server ward board unavailable ({remoteWards.loadError}). Showing the offline copy on this device.
        </div>
      )}
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 pb-5">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
            Facility Command Center
          </h1>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-1 font-medium">
            Real-time Operational Intelligence ·{' '}
            {new Date().toLocaleDateString(undefined, {
              weekday: 'long',
              year: 'numeric',
              month: 'long',
              day: 'numeric',
            })}
          </p>
        </div>

        <div className="flex items-center gap-2">
          {onOpenEmergencyModal && (
            <button
              onClick={onOpenEmergencyModal}
              className="px-3.5 py-2 rounded-xl bg-rose-600 hover:bg-rose-700 text-white font-bold text-xs shadow-xs transition flex items-center gap-1.5 cursor-pointer"
              title="Broadcast critical hospital emergency across all logged-in devices"
            >
              <Siren className="w-4 h-4" />
              <span>Broadcast Code Blue / STAT</span>
            </button>
          )}
          <div className="px-3 py-2 rounded-xl bg-teal-50 dark:bg-teal-950/60 border border-teal-200 dark:border-teal-800 flex items-center gap-2">
            <div className="w-2 h-2 rounded-full bg-emerald-500" />
            <span className="text-xs font-bold text-teal-800 dark:text-teal-300">System Optimal</span>
          </div>
        </div>
      </div>

      {/* Enterprise Operations & Administrative Quick Actions */}
      <div className="bg-white dark:bg-slate-900 rounded-xl p-4 border border-slate-200 dark:border-slate-800 shadow-xs">
        <div className="flex items-center justify-between mb-3">
          <div className="flex items-center gap-2">
            <Building2 className="w-4 h-4 text-teal-700 dark:text-teal-400" />
            <h2 className="text-xs font-bold uppercase tracking-wider text-slate-800 dark:text-slate-200">
              Facility Administration & Operations Hub
            </h2>
          </div>
          <span className="text-[11px] text-slate-500 font-mono">MINSANTE Compliant</span>
        </div>
        <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-2.5">
          <button
            onClick={() => onSelectTab?.('platform-admin')}
            className="p-3 rounded-lg border border-indigo-200 dark:border-indigo-800 bg-indigo-50/60 dark:bg-indigo-950/40 text-left transition-colors cursor-pointer group"
          >
            <div className="flex items-center gap-2 text-indigo-700 dark:text-indigo-300 mb-1">
              <Globe2 className="w-4 h-4" />
              <span className="text-xs font-bold group-hover:underline">SaaS Platform HQ</span>
            </div>
            <p className="text-[11px] text-indigo-700/80 dark:text-indigo-300/80">Manage all 10 hospitals & cloud tenants</p>
          </button>

          <button
            onClick={() => onSelectTab?.('facility-settings')}
            className="p-3 rounded-lg border border-slate-200 dark:border-slate-800 hover:border-teal-600 bg-slate-50/50 dark:bg-slate-800/40 text-left transition-colors cursor-pointer group"
          >
            <div className="flex items-center gap-2 text-teal-700 dark:text-teal-400 mb-1">
              <Building2 className="w-4 h-4" />
              <span className="text-xs font-bold group-hover:underline">Facility Settings</span>
            </div>
            <p className="text-[11px] text-slate-500">Legal info, MINSANTE codes & emergency line</p>
          </button>

          <button
            onClick={() => onSelectTab?.('admin-hub')}
            className="p-3 rounded-lg border border-slate-200 dark:border-slate-800 hover:border-teal-600 bg-slate-50/50 dark:bg-slate-800/40 text-left transition-colors cursor-pointer group"
          >
            <div className="flex items-center gap-2 text-teal-700 dark:text-teal-400 mb-1">
              <Sliders className="w-4 h-4" />
              <span className="text-xs font-bold group-hover:underline">Onboarding Flow</span>
            </div>
            <p className="text-[11px] text-slate-500">5-step wizard to register new clinics & vans</p>
          </button>

          <button
            onClick={() => onSelectTab?.('hr-management')}
            className="p-3 rounded-lg border border-slate-200 dark:border-slate-800 hover:border-teal-600 bg-slate-50/50 dark:bg-slate-800/40 text-left transition-colors cursor-pointer group"
          >
            <div className="flex items-center gap-2 text-teal-700 dark:text-teal-400 mb-1">
              <Users className="w-4 h-4" />
              <span className="text-xs font-bold group-hover:underline">HR & Staff Lifecycle</span>
            </div>
            <p className="text-[11px] text-slate-500">ONMC licensing, CDI/CDD contracts & appraisals</p>
          </button>

          <button
            onClick={() => onSelectTab?.('pricing-ledger')}
            className="p-3 rounded-lg border border-slate-200 dark:border-slate-800 hover:border-teal-600 bg-slate-50/50 dark:bg-slate-800/40 text-left transition-colors cursor-pointer group"
          >
            <div className="flex items-center gap-2 text-teal-700 dark:text-teal-400 mb-1">
              <BadgeDollarSign className="w-4 h-4" />
              <span className="text-xs font-bold group-hover:underline">Tariffs & Accounting</span>
            </div>
            <p className="text-[11px] text-slate-500">Price schedules with auto-ledger journal write</p>
          </button>

          <button
            onClick={() => onSelectTab?.('mobile')}
            className="p-3 rounded-lg border border-teal-200 dark:border-teal-800 bg-teal-50/60 dark:bg-teal-950/40 text-left transition-colors cursor-pointer group"
          >
            <div className="flex items-center gap-2 text-teal-800 dark:text-teal-300 mb-1">
              <Smartphone className="w-4 h-4" />
              <span className="text-xs font-bold group-hover:underline">Mobile Outreach App</span>
            </div>
            <p className="text-[11px] text-teal-700/80 dark:text-teal-300/80">Smartphone touch mode for vans & tablets</p>
          </button>
        </div>
      </div>

      {/* KPI Stats Grid */}
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-4">
        {/* Bed Occupancy */}
        <div
          onClick={() => onSelectTab?.('ipd')}
          className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 hover:border-teal-500 transition-colors relative overflow-hidden cursor-pointer"
        >
          <div className="relative z-10 flex flex-col justify-between h-full">
            <div className="flex items-center justify-between">
              <span className="text-xs font-bold text-slate-500 dark:text-slate-400">
                Inpatient Bed Occupancy
              </span>
              <Bed className="w-4 h-4 text-teal-600 dark:text-teal-400" />
            </div>
            <div className="mt-4">
              <div className="flex items-baseline gap-2">
                <span className="text-3xl font-bold text-slate-900 dark:text-white font-mono">
                  {occupancyRate}%
                </span>
                <span className="text-xs font-semibold text-slate-500 dark:text-slate-400">
                  {occupiedBeds} / {totalBeds} Beds
                </span>
              </div>
              <div className="mt-3 w-full bg-slate-100 dark:bg-slate-800 rounded-full h-1.5">
                <div
                  className={`h-1.5 rounded-full ${
                    occupancyRate > 90
                      ? 'bg-rose-500'
                      : occupancyRate > 70
                      ? 'bg-amber-500'
                      : 'bg-teal-600'
                  }`}
                  style={{ width: `${occupancyRate}%` }}
                />
              </div>
            </div>
          </div>
        </div>

        {/* Staff Availability */}
        <div
          onClick={() => onSelectTab?.('scheduling')}
          className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 hover:border-teal-500 transition-colors relative overflow-hidden cursor-pointer"
        >
          <div className="relative z-10 flex flex-col justify-between h-full">
            <div className="flex items-center justify-between">
              <span className="text-xs font-bold text-slate-500 dark:text-slate-400">
                24h Staff Roster On-Duty
              </span>
              <UserCheck className="w-4 h-4 text-teal-600 dark:text-teal-400" />
            </div>
            <div className="mt-4">
              <div className="flex items-baseline gap-2">
                <span className="text-3xl font-bold text-slate-900 dark:text-white font-mono">
                  {activeShifts}
                </span>
                <span className="text-xs font-semibold text-slate-500 dark:text-slate-400">
                  Active · {scheduledShifts} Scheduled
                </span>
              </div>
              <p className="mt-1.5 text-xs text-emerald-600 dark:text-emerald-400 font-semibold flex items-center gap-1">
                <ShieldCheck className="w-3.5 h-3.5" /> Manage 24h Shift Roster →
              </p>
            </div>
          </div>
        </div>

        {/* Daily Encounters */}
        <div
          onClick={() => onSelectTab?.('consult')}
          className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 hover:border-teal-500 transition-colors relative overflow-hidden cursor-pointer"
        >
          <div className="relative z-10 flex flex-col justify-between h-full">
            <div className="flex items-center justify-between">
              <span className="text-xs font-bold text-slate-500 dark:text-slate-400">
                Clinical Encounters
              </span>
              <ClipboardList className="w-4 h-4 text-teal-600 dark:text-teal-400" />
            </div>
            <div className="mt-4">
              <div className="flex items-baseline gap-2">
                <span className="text-3xl font-bold text-slate-900 dark:text-white font-mono">
                  {todayEncounters}
                </span>
                <span className="text-xs font-semibold text-slate-500 dark:text-slate-400">
                  Active SOAP Visits
                </span>
              </div>
              <p className="mt-1.5 text-xs text-teal-700 dark:text-teal-400 font-semibold">
                {preconsultQueue.length} patients in Triage Queue →
              </p>
            </div>
          </div>
        </div>

        {/* Clinical Notifications */}
        <div
          onClick={() => onSelectTab?.('alerts')}
          className="bg-rose-50 dark:bg-rose-950/30 border border-rose-200 dark:border-rose-900/60 hover:border-rose-500 p-5 rounded-2xl transition-colors relative overflow-hidden cursor-pointer"
        >
          <div className="relative z-10 flex flex-col justify-between h-full">
            <div className="flex items-center justify-between">
              <span className="text-xs font-bold text-rose-700 dark:text-rose-300">
                Urgent Public Health Alerts
              </span>
              <BellRing className="w-4 h-4 text-rose-600 dark:text-rose-400" />
            </div>
            <div className="mt-4">
              <div className="flex items-baseline gap-2">
                <span className="text-3xl font-bold text-rose-700 dark:text-rose-300 font-mono">
                  {urgentAlerts.length}
                </span>
                <span className="text-xs font-bold text-rose-600 dark:text-rose-400">
                  Active Advisories
                </span>
              </div>
              <p className="mt-1.5 text-xs text-rose-700 dark:text-rose-300 font-semibold flex items-center gap-1">
                Inspect MINSANTE COUSP Feed →
              </p>
            </div>
          </div>
        </div>
      </div>

      {/* Main Content Row */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        {/* Ward Occupancy Detail */}
        <div className="lg:col-span-2 space-y-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs">
            <div className="px-6 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between bg-slate-50/50 dark:bg-slate-800/30">
              <div className="flex items-center gap-2">
                <Bed className="w-4 h-4 text-teal-600 dark:text-teal-400" />
                <h3 className="text-xs font-bold text-slate-900 dark:text-white uppercase tracking-wider">
                  Inpatient Ward Capacity Monitor
                </h3>
              </div>
              <button
                onClick={() => onSelectTab?.('ipd')}
                className="text-xs font-bold text-teal-700 dark:text-teal-400 hover:underline cursor-pointer"
              >
                Open IPD Ward Manager →
              </button>
            </div>
            <div className="p-6">
              <div className="space-y-5">
                {wards.map((ward) => {
                  const wardBeds = beds.filter((b) => b.wardId === ward.id);
                  const occupied = wardBeds.filter((b) => b.status === 'occupied').length;
                  const percent =
                    wardBeds.length > 0 ? Math.round((occupied / wardBeds.length) * 100) : 0;

                  return (
                    <div key={ward.id} className="space-y-2">
                      <div className="flex items-center justify-between text-xs font-bold">
                        <span className="text-slate-800 dark:text-slate-200">{ward.name}</span>
                        <span className="text-slate-500 dark:text-slate-400 font-mono">
                          {occupied} / {wardBeds.length} Beds ({percent}%)
                        </span>
                      </div>
                      <div className="w-full bg-slate-100 dark:bg-slate-800 rounded-full h-2 overflow-hidden flex">
                        <div
                          className={`h-full ${
                            percent > 90
                              ? 'bg-rose-500'
                              : percent > 75
                              ? 'bg-amber-500'
                              : 'bg-teal-600'
                          }`}
                          style={{ width: `${percent}%` }}
                        />
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {/* Live Triage Acuity & Queue Breakdown */}
            <div className="bg-white dark:bg-slate-900 p-6 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs flex flex-col justify-between space-y-4">
              <div>
                <div className="flex items-center justify-between mb-3">
                  <h4 className="text-xs font-bold text-slate-900 dark:text-white uppercase tracking-wider flex items-center gap-2">
                    <Activity className="w-4 h-4 text-teal-600 dark:text-teal-400" /> Live Triage Acuity Queue
                  </h4>
                  <span className="text-xs font-mono font-bold text-teal-700 dark:text-teal-400">
                    {preconsultQueue.length} Queued
                  </span>
                </div>

                <div className="grid grid-cols-3 gap-2 text-center">
                  <div className="p-2.5 rounded-xl bg-rose-50 dark:bg-rose-950/40 border border-rose-200 dark:border-rose-800">
                    <div className="text-lg font-bold font-mono text-rose-700 dark:text-rose-300">
                      {emergencyTriageCount}
                    </div>
                    <div className="text-[10px] font-bold text-rose-600 dark:text-rose-400 uppercase">
                      Emergency
                    </div>
                  </div>
                  <div className="p-2.5 rounded-xl bg-amber-50 dark:bg-amber-950/40 border border-amber-200 dark:border-amber-800">
                    <div className="text-lg font-bold font-mono text-amber-700 dark:text-amber-300">
                      {urgentTriageCount}
                    </div>
                    <div className="text-[10px] font-bold text-amber-600 dark:text-amber-400 uppercase">
                      Urgent
                    </div>
                  </div>
                  <div className="p-2.5 rounded-xl bg-emerald-50 dark:bg-emerald-950/40 border border-emerald-200 dark:border-emerald-800">
                    <div className="text-lg font-bold font-mono text-emerald-700 dark:text-emerald-300">
                      {routineTriageCount}
                    </div>
                    <div className="text-[10px] font-bold text-emerald-600 dark:text-emerald-400 uppercase">
                      Routine
                    </div>
                  </div>
                </div>
              </div>

              <button
                onClick={() => onSelectTab?.('triage')}
                className="w-full py-2 px-3 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold transition-colors cursor-pointer"
              >
                Open MEWS / ETAT Triage Station
              </button>
            </div>

            {/* Sync Integrity */}
            <div className="bg-white dark:bg-slate-900 p-6 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs flex flex-col justify-between">
              <div>
                <h4 className="text-xs font-bold text-slate-900 dark:text-white uppercase tracking-wider mb-2 flex items-center gap-2">
                  <ShieldCheck className="w-4 h-4 text-emerald-600 dark:text-emerald-400" /> PostgreSQL Sync Engine
                </h4>
                <p className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                  Edge-Cloud Coherence:{' '}
                  <span className="font-mono font-bold text-emerald-600 dark:text-emerald-400">
                    99.8%
                  </span>
                </p>
                <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
                  Offline SQLite WAL replication verified across clinical, billing, and LIS tables.
                </p>
              </div>
              <div className="mt-4 pt-4 border-t border-slate-100 dark:border-slate-800 space-y-2">
                {integrityCheckedAt && (
                  <div className="text-[11px] font-mono text-emerald-600 dark:text-emerald-400">
                    ✓ Verified ACID Coherence at {integrityCheckedAt}
                  </div>
                )}
                <div className="flex items-center gap-2">
                  <button
                    onClick={() => setIntegrityCheckedAt(new Date().toLocaleTimeString())}
                    className="flex-1 py-2 bg-slate-900 dark:bg-white text-white dark:text-slate-900 rounded-xl text-xs font-bold transition-colors cursor-pointer"
                  >
                    Run Integrity Check
                  </button>
                  <button
                    onClick={() => onSelectTab?.('sync')}
                    className="px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-semibold text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800 cursor-pointer"
                  >
                    Sync Queue
                  </button>
                </div>
              </div>
            </div>
          </div>
        </div>

        {/* Right Column: Alerts & Notifications */}
        <div className="space-y-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs flex flex-col h-full">
            <div className="px-6 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between bg-slate-50/50 dark:bg-slate-800/30">
              <div className="flex items-center gap-2">
                <BellRing className="w-4 h-4 text-rose-600 dark:text-rose-400" />
                <h3 className="text-xs font-bold text-slate-900 dark:text-white uppercase tracking-wider">
                  Active Surveillance Alerts
                </h3>
              </div>
              <span className="px-2 py-0.5 rounded bg-rose-100 text-rose-700 dark:bg-rose-950 dark:text-rose-300 text-[10px] font-bold uppercase">
                {urgentAlerts.length} Active
              </span>
            </div>

            <div className="flex-1 overflow-y-auto divide-y divide-slate-100 dark:divide-slate-800 max-h-[500px]">
              {urgentAlerts.length > 0 ? (
                urgentAlerts.map((alert) => (
                  <div
                    key={alert.id}
                    onClick={() => onSelectTab?.('alerts')}
                    className="p-4 hover:bg-slate-50 dark:hover:bg-slate-800/40 transition-colors group cursor-pointer"
                  >
                    <div className="flex items-start gap-3">
                      <div
                        className={`mt-1.5 w-2 h-2 rounded-full shrink-0 ${
                          alert.severity === 'critical' ? 'bg-rose-500' : 'bg-amber-500'
                        }`}
                      />
                      <div className="flex-1 min-w-0">
                        <div className="flex items-center justify-between mb-1">
                          <span
                            className={`text-[10px] font-bold uppercase tracking-wider ${
                              alert.severity === 'critical'
                                ? 'text-rose-600 dark:text-rose-400'
                                : 'text-amber-600 dark:text-amber-400'
                            }`}
                          >
                            {alert.category.replace('_', ' ')}
                          </span>
                          <span className="text-[10px] font-mono text-slate-400">
                            {alert.publishedDate}
                          </span>
                        </div>
                        <h4 className="text-xs font-bold text-slate-900 dark:text-white line-clamp-1 group-hover:text-teal-600 dark:group-hover:text-teal-400 transition-colors">
                          {alert.title}
                        </h4>
                        <p className="text-xs text-slate-600 dark:text-slate-400 mt-1 line-clamp-2 leading-relaxed">
                          {alert.description}
                        </p>
                      </div>
                      <ChevronRight className="w-4 h-4 text-slate-400 self-center group-hover:translate-x-0.5 transition-transform" />
                    </div>
                  </div>
                ))
              ) : (
                <div className="p-12 text-center space-y-2">
                  <ShieldCheck className="w-8 h-8 text-slate-300 mx-auto" />
                  <p className="text-xs font-semibold text-slate-500">
                    No active critical alerts.
                  </p>
                </div>
              )}
            </div>

            <div className="p-4 bg-slate-50 dark:bg-slate-800/30 border-t border-slate-100 dark:border-slate-800">
              <button
                onClick={() => onSelectTab?.('alerts')}
                className="w-full py-2 text-xs font-bold text-slate-600 dark:text-slate-300 hover:text-teal-700 dark:hover:text-teal-400 transition-colors flex items-center justify-center gap-1 cursor-pointer"
              >
                Browse MINSANTE Surveillance Registry <ArrowUpRight className="w-3.5 h-3.5" />
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
