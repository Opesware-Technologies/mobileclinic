/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Public Health Alerts & National Surveillance Module
 * Standardized for MINSANTE COUSP (Centre des Opérations d'Urgences de Santé Publique)
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import {
  BellRing,
  AlertTriangle,
  Info,
  Calendar,
  ShieldAlert,
  ArrowRight,
  Zap,
  Globe2,
  Syringe,
  Megaphone,
  Plus,
  X,
  CheckCircle2,
  FileCheck,
  MapPin,
} from 'lucide-react';
import { Language, PublicHealthAlert } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createPublicHealthApi } from '../api/publicHealthApi';
import { collectAll } from '../api/apiCommon';

interface PublicHealthAlertsProps {
  language: Language;
  onDataMutated?: () => void;
}

export const PublicHealthAlerts: React.FC<PublicHealthAlertsProps> = ({
  onDataMutated,
}) => {
  const [offlineAlerts, setAlerts] = useState<PublicHealthAlert[]>(() =>
    offlineDb.getPublicHealthAlerts()
  );
  // api.public_health ON => typed client; OFF => exactly the old offline path. Read errors: banner + offline copy.
  const api = useModuleApi('public_health', createPublicHealthApi);
  const read = useApiRead(api, async (a) =>
    (await collectAll((cursor) => a.listPublicHealthAlerts({ cursor, limit: 200 }))).map((x): PublicHealthAlert => ({
      id: x.id, title: x.title, category: x.category, severity: x.severity, publishedDate: x.publishedDate,
      description: x.description, region: x.region ?? undefined, actionRequired: x.actionRequired ?? undefined,
    })));
  const alerts = read.items ?? offlineAlerts;
  const idemWrite = useIdempotentWrite();
  const [writeError, setWriteError] = useState<string | null>(null);
  const [categoryFilter, setCategoryFilter] = useState<
    'all' | 'epidemic' | 'vaccination' | 'ministry_notice'
  >('all');
  const [selectedAlert, setSelectedAlert] = useState<PublicHealthAlert | null>(
    null
  );
  const [isPublishModalOpen, setIsPublishModalOpen] = useState(false);
  const [acknowledgedIds, setAcknowledgedIds] = useState<string[]>([]);
  const [toastMessage, setToastMessage] = useState<string | null>(null);

  // Publish form state
  const [newTitle, setNewTitle] = useState('');
  const [newCategory, setNewCategory] = useState<
    'epidemic' | 'vaccination' | 'ministry_notice'
  >('epidemic');
  const [newSeverity, setNewSeverity] = useState<
    'low' | 'medium' | 'high' | 'critical'
  >('high');
  const [newRegion, setNewRegion] = useState('Littoral (Douala / Bonassama)');
  const [newDescription, setNewDescription] = useState('');
  const [newActionRequired, setNewActionRequired] = useState('');

  const sortedAlerts = useMemo(() => {
    const filtered =
      categoryFilter === 'all'
        ? alerts
        : alerts.filter((a) => a.category === categoryFilter);
    return [...filtered].sort(
      (a, b) =>
        new Date(b.publishedDate).getTime() -
        new Date(a.publishedDate).getTime()
    );
  }, [alerts, categoryFilter]);

  const criticalAlertsCount = alerts.filter(
    (a) => a.severity === 'critical'
  ).length;

  const handlePublishAlert = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!newTitle.trim() || !newDescription.trim()) return;

    if (api) {
      const input = {
        title: newTitle.trim(), category: newCategory, severity: newSeverity,
        region: newRegion.trim() || 'National', description: newDescription.trim(),
        actionRequired: newActionRequired.trim() || null,
      };
      try {
        setWriteError(null);
        const created = await idemWrite(input, (key) => api.createPublicHealthAlert(input, key));
        read.reload();
        setIsPublishModalOpen(false);
        setNewTitle(''); setNewDescription(''); setNewActionRequired('');
        setToastMessage(`Published advisory [${created.id.toUpperCase()}] to the server`);
        setTimeout(() => setToastMessage(null), 4000);
        onDataMutated?.();
      } catch (err) {
        setWriteError(problemMessage(err)); // visible; never falls back to the offline store
      }
      return;
    }

    const created = offlineDb.createPublicHealthAlert({
      title: newTitle.trim(),
      category: newCategory,
      severity: newSeverity,
      region: newRegion.trim() || 'National',
      description: newDescription.trim(),
      actionRequired:
        newActionRequired.trim() ||
        'Maintain standard IDSR surveillance and report suspected cases within 24 hours.',
    });

    setAlerts(offlineDb.getPublicHealthAlerts());
    setIsPublishModalOpen(false);
    setNewTitle('');
    setNewDescription('');
    setNewActionRequired('');
    setToastMessage(
      `Published COUSP Advisory [${created.id.toUpperCase()}] to local SQLite & sync queue`
    );
    setTimeout(() => setToastMessage(null), 4000);
    onDataMutated?.();
  };

  const handleAcknowledgeProtocol = (alert: PublicHealthAlert) => {
    if (api) {
      // No server contract for acknowledgements yet: refused visibly instead of writing to the offline audit log.
      setWriteError('Acknowledging a protocol is not available in server mode yet.');
      setSelectedAlert(null);
      return;
    }
    if (!acknowledgedIds.includes(alert.id)) {
      setAcknowledgedIds((prev) => [...prev, alert.id]);
    }
    offlineDb.logActivity(
      'UPDATE_SYSTEM_CONFIG',
      `Clinician acknowledged MINSANTE COUSP protocol for alert: ${alert.title}`,
      alert.id
    );
    setToastMessage(`Protocol compliance logged for: ${alert.title}`);
    setTimeout(() => setToastMessage(null), 3500);
    setSelectedAlert(null);
  };

  return (
    <div className="space-y-6">
      {/* Toast Notification */}
      {toastMessage && (
        <div className="fixed top-20 right-6 z-50 px-4 py-3 rounded-xl bg-teal-800 text-white border border-teal-600 shadow-lg flex items-center gap-2 text-xs font-bold">
          <CheckCircle2 className="w-4 h-4 text-emerald-300 shrink-0" />
          <span>{toastMessage}</span>
        </div>
      )}

      {read.loadError && (
        <div role="alert" className="p-3 rounded-xl border border-amber-300 bg-amber-50 text-amber-900 text-xs font-bold">
          Could not load alerts from the server: {read.loadError}. Showing the offline copy.
        </div>
      )}
      {writeError && (
        <div role="alert" className="p-3 rounded-xl border border-rose-300 bg-rose-50 text-rose-900 text-xs font-bold">
          {writeError}
        </div>
      )}

      {/* Critical Status Header */}
      <div
        className={`p-5 rounded-2xl border flex flex-col md:flex-row md:items-center justify-between gap-4 shadow-xs overflow-hidden relative ${
          criticalAlertsCount > 0
            ? 'bg-rose-50 dark:bg-rose-950/30 border-rose-200 dark:border-rose-800 text-rose-900 dark:text-rose-100'
            : 'bg-teal-50 dark:bg-teal-950/30 border-teal-200 dark:border-teal-800 text-teal-900 dark:text-teal-100'
        }`}
      >
        <div className="flex items-center gap-4 relative z-10">
          <div
            className={`w-12 h-12 rounded-2xl flex items-center justify-center shrink-0 ${
              criticalAlertsCount > 0
                ? 'bg-rose-600 text-white'
                : 'bg-teal-700 text-white'
            }`}
          >
            <Megaphone className="w-6 h-6" />
          </div>
          <div>
            <div className="flex items-center gap-2 flex-wrap">
              <h2 className="text-lg font-black uppercase tracking-tight">
                National Health Surveillance Hub (MINSANTE COUSP)
              </h2>
              <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-md bg-white/80 dark:bg-slate-900/70 border border-current/15 font-mono text-[10px] font-bold">
                <Globe2 className="w-3 h-3" />
                IDSR / SIMR v3.0
              </span>
            </div>
            <p className="text-xs opacity-80 font-bold uppercase tracking-wider mt-0.5">
              {criticalAlertsCount > 0
                ? `${criticalAlertsCount} Critical Active Outbreak Alerts · Immediate Case Notification Required`
                : 'All Regional Surveillance Indicators Nominal'}
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2.5 relative z-10">
          <button
            type="button"
            onClick={() => setIsPublishModalOpen(true)}
            className="px-3.5 py-2 rounded-xl bg-slate-900 hover:bg-slate-800 dark:bg-white dark:hover:bg-slate-100 text-white dark:text-slate-900 text-xs font-bold flex items-center gap-1.5 transition cursor-pointer"
          >
            <Plus className="w-4 h-4" />
            <span>Publish COUSP Advisory</span>
          </button>
        </div>
      </div>

      {/* Category Filter Strip */}
      <div className="flex flex-wrap items-center justify-between gap-3 bg-white dark:bg-slate-900 p-3 rounded-xl border border-slate-200 dark:border-slate-800">
        <div className="flex flex-wrap items-center gap-1.5">
          {[
            { id: 'all', label: `All Advisories (${alerts.length})` },
            {
              id: 'epidemic',
              label: `Epidemic Outbreaks (${alerts.filter((a) => a.category === 'epidemic').length})`,
            },
            {
              id: 'vaccination',
              label: `EPI Campaigns (${alerts.filter((a) => a.category === 'vaccination').length})`,
            },
            {
              id: 'ministry_notice',
              label: `Clinical Directives (${alerts.filter((a) => a.category === 'ministry_notice').length})`,
            },
          ].map((tab) => (
            <button
              key={tab.id}
              type="button"
              onClick={() => setCategoryFilter(tab.id as any)}
              className={`px-3 py-1.5 rounded-lg text-xs font-bold transition cursor-pointer ${
                categoryFilter === tab.id
                  ? 'bg-teal-700 text-white'
                  : 'text-slate-600 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800'
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>
        <div className="text-[11px] font-mono text-slate-500 dark:text-slate-400">
          Acknowledged Protocols:{' '}
          <strong className="text-teal-700 dark:text-teal-400">
            {acknowledgedIds.length} / {alerts.length}
          </strong>
        </div>
      </div>

      {/* Alerts Grid */}
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
        {sortedAlerts.map((alert) => {
          let categoryIcon = Info;
          let severityColor = 'bg-slate-100 text-slate-600';

          if (alert.category === 'epidemic') {
            categoryIcon = AlertTriangle;
          } else if (alert.category === 'vaccination') {
            categoryIcon = Syringe;
          }

          if (alert.severity === 'critical')
            severityColor = 'bg-rose-600 text-white';
          else if (alert.severity === 'high')
            severityColor = 'bg-amber-600 text-white';
          else if (alert.severity === 'medium')
            severityColor = 'bg-blue-600 text-white';
          else severityColor = 'bg-teal-700 text-white';

          const isAck = acknowledgedIds.includes(alert.id);

          return (
            <div
              key={alert.id}
              className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs flex flex-col hover:border-teal-500 transition-colors"
            >
              <div className="p-5 flex-1 space-y-4">
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-1.5">
                    <span
                      className={`px-2 py-0.5 rounded text-[10px] font-black uppercase tracking-wider ${severityColor}`}
                    >
                      {alert.severity}
                    </span>
                    <span className="px-2 py-0.5 rounded text-[10px] font-bold uppercase bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300">
                      {alert.category}
                    </span>
                  </div>
                  <span className="text-[10px] font-mono font-bold text-slate-400 uppercase">
                    {alert.publishedDate}
                  </span>
                </div>

                <div className="flex items-start gap-3">
                  <div
                    className={`p-2 rounded-xl shrink-0 ${
                      alert.severity === 'critical'
                        ? 'bg-rose-50 dark:bg-rose-950/60 text-rose-600 dark:text-rose-400'
                        : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'
                    }`}
                  >
                    {React.createElement(categoryIcon, {
                      className: 'w-4 h-4',
                    })}
                  </div>
                  <div>
                    <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight leading-tight">
                      {alert.title}
                    </h3>
                    <p className="text-[10px] text-teal-700 dark:text-teal-400 font-bold uppercase tracking-wider mt-1 flex items-center gap-1">
                      <MapPin className="w-3 h-3" />
                      Region: {alert.region || 'National'}
                    </p>
                  </div>
                </div>

                <p className="text-xs text-slate-600 dark:text-slate-300 leading-relaxed">
                  {alert.description}
                </p>

                {alert.actionRequired && (
                  <div className="p-3 bg-slate-50 dark:bg-slate-800/60 rounded-xl border border-slate-200/70 dark:border-slate-700 space-y-1">
                    <span className="text-[10px] font-bold text-slate-500 dark:text-slate-400 uppercase tracking-wider flex items-center gap-1">
                      <Zap className="w-3 h-3 text-amber-500" />
                      Clinical Action Required:
                    </span>
                    <p className="text-[11px] font-medium text-slate-800 dark:text-slate-200 leading-snug">
                      {alert.actionRequired}
                    </p>
                  </div>
                )}
              </div>

              <div className="px-5 py-3 border-t border-slate-100 dark:border-slate-800 bg-slate-50/50 dark:bg-slate-800/40 flex items-center justify-between">
                <button
                  type="button"
                  onClick={() => setSelectedAlert(alert)}
                  className="text-[11px] font-black uppercase tracking-wider text-teal-700 dark:text-teal-400 hover:underline flex items-center gap-1 cursor-pointer"
                >
                  <span>Full Protocol Detail</span>
                  <ArrowRight className="w-3.5 h-3.5" />
                </button>
                {isAck ? (
                  <span className="inline-flex items-center gap-1 text-[10px] font-bold text-emerald-700 dark:text-emerald-400">
                    <CheckCircle2 className="w-3.5 h-3.5" />
                    Acknowledged
                  </span>
                ) : alert.severity === 'critical' ? (
                  <div className="flex items-center gap-1 text-rose-600 dark:text-rose-400">
                    <ShieldAlert className="w-3.5 h-3.5" />
                    <span className="text-[10px] font-black uppercase">
                      Mandatory Response
                    </span>
                  </div>
                ) : null}
              </div>
            </div>
          );
        })}
      </div>

      {/* National Vaccination & Surveillance Campaign Strip */}
      <div className="bg-slate-900 text-white rounded-2xl p-6 border border-slate-800 shadow-sm relative overflow-hidden">
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-6 relative z-10">
          <div className="space-y-1">
            <h3 className="text-base font-black uppercase tracking-tight flex items-center gap-2">
              <Calendar className="w-5 h-5 text-teal-400" />
              Upcoming National Vaccination & Outreach Campaigns (PEV / EPI)
            </h3>
            <p className="text-xs text-slate-400 font-medium">
              Ensure cold-chain solar refrigerators and mobile unit stock reflect these scheduled MINSANTE campaigns.
            </p>
          </div>
          <div className="flex gap-4 overflow-x-auto pb-1">
            {[
              {
                date: 'NOV 15-20',
                title: 'Polio nOPV2 Phase 2',
                region: 'National (0-59 Mos)',
              },
              {
                date: 'DEC 05-10',
                title: 'Yellow Fever Catch-up',
                region: 'Littoral / Centre',
              },
              {
                date: 'JAN 12-18',
                title: 'MenAfriVac Belt Drive',
                region: 'Far North / North',
              },
            ].map((camp, i) => (
              <div
                key={i}
                className="p-3 rounded-xl bg-slate-800 border border-slate-700 shrink-0 w-44 space-y-1"
              >
                <span className="text-[10px] font-black text-teal-400 uppercase tracking-wider">
                  {camp.date}
                </span>
                <div className="text-xs font-bold uppercase truncate">
                  {camp.title}
                </div>
                <div className="text-[10px] text-slate-400 uppercase">
                  {camp.region}
                </div>
              </div>
            ))}
          </div>
        </div>
      </div>

      {/* Protocol Detail & Case Definition Modal */}
      {selectedAlert && (
        <div className="fixed inset-0 z-50 bg-slate-950/60 backdrop-blur-xs flex items-center justify-center p-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 max-w-xl w-full p-6 space-y-5 shadow-xl">
            <div className="flex items-start justify-between gap-3 border-b border-slate-100 dark:border-slate-800 pb-4">
              <div>
                <div className="flex items-center gap-2">
                  <span className="px-2 py-0.5 rounded text-[10px] font-black uppercase bg-rose-600 text-white">
                    {selectedAlert.severity}
                  </span>
                  <span className="text-xs font-mono text-slate-500">
                    COUSP ID: {selectedAlert.id.toUpperCase()} · Issued{' '}
                    {selectedAlert.publishedDate}
                  </span>
                </div>
                <h3 className="text-base font-black text-slate-900 dark:text-white uppercase mt-1.5">
                  {selectedAlert.title}
                </h3>
                <p className="text-xs font-bold text-teal-700 dark:text-teal-400">
                  Target Jurisdiction: {selectedAlert.region || 'National'}
                </p>
              </div>
              <button
                type="button"
                onClick={() => setSelectedAlert(null)}
                className="p-1.5 rounded-lg text-slate-400 hover:text-slate-700 dark:hover:text-white cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="space-y-3 text-xs">
              <div className="p-3.5 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-700 space-y-1">
                <strong className="text-[11px] uppercase tracking-wider text-slate-700 dark:text-slate-300 block">
                  1. Epidemiological Situation & Case Definition (SIMR / IDSR):
                </strong>
                <p className="text-slate-600 dark:text-slate-300 leading-relaxed">
                  {selectedAlert.description}
                </p>
              </div>

              <div className="p-3.5 rounded-xl bg-amber-50/70 dark:bg-amber-950/30 border border-amber-200 dark:border-amber-800 space-y-1">
                <strong className="text-[11px] uppercase tracking-wider text-amber-900 dark:text-amber-300 block">
                  2. Mandatory Clinical & Laboratory Protocol:
                </strong>
                <p className="text-amber-900 dark:text-amber-200 leading-relaxed">
                  {selectedAlert.actionRequired ||
                    'Isolate suspected patient immediately, collect biological specimens in triple packaging, and dispatch to Centre Pasteur du Cameroun (CPC) with SIMR Immediate Notification Form.'}
                </p>
              </div>

              <div className="grid grid-cols-2 gap-3 font-mono text-[11px] p-3 rounded-xl border border-slate-200 dark:border-slate-800">
                <div>
                  <span className="text-slate-400 block">Reference Lab:</span>
                  <strong className="text-slate-800 dark:text-slate-200">
                    Centre Pasteur (CPC Yaoundé / Douala)
                  </strong>
                </div>
                <div>
                  <span className="text-slate-400 block">Reporting Window:</span>
                  <strong className="text-rose-600 dark:text-rose-400">
                    Immediate (&lt; 24 Hours via DHIS2)
                  </strong>
                </div>
              </div>
            </div>

            <div className="flex items-center justify-end gap-2.5 pt-2 border-t border-slate-100 dark:border-slate-800">
              <button
                type="button"
                onClick={() => setSelectedAlert(null)}
                className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-bold text-slate-600 dark:text-slate-300 cursor-pointer"
              >
                Close
              </button>
              <button
                type="button"
                onClick={() => handleAcknowledgeProtocol(selectedAlert)}
                className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold flex items-center gap-1.5 cursor-pointer"
              >
                <FileCheck className="w-4 h-4" />
                <span>Acknowledge & Log Compliance</span>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Publish New COUSP Surveillance Advisory Modal */}
      {isPublishModalOpen && (
        <div className="fixed inset-0 z-50 bg-slate-950/60 backdrop-blur-xs flex items-center justify-center p-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 max-w-lg w-full p-6 space-y-4 shadow-xl">
            <div className="flex items-center justify-between border-b border-slate-100 dark:border-slate-800 pb-3">
              <div>
                <h3 className="text-base font-black text-slate-900 dark:text-white uppercase">
                  Publish MINSANTE COUSP Surveillance Alert
                </h3>
                <p className="text-xs text-slate-500 dark:text-slate-400">
                  Broadcast epidemic case definitions or vaccination advisories to all clinic stations
                </p>
              </div>
              <button
                type="button"
                onClick={() => setIsPublishModalOpen(false)}
                className="p-1.5 rounded-lg text-slate-400 hover:text-slate-700 dark:hover:text-white cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <form onSubmit={handlePublishAlert} className="space-y-3 text-xs">
              <div>
                <label className="block font-bold text-slate-700 dark:text-slate-300 mb-1">
                  Advisory Title / Suspected Pathogen *
                </label>
                <input
                  type="text"
                  required
                  placeholder="e.g., Cholera Cluster Alert - Bonassama Health District"
                  value={newTitle}
                  onChange={(e) => setNewTitle(e.target.value)}
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white"
                />
              </div>

              <div className="grid grid-cols-3 gap-2.5">
                <div>
                  <label className="block font-bold text-slate-700 dark:text-slate-300 mb-1">
                    Category
                  </label>
                  <select
                    value={newCategory}
                    onChange={(e) => setNewCategory(e.target.value as any)}
                    className="w-full px-2.5 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white"
                  >
                    <option value="epidemic">Epidemic</option>
                    <option value="vaccination">Vaccination</option>
                    <option value="ministry_notice">Ministry Directive</option>
                  </select>
                </div>

                <div>
                  <label className="block font-bold text-slate-700 dark:text-slate-300 mb-1">
                    Severity Level
                  </label>
                  <select
                    value={newSeverity}
                    onChange={(e) => setNewSeverity(e.target.value as any)}
                    className="w-full px-2.5 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white"
                  >
                    <option value="critical">Critical</option>
                    <option value="high">High</option>
                    <option value="medium">Medium</option>
                    <option value="low">Low</option>
                  </select>
                </div>

                <div>
                  <label className="block font-bold text-slate-700 dark:text-slate-300 mb-1">
                    Target Region
                  </label>
                  <input
                    type="text"
                    value={newRegion}
                    onChange={(e) => setNewRegion(e.target.value)}
                    className="w-full px-2.5 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white"
                  />
                </div>
              </div>

              <div>
                <label className="block font-bold text-slate-700 dark:text-slate-300 mb-1">
                  Epidemiological Bulletin & Case Definition *
                </label>
                <textarea
                  rows={3}
                  required
                  placeholder="Describe clinical presentation, suspected transmission cluster, and surveillance thresholds..."
                  value={newDescription}
                  onChange={(e) => setNewDescription(e.target.value)}
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white"
                />
              </div>

              <div>
                <label className="block font-bold text-slate-700 dark:text-slate-300 mb-1">
                  Mandatory Clinical Action Required
                </label>
                <input
                  type="text"
                  placeholder="e.g., Collect stool specimen in Cary-Blair medium prior to antibiotic administration"
                  value={newActionRequired}
                  onChange={(e) => setNewActionRequired(e.target.value)}
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white"
                />
              </div>

              <div className="flex items-center justify-end gap-2 pt-3 border-t border-slate-100 dark:border-slate-800">
                <button
                  type="button"
                  onClick={() => setIsPublishModalOpen(false)}
                  className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 font-bold text-slate-600 dark:text-slate-300 cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white font-bold cursor-pointer"
                >
                  Broadcast to SQLite & Sync Queue
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};
