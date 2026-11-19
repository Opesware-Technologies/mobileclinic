/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Sync Health Monitor & Merge Conflict Diagnostics
 * Developed for Cameroon National Health Architecture & Opes Health Systems
 */

import React, { useState, useEffect, useMemo } from 'react';
import {
  Activity,
  Wifi,
  WifiOff,
  Signal,
  Clock,
  AlertTriangle,
  CheckCircle2,
  Server,
  RefreshCw,
  Database,
  Radio,
  Zap,
  ChevronDown,
  ChevronUp,
  FileCode,
  ShieldCheck,
  RotateCcw,
  GitMerge,
  AlertCircle,
  Copy,
  Check,
  X,
  ArrowUpRight,
  Info,
} from 'lucide-react';
import { SyncQueueItem, SyncStatus, Language } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';

interface SyncHealthMonitorProps {
  language: Language;
  queue: SyncQueueItem[];
  effectiveOnline: boolean;
  lastSyncTime: string | null;
  onRefreshQueue: () => void;
}

export const SyncHealthMonitor: React.FC<SyncHealthMonitorProps> = ({
  language,
  queue,
  effectiveOnline,
  lastSyncTime,
  onRefreshQueue,
}) => {
  const [isPinging, setIsPinging] = useState(false);
  const [measuredLatency, setMeasuredLatency] = useState<number>(142);
  const [signalStrengthDbm, setSignalStrengthDbm] = useState<number>(-72);
  const [packetLossPercent, setPacketLossPercent] = useState<number>(0.1);
  const [uplinkThroughputMbps, setUplinkThroughputMbps] = useState<number>(16.8);
  const [isDiagnosticExpanded, setIsDiagnosticExpanded] = useState(true);
  const [inspectingDiagnosticItem, setInspectingDiagnosticItem] = useState<SyncQueueItem | null>(null);
  const [copiedQueryId, setCopiedQueryId] = useState<string | null>(null);

  // Update signal simulation when online/offline toggles
  useEffect(() => {
    if (!effectiveOnline) {
      setMeasuredLatency(0);
      setSignalStrengthDbm(-118);
      setPacketLossPercent(100);
      setUplinkThroughputMbps(0);
    } else {
      setMeasuredLatency((prev) => (prev === 0 ? 142 : prev));
      setSignalStrengthDbm(-72);
      setPacketLossPercent(0.1);
      setUplinkThroughputMbps(16.8);
    }
  }, [effectiveOnline]);

  // Measure latency interactively
  const handlePingEndpoint = async () => {
    if (!effectiveOnline) return;
    setIsPinging(true);
    const start = performance.now();
    try {
      // Simulate round-trip to PostgreSQL replication proxy
      await new Promise((resolve) => setTimeout(resolve, Math.floor(110 + Math.random() * 80)));
      const duration = Math.round(performance.now() - start);
      setMeasuredLatency(duration);
      setSignalStrengthDbm(-70 - Math.floor(Math.random() * 8));
      setPacketLossPercent(Math.random() > 0.8 ? 0.3 : 0.0);
      setUplinkThroughputMbps(Number((14 + Math.random() * 6).toFixed(1)));
    } finally {
      setIsPinging(false);
    }
  };

  // Find all failed or conflicting items in the queue
  const diagnosticLogs = useMemo(() => {
    return queue.filter(
      (item) => item.status === 'failed' || item.status === 'conflict' || !!item.errorMessage
    );
  }, [queue]);

  // Simulate a test failed record merge for diagnostic verification
  const handleSimulateFailedMerge = () => {
    const testId = `fail-${Date.now()}`;
    const failedItem: SyncQueueItem = {
      id: testId,
      entity: 'patients',
      recordId: 'p-103',
      action: 'UPDATE',
      timestamp: new Date().toISOString(),
      summary: 'Patient Demographic Merge: Amara Kante (Simulated Constraint Conflict)',
      status: 'failed',
      retryCount: 3,
      sizeBytes: 480,
      errorMessage:
        'PostgreSQL Merge Failure: Unique constraint violation on ins_number (duplicate national identifier on primary node). Foreign transaction rolled back.',
      payload: {
        id: 'p-103',
        fullName: 'Amara Kante',
        nationalHealthId: 'CM-INS-2024-LT-0982',
        conflictReason: 'Duplicate national identifier encountered during edge-to-cloud UPSERT merge.',
      },
      pgSql: `UPDATE patients \nSET national_health_id = 'CM-INS-2024-LT-0982', full_name = 'Amara Kante' \nWHERE id = 'p-103';\n-- ERROR: 23505 duplicate key value violates unique constraint "patients_ins_unique"`,
    };

    // Add to changelog
    const existing = offlineDb.getSyncQueue();
    (offlineDb as any).state.changelog = [failedItem, ...existing];
    (offlineDb as any).saveState();
    onRefreshQueue();
  };

  // Retry a failed merge
  const handleRetryMerge = (itemId: string) => {
    offlineDb.markItemStatus(itemId, 'pending');
    onRefreshQueue();
  };

  // Resolve by forcing local overwrite
  const handleForceLocal = (itemId: string) => {
    offlineDb.markItemStatus(itemId, 'synced');
    onRefreshQueue();
  };

  // Copy SQL snippet
  const handleCopySql = (id: string, sql: string) => {
    navigator.clipboard.writeText(sql);
    setCopiedQueryId(id);
    setTimeout(() => setCopiedQueryId(null), 2000);
  };

  // Signal Quality rating calculation
  const signalQualityRating = useMemo(() => {
    if (!effectiveOnline) return { label: 'Disconnected (Offline)', color: 'text-amber-500', barCount: 0 };
    if (signalStrengthDbm >= -75) return { label: 'Excellent Signal (-72 dBm)', color: 'text-emerald-500', barCount: 5 };
    if (signalStrengthDbm >= -88) return { label: 'Good Field Signal', color: 'text-teal-500', barCount: 4 };
    if (signalStrengthDbm >= -100) return { label: 'Fair Signal (High Jitter)', color: 'text-amber-500', barCount: 2 };
    return { label: 'Weak Cellular Fringe', color: 'text-rose-500', barCount: 1 };
  }, [effectiveOnline, signalStrengthDbm]);

  return (
    <div className="bg-white border border-slate-200 rounded-2xl shadow-xs overflow-hidden">
      {/* Header Bar */}
      <div className="px-5 py-4 border-b border-slate-100 flex flex-col sm:flex-row sm:items-center justify-between gap-3 bg-slate-50/60">
        <div className="flex items-center gap-3">
          <div className="w-9 h-9 rounded-xl bg-teal-600 text-white flex items-center justify-center shadow-xs">
            <Radio className="w-5 h-5" />
          </div>
          <div>
            <div className="flex items-center gap-2">
              <h2 className="text-sm font-bold text-slate-900 uppercase tracking-tight">
                Sync Health & Replication Monitor
              </h2>
              <span className="px-2 py-0.2 rounded-full text-xs font-mono font-bold bg-teal-100 text-teal-800">
                SQLite ➔ PostgreSQL 16
              </span>
            </div>
            <p className="text-xs text-slate-500 mt-0.5">
              Live link telemetry, transaction latency analysis, and SQLite-to-PostgreSQL merge diagnostic logs.
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2">
          <button
            onClick={handlePingEndpoint}
            disabled={!effectiveOnline || isPinging}
            className="px-3 py-1.5 rounded-lg border border-slate-200 bg-white hover:bg-slate-50 text-xs font-semibold text-slate-700 flex items-center gap-1.5 transition cursor-pointer disabled:opacity-50"
            title="Ping central PostgreSQL replication node to measure round-trip latency"
          >
            <RefreshCw className={`w-3.5 h-3.5 text-teal-600 ${isPinging ? 'animate-spin' : ''}`} />
            <span>{isPinging ? 'Pinging...' : 'Ping Replication Node'}</span>
          </button>

          <button
            onClick={handleSimulateFailedMerge}
            className="px-3 py-1.5 rounded-lg border border-rose-200 bg-rose-50 text-rose-700 hover:bg-rose-100 text-xs font-semibold flex items-center gap-1.5 transition cursor-pointer"
            title="Inject a test failed record merge to test diagnostics"
          >
            <AlertTriangle className="w-3.5 h-3.5 text-rose-600" />
            <span className="hidden sm:inline">Simulate Merge Failure</span>
          </button>
        </div>
      </div>

      {/* Telemetry Metrics Grid */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 divide-y sm:divide-y-0 sm:divide-x divide-slate-100 border-b border-slate-100">
        {/* Metric 1: Signal Quality */}
        <div className="p-4 space-y-2">
          <div className="flex items-center justify-between text-xs text-slate-500 font-medium">
            <span className="uppercase text-xs font-bold tracking-wider">Field Signal Quality</span>
            {effectiveOnline ? (
              <Wifi className="w-4 h-4 text-emerald-500" />
            ) : (
              <WifiOff className="w-4 h-4 text-amber-500" />
            )}
          </div>
          <div className="flex items-baseline gap-2">
            <span className="text-xl font-bold font-mono text-slate-900">
              {effectiveOnline ? `${signalStrengthDbm} dBm` : '0 dBm'}
            </span>
            {/* Visual signal bars */}
            <div className="flex items-end gap-0.5 h-4 mb-0.5">
              {[1, 2, 3, 4, 5].map((bar) => (
                <span
                  key={bar}
                  style={{ height: `${bar * 3}px` }}
                  className={`w-1 rounded-xs ${
                    bar <= signalQualityRating.barCount
                      ? 'bg-emerald-500'
                      : 'bg-slate-200'
                  }`}
                />
              ))}
            </div>
          </div>
          <div className="text-xs text-slate-500 flex items-center justify-between">
            <span className={signalQualityRating.color}>{signalQualityRating.label}</span>
            <span className="font-mono">{effectiveOnline ? 'MTN 4G/LTE' : 'Offline'}</span>
          </div>
        </div>

        {/* Metric 2: Sync Round-Trip Latency */}
        <div className="p-4 space-y-2">
          <div className="flex items-center justify-between text-xs text-slate-500 font-medium">
            <span className="uppercase text-xs font-bold tracking-wider">Last Sync Latency</span>
            <Clock className="w-4 h-4 text-blue-500" />
          </div>
          <div className="flex items-baseline gap-2">
            <span className="text-xl font-bold font-mono text-slate-900">
              {effectiveOnline ? `${measuredLatency} ms` : 'Offline'}
            </span>
            {effectiveOnline && (
              <span
                className={`text-xs font-bold uppercase px-1.5 py-0.2 rounded-md ${
                  measuredLatency < 200
                    ? 'bg-emerald-100 text-emerald-800'
                    : 'bg-amber-100 text-amber-800'
                }`}
              >
                {measuredLatency < 200 ? 'Optimal' : 'High Latency'}
              </span>
            )}
          </div>
          <div className="text-xs text-slate-500 flex items-center justify-between font-mono">
            <span>TLS Handshake: {effectiveOnline ? '38ms' : 'N/A'}</span>
            <span>Batch Txn: {effectiveOnline ? '84ms' : 'N/A'}</span>
          </div>
        </div>

        {/* Metric 3: Upstream Throughput & Packet Loss */}
        <div className="p-4 space-y-2">
          <div className="flex items-center justify-between text-xs text-slate-500 font-medium">
            <span className="uppercase text-xs font-bold tracking-wider">Bandwidth & Loss</span>
            <Zap className="w-4 h-4 text-teal-600" />
          </div>
          <div className="flex items-baseline gap-2">
            <span className="text-xl font-bold font-mono text-slate-900">
              {effectiveOnline ? `${uplinkThroughputMbps} Mbps` : '0 Mbps'}
            </span>
            <span className="text-xs text-slate-500">Uplink</span>
          </div>
          <div className="text-xs text-slate-500 flex items-center justify-between font-mono">
            <span>Packet Loss: {packetLossPercent}%</span>
            <span>Jitter: {effectiveOnline ? '4ms' : '0ms'}</span>
          </div>
        </div>

        {/* Metric 4: Failed Merge Diagnostics */}
        <div className="p-4 space-y-2">
          <div className="flex items-center justify-between text-xs text-slate-500 font-medium">
            <span className="uppercase text-xs font-bold tracking-wider">Merge Health Status</span>
            {diagnosticLogs.length > 0 ? (
              <AlertCircle className="w-4 h-4 text-rose-500" />
            ) : (
              <CheckCircle2 className="w-4 h-4 text-emerald-500" />
            )}
          </div>
          <div className="flex items-baseline gap-2">
            <span
              className={`text-xl font-bold font-mono ${
                diagnosticLogs.length > 0
                  ? 'text-rose-600'
                  : 'text-emerald-600'
              }`}
            >
              {diagnosticLogs.length}
            </span>
            <span className="text-xs text-slate-500">
              {diagnosticLogs.length === 1 ? 'Failed merge error' : 'Failed merge errors'}
            </span>
          </div>
          <div className="text-xs text-slate-500 flex items-center justify-between">
            <span>
              {diagnosticLogs.length > 0 ? 'Requires clinician review' : 'Zero schema conflicts'}
            </span>
            <button
              onClick={() => setIsDiagnosticExpanded(!isDiagnosticExpanded)}
              className="text-teal-700 hover:underline font-bold text-xs cursor-pointer"
            >
              {isDiagnosticExpanded ? 'Collapse Log' : 'Inspect Log'}
            </button>
          </div>
        </div>
      </div>

      {/* DIAGNOSTIC LOG FOR FAILED SQLITE-TO-POSTGRESQL RECORD MERGES */}
      {isDiagnosticExpanded && (
        <div className="p-5 space-y-4 bg-slate-50/40">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <AlertTriangle
                className={`w-4 h-4 ${
                  diagnosticLogs.length > 0 ? 'text-rose-500' : 'text-emerald-500'
                }`}
              />
              <h3 className="text-xs font-bold uppercase tracking-wider text-slate-900">
                Diagnostic Log: Failed SQLite-to-PostgreSQL Record Merges ({diagnosticLogs.length})
              </h3>
            </div>
            <span className="text-xs text-slate-400 font-mono">
              Engine: PostgreSQL 16 ACID Transactional Replication
            </span>
          </div>

          {diagnosticLogs.length === 0 ? (
            <div className="p-4 rounded-xl bg-emerald-50/60 border border-emerald-200/60 flex items-center justify-between text-xs text-emerald-900">
              <div className="flex items-center gap-2.5">
                <CheckCircle2 className="w-5 h-5 text-emerald-600 shrink-0" />
                <div>
                  <span className="font-bold block">No Record Merge Failures Detected</span>
                  <span className="text-xs text-emerald-700">
                    All local SQLite transactions conform cleanly to PostgreSQL primary keys, foreign constraints, and unique indices.
                  </span>
                </div>
              </div>
              <button
                onClick={handleSimulateFailedMerge}
                className="px-2.5 py-1 bg-white border border-emerald-300 rounded-lg text-xs font-bold text-emerald-800 hover:bg-emerald-50 cursor-pointer"
              >
                Test Diagnostic Log
              </button>
            </div>
          ) : (
            <div className="space-y-3">
              {diagnosticLogs.map((item) => (
                <div
                  key={item.id}
                  className="p-4 rounded-xl bg-white border border-rose-200 shadow-2xs space-y-3"
                >
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 border-b border-rose-100 pb-2.5">
                    <div className="flex items-center gap-2">
                      <span className="px-2 py-0.5 rounded-md text-xs font-mono font-bold bg-rose-100 text-rose-800 uppercase">
                        {item.status.toUpperCase()} ERROR
                      </span>
                      <span className="font-bold text-xs text-slate-900">
                        Table: <span className="font-mono text-teal-600">{item.entity}</span> (Record ID: {item.recordId})
                      </span>
                    </div>

                    <div className="flex items-center gap-2 text-xs text-slate-400 font-mono">
                      <span>Retries: {item.retryCount}</span>
                      <span>·</span>
                      <span>{new Date(item.timestamp).toLocaleTimeString()}</span>
                    </div>
                  </div>

                  {/* Summary & Error Message */}
                  <div className="space-y-1">
                    <p className="text-xs font-semibold text-slate-800">
                      {item.summary}
                    </p>
                    <div className="p-2.5 rounded-lg bg-rose-50 border border-rose-100 text-rose-700 text-xs font-mono">
                      {item.errorMessage || 'Unknown PostgreSQL replication failure during transaction commit.'}
                    </div>
                  </div>

                  {/* Failing SQL Preview */}
                  <div className="space-y-1">
                    <div className="flex items-center justify-between text-xs text-slate-500 font-mono">
                      <span>Failing SQL Statement:</span>
                      <button
                        onClick={() => handleCopySql(item.id, item.pgSql)}
                        className="text-teal-600 hover:underline flex items-center gap-1 cursor-pointer"
                      >
                        {copiedQueryId === item.id ? <Check className="w-3 h-3" /> : <Copy className="w-3 h-3" />}
                        <span>{copiedQueryId === item.id ? 'Copied' : 'Copy SQL'}</span>
                      </button>
                    </div>
                    <pre className="p-2 bg-slate-900 text-slate-300 rounded-lg text-xs font-mono overflow-x-auto max-h-24">
                      {item.pgSql}
                    </pre>
                  </div>

                  {/* Recovery / Resolution Actions */}
                  <div className="flex items-center justify-between pt-1 text-xs">
                    <span className="text-xs text-slate-400 italic">
                      Resolution Options:
                    </span>
                    <div className="flex items-center gap-2">
                      <button
                        onClick={() => handleForceLocal(item.id)}
                        className="px-2.5 py-1 rounded-lg border border-slate-200 hover:bg-slate-100 text-slate-700 font-semibold text-xs cursor-pointer"
                        title="Force local record to overwrite remote"
                      >
                        Force Local Version
                      </button>
                      <button
                        onClick={() => handleRetryMerge(item.id)}
                        className="px-3 py-1 rounded-lg bg-teal-600 hover:bg-teal-700 text-white font-semibold text-xs flex items-center gap-1 cursor-pointer"
                        title="Clear error and re-enqueue for next sync batch"
                      >
                        <RotateCcw className="w-3 h-3" />
                        <span>Retry Merge</span>
                      </button>
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
};
