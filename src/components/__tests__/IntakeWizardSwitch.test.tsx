/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * ClinicalIntakeWizard (D228): (a) OFF => offline preconsult + encounter; (b) ON => server triage then encounter (keys sent, no
 * invented diagnosis/notes); (c) encounter failure is visible with what was saved, retry does NOT repeat the triage, no offline write.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { ClinicalIntakeWizard } from '../ClinicalIntakeWizard.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
const OP = '/api/v1/outpatient-clinical';
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
function installApi(flagOn: boolean, encounterStatuses: number[] = [201]) {
  const reqs: Req[] = [];
  let enc = 0;
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: { outpatient_clinical: flagOn } });
    if (r.method === 'POST' && r.path === `${OP}/preconsults`) return reply(201, { preconsult: { id: 'pc-srv' }, score: {}, alerts: [] });
    if (r.method === 'POST' && r.path === `${OP}/encounters`) {
      const st = encounterStatuses[Math.min(enc++, encounterStatuses.length - 1)];
      return st >= 400 ? reply(st, { title: 'ERR', status: st, detail: 'encounter refused' })
        : reply(201, { encounter: { id: 'e1', patientId: r.body.patientId, patientName: 'x', clinicNumber: 'c', clinicianName: 'n', clinicianRole: 'doctor', date: '2026-11-14', chiefComplaint: 'c', examinationNotes: 'e', primaryDiagnosis: 'p', vitals: {}, labTests: [], prescriptions: [], followUpRequired: false, version: 1 }, followUp: null, closedVisits: 0 });
    }
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const posts = (reqs: Req[], p: string) => reqs.filter((r) => r.method === 'POST' && r.path === `${OP}${p}`);
const next = () => fireEvent.click(screen.getByText('Continue'));
async function walk(fill: boolean) {
  const first = offlineDb.getPatients()[0];
  fireEvent.click((await screen.findAllByText(first.fullName))[0]);
  next(); next(); // patient -> vitals -> assessment
  if (fill) {
    fireEvent.change(screen.getByPlaceholderText('Primary reason for clinical presentation...'), { target: { value: 'Fever 3 days' } });
    fireEvent.change(screen.getByPlaceholderText('Structured clinical exam findings...'), { target: { value: 'Febrile, alert' } });
  }
  next(); // -> diagnosis
  if (fill) fireEvent.change(screen.getByPlaceholderText(/B50.9 Plasmodium/), { target: { value: 'Malaria, clinical' } });
  next(); // -> summary
}
const commit = () => fireEvent.click(screen.getByText('Commit Encounter & Triage'));

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('ClinicalIntakeWizard switch', () => {
  it('(a) OFF: offline preconsult + encounter, no outpatient request', async () => {
    const reqs = installApi(false);
    const pc = vi.spyOn(offlineDb, 'createPreconsult');
    const en = vi.spyOn(offlineDb, 'createEncounter');
    render(<ClinicalIntakeWizard />);
    await walk(false);
    commit();
    expect(pc).toHaveBeenCalledTimes(1);
    expect(en).toHaveBeenCalledTimes(1);
    expect(reqs.filter((r) => r.path.startsWith(OP) && r.method === 'POST')).toHaveLength(0);
  });

  it('(b) ON: required fields enforced, then triage + encounter on the server', async () => {
    const reqs = installApi(true);
    const en = vi.spyOn(offlineDb, 'createEncounter');
    render(<ClinicalIntakeWizard />);
    await waitFor(() => expect(reqs.some((r) => r.path.startsWith('/api/v1/platform'))).toBe(true));
    await walk(true);
    commit();
    expect(await screen.findByText(/symptom duration/)).toBeInTheDocument();
    expect(posts(reqs, '/preconsults')).toHaveLength(0);
    fireEvent.change(screen.getByLabelText('Symptom duration'), { target: { value: '3' } });
    commit();
    expect(await screen.findByText(/saved on the server/)).toBeInTheDocument();
    expect(posts(reqs, '/preconsults')[0].headers['Idempotency-Key']).toMatch(/\S{8,}/);
    const e = posts(reqs, '/encounters')[0];
    expect(e.body).toMatchObject({ preconsultId: 'pc-srv', primaryDiagnosis: 'Malaria, clinical', examinationNotes: 'Febrile, alert' });
    expect(en).not.toHaveBeenCalled();
  });

  it('(c) ON: encounter failure visible; retry resumes without repeating triage; nothing offline', async () => {
    const reqs = installApi(true, [503, 201]);
    const pc = vi.spyOn(offlineDb, 'createPreconsult');
    render(<ClinicalIntakeWizard />);
    await waitFor(() => expect(reqs.some((r) => r.path.startsWith('/api/v1/platform'))).toBe(true));
    await walk(true);
    fireEvent.change(screen.getByLabelText('Symptom duration'), { target: { value: '3' } });
    commit();
    expect(await screen.findByText(/Saved so far: triage\. Failed/)).toBeInTheDocument();
    commit();
    expect(await screen.findByText(/saved on the server/)).toBeInTheDocument();
    expect(posts(reqs, '/preconsults')).toHaveLength(1);
    const [a, b] = posts(reqs, '/encounters');
    expect(a.headers['Idempotency-Key']).toBe(b.headers['Idempotency-Key']);
    expect(pc).not.toHaveBeenCalled();
  });
});
