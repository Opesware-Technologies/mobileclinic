/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Radiology & imaging worklist: the ONE place where imaging studies are ordered (walk-in) and reported.
 * The laboratory (specimens, results, release) lives in LabManagementDashboard; this screen has no lab or specimen actions.
 * DataSource switch: flag api.diagnostics OFF => offline engine exactly as before; ON => typed diagnostics client, writes never fall back offline.
 * Developed by Opes Health Systems
 */

import React, { useState } from 'react';
import { Image as ImageIcon, Plus, X } from 'lucide-react';
import type { Language, RadiologyStudy } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useDiagnosticsSource } from '../api/diagnosticsSource';
import { toProblemInfo } from '../api/apiCommon';

interface LabImagingWorkflowProps {
  language: Language;
  onDataMutated?: () => void;
}

export const LabImagingWorkflow: React.FC<LabImagingWorkflowProps> = ({ language, onDataMutated }) => {
  const fr = language === 'fr';
  const source = useDiagnosticsSource();
  const apiMode = source.mode === 'api';
  const [actionError, setActionError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const runApiWrite = async (label: string, fn: () => Promise<unknown>): Promise<boolean> => {
    setBusy(true);
    try { await fn(); setActionError(null); onDataMutated?.(); return true; }
    catch (err) { setActionError(`${label}: ${toProblemInfo(err).message}`); return false; }
    finally { setBusy(false); }
  };
  const patients = apiMode ? [] : offlineDb.getPatients();
  const radiologyStudies: Array<RadiologyStudy & { patientName?: string }> = source.radiologyStudies ?? offlineDb.getRadiologyStudies();
  const pendingCount = radiologyStudies.filter((s) => s.status !== 'completed').length;
  const reportedCount = radiologyStudies.length - pendingCount;

  // Radiology modal states
  const [isRadiologyOrderOpen, setIsRadiologyOrderOpen] = useState(false);
  const [radPatientId, setRadPatientId] = useState(patients[0]?.id || 'p-101');
  const [radType, setRadType] = useState<'xray' | 'ultrasound' | 'ct' | 'mri'>('xray');
  const [radBodyPart, setRadBodyPart] = useState('Thorax Face (PA)');
  const [radFindings, setRadFindings] = useState('');
  const [radInterpretation, setRadInterpretation] = useState('');
  const [editingRadStudy, setEditingRadStudy] = useState<RadiologyStudy | null>(null);

  const handleCreateRadiologyOrder = (e: React.FormEvent) => {
    e.preventDefault();
    if (!radPatientId || !radBodyPart.trim()) return;
    if (apiMode) {
      if (radFindings.trim() || radInterpretation.trim()) {
        setActionError('Findings and interpretation cannot be sent with the order in server mode: order the study, then use "Record Radiology Report".');
        return;
      }
      void runApiWrite('Radiology order was not placed', () => source.orderRadiology({ patientId: radPatientId.trim(), studyType: radType, bodyPart: radBodyPart.trim() }))
        .then((ok) => { if (ok) setIsRadiologyOrderOpen(false); });
      return;
    }
    offlineDb.orderRadiology({
      patientId: radPatientId,
      type: radType,
      bodyPart: radBodyPart.trim(),
      findings: radFindings.trim() || 'Acquisition réalisée au service d’imagerie.',
      interpretation: radInterpretation.trim() || undefined,
    });
    setIsRadiologyOrderOpen(false);
    setRadFindings('');
    setRadInterpretation('');
    onDataMutated?.();
  };

  const handleSaveRadiologyReport = (e: React.FormEvent) => {
    e.preventDefault();
    if (!editingRadStudy) return;
    if (apiMode) {
      void runApiWrite('Radiology report was not saved', () => source.completeRadiology(editingRadStudy.id, radFindings.trim(), radInterpretation.trim()))
        .then((ok) => { if (ok) setEditingRadStudy(null); });
      return;
    }
    offlineDb.updateRadiologyStudy(
      editingRadStudy.id,
      radFindings.trim(),
      radInterpretation.trim()
    );
    setEditingRadStudy(null);
    onDataMutated?.();
  };

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6 text-sm" data-testid="radiology-worklist">
      {source.loadError && (
        <div role="alert" className="p-3 rounded-lg text-amber-900 border border-amber-300 text-sm font-semibold">
          Could not load radiology data from the server ({source.loadError}). Showing the offline copy, which may be out of date.
        </div>
      )}
      {actionError && (
        <div role="alert" className="p-3 rounded-lg text-rose-800 border border-rose-300 text-sm font-semibold flex items-start justify-between gap-3">
          <span>{actionError}</span>
          <button type="button" onClick={() => setActionError(null)} aria-label="Dismiss error" className="shrink-0 cursor-pointer">x</button>
        </div>
      )}
      <header className="flex flex-wrap items-center gap-3 border-b border-slate-200 pb-4">
        <h1 className="text-xl font-bold text-slate-900 flex items-center gap-2">
          <ImageIcon className="w-6 h-6 text-teal-700" aria-hidden="true" />
          {fr ? 'Liste de travail radiologie & imagerie' : 'Radiology & imaging worklist'}
        </h1>
        <span className="text-sm text-slate-700" data-testid="radiology-counts">
          {fr ? `${pendingCount} en attente de compte rendu · ${reportedCount} rendus` : `${pendingCount} awaiting report · ${reportedCount} reported`}
        </span>
      </header>
        <div className="space-y-4">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div>
              <h3 className="text-sm font-bold text-slate-900 dark:text-white uppercase tracking-wider">
                Diagnostic Radiology & Imaging Studies ({radiologyStudies.length})
              </h3>
              <span className="text-xs text-slate-500 font-mono">
                DICOM Study Registry & Radiologist Clinical Impressions
              </span>
            </div>
            <button
              onClick={() => {
                if (apiMode) setRadPatientId('');
                else if (patients.length > 0) setRadPatientId(patients[0].id);
                setIsRadiologyOrderOpen(true);
              }}
              className="px-3.5 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold flex items-center gap-1.5 self-start sm:self-auto cursor-pointer"
            >
              <Plus className="w-3.5 h-3.5" />
              <span>Order Imaging Study</span>
            </button>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {radiologyStudies.map((study) => {
              const pat = patients.find((p) => p.id === study.patientId);
              return (
                <div
                  key={study.id}
                  className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 space-y-4 flex flex-col justify-between"
                >
                  <div className="space-y-4">
                    <div className="flex items-center justify-between">
                      <span className="text-xs font-mono font-bold text-teal-700 dark:text-teal-300 uppercase">
                        {study.id}
                      </span>
                      <span
                        className={`text-xs font-bold uppercase ${
                          study.status === 'completed'
                            ? 'text-emerald-600 dark:text-emerald-400'
                            : 'text-amber-600 dark:text-amber-400'
                        }`}
                      >
                        {study.status}
                      </span>
                    </div>

                    <div className="flex items-center gap-3">
                      <div className="w-14 h-14 rounded-xl bg-slate-900 flex items-center justify-center text-slate-400 border border-slate-800 overflow-hidden shrink-0">
                        {study.imageUrl ? (
                          <img
                            src={study.imageUrl}
                            alt={study.bodyPart}
                            className="w-full h-full object-cover"
                          />
                        ) : (
                          <ImageIcon className="w-7 h-7 opacity-40 text-white" />
                        )}
                      </div>
                      <div>
                        <h4 className="text-sm font-bold text-slate-900 dark:text-white uppercase tracking-tight">
                          {study.type.toUpperCase()} · {study.bodyPart}
                        </h4>
                        <p className="text-xs font-bold text-teal-700 dark:text-teal-400">
                          {pat?.fullName || study.patientName || 'Patient Record'} ({pat?.clinicNumber})
                        </p>
                        <span className="text-xs text-slate-400 font-mono">
                          Ordered: {new Date(study.orderedAt).toLocaleDateString()}
                        </span>
                      </div>
                    </div>

                    {study.findings && (
                      <div className="text-xs text-slate-600 dark:text-slate-300">
                        <strong className="text-slate-900 dark:text-white">
                          Findings:
                        </strong>{' '}
                        {study.findings}
                      </div>
                    )}

                    <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-200/80 dark:border-slate-800 text-xs text-slate-600 dark:text-slate-300">
                      <strong className="block text-slate-900 dark:text-white uppercase text-xs tracking-wider mb-1 font-bold">
                        Radiologist Clinical Impression:
                      </strong>
                      {study.interpretation ||
                        'Awaiting formal review by district radiologist.'}
                    </div>
                  </div>

                  <div className="pt-2 flex justify-end">
                    <button
                      onClick={() => {
                        setEditingRadStudy(study);
                        setRadFindings(study.findings || '');
                        setRadInterpretation(study.interpretation || '');
                      }}
                      className="px-3 py-1.5 rounded-xl border border-slate-200 dark:border-slate-700 hover:border-teal-600 text-xs font-semibold text-slate-700 dark:text-slate-200 transition-colors cursor-pointer"
                    >
                      {study.interpretation
                        ? 'Update Radiology Report'
                        : 'Record Radiology Report'}
                    </button>
                  </div>
                </div>
              );
            })}
          </div>

          {/* Order New Imaging Study Modal */}
          {isRadiologyOrderOpen && (
            <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50  p-4">
              <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-md w-full border border-slate-200 dark:border-slate-800 overflow-hidden">
                <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between bg-slate-50 dark:bg-slate-800/50">
                  <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                    Order Radiology / Ultrasound Study
                  </h3>
                  <button
                    onClick={() => setIsRadiologyOrderOpen(false)}
                    className="text-slate-400 hover:text-slate-600 cursor-pointer"
                  >
                    <X className="w-5 h-5" />
                  </button>
                </div>
                <form onSubmit={handleCreateRadiologyOrder} className="p-6 space-y-4">
                  <div>
                    <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                      Patient *
                    </label>
                    {apiMode ? (
                      <input
                        aria-label="Radiology patient ID"
                        value={radPatientId}
                        onChange={(e) => setRadPatientId(e.target.value)}
                        placeholder="Patient ID from the patient registry"
                        className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                      />
                    ) : (
                    <select
                      value={radPatientId}
                      onChange={(e) => setRadPatientId(e.target.value)}
                      className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                    >
                      {patients.map((p) => (
                        <option key={p.id} value={p.id}>
                          {p.fullName} ({p.clinicNumber})
                        </option>
                      ))}
                    </select>
                    )}
                  </div>
                  <div className="grid grid-cols-2 gap-3">
                    <div>
                      <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                        Modality
                      </label>
                      <select
                        value={radType}
                        onChange={(e) => setRadType(e.target.value as any)}
                        className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                      >
                        <option value="xray">X-Ray (Radiographie)</option>
                        <option value="ultrasound">Ultrasound (Échographie)</option>
                        <option value="ct">CT Scan (Scanner)</option>
                        <option value="mri">MRI (IRM)</option>
                      </select>
                    </div>
                    <div>
                      <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                        Anatomical Region *
                      </label>
                      <input
                        type="text"
                        value={radBodyPart}
                        onChange={(e) => setRadBodyPart(e.target.value)}
                        className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                        required
                      />
                    </div>
                  </div>
                  <div>
                    <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                      Initial Findings / Clinical Indication
                    </label>
                    <textarea
                      rows={2}
                      value={radFindings}
                      onChange={(e) => setRadFindings(e.target.value)}
                      placeholder="Enter clinical indication or preliminary findings..."
                      className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                    />
                  </div>
                  <div className="flex justify-end gap-2 pt-2">
                    <button
                      type="button"
                      onClick={() => setIsRadiologyOrderOpen(false)}
                      className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-semibold text-slate-600 dark:text-slate-300 cursor-pointer"
                    >
                      Cancel
                    </button>
                    <button
                      type="submit"
                      disabled={busy}
                      className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold cursor-pointer"
                    >
                      {busy ? (fr ? "En cours…" : "Working…") : "Submit Imaging Order"}
                    </button>
                  </div>
                </form>
              </div>
            </div>
          )}

          {/* Update Radiology Report Modal */}
          {editingRadStudy && (
            <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50  p-4">
              <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-md w-full border border-slate-200 dark:border-slate-800 overflow-hidden">
                <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between bg-slate-50 dark:bg-slate-800/50">
                  <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                    Radiologist Report · {editingRadStudy.id}
                  </h3>
                  <button
                    onClick={() => setEditingRadStudy(null)}
                    className="text-slate-400 hover:text-slate-600 cursor-pointer"
                  >
                    <X className="w-5 h-5" />
                  </button>
                </div>
                <form onSubmit={handleSaveRadiologyReport} className="p-6 space-y-4">
                  <div>
                    <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                      Radiological Findings *
                    </label>
                    <textarea
                      rows={3}
                      value={radFindings}
                      onChange={(e) => setRadFindings(e.target.value)}
                      className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                      required
                    />
                  </div>
                  <div>
                    <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 mb-1">
                      Formal Clinical Impression *
                    </label>
                    <textarea
                      rows={2}
                      value={radInterpretation}
                      onChange={(e) => setRadInterpretation(e.target.value)}
                      className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs text-slate-900 dark:text-white"
                      required
                    />
                  </div>
                  <div className="flex justify-end gap-2 pt-2">
                    <button
                      type="button"
                      onClick={() => setEditingRadStudy(null)}
                      className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-semibold text-slate-600 dark:text-slate-300 cursor-pointer"
                    >
                      Cancel
                    </button>
                    <button
                      type="submit"
                      disabled={busy}
                      className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold cursor-pointer"
                    >
                      {busy ? (fr ? "En cours…" : "Working…") : "Verify & Save Report"}
                    </button>
                  </div>
                </form>
              </div>
            </div>
          )}
        </div>
    </div>
  );
};
