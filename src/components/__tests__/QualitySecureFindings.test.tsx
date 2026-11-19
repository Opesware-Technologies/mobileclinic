/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Review fixes for the api.quality_incidents / api.secure_comms panels (mocked fetch).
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
type Res = { status: number; body: unknown } | undefined;
type Handler = (r: Req) => Res | Promise<Res>;
function install(flag: string, handler: Handler) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: { [flag]: true } });
    const h = await handler(r);
    return h ? reply(h.status, h.body) : reply(404, {});
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

const inc = (id: string) => ({ id, facilityId: 'f1', type: 'near_miss', anonymous: false, occurredAt: 'x', description: `Incident ${id}`, status: 'reported', createdAt: 'x', updatedAt: 'x', version: 1 });
const rca = (id: string, f: string, r: string) => ({ incidentId: id, findings: f, rootCauses: r, completedBy: 'u', completedAt: 'x', updatedAt: 'x' });

describe('QualityIncidentsPanel review fixes', () => {
  const base: Handler = (r) => {
    if (r.path.startsWith(`${Q}/quality-severity-levels`)) return { status: 200, body: { items: [] } };
    if (r.method === 'GET' && r.path === `${Q}/quality-incidents?limit=100`) return { status: 200, body: { items: [inc('a'), inc('b')], nextCursor: null } };
    if (r.path.endsWith('/capas')) return { status: 200, body: { items: [] } };
    return undefined;
  };
  it('switching incidents resets RCA fields and loads the selected RCA; save is blocked until loaded', async () => {
    const reqs = install('quality_incidents', (r) => {
      if (r.method === 'GET' && r.path === `${Q}/quality-incidents/a/rca`) return { status: 200, body: rca('a', 'A find', 'A cause') };
      return base(r); // incident b has no RCA -> 404
    });
    render(<QualityIncidentsPanel />);
    fireEvent.click(await screen.findByText(/Incident a/));
    await waitFor(() => expect((screen.getByLabelText('RCA findings') as HTMLInputElement).value).toBe('A find'));
    fireEvent.click(screen.getByText(/Incident b/));
    await waitFor(() => expect(reqs.some((r) => r.path === `${Q}/quality-incidents/b/rca`)).toBe(true));
    await waitFor(() => expect((screen.getByLabelText('RCA findings') as HTMLInputElement).disabled).toBe(false));
    expect((screen.getByLabelText('RCA findings') as HTMLInputElement).value).toBe('');
    expect((screen.getByLabelText('RCA root causes') as HTMLInputElement).value).toBe('');
  });
  it('Save RCA is disabled when the RCA load fails', async () => {
    install('quality_incidents', (r) => (r.path.endsWith('/rca') ? { status: 500, body: {} } : base(r)));
    render(<QualityIncidentsPanel />);
    fireEvent.click(await screen.findByText(/Incident a/));
    expect(await screen.findByText(/Could not load RCA/)).toBeTruthy();
    expect((screen.getByText('Save RCA') as HTMLButtonElement).disabled).toBe(true);
  });
  it('retrying a report reuses occurredAt and the Idempotency-Key; success resets', async () => {
    let posts = 0;
    const reqs = install('quality_incidents', (r) => {
      if (r.method === 'POST' && r.path === `${Q}/quality-incidents`) { posts += 1; return posts === 1 ? { status: 503, body: {} } : { status: 201, body: inc('n') }; }
      return base(r);
    });
    render(<QualityIncidentsPanel />);
    await screen.findByText(/Incident a/);
    fireEvent.change(screen.getByLabelText('Incident facility'), { target: { value: 'f1' } });
    fireEvent.change(screen.getByLabelText('Incident occurred at'), { target: { value: '2026-01-05T08:30' } });
    fireEvent.change(screen.getByLabelText('Incident description'), { target: { value: 'Spill' } });
    fireEvent.click(screen.getByText('Report incident'));
    await screen.findByText(/Incident not saved/);
    await new Promise((r) => setTimeout(r, 15));
    fireEvent.click(screen.getByText('Report incident'));
    await waitFor(() => expect(posts).toBe(2));
    const p = reqs.filter((r) => r.method === 'POST');
    expect(p[1].body.occurredAt).toBe(p[0].body.occurredAt);
    expect(p[1].headers['Idempotency-Key']).toBe(p[0].headers['Idempotency-Key']);
  });
  it('CAPAs expose status updates with If-Match and a required completion note', async () => {
    const capa = { id: 'c1', incidentId: 'a', kind: 'corrective', description: 'Fix floor', ownerId: 'o', dueDate: '2030-01-01', status: 'in_progress', createdBy: 'u', createdAt: 'x', updatedAt: 'x', version: 4 };
    const reqs = install('quality_incidents', (r) => {
      if (r.path === `${Q}/quality-incidents/a/capas`) return { status: 200, body: { items: [capa] } };
      if (r.path.endsWith('/rca')) return { status: 404, body: {} };
      if (r.method === 'POST' && r.path === `${Q}/quality-capas/c1/status`) return { status: 200, body: { ...capa, status: 'done', version: 5 } };
      return base(r);
    });
    render(<QualityIncidentsPanel />);
    fireEvent.click(await screen.findByText(/Incident a/));
    fireEvent.click(await screen.findByText('Mark CAPA c1 done'));
    expect(await screen.findByText(/completion note is required/)).toBeTruthy();
    expect(reqs.some((r) => r.path.includes('quality-capas'))).toBe(false);
    fireEvent.change(screen.getByLabelText('Completion note c1'), { target: { value: 'Replaced' } });
    fireEvent.click(screen.getByText('Mark CAPA c1 done'));
    await waitFor(() => expect(reqs.some((r) => r.path === `${Q}/quality-capas/c1/status`)).toBe(true));
    const post = reqs.find((r) => r.path === `${Q}/quality-capas/c1/status`)!;
    expect(post.headers['If-Match']).toBe('4');
    expect(post.body).toEqual({ status: 'done', completionNote: 'Replaced' });
  });
  it('OFF: renders nothing and makes no module request', async () => {
    const reqs = install('other', () => undefined);
    render(<QualityIncidentsPanel />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(screen.queryByTestId('quality-incidents-panel')).toBeNull();
    expect(reqs.filter((r) => r.path.startsWith(Q))).toHaveLength(0);
  });
});

describe('SecureCommsPanel review fixes', () => {
  const thread = (id: string) => ({ id, title: `Thread ${id}`, channelId: 'c', createdBy: 'u', createdAt: 'x', open: true, version: 1 });
  const post = (id: string, text: string) => ({ id, senderName: 'S', text });
  it('requires recipients and sends members', async () => {
    const reqs = install('secure_comms', (r) => (r.path.startsWith(`${S}/threads`) ? { status: r.method === 'POST' ? 201 : 200, body: r.method === 'POST' ? thread('n') : { items: [] } } : undefined));
    render(<SecureCommsPanel />);
    await screen.findByTestId('secure-comms-panel');
    fireEvent.change(screen.getByLabelText('Thread title'), { target: { value: 'H' } });
    fireEvent.click(screen.getByText('Start thread'));
    expect(await screen.findByText(/recipient user id is required/)).toBeTruthy();
    expect(reqs.some((r) => r.method === 'POST')).toBe(false);
    fireEvent.change(screen.getByLabelText('Thread recipients'), { target: { value: 'u1, u2 u1' } });
    fireEvent.click(screen.getByText('Start thread'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST')).toBe(true));
    expect(reqs.find((r) => r.method === 'POST')!.body.members).toEqual([{ actorId: 'u1' }, { actorId: 'u2' }]);
  });
  it('a slow response for thread A cannot overwrite posts shown for thread B', async () => {
    let releaseA: () => void = () => {};
    const gateA = new Promise<void>((res) => { releaseA = res; });
    install('secure_comms', async (r) => {
      if (r.path === `${S}/threads?limit=100`) return { status: 200, body: { items: [thread('A'), thread('B')], nextCursor: null } };
      if (r.path.startsWith(`${S}/threads/A/messages`)) { await gateA; return { status: 200, body: { items: [post('p1', 'from A')] } }; }
      if (r.path.startsWith(`${S}/threads/B/messages`)) return { status: 200, body: { items: [post('p2', 'from B')] } };
      return undefined;
    });
    render(<SecureCommsPanel />);
    fireEvent.click(await screen.findByText('Thread A'));
    fireEvent.click(screen.getByText('Thread B'));
    expect(await screen.findByText(/from B/)).toBeTruthy();
    releaseA();
    await new Promise((r) => setTimeout(r, 20));
    expect(screen.queryByText(/from A/)).toBeNull();
    expect(screen.getByText(/from B/)).toBeTruthy();
  });
  it('OFF: renders nothing and makes no module request', async () => {
    const reqs = install('other', () => undefined);
    render(<SecureCommsPanel />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(screen.queryByTestId('secure-comms-panel')).toBeNull();
    expect(reqs.filter((r) => r.path.startsWith(S))).toHaveLength(0);
  });
});
