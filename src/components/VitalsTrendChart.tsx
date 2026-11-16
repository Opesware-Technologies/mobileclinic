/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Historical Vitals Trend Line Chart (Recharts)
 * Opes Health Systems
 */

import React, { useState } from 'react';
import {
  ResponsiveContainer,
  LineChart,
  Line,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  Legend,
  ReferenceLine,
} from 'recharts';
import { Activity, TrendingUp, Thermometer, Droplet, Heart, Scale } from 'lucide-react';
import { Language } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { usePatientVitalsHistory } from '../api/vitalsHistoryApi';
import { wpT } from '../i18n/wiringScreens';

interface VitalsTrendChartProps {
  patientId: string;
  patientName: string;
  language?: Language;
}

type MetricMode = 'core' | 'bp' | 'hr_resp' | 'temp_spo2' | 'glucose_weight';

export const VitalsTrendChart: React.FC<VitalsTrendChartProps> = ({
  patientId,
  patientName,
  language = 'en',
}) => {
  // 'core' renders the key triage vitals: Heart Rate, Blood Pressure (Systolic & Diastolic), and Body Weight over time
  const [metricMode, setMetricMode] = useState<MetricMode>('core');
  const wt = wpT(language);
  // Flag api.outpatient_clinical ON: server history; OFF or failed read: the offline copy (with a visible note on failure).
  const history = usePatientVitalsHistory(patientId);
  const data = history.rows ?? offlineDb.getPatientHistoricalVitals(patientId);

  // Latest readings summary
  const latest = data.length > 0 ? data[data.length - 1] : null;

  const customTooltip = ({ active, payload, label }: any) => {
    if (active && payload && payload.length) {
      return (
        <div className="bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 p-3 rounded-xl shadow-lg text-xs font-sans space-y-1">
          <div className="font-bold text-slate-900 dark:text-white border-b border-slate-100 dark:border-slate-800 pb-1">
            Outreach Visit: {label}
          </div>
          {payload.map((entry: any, index: number) => (
            <div key={`item-${index}`} className="flex items-center justify-between gap-4">
              <span className="flex items-center gap-1.5" style={{ color: entry.color }}>
                <span className="w-2 h-2 rounded-full" style={{ backgroundColor: entry.color }} />
                <span className="font-medium text-slate-700 dark:text-slate-300">{entry.name}:</span>
              </span>
              <span className="font-mono font-bold text-slate-900 dark:text-white tabular-nums">
                {entry.value} {entry.unit || ''}
              </span>
            </div>
          ))}
        </div>
      );
    }
    return null;
  };

  return (
    <div className="bg-white dark:bg-slate-900 rounded-2xl p-5 border border-slate-200 dark:border-slate-800 shadow-xs space-y-4">
      {history.error && <div role="alert" data-testid="vitals-history-error" className="p-3 rounded-xl border border-amber-400 bg-amber-50 text-amber-900 text-sm">{wt('The server history could not be loaded; showing the copy on this device.')} {history.error}</div>}
      {history.fromServer && <p role="status" data-testid="vitals-history-source" className="text-xs text-slate-600">{history.rows!.length === 0 ? wt('No vitals have been recorded for this patient.') : wt('Showing the vitals recorded on the server for this patient. A value that was not recorded is left blank.')}</p>}
      {/* Chart Header & Metric Toggle Controls */}
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-3 border-b border-slate-100 dark:border-slate-800 pb-3">
        <div className="flex items-center gap-2">
          <Activity className="w-5 h-5 text-teal-600 shrink-0" />
          <div>
            <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
              <span>Historical Vitals Progression</span>
              <span className="text-xs px-2 py-0.5 rounded-full bg-teal-50 dark:bg-teal-950/60 text-teal-700 dark:text-teal-300 font-mono font-normal">
                {patientName}
              </span>
            </h3>
            <span className="text-[11px] text-slate-500">
              Longitudinal tracking of Heart Rate, Blood Pressure & Weight from local SQLite database
            </span>
          </div>
        </div>

        {/* Metric Segmented Buttons */}
        <div className="flex flex-wrap items-center bg-slate-100 dark:bg-slate-800 p-0.5 rounded-lg text-xs font-medium">
          <button
            type="button"
            onClick={() => setMetricMode('core')}
            className={`px-2.5 py-1 rounded-md transition-colors ${
              metricMode === 'core'
                ? 'bg-white dark:bg-slate-700 text-teal-700 dark:text-teal-300 font-bold shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            Core (BP, HR & Weight)
          </button>
          <button
            type="button"
            onClick={() => setMetricMode('bp')}
            className={`px-2.5 py-1 rounded-md transition-colors ${
              metricMode === 'bp'
                ? 'bg-white dark:bg-slate-700 text-teal-700 dark:text-teal-300 font-bold shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            Blood Pressure
          </button>
          <button
            type="button"
            onClick={() => setMetricMode('hr_resp')}
            className={`px-2.5 py-1 rounded-md transition-colors ${
              metricMode === 'hr_resp'
                ? 'bg-white dark:bg-slate-700 text-teal-700 dark:text-teal-300 font-bold shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            Pulse / Resp
          </button>
          <button
            type="button"
            onClick={() => setMetricMode('temp_spo2')}
            className={`px-2.5 py-1 rounded-md transition-colors ${
              metricMode === 'temp_spo2'
                ? 'bg-white dark:bg-slate-700 text-teal-700 dark:text-teal-300 font-bold shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            Temp / SpO2
          </button>
          <button
            type="button"
            onClick={() => setMetricMode('glucose_weight')}
            className={`px-2.5 py-1 rounded-md transition-colors ${
              metricMode === 'glucose_weight'
                ? 'bg-white dark:bg-slate-700 text-teal-700 dark:text-teal-300 font-bold shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            Glucose / Weight
          </button>
        </div>
      </div>

      {/* Latest Vitals Quick Stat Chips */}
      {latest && (
        <div className="grid grid-cols-2 sm:grid-cols-4 gap-2 text-xs">
          <div className="bg-slate-50 dark:bg-slate-800/40 p-2.5 rounded-xl border border-slate-100 dark:border-slate-800">
            <span className="text-[10px] text-slate-500 font-semibold uppercase block">Blood Pressure (Latest)</span>
            <span className="text-sm font-mono font-bold text-teal-700 dark:text-teal-300">
              {latest.systolicBp}/{latest.diastolicBp} <span className="text-[10px] font-normal text-slate-500">mmHg</span>
            </span>
          </div>

          <div className="bg-slate-50 dark:bg-slate-800/40 p-2.5 rounded-xl border border-slate-100 dark:border-slate-800">
            <span className="text-[10px] text-slate-500 font-semibold uppercase block">Heart Rate (Latest)</span>
            <span className="text-sm font-mono font-bold text-rose-600 dark:text-rose-400">
              {latest.heartRate} <span className="text-[10px] font-normal text-slate-500">BPM</span>
            </span>
          </div>

          <div className="bg-slate-50 dark:bg-slate-800/40 p-2.5 rounded-xl border border-slate-100 dark:border-slate-800">
            <span className="text-[10px] text-slate-500 font-semibold uppercase block">Body Weight (Latest)</span>
            <span className="text-sm font-mono font-bold text-emerald-600 dark:text-emerald-400">
              {latest.weightKg ?? '-'} <span className="text-[10px] font-normal text-slate-500">kg</span>
            </span>
          </div>

          <div className="bg-slate-50 dark:bg-slate-800/40 p-2.5 rounded-xl border border-slate-100 dark:border-slate-800">
            <span className="text-[10px] text-slate-500 font-semibold uppercase block">Encounters Logged</span>
            <span className="text-sm font-mono font-bold text-slate-800 dark:text-slate-200">
              {data.length} <span className="text-[10px] font-normal text-slate-500">visits</span>
            </span>
          </div>
        </div>
      )}

      {/* Recharts Canvas */}
      <div className="w-full h-72 pt-1">
        <ResponsiveContainer width="100%" height="100%">
          {metricMode === 'core' ? (
            <LineChart data={data} margin={{ top: 10, right: 30, left: -10, bottom: 0 }}>
              <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" strokeOpacity={0.6} />
              <XAxis dataKey="date" stroke="#94a3b8" fontSize={11} tickLine={false} />
              {/* Left Y Axis for BP (mmHg) and HR (bpm) */}
              <YAxis
                yAxisId="left"
                domain={[40, 190]}
                stroke="#0d9488"
                fontSize={11}
                tickLine={false}
                label={{ value: 'BP (mmHg) / HR (bpm)', angle: -90, position: 'insideLeft', style: { fill: '#0d9488', fontSize: 10 } }}
              />
              {/* Right Y Axis for Weight (kg) */}
              <YAxis
                yAxisId="right"
                orientation="right"
                domain={[10, 100]}
                stroke="#059669"
                fontSize={11}
                tickLine={false}
                label={{ value: 'Weight (kg)', angle: 90, position: 'insideRight', style: { fill: '#059669', fontSize: 10 } }}
              />
              <Tooltip content={customTooltip} />
              <Legend wrapperStyle={{ fontSize: 11, paddingTop: 10 }} />
              <ReferenceLine yAxisId="left" y={140} label={{ value: 'Stage 1 HTN (140)', fill: '#ef4444', fontSize: 10 }} stroke="#ef4444" strokeDasharray="3 3" />
              <ReferenceLine yAxisId="left" y={90} label={{ value: 'Diastolic Limit (90)', fill: '#f59e0b', fontSize: 10 }} stroke="#f59e0b" strokeDasharray="3 3" />
              <ReferenceLine yAxisId="left" y={100} label={{ value: 'Tachycardia (100 bpm)', fill: '#e11d48', fontSize: 10 }} stroke="#e11d48" strokeDasharray="2 2" />

              {/* Systolic BP */}
              <Line
                yAxisId="left"
                type="monotone"
                dataKey="systolicBp"
                name="Systolic BP (mmHg)"
                stroke="#0d9488"
                strokeWidth={2.5}
                dot={{ r: 4, fill: '#0d9488' }}
                activeDot={{ r: 6 }}
              />

              {/* Diastolic BP */}
              <Line
                yAxisId="left"
                type="monotone"
                dataKey="diastolicBp"
                name="Diastolic BP (mmHg)"
                stroke="#2563eb"
                strokeWidth={2}
                dot={{ r: 4, fill: '#2563eb' }}
                activeDot={{ r: 6 }}
              />

              {/* Heart Rate */}
              <Line
                yAxisId="left"
                type="monotone"
                dataKey="heartRate"
                name="Heart Rate (BPM)"
                stroke="#e11d48"
                strokeWidth={2.5}
                dot={{ r: 4, fill: '#e11d48' }}
                activeDot={{ r: 6 }}
              />

              {/* Body Weight */}
              <Line
                yAxisId="right"
                type="monotone"
                dataKey="weightKg"
                name="Weight (kg)"
                stroke="#059669"
                strokeWidth={2}
                strokeDasharray="4 2"
                dot={{ r: 4, fill: '#059669' }}
                activeDot={{ r: 6 }}
              />
            </LineChart>
          ) : metricMode === 'bp' ? (
            <LineChart data={data} margin={{ top: 10, right: 20, left: -10, bottom: 0 }}>
              <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" strokeOpacity={0.6} />
              <XAxis dataKey="date" stroke="#94a3b8" fontSize={11} tickLine={false} />
              <YAxis domain={[60, 190]} stroke="#94a3b8" fontSize={11} tickLine={false} />
              <Tooltip content={customTooltip} />
              <Legend wrapperStyle={{ fontSize: 11, paddingTop: 10 }} />
              <ReferenceLine y={140} label={{ value: 'Stage 1 HTN (140)', fill: '#ef4444', fontSize: 10 }} stroke="#ef4444" strokeDasharray="3 3" />
              <ReferenceLine y={90} label={{ value: 'Diastolic Limit (90)', fill: '#f59e0b', fontSize: 10 }} stroke="#f59e0b" strokeDasharray="3 3" />
              <Line
                type="monotone"
                dataKey="systolicBp"
                name="Systolic BP (mmHg)"
                stroke="#0d9488"
                strokeWidth={2.5}
                dot={{ r: 4, fill: '#0d9488' }}
                activeDot={{ r: 6 }}
              />
              <Line
                type="monotone"
                dataKey="diastolicBp"
                name="Diastolic BP (mmHg)"
                stroke="#2563eb"
                strokeWidth={2}
                dot={{ r: 4, fill: '#2563eb' }}
                activeDot={{ r: 6 }}
              />
            </LineChart>
          ) : metricMode === 'hr_resp' ? (
            <LineChart data={data} margin={{ top: 10, right: 20, left: -10, bottom: 0 }}>
              <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" strokeOpacity={0.6} />
              <XAxis dataKey="date" stroke="#94a3b8" fontSize={11} tickLine={false} />
              <YAxis domain={[40, 160]} stroke="#94a3b8" fontSize={11} tickLine={false} />
              <Tooltip content={customTooltip} />
              <Legend wrapperStyle={{ fontSize: 11, paddingTop: 10 }} />
              <ReferenceLine y={100} label={{ value: 'Tachycardia (100 bpm)', fill: '#ef4444', fontSize: 10 }} stroke="#ef4444" strokeDasharray="3 3" />
              <Line
                type="monotone"
                dataKey="heartRate"
                name="Heart Rate (BPM)"
                stroke="#e11d48"
                strokeWidth={2.5}
                dot={{ r: 4, fill: '#e11d48' }}
                activeDot={{ r: 6 }}
              />
            </LineChart>
          ) : metricMode === 'temp_spo2' ? (
            <LineChart data={data} margin={{ top: 10, right: 20, left: -10, bottom: 0 }}>
              <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" strokeOpacity={0.6} />
              <XAxis dataKey="date" stroke="#94a3b8" fontSize={11} tickLine={false} />
              <YAxis yAxisId="left" domain={[35, 41]} stroke="#ea580c" fontSize={11} tickLine={false} />
              <YAxis yAxisId="right" orientation="right" domain={[90, 100]} stroke="#0d9488" fontSize={11} tickLine={false} />
              <Tooltip content={customTooltip} />
              <Legend wrapperStyle={{ fontSize: 11, paddingTop: 10 }} />
              <ReferenceLine yAxisId="left" y={38.0} label={{ value: 'Fever (38.0°C)', fill: '#ea580c', fontSize: 10 }} stroke="#ea580c" strokeDasharray="3 3" />
              <ReferenceLine yAxisId="right" y={94} label={{ value: 'Low SpO2 (94%)', fill: '#ef4444', fontSize: 10 }} stroke="#ef4444" strokeDasharray="3 3" />
              <Line
                yAxisId="left"
                type="monotone"
                dataKey="temperatureC"
                name="Temperature (°C)"
                stroke="#ea580c"
                strokeWidth={2.5}
                dot={{ r: 4, fill: '#ea580c' }}
                activeDot={{ r: 6 }}
              />
              <Line
                yAxisId="right"
                type="monotone"
                dataKey="spO2Percent"
                name="SpO2 (%)"
                stroke="#0d9488"
                strokeWidth={2}
                dot={{ r: 4, fill: '#0d9488' }}
                activeDot={{ r: 6 }}
              />
            </LineChart>
          ) : (
            <LineChart data={data} margin={{ top: 10, right: 20, left: -10, bottom: 0 }}>
              <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" strokeOpacity={0.6} />
              <XAxis dataKey="date" stroke="#94a3b8" fontSize={11} tickLine={false} />
              <YAxis yAxisId="left" domain={[70, 260]} stroke="#8b5cf6" fontSize={11} tickLine={false} />
              <YAxis yAxisId="right" orientation="right" domain={[15, 100]} stroke="#059669" fontSize={11} tickLine={false} />
              <Tooltip content={customTooltip} />
              <Legend wrapperStyle={{ fontSize: 11, paddingTop: 10 }} />
              <ReferenceLine yAxisId="left" y={140} label={{ value: 'Elevated Glucose (140 mg/dL)', fill: '#8b5cf6', fontSize: 10 }} stroke="#8b5cf6" strokeDasharray="3 3" />
              <Line
                yAxisId="left"
                type="monotone"
                dataKey="bloodGlucoseMgDl"
                name="Glucose (mg/dL)"
                stroke="#8b5cf6"
                strokeWidth={2.5}
                dot={{ r: 4, fill: '#8b5cf6' }}
                activeDot={{ r: 6 }}
              />
              <Line
                yAxisId="right"
                type="monotone"
                dataKey="weightKg"
                name="Weight (kg)"
                stroke="#059669"
                strokeWidth={2}
                dot={{ r: 4, fill: '#059669' }}
                activeDot={{ r: 6 }}
              />
            </LineChart>
          )}
        </ResponsiveContainer>
      </div>

      {/* Clinical Interpretation Card */}
      <div className="bg-slate-50 dark:bg-slate-800/40 p-3 rounded-xl border border-slate-100 dark:border-slate-800 text-xs flex flex-col sm:flex-row sm:items-center justify-between gap-2">
        <span className="text-slate-600 dark:text-slate-400">
          Showing <strong>{data.length} recorded checkpoints</strong> from field encounters stored in SQLite.
        </span>
        <span className="text-[11px] font-semibold text-teal-600 dark:text-teal-400 font-mono">
          SQLite Table: triage_vitals_records
        </span>
      </div>
    </div>
  );
};
