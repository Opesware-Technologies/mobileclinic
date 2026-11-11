/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Patient History PDF & Comprehensive Medical Summary
 * Developed by Opes Health Systems
 */

import React, { useRef } from 'react';
import { QRCodeSVG } from 'qrcode.react';
import {
  Printer,
  Download,
  X,
  FileText,
  HeartPulse,
  Activity,
  Calendar,
  User,
  MapPin,
  Phone,
  ShieldAlert,
  Pill,
  TestTube2,
  Stethoscope,
  CheckCircle2,
  Clock,
  Sparkles,
} from 'lucide-react';
import {
  Patient,
  ClinicalEncounter,
  FollowUpRecord,
  Language,
} from '../types/index.ts';
import { translations } from '../i18n/translations.ts';

interface PatientHistoryPdfModalProps {
  patient: Patient;
  encounters: ClinicalEncounter[];
  followUps: FollowUpRecord[];
  language: Language;
  onClose: () => void;
}

export const PatientHistoryPdfModal: React.FC<PatientHistoryPdfModalProps> = ({
  patient,
  encounters,
  followUps,
  language,
  onClose,
}) => {
  const t = translations[language];
  const printContentRef = useRef<HTMLDivElement>(null);

  // Filter and sort encounters chronologically (most recent first)
  const patientEncounters = encounters
    .filter((e) => e.patientId === patient.id)
    .sort((a, b) => new Date(b.date).getTime() - new Date(a.date).getTime());

  // Filter patient follow-ups
  const patientFollowUps = followUps.filter((f) => f.patientId === patient.id);

  // Trigger browser native print (which provides direct "Save to PDF" or physical printing)
  const handlePrint = () => {
    try {
      window.print();
    } catch (err) {
      console.warn('Native window.print failed or was blocked by sandbox, offering file download fallback.', err);
      handleDownloadHtmlDoc();
    }
  };

  // Generate a standalone, fully self-contained HTML/PDF-ready document export
  const handleDownloadHtmlDoc = () => {
    const todayStr = new Date().toISOString().split('T')[0];
    const fileName = `${patient.clinicNumber}_${patient.fullName.replace(/\s+/g, '_')}_Encounter_Summary.html`;

    const htmlContent = `<!DOCTYPE html>
<html lang="${language}">
<head>
  <meta charset="UTF-8">
  <title>${patient.fullName} — Encounter History Summary (${patient.clinicNumber})</title>
  <style>
    @page { size: A4; margin: 15mm; }
    body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif; color: #0f172a; line-height: 1.45; font-size: 11pt; margin: 0; padding: 20px; background: #fff; }
    .header { display: flex; justify-content: space-between; align-items: center; border-bottom: 2px solid #0d9488; padding-bottom: 12px; margin-bottom: 16px; }
    .title { font-size: 18pt; font-weight: 800; color: #0f172a; margin: 0; }
    .subtitle { font-size: 9.5pt; color: #64748b; margin-top: 2px; }
    .badge { display: inline-block; padding: 2px 8px; border-radius: 4px; font-size: 8.5pt; font-family: monospace; background: #f1f5f9; color: #334155; }
    .demographics-grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 10px; background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 8px; padding: 12px; margin-bottom: 16px; font-size: 9.5pt; }
    .section-title { font-size: 11pt; font-weight: 700; text-transform: uppercase; letter-spacing: 0.5px; color: #0f172a; border-bottom: 1px solid #cbd5e1; padding-bottom: 4px; margin: 18px 0 10px 0; }
    table { width: 100%; border-collapse: collapse; margin-bottom: 16px; font-size: 9pt; }
    th { background: #f1f5f9; text-align: left; padding: 6px 8px; border: 1px solid #cbd5e1; font-weight: 600; }
    td { padding: 6px 8px; border: 1px solid #e2e8f0; }
    .encounter-card { border: 1px solid #cbd5e1; border-radius: 8px; padding: 12px; margin-bottom: 14px; page-break-inside: avoid; background: #fff; }
    .encounter-header { display: flex; justify-content: space-between; border-bottom: 1px solid #e2e8f0; padding-bottom: 6px; margin-bottom: 8px; }
    .diagnosis { font-size: 11pt; font-weight: 700; color: #0d9488; }
    .vitals-strip { background: #f8fafc; padding: 6px 10px; border-radius: 6px; font-family: monospace; font-size: 8.5pt; margin: 6px 0; }
    .rx-box { background: #f0fdfa; border-left: 3px solid #0d9488; padding: 6px 10px; margin-top: 6px; font-size: 8.5pt; }
    .signature-area { margin-top: 30px; display: flex; justify-content: space-between; border-top: 1px dashed #94a3b8; padding-top: 12px; font-size: 9pt; color: #475569; page-break-inside: avoid; }
    @media print {
      body { padding: 0; }
      .no-print { display: none !important; }
    }
  </style>
</head>
<body>
  <div class="header">
    <div>
      <h1 class="title">Mobileclinic Longitudinal Clinical Summary</h1>
      <div class="subtitle">Opes Health Systems · Mobile Medical Outreach Unit #MC-04</div>
      <div class="subtitle">Official Patient Encounter History & Field Record · Date: ${todayStr}</div>
    </div>
    <div style="text-align: right; font-family: monospace;">
      <div style="font-weight: bold; font-size: 12pt;">${patient.clinicNumber}</div>
      <div style="font-size: 8.5pt; color: #64748b;">DOB / Age: ${patient.age} yrs (${patient.gender})</div>
    </div>
  </div>

  <div class="demographics-grid">
    <div><strong>Patient Name:</strong> ${patient.fullName}</div>
    <div><strong>Clinic ID:</strong> ${patient.clinicNumber}</div>
    <div><strong>Community:</strong> ${patient.village}</div>
    <div><strong>Phone:</strong> ${patient.phone}</div>
    <div><strong>Emergency Contact:</strong> ${patient.emergencyContact || 'None on file'}</div>
    <div><strong>Registered:</strong> ${patient.registeredAt}</div>
    <div><strong>Chronic Conditions:</strong> ${patient.chronicConditions.length > 0 ? patient.chronicConditions.join(', ') : 'None documented'}</div>
    <div><strong>Known Allergies:</strong> ${patient.knownAllergies.length > 0 ? patient.knownAllergies.join(', ') : 'No known drug allergies (NKDA)'}</div>
    <div><strong>Total Encounters:</strong> ${patientEncounters.length} visits recorded</div>
  </div>

  <div class="section-title">Clinical Encounter Records (${patientEncounters.length})</div>
  ${patientEncounters.length === 0 ? '<p style="color:#64748b; font-style:italic;">No clinical encounters recorded in offline SQLite database for this patient.</p>' : ''}
  ${patientEncounters.map((enc, idx) => `
    <div class="encounter-card">
      <div class="encounter-header">
        <div>
          <span class="diagnosis">#${patientEncounters.length - idx} · ${enc.primaryDiagnosis}</span>
          ${enc.secondaryDiagnosis ? `<span style="color:#64748b; font-size:9pt;"> (${enc.secondaryDiagnosis})</span>` : ''}
        </div>
        <div style="font-size: 8.5pt; color: #64748b; font-family: monospace;">
          Visit Date: <strong>${enc.date}</strong> · Clinician: ${enc.clinicianName} (${enc.clinicianRole})
        </div>
      </div>

      <div style="font-size: 9pt; margin: 4px 0;">
        <strong>Chief Complaint:</strong> ${enc.chiefComplaint}
      </div>
      <div style="font-size: 9pt; margin: 4px 0;">
        <strong>Clinical Examination Findings:</strong> ${enc.examinationNotes}
      </div>

      ${enc.vitals ? `
        <div class="vitals-strip">
          <strong>Vitals:</strong>
          ${enc.vitals.systolicBp && enc.vitals.diastolicBp ? `BP: ${enc.vitals.systolicBp}/${enc.vitals.diastolicBp} mmHg | ` : ''}
          ${enc.vitals.heartRate ? `HR: ${enc.vitals.heartRate} bpm | ` : ''}
          ${enc.vitals.temperatureC ? `Temp: ${enc.vitals.temperatureC}°C | ` : ''}
          ${enc.vitals.spO2Percent ? `SpO2: ${enc.vitals.spO2Percent}% | ` : ''}
          ${enc.vitals.bloodGlucoseMgDl ? `Glucose: ${enc.vitals.bloodGlucoseMgDl} mg/dL | ` : ''}
          ${enc.vitals.weightKg ? `Weight: ${enc.vitals.weightKg} kg` : ''}
        </div>
      ` : ''}

      ${enc.labTests && enc.labTests.length > 0 ? `
        <div style="margin-top: 6px; font-size: 8.5pt;">
          <strong>Point-of-Care Lab Tests:</strong>
          ${enc.labTests.map(lt => `<span>[${lt.testName}: <strong>${lt.result}</strong>] </span>`).join('')}
        </div>
      ` : ''}

      ${enc.prescriptions && enc.prescriptions.length > 0 ? `
        <div class="rx-box">
          <strong>Prescriptions Dispensed:</strong>
          <ul style="margin: 4px 0; padding-left: 18px;">
            ${enc.prescriptions.map(p => `
              <li><strong>${p.medicationName}</strong> (${p.dosage}, ${p.frequency}, ${p.durationDays} days) — Qty: ${p.quantityDispensed}. <em>${p.instructions}</em></li>
            `).join('')}
          </ul>
        </div>
      ` : ''}

      ${enc.followUpRequired && enc.followUpDate ? `
        <div style="margin-top: 6px; font-size: 8.5pt; color: #0d9488;">
          <strong>Scheduled Revisit:</strong> ${enc.followUpDate} — ${enc.followUpReason || 'Routine clinical monitoring'}
        </div>
      ` : ''}
    </div>
  `).join('')}

  <div class="signature-area">
    <div>
      <div>Attending Medical Officer: __________________________</div>
      <div style="font-size: 8pt; color: #64748b; margin-top: 4px;">Opes Health Systems Mobile Medical Service</div>
    </div>
    <div style="text-align: right;">
      <div>Verification Stamp & Signature: __________________________</div>
      <div style="font-size: 8pt; color: #64748b; margin-top: 4px;">Edge Relational SQLite Database Verification</div>
    </div>
  </div>
</body>
</html>`;

    const blob = new Blob([htmlContent], { type: 'text/html;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = fileName;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  };

  const qrPayload = JSON.stringify({
    app: 'mobileclinic',
    id: patient.id,
    clinicNumber: patient.clinicNumber,
    name: patient.fullName,
    type: 'encounter_history_summary',
  });

  const todayStr = new Date().toISOString().split('T')[0];

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-2 sm:p-4 bg-black/65 backdrop-blur-xs overflow-y-auto">
      <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-4xl w-full my-4 shadow-2xl border border-slate-200 dark:border-slate-800 flex flex-col max-h-[94vh] print-document-container">
        {/* Modal Top Control Bar (Never Printed) */}
        <div className="no-print p-4 sm:px-6 sm:py-3.5 border-b border-slate-200 dark:border-slate-800 flex flex-wrap items-center justify-between gap-3 bg-slate-50 dark:bg-slate-900/90 rounded-t-2xl">
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-xl bg-teal-600 text-white flex items-center justify-center font-bold shadow-xs">
              <FileText className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-sm sm:text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <span>{patient.fullName} — Encounter History PDF Summary</span>
                <span className="text-[11px] font-mono font-semibold px-2 py-0.5 rounded bg-teal-50 dark:bg-teal-950 text-teal-700 dark:text-teal-300 border border-teal-200 dark:border-teal-800">
                  {patient.clinicNumber}
                </span>
              </h3>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                Formatted longitudinal medical report ready for printing, PDF export, or patient transfer
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={handlePrint}
              className="flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold shadow-xs transition-colors cursor-pointer"
            >
              <Printer className="w-4 h-4" />
              <span>Print / Save as PDF</span>
            </button>

            <button
              type="button"
              onClick={handleDownloadHtmlDoc}
              className="flex items-center gap-1.5 px-3 py-2 rounded-lg bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-700 text-xs font-medium shadow-2xs transition-colors cursor-pointer"
              title="Download standalone HTML/PDF document file"
            >
              <Download className="w-4 h-4 text-slate-500" />
              <span className="hidden sm:inline">Export File</span>
            </button>

            <button
              type="button"
              onClick={onClose}
              className="p-2 text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 rounded-lg hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer transition-colors"
              title="Close Preview"
            >
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        {/* Printable Document Body */}
        <div
          ref={printContentRef}
          className="flex-1 overflow-y-auto p-6 sm:p-8 space-y-6 text-slate-900 dark:text-slate-100 bg-white dark:bg-slate-950 print:p-0 print:m-0 print:text-black print:bg-white"
        >
          {/* Document Header */}
          <div className="border-b-2 border-teal-700 dark:border-teal-500 pb-4 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
            <div className="flex items-start gap-3.5">
              <div className="w-12 h-12 rounded-xl bg-teal-700 text-white flex items-center justify-center font-bold shrink-0 shadow-xs">
                <HeartPulse className="w-7 h-7" />
              </div>
              <div>
                <div className="flex items-center gap-2">
                  <h1 className="text-xl sm:text-2xl font-black tracking-tight text-slate-900 dark:text-white uppercase font-display">
                    Mobileclinic
                  </h1>
                  <span className="text-xs font-bold px-2 py-0.5 rounded bg-teal-100 dark:bg-teal-900/60 text-teal-800 dark:text-teal-200">
                    Opes Health Systems
                  </span>
                </div>
                <p className="text-xs text-slate-600 dark:text-slate-400 font-medium mt-0.5">
                  Mobile Medical Outreach Unit #MC-04 · Field Primary Care Network
                </p>
                <p className="text-[11px] text-slate-500 dark:text-slate-400">
                  Comprehensive Longitudinal Patient Encounter & Clinical History Summary
                </p>
              </div>
            </div>

            <div className="flex items-center gap-3 self-end sm:self-auto shrink-0">
              <div className="text-right">
                <div className="text-xs font-mono font-bold text-slate-900 dark:text-white">
                  {patient.clinicNumber}
                </div>
                <div className="text-[11px] font-mono text-slate-500 dark:text-slate-400">
                  Generated: {todayStr}
                </div>
                <div className="text-[10px] text-teal-600 dark:text-teal-400 font-medium">
                  Verified Local SQLite Record
                </div>
              </div>
              <div className="p-1.5 bg-white border border-slate-200 rounded-lg shadow-2xs">
                <QRCodeSVG value={qrPayload} size={58} level="M" />
              </div>
            </div>
          </div>

          {/* Master Patient Demographics Card */}
          <div className="bg-slate-50 dark:bg-slate-900/60 p-4 sm:p-5 rounded-xl border border-slate-200 dark:border-slate-800 grid grid-cols-2 sm:grid-cols-4 gap-4 text-xs">
            <div>
              <span className="text-[11px] font-semibold text-slate-500 block mb-0.5">Full Name</span>
              <span className="text-sm font-bold text-slate-900 dark:text-white">{patient.fullName}</span>
            </div>
            <div>
              <span className="text-[11px] font-semibold text-slate-500 block mb-0.5">Age & Gender</span>
              <span className="text-sm font-semibold text-slate-900 dark:text-white">
                {patient.age} yrs · <span className="capitalize">{patient.gender}</span>
              </span>
            </div>
            <div>
              <span className="text-[11px] font-semibold text-slate-500 block mb-0.5">Village / Community</span>
              <span className="text-sm font-semibold text-slate-900 dark:text-white">{patient.village}</span>
            </div>
            <div>
              <span className="text-[11px] font-semibold text-slate-500 block mb-0.5">Primary Contact</span>
              <span className="text-sm font-mono font-semibold text-slate-900 dark:text-white">{patient.phone}</span>
            </div>

            <div>
              <span className="text-[11px] font-semibold text-slate-500 block mb-0.5">Emergency Contact</span>
              <span className="text-xs font-medium text-slate-700 dark:text-slate-300">
                {patient.emergencyContact || 'None on file'}
              </span>
            </div>
            <div>
              <span className="text-[11px] font-semibold text-slate-500 block mb-0.5">Registration Date</span>
              <span className="text-xs font-mono text-slate-700 dark:text-slate-300">{patient.registeredAt}</span>
            </div>
            <div>
              <span className="text-[11px] font-semibold text-slate-500 block mb-0.5">Chronic Conditions</span>
              <span className="text-xs font-medium text-slate-800 dark:text-slate-200">
                {patient.chronicConditions.length > 0 ? patient.chronicConditions.join(', ') : 'None documented'}
              </span>
            </div>
            <div>
              <span className="text-[11px] font-semibold text-slate-500 block mb-0.5">Drug Allergies</span>
              <span className={`text-xs font-medium ${patient.knownAllergies.length > 0 ? 'text-rose-600 dark:text-rose-400 font-bold' : 'text-slate-700 dark:text-slate-300'}`}>
                {patient.knownAllergies.length > 0 ? patient.knownAllergies.join(', ') : 'No known drug allergies (NKDA)'}
              </span>
            </div>
          </div>

          {/* Longitudinal Clinical Summary Statistics Strip */}
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 text-xs">
            <div className="p-3 bg-white dark:bg-slate-900 rounded-lg border border-slate-200 dark:border-slate-800 shadow-2xs">
              <span className="text-slate-500 block text-[11px]">Total Encounters</span>
              <span className="text-lg font-black text-slate-900 dark:text-white font-mono">
                {patientEncounters.length}
              </span>
              <span className="text-[10px] text-teal-600 dark:text-teal-400 block mt-0.5">Lifetime Mobile Visits</span>
            </div>
            <div className="p-3 bg-white dark:bg-slate-900 rounded-lg border border-slate-200 dark:border-slate-800 shadow-2xs">
              <span className="text-slate-500 block text-[11px]">First Visit Recorded</span>
              <span className="text-xs font-bold text-slate-900 dark:text-white font-mono block mt-1">
                {patientEncounters[patientEncounters.length - 1]?.date || 'N/A'}
              </span>
              <span className="text-[10px] text-slate-400 block">Initial Outreach Intake</span>
            </div>
            <div className="p-3 bg-white dark:bg-slate-900 rounded-lg border border-slate-200 dark:border-slate-800 shadow-2xs">
              <span className="text-slate-500 block text-[11px]">Latest Visit Recorded</span>
              <span className="text-xs font-bold text-slate-900 dark:text-white font-mono block mt-1">
                {patientEncounters[0]?.date || 'N/A'}
              </span>
              <span className="text-[10px] text-slate-400 block">Most Recent Encounter</span>
            </div>
            <div className="p-3 bg-white dark:bg-slate-900 rounded-lg border border-slate-200 dark:border-slate-800 shadow-2xs">
              <span className="text-slate-500 block text-[11px]">Scheduled Revisit</span>
              <span className="text-xs font-bold text-teal-700 dark:text-teal-400 font-mono block mt-1">
                {patientFollowUps.find((f) => f.status === 'pending')?.dueDate || (patientEncounters[0]?.followUpDate || 'None Scheduled')}
              </span>
              <span className="text-[10px] text-slate-400 block">Community Care Plan</span>
            </div>
          </div>

          {/* Longitudinal Vitals Comparison Table */}
          {patientEncounters.some((e) => e.vitals) && (
            <div className="space-y-2">
              <div className="flex items-center justify-between border-b border-slate-200 dark:border-slate-800 pb-1.5">
                <h3 className="text-xs font-bold uppercase tracking-wider text-slate-900 dark:text-white flex items-center gap-1.5">
                  <Activity className="w-3.5 h-3.5 text-teal-600" />
                  <span>Longitudinal Vitals Comparison Table</span>
                </h3>
                <span className="text-[11px] text-slate-400 font-mono">Chronological progression</span>
              </div>

              <div className="overflow-x-auto rounded-lg border border-slate-200 dark:border-slate-800">
                <table className="w-full text-left text-xs font-mono">
                  <thead className="bg-slate-100 dark:bg-slate-800/80 text-[11px] font-semibold text-slate-700 dark:text-slate-300">
                    <tr>
                      <th className="py-2 px-3">Date</th>
                      <th className="py-2 px-3">Clinician</th>
                      <th className="py-2 px-3">BP (mmHg)</th>
                      <th className="py-2 px-3">Heart Rate</th>
                      <th className="py-2 px-3">Temp (°C)</th>
                      <th className="py-2 px-3">SpO2</th>
                      <th className="py-2 px-3">Glucose</th>
                      <th className="py-2 px-3">Weight</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100 dark:divide-slate-800 bg-white dark:bg-slate-900">
                    {patientEncounters.map((enc) => (
                      <tr key={enc.id} className="hover:bg-slate-50 dark:hover:bg-slate-800/50">
                        <td className="py-2 px-3 font-bold text-slate-900 dark:text-white">{enc.date}</td>
                        <td className="py-2 px-3 text-slate-600 dark:text-slate-400 text-[11px]">{enc.clinicianName}</td>
                        <td className="py-2 px-3">
                          {enc.vitals?.systolicBp && enc.vitals?.diastolicBp ? (
                            <span className={enc.vitals.systolicBp >= 140 ? 'text-amber-600 font-bold' : ''}>
                              {enc.vitals.systolicBp}/{enc.vitals.diastolicBp}
                            </span>
                          ) : '—'}
                        </td>
                        <td className="py-2 px-3">{enc.vitals?.heartRate ? `${enc.vitals.heartRate} bpm` : '—'}</td>
                        <td className="py-2 px-3">
                          {enc.vitals?.temperatureC ? (
                            <span className={enc.vitals.temperatureC >= 38 ? 'text-rose-600 font-bold' : ''}>
                              {enc.vitals.temperatureC}°C
                            </span>
                          ) : '—'}
                        </td>
                        <td className="py-2 px-3">{enc.vitals?.spO2Percent ? `${enc.vitals.spO2Percent}%` : '—'}</td>
                        <td className="py-2 px-3">{enc.vitals?.bloodGlucoseMgDl ? `${enc.vitals.bloodGlucoseMgDl} mg/dL` : '—'}</td>
                        <td className="py-2 px-3">{enc.vitals?.weightKg ? `${enc.vitals.weightKg} kg` : '—'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}

          {/* Chronological Encounter Detail Cards */}
          <div className="space-y-4">
            <div className="flex items-center justify-between border-b border-slate-200 dark:border-slate-800 pb-1.5">
              <h3 className="text-xs font-bold uppercase tracking-wider text-slate-900 dark:text-white flex items-center gap-1.5">
                <Stethoscope className="w-3.5 h-3.5 text-teal-600" />
                <span>Detailed Clinical Encounters Log ({patientEncounters.length})</span>
              </h3>
              <span className="text-[11px] text-slate-400 font-mono">Sorted most recent first</span>
            </div>

            {patientEncounters.length === 0 ? (
              <div className="text-center py-8 border border-dashed border-slate-300 dark:border-slate-700 rounded-xl p-6 text-slate-500">
                <p className="text-xs font-medium">No clinical encounters recorded for this patient yet.</p>
                <p className="text-[11px] text-slate-400 mt-1">Patient registered in Mobileclinic SQLite database on {patient.registeredAt}.</p>
              </div>
            ) : (
              patientEncounters.map((enc, index) => {
                const encounterIndex = patientEncounters.length - index;
                return (
                  <div
                    key={enc.id}
                    className="p-5 rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 shadow-2xs space-y-3.5 print-card"
                  >
                    {/* Encounter Header */}
                    <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-1.5 border-b border-slate-100 dark:border-slate-800 pb-2.5">
                      <div className="flex items-center gap-2 flex-wrap">
                        <span className="w-6 h-6 rounded-md bg-teal-100 dark:bg-teal-900 text-teal-800 dark:text-teal-200 font-bold text-xs flex items-center justify-center font-mono">
                          #{encounterIndex}
                        </span>
                        <span className="text-base font-bold text-slate-900 dark:text-white">
                          {enc.primaryDiagnosis}
                        </span>
                        {enc.secondaryDiagnosis && (
                          <span className="text-xs text-slate-500 dark:text-slate-400 font-medium">
                            · {enc.secondaryDiagnosis}
                          </span>
                        )}
                      </div>
                      <div className="text-xs text-slate-500 font-mono">
                        Date: <strong className="text-slate-900 dark:text-white">{enc.date}</strong> · Clinician: {enc.clinicianName} ({enc.clinicianRole})
                      </div>
                    </div>

                    {/* Chief Complaint & Physical Exam */}
                    <div className="grid grid-cols-1 md:grid-cols-2 gap-3 text-xs">
                      <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-lg border border-slate-100 dark:border-slate-800">
                        <span className="font-semibold text-slate-500 block mb-0.5">Chief Complaint:</span>
                        <span className="text-slate-800 dark:text-slate-200 font-medium">{enc.chiefComplaint}</span>
                      </div>
                      <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-lg border border-slate-100 dark:border-slate-800">
                        <span className="font-semibold text-slate-500 block mb-0.5">Examination Findings:</span>
                        <span className="text-slate-800 dark:text-slate-200 font-medium">{enc.examinationNotes}</span>
                      </div>
                    </div>

                    {/* Point-of-Care Lab Tests */}
                    {enc.labTests && enc.labTests.length > 0 && (
                      <div className="text-xs space-y-1.5">
                        <span className="font-bold text-slate-700 dark:text-slate-300 flex items-center gap-1">
                          <TestTube2 className="w-3.5 h-3.5 text-teal-600" />
                          <span>Point-of-Care Lab Tests ({enc.labTests.length})</span>
                        </span>
                        <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                          {enc.labTests.map((lt) => (
                            <div
                              key={lt.id}
                              className="px-3 py-1.5 bg-slate-50 dark:bg-slate-800/50 rounded-lg border border-slate-200 dark:border-slate-800 flex items-center justify-between font-mono text-[11px]"
                            >
                              <span className="text-slate-800 dark:text-slate-200">{lt.testName}</span>
                              <span className="font-bold text-teal-700 dark:text-teal-400">{lt.result}</span>
                            </div>
                          ))}
                        </div>
                      </div>
                    )}

                    {/* Prescriptions & Instructions */}
                    {enc.prescriptions && enc.prescriptions.length > 0 && (
                      <div className="text-xs space-y-1.5">
                        <span className="font-bold text-slate-700 dark:text-slate-300 flex items-center gap-1">
                          <Pill className="w-3.5 h-3.5 text-teal-600" />
                          <span>Dispensed Medications & Instructions ({enc.prescriptions.length})</span>
                        </span>
                        <div className="divide-y divide-slate-100 dark:divide-slate-800 border border-slate-200 dark:border-slate-800 rounded-lg overflow-hidden">
                          {enc.prescriptions.map((rx, rxIdx) => (
                            <div key={rxIdx} className="p-2.5 bg-slate-50/50 dark:bg-slate-800/30 flex flex-col sm:flex-row sm:items-center justify-between gap-1 text-xs">
                              <div>
                                <span className="font-bold text-slate-900 dark:text-white">
                                  {rx.medicationName} ({rx.dosage})
                                </span>
                                <span className="text-slate-500 mx-1.5">·</span>
                                <span className="text-slate-600 dark:text-slate-300">{rx.frequency}</span>
                                <span className="text-slate-500 mx-1.5">·</span>
                                <span className="text-slate-600 dark:text-slate-300">{rx.durationDays} days</span>
                                <div className="text-[11px] text-teal-700 dark:text-teal-400 italic mt-0.5">
                                  {rx.instructions}
                                </div>
                              </div>
                              <span className="font-mono font-bold text-xs text-slate-700 dark:text-slate-300 self-start sm:self-auto shrink-0">
                                Qty: {rx.quantityDispensed}
                              </span>
                            </div>
                          ))}
                        </div>
                      </div>
                    )}

                    {/* Follow-up Revisit Notice */}
                    {enc.followUpRequired && enc.followUpDate && (
                      <div className="p-2.5 bg-teal-50 dark:bg-teal-950/40 rounded-lg border border-teal-200 dark:border-teal-900/60 text-xs text-teal-900 dark:text-teal-200 flex items-center justify-between flex-wrap gap-2">
                        <div className="flex items-center gap-1.5">
                          <Clock className="w-3.5 h-3.5 text-teal-700 dark:text-teal-300" />
                          <span>
                            Scheduled Revisit: <strong className="font-mono">{enc.followUpDate}</strong> — {enc.followUpReason || 'Clinical progression check'}
                          </span>
                        </div>
                        <span className="font-mono text-[10px] text-teal-700 dark:text-teal-300 uppercase tracking-wider">
                          Follow-Up Active
                        </span>
                      </div>
                    )}
                  </div>
                );
              })
            )}
          </div>

          {/* Outstanding Community Follow-Up Plans */}
          {patientFollowUps.length > 0 && (
            <div className="space-y-2">
              <div className="flex items-center justify-between border-b border-slate-200 dark:border-slate-800 pb-1.5">
                <h3 className="text-xs font-bold uppercase tracking-wider text-slate-900 dark:text-white flex items-center gap-1.5">
                  <Calendar className="w-3.5 h-3.5 text-teal-600" />
                  <span>Community Outreach Follow-Up Records ({patientFollowUps.length})</span>
                </h3>
              </div>
              <div className="space-y-2">
                {patientFollowUps.map((fu) => (
                  <div
                    key={fu.id}
                    className="p-3 bg-slate-50 dark:bg-slate-900/40 rounded-lg border border-slate-200 dark:border-slate-800 text-xs flex flex-col sm:flex-row sm:items-center justify-between gap-2"
                  >
                    <div>
                      <div className="font-bold text-slate-900 dark:text-white">
                        Due Date: <span className="font-mono text-teal-700 dark:text-teal-300">{fu.dueDate}</span>
                      </div>
                      <div className="text-slate-600 dark:text-slate-400 mt-0.5">
                        Clinical Purpose: {fu.reason}
                      </div>
                    </div>
                    <div className="text-right text-[11px] font-mono">
                      <span className="px-2 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
                        Assigned: {fu.assignedStaff}
                      </span>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}

          {/* Legal / Professional Medical Signatures */}
          <div className="pt-6 border-t border-slate-200 dark:border-slate-800 flex flex-col sm:flex-row sm:items-end justify-between gap-6 text-xs text-slate-500 page-break-inside-avoid">
            <div>
              <span className="block font-semibold text-slate-800 dark:text-slate-200 mb-1">
                Attending Physician / Mobile Clinic Director:
              </span>
              <div className="pt-8 border-b border-dashed border-slate-400 w-56 font-mono text-xs">
                Signature & License #
              </div>
              <span className="text-[10px] text-slate-400 mt-0.5 block">
                Opes Health Systems Medical Outreach Network
              </span>
            </div>

            <div className="text-right space-y-1">
              <div className="inline-block p-2 border border-slate-300 dark:border-slate-700 rounded text-center text-[10px] font-mono text-slate-500">
                [ CLINICAL FIELD VERIFICATION STAMP ]
              </div>
              <div className="text-[11px] text-slate-400 font-mono">
                Generated from SQLite Relational Engine · 100% Offline Integrity
              </div>
              <div className="text-[10px] text-slate-400">
                Confidential Medical Document — Intended for Clinical Care Continuity Only
              </div>
            </div>
          </div>
        </div>

        {/* Modal Bottom Footer (Never Printed) */}
        <div className="no-print p-4 border-t border-slate-200 dark:border-slate-800 flex items-center justify-between bg-slate-50 dark:bg-slate-900/90 rounded-b-2xl">
          <span className="text-xs text-slate-500 dark:text-slate-400">
            {patientEncounters.length} clinical encounter{patientEncounters.length === 1 ? '' : 's'} included in summary
          </span>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={handlePrint}
              className="flex items-center gap-1.5 px-4 py-2 rounded-xl bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold shadow-xs cursor-pointer transition-colors"
            >
              <Printer className="w-4 h-4" />
              <span>Print / Save as PDF</span>
            </button>
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-2 rounded-xl bg-slate-200 dark:bg-slate-800 hover:bg-slate-300 dark:hover:bg-slate-700 text-slate-800 dark:text-slate-200 text-xs font-semibold cursor-pointer transition-colors"
            >
              Close
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
