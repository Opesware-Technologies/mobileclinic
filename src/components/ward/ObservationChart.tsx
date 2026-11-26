/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Observation chart for one admission: every nursing round over time (RR, SpO2, oxygen, BP, HR, temperature, AVPU, pain, NEWS2).
 * Cells are shaded by their NEWS2 parameter score (1-2 amber, 3 red) and each value shows its trend against the previous round.
 */
import React from 'react';
import type { NursingNote } from '../../types/index';
import { Badge, EmptyState, Table } from '../ui/index.tsx';
import {
  news2Label, news2OfVitals, scoreAvpu, scoreHeartRate, scoreRespiratoryRate, scoreSpO2Scale1, scoreSystolicBp, scoreTemperature, type Avpu,
} from './news2';

type V = Record<string, unknown>;
const n = (v: V | undefined, k: string): number | null => {
  const x = v?.[k];
  const num = typeof x === 'number' ? x : typeof x === 'string' && x.trim() !== '' ? Number(x) : NaN;
  return Number.isFinite(num) ? num : null;
};
const cellTone = (s: number | null) => (s === null || s === 0 ? '' : s >= 3 ? 'bg-red-100 text-red-900 font-semibold' : 'bg-amber-50 text-amber-900');

export const news2Tone = (score: number | null): 'neutral' | 'ok' | 'warn' | 'danger' => (score === null ? 'neutral' : score >= 7 ? 'danger' : score >= 5 ? 'warn' : 'ok');

const Trend: React.FC<{ now: number | null; prev: number | null; language: string }> = ({ now, prev, language }) => {
  if (now === null || prev === null || now === prev) return null;
  const up = now > prev;
  return <span className="ml-1 text-xs text-slate-500" aria-label={language === 'fr' ? (up ? 'en hausse' : 'en baisse') : (up ? 'rising' : 'falling')}>{up ? '↑' : '↓'}</span>;
};

export const ObservationChart: React.FC<{ notes: NursingNote[]; language: string; loading?: boolean }> = ({ notes, language, loading }) => {
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const rows = [...notes].filter((x) => x.vitals).sort((a, b) => b.timestamp.localeCompare(a.timestamp));
  if (loading) return <p role="status" className="text-sm text-slate-600">{tr('Loading rounds…', 'Chargement des tours…')}</p>;
  if (rows.length === 0) return <EmptyState title={tr('No observations recorded yet.', 'Aucune observation enregistrée.')} body={tr('Each saved nursing round adds a line here.', 'Chaque tour infirmier enregistré ajoute une ligne ici.')} />;
  const scores = rows.map((r) => news2OfVitals(r.vitals as V));
  const latest = scores[0];
  const previous = scores.find((s, i) => i > 0 && s !== null) ?? null;
  return (
    <div className="space-y-2">
      {latest !== null && previous !== null && latest > previous && (
        <p role="status" className="text-sm text-amber-900">{tr(`NEWS2 is rising: ${previous} → ${latest}.`, `Le NEWS2 augmente : ${previous} → ${latest}.`)}</p>
      )}
      <Table label={tr('Observation chart', 'Feuille de surveillance')} data-testid="observation-chart">
        <thead>
          <tr>
            <th scope="col">{tr('Time', 'Heure')}</th>
            <th scope="col">{tr('RR', 'FR')}</th>
            <th scope="col">SpO2</th>
            <th scope="col">O2</th>
            <th scope="col">{tr('BP', 'TA')}</th>
            <th scope="col">{tr('HR', 'FC')}</th>
            <th scope="col">{tr('Temp', 'Temp')}</th>
            <th scope="col">AVPU</th>
            <th scope="col">{tr('Pain', 'Douleur')}</th>
            <th scope="col">NEWS2</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((r, i) => {
            const v = r.vitals as V;
            const p = rows[i + 1]?.vitals as V | undefined;
            const rr = n(v, 'respiratoryRate'), spo2 = n(v, 'spO2Percent'), sbp = n(v, 'systolicBp'), dbp = n(v, 'diastolicBp'), hr = n(v, 'heartRate'), temp = n(v, 'temperatureC'), pain = n(v, 'painScore');
            const avpu = typeof v.avpu === 'string' ? (v.avpu as Avpu) : null;
            const o2 = typeof v.onSupplementalO2 === 'boolean' ? v.onSupplementalO2 : null;
            const score = scores[i];
            return (
              <tr key={r.id}>
                <td className="whitespace-nowrap tabular-nums">{new Date(r.timestamp).toLocaleString(language === 'fr' ? 'fr-FR' : 'en-GB', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}</td>
                <td className={`tabular-nums ${cellTone(rr === null ? null : scoreRespiratoryRate(rr))}`}>{rr ?? '—'}<Trend now={rr} prev={n(p, 'respiratoryRate')} language={language} /></td>
                <td className={`tabular-nums ${cellTone(spo2 === null ? null : scoreSpO2Scale1(spo2))}`}>{spo2 ?? '—'}<Trend now={spo2} prev={n(p, 'spO2Percent')} language={language} /></td>
                <td className={o2 ? 'bg-amber-50 text-amber-900' : ''}>{o2 === null ? '—' : o2 ? tr('Yes', 'Oui') : tr('Air', 'Air')}{o2 && typeof v.o2FlowLPerMin === 'number' ? ` ${v.o2FlowLPerMin} L` : ''}</td>
                <td className={`whitespace-nowrap tabular-nums ${cellTone(sbp === null ? null : scoreSystolicBp(sbp))}`}>{sbp ?? '—'}{dbp !== null ? `/${dbp}` : ''}<Trend now={sbp} prev={n(p, 'systolicBp')} language={language} /></td>
                <td className={`tabular-nums ${cellTone(hr === null ? null : scoreHeartRate(hr))}`}>{hr ?? '—'}<Trend now={hr} prev={n(p, 'heartRate')} language={language} /></td>
                <td className={`tabular-nums ${cellTone(temp === null ? null : scoreTemperature(temp))}`}>{temp ?? '—'}<Trend now={temp} prev={n(p, 'temperatureC')} language={language} /></td>
                <td className={cellTone(avpu ? scoreAvpu(avpu) : null)} title={avpu ? news2Label(language, avpu) : undefined}>{avpu ?? '—'}</td>
                <td className={`tabular-nums ${pain !== null && pain >= 7 ? 'bg-amber-50 text-amber-900' : ''}`}>{pain ?? '—'}</td>
                <td>{score === null ? '—' : <Badge tone={news2Tone(score)}>{score}</Badge>}</td>
              </tr>
            );
          })}
        </tbody>
      </Table>
    </div>
  );
};
