/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Per-screen DataSource switches for specialties, public_health, patient_engagement, governance, hospital_operations and workforce:
 * (a) flag OFF => old offlineDb behaviour and no module request, (b) flag ON => typed client with Idempotency-Key,
 * (c) write error visible, no offline fallback, retry reuses the key.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
// Publishing is admin-only on the server (POST public-health-alerts), so the screen reads the signed-in roles.
const authRoles = vi.hoisted(() => ({ roles: ['admin'] as string[] }));
vi.mock('../../context/AuthContext.tsx', () => ({ useAuth: () => ({ currentUser: { id: 'u', fullName: 'Synthetic User', role: authRoles.roles[0] }, roles: authRoles.roles }) }));
import { PublicHealthAlerts } from '../PublicHealthAlerts.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
type Handler = (r: Req) => { status: number; body: unknown } | undefined;

/** `flagsOn` lists the modules that are ON for the tenant; everything else is OFF. */
function installApi(flagsOn: string[], handler: Handler) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    const h = handler(r);
    return h ? reply(h.status, h.body) : reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const moduleReqs = (reqs: Req[], prefix: string) => reqs.filter((r) => r.path.startsWith(prefix));
const posts = (reqs: Req[]) => reqs.filter((r) => r.method === 'POST' || r.method === 'PUT');
const err = (status: number, detail: string) => ({ status, body: { title: 'ERR', status, detail } });
const readFail = { status: 500, body: { title: 'x', detail: 'list failed' } };

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); authRoles.roles = ['admin']; });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('PublicHealthAlerts switch', () => {
  const alert = { id: 'a-srv', title: 'Server Cholera Alert', category: 'epidemic', severity: 'high', publishedDate: '2026-11-01', description: 'd', version: 1 };
  const publish = async (title: string) => {
    fireEvent.click(screen.getByRole('button', { name: /Publish an alert/ }));
    fireEvent.change(screen.getByPlaceholderText(/Cholera cluster alert/), { target: { value: title } });
    fireEvent.change(screen.getByPlaceholderText(/Describe clinical presentation/), { target: { value: 'desc' } });
    fireEvent.click(screen.getByRole('button', { name: /Publish to the server|Save on this device/ }));
  };

  it('(a) flag OFF: offline publish, no public-health request', async () => {
    const reqs = installApi([], () => undefined);
    const spy = vi.spyOn(offlineDb, 'createPublicHealthAlert');
    render(<PublicHealthAlerts language="en" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    await publish('Offline Alert');
    expect(spy).toHaveBeenCalledTimes(1);
    expect(moduleReqs(reqs, '/api/v1/public-health')).toHaveLength(0);
  });

  it('(b) flag ON: list and publish use the typed client with an Idempotency-Key', async () => {
    const reqs = installApi(['public_health'], (r) => {
      if (r.method === 'GET' && r.path.startsWith('/api/v1/public-health/public-health-alerts')) return { status: 200, body: { items: [alert], nextCursor: null } };
      if (r.method === 'POST') return { status: 201, body: { ...alert, id: 'a-new', title: r.body.title } };
    });
    const spy = vi.spyOn(offlineDb, 'createPublicHealthAlert');
    render(<PublicHealthAlerts language="en" />);
    expect((await screen.findAllByText('Server Cholera Alert')).length).toBeGreaterThan(0);
    await publish('Api Alert');
    await waitFor(() => expect(posts(reqs)).toHaveLength(1));
    expect(posts(reqs)[0].headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(posts(reqs)[0].body.title).toBe('Api Alert');
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) write error visible, no offline write, retry reuses the key; read error shows a banner', async () => {
    const reqs = installApi(['public_health'], (r) => (r.method === 'POST' ? err(500, 'advisory refused') : readFail));
    const spy = vi.spyOn(offlineDb, 'createPublicHealthAlert');
    render(<PublicHealthAlerts language="en" />);
    expect(await screen.findByText(/Could not load alerts from the server/)).toBeInTheDocument();
    await publish('Will Fail');
    expect(await screen.findByText('advisory refused')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Publish to the server' }));
    await waitFor(() => expect(posts(reqs)).toHaveLength(2));
    expect(posts(reqs)[0].headers['Idempotency-Key']).toBe(posts(reqs)[1].headers['Idempotency-Key']);
    expect(spy).not.toHaveBeenCalled();
  });

  it('(d) clinician: no publish action (the server refuses it); alerts still listed', async () => {
    authRoles.roles = ['clinician'];
    installApi(['public_health'], (r) => (r.method === 'GET' ? { status: 200, body: { items: [alert], nextCursor: null } } : undefined));
    render(<PublicHealthAlerts language="fr" />);
    expect((await screen.findAllByText('Server Cholera Alert')).length).toBeGreaterThan(0);
    expect(screen.queryByRole('button', { name: /Publier une alerte|Publish an alert/ })).toBeNull();
    expect(screen.getByText('Alertes de santé publique')).toBeInTheDocument();
  });
});
