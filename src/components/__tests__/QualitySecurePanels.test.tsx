/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * api.quality_incidents / api.secure_comms: OFF => no UI and no module request; ON => calls via mocked fetch.
 */
import React from 'react';
import { describe, it, expect, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QualityIncidentsPanel } from '../QualityIncidentsPanel.tsx';
import { SecureCommsPanel } from '../SecureCommsPanel.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
const Q = '/api/v1/governance';
const S = '/api/v1/patient-engagement/secure-comms';
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
function installApi(flagsOn: string[]) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    if (r.method === 'POST') return reply(201, {});
    if (r.path.startsWith(`${Q}/quality-severity-levels`)) return reply(200, { items: [] });
    if (r.path.startsWith(`${Q}/quality-incidents`)) return reply(200, { items: [{ id: 'i1', facilityId: 'f1', type: 'near_miss', anonymous: false, occurredAt: 'x', description: 'Synthetic spill', status: 'reported', createdAt: 'x', updatedAt: 'x', version: 1 }], nextCursor: null });
    if (r.path.startsWith(`${S}/threads`)) return reply(200, { items: [{ id: 't1', title: 'Synthetic ward thread', channelId: 'c', createdBy: 'u', createdAt: 'x', open: true, version: 1 }], nextCursor: null });
    return reply(404, {});
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('QualityIncidentsPanel', () => {
  it('OFF: renders nothing and makes no module request', async () => {
    const reqs = installApi([]);
    render(<QualityIncidentsPanel />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(screen.queryByTestId('quality-incidents-panel')).toBeNull();
    expect(reqs.filter((r) => r.path.startsWith(Q))).toHaveLength(0);
  });
  it('ON: lists and reports an incident with an Idempotency-Key', async () => {
    const reqs = installApi(['quality_incidents']);
    render(<QualityIncidentsPanel />);
    expect(await screen.findByText(/Synthetic spill/)).toBeTruthy();
    fireEvent.change(screen.getByLabelText('Incident facility'), { target: { value: 'f1' } });
    fireEvent.change(screen.getByLabelText('Incident occurred at'), { target: { value: '2026-01-05T08:30' } });
    fireEvent.change(screen.getByLabelText('Incident description'), { target: { value: 'Wet floor' } });
    fireEvent.click(screen.getByText('Report incident'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST')).toBe(true));
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.path).toBe(`${Q}/quality-incidents`);
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toMatchObject({ facilityId: 'f1', type: 'near_miss', description: 'Wet floor' });
  });
  it('ON: opening an incident reads its CAPAs and triage sends If-Match', async () => {
    const reqs = installApi(['quality_incidents']);
    render(<QualityIncidentsPanel />);
    fireEvent.click(await screen.findByText(/Synthetic spill/));
    await waitFor(() => expect(reqs.some((r) => r.path === `${Q}/quality-incidents/i1/capas`)).toBe(true));
    fireEvent.click(await screen.findByText('Start investigation'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path === `${Q}/quality-incidents/i1/investigation`)).toBe(true));
    expect(reqs.find((r) => r.path.endsWith('/investigation'))!.headers['If-Match']).toBe('1');
  });
});

describe('SecureCommsPanel', () => {
  it('OFF: renders nothing and makes no module request', async () => {
    const reqs = installApi([]);
    render(<SecureCommsPanel />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(screen.queryByTestId('secure-comms-panel')).toBeNull();
    expect(reqs.filter((r) => r.path.startsWith(S))).toHaveLength(0);
  });
  it('ON: lists threads and starts one with an Idempotency-Key', async () => {
    const reqs = installApi(['secure_comms']);
    render(<SecureCommsPanel />);
    expect(await screen.findByText(/Synthetic ward thread/)).toBeTruthy();
    fireEvent.change(screen.getByLabelText('Thread title'), { target: { value: 'Handover' } });
    fireEvent.change(screen.getByLabelText('Thread recipients'), { target: { value: 'u2' } });
    fireEvent.click(screen.getByText('Start thread'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST')).toBe(true));
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.path).toBe(`${S}/threads`);
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toEqual({ title: 'Handover', members: [{ actorId: 'u2' }] });
  });
  it('ON: opening a thread reads its messages', async () => {
    const reqs = installApi(['secure_comms']);
    render(<SecureCommsPanel />);
    fireEvent.click(await screen.findByText(/Synthetic ward thread/));
    await waitFor(() => expect(reqs.some((r) => r.path.startsWith(`${S}/threads/t1/messages`))).toBe(true));
  });
});
