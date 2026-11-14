/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobile quick triage (api.outpatient_clinical, D226): (a) OFF => offline createPreconsult unchanged; (b) ON => POST /preconsults with
 * an Idempotency-Key and ONLY entered values (no invented symptom, duration, pain score, respiratory rate or weight); (c) error visible,
 * no offline write, retry reuses the key.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MobileAppSimulator } from '../MobileAppSimulator.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
const PC = '/api/v1/outpatient-clinical/preconsults';
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
function installApi(flagOn: boolean, postStatus = 201) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: { outpatient_clinical: flagOn } });
    if (r.path === PC && r.method === 'POST') return postStatus >= 400 ? reply(postStatus, { title: 'ERR', status: postStatus, detail: 'triage refused' }) : reply(201, { preconsult: { id: 'pc1' }, triageAcuity: 'routine' });
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const posts = (reqs: Req[]) => reqs.filter((r) => r.method === 'POST' && r.path === PC);
const submit = () => fireEvent.submit(screen.getByText('Save Vitals & Queue Patient').closest('form')!);
const goTriage = async () => {
  const btn = screen.getAllByRole('button').find((b) => /triage/i.test(b.textContent ?? ''));
  fireEvent.click(btn!);
  await screen.findByText('Save Vitals & Queue Patient');
};

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('Mobile quick triage', () => {
  it('(a) OFF: offline createPreconsult, no outpatient request', async () => {
    const reqs = installApi(false);
    const spy = vi.spyOn(offlineDb, 'createPreconsult');
    render(<MobileAppSimulator language="en" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    await goTriage();
    expect(screen.queryByLabelText('Pain score (0-10)')).toBeNull();
    submit();
    expect(spy).toHaveBeenCalledTimes(1);
    expect(posts(reqs)).toHaveLength(0);
  });

  it('(b) ON: server triage with only entered values', async () => {
    const reqs = installApi(true);
    const spy = vi.spyOn(offlineDb, 'createPreconsult');
    render(<MobileAppSimulator language="en" />);
    await goTriage();
    fireEvent.change(await screen.findByLabelText('Symptom duration'), { target: { value: '3' } });
    fireEvent.change(screen.getByLabelText('Pain score (0-10)'), { target: { value: '4' } });
    submit();
    await waitFor(() => expect(posts(reqs)).toHaveLength(1));
    const p = posts(reqs)[0];
    expect(p.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(p.body).toMatchObject({ durationValue: 3, durationUnit: 'days', painScore: 4, tookPriorMedication: false });
    expect(p.body.symptoms).not.toContain('Headache');
    expect(p.body.vitals).not.toHaveProperty('respiratoryRate');
    expect(p.body.vitals).not.toHaveProperty('weightKg');
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) ON: missing pain score refused locally; server error visible, retry reuses key, no offline write', async () => {
    const reqs = installApi(true, 503);
    const spy = vi.spyOn(offlineDb, 'createPreconsult');
    render(<MobileAppSimulator language="en" />);
    await goTriage();
    fireEvent.change(await screen.findByLabelText('Symptom duration'), { target: { value: '3' } });
    submit();
    expect(await screen.findByText(/pain score from 0 to 10/)).toBeInTheDocument();
    expect(posts(reqs)).toHaveLength(0);
    fireEvent.change(screen.getByLabelText('Pain score (0-10)'), { target: { value: '4' } });
    submit();
    expect(await screen.findByText(/Triage was not saved/)).toBeInTheDocument();
    submit();
    await waitFor(() => expect(posts(reqs)).toHaveLength(2));
    expect(posts(reqs)[0].headers['Idempotency-Key']).toBe(posts(reqs)[1].headers['Idempotency-Key']);
    expect(spy).not.toHaveBeenCalled();
  });
});
