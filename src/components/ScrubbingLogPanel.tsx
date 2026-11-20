/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Non-Sensitive Scrubbing Log & Export Transparency Audit Trail
 * Opes Health Systems
 */
import React, { useMemo, useState } from 'react';
import {
  FileText,
  Download,
  Search,
  ShieldCheck,
  ChevronDown,
  ChevronUp,
  RotateCcw,
} from 'lucide-react';
import { ScrubbingAuditLogEntry, ScrubbingLogCategory } from '../types/index.ts';
import { Table } from './ui';
import { Pagination, usePagination } from './ui/list';

interface ScrubbingLogPanelProps {
  logs: ScrubbingAuditLogEntry[];
  onDownloadLogCsv: () => void;
  onDownloadLogJson: () => void;
}

type CategoryFilterKey = 'all' | 'research' | 'ai' | 'drug' | 'other';

export const ScrubbingLogPanel: React.FC<ScrubbingLogPanelProps> = ({
  logs,
  onDownloadLogCsv,
  onDownloadLogJson,
}) => {
  const [categoryFilter, setCategoryFilter] = useState<CategoryFilterKey>('all');
  const [searchTerm, setSearchTerm] = useState<string>('');
  const [expandedLogIds, setExpandedLogIds] = useState<Record<string, boolean>>({});

  const toggleExpandRules = (logId: string) => {
    setExpandedLogIds((prev) => ({
      ...prev,
      [logId]: !prev[logId],
    }));
  };

  const matchesCategoryFilter = (cat: ScrubbingLogCategory, filter: CategoryFilterKey) => {
    if (filter === 'all') return true;
    if (filter === 'research') return cat === 'clinical_medicine_research';
    if (filter === 'ai') return cat === 'ai_machine_learning_training';
    if (filter === 'drug') return cat === 'drug_betterment_pharmacology';
    return (
      cat === 'epidemiological_surveillance' ||
      cat === 'health_economics_supply_chain' ||
      cat === 'pharmacy_safe_harbor' ||
      cat === 'pharmacy_authorized_identified' ||
      cat === 'batch_custom_pipeline'
    );
  };

  const filteredLogs = useMemo(() => {
    const q = searchTerm.trim().toLowerCase();
    return logs.filter((entry) => {
      if (!matchesCategoryFilter(entry.selectedCategory, categoryFilter)) return false;
      if (!q) return true;
      return (
        entry.logId.toLowerCase().includes(q) ||
        entry.categoryLabel.toLowerCase().includes(q) ||
        entry.outputFormat.toLowerCase().includes(q) ||
        entry.complianceStandard.toLowerCase().includes(q) ||
        entry.rulesApplied.some((r) => r.toLowerCase().includes(q))
      );
    });
  }, [logs, categoryFilter, searchTerm]);
  const logsPager = usePagination(filteredLogs, { pageSize: 20, resetKey: `${categoryFilter}|${searchTerm}` });

  const summaryStats = useMemo(() => {
    const totalOperations = logs.length;
    const totalRecordsExported = logs.reduce((sum, l) => sum + l.recordCount, 0);
    const totalPiiScrubbed = logs.reduce((sum, l) => sum + l.piiFieldsScrubbedCount, 0);
    const zeroPhiCount = logs.filter((l) => l.zeroPhiAttested).length;
    return {
      totalOperations,
      totalRecordsExported,
      totalPiiScrubbed,
      zeroPhiCount,
    };
  }, [logs]);

  const formatOperationLabel = (op: ScrubbingAuditLogEntry['operationType']) => {
    switch (op) {
      case 'RESEARCH_EXPORT_DOWNLOAD':
        return 'Validated Export Download';
      case 'RESEARCH_EXPORT_CLIPBOARD':
        return 'Research Clipboard Export';
      case 'BATCH_PIPELINE_DOWNLOAD':
        return 'Batch Pipeline Export';
      case 'PHARMACY_DATASET_DOWNLOAD':
        return 'Pharmacy Engine Export';
    }
  };

  const formatUtcTimestamp = (iso: string) => {
    return `${iso.replace('T', ' ').slice(0, 19)} UTC`;
  };

  return (
    <section
      id="scrubbing-log-section"
      data-testid="scrubbing-log-section"
      className="bg-white rounded-xl border border-slate-200 p-6 space-y-5"
    >
      {/* Header Row */}
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4 border-b border-slate-200 pb-4">
        <div className="space-y-1">
          <div className="flex items-center gap-2 text-xs text-slate-500">
            <ShieldCheck className="w-4 h-4 text-slate-500 shrink-0" />
            <span>Non-Sensitive Audit Trail</span>
            <span aria-hidden="true">&middot;</span>
            <span>Zero-PHI Operational Transparency Ledger</span>
          </div>
          <h3 className="text-base font-bold text-slate-900">
            Scrubbing log &amp; export rule history
          </h3>
          <p className="text-xs text-slate-600 max-w-3xl">
            Immutable operational record of all previous dataset exports—capturing UTC timestamps, selected export categories, output formats, and the exact scrubbing rules enforced without persisting any patient PII or clinical content.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2 shrink-0">
          <button
            type="button"
            data-testid="download-scrubbing-log-csv"
            onClick={onDownloadLogCsv}
            className="px-3.5 py-2 text-xs font-bold rounded-lg border border-slate-300 bg-white text-slate-800 hover:bg-slate-50 cursor-pointer flex items-center gap-1.5 whitespace-nowrap shrink-0"
          >
            <Download className="w-3.5 h-3.5 text-teal-700" />
            <span>Export Audit CSV</span>
          </button>
          <button
            type="button"
            data-testid="download-scrubbing-log-json"
            onClick={onDownloadLogJson}
            className="px-3.5 py-2 text-xs font-bold rounded-lg bg-slate-900 hover:bg-slate-800 text-white cursor-pointer flex items-center gap-1.5 whitespace-nowrap shrink-0"
          >
            <FileText className="w-3.5 h-3.5" />
            <span>Export Audit JSON</span>
          </button>
        </div>
      </div>

      {/* 4-Column Operational Summary Strip */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3 text-xs">
        <div className="p-3 rounded-lg bg-white/60 border border-slate-200">
          <div className="text-xs font-medium text-slate-500">
            Logged Export Operations
          </div>
          <div
            data-testid="scrubbing-log-total-count"
            className="text-lg font-bold tabular-nums text-slate-900 tabular-nums mt-0.5"
          >
            {summaryStats.totalOperations}
          </div>
          <div className="text-xs text-slate-500 mt-0.5">Non-sensitive audit entries</div>
        </div>

        <div className="p-3 rounded-lg bg-white/60 border border-slate-200">
          <div className="text-xs font-medium text-slate-500">
            Cumulative Records Exported
          </div>
          <div className="text-lg font-bold tabular-nums text-slate-900 tabular-nums mt-0.5">
            {summaryStats.totalRecordsExported.toLocaleString()}
          </div>
          <div className="text-xs text-slate-500 mt-0.5">Across all export formats</div>
        </div>

        <div className="p-3 rounded-lg bg-white/60 border border-slate-200">
          <div className="text-xs font-medium text-slate-500">
            Cumulative PII Transformations
          </div>
          <div className="text-lg font-bold tabular-nums text-emerald-700 tabular-nums mt-0.5">
            {summaryStats.totalPiiScrubbed.toLocaleString()}
          </div>
          <div className="text-xs text-slate-500 mt-0.5">Identifiers purged or hashed</div>
        </div>

        <div className="p-3 rounded-lg bg-white/60 border border-slate-200">
          <div className="text-xs font-medium text-slate-500">
            Zero-PHI Attestation Coverage
          </div>
          <div className="text-lg font-bold tabular-nums text-teal-700 tabular-nums mt-0.5">
            {summaryStats.zeroPhiCount} / {summaryStats.totalOperations}
          </div>
          <div className="text-xs text-slate-500 mt-0.5">No PII values stored in log</div>
        </div>
      </div>

      {/* Category Filter Bar + Search Input */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-3">
        <div role="tablist" aria-label="Log category" className="inline-flex flex-wrap max-w-full overflow-x-auto rounded-xl border border-slate-200/80 bg-white/60 p-1 gap-1">
          {(
            [
              { key: 'all', label: 'All Operations' },
              { key: 'research', label: 'Medical Research' },
              { key: 'ai', label: 'AI Training' },
              { key: 'drug', label: 'Drug Betterment' },
              { key: 'other', label: 'Batch & Surveillance' },
            ] as const
          ).map((item) => (
            <button
              key={item.key}
              type="button"
              data-testid={`scrubbing-log-filter-${item.key}`}
              onClick={() => setCategoryFilter(item.key)}
              className={`min-h-9 px-3 rounded-lg text-sm cursor-pointer whitespace-nowrap shrink-0 transition-colors ${
                categoryFilter === item.key
                  ? 'bg-teal-700 text-white font-semibold'
                  : 'text-slate-700 font-medium hover:bg-white'
              }`}
            >
              {item.label}
            </button>
          ))}
        </div>

        <div className="relative w-full md:w-72">
          <Search className="w-3.5 h-3.5 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
          <input
            type="text"
            data-testid="scrubbing-log-search"
            value={searchTerm}
            onChange={(e) => setSearchTerm(e.target.value)}
            placeholder="Filter by log ID, rule, format..."
            aria-label="Filter scrubbing log entries"
            className="w-full min-h-10 pl-8 pr-3 py-2 text-sm rounded-lg border border-slate-300 bg-white text-slate-900 placeholder:text-slate-400"
          />
        </div>
      </div>

      {/* Audit Ledger Table or Empty Filter State */}
      {filteredLogs.length === 0 ? (
        <div
          data-testid="scrubbing-log-empty"
          className="p-8 rounded-xl border border-slate-200 bg-slate-50/50 text-center space-y-3"
        >
          <div className="text-sm font-bold text-slate-900">
            No Matching Export Scrubbing Entries
          </div>
          <p className="text-xs text-slate-500 max-w-md mx-auto">
            No audit log records match the current category filter or rule query.
          </p>
          <button
            type="button"
            data-testid="scrubbing-log-reset-filters"
            onClick={() => {
              setCategoryFilter('all');
              setSearchTerm('');
            }}
            className="px-3.5 py-1.5 text-xs font-bold rounded-lg bg-slate-900 text-white hover:bg-slate-800 cursor-pointer inline-flex items-center gap-1.5 whitespace-nowrap"
          >
            <RotateCcw className="w-3.5 h-3.5" />
            <span>Reset Filters</span>
          </button>
        </div>
      ) : (
        <>
        <div className="overflow-x-auto">
          <Table
            data-testid="scrubbing-log-table"
            className=""
          >
            <thead>
              <tr className="border-b border-slate-200 bg-slate-50 text-slate-500 tabular-nums text-xs">
                <th className="py-2.5 px-3 font-semibold">Timestamp (UTC) &amp; Log ID</th>
                <th className="py-2.5 px-3 font-semibold">Selected Category &amp; Operation</th>
                <th className="py-2.5 px-3 font-semibold text-right">Format &amp; Volume</th>
                <th className="py-2.5 px-3 font-semibold">Specific Scrubbing Rules Applied</th>
                <th className="py-2.5 px-3 font-semibold">Schema &amp; Digest</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-200">
              {logsPager.pageItems.map((entry) => {
                const isExpanded = Boolean(expandedLogIds[entry.logId]);
                const visibleRules = isExpanded ? entry.rulesApplied : entry.rulesApplied.slice(0, 3);
                const hiddenCount = Math.max(0, entry.rulesApplied.length - 3);

                return (
                  <tr
                    key={entry.logId}
                    data-testid={`scrubbing-log-row-${entry.logId}`}
                    className="align-top hover:bg-slate-50/70 transition-colors"
                  >
                    <td className="py-3 px-3 tabular-nums whitespace-nowrap tabular-nums">
                      <div className="font-bold text-slate-900">
                        {formatUtcTimestamp(entry.timestamp)}
                      </div>
                      <div className="text-xs text-slate-500 mt-0.5">
                        {entry.logId}
                      </div>
                    </td>

                    <td className="py-3 px-3 min-w-[200px]">
                      <div className="font-semibold text-slate-900">
                        {entry.categoryLabel}
                      </div>
                      <div className="text-xs text-slate-500 mt-0.5">
                        {formatOperationLabel(entry.operationType)} &middot; {entry.complianceStandard}
                      </div>
                    </td>

                    <td className="py-3 px-3 tabular-nums text-right whitespace-nowrap tabular-nums">
                      <div className="font-bold text-slate-900">
                        {entry.outputFormat.toUpperCase()} &middot; {entry.recordCount} recs
                      </div>
                      <div className="text-xs text-emerald-700 mt-0.5">
                        {entry.piiFieldsScrubbedCount} PII fields scrubbed
                      </div>
                    </td>

                    <td className="py-3 px-3 min-w-[260px]">
                      <ul className="space-y-1 text-xs text-slate-700 tabular-nums">
                        {visibleRules.map((ruleText, idx) => (
                          <li key={`${entry.logId}-r-${idx}`} className="leading-snug">
                            &bull; {ruleText}
                          </li>
                        ))}
                      </ul>
                      {hiddenCount > 0 && (
                        <button
                          type="button"
                          data-testid={`toggle-rules-${entry.logId}`}
                          onClick={() => toggleExpandRules(entry.logId)}
                          className="mt-1.5 text-xs font-semibold text-teal-700 hover:underline cursor-pointer inline-flex items-center gap-1 whitespace-nowrap"
                        >
                          {isExpanded ? (
                            <>
                              <ChevronUp className="w-3 h-3" />
                              <span>Show fewer rules</span>
                            </>
                          ) : (
                            <>
                              <ChevronDown className="w-3 h-3" />
                              <span>Show {hiddenCount} more rules ({entry.rulesApplied.length} total)</span>
                            </>
                          )}
                        </button>
                      )}
                    </td>

                    <td className="py-3 px-3 tabular-nums whitespace-nowrap tabular-nums">
                      <div
                        className={`text-xs font-bold ${
                          entry.zeroPhiAttested
                            ? 'text-emerald-700'
                            : 'text-amber-700'
                        }`}
                      >
                        {entry.zeroPhiAttested ? 'Zero-PHI Attested' : 'Authorized PHI'} &middot;{' '}
                        {entry.schemaValidationStatus === 'VERIFIED' ? 'Schema Verified' : 'Direct'}
                      </div>
                      <div className="text-xs text-slate-500 mt-0.5">
                        {entry.certificateDigestShort}
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </Table>
        </div>
        <Pagination {...logsPager.bar} />
        </>
      )}
    </section>
  );
};
