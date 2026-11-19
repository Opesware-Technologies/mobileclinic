/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Printable Clinical Discharge Slip
 * Opes Health Systems
 */

import React from 'react';
import { QRCodeSVG } from 'qrcode.react';
import { Printer, HeartPulse, X, CheckCircle, Calendar, Pill } from 'lucide-react';
import { ClinicalEncounter, Language } from '../types/index.ts';
import { translations } from '../i18n/translations.ts';

interface EncounterSlipModalProps {
  encounter: ClinicalEncounter;
  language: Language;
  onClose: () => void;
}

export const EncounterSlipModal: React.FC<EncounterSlipModalProps> = ({
  encounter,
  language,
  onClose,
}) => {
  const t = translations[language];

  const handlePrint = () => {
    window.print();
  };

  const qrPayload = JSON.stringify({
    app: 'mobileclinic',
    id: encounter.patientId,
    clinicNumber: encounter.clinicNumber,
    name: encounter.patientName,
  });

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-xs overflow-y-auto">
      <div className="bg-white rounded-2xl max-w-2xl w-full p-6 sm:p-8 shadow-sm border border-slate-200 my-8 space-y-6 print-card">
        {/* Top Actions (hidden during print) */}
        <div className="flex items-center justify-between pb-4 border-b border-slate-100 no-print">
          <div className="flex items-center gap-2">
            <Printer className="w-5 h-5 text-teal-600" />
            <h3 className="text-base font-bold text-slate-900">
              Clinical Encounter & Discharge Slip
            </h3>
          </div>
          <div className="flex items-center gap-2">
            <button
              onClick={handlePrint}
              className="flex items-center gap-1.5 px-4 py-1.5 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold shadow-xs transition-colors"
            >
              <Printer className="w-4 h-4" />
              <span>{t.printSlip}</span>
            </button>
            <button
              onClick={onClose}
              className="p-1.5 text-slate-400 hover:text-slate-600 rounded-lg"
            >
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        {/* Printable Official Clinical Header */}
        <div className="border-b border-slate-200 pb-4 flex items-center justify-between">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-teal-600 text-white flex items-center justify-center font-bold">
              <HeartPulse className="w-6 h-6" />
            </div>
            <div>
              <h2 className="text-lg font-bold text-slate-900">
                Medicabria Health Slip
              </h2>
              <span className="text-xs text-slate-500 block">
                Opes Health Systems · Mobile Medical Van Unit #MC-04
              </span>
            </div>
          </div>
          <div className="flex items-center gap-3">
            <div className="text-right">
              <span className="text-xs font-mono font-bold text-slate-900 block">
                {encounter.clinicNumber}
              </span>
              <span className="text-xs text-slate-500 block font-mono">
                Date: {encounter.date}
              </span>
              <span className="text-xs text-teal-600 block font-medium">
                Scan for Triage
              </span>
            </div>
            <div className="p-1.5 bg-white border border-slate-200 rounded-lg shadow-2xs shrink-0">
              <QRCodeSVG value={qrPayload} size={54} level="M" />
            </div>
          </div>
        </div>

        {/* Patient Demographics */}
        <div className="bg-slate-50 p-4 rounded-xl border border-slate-100 grid grid-cols-2 sm:grid-cols-3 gap-3 text-xs">
          <div>
            <span className="text-slate-500 block font-medium">Patient Name:</span>
            <span className="font-bold text-slate-900 text-sm">
              {encounter.patientName}
            </span>
          </div>
          <div>
            <span className="text-slate-500 block font-medium">Clinician:</span>
            <span className="font-semibold text-slate-900">
              {encounter.clinicianName} ({encounter.clinicianRole})
            </span>
          </div>
          <div>
            <span className="text-slate-500 block font-medium">Chief Complaint:</span>
            <span className="font-semibold text-slate-900">
              {encounter.chiefComplaint}
            </span>
          </div>
        </div>

        {/* Vitals Summary */}
        <div className="border border-slate-200 rounded-xl p-3.5 space-y-1.5 text-xs">
          <span className="font-bold text-slate-900 block uppercase tracking-wider text-xs">
            Triage Vital Signs
          </span>
          <div className="flex flex-wrap gap-4 font-mono tabular-nums text-slate-700 text-xs">
            {encounter.vitals.systolicBp && encounter.vitals.diastolicBp && (
              <span>BP: <strong>{encounter.vitals.systolicBp}/{encounter.vitals.diastolicBp}</strong> mmHg</span>
            )}
            {encounter.vitals.heartRate && (
              <span>HR: <strong>{encounter.vitals.heartRate}</strong> bpm</span>
            )}
            {encounter.vitals.temperatureC && (
              <span>Temp: <strong>{encounter.vitals.temperatureC}°C</strong></span>
            )}
            {encounter.vitals.spO2Percent && (
              <span>SpO2: <strong>{encounter.vitals.spO2Percent}%</strong></span>
            )}
            {encounter.vitals.bloodGlucoseMgDl && (
              <span>Glucose: <strong>{encounter.vitals.bloodGlucoseMgDl}</strong> mg/dL</span>
            )}
          </div>
        </div>

        {/* Diagnosis & Exam Findings */}
        <div className="space-y-2 text-xs">
          <div className="flex items-center gap-2">
            <span className="font-bold text-slate-700">
              Primary Diagnosis:
            </span>
            <span className="font-bold text-teal-700 text-sm">
              {encounter.primaryDiagnosis}
            </span>
          </div>
          {encounter.secondaryDiagnosis && (
            <div className="text-slate-600">
              <span>Secondary Diagnosis: </span>
              <strong>{encounter.secondaryDiagnosis}</strong>
            </div>
          )}
          {encounter.examinationNotes && (
            <div className="text-slate-600 bg-slate-50 p-2.5 rounded-lg border border-slate-100">
              <span className="font-semibold block mb-0.5 text-slate-700">Clinical Exam Notes:</span>
              <span>{encounter.examinationNotes}</span>
            </div>
          )}
        </div>

        {/* Lab Tests */}
        {encounter.labTests.length > 0 && (
          <div className="space-y-2 text-xs">
            <span className="font-bold text-slate-900 block uppercase tracking-wider text-xs">
              Point-of-Care Laboratory Results
            </span>
            <div className="divide-y divide-slate-100 border border-slate-200 rounded-xl overflow-hidden">
              {encounter.labTests.map((lt) => (
                <div key={lt.id} className="px-3.5 py-2 flex items-center justify-between">
                  <span className="font-semibold text-slate-900">{lt.testName}</span>
                  <span className="font-mono font-bold text-teal-600">{lt.result}</span>
                </div>
              ))}
            </div>
          </div>
        )}

        {/* Prescriptions & Dosing */}
        <div className="space-y-2 text-xs">
          <span className="font-bold text-slate-900 block uppercase tracking-wider text-xs">
            Dispensed Medications & Patient Instructions
          </span>
          <div className="border border-slate-200 rounded-xl overflow-hidden divide-y divide-slate-100">
            {encounter.prescriptions.map((p, idx) => (
              <div key={idx} className="p-3 bg-white">
                <div className="flex items-center justify-between">
                  <span className="font-bold text-slate-900 text-sm">
                    {p.medicationName} — <span className="font-normal">{p.dosage}</span>
                  </span>
                  <span className="font-mono text-xs font-semibold text-teal-600">
                    Qty: {p.quantityDispensed}
                  </span>
                </div>
                <div className="text-slate-500 text-xs mt-1">
                  <span>{p.frequency}</span>
                  <span className="mx-1.5">·</span>
                  <span>{p.durationDays} days</span>
                  <span className="mx-1.5">·</span>
                  <span className="italic text-slate-700 font-medium">{p.instructions}</span>
                </div>
              </div>
            ))}
          </div>
        </div>

        {/* Follow-Up Revisit Schedule */}
        {encounter.followUpRequired && encounter.followUpDate && (
          <div className="bg-teal-50 p-3.5 rounded-xl border border-teal-100 text-xs space-y-1">
            <span className="font-bold text-teal-950 block">
              Scheduled Revisit / Follow-Up:
            </span>
            <div className="text-teal-800">
              Return date: <strong className="font-mono">{encounter.followUpDate}</strong>
              {encounter.followUpReason && (
                <span> — Reason: {encounter.followUpReason}</span>
              )}
            </div>
          </div>
        )}

        {/* Clinician Signature Line */}
        <div className="pt-6 border-t border-slate-200 flex items-center justify-between text-xs text-slate-500">
          <div>
            <span className="block font-semibold text-slate-800">
              Examining Clinician:
            </span>
            <div className="mt-3 pt-1 border-t border-dashed border-slate-400 w-44 font-mono font-medium">
              {encounter.clinicianName}
            </div>
          </div>
          <div className="text-right">
            <span className="text-xs text-slate-400 font-mono">
              Opes Health Systems Mobile Medical Network
            </span>
          </div>
        </div>

        {/* Footer Close Button (hidden during print) */}
        <div className="pt-3 border-t border-slate-100 flex justify-end no-print">
          <button
            onClick={onClose}
            className="px-5 py-2 rounded-xl bg-slate-900 text-white font-semibold text-xs shadow-xs"
          >
            {t.close}
          </button>
        </div>
      </div>
    </div>
  );
};
