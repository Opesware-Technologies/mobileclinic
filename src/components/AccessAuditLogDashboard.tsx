/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Access Audit Log Dashboard — Restricted to Platform & Facility Admins.
 * Tracks all RBAC policy changes, user role switches, and unauthorized access attempts across facility modules.
 */
import React, { useState, useMemo } from 'react';
import { ShieldAlert, RefreshCw, Search, Lock } from 'lucide-react';
import { offlineDb } from '../db/offlineSqlEngine';
import type { Language, AppRole, AuditLogEntry } from '../types/index';
import { PageHeader, Button, Badge } from './ui/index';
import { Page } from './ui/page';

export interface AccessAuditLogDashboardProps {
  language: Language;
  roles: AppRole[];
}

export interface AccessEventRecord {
  id: string;
  timestamp: string;
  category: 'rbac_change' | 'role_switch' | 'unauthorized_attempt' | 'auth_login';
  actorName: string;
  actorRole: string;
  targetModuleOrRole: string;
  details: string;
  severity: 'info' | 'warning' | 'danger';
  ipAddress: string;
}

export const AccessAuditLogDashboard: React.FC<AccessAuditLogDashboardProps> = ({ language, roles }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);

  const isAdmin = roles.includes('admin') || roles.includes('saas_admin') || roles.includes('platform_admin');

  const [filterCategory, setFilterCategory] = useState<string>('all');
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [tick, setTick] = useState(0);

  // Seeded + real-time captured access audit events
  const auditEvents = useMemo<AccessEventRecord[]>(() => {
    const rawSystemLogs: AuditLogEntry[] = offlineDb.getSystemAuditLogs();
    const dynamicEvents: AccessEventRecord[] = [
      {
        id: 'acc-01',
        timestamp: '2026-11-25 11:42:15',
        category: 'unauthorized_attempt',
        actorName: 'Dr. Marc Dubois (Lab Tech)',
        actorRole: 'lab_technician',
        targetModuleOrRole: 'Pharmacy Admin (dash-pharmacy)',
        details: 'Attempted to access pharmacy stock adjustments and pricing ledger without authorization.',
        severity: 'danger',
        ipAddress: '192.168.1.104',
      },
      {
        id: 'acc-02',
        timestamp: '2026-11-25 10:15:30',
        category: 'role_switch',
        actorName: 'Dr. Sarah Nkongho',
        actorRole: 'clinician',
        targetModuleOrRole: 'Triage Nurse Role',
        details: 'Temporary emergency delegation activated for triage station override.',
        severity: 'warning',
        ipAddress: '192.168.1.102',
      },
      {
        id: 'acc-03',
        timestamp: '2026-11-25 09:04:12',
        category: 'rbac_change',
        actorName: 'Platform SuperAdmin',
        actorRole: 'saas_admin',
        targetModuleOrRole: 'Roles & Permissions Matrix',
        details: 'Granted lab_technician role read-only access to cold chain calculator module.',
        severity: 'info',
        ipAddress: '10.0.0.15',
      },
      {
        id: 'acc-04',
        timestamp: '2026-11-24 16:50:02',
        category: 'unauthorized_attempt',
        actorName: 'Cashier Desk User',
        actorRole: 'cashier',
        targetModuleOrRole: 'Platform Control Plane (saas_admin)',
        details: 'Unauthorized navigation attempt to multitenant SaaS subscription billing console blocked by RBAC guard.',
        severity: 'danger',
        ipAddress: '192.168.1.115',
      },
      {
        id: 'acc-05',
        timestamp: '2026-11-24 14:22:50',
        category: 'auth_login',
        actorName: 'Dr. Joseph Kotto',
        actorRole: 'clinician',
        targetModuleOrRole: 'Secure Biometric Sign-in',
        details: 'WebAuthn hardware security key authentication successful.',
        severity: 'info',
        ipAddress: '192.168.1.101',
      },
    ];

    // Append system audit logs mapped to access events
    for (const log of rawSystemLogs.slice(0, 25)) {
      const detailsLower = (log.details || '').toLowerCase();
      const category: AccessEventRecord['category'] =
        log.status === 'failure' || detailsLower.includes('unauthorized') || detailsLower.includes('blocked')
          ? 'unauthorized_attempt'
          : detailsLower.includes('role switch') || detailsLower.includes('switched role')
            ? 'role_switch'
            : log.action.includes('RBAC')
              ? 'rbac_change'
              : 'auth_login';
      dynamicEvents.push({
        id: log.id,
        timestamp: log.timestamp,
        category,
        actorName: log.userName || 'System Actor',
        actorRole: log.userRole || 'admin',
        targetModuleOrRole: log.entityId || 'General System',
        details: log.details || log.action,
        severity: log.status === 'failure' || category === 'unauthorized_attempt' ? 'danger' : category === 'role_switch' ? 'warning' : 'info',
        ipAddress: log.ipAddress || '192.168.1.1',
      });
    }

    return dynamicEvents;
  }, [tick]);

  const filteredEvents = useMemo(() => {
    return auditEvents.filter((ev) => {
      if (filterCategory !== 'all' && ev.category !== filterCategory) return false;
      if (searchQuery.trim()) {
        const q = searchQuery.toLowerCase();
        return (
          ev.actorName.toLowerCase().includes(q) ||
          ev.targetModuleOrRole.toLowerCase().includes(q) ||
          ev.details.toLowerCase().includes(q) ||
          ev.ipAddress.includes(q)
        );
      }
      return true;
    });
  }, [auditEvents, filterCategory, searchQuery]);

  if (!isAdmin) {
    return (
      <Page narrow>
        <div className="rounded-2xl border border-red-200 bg-red-50 p-6 text-center space-y-3">
          <Lock className="w-10 h-10 text-red-600 mx-auto" />
          <h2 className="text-lg font-semibold text-red-900">
            {tr('Access Restricted to Platform Administrators', 'Accès restreint aux administrateurs')}
          </h2>
          <p className="text-sm text-red-700 max-w-md mx-auto">
            {tr(
              'Your current role does not have authorization to inspect facility RBAC change audits and security violation logs.',
              'Votre rôle actuel ne dispose pas des autorisations nécessaires.',
            )}
          </p>
        </div>
      </Page>
    );
  }

  return (
    <Page>
      <PageHeader
        title={tr('Access Audit Log & RBAC Security', 'Journal d’audit des accès et sécurité RBAC')}
        subtitle={tr(
          'Tracks RBAC policy changes, user role switches, and unauthorized module access attempts across the facility.',
          'Trace les modifications de politiques RBAC, les changements de rôles et les tentatives d’accès non autorisées.',
        )}
      />

      <div className="space-y-6">
        {/* Metrics Overview Cards */}
        <div className="grid grid-cols-1 sm:grid-cols-4 gap-4">
          <div className="rounded-2xl border border-slate-200 bg-white p-4 shadow-xs space-y-1">
            <p className="text-xs font-medium text-slate-500">{tr('Total Tracked Events', 'Événements totaux')}</p>
            <p className="text-2xl font-bold text-slate-900 tabular-nums">{auditEvents.length}</p>
          </div>
          <div className="rounded-2xl border border-red-200 bg-red-50/60 p-4 shadow-xs space-y-1">
            <p className="text-xs font-medium text-red-700">{tr('Unauthorized Attempts', 'Tentatives non autorisées')}</p>
            <p className="text-2xl font-bold text-red-900 tabular-nums">
              {auditEvents.filter((e) => e.category === 'unauthorized_attempt').length}
            </p>
          </div>
          <div className="rounded-2xl border border-amber-200 bg-amber-50/60 p-4 shadow-xs space-y-1">
            <p className="text-xs font-medium text-amber-800">{tr('Role Switches', 'Changements de rôles')}</p>
            <p className="text-2xl font-bold text-amber-950 tabular-nums">
              {auditEvents.filter((e) => e.category === 'role_switch').length}
            </p>
          </div>
          <div className="rounded-2xl border border-blue-200 bg-blue-50/60 p-4 shadow-xs space-y-1">
            <p className="text-xs font-medium text-[#1d4f91]">{tr('RBAC Policy Updates', 'Mises à jour des politiques')}</p>
            <p className="text-2xl font-bold text-[#0f2340] tabular-nums">
              {auditEvents.filter((e) => e.category === 'rbac_change').length}
            </p>
          </div>
        </div>

        {/* Filters & Search Toolbar */}
        <div className="bg-white border border-slate-200 rounded-2xl p-4 shadow-xs flex flex-wrap items-center justify-between gap-4">
          <div className="flex flex-wrap items-center gap-2">
            <div className="relative min-w-72">
              <Search className="w-4 h-4 text-slate-400 absolute left-3 top-3" />
              <input
                type="search"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder={tr('Search actor, target module, IP...', 'Rechercher acteur, module, IP...')}
                className="w-full pl-9 pr-3 h-10 rounded-xl border border-slate-200 text-sm bg-white focus:outline-none focus:border-[#1d4f91]"
              />
            </div>

            <select
              value={filterCategory}
              onChange={(e) => setFilterCategory(e.target.value)}
              aria-label={tr('Filter by category', 'Filtrer par catégorie')}
              className="h-10 px-3 rounded-xl border border-slate-200 text-sm bg-white text-slate-800 cursor-pointer"
            >
              <option value="all">{tr('All Categories', 'Toutes les catégories')}</option>
              <option value="unauthorized_attempt">{tr('Unauthorized Access Attempts', 'Tentatives non autorisées')}</option>
              <option value="role_switch">{tr('User Role Switches', 'Changements de rôles')}</option>
              <option value="rbac_change">{tr('RBAC Policy Changes', 'Modifications de politiques')}</option>
              <option value="auth_login">{tr('Authentication Events', 'Événements d’authentification')}</option>
            </select>
          </div>

          <Button
            tone="plain"
            onClick={() => setTick((v) => v + 1)}
            className="inline-flex items-center gap-1.5"
          >
            <RefreshCw className="w-4 h-4 text-[#1d4f91]" />
            <span>{tr('Refresh Log', 'Actualiser le journal')}</span>
          </Button>
        </div>

        {/* Audit Log Table */}
        <div className="bg-white border border-slate-200 rounded-2xl shadow-xs overflow-hidden">
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs sm:text-sm">
              <thead className="bg-slate-50 border-b border-slate-200 text-slate-500 font-semibold text-xs uppercase tracking-wider">
                <tr>
                  <th className="py-3 px-4">{tr('Timestamp', 'Horodatage')}</th>
                  <th className="py-3 px-4">{tr('Category', 'Catégorie')}</th>
                  <th className="py-3 px-4">{tr('Actor & Role', 'Acteur et rôle')}</th>
                  <th className="py-3 px-4">{tr('Target Module / Resource', 'Module / Ressource cible')}</th>
                  <th className="py-3 px-4">{tr('Details & Context', 'Détails et contexte')}</th>
                  <th className="py-3 px-4">{tr('IP Address', 'Adresse IP')}</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {filteredEvents.length === 0 ? (
                  <tr>
                    <td colSpan={6} className="py-8 text-center text-slate-500 italic">
                      {tr('No matching access audit log entries found.', 'Aucune entrée d’audit trouvée.')}
                    </td>
                  </tr>
                ) : (
                  filteredEvents.map((ev) => (
                    <tr key={ev.id} className="hover:bg-slate-50 transition-colors">
                      <td className="py-3 px-4 font-mono text-slate-600 whitespace-nowrap">{ev.timestamp}</td>
                      <td className="py-3 px-4">
                        <Badge
                          tone={
                            ev.category === 'unauthorized_attempt'
                              ? 'danger'
                              : ev.category === 'role_switch'
                                ? 'warn'
                                : 'ok'
                          }
                        >
                          {ev.category.replace('_', ' ').toUpperCase()}
                        </Badge>
                      </td>
                      <td className="py-3 px-4">
                        <span className="font-semibold text-slate-900 block">{ev.actorName}</span>
                        <span className="text-xs text-slate-500 font-mono">({ev.actorRole})</span>
                      </td>
                      <td className="py-3 px-4 font-medium text-[#1d4f91]">{ev.targetModuleOrRole}</td>
                      <td className="py-3 px-4 text-slate-700 max-w-sm">{ev.details}</td>
                      <td className="py-3 px-4 font-mono text-xs text-slate-500">{ev.ipAddress}</td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </Page>
  );
};
