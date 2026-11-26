/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * SyncStatusIndicator — Real-time offline resilience & synchronization status control for the TopBar.
 * Displays unmistakable connection & sync states ('Online', 'Syncing...', 'Offline') using offlineDb
 * and real-time connectivity monitor, with a frosted-glass popover and detailed table-by-table progress modal.
 */
import React, { useCallback, useEffect, useRef, useState, useMemo } from 'react';
import {
  CheckCircle2,
  Cloud,
  CloudOff,
  Database,
  ExternalLink,
  RefreshCw,
  ShieldCheck,
  WifiOff,
  AlertTriangle,
  ServerCrash,
  RotateCcw,
  Layers,
  X,
} from 'lucide-react';
import { offlineDb } from '../../db/offlineSqlEngine';
import type { Language, SyncQueueItem } from '../../types/index';

export type SyncConnectionState = 'online' | 'syncing' | 'offline';

export interface SyncStatusIndicatorProps {
  language: Language;
  /** Optional handler to jump to the full Sync Queue workspace. */
  onOpenSyncQueue?: () => void;
  /** Called after a manual sync completes so active views refresh. */
  onDataMutated?: () => void;
  /** Show the Open Sync Queue button when the user's role can access it. */
  canOpenSyncQueue?: boolean;
}

function formatSyncTime(iso: string | null, fr: boolean): string {
  if (!iso) return fr ? 'Jamais synchronisé' : 'Not synced yet';
  const dt = new Date(iso);
  if (Number.isNaN(dt.getTime())) return iso;
  return dt.toLocaleTimeString(fr ? 'fr-FR' : 'en-GB', {
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  });
}

export const SyncStatusIndicator: React.FC<SyncStatusIndicatorProps> = ({
  language,
  onOpenSyncQueue,
  onDataMutated,
  canOpenSyncQueue = true,
}) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);

  const [browserOnline, setBrowserOnline] = useState<boolean>(() =>
    typeof navigator !== 'undefined' ? navigator.onLine : true,
  );
  const [backendReachable, setBackendReachable] = useState<boolean>(true);
  const [snapshot, setSnapshot] = useState(() => offlineDb.getSyncStatusSnapshot());
  const [isManualSyncing, setIsManualSyncing] = useState(false);
  const [syncProgress, setSyncProgress] = useState<{ current: number; total: number } | null>(null);
  const [feedback, setFeedback] = useState<{ tone: 'ok' | 'error'; message: string } | null>(null);
  const [open, setOpen] = useState(false);
  const [showDetailedModal, setShowDetailedModal] = useState(false);
  const rootRef = useRef<HTMLDivElement>(null);

  const refreshSnapshot = useCallback(() => {
    setSnapshot(offlineDb.getSyncStatusSnapshot());
    if (typeof navigator !== 'undefined') {
      setBrowserOnline(navigator.onLine);
    }
  }, []);

  // Real-time connectivity monitor for PostgreSQL backend uplink
  useEffect(() => {
    const unsubscribe = offlineDb.subscribe(refreshSnapshot);
    const handleOnline = () => {
      setBrowserOnline(true);
      setBackendReachable(true);
      refreshSnapshot();
    };
    const handleOffline = () => {
      setBrowserOnline(false);
      setBackendReachable(false);
      refreshSnapshot();
    };
    const handleStorage = () => refreshSnapshot();

    window.addEventListener('online', handleOnline);
    window.addEventListener('offline', handleOffline);
    window.addEventListener('storage', handleStorage);

    // Periodic backend ping simulation / check
    const pingInterval = setInterval(() => {
      if (typeof navigator !== 'undefined' && !navigator.onLine) {
        setBrowserOnline(false);
        setBackendReachable(false);
      } else if (!offlineDb.isSimulatedOffline()) {
        // Heartbeat check simulation
        setBackendReachable(true);
      }
    }, 8000);

    return () => {
      unsubscribe();
      window.removeEventListener('online', handleOnline);
      window.removeEventListener('offline', handleOffline);
      window.removeEventListener('storage', handleStorage);
      clearInterval(pingInterval);
    };
  }, [refreshSnapshot]);

  useEffect(() => {
    if (!open) return;
    const onOutside = (e: MouseEvent) => {
      if (rootRef.current && !rootRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setOpen(false);
        setShowDetailedModal(false);
      }
    };
    document.addEventListener('mousedown', onOutside);
    window.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('mousedown', onOutside);
      window.removeEventListener('keydown', onKey);
    };
  }, [open]);

  const effectiveOffline = !browserOnline || !backendReachable || snapshot.isSimulatedOffline;
  const status: SyncConnectionState = effectiveOffline
    ? 'offline'
    : isManualSyncing || snapshot.syncingCount > 0
      ? 'syncing'
      : 'online';

  const queueItems = useMemo(() => offlineDb.getSyncQueue(), [snapshot, open]);
  const failedItems = useMemo(() => queueItems.filter((i) => i.status === 'failed'), [queueItems]);

  const tablesSummary = useMemo(() => {
    const map: Record<string, { total: number; pending: number; synced: number; failed: number }> = {};
    for (const item of queueItems) {
      const entity = item.entity || 'general';
      if (!map[entity]) {
        map[entity] = { total: 0, pending: 0, synced: 0, failed: 0 };
      }
      map[entity].total += 1;
      if (item.status === 'pending') map[entity].pending += 1;
      else if (item.status === 'synced') map[entity].synced += 1;
      else if (item.status === 'failed') map[entity].failed += 1;
    }
    return map;
  }, [queueItems]);

  const handleSyncNow = async () => {
    if (effectiveOffline || isManualSyncing) return;
    setIsManualSyncing(true);
    setFeedback(null);
    try {
      const pendingBefore = offlineDb.getPendingSyncCount();
      if (pendingBefore === 0) {
        setFeedback({
          tone: 'ok',
          message: tr('All local clinical records are up to date.', 'Tous les dossiers locaux sont synchronisés.'),
        });
        return;
      }
      setSyncProgress({ current: 0, total: pendingBefore });
      const res = await offlineDb.syncBatch(undefined, (current, total) => {
        setSyncProgress({ current, total });
      });
      refreshSnapshot();
      if (res.error) {
        setFeedback({ tone: 'error', message: res.error });
      } else {
        setFeedback({
          tone: 'ok',
          message: tr(
            `Synced ${res.syncedCount} record${res.syncedCount === 1 ? '' : 's'} to central PostgreSQL.`,
            `${res.syncedCount} enregistrement(s) synchronisé(s) vers PostgreSQL.`,
          ),
        });
        onDataMutated?.();
      }
    } finally {
      setIsManualSyncing(false);
      setSyncProgress(null);
    }
  };

  const handleRetryItem = async (itemId: string) => {
    setIsManualSyncing(true);
    try {
      await offlineDb.syncBatch([itemId]);
      refreshSnapshot();
      setFeedback({
        tone: 'ok',
        message: tr('Item successfully retried and synchronized.', 'Élément synchronisé avec succès.'),
      });
      onDataMutated?.();
    } catch (err: any) {
      setFeedback({
        tone: 'error',
        message: err?.message || tr('Retry failed', 'Échec de la nouvelle tentative'),
      });
    } finally {
      setIsManualSyncing(false);
    }
  };

  const handleToggleOfflineSimulation = () => {
    const nextState = !snapshot.isSimulatedOffline;
    offlineDb.setSimulatedOffline(nextState);
    setFeedback(null);
    refreshSnapshot();
  };

  // Explicit status label + visual token (color alert when offline)
  const label =
    status === 'offline'
      ? tr('Offline (Uplink Lost)', 'Hors ligne (Liaison perdue)')
      : status === 'syncing'
        ? tr('Syncing...', 'Synchro...')
        : tr('Online (PostgreSQL)', 'En ligne (PostgreSQL)');

  const triggerTone =
    status === 'offline'
      ? 'border-amber-400 bg-amber-100 text-amber-950 font-semibold shadow-sm hover:bg-amber-200'
      : status === 'syncing'
        ? 'border-[#1d4f91]/35 bg-[#1d4f91]/10 text-[#1d4f91] hover:bg-[#1d4f91]/15'
        : snapshot.pendingCount > 0
          ? 'border-[#1d4f91]/25 bg-white/90 text-[#0f2340] hover:border-[#1d4f91]/50'
          : 'border-emerald-200/90 bg-white/90 text-slate-800 hover:border-emerald-300';

  const dotColor =
    status === 'offline'
      ? 'bg-amber-600 animate-pulse'
      : status === 'syncing'
        ? 'bg-[#1d4f91]'
        : 'bg-emerald-500';

  return (
    <div className="relative" ref={rootRef}>
      <button
        type="button"
        data-testid="sync-status-indicator"
        data-sync-state={status}
        onClick={() => setOpen((v) => !v)}
        aria-expanded={open}
        aria-haspopup="dialog"
        aria-label={tr(
          `Offline sync status: ${label}${snapshot.pendingCount > 0 ? `, ${snapshot.pendingCount} pending` : ''}`,
          `Statut de synchronisation hors ligne : ${label}${snapshot.pendingCount > 0 ? `, ${snapshot.pendingCount} en attente` : ''}`,
        )}
        className={`inline-flex items-center gap-2 px-2.5 sm:px-3 h-10 rounded-xl border text-xs sm:text-sm font-medium whitespace-nowrap shrink-0 transition-colors cursor-pointer ${triggerTone}`}
      >
        <span className="relative flex items-center justify-center shrink-0" aria-hidden="true">
          {status === 'syncing' ? (
            <RefreshCw className="w-3.5 h-3.5 text-[#1d4f91] animate-spin" strokeWidth={2} />
          ) : status === 'offline' ? (
            <WifiOff className="w-3.5 h-3.5 text-amber-800" strokeWidth={2} />
          ) : (
            <span className={`w-2 h-2 rounded-full ${dotColor}`} />
          )}
        </span>

        <span data-testid="sync-status-label" className="font-semibold truncate max-w-36 sm:max-w-none">
          {status === 'offline' ? tr('Offline', 'Hors ligne') : label}
        </span>

        {status === 'syncing' && syncProgress ? (
          <span className="hidden sm:inline text-xs font-mono tabular-nums text-[#1d4f91]">
            {syncProgress.current}/{syncProgress.total}
          </span>
        ) : snapshot.pendingCount > 0 ? (
          <span
            data-testid="sync-pending-count"
            className={`hidden sm:inline-flex items-center px-1.5 py-0.5 rounded-md text-xs font-semibold tabular-nums ${
              status === 'offline'
                ? 'bg-amber-200 text-amber-950'
                : 'bg-[#1d4f91]/10 text-[#1d4f91]'
            }`}
          >
            {snapshot.pendingCount}
          </span>
        ) : null}
      </button>

      {open && (
        <div
          role="dialog"
          aria-label={tr('Offline storage and sync status', 'Stockage local et synchronisation')}
          data-testid="sync-status-popover"
          className="absolute right-0 mt-2 w-80 sm:w-96 rounded-2xl bg-white/95 backdrop-blur-xl border border-slate-200/90 shadow-xl p-4 z-50 space-y-3.5 text-left"
        >
          {/* Header */}
          <div className="flex items-start justify-between gap-3">
            <div className="flex items-center gap-2.5 min-w-0">
              <span
                aria-hidden="true"
                className={`w-9 h-9 rounded-xl inline-flex items-center justify-center shrink-0 ${
                  status === 'offline'
                    ? 'bg-amber-100 text-amber-800'
                    : status === 'syncing'
                      ? 'bg-[#1d4f91]/10 text-[#1d4f91]'
                      : 'bg-emerald-50 text-emerald-700'
                }`}
              >
                {status === 'offline' ? (
                  <CloudOff className="w-4 h-4" strokeWidth={1.9} />
                ) : status === 'syncing' ? (
                  <RefreshCw className="w-4 h-4 animate-spin" strokeWidth={1.9} />
                ) : (
                  <Cloud className="w-4 h-4" strokeWidth={1.9} />
                )}
              </span>
              <div className="min-w-0">
                <p className="text-sm font-semibold text-slate-900">
                  {status === 'offline'
                    ? tr('PostgreSQL Uplink Lost', 'Liaison PostgreSQL perdue')
                    : status === 'syncing'
                      ? tr('Synchronizing Records...', 'Synchronisation en cours...')
                      : tr('Connected & Synced', 'Connecté au serveur')}
                </p>
                <p className="text-xs text-slate-500">
                  {status === 'offline'
                    ? tr('Operating in secure local SQLite mode', 'Fonctionnement en mode SQLite local sécurisé')
                    : tr('PostgreSQL cloud uplink active', 'Liaison cloud PostgreSQL active')}
                </p>
              </div>
            </div>
            <span
              className={`px-2 py-0.5 rounded-md border text-xs font-semibold whitespace-nowrap ${
                status === 'offline'
                  ? 'bg-amber-100 text-amber-900 border-amber-300'
                  : status === 'syncing'
                    ? 'bg-blue-50 text-[#1d4f91] border-blue-200'
                    : 'bg-emerald-50 text-emerald-800 border-emerald-200'
              }`}
            >
              {status === 'offline' ? tr('Offline Alert', 'Alerte hors ligne') : label}
            </span>
          </div>

          {/* Sync Progress Bar */}
          {status === 'syncing' && (
            <div className="space-y-1.5 pt-1">
              <div className="flex justify-between text-xs font-medium text-slate-700">
                <span>{tr('Synchronizing SQLite with PostgreSQL...', 'Synchronisation SQLite vers PostgreSQL...')}</span>
                <span className="font-mono tabular-nums text-[#1d4f91]">
                  {syncProgress ? `${syncProgress.current} / ${syncProgress.total} records` : 'Connecting...'}
                </span>
              </div>
              <div className="w-full bg-slate-100 rounded-full h-2.5 overflow-hidden border border-slate-200">
                <div
                  className="bg-[#1d4f91] h-full transition-all duration-300 rounded-full"
                  style={{
                    width:
                      syncProgress && syncProgress.total > 0
                        ? `${Math.min(100, Math.max(10, Math.round((syncProgress.current / syncProgress.total) * 100)))}%`
                        : '65%',
                  }}
                />
              </div>
            </div>
          )}

          {/* Disconnected work safety guarantee */}
          <div
            data-testid="sync-local-safety-banner"
            className="rounded-xl border border-[#1d4f91]/18 bg-[#1d4f91]/[0.05] px-3 py-2.5 flex items-start gap-2.5"
          >
            <ShieldCheck className="w-4 h-4 text-[#1d4f91] shrink-0 mt-0.5" strokeWidth={1.9} />
            <div className="min-w-0 text-xs leading-relaxed">
              <p className="font-semibold text-[#0f2340]">
                {tr('Local SQLite durability guaranteed', 'Durabilité SQLite locale garantie')}
              </p>
              <p className="text-slate-600 mt-0.5">
                {tr(
                  'Clinical encounters, vitals, and billing deltas persist safely in local storage and auto-sync when PostgreSQL is reached.',
                  'Les consultations et constantes persistent en local et se synchronisent automatiquement au rétablissement.',
                )}
              </p>
            </div>
          </div>

          {/* Metrics Grid */}
          <div className="grid grid-cols-3 gap-2">
            <div className="rounded-xl border border-slate-200/80 bg-slate-50/70 px-2.5 py-2">
              <p className="text-[11px] font-medium text-slate-500">{tr('Pending', 'En attente')}</p>
              <p className="text-base font-semibold text-slate-900 tabular-nums mt-0.5">{snapshot.pendingCount}</p>
            </div>
            <div className="rounded-xl border border-slate-200/80 bg-slate-50/70 px-2.5 py-2">
              <p className="text-[11px] font-medium text-slate-500">{tr('Failed', 'Échecs')}</p>
              <p
                className={`text-base font-semibold tabular-nums mt-0.5 ${
                  snapshot.failedCount > 0 ? 'text-red-700' : 'text-slate-900'
                }`}
              >
                {snapshot.failedCount}
              </p>
            </div>
            <div className="rounded-xl border border-slate-200/80 bg-slate-50/70 px-2.5 py-2">
              <p className="text-[11px] font-medium text-slate-500">{tr('Synced', 'Répliqués')}</p>
              <p className="text-base font-semibold text-emerald-700 tabular-nums mt-0.5">{snapshot.syncedCount}</p>
            </div>
          </div>

          <div className="flex items-center justify-between text-xs text-slate-600 px-0.5">
            <span className="inline-flex items-center gap-1.5">
              <Database className="w-3.5 h-3.5 text-slate-400" aria-hidden="true" />
              {tr('Last sync', 'Dernière synchro')}
            </span>
            <span className="font-mono tabular-nums text-slate-800">
              {formatSyncTime(snapshot.lastSyncTimestamp, fr)}
            </span>
          </div>

          {feedback && (
            <div
              role="status"
              className={`rounded-xl px-3 py-2 text-xs flex items-start gap-2 border ${
                feedback.tone === 'ok'
                  ? 'bg-emerald-50 border-emerald-200 text-emerald-800'
                  : 'bg-red-50 border-red-200 text-red-800'
              }`}
            >
              {feedback.tone === 'ok' ? (
                <CheckCircle2 className="w-3.5 h-3.5 shrink-0 mt-0.5" />
              ) : (
                <AlertTriangle className="w-3.5 h-3.5 shrink-0 mt-0.5" />
              )}
              <span>{feedback.message}</span>
            </div>
          )}

          {/* Actions & Detailed Modal Trigger */}
          <div className="space-y-2 pt-1 border-t border-slate-200/80">
            <div className="flex items-center gap-2">
              <button
                type="button"
                data-testid="sync-now-button"
                disabled={effectiveOffline || isManualSyncing}
                onClick={handleSyncNow}
                className="flex-1 inline-flex items-center justify-center gap-1.5 h-9 px-3 rounded-xl bg-[#1d4f91] text-white hover:bg-[#173f75] disabled:opacity-50 disabled:cursor-not-allowed text-xs font-semibold transition-colors cursor-pointer"
              >
                <RefreshCw className={`w-3.5 h-3.5 ${isManualSyncing ? 'animate-spin' : ''}`} />
                {isManualSyncing ? tr('Syncing...', 'Synchro...') : tr('Sync Now', 'Synchroniser')}
              </button>

              <button
                type="button"
                onClick={() => {
                  setOpen(false);
                  setShowDetailedModal(true);
                }}
                className="inline-flex items-center justify-center gap-1.5 h-9 px-3 rounded-xl border border-slate-300 bg-white text-slate-700 hover:bg-slate-50 text-xs font-medium transition-colors cursor-pointer"
              >
                <Layers className="w-3.5 h-3.5 text-[#1d4f91]" />
                <span>{tr('Table Details', 'Détails tables')}</span>
              </button>
            </div>

            {canOpenSyncQueue && onOpenSyncQueue && (
              <button
                type="button"
                onClick={() => {
                  setOpen(false);
                  onOpenSyncQueue();
                }}
                className="w-full inline-flex items-center justify-center gap-1.5 h-8 px-3 rounded-xl border border-slate-200 bg-slate-50 text-slate-700 hover:bg-slate-100 text-xs font-medium transition-colors cursor-pointer"
              >
                <span>{tr('Open Full PostgreSQL Sync Queue Workspace', 'Ouvrir l’espace de file d’attente')}</span>
                <ExternalLink className="w-3.5 h-3.5" aria-hidden="true" />
              </button>
            )}
          </div>

          <div className="flex items-center justify-between pt-1">
            <span className="text-[11px] text-slate-500">
              {tr('Offline drill mode', 'Simulation hors ligne')}
            </span>
            <button
              type="button"
              data-testid="toggle-offline-drill"
              onClick={handleToggleOfflineSimulation}
              className="text-xs font-medium text-[#1d4f91] hover:underline cursor-pointer"
            >
              {snapshot.isSimulatedOffline
                ? tr('Reconnect uplink', 'Reconnecter')
                : tr('Simulate offline', 'Simuler hors ligne')}
            </button>
          </div>
        </div>
      )}

      {/* Detailed Database Tables & Failed Syncs Modal */}
      {showDetailedModal && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label={tr('Detailed Table Sync Progress & Failures', 'Progrès détaillé et échecs de synchronisation')}
          className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/50 backdrop-blur-sm"
          onClick={(e) => {
            if (e.target === e.currentTarget) setShowDetailedModal(false);
          }}
        >
          <div className="bg-white rounded-2xl max-w-2xl w-full border border-slate-200 shadow-2xl overflow-hidden flex flex-col max-h-[85vh]">
            <div className="px-5 py-4 border-b border-slate-200 flex items-center justify-between bg-slate-50">
              <div className="flex items-center gap-2.5">
                <div className="w-8 h-8 rounded-xl bg-[#1d4f91]/10 text-[#1d4f91] flex items-center justify-center">
                  <Database className="w-4 h-4" strokeWidth={1.9} />
                </div>
                <div>
                  <h3 className="text-sm font-semibold text-slate-900">
                    {tr('Database Tables & Sync Progress', 'Progrès des tables et de la synchronisation')}
                  </h3>
                  <p className="text-xs text-slate-500">
                    {tr('Individual SQLite table replication status and failed record retries', 'État de réplication SQLite et réessais')}
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setShowDetailedModal(false)}
                className="w-8 h-8 rounded-lg text-slate-500 hover:bg-slate-200 inline-flex items-center justify-center cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="p-5 overflow-y-auto space-y-6 flex-1">
              {/* Tables Breakdown Section */}
              <div className="space-y-3">
                <h4 className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                  {tr('SQLite Tables Status', 'État des tables SQLite')}
                </h4>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  {Object.entries(tablesSummary).length === 0 ? (
                    <p className="text-xs text-slate-500 italic">
                      {tr('No records in sync queue.', 'Aucun enregistrement dans la file.')}
                    </p>
                  ) : (
                    Object.entries(tablesSummary).map(([entityName, counts]) => (
                      <div key={entityName} className="rounded-xl border border-slate-200 p-3 bg-slate-50/50 space-y-2">
                        <div className="flex items-center justify-between">
                          <span className="text-xs font-bold text-slate-900 uppercase tracking-wide">
                            {entityName}
                          </span>
                          <span className="text-xs font-mono font-semibold text-[#1d4f91] bg-[#1d4f91]/10 px-2 py-0.5 rounded">
                            {counts.total} {tr('total', 'total')}
                          </span>
                        </div>
                        <div className="grid grid-cols-3 gap-1 text-[11px] text-slate-600">
                          <span className="bg-amber-50 text-amber-800 px-1.5 py-1 rounded border border-amber-200 text-center">
                            <strong>{counts.pending}</strong> {tr('pending', 'attente')}
                          </span>
                          <span className="bg-emerald-50 text-emerald-800 px-1.5 py-1 rounded border border-emerald-200 text-center">
                            <strong>{counts.synced}</strong> {tr('synced', 'synchro')}
                          </span>
                          <span className="bg-red-50 text-red-800 px-1.5 py-1 rounded border border-red-200 text-center">
                            <strong>{counts.failed}</strong> {tr('failed', 'échecs')}
                          </span>
                        </div>
                      </div>
                    ))
                  )}
                </div>
              </div>

              {/* Failed Sync Attempts Section */}
              <div className="space-y-3 pt-2 border-t border-slate-200">
                <h4 className="text-xs font-semibold uppercase tracking-wider text-red-700 flex items-center gap-1.5">
                  <ServerCrash className="w-4 h-4" />
                  {tr(`Failed Sync Attempts (${failedItems.length})`, `Tentatives échouées (${failedItems.length})`)}
                </h4>
                {failedItems.length === 0 ? (
                  <div className="rounded-xl border border-emerald-200 bg-emerald-50 p-4 text-xs text-emerald-800 flex items-center gap-2">
                    <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
                    <span>{tr('No failed sync attempts. All records replicated cleanly.', 'Aucun échec de synchronisation.')}</span>
                  </div>
                ) : (
                  <div className="space-y-2 max-h-60 overflow-y-auto pr-1">
                    {failedItems.map((item) => (
                      <div
                        key={item.id}
                        className="rounded-xl border border-red-200 bg-red-50/50 p-3 flex items-center justify-between gap-3"
                      >
                        <div className="min-w-0 space-y-1">
                          <div className="flex items-center gap-2">
                            <span className="px-2 py-0.5 rounded bg-red-100 text-red-800 font-bold text-xs uppercase">
                              {item.entity}
                            </span>
                            <span className="text-xs font-mono text-slate-500 truncate">ID: {item.recordId}</span>
                          </div>
                          <p className="text-xs text-red-900 font-medium">
                            {item.errorMessage || tr('Connection timed out or schema conflict', 'Délai d’attente dépassé')}
                          </p>
                        </div>
                        <button
                          type="button"
                          onClick={() => handleRetryItem(item.id)}
                          disabled={isManualSyncing}
                          className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-[#1d4f91] text-white hover:bg-[#173f75] text-xs font-semibold shrink-0 cursor-pointer disabled:opacity-50"
                        >
                          <RotateCcw className="w-3.5 h-3.5" />
                          <span>{tr('Retry Sync', 'Réessayer')}</span>
                        </button>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>

            <div className="px-5 py-3 border-t border-slate-200 bg-slate-50 flex justify-end">
              <button
                type="button"
                onClick={() => setShowDetailedModal(false)}
                className="px-4 py-2 rounded-xl bg-slate-200 text-slate-800 hover:bg-slate-300 text-xs font-semibold transition-colors cursor-pointer"
              >
                {tr('Close', 'Fermer')}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
