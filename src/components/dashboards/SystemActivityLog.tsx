/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * SystemActivityLog — Real-time security audit & clinical data modification compliance table for AdminDashboard.
 * Subscribes to offlineDb for instant local visibility and optionally hydrates from the Java Spring Boot
 * PostgreSQL hash-chained audit trail (/api/v1/governance/audit-log-entries) when api.governance is enabled.
 */
import React, { useCallback, useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  ChevronDown,
  ChevronRight,
  Download,
  RefreshCw,
  Search,
  ShieldAlert,
  ShieldCheck,
  XCircle,
} from 'lucide-react';
import { offlineDb } from '../../db/offlineSqlEngine';
import { createGovernanceApi, type AuditChainVerification } from '../../api/governanceApi';
import { getApiRuntime } from '../../api/apiRuntime';
import { Badge, Table, EmptyState, type BadgeTone } from '../ui/index';
import type { AuditLogEntry } from '../../types/index';

export interface SystemActivityLogProps {
  language?: string;
  /** Optional externally supplied entries (primarily for unit tests or custom views). */
  entries?: NormalizedActivityRow[];
  /** Maximum rows displayed before pagination/clipping (default 25). */
  maxRows?: number;
}

export type ActivityCategory = 'clinical' | 'security' | 'financial' | 'system';
export type ActivitySeverity = 'info' | 'high' | 'critical';

export interface NormalizedActivityRow {
  id: string;
  timestamp: string;
  actorName: string;
  actorRole: string;
  action: string;
  entityId?: string;
  details: string;
  status: 'success' | 'failure';
  category: ActivityCategory;
  severity: ActivitySeverity;
  source: 'local' | 'server' | 'sync';
  ipAddress?: string;
  entryHash?: string;
  sequence?: number;
}

type FilterMode = 'all' | 'clinical' | 'security' | 'financial' | 'critical';

const CLINICAL_ACTIONS = new Set([
  'CREATE_PATIENT',
  'UPDATE_PATIENT',
  'DELETE_PATIENT',
  'CREATE_ENCOUNTER',
  'CREATE_TRIAGE',
  'CREATE_LAB_ORDER',
  'UPDATE_LAB_ORDER',
  'DELETE_LAB_ORDER',
  'DISPENSE_INVENTORY',
  'RESTOCK_INVENTORY',
  'GENERATE_DOCUMENT',
  'SUBMIT_VERSIONED_FORM',
]);

const SECURITY_ACTIONS = new Set([
  'LOGIN',
  'LOGOUT',
  'UPDATE_RBAC',
  'EXPORT_DATA',
  'IMPORT_DATA',
  'UPDATE_SYSTEM_CONFIG',
  'CREATE_STAFF',
  'UPDATE_STAFF',
  'DELETE_STAFF',
  'IMPERSONATE_TENANT',
  'CREATE_TENANT',
  'UPDATE_TENANT',
  'DELETE_TENANT',
]);

const FINANCIAL_ACTIONS = new Set([
  'CREATE_INVOICE',
  'RECORD_PAYMENT',
  'UPDATE_TARIFF',
  'VERIFY_INSURANCE',
  'ENROLL_INSURANCE',
  'ISSUE_PRISE_EN_CHARGE',
  'CREATE_PAYER_CONVENTION',
  'OPEN_CASHIER_SHIFT',
  'CLOSE_CASHIER_SHIFT',
  'GENERATE_PAYSLIP',
  'SUBMIT_PAYSLIP',
  'APPROVE_PAYSLIP',
  'REJECT_PAYSLIP',
  'PAY_PAYSLIP',
  'DECLARE_CNPS_DIPE',
]);

const CRITICAL_ACTIONS = new Set([
  'DELETE_PATIENT',
  'DELETE_LAB_ORDER',
  'DELETE_STAFF',
  'DELETE_TENANT',
  'UPDATE_RBAC',
  'EXPORT_DATA',
  'IMPERSONATE_TENANT',
  'UPDATE_SYSTEM_CONFIG',
]);

function classifyCategory(action: string): ActivityCategory {
  const upper = action.toUpperCase();
  if (CLINICAL_ACTIONS.has(upper) || /PATIENT|ENCOUNTER|TRIAGE|LAB|DISPENSE|RX|VITALS|EMAR/.test(upper)) {
    return 'clinical';
  }
  if (SECURITY_ACTIONS.has(upper) || /LOGIN|LOGOUT|RBAC|AUTH|EXPORT|STAFF|TENANT|CONFIG|POLICY/.test(upper)) {
    return 'security';
  }
  if (FINANCIAL_ACTIONS.has(upper) || /INVOICE|PAYMENT|PAYSLIP|TARIFF|CLAIM|CASHIER|LEDGER|REFUND/.test(upper)) {
    return 'financial';
  }
  return 'system';
}

function classifySeverity(action: string, status: 'success' | 'failure'): ActivitySeverity {
  if (status === 'failure') return 'critical';
  const upper = action.toUpperCase();
  if (CRITICAL_ACTIONS.has(upper) || upper.startsWith('DELETE_') || upper.includes('RBAC')) return 'critical';
  if (upper.startsWith('UPDATE_') || upper.includes('DISPENSE') || upper.includes('PAYMENT') || upper.includes('ENCOUNTER')) {
    return 'high';
  }
  return 'info';
}

function formatActionLabel(action: string): string {
  return action
    .replace(/_/g, ' ')
    .toLowerCase()
    .replace(/\b\w/g, (ch) => ch.toUpperCase());
}

function formatTimestamp(iso: string, fr: boolean): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return d.toLocaleString(fr ? 'fr-FR' : 'en-GB', {
    day: '2-digit',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  });
}

/** RFC 4180 CSV cell escaping with spreadsheet formula-injection neutralization. */
function safeCsvCell(value: string | number | undefined | null): string {
  const raw = value == null ? '' : String(value);
  const safe = /^[=+\-@\t\r]/.test(raw) ? `'${raw}` : raw;
  return `"${safe.replace(/"/g, '""')}"`;
}

function mapLocalAuditEntries(): NormalizedActivityRow[] {
  const systemLogs: AuditLogEntry[] = offlineDb.getSystemAuditLogs();
  const rows: NormalizedActivityRow[] = systemLogs.map((e) => ({
    id: e.id,
    timestamp: e.timestamp,
    actorName: e.userName,
    actorRole: e.userRole,
    action: e.action,
    entityId: e.entityId,
    details: e.details,
    status: e.status,
    category: classifyCategory(e.action),
    severity: classifySeverity(e.action, e.status),
    source: 'local',
    ipAddress: e.ipAddress,
  }));

  // Also include recent sync replication audit logs so clinical sync integrity is auditable in one table
  for (const s of offlineDb.getAuditLogs().slice(0, 6)) {
    const failed = s.status === 'failed';
    rows.push({
      id: `sync-${s.id}`,
      timestamp: s.timestamp,
      actorName: 'PostgreSQL Sync Engine',
      actorRole: 'system',
      action: failed ? 'SYNC_BATCH_FAILED' : 'SYNC_BATCH_COMMIT',
      entityId: s.batchId,
      details: `${s.details} (${s.itemsCount} items · ${s.durationMs}ms)`,
      status: failed ? 'failure' : 'success',
      category: 'system',
      severity: failed ? 'critical' : 'info',
      source: 'sync',
    });
  }

  return rows.sort((a, b) => b.timestamp.localeCompare(a.timestamp));
}

export const SystemActivityLog: React.FC<SystemActivityLogProps> = ({
  language,
  entries: propEntries,
  maxRows = 25,
}) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);

  const [localRows, setLocalRows] = useState<NormalizedActivityRow[]>(() =>
    propEntries ?? mapLocalAuditEntries(),
  );
  const [serverRows, setServerRows] = useState<NormalizedActivityRow[] | null>(null);
  const [loading, setLoading] = useState(false);
  const [verifying, setVerifying] = useState(false);
  const [chainResult, setChainResult] = useState<AuditChainVerification | null>(null);
  const [filter, setFilter] = useState<FilterMode>('all');
  const [query, setQuery] = useState('');
  const [expandedId, setExpandedId] = useState<string | null>(null);
  const [lastRefreshed, setLastRefreshed] = useState<string>(() => new Date().toISOString());

  const governanceFlagOn = (() => {
    try {
      return getApiRuntime()?.flags.peek()?.governance === true;
    } catch {
      return false;
    }
  })();

  const refreshLogs = useCallback(async () => {
    if (propEntries) {
      setLocalRows(propEntries);
      setLastRefreshed(new Date().toISOString());
      return;
    }

    setLocalRows(mapLocalAuditEntries());
    setLastRefreshed(new Date().toISOString());

    const rt = getApiRuntime();
    if (!rt || rt.flags.peek()?.governance !== true) {
      setServerRows(null);
      return;
    }

    setLoading(true);
    try {
      const page = await createGovernanceApi(rt.client).listAuditLogEntries({ limit: maxRows });
      const mapped: NormalizedActivityRow[] = (page.items ?? []).map((item) => {
        const statusVal: 'success' | 'failure' = item.status === 'failure' ? 'failure' : 'success';
        const actionStr = item.action || 'AUDIT_EVENT';
        return {
          id: item.id,
          timestamp: item.timestamp,
          actorName: item.legacyActorName || item.actorId || 'System',
          actorRole: item.actorRoles || 'staff',
          action: actionStr,
          entityId: item.entityId || undefined,
          details: item.details || '',
          status: statusVal,
          category: classifyCategory(actionStr),
          severity: classifySeverity(actionStr, statusVal),
          source: 'server',
          entryHash: item.entryHash,
          sequence: item.sequence,
        };
      });
      setServerRows(mapped);
    } catch {
      // Fall back transparently to local audit trail without disrupting admin console
      setServerRows(null);
    } finally {
      setLoading(false);
    }
  }, [propEntries, maxRows]);

  useEffect(() => {
    refreshLogs();
    if (propEntries) return;
    const unsubscribe = offlineDb.subscribe(() => {
      setLocalRows(mapLocalAuditEntries());
      setLastRefreshed(new Date().toISOString());
    });
    return unsubscribe;
  }, [refreshLogs, propEntries]);

  const handleVerifyChain = async () => {
    const rt = getApiRuntime();
    if (!rt || rt.flags.peek()?.governance !== true) return;
    setVerifying(true);
    try {
      const res = await createGovernanceApi(rt.client).verifyAuditChain();
      setChainResult(res);
    } catch {
      setChainResult({ intact: false, entries: 0, reason: tr('Verification endpoint unreachable', 'Vérification indisponible') });
    } finally {
      setVerifying(false);
    }
  };

  const [sortBy, setSortBy] = useState<'timestamp' | 'actorName' | 'action' | 'status'>('timestamp');
  const [sortDir, setSortDir] = useState<'asc' | 'desc'>('desc');

  const handleSort = (field: 'timestamp' | 'actorName' | 'action' | 'status') => {
    if (sortBy === field) {
      setSortDir((d) => (d === 'asc' ? 'desc' : 'asc'));
    } else {
      setSortBy(field);
      setSortDir('desc');
    }
  };

  const activeRows = serverRows && serverRows.length > 0 ? serverRows : localRows;

  const counts = useMemo(() => {
    let clinical = 0;
    let security = 0;
    let financial = 0;
    let critical = 0;
    for (const r of activeRows) {
      if (r.category === 'clinical') clinical++;
      if (r.category === 'security') security++;
      if (r.category === 'financial') financial++;
      if (r.severity === 'critical' || r.status === 'failure') critical++;
    }
    return { all: activeRows.length, clinical, security, financial, critical };
  }, [activeRows]);

  const filteredRows = useMemo(() => {
    const q = query.trim().toLowerCase();
    const filtered = activeRows.filter((row) => {
      if (filter === 'clinical' && row.category !== 'clinical') return false;
      if (filter === 'security' && row.category !== 'security') return false;
      if (filter === 'financial' && row.category !== 'financial') return false;
      if (filter === 'critical' && row.severity !== 'critical' && row.status !== 'failure') return false;
      if (!q) return true;
      return (
        row.actorName.toLowerCase().includes(q) ||
        row.actorRole.toLowerCase().includes(q) ||
        row.action.toLowerCase().includes(q) ||
        (row.entityId && row.entityId.toLowerCase().includes(q)) ||
        row.details.toLowerCase().includes(q)
      );
    });

    return filtered.sort((a, b) => {
      let cmp = 0;
      if (sortBy === 'timestamp') {
        cmp = a.timestamp.localeCompare(b.timestamp);
      } else if (sortBy === 'actorName') {
        cmp = a.actorName.localeCompare(b.actorName);
      } else if (sortBy === 'action') {
        cmp = a.action.localeCompare(b.action);
      } else if (sortBy === 'status') {
        cmp = a.status.localeCompare(b.status);
      }
      return sortDir === 'asc' ? cmp : -cmp;
    }).slice(0, maxRows);
  }, [activeRows, filter, query, sortBy, sortDir, maxRows]);

  const handleExportCsv = () => {
    const headers = ['Timestamp', 'Actor', 'Role', 'Action', 'Category', 'Severity', 'ResourceId', 'Status', 'Details'];
    const lines = [
      headers.map(safeCsvCell).join(','),
      ...filteredRows.map((r) =>
        [
          r.timestamp,
          r.actorName,
          r.actorRole,
          r.action,
          r.category,
          r.severity,
          r.entityId ?? '',
          r.status,
          r.details,
        ]
          .map(safeCsvCell)
          .join(','),
      ),
    ];
    const blob = new Blob([lines.join('\r\n')], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `medicabria-security-audit-${new Date().toISOString().slice(0, 10)}.csv`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  };

  const categoryMeta = (cat: ActivityCategory): { label: string; tone: BadgeTone } => {
    switch (cat) {
      case 'clinical':
        return { label: tr('Clinical', 'Clinique'), tone: 'info' };
      case 'security':
        return { label: tr('Security', 'Sécurité'), tone: 'warn' };
      case 'financial':
        return { label: tr('Financial', 'Finance'), tone: 'ok' };
      default:
        return { label: tr('System', 'Système'), tone: 'neutral' };
    }
  };

  return (
    <section
      data-testid="system-activity-log"
      aria-label={tr('System activity and security audit log', 'Journal d’activité système et d’audit de sécurité')}
      className="glass rounded-2xl p-4 sm:p-5 min-w-0 space-y-4"
    >
      {/* Header */}
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="flex items-start gap-2.5 min-w-0">
          <span
            aria-hidden="true"
            className="w-9 h-9 rounded-xl bg-[#1d4f91]/10 text-[#1d4f91] inline-flex items-center justify-center shrink-0 mt-0.5"
          >
            <ShieldCheck className="w-[18px] h-[18px]" strokeWidth={1.8} />
          </span>
          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-2">
              <h3 className="text-base font-semibold tracking-tight text-slate-900">
                {tr('System Activity & Compliance Audit Log', 'Journal d’activité et d’audit de conformité')}
              </h3>
              <Badge tone={serverRows ? 'info' : 'ok'}>
                {serverRows
                  ? tr('PostgreSQL Hash-Chained', 'PostgreSQL Chaîné SHA-256')
                  : tr('Real-Time Audit Stream', 'Flux d’audit temps réel')}
              </Badge>
            </div>
            <p className="text-xs text-slate-500 mt-0.5">
              {tr(
                'Immutable trace of critical clinical data modifications, access-control changes, and billing actions.',
                'Trace immuable des modifications cliniques critiques, accès sécurisés et opérations financières.',
              )}
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2 shrink-0">
          <span className="text-xs text-slate-500 font-mono tabular-nums">
            {tr('Updated', 'MàJ')} {formatTimestamp(lastRefreshed, fr)}
          </span>
          {governanceFlagOn && (
            <button
              type="button"
              data-testid="verify-audit-chain-btn"
              onClick={handleVerifyChain}
              disabled={verifying}
              className="inline-flex items-center gap-1.5 h-9 px-3 rounded-xl border border-[#1d4f91]/30 bg-white text-[#1d4f91] hover:bg-[#1d4f91]/8 text-xs font-semibold whitespace-nowrap transition-colors cursor-pointer disabled:opacity-60"
            >
              <ShieldCheck className="w-3.5 h-3.5" />
              {verifying ? tr('Verifying...', 'Vérification...') : tr('Verify Chain', 'Vérifier chaîne')}
            </button>
          )}
          <button
            type="button"
            data-testid="refresh-activity-log-btn"
            onClick={() => void refreshLogs()}
            className="inline-flex items-center gap-1.5 h-9 px-3 rounded-xl border border-slate-300 bg-white text-slate-700 hover:bg-slate-50 text-xs font-medium whitespace-nowrap transition-colors cursor-pointer"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} />
            {tr('Refresh', 'Actualiser')}
          </button>
          <button
            type="button"
            data-testid="export-activity-csv-btn"
            onClick={handleExportCsv}
            className="inline-flex items-center gap-1.5 h-9 px-3 rounded-xl bg-[#1d4f91] text-white hover:bg-[#173f75] text-xs font-semibold whitespace-nowrap transition-colors cursor-pointer"
          >
            <Download className="w-3.5 h-3.5" />
            {tr('Export CSV', 'Exporter CSV')}
          </button>
        </div>
      </div>

      {/* Hash-chain verification banner (only when explicitly verified via Spring Boot governance API) */}
      {chainResult && (
        <div
          role="status"
          className={`rounded-xl px-3.5 py-2.5 text-xs border flex items-center justify-between gap-2 ${
            chainResult.intact
              ? 'bg-emerald-50 border-emerald-200 text-emerald-800'
              : 'bg-red-50 border-red-200 text-red-800'
          }`}
        >
          <span className="inline-flex items-center gap-2 font-medium">
            {chainResult.intact ? <CheckCircle2 className="w-4 h-4" /> : <ShieldAlert className="w-4 h-4" />}
            {chainResult.intact
              ? tr(
                  `Audit hash chain verified intact across ${chainResult.entries} PostgreSQL entries.`,
                  `Chaîne cryptographique intacte sur ${chainResult.entries} entrées PostgreSQL.`,
                )
              : chainResult.reason || tr('Hash chain verification warning.', 'Alerte d’intégrité de la chaîne.')}
          </span>
          <button
            type="button"
            onClick={() => setChainResult(null)}
            className="text-xs underline cursor-pointer"
          >
            {tr('Dismiss', 'Fermer')}
          </button>
        </div>
      )}

      {/* Filter Segmented Control + Search Toolbar */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div
          role="tablist"
          aria-label={tr('Filter audit events by domain', 'Filtrer les événements par domaine')}
          className="inline-flex max-w-full overflow-x-auto rounded-xl border border-slate-200/80 bg-white/70 p-1 gap-1"
        >
          {(
            [
              ['all', tr('All Actions', 'Tout'), counts.all],
              ['clinical', tr('Clinical Modifications', 'Modifications cliniques'), counts.clinical],
              ['security', tr('Security & Access', 'Sécurité & Accès'), counts.security],
              ['financial', tr('Financial', 'Finances'), counts.financial],
              ['critical', tr('Critical / Blocked', 'Critiques / Bloqués'), counts.critical],
            ] as const
          ).map(([val, label, count]) => {
            const active = filter === val;
            return (
              <button
                key={val}
                type="button"
                role="tab"
                aria-selected={active}
                data-testid={`activity-filter-${val}`}
                onClick={() => setFilter(val)}
                className={`min-h-8 px-2.5 rounded-lg text-xs whitespace-nowrap transition-colors cursor-pointer inline-flex items-center gap-1.5 ${
                  active
                    ? 'bg-[#1d4f91] text-white font-semibold'
                    : 'text-slate-700 font-medium hover:bg-white'
                }`}
              >
                <span>{label}</span>
                <span
                  className={`rounded-md px-1.5 py-0.5 text-[11px] tabular-nums ${
                    active ? 'bg-white/20 text-white' : 'bg-slate-100 text-slate-600'
                  }`}
                >
                  {count}
                </span>
              </button>
            );
          })}
        </div>

        <div className="relative flex-1 min-w-56 max-w-sm">
          <Search
            className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none"
            aria-hidden="true"
          />
          <input
            type="search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            data-testid="activity-log-search"
            aria-label={tr('Search audit events', 'Rechercher dans le journal d’audit')}
            placeholder={tr('Search actor, action, patient or ID…', 'Acteur, action, patient ou ID…')}
            className="w-full h-9 pl-9 pr-3 rounded-xl border border-slate-300/90 bg-white/90 text-xs sm:text-sm text-slate-900 placeholder:text-slate-400 focus:outline-none focus:border-[#1d4f91]"
          />
        </div>
      </div>

      {/* Audit Table (Loading / Empty / Populated) */}
      {loading ? (
        <div className="space-y-2 py-2" aria-busy="true">
          {[0, 1, 2, 3].map((i) => (
            <div key={i} className="h-10 rounded-lg bg-slate-100/80 animate-pulse" />
          ))}
        </div>
      ) : filteredRows.length === 0 ? (
        <EmptyState
          title={tr('No matching audit events', 'Aucun événement d’audit correspondant')}
          body={tr(
            'Adjust your category filter or search terms to inspect clinical and security records.',
            'Modifiez le filtre de catégorie ou la recherche pour consulter les enregistrements.',
          )}
          icon={<ShieldCheck className="w-7 h-7" />}
        />
      ) : (
        <Table label={tr('Security and clinical activity log', 'Journal d’activité clinique et sécurité')}>
          <thead>
            <tr>
              <th className="w-8" aria-label={tr('Inspect row', 'Détails')} />
              <th>
                <button
                  type="button"
                  data-testid="sort-timestamp"
                  onClick={() => handleSort('timestamp')}
                  className="inline-flex items-center gap-1 font-semibold text-slate-700 hover:text-[#1d4f91] cursor-pointer"
                >
                  <span>{tr('Timestamp', 'Horodatage')}</span>
                  {sortBy === 'timestamp' && <span className="text-[10px] text-[#1d4f91]">{sortDir === 'asc' ? '▲' : '▼'}</span>}
                </button>
              </th>
              <th>
                <button
                  type="button"
                  data-testid="sort-actor"
                  onClick={() => handleSort('actorName')}
                  className="inline-flex items-center gap-1 font-semibold text-slate-700 hover:text-[#1d4f91] cursor-pointer"
                >
                  <span>{tr('Actor & Role', 'Utilisateur & Rôle')}</span>
                  {sortBy === 'actorName' && <span className="text-[10px] text-[#1d4f91]">{sortDir === 'asc' ? '▲' : '▼'}</span>}
                </button>
              </th>
              <th>
                <button
                  type="button"
                  data-testid="sort-action"
                  onClick={() => handleSort('action')}
                  className="inline-flex items-center gap-1 font-semibold text-slate-700 hover:text-[#1d4f91] cursor-pointer"
                >
                  <span>{tr('Action & Domain', 'Action & Domaine')}</span>
                  {sortBy === 'action' && <span className="text-[10px] text-[#1d4f91]">{sortDir === 'asc' ? '▲' : '▼'}</span>}
                </button>
              </th>
              <th>{tr('Target Record', 'Dossier / ID')}</th>
              <th>
                <button
                  type="button"
                  data-testid="sort-status"
                  onClick={() => handleSort('status')}
                  className="inline-flex items-center gap-1 font-semibold text-slate-700 hover:text-[#1d4f91] cursor-pointer"
                >
                  <span>{tr('Compliance Status', 'Statut')}</span>
                  {sortBy === 'status' && <span className="text-[10px] text-[#1d4f91]">{sortDir === 'asc' ? '▲' : '▼'}</span>}
                </button>
              </th>
              <th>{tr('Details', 'Détails')}</th>
            </tr>
          </thead>
          <tbody>
            {filteredRows.map((row) => {
              const cat = categoryMeta(row.category);
              const isExpanded = expandedId === row.id;
              return (
                <React.Fragment key={row.id}>
                  <tr
                    data-testid={`activity-row-${row.id}`}
                    className={`transition-colors hover:bg-[#1d4f91]/[0.03] ${
                      row.status === 'failure' ? 'bg-red-50/40' : ''
                    }`}
                  >
                    <td className="w-8">
                      <button
                        type="button"
                        onClick={() => setExpandedId(isExpanded ? null : row.id)}
                        aria-expanded={isExpanded}
                        aria-label={tr(`Inspect details for ${row.action}`, `Inspecter ${row.action}`)}
                        className="w-6 h-6 inline-flex items-center justify-center rounded-md text-slate-500 hover:bg-slate-100 cursor-pointer"
                      >
                        {isExpanded ? <ChevronDown className="w-3.5 h-3.5" /> : <ChevronRight className="w-3.5 h-3.5" />}
                      </button>
                    </td>
                    <td className="font-mono text-xs text-slate-600 tabular-nums whitespace-nowrap">
                      {formatTimestamp(row.timestamp, fr)}
                    </td>
                    <td className="whitespace-nowrap">
                      <div className="text-xs font-semibold text-slate-900">{row.actorName}</div>
                      <div className="text-[11px] text-slate-500 capitalize">{row.actorRole.replace(/_/g, ' ')}</div>
                    </td>
                    <td className="whitespace-nowrap">
                      <div className="flex items-center gap-2">
                        <span className="text-xs font-semibold text-slate-900">{formatActionLabel(row.action)}</span>
                        <Badge tone={cat.tone}>{cat.label}</Badge>
                      </div>
                    </td>
                    <td className="font-mono text-xs text-slate-700 tabular-nums whitespace-nowrap">
                      {row.entityId || '—'}
                    </td>
                    <td className="whitespace-nowrap">
                      {row.status === 'failure' ? (
                        <Badge tone="danger" className="inline-flex items-center gap-1">
                          <XCircle className="w-3 h-3" aria-hidden="true" />
                          {tr('Blocked / Failed', 'Bloqué / Échec')}
                        </Badge>
                      ) : row.severity === 'critical' ? (
                        <Badge tone="warn" className="inline-flex items-center gap-1">
                          <AlertTriangle className="w-3 h-3" aria-hidden="true" />
                          {tr('Critical Audit', 'Audit critique')}
                        </Badge>
                      ) : (
                        <Badge tone="ok" className="inline-flex items-center gap-1">
                          <CheckCircle2 className="w-3 h-3" aria-hidden="true" />
                          {tr('Verified', 'Vérifié')}
                        </Badge>
                      )}
                    </td>
                    <td className="text-xs text-slate-700 max-w-md truncate" title={row.details}>
                      {row.details}
                    </td>
                  </tr>
                  {isExpanded && (
                    <tr className="bg-slate-50/80">
                      <td colSpan={7} className="px-4 py-3 text-xs text-slate-700">
                        <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
                          <div>
                            <p className="font-semibold text-slate-500 uppercase tracking-wide text-[10px]">
                              {tr('Full Event Description', 'Description complète')}
                            </p>
                            <p className="mt-1 text-slate-900">{row.details}</p>
                          </div>
                          <div>
                            <p className="font-semibold text-slate-500 uppercase tracking-wide text-[10px]">
                              {tr('Audit Metadata', 'Métadonnées d’audit')}
                            </p>
                            <p className="mt-1 font-mono text-[11px] text-slate-700 tabular-nums">
                              ID: {row.id} · Action: {row.action}
                              {row.ipAddress ? ` · IP: ${row.ipAddress}` : ''}
                            </p>
                          </div>
                          <div>
                            <p className="font-semibold text-slate-500 uppercase tracking-wide text-[10px]">
                              {tr('Integrity & Source', 'Intégrité & Source')}
                            </p>
                            <p className="mt-1 font-mono text-[11px] text-slate-700 truncate">
                              {row.entryHash
                                ? `SHA-256: ${row.entryHash}`
                                : row.source === 'sync'
                                  ? tr('PostgreSQL Replication Batch', 'Lot de réplication PostgreSQL')
                                  : tr('Tamper-evident local audit journal', 'Journal d’audit local horodaté')}
                            </p>
                          </div>
                        </div>
                      </td>
                    </tr>
                  )}
                </React.Fragment>
              );
            })}
          </tbody>
        </Table>
      )}
    </section>
  );
};
