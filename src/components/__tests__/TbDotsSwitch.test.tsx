/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * TB DOTS (api.specialties): OFF => "needs server mode" (the device has no TB register; nothing in localStorage), no specialties call; ON => typed client, no invented defaults
 * (the clinician must choose phase and GeneXpert result), write error visible, retry reuses the key. Synthetic data only.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { SpecializedClinics } from '../SpecializedClinics.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
const TB = '/api/v1/specialties/tb-dots-records';
const rec = { id: 'tb-srv', patientId: 'p-101', enrollmentDate: '2026-11-01', phase: 'Intensive (2HRZE)', geneXpertStatus: 'MTB Detected / RIF Sensitive', adherencePct: 90, status: 'active', version: 1 };
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
function installApi(flagOn: boolean, postStatus = 201) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: { specialties: flagOn } });
    if (r.path.startsWith(TB)) {
      if (r.method === 'POST') return postStatus < 300 ? reply(201, rec) : reply(postStatus, { title: 'ERR', status: postStatus, detail: 'tb write refused' });
      return reply(200, { items: [rec], nextCursor: null });
    }
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); Element.prototype.scrollIntoView = vi.fn(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

const openTb = async (reqs: Req[]) => {
  await waitFor(() => expect(reqs.some((r) => r.path.startsWith('/api/v1/platform'))).toBe(true));
  await new Promise((r) => setTimeout(r, 30));
  fireEvent.click(screen.getByText(/^Tuberculosis DOTS \(\d+\)$/));
  fireEvent.click(screen.getByText('Enroll Patient in TB'));
};
// No patient is pre-selected: the clinician picks one.
const pickPatient = () => {
  const sel = document.getElementById('enrol-patient') as HTMLSelectElement;
  fireEvent.change(sel, { target: { value: sel.options[1].value } });
};

describe('TB DOTS switch', () => {
  it('flag OFF: TB DOTS needs server mode; no seeded records, no browser storage, no specialties call', async () => {
    const reqs = installApi(false);
    render(<SpecializedClinics language="en" onSelectPatientForConsult={vi.fn()} />);
    await openTb(reqs);
    expect(screen.getByTestId('tb-needs-server')).toBeInTheDocument();
    expect(screen.getByText('Tuberculosis DOTS (0)')).toBeInTheDocument();
    expect((screen.getByText('Enroll Patient in TB').closest('button') as HTMLButtonElement).disabled).toBe(true);
    expect(screen.queryByText('Confirm Enrollment')).toBeNull();
    expect(window.localStorage.getItem('mobileemr_tb_dots_v1')).toBeNull();
    expect(reqs.some((r) => r.path.startsWith('/api/v1/specialties'))).toBe(false);
  });

  it('flag ON: lists from server; enrolment needs explicit choices, then POSTs with an Idempotency-Key', async () => {
    const reqs = installApi(true);
    render(<SpecializedClinics language="en" onSelectPatientForConsult={vi.fn()} />);
    await openTb(reqs);
    await waitFor(() => expect(reqs.some((r) => r.method === 'GET' && r.path.startsWith(TB))).toBe(true));
    pickPatient();
    fireEvent.change(screen.getByLabelText('DOTS phase'), { target: { value: 'Continuation (4HR)' } });
    fireEvent.change(screen.getByLabelText('GeneXpert result'), { target: { value: 'Smear Negative / Clinical TB' } });
    fireEvent.click(screen.getByText('Confirm Enrollment'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST')).toBe(true));
    const p = reqs.find((r) => r.method === 'POST')!;
    expect(p.path).toBe(TB);
    expect(p.body.phase).toBe('Continuation (4HR)');
    expect(p.body.geneXpertStatus).toBe('Smear Negative / Clinical TB');
    expect(p.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect('adherencePct' in p.body).toBe(false); // never an invented clinical number: the server default applies
    expect(window.localStorage.getItem('mobileemr_tb_dots_v1')).toBeNull();
  });

  it('flag ON + nothing chosen: no request is sent', async () => {
    const reqs = installApi(true);
    render(<SpecializedClinics language="en" onSelectPatientForConsult={vi.fn()} />);
    await openTb(reqs);
    expect((screen.getByLabelText('DOTS phase') as HTMLSelectElement).value).toBe('');
    fireEvent.click(screen.getByText('Confirm Enrollment'));
    expect(reqs.some((r) => r.method === 'POST')).toBe(false);
  });

  it('flag ON + write error: visible, no offline write, retry reuses the key', async () => {
    const reqs = installApi(true, 500);
    render(<SpecializedClinics language="en" onSelectPatientForConsult={vi.fn()} />);
    await openTb(reqs);
    pickPatient();
    fireEvent.change(screen.getByLabelText('DOTS phase'), { target: { value: 'Intensive (2HRZE)' } });
    fireEvent.change(screen.getByLabelText('GeneXpert result'), { target: { value: 'MTB Detected / RIF Sensitive' } });
    fireEvent.click(screen.getByText('Confirm Enrollment'));
    expect(await screen.findByText('tb write refused')).toBeInTheDocument();
    fireEvent.click(screen.getByText('Confirm Enrollment'));
    await waitFor(() => expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(2));
    const [a, b] = reqs.filter((r) => r.method === 'POST');
    expect(a.headers['Idempotency-Key']).toBe(b.headers['Idempotency-Key']);
    expect(window.localStorage.getItem('mobileemr_tb_dots_v1')).toBeNull();
  });
});
