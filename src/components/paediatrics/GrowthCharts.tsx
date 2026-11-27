/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Growth charts for the saved measurements of one child: weight-for-age, height-for-age (length under 2 years), weight-for-height, and the
 * trend of the server z-scores with the WHO -3/-2/0/+2/+3 SD lines. No reference curve is bundled in the app (the clinic imports the WHO tables
 * on the server), so the charts plot the child's own measured points; the z-scores are the server's, saved with each measurement.
 * Weight-for-height has no server z-score indicator yet: its chart shows the measured points only.
 */
import React, { useMemo, useState } from 'react';
import { CartesianGrid, Legend, Line, LineChart, ReferenceLine, ResponsiveContainer, Scatter, ScatterChart, Tooltip, XAxis, YAxis } from 'recharts';
import type { GrowthAnswers } from '../../api/paediatricsApi';
import { ageInMonths } from '../../api/paediatricsApi';
import { Segmented } from '../ui/page.tsx';
import { EmptyState } from '../ui/index.tsx';
import { tr } from '../../i18n/wiringScreens';
import { indicatorLabel } from './labels.ts';

type View = 'wfa' | 'hfa' | 'wfh' | 'z';

export interface GrowthPoint { measuredOn: string; ageMonths: number | null; weightKg?: number; heightCm?: number; z: Record<string, number> }

/** Saved measurements -> chart points, oldest first; a value that was not measured stays absent (a gap, never 0). */
export function toGrowthPoints(rows: GrowthAnswers[], dob: string): GrowthPoint[] {
  return [...rows]
    .sort((a, b) => a.measuredOn.localeCompare(b.measuredOn))
    .map((r) => ({ measuredOn: r.measuredOn, ageMonths: ageInMonths(r.dateOfBirth || dob, r.measuredOn), weightKg: r.weightKg, heightCm: r.heightCm, z: r.zScores ?? {} }));
}

const Z_LINES = [-3, -2, 0, 2, 3];
const Z_COLOURS: Record<string, string> = { weight_for_age: '#0f766e', length_for_age: '#1d4f91', height_for_age: '#1d4f91', bmi_for_age: '#b45309', head_circumference_for_age: '#7c3aed' };

export const GrowthCharts: React.FC<{ language: string; rows: GrowthAnswers[]; dob: string }> = ({ language, rows, dob }) => {
  const t = tr(language);
  const [view, setView] = useState<View>('wfa');
  const pts = useMemo(() => toGrowthPoints(rows, dob), [rows, dob]);
  const zKeys = useMemo(() => Array.from(new Set(pts.flatMap((p) => Object.keys(p.z)))), [pts]);
  const withAge = pts.filter((p) => p.ageMonths !== null);

  const options = [
    { value: 'wfa' as const, label: indicatorLabel('weight_for_age', language) },
    { value: 'hfa' as const, label: t('Height/length-for-age', 'Taille pour l’âge') },
    { value: 'wfh' as const, label: indicatorLabel('weight_for_height', language) },
    { value: 'z' as const, label: t('z-score trend', 'Évolution des z-scores') },
  ];

  const body = () => {
    if (pts.length === 0) return <EmptyState title={t('No saved measurement yet', 'Aucune mesure enregistrée')} body={t('Saved measurements are plotted here.', 'Les mesures enregistrées sont tracées ici.')} />;
    if (view === 'wfh') {
      const data = pts.filter((p) => p.weightKg !== undefined && p.heightCm !== undefined).map((p) => ({ x: p.heightCm, y: p.weightKg, d: p.measuredOn }));
      if (data.length === 0) return <p className="text-sm text-slate-600">{t('No measurement has both weight and height.', 'Aucune mesure ne comporte à la fois le poids et la taille.')}</p>;
      return (
        <ResponsiveContainer width="100%" height={260}>
          <ScatterChart margin={{ top: 8, right: 16, bottom: 16, left: 0 }}>
            <CartesianGrid strokeDasharray="3 3" />
            <XAxis type="number" dataKey="x" name={t('Height (cm)', 'Taille (cm)')} unit=" cm" domain={['auto', 'auto']} />
            <YAxis type="number" dataKey="y" name={t('Weight (kg)', 'Poids (kg)')} unit=" kg" domain={['auto', 'auto']} />
            <Tooltip cursor={{ strokeDasharray: '3 3' }} />
            <Scatter name={indicatorLabel('weight_for_height', language)} data={data} fill="#0f766e" line />
          </ScatterChart>
        </ResponsiveContainer>
      );
    }
    if (view === 'z') {
      if (zKeys.length === 0) return <p className="text-sm text-slate-600">{t('No server z-score has been saved yet.', 'Aucun z-score serveur enregistré pour l’instant.')}</p>;
      const data = pts.map((p) => ({ d: p.measuredOn, ...p.z }));
      return (
        <ResponsiveContainer width="100%" height={260}>
          <LineChart data={data} margin={{ top: 8, right: 16, bottom: 16, left: 0 }}>
            <CartesianGrid strokeDasharray="3 3" />
            <XAxis dataKey="d" />
            <YAxis domain={[-5, 5]} ticks={Z_LINES} />
            <Tooltip />
            <Legend />
            {Z_LINES.map((z) => <ReferenceLine key={z} y={z} stroke={Math.abs(z) === 3 ? '#b91c1c' : Math.abs(z) === 2 ? '#d97706' : '#64748b'} strokeDasharray={z === 0 ? undefined : '4 4'} />)}
            {zKeys.map((k) => <Line key={k} type="monotone" dataKey={k} name={indicatorLabel(k, language)} stroke={Z_COLOURS[k] ?? '#334155'} connectNulls dot />)}
          </LineChart>
        </ResponsiveContainer>
      );
    }
    const key = view === 'wfa' ? 'weightKg' : 'heightCm';
    const data = withAge.filter((p) => p[key] !== undefined).map((p) => ({ x: p.ageMonths, y: p[key], d: p.measuredOn }));
    if (data.length === 0) return <p className="text-sm text-slate-600">{t('No value recorded for this chart.', 'Aucune valeur enregistrée pour ce graphique.')}</p>;
    return (
      <ResponsiveContainer width="100%" height={260}>
        <ScatterChart margin={{ top: 8, right: 16, bottom: 16, left: 0 }}>
          <CartesianGrid strokeDasharray="3 3" />
          <XAxis type="number" dataKey="x" name={t('Age (months)', 'Âge (mois)')} unit={t(' mo', ' mois')} domain={['auto', 'auto']} />
          <YAxis type="number" dataKey="y" name={key === 'weightKg' ? t('Weight', 'Poids') : t('Height', 'Taille')} unit={key === 'weightKg' ? ' kg' : ' cm'} domain={['auto', 'auto']} />
          <Tooltip cursor={{ strokeDasharray: '3 3' }} />
          <Scatter name={options.find((o) => o.value === view)!.label} data={data} fill="#1d4f91" line />
        </ScatterChart>
      </ResponsiveContainer>
    );
  };

  return (
    <div className="space-y-2" data-testid="paed-growth-charts">
      <Segmented value={view} onChange={setView} options={options} label={t('Growth chart', 'Courbe de croissance')} />
      <div className="min-h-[200px]">{body()}</div>
      <p className="text-xs text-slate-600">
        {t('The child’s measured points. z-scores come from the WHO tables your clinic imported on the server; no reference curve is built into the app.',
          'Points mesurés de l’enfant. Les z-scores viennent des tables OMS importées par votre clinique sur le serveur ; aucune courbe de référence n’est intégrée à l’application.')}
      </p>
    </div>
  );
};
