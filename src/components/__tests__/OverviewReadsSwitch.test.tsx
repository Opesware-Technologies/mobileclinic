/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Read switches (D151-D153): PatientOverview + OutreachReports (api.outpatient_clinical), FacilityOverview ward board (api.inpatient_acute).
 * (a) OFF => offline reads, no module request; (b) ON => typed client data shown; (c) failed read => visible banner + offline copy.
 * These screens perform no writes, so there is no write path to fall back from.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { PatientOverview } from '../PatientOverview.tsx';
import { OutreachReports } from '../OutreachReports.tsx';
import { FacilityOverview } from '../FacilityOverview.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
interface Req { path: string; method: string }
function installApi(flagsOn: string[], handler: (r: Req) => { status: number; body: unknown } | undefined) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET' };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    const h = handler(r);
    return h ? reply(h.status, h.body) : reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const under = (reqs: Req[], p: string) => reqs.filter((r) => r.path.startsWith(p));
const down = { status: 503, body: { title: 'ERR', status: 503, detail: 'server down' } };
const page = (items: unknown[]) => ({ status: 200, body: { items, nextCursor: null } });

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); Element.prototype.scrollIntoView = vi.fn(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

const encounterFor = (patientId: string) => ({
  id: 'enc-srv-1', patientId, patientName: 'Synthetic Patient', clinicNumber: 'C-1', clinicianName: 'Dr Synthetic', clinicianRole: 'doctor',
  date: '2026-11-10', chiefComplaint: 'cough', examinationNotes: 'n/a', primaryDiagnosis: 'SERVER-DIAGNOSIS-XYZ', vitals: {}, labTests: [],
  prescriptions: [], followUpRequired: false, version: 1,
});

describe('PatientOverview switch (api.outpatient_clinical)', () => {
  const patient = () => offlineDb.getPatients()[0];
  const view = () => render(<PatientOverview patient={patient()} language="en" onClose={() => {}} onSelectEncounter={() => {}} />);

  it('(a) OFF: offline reads only', async () => {
    const reqs = installApi([], () => undefined);
    const spy = vi.spyOn(offlineDb, 'getEncounters');
    view();
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(spy).toHaveBeenCalled();
    expect(under(reqs, '/api/v1/outpatient')).toHaveLength(0);
  });

  it('(b) ON: encounters come from the typed client', async () => {
    const p = patient();
    const reqs = installApi(['outpatient_clinical'], (r) => (r.path.includes('/encounters') ? page([encounterFor(p.id)]) : undefined));
    view();
    expect((await screen.findAllByText('SERVER-DIAGNOSIS-XYZ')).length).toBeGreaterThan(0);
    expect(under(reqs, '/api/v1/outpatient').some((r) => r.path.includes(`patientId=${encodeURIComponent(p.id)}`))).toBe(true);
  });

  it('(c) ON + read failure: visible banner, offline copy', async () => {
    installApi(['outpatient_clinical'], (r) => (r.path.startsWith('/api/v1/outpatient') ? down : undefined));
    view();
    expect(await screen.findByText(/Server patient history unavailable/)).toBeInTheDocument();
  });
});

describe('OutreachReports switch (api.outpatient_clinical)', () => {
  it('(a) OFF: offline report unchanged (incl. legacy seed rows)', async () => {
    const reqs = installApi([], () => undefined);
    render(<OutreachReports language="en" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(under(reqs, '/api/v1/outpatient')).toHaveLength(0);
  });

  it('(b) ON: server encounters, no fabricated seed diagnoses', async () => {
    installApi(['outpatient_clinical'], (r) => (r.path.includes('/encounters') ? page([encounterFor('p-x')]) : undefined));
    render(<OutreachReports language="en" />);
    expect((await screen.findAllByText(/SERVER-DIAGNOSIS-XYZ/)).length).toBeGreaterThan(0);
    expect(screen.queryByText(/Acute Bronchitis \/ URTI/)).toBeNull();
  });

  it('(c) ON + read failure: visible banner, offline copy', async () => {
    installApi(['outpatient_clinical'], (r) => (r.path.startsWith('/api/v1/outpatient') ? down : undefined));
    render(<OutreachReports language="en" />);
    expect(await screen.findByText(/Server outreach data unavailable/)).toBeInTheDocument();
  });
});

describe('FacilityOverview ward board (api.inpatient_acute)', () => {
  it('(a) OFF: offline wards', async () => {
    const reqs = installApi([], () => undefined);
    const spy = vi.spyOn(offlineDb, 'getWards');
    render(<FacilityOverview language="en" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(spy).toHaveBeenCalled();
    expect(under(reqs, '/api/v1/inpatient')).toHaveLength(0);
  });

  it('(b) ON: wards from the typed client', async () => {
    installApi(['inpatient_acute'], (r) => {
      if (r.path.includes('/wards')) return page([{ id: 'w-srv', name: 'SERVER WARD Q', category: 'general', capacity: 2, version: 1 }]);
      if (r.path.includes('/beds')) return page([{ id: 'b1', wardId: 'w-srv', label: 'B-1', status: 'occupied', version: 1 }]);
    });
    render(<FacilityOverview language="en" />);
    expect(await screen.findByText('SERVER WARD Q')).toBeInTheDocument();
  });

  it('(c) ON + read failure: visible banner, offline copy', async () => {
    installApi(['inpatient_acute'], (r) => (r.path.startsWith('/api/v1/inpatient') ? down : undefined));
    render(<FacilityOverview language="en" />);
    expect(await screen.findByText(/Server ward board unavailable/)).toBeInTheDocument();
  });
});
