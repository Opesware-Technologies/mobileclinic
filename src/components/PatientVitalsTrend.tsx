/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Patient Vitals Trend Visualization
 * Developed by Opes Health Systems
 */

import React from 'react';
import {
  LineChart,
  Line,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  Legend,
  ResponsiveContainer,
  Area,
  AreaChart,
} from 'recharts';
import { Activity, Heart, Thermometer, Droplet } from 'lucide-react';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { usePatientVitalsHistory } from '../api/vitalsHistoryApi';
import { wpT } from '../i18n/wiringScreens';

interface PatientVitalsTrendProps {
  patientId: string;
  language: string;
}

export const PatientVitalsTrend: React.FC<PatientVitalsTrendProps> = ({ patientId, language }) => {
  const t = wpT(language);
  // Flag api.outpatient_clinical ON: the server history (gaps stay gaps). OFF or a failed read: the offline copy, with a visible note on failure.
  const history = usePatientVitalsHistory(patientId);
  const data = history.rows ?? offlineDb.getPatientHistoricalVitals(patientId);

  const CustomTooltip = ({ active, payload, label }: any) => {
    if (active && payload && payload.length) {
      return (
        <div className="bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 p-3 rounded-xl shadow-xl">
          <p className="text-[10px] font-black uppercase tracking-widest text-slate-500 mb-2">{label}</p>
          <div className="space-y-1">
            {payload.map((entry: any, index: number) => (
              <div key={index} className="flex items-center gap-2">
                <div className="w-2 h-2 rounded-full" style={{ backgroundColor: entry.color }} />
                <span className="text-xs font-bold text-slate-700 dark:text-slate-300">
                  {entry.name}: {entry.value}
                  {entry.name === 'Temp' ? '°C' : entry.name === 'SpO2' ? '%' : ''}
                </span>
              </div>
            ))}
          </div>
        </div>
      );
    }
    return null;
  };

  return (
    <div className="space-y-6">
      {history.error && <div role="alert" data-testid="vitals-history-error" className="p-3 rounded-xl border border-amber-400 bg-amber-50 text-amber-900 text-sm">{t('The server history could not be loaded; showing the copy on this device.')} {history.error}</div>}
      {history.fromServer && <p role="status" data-testid="vitals-history-source" className="text-xs text-slate-600">{history.rows!.length === 0 ? t('No vitals have been recorded for this patient.') : t('Showing the vitals recorded on the server for this patient. A value that was not recorded is left blank.')}</p>}
      {/* Primary Trend: Blood Pressure & Heart Rate */}
      <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-sm">
        <div className="flex items-center justify-between mb-6">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-rose-50 dark:bg-rose-950/30 flex items-center justify-center text-rose-600">
              <Heart className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight">Hemodynamic Trends</h3>
              <p className="text-[10px] text-slate-400 font-bold uppercase tracking-widest">Blood Pressure & Heart Rate Progression</p>
            </div>
          </div>
        </div>

        <div className="h-[250px] w-full">
          <ResponsiveContainer width="100%" height="100%">
            <AreaChart data={data} margin={{ top: 10, right: 10, left: -20, bottom: 0 }}>
              <defs>
                <linearGradient id="colorSys" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="5%" stopColor="#e11d48" stopOpacity={0.1}/>
                  <stop offset="95%" stopColor="#e11d48" stopOpacity={0}/>
                </linearGradient>
                <linearGradient id="colorHr" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="5%" stopColor="#0ea5e9" stopOpacity={0.1}/>
                  <stop offset="95%" stopColor="#0ea5e9" stopOpacity={0}/>
                </linearGradient>
              </defs>
              <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="#e2e8f0" className="dark:stroke-slate-800" />
              <XAxis 
                dataKey="date" 
                axisLine={false}
                tickLine={false}
                tick={{ fontSize: 10, fontWeight: 700, fill: '#94a3b8' }}
                dy={10}
              />
              <YAxis 
                axisLine={false}
                tickLine={false}
                tick={{ fontSize: 10, fontWeight: 700, fill: '#94a3b8' }}
              />
              <Tooltip content={<CustomTooltip />} />
              <Legend 
                verticalAlign="top" 
                align="right" 
                iconType="circle"
                wrapperStyle={{ fontSize: 10, fontWeight: 800, textTransform: 'uppercase', letterSpacing: '0.05em', paddingBottom: '20px' }}
              />
              <Area 
                type="monotone" 
                dataKey="systolicBp" 
                name="Systolic" 
                stroke="#e11d48" 
                strokeWidth={3}
                fillOpacity={1} 
                fill="url(#colorSys)" 
              />
              <Area 
                type="monotone" 
                dataKey="diastolicBp" 
                name="Diastolic" 
                stroke="#fb7185" 
                strokeWidth={2}
                fillOpacity={0} 
              />
              <Area 
                type="monotone" 
                dataKey="heartRate" 
                name="HR" 
                stroke="#0ea5e9" 
                strokeWidth={2}
                fillOpacity={1}
                fill="url(#colorHr)"
              />
            </AreaChart>
          </ResponsiveContainer>
        </div>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
        {/* Secondary Trend: Temperature */}
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-sm">
          <div className="flex items-center gap-3 mb-6">
            <div className="w-8 h-8 rounded-lg bg-amber-50 dark:bg-amber-950/30 flex items-center justify-center text-amber-600">
              <Thermometer className="w-4 h-4" />
            </div>
            <div>
              <h3 className="text-xs font-black text-slate-900 dark:text-white uppercase tracking-tight">Thermal Stability</h3>
              <p className="text-[9px] text-slate-400 font-bold uppercase tracking-widest">Temperature (°C)</p>
            </div>
          </div>
          <div className="h-[150px] w-full">
            <ResponsiveContainer width="100%" height="100%">
              <LineChart data={data} margin={{ top: 5, right: 10, left: -20, bottom: 0 }}>
                <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="#e2e8f0" className="dark:stroke-slate-800" />
                <XAxis dataKey="date" hide />
                <YAxis axisLine={false} tickLine={false} tick={{ fontSize: 9, fill: '#94a3b8' }} domain={['dataMin - 1', 'dataMax + 1']} />
                <Tooltip content={<CustomTooltip />} />
                <Line 
                  type="monotone" 
                  dataKey="temperatureC" 
                  name="Temp" 
                  stroke="#f59e0b" 
                  strokeWidth={3} 
                  dot={{ r: 4, fill: '#f59e0b', strokeWidth: 2, stroke: '#fff' }}
                  activeDot={{ r: 6 }}
                />
              </LineChart>
            </ResponsiveContainer>
          </div>
        </div>

        {/* Secondary Trend: SpO2 */}
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-sm">
          <div className="flex items-center gap-3 mb-6">
            <div className="w-8 h-8 rounded-lg bg-teal-50 dark:bg-teal-950/30 flex items-center justify-center text-teal-600">
              <Droplet className="w-4 h-4" />
            </div>
            <div>
              <h3 className="text-xs font-black text-slate-900 dark:text-white uppercase tracking-tight">Oxygen Saturation</h3>
              <p className="text-[9px] text-slate-400 font-bold uppercase tracking-widest">SpO2 (%)</p>
            </div>
          </div>
          <div className="h-[150px] w-full">
            <ResponsiveContainer width="100%" height="100%">
              <LineChart data={data} margin={{ top: 5, right: 10, left: -20, bottom: 0 }}>
                <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="#e2e8f0" className="dark:stroke-slate-800" />
                <XAxis dataKey="date" hide />
                <YAxis axisLine={false} tickLine={false} tick={{ fontSize: 9, fill: '#94a3b8' }} domain={[90, 100]} />
                <Tooltip content={<CustomTooltip />} />
                <Line 
                  type="monotone" 
                  dataKey="spO2Percent" 
                  name="SpO2" 
                  stroke="#0d9488" 
                  strokeWidth={3} 
                  dot={{ r: 4, fill: '#0d9488', strokeWidth: 2, stroke: '#fff' }}
                  activeDot={{ r: 6 }}
                />
              </LineChart>
            </ResponsiveContainer>
          </div>
        </div>
      </div>
    </div>
  );
};
