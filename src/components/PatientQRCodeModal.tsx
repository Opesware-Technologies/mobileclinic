/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Patient QR Health Pass Modal
 * Opes Health Systems
 */

import React from 'react';
import { QRCodeSVG } from 'qrcode.react';
import { QrCode, Printer, X, HeartPulse, User, MapPin } from 'lucide-react';
import { Patient, Language } from '../types/index.ts';

interface PatientQRCodeModalProps {
  patient: Patient;
  language?: Language;
  onClose: () => void;
}

export const PatientQRCodeModal: React.FC<PatientQRCodeModalProps> = ({
  patient,
  onClose,
}) => {
  const qrPayload = JSON.stringify({
    app: 'mobileclinic',
    id: patient.id,
    clinicNumber: patient.clinicNumber,
    name: patient.fullName,
    village: patient.village,
  });

  const handlePrint = () => {
    window.print();
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-xs">
      <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-sm w-full p-6 shadow-2xl border border-slate-200 dark:border-slate-800 space-y-5 print-card">
        {/* Header (hidden during print) */}
        <div className="flex items-center justify-between pb-3 border-b border-slate-100 dark:border-slate-800 no-print">
          <div className="flex items-center gap-2">
            <QrCode className="w-4 h-4 text-teal-600" />
            <h3 className="text-sm font-bold text-slate-900 dark:text-white">
              Patient QR Health Pass
            </h3>
          </div>
          <div className="flex items-center gap-2">
            <button
              onClick={handlePrint}
              className="flex items-center gap-1 px-3 py-1.5 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold"
            >
              <Printer className="w-3.5 h-3.5" />
              <span>Print Pass</span>
            </button>
            <button
              onClick={onClose}
              className="p-1 text-slate-400 hover:text-slate-600 dark:hover:text-slate-200"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>

        {/* Printable Health Pass Badge */}
        <div className="border-2 border-slate-800 dark:border-slate-300 rounded-2xl p-5 bg-white text-slate-900 space-y-4 text-center font-sans">
          <div className="flex items-center justify-between border-b border-slate-200 pb-2">
            <div className="flex items-center gap-1.5">
              <HeartPulse className="w-4 h-4 text-teal-600" />
              <span className="font-bold text-xs uppercase tracking-tight text-slate-900">
                Mobileclinic Pass
              </span>
            </div>
            <span className="text-[10px] text-slate-500 font-mono">
              Opes Health Systems
            </span>
          </div>

          <div>
            <div className="text-lg font-bold text-slate-900 leading-tight">
              {patient.fullName}
            </div>
            <div className="text-xs text-slate-600 font-mono mt-0.5">
              {patient.clinicNumber}
            </div>
            <div className="text-[11px] text-slate-500 mt-1">
              <span>{patient.age} yrs, {patient.gender}</span>
              <span className="mx-1.5">·</span>
              <span>{patient.village}</span>
            </div>
          </div>

          {/* QR Code Container */}
          <div className="p-3 bg-white border border-slate-200 rounded-xl inline-block shadow-xs">
            <QRCodeSVG
              value={qrPayload}
              size={180}
              level="H"
              includeMargin={true}
              bgColor="#ffffff"
              fgColor="#0f172a"
            />
          </div>

          <div className="text-[10px] text-slate-500 leading-tight">
            Scan at mobile clinic triage desk to immediately pull medical records and vitals history.
          </div>
        </div>

        <div className="flex justify-end pt-2 no-print">
          <button
            onClick={onClose}
            className="px-4 py-1.5 text-xs font-semibold text-slate-600 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800 rounded-lg"
          >
            Close
          </button>
        </div>
      </div>
    </div>
  );
};
