/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Trilingual Pharmacy Dosing Label
 * Opes Health Systems
 */

import React from 'react';
import { Printer, X, Pill, Sun, Sunset, Moon, HeartPulse } from 'lucide-react';
import { PrescribedItem, Language } from '../types/index.ts';

interface PharmacyLabelModalProps {
  prescription: PrescribedItem;
  patientName: string;
  clinicNumber: string;
  language: Language;
  onClose: () => void;
}

export const PharmacyLabelModal: React.FC<PharmacyLabelModalProps> = ({
  prescription,
  patientName,
  clinicNumber,
  language,
  onClose,
}) => {
  const handlePrint = () => {
    window.print();
  };

  const isTDS = prescription.frequency.includes('TDS') || prescription.frequency.includes('3 times') || prescription.frequency.includes('3 fois') || prescription.frequency.includes('3 veces');
  const isBD = prescription.frequency.includes('BD') || prescription.frequency.includes('2 times') || prescription.frequency.includes('2 fois') || prescription.frequency.includes('2 veces');
  const isOD = prescription.frequency.includes('OD') || prescription.frequency.includes('Once') || prescription.frequency.includes('1 fois') || prescription.frequency.includes('Una vez');

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-xs">
      <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-md w-full p-6 shadow-2xl border border-slate-200 dark:border-slate-800 space-y-5 print-card">
        {/* Modal Top Actions */}
        <div className="flex items-center justify-between pb-3 border-b border-slate-100 dark:border-slate-800 no-print">
          <div className="flex items-center gap-2">
            <Pill className="w-4 h-4 text-teal-600" />
            <h3 className="text-sm font-bold text-slate-900 dark:text-white">
              Pharmacy Packet Label
            </h3>
          </div>
          <div className="flex items-center gap-2">
            <button
              onClick={handlePrint}
              className="flex items-center gap-1 px-3 py-1.5 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold"
            >
              <Printer className="w-3.5 h-3.5" />
              <span>Print Label</span>
            </button>
            <button
              onClick={onClose}
              className="p-1 text-slate-400 hover:text-slate-600"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>

        {/* Printable Label (Fits standard 4x3 in adhesive medicine pouch) */}
        <div className="border-2 border-slate-800 dark:border-slate-200 rounded-xl p-4 bg-white dark:bg-slate-900 text-slate-900 dark:text-white space-y-3 font-sans">
          <div className="flex items-center justify-between border-b border-slate-300 pb-2">
            <div className="flex items-center gap-1.5">
              <HeartPulse className="w-4 h-4 text-teal-600" />
              <span className="font-bold text-xs uppercase tracking-tight">
                Mobileclinic · Opes Health
              </span>
            </div>
            <span className="font-mono text-[10px] text-slate-500">
              {new Date().toLocaleDateString()}
            </span>
          </div>

          <div>
            <div className="text-[11px] text-slate-500">Patient:</div>
            <div className="font-bold text-sm">{patientName} ({clinicNumber})</div>
          </div>

          <div className="bg-slate-50 dark:bg-slate-800 p-2.5 rounded-lg border border-slate-200 dark:border-slate-700">
            <div className="font-bold text-base text-teal-700 dark:text-teal-300">
              {prescription.medicationName}
            </div>
            <div className="text-xs text-slate-600 dark:text-slate-300 mt-0.5 font-medium">
              Dose: <strong>{prescription.dosage}</strong> · Qty: <strong>{prescription.quantityDispensed}</strong>
            </div>
          </div>

          {/* Visual Daily Dosing Schedule */}
          <div>
            <div className="text-[10px] uppercase font-bold text-slate-500 mb-1">
              Daily Dosing Schedule:
            </div>
            <div className="grid grid-cols-3 gap-1.5 text-center text-xs">
              <div className={`p-1.5 rounded-md border ${isOD || isBD || isTDS ? 'bg-amber-50 border-amber-300 font-bold' : 'bg-slate-50 border-slate-200 text-slate-400'}`}>
                <Sun className="w-3.5 h-3.5 text-amber-500 mx-auto" />
                <span className="text-[10px] block mt-0.5">Morning</span>
                <span className="text-xs font-mono">{isOD || isBD || isTDS ? '1 tab' : '—'}</span>
              </div>
              <div className={`p-1.5 rounded-md border ${isTDS ? 'bg-orange-50 border-orange-300 font-bold' : 'bg-slate-50 border-slate-200 text-slate-400'}`}>
                <Sunset className="w-3.5 h-3.5 text-orange-500 mx-auto" />
                <span className="text-[10px] block mt-0.5">Midday</span>
                <span className="text-xs font-mono">{isTDS ? '1 tab' : '—'}</span>
              </div>
              <div className={`p-1.5 rounded-md border ${isBD || isTDS ? 'bg-indigo-50 border-indigo-300 font-bold' : 'bg-slate-50 border-slate-200 text-slate-400'}`}>
                <Moon className="w-3.5 h-3.5 text-indigo-400 mx-auto" />
                <span className="text-[10px] block mt-0.5">Night</span>
                <span className="text-xs font-mono">{isBD || isTDS ? '1 tab' : '—'}</span>
              </div>
            </div>
          </div>

          <div className="text-xs text-slate-700 dark:text-slate-300 border-t border-slate-200 pt-2 italic">
            Instruction: {prescription.instructions}
          </div>

          <div className="text-[9px] text-center text-slate-400 pt-1 border-t border-slate-100">
            Keep out of reach of children · Store in a cool, dry place
          </div>
        </div>

        <div className="flex justify-end pt-2 no-print">
          <button
            onClick={onClose}
            className="px-4 py-1.5 text-xs text-slate-600 hover:bg-slate-100 rounded-lg"
          >
            Close
          </button>
        </div>
      </div>
    </div>
  );
};
