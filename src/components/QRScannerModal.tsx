/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic QR Code Scanner & Quick Loader Modal
 * Opes Health Systems
 */

import React, { useState, useRef, useEffect } from 'react';
import { QrCode, Camera, ScanLine, X, Search, CheckCircle2, User, ArrowRight } from 'lucide-react';
import { Patient } from '../types/index.ts';
import { usePatientPickerSource, searchPatientList } from '../api/patientDataSource';
import { offlineDb } from '../db/offlineSqlEngine.ts';

interface QRScannerModalProps {
  onPatientLoaded: (patientId: string) => void;
  onClose: () => void;
}

export const QRScannerModal: React.FC<QRScannerModalProps> = ({
  onPatientLoaded,
  onClose,
}) => {
  const [manualCode, setManualCode] = useState('');
  const [scanStatus, setScanStatus] = useState<string | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  const pickerSource = usePatientPickerSource();
  const patients = pickerSource.patients ?? offlineDb.getPatients();

  useEffect(() => {
    // Focus scan input so handheld QR laser/camera scanners capture immediately
    inputRef.current?.focus();
  }, []);

  const handleProcessCode = (rawCode: string) => {
    const trimmed = rawCode.trim();
    if (!trimmed) return;

    let targetClinicNumber = trimmed;
    let targetPatientId = trimmed;

    // Try parsing if payload is JSON
    try {
      if (trimmed.startsWith('{') && trimmed.endsWith('}')) {
        const parsed = JSON.parse(trimmed);
        if (parsed.id) targetPatientId = parsed.id;
        if (parsed.clinicNumber) targetClinicNumber = parsed.clinicNumber;
      }
    } catch (e) {
      // not JSON, use raw text
    }

    // Match patient
    const matched = patients.find(
      (p) =>
        p.id === targetPatientId ||
        p.clinicNumber.toLowerCase() === targetClinicNumber.toLowerCase() ||
        p.fullName.toLowerCase().includes(trimmed.toLowerCase())
    );

    if (matched) {
      setScanStatus(`Scanned: ${matched.fullName} (${matched.clinicNumber})`);
      setTimeout(() => {
        onPatientLoaded(matched.id);
        onClose();
      }, 700);
    } else {
      setScanStatus('QR code did not match any registered patient.');
    }
  };

  const handleFormSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    handleProcessCode(manualCode);
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-xs">
      <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-md w-full p-6 shadow-2xl border border-slate-200 dark:border-slate-800 space-y-5">
        <div className="flex items-center justify-between pb-3 border-b border-slate-100 dark:border-slate-800">
          <div className="flex items-center gap-2">
            <ScanLine className="w-5 h-5 text-teal-600" />
            <h3 className="text-base font-bold text-slate-900 dark:text-white">
              Scan Patient QR Health Pass
            </h3>
          </div>
          <button
            onClick={onClose}
            className="p-1 text-slate-400 hover:text-slate-600 dark:hover:text-slate-200"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Scanner Viewfinder Simulation */}
        <div className="relative bg-slate-950 rounded-xl overflow-hidden h-44 flex flex-col items-center justify-center text-center p-4 border border-slate-800">
          {/* Target Reticle */}
          <div className="w-32 h-32 border-2 border-teal-400 rounded-lg relative flex items-center justify-center">
            <div className="absolute top-0 left-0 w-3 h-3 border-t-2 border-l-2 border-teal-400" />
            <div className="absolute top-0 right-0 w-3 h-3 border-t-2 border-r-2 border-teal-400" />
            <div className="absolute bottom-0 left-0 w-3 h-3 border-b-2 border-l-2 border-teal-400" />
            <div className="absolute bottom-0 right-0 w-3 h-3 border-b-2 border-r-2 border-teal-400" />
            <div className="w-full h-0.5 bg-teal-400" />
          </div>

          <span className="text-[11px] text-teal-300 font-mono mt-2">
            Optical Scanner Ready · Aim at Patient Pass
          </span>
        </div>

        {/* Fast Scanner Input (Supports laser scanner gun or manual entry) */}
        <form onSubmit={handleFormSubmit} className="space-y-2">
          <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300">
            Scanner Gun Buffer / Paste Code:
          </label>
          <div className="flex gap-2">
            <input
              ref={inputRef}
              type="text"
              value={manualCode}
              onChange={(e) => setManualCode(e.target.value)}
              placeholder="e.g. MC-2026-081 or scan with laser gun"
              className="flex-1 px-3 py-2 text-xs rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white font-mono focus:outline-none focus:ring-2 focus:ring-teal-500"
            />
            <button
              type="submit"
              className="px-4 py-2 bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold rounded-lg shadow-xs transition-colors shrink-0"
            >
              Load
            </button>
          </div>
        </form>

        {scanStatus && (
          <div
            className={`p-2.5 rounded-lg text-xs font-medium text-center ${
              scanStatus.includes('Scanned:')
                ? 'bg-teal-50 text-teal-800 dark:bg-teal-950 dark:text-teal-200 border border-teal-200'
                : 'bg-rose-50 text-rose-800 dark:bg-rose-950 dark:text-rose-200 border border-rose-200'
            }`}
          >
            {scanStatus}
          </div>
        )}

        {/* Quick Simulation One-Click Passes */}
        <div className="pt-2 border-t border-slate-100 dark:border-slate-800 space-y-2">
          <div className="text-[11px] font-semibold text-slate-500">
            Quick-Scan Demo Patient Badges:
          </div>
          <div className="grid grid-cols-2 gap-2">
            {patients.slice(0, 4).map((p) => (
              <button
                key={p.id}
                type="button"
                onClick={() => handleProcessCode(p.clinicNumber)}
                className="p-2 rounded-lg border border-slate-200 dark:border-slate-800 hover:border-teal-500 text-left bg-slate-50 dark:bg-slate-800/40 transition-colors"
              >
                <div className="font-semibold text-xs text-slate-900 dark:text-white truncate">
                  {p.fullName}
                </div>
                <div className="text-[10px] font-mono text-teal-600 dark:text-teal-400">
                  {p.clinicNumber}
                </div>
              </button>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
};
