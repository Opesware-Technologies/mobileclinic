/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * PatientHealthSummary — High-level clinical snapshot widget summarizing a patient's
 * latest vitals, latest laboratory results, and active medications.
 * Mounted inside QuickViewDrawer for one-click clinical context from any dashboard.
 */
import React, { useMemo, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  ArrowUpRight,
  HeartPulse,
  Pill,
  TestTube2,
  Thermometer,
  Wind,
} from 'lucide-react';
import { offlineDb } from '../../db/offlineSqlEngine';
import type { Patient, VitalSigns } from '../../types/index';
import { Badge, PatientVitalsTrend, type BadgeTone, type TimeRangeKey } from '../ui/index';
import { PatientHealthAlerts } from './PatientHealthAlerts';
import { useAuth } from '../../context/AuthContext';
import { canSeeTab } from '../../navigation/permissions';
import type { AppRole } from '../../types/index';

export interface PatientHealthSummaryProps {
  patient: Patient;
  language?: string;
  onNavigate?: (tab: string) => void;
  compact?: boolean;
}

interface VitalAssessment {
  label: string;
  value: string;
  unit: string;
  statusLabel?: string;
  tone: 'normal' | 'warn' | 'critical';
}

function assessVitals(v: VitalSigns, fr: boolean): VitalAssessment[] {
  const out: VitalAssessment[] = [];

  if (v.systolicBp != null || v.diastolicBp != null) {
    const sys = v.systolicBp ?? 0;
    const dia = v.diastolicBp ?? 0;
    const critical = sys >= 180 || dia >= 120 || (sys > 0 && sys < 90);
    const warn = !critical && (sys >= 140 || dia >= 90);
    out.push({
      label: fr ? 'Tension artérielle' : 'Blood Pressure',
      value: `${v.systolicBp ?? '—'}/${v.diastolicBp ?? '—'}`,
      unit: 'mmHg',
      statusLabel: critical
        ? fr ? 'Critique' : 'Critical'
        : warn
          ? fr ? 'Élevée' : 'Elevated'
          : fr ? 'Normale' : 'Normal',
      tone: critical ? 'critical' : warn ? 'warn' : 'normal',
    });
  }

  if (v.heartRate != null) {
    const critical = v.heartRate > 125 || v.heartRate < 45;
    const warn = !critical && (v.heartRate > 100 || v.heartRate < 55);
    out.push({
      label: fr ? 'Fréquence cardiaque' : 'Heart Rate',
      value: String(v.heartRate),
      unit: 'bpm',
      statusLabel: critical
        ? fr ? 'Alerte' : 'Alert'
        : warn
          ? v.heartRate > 100
            ? fr ? 'Tachycardie' : 'Elevated'
            : fr ? 'Basse' : 'Low'
          : fr ? 'Normale' : 'Normal',
      tone: critical ? 'critical' : warn ? 'warn' : 'normal',
    });
  }

  if (v.spO2Percent != null) {
    const critical = v.spO2Percent < 90;
    const warn = !critical && v.spO2Percent < 95;
    out.push({
      label: 'SpO₂',
      value: `${v.spO2Percent}%`,
      unit: '',
      statusLabel: critical
        ? fr ? 'Hypoxie' : 'Hypoxia'
        : warn
          ? fr ? 'Surveiller' : 'Borderline'
          : fr ? 'Normale' : 'Normal',
      tone: critical ? 'critical' : warn ? 'warn' : 'normal',
    });
  }

  if (v.temperatureC != null) {
    const critical = v.temperatureC >= 39.5 || v.temperatureC < 35.0;
    const warn = !critical && (v.temperatureC >= 38.0 || v.temperatureC < 36.0);
    out.push({
      label: fr ? 'Température' : 'Temperature',
      value: `${v.temperatureC.toFixed(1)}`,
      unit: '°C',
      statusLabel: critical
        ? fr ? 'Forte fièvre' : 'High fever'
        : warn
          ? v.temperatureC >= 38.0
            ? fr ? 'Fièvre' : 'Fever'
            : fr ? 'Basse' : 'Low'
          : fr ? 'Normale' : 'Normal',
      tone: critical ? 'critical' : warn ? 'warn' : 'normal',
    });
  }

  if (v.respiratoryRate != null) {
    const warn = v.respiratoryRate > 22 || v.respiratoryRate < 12;
    out.push({
      label: fr ? 'Respiration' : 'Resp. Rate',
      value: String(v.respiratoryRate),
      unit: '/min',
      statusLabel: warn ? (fr ? 'Anormale' : 'Abnormal') : (fr ? 'Normale' : 'Normal'),
      tone: warn ? 'warn' : 'normal',
    });
  }

  if (v.bloodGlucoseMgDl != null) {
    const critical = v.bloodGlucoseMgDl >= 250 || v.bloodGlucoseMgDl < 60;
    const warn = !critical && (v.bloodGlucoseMgDl >= 140 || v.bloodGlucoseMgDl < 70);
    out.push({
      label: fr ? 'Glycémie' : 'Blood Glucose',
      value: String(v.bloodGlucoseMgDl),
      unit: 'mg/dL',
      statusLabel: critical
        ? fr ? 'Critique' : 'Critical'
        : warn
          ? fr ? 'Élevée' : 'Elevated'
          : fr ? 'Normale' : 'Normal',
      tone: critical ? 'critical' : warn ? 'warn' : 'normal',
    });
  }

  return out;
}

const VITAL_VALUE_CLS: Record<'normal' | 'warn' | 'critical', string> = {
  normal: 'text-slate-900',
  warn: 'text-amber-700',
  critical: 'text-red-700',
};

const VITAL_STATUS_CLS: Record<'normal' | 'warn' | 'critical', string> = {
  normal: 'text-slate-500',
  warn: 'text-amber-700 font-medium',
  critical: 'text-red-700 font-semibold',
};

const FLAG_TONE: Record<string, BadgeTone> = {
  critical: 'danger',
  high: 'warn',
  low: 'warn',
  normal: 'ok',
};

export const PatientHealthSummary: React.FC<PatientHealthSummaryProps> = ({
  patient,
  language,
  onNavigate,
  compact = false,
}) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);
  const [vitalsTimeRange, setVitalsTimeRange] = useState<TimeRangeKey>('7d');
  let roles: readonly AppRole[] = [];
  try { roles = useAuth().roles ?? []; } catch { roles = []; }
  // The Lab link only for accounts that may open the laboratory screen (fail closed when the roles are unknown).
  const canOpenLab = roles.length > 0 && canSeeTab(roles, 'lab');

  const summary = useMemo(() => {
    const queueEntry = offlineDb.getPreconsultQueue().find((q) => q.patientId === patient.id);
    const encounters = offlineDb
      .getEncounters()
      .filter((e) => e.patientId === patient.id)
      .sort((a, b) => b.date.localeCompare(a.date));

    const historical = offlineDb.getPatientHistoricalVitals(patient.id);
    const latestHist = historical.length > 0 ? historical[historical.length - 1] : undefined;

    // Resolve most current vitals source
    let vitals: VitalSigns | undefined = queueEntry?.vitals;
    let vitalsRecordedLabel = queueEntry?.vitals
      ? tr('Triage queue', 'File de triage')
      : undefined;

    if (!vitals && encounters.length > 0 && encounters[0].vitals) {
      const v = encounters[0].vitals;
      if (v.systolicBp || v.heartRate || v.temperatureC || v.spO2Percent) {
        vitals = v;
        vitalsRecordedLabel = encounters[0].date;
      }
    }
    if (!vitals && latestHist) {
      vitals = {
        systolicBp: latestHist.systolicBp,
        diastolicBp: latestHist.diastolicBp,
        heartRate: latestHist.heartRate,
        temperatureC: latestHist.temperatureC,
        spO2Percent: latestHist.spO2Percent,
        bloodGlucoseMgDl: latestHist.bloodGlucoseMgDl,
        weightKg: latestHist.weightKg,
      };
      vitalsRecordedLabel = latestHist.date;
    }

    // Aggregate laboratory orders (LIS + inline encounter lab tests)
    const lisOrders = offlineDb
      .getLabOrders()
      .filter((o) => o.patientId === patient.id || o.clinicNumber === patient.clinicNumber)
      .sort((a, b) => b.requestedAt.localeCompare(a.requestedAt));

    const labItems: Array<{
      id: string;
      testName: string;
      summaryValue: string;
      date: string;
      status: string;
      flagTone: BadgeTone;
      flagLabel: string;
    }> = [];

    for (const order of lisOrders) {
      if (order.results && order.results.length > 0) {
        const primary =
          order.results.find((r) => r.flag === 'critical') ??
          order.results.find((r) => r.flag === 'high' || r.flag === 'low') ??
          order.results[0];
        const flagKey = primary.flag ?? 'normal';
        labItems.push({
          id: order.id,
          testName: `${order.testName} (${primary.parameter})`,
          summaryValue: `${primary.value} ${primary.unit}`.trim(),
          date: (order.completedAt ?? order.requestedAt).slice(0, 10),
          status: order.status,
          flagTone: FLAG_TONE[flagKey] ?? 'info',
          flagLabel:
            flagKey === 'critical'
              ? tr('Critical', 'Critique')
              : flagKey === 'high'
                ? tr('High', 'Élevé')
                : flagKey === 'low'
                  ? tr('Low', 'Bas')
                  : tr('Normal', 'Normal'),
        });
      } else {
        labItems.push({
          id: order.id,
          testName: order.testName,
          summaryValue: order.interpretation || tr('Awaiting result', 'En attente de résultat'),
          date: order.requestedAt.slice(0, 10),
          status: order.status,
          flagTone: order.urgency === 'stat_emergency' ? 'danger' : 'warn',
          flagLabel:
            order.status === 'completed'
              ? tr('Completed', 'Terminé')
              : order.specimenStatus === 'pending_collection'
                ? tr('To collect', 'À prélever')
                : tr('In progress', 'En cours'),
        });
      }
    }

    for (const enc of encounters) {
      for (const lt of enc.labTests ?? []) {
        if (labItems.some((x) => x.testName.toLowerCase().includes(lt.testName.toLowerCase()))) continue;
        const pos = /positive|reactive|high|critical/i.test(lt.result);
        labItems.push({
          id: lt.id,
          testName: lt.testName,
          summaryValue: lt.result,
          date: (lt.conductedAt || enc.date).slice(0, 10),
          status: 'completed',
          flagTone: pos ? 'warn' : 'ok',
          flagLabel: pos ? tr('Abnormal', 'Anormal') : tr('Recorded', 'Enregistré'),
        });
      }
    }

    // Aggregate active medications from recent encounters (deduplicated)
    const medSeen = new Set<string>();
    const activeMeds: Array<{
      id: string;
      name: string;
      dosage: string;
      frequency: string;
      durationDays: number;
      instructions: string;
      prescribedDate: string;
    }> = [];

    for (const enc of encounters) {
      for (const rx of enc.prescriptions ?? []) {
        const key = rx.medicationName.toLowerCase().trim();
        if (medSeen.has(key)) continue;
        medSeen.add(key);
        activeMeds.push({
          id: `${enc.id}-${rx.medicationId}`,
          name: rx.medicationName,
          dosage: rx.dosage,
          frequency: rx.frequency,
          durationDays: rx.durationDays,
          instructions: rx.instructions,
          prescribedDate: enc.date.slice(0, 10),
        });
      }
    }

    return {
      vitals,
      vitalsRecordedLabel,
      triageAcuity: queueEntry?.triageAcuity,
      labItems: labItems.slice(0, compact ? 3 : 5),
      activeMeds: activeMeds.slice(0, compact ? 4 : 6),
    };
  }, [patient.id, patient.clinicNumber, compact, fr]);

  const assessedVitals = summary.vitals ? assessVitals(summary.vitals, fr) : [];

  return (
    <section
      data-testid="patient-health-summary"
      aria-label={tr('Patient health summary', 'Synthèse de santé du patient')}
      className="space-y-4"
    >
      <PatientHealthAlerts
        vitals={summary.vitals}
        patientName={patient.fullName}
        clinicNumber={patient.clinicNumber}
        language={language}
      />

      {/* Chronic Conditions & Allergies Safety Strip */}
      {((patient.knownAllergies && patient.knownAllergies.length > 0) ||
        (patient.chronicConditions && patient.chronicConditions.length > 0)) && (
        <div className="space-y-2">
          {patient.knownAllergies && patient.knownAllergies.length > 0 && (
            <div className="rounded-xl border border-red-200 bg-red-50/85 px-3.5 py-2.5 flex items-start gap-2.5">
              <AlertTriangle className="w-4 h-4 text-red-700 shrink-0 mt-0.5" strokeWidth={1.75} />
              <div className="min-w-0">
                <p className="text-xs font-semibold text-red-800">{tr('Known Allergies', 'Allergies connues')}</p>
                <p className="text-xs text-red-700 mt-0.5">{patient.knownAllergies.join(' · ')}</p>
              </div>
            </div>
          )}
          {patient.chronicConditions && patient.chronicConditions.length > 0 && (
            <div className="rounded-xl border border-[#1d4f91]/20 bg-[#1d4f91]/[0.05] px-3.5 py-2.5 flex items-start gap-2.5">
              <HeartPulse className="w-4 h-4 text-[#1d4f91] shrink-0 mt-0.5" strokeWidth={1.75} />
              <div className="min-w-0">
                <p className="text-xs font-semibold text-[#0f2340]">
                  {tr('Chronic Conditions', 'Pathologies chroniques')}
                </p>
                <p className="text-xs text-slate-700 mt-0.5">{patient.chronicConditions.join(' · ')}</p>
              </div>
            </div>
          )}
        </div>
      )}

      {/* 1. Latest Vitals */}
      <div className="rounded-xl border border-slate-200/80 bg-white/85 p-3.5 space-y-2.5">
        <div className="flex items-center justify-between gap-2">
          <div className="flex items-center gap-1.5 min-w-0">
            <Activity className="w-4 h-4 text-[#1d4f91] shrink-0" strokeWidth={1.75} />
            <h3 className="text-xs font-semibold text-slate-900 truncate">
              {tr('Vitals Snapshot', 'Constantes vitales')}
            </h3>
          </div>
          <div className="flex items-center gap-2 shrink-0">
            {summary.vitalsRecordedLabel && (
              <span className="text-xs text-slate-500 tabular-nums">{summary.vitalsRecordedLabel}</span>
            )}
            {summary.triageAcuity && (
              <Badge
                tone={
                  summary.triageAcuity === 'emergency'
                    ? 'danger'
                    : summary.triageAcuity === 'urgent'
                      ? 'warn'
                      : 'info'
                }
              >
                {summary.triageAcuity}
              </Badge>
            )}
          </div>
        </div>

        {assessedVitals.length === 0 ? (
          <p className="text-xs text-slate-500 py-2">
            {tr('No vitals recorded yet for this patient.', 'Aucune constante enregistrée pour ce patient.')}
          </p>
        ) : (
          <div className="grid grid-cols-2 gap-2">
            {assessedVitals.map((v) => (
              <div
                key={v.label}
                className="rounded-lg border border-slate-200/70 bg-slate-50/75 px-2.5 py-2 flex flex-col justify-between"
              >
                <div className="flex items-center justify-between gap-1">
                  <span className="text-xs text-slate-500 truncate">{v.label}</span>
                  {v.label.includes('Temp') ? (
                    <Thermometer className="w-3.5 h-3.5 text-slate-400 shrink-0" aria-hidden="true" />
                  ) : v.label.includes('Resp') ? (
                    <Wind className="w-3.5 h-3.5 text-slate-400 shrink-0" aria-hidden="true" />
                  ) : null}
                </div>
                <div className="mt-1 flex items-baseline justify-between gap-1">
                  <span className={`text-sm font-semibold tabular-nums ${VITAL_VALUE_CLS[v.tone]}`}>
                    {v.value}
                    {v.unit ? <span className="text-xs font-normal text-slate-500 ml-0.5">{v.unit}</span> : null}
                  </span>
                  {v.statusLabel && (
                    <span className={`text-[11px] ${VITAL_STATUS_CLS[v.tone]}`}>{v.statusLabel}</span>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      <PatientVitalsTrend
        patient={patient}
        language={language}
        timeRange={vitalsTimeRange}
        onTimeRangeChange={setVitalsTimeRange}
      />



      {/* 2. Latest Lab Results */}
      <div className="rounded-xl border border-slate-200/80 bg-white/85 p-3.5 space-y-2.5">
        <div className="flex items-center justify-between gap-2">
          <div className="flex items-center gap-1.5 min-w-0">
            <TestTube2 className="w-4 h-4 text-[#1d4f91] shrink-0" strokeWidth={1.75} />
            <h3 className="text-xs font-semibold text-slate-900 truncate">
              {tr('Latest Lab Results', 'Derniers résultats de laboratoire')}
            </h3>
          </div>
          {onNavigate && canOpenLab && (
            <button
              type="button"
              onClick={() => onNavigate('lab')}
              className="inline-flex items-center gap-0.5 text-xs font-medium text-[#1d4f91] hover:underline cursor-pointer shrink-0"
            >
              {tr('Lab', 'Labo')}
              <ArrowUpRight className="w-3 h-3" aria-hidden="true" />
            </button>
          )}
        </div>

        {summary.labItems.length === 0 ? (
          <p className="text-xs text-slate-500 py-1.5">
            {tr('No laboratory orders or results on file.', 'Aucune analyse de laboratoire enregistrée.')}
          </p>
        ) : (
          <ul className="divide-y divide-slate-100">
            {summary.labItems.map((lab) => (
              <li key={lab.id} className="py-2 first:pt-0 last:pb-0 flex items-start justify-between gap-2.5">
                <div className="min-w-0">
                  <p className="text-xs font-semibold text-slate-900 truncate">{lab.testName}</p>
                  <p className="text-xs text-slate-600 tabular-nums mt-0.5 truncate">
                    {lab.summaryValue} · <span className="text-slate-400">{lab.date}</span>
                  </p>
                </div>
                <Badge tone={lab.flagTone} className="shrink-0">
                  {lab.flagLabel}
                </Badge>
              </li>
            ))}
          </ul>
        )}
      </div>

      {/* 3. Active Medications */}
      <div className="rounded-xl border border-slate-200/80 bg-white/85 p-3.5 space-y-2.5">
        <div className="flex items-center justify-between gap-2">
          <div className="flex items-center gap-1.5 min-w-0">
            <Pill className="w-4 h-4 text-[#1d4f91] shrink-0" strokeWidth={1.75} />
            <h3 className="text-xs font-semibold text-slate-900 truncate">
              {tr('Active Medications', 'Traitements en cours')}
            </h3>
          </div>
          <span className="text-xs text-slate-500 tabular-nums shrink-0">
            {summary.activeMeds.length} {tr('active', 'actifs')}
          </span>
        </div>

        {summary.activeMeds.length === 0 ? (
          <p className="text-xs text-slate-500 py-1.5">
            {tr('No active prescriptions recorded.', 'Aucune ordonnance active enregistrée.')}
          </p>
        ) : (
          <ul className="divide-y divide-slate-100">
            {summary.activeMeds.map((med) => (
              <li key={med.id} className="py-2 first:pt-0 last:pb-0 space-y-0.5">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs font-semibold text-slate-900 truncate">{med.name}</span>
                  <span className="text-xs font-medium text-[#1d4f91] tabular-nums shrink-0">
                    {med.dosage}
                  </span>
                </div>
                <p className="text-xs text-slate-600 tabular-nums">
                  {med.frequency} · {med.durationDays} {tr('days', 'jours')} ·{' '}
                  <span className="text-slate-400">{med.prescribedDate}</span>
                </p>
              </li>
            ))}
          </ul>
        )}
      </div>
    </section>
  );
};
