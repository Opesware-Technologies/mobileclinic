/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client + hook for the read-only vitals history (/api/v1/outpatient-clinical/patients/{id}/vitals-history, flag api.outpatient_clinical).
 * Values the server did not record stay absent (undefined): nothing is defaulted or interpolated. Flag OFF: the screens keep the offline source.
 */
import { useEffect, useState } from 'react';
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls, toProblemInfo } from './apiCommon';
import { useModuleApi } from './moduleSource';

type S = components['schemas'];
export type VitalsHistoryPoint = S['VitalsHistoryPoint'];
export type VitalsHistoryPage = S['VitalsHistoryPage'];

export function createVitalsHistoryApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/outpatient-clinical');
  return { list: (patientId: string, o: ListOptions = {}) => m.get<VitalsHistoryPage>(`/patients/${enc(patientId)}/vitals-history`, o) };
}

/** Same row shape the trend charts already draw from the offline store. */
export interface TrendRow {
  date: string; source?: 'triage' | 'encounter'; recordedAt?: string;
  systolicBp?: number; diastolicBp?: number; heartRate?: number; respiratoryRate?: number;
  temperatureC?: number; spO2Percent?: number; bloodGlucoseMgDl?: number; weightKg?: number;
}

const num = (v: number | null | undefined) => (typeof v === 'number' ? v : undefined);

/** Server order is newest first; charts need oldest first. A null stays undefined (a gap), never 0 or an estimate. */
export function toTrendRows(items: VitalsHistoryPoint[]): TrendRow[] {
  return [...items].reverse().map((p) => ({
    date: p.recordedAt.slice(0, 10), source: p.source, recordedAt: p.recordedAt,
    systolicBp: num(p.vitals.systolicBp), diastolicBp: num(p.vitals.diastolicBp), heartRate: num(p.vitals.heartRate),
    respiratoryRate: num(p.vitals.respiratoryRate), temperatureC: num(p.vitals.temperatureC), spO2Percent: num(p.vitals.spO2Percent),
    bloodGlucoseMgDl: num(p.vitals.bloodGlucoseMgDl), weightKg: num(p.vitals.weightKg),
  }));
}

export interface VitalsHistoryState {
  /** null = flag OFF or the read failed: use the offline copy. */
  rows: TrendRow[] | null;
  loading: boolean;
  /** Visible reason the server copy could not be loaded (the offline copy is shown instead). */
  error: string | null;
  fromServer: boolean;
}

export function usePatientVitalsHistory(patientId: string): VitalsHistoryState {
  const api = useModuleApi('outpatient_clinical', createVitalsHistoryApi);
  const [st, setSt] = useState<{ rows: TrendRow[] | null; error: string | null; done: boolean }>({ rows: null, error: null, done: false });
  useEffect(() => {
    if (!api) { setSt({ rows: null, error: null, done: false }); return; }
    let live = true;
    setSt({ rows: null, error: null, done: false });
    (async () => {
      const all: VitalsHistoryPoint[] = [];
      let cursor: string | undefined;
      for (let i = 0; i < 20; i++) {
        const page = await api.list(patientId, { cursor, limit: 100 });
        all.push(...page.items);
        if (!page.nextCursor) break;
        cursor = page.nextCursor;
      }
      return all;
    })().then(
      (all) => { if (live) setSt({ rows: toTrendRows(all), error: null, done: true }); },
      (e) => { if (live) setSt({ rows: null, error: toProblemInfo(e).message, done: true }); },
    );
    return () => { live = false; };
  }, [api, patientId]);
  return { rows: st.rows, loading: !!api && !st.done, error: st.error, fromServer: st.rows !== null };
}
