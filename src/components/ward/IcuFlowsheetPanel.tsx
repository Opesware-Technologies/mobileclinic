/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * ICU flowsheet of an intensive-care admission (POST/GET /inpatient-acute/icu-flowsheets; record: admin or clinician). Every score and setting is entered by the
 * clinician (nothing is defaulted) and checked against its clinical range; the bed code is the admission's bed. Server only: device-only mode says so.
 */
import React, { useEffect, useState } from 'react';
import type { InpatientAdmission } from '../../types/index';
import type { IcuFlowsheet, IcuFlowsheetRequest } from '../../api/inpatientApi';
import type { useInpatientSource } from '../../api/inpatientDataSource';
import { collectAll } from '../../api/apiCommon';
import { errorMessage, useIdempotencyKeys } from '../../api/dataSourceCommon';
import { Button, FormField, Table, controlCls } from '../ui/index.tsx';
import { NeedsServer } from './NursingFormsPanels';

type Src = ReturnType<typeof useInpatientSource>;
const fieldCls = `${controlCls} min-h-10`;
type NumKey = 'sofaScore' | 'apacheIiScore' | 'rassSedationScore' | 'fio2Pct' | 'peepCmH2o' | 'fluidBalanceMl24h';
const RANGES: Record<NumKey, [number, number, boolean]> = {
  sofaScore: [0, 24, true], apacheIiScore: [0, 71, true], rassSedationScore: [-5, 4, true], fio2Pct: [21, 100, true], peepCmH2o: [0, 30, false], fluidBalanceMl24h: [-20000, 20000, true],
};
const MODES: IcuFlowsheetRequest['ventilatorMode'][] = ['ROOM_AIR', 'HFNC', 'CPAP', 'SIMV'];
const UNITS: IcuFlowsheetRequest['unitType'][] = ['ICU', 'HDU', 'NICU'];

export const IcuFlowsheetPanel: React.FC<{ src: Src; admission: InpatientAdmission; bedLabel: string; language: string; canWrite: boolean }> = ({ src, admission, bedLabel, language, canWrite }) => {
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const keys = useIdempotencyKeys();
  const [f, setF] = useState<Record<string, string>>({});
  const [rows, setRows] = useState<IcuFlowsheet[] | null>(null);
  const [loadErr, setLoadErr] = useState<string | null>(null);
  const [err, setErr] = useState<string | null>(null);
  const [msg, setMsg] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [tick, setTick] = useState(0);
  const api = src.api;
  useEffect(() => {
    if (!api) return;
    let live = true;
    collectAll((cursor) => api.listIcuFlowsheets({ patientId: admission.patientId, cursor, limit: 100 })).then(
      (l) => { if (live) { setRows([...l].sort((a, b) => b.recordedAt.localeCompare(a.recordedAt))); setLoadErr(null); } },
      (e) => { if (live) { setRows(null); setLoadErr(errorMessage(e)); } },
    );
    return () => { live = false; };
  }, [api, admission.patientId, tick]);
  if (src.mode !== 'api' || !api) return <NeedsServer language={language} what={tr('ICU flowsheet', 'Feuille de surveillance de réanimation')} />;

  const labels: Record<NumKey, string> = {
    sofaScore: tr('SOFA score (0-24)', 'Score SOFA (0-24)'), apacheIiScore: tr('APACHE II score (0-71)', 'Score APACHE II (0-71)'), rassSedationScore: tr('RASS sedation (-5 to +4)', 'Sédation RASS (-5 à +4)'),
    fio2Pct: tr('FiO2 (%)', 'FiO2 (%)'), peepCmH2o: tr('PEEP (cmH2O)', 'PEP (cmH2O)'), fluidBalanceMl24h: tr('Fluid balance, 24 h (mL)', 'Bilan hydrique, 24 h (mL)'),
  };
  const modeLabel = (m: string) => ({ ROOM_AIR: tr('Room air', 'Air ambiant'), HFNC: tr('High-flow nasal oxygen', 'Oxygène nasal à haut débit'), CPAP: 'CPAP', SIMV: 'SIMV' } as Record<string, string>)[m] ?? m;

  const save = async (e: React.FormEvent) => {
    e.preventDefault();
    const nums: Partial<Record<NumKey, number>> = {};
    for (const k of Object.keys(RANGES) as NumKey[]) {
      const [lo, hi, int] = RANGES[k];
      const raw = (f[k] ?? '').trim();
      const n = Number(raw);
      if (!raw || !Number.isFinite(n) || n < lo || n > hi || (int && !Number.isInteger(n))) { setErr(`${labels[k]}: ${tr(`enter ${int ? 'a whole number ' : ''}from ${lo} to ${hi}.`, `saisissez ${int ? 'un entier ' : ''}de ${lo} à ${hi}.`)}`); return; }
      nums[k] = n;
    }
    if (!f.unitType || !f.ventilatorMode) { setErr(tr('Choose the unit and the ventilation mode.', 'Choisissez l’unité et le mode ventilatoire.')); return; }
    const body: IcuFlowsheetRequest = {
      unitType: f.unitType as IcuFlowsheetRequest['unitType'], bedCode: bedLabel, patientId: admission.patientId, ventilatorMode: f.ventilatorMode as IcuFlowsheetRequest['ventilatorMode'],
      sofaScore: nums.sofaScore!, apacheIiScore: nums.apacheIiScore!, rassSedationScore: nums.rassSedationScore!, fio2Pct: nums.fio2Pct!, peepCmH2o: nums.peepCmH2o!, fluidBalanceMl24h: nums.fluidBalanceMl24h!,
      ...(f.unitType === 'NICU' ? { nicuPhototherapyActive: f.photo === 'true', kangarooMotherCare: f.kmc === 'true' } : {}),
    };
    setBusy(true); setErr(null); setMsg(null);
    try {
      await api.recordIcuFlowsheet(body, keys.keyFor(body)); keys.done(body);
      setF({}); setMsg(tr('Flowsheet entry saved.', 'Relevé enregistré.')); setTick((x) => x + 1);
    } catch (x) { setErr(`${tr('Flowsheet entry not saved', 'Relevé non enregistré')}: ${errorMessage(x)}`); } finally { setBusy(false); }
  };
  const fmt = (iso: string) => new Date(iso).toLocaleString(language === 'fr' ? 'fr-FR' : 'en-GB', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });

  return (
    <div className="space-y-6" data-testid="icu-flowsheet">
      {canWrite ? (
        <form noValidate onSubmit={save} className="space-y-3">
          <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 gap-3">
            <FormField label={tr('Unit', 'Unité')} required>
              {(p) => (
                <select {...p} value={f.unitType ?? ''} onChange={(e) => setF((o) => ({ ...o, unitType: e.target.value }))} className={fieldCls}>
                  <option value="">{tr('Choose', 'Choisir')}</option>
                  {UNITS.map((u) => <option key={u} value={u}>{u}</option>)}
                </select>
              )}
            </FormField>
            <FormField label={tr('Ventilation', 'Ventilation')} required>
              {(p) => (
                <select {...p} value={f.ventilatorMode ?? ''} onChange={(e) => setF((o) => ({ ...o, ventilatorMode: e.target.value }))} className={fieldCls}>
                  <option value="">{tr('Choose', 'Choisir')}</option>
                  {MODES.map((m) => <option key={m} value={m}>{modeLabel(m)}</option>)}
                </select>
              )}
            </FormField>
            {(Object.keys(RANGES) as NumKey[]).map((k) => (
              <FormField key={k} label={labels[k]} required>
                {(p) => <input {...p} type="number" inputMode="decimal" min={RANGES[k][0]} max={RANGES[k][1]} step={RANGES[k][2] ? 1 : 0.5} value={f[k] ?? ''} onChange={(e) => setF((o) => ({ ...o, [k]: e.target.value }))} className={`${fieldCls} tabular-nums`} />}
              </FormField>
            ))}
            {f.unitType === 'NICU' && (
              <>
                <label className="inline-flex items-center gap-2 text-sm min-h-10 self-end"><input type="checkbox" checked={f.photo === 'true'} onChange={(e) => setF((o) => ({ ...o, photo: String(e.target.checked) }))} className="w-4 h-4 accent-teal-700" />{tr('Phototherapy on', 'Photothérapie en cours')}</label>
                <label className="inline-flex items-center gap-2 text-sm min-h-10 self-end"><input type="checkbox" checked={f.kmc === 'true'} onChange={(e) => setF((o) => ({ ...o, kmc: String(e.target.checked) }))} className="w-4 h-4 accent-teal-700" />{tr('Kangaroo mother care', 'Méthode kangourou')}</label>
              </>
            )}
          </div>
          <p className="text-xs text-slate-600">{tr('Bed', 'Lit')} {bedLabel}</p>
          {err && <p role="alert" className="text-sm text-red-800">{err}</p>}
          {msg && <p role="status" className="text-sm text-emerald-800">{msg}</p>}
          <div className="flex justify-end"><Button type="submit" busy={busy}>{tr('Save flowsheet entry', 'Enregistrer le relevé')}</Button></div>
        </form>
      ) : <p className="text-sm text-slate-600">{tr('Your role can read the ICU flowsheet but not record it.', 'Votre rôle peut lire la feuille de réanimation mais pas la remplir.')}</p>}
      {loadErr ? <p className="text-sm text-red-800">{tr('Could not load the flowsheet', 'Impossible de charger la feuille')}: {loadErr}</p>
        : rows === null ? <p className="text-sm text-slate-500">{tr('Loading…', 'Chargement…')}</p>
          : rows.length === 0 ? <p className="text-sm text-slate-500">{tr('No flowsheet entry yet.', 'Aucun relevé pour le moment.')}</p>
            : (
              <Table label={tr('ICU flowsheet entries', 'Relevés de réanimation')}>
                <thead><tr>
                  <th scope="col">{tr('Time', 'Heure')}</th><th scope="col">SOFA</th><th scope="col">APACHE II</th><th scope="col">RASS</th>
                  <th scope="col">{tr('Ventilation', 'Ventilation')}</th><th scope="col">FiO2</th><th scope="col">{tr('PEEP', 'PEP')}</th><th scope="col">{tr('Balance', 'Bilan')}</th>
                </tr></thead>
                <tbody>
                  {rows.map((r) => (
                    <tr key={r.id} className="tabular-nums">
                      <td className="whitespace-nowrap">{fmt(r.recordedAt)}</td><td>{r.sofaScore ?? '—'}</td><td>{r.apacheIiScore ?? '—'}</td><td>{r.rassSedationScore ?? '—'}</td>
                      <td>{modeLabel(r.ventilatorMode)}</td><td>{r.fio2Pct != null ? `${r.fio2Pct}%` : '—'}</td><td>{r.peepCmH2o ?? '—'}</td><td>{r.fluidBalanceMl24h != null ? `${r.fluidBalanceMl24h} mL` : '—'}</td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            )}
    </div>
  );
};
